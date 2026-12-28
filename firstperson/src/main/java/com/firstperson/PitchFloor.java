package com.firstperson;

/**
 * Predicts the pitch the engine will draw. It draws our target, except that it holds pitch above a floor of its own, which falls
 * by 1/80 of what is left every 20 ms client tick. Measured 2026-12-28:
 * docs/superpowers/specs/2026-12-28-eye-view-home-evidence/run.sh
 */
final class PitchFloor
{
	private static final double NANOS_PER_TICK = 20_000_000.0;
	private static final double TICKS_TO_LEVEL = 80;
	private static final double MOST_TICKS_PER_FRAME = 6;
	private static final int LEVEL = 1;
	private static final int FRAMES_UNTIL_HELD = 2;
	private static final int UNKNOWN = -1;

	private int drawn = UNKNOWN;
	private int notedTarget = UNKNOWN;
	private long now;
	private double frameTicks;
	private boolean drewAboveTarget;
	private int framesHeldBelowTarget;
	private int seenFloor = UNKNOWN;
	private long seenNanos;

	void reset()
	{
		drawn = UNKNOWN;
		notedTarget = UNKNOWN;
		now = 0;
		frameTicks = 0;
		drewAboveTarget = false;
		framesHeldBelowTarget = 0;
		seenFloor = UNKNOWN;
		seenNanos = 0;
	}

	void observe(int drawnPitch, int targetNow, long nanos)
	{
		boolean still = drawnPitch == drawn;
		frameTicks = drawn == UNKNOWN ? 0 : Math.min(MOST_TICKS_PER_FRAME, (nanos - now) / NANOS_PER_TICK);
		drawn = drawnPitch;
		now = nanos;
		framesHeldBelowTarget = still && drawn < notedTarget ? framesHeldBelowTarget + 1 : 0;
		boolean draggedThere = drawn <= targetNow;
		drewAboveTarget = notedTarget != UNKNOWN && drawn > Math.max(LEVEL, notedTarget) && !draggedThere;
		if (drewAboveTarget)
		{
			seenFloor = drawn;
			seenNanos = nanos;
		}
	}

	int easeTowards(int wanted)
	{
		if (seenFloor == UNKNOWN)
		{
			return wanted;
		}
		double ticks = (now - seenNanos) / NANOS_PER_TICK;
		double floor = LEVEL + (seenFloor - LEVEL) * Math.pow(1 - 1 / TICKS_TO_LEVEL, ticks);
		if (Math.round(floor) <= LEVEL)
		{
			return wanted;
		}
		double twoTicks = LEVEL + 2 * (floor - LEVEL) / TICKS_TO_LEVEL;
		return Math.max(wanted, Math.min(drawn, (int) Math.ceil(floor + twoTicks)));
	}

	void noteTarget(int pitchTarget)
	{
		notedTarget = pitchTarget;
	}

	int nextDrawnPitch()
	{
		boolean heldByUpperLimit = framesHeldBelowTarget >= FRAMES_UNTIL_HELD && drawn < notedTarget;
		if (notedTarget == UNKNOWN || heldByUpperLimit)
		{
			return drawn;
		}
		int fallen = drewAboveTarget ? (int) Math.round(drawn - (drawn - LEVEL) * frameTicks / TICKS_TO_LEVEL) : LEVEL;
		return Math.max(notedTarget, fallen);
	}
}
