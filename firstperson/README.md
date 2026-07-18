# First Person, Phase 1

Camera-only first-person view for OSRS via RuneLite. Locks zoom and pitch
to give a tighter, head-height-ish view, highlights the tile your camera
is aimed at. Does not move you. Does not click for you.

## Correction, read this first

A confirmed, real bug was found and fixed in this pass: `TileMath.java`
and `FirstPersonPlugin`'s override-detector were both reading
`Client#getCameraYaw()`/`getCameraPitch()` and treating the result as if
it lived in the same 2048-unit-per-circle space as
`Perspective.SINE/COSINE` and `Direction.java`'s compass ranges. It
doesn't. `Client.java`'s own javadoc states directly that these methods
return **JAU14** (Jagex Angle Unit, 14-bit), 16384 units per circle, a
genuinely separate unit system from the 2048-unit space used for
model/entity orientation elsewhere in the same API. Missed on two prior
passes through this same code, caught only by going back to re-read
`Client.java`'s javadoc directly rather than trusting an earlier summary
of it, including my own, from earlier in this project.

Practical effect of the bug: `TileMath`'s aim-tile highlight would have
cycled through all 8 compass directions roughly 8 times per real camera
revolution instead of once. The override-detector was worse, comparing
a correctly-scaled value against an incorrectly-shrunk one meant it
would likely have falsely flagged "cutscene override" during a large
fraction of completely ordinary camera use, not just the rare cases it
was built to catch.

Both are fixed now, and the fix is proven by execution, not just
argued for: `FirstPersonMathTest.java` reproduces the old buggy formula
next to the new one and shows, by running both, that the old one
produces wrong answers a real JAU14 input and the new one doesn't. See
"Standalone math testing" below. Full detail on this fix, and a second,
independent bug found and fixed in the same pass (frame-rate-dependent
look sensitivity), are documented in their respective sections further
down and in each affected file's own doc comments.

## Second correction (2026-07-10): the compass labels were 180° wrong, the code wasn't

A later verification pass against a fresh clone of `runelite/runelite`
found that two compass-direction claims repeated throughout this README
and the code comments are both wrong, by 180 degrees, in the same
direction — which is exactly why every test passed and the shipped
octant table needed no change:

1. **Camera yaw 0 faces NORTH, not south.** From
   `Perspective#localToCanvasCpu` directly: depth at pitch 0 is
   `y1 = y*yawCos - x*yawSin`, so at yaw 0 the in-front direction is
   camera-relative +y. Increasing yaw turns the camera counterclockwise
   on the compass: N → W → S → E.
2. **`dy=+1` is NORTH, `dx=+1` is EAST, not the reverse.** The earlier
   reading of `WorldArea#canTravelInDirection` attached each collision
   flag's compass name to the travel direction. The flag names the side
   of the destination tile being entered: traveling `dy>0` checks
   `BLOCK_MOVEMENT_SOUTH` on the destination because you enter from its
   south side — you are moving north.
3. **`Direction.java`'s ranges (0=south) describe ENTITY orientation**,
   whose zero-point genuinely faces south (actors idle facing south).
   Camera yaw is a different space with a different zero. Dividing
   JAU14 by 8 converts scale, never zero-point, so entity compass
   ranges must not be used to label camera octants.

Because errors 1 and 2 are both 180° flips on the same axis, they
cancel in `TileMath`'s octant table: the (dx, dy) vectors shipped were
already correct at all 8 octants, now proven directly against the
rotation formula in `testAllOctantsAgainstRotationFormula()` (8 new
tests, one per octant, no compass labels involved). What was actually
at stake: any *new* code trusting the written convention — the compass
strip overlay's yaw→bearing mapping, first — would have been built 180°
off. Corrected in `TileMath.java`, `FirstPersonMathTest.java`,
`YawCheck.java`, and the statements below; superseded claims in older
sections of this file are marked where they appear.

## First in-client session findings (2026-07-11)

The first live session (real login, plugin toggled on) surfaced three
real defects, each now fixed, plus one process win worth recording: the
`showCameraDistanceDebug` overlay diagnosed two of them within minutes,
including a bug in itself.

1. **"Toggle works but no first-person view."** Writing the zoom
   varcs (`CAMERA_ZOOM_*`) only moves the LIMITS — the camera doesn't
   reposition until the engine's own zoom clientscript runs. The real
   Camera plugin's ctrl-zoom-reset shows the mechanism:
   `client.runScript(ScriptID.CAMERA_DO_ZOOM, v, v)` on the client
   thread. `applyInnerZoom()`/`restoreZoomDefaults()` now do exactly
   that (and activation also levels the pitch target to the vanilla
   floor, 1024 JAU14, once — native smoothing animates the entry, the
   player keeps full pitch control afterward).
2. **Debug overlay reported an impossible 84-tile camera distance.**
   Its own axis mapping was wrong: `getCameraX()/getCameraY()` are the
   two HORIZONTAL axes (matching `LocalPoint#getX()/getY()`) and
   `getCameraZ()` is HEIGHT — read directly off
   `Perspective#localToCanvasCpu`'s camera subtraction. The previous
   mapping (Y=height, Z=horizontal, inferred from Zoinkwiz's code) was
   subtracting a horizontal coordinate from a height.
3. **Hide-own-model, aim tile, and hold-to-look all silently dead —
   one root cause.** Until the player first moves the camera, the
   target vars can sit at stale values arbitrarily far from actual,
   which the override detector reads as a permanent cutscene, and
   `cameraOverridden` disables exactly those three features. Fixes:
   activation syncs the yaw target to actual, and the detector holds a
   120-frame grace window after activation (also covering the
   legitimate target-chase our own pitch write causes). The render
   mechanism itself was verified live at the bytecode level: in the
   released client (1.12.32), `Hooks.draw(Renderable, boolean)`
   delegates straight into `RenderCallbackManager.addEntity`, so the
   registration path this plugin uses is the same one Entity Hider's
   shipped feature runs through.
4. **New since the session, by request: nearby-entity markers on the
   compass strip** (`showCompassEntities`, on by default). First-person
   surrenders peripheral vision, so the heading tape doubles as
   situational awareness: other players snow white, attackable NPCs
   signal red, everything else result yellow, range-capped at 25
   tiles, threats drawn last so they're never buried. Bearing math is
   `CompassMath.bearingToTarget` (atan2 over the verified dx=east /
   dy=north convention), covered in `testCompassMath()`.
5. **Default keys**: hold-to-look now defaults to `Alt` (non-printing,
   unused by the game, comfortable to hold — `Keybind.ALT` is a
   first-class RuneLite constant). The mode toggle stays unbound by
   RuneLite convention; F9 or similar recommended in its description.
   Bare letters/numbers work but also type into the chat entry line.

The debug overlay also gained a third line (actual/target yaw+pitch,
override streak, grace count, verdict) so a stuck detector is visible
at a glance instead of manifesting as three unrelated dead features.

## Second in-client session findings (2026-07-11)

1. **Player model flashing into view in combat and at pitch extremes.**
   Two compounding causes, both fixed: the override detector watched
   pitch, but the engine clamps pitch at both ends of its range —
   holding arrow-down pins actual pitch at the floor while the target
   can sit beyond it, a legitimate permanent divergence the detector
   read as a cutscene. Pitch is now dropped from the detector entirely
   (yaw wraps instead of clamping, so it has no boundary false
   positive; real cutscenes essentially always move yaw too). And
   own-model hiding is fully decoupled from the detector: the
   cutscene-reappear coupling bought a rare cosmetic nicety at the cost
   of constant mid-play flashes. A real cutscene showing an invisible
   player is the accepted trade.
2. **"Walls and tree foliage still get in the way."** Investigated the
   render callbacks for per-frame proximity culling of scenery: not
   possible with the current public API. `RenderCallback`'s own javadoc
   confirms `addEntity` receives only *temporary* entities (players,
   npcs, projectiles, spotanims), while `drawTile`/`drawObject`
   decisions for static scenery are made **at scene upload on the
   maploader thread** — frozen until the next scene load, so they can't
   track a moving camera. What actually helps: getting the camera
   closer (less world between camera and eye). The zoom is now
   configurable past the Camera plugin's proven 1400 limit
   (`zoomCloseness`, default 1800, max 2800 — the distance-debug
   readout measured ~700 local units of near-plane headroom at 1400,
   so there's real room). Proper through-wall handling is a Phase 1b
   GPU-pipeline question, tracked there.
3. **Look feel** ("should be more natural"): default sensitivity
   dropped 5 → 3 (54°/sec at full deflection — the initial 90°/sec was
   within 2% of Zoinkwiz's shipped rate, but a real hand on a real
   mouse wanted roughly half; the test suite records this as a
   deliberate deviation so nobody "corrects" it back). A 1.6-exponent
   response curve gives fine control through the middle of the radius
   with full speed still available at the edge. Deadzone default 12 →
   16 px. New `lookMode` option: HOLD (original) or TOGGLE (tap to
   enter look mode, tap to leave — no held key).
4. **Vitals card** (`showVitalsCard`, on by default, top-left): own
   name, combat level, hitpoints and prayer bars, plus opponent name,
   level, and health bar while in combat (3s linger so it doesn't
   strobe between attacks; health via the same
   `getHealthRatio/getHealthScale` mechanism as the vanilla overhead
   bar, cached like Opponent Information does). The Rams reading of
   the three candidate mockups: the flat dark card, not the
   gold-ornate frame — restated in this plugin's warm tokens. Two
   mockup elements deliberately omitted for honesty: the actor
   portrait (no public API renders an arbitrary actor to an image, and
   the opponent is centered on screen anyway) and the "% weakness" row
   (no in-client data source; would mean bundling an external
   dataset — a later decision, not a default). The camera-distance
   debug readout moved to bottom-left to make room.

## Third in-client session findings (2026-07-11, later)

1. **Hold-to-look turned the wrong way.** The yaw mapping fed the
   cursor offset's sign straight into the yaw delta; camera yaw
   increases counterclockwise, so cursor-left turned the view right.
   Fixed with a negation (cursor left now looks left), regression test
   `testLookYawDirection()` ties the mapping to the compass math so it
   can't silently flip back. `invertLookYaw` option added for anyone
   who wants stick-style.
2. **"Closeness does nothing."** It only applied on toggle; changing
   the slider mid-session was a no-op — a slider that needs a mode
   toggle to take effect reads as broken. Now re-applied live via
   `onConfigChanged` (same for lock-zoom and pitch-relax). This also
   makes the debug readout the honest instrument for the "how close
   can it go" question: raise Closeness, watch cam-to-eye fall — where
   the number plateaus is where the engine stops honoring the value.
3. **Overlay collisions.** The vitals card drew at fixed pixels and sat
   underneath another plugin's top-left overlay; the debug readout
   fought the chatbox. Both are now managed, positioned overlays
   (vitals TOP_LEFT, debug ABOVE_CHATBOX_RIGHT): the overlay manager
   stacks them against other managed overlays and both can be
   Alt-dragged anywhere. This is also why the hold-to-look default is
   back to unbound with Alt explicitly advised against — Alt is
   RuneLite's overlay-drag modifier.
4. **Dying opponents.** A dying/transforming NPC can briefly report a
   nonsense combat level and a despawned actor loses its name; the
   card now only draws a level when it's a real number and drops the
   opponent block when the actor's name goes null. (If a literal "-1"
   text was visible, that was the mainline Opponent Information
   plugin's overlay, which duplicates this card — worth disabling one.)
5. **"Look up more" is the engine's floor, not a bug.** Camera mode 0
   clamps pitch at 1024 JAU14 (~22.5° above horizontal is as flat as
   it goes); the plugin already enters first-person at exactly that
   floor. Getting flatter than the floor needs camera mode 1 or the
   GPU projection route — the same Phase 1b item as true eye-level
   placement. What DOES help now: higher Closeness shortens cam-to-eye,
   which reads as a more head-mounted, forward-facing view.

## Fourth in-client session findings (2026-07-11, evening)

1. **The "pitch floor 1024" claim was wrong — retracted.** The third
   session's finding #5 asserted camera mode 0 clamps pitch at 1024
   JAU14. Live debug readouts across nine screenshots show actual pitch
   reaching ~115 JAU14 and the engine itself pinning pitch *targets* at
   1 under held arrow-down. That claim came from an unverified
   recollection about vanilla pitch ranges, not from source — the same
   failure mode this project has caught twice before, caught again by
   the instrument built to catch it. Consequence: the first-person
   entry pitch drops from 1024 to 300, the middle of the band the
   operator's favorite views actually used (115–623). Near-horizon,
   genuinely "looking forward."
2. **Face opponent on attack** (`faceOpponent`, on by default): on a
   new combat engagement, one yaw-target write turns the camera to
   face the opponent — the compass-snap gesture, requested from play
   ("battles should open oriented"). `CompassMath.yawForBearing` is the
   exact inverse of the compass math and round-trips with it in tests;
   the override detector gets a grace window while the turn converges.
   One write per engagement, never continuous — orients, doesn't steer.
3. **The GPU-plugin freeze was a dev-harness artifact, not ours and
   not production-relevant**: `AssertionError` inside the base GPU
   plugin's `FacePrioritySorter` — internal assertions that only
   execute because the example-plugin run task passed `-ea`. The real
   launcher runs without assertions. `-ea` removed from the run task:
   dev now matches production behavior.
4. **WASD camera control**: deliberately NOT absorbed into this plugin.
   RuneLite's core Key Remapping plugin already does it well (confirmed
   live in the session log — it consumes WASD cleanly), most players
   run it, and duplicating it is accumulation. Documented as the
   intended pairing in SETTINGS.md instead.

## Fifth in-client session findings (2026-07-11, night)

1. **Face-opponent rebuilt as a smooth tracked turn.** The single-write
   version snapped on engage AND could snap back after the kill — the
   engine can reset a stale far-away yaw target when the interaction
   ends. The turn is now driven frame-by-frame (160°/sec, tracking the
   opponent's live position so ranged engagements still end up facing
   them, `signedCircularDiff` always takes the short way round).
   Cancels on any manual camera input, hands off once aligned. Because
   every write stays adjacent to the actual camera, there is
   structurally no distant target to snap back to.
2. **Vitals card: run energy and special attack bars** added under HP
   and prayer (operator request). Run from `getEnergy()` (1/100ths of a
   percent), spec from `VarPlayer.SPECIAL_ATTACK_PERCENT` (0–1000).
   Spec shows regardless of weapon — whether the wielded weapon can
   spend it isn't cheaply knowable client-side, documented as such.
3. **WASD absorption evaluated and rejected with evidence.** Read the
   real KeyRemappingPlugin source: it's a chat-locking subsystem
   (script callbacks, typing state machine, dialog guards), not a key
   swap. A copy here would fight the original when both run. The
   core plugin ships disabled by default — enabling it IS the opt-in.
4. **Entry pitch 300 validated**: the operator's four favorite views
   this session sat at pitch 121–447. Default confirmed.
5. **New Phase 1b items from play**, recorded in SETTINGS.md: camera
   collision/look-clamping at walls (operator's idea — also the honest
   answer to wall/tree bleed-through), true eye placement (correctly
   diagnosed as "still an orbit camera with the player hidden"),
   weapon-visible-while-body-hidden (impossible via draw veto — one
   composited renderable; viewmodel via RuneLiteObject is the
   experiment), and slope handling (a sub-problem of eye placement).

## Scope boundary, and why

RuneLite's own [Rejected-or-Rolled-Back-Features wiki](https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features)
draws a consistent line across three separate entries: Mouse Keys
(keyboard driving mouse-equivalent actions, redirected to the OS's own
accessibility tool per an explicit Jagex statement), touchscreen/controller
input ("would likely trigger Jagex's macro detection"), and programmatic
chatbox text insertion ("autotyping"). The shared rule: an action has to
originate from the player's literal input in the form the game expects,
not be synthesized by a plugin reading a different signal.

WASD-driven movement (key held, plugin fires `Client#menuAction` with
`MenuAction.WALK`) is the same category. Out of scope for this plugin,
permanently, not just for Phase 1. What's in scope instead: a tile
highlight under the crosshair, informational only, same category as the
already-accepted Tile Indicators plugin. You still physically click to
walk.

## Why camera mode stays at 0

`Client` exposes `getCameraMode()/setCameraMode(int)`, 0 normal, 1 free
camera, plus `getCameraFocalPointX/Y/Z()` and setters, real eye-level
camera placement, but the focal point setters only work in mode 1.
Mode 1 is the Oculus-orb / cutscene camera, and it's a non-interactive
spectator state at the game-logic level, not a math problem. That's
exactly why Zoinkwiz/FirstPerson's default "Detached Camera" mode can't
click NPCs or objects.

This plugin stays in mode 0 to keep clicking, interacting, and combat
working. The tradeoff: mode 0 has a hard floor on zoom-in distance,
so true eye-level placement isn't reachable here. `INNER_ZOOM_LIMIT`
(1400, the same constant the real Camera plugin uses) is as close as
mode 0 goes. Closing that remaining gap needs the GPU vertex-shader
custom-projection approach Zoinkwiz's GPU-rendering mode already proves
out, which trades the opposite way, gets you inside the model, but
clickboxes resolve against the real mode-0 camera underneath and drift
out of alignment with what you're looking at. That's Phase 1b, tracked
below, not started here.

## Hold-to-look

Cursor-offset steering, not relative mouse deltas. Hold the configured
key, the cursor's distance from canvas center steers camera yaw/pitch at
a proportional rate, a virtual joystick. Release the key and
`FirstPersonLookHandler#run()` returns on its first line, complete
no-op, clicking and walking are untouched.

This is the resolution to the Phase 1b "raw mouse-delta look" item
below: true relative FPS mouselook needs `java.awt.Robot` to recenter
the cursor every frame (AWT has no raw/relative mouse input), and
Robot's own javadoc states its purpose is generating native input
events for test automation. That's the literal signature bot detection
watches for, so it's treated as permanently out of scope, same as
WASD movement, for the adjacent reason this time: synthesizing native
input events, not simulating a different input device. Cursor-offset
steering avoids this entirely, it only ever reads
`Client#getMouseCanvasPosition()`, the same passive poll every camera
plugin already does, gated behind a held key so it can't interfere
with normal clicking.

Checked the actual prior art before building this. Pulled
`Zoinkwiz/FirstPerson`'s real `InputHandler.java` and
`PreCalculatedTransformations.java` from GitHub:

- No existing plugin, including that one, attempts relative mouselook.
  Its look control is middle-mouse-held-drag, reading the same
  `getMouseCanvasPosition()`, diffed only while the button is held.
  Its keyboard look is arrow-keys-held, time-based turn rate, no mouse
  involved. Grepped the whole repo for `Robot`, `recenter`, `warp`,
  zero matches.
- `client.setCameraYawTarget()`/`setCameraPitchTarget()` and
  `client.getCameraYaw()`/`getCameraPitch()` all share the **same**
  JAU14 unit space (16384 units/circle), confirmed directly from
  `Client.java`'s own javadoc. **Correction**: an earlier pass through
  this project claimed target and actual were 8x apart in scale, based
  on misreading Zoinkwiz's `YAW_UNIT_SCALE = CAMERA_YAW_RANGE / 2048`
  as evidence of a unit-space gap between get and set. It isn't one.
  That constant is an arbitrary input-sensitivity multiplier converting
  raw mouse-drag pixels into JAU14 units, nothing to do with actual vs.
  target living in different spaces, they don't. Confirmed via
  `PreCalculatedTransformations.MAX_PITCH = 512 * 8 = 4096`, which is
  exactly 90 degrees in JAU14 terms, a clean number that only makes
  sense if get and set share one space. This wrong belief didn't
  actually break `FirstPersonLookHandler` numerically (by coincidence:
  the file's own `TARGET_SCALE = 8` was being applied on the way to a
  real JAU14 write, and 2048 × 8 = 16384 landed in the right place
  regardless of the wrong reasoning behind it), but it did break
  `TileMath.java` and the override-detector, which read `getCameraYaw()`
  directly and assumed the 2048-unit space without any conversion at
  all. See the correction banner at the top of this file.
- Driven by `DrawManager#registerEveryFrameListener(Runnable)`, the
  same per-render-frame hook their plugin uses for camera updates, not
  a fixed tick event. Confirmed real via the same source.

**Second bug, found and fixed in the same pass, independent of the
JAU14 issue**: pulled `DrawManager.java`'s actual source and confirmed
`registerEveryFrameListener` takes a bare `Runnable`, `run()` gets
called with zero parameters, no timestamp, no delta-time, nothing. A
previous revision of `FirstPersonLookHandler` multiplied a flat
per-frame constant, meaning real turn speed scaled directly with
whatever frame rate the client happened to be running at. Someone at
144fps would have turned meaningfully faster than someone at 50fps for
the identical sensitivity setting, silently, with no error or warning.
Fixed with `System.nanoTime()`-based delta-time tracked internally
(the frame hook doesn't provide it, so the handler tracks its own
`lastFrameNanos` and computes elapsed seconds each call), and the
look-sensitivity constant now means degrees-per-second directly (180°/
sec at max sensitivity and full deflection) rather than an
uninterpretable per-frame number. `FirstPersonMathTest.java` proves
this by simulating the same one second of wall-clock time as a single
frame, as 50 frames, and as 144 frames, and checking the accumulated
rotation lands within expected rounding noise (worst case under 1.3
degrees out of 180, well below anything perceptible) rather than
scaling with frame count.

One thing still genuinely not verified, can't be without a running
client: whether 180°/sec at max sensitivity actually feels right.
That's a real "tune by feel" number now, at least, not a number
hiding a units bug underneath it.

**New grounding for that number**, found while tracing Zoinkwiz's real
`InputHandler.java` for something unrelated: their plugin has a
*second*, separate look path, arrow-keys-held rather than mouse-drag,
and it converges into the exact same `* YAW_UNIT_SCALE(8)` write this
project's own JAU14 code uses. Traced their real, shipped default by
hand: `addedYaw = diff(ms) * cameraSpeed(0.5 default)`, then
`* YAW_UNIT_SCALE(8)` on the way to `setCameraYawTarget()`, netting
`diff(ms) * 4` JAU14 units, i.e. **4000 JAU14 units/sec, ≈87.9°/sec**,
their real default. This project's own picked number (180°/sec at max
sensitivity) works out to 90°/sec at the default middle setting,
within 2% of theirs. Not proof it'll feel right, their control scheme
is discrete key-held, not proportional cursor deflection, so it's not
a perfect comparison, but it's real prior art landing close to an
independently-chosen number rather than silence. `testArrowKeyTurnRateGrounding()`
in `FirstPersonMathTest.java` runs this comparison directly.

## Cutscene / forced-camera detection

A gap that doesn't show up until something other than the player takes
control of the camera: agility courses, ladders, cutscenes. Confirmed
in the actual `Client#getCameraYaw()` javadoc, not inferred:

> The actual camera yaw, from `getCameraYaw()`, is what the camera is
> actually using, which can be overridden by eg. cutscenes.

So `setCameraYawTarget()`/`setCameraPitchTarget()` can go on writing
happily while the actual camera ignores them entirely. Two consequences
this plugin needs to handle, neither obvious until you read that line:

1. The aim-tile overlay reads `getCameraYaw()` (actual), so during an
   override it would track wherever the cutscene camera happens to be
   panning and highlight a tile that has nothing to do with where the
   player's looking.
2. Hold-to-look keeps accumulating target writes that the engine is
   ignoring. The moment the override ends and target-smoothing resumes,
   the camera can snap hard toward wherever that target drifted to
   while no one was watching.

Looked for a direct signal first, an `isInCutscene()` method or a
documented varbit. Neither exists on `Client`, and didn't find a varbit
ID worth trusting rather than guessing, so this doesn't depend on one.
Instead: every render frame, compare actual yaw/pitch against the
*current* target (read fresh each frame, not a value this plugin
cached). Normal target-smoothing keeps them close within a couple of
frames regardless of who set the target. If they stay meaningfully
apart for `OVERRIDE_CONFIRM_FRAMES` (8) consecutive frames, something
else is driving the camera. While that holds, the aim-tile overlay
clears immediately and hold-to-look stops writing. Self-contained, no
dependency on an unconfirmed signal, derived entirely from the
documented target/actual relationship.

**Correction**: threshold values were originally derived in the wrong
unit space (the JAU14 bug documented at the top of this file), stated
as `100`/`50` in a 2048-unit circle. Fixed to `800`/`400`, the same
real-world angle (~17.6°/~8.8°) expressed correctly in JAU14 (16384
units/circle). The old, wrong-space thresholds combined with the old,
wrong-space comparison would very likely have falsely flagged "override"
during a large fraction of ordinary camera use, not just occasionally,
proven in `FirstPersonMathTest.testOverrideDetectorRegression()` by
reproducing both the old and new comparison against the same realistic
input and showing the old one falsely triggers while the new one
doesn't.

**Confirmed, real false-positive risk beyond the JAU14 fix**: pulled
the actual mainline `CameraPlugin.java`. It never calls
`setCameraYawTarget()`/`setCameraPitchTarget()` at all, only
`client.setCameraSpeed(config.cameraSpeed())`, a user-configurable
multiplier (default `1.0`, no visible upper bound in its own
`ConfigItem`) applied to whatever native, closed-source convergence
process the client already runs for ordinary manual camera dragging
(middle-mouse drag, arrow keys). That means normal fast manual
dragging, not just cutscenes, can legitimately push actual away from
target for a stretch, especially for anyone who's turned their own
Camera-plugin speed up. There's no way to derive the native
convergence rate from open source to set a threshold that's
mathematically guaranteed safe, that number lives in Jagex's closed
client. `OVERRIDE_CONFIRM_FRAMES` was raised from 5 to 8 as a
deliberate bias toward false negatives over false positives: missing
an occasional real cutscene means the aim-tile briefly tracks a stale
direction for a moment, low cost. A false positive means hold-to-look
silently stops responding mid-session for someone just turning fast,
high cost. Whoever tunes this in-client should explicitly test "drag
the camera hard with Camera-plugin speed cranked up" as its own case,
not just "does it catch agility," since that's the scenario most
likely to still cause trouble even after this fix.

## Reconciling the zoom variable and 117HD's near-plane

Two numbers this project depends on live in different, unconnected unit
systems: the native camera zoom `VarClientID` scalar (`INNER_ZOOM_LIMIT`)
and 117HD's `NEAR_PLANE = 50` (confirmed in `HdPlugin.java`, used by both
its renderer paths, see `deep-research-findings.md`). No public formula
converts one into the other, and there can't be one in open RuneLite
source: the zoom-to-position conversion happens inside Jagex's closed
engine scripts. RuneLite reads and writes the resulting scalar, it never
exposes the function that produces a position from it.

Sidestepped rather than solved: `FirstPersonOverlay#renderCameraDistanceDebug`
(behind the `showCameraDistanceDebug` config toggle, off by default, it's
a diagnostic not a feature) measures the real, live camera-to-eye
distance directly, using already-verified position APIs
(`getCameraX/Y/Z()`, `LocalPoint`, `Perspective.getTileHeight()`,
`Actor#getLogicalHeight()`), in the same local-coordinate units
`NEAR_PLANE` uses, and reports the margin against it in real time, red if
inside the near-plane, green if clear.

One inferential step in that method, flagged in its own doc comment:
the axis convention (`getCameraY()` is height, not horizontal, and
going up subtracts from it) is inferred from how Zoinkwiz's real working
code uses `Perspective.getTileHeight(...) - 200.0`, not from a doc
comment stating it directly. Strong evidence, not a doc-confirmed fact.
The `0.9f` eye-height fraction is an unverified guess, expect to
recalibrate once this actually renders against a real character model.

## Hiding your own model

`FirstPersonRenderCallback`, gated behind the `hideOwnModel` config
option (off by default). While first-person mode is active, your own
player model and its overhead 2D elements (nameplate, hitpoints bar)
simply aren't drawn. Real, safe, and immediately useful, not a Phase 1b
research placeholder.

**Why this matters for the clipping problem from the top of this file**:
the original near-plane clipping research (Phase 1b, still open, still
needs closer-than-`INNER_ZOOM_LIMIT` placement to matter) planned a
whole "Dynamic Entity-Hiding & Sub-Mesh Masking" subsystem, checking
camera proximity in real time and selectively hiding head/helmet/hair
sub-meshes to stop the camera clipping into your own geometry. That
entire subsystem is unnecessary. If nothing is drawn, nothing can clip,
full stop, no per-sub-mesh masking logic needed at all. This doesn't
solve the OTHER half of Phase 1b (camera mode 0's zoom floor still
caps how close the camera can physically get, hiding your model
doesn't change that), but it does mean whatever closer placement Phase
1b eventually achieves won't need its own clipping-avoidance system
layered on top, this one already covers it.

**Useful right now, independent of Phase 1b**: even at the current
`INNER_ZOOM_LIMIT`, the camera in mode 0 sits behind/above the player,
meaning your own back and head currently fill a real portion of the
screen. Hiding your own model removes that obstruction immediately,
no GPU-shader work required.

**Not invented for this project**, and not a novel or risky mechanism.
RuneLite's own built-in Entity Hider plugin already ships a real,
shipped "hide local player" option, confirmed via actual player usage
discussions (hiding yourself to see Theatre of Blood's bloat-room
falling-hands mechanic clearly, and to see Nightmare's P5 portals). The
real `EntityHiderPlugin.java` source was pulled to find the exact
mechanism rather than reinvent one:

```java
boolean shouldDraw(Renderable renderable, boolean drawingUI) {
    ...
    if (player == local) {
        return !(drawingUI ? hideLocalPlayer2D : hideLocalPlayer);
    }
    ...
}
```

registered via the now-**deprecated** `Hooks.RenderableDrawListener`.
This plugin uses the current replacement directly instead:
`RenderCallbackManager#register(RenderCallback)`, confirmed real via
its actual source (`net.runelite.client.callback`, copyright header
dated 2025, genuinely current infrastructure, not old or obscure).
Three things confirmed about it that make this safe to build on:

1. **Not exclusive.** `RenderCallbackManager` holds a plain
   `CopyOnWriteArrayList<RenderCallback>`, multiple plugins register
   independently, AND-combined (any one callback returning false vetoes
   drawing, first false wins). Confirmed by reading the real source in
   full, not assumed. This composes safely whether or not the person
   also runs Entity Hider, no conflict.
2. **Architecturally separate from `Client#setDrawCallbacks()`**, the
   single, exclusive slot the base GPU plugin and 117HD each occupy to
   replace the *entire* rendering pipeline (confirmed earlier this
   project: `GpuPlugin.java` calls `client.setDrawCallbacks(this)` on
   start and `client.setDrawCallbacks(null)` on stop, last caller wins).
   `RenderCallbackManager` is a pre-filter every renderer consults
   before drawing each entity, not a competing renderer, so this works
   unmodified under CPU rendering, base GPU, or 117HD.
3. **One check covers the whole model.** Confirmed via the real
   interface hierarchy (`Player extends Actor extends Renderable`,
   `runelite-api` source), a single reference-equality check against
   `Client#getLocalPlayer()` covers body, equipped gear, and weapon
   together as one composited draw call, not a fragment needing
   separate handling.

Registered and unregistered alongside everything else in
`setActive()`, only live while first-person mode is on, to avoid
adding per-draw-call overhead to every other renderable in the scene
while the plugin is toggled off.

**Gaps closed after the first pass at this feature**, found by asking
"what else touches this" rather than shipping the first working version:

- **Cutscene reappearance.** The model now reappears automatically
  during a detected cutscene/forced-camera sequence
  (`plugin.isCameraOverridden()`, the same signal hold-to-look already
  stands down for). Without this, a real cutscene that expects to show
  your character would instead show nothing, reading as broken rather
  than intentional. Same reasoning pattern already used elsewhere in
  this project, applied here too rather than left as a gap.
- **Scope boundary on spotanims and projectiles, documented not
  "fixed."** This only hides the `Player` renderable itself, not
  separate `Projectile`/`GraphicsObject` renderables (spell-cast
  effects, prayer activation glows) even when they originate from or
  target you. Confirmed via `RenderCallback`'s own javadoc, which lists
  these as distinct renderable categories, not one bundled "everything
  about you" concept. Deliberately not extended to cover those: they
  often carry gameplay-relevant information worth keeping visible even
  with your body hidden, the same reasoning the original research
  document had right when it proposed diegetic status cues instead of
  deleting information. Practical effect: a self-cast spell effect may
  visibly play with no body under it. Documented so it reads as a
  decision in-client, not a bug report waiting to happen.
- **Explicitly local-only.** Easy to assume backwards, so stated
  plainly in the class doc comment: this is a client-side draw filter.
  Other players' clients are completely unaffected and see you
  normally. Nothing here touches game state or network packets.
- **Fails open, confirmed not assumed.** `RenderCallbackManager` wraps
  every registered callback's `addEntity()` in its own try/catch and
  treats an exception as "move on," not "hide this," confirmed by
  reading its real source rather than hoping. A bug in this class means
  your model becomes visible again, not a stuck-invisible player or a
  crash.
- **Test coverage, previously zero.** Every other file in this project
  had test coverage before this pass; this one didn't. The actual
  decision logic is now a pure `static boolean shouldDraw(...)` method
  with no RuneLite types, mirrored (not imported, this test file stays
  fully standalone) into `FirstPersonMathTest.java`'s
  `testRenderCallbackDecisionTable()`, which checks all 16 combinations
  of its 4 boolean inputs exhaustively, not a sampled few, confirming
  exactly one combination hides anything and the other 15 all draw.

## Compass strip

`FirstPersonCompassOverlay` (on by default, `showCompassStrip` to turn
off): the standard FPS heading tape at the top of the viewport. A fixed
gold caret marks where the camera points; cardinal letters and ticks
slide under it as you turn, with a fade at the strip's ends. This is
the first element built from the UX mockups, and the first new code
built on the corrected compass convention — under the old documented
convention (yaw 0 = south) it would have shipped showing S while
facing north, with east and west mirrored.

All of its math is in `CompassMath.java`, pure static functions with no
RuneLite types, mirrored and tested in `FirstPersonMathTest`
(`testCompassMath()`, 21 cases): yaw→bearing at all four cardinals,
wrap-around both ways, the directly-behind edge case, the
turn-right-tape-slides-left direction check, and the edge-fade curve.
Display only: it reads `getCameraYaw()` (the actual camera, so it stays
truthful during a cutscene override) and touches nothing.

## Why this plugin assumes you already have

It does not remap any mouse button for camera drag. The official
**Camera** plugin already owns `setCameraMouseButtonMask`, no reason to
duplicate it. Run this alongside Camera (or vanilla middle-mouse drag),
not instead of it. This plugin only manages: zoom lock, pitch relax,
the aim-tile overlay, and now hold-to-look.

## Verified against live source

Pulled directly from `runelite/runelite` and `runelite/example-plugin`
on GitHub, not from training memory, given how much fabricated
specificity showed up in the earlier research docs. Source file and
method, for anything load-bearing:

| Claim | File | Confirmed |
|---|---|---|
| `getCameraMode()/setCameraMode()`, `getCameraFocalPointX/Y/Z()` | `runelite-api/.../Client.java` | real, focal point requires free camera |
| `getCameraFpX/Y/Z()` | `runelite-api/.../Client.java` | real (I called this fabricated earlier in chat, that was wrong) |
| `setCameraPitchRelaxerEnabled`, `setCameraMouseButtonMask`, `INNER_ZOOM_LIMIT = 1400` | `runelite-client/.../camera/CameraPlugin.java`, `CameraConfig.java` | real, mainline RuneLite, not the OpenOSRS fork I'd grabbed earlier without flagging it |
| `VarClientID.CAMERA_ZOOM_SMALL(_MIN/_MAX)`, `CAMERA_ZOOM_BIG(_MIN/_MAX)` | `runelite-api/.../gameval/VarClientID.java` | real, exact names confirmed, not guessed |
| `Client#menuAction(...)`, `MenuAction.WALK(23)` | `Client.java`, `MenuAction.java` | real, this is the actual mechanism, unused here on purpose |
| `getCollisionMaps()`, `CollisionData#getFlags()`, `CollisionDataFlag.BLOCK_MOVEMENT_FULL` | `Client.java`, `CollisionData.java`, `CollisionDataFlag.java` | real |
| `Perspective.getCanvasTilePoly(client, localPoint)` | `runelite-api/.../Perspective.java` | real |
| `Perspective.SINE/COSINE` sized 2048, `UNIT = pi/1024` | `Perspective.java` | real, gives 256 units per octant. Also real: `SINE14/COSINE14` sized 16384, indexed directly by JAU14 camera yaw/pitch in `localToCanvasCpu` — independent confirmation of the JAU14 unit fix. Compass zero-points are NOT defined in this file: camera yaw 0 = north (from the rotation formula), entity orientation 0 = south (`Direction.java`) |
| `WorldPoint#dx/dy`, `LocalPoint#fromWorld`, `LocalPoint#getSceneX/Y` | `coords/WorldPoint.java`, `coords/LocalPoint.java` | real |
| `Actor#getLogicalHeight()` | `Actor.java` | real, not used yet, relevant once Phase 1b can actually relocate the camera |
| `HotkeyListener` | `runelite-client/.../util/HotkeyListener.java` | real, used for the toggle key |
| `Client#getMouseCanvasPosition()` | `Client.java` | real, used for hold-to-look polling |
| `DrawManager#registerEveryFrameListener(Runnable)` | `runelite-client/.../ui/DrawManager.java`, confirmed via `Zoinkwiz/FirstPerson`'s usage | real |
| `setCameraYawTarget`/`setCameraPitchTarget` use an 8x-finer scale than `getCameraYaw`/`getCameraPitch` | `Zoinkwiz/FirstPerson`'s `InputHandler.java`, `PreCalculatedTransformations.java` | real, not in any javadoc, only found by reading working code |
| Cutscenes can override actual camera yaw/pitch independent of target | `Client.java` javadoc on `getCameraYaw()`/`getCameraPitch()` | real, stated directly, no `isInCutscene()` method or confirmed varbit exists though |

One unverified assumption, flagged in `TileMath.java`: the sign of the
octant `dy` table. ~~**Resolved, was wrong.** `WorldArea#canTravelInDirection`
in real `runelite-api` source branches explicitly on sign against compass
collision flags: `dy < 0` is north, `dx < 0` is east, both axes opposite
what this file originally guessed.~~ **SUPERSEDED — that resolution
itself misread the flags** (see "Second correction" at the top). The
collision flag names the entry side of the destination tile, not the
travel direction: `dy > 0` checks `BLOCK_MOVEMENT_SOUTH` because you
enter from the south while moving north. So `dy=+1` is north and
`dx=+1` is east. The octant table's vectors were correct all along;
only the labels around them flipped, twice, in cancelling ways.

## Files

```
src/main/java/com/firstperson/
  FirstPersonPlugin.java        toggle, zoom via CAMERA_DO_ZOOM, override detection
  FirstPersonConfig.java        settings panel
  FirstPersonOverlay.java       tile highlight, crosshair dot, look radius, debug readout
  FirstPersonCompassOverlay.java  heading tape + nearby-entity markers, on by default
  CompassMath.java              pure yaw->bearing->strip-position math
  Palette.java                  the plugin's entire color vocabulary (Rams/Braun warm tokens)
  FirstPersonLookHandler.java   hold-to-look cursor-offset camera steering
  FirstPersonRenderCallback.java  hides own model, off by default
  TileMath.java                 yaw -> facing tile, collision check
src/test/java/com/firstperson/
  FirstPersonPluginTest.java  dev-mode launcher (needs full RuneLite dep)
  FirstPersonMathTest.java    standalone math test suite (zero RuneLite deps)
  YawCheck.java               one-time yaw-to-direction probe (reference only)
```

## Standalone math testing

`FirstPersonMathTest.java` runs without any RuneLite dependency, pure
JDK 21, compiles and runs anywhere `javac` is available:

```
javac src/test/java/com/firstperson/FirstPersonMathTest.java
java -cp src/test/java FirstPersonMathTest
```

95 tests covering: compass-strip math (`testCompassMath()`, including
entity-marker bearings and
the yaw-convention regression the corrected docs now make impossible
to reintroduce silently), SINE/COSINE table generation (exact Perspective.java
constant), yaw-to-direction mapping in the 2048-unit orientation space
(labels corrected 2026-07-10: camera yaw 0 = north, see "Second
correction" at the top; includes `testAllOctantsAgainstRotationFormula()`,
which ties every octant table entry directly to the projection formula
with no compass labels involved), octant table coverage, `circularDiff` edge
cases including wrap-around, `axisNorm` deadzone/linearity/clamp
behaviour, near-plane margin sign conventions, eye-height fraction math,
delta-time rotation framerate-independence, `FirstPersonRenderCallback`'s
full 16-combination decision table, and look-sensitivity grounding
against Zoinkwiz's real shipped arrow-key turn rate. Two are explicit
regression tests: `testOldBugVsFix()` and
`testOverrideDetectorRegression()` each reproduce the old, buggy JAU14
handling next to the fixed version and prove, by executing both against
the same realistic input, that the old one was wrong and the new one
isn't, rather than just asserting the fix is correct. Any remaining
unverified tunable (look sensitivity's 180°/sec figure, the 800/400
override thresholds, the 0.9f eye fraction) can be explored here before
the next in-client session by writing additional test cases, no game
client needed.

## Tools and repos worth knowing before the in-client session

**Already cloned and read this session, keep locally:**
- `github.com/Zoinkwiz/FirstPerson` — the only verified prior art for
  this exact problem. Two source files are load-bearing:
  `InputHandler.java` (the `8x scale` finding) and
  `DetachedCameraMovementHandler.java` (the `-200` height offset).
- `github.com/117HD/RLHD` — the real `NEAR_PLANE = 50` source. The
  `renderer/zone/ZoneRenderer.java` and `HdPlugin.java` are the two
  files that matter for Phase 1b.
- `github.com/runelite/plugin-hub` — the real submission process and
  icon spec (48x72, PNG, root of repo).

**Repos worth pulling if Phase 1b proceeds:**
- `github.com/runelite/runelite` `runelite-client/src/main/java/
  net/runelite/client/plugins/gpu/` — RuneLite's own GPU plugin. The
  base GPU renderer is a much smaller, simpler codebase than 117HD,
  better starting point to understand `DrawCallbacks` and how the GPU
  rendering path actually hooks into the draw loop before reading
  117HD's more complex version.
- `github.com/Adam-/runelite-external-plugins` — a curated collection
  of real, previously-reviewed Plugin Hub submissions. Useful for
  understanding what review-passing code actually looks like in
  practice, specifically the overlay and input-handling patterns.

**Math references that proved useful this session:**
- `Perspective.java` is the single most important file in `runelite-api`
  for this project. `localToCanvasCpu` has the literal rotation formula;
  reading it resolved the yaw-direction question that two rounds of
  inference from other files got wrong. Read the source before trusting
  any description of it.
- `WorldArea.java#canTravelInDirection` is the real collision-aware
  movement math. Useful for verifying anything relating to dx/dy
  conventions and flag mapping.
- `Direction.java` is four lines of documented angle ranges. Settle any
  compass-convention question there first.

**What still needs a running client and can't be pre-verified here:**
look sensitivity constant (6.0 raw units/frame), cutscene override
thresholds (100/50/5), eye-height fraction (0.9f), whether the
117HD near-plane margin actually reads green at `INNER_ZOOM_LIMIT`.
The distance-debug overlay will answer all four within the first minute
of a session.

## Build and run

Same pattern as any RuneLite external plugin:

```
gradle run
```

Launches RuneLite in developer mode with this plugin built in. A real
Gradle 8.10 wrapper is now checked in (copied from the fps-movement-dev
sibling project, 2026-07-10).

**Compile status**: as of 2026-07-10 this project compiles cleanly
against real `net.runelite:client` (latest.release from
repo.runelite.net) — the first mechanical validation that every API
this plugin touches exists with matching signatures. Two fixes came out
of that first compile: `Perspective` imports from `net.runelite.api`,
not `net.runelite.client.ui.overlay`; and the three deprecated
Client-level scene calls (`getCollisionMaps()`, `getPlane()`,
`LocalPoint.fromWorld(Client, ...)`) were migrated to their
`WorldView`-scoped replacements (`client.getTopLevelWorldView()`),
which is the current API surface and what Plugin Hub review expects.

## Phase 1b, not started, needs more groundwork before coding

**SUPERSEDED 2026-07-18: Phase 1b is designed, approved, and built.**
Spec: `../docs/superpowers/specs/2026-07-16-phase1b-true-eye-design.md`;
ADR: `../adr/0002-two-state-camera-eye-orbit.md`; settings guide:
SETTINGS.md "Eye view (Phase 1b)". The closeness plateau was measured
(2026-07-12 `[FPV]` logs: cam-to-eye frozen ~1062 units across
closeness 973–1207 — mode 0 bottoms out 7–8 tiles out), which settled
the route: camera mode 1 with a per-frame focal-point driver (EYE
state), hybrid with the interactive orbit (ORBIT state), single-writer
camera ownership semgrep-enforced. **Correction to the paragraph
below:** the claim that Zoinkwiz's repo never contained GPU code was
itself wrong — the git history shows it was built (`dc73923 "Add joint
gpu and cpu modes"`), then deliberately removed from master (`52eb70a`,
`5a45682`); it survives on branches `gpu-2` and `gpu-with-detached` as
a full GPU-plugin fork (~35 files, GLSL/OpenCL). That removal
strengthens the mode-1-first decision. The section below is kept as
the original research record.

- GPU vertex-shader custom projection pass for true eye-level placement
  while staying in mode 0. **Correction from the deep-research pass**:
  this was previously described as real prior art via Zoinkwiz's
  "GPU-rendering mode." Checked the full `Zoinkwiz/FirstPerson` repo
  tree, there is no GPU-specific or shader code in it at all, only
  `detachedcamera/` and `input/`. That plugin's GPU-mode behavior is
  more likely just the same detached-camera code rendering more
  completely because 117HD redraws the full scene from scratch, not a
  separate shader system. The real prior art, if this gets pursued, is
  117HD's own source (`github.com/117HD/RLHD`, confirmed real and
  substantial: 2,314 commits, GLSL 11.3% of the codebase), not yet
  reviewed in depth. Also confirmed: 117HD and RuneLite's base GPU
  plugin are mutually exclusive, UI-enforced ("Conflicts with GPU").
  **Scope reduced since this was written**: the sub-mesh masking half of
  this problem (hiding head/helmet/hair to stop the camera clipping
  into your own geometry) no longer needs solving here, see "Hiding your
  own model" above, that's built, real, and already handles it
  completely. What's actually still open is narrower than originally
  scoped: only getting the camera physically closer than
  `INNER_ZOOM_LIMIT` in the first place, not what to do once it's there.
  Worth trying camera mode 1 (free camera, already confirmed real and
  capable of true eye-level placement) combined with own-model hiding
  before reaching for 117HD's shader internals at all, mode 1's real
  limitation was losing click-interaction, not clipping, and clipping's
  now solved independently of which camera mode gets used.
- First-person arm/weapon mesh, if ever added, needs to be rigged to
  camera yaw, not `Actor#getCurrentOrientation()`. OSRS always snaps
  the model to face its direction of travel, so a strafe step will
  silently rotate logical orientation away from camera yaw, fine if
  nothing's rigged to it, visibly wrong the moment something is. Also
  now more clearly optional than before: with your own model hidden
  entirely, there may not be a visible arm/weapon to rig in the first
  place, worth deciding intentionally whether a first-person viewmodel
  is even wanted rather than assuming one's needed.

Raw mouse-delta look was the third item here, resolved and implemented
as hold-to-look cursor-offset steering instead, see above, not a true
relative mouselook and not going to become one.

## Deep research follow-ups

Full findings and sources in `deep-research-findings.md`. Summary of
what's new since the last build pass, beyond the GPU-rendering
correction above:

- **Zoom-var fragility is a known, recurring failure, not a hypothetical
  risk.** `VarClientID.CAMERA_ZOOM_SMALL/BIG_MIN/MAX`, what
  `applyInnerZoom()`/`restoreZoomDefaults()` depend on, has broken after
  OSRS updates before: issue #11591 (2020) and issue #19510 (2025), both
  "expand inner zoom no longer working." Worth a sanity check after major
  game updates rather than assuming this stays working indefinitely.
- **Audio ceiling is now fully resolved, tier 1.** `Client` exposes
  `playSoundEffect(id)`, `playSoundEffect(id, x, y, range)`,
  `playSoundEffect(id, x, y, range, delay)`, `playSoundEffect(id, volume)`,
  all using existing `SoundEffectID` constants. No custom audio files, no
  OpenAL access, no true stereo spatialization, only tile-range-gated
  triggering of sounds that already exist in the game. Any future
  diegetic-audio idea has to work within that, not the original PDF's
  invented architecture.
- **Plugin Hub submission is a pointer file, not a code dump.** A fork of
  `runelite/plugin-hub` with one `repository=`/`commit=` entry under
  `plugins/<name>` pointing at this project's own (not yet created)
  standalone repo. Review checklist is explicitly the
  Rejected-or-Rolled-Back-Features wiki this project's whole scope
  boundary is already built around.
- **New design idea, not yet built**: a real, popular WoW addon
  ("First Person Adventure Camera," 1.9k+ downloads) auto-reverts from
  first-person to third on combat start. Worth a
  `autoExitOnCombat` config option in `FirstPersonConfig`, mirrors a
  proven pattern from an adjacent game rather than inventing one.

## Status of the four in-client verification items

Tracked here since these were the explicit target of the last research
pass before this correction was found:

1. **Near-plane margin (green/red at `INNER_ZOOM_LIMIT`).** Still
   genuinely needs the client. No public formula converts the zoom
   `VarClientID` scalar into local-coordinate distance, that
   conversion lives in Jagex's closed engine. The
   `showCameraDistanceDebug` overlay answers this directly and
   immediately once running, nothing further to pre-verify.
2. **Aim-tile direction ("does it point where the camera looks").**
   Confidence raised substantially across two passes. First the
   unit-space conversion was fixed, proven by execution in
   `testOldBugVsFix()`. Then the compass labels themselves were
   corrected (camera yaw 0 = NORTH, not south, see "Second correction"
   at the top) — a labels-only fix, since the octant vectors were
   already right, now proven per-octant against the projection formula
   in `testAllOctantsAgainstRotationFormula()`. Still worth a
   first-look confirmation in-client since no test suite substitutes
   for actually seeing the highlight render, but the checked claim is
   now "highlight sits in front of the camera," verified against the
   same formula the client uses to draw.
3. **Look sensitivity feel.** The specific number (previously an
   uninterpretable "6.0 units/frame," now a real 180°/sec at max
   sensitivity and full deflection) is still a genuine "tune by feel"
   item, that part can't be resolved without a person moving a mouse.
   What's resolved: it's no longer frame-rate-dependent, so tuning it
   in one session will mean the same thing in a later session even if
   the client's frame rate differs between them.
4. **Override-detection false positives during fast normal camera
   use.** Partially resolved, partially still open. The JAU14 bug that
   would have caused this constantly is fixed. A separate, confirmed
   (not hypothetical) risk remains: ordinary manual camera dragging
   goes through the same native target-convergence system the
   override-detector watches, confirmed via the real Camera plugin
   source never calling `setCameraYawTarget()` itself. No way to
   derive a mathematically safe threshold from open source for this
   specific risk, that requires either measuring the native
   convergence rate in-client or accepting the current false-negative-
   biased tuning as a reasonable tradeoff. Explicitly worth its own
   dedicated test in the next session: drag the camera hard with
   Camera-plugin speed turned up, confirm hold-to-look doesn't
   spuriously cut out.
