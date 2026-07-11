package com.firstperson;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.Range;

@ConfigGroup("firstperson")
public interface FirstPersonConfig extends Config
{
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
		description = "Pushes zoom to the same inner limit the Camera plugin uses, while first-person is active"
	)
	default boolean lockZoom()
	{
		return true;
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
		description = "Hold this key for the cursor offset from center to steer the camera. Release and the cursor does nothing, click and walk normally. Defaults to Alt: non-printing (nothing typed into chat), unused by the game, comfortable to hold"
	)
	default Keybind lookKey()
	{
		return Keybind.ALT;
	}

	@Range(min = 1, max = 10)
	@ConfigItem(
		keyName = "lookSensitivity",
		name = "Look sensitivity",
		description = "Turn rate at full cursor deflection"
	)
	default int lookSensitivity()
	{
		return 5;
	}

	@ConfigItem(
		keyName = "lookDeadzonePixels",
		name = "Look deadzone (px)",
		description = "Cursor distance from center before the camera starts turning"
	)
	default int lookDeadzonePixels()
	{
		return 12;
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
		keyName = "showLookRadius",
		name = "Show look radius",
		description = "Draws the deadzone and max-turn circles while the look key is held"
	)
	default boolean showLookRadius()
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
