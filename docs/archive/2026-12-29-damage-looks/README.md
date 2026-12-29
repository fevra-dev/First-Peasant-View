# Damage looks: Ring, Dial and Edges

Taken out of First Peasant View on 2026-12-29: the operator tried all ten looks and kept seven. Nothing here is compiled. The last commit where these work is `8cdd012`.

| Look | What it was | Code |
|---|---|---|
| Ring | A circle that closed in around the crosshair, with the number below | `drawRing` in `HitAroundCrosshair.java` |
| Dial | A scale around the crosshair that lit up to the size of the hit | `drawDial` in `HitAroundCrosshair.java` |
| Edges | The sides of the screen turned red, more for a bigger hit | `drawEdges` and `paintEdges` in `DamageTaken.java` |

`DamageTakenTest.java` holds their tests. The files are complete, as they were that day.

To bring Ring or Dial back: add its name to `DamageLook`, and its method and `case` to `HitMark.java`. Edges has no position, so it needs its own branch in `DamageTaken.draw`.
