# Eye view as home

**Date:** 2026-12-28 · **Status:** Approved by the operator, 2026-12-28
**Covers:** ideas 1 (glide) and 2 (stay in your eyes) from `docs/ideas/2026-12-28-first-person-feel.md`
**Changes:** ADR-0002 rules 3 and 6, through ADR-0003, accepted 2026-12-28. Sections 4 to 6 were corrected to match it the same day.

Tags: `[measured]` came from the client on 2026-12-28 (`2026-12-28-eye-view-home-evidence/run.sh` repeats the camera numbers),
`[operator]` is what the operator reported or decided, `[source]` was read in code or rules, `[assumed]` is not yet tested.

## Why

> "the eye view is the best imo, its the main few we should highlight and finesse for user expereience and enjoyment.
> the only thing taking us out of it i guess is that we cant attack."

Eye view becomes the place you live. The normal camera becomes a quick reach for clicking something, after which you are back in your
eyes. Today's defaults assume the reverse.

## What you get

| You do | What happens |
|---|---|
| Press `3` in normal play | The view glides into your eyes. No `1` first. |
| Walk, look and fight | You stay in your eyes. Being attacked does not throw you out. |
| Hold `3` | The camera leans out in 0.15 s. The cursor steers as it does while holding `2`. Click normally. Let go and you glide back. |
| Tap `3` | You leave for the normal camera, at your own zoom, and stay there until you tap again. |
| Come back | Your look height and zoom are as you left them. |
| Press `1` | The whole plugin turns off, as today. |

## Goals

1. Looking around in eye view is steady: no breathing, no jump.
2. Starting an attack takes one hold and one click, and the monster stays recognisably the same monster in the same place.
3. Nothing has to be set again after leaving and returning.
4. The view has settled within half a second of entering on level ground, and moves evenly wherever it takes longer.

## Not goals

- A minimap that follows you in eye view. Every route tried failed; see section 7.
- Head weight, a round deadzone, eyes that follow your feet, and body sway (ideas 3 to 5).
- Attacking from eye view. See the rules below.
- Seeing through walls and hills behind you while reaching.

**It fails if** eye view offers an action the game's rules forbid, if the player can be stuck in a view where nothing is clickable, or if
the attack view hides something dangerous that the player did not know was hidden.

## Constraints

- `[source]` Jagex's third-party client guidelines list "Offers world interaction in any detached camera mode" as unacceptable, along with
  added menu entries that send actions, moved click zones, and unhiding interface parts such as the minimap. Eye view is a detached camera
  (mode 1).
- `[source]` RuneLite rejects `menuAction`, `java.awt.Robot`, reflection, and plugins that change other plugins' settings.
- `[measured]` The normal camera (mode 0) cannot come closer than about 750 units (5.9 tiles) looking level, 936 at pitch 400 and 1229 at
  pitch 1024. A tile is 128 units. Pitch 1024 is 22.5° down.
- ADR-0002 keeps one class writing the camera mode and one writing the focal point, all on the client thread. That stays.

## Approaches

| | How | Trade-off |
|---|---|---|
| **A. Reach key (chosen by the operator)** | Hold a key to lean out, click, release | The monster still shifts on screen |
| B. Click to switch | Clicking the scene leaves eye view and a second click acts | Two clicks per attack, and click-to-walk is lost |
| C. Automatic | Combat pulls you out and returns you | Exists today; the operator turned it off. It does not help start a fight |

The spike improved on A: reach is a long press of `3`, so there is no extra key.

## The design

### 1. Eye placement

The engine draws with an angle it settles after our last chance to write, so the eye has to be placed for the angle it is about to use.

- Place the eye in `BeforeRender`, not at frame end.
- **Yaw** is the yaw target as it stood at the end of the previous frame. `[measured]` Exact on every turning frame.
- **Pitch** is the same, except when looking up. The engine keeps a pitch floor and lowers it by 1/80 of the remainder per 20 ms client
  tick, so while the drawn pitch is above the target, continue that decay. `[measured]` Looking down was exact on 399 of 399 frames; the
  decay measured 0.0121 against 0.0125.
- **When the engine holds the pitch short of the target** for any other reason, place for the pitch it last drew. That covers its upper
  limit, which `eyeStaysPutWhenTheEnginePinsThePitch` tests and which must keep passing, and steep ground raising the floor. `[measured]`
  Ground raised the floor on 55 frames in round 3, by at most 52 units in a frame, so a one-frame lag there is small.
- Read the targets at frame end. By `BeforeRender` the engine has put the pitch target back to 1024.
- **Settling after entry.** The floor starts wherever the normal camera left it: 1024 on a first entry, and up to about 750 on a return
  near hills. Creeping down from there took 2.5 to 5 s, in uneven steps because one drawn frame can hold one or two client ticks
  `[measured]`. `[operator]` "the time it takes to smoothly settle is longer than it should, i find its still breathes/glitches a little".
  RuneLite has no call that sets the pitch directly `[source]`. Two measures:
  1. Turn the pitch relaxer on when the plugin is enabled in RuneLite, not when eye view starts, so the floor is already low by then.
     `[measured]` Returns with a low floor went from pitch 400 to 100 in 0.2 to 0.3 s. Side effect: in normal play the camera can be tilted
     lower than usual. On disable, put back what the core Camera plugin's *Vertical camera* setting asks for; read it, never write it.
  2. When the floor is still high, do not aim at level and let the engine creep. Move our own target down a smooth curve that stays just
     above the floor. The engine follows a target above the floor exactly, so each frame moves evenly. `[assumed]` in the client; in a
     simulation of the measured floor at 28 ms a frame, the largest jump in step size fell from 12 units to 1.
- Our own steering still stops at 1024 in the normal camera when *Relax pitch* is off.
- `[measured]` In round 4 the placed and drawn pitch differed by at most 5 units on 99% of moving frames. `[operator]` "i dont notice a jump".

### 2. Where your eyes are

- The eye sits half a tile (64 units) behind the true position, always. `[operator]` Picked over none and a full tile. It brings a giant's
  face below the compass strip.
- You can look up to level. The engine allows no higher.
- The eye zoom starts at 128, the widest. Scrolling changes it, and leaving eye view saves it to *Eye view closeness*.
- The look height is remembered until the plugin is turned off. The first entry starts at 220, about 5° down: `[operator]` level at first,
  changed after playing Task 5.

### 3. The glide

- **In:** 250 ms, starting from wherever the normal camera's focal point is. **Out:** 150 ms, the same path backwards; then the mode
  changes. Both ease with smoothstep.
- Zoom follows distance during the glide, so the monster's size on screen changes evenly instead of ballooning. The fitted relation is
  `scale = 472 * e^(0.00271 * (zoom - 128))`.
- Pitch eases along with it.
- One setting, *Glide*: Off, Quick (150 ms in, 90 out), Normal (250, 150), Slow (400, 240). Off is a cut. Default Normal.
  Slower (650, 400) and Slowest (1000, 600), and a *Glide style*, were added for trying out after Task 5.
- Every forced exit (cutscene, conflict, error, logout, turning the plugin off) is a cut. Only the player's own key glides.
- Pressing `3` during a glide in reverses it from where it is.
- `[operator]` "very smooth and yes".

### 4. Reaching

- Pressing `3` in eye view starts the glide out at once. Released within 300 ms it was a tap, and you stay out. Held longer, letting go
  brings you back. A click that lands on something during the press makes it a reach, however short it was.
- Scene clicks during the glide out are swallowed, so an early attack click cannot turn into a walk.
- **A tap is one movement.** Let go on the way out and the camera bends towards the player's own, arriving when it would have anyway. Only a
  tap that outlasts the way out (possible on Quick, Normal and Slow) still has two parts, as follows.
- **After such a tap,** zoom and tilt ease, as long as the way out takes, from the reach framing to the player's own, as saved on entering eye view. If the plugin
  was started with `3`, that is the plugin's normal camera with its own settings. `[operator]` Confirmed.
- Once the press is a hold (300 ms, or a click), the cursor steers as with the look key. Before that it may be a tap, which must not swing the view.
- The reach camera tilts to at least pitch 400 (about 9° down). That is 2.3 tiles closer than at 1024 and aims higher up the monster.
- The zoom is the smaller of two: the one that keeps the target the same size, and the largest that keeps its head in view. The target is
  whoever you are fighting; without one, assume 200 units away and 240 tall.
- The 0.4 s click guard does not apply to a reach.
- `3` never eats what you type. With a dialogue or amount box open it belongs to the game. With text in the chat line it types, except that in eye
  view holding it for 300 ms still reaches.
- `[measured]` Over rounds 4 and 5 there were 43 reaches. An NPC was clickable within 275 ms in 28, after 414 to 1924 ms in 12, and not within
  3 seconds in 3. These times include aiming.
- **While `3` is held, NPCs behind your eyes are not drawn or clickable,** apart from the one you are fighting and any that is targeting
  you. They stand between the camera and you, cover the target and steal the click. Other players are never hidden. This uses RuneLite's `RenderCallback.addEntity`, as the core Entity Hider does. `[operator]` Works, and holding `3` feels like holding `2`.
  They come back after 10 seconds even if the key is still held; the reach goes on.
- Your own character is not drawn during a glide or a reach, whatever *Hide own model* says. It would stand in front of the target. After
  a tap the setting applies again.
- **The reach camera stays above the ground.** `[operator]` "a bit of the ground/hill is showing on certain angles". Sample the ground height
  along the line from the player to the camera and raise the tilt until the line clears it, before the glide out and while steering.
  `[assumed]`
- Rocks, walls and trees cannot be hidden, because that is decided when the map loads. They can still block a reach.

### 5. Staying in your eyes

- *Drop eye view in combat* and *Drop eye view on click* default to **off**. Both remain as settings.
- *Face opponent* also runs in eye view, through `AutoCameraWriter`, and gives way to look input as it does now, with one
  change: steering during a reach only pauses it. On returning to your eyes it is armed again for whoever you are fighting. Without this,
  every attack made by reaching would switch it off. `[operator]` Asked for this in round 5.
- Turning the plugin on with `3` goes straight to eye view. Turning it on with `1` still lands in the normal camera.
- A forced exit still lands in the normal camera and does not return by itself. Standing on a boat is one, and eye view cannot be entered there: the
  player's position is in the boat's own coordinates, so the eye would be placed wrongly `[assumed]`.
- Eye view can be entered only while logged in.

### 6. Only looking and walking in eye view

- In eye view a scene click passes only when the top option is `Walk here`. `Examine` and `Cancel` pass from the right-click menu. Any
  other option in the scene is swallowed, not clicked. The filter lists what may pass, in ADR-0003 rule 5, so a kind of action nobody has listed is
  blocked. It also applies while the engine is still in mode 1 after leaving.
- `[measured]` That filter is needed: for a moment after entering, the menu still holds `Attack` from the normal camera.
- **Ground clicks are built with a switch,** *Click to walk in eye view*, default on. The game offers them itself, and a plugin on the
  Plugin Hub that uses the same camera leaves them alone, but no rule clearly allows them. If the RuneLite team says no, the switch and
  the clicks go, and walking is by minimap, which is interface and not the detached view.
- The plugin's description does not advertise ground clicks in eye view. The operator asks the RuneLite team about them before
  publishing, along with `Examine` clicks, hiding NPCs in a reach, and remembering the look height. Whatever gets no yes is left out of the published build.

### 7. The minimap

The game draws its map around a point that stops moving in mode 1. RuneLite cannot move that point, and the one it reports
(`getCameraFocusEntity`) follows the player even while the drawn map is frozen, so it cannot be used as a check.

**Decision:** leave it alone. The map recentres on every reach and every return to the normal camera, and clicks go where the drawn map
shows, so walking by minimap works; only your own dot drifts off centre. The compass strip stays correct. A proper fix needs a new RuneLite
call that recentres the map in mode 1. That is worth suggesting to the RuneLite team in the same message as the ground clicks.

Tried and rejected:

| Tried | Result |
|---|---|
| Mode 0 only while the interface is drawn | Map stays frozen. On for all of round 5 `[operator]` |
| Mode 0 for the whole draw | Map is right, but the camera sits a median 697 units behind the eye and sees under the ground `[measured]` |
| Mode 0 for 150 ms | Map recentres, but the view visibly jumps `[operator]` |
| Mode 0 for eight draws, hidden behind a held frame | Map stays frozen `[operator]`, and each try stalls the view for 172 to 307 ms `[measured]` |
| The 150 ms version hidden the same way | Not tried. It should recentre the map, but it would stall the view just as long, which the operator already noticed as lag |
| Our own map drawn on top | Clicks still use the game's frozen centre: one landed 13 tiles away `[measured]` |

## Safety

- ADR-0002 rule 4 stands: every exit restores mode 0 and reads it back.
- Not being thrown out when attacked reverses finding 1 of the July grill. You can walk, eat and pray in eye view, a reach usually takes less than
  a game tick, the vitals card shows your health, and the old setting is still there. Accepted in ADR-0003, finding 1.
- Hiding NPCs ends when the key is released, when the window loses focus, and when the plugin turns off. A missed key release must not leave
  them hidden or leave the camera out.

## ADR-0003

`adr/0003-eye-view-is-home.md` holds the binding rules. Where this design and the ADR differ, the ADR wins.

## Checks

| Behaviour | Check |
|---|---|
| Eye placement | Replay the recorded traces: placed against drawn pitch within 5 units on 99% of moving frames. Undo the floor rule and it fails |
| Tap or hold, reversal, lost key release | State-machine table tests |
| Zoom and look height survive a round trip | Extend `LookAndZoomFeelTest`. `leavingEyeViewGivesBackThePlayersOwnZoom` changes because zoom now eases; `lookingUpStopsAtTheEngineLimitUnlessRelaxed` changes because eye view always looks up to level |
| Face opponent after a reach | Reach, steer, attack, release: it is armed. Steer in eye view: it gives way |
| Clicks in eye view | The expected answer for every `MenuAction`, written by hand; an unlisted one fails |
| Hidden NPCs | Behind and held: hidden. Released, after 10 seconds, in front, your opponent, targeting you, or a player: shown |
| Mode writes | Existing Semgrep rules, unchanged |
| Settling | Simulated floor at 1024, 750 and 1: after the one frame needed to find the floor, the written target never drops below it, and steps never grow by more than rounding |
| Reach above ground | Flat, rising and falling ground behind the player: the camera ends above it |
| Feel and frame rate | The operator, in the client |

## Calls made without the operator

Each came out of the builder check and can be overruled: the click-to-walk switch, swallowing clicks during the glide out, a click making a
short press a reach, keeping attackers visible, hiding your own character while reaching, re-arming *Face opponent*, and turning the pitch relaxer on
with the plugin.

## Left to the builder

Class boundaries and names, setting labels, how the traces are stored as test data, and the order of work after the grill. The spike is
reference only (`spike-round5.patch`); none of it is merged.
