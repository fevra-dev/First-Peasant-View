# Phase 1b — "True Eye" hybrid camera design

**Date:** 2026-07-16 · **Status:** Approved (operator sign-off in session)
**Repo:** `firstperson/` (First Peasant View RuneLite plugin)
**Companion ADR:** `adr/0002-two-state-camera-eye-orbit.md`

## Problem

Three requirements from live play, recorded as Phase 1b items after the
fifth in-client session:

1. The view should be **true first person** — camera at the character's
   eye level, not an orbit camera zoomed in with the player hidden.
2. **No clipping** on nearby obstructions (walls, tree canopies sitting
   between camera and eye).
3. **Automatic correction inside buildings** (small rooms currently put
   the camera outside the room or inside the roof).

## The finding that shapes everything

The `[FPV]` closeness instrumentation (built in Session 4, exercised
2026-07-12) answered the open "where does the engine stop honoring
zoom" question, and the answer was already in the client log:

```
closeness 973..1207 (pitch held at 691) -> cam-to-eye frozen at ~1062 units
whole session, all settings              -> never below ~900 units (~7 tiles)
```

**Camera mode 0's orbit bottoms out 7–8 tiles behind the eye.** More
zoom cannot deliver requirement 1 — and requirements 2 and 3 are
symptoms of the same 7 tiles of world sitting between camera and eye.
Independent confirmation: Zoinkwiz/FirstPerson's shipped free-cam
driver models the engine's minimum orbit distance as ~750 units at
pitch 0 (`distanceAt0Pitch = 750`, pitch-dependent above that) — the
same engine floor, measured twice by two projects.

Consequence: **eye placement is the root fix**, and the clipping/indoor
work is the fallback policy for whatever orbit behavior remains.

## Operator decisions (locked in session, 2026-07-16)

1. **Eye route:** camera mode 1 (free camera) first; the GPU
   custom-projection route is fallback only. (Sized honestly:
   Zoinkwiz's `gpu-2` branch is a full fork of RuneLite's GPU plugin —
   ~10 Java classes plus ~25 GLSL/OpenCL shaders — which he built and
   then deliberately removed from master: `52eb70a "Remove GPU code"`,
   `5a45682 "Remove GPU method"`.)
2. **Mode policy:** hybrid — explicit toggle between eye view and
   orbit view, plus auto-drop to orbit on combat start (mirrors the
   proven WoW "First Person Adventure Camera" auto-exit pattern),
   optional auto-drop on scene mouse-press.
3. **Orbit fallback:** layered — collision pull-in first; when pull-in
   bottoms out at the plateau and the view is still obstructed
   (typically indoors), smoothly raise the pitch target until
   line-of-sight clears. Deterministic and non-oscillating.
4. **Closeness default: 1034** (final review, 2026-07-16) — the value
   the operator settled on by feel in the 2026-07-12 session, and the
   honest number: it sits at the measured plateau knee, where the
   engine still honors the scalar. The old default (1800) lived deep
   in dead territory where higher values change nothing. `Range`
   stays 896–2800 so the plateau remains re-measurable after game
   updates.

## Verified facts this design stands on

All confirmed against real source this session (2026-07-16), none from
memory. Reference clones live in the session scratchpad; re-clone
`runelite/runelite` and `Zoinkwiz/FirstPerson` to re-verify.

| Fact | Source |
|---|---|
| `setCameraMode(int)`: 0 normal, 1 free camera | `Client.java` javadoc (runelite-api) |
| `setCameraFocalPointX/Y/Z(float)` — require free camera mode | `Client.java` javadoc |
| `setFreeCameraSpeed(int)` exists (new since last check) | `Client.java` |
| In mode 1 the camera orbits the **focal point** at a fixed engine distance (~750 units at pitch 0, pitch-dependent); placing the focal point at *eye + forward-offset* cancels the orbit and lands the camera at the eye | `Zoinkwiz DetachedCameraMovementHandler.java` + `PreCalculatedTransformations.java` (measured pitch-indexed tables, BSD-2) |
| Eye height: `Perspective.getTileHeight(player) − 200` local units (height axis negative-up) | Zoinkwiz's shipped calibration |
| Native yaw/pitch **targets still drive orientation in mode 1** | Zoinkwiz reads `getCameraYawTarget()/getCameraPitchTarget()` in its mode-1 driver |
| The engine can knock camera mode back to 0; the shipped plugin re-forces mode 1 every frame | `FirstPersonPlugin.java` (Zoinkwiz): `if (getCameraMode() != 1) setCameraMode(1)` per frame |
| Mode 1 blocks scene interaction ("unable to interact with any NPCs or Objects") | Zoinkwiz README + our Phase 1 README's game-logic analysis |
| `WorldArea#hasLineOfSightTo(WorldView, WorldArea)` — public Bresenham LoS walk over `BLOCK_LINE_OF_SIGHT_*` collision flags | `runelite-api/coords/WorldArea.java`, `CollisionDataFlag.java` |
| Under-roof detection: `scene.getExtendedTileSettings()[z][x][y] & TILE_FLAG_UNDER_ROOF (=4)`; extended settings are what's actually drawn | `Constants.java`, core `RoofRemovalPlugin.java` |
| No core RuneLite plugin uses camera mode 1 — Zoinkwiz is the only shipped prior art | grep of `runelite-client` |

**Correction to Phase 1 README recorded here:** it claimed Zoinkwiz's
GPU mode never existed as code ("no GPU-specific or shader code in it
at all"). Git history shows it existed, was real, and was deliberately
removed from master; it survives on branches `gpu-2` and
`gpu-with-detached`. The removal *strengthens* the case for leading
with mode 1.

## Architecture

### States

```
OFF ──toggle──▶ ORBIT ◀──toggle/auto──▶ EYE
                (mode 0,                (mode 1,
                 interactive,            true eye placement,
                 orbit guard)            look-only)
```

One `CameraStateMachine` owns every `setCameraMode` write (enforced —
see ADR-0002). `setActive()` in `FirstPersonPlugin` becomes the
three-state transition point; per-frame work joins the existing
every-frame-listener pattern (`lookHandler`, `overrideTracker`).

Transitions:

- **Activation**: OFF → ORBIT always. The plugin never activates
  straight into EYE — entry to the non-interactive state is always a
  deliberate, in-session gesture.
- **Toggle key**: ORBIT ⇄ EYE (existing toggle enters/leaves the
  plugin; a second keybind — or the same key cycling — switches
  states; exact binding decided at implementation).
- **Combat start, both directions** (grill finding #1): EYE → ORBIT on
  (a) self-initiated engagement (`onInteractingChanged` with
  `source == local`, existing `isCombatWorthy` check), (b) **being
  targeted** (`onInteractingChanged` with `target == local` and a
  combat-worthy source), and (c) **taking damage**
  (`HitsplatApplied` on the local player — the definitive incoming
  signal, catches attackers whose interacting change we miss). The
  drop chains into the existing face-opponent smooth turn. No new
  mechanism beyond two extra event filters.
- **Scene mouse-press in EYE** (config, default on): EYE → ORBIT; that
  click is spent on the transition. No synthetic input, ever.
- **Auto-return** (config, default on): ORBIT → EYE after **combat**
  ends plus a linger delay — combat-drop is the *only* auto-return
  anchor. Cutscene-drops never auto-return (see transition governor).
- **Cutscene/forced camera**: EYE → ORBIT, stand down (see Failure
  handling).
- **Deactivate/shutdown**: force mode 0 and restore zoom/pitch
  defaults via the verified-restore path (see Failure handling).

**Transition governor** (grill finding #3): all auto-transitions pass
one rate-limiter. A cutscene/reset stand-down latches EYE re-entry
behind (override cleared) ∧ (cooldown, ~5s) ∧ (manual toggle or a
quiet period with zero engine resets). A rolling budget (max T
auto-transitions per minute) hard-stops any residual flap: budget
exhausted ⇒ hold ORBIT (fail-interactive) until manual toggle.

**Transition settle window** (grill finding #4): after EYE → ORBIT the
camera travels for several frames (`CAMERA_DO_ZOOM` + native
smoothing). Until camera-to-target convergence or a ~400ms cap, the
crosshair shows a settling state and — config `guardTransitionClicks`,
default on — scene left-presses are consumed (passive blocking via
`MouseListener#consume`, the same mechanism Zoinkwiz and core
KeyRemapping already use; nothing synthesized). Prevents the
structurally-guaranteed misclick on the frame after a drop.

### Component 1 — `EyeCameraDriver` (new, EYE state only)

Per-frame (every-frame listener):

1. `getLocalPlayer()` null → no-op (loading screens).
2. If the engine reset the mode, report it to the `CameraStateMachine`
   — which owns the re-force write and the reset counter (ADR-0002
   single-writer rule; see Failure handling). The driver itself never
   calls `setCameraMode`.
3. Read native yaw/pitch targets (hold-to-look and face-opponent keep
   working unchanged — they write the same targets).
4. Compute eye position: player `LocalPoint`, height =
   `getTileHeight(player) − EYE_HEIGHT_UNITS`. Sampled at the player's
   feet every frame ⇒ **slope handling falls out by construction**
   (the Phase 1b slope item resolves here).
5. Compute forward offset canceling the engine's orbit distance at the
   current pitch (port of Zoinkwiz's pitch-indexed tables with BSD-2
   attribution; recalibrate the 750 constant against our own
   `camToEyeUnits` instrument in the characterization session).
6. Write `setCameraFocalPointX/Y/Z`.

**Eye-height reconciliation (code-informed refinement):** the plugin's
`camToEyeUnits()` currently uses `getLogicalHeight() * 0.9f` (an
unverified guess) while Zoinkwiz ships flat `tileHeight − 200`. One
`EYE_HEIGHT_UNITS` definition, shared by the driver and the
instrument, or the instrument will "measure" a phantom offset in EYE
state. Start at 200; calibrate live.

### Component 2 — `OrbitGuard` (new, ORBIT state only)

Per-frame hysteresis ladder, computing *corrections* that it submits
to the `AutoCameraWriter` (it never writes targets itself — grill
finding #2):

- **Obstruction test:** `WorldArea#hasLineOfSightTo` from **player to
  camera** (the API is asymmetric per its own javadoc; direction is
  fixed and documented, and the pitch-raise response self-corrects
  residual false negatives). Camera tile from `getCameraX/Y` (the two
  horizontal axes, verified convention).
- **Validity guards** (grill finding #7): if the camera tile falls
  outside the loaded scene bounds, resolves to a different plane than
  the player, or the world view is instanced such that the mapping is
  ambiguous → **no verdict**: hold current correction, never step it,
  never throw. The guard body is additionally wrapped fail-open —
  a guard bug degrades to "no correction," not a broken camera.
- **Indoor test:** player tile's
  `getExtendedTileSettings() & TILE_FLAG_UNDER_ROOF`. Known interplay
  (grill finding #8): core RoofRemoval *patches* these flags from its
  override data, so the signal varies with that plugin's config. This
  is accepted deliberately — its overrides mark under-roof where map
  data is wrong, i.e. they *improve* our signal — and the debug
  overlay surfaces the live flag so divergent reports are diagnosable.
- **Response ladder:** obstructed ≥ N frames → pull zoom in (existing
  live-zoom mechanism, `applyInnerZoom` path) → still obstructed at
  plateau ≥ N frames → ease pitch target up at a fixed rate until LoS
  clears or pitch cap → M consecutive clear frames → ease back.

### Component 3 — `AutoCameraWriter` (new; the single automated writer)

Grill finding #2 (dueling auto-writers) is resolved structurally: one
per-frame writer owns **every automated camera-target write** in
ORBIT. The face-opponent turn and the OrbitGuard become clients that
submit desired yaw/pitch steps; the writer merges them (yaw from
face-turn, pitch/zoom from guard — disjoint axes, no priority fight),
applies the rate limits, keeps **one ledger** of last-written values
for both axes, and runs the hijack check against that unified ledger.
Self-writes can never be mistaken for player input again, and the
yield rule ("target moved without us → player's camera, player's
call") applies once, globally. `driveFaceTurn`'s stepping logic moves
here essentially unchanged. Manual writers stay separate by design:
`FirstPersonLookHandler` (player-held input) and the two one-shot
activation writes — the ADR's enforcement pins the complete writer
list.

### Component 4 — `CameraStateMachine` (new)

Pure-logic state + transition table (state, event → state, actions) as
a static, RuneLite-free decision function; the plugin class feeds it
events and executes its returned actions. Exhaustively table-tested in
`FirstPersonMathTest` like every other pure function in this codebase.

### HUD

- Crosshair form change: solid dot = ORBIT (interactive), open ring =
  EYE (look-only). Answers "why won't it click" on-screen.
- Compass, vitals, action label: state-independent (action label
  naturally shows nothing useful in EYE; acceptable).
- Aim-tile highlight: ORBIT-only (gated off in EYE).
- Debug overlay grows a state line: state name, camera mode, focal
  point coords, engine-reset count — the characterization session's
  primary instrument.
- Own-model hiding: **forced on in EYE** regardless of config,
  config-respecting in ORBIT. `shouldDraw()` grows one boolean; its
  exhaustive decision table doubles to 32 cases.

## Failure handling

- **Client-thread ownership** (grill findings #5, #6): the state
  machine and every camera write execute exclusively on the client
  thread; AWT-side handlers (hotkeys, mouse) only *enqueue* events.
  Because engine logic and our per-frame callbacks share the client
  thread, a mode check and the focal writes inside one callback are
  atomic with respect to the engine — the mode-1 TOCTOU window
  closes by construction, not by luck.
- **Verified restore** (grill finding #5): restoring mode 0 + zoom
  defaults is a dedicated client-thread runnable with its own
  try/catch that **read-back verifies** (`getCameraMode() == 0`) and
  re-queues itself next frame until confirmed. A plugin-level (not
  state-level) safety net stays registered while a restore is
  pending, and `GameStateChanged → LOGGED_IN` re-checks: plugin
  inactive but mode ≠ 0 ⇒ force restore. The restore path cannot
  silently fail across the AWT→client-thread boundary.
- **Engine mode resets in EYE:** re-force, but count. More than K
  resets inside a rolling window ⇒ the engine wants the camera
  (cutscene, forced sequence) ⇒ drop to ORBIT and latch (transition
  governor) until the override clears and the cooldown passes. This
  replaces the yaw-based detector in EYE, whose premise (actual
  converges to target via mode-0 smoothing) doesn't hold there; the
  yaw detector stays ORBIT-only.
- **Competing mode-1 writer detection** (grill finding #9): on EYE
  entry, if camera mode is already 1 without us having set it, or the
  focal point repeatedly moves between our write and the next frame's
  read-back, another free-camera plugin (e.g. Zoinkwiz's, both
  installed out of curiosity) is fighting us ⇒ drop to ORBIT, log
  `[FPV]` conflict line, one-time user-visible notice naming the
  conflict. Also documented in SETTINGS.md as a known incompatibility.
- **Zoom-defaults capture-once invariant** (grill finding #10):
  `captureZoomDefaults()` runs exactly once per activation epoch
  (OFF → any state), guarded by a flag cleared only on full
  deactivation. EYE → ORBIT re-applies zoom but never re-captures, so
  plugin-written limits can never be persisted as "user defaults."
- **Null player / loading:** all drivers no-op.
- **Zoom across states:** EYE ignores zoom varcs (focal point drives
  position); every EYE → ORBIT transition re-applies
  `applyInnerZoom()` so orbit returns at the configured closeness.

## Config surface

Additions:

| Key | Default | Purpose |
|---|---|---|
| `eyeViewKey` | unbound | toggle EYE ⇄ ORBIT while active |
| `autoDropOnCombat` | on | EYE → ORBIT on combat engagement |
| `autoDropOnClick` | on | EYE → ORBIT on scene mouse-press |
| `autoReturnToEye` | on | ORBIT → EYE after combat + linger (combat-drops only) |
| `orbitGuard` | on | collision pull-in + indoor pitch correction |
| `guardTransitionClicks` | on | consume scene left-presses during the post-drop settle window (~400ms cap) |

Changed defaults:

| Key | Old | New | Why |
|---|---|---|---|
| `zoomCloseness` | 1800 | **1034** | Operator decision 4: felt best in play, and sits at the measured plateau knee — 1800 was dead territory (no distance change past ~1200). Range stays 896–2800. |

(New-key names indicative; final naming at implementation.)

## Testing

- **Pure math first, standing pattern:** focal-offset trig, table
  sampling/interpolation, guard hysteresis ladder, state-machine
  decision table, 32-case `shouldDraw` — all as static RuneLite-free
  functions mirrored into `FirstPersonMathTest.java` (117 tests today;
  these grow it).
- **Characterization session before wiring auto-drop** (mode 1's
  game-logic behavior is closed source; the design tolerates every
  answer, the answers tune defaults):
  1. What exactly is blocked in EYE — scene clicks certainly; is the
     inventory/prayer/interface layer still live? Chat?
  2. What triggers engine mode resets (menus? interfaces? teleports?).
  3. Mode-swap latency — one frame or animated?
  4. Recalibrate orbit-distance constant + eye height with the
     `camToEyeUnits` readout and `[FPV]` log lines.
  5. Does a cutscene (agility shortcut) in EYE trip the reset counter
     as designed, and does the transition governor hold the latch
     through a full rooftop course without flapping?
  6. Incoming-combat drop: stand in aggro range in EYE, confirm the
     targeted-by / hitsplat triggers fire before damage lands twice.
  7. Conflict detection: enable Zoinkwiz's First Person alongside,
     confirm the plugin detects the competing writer and stands down
     with the notice instead of strobing.
- **Regression:** the existing suite must stay green; ORBIT state is
  behaviorally today's plugin.

## Out of scope (unchanged)

- GPU projection route (fallback only; revisit only if EYE's
  interaction loss proves intolerable in play).
- Weapon viewmodel via `RuneLiteObject` (separate experiment).
- Anything that synthesizes input or moves the player (permanent
  boundary, per the Rejected-Features analysis in the Phase 1 README).
- Head-bob, ambient audio triggers (no API / gimmick, as before).

## Adversarial review (grill-with-threat-model, 2026-07-16)

Eleven break paths found; all resolved in this document. Mapping:

| # | Finding | Resolution |
|---|---|---|
| 1 | Incoming attack never triggered auto-drop | Drop on targeted-by + `HitsplatApplied`, not just self-engagement (Transitions) |
| 2 | OrbitGuard and face-turn detect each other as "the player" | Single `AutoCameraWriter` with one ledger; disjoint axes merged (Component 3) |
| 3 | EYE⇄ORBIT flap loop during scripted sequences | Transition governor: latch + cooldown + rolling budget; cutscene-drops never auto-return (Transitions) |
| 4 | Post-drop clicks resolve against a camera in flight | Settle window: crosshair state + optional passive click consumption (Transitions) |
| 5 | Cross-thread restore can silently fail | Verified restore: read-back, re-queue until confirmed, LOGGED_IN safety net (Failure handling) |
| 6 | Mode-flip TOCTOU around focal writes | Client-thread ownership; check+write atomic w.r.t. engine within one callback (Failure handling) |
| 7 | Camera tile outside scene/plane crashes guard | Validity guards → "no verdict"; fail-open wrap (Component 2) |
| 8 | RoofRemoval mutates the under-roof flags we read | Accepted deliberately (overrides improve the signal); debug overlay surfaces the live flag (Component 2) |
| 9 | Competing mode-1 plugin → focal-point strobe | Conflict detection via read-back + mode provenance; drop, notify, document (Failure handling) |
| 10 | Zoom-defaults poisoning via multiplied capture paths | Capture-once-per-activation-epoch invariant (Failure handling) |
| 11 | Semgrep rule bypassable (method refs, name-glob excludes) | Rule hardened: method-ref regex patterns, exact-path excludes, target-write writer list (ADR-0002 Enforcement) |

## Risks

- **Mode 1 interaction loss is broader than documented** (e.g.
  inventory dead too). Mitigation: characterization session first;
  worst case EYE remains a deliberate "immersion mode" and the hybrid
  still stands.
- **Focal-point writes fight the engine's own free-cam fly controls.**
  Zoinkwiz's per-frame overwrite demonstrably wins in shipped code;
  same approach here.
- **Plugin Hub review risk:** mode 1 is the same API Zoinkwiz's
  Hub-accepted plugin uses; no new category of mechanism is
  introduced.
- **Zoom-var fragility after game updates** (known recurring breakage,
  issues #11591/#19510) now affects only ORBIT, not EYE — the design
  reduces exposure to it.
