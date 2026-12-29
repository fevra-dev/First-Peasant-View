# ADR-0003 — Eye view is home; the player's key is the way out

**Status:** Accepted (grilled and reviewed 2026-12-28, operator sign-off 2026-12-28) · **Date:** 2026-12-28
**Supersedes:** ADR-0002 rule 6. Extends ADR-0002 rule 3. ADR-0002 rules 1, 2, 4 and 5 stand. ·
**Superseded-by:** Rule 3, first line, superseded by ADR-0004, which also extends rule 2. Rules 4 and 7
extended by ADR-0005

Tags: `[source]` read in code or published rules, `[measured]` from the client on 2026-12-28, `[assumed]` not tested yet.
RuneLite source was read at 1.13.8. The hotkey behaviour was also confirmed in the bytecode of 1.13.10, the newest version in the build cache.

## Context

ADR-0002 treated eye view (EYE, camera mode 1) as a place you visit: combat and scene clicks threw you out. The operator now wants
to play from it, and has already switched both drops off. Design: `docs/superpowers/specs/2026-12-28-eye-view-home-design.md`.

You cannot attack from eye view, and must not be able to: Jagex's third-party client guidelines list "Offers world interaction in any
detached camera mode" as unacceptable `[source]`. So the way to act is to hold the eye key, which leans the camera out to the
normal, clickable one (a *reach*), and let go to return.

The July grill's first finding was that being attacked could strand the player in a view where nothing is clickable. Its answer was
the automatic drop. This ADR removes that answer by default, so the player's own key has to be a way out that never fails.

## Decision

1. **Eye view is home.** The only automatic exits are:
   - *stand-downs*: cutscene, competing plugin, error, logout or world hop, and standing on a boat;
   - *optional drops*, both off by default: combat, and a click on the scene.

   Being attacked is not an exit. Stand-downs always run and start the cooldown. Optional drops, and the automatic return that may follow
   a combat drop, still pass ADR-0002's governor (cooldown and rolling budget). Every automatic exit is a cut to the normal camera, with
   no glide. No transition may create input or move the player.
2. **The eye key may go from OFF straight to EYE,** after the same steps as normal activation: capture the zoom defaults once, and match the yaw
   target to the drawn yaw. The toggle key still lands in ORBIT. Nothing automatic leaves OFF. From any state, eye view can be entered only
   while logged in and not on a boat.
3. **The eye key leads out of eye view, and never eats what you type.**
   - A dialogue or an amount box is open: the key belongs to the game, in every view. The box is visible and a click closes it.
   - The chat line has text, outside eye view: the key belongs to the game.
   - The chat line has text, in eye view: a short press types, and holding for 300 ms reaches. The one extra `3` in the chat line is accepted.
   - Otherwise the key is the plugin's, and the game does not see it.
   - Once the plugin has acted on a press, its release is always handled, whatever is open by then.
4. **One pitch writer at a time.** `FirstPersonPlugin` may write the pitch target during a glide, the settling after it, a reach, and the ease after a
   tap. While it does, `AutoCameraWriter` holds no pitch goal and the indoor view, orbit guard and combat zoom do not run; afterwards they
   start afresh. Player input ends a glide's or ease's pitch writes at once. In a reach the player steers, and the plugin may then only raise the
   tilt to clear the ground, never lower it.
5. **Eye view clicks are an allow-list.** It applies while the state is EYE **or** the engine is still in mode 1. These `MenuAction` values pass:
   - interface: `CC_OP`, `CC_OP_LOW_PRIORITY`, `ITEM_FIRST_OPTION` to `ITEM_FIFTH_OPTION`, `ITEM_USE`, `ITEM_USE_ON_ITEM`,
     `WIDGET_FIRST_OPTION` to `WIDGET_FIFTH_OPTION`, `WIDGET_TYPE_1`, `WIDGET_TYPE_4`, `WIDGET_TYPE_5`, `WIDGET_TARGET`,
     `WIDGET_TARGET_ON_WIDGET`, `WIDGET_USE_ON_ITEM`, `WIDGET_CLOSE`, `WIDGET_CONTINUE`;
   - `CANCEL`, every `EXAMINE_` value, and every `RUNELITE` value;
   - `WALK`, while *Click to walk in eye view* is on.

   Everything else is swallowed, including `UNKNOWN` and every `_ON_NPC`, `_ON_PLAYER`, `_ON_GAME_OBJECT` and `_ON_GROUND_ITEM` value. During the
   glide out no scene click passes, `Walk here` included. Menu entries are never added, removed, reordered, changed or sent.
6. **Only NPCs behind your eyes are hidden, only during a reach, and never for longer than 10 seconds.** Hiding starts with a press the plugin acted
   on and ends at the first of: release, lost focus, any exit in rule 1, the plugin turning off, or 10 seconds. The limit ends only the hiding;
   the reach itself goes on until one of the others. Your opponent, and any NPC targeting you, are always drawn. Players are never hidden.
   After an exit or a switch-off in mid-press, the key does nothing until it has been released.
7. **Nothing is published until RuneLite has answered.** Three things need a yes in writing: `Walk here` and `Examine` clicks in mode 1, hiding NPCs
   during a reach, and remembering the look height. Any that does not get one is removed from the published build.

## Considered Options

- **Home, with the player's key as the exit (chosen):** it is how the operator already plays, and after an automatic drop you would still have to aim.
- **Keep dropping on attack:** rejected as a default. It interrupts every fight, and the operator turned it off. It stays as a setting.
- **Drop only when health is low:** rejected. It moves the camera at the worst moment, and RuneLite does not accept new high-end boss helpers.
- **Let attacks through in eye view:** rejected. The guidelines forbid it.

## Consequences

- Fights are no longer interrupted, and the July safety net is a setting instead of a default.
- The eye key becomes safety-critical: if a bug kills it, only the toggle key still gets the player out, where before an attack would have.
- A new kind of game action is blocked in eye view until someone allows it. That is the intended direction of failure.
- There is no eye view on boats until the eye is placed in the boat's own coordinates.

## Security Considerations & Mitigations

Grilled 2026-12-28 (`grill-with-threat-model`) against the five rules in the build plan. Eleven findings. A reviewer with no stake then
checked the draft; what that changed is under *Review*. The operator accepted the answers.

### 1. Attacked in eye view, and no longer thrown out (reverses July finding 1)

- **Attack:** something hits you from behind. You cannot see it, cannot click it, and nothing moves the camera.
- **What still works:** walking by minimap or ground, eating, prayer and special attack, because interface clicks pass. The vitals card and own
  hitsplats are on by default, and the game's own health orb is always there.
- **Cost:** in both test rounds together there were 43 reaches `[measured]`. In 28 an NPC was clickable within 275 ms of the press. In 12 it took 414 to
  1924 ms, 8 of those longer than a game tick (600 ms). In 3 no NPC came under the cursor within 3 seconds. These times include aiming, which an
  automatic drop would not save. So answering an attack usually costs less than one tick, and at worst several.
- **Answer:** accepted, on condition that rule 3 holds. *Drop eye view on combat* remains for anyone who wants the old behaviour.
- **What is left:** a player who is not looking at their health gets no push to act. The operator accepted this on 2026-12-28.

### 2. A stray letter in the chat box kills the exit

- **Attack:** the plan ignored `3` whenever the chat line was not empty. Letters typed in normal play land in the chat line, so one stray `w` disables
  the reach, silently. With the combat drop off, only turning the whole plugin off with the toggle key still gets you out.
- **Answer:** rule 3. With text in the chat line, holding still reaches.

### 3. The key eats the digit

- **Attack:** RuneLite's `HotkeyListener` consumes the press and the typed character of any key it matches `[source]`. The plan registers the eye key for
  as long as the plugin is enabled, so a `3` in a bank amount, a message or dialogue option 3 would vanish, even with first person off. The
  plan's test only checked that the view stayed put.
- **Answer:** rule 3, with our own `KeyListener`, since `HotkeyListener` always consumes. The choice has to be made inside the key handler, before the game
  sees the key; core Key Remapping already reads chat and dialogue state there `[source]`. `SETTINGS.md` and two setting descriptions say such
  keys also type into chat. The source says otherwise; correct them.
- **What is left:** a message that starts with `3`, typed on an empty chat line, still moves the view and loses the `3`.

### 4. A lost key release

- **Attack:** the release never arrives, so NPCs stay hidden and the cursor keeps steering. RuneLite reports lost focus as a release, but drops key events at the
  login screen, and rebinding the key mid-hold makes the release stop matching `[source]`. "Only while physically held" cannot be checked,
  because Java offers no way to ask whether a key is down.
- **Answer:** rule 6 lists every ending and adds a limit that needs no key event. All 27 returns to eye view in round 5 came within 8 seconds `[measured]`,
  one session, taps and holds together. A stuck reach is the normal, clickable camera, and one tap of the key ends it.
- **The reverse:** a key still held after a cutscene ends the reach could repeat and send you back in. Hence the last line of rule 6.

### 5. Ground clicks in a detached camera

- **Attack:** read plainly, `Walk here` in mode 1 is world interaction in a detached camera, and it is on by default. `Examine` can be read the same way.
  That another Plugin Hub plugin leaves these clicks alone is not permission.
- **Answer:** rule 7. The setting stays on for the operator's own play, which carries that risk knowingly, and cannot be published without a yes.

### 6. Hiding NPCs as an unfair advantage

- **Attack:** hiding an NPC removes its clickbox `[source]`. The guidelines list "Makes it easier to target 3D entities with a spell by removing some
  options", and RuneLite's rejected list includes hiding attack options on NPCs "based on some conditions". Ours is conditional.
  Also, an NPC that stays visible behind you is one that targets you; the guidelines list "Indicates which player an NPC is focused on".
- **Answer:** core Entity Hider already treats NPCs targeting you as a separate case, and by default keeps them when it hides the rest `[source]`, so the
  signal is not new. Ours depends on position, not on the kind of NPC. That is an argument, not permission: rule 7 asks.

### 7. Hiding NPCs as a danger

- **Attack:** something dangerous stands behind you during a reach and you do not know it was hidden.
- **Answer:** eye view does not show what is behind you either, so a reach hides nothing your eyes were showing. Anything targeting you
  is drawn, and rule 6 limits the time. An NPC that harms an area without targeting anyone stays hidden for the length of the reach. Accepted;
  the setting's description must say so.

### 8. New actions slip through the click filter

- **Attack:** the plan listed what to block and let the rest pass. RuneLite returns `UNKNOWN` for any action it has no name for `[source]`, so the next
  kind of scene action Jagex adds would work in eye view, which is the forbidden case.
- **Answer:** rule 5 lists what may pass. The cost is that a new kind of interface click could do nothing in eye view until it is added.

### 9. Clicks while the state and the engine disagree

- **Attack:** the state turns to ORBIT before the restore to mode 0 is confirmed. If the restore needs a retry, clicks pass while the camera is still detached.
- **Answer:** rule 5 checks the engine's mode as well as our state.

### 10. Superseding rule 6 drops the governor, and two pitch writers return

- **Attack:** ADR-0002 rule 6 also holds the governor and the ban on creating input. Replacing it with a list of exits removes both. Separately, the ease after a tap
  runs in ORBIT, where the indoor view also writes pitch, and `AutoCameraWriter` reads any write but its own as the player's: July finding 2 again.
- **Answer:** rule 1 restates the governor and the ban. Rule 4 allows one pitch writer at a time.

### 11. Boats

- **Attack:** on a boat the player's position is in the boat's own coordinates, and `EyeCameraDriver` uses it as a main-world position `[source]`. The eye would
  land somewhere else on the map `[assumed]`, and with eye view as home, nothing would bring you back.
- **Answer:** rule 1 makes a boat an exit, and eye view cannot be entered on one. RuneLite's `transformToMainWorld` is the likely proper fix, later.

### Review

One fresh reviewer, 2026-12-28. Confirmed and fixed above: the reach cost had quoted only the better round; rule 3 let one press act twice in a
dialogue; rule 5 did not name its list; rule 6 had lost "behind your eyes" and did not say what the limit ends; the boat ban was in no rule;
the Semgrep rule missed most of the menu calls; rule 7 pointed at a checklist that does not exist yet.

Two points go to the build. Frame listeners' exceptions are caught and logged by RuneLite, so today a failing eye frame stays in eye view; every
per-frame path needs its own catch that submits the error exit, and key handling must run before anything that can throw. And Key Remapping's
*Remap F-keys* may turn `3` into `F3` before we see it `[assumed]`; test it in the client.

## Enforcement

None of this exists yet, apart from ADR-0002's three Semgrep rules, which stay as they are.

| Rule | What fails if it is broken |
|---|---|
| 1, 2 | `EyeViewFlowTest`: attacked with default settings stays in EYE; each stand-down lands in mode 0; an error thrown in each per-frame path does too; no entry on a boat or when logged out, from OFF or ORBIT |
| 3 | `EyeKeyTest` and `EyeViewFlowTest`: one case per line of the rule, each checking both the view and whether the key event was consumed |
| 4 | `EyeViewFlowTest`: no pitch goal during a glide, reach or ease. The Semgrep writer list already allows `FirstPersonPlugin`, so it does **not** check this |
| 5 | `EyeClicksTest`: the expected answer for every `MenuAction` is written out by hand in the test, and a value missing from it fails. One flow test covers mode 1 with the state already ORBIT |
| 1, 5: nothing sent | New Semgrep rule `adr-0003-no-sent-actions.yaml` over product code: `menuAction`; creating, setting, removing or changing menu entries; `java.awt.Robot`; `dispatchEvent`; new key or mouse events. Calls and method references both. Match syntax, not text, because existing comments name two of them |
| 6 | `EyeViewFlowTest`: one case per ending, including the 10-second limit, and an NPC in front that stays drawn |
| 7 | **Nothing automatic.** It is a judgement. Task 9 of the build plan gets the question list |

## Output Schema Impact

**Schema Change Type:** none

## Semantic Drift Assessment

Not applicable: no tool output format is produced or changed.
