package com.firstperson;

import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.coords.WorldPoint;

/**
 * ORBIT-state collision/indoor correction (spec Component 2). Each
 * frame: decide CLEAR / OBSTRUCTED / NO_VERDICT, run the hysteresis
 * ladder (pure, mirrored in FirstPersonMathTest.testOrbitGuardLadder),
 * and submit the resulting correction — zoom pull-in via the plugin's
 * live-zoom path, pitch-raise via AutoCameraWriter. Never writes
 * camera targets itself (ADR-0002 rule 3).
 *
 * Obstruction test: WorldArea#hasLineOfSightTo from PLAYER to CAMERA
 * tile (the API is asymmetric per its own javadoc; this direction is
 * the deliberate, documented choice — residual false negatives
 * self-correct because the response, raising pitch, is exactly what
 * the guard would do anyway). Indoor signal: TILE_FLAG_UNDER_ROOF on
 * the player's extended tile settings — the same flags core
 * RoofRemoval reads AND patches from its override data, accepted
 * deliberately (its overrides fix wrongly-mapped roofs, improving the
 * signal; the debug overlay shows the live verdict/phase for
 * diagnosability).
 *
 * Validity guards (grill finding #7): camera tile outside the loaded
 * scene, or an instanced world view (ambiguous world<->scene mapping)
 * => NO_VERDICT — hold the current correction, never step it, never
 * throw. The frame body is additionally wrapped fail-open by the
 * caller: a guard bug degrades to "no correction", not a broken
 * camera.
 *
 * EASING deliberately unwinds only the zoom boost. Pitch is handed
 * back to the player (goal cleared), not driven back down — steering
 * pitch against a player who may already be repositioning is the
 * camera-wrestling the yield rule exists to prevent. Deviation from
 * the spec's "ease back", recorded in the plan self-review.
 */
@Slf4j
class OrbitGuard
{
	static final int PHASE_CLEAR = 0, PHASE_PULLING = 1, PHASE_PITCHING = 2, PHASE_EASING = 3;
	static final int V_CLEAR = 0, V_OBSTRUCTED = 1, V_NO_VERDICT = 2;
	// Retamed after the sixth in-client session: the shipped 8/30
	// windows let the guard cycle obstruct->pull->pitch->clear->repeat
	// on a several-second period, which read as the camera breathing
	// and fighting the player. Slower to act, much slower to give the
	// correction back.
	static final int CONFIRM_FRAMES = 30;   // ~0.6s at 50fps
	static final int RELEASE_FRAMES = 90;   // ~1.8s clear before easing

	// Intervention budget (sixth-session fix): at most this many ladder
	// activations (CLEAR -> PULLING) per rolling window; exhausted =>
	// the guard holds off entirely until the window slides. A guard
	// that can't stop cycling must stop guarding.
	static final int BUDGET = 4;
	static final long BUDGET_WINDOW_MS = 60000;

	// Pull-in step per confirmed-obstructed frame while PULLING, in
	// zoom-scalar units, applied via the plugin's zoom path. 40 -> 10:
	// the pull should read as a slow lean-in, not a lurch.
	static final int ZOOM_STEP = 10;
	// Measured plateau edge (2026-07-12 logs): the engine stops
	// honoring the scalar around here; pulling past it changes nothing.
	static final int ZOOM_MAX = 1207;

	// Pitch-raise goal cap: high enough to see over ground-floor walls,
	// far below vertical. JAU14 (2048 = 45 degrees). Tune in-client.
	static final int PITCH_RAISE_CAP = 2048;

	private final Client client;

	private int phase = PHASE_CLEAR;
	private int obstructedStreak;
	private int clearStreak;
	private int zoomBoost; // extra closeness the guard has applied
	private int lastVerdict = V_NO_VERDICT; // for the debug overlay

	// Intervention budget state: timestamps of recent ladder activations.
	private final long[] recentActivations = new long[BUDGET];
	private int recentActivationCount;

	@Inject
	OrbitGuard(Client client)
	{
		this.client = client;
	}

	/**
	 * Pure. Mirrored in FirstPersonMathTest.nextGuardPhase().
	 * pitchAllowed gates the PULLING -> PITCHING escalation (config
	 * "Indoor pitch assist", OFF by default after the sixth session —
	 * automatic pitch movement fought the player more than it helped).
	 */
	static int nextGuardPhase(int phase, int verdict, int obstructedStreak,
		int clearStreak, boolean zoomAtMax, boolean easedOut, boolean pitchAllowed)
	{
		if (verdict == V_NO_VERDICT)
		{
			return phase;
		}
		switch (phase)
		{
			case PHASE_CLEAR:
				return (verdict == V_OBSTRUCTED && obstructedStreak >= CONFIRM_FRAMES)
					? PHASE_PULLING : PHASE_CLEAR;
			case PHASE_PULLING:
				if (verdict == V_CLEAR && clearStreak >= RELEASE_FRAMES)
				{
					return PHASE_EASING;
				}
				if (verdict == V_OBSTRUCTED && zoomAtMax && pitchAllowed
					&& obstructedStreak >= CONFIRM_FRAMES)
				{
					return PHASE_PITCHING;
				}
				return PHASE_PULLING;
			case PHASE_PITCHING:
				return (verdict == V_CLEAR && clearStreak >= RELEASE_FRAMES)
					? PHASE_EASING : PHASE_PITCHING;
			case PHASE_EASING:
				if (verdict == V_OBSTRUCTED && obstructedStreak >= CONFIRM_FRAMES)
				{
					return PHASE_PULLING;
				}
				return easedOut ? PHASE_CLEAR : PHASE_EASING;
			default:
				return PHASE_CLEAR;
		}
	}

	int getPhase()
	{
		return phase;
	}

	int getLastVerdict()
	{
		return lastVerdict;
	}

	int getZoomBoost()
	{
		return zoomBoost;
	}

	/** Player under a roof? Debug/diagnostic surface for the overlay. */
	boolean isPlayerUnderRoof()
	{
		try
		{
			Player local = client.getLocalPlayer();
			WorldView wv = client.getTopLevelWorldView();
			if (local == null || wv == null)
			{
				return false;
			}
			Scene scene = wv.getScene();
			LocalPoint lp = local.getLocalLocation();
			int plane = wv.getPlane();
			byte[][][] settings = scene.getExtendedTileSettings();
			int pad = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
			int esx = lp.getSceneX() + pad;
			int esy = lp.getSceneY() + pad;
			if (esx < 0 || esy < 0 || esx >= Constants.EXTENDED_SCENE_SIZE
				|| esy >= Constants.EXTENDED_SCENE_SIZE)
			{
				return false;
			}
			return (settings[plane][esx][esy] & Constants.TILE_FLAG_UNDER_ROOF) != 0;
		}
		catch (RuntimeException ex)
		{
			return false;
		}
	}

	/** Undo every correction and forget history. State transitions. */
	void reset(FirstPersonPlugin plugin, AutoCameraWriter writer)
	{
		phase = PHASE_CLEAR;
		obstructedStreak = 0;
		clearStreak = 0;
		lastVerdict = V_NO_VERDICT;
		if (zoomBoost != 0)
		{
			zoomBoost = 0;
			plugin.applyGuardZoom(0);
		}
		writer.clearGuardPitchGoal();
	}

	/**
	 * One ORBIT frame. The caller wraps this fail-open. Client thread
	 * only. pitchAllowed comes from config.indoorPitchAssist().
	 */
	void frame(FirstPersonPlugin plugin, AutoCameraWriter writer, boolean pitchAllowed)
	{
		long nowMs = System.currentTimeMillis();
		int verdict = computeVerdict();
		lastVerdict = verdict;

		if (verdict == V_OBSTRUCTED)
		{
			obstructedStreak++;
			clearStreak = 0;
		}
		else if (verdict == V_CLEAR)
		{
			clearStreak++;
			obstructedStreak = 0;
		}
		// NO_VERDICT: freeze both streaks (never act blind).

		boolean zoomAtMax = plugin.getEffectiveCloseness() + ZOOM_STEP > ZOOM_MAX;
		// "Eased out" = the zoom boost is unwound; pitch is handed back,
		// not driven back (see class doc).
		boolean easedOut = zoomBoost == 0;

		int prev = phase;
		phase = nextGuardPhase(phase, verdict, obstructedStreak, clearStreak, zoomAtMax, easedOut, pitchAllowed);
		if (prev == PHASE_CLEAR && phase == PHASE_PULLING)
		{
			// Ladder activation: charge the budget; exhausted => don't
			// activate at all (a guard that can't stop cycling must
			// stop guarding).
			if (!budgetAllows(nowMs))
			{
				phase = PHASE_CLEAR;
				return;
			}
			noteActivation(nowMs);
		}
		if (phase != prev)
		{
			log.info("[FPV] orbit guard {} -> {} (verdict {}, streaks {}/{}, boost {})",
				prev, phase, verdict, obstructedStreak, clearStreak, zoomBoost);
		}

		switch (phase)
		{
			case PHASE_PULLING:
				if (verdict == V_OBSTRUCTED && !zoomAtMax)
				{
					zoomBoost += ZOOM_STEP;
					plugin.applyGuardZoom(zoomBoost);
				}
				break;
			case PHASE_PITCHING:
				writer.setGuardPitchGoal(PITCH_RAISE_CAP);
				break;
			case PHASE_EASING:
				writer.clearGuardPitchGoal();
				if (zoomBoost > 0)
				{
					zoomBoost = Math.max(0, zoomBoost - ZOOM_STEP);
					plugin.applyGuardZoom(zoomBoost);
				}
				break;
			default:
				break;
		}
	}

	private boolean budgetAllows(long nowMs)
	{
		int inWindow = 0;
		for (int i = 0; i < recentActivationCount; i++)
		{
			if (nowMs - recentActivations[i] <= BUDGET_WINDOW_MS)
			{
				inWindow++;
			}
		}
		return inWindow < BUDGET;
	}

	private void noteActivation(long nowMs)
	{
		if (recentActivationCount < BUDGET)
		{
			recentActivations[recentActivationCount++] = nowMs;
			return;
		}
		int oldest = 0;
		for (int i = 1; i < BUDGET; i++)
		{
			if (recentActivations[i] < recentActivations[oldest])
			{
				oldest = i;
			}
		}
		recentActivations[oldest] = nowMs;
	}

	private int computeVerdict()
	{
		try
		{
			Player local = client.getLocalPlayer();
			WorldView wv = client.getTopLevelWorldView();
			if (local == null || wv == null)
			{
				return V_NO_VERDICT;
			}
			if (wv.isInstance())
			{
				return V_NO_VERDICT; // ambiguous world<->scene mapping
			}

			// Camera GETTER convention: X/Y horizontal, Z height.
			int camSceneX = client.getCameraX() >> 7; // 128 local units per tile
			int camSceneY = client.getCameraY() >> 7;
			if (camSceneX < 0 || camSceneY < 0
				|| camSceneX >= Constants.SCENE_SIZE || camSceneY >= Constants.SCENE_SIZE)
			{
				return V_NO_VERDICT; // outside loaded scene (grill finding #7)
			}

			WorldPoint playerWp = local.getWorldLocation();
			WorldPoint camWp = WorldPoint.fromScene(wv, camSceneX, camSceneY, wv.getPlane());
			WorldArea playerArea = new WorldArea(playerWp, 1, 1);
			WorldArea camArea = new WorldArea(camWp, 1, 1);
			// Player -> camera: the documented direction choice.
			return playerArea.hasLineOfSightTo(wv, camArea) ? V_CLEAR : V_OBSTRUCTED;
		}
		catch (RuntimeException ex)
		{
			return V_NO_VERDICT;
		}
	}
}
