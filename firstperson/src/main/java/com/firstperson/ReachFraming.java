package com.firstperson;

/** The zoom once the camera has leaned out: the target keeps the size it had, unless that would push its head out of view. */
final class ReachFraming
{
	static final int LOWEST_PITCH = 400;
	private static final double SCREEN_USED = 0.8;

	private ReachFraming()
	{
	}

	static int zoom(int eyeZoom, int eyeScale, int viewportHeight, int pitch, double targetUnits, double targetHeight, double focusHeight)
	{
		double cameraUnits = EyeCameraDriver.orbitDistance(pitch);
		double tilt = pitch * 2 * Math.PI / 16384;
		double aboveFocus = targetHeight - focusHeight;

		double sameSize = eyeZoom
			+ Math.log((targetUnits + cameraUnits) / (targetUnits + EyeCameraDriver.LEAN_BACK_UNITS)) / Glide.LOG_SCALE_PER_ZOOM;

		double headUp = targetUnits * Math.sin(tilt) + aboveFocus * Math.cos(tilt);
		double headDepth = cameraUnits + targetUnits * Math.cos(tilt) - aboveFocus * Math.sin(tilt);
		double largestScale = SCREEN_USED * viewportHeight / 2 * headDepth / Math.max(1, headUp);
		double headFits = eyeZoom + Math.log(largestScale / eyeScale) / Glide.LOG_SCALE_PER_ZOOM;

		return (int) Math.round(Math.max(FirstPersonPlugin.EYE_ZOOM_MIN, Math.min(FirstPersonPlugin.EYE_ZOOM_MAX, Math.min(sameSize, headFits))));
	}
}
