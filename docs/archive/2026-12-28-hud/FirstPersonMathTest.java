import java.util.ArrayList;
import java.util.List;

/**
 * Standalone test harness for all client-independent math in the First Person
 * plugin. Zero RuneLite dependencies, zero JUnit, pure JDK 21 so it compiles
 * and runs anywhere javac is available, including this sandbox.
 *
 * REVISION 2: extended after finding a real, confirmed unit-space bug.
 * Client.java's own javadoc states getCameraYaw()/getCameraPitch() are
 * JAU14 (16384 units/circle), not the 2048-unit space
 * Perspective.SINE/COSINE and Direction.java's compass ranges use for
 * model/entity orientation. TileMath.java and FirstPersonPlugin's
 * override-detector were both reading real JAU14 values and treating
 * them as already being in the 2048-unit space, undivided. Section 4
 * below is the regression test: it reproduces the old buggy formula
 * side by side with the fixed one and proves, by execution, that the
 * old one was wrong and the new one isn't.
 *
 * REVISION 3: compass LABELS corrected throughout. Camera yaw 0 faces
 * NORTH (derived from Perspective#localToCanvasCpu's depth term), and
 * dy=+1 is north / dx=+1 is east (derived from
 * WorldArea#canTravelInDirection's entry-side flag checks). A previous
 * revision labeled yaw 0 as south AND dy=+1 as south; the two 180-degree
 * errors cancelled, so every vector assertion passed while the labels
 * lied. The octant table itself never changed and never needed to.
 * Direction.java's documented ranges (0=south) describe ENTITY
 * orientation, a different zero-point from camera yaw, and are no
 * longer used to label camera octants here.
 *
 * Covers:
 *   1. Perspective SINE/COSINE table generation
 *   2. Yaw-to-forward-vector mapping (2048-unit orientation space, still
 *      correct, unaffected by the JAU14 fix), plus a full 8-octant
 *      derivation directly from the rotation formula
 *   3. Octant table correctness at the four cardinal camera yaws
 *   4. JAU14-to-octant conversion: old buggy formula vs fixed formula,
 *      proven wrong/right by execution, not asserted
 *   5. circularDiff, both generically and against the real fixed
 *      FirstPersonPlugin threshold values (800/400 JAU14, not the old
 *      wrong 100/50)
 *   6. axisNorm (FirstPersonLookHandler deadzone/sensitivity curve)
 *   7. GPU near-plane margin math
 *   8. Eye-height estimation (the 0.9f fraction)
 *   9. Delta-time-based look rotation: proves framerate-independence,
 *      the second real bug found and fixed this pass
 *   10. FirstPersonRenderCallback's decision table, exhaustive over all
 *       16 input combinations, not sampled
 *   11. Look-sensitivity grounding against Zoinkwiz's real, shipped
 *       arrow-key turn rate, traced by hand from their actual source
 *
 * Every test prints PASS or FAIL with a specific diagnostic.
 * Any FAIL is a real bug; fix it before proceeding to in-client testing.
 */
public class FirstPersonMathTest
{
	static int pass = 0;
	static int fail = 0;
	static List<String> failures = new ArrayList<>();

	// === Exact constants from verified RuneLite source ===
	static final double PERSPECTIVE_UNIT = 0.0030679615d; // Perspective.java
	static final int[] SINE = new int[2048];
	static final int[] COSINE = new int[2048];
	static final int LOCAL_TILE_SIZE = 128; // Perspective.LOCAL_TILE_SIZE
	static final float GPU_NEAR_PLANE = 50f; // HdPlugin.java line 186

	// JAU14: confirmed via Client.java's own javadoc on getCameraYaw()/
	// getCameraPitch(), 16384 units per circle. This is what
	// client.getCameraYaw() and client.getCameraYawTarget() actually
	// return, both in the SAME space (confirmed via Zoinkwiz's
	// PreCalculatedTransformations.MAX_PITCH = 512*8 = 4096 = 90 degrees).
	static final int JAU14_FULL_CIRCLE = 16384;

	// The SEPARATE 2048-unit space Perspective.SINE/COSINE,
	// Actor#getOrientation(), Direction.java, and WorldArea's collision
	// math use for model/entity facing, not camera angle. 16384/2048=8.
	static final int ORIENTATION_UNITS_FULL_CIRCLE = 2048;
	static final int JAU14_TO_ORIENTATION_SCALE = JAU14_FULL_CIRCLE / ORIENTATION_UNITS_FULL_CIRCLE; // 8

	// Exact rotation from Perspective#localToCanvasCpu, in the 2048-unit
	// orientation space. x1 = X'*yawCos + Y'*yawSin, forward when x1==0
	// and y1>0. This table's VECTORS were never wrong; its LABELS were,
	// see the convention block below.
	static final int[] OCTANT_DX = {0, -1, -1, -1, 0, 1, 1, 1};
	static final int[] OCTANT_DY = {1, 1, 0, -1, -1, -1, 0, 1};

	// === COORDINATE CONVENTIONS, re-derived from live source this pass ===
	// A previous revision of this file labeled camera yaw 0 as SOUTH and
	// dy=+1 as SOUTH. Both labels were wrong by 180 degrees, and because
	// they were wrong together, every vector assertion still held. The
	// real conventions, each traceable to a specific source file:
	//
	// 1. dy=+1 is NORTH, dx=+1 is EAST. WorldArea#canTravelInDirection:
	//    traveling with dy>0 checks BLOCK_MOVEMENT_SOUTH on the
	//    destination tile — you enter it from its SOUTH side, so you are
	//    moving NORTH. (The old reading attached the flag's compass name
	//    to the travel direction; it names the entry side.)
	// 2. Camera yaw 0 faces NORTH. Perspective#localToCanvasCpu: depth at
	//    pitch 0 is y1 = y*yawCos - x*yawSin, so at yaw 0 the in-front
	//    direction is camera-relative +y = north by (1). Forward at yaw
	//    theta is (-sin theta, cos theta): increasing yaw turns the
	//    camera COUNTERCLOCKWISE on the compass, N -> W -> S -> E.
	// 3. Direction.java's ranges (0=S, 512=W, 1024=N, 1536=E) describe
	//    ENTITY orientation, whose zero faces SOUTH — 180 degrees from
	//    camera yaw's zero, on top of the 8x scale difference between
	//    the two spaces. Dividing JAU14 by 8 converts scale only, never
	//    zero-point. Do not use Direction.java to label camera octants.
	static final int CAMERA_NORTH_ORIENT = 0;    // camera yaw, 2048-space
	static final int CAMERA_WEST_ORIENT = 512;
	static final int CAMERA_SOUTH_ORIENT = 1024;
	static final int CAMERA_EAST_ORIENT = 1536;

	// === Helpers ===
	static void ok(boolean condition, String name, String diag)
	{
		if (condition) { System.out.println("PASS  " + name); pass++; }
		else { System.out.println("FAIL  " + name + " :: " + diag); fail++; failures.add(name + ": " + diag); }
	}

	// Octant logic in the 2048-unit orientation space. Never buggy.
	static int octantOfOrientation(int orientationUnits)
	{
		int o = Math.round(orientationUnits / (float) 256) % 8;
		return o < 0 ? o + 8 : o;
	}

	// The OLD, BUGGY formula: takes a real JAU14 value (0-16383) and
	// divides straight by 256 as if it were already 2048-space. Kept
	// here deliberately, only to prove it's wrong in testOldBugVsFix().
	static int octantOfJau14_OLD_BUGGY(int cameraYawJau14)
	{
		int o = Math.round(cameraYawJau14 / (float) 256) % 8;
		return o < 0 ? o + 8 : o;
	}

	// The FIXED formula: convert JAU14 down into the 2048-unit
	// orientation space first, then apply the (always-correct) octant
	// logic. This is what TileMath.octantOf() does now.
	static int octantOfJau14_FIXED(int cameraYawJau14)
	{
		int orientationUnits = cameraYawJau14 / JAU14_TO_ORIENTATION_SCALE;
		return octantOfOrientation(orientationUnits);
	}

	static int circularDiff(int a, int b, int range)
	{
		int diff = Math.abs(a - b) % range;
		return Math.min(diff, range - diff);
	}

	// Mirrors FirstPersonLookHandler exactly, including the 1.6 response
	// curve added in the second look-feel pass: full speed at full
	// deflection, finer control through the middle (0.5 deflection turns
	// at ~0.33 rate, not 0.5).
	static final double RESPONSE_CURVE_EXPONENT = 1.6;

	static double axisNorm(int offset, int deadzone, int maxRadius)
	{
		int magnitude = Math.abs(offset);
		if (magnitude <= deadzone) return 0;
		int span = Math.max(1, maxRadius - deadzone);
		double t = Math.min(1.0, (magnitude - deadzone) / (double) span);
		t = Math.pow(t, RESPONSE_CURVE_EXPONENT);
		return Math.copySign(t, offset);
	}

	// === Mirrors EyeCameraDriver (Phase 1b) ===
	// Focal point = eye + forward offset canceling the engine's mode-1
	// orbit, so the camera lands at the eye. Setter axis convention
	// (verified from Zoinkwiz's shipped driver, DIFFERENT from the
	// getCameraX/Y/Z getters): X = local east, Y = HEIGHT (negative
	// up), Z = local north.
	static final double ORBIT_DISTANCE_AT_PITCH_0 = 750.0;
	static final int EYE_HEIGHT_UNITS = 200;

	// Verification subset of EyeOrbitTables, extracted programmatically
	// from the ported file (TableProbe, 2026-07-18). Both tables are 513
	// entries, index = pitch(JAU14)/8. NOTE the double table GROWS with
	// pitch (1.0 -> 1.293 -> 1.515): it is a horizontal orbit-distance
	// multiplier, NOT a cos-shrink — the engine's orbit gets LONGER as
	// pitch rises. Cross-check: at pitch 691 (index ~86, factor ~1.36),
	// predicted horizontal ~1020 + vertical ~-258 gives slant ~1052,
	// matching the measured 1062-unit plateau from the 2026-07-12 logs.
	static final int[] Y_ABS_SUBSET_IDX = {0, 1, 2, 64, 128};
	static final int[] Y_ABS_SUBSET_VAL = {0, -2, -4, -193, -470};
	static final double[] X_FACTOR_SUBSET_VAL = {1.0, 1.2933333333333334, 1.5146666666666668};

	static double sampleTable(double[] table, double index)
	{
		double clamped = Math.max(0.0, Math.min(index, table.length - 1));
		int lo = (int) clamped;
		int hi = Math.min(lo + 1, table.length - 1);
		return table[lo] + (table[hi] - table[lo]) * (clamped - lo);
	}

	// Mirror of EyeCameraDriver.eyeFocalPoint(...). zRate/horizFactor
	// are passed in (sampled from the tables in real code) so this
	// mirror needs no full table copy.
	static double[] eyeFocalPoint(double eyeEast, double eyeHeight, double eyeNorth,
		int yawJau14, double zRate, double horizFactor)
	{
		double yawRad = Math.toRadians((yawJau14 * 360.0 / 16384.0) - 180.0);
		double xShift = ORBIT_DISTANCE_AT_PITCH_0 * horizFactor * Math.sin(yawRad);
		double yShift = ORBIT_DISTANCE_AT_PITCH_0 * horizFactor * Math.cos(yawRad);
		return new double[] {
			eyeEast + xShift,     // setCameraFocalPointX
			eyeHeight - zRate,    // setCameraFocalPointY (HEIGHT)
			eyeNorth - yShift     // setCameraFocalPointZ
		};
	}

	static void testEyeFocalPoint()
	{
		// Table sampler: exact at integer indices, linear between.
		double[] t = {0, -2, -4};
		ok(sampleTable(t, 0) == 0, "eyeFocal: sample idx 0", "got " + sampleTable(t, 0));
		ok(sampleTable(t, 1) == -2, "eyeFocal: sample idx 1", "got " + sampleTable(t, 1));
		ok(Math.abs(sampleTable(t, 0.5) - (-1.0)) < 1e-9, "eyeFocal: sample interpolates", "got " + sampleTable(t, 0.5));
		ok(sampleTable(t, 99) == -4, "eyeFocal: sample clamps high", "got " + sampleTable(t, 99));
		ok(sampleTable(t, -5) == 0, "eyeFocal: sample clamps low", "got " + sampleTable(t, -5));

		// Cardinal checks at pitch 0 (zRate=0, horizFactor=1). Yaw 0
		// faces NORTH; the camera sits the orbit distance BEHIND the
		// focal point, so the focal point must sit that distance NORTH
		// of the eye (Z = north axis on the setter convention).
		double[] n = eyeFocalPoint(0, -300, 0, 0, 0, 1.0);
		ok(Math.abs(n[0]) < 1e-6 && Math.abs(n[2] - 750.0) < 1e-6,
			"eyeFocal: yaw 0 pushes focal 750 north", "got x=" + n[0] + " z=" + n[2]);
		ok(n[1] == -300.0, "eyeFocal: height untouched at zRate 0", "got " + n[1]);

		// Yaw = west (JAU14 4096): focal 750 west => X = -750.
		double[] w = eyeFocalPoint(0, -300, 0, 4096, 0, 1.0);
		ok(Math.abs(w[0] - (-750.0)) < 1e-6 && Math.abs(w[2]) < 1e-6,
			"eyeFocal: yaw west pushes focal 750 west", "got x=" + w[0] + " z=" + w[2]);

		// Yaw = south (8192): focal 750 south => Z = -750.
		double[] s = eyeFocalPoint(0, -300, 0, 8192, 0, 1.0);
		ok(Math.abs(s[0]) < 1e-6 && Math.abs(s[2] - (-750.0)) < 1e-6,
			"eyeFocal: yaw south pushes focal 750 south", "got x=" + s[0] + " z=" + s[2]);

		// Yaw = east (12288): focal 750 east => X = +750.
		double[] e = eyeFocalPoint(0, -300, 0, 12288, 0, 1.0);
		ok(Math.abs(e[0] - 750.0) < 1e-6 && Math.abs(e[2]) < 1e-6,
			"eyeFocal: yaw east pushes focal 750 east", "got x=" + e[0] + " z=" + e[2]);

		// Pitched: zRate (negative) LOWERS the focal point on the
		// negative-up height axis — the depressed camera orbits above
		// it and lands back at eye height — and horizFactor (>1 at
		// pitch) LENGTHENS the horizontal push.
		double[] p = eyeFocalPoint(0, -300, 0, 0, -193, 1.2933333333333334);
		ok(Math.abs(p[2] - 750.0 * 1.2933333333333334) < 1e-6,
			"eyeFocal: horizFactor scales horizontal push", "got " + p[2]);
		ok(p[1] == -300.0 - (-193.0), "eyeFocal: zRate applied on height axis", "got " + p[1]);

		// Table subset anchors (extracted from ported EyeOrbitTables).
		ok(Y_ABS_SUBSET_VAL[0] == 0 && Y_ABS_SUBSET_VAL[1] == -2 && Y_ABS_SUBSET_VAL[3] == -193
			&& Y_ABS_SUBSET_VAL[4] == -470,
			"eyeFocal: y-table anchors (0,-2,..,-193,-470)", "subset drifted");
		ok(X_FACTOR_SUBSET_VAL[0] == 1.0
			&& X_FACTOR_SUBSET_VAL[1] > X_FACTOR_SUBSET_VAL[0]
			&& X_FACTOR_SUBSET_VAL[2] > X_FACTOR_SUBSET_VAL[1],
			"eyeFocal: horiz factor starts at 1 and grows with pitch", "semantics drifted");
	}

	// === Mirrors CameraStateMachine (Phase 1b) ===
	// States: 0=OFF 1=ORBIT 2=EYE (ints in the mirror; the real class
	// uses an enum with these ordinals). Events pre-filtered by the
	// caller: config-disabled events are never submitted, and the
	// governor gates automatic ones.
	static final int S_OFF = 0, S_ORBIT = 1, S_EYE = 2;
	static final int E_ACTIVATE = 0, E_DEACTIVATE = 1, E_TOGGLE_EYE = 2,
		E_COMBAT = 3, E_SCENE_CLICK = 4, E_CUTSCENE = 5, E_CONFLICT = 6,
		E_AUTO_RETURN = 7, E_ACTIVATE_EYE = 8, E_FORCED_EXIT = 9;

	static int nextState(int state, int event)
	{
		switch (state)
		{
			case S_OFF:
				switch (event)
				{
					case E_ACTIVATE: return S_ORBIT;
					case E_ACTIVATE_EYE: return S_EYE;
					default: return S_OFF;
				}
			case S_ORBIT:
				switch (event)
				{
					case E_DEACTIVATE: return S_OFF;
					case E_TOGGLE_EYE: return S_EYE;
					case E_AUTO_RETURN: return S_EYE;
					default: return S_ORBIT;
				}
			case S_EYE:
				switch (event)
				{
					case E_DEACTIVATE: return S_OFF;
					case E_TOGGLE_EYE: return S_ORBIT;
					case E_COMBAT: return S_ORBIT;
					case E_SCENE_CLICK: return S_ORBIT;
					case E_CUTSCENE: return S_ORBIT;
					case E_CONFLICT: return S_ORBIT;
					case E_FORCED_EXIT: return S_ORBIT;
					default: return S_EYE;
				}
			default:
				return S_OFF;
		}
	}

	// Mirror of CameraStateMachine's governor: cooldown after forced
	// stand-downs plus a rolling auto-transition budget. Manual toggles
	// always reset it — the player's explicit gesture wins.
	static final long GOV_COOLDOWN_MS = 5000;
	static final int GOV_BUDGET = 10;
	static final long GOV_BUDGET_WINDOW_MS = 60000;

	static long govCooldownUntil = 0;
	static long[] govRecent = new long[GOV_BUDGET];
	static int govRecentCount = 0;

	static void govReset() { govCooldownUntil = 0; govRecentCount = 0; }

	static boolean govAllowsAuto(long nowMs)
	{
		if (nowMs < govCooldownUntil) return false;
		int inWindow = 0;
		for (int i = 0; i < govRecentCount; i++)
		{
			if (nowMs - govRecent[i] <= GOV_BUDGET_WINDOW_MS) inWindow++;
		}
		return inWindow < GOV_BUDGET;
	}

	static void govNoteAuto(long nowMs)
	{
		if (govRecentCount < GOV_BUDGET) { govRecent[govRecentCount++] = nowMs; return; }
		int oldest = 0;
		for (int i = 1; i < GOV_BUDGET; i++) if (govRecent[i] < govRecent[oldest]) oldest = i;
		govRecent[oldest] = nowMs;
	}

	static void govNoteStandDown(long nowMs) { govCooldownUntil = nowMs + GOV_COOLDOWN_MS; }
	static void govNoteManualToggle() { govReset(); }

	static void testCameraStateMachine()
	{
		int[][] expect = {
			{S_OFF, E_ACTIVATE, S_ORBIT},
			{S_OFF, E_ACTIVATE_EYE, S_EYE},
			{S_OFF, E_FORCED_EXIT, S_OFF},
			{S_OFF, E_TOGGLE_EYE, S_OFF},
			{S_OFF, E_COMBAT, S_OFF},
			{S_OFF, E_DEACTIVATE, S_OFF},
			{S_ORBIT, E_DEACTIVATE, S_OFF},
			{S_ORBIT, E_TOGGLE_EYE, S_EYE},
			{S_ORBIT, E_AUTO_RETURN, S_EYE},
			{S_ORBIT, E_COMBAT, S_ORBIT},
			{S_ORBIT, E_SCENE_CLICK, S_ORBIT},
			{S_ORBIT, E_CUTSCENE, S_ORBIT},
			{S_ORBIT, E_CONFLICT, S_ORBIT},
			{S_ORBIT, E_ACTIVATE, S_ORBIT},
			{S_ORBIT, E_ACTIVATE_EYE, S_ORBIT},
			{S_ORBIT, E_FORCED_EXIT, S_ORBIT},
			{S_EYE, E_DEACTIVATE, S_OFF},
			{S_EYE, E_TOGGLE_EYE, S_ORBIT},
			{S_EYE, E_COMBAT, S_ORBIT},
			{S_EYE, E_SCENE_CLICK, S_ORBIT},
			{S_EYE, E_CUTSCENE, S_ORBIT},
			{S_EYE, E_CONFLICT, S_ORBIT},
			{S_EYE, E_AUTO_RETURN, S_EYE},
			{S_EYE, E_ACTIVATE, S_EYE},
			{S_EYE, E_ACTIVATE_EYE, S_EYE},
			{S_EYE, E_FORCED_EXIT, S_ORBIT},
		};
		for (int[] row : expect)
		{
			int got = nextState(row[0], row[1]);
			ok(got == row[2], "stateMachine: (" + row[0] + "," + row[1] + ")->" + row[2], "got " + got);
		}
		// The toggle key never lands in EYE (ADR-0003 rule 2).
		for (int s = 0; s <= 2; s++)
		{
			ok(nextState(s, E_ACTIVATE) != S_EYE || s == S_EYE,
				"stateMachine: ACTIVATE never enters EYE (from " + s + ")", "violated");
		}

		// Governor: cooldown blocks, expiry unblocks.
		govReset();
		ok(govAllowsAuto(1000), "governor: allows before any stand-down", "blocked");
		govNoteStandDown(1000);
		ok(!govAllowsAuto(1000 + GOV_COOLDOWN_MS - 1), "governor: cooldown blocks", "allowed");
		ok(govAllowsAuto(1000 + GOV_COOLDOWN_MS), "governor: cooldown expires", "blocked");

		// Governor: budget exhausts inside the window, recovers outside.
		govReset();
		for (int i = 0; i < GOV_BUDGET; i++) govNoteAuto(10000 + i);
		ok(!govAllowsAuto(10000 + GOV_BUDGET), "governor: budget exhausted", "allowed");
		ok(govAllowsAuto(10000 + GOV_BUDGET_WINDOW_MS + GOV_BUDGET + 1), "governor: budget window slides", "blocked");

		// Manual toggle always resets.
		govReset();
		govNoteStandDown(5000);
		govNoteManualToggle();
		ok(govAllowsAuto(5001), "governor: manual toggle clears cooldown", "blocked");
	}

	// === Mirrors AutoCameraWriter (Phase 1b) ===
	// One ledger for ALL automated target writes (grill finding #2: two
	// independent auto-writers each read the other's writes as player
	// input and stood down). hijacked(): the target moved away from our
	// last write by more than the threshold => player input => every
	// automated client stands down.
	static final int WRITER_HIJACK_JAU14 = 60; // same value driveFaceTurn used

	static boolean writerHijacked(int currentTarget, int lastWritten, boolean hasWritten)
	{
		return hasWritten
			&& circularDiff(currentTarget, lastWritten, JAU14_FULL_CIRCLE) > WRITER_HIJACK_JAU14;
	}

	// Rate-limited step toward a goal on the JAU14 circle, short way.
	static int writerStepToward(int current, int goal, double ratePerSec, double deltaSec)
	{
		int diff = signedCircularDiff(goal, current, JAU14_FULL_CIRCLE);
		if (diff == 0) return current;
		int step = (int) Math.min(Math.abs(diff),
			Math.max(1, Math.round(ratePerSec * deltaSec)));
		return Math.floorMod(current + (diff > 0 ? step : -step), JAU14_FULL_CIRCLE);
	}

	static void testAutoCameraWriter()
	{
		// Hijack detection against the unified ledger.
		ok(!writerHijacked(100, 100, true), "writer: exact match not hijacked", "");
		ok(!writerHijacked(100, 100 + WRITER_HIJACK_JAU14, true), "writer: at threshold not hijacked", "");
		ok(writerHijacked(100, 100 + WRITER_HIJACK_JAU14 + 1, true), "writer: past threshold hijacked", "");
		ok(!writerHijacked(9999, 0, false), "writer: never hijacked before first write", "");
		// Wrap-around: 16380 vs 10 is 14 apart, not 16370.
		ok(!writerHijacked(16380, 10, true), "writer: hijack respects wraparound", "");

		// Steps take the short way and clamp to the remaining distance.
		ok(writerStepToward(0, 100, 1000, 0.05) == 50, "writer: rate-limited step",
			"got " + writerStepToward(0, 100, 1000, 0.05));
		ok(writerStepToward(0, 30, 1000, 1.0) == 30, "writer: step clamps at goal",
			"got " + writerStepToward(0, 30, 1000, 1.0));
		ok(writerStepToward(10, 16380, 1000, 0.01) == 0, "writer: step wraps the short way",
			"got " + writerStepToward(10, 16380, 1000, 0.01));
		ok(writerStepToward(5, 5, 1000, 1.0) == 5, "writer: no-op at goal", "");

		// KEY invariant (grill finding #2): a value the writer itself
		// wrote is never read as a hijack, whichever client asked.
		int written = writerStepToward(0, 500, 3000, 0.016);
		ok(!writerHijacked(written, written, true),
			"writer: own write never reads as player input", "");
	}

	// === Mirrors OrbitGuard (Phase 1b) ===
	// Hysteresis ladder phases: 0=CLEAR 1=PULLING(zoom in) 2=PITCHING
	// (ease pitch up) 3=EASING(back out). Verdict per frame: CLEAR,
	// OBSTRUCTED, or NO_VERDICT (validity guards failed — hold
	// everything, never act blind). Streaks maintained by the caller:
	// reset on the opposite verdict, frozen on NO_VERDICT.
	static final int G_CLEAR = 0, G_PULLING = 1, G_PITCHING = 2, G_EASING = 3;
	static final int V_CLEAR = 0, V_OBSTRUCTED = 1, V_NO_VERDICT = 2;
	// Retamed after the sixth in-client session (guard cycled on a
	// several-second period and fought the player): 8/30 -> 30/90, and
	// PITCHING is now gated behind pitchAllowed (config, off by default).
	static final int GUARD_CONFIRM_FRAMES = 30;
	static final int GUARD_RELEASE_FRAMES = 90;

	static int nextGuardPhase(int phase, int verdict, int obstructedStreak,
		int clearStreak, boolean zoomAtMax, boolean easedOut, boolean pitchAllowed)
	{
		if (verdict == V_NO_VERDICT) return phase;
		switch (phase)
		{
			case G_CLEAR:
				return (verdict == V_OBSTRUCTED && obstructedStreak >= GUARD_CONFIRM_FRAMES)
					? G_PULLING : G_CLEAR;
			case G_PULLING:
				if (verdict == V_CLEAR && clearStreak >= GUARD_RELEASE_FRAMES) return G_EASING;
				if (verdict == V_OBSTRUCTED && zoomAtMax && pitchAllowed
					&& obstructedStreak >= GUARD_CONFIRM_FRAMES)
					return G_PITCHING;
				return G_PULLING;
			case G_PITCHING:
				return (verdict == V_CLEAR && clearStreak >= GUARD_RELEASE_FRAMES)
					? G_EASING : G_PITCHING;
			case G_EASING:
				if (verdict == V_OBSTRUCTED && obstructedStreak >= GUARD_CONFIRM_FRAMES)
					return G_PULLING;
				return easedOut ? G_CLEAR : G_EASING;
			default:
				return G_CLEAR;
		}
	}

	static void testOrbitGuardLadder()
	{
		// CLEAR holds until the obstructed streak confirms.
		ok(nextGuardPhase(G_CLEAR, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES - 1, 0, false, false, true) == G_CLEAR,
			"guard: below confirm stays CLEAR", "");
		ok(nextGuardPhase(G_CLEAR, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, false, false, true) == G_PULLING,
			"guard: confirm streak enters PULLING", "");
		// PULLING escalates only at max zoom, re-confirmed, AND allowed.
		ok(nextGuardPhase(G_PULLING, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, false, false, true) == G_PULLING,
			"guard: PULLING holds while zoom has headroom", "");
		ok(nextGuardPhase(G_PULLING, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, true, false, true) == G_PITCHING,
			"guard: PULLING escalates to PITCHING at max zoom (assist on)", "");
		ok(nextGuardPhase(G_PULLING, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, true, false, false) == G_PULLING,
			"guard: pitch assist OFF never escalates past PULLING", "");
		ok(nextGuardPhase(G_PULLING, V_CLEAR, 0, GUARD_RELEASE_FRAMES, false, false, true) == G_EASING,
			"guard: PULLING releases to EASING when clear", "");
		// PITCHING releases only on a sustained clear.
		ok(nextGuardPhase(G_PITCHING, V_OBSTRUCTED, 99, 0, true, false, true) == G_PITCHING,
			"guard: PITCHING holds while obstructed", "");
		ok(nextGuardPhase(G_PITCHING, V_CLEAR, 0, GUARD_RELEASE_FRAMES, true, false, true) == G_EASING,
			"guard: PITCHING releases to EASING", "");
		// EASING completes, or re-enters PULLING on re-obstruction.
		ok(nextGuardPhase(G_EASING, V_CLEAR, 0, 99, false, true, true) == G_CLEAR,
			"guard: EASING completes to CLEAR", "");
		ok(nextGuardPhase(G_EASING, V_CLEAR, 0, 99, false, false, true) == G_EASING,
			"guard: EASING holds until eased out", "");
		ok(nextGuardPhase(G_EASING, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, false, false, true) == G_PULLING,
			"guard: EASING re-enters PULLING on re-obstruction", "");
		// NO_VERDICT freezes every phase (grill finding #7).
		for (int p = G_CLEAR; p <= G_EASING; p++)
		{
			ok(nextGuardPhase(p, V_NO_VERDICT, 99, 99, true, true, true) == p,
				"guard: NO_VERDICT freezes phase " + p, "moved");
		}
		// Oscillation resistance: one clear frame inside PULLING does not release.
		ok(nextGuardPhase(G_PULLING, V_CLEAR, 0, 1, false, false, true) == G_PULLING,
			"guard: single clear frame does not release", "");
		// Retamed windows are actually slower (regression lock on the
		// sixth-session fix: 8/30 cycled visibly).
		ok(GUARD_CONFIRM_FRAMES >= 30 && GUARD_RELEASE_FRAMES >= 90,
			"guard: windows keep the sixth-session taming", "windows shrank");
	}

	// === Mirrors FirstPersonOverlay own-hitsplat fade (Phase 1c) ===
	static double hitsplatAlpha(long ageMs, long lifeMs)
	{
		if (ageMs < 0 || ageMs >= lifeMs) return 0;
		double t = ageMs / (double) lifeMs;
		return t <= 0.55 ? 1.0 : (1.0 - t) / 0.45;
	}

	static int hitsplatRise(long ageMs, long lifeMs, int risePx)
	{
		if (ageMs < 0 || ageMs >= lifeMs) return risePx;
		return (int) Math.round(risePx * (ageMs / (double) lifeMs));
	}

	static void testOwnHitsplatFade()
	{
		ok(hitsplatAlpha(0, 1100) == 1.0, "hitsplat: opaque at birth", "got " + hitsplatAlpha(0, 1100));
		ok(hitsplatAlpha(550, 1100) == 1.0, "hitsplat: still opaque at 50% life", "got " + hitsplatAlpha(550, 1100));
		double late = hitsplatAlpha(990, 1100); // t=0.9 -> (1-0.9)/0.45 ≈ 0.222
		ok(Math.abs(late - 0.2222) < 0.01, "hitsplat: fading late in life", "got " + late);
		ok(hitsplatAlpha(1100, 1100) == 0, "hitsplat: gone at end of life", "");
		ok(hitsplatAlpha(-5, 1100) == 0, "hitsplat: future timestamps draw nothing", "");
		// Alpha never negative, monotonically non-increasing over life.
		double prev = 2;
		boolean monotone = true;
		for (long a = 0; a < 1100; a += 25)
		{
			double v = hitsplatAlpha(a, 1100);
			if (v < 0 || v > prev) { monotone = false; break; }
			prev = v;
		}
		ok(monotone, "hitsplat: alpha monotonically fades, never negative", "");
		// Rise: starts at 0, ends at full.
		ok(hitsplatRise(0, 1100, 26) == 0, "hitsplat: no rise at birth", "");
		ok(hitsplatRise(550, 1100, 26) == 13, "hitsplat: half-risen mid-life", "got " + hitsplatRise(550, 1100, 26));
		ok(hitsplatRise(1100, 1100, 26) == 26, "hitsplat: full rise at end", "");
	}

	// === Mirrors FirstPersonPlugin.combatClosenessFor (Phase 1c) ===
	// Taller opponent => farther camera. 200 = humanoid reference (same
	// constant as the eye driver's height); 0.8 zoom-units per
	// height-unit is the first-guess scale, [FPV]-logged for calibration.
	static int combatClosenessFor(int base, boolean auto, int targetLogicalHeight)
	{
		int v = base;
		if (auto && targetLogicalHeight > 0)
		{
			v = base - (int) Math.round((targetLogicalHeight - 200) * 0.8);
		}
		return Math.max(512, Math.min(v, 1207));
	}

	static void testCombatCloseness()
	{
		ok(combatClosenessFor(1052, false, 999) == 1052, "combatZoom: auto off returns base", "");
		ok(combatClosenessFor(1052, true, 200) == 1052, "combatZoom: reference height unchanged", "");
		ok(combatClosenessFor(1052, true, 0) == 1052, "combatZoom: unknown height (0) returns base", "");
		ok(combatClosenessFor(1052, true, 400) == 1052 - 160, "combatZoom: taller target zooms out",
			"got " + combatClosenessFor(1052, true, 400));
		ok(combatClosenessFor(1052, true, 150) == 1052 + 40, "combatZoom: shorter target zooms in slightly",
			"got " + combatClosenessFor(1052, true, 150));
		ok(combatClosenessFor(1052, true, 5000) == 512, "combatZoom: clamps at vanilla floor", "");
		ok(combatClosenessFor(1207, true, 10) == 1207, "combatZoom: clamps at plateau cap", "");
		// The operator's measured sweet spot survives as the default's
		// output for a goblin-scale opponent (within one ease step).
		int goblin = combatClosenessFor(1052, true, 190);
		ok(Math.abs(goblin - 1052) <= 14, "combatZoom: goblin-scale stays near 1052", "got " + goblin);
	}

	// === Mirrors FirstPersonLookHandler.arrowAxis (Phase 1c) ===
	// First-person convention: left = yaw+ (CCW = view turns left),
	// up = pitch- (toward the near-horizon floor = looking up). The
	// engine's native arrows are orbit controls and read backwards.
	static int arrowAxis(boolean negative, boolean positive)
	{
		if (negative == positive) return 0;
		return positive ? 1 : -1;
	}

	static void testArrowKeyMapping()
	{
		ok(arrowAxis(false, false) == 0, "arrows: none held = no turn", "");
		ok(arrowAxis(true, true) == 0, "arrows: both held cancel", "");
		ok(arrowAxis(false, true) == 1, "arrows: positive side", "");
		ok(arrowAxis(true, false) == -1, "arrows: negative side", "");
		// Convention lock: yawAxis = arrowAxis(right, LEFT) so LEFT gives
		// +1, and yaw+ is CCW (yaw 0=N, increasing N->W) — facing north,
		// +yaw faces WEST, which IS the view turning left. Regression
		// ties the mapping to the verified compass convention.
		int yawAxisWithLeftHeld = arrowAxis(false, true);
		int newFacing = Math.floorMod(0 + yawAxisWithLeftHeld * 4096, JAU14_FULL_CIRCLE);
		ok(Math.abs(bearingDegrees(newFacing) - 270.0) < 1e-9,
			"arrows: LEFT from north faces west (bearing 270) = view turned left",
			"got bearing " + bearingDegrees(newFacing));
		// pitchAxis = arrowAxis(up, DOWN): DOWN gives +1 = pitch increase
		// = camera climbs = looking down. UP gives -1 = toward the flat
		// near-horizon = looking up.
		ok(arrowAxis(true, false) == -1, "arrows: UP means pitch decrease (look up)", "");
	}

	public static void main(String[] args)
	{
		buildTables();
		testTables();
		testYawToDirection();
		testAllOctantsAgainstRotationFormula();
		testOctantTableVsDirection();
		testOldBugVsFix();
		testOctantOfAllJau14Values();
		testCircularDiff();
		testOverrideDetectorRegression();
		testAxisNorm();
		testNearPlaneMargin();
		testEyeHeightEstimate();
		testDeltaTimeLookRotation();
		testRenderCallbackDecisionTable();
		testArrowKeyTurnRateGrounding();
		testCompassMath();
		testLookYawDirection();
		testActionLabelFilter();
		testFaceOpponentYaw();
		testEyeFocalPoint();
		testCameraStateMachine();
		testAutoCameraWriter();
		testOrbitGuardLadder();
		testOwnHitsplatFade();
		testCombatCloseness();
		testArrowKeyMapping();
		summary();
	}

	// ====================================================================
	// 1. Table generation
	// ====================================================================
	static void buildTables()
	{
		for (int i = 0; i < 2048; i++)
		{
			SINE[i] = (int) (Math.sin(i * PERSPECTIVE_UNIT) * 65536);
			COSINE[i] = (int) (Math.cos(i * PERSPECTIVE_UNIT) * 65536);
		}
	}

	static void testTables()
	{
		ok(SINE[0] == 0, "SINE[0]==0", "got " + SINE[0]);
		ok(COSINE[0] == 65536, "COSINE[0]==65536", "got " + COSINE[0]);
		// 512 units = quarter circle: SINE[512] should be max, COSINE[512] ~0
		ok(SINE[512] > 65530, "SINE[512] near max (quarter circle)", "got " + SINE[512]);
		ok(Math.abs(COSINE[512]) < 10, "COSINE[512] near 0 (quarter circle)", "got " + COSINE[512]);
	}

	// ====================================================================
	// 2. Yaw 0 = NORTH. Same YawCheck.java-style derivation as before —
	// the vectors it produced were always right, only the compass label
	// attached to (0,+1) was flipped. dy=+1 is north per
	// WorldArea#canTravelInDirection (see convention block up top).
	// ====================================================================
	static void testYawToDirection()
	{
		// At yaw 0: yawSin=0, yawCos=65536
		// x1 = dx*65536 + dy*0 = dx*65536
		// y1 = dy*65536 - dx*0 = dy*65536
		// Forward needs x1==0 (dx==0) and y1>0 (dy==+1) -> NORTH
		long yawSin = SINE[0];
		long yawCos = COSINE[0];
		ok(yawSin == 0, "yaw0 sin==0", "got " + yawSin);
		long forwardX1 = 0 * yawCos + 1 * yawSin; // dx=0, dy=1
		long forwardY1 = 1 * yawCos - 0 * yawSin;
		ok(forwardX1 == 0 && forwardY1 > 0, "yaw0 forward is dy=+1 (north)", "x1=" + forwardX1 + " y1=" + forwardY1);

		// yaw 1024 (2048-space) = 180 degrees: forward should be dy=-1 (south)
		long s_sin = SINE[1024], s_cos = COSINE[1024];
		long sx1 = 0 * s_cos + (-1) * s_sin;
		long sy1 = (-1) * s_cos - 0 * s_sin;
		ok(Math.abs(sx1) < 1000 && sy1 > 0, "yaw1024 forward is dy=-1 (south)", "x1=" + sx1 + " y1=" + sy1);
	}

	// ====================================================================
	// 3. Octant table dx/dy at the four cardinal camera yaws, using the
	// CAMERA convention (0=N, 512=W, 1024=S, 1536=E, counterclockwise).
	// NOT Direction.java's ranges — those are entity orientation, whose
	// zero faces south. A previous revision of this test asserted the
	// same four vectors under swapped N/S labels and "passed" anyway;
	// labels now match the derivation in section 2b below.
	// ====================================================================
	static void testOctantTableVsDirection()
	{
		int oct = octantOfOrientation(CAMERA_NORTH_ORIENT);
		ok(OCTANT_DY[oct] == 1 && OCTANT_DX[oct] == 0, "octant0 is north (dy=+1,dx=0)", "oct=" + oct + " dx=" + OCTANT_DX[oct] + " dy=" + OCTANT_DY[oct]);

		int southOct = octantOfOrientation(CAMERA_SOUTH_ORIENT);
		ok(OCTANT_DY[southOct] == -1 && OCTANT_DX[southOct] == 0, "south octant is dy=-1,dx=0", "oct=" + southOct + " dx=" + OCTANT_DX[southOct] + " dy=" + OCTANT_DY[southOct]);

		int eastOct = octantOfOrientation(CAMERA_EAST_ORIENT);
		ok(OCTANT_DX[eastOct] == 1 && OCTANT_DY[eastOct] == 0, "east octant is dx=+1,dy=0", "oct=" + eastOct + " dx=" + OCTANT_DX[eastOct] + " dy=" + OCTANT_DY[eastOct]);

		int westOct = octantOfOrientation(CAMERA_WEST_ORIENT);
		ok(OCTANT_DX[westOct] == -1 && OCTANT_DY[westOct] == 0, "west octant is dx=-1,dy=0", "oct=" + westOct + " dx=" + OCTANT_DX[westOct] + " dy=" + OCTANT_DY[westOct]);
	}

	// ====================================================================
	// 2b. Full 8-octant derivation from the real rotation formula.
	// For each octant's center yaw, the exact forward vector is
	// (-sin theta, cos theta) (from maximizing depth y1 = y*cos - x*sin
	// in localToCanvasCpu). Its dominant-axis quantization must equal
	// the OCTANT_DX/OCTANT_DY entry. This ties every table entry
	// directly to the projection formula, no compass labels involved,
	// so a future label mix-up can't silently pass again.
	// ====================================================================
	static void testAllOctantsAgainstRotationFormula()
	{
		for (int k = 0; k < 8; k++)
		{
			double theta = k * (Math.PI / 4.0); // octant center, radians
			double fx = -Math.sin(theta);
			double fy = Math.cos(theta);
			// Quantize each axis: anything within 22.5 degrees of an axis
			// is 0 on the other axis; diagonal octants get both = ±1.
			int qx = Math.abs(fx) < 0.5 ? 0 : (int) Math.signum(fx);
			int qy = Math.abs(fy) < 0.5 ? 0 : (int) Math.signum(fy);
			ok(qx == OCTANT_DX[k] && qy == OCTANT_DY[k],
				"octant " + k + " table entry matches rotation-formula forward vector",
				"derived (" + qx + "," + qy + ") table (" + OCTANT_DX[k] + "," + OCTANT_DY[k] + ")");
		}
	}

	// ====================================================================
	// 4. THE REGRESSION TEST: old buggy JAU14 handling vs the fix.
	// Proves, by execution, that the bug was real and the fix works.
	// ====================================================================
	static void testOldBugVsFix()
	{
		// A camera facing due north in reality is at JAU14 yaw 0 (or
		// very close to it, mid-range of the NORTH octant). The OLD
		// buggy code should get this one RIGHT (small-input coincidence)...
		ok(octantOfJau14_OLD_BUGGY(0) == 0, "OLD buggy formula happens to be right at yaw=0", "oct=" + octantOfJau14_OLD_BUGGY(0));
		ok(octantOfJau14_FIXED(0) == 0, "FIXED formula right at yaw=0", "oct=" + octantOfJau14_FIXED(0));

		// ...but a camera facing due WEST in reality sits at JAU14 yaw
		// ~4096 (2048 orientation-units * 8 = west's centre, 512*8).
		// The OLD buggy code divides this real, valid JAU14 value
		// straight by 256, producing a wildly wrong, essentially
		// arbitrary octant, cycling through all 8 multiple times as
		// yaw sweeps its real 0-16383 range.
		int realWestJau14 = 512 * JAU14_TO_ORIENTATION_SCALE; // 4096
		int oldResult = octantOfJau14_OLD_BUGGY(realWestJau14);
		int fixedResult = octantOfJau14_FIXED(realWestJau14);
		ok(fixedResult == 2, "FIXED formula: real west JAU14 (4096) correctly resolves to octant 2 (west)", "got " + fixedResult);
		ok(oldResult != 2, "OLD buggy formula: same real west JAU14 input resolves to the WRONG octant, proving the bug existed", "old formula returned oct=" + oldResult + " for a real west-facing camera, should be 2");

		// Cycling proof: the old formula wraps through all 8 octants
		// roughly every 2048 JAU14 units, i.e. 8 times per real 16384-unit
		// revolution. Confirm that directly: octant at JAU14 0 and at
		// JAU14 2048 (only 1/8 of a real revolution later) should be
		// identical under the OLD buggy formula (proving it never even
		// sees most of the real circle before wrapping), while under the
		// FIXED formula they should differ (correctly recognising this
		// as a real, distinct 1/8-revolution turn).
		ok(octantOfJau14_OLD_BUGGY(0) == octantOfJau14_OLD_BUGGY(2048),
			"OLD buggy formula: wrongly treats yaw=0 and yaw=2048 (1/8 of a real revolution apart) as the same octant",
			"oct(0)=" + octantOfJau14_OLD_BUGGY(0) + " oct(2048)=" + octantOfJau14_OLD_BUGGY(2048));
		ok(octantOfJau14_FIXED(0) != octantOfJau14_FIXED(2048),
			"FIXED formula: correctly treats yaw=0 and yaw=2048 as different octants",
			"oct(0)=" + octantOfJau14_FIXED(0) + " oct(2048)=" + octantOfJau14_FIXED(2048));
	}

	// ====================================================================
	// 5. octantOfJau14_FIXED covers the full real 0-16383 JAU14 range
	// cleanly, and is periodic over one real revolution (16384), not
	// the old, wrong 2048.
	// ====================================================================
	static void testOctantOfAllJau14Values()
	{
		boolean allInRange = true;
		for (int yaw = 0; yaw < JAU14_FULL_CIRCLE; yaw += 7) // step by 7, full range is large
		{
			int o = octantOfJau14_FIXED(yaw);
			if (o < 0 || o > 7) { allInRange = false; break; }
		}
		ok(allInRange, "octantOfJau14_FIXED() in range [0,7] across the full JAU14 range", "out-of-range value found");

		boolean stable = true;
		for (int yaw = 0; yaw < JAU14_FULL_CIRCLE; yaw += 7)
		{
			if (octantOfJau14_FIXED(yaw) != octantOfJau14_FIXED(yaw + JAU14_FULL_CIRCLE)) { stable = false; break; }
		}
		ok(stable, "octantOfJau14_FIXED() periodic over one real 16384-unit revolution", "instability detected");

		// Exactly 8 distinct octant values should appear across a full sweep
		java.util.Set<Integer> seen = new java.util.HashSet<>();
		for (int yaw = 0; yaw < JAU14_FULL_CIRCLE; yaw++)
		{
			seen.add(octantOfJau14_FIXED(yaw));
		}
		ok(seen.size() == 8, "octantOfJau14_FIXED() visits all 8 octants exactly once per real revolution", "saw " + seen.size() + " distinct octants");
	}

	// ====================================================================
	// 6. circularDiff, generic behaviour (unchanged, was never buggy)
	// ====================================================================
	static void testCircularDiff()
	{
		ok(circularDiff(0, 0, 2048) == 0, "circularDiff same yaw == 0", "");
		ok(circularDiff(0, 1024, 2048) == 1024, "circularDiff half circle == 1024", "got " + circularDiff(0, 1024, 2048));
		ok(circularDiff(10, 2038, 2048) == 20, "circularDiff wraps correctly (10 vs 2038 == 20)", "got " + circularDiff(10, 2038, 2048));
		ok(circularDiff(100, 200, 2048) == 100, "circularDiff simple distance", "got " + circularDiff(100, 200, 2048));
		ok(circularDiff(0, 2047, 2048) == 1, "circularDiff 0 vs 2047 == 1 (adjacent across wrap)", "got " + circularDiff(0, 2047, 2048));
	}

	// ====================================================================
	// 7. THE OTHER REGRESSION TEST: FirstPersonPlugin's override-detector,
	// old buggy comparison vs the fix, at real JAU14 thresholds (800/400,
	// not the old wrong 100/50).
	// ====================================================================
	static void testOverrideDetectorRegression()
	{
		int OLD_WRONG_THRESHOLD = 100;
		int OLD_WRONG_RANGE = 2048;
		int FIXED_THRESHOLD = 800;
		int FIXED_RANGE = JAU14_FULL_CIRCLE;

		// Scenario: camera is NOT being overridden. Actual yaw has simply
		// converged very close to target, a completely normal frame.
		// Both are real JAU14 values, mid-circle, 10 units apart (a tiny,
		// unremarkable difference).
		int actual = 10000;
		int target = 10010;

		// OLD buggy code shrank target by /8 before comparing, corrupting
		// a real, valid JAU14 target into a value in the wrong space
		// entirely, then compared it against the untouched, full-range
		// actual using a 2048 modulus.
		int oldTargetScaledWrong = target / 8; // 1251
		int oldDiff = circularDiff(actual, oldTargetScaledWrong, OLD_WRONG_RANGE);
		boolean oldWouldFalselyTrigger = oldDiff > OLD_WRONG_THRESHOLD;
		ok(oldWouldFalselyTrigger, "OLD buggy override-detector: falsely flags a normal, non-overridden frame as an override", "actual=" + actual + " wrongly-scaled target=" + oldTargetScaledWrong + " diff=" + oldDiff + " (threshold " + OLD_WRONG_THRESHOLD + ")");

		// FIXED code compares both values directly, same space, no scaling.
		int fixedDiff = circularDiff(actual, target, FIXED_RANGE);
		boolean fixedCorrectlyStaysQuiet = fixedDiff <= FIXED_THRESHOLD;
		ok(fixedCorrectlyStaysQuiet, "FIXED override-detector: correctly recognises this as normal convergence, not an override", "actual=" + actual + " target=" + target + " diff=" + fixedDiff + " (threshold " + FIXED_THRESHOLD + ")");

		// Sanity: the fixed threshold still catches a REAL large divergence
		// (e.g. a cutscene has actually snapped the camera far from target).
		int realOverrideActual = 2000;
		int realOverrideTarget = 10000; // ~200 degrees apart, a real cutscene-scale jump
		int realDiff = circularDiff(realOverrideActual, realOverrideTarget, FIXED_RANGE);
		ok(realDiff > FIXED_THRESHOLD, "FIXED override-detector: still correctly catches a genuinely large divergence", "diff=" + realDiff + " (threshold " + FIXED_THRESHOLD + ")");
	}

	// ====================================================================
	// 8. axisNorm (FirstPersonLookHandler deadzone/sensitivity)
	// ====================================================================
	static void testAxisNorm()
	{
		ok(axisNorm(0, 12, 220) == 0.0, "axisNorm at centre == 0", "");
		ok(axisNorm(12, 12, 220) == 0.0, "axisNorm at exact deadzone edge == 0", "");
		ok(axisNorm(13, 12, 220) > 0.0, "axisNorm just past deadzone > 0", "got " + axisNorm(13, 12, 220));
		ok(axisNorm(220, 12, 220) == 1.0, "axisNorm at max radius == 1.0", "got " + axisNorm(220, 12, 220));
		ok(axisNorm(500, 12, 220) == 1.0, "axisNorm beyond max radius clamps to 1.0", "got " + axisNorm(500, 12, 220));
		ok(axisNorm(-13, 12, 220) < 0.0, "axisNorm negative direction < 0", "got " + axisNorm(-13, 12, 220));
		ok(axisNorm(-220, 12, 220) == -1.0, "axisNorm negative max == -1.0", "got " + axisNorm(-220, 12, 220));
		// Response curve: half deflection turns at t^1.6 ≈ 0.33, not 0.5 —
		// fine control in the middle, full speed only at the edge.
		int mid = (12 + 220) / 2;
		double midNorm = axisNorm(mid, 12, 220);
		double expectedMid = Math.pow(0.5, RESPONSE_CURVE_EXPONENT);
		ok(Math.abs(midNorm - expectedMid) < 0.01, "axisNorm curve: midpoint ≈ 0.33 (finer mid-range control)", "got " + midNorm + " expected " + expectedMid);
		ok(midNorm < 0.5, "axisNorm curve: midpoint is gentler than linear", "got " + midNorm);
		// Monotonic: more deflection never turns slower.
		boolean monotonic = true;
		double prev = 0;
		for (int off = 12; off <= 220; off++)
		{
			double v = axisNorm(off, 12, 220);
			if (v < prev) { monotonic = false; break; }
			prev = v;
		}
		ok(monotonic, "axisNorm curve: strictly non-decreasing across the whole range", "");
		ok(axisNorm(1, 0, 100) > 0.0, "axisNorm with zero deadzone responds immediately", "");
	}

	// ====================================================================
	// 9. Near-plane margin math (FirstPersonOverlay distance debug)
	// Unaffected by the JAU14 fix, this uses XYZ position, not angles.
	// ====================================================================
	static void testNearPlaneMargin()
	{
		float dxUnits = 64f;
		float dyUnits = 0f;
		float dzUnits = 0f;
		double dist = Math.sqrt(dxUnits * dxUnits + dyUnits * dyUnits + dzUnits * dzUnits);
		double margin = dist - GPU_NEAR_PLANE;
		ok(dist == 64.0, "distance formula: 64-unit displacement -> dist=64", "got " + dist);
		ok(Math.abs(margin - 14.0) < 0.001, "margin = dist - NEAR_PLANE = 64 - 50 = 14", "got " + margin);
		ok(margin > 0, "64-unit displacement is clear of near-plane (green)", "margin=" + margin);
		double insideDist = 49.0;
		ok(insideDist - GPU_NEAR_PLANE < 0, "49-unit displacement is inside near-plane (red)", "margin=" + (insideDist - GPU_NEAR_PLANE));
		double tiles = dist / LOCAL_TILE_SIZE;
		ok(Math.abs(tiles - 0.5) < 0.001, "64 local units = 0.5 tiles", "got " + tiles);
	}

	// ====================================================================
	// 10. Eye-height estimate (unaffected by the JAU14 fix)
	// ====================================================================
	static void testEyeHeightEstimate()
	{
		float eyeFraction = 0.9f;
		int logicalHeight = 200;
		int eyeOffset = Math.round(logicalHeight * eyeFraction);
		ok(eyeOffset == 180, "0.9f * 200 = 180 local units", "got " + eyeOffset);
		double eyeTiles = eyeOffset / (double) LOCAL_TILE_SIZE;
		ok(Math.abs(eyeTiles - 1.40625) < 0.001, "180 local units ≈ 1.41 tiles height", "got " + eyeTiles);
		ok(eyeOffset > 0, "eye height offset is positive", "");
		ok(eyeOffset < logicalHeight, "eye height is below top of model", "");
	}

	// ====================================================================
	// 11. Delta-time-based look rotation: proves framerate-independence.
	// Mirrors FirstPersonLookHandler's real formula:
	//   maxJau14ThisTick = sensitivity/10.0 * MAX_JAU14_PER_SECOND * deltaSeconds
	// The whole point of the fix: total rotation over a fixed wall-clock
	// duration should be the same regardless of how many frames it was
	// split across.
	// ====================================================================
	static void testDeltaTimeLookRotation()
	{
		double maxJau14PerSecond = 8192.0;
		int sensitivity = 10; // max
		double yawNorm = 1.0; // full deflection

		// Scenario A: one big 1-second frame (unrealistic, but a clean check)
		double oneFrameDelta = sensitivity / 10.0 * maxJau14PerSecond * 1.0;
		int oneFrameJau14 = (int) Math.round(yawNorm * oneFrameDelta);

		// Scenario B: 50 frames of 20ms each, same 1 second of wall-clock time
		int accumulated = 0;
		for (int i = 0; i < 50; i++)
		{
			double perFrameDelta = sensitivity / 10.0 * maxJau14PerSecond * 0.02;
			accumulated += (int) Math.round(yawNorm * perFrameDelta);
		}

		// Scenario C: 144 frames over 1 second (~6.94ms each), a high refresh rate
		int accumulatedHighFps = 0;
		for (int i = 0; i < 144; i++)
		{
			double perFrameDelta = sensitivity / 10.0 * maxJau14PerSecond * (1.0 / 144.0);
			accumulatedHighFps += (int) Math.round(yawNorm * perFrameDelta);
		}

		// All three should land close to each other. Some difference is
		// expected and fine: Math.round() is applied once per frame, so
		// more frames means more individual rounding operations, a small
		// quantization effect, not the bug this test exists to catch.
		// Bounded: each frame reads a fresh getCameraYawTarget(), so this
		// can't compound into unbounded drift, worst case is roughly one
		// frame's worth of rounding error sitting in the total. At 144fps
		// that's under 60 JAU14 units (~1.3 degrees) out of 8192 total,
		// under 1%, well below anything perceptible. Tolerance set at 100
		// units (~2.2 degrees, ~1.2% of total) to cleanly separate this
		// known, harmless quantization noise from the actual bug this
		// test is guarding against, which was an 8x difference (roughly
		// 900 degrees/sec vs 52 degrees/sec, not a 1-2 degree wobble).
		int tolerance = 100;
		ok(Math.abs(oneFrameJau14 - accumulated) <= tolerance, "delta-time rotation: 1 big frame ≈ 50 small frames over the same 1 second (within expected rounding noise)", "one-frame=" + oneFrameJau14 + " fifty-frames=" + accumulated + " diff=" + Math.abs(oneFrameJau14 - accumulated));
		ok(Math.abs(oneFrameJau14 - accumulatedHighFps) <= tolerance, "delta-time rotation: 1 big frame ≈ 144 small frames over the same 1 second (proves 144fps doesn't turn 8x faster than 50fps, small rounding noise is expected and fine)", "one-frame=" + oneFrameJau14 + " 144fps-total=" + accumulatedHighFps + " diff=" + Math.abs(oneFrameJau14 - accumulatedHighFps));
		ok(Math.abs(accumulated - accumulatedHighFps) <= tolerance, "delta-time rotation: 50fps total ≈ 144fps total over the same 1 second, framerate-independent within rounding noise", "fifty-frames=" + accumulated + " 144fps-total=" + accumulatedHighFps + " diff=" + Math.abs(accumulated - accumulatedHighFps));

		// And confirm the actual real-world rate this produces at max
		// sensitivity: 8192 JAU14/sec = exactly 180 degrees/sec.
		double degreesPerSecondAtMax = maxJau14PerSecond / JAU14_FULL_CIRCLE * 360.0;
		ok(Math.abs(degreesPerSecondAtMax - 180.0) < 0.01, "max sensitivity full-deflection rate is 180 degrees/sec as documented", "got " + degreesPerSecondAtMax);
	}

	// ====================================================================
	// 12. FirstPersonRenderCallback's decision table. Mirrors the real,
	// pure shouldDraw() static method exactly (copied here rather than
	// imported, since this file has zero RuneLite dependencies and that
	// method has none either, so a plain copy stays in sync easily and
	// keeps this test file standalone). Every one of the 16 combinations
	// of the 4 boolean inputs is checked, not just a few representative
	// cases, given this gates something visually significant.
	// ====================================================================
	// 3 inputs now, not 4: the cameraOverridden input was removed after
	// the second in-client session — coupling model-hiding to the
	// override detector made the player model flash into view on any
	// transient detector wobble (combat nudges, pitch pinned at its
	// clamp). Hiding is unconditional while active+enabled.
	// Phase 1b: gains inTheWay — own-model hiding is FORCED in EYE and in a
	// reach, regardless of the config: at the eyes you'd be looking at the
	// inside of your own head, and in a reach you'd stand before the target.
	static boolean renderCallbackShouldDraw(boolean pluginActive, boolean hideOwnModelEnabled,
		boolean isLocalPlayerRenderable, boolean inTheWay)
	{
		if (!pluginActive || !isLocalPlayerRenderable)
		{
			return true;
		}
		if (inTheWay)
		{
			return false;
		}
		return !hideOwnModelEnabled;
	}

	static void testRenderCallbackDecisionTable()
	{
		// Spot checks on the named behaviors.
		ok(!renderCallbackShouldDraw(true, true, true, false), "hides local player when active+enabled (ORBIT)", "");
		ok(!renderCallbackShouldDraw(true, false, true, true), "EYE forces hide even with hideOwnModel off", "");
		ok(renderCallbackShouldDraw(false, true, true, true), "plugin inactive: always draws, even 'in' EYE", "");
		ok(renderCallbackShouldDraw(true, false, true, false), "ORBIT + hideOwnModel off: draws", "");
		ok(renderCallbackShouldDraw(true, true, false, true), "not the local player: always draws", "");

		// Full exhaustive sweep, 32 combinations (4 real inputs + one
		// spare bit exercising both parities). Hidden iff: active AND
		// local AND (config OR eye).
		int hideCount = 0;
		for (int i = 0; i < 32; i++)
		{
			boolean a = (i & 1) != 0;
			boolean cfg = (i & 2) != 0;
			boolean loc = (i & 4) != 0;
			boolean eye = (i & 8) != 0;
			boolean draw = renderCallbackShouldDraw(a, cfg, loc, eye);
			boolean expectHide = a && loc && (cfg || eye);
			ok(draw == !expectHide,
				"renderCallback combo " + i + " (a=" + a + " cfg=" + cfg + " loc=" + loc + " eye=" + eye + ")",
				"draw=" + draw);
			if (!draw)
			{
				hideCount++;
			}
		}
		// active AND local fixes 2 bits (8 combos left over cfg/eye/
		// spare); (cfg OR eye) holds in 6 of those 8.
		ok(hideCount == 6, "exactly 6 of 32 combinations hide the model", "got " + hideCount);
	}

	// ====================================================================
	// 13. Arrow-key turn rate grounding: cross-checks this project's own
	// picked look-sensitivity constant (180 degrees/sec at max
	// sensitivity, see FirstPersonLookHandler.MAX_JAU14_PER_SECOND)
	// against a REAL, already-shipped, independently-tuned number rather
	// than leaving it a bare guess. Zoinkwiz/FirstPerson's real
	// InputHandler.java has a second, separate look path (arrow-keys
	// held, not mouse-drag) that converges into the exact same
	// `* YAW_UNIT_SCALE(8)` write this project's own JAU14 write path
	// uses. Traced by hand from their real source:
	//   addedYaw = diff(ms) * cameraSpeed(0.5 default)
	//   final JAU14 delta = addedYaw * YAW_UNIT_SCALE(8)
	//                      = diff(ms) * 0.5 * 8 = diff(ms) * 4
	// 4 JAU14/ms = 4000 JAU14/sec, their real default. Not a perfectly
	// apples-to-apples comparison (their input is discrete key-held, not
	// proportional cursor deflection like this project's), but it's the
	// closest real, working, tuned number available for "how fast should
	// this specific engine's camera reasonably turn," and it's the check
	// worth running before trusting an invented number.
	// ====================================================================
	static void testArrowKeyTurnRateGrounding()
	{
		double zoinkwizDiffMs = 1000.0; // 1 second held
		double zoinkwizCameraSpeedDefault = 0.5;
		double zoinkwizYawUnitScale = 8.0;

		double zoinkwizJau14PerSecond = zoinkwizDiffMs * zoinkwizCameraSpeedDefault * zoinkwizYawUnitScale;
		ok(zoinkwizJau14PerSecond == 4000.0, "Zoinkwiz's real default arrow-key rate is 4000 JAU14/sec", "got " + zoinkwizJau14PerSecond);

		double zoinkwizDegreesPerSecond = zoinkwizJau14PerSecond / JAU14_FULL_CIRCLE * 360.0;
		ok(Math.abs(zoinkwizDegreesPerSecond - 87.89) < 0.01, "Zoinkwiz's real default arrow-key rate is ~87.9 degrees/sec", "got " + zoinkwizDegreesPerSecond);

		// Grounding history: the initial default (5/10 = 90 deg/sec)
		// landed within 2% of Zoinkwiz's shipped rate — good company for
		// a first guess. Then a real person moved a real mouse (second
		// in-client session) and asked for roughly half that. The default
		// is now 3/10 = 54 deg/sec at full deflection, a deliberate,
		// hands-on-tested deviation from the prior art, recorded here so
		// nobody "corrects" it back toward the calculated number. The
		// 180 deg/sec ceiling at sensitivity 10 is unchanged.
		double thisProjectDefaultDegreesPerSecond = 3.0 / 10.0 * 180.0;
		ok(thisProjectDefaultDegreesPerSecond == 54.0, "default-sensitivity (3) rate is 54 degrees/sec, chosen by feel in-client", "got " + thisProjectDefaultDegreesPerSecond);
		ok(thisProjectDefaultDegreesPerSecond < zoinkwizDegreesPerSecond, "default is deliberately slower than Zoinkwiz's 87.9 deg/sec (user-tested preference)", "");
		double maxDegreesPerSecond = 10.0 / 10.0 * 180.0;
		ok(maxDegreesPerSecond == 180.0, "sensitivity 10 ceiling remains 180 degrees/sec", "got " + maxDegreesPerSecond);
	}

	// ====================================================================
	// 14. Compass strip math. Mirrors CompassMath.java exactly (pure
	// functions, copied not imported, same standalone-file reasoning as
	// the render-callback table). The bearing test doubles as the
	// regression test for the corrected yaw convention: under the old
	// "yaw 0 = south" belief, a compass built on these docs would have
	// shown S at yaw 0 and mirrored E/W. Camera yaw is counterclockwise
	// from north; compass bearing is clockwise from north; hence
	// bearing = -yaw wrapped.
	// ====================================================================
	static double bearingDegrees(int yawJau14)
	{
		int wrapped = Math.floorMod(JAU14_FULL_CIRCLE - yawJau14, JAU14_FULL_CIRCLE);
		return wrapped * 360.0 / JAU14_FULL_CIRCLE;
	}

	static double signedDeltaDegrees(double featureBearing, double headingBearing)
	{
		double delta = (featureBearing - headingBearing) % 360.0;
		if (delta < -180.0)
		{
			delta += 360.0;
		}
		else if (delta >= 180.0)
		{
			delta -= 360.0;
		}
		return delta;
	}

	static double screenOffsetFraction(double signedDeltaDegrees, double halfSpanDegrees)
	{
		return signedDeltaDegrees / halfSpanDegrees;
	}

	static double edgeAlpha(double offsetFraction, double fadeZone)
	{
		double edgeDistance = 1.0 - Math.abs(offsetFraction);
		if (edgeDistance <= 0)
		{
			return 0;
		}
		if (edgeDistance >= fadeZone)
		{
			return 1.0;
		}
		return edgeDistance / fadeZone;
	}

	static void testCompassMath()
	{
		// The four cardinal yaws, from the corrected convention. Yaw
		// increases counterclockwise (N -> W -> S -> E), bearing increases
		// clockwise (N -> E -> S -> W).
		ok(bearingDegrees(0) == 0.0, "compass: yaw 0 -> bearing 0 (NORTH, the corrected convention)", "got " + bearingDegrees(0));
		ok(bearingDegrees(4096) == 270.0, "compass: yaw 4096 (90deg CCW) -> bearing 270 (west)", "got " + bearingDegrees(4096));
		ok(bearingDegrees(8192) == 180.0, "compass: yaw 8192 -> bearing 180 (south)", "got " + bearingDegrees(8192));
		ok(bearingDegrees(12288) == 90.0, "compass: yaw 12288 -> bearing 90 (east)", "got " + bearingDegrees(12288));

		// One JAU14 unit counterclockwise from north lands just west of
		// north: bearing wraps to just under 360, never negative.
		double nearFull = bearingDegrees(1);
		ok(nearFull > 359.9 && nearFull < 360.0, "compass: yaw 1 wraps to just under 360 degrees", "got " + nearFull);
		// And a negative or >16383 yaw input still lands in [0, 360).
		ok(bearingDegrees(16384 + 4096) == 270.0, "compass: yaw wraps modulo one revolution", "got " + bearingDegrees(16384 + 4096));

		// Signed delta: positive = feature clockwise of heading = renders
		// right of center. Wrap cases both directions.
		ok(signedDeltaDegrees(10, 350) == 20.0, "compass: feature at 10, heading 350 -> +20 (right of center, across wrap)", "got " + signedDeltaDegrees(10, 350));
		ok(signedDeltaDegrees(350, 10) == -20.0, "compass: feature at 350, heading 10 -> -20 (left of center, across wrap)", "got " + signedDeltaDegrees(350, 10));
		ok(signedDeltaDegrees(90, 45) == 45.0, "compass: simple positive delta", "got " + signedDeltaDegrees(90, 45));
		ok(signedDeltaDegrees(180, 0) == -180.0, "compass: directly-behind maps to -180 (single edge, not both)", "got " + signedDeltaDegrees(180, 0));
		ok(signedDeltaDegrees(0, 0) == 0.0, "compass: zero delta at same bearing", "");

		// Screen fraction: linear, signed, uncapped (caller culls |f|>1).
		ok(screenOffsetFraction(0, 60) == 0.0, "compass: center feature at fraction 0", "");
		ok(screenOffsetFraction(60, 60) == 1.0, "compass: half-span delta lands exactly at strip edge", "got " + screenOffsetFraction(60, 60));
		ok(screenOffsetFraction(-30, 60) == -0.5, "compass: -30 of 60 half-span = -0.5", "got " + screenOffsetFraction(-30, 60));
		ok(screenOffsetFraction(90, 60) > 1.0, "compass: beyond-span feature exceeds 1.0 so the caller culls it", "got " + screenOffsetFraction(90, 60));

		// Turn right (toward east), tape must slide LEFT: heading goes
		// 0 -> 10, so the N letter's delta goes 0 -> -10, fraction negative.
		double before = screenOffsetFraction(signedDeltaDegrees(0, 0), 60);
		double after = screenOffsetFraction(signedDeltaDegrees(0, 10), 60);
		ok(before == 0.0 && after < 0.0, "compass: turning right slides the tape left (N moves left of the caret)", "before=" + before + " after=" + after);
		// And in raw yaw terms: turning right is DECREASING yaw (yaw is
		// counterclockwise), so yaw 16384-455 (~10deg right of north)
		// must give heading ~10.
		double headingAfterRightTurn = bearingDegrees(16384 - 455);
		ok(Math.abs(headingAfterRightTurn - 10.0) < 0.01, "compass: 455 JAU14 clockwise of north reads as ~10 degrees bearing", "got " + headingAfterRightTurn);

		// Edge fade: solid center, zero at edges, linear in the fade zone.
		ok(edgeAlpha(0, 0.22) == 1.0, "compass: full alpha at center", "");
		ok(edgeAlpha(1.0, 0.22) == 0.0, "compass: zero alpha at strip edge", "");
		ok(edgeAlpha(-1.0, 0.22) == 0.0, "compass: zero alpha at opposite edge", "");
		double halfFade = edgeAlpha(0.89, 0.22);
		ok(Math.abs(halfFade - 0.5) < 0.001, "compass: halfway through fade zone = half alpha", "got " + halfFade);

		// Entity-marker bearing: atan2(east, north) with the verified
		// dx=+1 east / dy=+1 north convention. An NPC due north of me is
		// bearing 0; due east 90; southwest 225.
		ok(bearingToTarget(0, 1) == 0.0, "compass entities: target due north -> bearing 0", "got " + bearingToTarget(0, 1));
		ok(bearingToTarget(1, 0) == 90.0, "compass entities: target due east -> bearing 90", "got " + bearingToTarget(1, 0));
		ok(bearingToTarget(0, -1) == 180.0, "compass entities: target due south -> bearing 180", "got " + bearingToTarget(0, -1));
		ok(bearingToTarget(-1, 0) == 270.0, "compass entities: target due west -> bearing 270 (never negative)", "got " + bearingToTarget(-1, 0));
		ok(Math.abs(bearingToTarget(-1, -1) - 225.0) < 0.001, "compass entities: target southwest -> bearing 225", "got " + bearingToTarget(-1, -1));
		// End-to-end: facing east (heading 90), an NPC due north (bearing
		// 0) must land left of center (negative fraction).
		double npcFraction = screenOffsetFraction(signedDeltaDegrees(bearingToTarget(0, 1), 90.0), 60);
		ok(npcFraction < 0, "compass entities: facing east, a due-north NPC marks left of the caret", "got " + npcFraction);
	}

	static double bearingToTarget(int dxEast, int dyNorth)
	{
		double bearing = Math.toDegrees(Math.atan2(dxEast, dyNorth));
		return bearing < 0 ? bearing + 360.0 : bearing;
	}

	// ====================================================================
	// 15. Hold-to-look direction. Mirrors FirstPersonLookHandler's
	// corrected yaw mapping (yawNorm = -axisNorm(dx)): cursor LEFT of
	// center must turn the VIEW left. Third in-client session regression:
	// the original mapping fed dx's sign straight into the yaw delta,
	// which turned the camera right when the cursor sat left. Camera yaw
	// increases counterclockwise, so "view turns left" = yaw increases =
	// compass heading wraps to just west of north, never east.
	// ====================================================================
	static void testLookYawDirection()
	{
		// Cursor 100px left of center: negated axis norm must be positive
		// (yaw increases, counterclockwise, view turns left).
		double yawNormCursorLeft = -axisNorm(-100, 16, 240);
		ok(yawNormCursorLeft > 0, "look: cursor left of center -> yaw delta positive (view turns left)", "got " + yawNormCursorLeft);

		double yawNormCursorRight = -axisNorm(100, 16, 240);
		ok(yawNormCursorRight < 0, "look: cursor right of center -> yaw delta negative (view turns right)", "got " + yawNormCursorRight);

		// And the compass agrees: a small yaw increase from north lands
		// the heading just WEST of north (bearing wraps to ~358), not
		// east (~2), proving 'left' on the mouse is 'left' on the compass.
		double headingAfterLeftTurn = bearingDegrees(100);
		ok(headingAfterLeftTurn > 350.0, "look: small left turn from north reads just west of north on the compass", "got " + headingAfterLeftTurn);
	}

	// ====================================================================
	// 16. Action-label filter. Mirrors FirstPersonOverlay#shouldShowAction:
	// only name actions worth naming — plain movement and cancel are the
	// cursor's default state, not information.
	// ====================================================================
	static boolean shouldShowAction(String option)
	{
		return option != null
			&& !option.isEmpty()
			&& !"Walk here".equals(option)
			&& !"Cancel".equals(option);
	}

	static void testActionLabelFilter()
	{
		ok(shouldShowAction("Chop down"), "action label: real interaction shows", "");
		ok(shouldShowAction("Attack"), "action label: attack shows", "");
		ok(!shouldShowAction("Walk here"), "action label: plain walking is silent", "");
		ok(!shouldShowAction("Cancel"), "action label: cancel is silent", "");
		ok(!shouldShowAction(""), "action label: empty option is silent", "");
		ok(!shouldShowAction(null), "action label: null option is silent", "");
	}

	// ====================================================================
	// 17. Face-opponent yaw. Mirrors CompassMath#yawForBearing, the
	// inverse of bearingDegrees: given the compass bearing toward an
	// opponent, the yaw that points the camera at them. Round-trips with
	// bearingDegrees so the two can never drift apart.
	// ====================================================================
	static int yawForBearing(double bearingDeg)
	{
		int bearingJau14 = (int) Math.round(bearingDeg / 360.0 * JAU14_FULL_CIRCLE);
		return Math.floorMod(JAU14_FULL_CIRCLE - bearingJau14, JAU14_FULL_CIRCLE);
	}

	static void testFaceOpponentYaw()
	{
		ok(yawForBearing(0) == 0, "face: opponent due north -> yaw 0", "got " + yawForBearing(0));
		ok(yawForBearing(90) == 12288, "face: opponent due east -> yaw 12288", "got " + yawForBearing(90));
		ok(yawForBearing(180) == 8192, "face: opponent due south -> yaw 8192", "got " + yawForBearing(180));
		ok(yawForBearing(270) == 4096, "face: opponent due west -> yaw 4096", "got " + yawForBearing(270));

		// Round trip: for every bearing, converting to yaw and back must
		// land on the same bearing (within rounding of one JAU14 unit).
		boolean roundTrips = true;
		for (int b = 0; b < 360; b += 5)
		{
			double back = bearingDegrees(yawForBearing(b));
			double diff = Math.abs(signedDeltaDegrees(back, b));
			if (diff > 0.05) { roundTrips = false; break; }
		}
		ok(roundTrips, "face: yawForBearing round-trips with bearingDegrees across the circle", "drift detected");

		// End to end: an NPC standing exactly northeast of me.
		double bearingNe = bearingToTarget(1, 1); // 45 degrees
		int yawNe = yawForBearing(bearingNe);
		ok(yawNe == 16384 - 2048, "face: northeast opponent -> yaw 14336 (45 degrees clockwise of north)", "got " + yawNe);

		// Smooth-turn direction: signedCircularDiff picks the SHORT way
		// around, including across the wrap, so the turn never goes the
		// long way round.
		ok(signedCircularDiff(100, 16300, 16384) == 184, "face turn: goal just past north from just before north -> small positive step across the wrap", "got " + signedCircularDiff(100, 16300, 16384));
		ok(signedCircularDiff(16300, 100, 16384) == -184, "face turn: reverse case -> small negative step across the wrap", "got " + signedCircularDiff(16300, 100, 16384));
		ok(signedCircularDiff(8192, 0, 16384) == -8192, "face turn: directly-behind resolves to one consistent direction", "got " + signedCircularDiff(8192, 0, 16384));
		ok(signedCircularDiff(4000, 3000, 16384) == 1000, "face turn: simple positive diff", "got " + signedCircularDiff(4000, 3000, 16384));
		ok(signedCircularDiff(3000, 4000, 16384) == -1000, "face turn: simple negative diff", "got " + signedCircularDiff(3000, 4000, 16384));
	}

	static int signedCircularDiff(int a, int b, int range)
	{
		return Math.floorMod(a - b + range / 2, range) - range / 2;
	}

	// ====================================================================
	static void summary()
	{
		System.out.println();
		System.out.println("======================");
		System.out.println("TOTAL: " + (pass + fail) + "  PASS: " + pass + "  FAIL: " + fail);
		if (!failures.isEmpty())
		{
			System.out.println("FAILURES:");
			for (String f : failures) System.out.println("  - " + f);
			System.exit(1);
		}
		else
		{
			System.out.println("All tests passed.");
		}
	}
}
