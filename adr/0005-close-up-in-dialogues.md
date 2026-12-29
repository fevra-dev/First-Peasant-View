# ADR-0005 — In eye view, a dialogue you started gets a close-up

**Status:** Accepted (grilled 2026-12-28, operator sign-off 2026-12-28) · **Date:** 2026-12-28
**Supersedes:** — Extends ADR-0003 rule 4 (one more pitch writer) and rule 7 (one more question for RuneLite), and ADR-0002 rule 3 (the automatic
yaw writer also runs in eye view). Every other rule stands. · **Superseded-by:** —

Tags: `[source]` read in RuneLite 1.13.8 or our code, `[measured]` from the client logs and screenshots of 2026-12-28, `[operator]` said by the
operator, `[assumed]` not tested yet.

## Context

The operator scrolled in on an NPC while talking and liked it: "a few more npc closeup ideas, maybe on dialogue we can have a set zoom too?"
`[operator]`. Doing it by hand has a price: the zoom reached for the conversation (621) was saved as the eye view zoom, so monsters were close up
afterwards too `[measured]`.

A camera that moves by itself is new here. In eye view only the player's key moves it today, and ADR-0003 rule 4 lists who may write the tilt.

What the plugin can know:

- The NPC's side of a dialogue has a portrait, `InterfaceID.ChatLeft.HEAD`. When its model type is `NPC_CHATHEAD`, its model id is the NPC's id.
  Core Time Tracking identifies farmers this way `[source: PaymentTracker.java]`.
- You cannot click an NPC in eye view, so a conversation always starts from the normal camera, usually in a reach `[source: ADR-0003]`.

## Decision

1. **When.** The close-up starts only if all of these are true:
   - the state is EYE, or a glide is on its way there;
   - an NPC portrait is showing, and it is **the NPC you last clicked**: same id, still in the scene, at most 5 tiles away;
   - you are not steering, nobody is fighting you, no cutscene is playing, and *Close-up in dialogues* is on (the default).
2. **One movement.** The camera turns, tilts and zooms together, with the *Glide* speed and style. A turn never goes faster than 160° a second, so a
   large one makes the whole movement longer. If a glide into eye view is under way or about to start, it ends in the close-up and does not stop
   in your eyes first. With *Glide* Off it is a cut.
3. **Framing.** Head and shoulders: the top 40% of the NPC, with the head one eighth of the screen below the top edge. Worked out from the NPC's
   height and distance, within the eye view zoom range. Aimed while the camera moves, then fixed: it does not follow an NPC that wanders.
   *Dialogue closeness* makes it closer or wider.
4. **It stays put.** Your own lines, menus of answers, and other speakers change nothing. There is at most one turn per conversation.
5. **How it ends.** When no dialogue has been open for 1.2 seconds, zoom and tilt ease back to what they were. **The direction stays:** you are
   still facing the NPC. If the same NPC speaks within that time, nothing moves.
6. **The player always wins.**
   - Steering stops the turn and the tilt at once, and the tilt you choose is kept afterwards. The zoom still goes back when the dialogue ends.
   - Scrolling changes the close-up and is saved to *Dialogue closeness*, never to *Eye view closeness*.
   - The eye view key works as always (ADR-0004), leaves from the close-up, and ends it for this conversation.
   - Being hit, or attacked, ends it. So does every exit in ADR-0003 rule 1.
7. **It never costs an input.** No key or click is swallowed, delayed or sent because of a close-up, and no dialogue is advanced.
8. **Your own framing is out of reach.** While a close-up is on, or easing back, neither the eye view zoom nor the look height is recorded or saved.
9. **Writers.** The turn goes through `AutoCameraWriter`. The tilt goes through the settling code in `FirstPersonPlugin` that glides use. While a
   close-up is on, no other automatic writer runs.
10. **Only ids are read,** never the text of a dialogue, and nothing about a conversation is logged or stored.

## Considered Options

- **Close-up on the NPC you clicked (chosen):** the camera moves only as a result of something you did.
- **Close-up on whoever speaks:** rejected. Random events speak without being asked: Count Check did on 2026-12-28 `[measured]`.
- **A fixed zoom:** rejected. 621 suits a man at one tile. It crops a giant and misses a gnome.
- **Zoom only, no turn or tilt:** rejected. It enlarges whatever is in the middle, which is often a wall or a chest.
- **Cut between speakers:** rejected. Tiring in long quests, and every cut is a turn.
- **A slow push-in while they talk:** later, if at all. Nothing here prevents it.
- **Turn back afterwards too:** rejected. A second turn you did not ask for, away from the person you are standing with.

## Consequences

- Two more settings, *Close-up in dialogues* and *Dialogue closeness*. The second replaces scrolling in and back out by hand.
- Conversations that no click on an NPC started get no close-up: letters, telephones, random events, NPCs who walk up to you.
- In *Toggle* look mode the cursor steers all the time, so there is a close-up only while look is off.
- `Glide` needs an inward bend. It can only bend on the way out today.

## Security Considerations & Mitigations

Grilled 2026-12-28 (`grill-with-threat-model`) against a first draft: *whenever an NPC portrait shows in eye view, turn to the nearest NPC with that
id, zoom in, and go back when the portrait is gone*. Eleven findings.

### 1. An NPC you did not ask takes the camera

- **Attack:** a random event walks up and speaks during a fight. The view swings away from the monster and closes in on a stranger.
- **Answer:** rule 1: only the NPC you last clicked, and not while something is fighting you.

### 2. In and out, over and over

- **Attack:** an NPC with one line, talked to repeatedly. Osman's greeting came three times in 8 seconds `[measured]`. Between two lines the portrait
  also disappears for a moment, and your own lines have none. Each one zooms out and in.
- **Answer:** rules 4 and 5. Slow repeats still move the camera each time; accepted, since each is a conversation you started.

### 3. Two movements again

- **Attack:** you let go of the key, the camera glides to your eyes, and then the close-up starts. The operator has just reported this fault in taps.
- **Answer:** rule 2.

### 4. The close-up becomes your fighting zoom

- **Attack:** `rememberEyeView` records zoom and tilt on every frame `[source]`, so the next exit saves the close-up as your own.
- **Answer:** rule 8. It also covers a crash or logout in the middle.

### 5. The wrong one of two

- **Attack:** two NPCs share an id, such as bankers, and the camera turns to the one you are not talking to.
- **Answer:** rule 1 follows the clicked NPC itself, not the nearest with that id.

### 6. An NPC whose id changes

- **Attack:** many quest NPCs have one id in the scene and another on screen. The portrait shows either, the check fails, and nothing happens.
- **Answer:** compare with both the plain and the transformed id. Which one the portrait uses is `[assumed]`; a miss means no close-up, never a wrong one.

### 7. The plugin mistakes itself for the player

- **Attack:** `AutoCameraWriter` takes any change it did not make for the player's hand, and stands down. In a close-up the tilt is written elsewhere, and
  the engine moves the tilt target in eye view by itself (design, section 1). The turn would stop at once.
- **Answer:** in eye view it watches only the direction. Steering is known from the look handler, not guessed from the tilt.

### 8. Stuck in the close-up

- **Attack:** a dialogue never reports closing, or the NPC disappears. You are left at a narrow zoom in a view where nothing is clickable.
- **Answer:** a missing NPC counts as the end. The key works throughout (rule 6), and a hit or any stand-down ends it.

### 9. Motion sickness

- **Attack:** a half turn in 0.65 s while the view narrows.
- **Answer:** the 160° a second limit from the opponent turn: a half turn takes 1.1 s. *Close-up in dialogues* switches it all off.

### 10. A very small, very large or distant NPC

- **Attack:** the framing asks for a zoom outside the range, or a tilt above level, which the engine does not allow.
- **Answer:** both are limited to what eye view allows. A tall NPC at close range may lose the top of its head; accepted, and the zoom can be scrolled.

### 11. Is an automatic turn allowed?

- **Attack:** a reviewer reads "turns the camera to an NPC" as help the rules forbid.
- **Answer:** it adds no information and no input, and shows whom you already clicked. Still `[assumed]`: it joins the list in ADR-0003 rule 7, and is
  removed from the published build without a yes.

## Enforcement

Nothing is built yet. Each rule gets a case in `EyeViewFlowTest`, seen failing first and then broken on purpose.

| Rule | What must fail if it is broken |
|---|---|
| 1 | Each condition by itself prevents the close-up, next to a case with all of them where it happens; two NPCs with one id |
| 2 | Letting go of the key with a dialogue open changes size on screen in one direction only; a half turn takes at least 1.1 s |
| 3 | A gnome, a man and a giant, at 1 and 3 tiles: top of the head and the 40% line land where the rule says, or the zoom is at its limit |
| 4, 5 | A player line, a menu, a second speaker, and a gap of 1.1 s move nothing; a gap of 1.3 s does |
| 6, 7 | Steering, scrolling, the key and a hit; and a click and a key reach the game during the movement |
| 8 | *Eye view closeness* and the look height are the same after a close-up, a logout in it, and turning the plugin off in it |
| 9 | `adr-0002-camera-single-writer.yaml`, unchanged |
| 10 | A new Semgrep rule: no `getText()` in the close-up class |

To confirm in the real client before the rest is built, by logging only: which id the portrait has for a changed NPC, how long the gap between two
lines is, and whether an NPC's reported height is its real height. If the gap is longer than 1.2 s, rule 5's number changes with it.

## Addendum, 2026-12-28: built, and what the client showed

The three open facts, from 9 dialogues logged by a temporary probe (a668e53, since deleted) `[measured]`:

- **Id:** for the two NPCs whose id a quest had changed (4286 and 11580), the portrait had the plain id (6165 and 11645). The code accepts either.
- **Gap between two lines:** none was ever seen. The shortest time without a dialogue was 3.6 s, between two conversations. 1.2 s stands.
- **Height:** the reported height equalled the model's height every time, 193 to 236.

Two things differ from the text above:

- **Rule 3, someone small.** Below a height of 180, more than the top 40% is shown; at 130 and below, all of them. The operator picked a goblin picture
  as the right distance "for smaller creature like goblin" `[operator]`: eye zoom 440, tilt 1488. This rule gives 487 and 1518 at one tile; 40%
  would have given 824. That goblin was an opponent, not someone talking, so the close-up on a small NPC is still to be seen in the client.
- **Rule 2, the turn.** It speeds up and slows down like the glide, and 160 degrees a second is its fastest moment. A half turn takes 1.7 s, not 1.1 s.

Found while building: `AutoCameraWriter` was not a singleton, so a second class asking for it got its own copy with its own record of what it last wrote,
which ADR-0002 rule 3 forbids. It is one now.

*Dialogue closeness* is a number of zoom steps added to the worked-out zoom, from -400 to 400. The rules are tested in `DialogueCloseUpTest`, and rule 10 by
`firstperson/semgrep/adr-0005-no-dialogue-text.yaml`. Not yet played in the client.

## Addendum, 2026-12-29: played, and it now follows them

The operator played it: "it seemed to work tho, good work!", and "note that npcs can walk away after we zoom in on them" `[operator]`.

**This changes the last part of rule 3 ("it does not follow an NPC that wanders").** The camera rests until they have moved 9 degrees aside or a third of a
tile nearer or farther, then eases after them, turning, tilting and zooming, and rests again. It never turns faster than 160 degrees a second. Looking around
ends the following for that conversation. More than 5 tiles away counts as the end of the close-up.

Why holding still was wrong `[measured]`, client log and screenshots of 00:33: Cadmus walked off and the view stayed on his back. The operator tapped the key,
which ends the close-up (rule 6), and eye view's own zoom was later saved as 663 instead of 320, probably zoomed in by hand `[assumed]`. That is the fault this
ADR set out to remove. If it happens again although the camera now follows, look at rule 6 next: coming back to the eyes in the same conversation could
bring the close-up back.

## Addendum, 2026-12-29: coming back brings it back

Asked whether the close-up should return when you leave with the eye view key and come back during the same conversation, the operator said yes `[operator]`.
**This changes rule 6 ("and ends it for this conversation").** The key still works at any moment and leaves from the close-up. Coming back to the eyes while
that conversation lasts starts it again, also during your own line or a menu. After a hit or an attack it does not come back, and neither does it once the
conversation is over or the NPC is gone.

## Output Schema Impact

**Schema Change Type:** none

## Semantic Drift Assessment

Not applicable: no tool output format is produced or changed.
