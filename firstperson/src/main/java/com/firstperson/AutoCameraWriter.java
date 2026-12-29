package com.firstperson;

import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;

/**
 * The single automated camera-target writer (ADR-0002 rule 3;
 * semgrep-enforced). Everything that turns the camera WITHOUT the
 * player's hands on it — the face-opponent turn (yaw) and the
 * OrbitGuard's corrections (pitch) — submits here; this class applies
 * the rate limits, performs the writes, and keeps ONE ledger of what
 * it last wrote, so no automated write can ever be misread as player
 * input by another automated client (grill finding #2: two
 * independent auto-writers each detected the other as "the player"
 * and stood down).
 *
 * Yield rule, global and singular: if either axis's target moved away
 * from this ledger without us, that's the player (or the engine) —
 * ALL automated clients stand down and clear their goals. The manual
 * writers stay separate by design: FirstPersonLookHandler
 * (player-held look) and FirstPersonPlugin's two one-shot activation
 * writes. Client thread only.
 */
@Singleton
class AutoCameraWriter
{
	static final int HIJACK_JAU14 = 60;
	static final int JAU14_FULL_CIRCLE = 16384;
	static final double FACE_TURN_JAU14_PER_SECOND = 160.0 / 360.0 * JAU14_FULL_CIRCLE;
	static final int FACE_TURN_DONE_JAU14 = 100;
	// Continuous-tracking deadband: while holding aligned, drift must
	// exceed this (~8.8 degrees) before stepping resumes, so a shuffling
	// opponent doesn't micro-twitch the camera; once stepping, it
	// converges back down to the done-threshold.
	static final int FACE_TURN_RESUME_JAU14 = 400;
	static final double GUARD_PITCH_JAU14_PER_SECOND = 800.0; // ~17.6 deg/sec, gentle

	private final Client client;

	// Unified ledger. -1 = nothing written yet on that axis.
	private int lastWrittenYaw = -1;
	private int lastWrittenPitch = -1;

	// Face-turn client state (moved from FirstPersonPlugin.driveFaceTurn).
	private Actor faceTarget;
	private boolean faceHolding; // aligned and waiting for real drift
	private long lastFrameNanos;

	// Guard client state: the pitch the guard currently wants, or -1.
	private int guardPitchGoal = -1;

	@Inject
	AutoCameraWriter(Client client)
	{
		this.client = client;
	}

	/** Pure. Mirrored in FirstPersonMathTest.testAutoCameraWriter(). */
	static boolean hijacked(int currentTarget, int lastWritten)
	{
		if (lastWritten < 0)
		{
			return false;
		}
		int diff = Math.abs(currentTarget - lastWritten) % JAU14_FULL_CIRCLE;
		diff = Math.min(diff, JAU14_FULL_CIRCLE - diff);
		return diff > HIJACK_JAU14;
	}

	/** Pure. Mirrored in FirstPersonMathTest.testAutoCameraWriter(). */
	static int stepToward(int current, int goal, double ratePerSec, double deltaSec)
	{
		int diff = FirstPersonPlugin.signedCircularDiff(goal, current, JAU14_FULL_CIRCLE);
		if (diff == 0)
		{
			return current;
		}
		int step = (int) Math.min(Math.abs(diff),
			Math.max(1, Math.round(ratePerSec * deltaSec)));
		return Math.floorMod(current + (diff > 0 ? step : -step), JAU14_FULL_CIRCLE);
	}

	void armFaceTurn(Actor target)
	{
		faceTarget = target;
		faceHolding = false;
		lastFrameNanos = 0;
	}

	/**
	 * The single automated pitch-goal channel, shared by the OrbitGuard
	 * (opt-in) and the indoor-overhead driver — they are never armed at
	 * once by design, and both submit here rather than writing targets
	 * (ADR-0002 rule 3).
	 */
	void setPitchGoal(int pitchJau14)
	{
		guardPitchGoal = pitchJau14;
	}

	void clearPitchGoal()
	{
		guardPitchGoal = -1;
	}

	boolean isFaceTurnActive()
	{
		return faceTarget != null;
	}

	/** Full stand-down: state transitions, deactivation, manual look. */
	void reset()
	{
		faceTarget = null;
		guardPitchGoal = -1;
		lastWrittenYaw = -1;
		lastWrittenPitch = -1;
		lastFrameNanos = 0;
	}

	/**
	 * One ORBIT frame. steering: the player is, by cursor or arrow keys —
	 * automated writes pause and goals clear (the same yield the old
	 * driveFaceTurn had, now applied to every automated client at once).
	 */
	void frame(boolean steering)
	{
		if (steering)
		{
			reset();
			return;
		}

		int currentYaw = client.getCameraYawTarget();
		int currentPitch = client.getCameraPitchTarget();

		// The unified yield rule (grill finding #2 fix): their camera,
		// their call — on either axis.
		if (hijacked(currentYaw, lastWrittenYaw) || hijacked(currentPitch, lastWrittenPitch))
		{
			reset();
			return;
		}

		long now = System.nanoTime();
		double deltaSec = lastFrameNanos == 0 ? 0 : (now - lastFrameNanos) / 1_000_000_000.0;
		lastFrameNanos = now;
		deltaSec = Math.min(deltaSec, 0.25);

		driveFaceTurn(currentYaw, deltaSec);
		drivePitchGoal(currentPitch, deltaSec);
	}

	/** ADR-0005. Only the direction counts as the player's hand here: the engine moves the tilt target by itself in eye view. */
	boolean turnInEyeView(int wantedYaw, double seconds)
	{
		int yaw = client.getCameraYawTarget();
		if (hijacked(yaw, lastWrittenYaw))
		{
			return false;
		}
		lastWrittenYaw = stepToward(yaw, wantedYaw, FACE_TURN_JAU14_PER_SECOND, seconds);
		client.setCameraYawTarget(lastWrittenYaw);
		return true;
	}

	/**
	 * Moved from FirstPersonPlugin.driveFaceTurn, minus the per-client
	 * hijack check (now global, above) and the timing (now shared).
	 * CONTINUOUS since the seventh session: instead of handing off once
	 * aligned, the turn stays armed for the whole engagement and keeps
	 * facing the opponent as they move ("if the monster moves away,
	 * your camera is still set to the incorrect position"). It holds
	 * silently while aligned, steps at 160 deg/sec when drift exceeds
	 * the done-threshold, and still stands down the moment the
	 * engagement ends or the player touches the camera (the global
	 * hijack yield clears the whole writer for that engagement).
	 */
	private void driveFaceTurn(int currentYaw, double deltaSec)
	{
		if (faceTarget == null)
		{
			return;
		}
		Player local = client.getLocalPlayer();
		if (local == null || local.getInteracting() != faceTarget)
		{
			faceTarget = null;
			return;
		}
		LocalPoint me = local.getLocalLocation();
		LocalPoint them = faceTarget.getLocalLocation();
		if (me == null || them == null)
		{
			faceTarget = null;
			return;
		}
		int dxEast = them.getX() - me.getX();
		int dyNorth = them.getY() - me.getY();
		if (dxEast == 0 && dyNorth == 0)
		{
			// Same tile (rare); nothing meaningful to face this frame.
			return;
		}
		int goalYaw = CompassMath.yawForBearing(CompassMath.bearingToTarget(dxEast, dyNorth));
		int diff = FirstPersonPlugin.signedCircularDiff(goalYaw, currentYaw, JAU14_FULL_CIRCLE);
		int drift = Math.abs(diff);
		if (drift <= FACE_TURN_DONE_JAU14)
		{
			// Aligned: hold, stay armed, keep tracking the engagement.
			faceHolding = true;
			return;
		}
		if (faceHolding && drift <= FACE_TURN_RESUME_JAU14)
		{
			// Deadband: shuffling inside ~9 degrees doesn't move the
			// camera; real repositioning does.
			return;
		}
		faceHolding = false;
		int newYaw = stepToward(currentYaw, goalYaw, FACE_TURN_JAU14_PER_SECOND, deltaSec);
		client.setCameraYawTarget(newYaw);
		lastWrittenYaw = newYaw;
	}

	private void drivePitchGoal(int currentPitch, double deltaSec)
	{
		if (guardPitchGoal < 0 || currentPitch == guardPitchGoal)
		{
			return;
		}
		int newPitch = stepToward(currentPitch, guardPitchGoal, GUARD_PITCH_JAU14_PER_SECOND, deltaSec);
		client.setCameraPitchTarget(newPitch);
		lastWrittenPitch = newPitch;
	}
}
