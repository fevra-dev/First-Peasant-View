package com.firstperson;

/** The view turning, tilting and zooming as one while the camera stays in the eyes, or glides there. The goal may shift until it arrives. */
final class EyeMove
{
	private static final double FASTEST_PART = 1.5;
	private static final double NANOS_PER_MS = 1_000_000.0;

	private final long startNanos;
	private final double lengthMs;
	private final double size;
	private final double sizePerMs;
	private final double pitch;
	private final double pitchPerMs;
	private final int yaw;
	private double turn;
	private int goalYaw;

	EyeMove(double size, double sizePerMs, double pitch, double pitchPerMs, int yaw, int goalYaw, double shortestMs, long nowNanos)
	{
		this.size = size;
		this.sizePerMs = sizePerMs;
		this.pitch = pitch;
		this.pitchPerMs = pitchPerMs;
		this.yaw = yaw;
		this.goalYaw = goalYaw;
		this.turn = angle(goalYaw, yaw);
		this.startNanos = nowNanos;
		this.lengthMs = shortestMs == 0 ? 0
			: Math.max(shortestMs, FASTEST_PART * Math.abs(turn) / AutoCameraWriter.FACE_TURN_JAU14_PER_SECOND * 1000);
	}

	/** How large something looks: the zoom's scale over its distance, as a logarithm. */
	static double size(double zoom, double units)
	{
		return zoom * Glide.LOG_SCALE_PER_ZOOM - Math.log(units);
	}

	static double zoom(double size, double units)
	{
		return (size + Math.log(units)) / Glide.LOG_SCALE_PER_ZOOM;
	}

	boolean isCut()
	{
		return lengthMs == 0;
	}

	boolean isDone(long nowNanos)
	{
		return timeFraction(nowNanos) >= 1;
	}

	double sizeAt(long nowNanos, double goal)
	{
		return new Curve(size, goal, sizePerMs * lengthMs).at(timeFraction(nowNanos));
	}

	double pitchAt(long nowNanos, double goal)
	{
		return new Curve(pitch, goal, pitchPerMs * lengthMs).at(timeFraction(nowNanos));
	}

	int yawAt(long nowNanos, int goal)
	{
		turn += angle(goal, goalYaw);
		goalYaw = goal;
		return Math.floorMod((int) Math.round(yaw + new Curve(0, turn, 0).at(timeFraction(nowNanos))), AutoCameraWriter.JAU14_FULL_CIRCLE);
	}

	private static int angle(int to, int from)
	{
		return FirstPersonPlugin.signedCircularDiff(to, from, AutoCameraWriter.JAU14_FULL_CIRCLE);
	}

	private double timeFraction(long nowNanos)
	{
		return lengthMs == 0 ? 1 : Math.max(0, Math.min(1, (nowNanos - startNanos) / (lengthMs * NANOS_PER_MS)));
	}
}
