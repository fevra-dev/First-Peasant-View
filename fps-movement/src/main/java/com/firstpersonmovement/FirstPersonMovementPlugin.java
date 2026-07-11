package com.firstpersonmovement;

import com.firstpersonmovement.camera.DetachedCameraHandler;
import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ScriptID;
import net.runelite.api.events.FocusChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.events.ConfigChanged;
import net.runelite.api.gameval.VarClientID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;

@Slf4j
@PluginDescriptor(
    name = "FPS Movement",
    description = "True first-person camera with WASD movement and mouselook",
    tags = {"first", "person", "fps", "wasd", "mouselook", "camera", "movement"}
)
public class FirstPersonMovementPlugin extends Plugin
{
    /** Max zoom-in for tethered mode and to reduce seeing your own model in detached mode. */
    static final int ZOOM_FP = 128;

    /** Oculus / detached camera mode — required for true first-person (see Zoinkwiz FirstPerson). */
    private static final int CAMERA_MODE_DETACHED = 1;
    private static final int CAMERA_MODE_TETHERED = 0;

    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private FirstPersonMovementConfig config;
    @Inject private KeyManager keyManager;
    @Inject private OverlayManager overlayManager;
    @Inject private DrawManager drawManager;
    @Inject private CrosshairOverlay crosshairOverlay;
    @Inject private WasdMovementHandler wasdMovementHandler;
    @Inject private MouseLookHandler mouseLookHandler;
    @Inject private DetachedCameraHandler detachedCameraHandler;
    @Inject private PlayerBodyViewHandler playerBodyViewHandler;

    @Getter
    private boolean fpModeActive = false;

    private int savedZoom = 640;

    private final Runnable detachedCameraFrame = () -> {
        if (!fpModeActive || config.cameraViewMode() != FirstPersonMovementConfig.CameraViewMode.DETACHED)
        {
            return;
        }
        if (client.getCameraMode() != CAMERA_MODE_DETACHED)
        {
            client.setCameraMode(CAMERA_MODE_DETACHED);
        }
        detachedCameraHandler.update();
        playerBodyViewHandler.applyBodyView();
    };

    @Override
    protected void startUp()
    {
        keyManager.registerKeyListener(fpToggleListener);
        keyManager.registerKeyListener(wasdMovementHandler);
        keyManager.registerKeyListener(mouseLookHandler.getToggleListener());
        log.debug("FPS Movement started");
    }

    @Override
    protected void shutDown()
    {
        keyManager.unregisterKeyListener(fpToggleListener);
        keyManager.unregisterKeyListener(wasdMovementHandler);
        keyManager.unregisterKeyListener(mouseLookHandler.getToggleListener());

        if (fpModeActive)
        {
            disableFpMode();
        }
        log.debug("FPS Movement stopped");
    }

    private final HotkeyListener fpToggleListener = new HotkeyListener(() -> config.toggleKey())
    {
        @Override
        public void hotkeyPressed()
        {
            clientThread.invoke(() -> {
                if (fpModeActive)
                {
                    disableFpMode();
                }
                else
                {
                    enableFpMode();
                }
            });
        }
    };

    private void enableFpMode()
    {
        savedZoom = client.getVarcIntValue(VarClientID.CAMERA_ZOOM_BIG);
        client.runScript(ScriptID.CAMERA_DO_ZOOM, ZOOM_FP, ZOOM_FP);
        client.setCameraPitchRelaxerEnabled(true);
        fpModeActive = true;
        wasdMovementHandler.setMovementEnabled(true);

        if (config.cameraViewMode() == FirstPersonMovementConfig.CameraViewMode.DETACHED)
        {
            client.setCameraMode(CAMERA_MODE_DETACHED);
            drawManager.registerEveryFrameListener(detachedCameraFrame);
        }

        playerBodyViewHandler.captureModelHeight();
        playerBodyViewHandler.enable();

        overlayManager.add(crosshairOverlay);
        mouseLookHandler.attachToCanvas(client.getCanvas());

        log.debug("FP mode enabled (view={}, body={}), saved zoom={}",
            config.cameraViewMode(), config.bodyViewMode(), savedZoom);
    }

    private void disableFpMode()
    {
        fpModeActive = false;

        drawManager.unregisterEveryFrameListener(detachedCameraFrame);
        playerBodyViewHandler.disable();
        mouseLookHandler.releaseCursor();
        mouseLookHandler.detachFromCanvas(client.getCanvas());
        overlayManager.remove(crosshairOverlay);

        client.setCameraMode(CAMERA_MODE_TETHERED);
        client.setCameraPitchRelaxerEnabled(false);
        client.runScript(ScriptID.CAMERA_DO_ZOOM, savedZoom, savedZoom);
        wasdMovementHandler.clearKeys();

        log.debug("FP mode disabled, restoring zoom={}", savedZoom);
    }

    @Subscribe
    public void onGameTick(GameTick event)
    {
        if (!fpModeActive)
        {
            return;
        }

        if (client.getVarcIntValue(VarClientID.CAMERA_ZOOM_BIG) != ZOOM_FP)
        {
            client.runScript(ScriptID.CAMERA_DO_ZOOM, ZOOM_FP, ZOOM_FP);
        }

        wasdMovementHandler.onTick();
    }

    @Subscribe
    public void onConfigChanged(ConfigChanged event)
    {
        if (!"firstpersonmovement".equals(event.getGroup()) || !fpModeActive)
        {
            return;
        }
        if ("bodyViewMode".equals(event.getKey()))
        {
            clientThread.invoke(() -> playerBodyViewHandler.applyBodyView());
        }
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event)
    {
        if (event.getGameState() == GameState.LOGIN_SCREEN
            || event.getGameState() == GameState.HOPPING)
        {
            if (fpModeActive)
            {
                disableFpMode();
            }
        }
    }

    @Subscribe
    public void onFocusChanged(FocusChanged event)
    {
        if (!event.isFocused() && fpModeActive)
        {
            mouseLookHandler.releaseCursor();
        }
    }

    @Provides
    FirstPersonMovementConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(FirstPersonMovementConfig.class);
    }
}
