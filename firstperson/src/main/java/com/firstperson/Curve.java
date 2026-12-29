package com.firstperson;

/** Sets off at the speed it is given and stops gently. A cubic with a starting slope of 0 to 3 never passes its end. */
final class Curve
{
	private static final double STEEPEST = 3;

	private final double from;
	private final double to;
	private final double slope;

	Curve(double from, double to, double speed)
	{
		this.from = from;
		this.to = to;
		this.slope = from == to ? 0 : Math.max(0, Math.min(STEEPEST, speed / (to - from)));
	}

	double at(double t)
	{
		return from + (to - from) * (slope * t * (1 - t) * (1 - t) + t * t * (3 - 2 * t));
	}
}
