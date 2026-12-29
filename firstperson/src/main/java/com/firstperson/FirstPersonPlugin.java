package com.firstperson;

import com.google.inject.Provides;
import java.util.function.LongSupplier;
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
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;

/**
 * Scope (Phase 1b revision — see docs/superpowers/specs/ and ADR-0002):
 * - TWO camera states now. ORBIT (mode 0) keeps interaction working —
 *   the whole Phase 1 behavior, plus the OrbitGuard collision/indoor
 *   correction. EYE (mode 1) is true eye-level placement via
 *   EyeCameraDriver's focal-point cancellation; the engine treats it
 *   as a spectator camera (no NPC/object clicks — the documented
 *   Zoinkwiz limitation). Cutscenes, competing writers, errors, logout
 *   and boats drop back to ORBIT, and so do combat and scene clicks if
 *   the player asks for it (ADR-0003 rule 1), all through
 *   CameraStateMachine, the sole owner of setCameraMode. The toggle key
 *   lands ORBIT, the eye view key lands EYE (ADR-0003); every exit path
 *   runs the verified mode-0 restore.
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
	private static final int LEVEL_PITCH = 1;
	static final int FIRST_LOOK_HEIGHT = 220;
	private static final int UNRELAXED_HIGHEST_LOOK = 1024;
	static final int EYE_ZOOM_MIN = 128;
	static final int EYE_ZOOM_MAX = 896;
	private static final double NEAREST_TARGET_UNITS = 100;
	private static final double USUAL_TARGET_UNITS = 200;
	private static final double USUAL_TARGET_HEIGHT = 240;

	private static final float AFTER_THE_CAMERA_PLUGIN = -1;

	// The face-opponent turn (rate, done-threshold, hijack yield) lives
	// in AutoCameraWriter now — the single automated target writer
	// (ADR-0002 rule 3). This class only ARMS it on engagement.

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ConfigManager configManager;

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

	@Inject
	private CameraStateMachine stateMachine;

	@Inject
	private EyeCameraDriver eyeDriver;

	@Inject
	private AutoCameraWriter autoWriter;

	@Inject
	private OrbitGuard orbitGuard;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private FirstPersonMouseHandler mouseHandler;

	@Inject
	private EyeKeyListener eyeKeyListener;

	LongSupplier nanoClock = System::nanoTime;
	final EyeKey eyeKey = new EyeKey();

	private volatile boolean pluginEnabled;
	private volatile boolean active;

	private int defaultZoomSmallMin;
	private int defaultZoomSmallMax;
	private int defaultZoomBigMin;
	private int defaultZoomBigMax;
	private int defaultZoomSmall;
	private int defaultZoomBig;

	// The player's own orbit zoom, held while eye view borrows the zoom.
	private int[] orbitZoom;
	private int orbitPitch;

	/** What a press of the eye view key that led out of eye view is doing now. */
	private enum Reach { NONE, HELD, TAPPED, EASING }

	private static final long HIDE_NPCS_NANOS = 10_000_000_000L;

	private Reach reach = Reach.NONE;
	private long reachStartNanos;

	private volatile Glide glide;
	private boolean settlingPitch;
	private int writtenPitch = -1;
	private int lookHeight = FIRST_LOOK_HEIGHT;
	private int eyeZoom;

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

	// Cross-thread flags: written on AWT (mouse/hotkey), read+cleared on
	// the client thread by the frame driver (ADR-0002 rule 5).
	private volatile boolean pendingClickDrop;

	private volatile boolean eyeFrameFailed;

	// Set on every EYE -> ORBIT drop; the settle window and the
	// click-guard read it. Client-thread written, AWT read.
	private volatile long settleUntilMs;

	// Auto-return bookkeeping (client thread only): the last drop was
	// combat-triggered, and combat has been quiet since this timestamp.
	private boolean combatDropArmed;
	private long combatQuietSinceMs;
	private static final long AUTO_RETURN_LINGER_MS = 3000;

	// Capture-once invariant (grill finding #10): zoom defaults are
	// captured exactly once per activation epoch, never on EYE <-> ORBIT
	// transitions, so plugin-written limits can't masquerade as user
	// defaults.
	private boolean zoomDefaultsCaptured;

	private boolean focalPointFought;

	// Indoor overhead view (seventh-session request): under a roof, ease
	// pitch up to an overhead room view. Roof flag is a stable binary
	// signal (unlike the guard's LoS test), debounced on both edges so
	// doorways don't flicker it. Armed only on the edge — if the player
	// takes the camera back (writer hijack clears the goal), it stays
	// theirs until they leave and re-enter.
	private static final int INDOOR_CONFIRM_FRAMES = 25;
	static final int INDOOR_OVERHEAD_PITCH = 2600; // ~57 deg, tune live
	private int underRoofStreak;
	private int outdoorStreak;
	private boolean indoorEngaged;

	// Combat closeness easing (seventh-session request): on engagement
	// the zoom eases smoothly to a combat value (optionally scaled by
	// the opponent's height), then eases back a few seconds after the
	// fight. -1 = inactive.
	private static final int COMBAT_ZOOM_EASE_STEP = 14; // per frame, smooth ~0.5-1s
	private static final long COMBAT_ZOOM_LINGER_MS = 3000;
	private int combatZoomCurrent = -1;
	private long combatZoomQuietMs;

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
	/**
	 * The per-frame camera driver (kept under the historical field name
	 * so registration lines read unchanged). One Runnable, one
	 * deterministic order per frame: pending AWT requests first, then
	 * the active state's drivers, then (ORBIT only) the yaw override
	 * detector — whose premise, actual converging to target via mode-0
	 * smoothing, does not hold in EYE (spec: Failure handling).
	 */
	private final Runnable overrideTracker = () ->
	{
		long nowMs = System.currentTimeMillis();
		try
		{
			handleEyeKey(nowMs);
			runFrame(nowMs);
		}
		catch (RuntimeException ex)
		{
			eyeFrameFailed(ex);
		}
		if (eyeFrameFailed)
		{
			eyeFrameFailed = false;
			dropToOrbit(CameraStateMachine.CamEvent.FORCED_EXIT, nowMs, false);
		}
	};

	/** RuneLite logs and swallows what a frame listener throws, which would leave the player in a broken eye view. */
	void eyeFrameFailed(RuntimeException ex)
	{
		if (!eyeFrameFailed)
		{
			log.warn("[FPV] frame failed in {}", stateMachine.getState(), ex);
		}
		eyeFrameFailed = true;
	}

	long nowForKeysMs()
	{
		return nanoClock.getAsLong() / 1_000_000;
	}

	private void handleEyeKey(long nowMs)
	{
		if (eyeKey.takePress() || eyeKey.takeHeldPress(nowForKeysMs()))
		{
			eyeKeyPressed(nowMs);
		}
		EyeKey.Release release = eyeKey.takeRelease();
		if (reach == Reach.HELD && release != EyeKey.Release.NONE)
		{
			letGo(release, nowMs);
		}
		if (reach == Reach.HELD && eyeKey.isHold(nowForKeysMs()))
		{
			lookHandler.setReachLook(true);
		}
	}

	private void eyeKeyPressed(long nowMs)
	{
		if (stateMachine.getState() == CameraStateMachine.CamState.EYE)
		{
			long now = nanoClock.getAsLong();
			if (glide != null && glide.isOutward())
			{
				turnBackIn(now);
			}
			else
			{
				leanOut(now);
			}
			return;
		}
		if (!canEnterEyeView())
		{
			return;
		}
		if (active)
		{
			enterEyeView(CameraStateMachine.CamEvent.TOGGLE_EYE, nowMs, client.getCameraPitchTarget(), config.glideSpeed());
		}
		else
		{
			activate(CameraStateMachine.CamEvent.ACTIVATE_EYE);
		}
	}

	private void letGo(EyeKey.Release release, long nowMs)
	{
		boolean onTheWayOut = stateMachine.getState() == CameraStateMachine.CamState.EYE;
		log.info("[FPV] eye view key {} after {} ms {}: pitch {}, zoom {}, glide {} {}", release,
			(nanoClock.getAsLong() - reachStartNanos) / 1_000_000, onTheWayOut ? "on the way out" : "outside",
			client.getCameraPitchTarget(), currentZoom(), config.glideSpeed(), config.glideStyle());
		if (release == EyeKey.Release.TAP && onTheWayOut)
		{
			reach = Reach.TAPPED;
			lookHandler.setReachLook(false);
			glide.bendTowards(new Framing(orbitZoomNow(), orbitPitch, EyeCameraDriver.orbitDistance(orbitPitch)), nanoClock.getAsLong());
		}
		else if (onTheWayOut)
		{
			turnBackIn(nanoClock.getAsLong());
		}
		else if (release == EyeKey.Release.HOLD && canEnterEyeView())
		{
			enterEyeView(CameraStateMachine.CamEvent.TOGGLE_EYE, nowMs, orbitPitch, config.glideSpeed());
		}
		else
		{
			beginEase(nanoClock.getAsLong());
		}
	}

	private boolean canEnterEyeView()
	{
		return client.getGameState() == GameState.LOGGED_IN && client.getLocalPlayer() != null && !isAboard() && !isInCutscene();
	}

	private boolean isInCutscene()
	{
		return client.getVarbitValue(VarbitID.CUTSCENE_STATUS) == 1;
	}

	/** On a boat the player's position is in the boat's own coordinates, where the eye cannot be placed yet. */
	private boolean isAboard()
	{
		Player local = client.getLocalPlayer();
		return local != null && !local.getWorldView().isTopLevel();
	}

	private void runFrame(long nowMs)
	{
		stateMachine.tryRestore(); // no-op unless a restore is pending
		if (!active)
		{
			return;
		}

		if (zoomMeasureCountdown > 0 && --zoomMeasureCountdown == 0)
		{
			logCamToEye(stateMachine.getState() == CameraStateMachine.CamState.EYE
				? "EYE eyeZoom " + config.eyeZoom()
				: "closeness " + config.zoomCloseness());
		}

		// Per-frame widget-bounds cache for the AWT-side mouse handler
		// (widget lookups are client-thread-only; the handler reads the
		// cached rectangle — at worst one frame stale).
		cachedMinimapBounds = findMinimapBounds();

		if (pendingClickDrop)
		{
			pendingClickDrop = false;
			dropToOrbit(CameraStateMachine.CamEvent.SCENE_CLICK, nowMs, false);
		}

		switch (stateMachine.getState())
		{
			case EYE:
				runEyeFrame(nowMs);
				return;
			case ORBIT:
				runOrbitFrame(nowMs);
				break;
			default:
				return;
		}

		runOverrideDetector();
	}

	private void runEyeFrame(long nowMs)
	{
		if (isAboard())
		{
			dropToOrbit(CameraStateMachine.CamEvent.FORCED_EXIT, nowMs, false);
			return;
		}
		if (!stateMachine.eyeFrame(nowMs))
		{
			// Engine reset burst: the state machine already submitted
			// CUTSCENE and moved to ORBIT; finish the drop bookkeeping.
			onThrownOutOfEye(false);
			return;
		}
		if (focalPointFought)
		{
			log.info("[FPV] competing focal-point writer detected - standing down to ORBIT");
			dropToOrbit(CameraStateMachine.CamEvent.CONFLICT, nowMs, false);
			return;
		}
		long now = nanoClock.getAsLong();
		eyeDriver.observe(now);
		if (glide != null)
		{
			writeZoom(glide.zoom(now));
		}
		settlePitch(now);
		if (isReaching())
		{
			raiseTiltToReach(now);
		}
		eyeDriver.noteTargets();
		rememberEyeView();
		if (glide != null && glide.isDone(now))
		{
			finishGlide(now, nowMs);
		}
	}

	private boolean isTiltStillOurs()
	{
		if (writtenPitch >= 0 && client.getCameraPitchTarget() != writtenPitch)
		{
			settlingPitch = false;
		}
		return settlingPitch;
	}

	private void settlePitch(long now)
	{
		if (!isTiltStillOurs())
		{
			return;
		}
		int target = client.getCameraPitchTarget();
		int wanted = glide != null ? glide.pitch(now) : lookHeight;
		writtenPitch = eyeDriver.easePitch(wanted);
		if (writtenPitch != target)
		{
			client.setCameraPitchTarget(writtenPitch);
		}
		settlingPitch = glide != null || writtenPitch != wanted || client.getCameraPitch() > wanted;
	}

	/** At frame end only: by the time the next frame is drawn, the engine has swapped in a pitch target of its own (design, section 1). */
	private void rememberEyeView()
	{
		if (!settlingPitch && (glide == null || !glide.isOutward()))
		{
			lookHeight = Math.max(LEVEL_PITCH, client.getCameraPitchTarget());
		}
		if (glide == null)
		{
			eyeZoom = Math.max(EYE_ZOOM_MIN, Math.min(EYE_ZOOM_MAX, currentZoom()));
		}
	}

	private void saveEyeZoom()
	{
		if (eyeZoom != config.eyeZoom())
		{
			configManager.setConfiguration("firstperson", "eyeZoom", eyeZoom);
		}
	}

	private void leanOut(long now)
	{
		if (glide != null)
		{
			glide.reverse(now);
		}
		else
		{
			rememberEyeView();
			saveEyeZoom();
			int eyePitch = client.getCameraPitchTarget();
			int pitch = Math.max(ReachFraming.LOWEST_PITCH, eyePitch);
			Framing eye = new Framing(currentZoom(), eyePitch, EyeCameraDriver.LEAN_BACK_UNITS);
			Framing outside = new Framing(reachZoom(pitch), pitch, EyeCameraDriver.orbitDistance(pitch));
			eyeDriver.beginGlideOut();
			begin(new Glide(outside, eye, targetUnits(), config.glideSpeed(), config.glideStyle(), true, now));
		}
		reach = Reach.HELD;
		reachStartNanos = now;
	}

	private void turnBackIn(long now)
	{
		endReach();
		glide.reverse(now);
		glide.tiltFrom(client.getCameraPitchTarget(), lookHeight, now);
		settlingPitch = true;
		writtenPitch = -1;
	}

	private int reachZoom(int pitch)
	{
		Actor opponent = client.getLocalPlayer().getInteracting();
		double targetHeight = opponent == null ? USUAL_TARGET_HEIGHT : opponent.getLogicalHeight();
		return ReachFraming.zoom(currentZoom(), client.getScale(), client.getViewportHeight(), pitch, targetUnits(), targetHeight,
			eyeDriver.focusHeight());
	}

	/** The player may steer on the way out, but level is too far from the target to reach it. */
	private void raiseTiltToReach(long now)
	{
		int lowest = Math.min(ReachFraming.LOWEST_PITCH, glide.pitch(now));
		if (client.getCameraPitchTarget() < lowest)
		{
			client.setCameraPitchTarget(lowest);
		}
	}

	private void endReach()
	{
		reach = Reach.NONE;
		lookHandler.setReachLook(false);
	}

	/** After a tap that outlasted the way out: from the reach to the player's own camera. */
	private void beginEase(long now)
	{
		lookHandler.setReachLook(false);
		reach = Reach.EASING;
		settleUntilMs = System.currentTimeMillis() + FirstPersonMouseHandler.SETTLE_MS;
		int pitch = client.getCameraPitchTarget();
		double cameraUnits = EyeCameraDriver.orbitDistance(pitch);
		Framing own = new Framing(orbitZoomNow(), orbitPitch, cameraUnits);
		Framing reached = new Framing(currentZoom(), pitch, cameraUnits);
		begin(new Glide(own, reached, USUAL_TARGET_UNITS, config.glideSpeed(), GlideStyle.SMOOTH, true, now));
		ease(now);
	}

	private void ease(long now)
	{
		writeZoom(glide.zoom(now));
		if (isTiltStillOurs())
		{
			writtenPitch = glide.pitch(now);
			client.setCameraPitchTarget(writtenPitch);
		}
		if (glide.isDone(now))
		{
			endReach();
			stopGliding();
			applyOrbitZoom();
		}
	}

	/** An automatic exit while the camera is already out: ADR-0003 rules 1 and 6. */
	private void abandonReach()
	{
		if (reach == Reach.NONE)
		{
			return;
		}
		endReach();
		stopGliding();
		applyOrbitZoom();
	}

	private void begin(Glide next)
	{
		glide = next;
		settlingPitch = true;
		writtenPitch = -1;
	}

	private void finishGlide(long now, long nowMs)
	{
		if (glide.isOutward())
		{
			if (settlingPitch)
			{
				client.setCameraPitchTarget(glide.pitch(now));
			}
			stateMachine.submit(CameraStateMachine.CamEvent.TOGGLE_EYE, nowMs);
			onLeftEye(false);
			allowZoomUpTo(Math.max(EYE_ZOOM_MAX, currentZoom()));
			if (reach == Reach.TAPPED)
			{
				settleUntilMs = System.currentTimeMillis() + FirstPersonMouseHandler.SETTLE_MS;
				endReach();
				applyOrbitZoom();
			}
			return;
		}
		glide = null;
		applyEyeZoom();
	}

	private void applyEyeZoom()
	{
		writeZoom(eyeZoom);
		allowZoomUpTo(EYE_ZOOM_MAX);
	}

	private void allowZoomUpTo(int limit)
	{
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX, limit);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX, limit);
	}

	private int currentZoom()
	{
		return client.getVarcIntValue(client.isResized() ? VarClientID.CAMERA_ZOOM_BIG : VarClientID.CAMERA_ZOOM_SMALL);
	}

	private double targetUnits()
	{
		Player local = client.getLocalPlayer();
		Actor opponent = local.getInteracting();
		LocalPoint there = opponent == null ? null : opponent.getLocalLocation();
		return there == null ? USUAL_TARGET_UNITS : Math.max(NEAREST_TARGET_UNITS, local.getLocalLocation().distanceTo(there));
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		if (stateMachine.getState() != CameraStateMachine.CamState.EYE)
		{
			return;
		}
		try
		{
			if (!isAboard() && !eyeDriver.frame(glide == null ? 1 : glide.progress(nanoClock.getAsLong())))
			{
				focalPointFought = true;
			}
		}
		catch (RuntimeException ex)
		{
			eyeFrameFailed(ex);
		}
	}

	private void runReachFrame(long nowMs)
	{
		if (isAboard() || isInCutscene())
		{
			dropToOrbit(CameraStateMachine.CamEvent.FORCED_EXIT, nowMs, false);
		}
		else if (reach == Reach.EASING)
		{
			ease(nanoClock.getAsLong());
		}
	}

	private void runOrbitFrame(long nowMs)
	{
		if (reach != Reach.NONE)
		{
			runReachFrame(nowMs);
			return;
		}
		try
		{
			if (config.orbitGuard())
			{
				// Pitch escalation permanently false here: indoor pitch
				// is owned by the overhead driver below, on the stable
				// roof flag, not the guard's oscillation-prone LoS test.
				orbitGuard.frame(this, autoWriter, false);
			}
			driveIndoorOverhead();
			driveCombatZoom(nowMs);
		}
		catch (RuntimeException ex)
		{
			// Fail-open (grill finding #7): a correction bug means no
			// correction, never a broken camera or a dead frame driver.
			log.warn("[FPV] orbit correction frame failed", ex);
		}
		autoWriter.frame(lookHandler.isSteering());

		// Auto-return: combat-triggered drop + combat quiet for the
		// linger + config on. Combat drops are the ONLY auto-return
		// anchor (spec: cutscene/click drops stay in ORBIT).
		if (combatDropArmed && config.autoReturnToEye())
		{
			Player local = client.getLocalPlayer();
			boolean inCombat = local != null && isCombatWorthy(local.getInteracting());
			if (inCombat)
			{
				combatQuietSinceMs = 0;
			}
			else if (combatQuietSinceMs == 0)
			{
				combatQuietSinceMs = nowMs;
			}
			else if (nowMs - combatQuietSinceMs >= AUTO_RETURN_LINGER_MS)
			{
				combatDropArmed = false;
				if (canEnterEyeView())
				{
					enterEyeView(CameraStateMachine.CamEvent.AUTO_RETURN, nowMs, client.getCameraPitchTarget(), GlideSpeed.OFF);
					runEyeFrame(nowMs);
				}
			}
		}
	}

	private void driveIndoorOverhead()
	{
		if (!config.indoorOverhead())
		{
			if (indoorEngaged)
			{
				indoorEngaged = false;
				autoWriter.clearPitchGoal();
			}
			return;
		}

		boolean under = orbitGuard.isPlayerUnderRoof();
		if (under)
		{
			underRoofStreak++;
			outdoorStreak = 0;
		}
		else
		{
			outdoorStreak++;
			underRoofStreak = 0;
		}

		// Edge-triggered only: after a writer hijack (player took the
		// camera) the goal stays cleared until they leave and re-enter.
		if (!indoorEngaged && underRoofStreak == INDOOR_CONFIRM_FRAMES)
		{
			indoorEngaged = true;
			autoWriter.setPitchGoal(INDOOR_OVERHEAD_PITCH);
			log.info("[FPV] indoor overhead engaged (pitch goal {})", INDOOR_OVERHEAD_PITCH);
		}
		else if (indoorEngaged && outdoorStreak == INDOOR_CONFIRM_FRAMES)
		{
			indoorEngaged = false;
			autoWriter.clearPitchGoal();
			log.info("[FPV] indoor overhead released (pitch handed back)");
		}
	}

	/** Pure. Mirrored in FirstPersonMathTest.testCombatCloseness(). */
	static int combatClosenessFor(int base, boolean auto, int targetLogicalHeight)
	{
		int v = base;
		if (auto && targetLogicalHeight > 0)
		{
			// Taller opponent => farther camera. 200 = humanoid
			// reference height (the same constant the eye driver uses);
			// 0.8 zoom-units per height-unit is a first guess — every
			// computed value is [FPV]-logged for live calibration.
			v = base - (int) Math.round((targetLogicalHeight - 200) * 0.8);
		}
		return Math.max(512, Math.min(v, OrbitGuard.ZOOM_MAX));
	}

	private void driveCombatZoom(long nowMs)
	{
		int base = config.combatCloseness();
		if (base <= 0 || !config.lockZoom())
		{
			return;
		}

		Player local = client.getLocalPlayer();
		Actor opponent = local == null ? null : local.getInteracting();
		boolean fighting = isCombatWorthy(opponent);

		int goal;
		if (fighting)
		{
			combatZoomQuietMs = 0;
			goal = combatClosenessFor(base, config.combatClosenessAuto(), opponent.getLogicalHeight());
			if (combatZoomCurrent < 0)
			{
				combatZoomCurrent = config.zoomCloseness();
				log.info("[FPV] combat zoom engaging: target {} (opponent height {}, base {})",
					goal, opponent.getLogicalHeight(), base);
			}
		}
		else
		{
			if (combatZoomCurrent < 0)
			{
				return; // inactive
			}
			if (combatZoomQuietMs == 0)
			{
				combatZoomQuietMs = nowMs;
			}
			if (nowMs - combatZoomQuietMs < COMBAT_ZOOM_LINGER_MS)
			{
				return; // hold the combat framing through the linger
			}
			goal = config.zoomCloseness();
		}

		if (combatZoomCurrent == goal)
		{
			if (!fighting)
			{
				// Eased all the way back: done, hand zoom to the player.
				combatZoomCurrent = -1;
				log.info("[FPV] combat zoom released");
			}
			return;
		}

		int step = Math.min(COMBAT_ZOOM_EASE_STEP, Math.abs(goal - combatZoomCurrent));
		combatZoomCurrent += goal > combatZoomCurrent ? step : -step;
		applyLiveZoom(combatZoomCurrent);
	}

	private void runOverrideDetector()
	{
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
	}

	private void dropToOrbit(CameraStateMachine.CamEvent event, long nowMs, boolean combatTriggered)
	{
		if (stateMachine.getState() != CameraStateMachine.CamState.EYE)
		{
			if (event == CameraStateMachine.CamEvent.FORCED_EXIT)
			{
				abandonReach();
			}
			return;
		}
		if (stateMachine.submit(event, nowMs) == CameraStateMachine.CamState.ORBIT)
		{
			onThrownOutOfEye(combatTriggered);
		}
	}

	private void onThrownOutOfEye(boolean combatTriggered)
	{
		eyeKey.clear();
		endReach();
		settleUntilMs = System.currentTimeMillis() + FirstPersonMouseHandler.SETTLE_MS;
		onLeftEye(combatTriggered);
		// Re-apply orbit zoom: EYE ignored the varcs (spec: zoom across
		// states). Already on the client thread (frame driver), invoke
		// runs synchronously; kept for the rare non-frame caller.
		clientThread.invoke(this::applyOrbitZoom);
		saveEyeZoom();
	}

	private void enterEyeView(CameraStateMachine.CamEvent how, long nowMs, int pitchToReturnTo, GlideSpeed speed)
	{
		eyeZoom = config.eyeZoom();
		if (stateMachine.submit(how, nowMs) != CameraStateMachine.CamState.EYE)
		{
			return;
		}
		if (reach == Reach.NONE)
		{
			orbitZoom = config.lockZoom() ? null : readOrbitZoom();
			orbitPitch = pitchToReturnTo;
		}
		endReach();
		eyeDriver.reset();
		focalPointFought = false;
		autoWriter.reset();
		orbitGuard.reset(this, autoWriter);
		combatDropArmed = false;
		combatZoomCurrent = -1;
		indoorEngaged = false;
		underRoofStreak = 0;
		outdoorStreak = 0;
		zoomMeasureCountdown = 90;
		int drawnPitch = client.getCameraPitch();
		Framing orbit = new Framing(currentZoom(), drawnPitch, EyeCameraDriver.orbitDistance(drawnPitch));
		Framing eye = new Framing(eyeZoom, lookHeight, EyeCameraDriver.LEAN_BACK_UNITS);
		eyeDriver.beginGlide();
		begin(new Glide(orbit, eye, targetUnits(), speed, config.glideStyle(), false, nanoClock.getAsLong()));
	}

	private int[] readOrbitZoom()
	{
		return new int[] {
			client.getVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX),
			client.getVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX),
			client.getVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL),
			client.getVarcIntValue(VarClientID.CAMERA_ZOOM_BIG)
		};
	}

	private int orbitZoomNow()
	{
		if (config.lockZoom())
		{
			return config.zoomCloseness();
		}
		int[] smallAndBig = orbitZoom == null ? new int[] {defaultZoomSmall, defaultZoomBig} : new int[] {orbitZoom[2], orbitZoom[3]};
		return smallAndBig[client.isResized() ? 1 : 0];
	}

	private void applyOrbitZoom()
	{
		if (config.lockZoom())
		{
			applyInnerZoom();
		}
		else if (orbitZoom != null)
		{
			client.setVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX, orbitZoom[0]);
			client.setVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX, orbitZoom[1]);
			client.runScript(ScriptID.CAMERA_DO_ZOOM, orbitZoom[2], orbitZoom[3]);
		}
		else
		{
			restoreZoomDefaults();
		}
	}

	/** Every EYE -> ORBIT path funnels here, whatever the trigger. */
	private void onLeftEye(boolean combatTriggered)
	{
		stopGliding();
		combatDropArmed = combatTriggered;
		combatQuietSinceMs = 0;
		// The detector needs its usual grace after a mode flip.
		overrideGraceFrames = OVERRIDE_GRACE_FRAMES;
	}

	private void stopGliding()
	{
		glide = null;
		settlingPitch = false;
	}

	// Minimap bounds cache: client thread writes each frame, AWT reads.
	private volatile java.awt.Rectangle cachedMinimapBounds;

	/**
	 * The minimap component id differs per layout mode; try each known
	 * toplevel (fixed, resizable-classic, resizable-modern, osm) and
	 * take the first visible one. Client thread only — the frame driver
	 * caches the result for the AWT-side mouse handler.
	 */
	private java.awt.Rectangle findMinimapBounds()
	{
		int[] candidates = {
			net.runelite.api.gameval.InterfaceID.Toplevel.MINIMAP,
			net.runelite.api.gameval.InterfaceID.ToplevelOsrsStretch.MAP_MINIMAP,
			net.runelite.api.gameval.InterfaceID.ToplevelPreEoc.MAP_MINIMAP,
			net.runelite.api.gameval.InterfaceID.ToplevelOsm.MAP_MINIMAP,
		};
		for (int id : candidates)
		{
			net.runelite.api.widgets.Widget w = client.getWidget(id);
			if (w != null && !w.isHidden())
			{
				return w.getBounds();
			}
		}
		return null;
	}

	/** The camera is out because the key says so: on its way there, or held there. */
	boolean isReaching()
	{
		return reach == Reach.HELD || reach == Reach.TAPPED;
	}

	/** Whether to leave this one out of the picture: ADR-0003 rule 6. */
	boolean isBehindTheEyes(NPC npc)
	{
		if (reach != Reach.HELD || !eyeKey.isDown() || nanoClock.getAsLong() - reachStartNanos >= HIDE_NPCS_NANOS)
		{
			return false;
		}
		Player local = client.getLocalPlayer();
		if (npc == local.getInteracting() || npc.getInteracting() == local)
		{
			return false;
		}
		LocalPoint here = local.getLocalLocation();
		LocalPoint there = npc.getLocalLocation();
		double facing = client.getCameraYaw() * 2 * Math.PI / JAU14_FULL_CIRCLE;
		double unitsAhead = (there.getY() - here.getY()) * Math.cos(facing) - (there.getX() - here.getX()) * Math.sin(facing);
		return unitsAhead < -EyeCameraDriver.LEAN_BACK_UNITS;
	}

	// === Accessors used by the mouse handler (AWT thread) ===
	boolean isEyeStateForInput()
	{
		return active && stateMachine.getState() == CameraStateMachine.CamState.EYE;
	}

	boolean isGlidingOutForInput()
	{
		Glide current = glide;
		return isEyeStateForInput() && current != null && current.isOutward();
	}

	/**
	 * Minimap clicks pass through untouched in EYE (eighth-session
	 * request): minimap walking doesn't depend on the 3D projection, so
	 * it can't misclick — and if the engine accepts walk commands in
	 * mode 1 (the live question), this is watch-your-character-walk
	 * navigation without ever leaving eye view.
	 */
	boolean isPointOverMinimap(int x, int y)
	{
		java.awt.Rectangle r = cachedMinimapBounds;
		return r != null && r.contains(x, y);
	}

	boolean isSettlingForInput()
	{
		return active && System.currentTimeMillis() < settleUntilMs;
	}

	void requestClickDrop()
	{
		pendingClickDrop = true;
	}

	// === Accessors used by OrbitGuard ===
	/** Configured closeness plus the guard's current pull-in boost. */
	int getEffectiveCloseness()
	{
		return config.zoomCloseness() + orbitGuard.getZoomBoost();
	}

	/** Re-run the live zoom at closeness+boost. Client thread only. */
	void applyGuardZoom(int boost)
	{
		applyLiveZoom(config.zoomCloseness() + boost);
	}

	/**
	 * Absolute live-zoom write, shared by the guard's pull-in and the
	 * combat-closeness easing (guard is off by default; if both run,
	 * last writer per frame wins and both ease, so no visible fight).
	 * Client thread only.
	 */
	private void applyLiveZoom(int zoom)
	{
		writeZoom(Math.max(EYE_ZOOM_MIN, Math.min(zoom, OrbitGuard.ZOOM_MAX)));
	}

	private void writeZoom(int zoom)
	{
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_SMALL_MAX, zoom);
		client.setVarcIntValue(VarClientID.CAMERA_ZOOM_BIG_MAX, zoom);
		client.runScript(ScriptID.CAMERA_DO_ZOOM, zoom, zoom);
	}

	// === Accessors for overlays ===
	CameraStateMachine.CamState getCameraState()
	{
		return stateMachine.getState();
	}

	CameraStateMachine getStateMachine()
	{
		return stateMachine;
	}

	OrbitGuard getOrbitGuard()
	{
		return orbitGuard;
	}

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
			clientThread.invoke(FirstPersonPlugin.this::toggleActive);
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
		keyManager.registerKeyListener(eyeKeyListener);
		drawManager.registerEveryFrameListener(lookHandler);
		drawManager.registerEveryFrameListener(overrideTracker);
		overlayManager.add(overlay);
		overlayManager.add(compassOverlay);
		overlayManager.add(vitalsOverlay);
		overlayManager.add(debugOverlay);
		pluginEnabled = true;
		clientThread.invoke(this::applyPitchRelaxer);
		aimTile = null;
	}

	@Override
	protected void shutDown()
	{
		clientThread.invoke(this::deactivate);
		pluginEnabled = false;
		clientThread.invoke(this::applyPitchRelaxer);
		keyManager.unregisterKeyListener(toggleListener);
		keyManager.unregisterKeyListener(eyeKeyListener);
		eyeKeyListener.focusLost();
		eyeKey.clear();
		drawManager.unregisterEveryFrameListener(lookHandler);
		drawManager.unregisterEveryFrameListener(overrideTracker);
		overlayManager.remove(overlay);
		overlayManager.remove(compassOverlay);
		overlayManager.remove(vitalsOverlay);
		overlayManager.remove(debugOverlay);
		aimTile = null;
	}

	private void applyPitchRelaxer()
	{
		client.setCameraPitchRelaxerEnabled(pluginEnabled || cameraPluginRelaxesPitch());
	}

	private boolean cameraPluginRelaxesPitch()
	{
		return Boolean.parseBoolean(configManager.getConfiguration("runelite", "cameraplugin"))
			&& Boolean.parseBoolean(configManager.getConfiguration("zoom", "relaxCameraPitch"));
	}

	/** The lowest pitch number, so the highest view, that steering may reach. */
	int highestLook()
	{
		if (isReaching())
		{
			return ReachFraming.LOWEST_PITCH;
		}
		boolean eyeView = stateMachine.getState() == CameraStateMachine.CamState.EYE;
		return eyeView || config.relaxPitch() ? LEVEL_PITCH : UNRELAXED_HIGHEST_LOOK;
	}

	private void toggleActive()
	{
		if (active)
		{
			deactivate();
		}
		else
		{
			activate(CameraStateMachine.CamEvent.ACTIVATE);
		}
	}

	private void activate(CameraStateMachine.CamEvent how)
	{
		// Capture-once per activation epoch (grill finding #10):
		// EYE <-> ORBIT re-applies zoom but never re-captures.
		if (!zoomDefaultsCaptured)
		{
			captureZoomDefaults();
			zoomDefaultsCaptured = true;
		}
		// Sync camera targets to actual before writing our own.
		// Found in-client: until the player first moves the camera,
		// the target vars can hold stale values arbitrarily far
		// from actual, which the override detector would read as a
		// permanent cutscene (silently disabling hide-own-model,
		// the aim tile, and hold-to-look — all three at once).
		client.setCameraYawTarget(client.getCameraYaw());

		active = true;
		keyManager.registerKeyListener(lookKeyListener);
		keyManager.registerKeyListener(lookHandler); // arrow-key look
		mouseManager.registerMouseListener(mouseHandler);
		renderCallbackManager.register(renderCallback);
		overrideStreak = 0;
		cameraOverridden = false;
		overrideGraceFrames = OVERRIDE_GRACE_FRAMES;

		int normalPitch = config.relaxPitch() ? FIRST_PERSON_PITCH_TARGET : UNRELAXED_HIGHEST_LOOK;
		if (how == CameraStateMachine.CamEvent.ACTIVATE_EYE)
		{
			enterEyeView(how, System.currentTimeMillis(), normalPitch, config.glideSpeed());
			return;
		}
		stateMachine.submit(how, System.currentTimeMillis());
		// Enter first person: level the view toward the horizon.
		// One write, native smoothing animates the transition, and
		// the player keeps full pitch control afterwards.
		client.setCameraPitchTarget(normalPitch);
		if (config.lockZoom())
		{
			applyInnerZoom();
		}
	}

	private void deactivate()
	{
		if (!active)
		{
			return;
		}
		active = false;
		keyManager.unregisterKeyListener(lookKeyListener);
		keyManager.unregisterKeyListener(lookHandler);
		lookHandler.clearArrows();
		mouseManager.unregisterMouseListener(mouseHandler);
		renderCallbackManager.unregister(renderCallback);
		lookHandler.setLookHeld(false);
		eyeKey.clear();
		endReach();
		cameraOverridden = false;
		aimTile = null;
		autoWriter.reset();
		pendingClickDrop = false;
		combatDropArmed = false;
		combatZoomCurrent = -1;
		indoorEngaged = false;
		underRoofStreak = 0;
		outdoorStreak = 0;

		// DEACTIVATE forces the verified mode-0 restore first
		// (ADR-0002 rule 4); the LOGGED_IN safety net and the frame
		// driver retry until read-back confirms.
		boolean leavingEyeView = stateMachine.getState() == CameraStateMachine.CamState.EYE;
		stateMachine.submit(CameraStateMachine.CamEvent.DEACTIVATE, System.currentTimeMillis());
		stopGliding();
		lookHeight = FIRST_LOOK_HEIGHT;
		restoreZoomDefaults();
		if (leavingEyeView)
		{
			saveEyeZoom();
		}
		// Full deactivation ends the capture epoch.
		zoomDefaultsCaptured = false;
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
			if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
			{
				dropToOrbit(CameraStateMachine.CamEvent.FORCED_EXIT, System.currentTimeMillis(), false);
			}
			return;
		}
		// Safety net (grill finding #5, ADR-0002 rule 4): never leave the
		// player in mode 1 with the plugin off or a restore pending. The
		// state machine owns the mode write; this only reports.
		clientThread.invoke(stateMachine::ensureMode0IfInactive);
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
	@Subscribe(priority = AFTER_THE_CAMERA_PLUGIN)
	public void onConfigChanged(ConfigChanged event)
	{
		if ("zoom".equals(event.getGroup()))
		{
			clientThread.invokeLater(this::applyPitchRelaxer);
			return;
		}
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
					if (stateMachine.getState() == CameraStateMachine.CamState.EYE || reach != Reach.NONE)
					{
						return; // orbit settings apply on the way out of eye view
					}
					// A manual closeness change wins over any in-flight
					// combat-zoom easing.
					combatZoomCurrent = -1;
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
			case "eyeZoom":
				clientThread.invoke(() ->
				{
					eyeZoom = config.eyeZoom();
					if (stateMachine.getState() == CameraStateMachine.CamState.EYE && glide == null)
					{
						applyEyeZoom();
						zoomMeasureCountdown = 90; // log the resulting cam-to-eye
					}
				});
				break;
			default:
				break;
		}
	}

	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		clientThread.invokeLater(this::applyPitchRelaxer);
	}

	/**
	 * Combat wiring, both directions (grill finding #1). Outgoing
	 * engagement arms the face-opponent turn (now driven by
	 * AutoCameraWriter). With the combat drop on, either direction also
	 * leaves EYE (ADR-0003 rule 1).
	 */
	@Subscribe
	public void onInteractingChanged(InteractingChanged event)
	{
		if (!active)
		{
			return;
		}
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return;
		}
		long nowMs = System.currentTimeMillis();

		// Outgoing: we engaged something combat-worthy.
		if (event.getSource() == local && isCombatWorthy(event.getTarget()))
		{
			if (config.autoDropOnCombat())
			{
				dropToOrbit(CameraStateMachine.CamEvent.COMBAT, nowMs, true);
			}
			if (config.faceOpponent()
				&& stateMachine.getState() == CameraStateMachine.CamState.ORBIT)
			{
				autoWriter.armFaceTurn(event.getTarget());
			}
			return;
		}

		// Incoming: something combat-worthy targeted us.
		if (event.getTarget() == local && isCombatWorthy(event.getSource())
			&& config.autoDropOnCombat())
		{
			dropToOrbit(CameraStateMachine.CamEvent.COMBAT, nowMs, true);
		}
	}

	/**
	 * Incoming damage. Two consumers: the HUD's own-hitsplat display
	 * (sixth-session request — with your model hidden or the camera
	 * zoomed past it, overhead hitsplats are invisible) and, in EYE,
	 * the definitive combat auto-drop signal (grill finding #1).
	 */
	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		if (!active || event.getActor() != client.getLocalPlayer())
		{
			return;
		}

		long nowMs = System.currentTimeMillis();
		recordOwnHit(event.getHitsplat().getAmount(), nowMs);

		if (config.autoDropOnCombat())
		{
			dropToOrbit(CameraStateMachine.CamEvent.COMBAT, nowMs, true);
		}
	}

	// Own-hitsplat ring buffer for the HUD (client thread writes,
	// render thread reads — kept tearing-tolerant: a torn read draws
	// one number a frame late, nothing worse). Each entry: amount,
	// timestamp ms.
	static final int OWN_HIT_BUFFER = 5;
	private final long[][] ownHits = new long[OWN_HIT_BUFFER][2];
	private int ownHitNext;
	private volatile long lastOwnHitMs;

	private void recordOwnHit(int amount, long nowMs)
	{
		ownHits[ownHitNext][0] = amount;
		ownHits[ownHitNext][1] = nowMs;
		ownHitNext = (ownHitNext + 1) % OWN_HIT_BUFFER;
		lastOwnHitMs = nowMs;
	}

	/** For the vitals card's HP-bar flash. */
	long getLastOwnHitMs()
	{
		return lastOwnHitMs;
	}

	/**
	 * Recent own hits, newest first: [amount, timestampMs] pairs.
	 * For the bottom-center hitsplat display.
	 */
	long[][] getRecentOwnHits()
	{
		long[][] out = new long[OWN_HIT_BUFFER][2];
		for (int i = 0; i < OWN_HIT_BUFFER; i++)
		{
			int idx = Math.floorMod(ownHitNext - 1 - i, OWN_HIT_BUFFER);
			out[i][0] = ownHits[idx][0];
			out[i][1] = ownHits[idx][1];
		}
		return out;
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
		if (!active || !config.showTileHighlight() || cameraOverridden
			|| stateMachine.getState() != CameraStateMachine.CamState.ORBIT)
		{
			// Aim tile is ORBIT-only (spec HUD): in EYE it reads
			// correctly but is useless without clicking.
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
