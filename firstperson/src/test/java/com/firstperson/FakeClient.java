package com.firstperson;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.widgets.Widget;

/** A scripted client: tests set what the engine reports and read back what the plugin wrote. */
class FakeClient
{
	static final int CENTER_X = 400;
	static final int CENTER_Y = 300;

	final Map<Integer, Integer> varcs = new HashMap<>();
	int zoom;
	int yawTarget = 8000;
	int drawnYaw = -1;
	int pitchTarget = 2000;
	int drawnPitch = 2000;
	int mouseX = CENTER_X;
	int mouseY = CENTER_Y;
	float focalEast;
	float focalHeight;
	float focalNorth;
	int cameraMode;
	boolean pitchRelaxed;
	Actor opponent;
	GameState gameState = GameState.LOGGED_IN;
	boolean aboard;
	String chatLine = "";
	boolean inputFieldFocused;
	final Map<Integer, Widget> widgets = new HashMap<>(Map.of(
		InterfaceID.Chatbox.UNIVERSE, visibleWidget(),
		InterfaceID.Chatbox.MES_LAYER_HIDE, visibleWidget(),
		InterfaceID.Chatbox.CHATDISPLAY, visibleWidget()));
	private String failing;

	final Player player = proxy(Player.class, (name, args) ->
	{
		switch (name)
		{
			case "getLocalLocation": return new LocalPoint(6400, 6400, -1);
			case "getInteracting": return opponent;
			case "getWorldView": return worldViewOfPlayer();
			default: return null;
		}
	});

	private final WorldView worldView = proxy(WorldView.class, (name, args) ->
	{
		switch (name)
		{
			case "getTileHeights": return new int[4][105][105];
			case "getTileSettings": return new byte[4][105][105];
			case "getSizeX": case "getSizeY": return 104;
			case "isTopLevel": return true;
			default: return null;
		}
	});

	private final WorldView boat = proxy(WorldView.class, (name, args) -> null);

	private WorldView worldViewOfPlayer()
	{
		return aboard ? boat : worldView;
	}

	final Client client = proxy(Client.class, (name, args) ->
	{
		failIfAsked(name);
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
			case "getCameraMode": return cameraMode;
			case "setCameraMode": cameraMode = (Integer) args[0]; return null;
			case "getCameraYaw": return drawnYaw < 0 ? yawTarget : drawnYaw;
			case "getCameraYawTarget": return yawTarget;
			case "setCameraYawTarget": yawTarget = (Integer) args[0]; return null;
			case "getCameraPitch": return drawnPitch;
			case "getCameraPitchTarget": return pitchTarget;
			case "setCameraPitchTarget": pitchTarget = (Integer) args[0]; return null;
			case "setCameraPitchRelaxerEnabled": pitchRelaxed = (Boolean) args[0]; return null;
			case "getGameState": return gameState;
			case "getWidget": return args.length == 1 ? widgets.get(args[0]) : null;
			case "getVarcStrValue": return (Integer) args[0] == VarClientID.CHATINPUT ? chatLine : "";
			case "getFocusedInputFieldWidget": return inputFieldFocused ? visibleWidget() : null;
			case "getViewportWidth": return CENTER_X * 2;
			case "getViewportHeight": return CENTER_Y * 2;
			case "getMouseCanvasPosition": return new Point(mouseX, mouseY);
			case "getLocalPlayer": return player;
			case "getTopLevelWorldView": case "getWorldView": return worldView;
			case "setCameraFocalPointX": focalEast = (Float) args[0]; return null;
			case "getCameraFocalPointX": return focalEast;
			case "setCameraFocalPointY": focalHeight = (Float) args[0]; return null;
			case "getCameraFocalPointY": return focalHeight;
			case "setCameraFocalPointZ": focalNorth = (Float) args[0]; return null;
			case "getCameraFocalPointZ": return focalNorth;
			default: return null;
		}
	});

	void failNext(String method)
	{
		failing = method;
	}

	private void failIfAsked(String method)
	{
		if (method.equals(failing))
		{
			failing = null;
			throw new IllegalStateException("scripted failure in " + method);
		}
	}

	static Widget visibleWidget()
	{
		return proxy(Widget.class, (name, args) -> name.equals("getOnKeyListener") ? new Object[0] : null);
	}

	static Widget hiddenWidget()
	{
		return proxy(Widget.class, (name, args) -> name.equals("isSelfHidden") ? true : null);
	}

	interface Answers
	{
		Object answer(String method, Object[] args);
	}

	static <T> T proxy(Class<T> type, Answers answers)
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
