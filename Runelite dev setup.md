Here's the standard local dev setup for RuneLite plugin testing:

## What You Need

- **IntelliJ IDEA Community Edition** (free)
- **Java 11** — Eclipse Temurin build: https://adoptium.net/temurin/releases/?version=11
- **Git**

---

## One-Time Setup

**1. Clone RuneLite itself**
```bash
git clone https://github.com/runelite/runelite.git
cd runelite
```

**2. Open in IntelliJ**
File → Open → select the `runelite` folder. Let Gradle sync finish (takes a few minutes first time).

**3. Put your plugin alongside it**
Your plugin needs to live as a sibling directory to the runelite repo:
```
/your-dev-folder/
  runelite/          ← the cloned client
  fps-movement/      ← your plugin (from the zip)
```

**4. Edit your `build.gradle` to point at the local client**
In `fps-movement/build.gradle`, the `runeliteVersion` dependency should match exactly what's in `runelite/runelite-client/build.gradle`. Then add this so Gradle finds it locally:

```groovy
repositories {
    mavenLocal()   // ← already there, this is what finds the local client
    maven { url = 'https://repo.runelite.net' }
    mavenCentral()
}
```

**5. Publish the RuneLite client to your local Maven**
```bash
cd runelite
./gradlew publishToMavenLocal
```
This makes the `net.runelite:client` dependency resolvable from your plugin.

---

## Running the Plugin

**Option A — Run config inside IntelliJ (easiest)**

1. Open your plugin project in IntelliJ (File → Open → `fps-movement`)
2. Edit `build.gradle` — add the RuneLite client as a `runtimeOnly` dep so it actually runs:
```groovy
dependencies {
    compileOnly group: 'net.runelite', name: 'client', version: runeliteVersion
    runtimeOnly  group: 'net.runelite', name: 'client', version: runeliteVersion  // add this
    // ... lombok etc
}
```

3. Create a Run Configuration:
   - Main class: `net.runelite.client.RuneLite`
   - VM options: `--add-opens=java.desktop/sun.awt=ALL-UNNAMED`
   - Working directory: the `fps-movement` project root
4. Hit Run — RuneLite launches with your plugin on the classpath and it shows up in the plugin list automatically.

**Option B — Use the example plugin template (cleaner)**

The official way is to clone the example plugin, replace its source with yours, and run it:
```bash
git clone https://github.com/runelite/example-plugin.git
# Copy your src/main/java/com/firstpersonmovement/* into it
# Replace runelite-plugin.properties
```
The example plugin repo already has the run config wired up correctly.

---

## Iterating

- Change code → RuneLite picks it up on next launch (no hot reload by default)
- For faster iteration, IntelliJ's **Build → Recompile** + relaunch is fast enough
- The plugin panel in RuneLite will show "FPS Movement" in the list — toggle it there

---

## One Gotcha

RuneLite uses **Guice** for dependency injection. If you add a new `@Inject` field and forget to register the class as a `@Singleton` or `@Provides`, you'll get a Guice binding error on startup. All five of your classes (`Plugin`, `Config`, two handlers, overlay) are auto-discovered because `Plugin` and `Overlay` are picked up by the framework — you don't need to wire them manually.

The error log in the IntelliJ console will tell you exactly which injection failed if something goes wrong.