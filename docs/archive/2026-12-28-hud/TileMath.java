package com.firstperson;

import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * Converts camera yaw into a facing-direction tile and checks it against
 * real collision data. Produces a tile to highlight only. Never moves the
 * player and never calls Client#menuAction. See README for why.
 *
 * CORRECTED, third revision. First two revisions got the compass
 * direction wrong (fixed, see git history / README). This revision fixes
 * a different, more serious bug found by re-reading Client.java's own
 * javadoc directly rather than trusting an earlier read of it:
 * Client#getCameraYaw()/getCameraPitch() are documented explicitly as
 * "JAU14, or Jagex Angle Unit (14 bit), where each unit is equivalent to
 * 2π/(2^14) radians", i.e. 16384 units per circle, NOT the 2048-unit
 * space Perspective.SINE/COSINE, Actor#getOrientation(), and
 * Direction.java's compass ranges use for model/entity orientation.
 * Those are two genuinely separate unit systems in the real client
 * (camera angle vs. entity facing), not one. This file was reading a
 * JAU14 value and treating it as if it were already in the 2048-unit
 * orientation space, undivided. With the old UNITS_PER_OCTANT=256, a
 * real yaw sweeping its full 0-16383 range would cycle through all 8
 * octants eight times per physical revolution instead of once, so the
 * aim-tile highlight would have flickered through all 8 compass
 * directions roughly 8x too fast while turning the camera smoothly.
 *
 * FOURTH-REVISION CORRECTION, labels only, table unchanged: this class
 * previously documented the compass mapping as "yaw 0 = south, rotation
 * south->west->north->east" and "dy&lt;0 is north." Both statements are
 * wrong, and they are wrong by 180 degrees IN THE SAME DIRECTION, which
 * is why the OCTANT_DX/OCTANT_DY table below was producing correct
 * results anyway: the two errors cancel exactly. Re-derived against
 * live source this pass:
 *
 * 1. WorldArea#canTravelInDirection (real runelite-api source): moving
 *    with dy&gt;0 checks BLOCK_MOVEMENT_SOUTH on the destination tile,
 *    i.e. you are entering it from its south side, i.e. you are
 *    traveling NORTH. So dy=+1 is north, dx=+1 is east (dx&gt;0 checks
 *    BLOCK_MOVEMENT_WEST on the destination, entering from its west).
 *    The earlier read attached the flag's compass name to the travel
 *    direction instead of the entry side, flipping both axes' labels.
 * 2. Perspective#localToCanvasCpu (real source): depth of a
 *    camera-relative point at pitch 0 is y1 = y*yawCos - x*yawSin, so
 *    at yaw 0 the in-front direction is camera-relative +y, which per
 *    (1) is NORTH. Camera yaw 0 faces north. Increasing yaw turns the
 *    camera counterclockwise on the compass: north -> west -> south ->
 *    east at 90-degree steps.
 * 3. Direction.java's documented ranges (0 = south, 512 = west, 1024 =
 *    north, 1536 = east) describe ENTITY orientation, a space whose
 *    zero-point differs from camera yaw by 180 degrees in addition to
 *    the 8x scale difference. Actors idle facing south; the camera's
 *    zero faces north. The old comments treated the two zeros as
 *    interchangeable after the /8 scale conversion. They aren't: /8
 *    converts scale, not zero-point. Do NOT "fix" this table to match
 *    Direction.java's ranges, it is correct for CAMERA yaw as-is.
 *
 * What changed in the third revision (unit-space fix) is still right:
 * divide the JAU14 reading by 8 first, confirmed independently via
 * Zoinkwiz/FirstPerson's PreCalculatedTransformations.MAX_PITCH
 * (512 * 8 = 4096 JAU14 units = exactly 90 degrees, a clean number that
 * only makes sense if their PITCH_SCALE=8 constant is bridging the same
 * two unit systems, not an unrelated input-sensitivity multiplier).
 */
final class TileMath
{
	// JAU14, confirmed via Client.java's own javadoc on getCameraYaw()/
	// getCameraPitch(): "16384 units per circle."
	private static final int JAU14_FULL_CIRCLE = 16384;
	// The separate 2048-unit space Direction.java, Actor#getOrientation(),
	// and WorldArea's collision math use. 16384 / 2048 = 8, matching
	// Zoinkwiz's independently-confirmed PITCH_SCALE=8.
	private static final int ORIENTATION_UNITS_FULL_CIRCLE = 2048;
	private static final int JAU14_TO_ORIENTATION_SCALE = JAU14_FULL_CIRCLE / ORIENTATION_UNITS_FULL_CIRCLE; // 8
	private static final int ORIENTATION_UNITS_PER_OCTANT = ORIENTATION_UNITS_FULL_CIRCLE / 8; // 256

	// Forward (dx, dy) per octant of camera yaw. Octant 0 = yaw 0 = NORTH
	// (0, +1), and increasing yaw rotates the camera counterclockwise on
	// the compass: N, NW, W, SW, S, SE, E, NE. Derived from
	// Perspective#localToCanvasCpu's rotation (forward = (-sin yaw,
	// cos yaw)) with dy=+1 = north per WorldArea#canTravelInDirection.
	// The vectors below have been correct since the first revision; only
	// their labels were wrong (see class doc).
	private static final int[] OCTANT_DX = {0, -1, -1, -1, 0, 1, 1, 1};
	private static final int[] OCTANT_DY = {1, 1, 0, -1, -1, -1, 0, 1};

	private TileMath()
	{
	}

	/**
	 * Walks forward from origin along the camera-yaw direction, tile by
	 * tile, stopping at the last walkable tile before a blocked one or
	 * before maxRange is reached. Returns null if even the first tile
	 * is blocked.
	 *
	 * @param cameraYaw raw value from Client#getCameraYaw(), JAU14
	 *                  (0-16383). Converted internally, callers should
	 *                  not pre-scale it.
	 */
	static WorldPoint findAimTile(Client client, WorldPoint origin, int cameraYaw, int maxRange)
	{
		WorldPoint cursor = origin;
		WorldPoint lastWalkable = null;

		for (int step = 0; step < Math.max(1, maxRange); step++)
		{
			cursor = step(cursor, cameraYaw);
			if (!isWalkable(client, cursor))
			{
				break;
			}
			lastWalkable = cursor;
		}

		return lastWalkable;
	}

	private static WorldPoint step(WorldPoint from, int cameraYawJau14)
	{
		int octant = octantOf(cameraYawJau14);
		return from.dx(OCTANT_DX[octant]).dy(OCTANT_DY[octant]);
	}

	/**
	 * @param cameraYawJau14 raw JAU14 value (0-16383) from
	 *                       Client#getCameraYaw(). Divided down into the
	 *                       2048-unit orientation space before computing
	 *                       an octant, this is the fix: previously divided
	 *                       by 256 directly against the raw JAU14 input,
	 *                       silently 8x too fine.
	 */
	static int octantOf(int cameraYawJau14)
	{
		int orientationUnits = cameraYawJau14 / JAU14_TO_ORIENTATION_SCALE;
		int octant = Math.round(orientationUnits / (float) ORIENTATION_UNITS_PER_OCTANT) % 8;
		if (octant < 0)
		{
			octant += 8;
		}
		return octant;
	}

	private static boolean isWalkable(Client client, WorldPoint point)
	{
		// WorldView-scoped variants: the Client-level equivalents are
		// deprecated delegates to getTopLevelWorldView() as of the 2024+
		// WorldView migration.
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint local = LocalPoint.fromWorld(wv, point);
		if (local == null)
		{
			return false;
		}

		CollisionData[] maps = wv.getCollisionMaps();
		if (maps == null)
		{
			return false;
		}

		CollisionData data = maps[wv.getPlane()];
		if (data == null)
		{
			return false;
		}

		int[][] flags = data.getFlags();
		int x = local.getSceneX();
		int y = local.getSceneY();
		if (x < 0 || y < 0 || x >= flags.length || y >= flags[0].length)
		{
			return false;
		}

		return (flags[x][y] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0;
	}
}
