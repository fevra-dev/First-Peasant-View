package com.firstperson;

import java.util.function.DoubleUnaryOperator;

public enum GlideStyle
{
	SMOOTH(t -> t * t * (3 - 2 * t), 0),
	GENTLE(t -> t * t * t * (t * (6 * t - 15) + 10), 0),
	SOFT_LANDING(t -> 1 - Math.pow(1 - t, 3), 0),
	RUSH(t -> t * t * (3 - 2 * t), 0.3);

	private static final int HALVINGS = 50;

	private final DoubleUnaryOperator travel;
	private final double shrinkHalfway;

	GlideStyle(DoubleUnaryOperator travel, double shrinkHalfway)
	{
		this.travel = travel;
		this.shrinkHalfway = shrinkHalfway;
	}

	/** How much of the way is behind you after this much of the time. */
	double travelled(double timeFraction)
	{
		return travel.applyAsDouble(timeFraction);
	}

	double timeToTravel(double fraction)
	{
		double low = 0;
		double high = 1;
		for (int i = 0; i < HALVINGS; i++)
		{
			double middle = (low + high) / 2;
			if (travelled(middle) < fraction)
			{
				low = middle;
			}
			else
			{
				high = middle;
			}
		}
		return high;
	}

	/** Taken off the logarithm of the target's size on screen: none at either end, most halfway. */
	double shrink(double progress)
	{
		return shrinkHalfway * 4 * progress * (1 - progress);
	}
}
