package com.firstperson;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;

/**
 * EYE-state per-frame driver: places the mode-1 focal point so the
 * camera lands at the player's eyes. Sole caller of
 * Client#setCameraFocalPointX/Y/Z (ADR-0002; enforced by
 * firstperson/semgrep/adr-0002-camera-single-writer.yaml).
 *
 * Mechanism (verified from Zoinkwiz/FirstPerson's shipped driver): in
 * mode 1 the engine orbits the camera around the focal point at a
 * pitch-dependent distance — 750 local units at pitch 0, GROWING with
 * pitch (EyeOrbitTables' factor is >1 when pitched; at pitch 691 the
 * model predicts ~1052 units, matching the 1062-unit plateau measured
 * live on 2026-07-12 — two independent confirmations of the same
 * closed-engine geometry). Pushing the focal point that same distance
 * FORWARD along the view direction cancels the orbit: the camera ends
 * up at the eye. Orientation still comes from the native yaw/pitch
 * targets, so hold-to-look works unchanged in EYE.
 *
 * AXIS TRAP, verified both ways from working code: the focal-point
 * SETTERS take X = local east, Y = HEIGHT (negative up), Z = local
 * north — different from getCameraX/Y/Z, where X/Y are horizontal and
 * Z is height. Do not "fix" one to match the other.
 *
 * Never calls setCameraMode (CameraStateMachine owns that). Reports
 * focal-point fights (a competing mode-1 plugin) by returning false
 * from frame(); the state machine handles the stand-down. Runs only
 * on the client thread.
 */
class EyeCameraDriver
{
	// Zoinkwiz's shipped calibration; recalibrate in-client against the
	// camToEyeUnits instrument (characterization item 4).
	static final double ORBIT_DISTANCE_AT_PITCH_0 = 750.0;

	// Eye height above the tile, local units, height axis negative-up.
	// Zoinkwiz ships flat 200 (≈ head height); replaces the earlier
	// unverified getLogicalHeight()*0.9f guess. ONE definition shared
	// with the debug instrument.
	static final int EYE_HEIGHT_UNITS = 200;

	// Read-back tolerance for detecting a competing focal-point writer,
	// and how many consecutive fought frames declare a conflict.
	static final float CONFLICT_EPSILON = 5.0f;
	static final int CONFLICT_CONFIRM_FRAMES = 5;

	private final Client client;

	private float lastWrittenX;
	private float lastWrittenY;
	private float lastWrittenZ;
	private boolean hasWritten;
	private int foughtFrames;

	static final int LEAN_BACK_UNITS = 64;

	private final PitchFloor pitchFloor = new PitchFloor();
	private int notedYaw = -1;
	private double[] orbitFocus = new double[3];

	@Inject
	EyeCameraDriver(Client client)
	{
		this.client = client;
	}

	/** Pure, mirrored in FirstPersonMathTest.testEyeFocalPoint(). */
	static double[] eyeFocalPoint(double eyeEast, double eyeHeight, double eyeNorth,
		int yawJau14, double zRate, double horizFactor)
	{
		double yawRad = Math.toRadians((yawJau14 * 360.0 / 16384.0) - 180.0);
		double xShift = ORBIT_DISTANCE_AT_PITCH_0 * horizFactor * Math.sin(yawRad);
		double yShift = ORBIT_DISTANCE_AT_PITCH_0 * horizFactor * Math.cos(yawRad);
		return new double[] {
			eyeEast + xShift,
			eyeHeight - zRate,
			eyeNorth - yShift
		};
	}

	/** Pure, mirrored in FirstPersonMathTest.testEyeFocalPoint(). */
	static double sampleTable(int[] table, double index)
	{
		double clamped = Math.max(0.0, Math.min(index, table.length - 1));
		int lo = (int) clamped;
		int hi = Math.min(lo + 1, table.length - 1);
		return table[lo] + (table[hi] - table[lo]) * (clamped - lo);
	}

	/** Pure, mirrored in FirstPersonMathTest.testEyeFocalPoint(). */
	static double sampleTable(double[] table, double index)
	{
		double clamped = Math.max(0.0, Math.min(index, table.length - 1));
		int lo = (int) clamped;
		int hi = Math.min(lo + 1, table.length - 1);
		return table[lo] + (table[hi] - table[lo]) * (clamped - lo);
	}

	/** Clear per-EYE-session state. Called by the plugin on EYE entry. */
	void reset()
	{
		hasWritten = false;
		foughtFrames = 0;
		pitchFloor.reset();
		notedYaw = -1;
	}

	static double orbitDistance(int pitch)
	{
		double index = pitch / (double) EyeOrbitTables.PITCH_SCALE;
		return Math.hypot(ORBIT_DISTANCE_AT_PITCH_0 * sampleTable(EyeOrbitTables.xAndYAxisChangeWithPitch, index),
			sampleTable(EyeOrbitTables.yAxisAbsoluteChange, index));
	}

	void observe(long nanos)
	{
		pitchFloor.observe(client.getCameraPitch(), client.getCameraPitchTarget(), nanos);
	}

	int easePitch(int wanted)
	{
		return pitchFloor.easeTowards(wanted);
	}

	void noteTargets()
	{
		notedYaw = client.getCameraYawTarget();
		pitchFloor.noteTarget(client.getCameraPitchTarget());
	}

	/** Remembers where the normal camera was looking, relative to the player. */
	void beginGlide()
	{
		LocalPoint lp = client.getLocalPlayer().getLocalLocation();
		orbitFocus = new double[] {
			client.getCameraFocalPointX() - lp.getX(),
			client.getCameraFocalPointY() - groundHeight(lp),
			client.getCameraFocalPointZ() - lp.getY()
		};
	}

	/** The normal camera takes over centred on the player, wherever it trailed when eye view began. */
	void beginGlideOut()
	{
		orbitFocus = new double[] {0, orbitFocus[1], 0};
	}

	/** How far above the ground the normal camera was looking. */
	double focusHeight()
	{
		return -orbitFocus[1];
	}

	private int groundHeight(LocalPoint lp)
	{
		return Perspective.getTileHeight(client, lp, client.getTopLevelWorldView().getPlane());
	}

	/**
	 * One EYE frame, just before it is drawn, at 0 (the normal camera) to 1 (the eyes). Returns false when a competing focal-point writer
	 * is confirmed (the plugin then submits CONFLICT to the state
	 * machine). Client thread only.
	 */
	boolean frame(double progress)
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return true;
		}

		// Conflict read-back (grill finding #9): if what we wrote last
		// frame has been moved by someone else, count it. The engine's
		// own fly-movement writes count too — our overwrite wins any
		// single frame, but a PERSISTENT fight means another plugin's
		// per-frame writer is racing us.
		if (hasWritten)
		{
			boolean fought =
				Math.abs(client.getCameraFocalPointX() - lastWrittenX) > CONFLICT_EPSILON
				|| Math.abs(client.getCameraFocalPointY() - lastWrittenY) > CONFLICT_EPSILON
				|| Math.abs(client.getCameraFocalPointZ() - lastWrittenZ) > CONFLICT_EPSILON;
			foughtFrames = fought ? foughtFrames + 1 : 0;
			if (foughtFrames >= CONFLICT_CONFIRM_FRAMES)
			{
				return false;
			}
		}

		LocalPoint lp = local.getLocalLocation();
		int groundHeight = groundHeight(lp);
		double eyeHeight = groundHeight - EYE_HEIGHT_UNITS;

		int yaw = notedYaw < 0 ? client.getCameraYaw() : notedYaw;
		int pitch = pitchFloor.nextDrawnPitch();
		double pitchIndex = pitch / (double) EyeOrbitTables.PITCH_SCALE;
		double zRate = sampleTable(EyeOrbitTables.yAxisAbsoluteChange, pitchIndex);
		double horizFactor = sampleTable(EyeOrbitTables.xAndYAxisChangeWithPitch, pitchIndex);

		double facing = Math.toRadians((yaw * 360.0 / 16384.0) - 180.0);
		double[] focal = eyeFocalPoint(lp.getX() - LEAN_BACK_UNITS * Math.sin(facing), eyeHeight,
			lp.getY() + LEAN_BACK_UNITS * Math.cos(facing), yaw, zRate, horizFactor);

		double[] orbit = {lp.getX() + orbitFocus[0], groundHeight + orbitFocus[1], lp.getY() + orbitFocus[2]};
		for (int axis = 0; axis < focal.length; axis++)
		{
			focal[axis] = orbit[axis] + (focal[axis] - orbit[axis]) * progress;
		}

		lastWrittenX = (float) focal[0];
		lastWrittenY = (float) focal[1];
		lastWrittenZ = (float) focal[2];
		hasWritten = true;
		client.setCameraFocalPointX(lastWrittenX);
		client.setCameraFocalPointY(lastWrittenY);
		client.setCameraFocalPointZ(lastWrittenZ);
		return true;
	}
}
