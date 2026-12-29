# Eye View as Home: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. The operator's rules
> call for building inline, one task at a time, with at most one other Claude running. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make eye view the place you play from: `3` glides into it, holding `3` leans out so you can attack, and nothing else pulls you out.

**Architecture:** The hard arithmetic moves into four small classes with no RuneLite types (`PitchFloor`, `Glide`, `ReachFraming`,
`EyeKey`), so it is tested directly. `FirstPersonPlugin` wires them to frames, keys and events. `CameraStateMachine` stays the only owner of
the camera mode and `EyeCameraDriver` the only writer of the focal point.

**Tech Stack:** Java 11, Gradle 8.10 wrapper, RuneLite client API 1.13.10, JUnit 4.12, Semgrep.

**Spec:** `docs/superpowers/specs/2026-12-28-eye-view-home-design.md`, approved 2026-12-28. Its evidence folder holds the logs and the spike
patch. The patch is reference only; do not apply it.

## Global Constraints

- ADR-0002: `setCameraMode` only in `CameraStateMachine`; `setCameraFocalPoint*` only in `EyeCameraDriver`; yaw and pitch targets only in
  `AutoCameraWriter`, `FirstPersonLookHandler` and `FirstPersonPlugin`. Every exit restores mode 0 and reads it back.
- Camera writes happen on the client thread. Key and mouse handlers only set flags.
- ADR-0003 is binding and wins over this plan where they differ.
- Nothing is ever clicked, sent or added to a menu for the player. Clicks are only let through or swallowed.
- Never write another plugin's settings. No reflection in product code.
- Units: 16384 per circle, 1024 = 22.5° down, 1 = level; 128 units = one tile. **Heights are negative upwards.**
- Eye 200 units above the ground and 64 behind the true position. Zoom range in eye view and reach: 128 to 896.
- No comments in new code except a constraint outside our control, with its source.
- New tests go in JUnit against the real classes. `FirstPersonMathTest` holds copies of logic, so only update it where a copy goes stale.
- Work on branch `feat/eye-view-home` in its own worktree, from `master`. End commit messages with
  `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`.

**The checks,** run from the worktree root and called "the checks" below. All passed on `master` on 2026-12-28 (7 JUnit tests, 243 maths
assertions, Semgrep clean):

```bash
S=$(mktemp -d)
firstperson/gradlew --offline -p firstperson test > "$S/t.log" 2>&1; echo junit=$?
javac -d "$S" firstperson/src/test/java/com/firstperson/FirstPersonMathTest.java && java -cp "$S" FirstPersonMathTest > "$S/m.log" 2>&1; echo math=$?
semgrep scan --metrics off --error --config firstperson/semgrep/ firstperson/src/ > "$S/s.log" 2>&1; echo semgrep=$?
```

Single test class: add `--tests '*NameTest'` to the first command.

## Review Focus

The spec does not mention these, and each could bite a player. The task that owns the code tests it.

1. **`3` typed into chat or an amount box** must not change the view. (Task 3)
2. **Look mode already on when `3` is pressed** must still be on after `3` is released. (Task 5)
3. **The window loses focus while `3` is held:** you go back to your eyes and the hidden NPCs return. (Task 5)
4. **The core Camera plugin's settings change, or it is switched off, mid-play:** looking up still works. Its code turns the pitch relaxer
   off in both cases (`CameraPlugin.java`, `copyConfigs` and `shutDown`). (Task 2)
5. **Logout, world hop or an error during a glide or reach** lands in the normal camera, with no glide and nothing hidden. (Task 3)

## Files

| File in `firstperson/src/main/java/com/firstperson/` | Job |
|---|---|
| `PitchFloor.java` (new) | Predicts the pitch the engine will draw; keeps our target above its floor |
| `Glide.java`, `Framing.java`, `GlideSpeed.java` (new) | Where the camera is between two framings at a given time |
| `EyeKey.java` (new) | Turns presses and releases of `3` into tap or hold |
| `EyeKeyListener.java` (new) | Decides whether a press of `3` is ours or belongs to what is being typed |
| `ReachFraming.java` (new) | Zoom and tilt for the reach camera |
| `EyeClicks.java` (new) | Which clicks may pass in eye view |
| `EyeCameraDriver.java` | Places the eye, using `PitchFloor` and a glide progress |
| `CameraStateMachine.java` | Two new events |
| `FirstPersonPlugin.java`, `FirstPersonConfig.java`, `FirstPersonLookHandler.java`, `FirstPersonMouseHandler.java`, `FirstPersonRenderCallback.java` | Wiring |

Tests go in `firstperson/src/test/java/com/firstperson/`. `FakeClient.java` holds the scripted client that `LookAndZoomFeelTest` has today.

---

### Task 0: ADR-0003, grilled and signed off

**Files:** Create `adr/0003-eye-view-is-home.md` from `~/.claude/templates/adr/TEMPLATE.md`. Read `~/.claude/rules/controls.md` first.

- [x] **Step 1:** Create the worktree and branch with superpowers:using-git-worktrees. Move in the untracked spec, its evidence folder and this
  plan, and commit them as `docs: design and plan for eye view as home`.
- [x] **Step 2:** Draft the ADR, status Proposed. It supersedes ADR-0002 rule 6 and extends rule 3. Decisions, one numbered rule each:
  1. Eye view is the home state. The only automatic exits are cutscene, conflict, error and logout, plus the two optional drops (combat,
     click), both off by default.
  2. The player's own key may go from OFF straight to EYE. Turning on with the toggle key still lands in ORBIT.
  3. `FirstPersonPlugin` may write the pitch target during a glide, the settling after it, a reach, and the ease after a tap. The player's
     own look input always wins.
  4. In EYE, a click on an NPC, player, object, ground item or boat is swallowed. `Walk here` passes only while its setting is on.
  5. NPCs are hidden only while the reach key is physically held.
- [x] **Step 3:** Run `grill-with-threat-model` on it. Make it attack: being attacked no longer drops you out (this reverses finding 1 of the
  July grill); a lost key release; ground clicks in a detached camera against Jagex's guidelines; hidden NPCs as an unfair advantage or a
  danger. Record each finding and its answer in the ADR.
- [x] **Step 4:** Have one fresh-context reviewer with no stake check the ADR against the spec.
- [x] **Step 5: Stop.** The operator signs off. If the grill changes a rule, update the spec and the affected tasks first. Then set the
  status to Accepted, add "Rule 6 superseded by ADR-0003" to ADR-0002's `Superseded-by` line only, and commit.

---

### Task 1: The view stays still while you look

**Files:** Create `PitchFloor.java`, `PitchFloorTest.java`, `FakeClient.java`, `firstperson/src/test/resources/turns.csv.gz`,
`docs/superpowers/specs/2026-12-28-eye-view-home-evidence/extract_turns.py`. Modify `EyeCameraDriver.java`, `FirstPersonPlugin.java`
(`runEyeFrame`), `LookAndZoomFeelTest.java`.

**Interfaces, produced:**

```java
final class PitchFloor {
	void reset();
	void observe(int drawnPitch, long nanos);   // frame end, before we write
	int easeTowards(int wanted);                // pitch target to write now
	void noteTarget(int pitchTarget);           // frame end, after all writes
	int nextDrawnPitch();                       // what the engine will draw next frame
}
// EyeCameraDriver
static final int LEAN_BACK_UNITS = 64;
static double orbitDistance(int pitch);
void observe(long nanos);
int easePitch(int wanted);
void noteTargets();
boolean frame();                               // from BeforeRender; false = competing writer
```

- [x] **Step 1:** Move the scripted client from `LookAndZoomFeelTest` into `FakeClient` (package-private; fields for varcs, zoom, targets,
  drawn pitch, mouse, focal point, camera mode, player, opponent). Run the checks: still 7 passing.
- [x] **Step 2:** Write `extract_turns.py`: read the `[TRACE]` lines of rounds 4 and 5, and write
  `tenthMs,drawnYaw,yawTarget,drawnPitch,pitchTarget`, taking the last number of each group as drawn and the first as target. Leave an empty
  line between the rounds. Produce `turns.csv.gz`.
- [x] **Step 3:** Write the failing tests in `PitchFloorTest`:
  - `placedPitchMatchesRecordedFrames`: replay the file, skipping pairs more than 150 ms apart and still frames. 99% of predictions are
    within 5 units. A replay of the rule in Python gave 3 and 4 for the two rounds, against 746 and 544 without the floor rule.
  - `yawNeedsNoPrediction`: on the same frames, drawn yaw equals the previous frame's yaw target, with 0 exceptions.
  - `settlingStaysAboveTheFloor`: simulate an engine floor starting at 1024, 750 and 1 that keeps 79/80 of its height above 1 every 20 ms,
    drawing `max(target, floor)`, at frame lengths 20, 28 and 40 ms. Start with
    drawn pitch and target at the floor, or 400 when the floor is 1, and ease the wanted pitch to 1 over 250 ms. Assert at most one frame
    has a target below the floor, and that after the fifth step no step is more than 2 units larger than the one before.
  - `settlesFastWhenTheFloorIsLow`: same simulation, floor 1, starting pitch 400: at or below 50 within 250 ms.
- [x] **Step 4:** Run them. Expected: compile failure, no `PitchFloor`.
- [x] **Step 5:** Implement `PitchFloor`. The floor is only visible when the engine draws above our target, so one frame has to dip below it:

```java
int easeTowards(int wanted)
{
	if (drawn > Math.max(1, notedTarget)) { seenFloor = drawn; seenNanos = now; }
	if (seenFloor < 0) return wanted;
	double floor = 1 + (seenFloor - 1) * Math.pow(79 / 80.0, (now - seenNanos) / 20_000_000.0);
	double twoTicks = 1 + (floor - 1) / 40;
	return Math.max(wanted, Math.min(drawn, (int) Math.ceil(floor + twoTicks)));
}
```

  `nextDrawnPitch()` returns, in order: the drawn pitch if there is no noted target; the drawn pitch if it has not moved for two frames and
  is below the noted target (the engine's upper limit); otherwise the larger of the noted target and, when the last frame drew above its
  target, `drawn - (drawn - 1) * ticks / 80`, where `ticks` is the last frame's length over 20 ms, at most 6.
- [x] **Step 6:** Use it in `EyeCameraDriver`: yaw is the noted yaw target, pitch is `nextDrawnPitch()`, and the eye sits
  `LEAN_BACK_UNITS` behind along the yaw. Delete `placementPitch`, `logYawLag` and their fields. Call `frame()` from a new
  `onBeforeRender` subscriber while in EYE. `runEyeFrame` calls `observe`, writes `easePitch(...)`, then `noteTargets`, and acts on a
  competing writer reported since the last frame.
- [x] **Step 7:** Change `eyeStaysPutWhenTheEnginePinsThePitch` to run `observe`, `noteTargets` and `frame` each frame. It must still pass,
  and must fail if the two-frame rule is removed. Add `orbitDistanceMatchesTheTables`: 750, 936, 1229 and 2669 (±1) at pitch 1, 400, 1024
  and 4096.
  Built with two changes. `easeTowards` returns the wanted pitch once the estimated floor rounds to level, because the formula in Step 5 never goes below 3.
  `runEyeFrame` remembers the pitch the player asked for (`wantedEyePitch`), because easing overwrites the target; Task 4 builds on that.
- [x] **Step 8:** Run the checks; all pass. Commit `fix: place the eye for the angle the engine will draw`.

---

### Task 2: Looking up is ready before you need it

**Files:** Create `PitchRelaxerTest.java`, `PluginRig.java`. Modify `FirstPersonPlugin.java`, `FirstPersonLookHandler.java`.

**Interfaces, produced:** `int FirstPersonPlugin.highestLook()`, the lowest pitch number the look keys may write. 1 in eye view; 1 when
*Relax pitch* is on; otherwise 1024.

- [x] **Step 1:** Write the failing tests:
  - `relaxerIsOnFromPluginStartToPluginStop`: on after `startUp`, still on after switching first person on and off, and after changing
    *Relax pitch*.
  - `stoppingGivesBackTheCameraPluginsChoice`: after `shutDown` it is on only when the Camera plugin is enabled and its
    `zoom.relaxCameraPitch` is true. Cover all four combinations, and neither value being set (off).
  - `cameraPluginCannotSwitchItOff`: a `ConfigChanged` in group `zoom`, and a `PluginChanged` event, each turn it back on.
  - `normalCameraStillStopsAtTheOldLimit`: with *Relax pitch* off, look input in the normal camera stops at 1024, and activating with the
    toggle key writes 1024, not 300. If the player has already dragged to 500, steering does not jump to 1024.
  - `eyeViewLooksUpToLevel`: with *Relax pitch* off, look input in eye view reaches 1.
- [x] **Step 2:** Run them and watch them fail.
- [x] **Step 3:** Implement. The Camera plugin counts as enabled only when `runelite.cameraplugin` is `true`; it is off by default
  (`CameraPlugin.java:71`). Read both values through
  `ConfigManager`. Re-apply with `clientThread.invokeLater`, so it runs after the Camera plugin's own handler. The look handler clamps at
  `min(highestLook(), current target)`. Remove the relaxer calls from `setActive` and the `relaxPitch` case.
  Built with one addition. RuneLite calls subscribers of equal priority in class-name order, so ours ran before the Camera plugin's and
  `invokeLater` could still lose the race. `onConfigChanged` now has priority -1. `PluginRig` runs the real plugin beside the real Camera
  plugin on RuneLite's own event bus and settings store; use it for `EyeViewFlowTest`.
- [x] **Step 4:** Rewrite `lookingUpStopsAtTheEngineLimitUnlessRelaxed` only if its fake needs it. Its meaning, for the normal camera, stays.
- [x] **Step 5:** Run the checks; commit `feat: keep the pitch limit low while the plugin is enabled`.

---

### Task 3: `3` goes straight to eye view, and fights leave you there

**Files:** Create `EyeKey.java`, `EyeKeyTest.java`, `EyeViewFlowTest.java`. Modify `CameraStateMachine.java`, `FirstPersonPlugin.java`,
`FirstPersonConfig.java`, `FirstPersonMathTest.java` (its copy of `nextState`).

**Interfaces, produced:**

```java
final class EyeKey {                      // all methods synchronized: AWT writes, client thread takes
	static final long TAP_MS = 300;
	enum Release { NONE, TAP, HOLD }
	void pressed(long nowMs);
	void released(long nowMs);
	void clickLanded();                   // makes the current press a hold
	boolean takePress();
	Release takeRelease();
	boolean isDown();
	void clear();                         // a press still held does nothing until released
}
// Added while building, for text in the chat line (ADR-0003 rule 3):
//   EyeKey.pressedIntoChat(nowMs) and boolean takeHeldPress(nowMs), true once that press has lasted TAP_MS
// EyeKeyListener (new file): decides who owns a press as it goes down, and calls EyeKey
// FirstPersonPlugin.eyeFrameFailed(ex): any per-frame path reports here; the frame driver then submits FORCED_EXIT
// CameraStateMachine.CamEvent gains ACTIVATE_EYE (OFF -> EYE) and FORCED_EXIT (EYE -> ORBIT, treated as a stand-down)
// FirstPersonPlugin: LongSupplier nanoClock = System::nanoTime;   package-private, replaced in tests
```

- [x] **Step 1:** Write the failing `EyeKeyTest`: released at 299 ms is `TAP`; at 300 ms is `HOLD`; at 100 ms after `clickLanded()` is `HOLD`;
  each take returns its value once; after `clear()` repeated presses do nothing until a release or lost focus; repeated presses while held are one press.
- [x] **Step 2:** Write the failing `EyeViewFlowTest`, driving the real plugin with `FakeClient` and `nanoClock`:
  - `threeFromNormalPlayGoesToEyeView`: OFF, press: state EYE, camera mode 1. Pressing the toggle key from OFF: ORBIT.
  - `typingThreeReachesTheGame`: one case per line of ADR-0003 rule 3, each checking the view and whether the key event was consumed. Dialogue or
    amount box open: left to the game in every state. Chat text outside eye view: left to the game. Nothing open: consumed, view changes.
  - `aReleaseIsAlwaysHandled`: press, a dialogue opens, release: the press still ends.
  - `noEyeViewOnABoatOrLoggedOut`: from OFF and from ORBIT the press does nothing; stepping onto a boat in EYE gives ORBIT and mode 0.
  - `beingAttackedKeepsYouInEyeView`: with default settings, an NPC targeting you, a hitsplat, and you attacking all leave EYE. With *Drop
    eye view on combat* on, each one drops you.
  - `logoutLandsInTheNormalCamera`: `LOGIN_SCREEN` and `HOPPING` in EYE give ORBIT and mode 0. `LOADING` changes nothing.
  - `anErrorInAnEyeFrameLandsInTheNormalCamera`: make the fake throw from `getLocalPlayer` once in `onBeforeRender` and once in the frame
    driver, and once in the render callback. Each gives ORBIT and mode 0, and the next press of `3` works.
- [x] **Step 3:** Run them and watch them fail.
- [x] **Step 4:** Implement. Register the eye key in `startUp` and unregister it in `shutDown`, not in `setActive`. Use our own `KeyListener`: `HotkeyListener` consumes
  every matching press and its typed character. Decide inside the key handler, before the game sees the key, reading chat and dialogue state as
  `KeyRemappingPlugin.chatboxFocused`, `isDialogOpen` and `isOptionsDialogOpen` do. Each per-frame path catches its own errors and submits
  `FORCED_EXIT`, and key handling runs before anything that can throw. Default `autoDropOnCombat` and `autoDropOnClick` to `false`. For now a press in EYE leaves at
  once, as today.
- [x] **Step 5:** Run the checks; commit `feat: eye view key works from normal play, combat no longer drops it`.

---

### Field notes: the operator played Tasks 1 to 3, 2026-12-28

Eye zoom 235, *Relax pitch* off, *Lock zoom* off. Source: the client log of 16:35 to 16:47 and nine screenshots. Sizes are read off the screenshots.

- `[measured]` 42 view changes, all from the player's keys. No automatic exit and no failed frame. `3` works with the chat box collapsed.
- `[operator]` "when going back into 3 again the head is cut off until i look up again" (Hill Giant). `[measured]` Eye view starts at the
  normal camera's tilt: 2 s after entering, the pitch was between 1 and 1581. The remembered look height in Task 4 is the fix.
- That will not always be enough. In the cut-off screenshot the pitch had been 91 three seconds earlier, and 1 is the limit. `[assumed]` The
  same giant fits at eye zoom 128, where things are drawn 25% smaller (from the fitted scale). A saved 235 overrides the new default.
- `[operator]` Liked the sizes of the giant rat in both views, in two pairs of screenshots. The rat was 20 to 30% larger in the normal camera. The
  Hill Giant was about half its eye view size there. Compare both when tuning Task 5's reach zoom.
- `[operator]` Asked whether players standing in front of an NPC could be hidden (another player covered Death in the normal camera), then
  decided the same day to add it as an optional setting after Task 5. See Task 5b.

---

### Task 4: The glide

**Files:** Create `Glide.java`, `Framing.java`, `GlideSpeed.java`, `GlideTest.java`. Modify `EyeCameraDriver.java`, `FirstPersonPlugin.java`,
`FirstPersonConfig.java`, `EyeViewFlowTest.java`, `LookAndZoomFeelTest.java`.

**Interfaces.** Consumes Task 1's driver and Task 3's `nanoClock`. Produces:

```java
enum GlideSpeed { OFF(0, 0), QUICK(150, 90), NORMAL(250, 150), SLOW(400, 240); final int inMs; final int outMs; }
final class Framing { final int zoom; final int pitch; final double cameraUnits; }   // units = camera to player
final class Glide {
	static final double LOG_SCALE_PER_ZOOM = 0.00271;
	Glide(Framing orbit, Framing eye, double targetUnits, int inMs, int outMs, boolean outward, long nowNanos);
	void reverse(long nowNanos);
	boolean isOutward();
	boolean isDone(long nowNanos);
	double progress(long nowNanos);       // 0 = orbit, 1 = eye; smoothstep in time
	int zoom(long nowNanos);
	int pitch(long nowNanos);
}
// EyeCameraDriver: frame() becomes frame(double progress); void beginGlide() remembers the orbit focal point relative to the player
// FirstPersonConfig: GlideSpeed glideSpeed(), key "glideSpeed", name "Glide", default NORMAL; eyeZoom default 128
```

- [x] **Step 1:** Write the failing `GlideTest`:
  - `endsAreExact`: at start and end, zoom and pitch equal the two framings, for every speed and both directions. `OFF` is done at once.
  - `sizeOnScreenChangesEvenly`: size is `e^(0.00271 * zoom) / (targetUnits + cameraUnits at that progress)`. Its logarithm is linear in
    progress, within one zoom step.
  - `reversingContinuesFromWhereItIs`: reverse at 30% of the time inward. Progress is unchanged at that instant and falls from there.
- [x] **Step 2:** Implement `Glide`. Camera distance is linear in progress. Reversing at time fraction `t` starts the other direction at
  `1 - t`. Zoom solves the size rule above for the current distance.
- [x] **Step 3:** Write the failing flow tests:
  - `glidesInOverAQuarterSecond`: at 0 ms the focal point is the normal camera's; at 250 ms the camera is at the eye.
  - `forcedExitIsACut`: a cutscene, conflict, error, logout or plugin off during a glide gives mode 0 on that frame, with the player's zoom.
  - `rememberedLookHeight`: first entry aims for pitch 1. Look to 600, leave, enter: it aims for 600. Restart the plugin: 1 again.
  - `lookingAroundEndsTheSettling`: input during settling is kept, and we stop writing pitch.
  - `scrolledZoomIsSaved`: scroll to 300 in eye view, leave: `eyeZoom` is saved as 300, and not written when unchanged.
- [x] **Step 4:** Implement. On entry build the glide from the current framing to eye zoom and remembered pitch. Each eye frame writes zoom,
  then `easePitch(glide pitch)`. After the glide, keep easing until the remembered pitch is reached or the target is not the one we last
  wrote. After the glide set both zoom maximums to 896 so scrolling works. For now a press in EYE glides out to the player's own framing.
  During a glide, reach or ease `AutoCameraWriter` holds no pitch goal, and the indoor view, orbit guard and combat zoom do not run; afterwards they
  start afresh (`indoorEngaged` and its streaks reset). Test it.
- [x] **Step 5:** `leavingEyeViewGivesBackThePlayersOwnZoom` now expects 128 on entry with default settings, and the player's own zoom and
  limits once the glide out is done.
- [x] **Step 6:** Run the checks; commit `feat: glide between the normal camera and eye view`.

**Decided while building:**
- `EyeCameraDriver` also has `beginGlideOut()`. The glide out ends centred on the player, as in the spike, because the point remembered on entry
  can trail a running player.
- `PitchFloor.observe` also takes the current target. Without it, a view dragged down with the mouse read as the engine's limit, and the glide out
  stopped short of the player's own tilt.
- Pressing `3` during a glide reverses it already. Task 5's `pressingAgainDuringAGlideReversesIt` still has to cover the reach.
- The automatic return after a fight cuts, because the design says only the player's own key glides.
- *Press `1`* forgets the look height: the design keeps it "until the plugin is turned off" and calls `1` turning the plugin off.
- A forced exit gives back the player's zoom but leaves the tilt where it was, as before. ADR-0003 rule 4 lists no pitch write there.
- The zoom tests moved from `LookAndZoomFeelTest` to `EyeViewFlowTest`, which runs the real plugin with its real defaults.

---

### Field notes: the operator played Task 4, 2026-12-28

Eye zoom 128, *Glide* Slow, *Lock zoom* off, *Relax pitch* off, *Face opponent* on. Source: the client log from 17:28, six screenshots.

- `[operator]` Turning left and right with the arrow keys is "kinda breathing/glitching", "not too bad tho", in the normal camera.
  `[measured]` One cause, found on the real plugin with a scripted client: in a fight, *Face opponent* turned the view back against the arrow
  keys, because it gave way only to the look key. One backward jerk per fight at 30 and 50 fps, and a steady pull at 100. Fixed; see
  `FaceOpponentTest`. `[assumed]` If it still breathes outside a fight, the next suspect is uneven ground raising the camera's tilt as it
  swings round. Record tilt and distance per frame in the normal camera before changing anything.
- `[operator]` Asked to pick up items by clicking in eye view. ADR-0003 rule 5 stays: taking an item is world interaction in a detached
  camera. Reaching covers it, so Task 8 must test that a click on a ground item makes a short press a reach.

**Second and third runs, the same evening.** Recording and script: `round6-arrows.log.gz` and `arrows.py` in the evidence folder.

- `[operator]` After b088a24, "all looked good"; clipping was first reported as gone, then found in three screenshots, see below. Before it, all four arrow keys shook around hills. That commit made the
  plugin turn the camera whichever way *left looks left* is set; the game's own arrow keys no longer do.
- `[measured]` While steering, no frame turned or tilted back against the one before, in either view, standing or moving. In eye
  view the camera was 63 units from the eyes in the middle case, and within 72 in 95% of frames. The suspected lift of the tilt over slopes did not show up in the normal camera.
- `[operator]` "Osman on the corner of my screen", near the scimitar seller. `[measured]` Those three screenshots were at eye zoom 128, the
  widest lens, looking 26 degrees down; talking to Osman, which looked good, was at 339. `[assumed]` The leaning figure is wide-lens
  stretch, and the grey wedge in the bottom left corner, which the operator confirms is the sky colour, is ground the game does not draw that far to the side. Not changed: 128 is what
  shows a giant's head.
- `[operator]` Clipping in three screenshots (18:49:27, 18:49:35, 18:49:49): the wall beside you ends in a straight cut, and the top of a doorway
  is missing. `[source]` RuneLite's GPU plugin passes 50 to `Mat4.projection`, which puts `2 * n` in the matrix, so nothing closer than 100
  units is drawn (read at 1.13.8; 1.13.10 passes the same 50). `[measured]` `near_cut.py`: at 100 the wall lands within 12 units of the tile
  edge in both wall shots, and the doorway is cut at 70 px where the screenshot shows about 62. 50 and 150 fit the walls worse.
  **Not the 64-unit lean:** a wall runs past the camera wherever it stands along it, so moving forward or back does not help. Only a narrower
  lens (about 550 when standing mid-tile, too narrow for fights) or an eye pushed sideways off the wall would, and in a corridor there is
  nowhere to push it. Left alone for now. `[assumed]` RuneLite's renderer without the GPU plugin cuts closer; not tested.
- `[operator]` The eye view key does nothing in a dialogue, and `` ` `` was suggested instead of `3`. Changing the key is not enough, because
  ADR-0003 rule 3 gives every key to the game there. Built as ADR-0004, accepted the same day: the key gets
  through unless it is a digit or space, or a typing box is open.

---

### Task 5: Hold `3` to reach, tap to stay out

**Files:** Create `ReachFraming.java`, `ReachFramingTest.java`. Modify `FirstPersonPlugin.java`, `FirstPersonLookHandler.java`,
`FirstPersonMouseHandler.java`, `FirstPersonRenderCallback.java`, `EyeViewFlowTest.java`, `FirstPersonMathTest.java` (its copy of
`shouldDraw`).

**Interfaces.** Consumes `EyeKey`, `Glide`, `Framing`, `EyeCameraDriver.orbitDistance`. Produces:

```java
final class ReachFraming {
	static final int LOWEST_PITCH = 400;
	static int zoom(int eyeZoom, int eyeScale, int viewportHeight, int pitch,
		double targetUnits, double targetHeight, double focusHeight);
}
// FirstPersonPlugin
boolean isReaching();                     // glide out, held reach, and glide back, until in the eyes
boolean isBehindTheEyes(NPC npc);
boolean isGlidingOutForInput();
// FirstPersonLookHandler: void setReachLook(boolean on);   separate from setLookHeld; either one steers
```

- [x] **Step 1:** Write the failing `ReachFramingTest`, eye zoom 128 at scale 472, pitch 400, focus height 85 (±1 each):

| Viewport height | Target units | Target height | Zoom | Limited by |
|---|---|---|---|---|
| 600 | 200 | 240 | 542 | head fits |
| 1200 | 200 | 240 | 667 | same size |
| 600 | 300 | 400 | 321 | head fits |
| 1200 | 1200 | 240 | 322 | same size |

- [x] **Step 2:** Implement it, clamped to 128 to 896. `o` is `orbitDistance(pitch)`, `t` the pitch in radians, `a = targetHeight - focusHeight`:

```java
double sameSize = eyeZoom + Math.log((targetUnits + o) / (targetUnits + LEAN_BACK_UNITS)) / LOG_SCALE_PER_ZOOM;
double headUp = targetUnits * sin(t) + a * cos(t);
double headDepth = o + targetUnits * cos(t) - a * sin(t);
double headFits = eyeZoom + Math.log(0.8 * viewportHeight / 2 * headDepth / Math.max(1, headUp) / eyeScale) / LOG_SCALE_PER_ZOOM;
```

- [x] **Step 3:** Write the failing flow tests, all starting in eye view:
  - `holdThenReleaseReturnsToTheEyes`: press, 200 ms: ORBIT, mode 0, pitch at least 400. Release at 600 ms, 250 ms later: at the eye.
  - `tapStaysOutAtYourOwnZoom`: release at 100 ms. 150 ms after arriving, zoom and tilt are those saved on entry. When entry was from OFF
    they are the plugin's normal camera (Closeness if *Lock zoom*, else the captured zoom; pitch 300 if *Relax pitch*, else 1024).
  - `pressingAgainDuringAGlideReversesIt`: from its current progress, in both directions.
  - `pressingAgainDuringTheEaseKeepsYourOwnZoom`: tap, press 50 ms into the ease, then tap again: still ends at the zoom first saved.
  - `losingFocusEndsTheReach`: `focusLost()` while held: back to the eyes, and `isBehindTheEyes` is false for every NPC.
  - `threeDoesNotSwitchOffTheLookKey`: look toggled on, hold and release `3`: still on. With it off: steers while held, off after.
  - `clicksDuringTheGlideOutAreSwallowed`: a scene press is consumed; a minimap press is not; after arrival a scene press passes, although
    *Guard clicks after view switch* is on.
  - `combatZoomWaitsForTheReach`: fighting with *Lock zoom* on, the zoom stays at the reach zoom while held. Same for the indoor view and
    the orbit guard.
  - `hidesOnlyNpcsBehindYouWhileHeld`: more than 64 units behind your facing is hidden. Shown: in front, your opponent, one targeting you,
    a player, any NPC after a tap or release, and any NPC with first person off.
  - `hiddenNpcsComeBack`: one case per ending in ADR-0003 rule 6. After 10 seconds held they are drawn and the reach goes on.
  - `holdingReachesWithTextInTheChatLine`: in EYE, 300 ms after the press the glide out starts; released sooner, the view does not change. The first
    press goes to the game, repeats do not.
  - `ownModelIsHiddenWhileReaching`: hidden in the glides and held reach whatever *Hide own model* says; after a tap the setting decides.
- [x] **Step 4:** Implement. The target is `getInteracting()`, at least 100 units away; without one use 200 units and height 240. Focus height
  comes from the focal point captured on entry. The glide out goes from the current eye framing to pitch `max(400, eye pitch)` and the reach
  zoom, then submits `TOGGLE_EYE`. The ease after a tap is a `Glide` with equal `cameraUnits` lasting 150 ms, or none when *Glide* is Off,
  followed by the existing `applyOrbitZoom`. Save the player's own framing only on entry from OFF or from ORBIT with no reach or ease running.
  `highestLook()` returns 400 during a reach. Our key listener treats `focusLost` as a release.
- [x] **Step 5:** Run the checks; commit `feat: hold the eye view key to reach out and click`.

**Decided while building:**
- `isReaching()` ends when the glide back starts, not when you are in the eyes. The glide back is an ordinary entry to eye view, and nothing
  needs to tell the two apart.
- Any press that leads out of eye view is a reach, also one that turns a glide in around. That one goes back to the camera the glide came from.
- The cursor steers from the press on, as in the spike, so it can end the tilt on the way out. The tilt is then still raised to what the reach
  needs, 400, and never lowered.
- Turning round on the way out glides back to the remembered look height, from wherever the player steered to. Without this, a quick second press
  saved the reach's tilt as the look height.
- *Guard clicks after view switch* still covers the ease after a tap, because the zoom is moving. A held reach is exempt.
- Letting go when eye view cannot be entered (loading, for example) eases to the player's own camera instead.
- A boat, a cutscene, a logout, a hop or an error while the camera is already out ends the reach at once, at the player's own zoom.
- **For Task 8:** the mouse handler cannot tell the scene from the interface, so during the glide out it also swallows clicks on the inventory,
  for up to 240 ms. ADR-0003 rule 5 lets those through. `onMenuOptionClicked` can tell them apart, so let it take over and remove the mouse check.
- **For Task 6:** the tilt is only raised to 400 on the way out. A reach that started by turning a glide in around can stay nearer level than that.

---

### Field notes: the operator played Task 5, 2026-12-28

Eye zoom 128, *Glide* Slow, *Look sensitivity* 10, *Lock zoom* off, *Relax pitch* off. Source: the client log from 20:44, six screenshots.

- `[operator]` "wow feeling good". `[measured]` 101 returns to eye view, no failed frame.
- `[operator]` The mouse is too quick while holding the key. Built: *Sensitivity while reaching*, default 3. It was following *Look sensitivity*.
- `[operator]` "these felt optimal angles and distance". `[measured]` The three eye view screenshots (20:58:35, 20:59:23, 20:59:39) follow readings of
  pitch 221, 285 and 210, all at eye zoom 128, and in each the giant is in view from head to feet, which closes the question left from Task 4. The
  first look height is now 220, not 1. The two from outside (20:59:33, 20:59:41) have no reading: the log did not say whether the key was held or
  what the tilt was. It now writes one line each time the key is let go. The sixth (20:58:39) is the game's own camera with first person off.
- `[operator]` Asked to explore more zoom and animation for the glide, and slower speeds. Built to try: Slower, Slowest, and *Glide style* (Smooth, Gentle,
  Soft landing, Rush). The ease after a tap now takes as long as the way out, so it matches the speed. **Afterwards, remove the ones nobody picks.**
- **Slower glides make the swallowed inventory clicks worse:** up to 0.6 s on Slowest. Task 8 fixes that.

### Field notes: second session, 2026-12-28 from 21:10

- `[operator]` *Slower* feels best, with *Smooth* or *Gentle*. The styles were hard to tell apart, because a tap zoomed out twice. `[measured]` 103 taps,
  no failed frame. Two causes, both fixed:
  - the camera went to the reach framing (zoom 666) and then eased to the player's own. A tap is now one movement.
  - the cursor steered from the first moment of the press, so a tap swung the view: from tilt 470 to 708 after 97 ms, 855 after 139 ms, 1063 after
    197 ms. It now steers once the press is a hold.
- `[operator]` In the third session: "slower and smooth is good. archive the other ideas". Done: `docs/ideas/2026-12-28-glide-options.md`.
- `[operator]` Asked about a set zoom in dialogues. `[measured]` The close-ups of Dr Ford (21:23:45 to 21:26:04) were made by scrolling eye view to
  zoom 621, tilt 470. That also became the saved eye view zoom, so monsters are close up too. Accepted as ADR-0005 the same evening, not built yet.

---

### Task 5b: Optionally hide players in the way while `3` is held

`[operator]` 2026-12-28: "We'll definitely add an optional toggle anyways for after task 5 where we can hide players between camera and you only
while 3 is held."

**Decided:** a setting; only players between the camera and you; only while `3` is held.
**Proposed, for the operator to confirm at sign-off:** off by default; never where players can attack each other; a player targeting you, or whom you
are fighting, is always drawn; the same endings and 10-second limit as hidden NPCs.

- [ ] **Step 1:** ADR-0003 rule 6 says "Players are never hidden", and an accepted ADR's text is left alone. Draft a new ADR that supersedes that
  sentence only, from the template. Run `grill-with-threat-model` on it. Make it attack: a hidden player who attacks you, how the plugin knows
  that players can attack each other here, and a player standing on your own tile, who is not behind you by Task 5's 64-unit test but was the case
  that prompted this.
- [ ] **Step 2: Stop.** The operator signs off before any code.
- [ ] **Step 3:** Write the steps for the tests and the build from the accepted ADR. Reuse Task 5's NPC hiding; do not write a second one.
- [ ] **Step 4:** Add it to the questions for RuneLite in Task 9, step 5. Without a yes it is left out of the published build.

---

### Task 6: The reach camera stays above the ground

**Files:** Modify `ReachFraming.java`, `ReachFramingTest.java`, `FirstPersonPlugin.java`, `EyeViewFlowTest.java`.

**Interfaces, produced:** `static int ReachFraming.clearPitch(int wanted, double focusHeight, DoubleUnaryOperator riseAt)`. `riseAt` takes the
horizontal distance behind the player and gives how far the ground there is above the player's ground.

- [ ] **Step 1:** Write the failing tests, wanted pitch 400 and focus height 85. The answer is the first pitch, in steps of 32, whose line from
  focus to camera clears the ground by 32 units at every 64 units and at the camera:

| Ground behind you | Pitch |
|---|---|
| flat | 400 |
| falling 0.2 per unit | 400 |
| rising 0.3 per unit | 656 |
| rising 0.5 per unit | 1136 |
| a 200-unit step 300 units back | 1136 |
| a 5000-unit cliff | 2048 (the cap) |

- [ ] **Step 2:** Implement it. At horizontal distance `d` the line is at `focusHeight + d * tan(pitch)`; the camera is at
  `orbitDistance(pitch) * cos(pitch)`.
- [ ] **Step 3:** Write the failing flow tests: `reachTiltsOverAHillBehindYou` (rising 0.5: the glide out aims for 1136);
  `turningTowardsAHillRaisesTheTilt` (flat behind, then steer until the hill is behind: pitch rises, by at most 60 units per 20 ms frame, and
  steering up cannot go back under it); `edgeOfTheMapIsNotAHill`.
- [ ] **Step 4:** Implement in the plugin with `Perspective.getTileHeight`. Outside the scene that method returns 0, which reads as a high
  hill, so treat those points as level with the player. During a reach `highestLook()` returns the clear pitch, and a target below it moves
  up at 3000 units a second through `AutoCameraWriter.stepToward`, after the player's steering for that frame, and never down.
- [ ] **Step 5:** Run the checks; commit `feat: keep the reach camera above the ground`.

---

### Task 7: Back to your eyes, facing your opponent

**Files:** Modify `FirstPersonPlugin.java`, `EyeViewFlowTest.java`.

- [ ] **Step 1:** Write the failing tests, *Face opponent* on:
  - `returningFacesWhoeverYouAreFighting`: reach, steer 90° away, release: the yaw turns to the opponent. With nobody engaged it stays put.
  - `attackThatStartsAfterYouReturnStillTurnsYou`: `InteractingChanged` arriving in EYE arms the turn.
  - `lookingAwayInEyeViewWins`: look input in eye view stops the turn until the next reach or the next opponent.
  - With *Face opponent* off, none of them turn.
- [ ] **Step 2:** Implement. Call `autoWriter.frame(steering)` in eye frames, before `noteTargets`. Arm the turn after `autoWriter.reset()` on
  every entry to EYE. `onInteractingChanged` arms it in ORBIT and EYE.
- [ ] **Step 3:** Run the checks; commit `feat: face your opponent when you return to eye view`.

---

### Task 8: Only looking and walking in eye view

**Files:** Create `EyeClicks.java`, `EyeClicksTest.java`. Modify `FirstPersonPlugin.java`, `FirstPersonConfig.java`, `EyeViewFlowTest.java`.

**Interfaces, produced:** `static boolean EyeClicks.isSceneAction(MenuAction)` and
`static boolean EyeClicks.passes(MenuAction action, boolean clickToWalk)`. Config `clickToWalkInEyeView()`, name "Click to walk in eye view",
default `true`.

- [x] **Step 1:** Write the failing `EyeClicksTest`. Write the expected answer for **every** `MenuAction` value by hand in the test, from ADR-0003 rule 5; a value
  missing from the test fails. In API 1.13.8 that is 75 values: 37 pass (`WALK` by the setting) and 38 are swallowed, including `UNKNOWN`.
- [x] **Step 2:** Implement `passes` with an explicit `EnumSet` of what may pass, not name matching. `isSceneAction` covers the swallowed values and `WALK`.
- [x] **Step 3:** Write the failing flow tests: in EYE, `MenuOptionClicked` with an attack is consumed and `Walk here` is not; with the setting
  off `Walk here` is consumed; in ORBIT and in a held reach nothing is consumed; in ORBIT
  with the engine still in mode 1 the attack is consumed; during the glide out `Walk here` is too. `aLandedClickMakesAShortPressAReach`: press `3`, click an NPC at
  200 ms, release at 250 ms: back to the eyes. Without the click you stay out. The same for `Take` on a ground item.
- [x] **Step 4:** Implement in an `onMenuOptionClicked` subscriber, which calls `EyeKey.clickLanded()` for a scene action in ORBIT. Do not add, change or trigger menu entries.
- [x] **Step 5:** Add `firstperson/semgrep/adr-0003-no-sent-actions.yaml` as ADR-0003's enforcement table describes it. Show it failing on a scratch file with one
  call and one method reference of each kind, and passing on `src/main`.
- [x] **Step 6:** Run the checks; commit `feat: swallow scene clicks other than walking in eye view`.

**Built 2026-12-29.** The menu action now decides, and `FirstPersonMouseHandler` is deleted with its minimap lookup: a mouse press cannot tell the
inventory from the scene, a menu action can. The 0.4 s after a tap also blocks scene clicks only.

- `[assumed]` A minimap click does not arrive as `WALK`. If it does, *Leave on click* and *Click to walk* off would affect it. Task 9 tries both.
- The close-up tests clicked people straight from eye view, which the game does not allow. They now lean out first.

---

### Task 9: Documents, review and the client

- [ ] **Step 1:** Update `firstperson/SETTINGS.md`: *Glide*, *Click to walk in eye view*, the new defaults, tap and hold, *Relax pitch* (its
  entry is out of date), and the minimap staying put until you hold or tap `3`. Update the config descriptions that name old behaviour, the
  `README.md` file list, and the writer list text in the Semgrep rule. The plugin description must not advertise ground clicks in eye view.
  Correct the claim in `SETTINGS.md`, *Toggle key* and *Hold to look* that these keys also type into chat, and say in the reach key's description
  that NPCs behind you are hidden for up to 10 seconds.
- [ ] **Step 2:** Mutation check with `~/Apps/WORKFLOW/scripts/mutate.sh`, each with its control: remove the floor rule; let
  `NPC_SECOND_OPTION` pass; skip the mode restore on `FORCED_EXIT`; keep hiding NPCs after release. A test must fail for each.
- [ ] **Step 3: The operator tests in the client.** Set *Eye view closeness* to 128 once first, because RuneLite keeps your old saved value.

| Try | Expect |
|---|---|
| Log in, wait 10 seconds, press `3` | Glides in and is level within half a second, no breathing |
| `1`, then `3` | The same |
| Return to your eyes near a hill | May take a few seconds, but moves evenly |
| Hold `3`, attack, release | Smooth both ways; you end up facing the monster |
| Hold `3` with a hill behind you, and turn | No view under the ground |
| Tap `3`, then `3` again | Your own zoom, then the same look height as before |
| Type a message with a 3 in the middle; enter an amount with a 3; pick dialogue option 3 | The view does not change and the 3 arrives |
| Set the eye view key to `` ` ``. Press it in a dialogue, in an option menu, in a bank amount box and on the PIN pad (ADR-0004) | The view changes in the first two and not in the last two |
| Type a letter in chat in eye view, then hold `3` | The camera still leans out |
| Collapse the chat box (resizable mode), press `3` | The view changes. If it does not, the collapsed chat reads as an open dialogue |
| Key Remapping with *Remap F-keys* on, press `3` | Note what happens; the source did not settle it |
| Board a boat in eye view | Lands in the normal camera |
| Alt-tab while holding `3` | Back in your eyes, NPCs all visible |
| Teleport and hop worlds in eye view | Teleport keeps eye view; a hop lands in the normal camera |
| Turn *Click to walk in eye view* off | Ground clicks do nothing; the minimap still walks you |
| Turn *Leave on click* on, click the minimap | You walk and stay in eye view |
| Lean out, and click a potion or a prayer before the camera has arrived | It works at once |
| *Glide* on each setting | Off cuts; the others differ in speed |

  If the first two rows are slow, log the drawn pitch from login: the floor is not falling in the normal camera, and the spec's first settling
  measure is wrong. Stop and report it.
- [ ] **Step 4:** One fresh-context reviewer over the whole branch, against the spec and ADR-0003, then `/code-review`, then `/attack` on the
  click filter and exit paths. Fix what is real.
- [ ] **Step 5:** Draft two messages for the operator to post: one asking RuneLite whether these are allowed on the Plugin Hub: `Walk here` and
  `Examine` clicks in camera mode 1, hiding NPCs behind you while reaching, and remembering the look height (their rejected list has "Presets for
  Camera yaw/pitch/position"). Nothing is published until each has a yes or is removed (ADR-0003 rule 7). The other: an idea for RuneLite's GitHub Discussions about the minimap centre not following in mode 1.
- [ ] **Step 6:** Update `PICKUP.md` and `LESSONS.md`. Ask before pushing, opening the PR, and removing the spike worktree and branch.

## Coverage

| Spec section | Task |
|---|---|
| 1 Eye placement, settling | 1, 2, 4 |
| 2 Where your eyes are | 1, 2, 4 |
| 3 The glide | 4, 5 |
| 4 Reaching | 5, 6, 8 |
| 5 Staying in your eyes | 3, 7 |
| 6 Only looking and walking | 8 |
| 7 The minimap | No code; documented and drafted in 9 |
| Safety, ADR-0003 | 0, 3, 5, 9 |
