# Deep Research Prompt: First Person OSRS Plugin, Remaining Gaps

## Context

Continuation of an existing RuneLite plugin project ("First Person"). Phase 1
is built and working from verified source: camera-mode-0 zoom/pitch lock,
an aim-tile highlight overlay, hold-to-look cursor-offset steering, and
cutscene/forced-camera override detection. Repo and README from that build
are the ground truth for what's already confirmed, don't re-derive it.

Two things are explicitly closed and out of scope, do not revisit:
- WASD-driven movement (input-simulation risk, confirmed via RuneLite's
  Rejected-or-Rolled-Back-Features wiki, three independent precedents).
- Relative/raw FPS mouselook via cursor recentering (requires
  `java.awt.Robot`, same risk category as above for a different reason,
  synthesizing native input events).

## Ground rules, read before researching

This project already burned time on a prior research document that
fabricated specific-sounding technical claims (invented API method names,
invented file paths, invented directory structures, a fake audio frequency
formula dressed up with a Greek-letter constant) that read as authoritative
but weren't grounded in anything real. Do not repeat that failure mode.

- **Every specific technical claim needs a primary source**: actual source
  file and line from `github.com/runelite/runelite`, an official RuneLite
  wiki page, an official Jagex statement, or a changelog/patch note with a
  date. Pull the actual file, don't reconstruct it from memory of what a
  RuneLite plugin "probably" looks like.
- **If a claim can't be sourced, say so explicitly** rather than presenting
  a plausible-sounding guess as fact. "Couldn't find a primary source for
  X, here's the closest secondary source, treat as unverified" is a
  complete and useful answer.
- **Distinguish three tiers explicitly in the output**: (1) confirmed
  against primary source, (2) plausible/inferred but not directly
  confirmed, (3) actively contradicted or unverifiable. Use ICD 203-style
  verbal probability language (e.g. "likely," "roughly even odds,"
  "unlikely") rather than false precision when a claim sits in tier 2.
- **No invented specificity.** If a real constant, method name, or file
  path can't be found, don't supply a placeholder that looks like one.
- Where mainline `runelite/runelite` and a fork (OpenOSRS or similar)
  disagree or only one has something, flag which is which. Mainline is
  the trustworthy default; forks need to be named as forks, not silently
  treated as equivalent.

## Research questions

### 1. GPU rendering path for true eye-level camera placement

The core unsolved problem from Phase 1: camera mode 0 has a hard floor on
zoom-in distance, true eye-level placement needs a custom render pass.
Zoinkwiz/FirstPerson's GPU-rendering mode is the only known prior art.

- How does the 117HD / GPU plugin's rendering pipeline actually work,
  specifically: where does it hook into the draw loop (`DrawCallbacks` or
  equivalent), and what's the real mechanism Zoinkwiz's GPU mode uses to
  redraw the scene from a closer camera position? Pull the actual source
  if a GPU-mode-specific file exists in that repo (check
  `github.com/Zoinkwiz/FirstPerson` beyond what's already been read,
  there may be a GPU/shader-specific class not yet pulled).
  - Wait, the existing build already confirmed Zoinkwiz's repo
    structure (`detachedcamera/`, `input/`). Check if there's a separate
    GPU-mode package not yet examined, and if not, confirm that the
    GPU-rendering mode lives in a different branch or isn't in this repo
    at all.
- Why specifically do clickboxes misalign in GPU-rendering mode (per the
  plugin's own README)? Is this because menu-action hit-testing reads
  screen-space coordinates computed via a code path that's separate from
  the GPU plugin's custom draw matrix (i.e. `Perspective`'s
  `localToCanvas`-style math still uses the unmodified mode-0 camera),
  or some other mechanism? Confirm against actual source rather than
  assuming.
- Does 117HD expose any plugin-facing hooks/API of its own beyond what
  RuneLite's base `Client`/`DrawCallbacks` already provide? Check
  117HD's GitHub repo directly.

### 2. RuneLite audio API surface

The original (fabricated) research claimed elaborate OpenAL spatial audio
and a `.runelite/footsteps/` directory. Needs a real answer.

- What audio-related API does `Client` or `runelite-client` actually
  expose to plugins? Is there any positional/spatial audio capability at
  all, or are plugins limited to triggering existing simple stereo sound
  effects (e.g. via `client.playSoundEffect(int id)` or similar, confirm
  exact real method signature)?
- Are there any existing, shipped RuneLite plugins that do custom or
  positional audio cues (not just playing a fixed notification sound)?
  If so, pull their source and document the actual mechanism.
- Is OpenAL/LWJGL audio access available to plugin code at all, or is
  that entirely internal to the client's own sound engine with no plugin
  hook? This determines whether any diegetic-audio direction is even
  technically possible before designing anything around it.

### 3. Screen-space post-processing (vignette-style effects)

- Can a RuneLite overlay draw a full-screen translucent effect (e.g. a
  health-based edge vignette) using only the standard `Overlay`/
  `Graphics2D` API already used in this project, or does anything beyond
  simple shape/polygon drawing require the GPU plugin specifically?
- Are there existing plugins that already do an HP-based or
  damage-based screen overlay effect? If so, what's the actual
  rendering technique (gradient fill, radial gradient, layered
  `Graphics2D` composites)? Pull source rather than guessing.

### 4. Plugin Hub submission process

- What are the actual current requirements for `runelite-plugin.properties`
  fields, icon format/size, and the review process timeline? Check
  RuneLite's official contribution docs/wiki directly, not third-party
  summaries.
- What does the actual PR/review checklist look like for a new
  Plugin Hub submission? Is there a template or checklist file in the
  `runelite/plugin-hub` repo itself?

### 5. Camera plugin and GPU plugin interop

- Search `runelite/runelite` GitHub issues for any reported conflicts
  between the official Camera plugin and other plugins that also touch
  `VarClientID.CAMERA_ZOOM_*` values or `setCameraPitchRelaxerEnabled`.
  Is there a documented best practice for plugins that need to coexist
  with Camera's own zoom/pitch settings (e.g. reading current state
  before writing, rather than capturing once at activation)?
- Does running the GPU plugin change the meaning or valid range of any
  of the zoom `VarClientID` values this project already depends on?

### 6. Comparable UI/UX case studies, beyond what's already found

Already covered and don't need re-research: RS3's "Freedom" camera mode
(March 2019, official, extreme zoom/angle), RS3's native WASD camera-pan
keybinds, RS3's Classic-vs-RS3 camera-follow smoothing toggle, Diablo 4
Season 3's WASD-movement-with-mouse-retained-for-targeting hybrid mode,
Legend of Grimrock's tick/render decoupling.

Worth checking, not yet researched this session:
- World of Warcraft's native first-person mode: it's a tab-target MMO
  with both click-to-move and WASD natively supported, genuinely the
  closest sibling architecture to what this project is attempting. How
  does WoW handle the player's own model/weapon visibility in first
  person? Does click-to-move still function in first-person view, and
  if so, how (screen-space raycast from camera through cursor, into
  world)? How does WoW's third-person camera handle wall-collision
  pull-in, and does that technique generalize to the OSRS near-plane
  clipping problem from Phase 1's open items?
- Any other tab-target or click-to-move MMO/ARPG that's shipped an
  optional first-person or alternate-input mode officially (not via
  third-party mod): what did they keep mouse-driven vs. keyboard-driven,
  and does that split match or contradict the movement-vs-interaction
  separation this project has already landed on?
- Old-school tile/blob dungeon crawlers beyond Grimrock (Eye of the
  Beholder, Wizardry, modern revivals) for any other take on decoupling
  a continuous camera from a discrete movement grid, specifically around
  diagonal movement and corner-cutting collision, which is relevant to
  `TileMath`'s existing octant logic.

## Output format

Per question: finding, primary source (file/line, URL, or dated patch
note), confidence tier (1/2/3 as defined above), and one line on what it
changes or doesn't change about the current plugin design. Flag anything
that contradicts something already in the existing README as confirmed,
that needs to surface immediately, not get buried.
