# Roadmap ideas from July 2026

Moved here unchanged from `firstperson/SETTINGS.md` on 2026-12-28.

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
2. **Zero-code wins tonight**: enable the **GPU plugin** and vanilla
   **"Remove roofs"** for indoor sightlines.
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
