package com.firstperson;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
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

	@ConfigItem(
		keyName = "toggleKey",
		name = "Toggle key",
		description = "Hotkey to switch first-person mode on and off. Recommended: F9 or another key OSRS doesn't type into the chatbox (bare letters and numbers work, but also appear in your chat entry line)"
	)
	default Keybind toggleKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "lockZoom",
		name = "Lock zoom to closest",
		description = "Pushes zoom in to the configured closeness while first-person is active"
	)
	default boolean lockZoom()
	{
		return true;
	}

	@Range(min = 896, max = 2800)
	@ConfigItem(
		keyName = "zoomCloseness",
		name = "Closeness",
		description = "How far in first-person zooms. 1400 is the Camera plugin's proven expanded limit; higher is untested territory that gets the camera nearer the head and reduces how often walls and trees sit between the camera and your view. The camera-distance debug readout shows the effect live"
	)
	default int zoomCloseness()
	{
		return 1800;
	}

	@ConfigItem(
		keyName = "relaxPitch",
		name = "Relax pitch limit",
		description = "Allows the camera to pitch further up and down than the vanilla limit"
	)
	default boolean relaxPitch()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showTileHighlight",
		name = "Show aim tile",
		description = "Highlights the walkable tile your camera is aimed at. You still click it yourself to walk"
	)
	default boolean showTileHighlight()
	{
		return true;
	}

	@ConfigItem(
		keyName = "tileHighlightRange",
		name = "Aim tile range",
		description = "How many tiles forward to project the aim highlight before stopping"
	)
	default int tileHighlightRange()
	{
		return 5;
	}

	@ConfigItem(
		keyName = "showCrosshair",
		name = "Show crosshair",
		description = "Draws a small center-screen dot"
	)
	default boolean showCrosshair()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showCompassStrip",
		name = "Show compass strip",
		description = "Heading tape at the top of the screen: a fixed center caret marks where the camera points, cardinal letters slide under it as you turn. Display only"
	)
	default boolean showCompassStrip()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showCompassEntities",
		name = "Show nearby on compass",
		description = "Marks nearby actors on the compass strip by direction: other players white, attackable NPCs red, everything else yellow. Range-capped at 25 tiles. Display only, reads the same actor list every minimap already shows"
	)
	default boolean showCompassEntities()
	{
		return true;
	}

	@ConfigItem(
		keyName = "lookKey",
		name = "Hold to look",
		description = "Hold this key for the cursor offset from center to steer the camera. Release and the cursor does nothing, click and walk normally. Pick a comfortable key near your movement hand (2 or C work well; bare keys also type into the chat entry line, harmless but visible). Avoid Alt — RuneLite uses Alt-drag to move overlays like the vitals card"
	)
	default Keybind lookKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "lookMode",
		name = "Look mode",
		description = "Hold: steer only while the look key is held. Toggle: tap the look key to enter look mode, tap again to leave — no held key needed"
	)
	default LookMode lookMode()
	{
		return LookMode.HOLD;
	}

	@Range(min = 1, max = 10)
	@ConfigItem(
		keyName = "lookSensitivity",
		name = "Look sensitivity",
		description = "Turn rate at full cursor deflection. Default 3 (~54°/sec at full deflection), with a response curve that keeps small corrections fine"
	)
	default int lookSensitivity()
	{
		return 3;
	}

	@ConfigItem(
		keyName = "lookDeadzonePixels",
		name = "Look deadzone (px)",
		description = "Cursor distance from center before the camera starts turning"
	)
	default int lookDeadzonePixels()
	{
		return 16;
	}

	@ConfigItem(
		keyName = "lookRadiusPixels",
		name = "Look radius (px)",
		description = "Cursor distance from center for maximum turn rate"
	)
	default int lookRadiusPixels()
	{
		return 220;
	}

	@ConfigItem(
		keyName = "invertLookPitch",
		name = "Invert look pitch",
		description = "Flips up/down"
	)
	default boolean invertLookPitch()
	{
		return false;
	}

	@ConfigItem(
		keyName = "invertLookYaw",
		name = "Invert look yaw",
		description = "Flips left/right. Default off: cursor left of center looks left"
	)
	default boolean invertLookYaw()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showLookRadius",
		name = "Show look radius",
		description = "Draws the deadzone and max-turn circles while the look key is held"
	)
	default boolean showLookRadius()
	{
		return true;
	}

	@ConfigItem(
		keyName = "faceOpponent",
		name = "Face opponent on attack",
		description = "When combat starts, turns the camera to face your opponent — the same gesture as the compass snapping north, so fights open oriented. One turn per engagement; you keep full camera control after"
	)
	default boolean faceOpponent()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showActionLabel",
		name = "Show action label",
		description = "Quiet label near the cursor naming what a left-click would do (e.g. 'Chop down Tree'). Hidden for plain walking, while the menu is open, and while steering with hold-to-look. Overlaps with the core Tooltips plugin — run one, not both"
	)
	default boolean showActionLabel()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showVitalsCard",
		name = "Show vitals card",
		description = "Quiet card top-left: your hitpoints, prayer, and combat level, plus your opponent's name, level, and health while in combat. Reads only what the game already shows elsewhere"
	)
	default boolean showVitalsCard()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showCameraDistanceDebug",
		name = "Show camera distance debug",
		description = "Live readout of camera-to-eye distance against 117HD's near-plane constant. Diagnostic, not a player-facing feature"
	)
	default boolean showCameraDistanceDebug()
	{
		return false;
	}

	@ConfigItem(
		keyName = "hideOwnModel",
		name = "Hide own model",
		description = "Hides your own player model and overhead elements while first-person is active. Same real mechanism as Entity Hider's 'hide local player', doesn't affect clicking, walking, or collision, purely visual. Off by default since it's a bigger visual change than the other options"
	)
	default boolean hideOwnModel()
	{
		return false;
	}
}
