package com.firstpersonmovement;

import java.awt.Color;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Keybind;

@ConfigGroup("firstpersonmovement")
public interface FirstPersonMovementConfig extends Config
{
    // -------------------------------------------------------------------------
    // Sections
    // -------------------------------------------------------------------------

    @ConfigSection(
        name = "Controls",
        description = "Key bindings",
        position = 0
    )
    String controlsSection = "controls";

    @ConfigSection(
        name = "Camera",
        description = "Camera and mouselook settings",
        position = 1
    )
    String cameraSection = "camera";

    @ConfigSection(
        name = "HUD",
        description = "On-screen display settings",
        position = 2
    )
    String hudSection = "hud";

    // -------------------------------------------------------------------------
    // Controls
    // -------------------------------------------------------------------------

    @ConfigItem(
        keyName = "toggleKey",
        name = "Toggle FP Mode",
        description = "Key to enter / exit first-person mode",
        section = controlsSection,
        position = 0
    )
    default Keybind toggleKey()
    {
        return new Keybind(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK);
    }

    @ConfigItem(
        keyName = "mouseLookKey",
        name = "Toggle Mouse Look",
        description = "Key to capture / release the cursor for looking around",
        section = controlsSection,
        position = 1
    )
    default Keybind mouseLookKey()
    {
        return new Keybind(KeyEvent.VK_TAB, 0);
    }

    @ConfigItem(
        keyName = "forwardKey",
        name = "Move Forward",
        description = "Walk forward relative to camera facing direction",
        section = controlsSection,
        position = 2
    )
    default Keybind forwardKey()
    {
        return new Keybind(KeyEvent.VK_W, 0);
    }

    @ConfigItem(
        keyName = "backKey",
        name = "Move Backward",
        description = "Walk backward relative to camera facing direction",
        section = controlsSection,
        position = 3
    )
    default Keybind backKey()
    {
        return new Keybind(KeyEvent.VK_S, 0);
    }

    @ConfigItem(
        keyName = "leftKey",
        name = "Strafe Left",
        description = "Walk left relative to camera facing direction",
        section = controlsSection,
        position = 4
    )
    default Keybind leftKey()
    {
        return new Keybind(KeyEvent.VK_A, 0);
    }

    @ConfigItem(
        keyName = "rightKey",
        name = "Strafe Right",
        description = "Walk right relative to camera facing direction",
        section = controlsSection,
        position = 5
    )
    default Keybind rightKey()
    {
        return new Keybind(KeyEvent.VK_D, 0);
    }

    // -------------------------------------------------------------------------
    // Camera
    // -------------------------------------------------------------------------

    enum CameraViewMode
    {
        /** Oculus-style focal point at the player head (Zoinkwiz First Person default). */
        DETACHED,
        /** Legacy: max zoom only — still looks top-down, not true first-person. */
        TETHERED
    }

    enum BodyViewMode
    {
        /** Hide the player model — clean eye-level first-person. */
        EYES_ONLY,
        /** Show weapon/shield at the bottom of the screen (chest camera). */
        EQUIPMENT_VISIBLE
    }

    @ConfigItem(
        keyName = "cameraViewMode",
        name = "Camera View",
        description = "Detached = true first-person (same technique as the First Person plugin). "
            + "Tethered = zoom-only (crosshair + WASD, but overhead camera).",
        section = cameraSection,
        position = 0
    )
    default CameraViewMode cameraViewMode()
    {
        return CameraViewMode.DETACHED;
    }

    @ConfigItem(
        keyName = "bodyViewMode",
        name = "Body View",
        description = "Eyes only = hide your character model. Equipment visible = chest-height view showing weapon and shield.",
        section = cameraSection,
        position = 1
    )
    default BodyViewMode bodyViewMode()
    {
        return BodyViewMode.EYES_ONLY;
    }

    @ConfigItem(
        keyName = "mouseSensitivity",
        name = "Mouse Sensitivity",
        description = "How fast the camera rotates with mouse movement (1 = slow, 20 = fast)",
        section = cameraSection,
        position = 2
    )
    @Range(min = 1, max = 20)
    default int mouseSensitivity()
    {
        return 8;
    }

    @ConfigItem(
        keyName = "invertX",
        name = "Invert X Axis",
        description = "Invert horizontal mouse look (only if left/right feel backwards)",
        section = cameraSection,
        position = 3
    )
    default boolean invertX()
    {
        return false;
    }

    @ConfigItem(
        keyName = "invertY",
        name = "Invert Y Axis",
        description = "Invert vertical mouse look (push mouse forward = look down)",
        section = cameraSection,
        position = 4
    )
    default boolean invertY()
    {
        return false;
    }

    // -------------------------------------------------------------------------
    // HUD
    // -------------------------------------------------------------------------

    @ConfigItem(
        keyName = "showCrosshair",
        name = "Show Crosshair",
        description = "Display a crosshair at the center of the screen in FP mode",
        section = hudSection,
        position = 0
    )
    default boolean showCrosshair()
    {
        return true;
    }

    @ConfigItem(
        keyName = "crosshairColor",
        name = "Crosshair Color",
        description = "Color of the crosshair",
        section = hudSection,
        position = 1
    )
    default Color crosshairColor()
    {
        return Color.WHITE;
    }
}
