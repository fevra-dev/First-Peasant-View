# Pickup

## Start here: the operator's client tests (put off on 2026-12-29)

Start the client: `cd ~/Apps/first-peasant-view/.claude/worktrees/eye-view-home/firstperson && ./gradlew run`

1. **Task 8, lost clicks:** lean out of eye view and, before the camera arrives, drink a potion or click a prayer. It should work at once.
2. **Minimap, *Leave on click* on:** click the minimap in eye view. You should walk and stay in eye view.
3. **Minimap, *Leave on click* off and *Click to walk* off:** click the minimap in eye view. You should still walk; clicking the ground should do nothing.
   If 2 or 3 fails, minimap clicks arrive as `WALK`, which Task 8 assumed they do not: fix it in `letsThrough` in `FirstPersonPlugin.java`.
4. **Also not played yet:** the close-up following an NPC who walks away (e7cf700), and *Damage position* Center, Below and Bottom (d9634f0).
5. **For Vigor, not urgent:** in resizable mode, install *All-in-One Orbs* from the Plugin Hub, turn off *Move orbs as a group*, Alt-drag the prayer and
   run orbs to the bottom middle, and click both in the normal view, in eye view and while leaning out. Write the result in Vigor's `PICKUP.md`.

`feat/eye-view-home` is on GitHub, without a pull request. A hook blocks agents from publishing commits, so the operator does that.

## State

**2026-12-28.** PR #1 is merged (7ac5798) and `master` is up to date in this folder. It fixed the three feel bugs and the look-up shake;
the operator confirmed all four in the client.

- **Work in:** `.claude/worktrees/eye-view-home`, branch `feat/eye-view-home`, first commit 19c951b (design, evidence and plan).
- **Read first, in that folder:** `docs/superpowers/plans/2026-12-28-eye-view-home.md`, the build plan. The operator approved it, and the design
  it builds, on 2026-12-28. The design records what the client spikes proved and ruled out, so do not re-run those.
- **Done:** Task 0, ADR-0003 accepted by the operator (f0c0287), design and plan corrected to match. Task 1, the eye is placed for the angle
  the engine will draw (ee0dd21). Task 2, the pitch limit stays low while the plugin is enabled (29a47dd). Task 3, `3` goes from normal play
  straight to eye view and fights leave you there (9bbb8dc). Task 4, the glide, with remembered look height and saved eye zoom (b1761b2,
  notes in 77ed4f5). Arrow keys now turn the view through the plugin whichever way *left looks left* is set (b088a24). JUnit 80 passing, maths and Semgrep clean. The operator played Task 4 on 2026-12-28; see
  *Field notes* above Task 5 in the plan. That led to a fix: *Face opponent* no longer pulls the view back against the arrow keys. The
  operator played tasks 1 to 3 on 2026-12-28: no automatic exit, no failed frame, and `3` works with the chat box collapsed. The rest of the client
  list is in Task 9. Not checked yet: boats, world hop, typing a 3 in a dialogue or amount box.
- **Open from that session:** see *Field notes* just above Task 4 in the plan. A giant's head was cut off on returning to eye view; the remembered
  look height should fix it, to be confirmed in the client, and eye zoom 128 may be needed too. The operator wants an optional setting that hides
  players in the way while `3` is held: Task 5b, after Task 5, and it needs a new ADR first.
- **Your saved settings win over new defaults.** *Drop eye view on combat* and *on click* are now off by default.
- **Confirmed by the operator (2026-12-28, 18:39 to 19:00):** arrow keys are smooth. Walls and doorways right beside the eye are still cut: RuneLite's
  GPU plugin draws nothing closer than 100 units, and moving the eye forward or back does not help. Left alone. The temporary recorder is gone. See *Second and
  third runs* above Task 5 in the plan.
- **Built, reviewed and confirmed in the client (2026-12-28):** ADR-0004, the eye view key works in dialogues (52db14d). JUnit 87 passing. The operator's key
  is now `` ` ``. The client log shows it changing the view during the ferryman's and Osman's dialogues; the operator reports that all four checks were smooth
  (dialogue, numbered menu, answering with a number, Withdraw-X). Not tried: the PIN pad and a cutscene.
- **Task 5 played and liked (2026-12-28):** hold the eye view key to reach, tap to stay out (83b9905). See *Field notes: the operator played Task 5* in
  the plan. Not reported on: alt-tab while holding, and a quick double press.
- **Glide settled (2026-12-28):** the operator picked *Slower* and *Smooth*. They are now the only glide (876376f); the rest is archived in
  `docs/ideas/2026-12-28-glide-options.md`. A tap is one movement (3af1581).
- **Settings (2026-12-28):** 37 are now 28, in seven sections; old and new names are at the end of `firstperson/SETTINGS.md`. The compass, vitals card
  and aim tile are archived in `docs/archive/2026-12-28-hud`, and the operator's own values are the defaults (edd4437).
- **Damage taken (d9634f0):** the operator picked seven looks: *Enso* (default), *Ripple, Seal, Dot, Line, Splat, Number*, drawn in `HitMark.java`. *Ring, Dial* and
  *Edges* are in `docs/archive/2026-12-29-damage-looks`. New setting *Damage position*: Center, Below, Bottom. 183 tests pass; positions not yet played.
- **Close-up in dialogues (ADR-0005): built (9813e71), played and liked on 2026-12-29.** NPCs walked out of it, so it now follows them (e7cf700); that
  part is not yet played. JUnit 175 passing, Semgrep clean. Both changes to the ADR's text are in its addenda.
- **Also in 43641d6, played on 2026-12-29 with Hans:** leaving with the key and coming back in the same conversation brings the close-up back. *Zoom in past walls* (`OrbitGuard`) is
  deleted with the operator's approval; its roof check is now `RoofCheck`. JUnit 178 passing, maths 173, Semgrep clean.
- **Task 8 done (ad6a26a, 2026-12-29):** the menu action decides which clicks pass (`EyeClicks.java`), so the inventory works while the camera moves out.
  `FirstPersonMouseHandler` is deleted. New setting *Click to walk*, new Semgrep rule `adr-0003-no-sent-actions`. JUnit 188 passing, maths 173, Semgrep clean.
  **Not yet played:** tests 1 to 3 above.
- **HUD for hitpoints, run and prayer: mockup only, no code.** `docs/mockups/2026-12-29-hud/index.html`. The operator's picks (2026-12-29): *Vials, Numerals, Alcove,
  Eyelids, Orbs, Carved orbs, Enso, Horizon, Bars*, plus *Diablo*. It is now its own plugin, **Vigor**: `~/Apps/Runelite/Vigor`, read `PICKUP.md` there.
  Nothing more to do for it in this repository.
- **Next: Task 6 of the plan** (the reach camera stays above the ground). Read `ReachFraming.java` first.
- **After that:** Task 5b in the plan, *Optionally hide players in the way while `3` is held*. It starts with a new ADR that supersedes one sentence of
  `adr/0003-eye-view-is-home.md` rule 6, a grill, and **the operator's sign-off before any code**. Read rule 6 first, then `isBehindTheEyes` in
  `FirstPersonPlugin.java`, which 5b reuses. Task 6 does not depend on 5b and can go first.
  `lookHandler` must stay registered before the frame driver in `startUp`, or the eye is placed from last frame's target.
- **Build inline,** one task at a time, with one fresh reviewer at the end.
- **Spike:** `.claude/worktrees/spike-eye-feel`, branch `spike/eye-feel`, uncommitted and throwaway. Remove it once the design is built;
  ask first.
- **This file** lives on `feat/eye-view-home`; the one in the main folder is a link to it. Remove the link before pulling the merged branch into `master`.
- **Uncommitted in the main folder:** `docs/ideas/`. `.claude/settings.local.json`, `.serena/`, `screenshots/` and
  `video bugs reference/` were there before.
