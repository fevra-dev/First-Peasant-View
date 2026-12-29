package com.firstperson;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/** Whether the player stands under a roof, by the same tile flags core Roof Removal reads. */
class RoofCheck
{
	private final Client client;

	@Inject
	RoofCheck(Client client)
	{
		this.client = client;
	}

	boolean isPlayerUnderRoof()
	{
		try
		{
			Player local = client.getLocalPlayer();
			WorldView wv = client.getTopLevelWorldView();
			if (local == null || wv == null)
			{
				return false;
			}
			Scene scene = wv.getScene();
			LocalPoint lp = local.getLocalLocation();
			int plane = wv.getPlane();
			byte[][][] settings = scene.getExtendedTileSettings();
			int pad = (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2;
			int esx = lp.getSceneX() + pad;
			int esy = lp.getSceneY() + pad;
			if (esx < 0 || esy < 0 || esx >= Constants.EXTENDED_SCENE_SIZE
				|| esy >= Constants.EXTENDED_SCENE_SIZE)
			{
				return false;
			}
			return (settings[plane][esx][esy] & Constants.TILE_FLAG_UNDER_ROOF) != 0;
		}
		catch (RuntimeException ex)
		{
			return false;
		}
	}
}
