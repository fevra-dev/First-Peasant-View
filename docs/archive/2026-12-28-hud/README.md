# Compass, vitals card and aim tile

Taken out of First Peasant View on 2026-12-28, at the operator's request. Nothing here is compiled. The last commit where it all works is `a668e53`.

| Part | Why it went | Files |
|---|---|---|
| Compass, and who is nearby on it | Published separately as the plugin **Wayfarer Compass** | `FirstPersonCompassOverlay.java`, `CompassMath.java` |
| Vitals card | The operator plays without it, and core plugins show the same | `FirstPersonVitalsOverlay.java` |
| Aim tile | The operator plays without it | `TileMath.java`, `aim-tile.java.txt` |

`settings.java.txt` holds their settings, `Palette.java` their colours, and `FirstPersonMathTest.java` their tests, in the full files of that day.

To bring one back: copy its files into the plugin, add its settings, inject the overlay in `FirstPersonPlugin`, and add and remove it in `startUp` and
`shutDown`. The vitals card also read `getLastOwnHitMs()`, which was the time of the last hit you took.
