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

	@Range(min = 512, max = 2800)
	@ConfigItem(
		keyName = "zoomCloseness",
		name = "Closeness",
		description = "How far in the orbit camera zooms. 512 is the vanilla default distance, 1034 the measured plateau knee — the engine stops honoring values past ~1200, so bigger numbers change nothing. Applies live; the camera-distance debug readout shows the effect. (Floor lowered to 512 after the sixth session: the old 896 minimum read as 'always zoomed in too far')"
	)
	default int zoomCloseness()
	{
		return 1034;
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
		description = "Toggle (default): tap the look key to enter look mode, tap again to leave — steer with the cursor and click normally, the core first-person feel. Hold: steer only while the key is held"
	)
	default LookMode lookMode()
	{
		// TOGGLE promoted to default after the sixth in-client session:
		// "moving the mouse around and clicking felt the most natural."
		return LookMode.TOGGLE;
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
		keyName = "eyeViewKey",
		name = "Eye view key",
		description = "Switches between the interactive orbit view and the true eye-level view (camera mode 1) while first-person is active. In eye view you cannot click NPCs or objects — the crosshair becomes a ring to show it. Same keybind advice as the toggle key"
	)
	default Keybind eyeViewKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "autoDropOnCombat",
		name = "Drop eye view on combat",
		description = "Leaves eye view for the clickable orbit view the moment combat starts — whether you attacked, something targeted you, or you took damage"
	)
	default boolean autoDropOnCombat()
	{
		return true;
	}

	@ConfigItem(
		keyName = "autoDropOnClick",
		name = "Drop eye view on click",
		description = "A left-click on the game scene while in eye view returns to the orbit view. That click is spent on the switch; the next one interacts normally"
	)
	default boolean autoDropOnClick()
	{
		return true;
	}

	@ConfigItem(
		keyName = "autoReturnToEye",
		name = "Return to eye view after combat",
		description = "After a combat-triggered drop, returns to eye view once the fight has been over for a few seconds. Only combat drops return automatically — leaving eye view by click or during a cutscene stays in orbit until you switch back yourself"
	)
	default boolean autoReturnToEye()
	{
		return true;
	}

	@ConfigItem(
		keyName = "orbitGuard",
		name = "Orbit camera collision",
		description = "In orbit view, when a wall sits between the camera and you for a while, slowly pulls the zoom in, then eases back — with a strict budget so it can never cycle against you. Pull-in only; see 'Indoor pitch assist' for the escalation"
	)
	default boolean orbitGuard()
	{
		return true;
	}

	@ConfigItem(
		keyName = "indoorPitchAssist",
		name = "Indoor pitch assist",
		description = "When the collision pull-in bottoms out and the view is still blocked (small rooms), gently raises the camera pitch until it clears. OFF by default — the sixth session found automatic pitch movement fights the player more than it helps. Turn on if you want the full indoor auto-correction"
	)
	default boolean indoorPitchAssist()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showOwnHitsplats",
		name = "Show own hitsplats",
		description = "Damage you take rises and fades at the bottom-center of the viewport, and the vitals card's HP bar flashes — replaces the overhead hitsplats you can't see with your own model hidden or the camera zoomed past them"
	)
	default boolean showOwnHitsplats()
	{
		return true;
	}

	@ConfigItem(
		keyName = "guardTransitionClicks",
		name = "Guard clicks after view switch",
		description = "For a fraction of a second after leaving eye view the camera is still travelling, so a click can land on the wrong thing. This absorbs scene clicks during that window (~0.4s). Passive blocking only — nothing is clicked for you, ever"
	)
	default boolean guardTransitionClicks()
	{
		return true;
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
