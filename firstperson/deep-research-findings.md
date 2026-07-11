# Deep Research Findings: First Person OSRS Plugin

Run against the prompt in `deep-research-prompt.md`. Two corrections to
the existing project README surface here, flagged inline, not buried.

## 1. GPU rendering path for true eye-level placement

**Finding:** There is no GPU-specific or shader-related code anywhere in
`Zoinkwiz/FirstPerson`. Pulled the full repo tree: `FirstPersonConfig.java`,
`FirstPersonPlugin.java`, `detachedcamera/DetachedCameraMovementHandler.java`,
`detachedcamera/PreCalculatedTransformations.java`, `input/InputHandler.java`,
`input/ToggleInputHandler.java`. That's the entire `src/main`. No vertex
shader, no projection override, nothing GPU-specific.
**Source:** `api.github.com/repos/Zoinkwiz/FirstPerson/git/trees/master`,
full tree, confirmed twice this session.
**Confidence:** Tier 1, confirmed absence.
**Correction needed:** the existing README states Phase 1b would draw on
"real prior art via 117HD/GPU plugin's existing custom render path" from
Zoinkwiz's plugin specifically. That's wrong. The "GPU Rendering mode" the
plugin's own README describes is more likely the same detached-camera
code simply rendering more completely because 117HD redraws the full
scene from scratch every frame, not a separate shader system Zoinkwiz
built. Likely (tier 2, inferred, not confirmed against 117HD source
directly), not confirmed.

**Finding:** 117HD (`117HD/RLHD`) is a real, large, active codebase: 2,314
commits, 78 stars, 65 forks, BSD-2-Clause, language split Java 86% / GLSL
11.3% / C 2.7%. The GLSL share confirms actual vertex/fragment shaders
exist in this codebase.
**Source:** `github.com/117HD/RLHD`, repo page, language stats.
**Confidence:** Tier 1, repo is real and substantial.
**What it changes:** if Phase 1b's vertex-shader approach is pursued, the
real prior art is 117HD's own shader source directly, not Zoinkwiz's
plugin. That's a large codebase, full architecture review (finding the
actual near-plane clipping handling, if any) is its own research pass,
not completed here, flagging as a follow-up rather than guessing at its
internals.

**Finding:** 117HD and RuneLite's own built-in GPU plugin are mutually
exclusive, UI-enforced ("Conflicts with GPU" shown when both are
enabled).
**Source:** `github.com/RS117/RLHD/issues/52`.
**Confidence:** Tier 1, direct user report plus the conflict message text.
**What it changes:** any Phase 1b design depending on 117HD needs to
account for three-way exclusivity between CPU rendering, base GPU
rendering, and 117HD, not just "GPU vs non-GPU."

## 2. RuneLite audio API surface

**Finding:** `Client` exposes exactly four sound-related methods:
`playSoundEffect(int id)`, `playSoundEffect(int id, int x, int y, int range)`,
`playSoundEffect(int id, int x, int y, int range, int delay)`,
`playSoundEffect(int id, int volume)`. Plus `getMusicVolume()`/
`setMusicVolume()` and a read-only `getAmbientSoundEffects()`. All sound
IDs come from the existing `SoundEffectID` constant set, there is no
method to load or play an arbitrary custom audio file or buffer.
**Source:** `runelite-api/.../Client.java`, lines 1150-2020, read directly.
**Confidence:** Tier 1, complete method signatures pulled from source.
**What it changes:** this fully resolves the audio question from the
original fabricated PDF. No OpenAL access, no custom WAV loading, no true
stereo-panned spatialization exposed to plugins. What's real instead: the
`(id, x, y, range)` overload does give world-position-based audibility
(a sound plays only within `range` tiles of a point), which is a
real, if much cruder, form of positional audio than the PDF invented. Any
diegetic-audio direction has to work within "trigger an existing sound ID
at a tile location with a tile-radius cutoff," not custom synthesized
waveforms.

**Finding:** Did not find a shipped plugin doing custom positional audio
cues beyond standard notification sounds in the time available this pass.
**Confidence:** Tier 3, not found, not confirmed absent either, just not
located.

## 3. Screen-space post-processing (vignette)

**Finding:** Not separately verified against a specific precedent plugin
this pass. `Overlay#render(Graphics2D)` is already in use in this
project (`FirstPersonOverlay.java`), and `Graphics2D` is standard Java
AWT, gradients and alpha compositing (`RadialGradientPaint`,
`AlphaComposite`) are part of the base JDK, not something that needs
RuneLite-specific confirmation to exist.
**Confidence:** Tier 2, general Java knowledge, not RuneLite-specific
verification, no precedent plugin pulled to confirm someone's actually
shipped this pattern.
**What it changes:** technically there's no blocker to a full-screen
vignette overlay using what's already proven working in this project.
Worth a dedicated pass to find a real precedent plugin before building
one, rather than assuming the absence of a search hit means it doesn't
exist.

## 4. Plugin Hub submission process

**Finding:** Submission isn't a code dump into `runelite/plugin-hub`.
That repo holds one pointer file per plugin under `plugins/<name>`
containing a `repository=` URL and a `commit=` hash pointing at your
own separately-hosted repo. Workflow: fork `plugin-hub`, branch, update
the `commit=` line, push, open a PR. Direct quote from that repo's
README: "We will review your plugin to ensure it isn't malicious,
doesn't break Jagex's rules, or isn't one of our previously
Rejected/Rolledback features."
**Source:** `github.com/runelite/plugin-hub` README, read directly.
**Confidence:** Tier 1.
**What it changes:** confirms the Rejected-or-Rolled-Back-Features wiki
(already the basis for this project's whole scope boundary) is explicitly
the review checklist, not just background reading. Also confirms this
plugin needs its own standalone repo before any submission step is
possible, the current zip/local-folder form isn't submittable as-is.

## 5. Camera plugin interop

**Finding:** The real, current Camera plugin feature list (full wiki page,
not the partial snippet read earlier): expand inner zoom, expand outer
zoom limit, vertical move height extension, hold-to-zoom (Ctrl-gated),
Ctrl-triggered zoom reset to a configured position, zoom speed,
right-click-to-middle-click remap, ignore Examine on right-click-drag,
middle-mouse-always-opens-menu, invert horizontal/vertical, and "Adds
Look South, East, and West to the compass' right-click menu."
**Source:** `github.com/runelite/runelite/wiki/Camera`, read in full.
**Confidence:** Tier 1.
**Correction needed:** earlier in this project, the directional
look-snap feature (Look North/South/East/West) was attributed to the
OpenOSRS fork specifically, with mainline RuneLite's real Camera plugin
described as not having it. That's incomplete. The capability does exist
in mainline, just exposed through the compass widget's right-click menu
rather than dedicated keyboard hotkeys like OpenOSRS's version. The
underlying feature was correctly judged safe and precedented either way,
but the access-mechanism claim needs fixing.

**Finding:** The zoom-limit `VarClientID` mechanism this project's
zoom-lock depends on has a real history of breaking after OSRS updates,
independent of any multi-plugin conflict. Two examples: issue #11591
(2020), "Camera plugin inner zoom does not work," and issue #19510
(2025), "Camera Plugin Expand Inner Zoom No longer working," both
describing the same expand-inner-zoom feature silently failing after a
game update.
**Source:** `github.com/runelite/runelite/issues/11591` and `/19510`.
**Confidence:** Tier 1, both are real, dated, on-topic issue reports.
**What it changes:** this project's `applyInnerZoom()`/
`restoreZoomDefaults()` should be treated as a feature with a known
track record of silent breakage on game updates, not just a
multi-plugin-conflict risk. Worth a periodic sanity check after major
OSRS updates rather than assuming it stays working indefinitely.

**Finding:** Direct evidence of a multi-plugin Camera/GPU conflict
specifically wasn't found this pass (the 117HD/base-GPU conflict in
section 1 is adjacent but not this). Not confirmed either way.
**Confidence:** Tier 3, not located.

## 6. Comparable UI/UX case studies

**Finding:** World of Warcraft's first-person mode is mechanically the
same pattern already confirmed for RS3's "Freedom" mode: it's not a
separate mode, it's the third-person zoom continuum pushed to its
minimum distance. "Scroll up... if you continue to scroll up, you will
enter first person mode."
**Source:** itstillworks.com WoW first-person guide, corroborated by
general knowledge of WoW's camera system.
**Confidence:** Tier 1 for the mechanism (well-established, widely
documented), tier 2 for the specific source's overall reliability (a
generic how-to site, not a primary Blizzard source).
**What it changes:** strengthens the existing finding that "first-person
via extreme zoom" is a common, low-risk, well-trodden pattern across
major MMOs, now confirmed in two unrelated games (RS3, WoW), not a
one-off.

**Finding:** A real, documented WoW Classic community project (Turtle
WoW forum) hits nearly every problem this project has already solved,
independently, in a much less constrained engine: they hold right-mouse
continuously for persistent look via an external AutoHotkey script (not
a native game feature), remap left-click to target-nearest since precise
click-aiming doesn't work well in first person, and explicitly call out
crosshair-driven targeting as "a much bigger endeavor" than just drawing
a crosshair. Also flags the same too-close-to-the-ground complaint this
project's Phase 1b eye-height item already anticipates.
**Source:** `forum.turtle-wow.org/viewtopic.php?t=11884`.
**Confidence:** Tier 1 for what the post describes (direct primary
account), tier 2 for how representative one player's setup is.
**What it changes:** the AutoHotkey-for-persistent-look detail is a
useful negative data point, even in a much less strictly policed game,
achieving always-on first-person look without a held button required
reaching for an external input-simulation tool. That's the same
mechanism category (synthesized native input) already ruled out for this
project, now with cross-game corroboration that it's not just an OSRS-
specific obstacle.

**Finding:** A shipped, popular WoW addon ("First Person Adventure
Camera," 1.9k+ downloads on CurseForge) auto-reverts from first-person to
third-person specifically on combat start, then back afterward.
**Source:** CurseForge listing, read directly.
**Confidence:** Tier 1, real shipped addon with download counts.
**What it changes:** new, not previously considered design idea: an
"auto-exit first-person on combat start" config option would mirror a
real, popular pattern from an adjacent game, worth adding as a
`FirstPersonConfig` option rather than something invented from scratch.

## Summary of corrections needed in the project README

1. The Phase 1b GPU-rendering claim overstates what Zoinkwiz's repo
   actually contains. Soften to: real prior art is 117HD's own shader
   source, not Zoinkwiz's plugin, and that source hasn't been reviewed
   in depth yet.
2. The Look North/South/East/West attribution needs fixing: the
   capability exists in mainline RuneLite's Camera plugin too (compass
   right-click menu), not OpenOSRS-exclusive as previously stated.
3. New, worth adding rather than correcting: the 117HD/base-GPU mutual
   exclusivity, the zoom-var historical fragility (two dated issues),
   the real audio API ceiling, the Plugin Hub submission mechanics, and
   the combat-auto-exit design idea from the WoW addon precedent.
