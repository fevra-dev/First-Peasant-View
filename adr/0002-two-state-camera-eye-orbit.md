# ADR-0002 — Two-state camera: EYE (mode 1) / ORBIT (mode 0), single writer

**Status:** Accepted (grilled 2026-07-16, operator sign-off 2026-07-16) · **Date:** 2026-07-16
**Supersedes:** — · **Superseded-by:** Rule 6 superseded by ADR-0003.
Rule 3 extended by ADR-0005

## Context

Phase 1b requires true eye-level first person. Measured evidence
(`[FPV]` instrumentation, 2026-07-12) shows camera mode 0's orbit
bottoms out ~7–8 tiles behind the eye (cam-to-eye frozen at ~1062
local units across closeness 973–1207 at constant pitch); more zoom
cannot deliver eye placement. Camera mode 1 (free camera) delivers
true eye placement but is a non-interactive spectator state at the
game-logic level. A camera stuck in mode 1 by a plugin bug is a
soft-locked client from the player's perspective: no clicking, no
combat targeting. Mode writes scattered across features would make
that failure mode easy to introduce and hard to audit.

Full design: `docs/superpowers/specs/2026-07-16-phase1b-true-eye-design.md`.

## Decision

1. The plugin runs a two-state camera system: **ORBIT** (mode 0,
   interactive, orbit guard active) and **EYE** (mode 1, true eye
   placement, look-only).
2. **`Client#setCameraMode` MUST be called from exactly one class**
   (`CameraStateMachine`); `Client#setCameraFocalPointX/Y/Z` MUST be
   called from exactly one class (`EyeCameraDriver`). No other file
   may touch these APIs.
3. **Single automated target writer:** all automated
   `setCameraYawTarget`/`setCameraPitchTarget` writes MUST flow
   through one class (`AutoCameraWriter`) holding one ledger for
   hijack detection. The only other permitted writers are
   `FirstPersonLookHandler` (player-held manual input) and the two
   one-shot activation writes in `FirstPersonPlugin`. Two independent
   auto-writers detecting each other as "the player" is a proven
   failure mode (grill finding #2).
4. Every path that can terminate the plugin or the EYE state
   (`shutDown`, `setActive(false)`, cutscene stand-down, error
   handling) MUST restore camera mode 0 via the **verified-restore**
   path: client-thread runnable, read-back check
   (`getCameraMode() == 0`), re-queued until confirmed, with a
   `LOGGED_IN` safety net. Fail-closed to the interactive state,
   never to the spectator state.
5. The state machine and all camera writes execute **exclusively on
   the client thread**; AWT-side handlers only enqueue. This is what
   makes mode-check + focal-write atomic with respect to the engine.
6. Auto-transitions are limited to: combat start — self-initiated,
   targeted-by, or hitsplat (EYE→ORBIT); scene mouse-press
   (EYE→ORBIT, config); post-combat return (ORBIT→EYE, config);
   cutscene/conflict stand-down (EYE→ORBIT). All pass one transition
   governor (cooldown + rolling budget; budget exhausted ⇒ hold
   ORBIT until manual toggle). No transition may synthesize input or
   move the player; the settle-window click guard only *consumes*
   real input.

## Considered Options

- **Mode 1 + single-writer state machine — chosen** — true eye
  placement with days-scale effort; interaction loss contained by
  auto-drop policy; only shipped prior art (Zoinkwiz) proves the
  mechanism; failure mode contained by the single-writer rule.
- **GPU custom projection** — rejected for now: full GPU-plugin fork
  (~35 files, GLSL/OpenCL, prior art deliberately abandoned by its
  author); clickboxes misalign at 7-tile offsets anyway; renderer
  lock-in. Documented fallback if EYE proves intolerable.
- **Stay mode 0 and polish** — rejected: plateau measurement makes
  "true first person" permanently unreachable; fails the requirement.

## Consequences

- Easier: auditing camera safety (grep two class names), reasoning
  about stuck-camera bugs, in-client characterization (one driver to
  instrument).
- Harder: features can't take camera-mode shortcuts; every new
  transition goes through the state machine's decision table (which
  is also the point).
- The yaw-based override detector becomes ORBIT-only; EYE uses
  engine-mode-reset counting as its override signal.

## Security Considerations & Mitigations

Grilled 2026-07-16 (`grill-with-threat-model`): 11 findings, all
resolved; full mapping table lives in the design spec. The
design-changing five and their controls:

- **Stranded in the spectator camera during *incoming* combat**
  (finding #1): auto-drop originally keyed only on self-initiated
  engagement. Now drops on targeted-by and `HitsplatApplied` too.
- **Dueling auto-writers cancel each other** (finding #2): closed
  structurally by Decision rule 3 (single `AutoCameraWriter`, one
  ledger).
- **EYE⇄ORBIT flap during scripted sequences** (finding #3): closed
  by the transition governor in Decision rule 6 — latch, cooldown,
  rolling budget, fail-interactive.
- **Silent cross-thread restore failure ⇒ stuck mode 1**
  (finding #5): closed by verified restore in Decision rule 4
  (read-back, re-queue, `LOGGED_IN` safety net).
- **Guard crash / garbage verdict on invalid camera tile**
  (finding #7): guard produces "no verdict" outside scene bounds or
  plane mismatch, and is wrapped fail-open — degrades to no
  correction, never a broken camera.

Standing properties: macro-detection surface unchanged (no synthetic
input, no `menuAction`, no player movement; mode 1 is the same public
API a Plugin-Hub-accepted plugin uses; the settle-window guard only
consumes real clicks). Engine is always ground truth: reset counter
stands down to ORBIT rather than fighting cutscenes (finding #3), and
a competing mode-1 plugin is detected by write/read-back divergence
and yields with a user-visible notice instead of strobing
(finding #9). Zoom-defaults capture-once prevents persisting
plugin-written limits as user state (finding #10).

## Enforcement

`firstperson/semgrep/adr-0002-camera-single-writer.yaml` — fails CI if:
`setCameraMode` is used outside `CameraStateMachine.java`,
`setCameraFocalPoint*` outside `EyeCameraDriver.java`, or
`setCameraYawTarget`/`setCameraPitchTarget` outside the pinned writer
list (`AutoCameraWriter`, `FirstPersonLookHandler`,
`FirstPersonPlugin`). Hardened per grill finding #11: method-reference
usage (`client::setCameraMode`) is caught by regex patterns, and
excludes are exact repo paths, not name globs. Run:
`semgrep scan --config firstperson/semgrep/ firstperson/src/`.

## Output Schema Impact

**Schema Change Type:** none

## Semantic Drift Assessment

Not applicable — no tool output format is produced or changed.
