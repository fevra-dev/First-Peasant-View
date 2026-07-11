/*
 * Detached (Oculus-style) camera positioning adapted from Zoinkwiz/FirstPerson.
 * https://github.com/Zoinkwiz/FirstPerson — BSD-2-Clause
 */
package com.firstpersonmovement.camera;

import com.firstpersonmovement.FirstPersonMovementConfig;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.coords.LocalPoint;

/**
 * Positions the camera focal point at the player's head each frame so the view
 * matches the {@link com.firstperson.FirstPerson} plugin's default detached mode.
 */
@Singleton
public class DetachedCameraHandler
{
	private static final double DISTANCE_AT_0_PITCH = 750.0;
	/** Eye-level focal point (head / eyes — body hidden). */
	private static final double EYE_HEIGHT_EYES_ONLY = 200.0;
	/** Chest-level focal point — weapon and shield remain in view. */
	private static final double EYE_HEIGHT_EQUIPMENT = 120.0;

	@Inject
	private Client client;

	@Inject
	private FirstPersonMovementConfig config;

	public void update()
	{
		if (client.getLocalPlayer() == null)
		{
			return;
		}

		int yaw = client.getCameraYawTarget();
		int pitch = client.getCameraPitchTarget();

		double yawRad = Math.toRadians((yaw * 360.0 / 2048.0) - 180.0);
		int zRate = PreCalculatedTransformations.yAxisAbsoluteChange[pitch];
		double cosPitch = PreCalculatedTransformations.xAndYAxisChangeWithPitch[pitch];

		double[] playerPos = getPlayerPerspectivePosition();

		double xShift = DISTANCE_AT_0_PITCH * cosPitch * Math.sin(yawRad);
		double yShift = DISTANCE_AT_0_PITCH * cosPitch * Math.cos(yawRad);

		client.setCameraFocalPointX(playerPos[0] + xShift);
		client.setCameraFocalPointY(playerPos[1] - zRate);
		client.setCameraFocalPointZ(playerPos[2] - yShift);
	}

	private double[] getPlayerPerspectivePosition()
	{
		LocalPoint lp = client.getLocalPlayer().getLocalLocation();
		double playerX = lp.getX();
		double eyeHeight = config.bodyViewMode() == FirstPersonMovementConfig.BodyViewMode.EQUIPMENT_VISIBLE
			? EYE_HEIGHT_EQUIPMENT
			: EYE_HEIGHT_EYES_ONLY;
		double playerY = Perspective.getTileHeight(client, lp, client.getTopLevelWorldView().getPlane()) - eyeHeight;
		double playerZ = lp.getY();
		return new double[] { playerX, playerY, playerZ };
	}
}
