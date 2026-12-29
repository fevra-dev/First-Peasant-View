package com.firstperson;

/** ADR-0005 rule 3: where to look, and how close, to see someone's head and shoulders, or all of someone small. */
final class CloseUpFraming
{
	private static final double HEAD_ABOVE_MIDDLE = 0.375;
	private static final double SHOULDERS_BELOW_MIDDLE = 0.5;
	private static final double FEET_BELOW_MIDDLE = 0.375;
	private static final double SHOWN_OF_A_PERSON = 0.4;
	private static final double SMALL = 130;
	private static final double PERSON = 180;

	private CloseUpFraming()
	{
	}

	static Framing of(int zoomNow, int scaleNow, int viewportHeight, double units, double height)
	{
		double small = Math.max(0, Math.min(1, (PERSON - height) / (PERSON - SMALL)));
		double shown = SHOWN_OF_A_PERSON + (1 - SHOWN_OF_A_PERSON) * small;
		double below = SHOULDERS_BELOW_MIDDLE + (FEET_BELOW_MIDDLE - SHOULDERS_BELOW_MIDDLE) * small;

		double distance = units + EyeCameraDriver.LEAN_BACK_UNITS;
		double top = Math.atan2(height - EyeCameraDriver.EYE_HEIGHT_UNITS, distance);
		double bottom = Math.atan2(height * (1 - shown) - EyeCameraDriver.EYE_HEIGHT_UNITS, distance);
		double tilt = angleAboveMiddle(top - bottom, HEAD_ABOVE_MIDDLE / below) - top;
		int pitch = Math.max(FirstPersonPlugin.LEVEL_PITCH, (int) Math.round(tilt * AutoCameraWriter.JAU14_FULL_CIRCLE / (2 * Math.PI)));

		double headAboveMiddle = pitch * 2 * Math.PI / AutoCameraWriter.JAU14_FULL_CIRCLE + top;
		double scale = HEAD_ABOVE_MIDDLE * viewportHeight / Math.tan(headAboveMiddle);
		return new Framing(FirstPersonPlugin.withinEyeZoom(zoomNow + Math.log(scale / scaleNow) / Glide.LOG_SCALE_PER_ZOOM), pitch,
			EyeCameraDriver.LEAN_BACK_UNITS);
	}

	/** Splits an angle around the middle of the screen, so that what is above it appears this many times as tall as what is below. */
	private static double angleAboveMiddle(double angle, double aboveToBelow)
	{
		return (angle + Math.asin(Math.sin(angle) * (aboveToBelow - 1) / (aboveToBelow + 1))) / 2;
	}
}
