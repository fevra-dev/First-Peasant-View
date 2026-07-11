package com.firstpersonmovement;

import java.awt.event.KeyEvent;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.input.KeyListener;

/**
 * WASD movement relative to camera facing. Issues a walk on key press immediately,
 * then each game tick while keys remain held.
 */
@Slf4j
public class WasdMovementHandler implements KeyListener
{
    private static final int[][] DIRECTIONS = {
        {  0,  1 },  // North
        {  1,  1 },  // NE
        {  1,  0 },  // East
        {  1, -1 },  // SE
        {  0, -1 },  // South
        { -1, -1 },  // SW
        { -1,  0 },  // West
        { -1,  1 },  // NW
    };

    @Inject private FirstPersonMovementConfig config;
    @Inject private Client client;
    @Inject private ClientThread clientThread;

    private boolean movementEnabled;
    private boolean holdForward;
    private boolean holdBack;
    private boolean holdLeft;
    private boolean holdRight;

    public void setMovementEnabled(boolean movementEnabled)
    {
        this.movementEnabled = movementEnabled;
    }

    /**
     * Called every game tick while FP mode is active.
     */
    public void onTick()
    {
        if (!movementEnabled || !anyKeyHeld())
        {
            return;
        }
        issueWalk();
    }

    public void clearKeys()
    {
        holdForward = false;
        holdBack = false;
        holdLeft = false;
        holdRight = false;
        movementEnabled = false;
    }

    @Override
    public void keyPressed(KeyEvent e)
    {
        boolean changed = false;
        if (config.forwardKey().matches(e)) { holdForward = true; changed = true; }
        if (config.backKey().matches(e))    { holdBack    = true; changed = true; }
        if (config.leftKey().matches(e))    { holdLeft    = true; changed = true; }
        if (config.rightKey().matches(e))   { holdRight   = true; changed = true; }

        if (changed && movementEnabled)
        {
            // Start moving on the same frame as the key press — do not wait for next game tick
            clientThread.invoke(this::issueWalk);
        }
    }

    @Override
    public void keyReleased(KeyEvent e)
    {
        if (config.forwardKey().matches(e)) { holdForward = false; }
        if (config.backKey().matches(e))    { holdBack    = false; }
        if (config.leftKey().matches(e))    { holdLeft    = false; }
        if (config.rightKey().matches(e))   { holdRight   = false; }
    }

    @Override
    public void keyTyped(KeyEvent e)
    {
    }

    private boolean anyKeyHeld()
    {
        return holdForward || holdBack || holdLeft || holdRight;
    }

    private void issueWalk()
    {
        if (client.getLocalPlayer() == null)
        {
            return;
        }

        int yaw = client.getCameraYawTarget();
        int forwardIndex = (int) Math.round(yaw / 256.0) % 8;

        int fwdSign = (holdForward ? 1 : 0) - (holdBack ? 1 : 0);
        int strafeSign = (holdRight ? 1 : 0) - (holdLeft ? 1 : 0);

        int dx = 0;
        int dy = 0;

        if (fwdSign != 0)
        {
            int fIdx = fwdSign > 0 ? forwardIndex : (forwardIndex + 4) % 8;
            dx += DIRECTIONS[fIdx][0];
            dy += DIRECTIONS[fIdx][1];
        }

        if (strafeSign != 0)
        {
            int sIdx = strafeSign > 0
                ? (forwardIndex + 2) % 8
                : (forwardIndex + 6) % 8;
            dx += DIRECTIONS[sIdx][0];
            dy += DIRECTIONS[sIdx][1];
        }

        dx = Integer.signum(dx);
        dy = Integer.signum(dy);

        if (dx == 0 && dy == 0)
        {
            return;
        }

        walkTo(dx, dy);
    }

    private void walkTo(int dx, int dy)
    {
        WorldPoint current = client.getLocalPlayer().getWorldLocation();
        int targetWorldX = current.getX() + dx;
        int targetWorldY = current.getY() + dy;

        int sceneX = targetWorldX - client.getBaseX();
        int sceneY = targetWorldY - client.getBaseY();

        if (sceneX < 0 || sceneX >= 104 || sceneY < 0 || sceneY >= 104)
        {
            log.debug("Walk target out of scene bounds: sceneX={} sceneY={}", sceneX, sceneY);
            return;
        }

        client.menuAction(sceneX, sceneY, MenuAction.WALK, 0, 0, "", "");
    }
}
