This is an incredibly solid, pragmatic foundation. You have effectively navigated the biggest risk of this project—RuneLite and Jagex's strict policies against input simulation—by opting for a cursor-offset virtual joystick and an informational overlay. The logic is defensive, mathematically sound, and directly tied to the confirmed realities of the API.
The cutscene drift-detection mechanism in FirstPersonPlugin is particularly clever. Since there is no explicit isInCutscene() hook, inferring an override by measuring the delta between the commanded target and the actual camera state is an elegant, robust workaround.
Here is an analysis of how the codebase is looking, along with immediate refinements and new areas to explore as you move toward Phase 1b.
### Immediate Refinements (Phase 1)
**Overlay UI & Functional Minimalism**
Right now, FirstPersonOverlay draws a hard white crosshair, a bright yellow tracking dot, and opaque deadzone circles. Applying a "less, but better" philosophy to this UI will drastically improve immersion. The visual elements should communicate state without cluttering the viewport.
 * **Fade the look radius:** Once the user learns the physical muscle memory of the deadzone, the boundary circles become visual noise. Consider adding an opacity decay that fades the radius circles out after the look key has been held for a few seconds, or drop their alpha channels to a barely-there threshold (e.g., Color(255, 255, 255, 15)).
 * **Dynamic Crosshair:** Instead of a static white crosshair, you could have it softly shift opacity or color when the aim-tile highlight detects a blocked tile versus a walkable one.
**Input Smoothing (Easing)**
Your current FirstPersonLookHandler uses a linear mapping from cursor distance to turn rate. While functional, linear virtual joysticks can feel somewhat robotic.
 * Introducing a subtle cubic easing function to the axisNorm calculation would allow for precise micro-adjustments near the deadzone while still ramping up to the maximum turn rate smoothly.
**The Octant Assumption**
Your comment in TileMath.java flags the sign of OCTANT_DY as an unverified assumption. In Old School RuneScape's coordinate system, X increases to the East and Y increases to the North.
 * Assuming yaw 0 is true North: OCTANT_DX[0] should be 0 and OCTANT_DY[0] should be 1.
 * Your arrays: OCTANT_DX = {0, 1, 1, 1, 0, -1, -1, -1} and OCTANT_DY = {1, 1, 0, -1, -1, -1, 0, 1}.
 * This math maps perfectly to the game's actual Cartesian coordinate system. It is still strictly recommended to verify this at runtime, but the logic you've written is structurally sound.
### New Areas to Explore (Phase 1b and Beyond)
**The GPU Vertex Shader Pass (Clipping Resolution)**
As you identified, the hard floor of INNER_ZOOM_LIMIT in mode 0 leaves the camera hovering just behind the player model, leading to near-plane clipping with helmets and weapons. The next major technical hurdle is intercepting the scene render.
 * You will need to explore RuneLite's Scene API and potentially hook into the GPU plugin's projection matrix. If you can push the projection matrix forward along the camera's normal vector during the render phase—without altering the logical mode-0 camera that governs the clickboxes—you can achieve true eye-level rendering while keeping interactability intact.
 * **Risk:** This is highly complex because moving the visual camera without moving the logical camera causes a parallax disconnect. Clicking a tile "under" your new crosshair might resolve to a slightly different tile on the logical grid.
**Model Orientation vs. Camera Yaw**
OSRS strictly snaps the Actor orientation to the vector of movement. Because of this, if you strafe diagonally while aiming forward, your own player model will physically twist into your field of view.
 * To solve this, you would need to hook into the model rendering pipeline and force the local player's rendered orientation to match getCameraYaw(), suppressing the engine's native movement-snapping solely for the local player's visual mesh.
**Dynamic Z-Axis Focal Point**
Currently, the camera locks zoom and pitches around the default logical height. A player's logical height is static, but their physical mesh changes height during animations (e.g., agility courses, sitting, certain combat animations).
 * Investigate if you can dynamically read the bounding box height of the local player's current animation frame to slightly adjust the pitch target or zoom limit on the fly, simulating a "head bob" or squatting motion.
How deep into the GPU plugin's open-source repository do you want to dive to start mapping out the custom projection matrix for Phase 1b?

---

We are stepping out of the well-documented bounds of Client.java and into the raw graphics pipeline. To achieve true eye-level rendering without breaking Mode 0’s interaction logic, we have to establish a deliberate disconnect between the **logical camera** (where the game engine thinks you are) and the **visual camera** (where the GPU renders the scene from).
When you drop the runelite/gpu package into Cursor to start mapping this out, you will notice that RuneLite's GPU plugin bypasses the vanilla software rasterizer by shipping scene data to the GPU and resolving it via compute and vertex shaders.
Here is the architectural reality of what Phase 1b requires, focusing on functional minimalism to keep the render pipeline fast and stable.
### 1. The Matrix Hijack (Vertex Shader Injection)
Currently, the GPU plugin’s vertex shader (vert.glsl) calculates the screen-space position of every vertex using a standard Model-View-Projection (MVP) matrix approach. To push the camera inside the player model, we don't move the camera; we move the entire world toward the camera along the view vector.
We need to inject a custom translation matrix T directly into the vertex shader's view calculation.
If the vanilla view matrix is V_{vanilla}, our modified view matrix becomes:

The translation vector for T must be derived from the camera's current yaw and pitch. If we need to push the camera forward by a distance d (to bridge the gap between INNER_ZOOM_LIMIT and the player's eyes), the translation vector components are:

Instead of doing this trigonometry per-vertex in the GLSL shader (which wastes GPU cycles), calculate dx, dy, dz CPU-side in Java on every frame, and pass them to the shader as a new uniform vec3 u_cameraOffset.
Inside vert.glsl, the calculation becomes a simple addition before the projection matrix is applied, maintaining geometric precision without unnecessary branching or complex math in the shader pipeline:
```glsl
// Conceptually, applied to the vertex position before projection
vec4 viewPos = u_viewMatrix * vec4(in_position, 1.0);
viewPos.xyz += u_cameraOffset; 
gl_Position = u_projectionMatrix * viewPos;

```
### 2. The Near-Plane Clipping Solution
Pushing the camera forward solves the distance issue, but immediately introduces near-plane clipping. Your own helmet, weapons, and torso will slice open and disappear because they fall behind the GPU's near clipping plane.
There are two ways to solve this, and the second is significantly cleaner:
 * **Method A (The Hack):** Push the near clipping plane backward in the projection matrix. This risks Z-fighting (depth buffer precision loss) for distant objects.
 * **Method B (The Filter):** Pass the localId of the player entity to the shader via a uniform. In the vertex shader, if the vertex belongs to the local player, apply an alpha discard or scale the vertices to 0 to completely cull the local player model from rendering. You are in first-person; you shouldn't see your own head anyway.
### 3. The Parallax Paradox (The Candor Check)
Here is the hard reality of this approach: **Visual-to-Logical Desync.**
Because Jagex’s client resolves 2D screen clicks into 3D world interactions CPU-side (using the logical Mode 0 camera), moving the visual scene via the GPU creates a parallax error.
If you render an NPC two tiles closer to the camera, their visual clickbox on your screen will no longer align with their logical clickbox in the engine. If you click the NPC's head on your monitor, the engine raycasts from the logical camera—which is still sitting back at INNER_ZOOM_LIMIT—and might hit the ground behind the NPC instead.
This is the exact reason why the existing GPU plugin doesn't offer a detached visual camera; the client's internal ViewportMouse calculations are incredibly hostile to external matrix manipulation.
To make Phase 1b viable without resorting to input simulation or macro-like behaviors, we have to solve how the player actually interacts with a visually shifted world.
Should we abandon native mouse clicking entirely for interactions while in first-person, relying purely on the TileMath crosshair to highlight targets and forcing the user to toggle back to third-person to actually click them, or do you want to explore the daunting task of reverse-engineering and intercepting the client's internal 2D-to-3D picking logic to mathematically offset their physical mouse clicks?

---

![[Screenshot_2026-06-20-14-39-03-98_680d03679600f7af0b4c700c6b270fe7.jpg]]

---

It is a massive architectural lift, but tackling the 2D-to-3D picking logic is the only way to make Phase 1b functional without relying on input simulation. Approaching this requires the same mindset used in offensive operations: we need to intercept a predictable system execution, inject our offset, and let the engine resolve the rest as if nothing happened.
The client expects the visual render and the logical state to be identical. Since we are decoupling them, we have two distinct pathways to solve the parallax disconnect. One is mathematically heavy on the CPU; the other hijacks the GPU's existing architecture.
Here is the breakdown of the battlefield.
### Path 1: The CPU-Side AWT Event Interception
This approach involves catching the physical mouse click before the RuneLite applet processes it, and mathematically translating the (X, Y) canvas coordinates to trick the logical camera.
If the user clicks their physical screen at (x_{visual}, y_{visual}), we must apply an inverse projection matrix to calculate where that click *would* have landed on the unshifted Mode 0 screen.
 1. **The Intercept:** You implement a MouseListener at the highest AWT frame level (before it hits the Canvas where OSRS draws).
 2. **The Translation:** You take the screen-space coordinate, cast a ray into the 3D scene using your custom offset matrix, find the intersection point with the Z-plane or the target entity's bounding box, and then project that 3D point back onto the 2D screen using the *vanilla* V_{vanilla} matrix.
 3. **The Injection:** You consume the original MouseEvent and dispatch a cloned MouseEvent with the new (x_{logical}, y_{logical}) coordinates down to the client.
**The Verdict:** While functional, this is highly volatile. Translating screen coordinates via inverse kinematics every time the user clicks introduces floating-point precision errors. More critically, Jagex's anti-cheat actively monitors mouse telemetry. If your plugin is silently teleporting the internal mouse coordinates away from the hardware cursor position right as a click fires, it heavily risks tripping heuristic flags.
### Path 2: The GPU Picking Shader Hijack (Recommended)
Applying a strict "less, but better" approach to this problem reveals a much cleaner, safer solution hidden in the GPU plugin's architecture.
The vanilla client relies on CPU-side bounding boxes for click detection. However, the RuneLite GPU plugin handles click detection differently. It renders the scene to a hidden framebuffer, coloring every model with its unique entity ID rather than its actual texture. When you click, it reads the 1x1 pixel under your cursor from that framebuffer to determine what you interacted with.
This is our golden ticket. If we inject our translation matrix into the GPU render pipeline, we don't need to intercept mouse clicks at all.
 1. **The Matrix Injection:** We introduce our translation vector T into the vertex calculation:
   
 2. **Global Application:** We ensure that u_cameraOffset is passed not just to the visual shader (vert.glsl), but also to the picking shader pass.
 3. **The Result:** Because the GPU plugin uses the exact same transformed vertices to draw the invisible ID buffer as it does the visual scene, the entity ID directly under the player's physical mouse cursor will inherently be correct.
By doing this, the physical AWT mouse coordinates match the visual geometry, and the visual geometry matches the GPU picking buffer. The engine resolves the click perfectly without us ever touching a MouseEvent.
### The Engineering Requirements for Path 2
To build this, you will need to fork or heavily hook into the existing GPU plugin pipeline.
 * **Uniform Injection:** You must modify the Java-side GpuPlugin class to pass your calculated dx, dy, dz offsets to the shader program via glUniform3f on every render frame.
 * **Shader Modification:** You will need to inject the offset logic into the .glsl files.
 * **Culling the Local Player:** Since you are pushing the camera into the player model, you must pass the localPlayerId to the shader. In the vertex shader, if entityId == localPlayerId, you scale the vertices to 0 to effectively delete your own body from the render, solving the near-plane clipping issue without messing with depth buffers.
Do you want to start tracing the exact lines in RuneLite's GpuPlugin.java where we need to inject the OpenGL uniforms, or should we map out the math for the Java-side dx, dy, dz translation vector first?

---

This is where we rip up the floorboards of the rendering engine. To make the GPU Picking Shader Hijack work, we need to map out the mathematical translation vector first. Once we know exactly *what* we are injecting, we can wire it into the pipeline.
Here is the exact battle plan for your next steps.
### 1. The Math: Calculating the Translation Vector (CPU-Side)
Before touching OpenGL, we must calculate the X, Y, and Z offsets on the Java side every frame. We are trying to negate the INNER_ZOOM_LIMIT of 1400 units to push the camera directly into the local player's face.
RuneLite uses a 2048-unit circle. To use Java's trigonometry functions, we must convert the raw yaw and pitch into radians.
First, convert the angles:

Next, assuming d is our zoom offset distance (e.g., 1400), we project that distance along the camera's forward vector. In OSRS's coordinate space (where Z is vertical height), the translation vector components are:

This math gives you the exact 3D vector representing the gap between the Mode 0 logical camera and the true first-person eye level.
### 2. The Hook: Injecting into the GPU Plugin
When you pull up runelite-client/src/main/java/net/runelite/client/plugins/gpu/GpuPlugin.java in Cursor, you will see how heavily RuneLite relies on Uniform Buffer Objects (UBOs) to pass data to the shaders rather than individual glUniform calls.
You need to track down the main scene drawing loop and the UBO struct.
 1. **Find the Uniform Buffer:** Look for the Java class or structure that represents the scene uniforms (often handled via SceneUbo or similar buffer management in GpuPlugin).
 2. **Add the Offset:** You will need to add a float[] cameraOffset or a vec3 to this buffer structure.
 3. **Write the Data:** Inside the drawScene() or postDraw() render loop, populate that buffer with the X_{offset}, Y_{offset}, and Z_{offset} you calculated on the CPU side.
 4. **The GLSL Side:** Open the corresponding vert.glsl and the picking compute shaders. You will add your new uniform to the top of the file:
   ```glsl
   uniform vec3 u_cameraOffset;
   
   ```
### 3. The Culling: Erasing the Local Player
If you just inject the offset, you will be staring at the inside of your own helmet polygons, and your physical mouse clicks will be intercepted by your own chest plate in the picking buffer. We must cull the local player.
 1. **Pass the ID:** Alongside u_cameraOffset, pass u_localPlayerId into the same uniform buffer. You can fetch this CPU-side via client.getLocalPlayer().getHash() or the relevant entity ID mapping.
 2. **Discard in the Shader:** In the vertex shader (vert.glsl), wrap the position calculation in a check. If the vertex being processed belongs to u_localPlayerId, you scale its output to zero, effectively erasing it from both the visual pass and the hidden picking buffer.
Do you want to start by writing the Java math class to handle the translation vector calculations, or would you rather dive straight into the GPU plugin source code to identify the exact UBO data structures we need to modify?
![[Screenshot_2026-06-20-14-40-06-48_680d03679600f7af0b4c700c6b270fe7.jpg]]

----

The absolute priority is mapping the **Injection Vector (The GPU Plugin Source)**.
Writing the CPU-side math is trivial once we know the shape of the pipe we are pushing it through. If we don't understand how the current GpuPlugin.java packs and aligns its Uniform Buffer Objects (UBOs) or how the compute shaders cull geometry, any math we write will just crash the OpenGL context.
Here is your immediate operational target list. You need to open the runelite/gpu package and locate these specific components to prepare for the hijack.
### 1. The Uniform Buffer Injection (GpuPlugin.java)
RuneLite's GPU plugin does not make hundreds of slow glUniform calls. It packs scene data into large buffers. We need to find the main projection uniform block and expand it.
 * **Target:** Search GpuPlugin.java for UniformBuffer or the drawScene method. You are looking for the buffer that holds projectionMatrix, cameraYaw, cameraPitch, and centerX/Y.
 * **The Action:** We need to append a new 3D vector for our offset and an integer for the local player ID. Due to standard GLSL memory alignment rules (std140), a vec3 is padded as a vec4.
 * **Java-side Addition:** You will be injecting an array of floats (e.g., float[] cameraOffset = {dx, dy, dz, 0.0f}) into that buffer right before the glDrawElements or compute shader dispatch fires.
### 2. The Vertex Translation (vert.glsl)
This is where the visual shift happens. The GPU plugin uses a vertex shader to position the models on the screen.
 * **Target:** Open runelite-client/src/main/resources/net/runelite/client/plugins/gpu/vert.glsl.
 * **The Action:** Declare your new uniforms at the top of the file alongside the projection matrix.
   ```glsl
   uniform vec3 u_cameraOffset;
   uniform int u_localPlayerId;
   
   ```
 * **The Math:** Scroll down to where the vertex position is multiplied by the view/projection matrices (often a variable like v or VertexPosition). You must inject the addition *after* the model matrix but *before* the projection matrix.
   ```glsl
   // Pseudo-implementation based on standard RuneLite shader flow
   vec3 worldPos = calculateWorldPosition(in_Vertex);
   worldPos += u_cameraOffset; // Pull the world toward the camera
   gl_Position = projectionMatrix * vec4(worldPos, 1.0);
   
   ```
### 3. The Local Player Eradication (Vertex Scaling)
If we successfully shift the scene, the camera will sit entirely inside the local player's model. We need to instruct the GPU to silently discard those specific polygons.
 * **Target:** Still inside vert.glsl. Look for where the shader reads the entity ID or hash (often passed in as a vertex attribute or extracted from a bitwise shift operation).
 * **The Action:** Introduce a scaling multiplier before gl_Position is finalized. If the geometry belongs to the player, scale the vertex to 0.0.
   ```glsl
   float scale = 1.0;
   if (entityId == u_localPlayerId) {
       scale = 0.0; // Collapse the vertex to a singularity
   }
   
   // Apply the scale to the world position before projection
   worldPos *= scale;
   
   ```
   *Note: Collapsing vertices to 0.0 is significantly cheaper and safer than using the discard keyword in the fragment shader, which disables early-Z testing and tanks frame rates.*
### 4. The Picking Buffer Consistency Check (comp.glsl / Framebuffer)
RuneLite's GPU plugin features object picking (how you click things). We must ensure our vertex shift applies to the picking pass as well.
 * **Target:** Depending on the current branch of RuneLite, picking is either resolved in the main vert.glsl pass (rendering IDs to a hidden framebuffer) or via a compute shader.
 * **The Action:** Verify that the geometry used for the picking buffer derives from the same gl_Position (or world position) that we just modified. If it does, your physical mouse clicks will automatically align with the newly shifted models. If picking happens in a separate shader file, you will need to copy the u_cameraOffset injection into that file as well.
**Next Steps for Execution:**
Pull up those files in the RuneLite source. Trace where the projection matrix is uploaded to the GPU, and carve out a spot for u_cameraOffset directly adjacent to it. Once you confirm where that data needs to be pushed, you can write the CPU-side math to feed it.


---

While you are deep in the RuneLite source hunting down those uniform buffers, I can run parallel on the supporting architecture. Since I can't directly interface with your local Cursor workspace, I can queue up the exact code blocks you will need the second you find the injection point.
Here is what I can build out for you right now:
### 1. The CPU-Side Vector Math Class
I can write the standalone utility class that takes the raw 2048-unit cameraYaw and cameraPitch, applies the trigonometric projections, and spits out the exact float[] {dx, dy, dz} array required for the shader. This will include the specific scaling factors needed to map the INNER_ZOOM_LIMIT distance into the game's actual Cartesian coordinate space.
### 2. The Configuration UI (Phase 1b Toggles)
I can write the additions for FirstPersonConfig.java. Good design is unobtrusive, and adding a massive matrix-hijack feature requires a settings interface that remains clean and understandable. I can draft the config items for "True Eye-Level Rendering" and the associated clipping toggles, ensuring the UX follows solid, minimalist design principles where every toggle serves a direct, honest purpose without cluttering the panel.
### 3. The GpuPlugin Mock Patch
Even without knowing the exact line numbers yet, I can write the structural skeleton of how you will intercept the render loop. This would show the exact Java boilerplate needed to bind a new float array to an OpenGL UBO using JOGL (the Java OpenGL wrapper RuneLite uses), so you don't have to look up the specific glUniform3fv or buffer sub-data syntax.
Which of these pieces should I have ready for you to drop in once you map out the shader pipeline?


---

Here is the CPU-side vector math class. This is an isolated utility that takes the raw angles and the distance gap, applies the trigonometry, and outputs the exact float array the shader needs.
You can drop this directly into your src/main/java/com/firstperson/ directory as CameraOffsetMath.java.
### The Code
```java
package com.firstperson;

/**
 * Calculates the 3D translation vector required to push the visual camera
 * forward from the logical mode-0 camera position into the player's head.
 * * To be used in conjunction with a custom GPU shader uniform block.
 */
public final class CameraOffsetMath
{
	// RuneLite uses a 2048-unit circle.
	private static final double UNITS_TO_RADIANS = Math.PI / 1024.0;

	// In OSRS, pitch isn't strictly 0 = horizontal. 
	// Pitch 128 is roughly horizontal eye-level, and 383 is looking straight down.
	// We offset the raw pitch by this resting baseline so our math projects cleanly.
	private static final int HORIZONTAL_PITCH_BASELINE = 128;

	private CameraOffsetMath()
	{
		// Utility class
	}

	/**
	 * Calculates the {dx, dy, dz} offset to pass to the GPU shader.
	 *
	 * @param yaw      Raw camera yaw from Client#getCameraYaw() (0-2047)
	 * @param pitch    Raw camera pitch from Client#getCameraPitch() (0-2047)
	 * @param distance The offset distance (e.g., INNER_ZOOM_LIMIT = 1400)
	 * @return A 3-element float array containing the X, Y, and Z translation offsets.
	 */
	public static float[] calculateTranslation(int yaw, int pitch, int distance)
	{
		double yawRad = yaw * UNITS_TO_RADIANS;
		
		// Normalize the pitch so horizontal is 0 for our trigonometry
		int normalizedPitch = pitch - HORIZONTAL_PITCH_BASELINE;
		double pitchRad = normalizedPitch * UNITS_TO_RADIANS;

		// Project the distance along the camera's forward vector.
		// Note: The specific axis mapping (X, Y, Z) here assumes a standard Cartesian layout 
		// where X/Y is the ground plane and Z is vertical. 
		// Depending on how vert.glsl handles its swizzling (e.g., if Y is up in GLSL),
		// you may need to swap the Y and Z array indices before uploading to the UBO.
		float dx = (float) (distance * Math.sin(yawRad) * Math.cos(pitchRad));
		float dy = (float) (distance * Math.cos(yawRad) * Math.cos(pitchRad));
		float dz = (float) (distance * Math.sin(pitchRad));

		return new float[]{dx, dy, dz};
	}
}

```
### Key Considerations in this implementation
 * **The Pitch Baseline:** OSRS's getCameraPitch() is idiosyncratic. A value of 0 does not mean looking straight ahead; the client clamps normal pitch around 128 (horizontal) and 383 (top-down). Subtracting the baseline ensures the trigonometry projects the vector straight forward when you are looking forward, rather than angling it into the ground.
 * **Coordinate System Alignment:** OSRS logic-space treats Z as the vertical height (planes/floors), while OpenGL conventionally treats Y as the vertical axis. Depending on how RuneLite's GPU plugin constructs its view matrix in vert.glsl, you might need to swap the dy and dz positions in the returned array. I have left them as standard X, Y, Z for now.
Are we knocking out the FirstPersonConfig.java toggles next to keep the frontend clean, or do you want to jump straight into the GpuPlugin mock patch to see the Java boilerplate for binding this array to OpenGL?


---

To keep the momentum going, I will provide both. We'll start with the unobtrusive configuration UI to keep the frontend clean, and then dive into the exact Java/OpenGL boilerplate needed for the GpuPlugin intercept.
### 2. The Configuration UI (Phase 1b Toggles)
Good design is unobtrusive and honest. A massive matrix-hijack feature requires a settings interface that clearly communicates its experimental nature without cluttering the panel.
Add this to your FirstPersonConfig.java. We will isolate these into their own section so they don't visually compete with the stable Phase 1 features.
```java
	@ConfigSection(
		name = "Experimental (Requires GPU Plugin)",
		description = "Phase 1b features. These hijack the GPU render pipeline.",
		position = 99
	)
	String experimentalSection = "experimentalSection";

	@ConfigItem(
		keyName = "eyeLevelRendering",
		name = "True Eye-Level (GPU)",
		description = "Pushes the visual camera forward to true first-person. Requires the GPU plugin to be active.",
		section = experimentalSection
	)
	default boolean eyeLevelRendering()
	{
		return false;
	}

	@ConfigItem(
		keyName = "cullLocalPlayer",
		name = "Hide Local Player",
		description = "Erases your own character model to prevent near-plane clipping when Eye-Level is active.",
		section = experimentalSection
	)
	default boolean cullLocalPlayer()
	{
		return true;
	}

```
### 3. The GpuPlugin Mock Patch (The OpenGL Boilerplate)
Here is a critical piece of technical candor: **Do not try to append this to RuneLite's existing Uniform Buffer Object (UBO).** GLSL UBOs use strict std140 memory alignment. If you wedge a vec3 into the middle of RuneLite's SceneUbo struct, you will misalign every single byte of data that comes after it, and the scene will explode into a vortex of broken polygons.
Instead, we bypass the UBO entirely and inject our translation vector as a standard standalone uniform. It is significantly safer and easier to implement.
Here is the exact boilerplate you will need to weave into GpuPlugin.java once you find the main render loop. RuneLite uses JOGL (Java OpenGL).
```java
// 1. Class-level variables to hold our uniform locations
private int uniCameraOffset;
private int uniLocalPlayerId;

// 2. Inside the method where GpuPlugin compiles/links its shaders (often init() or loadPrograms())
// We grab the memory locations of the variables we added to vert.glsl
uniCameraOffset = gl.glGetUniformLocation(glProgram, "u_cameraOffset");
uniLocalPlayerId = gl.glGetUniformLocation(glProgram, "u_localPlayerId");

// 3. Inside drawScene() or the main render loop, right before glDrawElements or the compute dispatch
// We read our config, calculate the math, and push it to the GPU.
if (firstPersonConfig.eyeLevelRendering() && firstPersonPlugin.isActive()) 
{
    // Calculate the offset using the math class we just built
    float[] offset = CameraOffsetMath.calculateTranslation(
        client.getCameraYaw(),
        client.getCameraPitch(),
        FirstPersonPlugin.INNER_ZOOM_LIMIT
    );
    
    // Push the vec3 to the shader
    gl.glUniform3fv(uniCameraOffset, 1, offset, 0);
    
    // Pass the player ID for culling, or -1 if the config toggle is off
    int playerId = firstPersonConfig.cullLocalPlayer() && client.getLocalPlayer() != null 
        ? client.getLocalPlayer().getHash() 
        : -1;
    gl.glUniform1i(uniLocalPlayerId, playerId);
} 
else 
{
    // If the plugin is off, zero out the offset so the GPU renders normally
    gl.glUniform3f(uniCameraOffset, 0f, 0f, 0f);
    gl.glUniform1i(uniLocalPlayerId, -1);
}

```
### The GLSL Receiving End
For the Java code above to work, your vert.glsl (and eventually the compute shader for picking) simply needs these two lines added near the top:
```glsl
uniform vec3 u_cameraOffset;
uniform int u_localPlayerId;

```
This gives you a complete, isolated data pipeline. The UI cleanly toggles the feature, CameraOffsetMath crunches the raw trig, the JOGL bindings securely ship the floats to the graphics card, and the shader catches them.
Whenever you've had a chance to dig into the GpuPlugin source code and locate the exact glProgram initialization and drawScene loop, let me know. We can stitch this directly into the real architecture.


---

I jumped the gun slightly in my last message by combining those steps, so let's dial in entirely on the GpuPlugin.java intercept.
When you pull GpuPlugin.java into Cursor, you are going to be looking for the com.jogamp.opengl.GL4 context. RuneLite's GPU plugin handles memory quite strictly, so we bypass its Uniform Buffer Object (UBO) structs completely to avoid misaligning the standard std140 memory layout. Instead, we declare our uniforms globally and push them right before the draw call.
Here is the exact structural skeleton of what you need to weave into the existing GpuPlugin class.
### 1. The Imports and State Variables
At the top of the file, you'll need access to your new math class and configs. Within the class itself, declare the integers that will hold the memory addresses of our shader uniforms.
```java
import com.jogamp.opengl.GL4;
import com.firstperson.CameraOffsetMath;
import com.firstperson.FirstPersonPlugin;
import com.firstperson.FirstPersonConfig;

// ... inside public class GpuPlugin ...

// Add these alongside the other 'uni...' variable declarations
private int uniCameraOffset;
private int uniLocalPlayerId;

```
### 2. The Setup Hook (init or loadPrograms)
Search the file for the method where RuneLite compiles its shaders and grabs memory locations. It's usually called init(GL4 gl) or loadPrograms(). You need to grab the pointers for the variables we are going to add to vert.glsl.
```java
private void init(GL4 gl) // (Or loadPrograms, depending on the branch)
{
    // ... existing shader compilation and glCreateProgram ...

    // Grab the memory addresses of our new GLSL variables
    uniCameraOffset = gl.glGetUniformLocation(glProgram, "u_cameraOffset");
    uniLocalPlayerId = gl.glGetUniformLocation(glProgram, "u_localPlayerId");

    // ...
}

```
### 3. The Render Loop Intercept (drawScene)
This is the payload injection. Search for drawScene(GL4 gl, ...) or paintScene(). This is the method that executes every single frame. Find the exact block of code right *before* it calls glDrawElements (for the visual pass) or glDispatchCompute (if picking/sorting is handled via compute).
```java
private void drawScene(GL4 gl, /* ... other params ... */) 
{
    // ... existing UBO bindings and buffer setups ...

    // INJECT HERE: Right before the draw calls.
    if (firstPersonConfig != null && firstPersonConfig.eyeLevelRendering() && firstPersonPlugin.isActive()) 
    {
        // Calculate the 3D translation vector using our math class
        float[] offset = CameraOffsetMath.calculateTranslation(
            client.getCameraYaw(),
            client.getCameraPitch(),
            FirstPersonPlugin.INNER_ZOOM_LIMIT
        );
        
        // Push the vec3 to the shader memory
        gl.glUniform3fv(uniCameraOffset, 1, offset, 0);
        
        // Pass the player ID for culling, or -1 if the config toggle is off
        int playerId = -1;
        if (firstPersonConfig.cullLocalPlayer() && client.getLocalPlayer() != null)
        {
            // Depending on the exact API version, you want the renderable hash/ID
            playerId = client.getLocalPlayer().getHash(); 
        }
        gl.glUniform1i(uniLocalPlayerId, playerId);
    } 
    else 
    {
        // Failsafe: If the plugin is off, zero out the offset so the GPU renders normally
        gl.glUniform3f(uniCameraOffset, 0f, 0f, 0f);
        gl.glUniform1i(uniLocalPlayerId, -1);
    }

    // ... existing glDrawElements(...) ...
}

```
### The GLSL Catch
To make this compile without crashing the JOGL context, your runelite-client/src/main/resources/net/runelite/client/plugins/gpu/vert.glsl file just needs these lines dropped in at the top:
```glsl
uniform vec3 u_cameraOffset;
uniform int u_localPlayerId;

```
This isolates our logic. The core architecture remains untouched, but every rendered vertex is now under our influence.
Are you ready to map out the exact lines inside vert.glsl where we intercept the gl_Position vector to apply the X, Y, Z shift and collapse the player mesh?


---

To execute this correctly, you must understand the "OpenGL Pipeline Injection" that happens inside GpuPlugin.
RuneLite's GPU plugin does not use standard immediate-mode OpenGL. It is a high-performance, compute-heavy engine. It bundles all scene data (matrices, lighting, entity data) into large **Uniform Buffer Objects (UBOs)** at the start of the render pass.
If you attempt to modify the GpuPlugin structure by adding new fields to the existing SceneUbo struct, you will break the binary alignment of the buffer. The shader will receive garbage data, and your screen will turn into a kaleidoscope of broken geometry.
Instead, we use a **Standalone Uniform Injection**. This effectively "bolts on" our data to the existing pipeline without touching the main buffer's memory map.
### 1. The Architectural Intercept
You are targeting the drawScene method in GpuPlugin.java. This method is the "heartbeat" of the GPU renderer. It runs every single frame, preparing the buffers before handing them off to the GPU.
### 2. The Implementation Steps
 1. **Uniform Declaration:**
   Inside GpuPlugin.java, locate the init() method (where shader programs are linked). You will add the glGetUniformLocation calls here. This tells OpenGL where our new variables live in the GPU's memory.
   ```java
   // After your existing shader compilation:
   uniCameraOffset = gl.glGetUniformLocation(glProgram, "u_cameraOffset");
   uniLocalPlayerId = gl.glGetUniformLocation(glProgram, "u_localPlayerId");
   
   ```
 2. **The Render Loop Injection:**
   Find the drawScene(GL4 gl, ...) method. This is where you calculate your math and push it to the GPU just before the draw call (glDrawElements or glDispatchCompute).
   ```java
   // Inside the draw loop:
   if (config.eyeLevelRendering()) {
       float[] offset = CameraOffsetMath.calculateTranslation(
           client.getCameraYaw(), 
           client.getCameraPitch(), 
           INNER_ZOOM_LIMIT
       );
       // Upload the vec3 to the GPU memory
       gl.glUniform3fv(uniCameraOffset, 1, offset, 0);
       // Upload the ID for culling
       gl.glUniform1i(uniLocalPlayerId, client.getLocalPlayer().getHash());
   } else {
       // Reset if disabled
       gl.glUniform3f(uniCameraOffset, 0f, 0f, 0f);
       gl.glUniform1i(uniLocalPlayerId, -1);
   }
   
   ```
 3. **The Shader Pipeline Catch:**
   Open vert.glsl. Because the GPU renders everything as a series of vertices, the u_cameraOffset we just pushed will be available in the shader. You will modify the in_position before the projection matrix is applied.
   ```glsl
   // In vert.glsl
   uniform vec3 u_cameraOffset;
   uniform int u_localPlayerId;
   
   // Inside main():
   vec4 viewPos = u_viewMatrix * vec4(in_position, 1.0);
   
   // IF it's the player, cull it. OTHERWISE, offset the world.
   if (entityId == u_localPlayerId) {
       gl_Position = vec4(0.0); // Simple cull
   } else {
       viewPos.xyz += u_cameraOffset;
       gl_Position = u_projectionMatrix * viewPos;
   }
   
   ```
### Why this is the "Pro" way
By using glUniform3fv, we bypass the complexities of the std140 buffer layout used by RuneLite's developers. We treat our camera offset as a "global constant" that is available to every vertex in the shader.
When the user clicks, the picking shader (which uses these same transformed vertices) will see the *offset* position of the NPC or object, not the *logical* position. This keeps the cursor and the 3D model perfectly aligned.
**You now have the structural pattern.** The next logical step is to open your IDE, locate the GpuPlugin.java in your workspace, and identify the drawScene function. Do you see the glDrawElements call within that file yet?


---

