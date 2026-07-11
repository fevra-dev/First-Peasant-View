# FPS Movement RuneLite Plugin
## Design Document — Superpowers Methodology

---

## PHASE 1: BRAINSTORM

### Problem Statement
The existing FirstPerson plugin (Zoinkwiz) achieves camera lockdown but has two broken modes:
- **Detached camera (Oculus Orb):** Zero NPC/object interaction possible.
- **GPU rendering mode:** Overlays misalign, clickboxes stay at original camera position.

Neither mode provides usable WASD movement — you're still clicking to walk in a first-person view, which feels wrong and breaks immersion entirely.

### What We're Building
A new plugin called **FPS Movement** that:
1. Keeps the camera *tethered* to the player (no Oculus Orb) — preserving clickboxes and overlays.
2. Locks zoom to minimum so the viewport approximates first-person.
3. Adds **mouselook** — capturing the cursor and mapping mouse delta to camera yaw/pitch.
4. Adds **WASD tile movement** — keys invoke walk actions relative to camera facing direction.
5. Adds a **crosshair overlay** and basic HUD.

### Design Decisions (Brainstorm Outcomes)

**Camera approach — tethered vs detached?**
Decision: Tethered. Set zoom to ~128 (minimum visible without clipping through geometry) and control yaw/pitch via `setCameraYawTarget` / `setCameraPitchTarget`. This preserves all game interaction. Cost: slight model clipping on the player's head occasionally.

**WASD — 4 directions or 8?**
Decision: 8. Diagonal movement (NW, NE, SE, SW) is supported by OSRS. W+A = forward-left tile. Better feel.

**Mouse capture — full lock or toggle?**
Decision: Toggle. Press a key (default: Tab) to enter/exit "look mode" where cursor is captured. This lets players still access menus, inventory, etc. Cursor becomes invisible in look mode and is robotically warped to canvas center on every frame.

**Tick rate for movement?**
Decision: Every game tick (~600ms) is too slow for feel. We'll fire movement on `GAME_TICK` but also allow a "queued" walk so the character starts moving immediately on keypress without waiting for the next tick boundary.

**What about run energy?**
Decision: Plug into the game's native run toggle. If the player has run energy and run is on, they run. No separate mechanic needed.

**Head bob?**
Decision: v1 skip. Add as optional setting in v2. Creates camera pitch oscillation tied to movement ticks.

**Hub-safe?**
Yes — we are remapping keys to tile walks (same as keyboard shortcut plugins) and reading/writing camera target angles (same as how RuneLite's built-in camera plugin works). No automation of gameplay decisions, no packet injection.

---

## PHASE 2: SPEC

### Plugin Identity
- **Plugin class:** `FirstPersonMovementPlugin`
- **Config group:** `firstpersonmovement`
- **Display name:** FPS Movement
- **Description:** WASD movement and mouselook for a first-person RuneScape experience.

### Systems

#### 2.1 Camera System
- On FP mode enable: lock zoom to `ZOOM_FP` (128), save previous zoom.
- On FP mode disable: restore previous zoom, release mouse capture.
- Each game thread tick: if zoom has drifted (player scrolled), reset to `ZOOM_FP`.
- Pitch clamped: `MIN_PITCH = 150`, `MAX_PITCH = 460`. Prevents looking straight up/down past geometry.

#### 2.2 Mouselook System
- `MouseLookHandler` implements `MouseMotionListener`, `MouseListener`.
- When capture active:
  - Calculate `dx = mouse.x - canvasCenter.x`, `dy = mouse.y - canvasCenter.y`.
  - Apply sensitivity scalar (config, 1–20 range, mapped to 0.3–3.0 multiplier).
  - `newYaw = (currentYaw + dx * sensitivity) mod 2048`
  - `newPitch = clamp(currentPitch + dy * sensitivity * invertSign, MIN_PITCH, MAX_PITCH)`
  - Call `setCameraYawTarget(newYaw)` and `setCameraPitchTarget(newPitch)` on client thread.
  - Warp cursor to canvas center via `java.awt.Robot`.
- Cursor visibility: `canvas.setCursor(Cursor.getPredefinedCursor(Cursor.INVISIBLE_CURSOR))` when captured.

#### 2.3 WASD Movement System
- `WasdMovementHandler` implements `KeyListener`.
- Tracks held state for: W, A, S, D (configurable keybinds).
- On `GAME_TICK` event: compute combined direction vector from held keys + camera yaw, invoke walk.
- Direction math:
  - Camera yaw → 8-direction index: `dir = round(yaw / 256.0) mod 8`
  - Forward direction (W) maps to `DIRECTIONS[dir]`.
  - Right direction (D) maps to `DIRECTIONS[(dir + 2) mod 8]`.
  - W+A → forward + left = `DIRECTIONS[(dir + 7) mod 8]`  (diagonal, NW when facing N)
  - W+D → forward + right = `DIRECTIONS[(dir + 1) mod 8]`
  - S → `DIRECTIONS[(dir + 4) mod 8]` (opposite)
  - S+A, S+D → equivalent back-diagonals
- Walk invocation: `client.invokeMenuAction(0, 0, MenuAction.WALK.getId(), 0, sceneX, sceneY)`
- Do NOT walk if `dx == 0 && dy == 0` (no keys held).

#### 2.4 Crosshair Overlay
- `CrosshairOverlay extends Overlay`
- Renders at `OverlayPosition.DYNAMIC`, `OverlayLayer.ABOVE_SCENE`.
- Draws a small `+` (configurable color) at canvas center.
- Size: 10px arms, 1px gap (clean dot-crosshair style).
- Only visible when FP mode is active.

#### 2.5 Config
| Key | Type | Default | Description |
|-----|------|---------|-------------|
| `toggleKey` | Keybind | Ctrl+F | Toggle FP mode on/off |
| `mouseLookKey` | Keybind | Tab | Toggle mouse capture |
| `mouseSensitivity` | int (1–20) | 8 | Mouse look speed |
| `invertY` | boolean | false | Invert vertical look |
| `showCrosshair` | boolean | true | Show crosshair |
| `crosshairColor` | Color | WHITE | Crosshair color |
| `forwardKey` | Keybind | W | Move forward |
| `backKey` | Keybind | S | Move backward |
| `leftKey` | Keybind | A | Strafe left |
| `rightKey` | Keybind | D | Strafe right |

---

## PHASE 3: IMPLEMENTATION PLAN

Tasks are sized to ~5–15 minutes each. Each has a clear definition of done.

### Task 1 — Project scaffold
- Fork `runelite/example-plugin` structure.
- Create `build.gradle`, `settings.gradle`, `runelite-plugin.properties`.
- Create empty plugin class, config interface.
- **Done when:** `./gradlew build` passes with no errors.

### Task 2 — Config interface
- Implement all config keys from spec §2.5.
- **Done when:** Plugin panel shows all settings with correct defaults.

### Task 3 — FP mode toggle + zoom lock
- Implement `toggleFpMode()` in plugin.
- Save/restore zoom on toggle.
- Register toggle keybind via `KeyManager`.
- On `GAME_TICK`: if FP mode active and zoom != `ZOOM_FP`, reset zoom.
- **Done when:** Pressing Ctrl+F zooms in to FP distance and stays locked; pressing again restores.

### Task 4 — Crosshair overlay
- Implement `CrosshairOverlay`.
- Register/deregister with `OverlayManager` on FP mode toggle.
- **Done when:** White `+` appears centered on screen in FP mode, disappears when toggled off.

### Task 5 — Mouse look handler
- Implement `MouseLookHandler` with `Robot` cursor warp.
- Wire Tab toggle for capture on/off.
- Apply yaw/pitch deltas with sensitivity and clamp.
- **Done when:** Mouse movement rotates camera smoothly; cursor is invisible and locked while captured.

### Task 6 — WASD movement handler
- Implement `WasdMovementHandler` key tracking.
- Implement direction vector math from spec §2.3.
- Wire `onGameTick` to invoke walk actions.
- **Done when:** Holding W walks forward (relative to camera), releasing stops. All 8 combinations work.

### Task 7 — Integration + edge cases
- Handle plugin stop (restore zoom, release mouse, clear key state).
- Handle world/login/logout events (reset state cleanly).
- Handle client losing focus (release mouse capture automatically).
- **Done when:** No stuck keys, no orphaned cursor capture after logout or alt-tab.

### Task 8 — Polish
- Confirm existing FirstPerson plugin can run simultaneously (they target different systems).
- Test with 117HD active (GPU rendering path).
- Add `README.md`.
- **Done when:** No conflicts observed; README explains the two plugins' relationship.

---

## PHASE 4: EXECUTE
*See source files.*
