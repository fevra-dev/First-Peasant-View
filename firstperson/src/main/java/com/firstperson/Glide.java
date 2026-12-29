package com.firstperson;

/** Where the camera is on its way between the normal camera and the eyes. */
final class Glide
{
	/** Fitted in the client: docs/superpowers/specs/2026-12-28-eye-view-home-evidence/run.sh */
	static final double LOG_SCALE_PER_ZOOM = 0.00271;
	private static final double NANOS_PER_MS = 1_000_000.0;
	private static final double NO_WAY_LEFT = 0.001;

	private final Framing orbit;
	private final Framing eye;
	private final double targetUnits;
	private final GlideSpeed speed;
	private final GlideStyle style;
	private double orbitPitch;
	private double eyePitch;
	private volatile boolean outward;
	private long startNanos;

	Glide(Framing orbit, Framing eye, double targetUnits, GlideSpeed speed, GlideStyle style, boolean outward, long nowNanos)
	{
		this.orbit = orbit;
		this.eye = eye;
		this.orbitPitch = orbit.pitch;
		this.eyePitch = eye.pitch;
		this.targetUnits = targetUnits;
		this.speed = speed;
		this.style = style;
		this.outward = outward;
		this.startNanos = nowNanos;
	}

	void reverse(long nowNanos)
	{
		double progress = progress(nowNanos);
		outward = !outward;
		double travelled = outward ? 1 - progress : progress;
		startNanos = nowNanos - Math.round(style.timeToTravel(travelled) * lengthMs() * NANOS_PER_MS);
	}

	boolean isOutward()
	{
		return outward;
	}

	boolean isDone(long nowNanos)
	{
		return timeFraction(nowNanos) >= 1;
	}

	/** 0 at the normal camera, 1 in the eyes. */
	double progress(long nowNanos)
	{
		double travelled = style.travelled(timeFraction(nowNanos));
		return outward ? 1 - travelled : travelled;
	}

	/** Solved so that whatever is targetUnits away changes size on screen as the style says, however the camera's distance changes. */
	int zoom(long nowNanos)
	{
		double progress = progress(nowNanos);
		double logSize = between(logSize(orbit), logSize(eye), progress) - style.shrink(progress);
		double units = targetUnits + between(orbit.cameraUnits, eye.cameraUnits, progress);
		int zoom = (int) Math.round((logSize + Math.log(units)) / LOG_SCALE_PER_ZOOM);
		return Math.max(zoom, Math.min(orbit.zoom, eye.zoom));
	}

	int pitch(long nowNanos)
	{
		return (int) Math.round(between(orbitPitch, eyePitch, progress(nowNanos)));
	}

	/** The rest of the way in tilts evenly from where the player steered to, whatever the way out had in mind. */
	void tiltFrom(int pitchNow, int pitchInTheEyes, long nowNanos)
	{
		double wayLeft = 1 - progress(nowNanos);
		eyePitch = pitchInTheEyes;
		orbitPitch = wayLeft < NO_WAY_LEFT ? pitchNow : eyePitch + (pitchNow - eyePitch) / wayLeft;
	}

	private double logSize(Framing framing)
	{
		return framing.zoom * LOG_SCALE_PER_ZOOM - Math.log(targetUnits + framing.cameraUnits);
	}

	private double timeFraction(long nowNanos)
	{
		int ms = lengthMs();
		return ms == 0 ? 1 : Math.max(0, Math.min(1, (nowNanos - startNanos) / (ms * NANOS_PER_MS)));
	}

	private int lengthMs()
	{
		return outward ? speed.outMs : speed.inMs;
	}

	private static double between(double from, double to, double progress)
	{
		return from + (to - from) * progress;
	}
}
