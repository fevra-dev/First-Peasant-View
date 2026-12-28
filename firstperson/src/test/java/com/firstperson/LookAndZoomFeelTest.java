package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Container;
import java.awt.event.KeyEvent;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.VarClientID;
import net.runelite.client.callback.ClientThread;
import org.junit.Before;
import org.junit.Test;

/** Drives the real look, eye and zoom classes against a scripted client. */
public class LookAndZoomFeelTest
{
	private static final int VANILLA_PITCH_FLOOR = 1024;
	private static final int CENTER_X = 400;
	private static final int CENTER_Y = 300;

	private final Map<Integer, Integer> varcs = new HashMap<>();
	private final Map<String, Object> settings = new HashMap<>();
	private int zoom;
	private int yawTarget = 8000;
	private int pitchTarget = 2000;
	private int pitchActual = 2000;
	private int mouseX = CENTER_X;
	private int mouseY = CENTER_Y;
	private float focalEast;
	private float focalHeight;
	private float focalNorth;

	private final Player player = proxy(Player.class, (name, args) ->
		name.equals("getLocalLocation") ? new LocalPoint(6400, 6400, -1) : null);
	private final WorldView worldView = proxy(WorldView.class, (name, args) ->
		name.equals("getTileHeights") ? new int[4][105][105]
			: name.equals("getTileSettings") ? new byte[4][105][105]
			: name.equals("getSizeX") || name.equals("getSizeY") ? (Object) 104 : null);

	private final Client client = proxy(Client.class, (name, args) ->
	{
		switch (name)
		{
			case "getVarcIntValue": return varcs.getOrDefault((Integer) args[0], 0);
			case "setVarcIntValue": varcs.put((Integer) args[0], (Integer) args[1]); return null;
			case "runScript":
				zoom = Math.min((Integer) ((Object[]) args[0])[1], varcs.get(VarClientID.CAMERA_ZOOM_SMALL_MAX));
				varcs.put(VarClientID.CAMERA_ZOOM_SMALL, zoom);
				varcs.put(VarClientID.CAMERA_ZOOM_BIG, zoom);
				return null;
			case "isClientThread": return true;
			case "getCameraYaw": case "getCameraYawTarget": return yawTarget;
			case "setCameraYawTarget": yawTarget = (Integer) args[0]; return null;
			case "getCameraPitch": return pitchActual;
			case "getCameraPitchTarget": return pitchTarget;
			case "setCameraPitchTarget": pitchTarget = (Integer) args[0]; return null;
			case "getViewportWidth": return CENTER_X * 2;
			case "getViewportHeight": return CENTER_Y * 2;
			case "getMouseCanvasPosition": return new Point(mouseX, mouseY);
			case "getLocalPlayer": return player;
			case "getTopLevelWorldView": case "getWorldView": return worldView;
			case "setCameraFocalPointY": focalHeight = (Float) args[0]; return null;
			case "getCameraFocalPointY": return focalHeight;
			case "setCameraFocalPointX": focalEast = (Float) args[0]; return null;
			case "getCameraFocalPointX": return focalEast;
			case "setCameraFocalPointZ": focalNorth = (Float) args[0]; return null;
			case "getCameraFocalPointZ": return focalNorth;
			default: return null;
		}
	});
	private final FirstPersonConfig config = proxy(FirstPersonConfig.class, (name, args) -> settings.get(name));

	private FirstPersonPlugin plugin;
	private FirstPersonLookHandler look;

	@Before
	public void setUp() throws Exception
	{
		settings.put("lookSensitivity", 10);
		settings.put("lookRadiusPixels", 240);
		settings.put("lookDeadzonePixels", 16);
		settings.put("arrowKeyLook", true);
		settings.put("zoomCloseness", 600);
		settings.put("eyeZoom", 235);

		plugin = new FirstPersonPlugin();
		set(plugin, "active", true);
		set(plugin, "client", client);
		set(plugin, "config", config);
		set(plugin, "clientThread", construct(ClientThread.class));
		set(plugin, "eyeDriver", new EyeCameraDriver(client));
		set(plugin, "autoWriter", new AutoCameraWriter(client));
		set(plugin, "orbitGuard", construct(OrbitGuard.class));
		look = new FirstPersonLookHandler(client, plugin, config);
	}

	@Test
	public void arrowTapAfterRestDoesNotLurch() throws Exception
	{
		look.run();
		tapLeftOnce();
		Thread.sleep(300);
		look.run();
		int before = yawTarget;
		look.keyPressed(leftKey(KeyEvent.KEY_PRESSED));
		look.run();
		assertEquals("first frame of a tap only starts the clock", before, yawTarget);
		advanceFrame(20);
		look.run();
		assertTrue("the held key then turns the view left", yawTarget > before);
	}

	@Test
	public void justOutsideTheDeadzoneTurnsAtAnyFrameRate() throws Exception
	{
		settings.put("lookSensitivity", 3);
		for (int fps : new int[]{50, 144, 240})
		{
			look.setLookHeld(true);
			look.run();
			mouseX = CENTER_X + 26;
			int before = yawTarget;
			for (int frame = 0; frame < fps * 3; frame++)
			{
				advanceFrame(1000.0 / fps);
				look.run();
			}
			assertTrue("three seconds at " + fps + " fps turned " + (before - yawTarget), before - yawTarget > 30);
			look.setLookHeld(false);
		}
	}

	@Test
	public void insideTheDeadzoneStaysStill() throws Exception
	{
		look.setLookHeld(true);
		look.run();
		mouseX = CENTER_X + 15;
		int before = yawTarget;
		for (int frame = 0; frame < 150; frame++)
		{
			advanceFrame(20);
			look.run();
		}
		assertEquals(before, yawTarget);
	}

	@Test
	public void lookingUpStopsAtTheEngineLimitUnlessRelaxed() throws Exception
	{
		pitchTarget = VANILLA_PITCH_FLOOR;
		pushCursorToTop();
		assertEquals(VANILLA_PITCH_FLOOR, pitchTarget);

		settings.put("relaxPitch", true);
		pushCursorToTop();
		assertTrue("relaxed pitch looks higher, got " + pitchTarget, pitchTarget < VANILLA_PITCH_FLOOR);
	}

	@Test
	public void eyeStaysPutWhenTheEnginePinsThePitch()
	{
		EyeCameraDriver driver = new EyeCameraDriver(client);
		pitchActual = 3064;
		pitchTarget = 3064;
		settle(driver);
		float resting = focalHeight;

		pitchTarget = 3400;
		settle(driver);
		assertEquals(resting, focalHeight, 0.01f);

		pitchActual = 3000;
		pitchTarget = 3000;
		settle(driver);
		assertTrue("a real pitch change still moves the focal point", Math.abs(resting - focalHeight) > 1);
	}

	@Test
	public void leavingEyeViewGivesBackThePlayersOwnZoom() throws Exception
	{
		settings.put("lockZoom", false);
		orbitZoomedTo(700, 896);
		call("onEnteredEye");
		assertEquals(235, zoom);
		leaveEye();
		assertEquals(700, zoom);
		assertEquals(896, (int) varcs.get(VarClientID.CAMERA_ZOOM_SMALL_MAX));
		assertEquals(896, (int) varcs.get(VarClientID.CAMERA_ZOOM_BIG_MAX));
	}

	@Test
	public void leavingEyeViewKeepsLockedZoom() throws Exception
	{
		settings.put("lockZoom", true);
		orbitZoomedTo(600, 600);
		call("onEnteredEye");
		leaveEye();
		assertEquals(600, zoom);
	}

	private void pushCursorToTop() throws Exception
	{
		look.setLookHeld(true);
		look.run();
		mouseX = CENTER_X;
		mouseY = 0;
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
			assertTrue("no conflict stand-down", driver.frame());
		}
	}

	private void orbitZoomedTo(int value, int innerLimit)
	{
		varcs.put(VarClientID.CAMERA_ZOOM_SMALL_MAX, innerLimit);
		varcs.put(VarClientID.CAMERA_ZOOM_BIG_MAX, innerLimit);
		varcs.put(VarClientID.CAMERA_ZOOM_SMALL, value);
		varcs.put(VarClientID.CAMERA_ZOOM_BIG, value);
		zoom = value;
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

	private void leaveEye() throws Exception
	{
		Method drop = FirstPersonPlugin.class.getDeclaredMethod("onDroppedFromEye", boolean.class);
		drop.setAccessible(true);
		drop.invoke(plugin, false);
	}

	private void call(String method) throws Exception
	{
		Method m = FirstPersonPlugin.class.getDeclaredMethod(method);
		m.setAccessible(true);
		m.invoke(plugin);
	}

	private static void set(Object target, String field, Object value) throws Exception
	{
		Field f = FirstPersonPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(target, value);
	}

	private <T> T construct(Class<T> type) throws Exception
	{
		Constructor<?> constructor = type.getDeclaredConstructors()[0];
		constructor.setAccessible(true);
		Object[] args = new Object[constructor.getParameterCount()];
		for (int i = 0; i < args.length; i++)
		{
			Class<?> p = constructor.getParameterTypes()[i];
			args[i] = p == Client.class ? client : p == FirstPersonConfig.class ? config : null;
		}
		T made = type.cast(constructor.newInstance(args));
		for (Field f : type.getDeclaredFields())
		{
			if (f.getType() == Client.class)
			{
				f.setAccessible(true);
				f.set(made, client);
			}
		}
		return made;
	}

	private interface Answers
	{
		Object answer(String method, Object[] args);
	}

	private static <T> T proxy(Class<T> type, Answers answers)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) ->
		{
			if (method.getName().equals("equals"))
			{
				return self == args[0];
			}
			if (method.getName().equals("hashCode"))
			{
				return System.identityHashCode(self);
			}
			Object value = answers.answer(method.getName(), args);
			return value != null ? value : zeroOf(method.getReturnType());
		}));
	}

	private static Object zeroOf(Class<?> type)
	{
		if (type == boolean.class) return false;
		if (type == int.class) return 0;
		if (type == long.class) return 0L;
		if (type == float.class) return 0f;
		if (type == double.class) return 0d;
		if (type == byte.class) return (byte) 0;
		if (type == short.class) return (short) 0;
		if (type == char.class) return (char) 0;
		return null;
	}
}
