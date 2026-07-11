# FPS Movement — RuneLite Plugin

WASD movement and mouselook for a first-person OSRS experience.

---

## Features

- **Ctrl+F** — Toggle first-person mode on/off
- **Tab** — Toggle mouse capture (mouselook)
- **W/A/S/D** — Walk forward/strafe-left/backward/strafe-right relative to the camera direction
- Diagonal movement: hold two keys (e.g. W+D) to move diagonally
- Configurable mouse sensitivity and inverted Y-axis
- White crosshair overlay (color configurable)
- Zoom locks to first-person distance; restores on exit

---

## Controls Summary

| Key | Action |
|-----|--------|
| Ctrl+F | Toggle FP mode |
| Tab | Capture / release cursor |
| W | Move forward |
| S | Move backward |
| A | Strafe left |
| D | Strafe right |
| W+D / W+A / etc. | Diagonal movement |

All keys are rebindable in the plugin's configuration panel.

---

## Comparison with the First Person plugin

| Feature | [First Person](https://runelite.net/plugin-hub/show/first-person) (Zoinkwiz) | FPS Movement (this plugin) |
|---------|------------------------|---------------------------|
| True first-person camera | ✅ (detached OR GPU) | ✅ (detached by default) |
| WASD movement | ❌ | ✅ |
| Mouselook (Tab) | ❌ (arrow keys / MMB) | ✅ |
| NPC/object interaction | ❌ (detached mode) | Limited (same as detached FP) |
| GPU rendering mode | Optional | Not yet (use Zoinkwiz for GPU path) |

**Do not run both plugins at once** — they fight over camera mode. FPS Movement embeds the same detached-camera technique as [Zoinkwiz/FirstPerson](https://github.com/Zoinkwiz/FirstPerson) and adds WASD + mouselook on top.

In plugin settings, **Camera View → Detached** (default) gives the real first-person look. **Tethered** is the old zoom-only mode (overhead camera + crosshair) if you need accurate clickboxes.

---

## Known Issues / Limitations

1. **Head-clipping**: At minimum zoom, the player's own head model occasionally
   clips into view. This is a game-engine limitation. The zoom value `ZOOM_FP = 128`
   was chosen to minimize this while keeping geometry visible.

2. **Clickboxes**: Clickboxes remain accurate (this is an advantage over GPU mode)
   but at extreme pitch angles some targets may be off-screen or awkward to click.
   Use Tab to release the cursor to click menus / inventory normally.

3. **Tile movement resolution**: Movement fires once per game tick (~600ms).
   The character will walk smoothly if run is enabled; in walk mode each tick
   is one tile which feels slower.

4. **Camera pitch limit**: Pitch is clamped to [150, 460] to prevent looking
   through the floor or straight up into the sky. Values outside this range
   produce visual artifacts in the game engine.

5. **Robot cursor warp on Linux (Wayland)**: `java.awt.Robot` may not function
   correctly on Wayland sessions. Use XWayland if mouselook doesn't capture.

---

## Building

```bash
./gradlew build
```

Requires Java 11 and IntelliJ IDEA Community (recommended).

To run locally inside RuneLite:
1. Clone this repo alongside your RuneLite source.
2. Open in IntelliJ, run the `Client` run configuration with this plugin on the classpath.
3. Or submit to the Plugin Hub by forking `runelite/plugin-hub` and adding this repo.

---

## Plugin Hub Submission Notes

This plugin complies with Jagex's third-party client rules:
- No automation of gameplay decisions
- No packet injection — only `invokeMenuAction` with `WALK` type
- No reading of game data beyond what the client already exposes
- Mouse capture is strictly opt-in (Tab toggle) and releases on focus loss

The WASD tile-walking is equivalent to clicking the ground, the same operation
any keyboard shortcut plugin performs.
