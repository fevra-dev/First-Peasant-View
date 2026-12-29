package com.firstperson;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.Range;

@ConfigGroup("firstperson")
public interface FirstPersonConfig extends Config
{
	enum LookMode
	{
		HOLD,
		TOGGLE
	}

	enum CombatView
	{
		STAY,
		LEAVE,
		RETURN
	}

	enum DamageLook
	{
		OFF,
		ENSO,
		RIPPLE,
		SEAL,
		DOT,
		LINE,
		SPLAT,
		NUMBER
	}

	enum DamagePosition
	{
		CENTER,
		BELOW,
		BOTTOM
	}

	@ConfigSection(
		name = "Keys",
		description = "The three keys that do everything",
		position = 0
	)
	String keys = "keys";

	@ConfigItem(
		keyName = "toggleKey",
		name = "First person",
		description = "Turns first person on and off",
		section = keys,
		position = 0
	)
	default Keybind toggleKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "eyeViewKey",
		name = "Eye view",
		description = "Hold: lean out to click, let go to return. Tap: stay out.<br>Pick a key you never type, such as `",
		section = keys,
		position = 1
	)
	default Keybind eyeViewKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "lookKey",
		name = "Look around",
		description = "The cursor turns the camera. Avoid Alt, which moves overlays",
		section = keys,
		position = 2
	)
	default Keybind lookKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "lookMode",
		name = "Hold or toggle",
		description = "Hold: looks while you hold it. Toggle: press once to start, again to stop",
		section = keys,
		position = 3
	)
	default LookMode lookMode()
	{
		return LookMode.HOLD;
	}

	@ConfigSection(
		name = "Eye view",
		description = "Seeing through your own eyes. You can walk, but not click on anyone",
		position = 1
	)
	String eyeView = "eyeView";

	@Range(min = 128, max = 896)
	@ConfigItem(
		keyName = "eyeZoom",
		name = "Zoom",
		description = "Higher is closer. Scrolling in eye view changes it too",
		section = eyeView,
		position = 0
	)
	default int eyeZoom()
	{
		return 250;
	}

	@ConfigItem(
		keyName = "glide",
		name = "Glide between views",
		description = "The camera travels to your eyes and back. Off: it jumps",
		section = eyeView,
		position = 1
	)
	default boolean glide()
	{
		return true;
	}

	@ConfigItem(
		keyName = "dialogueCloseUp",
		name = "Close-up in dialogues",
		description = "Turns to whoever you talk to and moves in, until you are done",
		section = eyeView,
		position = 2
	)
	default boolean dialogueCloseUp()
	{
		return true;
	}

	@Range(min = -CloseUp.MOST_CLOSENESS, max = CloseUp.MOST_CLOSENESS)
	@ConfigItem(
		keyName = "dialogueCloseness",
		name = "Dialogue closeness",
		description = "Above 0 is closer, below is wider. Scrolling in a dialogue sets it too",
		section = eyeView,
		position = 3
	)
	default int dialogueCloseness()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "autoDropOnClick",
		name = "Leave on click",
		description = "Clicking the scene leaves eye view. The next click acts",
		section = eyeView,
		position = 4
	)
	default boolean autoDropOnClick()
	{
		return false;
	}

	@ConfigItem(
		keyName = "clickToWalkInEyeView",
		name = "Click to walk",
		description = "Clicking the ground in eye view walks there",
		section = eyeView,
		position = 5
	)
	default boolean clickToWalkInEyeView()
	{
		return true;
	}

	@ConfigSection(
		name = "Looking around",
		description = "How the camera follows your hand",
		position = 2
	)
	String looking = "looking";

	@Range(min = 1, max = 10)
	@ConfigItem(
		keyName = "lookSensitivity",
		name = "Look speed",
		description = "With the look around key",
		section = looking,
		position = 0
	)
	default int lookSensitivity()
	{
		return 10;
	}

	@Range(min = 1, max = 10)
	@ConfigItem(
		keyName = "reachSensitivity",
		name = "Lean-out speed",
		description = "The same, while you hold the eye view key",
		section = looking,
		position = 1
	)
	default int reachSensitivity()
	{
		return 1;
	}

	@ConfigItem(
		keyName = "invertLookPitch",
		name = "Invert up and down",
		description = "Moving the cursor up looks down",
		section = looking,
		position = 2
	)
	default boolean invertLookPitch()
	{
		return false;
	}

	@ConfigItem(
		keyName = "arrowKeyLook",
		name = "Arrow left looks left",
		description = "Off: the arrow keys turn the other way, as in the normal game",
		section = looking,
		position = 3
	)
	default boolean arrowKeyLook()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showLookRadius",
		name = "Show steering guide",
		description = "Draws where turning starts and where it is fastest",
		section = looking,
		position = 4
	)
	default boolean showLookRadius()
	{
		return false;
	}

	@ConfigSection(
		name = "Normal view",
		description = "The camera you click with",
		position = 3
	)
	String normalView = "normalView";

	@ConfigItem(
		keyName = "lockZoom",
		name = "Lock zoom",
		description = "Keeps the zoom at the value below. Off: scroll as usual",
		section = normalView,
		position = 0
	)
	default boolean lockZoom()
	{
		return false;
	}

	@Range(min = 512, max = 2800)
	@ConfigItem(
		keyName = "zoomCloseness",
		name = "Locked zoom",
		description = "Higher is closer. 512 is the normal game",
		section = normalView,
		position = 1
	)
	default int zoomCloseness()
	{
		return 600;
	}

	@ConfigItem(
		keyName = "relaxPitch",
		name = "Wider tilt range",
		description = "Look further up and down than the game allows",
		section = normalView,
		position = 2
	)
	default boolean relaxPitch()
	{
		return true;
	}

	@ConfigItem(
		keyName = "indoorOverhead",
		name = "Look down indoors",
		description = "Raises the camera under a roof, and lets go when you step out",
		section = normalView,
		position = 3
	)
	default boolean indoorOverhead()
	{
		return false;
	}

	@ConfigSection(
		name = "Combat",
		description = "What the camera does in a fight",
		position = 4
	)
	String combat = "combat";

	@ConfigItem(
		keyName = "combatView",
		name = "In eye view",
		description = "Stay: nothing changes. Leave: go to the normal view.<br>Return: leave, and come back after the fight",
		section = combat,
		position = 0
	)
	default CombatView combatView()
	{
		return CombatView.STAY;
	}

	@ConfigItem(
		keyName = "faceOpponent",
		name = "Turn to opponent",
		description = "Turns the normal view to whoever you attack",
		section = combat,
		position = 1
	)
	default boolean faceOpponent()
	{
		return true;
	}

	@Range(min = 0, max = 1207)
	@ConfigItem(
		keyName = "combatCloseness",
		name = "Zoom",
		description = "Eases the normal view to this zoom in a fight. 0: off",
		section = combat,
		position = 2
	)
	default int combatCloseness()
	{
		return 1155;
	}

	@ConfigItem(
		keyName = "combatClosenessAuto",
		name = "Fit opponent in view",
		description = "Zooms out further for tall opponents",
		section = combat,
		position = 3
	)
	default boolean combatClosenessAuto()
	{
		return true;
	}

	@ConfigSection(
		name = "On screen",
		description = "What is drawn over the game, and what is not",
		position = 5
	)
	String onScreen = "onScreen";

	@ConfigItem(
		keyName = "showCrosshair",
		name = "Crosshair",
		description = "A dot in the middle, a ring in eye view",
		section = onScreen,
		position = 0
	)
	default boolean showCrosshair()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showActionLabel",
		name = "Action label",
		description = "Names what a click would do. Turn it off if you use Tooltips",
		section = onScreen,
		position = 1
	)
	default boolean showActionLabel()
	{
		return true;
	}

	@ConfigItem(
		keyName = "damageLook",
		name = "Damage taken",
		description = "How you see the hits you take. Red is damage, blue is a block",
		section = onScreen,
		position = 2
	)
	default DamageLook damageLook()
	{
		return DamageLook.ENSO;
	}

	@ConfigItem(
		keyName = "damagePosition",
		name = "Damage position",
		description = "Center: on the crosshair. Below: just under it.<br>Bottom: at the bottom of the screen",
		section = onScreen,
		position = 3
	)
	default DamagePosition damagePosition()
	{
		return DamagePosition.CENTER;
	}

	@ConfigItem(
		keyName = "hideOwnModel",
		name = "Hide your character",
		description = "Only on your screen. Always hidden in eye view",
		section = onScreen,
		position = 4
	)
	default boolean hideOwnModel()
	{
		return false;
	}

	@ConfigSection(
		name = "Advanced",
		description = "Rarely needed",
		position = 6,
		closedByDefault = true
	)
	String advanced = "advanced";

	@ConfigItem(
		keyName = "showCameraDistanceDebug",
		name = "Camera readout",
		description = "Measurements, for reporting a problem",
		section = advanced,
		position = 0
	)
	default boolean showCameraDistanceDebug()
	{
		return false;
	}
}
