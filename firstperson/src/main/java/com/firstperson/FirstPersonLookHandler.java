package com.firstperson;

import java.awt.event.KeyEvent;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.client.input.KeyListener;

/**
 * Hold-to-look: while the configured key is held, nudges the camera yaw and
 * pitch targets at a rate proportional to how far the cursor sits from
 * canvas center, a virtual joystick. No held mouse button required to look,
 * no cursor recentering, no java.awt.Robot. Reads Client#getMouseCanvasPosition()
 * every render frame and writes nothing else. Release the key and run()
 * returns immediately, the cursor does nothing, clicking and walking are
 * completely untouched.
 *
 * Driven by DrawManager#registerEveryFrameListener, the same hook
 * Zoinkwiz/FirstPerson's own camera handler uses. CONFIRMED via
 * DrawManager's real source (runelite-client/.../ui/DrawManager.java):
 * it's a bare List<Runnable>, processDrawComplete() calls
 * everyFrameListener.run() with zero parameters, no timestamp, no delta,
 * nothing. Runs once per rendered frame, and frame rate on this client is
 * user-configurable and can run well above the 50Hz server tick. A
 * previous revision of this class multiplied a flat per-frame constant,
 * which meant actual turn speed scaled with framerate: someone at 144fps
 * would have turned meaningfully faster than someone at 50fps for the
 * identical sensitivity setting, silently. Fixed here with
 * delta timing on the plugin's clock, tracked internally since the
 * frame hook doesn't provide it.
 *
 * Also stands down while FirstPersonPlugin#isCameraOverridden() is true,
 * see that class's javadoc, no point pushing a target the engine isn't
 * honoring during a cutscene or other forced-camera sequence.
 *
 * Angle unit correction: a previous revision of this class documented
 * setCameraYawTarget()/setCameraPitchTarget() as operating in a
 * coordinate space "8x finer" than getCameraYaw()/getCameraPitch(), and
 * treated the intermediate "raw units" values here as living in that
 * (incorrect) coarser 2048-unit space before scaling by 8 to write the
 * target. That reasoning was wrong. Client.java's own javadoc states
 * getCameraYaw()/getCameraPitch() are JAU14 (16384 units/circle)
 * directly, and getCameraYawTarget()/getCameraPitchTarget() share that
 * same space (confirmed via Zoinkwiz/FirstPerson's
 * PreCalculatedTransformations.MAX_PITCH = 512*8 = 4096 JAU14 units,
 * which is exactly 90 degrees, only a clean number if get and set share
 * one unit system). This revision writes JAU14 units directly
 * everywhere, no intermediate scale factor, no fictitious "raw" space.
 * Numerically this produces the same turn rate the old ×8 code
 * happened to land on (2048 * 8 = 16384, so the old error and the old
 * scale factor cancelled out for this file specifically, unlike
 * TileMath.java and FirstPersonPlugin's override-detector, which really
 * were producing wrong numbers). This rewrite is a clarity and
 * correctness-of-reasoning fix here, not a behavior-preserving one,
 * since the framerate-independence change above does alter behavior.
 */
class FirstPersonLookHandler implements Runnable, KeyListener
{
	// Arrow-key look (seventh-session fix): the engine's native arrow
	// keys are ORBIT controls — "move the camera leftward around the
	// player" — which reads backwards in first person. While the plugin
	// is active, arrow presses are consumed here and drive the targets by
	// frame time. With arrowKeyLook on, left looks left (yaw+, CCW) and up
	// looks up (pitch toward 0); off keeps the engine's directions.
	// Zoinkwiz's shipped plugin has the same option (inverseKeys).
	// This also gives the core Key Remapping plugin's WASD->arrows a
	// first-person-correct landing spot. Same manual-writer category as
	// the cursor steering (player's hands on the keys), so the ADR-0002
	// writer list is unchanged.
	private static final double ARROW_YAW_JAU14_PER_SECOND = 4096.0;  // 90 deg/sec
	private static final double ARROW_PITCH_JAU14_PER_SECOND = 2048.0; // 45 deg/sec

	// AWT thread writes, client thread reads.
	private volatile boolean arrowLeft;
	private volatile boolean arrowRight;
	private volatile boolean arrowUp;
	private volatile boolean arrowDown;

	// JAU14, confirmed via Client.java's own javadoc: 16384 units/circle.
	private static final int JAU14_FULL_CIRCLE = 16384;
	// Matches Zoinkwiz/FirstPerson's real PreCalculatedTransformations.MAX_PITCH
	// (512 * their PITCH_SCALE of 8) exactly. That plugin's own pitch clamp,
	// reused here since it's a confirmed, working real-world value, not derived
	// independently.
	private static final int MAX_PITCH_TARGET = 4096;

	// JAU14 units per second at full cursor deflection and max sensitivity
	// (config value 10). 8192 JAU14/sec = 180 degrees/sec, a moderate-fast
	// controller-stick-style look rate, not a measured or in-client-tested
	// number, starting point pending real testing. Framerate-independent
	// now, at least: this number means the same thing at 50fps or 144fps.
	private static final double MAX_JAU14_PER_SECOND = 8192.0;

	private final Client client;
	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	/** How far from the middle the cursor starts to turn the camera, and where it turns fastest. */
	static final int STILL_PIXELS = 16;
	static final int FULL_SPEED_PIXELS = 240;

	private boolean lookHeld;
	private boolean reachLook;
	private int lastOffsetX;
	private int lastOffsetY;
	private long lastFrameNanos;
	private double yawRemainder;
	private double pitchRemainder;

	@Inject
	FirstPersonLookHandler(Client client, FirstPersonPlugin plugin, FirstPersonConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
	}

	void setLookHeld(boolean held)
	{
		lookHeld = held;
		cursorSteeringChanged();
	}

	/** Steering while the eye view key is held, apart from the look key so that neither switches the other off. */
	void setReachLook(boolean on)
	{
		if (reachLook != on)
		{
			reachLook = on;
			cursorSteeringChanged();
		}
	}

	private void cursorSteeringChanged()
	{
		if (!isCursorSteering())
		{
			lastOffsetX = 0;
			lastOffsetY = 0;
		}
		// Reset timing on every transition, held or released. Prevents a
		// stale lastFrameNanos from a while-ago frame (e.g. look was
		// released for ten minutes, then re-held) producing one huge,
		// wrong-looking delta-time jump on the first frame back.
		lastFrameNanos = 0L;
	}

	boolean isLookHeld()
	{
		return lookHeld;
	}

	boolean isCursorSteering()
	{
		return lookHeld || reachLook;
	}

	boolean isSteering()
	{
		return isCursorSteering() || arrowsActive();
	}

	private boolean arrowsActive()
	{
		return arrowLeft || arrowRight || arrowUp || arrowDown;
	}

	/** Canvas-space offset from center, clamped to the configured radius. For the overlay's cursor dot. */
	int getLastOffsetX()
	{
		return lastOffsetX;
	}

	int getLastOffsetY()
	{
		return lastOffsetY;
	}

	@Override
	public void run()
	{
		try
		{
			steer();
		}
		catch (RuntimeException ex)
		{
			plugin.eyeFrameFailed(ex);
		}
	}

	private void steer()
	{
		if (!plugin.isActive() || plugin.isCameraOverridden() || !isSteering())
		{
			lastFrameNanos = 0L;
			yawRemainder = 0;
			pitchRemainder = 0;
			return;
		}

		long now = plugin.nanoClock.getAsLong();
		if (lastFrameNanos == 0L)
		{
			// First frame since activation or since input last resumed.
			// No prior timestamp to diff against, so just record this one
			// and skip movement for one frame rather than compute a
			// nonsense huge delta-time.
			lastFrameNanos = now;
			return;
		}
		double deltaSeconds = (now - lastFrameNanos) / 1_000_000_000.0;
		lastFrameNanos = now;
		// Guard against an extreme delta (e.g. the client briefly froze,
		// or this is somehow the first real frame despite the check
		// above) turning into one huge, disorienting camera snap.
		deltaSeconds = Math.min(deltaSeconds, 0.25);

		if (arrowsActive())
		{
			driveArrows(deltaSeconds);
		}
		if (!isCursorSteering())
		{
			return;
		}

		int centerX = client.getViewportWidth() / 2 + client.getViewportXOffset();
		int centerY = client.getViewportHeight() / 2 + client.getViewportYOffset();

		Point mouse = client.getMouseCanvasPosition();
		if (mouse == null || (mouse.getX() == -1 && mouse.getY() == -1))
		{
			// Cursor is off-canvas (reported as -1,-1) or not yet tracked.
			// Without this guard, -1,-1 reads as a huge up-left deflection
			// and the camera spins at max rate the moment the cursor
			// leaves the window with the look key held.
			return;
		}
		int dx = mouse.getX() - centerX;
		int dy = mouse.getY() - centerY;

		lastOffsetX = clamp(dx, -FULL_SPEED_PIXELS, FULL_SPEED_PIXELS);
		lastOffsetY = clamp(dy, -FULL_SPEED_PIXELS, FULL_SPEED_PIXELS);

		double yawNorm = axisNorm(dx, STILL_PIXELS, FULL_SPEED_PIXELS);
		double pitchNorm = axisNorm(dy, STILL_PIXELS, FULL_SPEED_PIXELS);

		// Natural mapping, corrected after the third in-client session:
		// cursor left of center must turn the VIEW left. Camera yaw
		// increases counterclockwise (verified, see CompassMath), so
		// looking left = yaw increasing, while cursor-left = negative dx.
		// The previous revision fed dx's sign straight into the yaw
		// delta, which turned the camera right when the cursor sat left —
		// backwards in the hand, confirmed by feel. Hence the negation.
		yawNorm = -yawNorm;

		if (config.invertLookPitch())
		{
			pitchNorm = -pitchNorm;
		}

		int sensitivity = reachLook ? config.reachSensitivity() : config.lookSensitivity();
		double maxJau14ThisTick = sensitivity / 10.0 * MAX_JAU14_PER_SECOND * deltaSeconds;

		turnYaw(yawNorm * maxJau14ThisTick);
		turnPitch(pitchNorm * maxJau14ThisTick);
	}

	private void turnYaw(double jau14)
	{
		double wanted = yawRemainder + jau14;
		int whole = (int) wanted;
		yawRemainder = wanted - whole;
		if (whole != 0)
		{
			client.setCameraYawTarget(Math.floorMod(client.getCameraYawTarget() + whole, JAU14_FULL_CIRCLE));
		}
	}

	private void turnPitch(double jau14)
	{
		double wanted = pitchRemainder + jau14;
		int whole = (int) wanted;
		pitchRemainder = wanted - whole;
		if (whole != 0)
		{
			int target = client.getCameraPitchTarget();
			int highest = Math.min(plugin.highestLook(), target);
			client.setCameraPitchTarget(clamp(target + whole, highest, MAX_PITCH_TARGET));
		}
	}

	// Response curve exponent. 1.0 was linear; 1.6 keeps full speed at
	// full deflection but gives the middle of the stick much finer
	// control (half deflection turns at ~33% rate instead of 50%), the
	// standard controller-stick ease that makes small aim corrections
	// feel deliberate instead of twitchy. Part of the "look should feel
	// more natural" pass from the second in-client session, together
	// with the default sensitivity drop from 5 to 3.
	private static final double RESPONSE_CURVE_EXPONENT = 1.6;

	private static double axisNorm(int offset, int deadzone, int maxRadius)
	{
		int magnitude = Math.abs(offset);
		if (magnitude <= deadzone)
		{
			return 0;
		}
		int span = Math.max(1, maxRadius - deadzone);
		double t = Math.min(1.0, (magnitude - deadzone) / (double) span);
		t = Math.pow(t, RESPONSE_CURVE_EXPONENT);
		return Math.copySign(t, offset);
	}

	private static int clamp(int value, int min, int max)
	{
		return Math.max(min, Math.min(max, value));
	}

	/**
	 * First-person arrow mapping, mirrored in FirstPersonMathTest
	 * testArrowKeyMapping(): left = yaw+ (CCW = view turns left),
	 * up = pitch- (toward the near-horizon floor = looking up).
	 */
	static int arrowAxis(boolean negative, boolean positive)
	{
		if (negative == positive)
		{
			return 0;
		}
		return positive ? 1 : -1;
	}

	private void driveArrows(double deltaSeconds)
	{
		int yawAxis = arrowAxis(arrowRight, arrowLeft);   // left = +yaw (look left)
		int pitchAxis = arrowAxis(arrowUp, arrowDown);    // down = +pitch (look down)

		int direction = config.arrowKeyLook() ? 1 : -1;
		turnYaw(direction * yawAxis * ARROW_YAW_JAU14_PER_SECOND * deltaSeconds);
		turnPitch(direction * pitchAxis * ARROW_PITCH_JAU14_PER_SECOND * deltaSeconds);
	}

	/** Plugin calls on deactivation so no arrow reads as still held. */
	void clearArrows()
	{
		arrowLeft = false;
		arrowRight = false;
		arrowUp = false;
		arrowDown = false;
	}

	@Override
	public void keyTyped(KeyEvent e)
	{
	}

	@Override
	public void keyPressed(KeyEvent e)
	{
		if (!plugin.isActive())
		{
			return;
		}
		switch (e.getKeyCode())
		{
			case KeyEvent.VK_LEFT: arrowLeft = true; e.consume(); break;
			case KeyEvent.VK_RIGHT: arrowRight = true; e.consume(); break;
			case KeyEvent.VK_UP: arrowUp = true; e.consume(); break;
			case KeyEvent.VK_DOWN: arrowDown = true; e.consume(); break;
			default: break;
		}
	}

	@Override
	public void keyReleased(KeyEvent e)
	{
		boolean owned = plugin.isActive();
		switch (e.getKeyCode())
		{
			case KeyEvent.VK_LEFT: arrowLeft = false; if (owned) e.consume(); break;
			case KeyEvent.VK_RIGHT: arrowRight = false; if (owned) e.consume(); break;
			case KeyEvent.VK_UP: arrowUp = false; if (owned) e.consume(); break;
			case KeyEvent.VK_DOWN: arrowDown = false; if (owned) e.consume(); break;
			default: break;
		}
	}
}
