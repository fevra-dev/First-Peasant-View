package com.firstpersonmovement;

import java.awt.AWTException;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Point;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionListener;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.input.KeyListener;

/**
 * Captures the cursor and maps mouse delta to camera yaw/pitch.
 * Horizontal look is negated to match OSRS detached-camera convention (Zoinkwiz FirstPerson).
 */
@Slf4j
public class MouseLookHandler implements MouseMotionListener
{
    private static final int MIN_PITCH = 150;
    private static final int MAX_PITCH = 460;
    private static final float SENS_SCALE = 0.15f;

    @Inject private FirstPersonMovementConfig config;
    @Inject private Client client;
    @Inject private ClientThread clientThread;

    private Robot robot;
    private boolean capturing = false;
    private int centreX;
    private int centreY;
    private boolean ignoreNextMove = false;
    private Component attachedCanvas = null;

    private static final Cursor INVISIBLE_CURSOR = Toolkit.getDefaultToolkit()
        .createCustomCursor(
            new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB),
            new Point(0, 0),
            "invisible"
        );

    public void attachToCanvas(Component canvas)
    {
        if (canvas == null)
        {
            return;
        }
        attachedCanvas = canvas;
        canvas.addMouseMotionListener(this);

        if (robot == null)
        {
            try
            {
                robot = new Robot();
            }
            catch (AWTException e)
            {
                log.warn("Could not create Robot for mouse warping: {}", e.getMessage());
            }
        }

        updateCentre(canvas);
    }

    public void detachFromCanvas(Component canvas)
    {
        if (canvas == null)
        {
            return;
        }
        canvas.removeMouseMotionListener(this);
        releaseCursor();
        attachedCanvas = null;
    }

    public void captureCursor()
    {
        if (attachedCanvas == null || robot == null)
        {
            return;
        }
        capturing = true;
        attachedCanvas.setCursor(INVISIBLE_CURSOR);
        updateCentre(attachedCanvas);
        warpToCenter();
        log.debug("Mouse look captured");
    }

    public void releaseCursor()
    {
        capturing = false;
        if (attachedCanvas != null)
        {
            attachedCanvas.setCursor(Cursor.getDefaultCursor());
        }
        log.debug("Mouse look released");
    }

    public boolean isCapturing()
    {
        return capturing;
    }

    @Getter
    private final KeyListener toggleListener = new KeyListener()
    {
        @Override
        public void keyPressed(KeyEvent e)
        {
            if (config.mouseLookKey().matches(e))
            {
                if (capturing)
                {
                    releaseCursor();
                }
                else
                {
                    captureCursor();
                }
            }
        }

        @Override public void keyReleased(KeyEvent e) {}
        @Override public void keyTyped(KeyEvent e) {}
    };

    @Override
    public void mouseMoved(MouseEvent e)
    {
        if (!capturing)
        {
            return;
        }

        if (ignoreNextMove)
        {
            ignoreNextMove = false;
            return;
        }

        int dx = e.getX() - centreX;
        int dy = e.getY() - centreY;

        if (dx == 0 && dy == 0)
        {
            return;
        }

        float sensitivity = config.mouseSensitivity() * SENS_SCALE;
        // OSRS detached camera: positive mouse-X should turn view right (negate raw delta)
        int yawSign = config.invertX() ? 1 : -1;
        int pitchSign = config.invertY() ? -1 : 1;
        int yawDelta = Math.round(dx * sensitivity * yawSign);
        int pitchDelta = Math.round(dy * sensitivity * pitchSign);

        clientThread.invoke(() -> applyLook(yawDelta, pitchDelta));
        warpToCenter();
    }

    @Override
    public void mouseDragged(MouseEvent e)
    {
        mouseMoved(e);
    }

    private void applyLook(int yawDelta, int pitchDelta)
    {
        int newYaw = (client.getCameraYawTarget() + yawDelta + 2048) % 2048;
        int newPitch = clamp(client.getCameraPitchTarget() + pitchDelta, MIN_PITCH, MAX_PITCH);
        client.setCameraYawTarget(newYaw);
        client.setCameraPitchTarget(newPitch);
    }

    private void updateCentre(Component canvas)
    {
        centreX = canvas.getWidth() / 2;
        centreY = canvas.getHeight() / 2;
    }

    private void warpToCenter()
    {
        if (robot == null || attachedCanvas == null)
        {
            return;
        }
        Point loc = attachedCanvas.getLocationOnScreen();
        ignoreNextMove = true;
        robot.mouseMove(loc.x + centreX, loc.y + centreY);
    }

    private static int clamp(int value, int min, int max)
    {
        return Math.max(min, Math.min(max, value));
    }
}
