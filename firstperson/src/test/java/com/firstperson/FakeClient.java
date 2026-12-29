package com.firstperson;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameState;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.widgets.Widget;

/** A scripted client: tests set what the engine reports and read back what the plugin wrote. */
class FakeClient
{
	static final int CENTER_X = 400;
	static final int CENTER_Y = 300;

	final Map<Integer, Integer> varcs = new HashMap<>();
	final Map<Integer, Integer> varbits = new HashMap<>();
	int zoom;
	int yawTarget = 8000;
	int drawnYaw = -1;
	int pitchTarget = 2000;
	int drawnPitch = 2000;
	double pitchFloor = 1;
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
	boolean underRoof;
	String chatLine = "";
	boolean inputFieldFocused;
	final Map<Integer, Widget> widgets = new HashMap<>(Map.of(
		InterfaceID.Chatbox.UNIVERSE, visibleWidget(),
		InterfaceID.Chatbox.MES_LAYER_HIDE, visibleWidget(),
		InterfaceID.Chatbox.CHATDISPLAY, visibleWidget()));
	final List<NPC> people = new ArrayList<>();
	private String failing;

	final Player player = proxy(Player.class, (name, args) ->
	{
		switch (name)
		{
			case "getLocalLocation": return new LocalPoint(6400, 6400, -1);
			case "getWorldLocation": return new WorldPoint(3200, 3200, 0);
			case "getInteracting": return opponent;
			case "getWorldView": return worldViewOfPlayer();
			default: return null;
		}
	});

	private final Scene scene = proxy(Scene.class, (name, args) -> name.equals("getExtendedTileSettings") ? tileSettings() : null);

	private byte[][][] tileSettings()
	{
		byte[][][] settings = new byte[4][Constants.EXTENDED_SCENE_SIZE][Constants.EXTENDED_SCENE_SIZE];
		if (underRoof)
		{
			for (byte[] column : settings[0])
			{
				Arrays.fill(column, (byte) Constants.TILE_FLAG_UNDER_ROOF);
			}
		}
		return settings;
	}

	private final WorldView worldView = proxy(WorldView.class, (name, args) ->
	{
		switch (name)
		{
			case "getTileHeights": return new int[4][105][105];
			case "getTileSettings": return new byte[4][105][105];
			case "getSizeX": case "getSizeY": return 104;
			case "isTopLevel": return true;
			case "getScene": return scene;
			case "npcs": return proxy(IndexedObjectSet.class, (method, none) -> method.equals("iterator") ? people.iterator() : null);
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
			case "getVarbitValue": return varbits.getOrDefault((Integer) args[0], 0);
			case "setVarcIntValue": varcs.put((Integer) args[0], (Integer) args[1]); return null;
			case "runScript":
				zoomTo((Integer) ((Object[]) args[0])[1]);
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
			case "getScale": return (int) Math.round(472 * Math.exp(Glide.LOG_SCALE_PER_ZOOM * (zoom - 128)));
			case "getMenu": return proxy(Menu.class, (menuName, menuArgs) -> new MenuEntry[0]);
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

	/** Someone standing this far from the player. North is yaw 0 and west is 4096. */
	NPC npcAt(int east, int north, Actor target)
	{
		return proxy(NPC.class, (name, args) ->
		{
			switch (name)
			{
				case "getLocalLocation": return new LocalPoint(6400 + east, 6400 + north, -1);
				case "getInteracting": return target;
				case "getLogicalHeight": return 240;
				default: return null;
			}
		});
	}

	/** Someone who can be clicked and talked to, and who can move, change or attack while a test runs. */
	class Person
	{
		int id = 7;
		int shownId = 7;
		int east;
		int north;
		int height = 196;
		int combatLevel;
		Actor target;

		final NPC npc = proxy(NPC.class, (name, args) ->
		{
			switch (name)
			{
				case "getLocalLocation": return new LocalPoint(6400 + east, 6400 + north, -1);
				case "getId": return shownId;
				case "getComposition": return proxy(NPCComposition.class, (field, none) -> field.equals("getId") ? id : null);
				case "getLogicalHeight": return height;
				case "getCombatLevel": return combatLevel;
				case "getInteracting": return target;
				default: return null;
			}
		});

		Person(int east, int north)
		{
			this.east = east;
			this.north = north;
			people.add(npc);
		}
	}

	/** What the scroll wheel and the game's own zoom script do: move the zoom, up to its limit. */
	void zoomTo(int wanted)
	{
		zoom = Math.min(wanted, varcs.get(VarClientID.CAMERA_ZOOM_SMALL_MAX));
		varcs.put(VarClientID.CAMERA_ZOOM_SMALL, zoom);
		varcs.put(VarClientID.CAMERA_ZOOM_BIG, zoom);
	}

	void setZoomLimit(int limit)
	{
		varcs.put(VarClientID.CAMERA_ZOOM_SMALL_MAX, limit);
		varcs.put(VarClientID.CAMERA_ZOOM_BIG_MAX, limit);
	}

	/** One 20 ms client tick of the engine lowering its own pitch limit, as measured: see PitchFloor. */
	void tick()
	{
		pitchFloor = 1 + (pitchFloor - 1) * 79 / 80;
	}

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

	static MenuEntry menuEntry(MenuAction action, NPC npc)
	{
		return proxy(MenuEntry.class, (name, args) -> name.equals("getType") ? action : name.equals("getNpc") ? npc : null);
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
