package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Container;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;
import org.junit.Before;
import org.junit.Test;

/** Drives the real look and eye classes against a scripted client. */
public class LookAndZoomFeelTest
{
	private static final int VANILLA_PITCH_FLOOR = 1024;
	private final FakeClient game = new FakeClient();
	private final Client client = game.client;
	private final Map<String, Object> settings = new HashMap<>();
	private final FirstPersonConfig config = FakeClient.proxy(FirstPersonConfig.class, (name, args) -> settings.get(name));

	private FirstPersonPlugin plugin;
	private FirstPersonLookHandler look;

	@Before
	public void setUp() throws Exception
	{
		settings.put("lookSensitivity", 10);
		settings.put("lookRadiusPixels", 240);
		settings.put("lookDeadzonePixels", 16);
		settings.put("arrowKeyLook", true);

		plugin = new FirstPersonPlugin();
		set(plugin, "active", true);
		set(plugin, "client", client);
		set(plugin, "config", config);
		set(plugin, "stateMachine", new CameraStateMachine(client));
		look = new FirstPersonLookHandler(client, plugin, config);
	}

	@Test
	public void arrowTapAfterRestDoesNotLurch() throws Exception
	{
		look.run();
		tapLeftOnce();
		Thread.sleep(300);
		look.run();
		int before = game.yawTarget;
		look.keyPressed(leftKey(KeyEvent.KEY_PRESSED));
		look.run();
		assertEquals("first frame of a tap only starts the clock", before, game.yawTarget);
		advanceFrame(20);
		look.run();
		assertTrue("the held key then turns the view left", game.yawTarget > before);
	}

	@Test
	public void justOutsideTheDeadzoneTurnsAtAnyFrameRate() throws Exception
	{
		settings.put("lookSensitivity", 3);
		for (int fps : new int[]{50, 144, 240})
		{
			look.setLookHeld(true);
			look.run();
			game.mouseX = FakeClient.CENTER_X + 26;
			int before = game.yawTarget;
			for (int frame = 0; frame < fps * 3; frame++)
			{
				advanceFrame(1000.0 / fps);
				look.run();
			}
			assertTrue("three seconds at " + fps + " fps turned " + (before - game.yawTarget), before - game.yawTarget > 30);
			look.setLookHeld(false);
		}
	}

	@Test
	public void insideTheDeadzoneStaysStill() throws Exception
	{
		look.setLookHeld(true);
		look.run();
		game.mouseX = FakeClient.CENTER_X + 15;
		int before = game.yawTarget;
		for (int frame = 0; frame < 150; frame++)
		{
			advanceFrame(20);
			look.run();
		}
		assertEquals(before, game.yawTarget);
	}

	@Test
	public void lookingUpStopsAtTheEngineLimitUnlessRelaxed() throws Exception
	{
		game.pitchTarget = VANILLA_PITCH_FLOOR;
		pushCursorToTop();
		assertEquals(VANILLA_PITCH_FLOOR, game.pitchTarget);

		settings.put("relaxPitch", true);
		pushCursorToTop();
		assertTrue("relaxed pitch looks higher, got " + game.pitchTarget, game.pitchTarget < VANILLA_PITCH_FLOOR);
	}

	@Test
	public void eyeStaysPutWhenTheEnginePinsThePitch()
	{
		EyeCameraDriver driver = new EyeCameraDriver(client);
		game.drawnPitch = 3064;
		game.pitchTarget = 3064;
		settle(driver);
		float resting = game.focalHeight;

		game.pitchTarget = 3400;
		settle(driver);
		assertEquals(resting, game.focalHeight, 0.01f);

		game.drawnPitch = 3000;
		game.pitchTarget = 3000;
		settle(driver);
		assertTrue("a real pitch change still moves the focal point", Math.abs(resting - game.focalHeight) > 1);
	}

	@Test
	public void orbitDistanceMatchesTheTables()
	{
		assertEquals(750, EyeCameraDriver.orbitDistance(1), 1);
		assertEquals(936, EyeCameraDriver.orbitDistance(400), 1);
		assertEquals(1229, EyeCameraDriver.orbitDistance(1024), 1);
		assertEquals(2669, EyeCameraDriver.orbitDistance(4096), 1);
	}

	@Test
	public void eyeSitsHalfATileBehindThePlayer()
	{
		game.yawTarget = 0;
		game.drawnPitch = 1;
		game.pitchTarget = 1;
		settle(new EyeCameraDriver(client));
		assertEquals("facing north, the camera ends south of the player", 6400 - 64,
			game.focalNorth - EyeCameraDriver.orbitDistance(1), 1);
		assertEquals(6400, game.focalEast, 1);
	}

	private void pushCursorToTop() throws Exception
	{
		look.setLookHeld(true);
		look.run();
		game.mouseX = FakeClient.CENTER_X;
		game.mouseY = 0;
		for (int frame = 0; frame < 30; frame++)
		{
			advanceFrame(20);
			look.run();
		}
		look.setLookHeld(false);
	}

	private static void settle(EyeCameraDriver driver)
	{
		for (int frame = 0; frame < 4; frame++)
		{
			driver.observe(frame * 20_000_000L);
			driver.noteTargets();
			assertTrue("no conflict stand-down", driver.frame(1));
		}
	}

	private void tapLeftOnce() throws Exception
	{
		look.keyPressed(leftKey(KeyEvent.KEY_PRESSED));
		look.run();
		advanceFrame(20);
		look.run();
		look.keyReleased(leftKey(KeyEvent.KEY_RELEASED));
	}

	private static KeyEvent leftKey(int id)
	{
		return new KeyEvent(new Container(), id, 0, 0, KeyEvent.VK_LEFT, KeyEvent.CHAR_UNDEFINED);
	}

	/** Makes the next run() see a frame of this length. */
	private void advanceFrame(double millis) throws Exception
	{
		Field last = FirstPersonLookHandler.class.getDeclaredField("lastFrameNanos");
		last.setAccessible(true);
		last.setLong(look, System.nanoTime() - (long) (millis * 1_000_000));
	}

	private static void set(Object target, String field, Object value) throws Exception
	{
		Field f = FirstPersonPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(target, value);
	}
}
