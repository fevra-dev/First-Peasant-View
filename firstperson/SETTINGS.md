# First Peasant View — Settings Guide

Every option the plugin has, what it actually does under the hood, and
how to tune it. The plugin never moves you, never clicks for you, and
never touches game state — everything here is camera and display only.

## Mode & camera

| Setting | What it does |
|---|---|
| **Toggle key** | Enters/leaves first-person mode. On entry: zoom pushes to your Closeness value, the pitch target levels to a near-horizon 300 JAU14 (measured from real play — an earlier "the engine floors pitch at 1024" claim was simply wrong; live readouts show actual pitch reaching ~115), and the HUD (compass, vitals, crosshair) appears. On exit everything restores, including your previous zoom. |
| **Face opponent on attack** | When combat starts, the camera pans smoothly (160°/sec, hold-to-look feel) to face what you engaged, tracking its live position — attack from range and you'll still end up facing it when you arrive. Cancels instantly on any manual camera input, hands off once aligned, and by design can never snap back after the kill (the turn is many small steps, never one far-away jump for the engine to revert). |
| **Closeness** | How far in the camera zooms while active. See the deep-dive below — this is the setting that decides how "first-person" it feels. Applies **live**: drag the slider while active and the camera follows. |
| **Lock zoom to closest** | Keeps the zoom pushed in. Turn off if you want first-person HUD/controls but normal scroll-zoom. |
| **Relax pitch limit** | Extends how far the camera can pitch *top-down* (overhead). It does **not** let you look flatter than the engine's floor, so it does nothing useful for first-person. Safe to leave off. |

### Closeness deep-dive (what 1800, 2400… actually mean)

The number is the engine's **zoom scalar**, not a distance. Jagex's
closed engine converts it to a camera position, so exact distances
can't be computed from open source — but they can be **measured**, and
the plugin ships the instrument: turn on *Show camera distance debug*
and read `cam-to-eye` (in local units; 128 units = 1 tile).

Reference points:

| Zoom scalar | What it is | Measured cam-to-eye |
|---|---|---|
| 512 | game default | (far — normal third person) |
| 896 | vanilla max zoom-in | — |
| 1400 | Camera plugin's proven "expand inner zoom" limit | ~750–930 units (≈ 6–7 tiles) observed |
| 1800 | our default | measure on your setup |
| 2400–2800 | untested territory | measure — see below |

Two honest caveats:
1. **Distance also varies with pitch.** The camera orbits, so cam-to-eye
   reads differently looking level vs. looking down. Compare values at
   the same pitch (easiest: right after toggling on, before touching
   pitch).
2. **The engine has a ceiling we can't see in source.** Raise Closeness
   and watch cam-to-eye: while the number keeps falling, the engine is
   honoring the value; where it **plateaus** is the real maximum. Values
   past the plateau change nothing. If you find the plateau, that number
   is the correct default for everyone.

Why closeness matters beyond feel: every unit closer means less world
between the camera and your eye — fewer walls and tree canopies
blocking the view. (Per-frame hiding of scenery between camera and eye
is not possible with RuneLite's public API — static scenery visibility
is decided at scene load, not per frame — so distance is the honest
lever.)

`117HD near-plane margin` on the same readout: how far the camera is
from 117HD's clip plane (50 units). Positive/green = no clipping risk.

## Eye view (Phase 1b)

| Setting | What it does |
|---|---|
| **Eye view key** | Switches between the orbit view (clickable) and the true eye-level view. In eye view the camera sits at your character's eyes — real first person — but the engine treats it as a spectator camera: **you cannot click NPCs or objects**. The crosshair becomes an open ring to say so. |
| **Drop eye view on combat** | Combat returns you to the clickable view automatically — whether you attacked, something targeted you, or you took damage. The face-opponent turn then orients the fight. |
| **Drop eye view on click** | A left-click on the scene in eye view switches back to orbit. That click is spent on the switch; the next one interacts normally. **Minimap clicks are exempt** — they pass through untouched, so if the engine accepts minimap walking in mode 1 (test live), you can navigate while staying in eye view, watching your character walk. |
| **Eye view closeness** | The zoom scalar used in eye view (default 250). Eighth-session discovery: the free camera's orbit radius follows the zoom, so eye placement only lands right at a matching zoom — 512 already read "too close" in play, ~250 felt best. Applies live; each change logs the measured cam-to-eye for calibration. |
| **Return to eye view after combat** | A few seconds after a combat-triggered drop ends, eye view resumes. Only combat drops auto-return — click and cutscene drops stay in orbit until you switch back. |
| **Orbit camera collision** | In orbit view, walls between the camera and you slowly pull the zoom in, then ease back. Retamed after the sixth session (it used to cycle and fight you): slower windows, gentler steps, and a strict budget — at most 4 interventions per minute, then it stands down. Pull-in only. |
| **Indoor pitch assist** | The escalation the old guard did automatically: when pull-in bottoms out and the view is still blocked, gently raise pitch until it clears. **Off by default** — the sixth session found automatic pitch movement fights the player. |
| **Show own hitsplats** | Damage you take rises and fades bottom-center, and the vitals HP bar flashes red — replaces the overhead hitsplats you can't see with your model hidden. |
| **Guard clicks after view switch** | Absorbs scene clicks for ~0.4s after leaving eye view while the camera is still travelling (amber crosshair dot) — prevents clicking the wrong thing mid-flight. Passive; nothing is ever clicked for you. |

**Sixth-session retune (2026-07-18):** Look mode now defaults to
**Toggle** — steering with the cursor while clicking normally "felt
the most natural for first person" and is the intended core play
style; eye view stays the optional keybound extra. Closeness's floor
dropped 896 → **512** (vanilla default distance): the old floor read
as "always zoomed in too far" with no way out.

**Closeness default is now 1034** (was 1800): measured 2026-07-12, the
engine stops honoring the scalar around ~1200 — cam-to-eye froze at
~1062 units across 973–1207 — so 1034 is the operator-preferred value
at the plateau knee. Higher values changed nothing. (The ported orbit
tables independently reproduce this: the mode-1 orbit model predicts
~1052 units at pitch 691, matching the measurement within 1%.)

**Known incompatibility:** Zoinkwiz's "First Person" plugin also
drives the mode-1 camera per frame. Running both makes them fight;
this plugin detects the fight, stands down to orbit, and logs a
`[FPV]` conflict line. Run one or the other.

## Look (hold-to-look steering)

| Setting | What it does |
|---|---|
| **Hold to look** | The steering key. While held, cursor offset from screen center turns the camera like a controller stick. Release = cursor is a normal mouse again. |
| **Look mode** | *Hold* = steer only while the key is down. *Toggle* = tap to enter look mode, tap to leave — no held key. Try Toggle if holding feels like work. |
| **Look sensitivity** | Max turn rate at full deflection. 3 (default) = 54°/sec; 10 = 180°/sec. Chosen by feel in-client; the original calculated default (5 → 90°/sec) matched prior art but felt too fast in the hand. |
| **Look deadzone (px)** | Dead radius around center before any turning. Stops drift while clicking near the middle of the screen. |
| **Look radius (px)** | Cursor distance from center for maximum turn rate. Between deadzone and radius, response follows a 1.6-power curve: small offsets = fine aim, edge = full speed. |
| **Invert look yaw / pitch** | Flip horizontal / vertical steering. Defaults: cursor left looks left, cursor up looks up. |
| **Show look radius** | Draws the deadzone and max-rate rings plus the amber steering dot while looking. Good for learning the feel; turn off once it's muscle memory. |

**Key advice:** adjacent movement-hand keys work well (e.g. toggle `1`,
look `2`). Bare letters/numbers also type into the chat entry line —
harmless but visible. **Avoid Alt**: RuneLite uses Alt-drag to move
overlays (including this plugin's cards).

**WASD camera keys:** the opt-in already exists — RuneLite's core
**Key Remapping** plugin ships *disabled by default*; enabling it is
one toggle in the plugin list. It was evaluated for absorption into
this plugin (operator request) and deliberately rejected after reading
its source: WASD remapping isn't a key swap, it's a chat-locking
subsystem — script callbacks intercepting the chatbox, a
"Press Enter to Chat" typing state machine, dialog/bank-pin/world-map
guards — and a copy of it here would fight the original whenever both
were enabled. Key Remapping for coarse turning + this plugin's
hold/toggle-look for aiming is the intended full control scheme.

## HUD

| Setting | What it does |
|---|---|
| **Show compass strip** | The heading tape at top-center. Fixed amber caret = where you point; letters slide under it. Reads the *actual* camera, so it stays truthful even in cutscenes. |
| **Show nearby on compass** | Actors marked on the strip by direction: **white** = other players, **red** = attackable NPCs, **yellow** = everything else. 25-tile range, nearer = brighter, threats drawn on top. First-person surrenders peripheral vision; this is the replacement. |
| **Show crosshair** | The small center dot (paper on a dark backing disc — visible on bright sky and dark floors without glow). |
| **Show vitals card** | Your name, combat level, and four bars — hitpoints (green, red at ≤25%), prayer (cyan), run energy (yellow), special attack (teal; shown regardless of weapon since the client exposes no honest way to know if the wielded weapon can spend it); in combat, your opponent's name, level, and health (numbers like `38/70` where max HP is known from RuneLite's NPC dataset, a percentage where it isn't — players, unlisted NPCs). 3-second linger after combat. **Alt-drag it anywhere.** Overlaps with the mainline *Opponent Information* plugin — run one, not both. |
| **Show action label** | Quiet label near the cursor naming what a left-click would do ("Chop down Tree") — the crosshair-label concept from the UX mockups. Reads the client's own live menu, so it can't disagree with what a click actually does. Silent for plain walking/cancel, while the right-click menu is open, and while steering with hold-to-look. Overlaps with the core *Tooltips* plugin — run one, not both. |
| **Show aim tile** / **Aim tile range** | Highlights the walkable tile your camera faces, up to N tiles ahead, stopping at walls. Informational only — you still click to walk. |
| **Hide own model** | Your character (body, gear, weapon, nameplate) isn't drawn while active. Same mechanism as Entity Hider's "hide local player" — pure draw filter, other players still see you, clicking/combat unaffected. |

## Diagnostics

| Setting | What it does |
|---|---|
| **Show camera distance debug** | Movable panel: cam-to-eye distance (the Closeness instrument), 117HD near-plane margin, and the override-detector's inputs/verdict. A dev tool, off for normal play. |

The plugin also writes greppable `[FPV]` lines to the client log:
~1.5s after every Closeness change it logs the measured cam-to-eye
(so sweeping the slider produces the closeness→distance curve
automatically), and every override-detector flip logs when it fired
and why — which makes the cutscene/agility check a matter of reading
the log, not watching the screen.

## Renderer compatibility

- **CPU renderer**: fully supported.
- **Base GPU plugin**: supported, and **recommended** — its FOV slider
  is the single biggest zero-code immersion win (wider FOV reads far
  more first-person). Works on macOS (OpenGL 4.1).
- **117HD**: composes with this plugin in principle (both use shared,
  non-exclusive hooks), **but 117HD itself does not run on Intel
  integrated Macs.** Verified from the client log on such a machine:
  driver caps at OpenGL 4.1 (the macOS ceiling), `Indirect draw:
  false`, `Storage buffers: false`, and `WARN: The GPU only supports 0
  image units` — 117HD then black-screens and can hang on toggle-off.
  That failure happens with or without First Peasant View. Use the base
  GPU plugin on these machines.
- Vanilla **"Remove roofs"** (OSRS setting) is worth enabling for
  indoor sightlines.

## Operator roadmap ideas (eighth session, 2026-07-19)

Recorded from play, not yet designed — each gets the usual
research → design → grill pass before code:

- **Eye-view minimap navigation** as a first-class mode: watch your
  character in eye view, click the minimap to move. Depends on the
  live test above. The minimap's own zoom could pair with it
  (zoomed-in minimap for tight navigation, out for travel).
- **Minimal circular map** — a clean, Rams-reading minimap: just the
  circle, no run/wiki/orb chrome. Likely its own Plugin Hub plugin
  rather than a First Peasant View feature.
- **Compass strip as a standalone plugin** — the heading tape carries
  its own weight outside first person; a candidate spin-off.
- **UI skin pass** — collapsible inventory/chat, translucent panels,
  blur-on-dark text in RuneScape yellow or paper tones. A separate
  skin project, not this plugin.
- **Closeness field notes**: melee combat best ~1052 (1049–1072 band);
  hilly terrain good at ~723–863; bridge/lookout views good ~863–945
  cam-to-eye. The combat-zoom default reflects the first; terrain
  -adaptive closeness is a possible future driver (slope-aware, like
  the height-aware combat zoom).

## Immersion roadmap (in recommendation order)

1. **Crosshair action label** — straight from the UX mockups ("Chop Oak
   tree"): the top menu action rendered as a quiet paper label near the
   cursor. The biggest immersion win available with real APIs; next to
   build.
2. **Zero-code wins tonight**: enable the **GPU plugin** and raise its
   **FOV**, and vanilla **"Remove roofs"** for indoor sightlines.
3. **Auto-exit on combat** toggle — proven pattern from a popular WoW
   addon ("First Person Adventure Camera"); optional, off by default.
4. **Subtle vignette** — cheap with `RadialGradientPaint`; only if it
   serves focus rather than decoration, off by default.

### Phase 1b candidates (real research items, from live play)

**Status 2026-07-18: designed, approved, and BUILT** — spec at
`../docs/superpowers/specs/2026-07-16-phase1b-true-eye-design.md`,
ADR-0002, and the "Eye view (Phase 1b)" section above. Camera
collision → OrbitGuard (pull-in + pitch ladder); true eye placement →
EYE state (mode 1 focal-point driver, the mode-1 interaction loss
handled by the hybrid auto-drop design rather than avoided); slope
handling → resolved by construction (eye height samples the tile per
frame). Weapon viewmodel remains the open experiment. The items below
are kept as the original research record.

- **Camera collision / look clamping** (operator idea, and a good one):
  stop the camera's orbit from passing through walls — when a yaw/pitch
  change would put the camera inside geometry, clamp it (or pull the
  camera in closer, the classic MMO resolution) so rooms feel like
  rooms instead of dollhouses. Needs per-frame camera-position vs.
  scene-geometry testing and a non-oscillating response policy; the
  same work also answers wall/tree bleed-through.
- **True eye placement.** Correctly diagnosed in play: today the camera
  is still an orbit camera zoomed in with the player hidden, not the
  player's eyes. Getting the camera AT the eyes means camera mode 1
  (loses clicking — the Zoinkwiz limitation) or a GPU projection
  override (117HD-style shader work). The near-plane margin numbers
  collected this week say the GPU route has room.
- **Weapon/shield visible while body hidden**: impossible with the
  current mechanism — the render callback sees the player as ONE
  composited renderable (body + gear + weapon together), there is no
  per-part veto. The honest route is a first-person viewmodel:
  spawning a client-side weapon model near the camera (RuneLiteObject
  API). Experiment, not commitment.
- **Slope handling**: on hills the orbit anchors to the player's tile
  height, so the view reads "looking downhill" oddly. No mode-0 lever
  exists; noting it as an eye-placement sub-problem, not separately
  fixable.

Deliberately not planned: head-bob (no API for it), ambient audio
triggers (the client only exposes existing sound IDs at tile ranges —
gimmick territory).
