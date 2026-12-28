package com.firstperson;

import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;

/**
 * Owner of the plugin's camera state (OFF / ORBIT / EYE) and the SOLE
 * caller of Client#setCameraMode (ADR-0002; semgrep-enforced). Runs
 * exclusively on the client thread: AWT-side handlers submit events by
 * flagging the plugin, which forwards them from client-thread context.
 *
 * The pure transition table (nextState) and governor arithmetic are
 * mirrored and tested in FirstPersonMathTest.testCameraStateMachine().
 *
 * Fail-closed rule (ADR-0002 rule 4): every path out of EYE — and any
 * deactivation — goes through the verified restore, which
 * read-back-checks getCameraMode()==0 and retries every frame until
 * confirmed. The plugin calls tryRestore() from its frame driver while
 * a restore is pending, plus a LOGGED_IN safety net
 * (ensureMode0IfInactive).
 */
@Slf4j
class CameraStateMachine
{
	enum CamState { OFF, ORBIT, EYE }

	enum CamEvent
	{
		ACTIVATE, ACTIVATE_EYE, DEACTIVATE, TOGGLE_EYE, COMBAT, SCENE_CLICK,
		CUTSCENE, CONFLICT, FORCED_EXIT, AUTO_RETURN
	}

	// Governor constants, mirrored in the test suite.
	static final long GOV_COOLDOWN_MS = 5000;
	static final int GOV_BUDGET = 10;
	static final long GOV_BUDGET_WINDOW_MS = 60000;

	// Engine-reset counting (the EYE-state cutscene signal): this many
	// resets inside the window means the engine wants the camera.
	static final int RESET_CONFIRM_COUNT = 3;
	static final long RESET_WINDOW_MS = 5000;

	private final Client client;

	private volatile CamState state = CamState.OFF;
	private boolean restorePending;

	// Governor state.
	private long govCooldownUntil;
	private final long[] govRecent = new long[GOV_BUDGET];
	private int govRecentCount;

	// Reset counter state.
	private final long[] recentResets = new long[RESET_CONFIRM_COUNT];
	private int recentResetCount;

	@Inject
	CameraStateMachine(Client client)
	{
		this.client = client;
	}

	CamState getState()
	{
		return state;
	}

	boolean isRestorePending()
	{
		return restorePending;
	}

	/** Pure. Mirrored in FirstPersonMathTest.nextState(). */
	static CamState nextState(CamState s, CamEvent e)
	{
		switch (s)
		{
			case OFF:
				switch (e)
				{
					case ACTIVATE: return CamState.ORBIT;
					case ACTIVATE_EYE: return CamState.EYE;
					default: return CamState.OFF;
				}
			case ORBIT:
				switch (e)
				{
					case DEACTIVATE: return CamState.OFF;
					case TOGGLE_EYE: return CamState.EYE;
					case AUTO_RETURN: return CamState.EYE;
					default: return CamState.ORBIT;
				}
			case EYE:
				switch (e)
				{
					case DEACTIVATE: return CamState.OFF;
					case TOGGLE_EYE: return CamState.ORBIT;
					case COMBAT: return CamState.ORBIT;
					case SCENE_CLICK: return CamState.ORBIT;
					case CUTSCENE: return CamState.ORBIT;
					case CONFLICT: return CamState.ORBIT;
					case FORCED_EXIT: return CamState.ORBIT;
					default: return CamState.EYE;
				}
			default:
				return CamState.OFF;
		}
	}

	private static boolean isStandDown(CamEvent e)
	{
		return e == CamEvent.CUTSCENE || e == CamEvent.CONFLICT || e == CamEvent.FORCED_EXIT;
	}

	private static boolean isPlayersOwn(CamEvent e)
	{
		return e == CamEvent.TOGGLE_EYE || e == CamEvent.ACTIVATE || e == CamEvent.ACTIVATE_EYE || e == CamEvent.DEACTIVATE;
	}

	private boolean govAllowsAuto(long nowMs)
	{
		if (nowMs < govCooldownUntil)
		{
			return false;
		}
		int inWindow = 0;
		for (int i = 0; i < govRecentCount; i++)
		{
			if (nowMs - govRecent[i] <= GOV_BUDGET_WINDOW_MS)
			{
				inWindow++;
			}
		}
		return inWindow < GOV_BUDGET;
	}

	private void govNoteAuto(long nowMs)
	{
		if (govRecentCount < GOV_BUDGET)
		{
			govRecent[govRecentCount++] = nowMs;
			return;
		}
		int oldest = 0;
		for (int i = 1; i < GOV_BUDGET; i++)
		{
			if (govRecent[i] < govRecent[oldest])
			{
				oldest = i;
			}
		}
		govRecent[oldest] = nowMs;
	}

	/**
	 * Submit an event. Client thread only. Returns the state after the
	 * event (unchanged if governor-blocked or a no-op transition).
	 * Stand-downs bypass the budget — safety
	 * transitions always run — but start the cooldown gating re-entry.
	 */
	CamState submit(CamEvent e, long nowMs)
	{
		boolean standDown = isStandDown(e);
		if (!isPlayersOwn(e) && !standDown && !govAllowsAuto(nowMs))
		{
			return state;
		}

		CamState next = nextState(state, e);
		if (next == state)
		{
			return state;
		}

		if (isPlayersOwn(e))
		{
			// The player's explicit gesture resets the governor.
			govCooldownUntil = 0;
			govRecentCount = 0;
		}
		else
		{
			govNoteAuto(nowMs);
			if (standDown)
			{
				govCooldownUntil = nowMs + GOV_COOLDOWN_MS;
			}
		}

		CamState prev = state;
		state = next;
		log.info("[FPV] camera state {} -> {} ({})", prev, next, e);

		if (next == CamState.EYE)
		{
			recentResetCount = 0;
			restorePending = false;
			client.setCameraMode(1);
		}
		else
		{
			requestRestore();
		}
		return state;
	}

	/**
	 * EYE-state frame upkeep, called by the plugin's frame driver while
	 * in EYE. Re-forces mode 1 if the engine knocked it back, counting
	 * resets: RESET_CONFIRM_COUNT inside RESET_WINDOW_MS means a
	 * cutscene/forced sequence — the engine wins (CUTSCENE submitted).
	 * Returns false when that stand-down fired.
	 */
	boolean eyeFrame(long nowMs)
	{
		if (state != CamState.EYE)
		{
			return true;
		}
		if (client.getCameraMode() == 1)
		{
			return true;
		}

		// The engine reset the mode since our last write.
		int inWindow = 0;
		for (int i = 0; i < recentResetCount; i++)
		{
			if (nowMs - recentResets[i] <= RESET_WINDOW_MS)
			{
				inWindow++;
			}
		}
		if (inWindow + 1 >= RESET_CONFIRM_COUNT)
		{
			log.info("[FPV] engine reset camera mode {}x in {}ms - standing down to ORBIT",
				inWindow + 1, RESET_WINDOW_MS);
			submit(CamEvent.CUTSCENE, nowMs);
			return false;
		}
		if (recentResetCount < RESET_CONFIRM_COUNT)
		{
			recentResets[recentResetCount++] = nowMs;
		}
		else
		{
			recentResets[recentResetCount - 1] = nowMs;
		}
		client.setCameraMode(1);
		return true;
	}

	/** Number of engine resets currently tracked (debug overlay). */
	int getRecentResetCount()
	{
		return recentResetCount;
	}

	private void requestRestore()
	{
		restorePending = true;
		tryRestore();
	}

	/**
	 * Verified restore (grill finding #5): attempt + read-back. The
	 * plugin calls this every frame while a restore is pending and on
	 * LOGGED_IN. Client thread only.
	 */
	void tryRestore()
	{
		if (!restorePending)
		{
			return;
		}
		try
		{
			if (client.getCameraMode() != 0)
			{
				client.setCameraMode(0);
			}
			if (client.getCameraMode() == 0)
			{
				restorePending = false;
				log.info("[FPV] camera mode 0 restore confirmed");
			}
		}
		catch (RuntimeException ex)
		{
			// Keep restorePending; retried next frame. Never rethrow —
			// a broken restore must not kill the frame listener that
			// does the retrying.
			log.warn("[FPV] camera mode restore attempt failed, will retry", ex);
		}
	}

	/**
	 * LOGGED_IN safety net (ADR-0002 rule 4): if the plugin is off but
	 * the engine is somehow still in mode 1, force the restore path.
	 * Ends with tryRestore() unconditionally, so it also covers a
	 * pending restore while active. Client thread only.
	 */
	void ensureMode0IfInactive()
	{
		if (state == CamState.OFF && client.getCameraMode() != 0)
		{
			restorePending = true;
		}
		tryRestore();
	}
}
