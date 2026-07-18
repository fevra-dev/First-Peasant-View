# Phase 1b "True Eye" Hybrid Camera Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** True eye-level first person via camera mode 1 (EYE state) alongside the existing interactive orbit camera (ORBIT state), with collision/indoor correction in ORBIT — per the approved spec `docs/superpowers/specs/2026-07-16-phase1b-true-eye-design.md` and ADR-0002.

**Architecture:** A `CameraStateMachine` (sole owner of `setCameraMode`) runs OFF/ORBIT/EYE with a transition governor; an `EyeCameraDriver` (sole owner of `setCameraFocalPoint*`) places the mode-1 focal point so the camera lands at the player's eyes; an `AutoCameraWriter` (sole automated owner of yaw/pitch target writes) merges the face-opponent turn and the new `OrbitGuard`'s collision/indoor corrections. All decision logic is pure static methods mirrored into the standalone test suite.

**Tech Stack:** Java 11 (`options.release.set(11)`), RuneLite `net.runelite:client latest.release` (compileOnly), Gradle wrapper 8.10, standalone `FirstPersonMathTest` (zero deps, default package), Semgrep for ADR-0002 enforcement.

---

## Project conventions the engineer must know (read first)

- **Working dir:** `/Users/fevra/Apps/first-peasant-view` is the git repo root; the plugin gradle project is `firstperson/`. All `./gradlew` commands run **from `firstperson/`**. Commit to `master` (project convention — no feature branches so far). Never change git identity (repo is configured `fevra-dev`). Do **not** `git push` (blocked by hook; the operator pushes).
- **Test pattern (this repo's TDD adaptation):** `FirstPersonMathTest.java` has **no package declaration and zero RuneLite imports**. It *mirrors* pure logic (copy, not import) and asserts properties via `ok(boolean, name, diag)`. Workflow per task: (1) add mirrored logic + property tests to the test file, (2) run standalone until green — this validates the math, (3) copy the exact validated logic into the real class, (4) `./gradlew compileJava`, (5) commit. Test run command (from `firstperson/`):
  ```
  javac src/test/java/com/firstperson/FirstPersonMathTest.java && java -cp src/test/java FirstPersonMathTest
  ```
  Expected: `PASS` lines only; the summary at the end must list zero failures. Baseline before this plan: 117 tests, all passing — verify that first.
- **Angle units:** camera yaw/pitch (get AND set, actual AND target) are JAU14 — 16384 units/circle. Yaw 0 = NORTH, increases counterclockwise (N→W→S→E). World `dx=+1` east, `dy=+1` north. Do not touch these conventions; they were wrong twice historically and are now test-locked.
- **AXIS TRAP (verified from working code, easy to get backwards):** the camera **getters** `getCameraX()/getCameraY()` are the two horizontal axes and `getCameraZ()` is height. The focal-point **setters** are different: `setCameraFocalPointX` = local east, **`setCameraFocalPointY` = HEIGHT**, `setCameraFocalPointZ` = local north. Both conventions are proven (our debug overlay for getters; Zoinkwiz's shipped driver for setters). Every focal write in this plan follows the setter convention.
- **Height axis is negative-up:** eye = `getTileHeight(...) − EYE_HEIGHT_UNITS`.
- **Client thread rule (ADR-0002 rule 5):** every camera write happens on the client thread. Every-frame listeners (`DrawManager#registerEveryFrameListener`) and `@Subscribe` handlers already run there; AWT-side handlers (hotkeys, mouse) must only set flags/enqueue — the frame driver acts on them.
- **zsh quirks on this Mac:** quote `echo "==="` (bare `=` breaks), use `grep -E` (grep is aliased to ugrep).

## File structure (locked by this plan)

| File | Responsibility |
|---|---|
| Create `src/main/java/com/firstperson/EyeOrbitTables.java` | Ported Zoinkwiz pitch-indexed orbit tables (BSD-2 attribution kept) |
| Create `src/main/java/com/firstperson/EyeCameraDriver.java` | EYE state per-frame focal placement; sole `setCameraFocalPoint*` caller; conflict read-back |
| Create `src/main/java/com/firstperson/CameraStateMachine.java` | OFF/ORBIT/EYE; sole `setCameraMode` caller; governor, reset counter, verified restore |
| Create `src/main/java/com/firstperson/AutoCameraWriter.java` | Sole automated yaw/pitch-target writer; face-turn moves here; unified ledger |
| Create `src/main/java/com/firstperson/OrbitGuard.java` | ORBIT LoS/roof tests + hysteresis ladder; submits corrections to the writer |
| Create `src/main/java/com/firstperson/FirstPersonMouseHandler.java` | Click-drop trigger + settle-window click consumption |
| Modify `FirstPersonPlugin.java` | Three-state wiring, events, frame driver, capture-once, remove `driveFaceTurn` |
| Modify `FirstPersonConfig.java` | 6 new keys; `zoomCloseness` default 1800 → **1034** |
| Modify `FirstPersonRenderCallback.java` | `shouldDraw` gains `eyeState` (forced hide in EYE) |
| Modify `FirstPersonOverlay.java` | Crosshair: dot (ORBIT) / ring (EYE) / amber dot (settling) |
| Modify `FirstPersonDebugOverlay.java` | State line: state, mode, focal point, reset count |
| Modify `src/test/java/com/firstperson/FirstPersonMathTest.java` | Mirrored logic + new test methods |
| Modify `SETTINGS.md`, `README.md` | Document the feature, defaults change, Zoinkwiz incompatibility, GPU-mode correction |

---

### Task 0: Baseline check

**Files:** none modified.

- [ ] **Step 0.1: Verify the suite is green before touching anything**

Run (from `firstperson/`):
```
javac src/test/java/com/firstperson/FirstPersonMathTest.java && java -cp src/test/java FirstPersonMathTest | tail -5
```
Expected: summary reporting 117 passed, 0 failed. If not green, STOP and report.

- [ ] **Step 0.2: Verify compile**

Run: `./gradlew compileJava -q`
Expected: BUILD SUCCESSFUL (network access to repo.runelite.net required on first run).

---

### Task 1: Port the orbit tables (`EyeOrbitTables`)

**Files:**
- Create: `src/main/java/com/firstperson/EyeOrbitTables.java`

- [ ] **Step 1.1: Fetch Zoinkwiz's table file at the pinned commit**

```bash
curl -sf -o /tmp/PreCalculatedTransformations.java \
  https://raw.githubusercontent.com/Zoinkwiz/FirstPerson/a7d4c5c/src/main/java/com/firstperson/detachedcamera/PreCalculatedTransformations.java
wc -l /tmp/PreCalculatedTransformations.java
```
Expected: file downloads, several hundred lines. (Fallback if GitHub unreachable: the session scratchpad clone `FirstPerson/src/main/java/com/firstperson/detachedcamera/PreCalculatedTransformations.java`, same commit.)

- [ ] **Step 1.2: Adapt into `EyeOrbitTables.java`**

```bash
sed -e 's/^package com.firstperson.detachedcamera;/package com.firstperson;/' \
    -e 's/class PreCalculatedTransformations/class EyeOrbitTables/' \
    /tmp/PreCalculatedTransformations.java > src/main/java/com/firstperson/EyeOrbitTables.java
```

Then edit `src/main/java/com/firstperson/EyeOrbitTables.java`: directly **below** the existing BSD-2 copyright block (which MUST stay — it is the license condition), add this class-level doc comment above the class declaration:

```java
/**
 * Pitch-indexed model of the engine's free-camera (mode 1) orbit
 * geometry, ported verbatim from Zoinkwiz/FirstPerson's
 * PreCalculatedTransformations (commit a7d4c5c, BSD-2, header retained
 * above). Index = pitch(JAU14) / PITCH_SCALE(8). yAxisAbsoluteChange:
 * vertical offset of the camera below the focal point at that pitch.
 * xAndYAxisChangeWithPitch: horizontal shrink factor (cos-pitch-like).
 * ORBIT distance at pitch 0 is EyeCameraDriver.ORBIT_DISTANCE_AT_PITCH_0.
 * These are measured calibrations of closed engine behavior, not
 * derivations — recalibrate against the camToEyeUnits instrument
 * (characterization session item 4 in the spec).
 */
```

Also make both table fields and `PITCH_SCALE`/`MAX_PITCH` `static final` if they aren't already (`public static int[]` → `public static final int[]`).

- [ ] **Step 1.3: Compile**

Run: `./gradlew compileJava -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 1.4: Commit**

```bash
git -C .. add firstperson/src/main/java/com/firstperson/EyeOrbitTables.java
git -C .. commit -m "Port Zoinkwiz orbit tables as EyeOrbitTables (BSD-2 attribution retained)

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 2: Eye focal-point math (validated in tests, then `EyeCameraDriver` statics)

**Files:**
- Test: `src/test/java/com/firstperson/FirstPersonMathTest.java`
- Create: `src/main/java/com/firstperson/EyeCameraDriver.java` (pure statics only in this task)

- [ ] **Step 2.1: Add mirrored math + property tests to `FirstPersonMathTest.java`**

Add near the other mirrored helpers (after `axisNorm`):

```java
	// === Mirrors EyeCameraDriver (Phase 1b) ===
	// Focal point = eye + forward offset canceling the engine's mode-1
	// orbit, so the camera lands at the eye. Setter axis convention:
	// X = local east, Y = HEIGHT (negative up), Z = local north.
	static final double ORBIT_DISTANCE_AT_PITCH_0 = 750.0;
	static final int EYE_HEIGHT_UNITS = 200;
	static final int EYE_PITCH_SCALE = 8;

	// Small verification subset of EyeOrbitTables, copied by hand from
	// the ported file (indices 0, 1, 2, 64, 128). The full tables stay in
	// main source only; these anchor the mirrored sampler to the real
	// data. UPDATE THESE if the port ever changes.
	static final int[] Y_ABS_SUBSET_IDX = {0, 1, 2, 64, 128};
	static final int[] Y_ABS_SUBSET_VAL = {0, -2, -4, -193, -384};

	static double sampleTable(double[] table, double index)
	{
		double clamped = Math.max(0.0, Math.min(index, table.length - 1));
		int lo = (int) clamped;
		int hi = Math.min(lo + 1, table.length - 1);
		return table[lo] + (table[hi] - table[lo]) * (clamped - lo);
	}

	// Mirror of EyeCameraDriver.eyeFocalPoint(...). zRate/cosPitch are
	// passed in (sampled from the tables in real code) so this mirror
	// needs no full table copy.
	static double[] eyeFocalPoint(double eyeEast, double eyeHeight, double eyeNorth,
		int yawJau14, double zRate, double cosPitch)
	{
		double yawRad = Math.toRadians((yawJau14 * 360.0 / 16384.0) - 180.0);
		double xShift = ORBIT_DISTANCE_AT_PITCH_0 * cosPitch * Math.sin(yawRad);
		double yShift = ORBIT_DISTANCE_AT_PITCH_0 * cosPitch * Math.cos(yawRad);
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

		// Cardinal checks at pitch 0 (zRate=0, cosPitch=1). Yaw 0 faces
		// NORTH; the camera sits ORBIT_DISTANCE behind the focal point,
		// so the focal point must sit ORBIT_DISTANCE *north* of the eye
		// (Z = north axis on the setter convention).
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

		// Pitched: zRate lowers the focal point (height axis negative-up:
		// subtracting a negative zRate RAISES the value => focal above the
		// eye so the depressed camera lands back at eye height), cosPitch
		// shrinks the horizontal push.
		double[] p = eyeFocalPoint(0, -300, 0, 0, -193, 0.94);
		ok(Math.abs(p[2] - 750.0 * 0.94) < 1e-6, "eyeFocal: cosPitch shrinks horizontal", "got " + p[2]);
		ok(p[1] == -300.0 - (-193.0), "eyeFocal: zRate applied on height axis", "got " + p[1]);

		// Table subset anchors (values copied from ported EyeOrbitTables).
		ok(Y_ABS_SUBSET_VAL[0] == 0 && Y_ABS_SUBSET_VAL[1] == -2,
			"eyeFocal: table starts 0,-2 (camera level at pitch 0)", "subset drifted");
	}
```

Wire into `main()` after `testFaceOpponentYaw();`:

```java
		testEyeFocalPoint();
```

**Before running:** open the ported `EyeOrbitTables.java` and confirm indices 64 and 128 of `yAxisAbsoluteChange` really are −193 and −384 (count from the data block; index 64 is the 65th value). If they differ, fix `Y_ABS_SUBSET_VAL` to the actual values — the subset documents the port, it doesn't define it.

- [ ] **Step 2.2: Run the suite**

Run: `javac src/test/java/com/firstperson/FirstPersonMathTest.java && java -cp src/test/java FirstPersonMathTest | grep -E "FAIL|failed" ; java -cp src/test/java FirstPersonMathTest | tail -3`
Expected: no FAIL lines; summary count grows by the new tests, 0 failed.

- [ ] **Step 2.3: Create `EyeCameraDriver.java` with the validated statics**

```java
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
 * fixed, pitch-dependent distance (~750 local units at pitch 0,
 * EyeOrbitTables). Pushing the focal point that same distance FORWARD
 * along the view direction cancels the orbit — the camera ends up at
 * the eye. Orientation still comes from the native yaw/pitch targets,
 * so hold-to-look works unchanged in EYE.
 *
 * AXIS TRAP, verified both ways from working code: the focal-point
 * SETTERS take X = local east, Y = HEIGHT (negative up), Z = local
 * north — different from getCameraX/Y/Z, where X/Y are horizontal and
 * Z is height. Do not "fix" one to match the other.
 *
 * Never calls setCameraMode (CameraStateMachine owns that). Reports
 * engine mode resets and focal-point fights (competing plugin) to the
 * state machine instead. Runs only on the client thread.
 */
class EyeCameraDriver
{
	// Zoinkwiz's shipped calibration; recalibrate in-client against the
	// camToEyeUnits instrument (characterization item 4).
	static final double ORBIT_DISTANCE_AT_PITCH_0 = 750.0;

	// Eye height above the tile, local units, height axis negative-up.
	// Zoinkwiz ships flat 200 (≈ head height); replaces the earlier
	// unverified getLogicalHeight()*0.9f guess. ONE definition shared
	// with the debug instrument (FirstPersonDebugOverlay reads this).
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

	@Inject
	EyeCameraDriver(Client client)
	{
		this.client = client;
	}

	/** Pure, mirrored in FirstPersonMathTest.testEyeFocalPoint(). */
	static double[] eyeFocalPoint(double eyeEast, double eyeHeight, double eyeNorth,
		int yawJau14, double zRate, double cosPitch)
	{
		double yawRad = Math.toRadians((yawJau14 * 360.0 / 16384.0) - 180.0);
		double xShift = ORBIT_DISTANCE_AT_PITCH_0 * cosPitch * Math.sin(yawRad);
		double yShift = ORBIT_DISTANCE_AT_PITCH_0 * cosPitch * Math.cos(yawRad);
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

	/** Clear per-EYE-session state. Called by the state machine on EYE entry. */
	void reset()
	{
		hasWritten = false;
		foughtFrames = 0;
	}

	/**
	 * One EYE frame. Returns false when a competing focal-point writer
	 * is confirmed (the state machine then drops to ORBIT). Client
	 * thread only.
	 */
	boolean frame()
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return true;
		}

		// Conflict read-back (grill finding #9): if what we wrote last
		// frame has been moved by someone else, count it. Engine fly
		// -movement writes count too — our overwrite wins the frame, but
		// a PERSISTENT fight means another plugin's per-frame writer.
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
		int groundHeight = Perspective.getTileHeight(client, lp,
			client.getTopLevelWorldView().getPlane());
		double eyeHeight = groundHeight - EYE_HEIGHT_UNITS;

		int yaw = client.getCameraYawTarget();
		int pitch = client.getCameraPitchTarget();
		double pitchIndex = pitch / (double) EyeOrbitTables.PITCH_SCALE;
		double zRate = sampleTable(EyeOrbitTables.yAxisAbsoluteChange, pitchIndex);
		double cosPitch = sampleTable(EyeOrbitTables.xAndYAxisChangeWithPitch, pitchIndex);

		double[] focal = eyeFocalPoint(lp.getX(), eyeHeight, lp.getY(), yaw, zRate, cosPitch);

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
```

Note: if `getCameraFocalPointX/Y/Z` return types differ (they are `float` per the verified API), the compiler will tell you — fix the read-back casts, not the convention.

- [ ] **Step 2.4: Compile**

Run: `./gradlew compileJava -q`
Expected: BUILD SUCCESSFUL. If `EyeOrbitTables.yAxisAbsoluteChange` visibility fails, make the table fields package-private or public static final in `EyeOrbitTables.java`.

- [ ] **Step 2.5: Commit**

```bash
git -C .. add firstperson/src/main/java/com/firstperson/EyeCameraDriver.java firstperson/src/test/java/com/firstperson/FirstPersonMathTest.java
git -C .. commit -m "EyeCameraDriver: focal-point eye placement math, validated in standalone suite

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 3: `CameraStateMachine` pure logic + governor (tests first)

**Files:**
- Test: `src/test/java/com/firstperson/FirstPersonMathTest.java`
- Create: `src/main/java/com/firstperson/CameraStateMachine.java`

- [ ] **Step 3.1: Add mirrored transition table + governor + tests**

Add to `FirstPersonMathTest.java`:

```java
	// === Mirrors CameraStateMachine (Phase 1b) ===
	// States: 0=OFF 1=ORBIT 2=EYE (ints here so the mirror needs no
	// enum import juggling; the real class uses an enum with the same
	// ordinals, asserted below by convention).
	static final int S_OFF = 0, S_ORBIT = 1, S_EYE = 2;
	// Events:
	static final int E_ACTIVATE = 0, E_DEACTIVATE = 1, E_TOGGLE_EYE = 2,
		E_COMBAT = 3, E_SCENE_CLICK = 4, E_CUTSCENE = 5, E_CONFLICT = 6,
		E_AUTO_RETURN = 7;

	// Mirror of CameraStateMachine.nextState. Caller pre-filters config
	// -disabled events (e.g. autoDropOnClick off => never submit
	// E_SCENE_CLICK) and governor-blocked auto events.
	static int nextState(int state, int event)
	{
		switch (state)
		{
			case S_OFF:
				return event == E_ACTIVATE ? S_ORBIT : S_OFF; // spec: activation lands ORBIT, always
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
					default: return S_EYE;
				}
			default:
				return S_OFF;
		}
	}

	// Mirror of CameraStateMachine.Governor: cooldown after forced
	// stand-downs plus a rolling auto-transition budget.
	// allowsAuto(nowMs): true if an automatic transition may fire now.
	// noteAuto(nowMs): records one. noteStandDown(nowMs): starts the
	// cooldown. noteManualToggle(): clears cooldown + budget (the
	// player's explicit gesture always resets the governor).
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
		// Overwrite the oldest entry.
		int oldest = 0;
		for (int i = 1; i < GOV_BUDGET; i++) if (govRecent[i] < govRecent[oldest]) oldest = i;
		govRecent[oldest] = nowMs;
	}

	static void govNoteStandDown(long nowMs) { govCooldownUntil = nowMs + GOV_COOLDOWN_MS; }
	static void govNoteManualToggle() { govReset(); }

	static void testCameraStateMachine()
	{
		// Full transition table, every (state, event) pair.
		int[][] expect = {
			// state, event, next
			{S_OFF, E_ACTIVATE, S_ORBIT},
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
			{S_EYE, E_DEACTIVATE, S_OFF},
			{S_EYE, E_TOGGLE_EYE, S_ORBIT},
			{S_EYE, E_COMBAT, S_ORBIT},
			{S_EYE, E_SCENE_CLICK, S_ORBIT},
			{S_EYE, E_CUTSCENE, S_ORBIT},
			{S_EYE, E_CONFLICT, S_ORBIT},
			{S_EYE, E_AUTO_RETURN, S_EYE},
			{S_EYE, E_ACTIVATE, S_EYE},
		};
		for (int[] row : expect)
		{
			int got = nextState(row[0], row[1]);
			ok(got == row[2], "stateMachine: (" + row[0] + "," + row[1] + ")->" + row[2], "got " + got);
		}
		// Activation can never land in EYE from anywhere (spec: ORBIT-first).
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
```

Wire into `main()` after `testEyeFocalPoint();`:

```java
		testCameraStateMachine();
```

- [ ] **Step 3.2: Run the suite**

Run: `javac src/test/java/com/firstperson/FirstPersonMathTest.java && java -cp src/test/java FirstPersonMathTest | tail -3`
Expected: 0 failed.

- [ ] **Step 3.3: Create `CameraStateMachine.java`**

```java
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
 * mirrored and exhaustively tested in
 * FirstPersonMathTest.testCameraStateMachine().
 *
 * Fail-closed rule (ADR-0002 rule 4): every path out of EYE — and any
 * deactivation — goes through requestRestore(), a verified restore
 * that read-back-checks getCameraMode()==0 and retries every frame
 * until confirmed. The plugin keeps a safety-net frame listener alive
 * while a restore is pending, plus a LOGGED_IN re-check.
 */
@Slf4j
class CameraStateMachine
{
	enum CamState { OFF, ORBIT, EYE }

	enum CamEvent
	{
		ACTIVATE, DEACTIVATE, TOGGLE_EYE, COMBAT, SCENE_CLICK,
		CUTSCENE, CONFLICT, AUTO_RETURN
	}

	// Governor constants, mirrored in the test suite.
	static final long GOV_COOLDOWN_MS = 5000;
	static final int GOV_BUDGET = 10;
	static final long GOV_BUDGET_WINDOW_MS = 60000;

	// Engine-reset counting (EYE cutscene signal): K resets within the
	// window means the engine wants the camera.
	static final int RESET_CONFIRM_COUNT = 3;
	static final long RESET_WINDOW_MS = 5000;

	private final Client client;

	private CamState state = CamState.OFF;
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
				return e == CamEvent.ACTIVATE ? CamState.ORBIT : CamState.OFF;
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
					default: return CamState.EYE;
				}
			default:
				return CamState.OFF;
		}
	}

	private boolean isAuto(CamEvent e)
	{
		return e == CamEvent.COMBAT || e == CamEvent.SCENE_CLICK
			|| e == CamEvent.AUTO_RETURN || e == CamEvent.CUTSCENE
			|| e == CamEvent.CONFLICT;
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
	 * event (unchanged if governor-blocked or no-op). Cutscene/conflict
	 * stand-downs bypass the budget — safety transitions always run —
	 * but start the cooldown that gates re-entry.
	 */
	CamState submit(CamEvent e, long nowMs)
	{
		boolean standDown = e == CamEvent.CUTSCENE || e == CamEvent.CONFLICT;
		if (isAuto(e) && !standDown && !govAllowsAuto(nowMs))
		{
			return state;
		}

		CamState next = nextState(state, e);
		if (next == state)
		{
			return state;
		}

		if (e == CamEvent.TOGGLE_EYE || e == CamEvent.ACTIVATE || e == CamEvent.DEACTIVATE)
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
	 * cutscene/forced sequence — the engine wins (submit CUTSCENE).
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

		// Engine reset the mode this frame.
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
	 * plugin calls this every frame while restorePending (its
	 * safety-net listener) and on LOGGED_IN. Client thread only.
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
			// a broken restore must not kill the frame listener doing
			// the retrying.
			log.warn("[FPV] camera mode restore attempt failed, will retry", ex);
		}
	}
}
```

- [ ] **Step 3.4: Compile**

Run: `./gradlew compileJava -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3.5: Commit**

```bash
git -C .. add firstperson/src/main/java/com/firstperson/CameraStateMachine.java firstperson/src/test/java/com/firstperson/FirstPersonMathTest.java
git -C .. commit -m "CameraStateMachine: OFF/ORBIT/EYE transitions, governor, verified restore

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 4: `AutoCameraWriter` — the single automated target writer

**Files:**
- Test: `src/test/java/com/firstperson/FirstPersonMathTest.java`
- Create: `src/main/java/com/firstperson/AutoCameraWriter.java`

- [ ] **Step 4.1: Add mirrored ledger/step logic + tests**

Add to `FirstPersonMathTest.java` (note: `signedCircularDiff` mirror already exists from the face-opponent tests; reuse it):

```java
	// === Mirrors AutoCameraWriter (Phase 1b) ===
	// One ledger for all automated target writes. hijacked(): the target
	// moved away from our last write by more than the threshold =>
	// player input => every automated client stands down.
	static final int WRITER_HIJACK_JAU14 = 60; // same value driveFaceTurn used

	static boolean writerHijacked(int currentTarget, int lastWritten, boolean hasWritten)
	{
		return hasWritten
			&& circularDiff(currentTarget, lastWritten, JAU14_FULL_CIRCLE) > WRITER_HIJACK_JAU14;
	}

	// Rate-limited step toward a goal on the JAU14 circle (shortest
	// way). Mirrors AutoCameraWriter.stepToward.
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
		// wrote is never read as a hijack, whichever client asked for it.
		int written = writerStepToward(0, 500, 3000, 0.016);
		ok(!writerHijacked(written, written, true),
			"writer: own write never reads as player input", "");
	}
```

Wire into `main()` after `testCameraStateMachine();`:

```java
		testAutoCameraWriter();
```

- [ ] **Step 4.2: Run the suite** — same command, expected 0 failed.

- [ ] **Step 4.3: Create `AutoCameraWriter.java`**

The face-turn per-frame logic moves here from `FirstPersonPlugin.driveFaceTurn()` (the plugin-side removal happens in Task 7 — until then the old code still exists and compiles; that's fine, it isn't dead until Task 7 rewires).

```java
package com.firstperson;

import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;

/**
 * The single automated camera-target writer (ADR-0002 rule 3;
 * semgrep-enforced). Everything that turns the camera WITHOUT the
 * player's hands on it — the face-opponent turn (yaw) and the
 * OrbitGuard's corrections (pitch) — submits here; this class applies
 * rate limits, performs the writes, and keeps ONE ledger of what it
 * last wrote so that no automated write can ever be misread as player
 * input by another automated client (grill finding #2: two independent
 * auto-writers each detected the other as "the player" and stood
 * down).
 *
 * Yield rule, global and singular: if either axis's target moved away
 * from this ledger without us, that's the player (or the engine) —
 * ALL automated clients stand down this frame and clear their goals.
 * The manual writers stay separate by design: FirstPersonLookHandler
 * (player-held look) and FirstPersonPlugin's two one-shot activation
 * writes. Client thread only.
 */
class AutoCameraWriter
{
	static final int HIJACK_JAU14 = 60;
	static final int JAU14_FULL_CIRCLE = 16384;
	static final double FACE_TURN_JAU14_PER_SECOND = 160.0 / 360.0 * JAU14_FULL_CIRCLE;
	static final int FACE_TURN_DONE_JAU14 = 100;
	static final double GUARD_PITCH_JAU14_PER_SECOND = 800.0; // ~17.6 deg/sec, gentle

	private final Client client;

	// Unified ledger.
	private int lastWrittenYaw = -1;
	private int lastWrittenPitch = -1;

	// Face-turn client state (moved from FirstPersonPlugin).
	private Actor faceTarget;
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
		lastFrameNanos = 0;
	}

	void setGuardPitchGoal(int pitchJau14)
	{
		guardPitchGoal = pitchJau14;
	}

	void clearGuardPitchGoal()
	{
		guardPitchGoal = -1;
	}

	boolean isFaceTurnActive()
	{
		return faceTarget != null;
	}

	/** Full stand-down: state transitions, deactivation, hold-to-look. */
	void reset()
	{
		faceTarget = null;
		guardPitchGoal = -1;
		lastWrittenYaw = -1;
		lastWrittenPitch = -1;
		lastFrameNanos = 0;
	}

	/**
	 * One ORBIT frame. lookHeld: the player is steering manually —
	 * automated writes pause and goals clear (same behavior the old
	 * driveFaceTurn had).
	 */
	void frame(boolean lookHeld)
	{
		if (lookHeld)
		{
			reset();
			return;
		}

		int currentYaw = client.getCameraYawTarget();
		int currentPitch = client.getCameraPitchTarget();

		// The unified yield rule (grill finding #2 fix).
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

	/**
	 * Moved from FirstPersonPlugin.driveFaceTurn, minus the hijack check
	 * (now global, above) and the timing (now shared). Behavior
	 * otherwise identical: tracks the opponent's live position, steps at
	 * 160 deg/sec, hands off once aligned, stands down when the
	 * engagement ends.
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
			return;
		}
		int goalYaw = CompassMath.yawForBearing(CompassMath.bearingToTarget(dxEast, dyNorth));
		int diff = FirstPersonPlugin.signedCircularDiff(goalYaw, currentYaw, JAU14_FULL_CIRCLE);
		if (Math.abs(diff) <= FACE_TURN_DONE_JAU14)
		{
			faceTarget = null;
			return;
		}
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
```

Note `FirstPersonPlugin.signedCircularDiff` is already `static` package-visible — reuse it, don't duplicate.

- [ ] **Step 4.4: Compile** — `./gradlew compileJava -q`, expected BUILD SUCCESSFUL.

- [ ] **Step 4.5: Commit**

```bash
git -C .. add firstperson/src/main/java/com/firstperson/AutoCameraWriter.java firstperson/src/test/java/com/firstperson/FirstPersonMathTest.java
git -C .. commit -m "AutoCameraWriter: unified automated target writer with single hijack ledger

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 5: `OrbitGuard` — ladder logic + RuneLite-facing checks

**Files:**
- Test: `src/test/java/com/firstperson/FirstPersonMathTest.java`
- Create: `src/main/java/com/firstperson/OrbitGuard.java`

- [ ] **Step 5.1: Add mirrored ladder + tests**

```java
	// === Mirrors OrbitGuard (Phase 1b) ===
	// Hysteresis ladder phases: 0=CLEAR 1=PULLING(zoom in) 2=PITCHING
	// (ease pitch up) 3=EASING(back out). Verdict per frame: OBSTRUCTED,
	// CLEAR, or NO_VERDICT (validity guards failed — hold everything).
	static final int G_CLEAR = 0, G_PULLING = 1, G_PITCHING = 2, G_EASING = 3;
	static final int V_CLEAR = 0, V_OBSTRUCTED = 1, V_NO_VERDICT = 2;
	static final int GUARD_CONFIRM_FRAMES = 8;   // frames obstructed before acting
	static final int GUARD_RELEASE_FRAMES = 30;  // frames clear before easing back

	// nextGuardPhase(phase, verdict, obstructedStreak, clearStreak,
	//   zoomAtMax, easedOut) -> next phase. Streaks are maintained by
	// the caller (reset on the opposite verdict; frozen on NO_VERDICT).
	static int nextGuardPhase(int phase, int verdict, int obstructedStreak,
		int clearStreak, boolean zoomAtMax, boolean easedOut)
	{
		if (verdict == V_NO_VERDICT) return phase; // hold, never act blind
		switch (phase)
		{
			case G_CLEAR:
				return (verdict == V_OBSTRUCTED && obstructedStreak >= GUARD_CONFIRM_FRAMES)
					? G_PULLING : G_CLEAR;
			case G_PULLING:
				if (verdict == V_CLEAR && clearStreak >= GUARD_RELEASE_FRAMES) return G_EASING;
				if (verdict == V_OBSTRUCTED && zoomAtMax && obstructedStreak >= GUARD_CONFIRM_FRAMES)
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
		ok(nextGuardPhase(G_CLEAR, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES - 1, 0, false, false) == G_CLEAR,
			"guard: below confirm stays CLEAR", "");
		ok(nextGuardPhase(G_CLEAR, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, false, false) == G_PULLING,
			"guard: confirm streak enters PULLING", "");
		// PULLING escalates only at max zoom, and only re-confirmed.
		ok(nextGuardPhase(G_PULLING, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, false, false) == G_PULLING,
			"guard: PULLING holds while zoom has headroom", "");
		ok(nextGuardPhase(G_PULLING, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, true, false) == G_PITCHING,
			"guard: PULLING escalates to PITCHING at max zoom", "");
		ok(nextGuardPhase(G_PULLING, V_CLEAR, 0, GUARD_RELEASE_FRAMES, false, false) == G_EASING,
			"guard: PULLING releases to EASING when clear", "");
		// PITCHING releases only on a sustained clear.
		ok(nextGuardPhase(G_PITCHING, V_OBSTRUCTED, 99, 0, true, false) == G_PITCHING,
			"guard: PITCHING holds while obstructed", "");
		ok(nextGuardPhase(G_PITCHING, V_CLEAR, 0, GUARD_RELEASE_FRAMES, true, false) == G_EASING,
			"guard: PITCHING releases to EASING", "");
		// EASING completes, or re-enters PULLING on re-obstruction.
		ok(nextGuardPhase(G_EASING, V_CLEAR, 0, 99, false, true) == G_CLEAR,
			"guard: EASING completes to CLEAR", "");
		ok(nextGuardPhase(G_EASING, V_CLEAR, 0, 99, false, false) == G_EASING,
			"guard: EASING holds until eased out", "");
		ok(nextGuardPhase(G_EASING, V_OBSTRUCTED, GUARD_CONFIRM_FRAMES, 0, false, false) == G_PULLING,
			"guard: EASING re-enters PULLING on re-obstruction", "");
		// NO_VERDICT freezes every phase (grill finding #7: never act blind).
		for (int p = G_CLEAR; p <= G_EASING; p++)
		{
			ok(nextGuardPhase(p, V_NO_VERDICT, 99, 99, true, true) == p,
				"guard: NO_VERDICT freezes phase " + p, "moved");
		}
		// Oscillation resistance: one clear frame inside PULLING does not release.
		ok(nextGuardPhase(G_PULLING, V_CLEAR, 0, 1, false, false) == G_PULLING,
			"guard: single clear frame does not release", "");
	}
```

Wire into `main()` after `testAutoCameraWriter();`:

```java
		testOrbitGuardLadder();
```

- [ ] **Step 5.2: Run the suite** — expected 0 failed.

- [ ] **Step 5.3: Create `OrbitGuard.java`**

```java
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
 * existing live-zoom path, pitch-raise via AutoCameraWriter. Never
 * writes camera targets itself (ADR-0002 rule 3).
 *
 * Obstruction test: WorldArea#hasLineOfSightTo from PLAYER to CAMERA
 * tile (the API is asymmetric per its own javadoc; this direction is
 * the deliberate, documented choice — residual false negatives
 * self-correct because the response, raising pitch, is exactly what
 * the guard would do anyway). Indoor test: TILE_FLAG_UNDER_ROOF on the
 * player's extended tile settings — the same flags core RoofRemoval
 * reads AND patches from its override data, accepted deliberately
 * (its overrides fix wrongly-mapped roofs, improving our signal; the
 * debug overlay shows the live flag for diagnosability).
 *
 * Validity guards (grill finding #7): camera tile outside the loaded
 * scene, plane mismatch, or an instanced world view => NO_VERDICT —
 * hold the current correction, never step it, never throw. The whole
 * frame body is additionally wrapped fail-open: a guard bug degrades
 * to "no correction", not a broken camera.
 */
@Slf4j
class OrbitGuard
{
	static final int PHASE_CLEAR = 0, PHASE_PULLING = 1, PHASE_PITCHING = 2, PHASE_EASING = 3;
	static final int V_CLEAR = 0, V_OBSTRUCTED = 1, V_NO_VERDICT = 2;
	static final int CONFIRM_FRAMES = 8;
	static final int RELEASE_FRAMES = 30;

	// Pull-in step per confirmed-obstructed frame while PULLING, in
	// zoom-scalar units, applied via the plugin's zoom path. The zoom
	// ceiling is the configured closeness's plateau; PULLING at max
	// means "zoom already fully in".
	static final int ZOOM_STEP = 40;
	static final int ZOOM_MAX = 1207; // measured plateau edge, 2026-07-12 logs

	// Pitch-raise goal cap: high enough to see over ground-floor walls,
	// far below vertical. JAU14. Tune in-client.
	static final int PITCH_RAISE_CAP = 2048; // 45 degrees

	private final Client client;

	private int phase = PHASE_CLEAR;
	private int obstructedStreak;
	private int clearStreak;
	private int zoomBoost; // extra closeness the guard has applied
	private int lastVerdict = V_NO_VERDICT; // for the debug overlay

	@Inject
	OrbitGuard(Client client)
	{
		this.client = client;
	}

	/** Pure. Mirrored in FirstPersonMathTest.nextGuardPhase(). */
	static int nextGuardPhase(int phase, int verdict, int obstructedStreak,
		int clearStreak, boolean zoomAtMax, boolean easedOut)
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
				if (verdict == V_OBSTRUCTED && zoomAtMax && obstructedStreak >= CONFIRM_FRAMES)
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
			int esx = lp.getSceneX() + (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
			int esy = lp.getSceneY() + (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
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
	 * One ORBIT frame. Wrapped fail-open in the caller's frame driver.
	 * plugin.applyGuardZoom(boost) re-runs the live-zoom script with
	 * closeness+boost (capped at ZOOM_MAX).
	 */
	void frame(FirstPersonPlugin plugin, AutoCameraWriter writer)
	{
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
		// NO_VERDICT: freeze both streaks.

		boolean zoomAtMax = plugin.getEffectiveCloseness() + ZOOM_STEP > ZOOM_MAX;
		// "Eased out" = the zoom boost is unwound. Pitch is deliberately
		// NOT driven back down: on EASING the guard clears its pitch goal
		// and hands pitch to the player, because steering pitch back while
		// the player may already be repositioning is exactly the
		// camera-wrestling the yield rule exists to prevent. Deviation
		// from the spec's "ease back" noted in the plan self-review.
		boolean easedOut = zoomBoost == 0;

		int prev = phase;
		phase = nextGuardPhase(phase, verdict, obstructedStreak, clearStreak, zoomAtMax, easedOut);
		if (phase != prev)
		{
			log.info("[FPV] orbit guard {} -> {} (verdict {}, streaks {}/{})",
				prev, phase, verdict, obstructedStreak, clearStreak);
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
			if (wv.getScene() != null && wv.getScene().isInstance())
			{
				return V_NO_VERDICT; // ambiguous world->scene mapping
			}

			LocalPoint playerLp = local.getLocalLocation();
			// Camera GETTER convention: X/Y horizontal, Z height.
			int camSceneX = client.getCameraX() >> 7; // /128 local units per tile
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
			// Player -> camera, the documented direction choice.
			return playerArea.hasLineOfSightTo(wv, camArea) ? V_CLEAR : V_OBSTRUCTED;
		}
		catch (RuntimeException ex)
		{
			return V_NO_VERDICT;
		}
	}
}
```

API note for the engineer: `WorldPoint.fromScene(WorldView, int, int, int)` and `Scene#isInstance()` exist in current runelite-api; if signatures moved, check the scratchpad clone `runelite/runelite-api/src/main/java/net/runelite/api/coords/WorldPoint.java` — do not guess.

- [ ] **Step 5.4: Compile** — `./gradlew compileJava -q`. `applyGuardZoom`/`getEffectiveCloseness` don't exist on the plugin yet — **expected failure** naming exactly those two methods. That's the contract for Task 7; comment nothing out. If other errors appear, fix them now.

- [ ] **Step 5.5: Commit the test file only** (main source doesn't compile until Task 7 wires the plugin):

```bash
git -C .. add firstperson/src/test/java/com/firstperson/FirstPersonMathTest.java
git -C .. commit -m "OrbitGuard ladder logic validated in standalone suite

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

(`OrbitGuard.java` gets committed with Task 7 when the tree compiles again. If you prefer every commit compiling: `git stash` the OrbitGuard file until Task 7 — either is acceptable, but never commit a non-compiling tree.)

---

### Task 6: Config changes

**Files:**
- Modify: `src/main/java/com/firstperson/FirstPersonConfig.java`

- [ ] **Step 6.1: Change the `zoomCloseness` default and description**

Replace the existing `zoomCloseness` item:

```java
	@Range(min = 896, max = 2800)
	@ConfigItem(
		keyName = "zoomCloseness",
		name = "Closeness",
		description = "How far in the orbit camera zooms. Default 1034: the operator-preferred value, sitting at the measured plateau knee — the engine stops honoring higher values around ~1200 (2026-07-12 measurements), so bigger numbers change nothing. Applies live; the camera-distance debug readout shows the effect"
	)
	default int zoomCloseness()
	{
		return 1034;
	}
```

- [ ] **Step 6.2: Add the six new items** (append before the final closing brace):

```java
	@ConfigItem(
		keyName = "eyeViewKey",
		name = "Eye view key",
		description = "Switches between the interactive orbit view and the true eye-level view (camera mode 1) while first-person is active. In eye view you cannot click NPCs or objects — the crosshair becomes a ring to show it. Same keybind advice as the toggle key"
	)
	default Keybind eyeViewKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "autoDropOnCombat",
		name = "Drop eye view on combat",
		description = "Leaves eye view for the clickable orbit view the moment combat starts — whether you attacked, something targeted you, or you took damage"
	)
	default boolean autoDropOnCombat()
	{
		return true;
	}

	@ConfigItem(
		keyName = "autoDropOnClick",
		name = "Drop eye view on click",
		description = "A left-click on the game scene while in eye view returns to the orbit view. That click is spent on the switch; the next one interacts normally"
	)
	default boolean autoDropOnClick()
	{
		return true;
	}

	@ConfigItem(
		keyName = "autoReturnToEye",
		name = "Return to eye view after combat",
		description = "After a combat-triggered drop, returns to eye view once the fight has been over for a few seconds. Only combat drops return automatically — leaving eye view by click or during a cutscene stays in orbit until you switch back yourself"
	)
	default boolean autoReturnToEye()
	{
		return true;
	}

	@ConfigItem(
		keyName = "orbitGuard",
		name = "Orbit camera collision",
		description = "In orbit view, when a wall sits between the camera and you, pulls the zoom in; if it is still blocked at maximum zoom (small rooms), gently raises the pitch until the view clears, then eases back"
	)
	default boolean orbitGuard()
	{
		return true;
	}

	@ConfigItem(
		keyName = "guardTransitionClicks",
		name = "Guard clicks after view switch",
		description = "For a fraction of a second after leaving eye view the camera is still travelling, so a click can land on the wrong thing. This absorbs scene clicks during that window (~0.4s). Passive blocking only — nothing is clicked for you, ever"
	)
	default boolean guardTransitionClicks()
	{
		return true;
	}
```

- [ ] **Step 6.3: Compile** — `./gradlew compileJava -q` (still failing only on OrbitGuard's two plugin methods if you didn't stash; confirm no NEW errors from the config).

- [ ] **Step 6.4: Commit**

```bash
git -C .. add firstperson/src/main/java/com/firstperson/FirstPersonConfig.java
git -C .. commit -m "Config: eye-view keys/toggles, closeness default 1800 -> 1034 (plateau knee, operator decision 4)

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---### Task 7: Plugin integration — state wiring, frame driver, events

This is the largest task: `FirstPersonPlugin` gains the state machine, the frame driver, the new events, and loses `driveFaceTurn`.

**Files:**
- Modify: `src/main/java/com/firstperson/FirstPersonPlugin.java`
- Create: `src/main/java/com/firstperson/FirstPersonMouseHandler.java`

- [ ] **Step 7.1: Create the mouse handler**

```java
package com.firstperson;

import java.awt.event.MouseEvent;
import javax.inject.Inject;
import net.runelite.client.input.MouseAdapter;

/**
 * Two jobs, both passive (nothing is ever synthesized):
 * 1. Click-drop: a left-press on the game scene while in EYE requests
 *    the EYE -> ORBIT transition; that press is consumed — "the click
 *    is spent on the transition" (spec).
 * 2. Settle window (grill finding #4): for SETTLE_MS after an
 *    EYE -> ORBIT drop the camera is still travelling, so scene
 *    left-presses are consumed to prevent structurally-guaranteed
 *    misclicks. Config guardTransitionClicks gates this half.
 *
 * AWT thread: this class only reads volatile state set by the plugin
 * and flags a pending transition; the client-thread frame driver acts
 * on it (ADR-0002 rule 5).
 */
class FirstPersonMouseHandler extends MouseAdapter
{
	static final long SETTLE_MS = 400;

	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	@Inject
	FirstPersonMouseHandler(FirstPersonPlugin plugin, FirstPersonConfig config)
	{
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public MouseEvent mousePressed(MouseEvent e)
	{
		if (e.getButton() != MouseEvent.BUTTON1)
		{
			return e;
		}
		if (plugin.isEyeStateForInput() && config.autoDropOnClick())
		{
			plugin.requestClickDrop();
			e.consume();
			return e;
		}
		if (config.guardTransitionClicks() && plugin.isSettlingForInput())
		{
			e.consume();
		}
		return e;
	}
}
```

- [ ] **Step 7.2: Rewire `FirstPersonPlugin.java`**

7.2a — add imports:

```java
import net.runelite.api.events.HitsplatApplied;
import net.runelite.client.input.MouseManager;
```

7.2b — add injected fields next to the existing `@Inject` block:

```java
	@Inject
	private CameraStateMachine stateMachine;

	@Inject
	private EyeCameraDriver eyeDriver;

	@Inject
	private AutoCameraWriter autoWriter;

	@Inject
	private OrbitGuard orbitGuard;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private FirstPersonMouseHandler mouseHandler;
```

7.2c — add state fields (replace the old face-turn fields `faceTarget`, `lastAutoYawTarget`, `lastFaceTurnNanos` — delete those three declarations):

```java
	// Cross-thread flags: written on AWT (mouse/hotkey), read+cleared on
	// the client thread by the frame driver (ADR-0002 rule 5).
	private volatile boolean pendingClickDrop;
	private volatile boolean pendingEyeToggle;

	// Set on every EYE -> ORBIT drop; the settle window and the
	// click-guard read it. Client-thread written, AWT read (volatile).
	private volatile long settleUntilMs;

	// Auto-return bookkeeping (client thread only): the last drop was
	// combat-triggered, and combat has been over since this timestamp.
	private boolean combatDropArmed;
	private long combatQuietSinceMs;
	private static final long AUTO_RETURN_LINGER_MS = 3000;

	// Capture-once invariant (grill finding #10).
	private boolean zoomDefaultsCaptured;
```

7.2d — replace the whole `overrideTracker` runnable with the frame driver (keep the name so registration lines don't change):

```java
	private final Runnable overrideTracker = () ->
	{
		long nowMs = System.currentTimeMillis();

		if (zoomMeasureCountdown > 0 && --zoomMeasureCountdown == 0)
		{
			logCamToEye("closeness " + config.zoomCloseness());
		}

		stateMachine.tryRestore(); // no-op unless a restore is pending

		// Consume AWT-side requests on the client thread.
		if (pendingEyeToggle)
		{
			pendingEyeToggle = false;
			toggleEyeState(nowMs);
		}
		if (pendingClickDrop)
		{
			pendingClickDrop = false;
			if (stateMachine.getState() == CameraStateMachine.CamState.EYE)
			{
				dropToOrbit(CameraStateMachine.CamEvent.SCENE_CLICK, nowMs, false);
			}
		}

		switch (stateMachine.getState())
		{
			case EYE:
				runEyeFrame(nowMs);
				return; // yaw override detector is ORBIT-only
			case ORBIT:
				runOrbitFrame(nowMs);
				break;
			default:
				return;
		}

		runOverrideDetector();
	};

	private void runEyeFrame(long nowMs)
	{
		if (!stateMachine.eyeFrame(nowMs))
		{
			onDroppedFromEye(false); // cutscene stand-down already transitioned
			return;
		}
		if (!eyeDriver.frame())
		{
			log.info("[FPV] competing focal-point writer detected - standing down to ORBIT");
			// One-time user-visible notice: another camera plugin owns mode 1.
			stateMachine.submit(CameraStateMachine.CamEvent.CONFLICT, nowMs);
			onDroppedFromEye(false);
		}
	}

	private void runOrbitFrame(long nowMs)
	{
		try
		{
			if (config.orbitGuard())
			{
				orbitGuard.frame(this, autoWriter);
			}
		}
		catch (RuntimeException ex)
		{
			// Fail-open (grill finding #7): guard bug => no correction.
			log.warn("[FPV] orbit guard frame failed", ex);
		}
		autoWriter.frame(lookHandler.isLookHeld());

		// Auto-return: combat drop, combat quiet for the linger, config on.
		if (combatDropArmed && config.autoReturnToEye())
		{
			Player local = client.getLocalPlayer();
			boolean inCombat = local != null && isCombatWorthy(local.getInteracting());
			if (inCombat)
			{
				combatQuietSinceMs = 0;
			}
			else if (combatQuietSinceMs == 0)
			{
				combatQuietSinceMs = nowMs;
			}
			else if (nowMs - combatQuietSinceMs >= AUTO_RETURN_LINGER_MS)
			{
				combatDropArmed = false;
				if (stateMachine.submit(CameraStateMachine.CamEvent.AUTO_RETURN, nowMs)
					== CameraStateMachine.CamState.EYE)
				{
					onEnteredEye();
				}
			}
		}
	}

	private void runOverrideDetector()
	{
		if (overrideGraceFrames > 0)
		{
			overrideGraceFrames--;
			overrideStreak = 0;
			cameraOverridden = false;
			return;
		}

		int actualYaw = client.getCameraYaw();
		int targetYaw = client.getCameraYawTarget();
		int yawDiff = circularDiff(actualYaw, targetYaw, JAU14_FULL_CIRCLE);

		boolean diverged = yawDiff > YAW_OVERRIDE_THRESHOLD_RAW;

		overrideStreak = diverged ? overrideStreak + 1 : 0;
		boolean wasOverridden = cameraOverridden;
		cameraOverridden = overrideStreak >= OVERRIDE_CONFIRM_FRAMES;
		if (cameraOverridden && !wasOverridden)
		{
			aimTile = null;
			log.info("[FPV] camera override DETECTED (yaw actual {} target {} diff {})",
				actualYaw, targetYaw, yawDiff);
		}
		else if (!cameraOverridden && wasOverridden)
		{
			log.info("[FPV] camera override cleared");
		}
	}
```

7.2e — state-transition helpers (new methods):

```java
	private void toggleEyeState(long nowMs)
	{
		CameraStateMachine.CamState before = stateMachine.getState();
		CameraStateMachine.CamState after =
			stateMachine.submit(CameraStateMachine.CamEvent.TOGGLE_EYE, nowMs);
		if (before == after)
		{
			return;
		}
		if (after == CameraStateMachine.CamState.EYE)
		{
			onEnteredEye();
		}
		else
		{
			onDroppedFromEye(false);
		}
	}

	private void dropToOrbit(CameraStateMachine.CamEvent event, long nowMs, boolean combatTriggered)
	{
		if (stateMachine.submit(event, nowMs) != CameraStateMachine.CamState.ORBIT)
		{
			return;
		}
		onDroppedFromEye(combatTriggered);
	}

	private void onEnteredEye()
	{
		eyeDriver.reset();
		autoWriter.reset();
		orbitGuard.reset(this, autoWriter);
		combatDropArmed = false;
	}

	/** Every EYE -> ORBIT path funnels here (any trigger). */
	private void onDroppedFromEye(boolean combatTriggered)
	{
		settleUntilMs = System.currentTimeMillis() + FirstPersonMouseHandler.SETTLE_MS;
		combatDropArmed = combatTriggered;
		combatQuietSinceMs = 0;
		// Re-apply orbit zoom: EYE ignored the varcs (spec: zoom across states).
		clientThread.invoke(() ->
		{
			if (config.lockZoom())
			{
				applyInnerZoom();
			}
		});
		// The detector needs its usual activation grace after a mode flip.
		overrideGraceFrames = OVERRIDE_GRACE_FRAMES;
	}

	// === Accessors used by the mouse handler (AWT thread) ===
	boolean isEyeStateForInput()
	{
		return active && stateMachine.getState() == CameraStateMachine.CamState.EYE;
	}

	boolean isSettlingForInput()
	{
		return active && System.currentTimeMillis() < settleUntilMs;
	}

	void requestClickDrop()
	{
		pendingClickDrop = true;
	}

	// === Accessors used by OrbitGuard ===
	/** Configured closeness plus the guard's current pull-in boost. */
	int getEffectiveCloseness()
	{
		return config.zoomCloseness() + orbitGuard.getZoomBoost();
	}

	/** Re-run the live zoom at closeness+boost. Client thread only. */
	void applyGuardZoom(int boost)
	{
		int zoom = Math.min(config.zoomCloseness() + boost, OrbitGuard.ZOOM_MAX);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX, zoom);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX, zoom);
		client.runScript(ScriptID.CAMERA_DO_ZOOM, zoom, zoom);
	}

	/** For overlays. */
	CameraStateMachine.CamState getCameraState()
	{
		return stateMachine.getState();
	}

	CameraStateMachine getStateMachine()
	{
		return stateMachine;
	}

	EyeCameraDriver getEyeDriver()
	{
		return eyeDriver;
	}

	OrbitGuard getOrbitGuard()
	{
		return orbitGuard;
	}
```

7.2f — **delete** the now-moved `driveFaceTurn()` method entirely, and replace the body of `onInteractingChanged` with the both-directions version:

```java
	@Subscribe
	public void onInteractingChanged(InteractingChanged event)
	{
		if (!active)
		{
			return;
		}
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return;
		}
		long nowMs = System.currentTimeMillis();

		// Outgoing: we engaged something combat-worthy.
		if (event.getSource() == local && isCombatWorthy(event.getTarget()))
		{
			if (config.autoDropOnCombat()
				&& stateMachine.getState() == CameraStateMachine.CamState.EYE)
			{
				dropToOrbit(CameraStateMachine.CamEvent.COMBAT, nowMs, true);
			}
			if (config.faceOpponent()
				&& stateMachine.getState() == CameraStateMachine.CamState.ORBIT)
			{
				autoWriter.armFaceTurn(event.getTarget());
			}
			return;
		}

		// Incoming (grill finding #1): something combat-worthy targeted us.
		if (event.getTarget() == local && isCombatWorthy(event.getSource())
			&& config.autoDropOnCombat()
			&& stateMachine.getState() == CameraStateMachine.CamState.EYE)
		{
			dropToOrbit(CameraStateMachine.CamEvent.COMBAT, nowMs, true);
		}
	}

	/** Incoming damage: the definitive combat signal (grill finding #1). */
	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		if (!active || !config.autoDropOnCombat()
			|| stateMachine.getState() != CameraStateMachine.CamState.EYE)
		{
			return;
		}
		if (event.getActor() == client.getLocalPlayer())
		{
			dropToOrbit(CameraStateMachine.CamEvent.COMBAT, System.currentTimeMillis(), true);
		}
	}
```

7.2g — hotkey for the eye view (next to the existing listeners):

```java
	private final HotkeyListener eyeKeyListener = new HotkeyListener(() -> config.eyeViewKey())
	{
		@Override
		public void hotkeyPressed()
		{
			// AWT thread: flag only; the frame driver transitions.
			pendingEyeToggle = true;
		}
	};
```

7.2h — `setActive(true)` block: add registrations and the state activation. After the existing `renderCallbackManager.register(renderCallback);` line add:

```java
				keyManager.registerKeyListener(eyeKeyListener);
				mouseManager.registerMouseListener(mouseHandler);
				stateMachine.submit(CameraStateMachine.CamEvent.ACTIVATE, System.currentTimeMillis());
```

Inside the existing `clientThread.invoke(...)` activation lambda, wrap the capture with the once-guard — replace `captureZoomDefaults();` with:

```java
					if (!zoomDefaultsCaptured)
					{
						captureZoomDefaults();
						zoomDefaultsCaptured = true;
					}
```

7.2i — `setActive(false)` block: add (next to the other unregisters):

```java
				keyManager.unregisterKeyListener(eyeKeyListener);
				mouseManager.unregisterMouseListener(mouseHandler);
				autoWriter.reset();
				pendingClickDrop = false;
				pendingEyeToggle = false;
				combatDropArmed = false;
				stateMachine.submit(CameraStateMachine.CamEvent.DEACTIVATE, System.currentTimeMillis());
```

and replace `faceTarget = null;` (now-deleted field) with nothing. In the deactivation `clientThread.invoke(...)` lambda, add as the FIRST line (before pitch relaxer/zoom restore):

```java
					stateMachine.tryRestore();
```

Also change `zoomDefaultsCaptured = false;` — add this line immediately after `restoreZoomDefaults();` inside that same lambda (full deactivation ends the capture epoch).

7.2j — LOGGED_IN safety net (grill finding #5). Replace `onGameStateChanged` with:

```java
	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			aimTile = null;
			return;
		}
		// Safety net: never leave the player in mode 1 with the plugin
		// off or a restore pending (ADR-0002 rule 4).
		clientThread.invoke(() ->
		{
			if (!active && client.getCameraMode() != 0)
			{
				client.setCameraMode(0);
			}
			stateMachine.tryRestore();
		});
	}
```

**STOP — ADR check:** that `client.setCameraMode(0)` call is in `FirstPersonPlugin`, which violates the single-writer rule. Route it through the machine instead — the correct version is:

```java
		clientThread.invoke(stateMachine::ensureMode0IfInactive);
```

…and add to `CameraStateMachine`:

```java
	/**
	 * LOGGED_IN safety net: the plugin reports itself inactive; if the
	 * engine is somehow still in mode 1, force the restore path.
	 */
	void ensureMode0IfInactive()
	{
		if (state == CamState.OFF && client.getCameraMode() != 0)
		{
			restorePending = true;
		}
		tryRestore();
	}
```

(The plugin's LOGGED_IN branch becomes simply `clientThread.invoke(stateMachine::ensureMode0IfInactive);` — the method ends with `tryRestore()` unconditionally, so it covers both the inactive-but-stuck case and the pending-restore case. Keep `aimTile = null` for the non-LOGGED_IN branch as shown above. Note `stateMachine::ensureMode0IfInactive` is a method reference to the state machine's own method — the semgrep rule correctly does not fire on it, since the `setCameraMode` call stays inside `CameraStateMachine.java`.)

7.2k — the aim tile is ORBIT-only (spec HUD): in `onGameTick`, extend the early-out condition:

```java
		if (!active || !config.showTileHighlight() || cameraOverridden
			|| stateMachine.getState() != CameraStateMachine.CamState.ORBIT)
```

- [ ] **Step 7.3: Compile the whole tree** (OrbitGuard from Task 5 now has its plugin methods):

Run: `./gradlew compileJava -q`
Expected: BUILD SUCCESSFUL. Chase any leftovers — usual suspects: the deleted `faceTarget` fields still referenced somewhere (`FirstPersonVitalsOverlay` does NOT use them — it tracks opponents independently), missing imports (`Player` already imported).

- [ ] **Step 7.4: Run the math suite** (unchanged files, regression check): expected 0 failed.

- [ ] **Step 7.5: Semgrep the ADR invariants**

Run (from repo root `..`): `semgrep scan --config firstperson/semgrep/ firstperson/src/ 2>/dev/null | grep -cE "❯❯❱"`
Expected: `0`. If anything fires, a camera write is outside its owner — fix the code, not the rule.

- [ ] **Step 7.6: Commit**

```bash
git -C .. add firstperson/src/main/java/com/firstperson/
git -C .. commit -m "Wire EYE/ORBIT states: frame driver, combat drops (both directions), click-drop, auto-return, settle window

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 8: RenderCallback — forced hide in EYE (32-case table)

**Files:**
- Modify: `src/main/java/com/firstperson/FirstPersonRenderCallback.java`
- Test: `src/test/java/com/firstperson/FirstPersonMathTest.java`

- [ ] **Step 8.1: Update the mirrored decision table test first**

In `FirstPersonMathTest.java`, find `testRenderCallbackDecisionTable()` and replace the mirrored `shouldDraw` + the loop with the 4-input version (16 → 32 cases):

```java
	// Mirrors FirstPersonRenderCallback.shouldDraw (Phase 1b: gains
	// eyeState — own-model hiding is FORCED in EYE regardless of the
	// config, since the camera sits inside the player's head there).
	static boolean rcShouldDraw(boolean pluginActive, boolean hideOwnModelEnabled,
		boolean isLocalPlayerRenderable, boolean eyeState)
	{
		if (!pluginActive || !isLocalPlayerRenderable)
		{
			return true;
		}
		if (eyeState)
		{
			return false;
		}
		return !hideOwnModelEnabled;
	}

	static void testRenderCallbackDecisionTable()
	{
		int hides = 0;
		for (int mask = 0; mask < 32; mask++)
		{
			boolean active = (mask & 1) != 0;
			boolean hideCfg = (mask & 2) != 0;
			boolean isLocal = (mask & 4) != 0;
			boolean eye = (mask & 8) != 0;
			boolean spare = (mask & 16) != 0; // exercises both parities of an unused bit
			boolean draw = rcShouldDraw(active, hideCfg, isLocal, eye);
			// Hidden iff: active AND local AND (config OR eye state).
			boolean expectHide = active && isLocal && (hideCfg || eye);
			ok(draw == !expectHide,
				"renderCallback: a=" + active + " cfg=" + hideCfg + " local=" + isLocal + " eye=" + eye + " spare=" + spare,
				"draw=" + draw);
			if (!draw) hides++;
		}
		// 32 combos: hide requires active AND local (fixes 2 bits, 8
		// combos remain over cfg/eye/spare) AND (cfg OR eye) => 6 of 8.
		ok(hides == 6, "renderCallback: exactly 6/32 combos hide", "got " + hides);
	}
```

- [ ] **Step 8.2: Run the suite** — expected 0 failed (the old 16-case assertions are replaced by these).

- [ ] **Step 8.3: Apply to the real class**

In `FirstPersonRenderCallback.java`, replace the `shouldDraw` method and its call:

```java
	static boolean shouldDraw(boolean pluginActive, boolean hideOwnModelEnabled,
		boolean isLocalPlayerRenderable, boolean eyeState)
	{
		if (!pluginActive || !isLocalPlayerRenderable)
		{
			return true;
		}
		if (eyeState)
		{
			// Camera at the eyes: the own model MUST be hidden or the
			// player is looking at the inside of their own head. Forced,
			// not config-gated (spec HUD section).
			return false;
		}
		return !hideOwnModelEnabled;
	}
```

and in `addEntity`:

```java
		return shouldDraw(
			plugin.isActive(),
			config.hideOwnModel(),
			isLocalPlayerRenderable,
			plugin.getCameraState() == CameraStateMachine.CamState.EYE
		);
```

- [ ] **Step 8.4: Compile + commit**

```bash
./gradlew compileJava -q
git -C .. add firstperson/src/main/java/com/firstperson/FirstPersonRenderCallback.java firstperson/src/test/java/com/firstperson/FirstPersonMathTest.java
git -C .. commit -m "Own-model hide forced in EYE state; decision table extended to 32 cases

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 9: HUD — crosshair states, debug state line

**Files:**
- Modify: `src/main/java/com/firstperson/FirstPersonOverlay.java`
- Modify: `src/main/java/com/firstperson/FirstPersonDebugOverlay.java`

- [ ] **Step 9.1: Crosshair states**

Replace `renderCrosshair` in `FirstPersonOverlay.java`:

```java
	private void renderCrosshair(Graphics2D graphics)
	{
		int cx = client.getViewportWidth() / 2 + client.getViewportXOffset();
		int cy = client.getViewportHeight() / 2 + client.getViewportYOffset();

		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

		if (plugin.isSettlingForInput())
		{
			// Camera in flight after a view switch: clicks are guarded,
			// the amber dot says "one beat". Amber = the steering accent.
			graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 120));
			graphics.fillOval(cx - 3, cy - 3, 7, 7);
			graphics.setColor(Palette.AMBER);
			graphics.fillOval(cx - 2, cy - 2, 4, 4);
			return;
		}

		if (plugin.getCameraState() == CameraStateMachine.CamState.EYE)
		{
			// Open ring: look-only. Answers "why won't it click" on
			// screen instead of in a settings page (spec HUD section).
			graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 120));
			graphics.drawOval(cx - 4, cy - 4, 9, 9);
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 230));
			graphics.drawOval(cx - 3, cy - 3, 7, 7);
			return;
		}

		// ORBIT: the original solid interactive dot.
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 120));
		graphics.fillOval(cx - 3, cy - 3, 7, 7);
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 230));
		graphics.fillOval(cx - 2, cy - 2, 4, 4);
	}
```

- [ ] **Step 9.2: Debug overlay state line**

In `FirstPersonDebugOverlay.java` `render(...)`, add a fourth line after the `line3` assignment:

```java
		String line4 = String.format("state %s  mode %d  guard p%d v%d boost %d  resets %d",
			plugin.getCameraState(), client.getCameraMode(),
			plugin.getOrbitGuard().getPhase(), plugin.getOrbitGuard().getLastVerdict(),
			plugin.getOrbitGuard().getZoomBoost(),
			plugin.getStateMachine().getRecentResetCount());
```

and render it — change `int height = PAD + 3 * LINE_HEIGHT + PAD / 2;` to `4 * LINE_HEIGHT`, and after the `line3` drawString add:

```java
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 200));
		graphics.drawString(line4, x, y + 3 * LINE_HEIGHT);
```

- [ ] **Step 9.3: Compile, full suite, commit**

```bash
./gradlew compileJava -q
javac src/test/java/com/firstperson/FirstPersonMathTest.java && java -cp src/test/java FirstPersonMathTest | tail -3
git -C .. add firstperson/src/main/java/com/firstperson/FirstPersonOverlay.java firstperson/src/main/java/com/firstperson/FirstPersonDebugOverlay.java
git -C .. commit -m "HUD: crosshair dot/ring/settling states, debug overlay state line

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 10: Documentation

**Files:**
- Modify: `SETTINGS.md`
- Modify: `README.md`

- [ ] **Step 10.1: SETTINGS.md**

Add a new section after the Closeness deep-dive:

```markdown
## Eye view (Phase 1b)

| Setting | What it does |
|---|---|
| **Eye view key** | Switches between the orbit view (clickable) and the true eye-level view. In eye view the camera sits at your character's eyes — real first person — but the engine treats it as a spectator camera: **you cannot click NPCs or objects**. The crosshair becomes an open ring to say so. |
| **Drop eye view on combat** | Combat returns you to the clickable view automatically — whether you attacked, something targeted you, or you took damage. |
| **Drop eye view on click** | A left-click on the scene in eye view switches back to orbit. That click is spent on the switch. |
| **Return to eye view after combat** | A few seconds after a combat-triggered drop ends, eye view resumes. Only combat drops auto-return. |
| **Orbit camera collision** | In orbit view, walls between the camera and you pull the zoom in; small rooms that stay blocked gently raise the pitch until the view clears. |
| **Guard clicks after view switch** | Absorbs scene clicks for ~0.4s after leaving eye view while the camera is still travelling — prevents clicking the wrong thing mid-flight. Passive; nothing is ever clicked for you. |

**Closeness default is now 1034** (was 1800): measured 2026-07-12, the
engine stops honoring the scalar around ~1200 — cam-to-eye froze at
~1062 units across 973–1207 — so 1034 is the operator-preferred value
at the plateau knee. Higher values changed nothing.

**Known incompatibility:** Zoinkwiz's "First Person" plugin also
drives the mode-1 camera per frame. Running both makes them fight;
this plugin detects the fight, stands down to orbit, and says so in
the log. Run one or the other.
```

- [ ] **Step 10.2: README.md**

In `README.md` (the `firstperson/` one), find the "Phase 1b, not started" section and add at its top:

```markdown
**Update 2026-07-17: Phase 1b is designed and in progress.** Spec:
`../docs/superpowers/specs/2026-07-16-phase1b-true-eye-design.md`;
ADR: `../adr/0002-two-state-camera-eye-orbit.md`. The closeness
plateau was measured (2026-07-12 logs: cam-to-eye frozen ~1062 units
across closeness 973–1207 — mode 0 bottoms out 7–8 tiles out), which
settled the route: camera mode 1 with a focal-point driver, hybrid
EYE/ORBIT states. **Correction to the GPU-route paragraph below:** the
claim that Zoinkwiz's repo never contained GPU code was wrong — the
git history shows it was built (`dc73923`), then deliberately removed
(`52eb70a`, `5a45682`); it survives on branches `gpu-2` and
`gpu-with-detached` as a full GPU-plugin fork (~35 files). That
removal strengthens the mode-1-first decision.
```

- [ ] **Step 10.3: Commit**

```bash
git -C .. add firstperson/SETTINGS.md firstperson/README.md
git -C .. commit -m "Docs: eye view settings, closeness 1034 rationale, Zoinkwiz GPU-history correction

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 11: Final verification

- [ ] **Step 11.1: Full standalone suite**

Run: `javac src/test/java/com/firstperson/FirstPersonMathTest.java && java -cp src/test/java FirstPersonMathTest | tail -5`
Expected: summary with **0 failed** (count will be ~117 + ~60 new).

- [ ] **Step 11.2: Clean compile**

Run: `./gradlew compileJava -q`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 11.3: Semgrep both directions**

```bash
cd .. && semgrep scan --config firstperson/semgrep/ firstperson/src/ 2>/dev/null | grep -cE "❯❯❱"
```
Expected: `0`. Then the positive control — temporarily add `client.setCameraMode(1);` anywhere in `FirstPersonOverlay.java`, re-run, expect `1`, **revert the line**, re-run, expect `0`.

- [ ] **Step 11.4: Dev-client smoke launch** (operator-attended — this is the start of the characterization session, spec Testing section):

Run: `./gradlew run`
The seven characterization items live in the spec; the debug overlay's new state line and the `[FPV]` state/guard/conflict log lines are the instruments. Nothing in this plan depends on the answers — they tune `ORBIT_DISTANCE_AT_PITCH_0`, `EYE_HEIGHT_UNITS`, governor constants, and `ZOOM_MAX`.

- [ ] **Step 11.5: Report**

Summarize to the operator: tests count, semgrep result, which tunables await the characterization session.

---

## Plan self-review notes (done at write time)

- **Spec coverage:** transitions incl. incoming combat + hitsplat (T7), governor (T3), settle window + click guard (T7.1), verified restore + LOGGED_IN net (T3, T7.2j), conflict detection (T2.3, T7.2 runEyeFrame), capture-once (T7.2h/i), guard validity + ladder (T5), roof flag (T5), single writer (T4 + semgrep), forced hide in EYE (T8), crosshair/debug HUD (T9), aim-tile ORBIT-only (T7.2k), closeness 1034 (T6), docs incl. Zoinkwiz incompatibility + GPU correction (T10), ADR enforcement re-verified (T11.3).
- **Known deviation 1:** Task 5 commits a test-only step because `OrbitGuard` needs plugin methods that land in Task 7; the tree compiles again at 7.3. Executor may stash instead.
- **Known deviation 2 (spec "ease back"):** on EASING the guard unwinds its zoom boost but does NOT drive pitch back down — it clears the pitch goal and returns pitch to the player. Driving pitch against a player who may already be repositioning is the camera-wrestling the yield rule forbids. If play testing wants a true pitch ease-back, store the pre-guard pitch and submit it as a goal — one-line change in `OrbitGuard.frame` EASING branch.
- **Deliberately NOT in this plan (spec says so):** GPU route, weapon viewmodel, any input synthesis, head-bob/audio. Auto-return after *click*-drops: spec says combat-drops only — implemented exactly that way.
- **The characterization session is the acceptance gate:** in-client behavior of mode 1 is closed-source; the plan ships instrumented, tunable defaults rather than pretending certainty.
