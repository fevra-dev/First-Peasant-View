package com.firstperson;

/** Follows a goal that may move at any time: sets off from standstill, catches up, never overshoots. The same at any frame rate. */
final class Spring
{
	private static final double PER_SECOND = 10;

	private double value;
	private double speed;

	Spring(double value)
	{
		this.value = value;
	}

	double value()
	{
		return value;
	}

	double follow(double goal, double seconds)
	{
		double behind = value - goal;
		double push = speed + PER_SECOND * behind;
		double left = Math.exp(-PER_SECOND * seconds);
		value = goal + (behind + push * seconds) * left;
		speed = (speed - PER_SECOND * push * seconds) * left;
		return value;
	}
}
