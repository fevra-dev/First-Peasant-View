# First Peasant View: settings

The plugin moves the camera and draws on the screen. It never moves you, clicks for you or sends anything to the game.

There are two cameras. In **eye view** you look through your character's eyes and can walk, but not click on anyone. The **normal view** is the game's
own camera, moved in close, and is the one you act with. The eye view key goes between them.

Settings apply at once, except those for the normal view: change them in eye view and they apply when you leave it.

## Keys

| Setting | What it does |
|---|---|
| **First person** | Turns first person on and off. Turning it off gives you back your own zoom. |
| **Eye view** | Hold it to lean out, click, and let go to return. Tap it to stay out. From the normal view, press it to go to your eyes. |
| **Look around** | Lets the cursor turn the camera, like a controller stick: the further from the middle, the faster. |
| **Hold or toggle** | *Hold*: you look around while the key is down. *Toggle*: press once to start and again to stop. |

**Choosing keys.** Letters and numbers also appear in the chat line. For *Eye view*, pick a key you never type, such as `` ` ``: it then works while you
talk to someone too. A number or space does not, because it answers the dialogue. In boxes you type in, and on the bank PIN pad, every key goes to
the game. Avoid Alt, which RuneLite uses to move overlays.

## Eye view

| Setting | What it does |
|---|---|
| **Zoom** | Higher is closer, lower shows more. Scrolling in eye view changes it too, and it is remembered. |
| **Glide between views** | The camera travels to your eyes in 0.65 s and back out in 0.4 s. Off: it jumps. Clicks on the scene wait until the camera is out, so off is the fastest way to attack. The inventory, prayers and other panels work the whole time. |
| **Close-up in dialogues** | In a dialogue with someone you clicked, the view turns to them and moves in on their head and shoulders, or on all of someone small. If they walk, it follows, up to 5 tiles. It goes back when the dialogue is over, still facing them. Looking around stops it from turning, and a hit ends the close-up. Lean out and come back while they are still talking, and it comes back too. |
| **Dialogue closeness** | 0 suits most people. Above 0 is closer, below is wider. Scrolling during a close-up sets it, and leaves *Zoom* alone. |
| **Leave on click** | Clicking the scene goes to the normal view. That click is used up, the next one acts. The inventory and other panels are not affected. |
| **Click to walk** | A click on the ground in eye view walks there. Nothing else in the scene can be clicked from your eyes. *Leave on click* goes first. |

You cannot enter eye view during a cutscene, only leave it. The minimap does not follow you in eye view: it stays where you entered.

## Looking around

| Setting | What it does |
|---|---|
| **Look speed** | How fast the look around key turns the camera. 3 is 54° a second, 10 is 180°. |
| **Lean-out speed** | The same, while you hold the eye view key. |
| **Invert up and down** | Moving the cursor up looks down. |
| **Arrow left looks left** | On: the arrow keys turn the way they point. Off: the other way round, as in the normal game. |
| **Show steering guide** | Two circles while you look around: the camera starts to turn at the inner one and is fastest at the outer one. |

**WASD:** use RuneLite's own **Key Remapping** plugin, which is off by default. It works together with the arrow key setting.

## Normal view

| Setting | What it does |
|---|---|
| **Lock zoom** | Keeps the zoom at *Locked zoom*. Off: you scroll as usual. |
| **Locked zoom** | Higher is closer. 512 is the normal game. |
| **Wider tilt range** | Lets you look further up and down than the game does. |
| **Look down indoors** | Raises the camera under a roof, so walls are not in the way. It lets go when you step outside or move the camera yourself. |

## Combat

| Setting | What it does |
|---|---|
| **In eye view** | What happens to eye view when a fight starts, whoever starts it. *Stay*: nothing. *Leave*: you go to the normal view. *Return*: the same, and you come back 3 seconds after the fight. |
| **Turn to opponent** | Turns the normal view to whoever you attack and keeps facing them, until you move the camera. |
| **Zoom** | The normal view eases to this zoom in a fight and back afterwards. 0 turns it off. |
| **Fit opponent in view** | Zooms out further for tall opponents. |

## On screen

| Setting | What it does |
|---|---|
| **Crosshair** | A dot in the middle, a ring in eye view. |
| **Action label** | Names what a click would do, next to the cursor. Core *Tooltips* does the same: use one of them. |
| **Damage taken** | How you see the hits you take, red for damage and blue for a block. The looks are below. |
| **Damage position** | *Center*: on the crosshair. *Below*: just under it. *Bottom*: at the bottom of the screen. |
| **Hide your character** | Only on your own screen. In eye view your character is always hidden. |

**The looks.** A big hit is one that takes half of your hitpoints or more: no look shows more than that.

| Look | What you see |
|---|---|
| **Enso** | A circle in one brush stroke, left open. A bigger hit is a heavier brush. |
| **Ripple** | Rings spreading as from a drop in water: one for a small hit, up to three for a big one. |
| **Seal** | A small red stamp with the number in it. A block is only its outline. |
| **Dot** | A round stamp with the number in it. A bigger hit is a bigger dot. |
| **Line** | A line that closes to its middle. A bigger hit is a longer line. |
| **Splat** | The game's own splat. |
| **Number** | Only the number. |

In the center, *Enso*, *Ripple* and *Line* go around the crosshair, and the others take its place for a second. *Splat* and *Number* show several hits at once,
the others only the latest.

## Advanced

| Setting | What it does |
|---|---|
| **Camera readout** | Measurements of the camera, for reporting a problem. |

## Good to know

- **Zoom is a lens.** It changes how much you see, and does not move the camera. Measured in eye view on 2026-12-28: at 235 and at 500 the camera stayed
  exactly as far from the eye.
- **After you leave eye view,** clicks on the scene are ignored for 0.4 s, while the view is still moving.
- **Do not run Zoinkwiz's "First Person" at the same time.** Both move the same camera. This plugin notices, and goes to the normal view.
- **The client log** has a line starting with `[FPV]` for each change of view and zoom.

## Renderer compatibility

- **CPU renderer**: fully supported.
- **Base GPU plugin**: supported, and **recommended**. Works on macOS
  (OpenGL 4.1). It has no field-of-view option; use the zoom
  settings above.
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

## Changed on 2026-12-28

37 settings became 26, the close-up in dialogues then added 2, and on 2026-12-29 one more was removed and *Damage position* and *Click to walk* added: 29 in all. Saved values carry over, except for the three marked *new*, which start at their default. The defaults are now the values the
operator plays with; a value you have already saved stays as it is.

| Was | Now |
|---|---|
| Toggle key, Eye view key, Hold to look, Look mode | *Keys*: First person, Eye view, Look around, Hold or toggle |
| Eye view closeness | *Eye view*: Zoom |
| Glide, Glide style | *Eye view*: Glide between views (*new*). The other speeds and styles: `docs/ideas/2026-12-28-glide-options.md` |
| Drop eye view on click | *Eye view*: Leave on click |
| Drop eye view on combat, Return to eye view after combat | *Combat*: In eye view (*new*) |
| Look sensitivity, Sensitivity while reaching | *Looking around*: Look speed, Lean-out speed |
| Lock zoom to closest, Closeness, Relax pitch limit, Indoor overhead view | *Normal view*: Lock zoom, Locked zoom, Wider tilt range, Look down indoors |
| Face opponent on attack, Combat closeness, Scale combat zoom by target size | *Combat*: Turn to opponent, Zoom, Fit opponent in view |
| Show own hitsplats | *On screen*: Damage taken (*new*) |
| Hide own model | *On screen*: Hide your character |
| Compass strip, Nearby on compass | Gone: use the **Wayfarer Compass** plugin. Code: `docs/archive/2026-12-28-hud` |
| Vitals card, Aim tile | Gone. Code: `docs/archive/2026-12-28-hud` |
| Show camera distance debug | *Advanced*: Camera readout |
| Orbit camera collision | Gone: trees and fences counted as walls, so the zoom kept moving |
| Look deadzone, Look radius | Fixed at 16 and 240 pixels (the second was 220) |
| Invert look yaw | Gone: always left for left |
| Guard clicks after view switch | Always on |
