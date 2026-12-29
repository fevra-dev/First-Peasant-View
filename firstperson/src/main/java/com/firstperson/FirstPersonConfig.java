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
		description = "Field of view in the orbit view while Lock zoom is on: higher is narrower, lower is wider. 512 is the vanilla default. Applies live, or when you leave eye view"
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

	@Range(min = 1, max = 10)
	@ConfigItem(
		keyName = "reachSensitivity",
		name = "Sensitivity while reaching",
		description = "Turn rate while you hold the eye view key to lean out of eye view. Same scale as Look sensitivity"
	)
	default int reachSensitivity()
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

	@Range(min = 128, max = 896)
	@ConfigItem(
		keyName = "eyeZoom",
		name = "Eye view closeness",
		description = "Field of view in eye view: higher is narrower, lower is wider. Scrolling in eye view changes it too. Applies live. Leaving eye view gives back your orbit zoom"
	)
	default int eyeZoom()
	{
		return 128;
	}

	@ConfigItem(
		keyName = "glideSpeed",
		name = "Glide",
		description = "How fast the camera travels between the normal view and your eyes when you press the eye view key. Off switches at once. On the slow settings an attack takes longer, because clicks wait until the camera has arrived"
	)
	default GlideSpeed glideSpeed()
	{
		return GlideSpeed.NORMAL;
	}

	@ConfigItem(
		keyName = "glideStyle",
		name = "Glide style",
		description = "How the camera moves on the way. Smooth: starts and stops evenly. Gentle: the same, softer at both ends. Soft landing: leaves at once and slows into place. Rush: the view widens on the way, so the world rushes past"
	)
	default GlideStyle glideStyle()
	{
		return GlideStyle.SMOOTH;
	}

	@ConfigItem(
		keyName = "eyeViewKey",
		name = "Eye view key",
		description = "Switches between the interactive orbit view and the true eye-level view (camera mode 1) while first-person is active. In eye view you cannot click NPCs or objects — the crosshair becomes a ring to show it. Pick a key you never type, such as `. Number keys and space do nothing here while a dialogue is open, because they answer it"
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
		return false;
	}

	@ConfigItem(
		keyName = "autoDropOnClick",
		name = "Drop eye view on click",
		description = "A left-click on the game scene while in eye view returns to the orbit view. That click is spent on the switch; the next one interacts normally"
	)
	default boolean autoDropOnClick()
	{
		return false;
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
		description = "Slowly pulls the zoom in when something blocks the view, then eases back. OFF by default — the seventh session showed trees and fences carry sight-blocking flags too, so it fired constantly in ordinary terrain and read as random zooming. Turn on only if you prefer pull-in over seeing through walls"
	)
	default boolean orbitGuard()
	{
		return false;
	}

	@ConfigItem(
		keyName = "indoorOverhead",
		name = "Indoor overhead view",
		description = "Inside a building (under a roof), smoothly raises the camera pitch to a high view of the room, so you see your character's space without wall clipping. Hands pitch back the moment you step outside or touch the camera yourself"
	)
	default boolean indoorOverhead()
	{
		return true;
	}

	@ConfigItem(
		keyName = "arrowKeyLook",
		name = "Arrow keys: left looks left",
		description = "On: left looks left and up looks up, in both views. Off: the other way round, as in the normal game, where the arrows circle the camera around you. Works with the core Key Remapping plugin's WASD-to-arrows"
	)
	default boolean arrowKeyLook()
	{
		return true;
	}

	@Range(min = 0, max = 1207)
	@ConfigItem(
		keyName = "combatCloseness",
		name = "Combat closeness",
		description = "During combat the zoom eases smoothly to this value, then eases back a few seconds after the fight (1052 measured best against a goblin in the seventh session). 0 turns the feature off"
	)
	default int combatCloseness()
	{
		return 1052;
	}

	@ConfigItem(
		keyName = "combatClosenessAuto",
		name = "Scale combat zoom by target size",
		description = "Adjusts the combat zoom by the opponent's height — taller monsters get a farther camera so they fit in frame. The [FPV] log records each computed value for tuning"
	)
	default boolean combatClosenessAuto()
	{
		return true;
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
