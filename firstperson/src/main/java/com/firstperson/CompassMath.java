package com.firstperson;

/**
 * Which way the camera must point to face something. No RuneLite types,
 * so every function here is mirrored and exercised in FirstPersonMathTest.
 *
 * Convention, derived from live source and worth restating because this
 * project got it wrong once (see README "Second correction"):
 *
 * - Camera yaw 0 faces NORTH, and increasing yaw turns the camera
 *   COUNTERCLOCKWISE on the compass (N -> W -> S -> E). Derived from
 *   Perspective#localToCanvasCpu: forward at yaw theta is
 *   (-sin theta, cos theta) in world axes, with dy=+1 = north per
 *   WorldArea#canTravelInDirection.
 * - Compass bearing runs the opposite way, CLOCKWISE from north
 *   (N=0, E=90, S=180, W=270), because that's what every compass in
 *   every game HUD means and what the mockups show.
 *
 * Hence the sign flip in yawForBearing(): yaw = -bearing, wrapped.
 */
final class CompassMath
{
	static final int JAU14_FULL_CIRCLE = 16384;

	private CompassMath()
	{
	}

	/**
	 * Compass bearing (degrees, clockwise from north) from me toward a
	 * target, given the world-axis delta: dxEast = target x - my x
	 * (positive east), dyNorth = target y - my y (positive north), both
	 * per WorldArea#canTravelInDirection's verified sign convention.
	 * atan2(east, north) is bearing by definition: due north (0, +1) is
	 * 0, due east (+1, 0) is 90.
	 */
	static double bearingToTarget(int dxEast, int dyNorth)
	{
		double bearing = Math.toDegrees(Math.atan2(dxEast, dyNorth));
		return bearing < 0 ? bearing + 360.0 : bearing;
	}

	/**
	 * The camera yaw (JAU14) that faces a given compass bearing. Used by face-opponent-on-attack to point the
	 * camera at what you just engaged, the same way clicking the vanilla
	 * compass points it north.
	 */
	static int yawForBearing(double bearingDegrees)
	{
		int bearingJau14 = (int) Math.round(bearingDegrees / 360.0 * JAU14_FULL_CIRCLE);
		return Math.floorMod(JAU14_FULL_CIRCLE - bearingJau14, JAU14_FULL_CIRCLE);
	}
}
