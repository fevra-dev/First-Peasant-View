# Lessons

Newest first. Terms marked * are in the glossary at the bottom.

## 4. A reading with two causes was taken as proof of one (2026-12-28, task 4 of the eye view plan)

**What happened.** The engine will not always tilt the camera as far up as we ask, so the plugin works out the engine's limit: if the camera was
drawn lower than we asked, that must be the limit. But dragging the view down with the mouse gives the same reading. The plugin then believed in a
limit that was not there, and gliding out of eye view stopped at tilt 521 instead of the player's own 300.

**Why it was dangerous.** The mistake had been there since task 1 and did nothing visible, because the plugin only ever held the view
where the player had just put it. It started to matter when a later change moved the view somewhere else.

**What to do.** Before treating a reading as proof of a cause, list what else produces it, and check for that too. Here the current target
settles it: after a drag the camera is where the target says, and at a limit it is not.

## 3. Two checks that cover for each other look tested when neither is (2026-12-28, task 3 of the eye view plan)

**What happened.** The eye view key must be left to the game while a dialogue is open. The code looks for that in several places in the game's
interface. The test opened a dialogue by setting two of them at once. It passed, and it still passed with either one of the two checks deleted.

**Why it was dangerous.** The list of checks looked fully tested. Someone could have removed one as redundant with every test still green, and
a `3` typed into that kind of box would have moved the camera instead.

**What to do.** Set one signal per test case. To find cases like this, delete each check in turn and see whether a test fails. Doing that for 32
rules in this change found four that no test was watching.

## 2. A test can steer something the plugin is not using (2026-12-28, 29a47dd)

**What happened.** The new test helper, `PluginRig`, builds the real plugin. To simulate looking around, it asked the injector* for the
look handler. The look handler is not a singleton*, so the injector built a second one. The test steered that one, and the plugin's own
never moved.

**Why it was dangerous.** Several checks say "steering up does not go past this limit". With nothing being steered, those pass whatever the
code does. Only one test gave it away: it expected the view to move, and it had not.

**What to do.** Get an object from the plugin that owns it (`plugin.getLookHandler()`), not from the injector. Pair every "this must not move"
check with one where it must. When a test fails, read the number: failing is not enough if it is not the failure you predicted.

## 1. "Run it later" does not mean "run it after them" (2026-12-28, 29a47dd)

**What happened.** The core Camera plugin switches the pitch relaxer* off whenever one of its settings changes, and we have to switch it back
on. The plan was to queue our change with `clientThread.invokeLater`, so that it ran after theirs.

RuneLite calls the listeners for an event one after another: highest priority first, and equal priorities in order of class name
(`EventBus.java`, RuneLite 1.13.8). `com.firstperson` sorts before `net.runelite`, so ours was called first. The queue is emptied by a
different thread, which could run our change before the Camera plugin's listener had even been called. Theirs then won.

**Why it was dangerous.** The gap is tiny, so it would almost never show up in testing. When it did, looking up would stop working until
something else reset it, with no error.

**What to do.** To act after another plugin's listener, give yours a lower priority: `@Subscribe(priority = -1)`. The test
`cameraPluginCannotSwitchItOffEvenIfTheClientThreadIsQuick` empties the queue between the two listeners, and fails without the priority.

## Glossary

- **Injector:** the part of RuneLite (Google Guice) that builds objects and hands them to the classes that need them.
- **Pitch relaxer:** a RuneLite switch that lets the camera tilt further than the game normally allows. Eye view needs it to look up to level.
- **Singleton:** a class the injector builds once and shares. Anything else gets a new copy each time someone asks.
