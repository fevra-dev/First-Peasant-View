package com.firstperson;

import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.ScriptID;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.gameval.VarClientID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;

/**
 * Phase 1 scope, deliberately:
 * - stays in camera mode 0 (normal) so interaction keeps working. Mode 1
 *   (free camera) is the Oculus/cutscene mode, true eye placement, but it
 *   drops click handling entirely, which is the exact limitation the
 *   existing Zoinkwiz/FirstPerson plugin already documents.
 * - does not remap any mouse button for camera drag. The official Camera
 *   plugin already owns that (setCameraMouseButtonMask), no reason to
 *   duplicate it. Run this alongside Camera, not instead of it.
 * - never calls Client#menuAction and never listens for WASD as a
 *   movement input. See README: RuneLite's own
 *   Rejected-or-Rolled-Back-Features wiki treats keyboard-driven
 *   simulation of mouse actions (Mouse Keys, controller/touchscreen
 *   input) as macro-detection territory. The aim-tile highlight below
 *   is informational only, same category as the existing Tile
 *   Indicators plugin. You still click to walk.
 * - look (FirstPersonLookHandler) is hold-to-activate cursor-offset
 *   steering, not relative mouse deltas. Java has no way to read raw
 *   mouse motion past the screen edge without java.awt.Robot
 *   recentering the cursor every frame, and Robot exists specifically
 *   to synthesize native input events, the same primitive bot
 *   detection watches for. Deliberately out of scope. Cursor-offset
 *   steering only ever reads Client#getMouseCanvasPosition(), the same
 *   passive read every other camera plugin already does, and is a
 *   true no-op when the look key isn't held.
 * - cutscenes and other forced-camera sequences override the actual
 *   camera regardless of what we set. Straight from Client#getCameraYaw's
 *   javadoc: "what the camera is actually using, which can be
 *   overridden by eg. cutscenes." There's no exposed isInCutscene()
 *   flag and no confirmed varbit for it (checked, didn't find one
 *   worth trusting), so this plugin detects the override indirectly:
 *   if actual yaw/pitch stays meaningfully diverged from the current
 *   target for several consecutive frames, something other than normal
 *   target-smoothing is driving the camera. While that holds: the
 *   aim-tile overlay stops updating (no point highlighting tiles based
 *   on a camera you don't control), and hold-to-look stops writing new
 *   targets (so nothing's queued up to make the camera snap somewhere
 *   odd the moment the cutscene ends and control comes back).
 *   CONFIRMED RISK, not just theoretical: the official Camera plugin's
 *   real source (CameraPlugin.java) never calls setCameraYawTarget()
 *   itself, only client.setCameraSpeed(config.cameraSpeed()), a
 *   user-adjustable multiplier (default 1.0, no visible upper bound in
 *   its own ConfigItem) applied to whatever native, closed-source
 *   convergence process the client already runs for ordinary manual
 *   camera dragging. That means normal fast manual dragging, not just
 *   cutscenes, can legitimately push actual away from target for a
 *   stretch, especially for anyone who's turned their own Camera-plugin
 *   speed up. No way to derive the native convergence rate from open
 *   source to set a mathematically safe threshold, that number lives in
 *   Jagex's closed client. Biased the thresholds and confirm-frame count
 *   toward false negatives instead: an occasional missed cutscene means
 *   the aim-tile briefly tracks a stale direction for a moment, low
 *   cost. A false positive means hold-to-look silently stops responding
 *   mid-session for someone just turning fast, high cost. Whoever tunes
 *   this in-client should explicitly test "drag the camera hard with
 *   Camera-plugin speed cranked up" as its own case, not just "does it
 *   catch agility."
 * - own-model hiding (FirstPersonRenderCallback, off by default) uses
 *   RenderCallbackManager#register(RenderCallback), the current,
 *   non-deprecated version of the same mechanism RuneLite's own built-in
 *   Entity Hider plugin uses for its real, shipped "hide local player"
 *   option. Not exclusive like Client#setDrawCallbacks() (the slot the
 *   base GPU plugin and 117HD each occupy to replace the whole rendering
 *   pipeline), this is a pre-filter every renderer consults, so it works
 *   unmodified under CPU rendering, base GPU, or 117HD, and composes
 *   safely whether or not Entity Hider is also active. See that class's
 *   own doc comment for the full mechanism and what it does and doesn't
 *   solve.
 */
@Slf4j
@PluginDescriptor(
	name = "First Peasant View",
	description = "First-person camera for OSRS: compass strip, vitals card, hold-to-look. Never moves you, never clicks for you",
	tags = {"camera", "first person", "peasant", "immersive"}
)
public class FirstPersonPlugin extends Plugin
{
	// Mirrors net.runelite.client.plugins.camera.CameraConfig#INNER_ZOOM_LIMIT
	// rather than depending on that plugin's internal (non-API) class.
	static final int INNER_ZOOM_LIMIT = 1400;

	// 117HD's HdPlugin.java line 186: `public static final float NEAR_PLANE = 50;`.
	// Confirmed used by both its renderer paths (LegacyRenderer and the
	// default-active ZoneRenderer import the same constant, not separate
	// values). Local-coordinate units, same space as Perspective.LOCAL_TILE_SIZE.
	// No public formula converts the native zoom VarClientID scalar into this
	// same unit space, that conversion happens in Jagex's closed engine
	// scripts, not in any open RuneLite source. FirstPersonOverlay's distance
	// debug readout sidesteps that black box by measuring real camera-to-eye
	// distance directly instead.
	static final float GPU_NEAR_PLANE = 50;

	// Override detection. FIXED: previously assumed getCameraYaw()/
	// getCameraPitch() returned values in the same 2048-unit space as
	// Perspective.SINE/COSINE (model/entity orientation), and divided
	// getCameraYawTarget()/getCameraPitchTarget() by 8 to "match" that
	// space. Wrong on both counts. Client.java's own javadoc on
	// getCameraYaw()/getCameraPitch() states directly: "measured in
	// JAU14, or Jagex Angle Unit (14 bit)... 2^14 = 16384 units per
	// circle." getCameraYawTarget()/getCameraPitchTarget() are in that
	// SAME JAU14 space, not a different, finer one, confirmed via
	// Zoinkwiz/FirstPerson's PreCalculatedTransformations.MAX_PITCH
	// (512*8=4096 JAU14 units = exactly 90 degrees, only a clean number
	// if PITCH_SCALE=8 there is an input-sensitivity multiplier applied
	// on the way to a shared JAU14 target space, not a unit conversion
	// between two different actual-vs-target spaces). Net effect of the
	// old code: target got shrunk to roughly 1/8th scale while actual
	// stayed full-range, so the two would appear to diverge almost
	// permanently once actual yaw exceeded ~2048, meaning the override
	// detector would have falsely triggered during completely ordinary
	// camera use across most of the yaw range. Comparing directly now,
	// no scaling, both operands already share the same unit space.
	//
	// Thresholds converted from the old (wrong-space) values to preserve
	// the same real-world angle: 100 -> 800 (still ~17.6 degrees, now
	// correctly expressed in JAU14: 800/16384*360 deg), 50 -> 400. Still
	// unmeasured against a real cutscene, same caveat as before, but now
	// at least dimensionally correct going in. OVERRIDE_CONFIRM_FRAMES
	// bumped 5 -> 8, a deliberate bias toward false negatives given the
	// confirmed manual-camera-drag false-positive risk documented above.
	private static final int JAU14_FULL_CIRCLE = 16384;
	private static final int YAW_OVERRIDE_THRESHOLD_RAW = 800; // ~17.6 degrees, JAU14
	private static final int OVERRIDE_CONFIRM_FRAMES = 8;

	// Frames after activation during which the override detector stays
	// disarmed. Two reasons, both found in the first in-client session:
	// (1) until the player has moved the camera at least once, the target
	// vars can sit at stale values arbitrarily far from actual, which
	// otherwise latches "override" permanently the moment the plugin
	// activates — the single root cause behind hide-own-model, the aim
	// tile, and hold-to-look all silently doing nothing; activation now
	// also syncs targets to actual (below) to fix the state itself, and
	// (2) activation deliberately writes a far-away pitch target (the
	// enter-first-person flatten), and the engine's native smoothing
	// takes an unknown number of frames to converge — the detector must
	// not read that legitimate chase as a cutscene.
	private static final int OVERRIDE_GRACE_FRAMES = 120;

	// Written once as the pitch target on activation so entering
	// first-person visibly levels the view toward the horizon; never
	// fought over afterwards, the player keeps full pitch control.
	//
	// CORRECTED by live measurement (fourth session): this was 1024 on
	// the belief that the engine floors pitch at 128 in the 2048-space.
	// Wrong — the debug readout showed actual pitch reaching ~115 JAU14
	// and the engine itself pinning pitch targets at 1 when the player
	// holds arrow-down. The value below sits in the middle of the pitch
	// band the operator's favorite screenshots actually used (115-623),
	// biased flat: a near-horizon "looking forward" entry.
	private static final int FIRST_PERSON_PITCH_TARGET = 300;

	// Face-opponent turn rate and done-threshold. The first version wrote
	// the goal yaw once and let native smoothing jump there — abrupt on
	// engage, and worse, the engine could later reset the far-away target
	// and snap the view back after the kill (fifth session feedback).
	// Now the turn is driven here: small per-frame target steps at a
	// fixed angular rate, tracking the opponent's live position, until
	// aligned once — then hands off completely. Because each write stays
	// adjacent to the actual camera, there is never a distant stale
	// target for anything to snap back to, and any manual camera input
	// (which moves the target out from under our last write) cancels the
	// turn instantly.
	private static final double FACE_TURN_JAU14_PER_SECOND = 160.0 / 360.0 * JAU14_FULL_CIRCLE; // 160 deg/sec
	private static final int FACE_TURN_DONE_JAU14 = 100; // ~2.2 degrees
	private static final int FACE_TURN_HIJACK_JAU14 = 60; // target moved without us -> user input

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private FirstPersonConfig config;

	@Inject
	private KeyManager keyManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private FirstPersonOverlay overlay;

	@Inject
	private FirstPersonCompassOverlay compassOverlay;

	@Inject
	private FirstPersonVitalsOverlay vitalsOverlay;

	@Inject
	private FirstPersonDebugOverlay debugOverlay;

	@Inject
	private DrawManager drawManager;

	@Inject
	private FirstPersonLookHandler lookHandler;

	@Inject
	private RenderCallbackManager renderCallbackManager;

	@Inject
	private FirstPersonRenderCallback renderCallback;

	private boolean active;

	private int defaultZoomSmallMin;
	private int defaultZoomSmallMax;
	private int defaultZoomBigMin;
	private int defaultZoomBigMax;
	private int defaultZoomSmall;
	private int defaultZoomBig;

	private WorldPoint aimTile;

	private int overrideStreak;
	private boolean cameraOverridden;
	private int overrideGraceFrames;

	// Countdown to a one-shot cam-to-eye log after a Closeness change,
	// giving the engine time to settle at the new zoom first. Lets the
	// closeness -> distance curve (and the engine's plateau) be read
	// straight out of the client log instead of transcribed by hand from
	// the debug overlay.
	private int zoomMeasureCountdown;

	// Face-opponent turn state. Non-null while a turn is in progress.
	private Actor faceTarget;
	private int lastAutoYawTarget = -1;
	private long lastFaceTurnNanos;

	// YAW ONLY, second in-client session finding: pitch is clamped by the
	// engine at both ends of its range (floor 1024, ceiling varies with
	// the relaxer), and holding arrow-down pins actual pitch at the floor
	// while the target can sit beyond it — a permanent, legitimate
	// divergence that latched "override" and made the player model flash
	// back into view at pitch extremes and in combat. The exact clamp
	// bounds aren't knowable from open source, so rather than guess them,
	// pitch is dropped from the detector entirely: real cutscenes and
	// forced-camera sequences essentially always move yaw too, and yaw
	// wraps instead of clamping, so it has no boundary false-positive.
	private final Runnable overrideTracker = () ->
	{
		if (zoomMeasureCountdown > 0 && --zoomMeasureCountdown == 0)
		{
			logCamToEye("closeness " + config.zoomCloseness());
		}

		driveFaceTurn();

		if (overrideGraceFrames > 0)
		{
			overrideGraceFrames--;
			overrideStreak = 0;
			cameraOverridden = false;
			return;
		}

		int actualYaw = client.getCameraYaw();
		int targetYaw = client.getCameraYawTarget();
		int yawDiff = circularDiff(actualYaw, targetYaw, JAU14_FULL_CIRCLE);

		boolean diverged = yawDiff > YAW_OVERRIDE_THRESHOLD_RAW;

		overrideStreak = diverged ? overrideStreak + 1 : 0;
		boolean wasOverridden = cameraOverridden;
		cameraOverridden = overrideStreak >= OVERRIDE_CONFIRM_FRAMES;
		if (cameraOverridden && !wasOverridden)
		{
			aimTile = null;
			log.info("[FPV] camera override DETECTED (yaw actual {} target {} diff {})",
				actualYaw, targetYaw, yawDiff);
		}
		else if (!cameraOverridden && wasOverridden)
		{
			log.info("[FPV] camera override cleared");
		}
	};

	/**
	 * One greppable log line per measurement, so the closeness plateau
	 * and the cutscene checks read out of the client log instead of
	 * being transcribed from screenshots.
	 */
	private void logCamToEye(String context)
	{
		double units = FirstPersonDebugOverlay.camToEyeUnits(client);
		if (units >= 0)
		{
			log.info("[FPV] {} -> cam-to-eye {} units ({} tiles), pitch {} (distance varies with pitch)",
				context, Math.round(units), String.format("%.2f", units / 128.0), client.getCameraPitch());
		}
	}

	private static int circularDiff(int a, int b, int range)
	{
		int diff = Math.abs(a - b) % range;
		return Math.min(diff, range - diff);
	}

	private final HotkeyListener toggleListener = new HotkeyListener(() -> config.toggleKey())
	{
		@Override
		public void hotkeyPressed()
		{
			setActive(!active);
		}
	};

	private final HotkeyListener lookKeyListener = new HotkeyListener(() -> config.lookKey())
	{
		@Override
		public void hotkeyPressed()
		{
			if (config.lookMode() == FirstPersonConfig.LookMode.TOGGLE)
			{
				lookHandler.setLookHeld(!lookHandler.isLookHeld());
			}
			else
			{
				lookHandler.setLookHeld(true);
			}
		}

		@Override
		public void hotkeyReleased()
		{
			if (config.lookMode() == FirstPersonConfig.LookMode.HOLD)
			{
				lookHandler.setLookHeld(false);
			}
		}
	};

	@Provides
	FirstPersonConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(FirstPersonConfig.class);
	}

	@Override
	protected void startUp()
	{
		keyManager.registerKeyListener(toggleListener);
		overlayManager.add(overlay);
		overlayManager.add(compassOverlay);
		overlayManager.add(vitalsOverlay);
		overlayManager.add(debugOverlay);
		active = false;
		aimTile = null;
	}

	@Override
	protected void shutDown()
	{
		setActive(false);
		keyManager.unregisterKeyListener(toggleListener);
		overlayManager.remove(overlay);
		overlayManager.remove(compassOverlay);
		overlayManager.remove(vitalsOverlay);
		overlayManager.remove(debugOverlay);
		aimTile = null;
	}

	private void setActive(boolean newActive)
	{
		if (newActive == active)
		{
			return;
		}
		active = newActive;

		if (active)
		{
			// Listener/callback registration is thread-safe harness state;
			// everything that touches game state runs on the client thread
			// (HotkeyListener fires on the AWT event thread, and runScript
			// in particular must not run off-thread).
			keyManager.registerKeyListener(lookKeyListener);
			drawManager.registerEveryFrameListener(lookHandler);
			drawManager.registerEveryFrameListener(overrideTracker);
			renderCallbackManager.register(renderCallback);
			overrideStreak = 0;
			cameraOverridden = false;
			overrideGraceFrames = OVERRIDE_GRACE_FRAMES;

			clientThread.invoke(() ->
			{
				captureZoomDefaults();
				if (config.relaxPitch())
				{
					client.setCameraPitchRelaxerEnabled(true);
				}
				if (config.lockZoom())
				{
					applyInnerZoom();
				}
				// Sync camera targets to actual before writing our own.
				// Found in-client: until the player first moves the camera,
				// the target vars can hold stale values arbitrarily far
				// from actual, which the override detector would read as a
				// permanent cutscene (silently disabling hide-own-model,
				// the aim tile, and hold-to-look — all three at once).
				client.setCameraYawTarget(client.getCameraYaw());
				// Enter first person: level the view toward the horizon.
				// One write, native smoothing animates the transition, and
				// the player keeps full pitch control afterwards.
				client.setCameraPitchTarget(FIRST_PERSON_PITCH_TARGET);
			});
		}
		else
		{
			keyManager.unregisterKeyListener(lookKeyListener);
			drawManager.unregisterEveryFrameListener(lookHandler);
			drawManager.unregisterEveryFrameListener(overrideTracker);
			renderCallbackManager.unregister(renderCallback);
			lookHandler.setLookHeld(false);
			cameraOverridden = false;
			aimTile = null;
			faceTarget = null;

			clientThread.invoke(() ->
			{
				client.setCameraPitchRelaxerEnabled(false);
				restoreZoomDefaults();
			});
		}
	}

	private void captureZoomDefaults()
	{
		defaultZoomSmallMin = client.getVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MIN);
		defaultZoomSmallMax = client.getVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX);
		defaultZoomBigMin = client.getVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MIN);
		defaultZoomBigMax = client.getVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX);
		defaultZoomSmall = client.getVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL);
		defaultZoomBig = client.getVarcIntValue(VarClientID.CAMERA_ZOOM_BIG);
	}

	/**
	 * Writing the zoom varcs alone only moves the LIMITS — the camera
	 * doesn't reposition until the engine's own zoom script runs. Found
	 * in the first in-client session ("toggle works but no first-person
	 * view"): the missing piece is ScriptID.CAMERA_DO_ZOOM, the same
	 * clientscript the real Camera plugin runs for its ctrl-zoom-reset
	 * (CameraPlugin.java line ~319: runScript(CAMERA_DO_ZOOM, v, v)).
	 * Must run on the client thread; callers ensure that.
	 */
	private void applyInnerZoom()
	{
		// Closeness beyond CameraConfig.INNER_ZOOM_LIMIT (1400) is
		// unproven territory — no shipped plugin pushes past it — but the
		// distance-debug readout measured ~700 local units of headroom
		// against 117HD's near plane at 1400, so the config exposes it.
		// The limit varcs must be raised to at least the requested value
		// or the zoom script clamps back down to them.
		int zoom = config.zoomCloseness();
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX, zoom);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX, zoom);
		client.runScript(ScriptID.CAMERA_DO_ZOOM, zoom, zoom);
	}

	private void restoreZoomDefaults()
	{
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX, defaultZoomSmallMax);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX, defaultZoomBigMax);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MIN, defaultZoomSmallMin);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MIN, defaultZoomBigMin);
		// Arg order note: the Camera plugin only ever passes the same value
		// for both parameters, so the (small, big) order here is inferred
		// from the varc declaration order, not confirmed. If toggling off
		// restores a swapped zoom between fixed and resizable modes, swap
		// these two arguments.
		client.runScript(ScriptID.CAMERA_DO_ZOOM, defaultZoomSmall, defaultZoomBig);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			aimTile = null;
		}
	}

	/**
	 * Re-apply camera state when settings change while first-person is
	 * active. Third in-client session finding: Closeness "did nothing"
	 * because zoom only applied on toggle — a config slider that needs a
	 * mode toggle to take effect reads as broken. Now the camera follows
	 * the slider live, and the cam-to-eye debug readout responds in real
	 * time, which is also the honest way to feel out where the engine
	 * stops honoring higher values.
	 */
	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!"firstperson".equals(event.getGroup()) || !active)
		{
			return;
		}

		switch (event.getKey())
		{
			case "zoomCloseness":
			case "lockZoom":
				clientThread.invoke(() ->
				{
					if (config.lockZoom())
					{
						applyInnerZoom();
						// Measure ~1.5s later, once the camera settles.
						zoomMeasureCountdown = 90;
					}
					else
					{
						restoreZoomDefaults();
					}
				});
				break;
			case "relaxPitch":
				clientThread.invoke(() -> client.setCameraPitchRelaxerEnabled(config.relaxPitch()));
				break;
			default:
				break;
		}
	}

	/**
	 * Face the opponent when combat starts. This only ARMS the turn; the
	 * actual motion happens in driveFaceTurn(), one small step per frame,
	 * so the pan is smooth (fifth-session feedback: the single-write
	 * version snapped on engage and could snap BACK after the kill when
	 * the engine reset the stale far-away target).
	 */
	@Subscribe
	public void onInteractingChanged(InteractingChanged event)
	{
		if (!active || !config.faceOpponent())
		{
			return;
		}
		Player local = client.getLocalPlayer();
		if (local == null || event.getSource() != local)
		{
			return;
		}
		Actor target = event.getTarget();
		if (!isCombatWorthy(target))
		{
			return;
		}
		faceTarget = target;
		lastAutoYawTarget = -1;
		lastFaceTurnNanos = 0;
	}

	/**
	 * One frame of the face-opponent turn. Tracks the opponent's LIVE
	 * position (engaging from range then closing in still ends up facing
	 * them), steps the yaw target at a fixed angular rate, and stands
	 * down the moment any of these happen: aligned once, opponent gone or
	 * no longer interacted with, hold-to-look engaged, or the yaw target
	 * moved without us — which is what manual camera input looks like.
	 * Orients the fight; never wrestles the player for the camera.
	 */
	private void driveFaceTurn()
	{
		if (faceTarget == null)
		{
			return;
		}
		Player local = client.getLocalPlayer();
		if (local == null || local.getInteracting() != faceTarget || lookHandler.isLookHeld())
		{
			faceTarget = null;
			return;
		}

		int currentTarget = client.getCameraYawTarget();
		if (lastAutoYawTarget != -1
			&& circularDiff(currentTarget, lastAutoYawTarget, JAU14_FULL_CIRCLE) > FACE_TURN_HIJACK_JAU14)
		{
			// Someone else (the player) moved the camera target since our
			// last step. Their camera, their call.
			faceTarget = null;
			return;
		}

		LocalPoint me = local.getLocalLocation();
		LocalPoint them = faceTarget.getLocalLocation();
		if (me == null || them == null)
		{
			faceTarget = null;
			return;
		}
		int dxEast = them.getX() - me.getX();
		int dyNorth = them.getY() - me.getY();
		if (dxEast == 0 && dyNorth == 0)
		{
			// Same tile (rare); nothing meaningful to face this frame.
			return;
		}

		int goalYaw = CompassMath.yawForBearing(CompassMath.bearingToTarget(dxEast, dyNorth));
		int diff = signedCircularDiff(goalYaw, currentTarget, JAU14_FULL_CIRCLE);
		if (Math.abs(diff) <= FACE_TURN_DONE_JAU14)
		{
			faceTarget = null;
			return;
		}

		long now = System.nanoTime();
		double deltaSeconds = lastFaceTurnNanos == 0 ? 0 : (now - lastFaceTurnNanos) / 1_000_000_000.0;
		lastFaceTurnNanos = now;
		deltaSeconds = Math.min(deltaSeconds, 0.25);

		int step = (int) Math.min(Math.abs(diff), Math.max(1, Math.round(FACE_TURN_JAU14_PER_SECOND * deltaSeconds)));
		int newTarget = Math.floorMod(currentTarget + (diff > 0 ? step : -step), JAU14_FULL_CIRCLE);
		client.setCameraYawTarget(newTarget);
		lastAutoYawTarget = newTarget;
	}

	/**
	 * Shortest signed distance from b to a on a circular range:
	 * positive = a lies clockwise-in-value (increasing) from b.
	 * Result in [-range/2, range/2).
	 */
	static int signedCircularDiff(int a, int b, int range)
	{
		return Math.floorMod(a - b + range / 2, range) - range / 2;
	}

	/**
	 * Interacting covers talking, trading, and following too. Only treat
	 * it as combat if the actor could actually fight: any Player, or an
	 * NPC with a combat level. Shared with the vitals card.
	 */
	static boolean isCombatWorthy(Actor actor)
	{
		if (actor instanceof NPC)
		{
			return actor.getCombatLevel() > 0;
		}
		return actor instanceof Player;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (!active || !config.showTileHighlight() || cameraOverridden)
		{
			aimTile = null;
			return;
		}

		Player local = client.getLocalPlayer();
		if (local == null)
		{
			aimTile = null;
			return;
		}

		aimTile = TileMath.findAimTile(
			client,
			local.getWorldLocation(),
			client.getCameraYaw(),
			config.tileHighlightRange()
		);
	}

	WorldPoint getAimTile()
	{
		return aimTile;
	}

	boolean isCameraOverridden()
	{
		return cameraOverridden;
	}

	/** For the debug overlay only. */
	int getOverrideStreak()
	{
		return overrideStreak;
	}

	/** For the debug overlay only. */
	int getOverrideGraceFrames()
	{
		return overrideGraceFrames;
	}

	FirstPersonLookHandler getLookHandler()
	{
		return lookHandler;
	}

	boolean isActive()
	{
		return active;
	}
}
