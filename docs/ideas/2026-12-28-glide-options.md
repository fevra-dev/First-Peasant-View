# Archived: other ways for the camera to glide

Tried in the client on 2026-12-28 and set aside. The operator picked one speed and one movement, *Slower* and *Smooth*. They are now simply how the
glide works. The rest is kept here in case it returns as a setting.

**To bring it back:** the complete code, settings and tests are in commit `3af1581`: `GlideSpeed.java`, `GlideStyle.java`, and `glideSpeed` and
`glideStyle` in `FirstPersonConfig.java`.

## Speeds

| Name | To your eyes | Out | Notes |
|---|---|---|---|
| Quick | 150 ms | 90 ms | |
| Normal | 250 ms | 150 ms | the first default |
| Slow | 400 ms | 240 ms | |
| **Slower** | **650 ms** | **400 ms** | **picked: "feels best"** |
| Slowest | 1000 ms | 600 ms | clicks wait a whole game tick on the way out |

A tap lasts up to 300 ms. When the way out is shorter than that, a slow tap arrives before it is known to be a tap, and needs a second movement to
the player's own camera. That code (`beginEase`) went with these speeds. Anything under 300 ms out needs it back.

## Movements

`t` is the share of the time that has passed, 0 to 1.

| Name | Share of the way | Feels like |
|---|---|---|
| **Smooth** | `t² (3 − 2t)` | **picked** |
| Gentle | `t³ (6t² − 15t + 10)` | softer at both ends, faster in the middle |
| Soft landing | `1 − (1 − t)³` | leaves at once, slows into place |
| Rush | as Smooth, with the target's size on screen reduced halfway by `0.3 · 4p(1 − p)` on a logarithmic scale, `p` being the share of the way | the view widens on the way, so the world rushes past |

- Soft landing is not symmetrical, so turning round halfway has to solve for the time (`GlideStyle.timeToTravel`).
- Rush can ask for a view wider than the engine allows, so it needs a lower limit on the zoom.
- The three were hard to judge: at the time, a tap still made two movements. They have not been compared since that was fixed.
