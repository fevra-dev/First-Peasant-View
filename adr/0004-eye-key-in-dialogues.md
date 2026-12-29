# ADR-0004 — The eye view key works in dialogues, unless it could be an answer

**Status:** Accepted (grilled 2026-12-28, operator sign-off 2026-12-28) · **Date:** 2026-12-28
**Supersedes:** the first line of ADR-0003 rule 3 (*a dialogue or an amount box is open*). Extends ADR-0003 rule 2. Every other rule stands. ·
**Superseded-by:** —

Tags: `[source]` read in RuneLite 1.13.8, `[measured]` run on this machine, `[operator]` reported from play, `[assumed]` not tested yet.

## Context

ADR-0003 gives the eye view key to the game whenever a dialogue or an amount box is open, because the operator's key is `3`, which also picks
option 3 and types a 3. So the view cannot be changed while talking to anyone `[operator]`, and the way out of eye view is dead for as long
as a dialogue is open. The operator suggested a key the game does not use, such as `` ` ``. Rebinding alone does nothing: the rule looks at
what is open, not at which key it is.

## Decision

1. **While a dialogue or a box is open, the key belongs to the game if any of these is true. Otherwise it is the plugin's.**
   - The key could be an answer: a digit, from the top row or the number pad, or space. Judged by the key set in the settings **and** by the
     key code and character of the event, so a key that another plugin turned into space counts as space.
   - You are typing in the box: `MESLAYERMODE` is not 0. That covers amounts, names, searches and RuneLite's own chat box panels.
   - The bank PIN pad is open.
2. **After that, ADR-0003 rule 3 goes on as before.** Text in the chat line, holding for 300 ms, and always handling the release are unchanged. So is
   every place that already takes all keys: login screen, map search, report form, name change and focused input fields.
3. **Eye view cannot be entered while the game says a cutscene is playing** (`CUTSCENE_STATUS` is 1), from any state, with or without a dialogue.
   Leaving eye view is always allowed.
4. **The key still only moves the camera.** It never continues, answers or closes a dialogue.

## Considered Options

- **Let it through unless it could be an answer (chosen):** works with any spare key, and `3` keeps behaving as it does today.
- **Only change the key to `` ` ``:** rejected. The rule would still block it.
- **Let every key through:** rejected. `3` would change the view instead of picking option 3.
- **Let only `` ` `` through:** rejected. It ties a rule to one keyboard layout, and the key is a setting.
- **Hold the key in a dialogue, as with text in the chat line:** rejected. Slower, and `3` would both answer and reach.

## Consequences

- With a spare key, the way out of eye view also works in dialogues. With a digit it stays blocked there, as now, and `SETTINGS.md` must say so.
- The operator has to set *Eye view key* to `` ` `` once. The plugin does not change saved keys.
- A letter works too, but is a poor choice: see finding 1.

## Security Considerations & Mitigations

Grilled 2026-12-28 (`grill-with-threat-model`) against a first draft that had only rule 1, with the key judged by its setting alone. Seven findings.

### 1. A typing box we do not recognise

- **Attack:** some box takes text while `MESLAYERMODE` is 0. The character vanishes and the view jumps.
- **Answer:** accepted. Digits and space never vanish, so an amount or a PIN cannot be changed by this. The loss is one `` ` ``, or one letter if a
  letter is bound; `SETTINGS.md` advises against letters. Core Chat Commands also treats 0 as "not typing in a box" `[source]`.

### 2. Typing mode stuck on

- **Attack:** `MESLAYERMODE` stays above 0 after a box closes, and the way out of eye view dies with nothing on screen to explain it.
- **Answer:** the mode is read only while a dialogue or box is open. With nothing open it cannot block the key. Closing a box resets it `[source]`.

### 3. Another plugin turns the key into space

- **Attack:** core Key Remapping can turn a key into space in dialogues. If it runs first, the event arrives with code 32 and no character
  `[measured]`. The first draft looked only at the setting, so it would swallow the press and the dialogue would not continue.
- **Answer:** rule 1 judges the event as well. If our plugin runs first, RuneLite stops at the first plugin that takes the key `[source]`, so the
  key changes the view. Both orders need one key given two jobs.

### 4. Into eye view in the middle of a cutscene

- **Attack:** many cutscenes have dialogues, and today's block happens to stop the key there. Nothing else does: entry checks only for being
  logged in and not on a boat `[source]`. The press would fight the game for the camera until the stand-down fires.
- **Answer:** rule 3. Core Tile Indicators uses the same flag `[source]`. A cutscene that does not set it `[assumed: some do not]` still ends in
  ADR-0002's stand-down.

### 5. Hidden text behind a dialogue

- **Attack:** a stray letter sits in the chat line, covered by the dialogue. Outside eye view the key then does nothing, with no visible reason.
- **Answer:** accepted. In eye view, holding still gets you out, which is the part that matters.

### 6. The dialogue opens or closes during the press

- **Attack:** a press starts in a dialogue and ends outside it, or the other way round, and acts twice or gets stuck.
- **Answer:** the owner is decided once, when the key goes down, and kept until release. `aReleaseIsAlwaysHandled` and
  `aDialogueAnsweredWithThreeDoesNotChangeTheViewOnTheRepeat` already cover this for `3`, and
  `aDialogueOpeningOrClosingDoesNotSplitAPress` covers it for a spare key.

### 7. A dialogue that listens for other keys

- **Attack:** a game menu answers to something other than digits and space, and the plugin eats it.
- **Answer:** accepted `[assumed]`: none is known. If one turns up, a click still answers it, and the key is a setting.

### Review

One fresh reviewer, 2026-12-28, on commit 52db14d: no defect found, and 10 of 10 deliberate breaks made a test fail. Accepted from it: if a cutscene
refuses the automatic return after a fight, the view stays in the normal camera afterwards, as it already does on a boat. No test covers that.

## Enforcement

Built 2026-12-28, except the Semgrep rule in the last row.

| Rule | What fails if it is broken |
|---|---|
| 1 | `EyeViewFlowTest`, from OFF, ORBIT and EYE: `` ` `` changes the view in a dialogue and in an option menu; it types in an amount box, a RuneLite panel and the PIN pad; digits from the top row and the number pad, space, and `` ` `` already turned into space all reach the game |
| 1, stuck mode | Same test: `MESLAYERMODE` above 0 with nothing open does not block the key |
| 2 | The existing cases of `typingThreeReachesTheGame`, `holdingThreeLeavesEyeViewWithTextInTheChatLine` and `losingFocusOrRebindingEndsThePress`, unchanged |
| 3 | Same test: with `CUTSCENE_STATUS` 1, no entry from OFF or ORBIT, and the key still leaves EYE |
| 4 | ADR-0003's planned `adr-0003-no-sent-actions.yaml`. Not built yet |

Two readings need the real client, because the tests supply them: that `MESLAYERMODE` is 0 in an ordinary dialogue, and above 0 in an amount box. If
the first is wrong the key stays blocked, as today; if the second is wrong an amount box loses a `` ` ``.

Both held in the real client on 2026-12-28 `[operator]`: the key changed the view in dialogues and in a numbered menu, and did nothing in Withdraw-X.
The PIN pad and a cutscene have not been tried there.

## Output Schema Impact

**Schema Change Type:** none

## Semantic Drift Assessment

Not applicable: no tool output format is produced or changed.
