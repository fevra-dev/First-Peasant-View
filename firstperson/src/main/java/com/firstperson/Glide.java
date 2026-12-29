package com.firstperson;

/** Where the camera is on its way between the normal camera and the eyes. */
final class Glide
{
	/** Fitted in the client: docs/superpowers/specs/2026-12-28-eye-view-home-evidence/run.sh */
	static final double LOG_SCALE_PER_ZOOM = 0.00271;
	private static final double NANOS_PER_MS = 1_000_000.0;
	private static final double NO_WAY_LEFT = 0.001;

	private final double targetUnits;
	private final GlideSpeed speed;
	private final GlideStyle style;
	private final double eyeSize;
	private final double eyeUnits;
	private double eyePitch;
	private double outsideSize;
	private double outsideUnits;
	private double outsidePitch;
	private int widestZoom;
	private Bend bend;
	private volatile boolean outward;
	private long startNanos;

	Glide(Framing orbit, Framing eye, double targetUnits, GlideSpeed speed, GlideStyle style, boolean outward, long nowNanos)
	{
		this.targetUnits = targetUnits;
		this.speed = speed;
		this.style = style;
		this.eyeSize = logSize(eye);
		this.eyeUnits = eye.cameraUnits;
		this.eyePitch = eye.pitch;
		this.outsideSize = logSize(orbit);
		this.outsideUnits = orbit.cameraUnits;
		this.outsidePitch = orbit.pitch;
		this.widestZoom = Math.min(orbit.zoom, eye.zoom);
		this.outward = outward;
		this.startNanos = nowNanos;
	}

	void reverse(long nowNanos)
	{
		double progress = progress(nowNanos);
		if (bend != null)
		{
			double size = size(nowNanos) + style.shrink(progress);
			double units = outsideUnits(nowNanos);
			double pitch = pitchNow(nowNanos);
			bend = null;
			outsideSize = beyond(eyeSize, size, 1 - progress);
			outsidePitch = beyond(eyePitch, pitch, 1 - progress);
			outsideUnits = units;
		}
		outward = !outward;
		double travelled = outward ? 1 - progress : progress;
		startNanos = nowNanos - Math.round(style.timeToTravel(travelled) * lengthMs() * NANOS_PER_MS);
	}

	/** Bends the rest of the way out towards another camera, without a jump, a stop or a detour, arriving when it would have anyway. */
	void bendTowards(Framing camera, long nowNanos)
	{
		long before = nowNanos - (long) NANOS_PER_MS;
		double msLeft = Math.max(0, lengthMs() - (nowNanos - startNanos) / NANOS_PER_MS);
		Bend next = new Bend();
		next.startNanos = nowNanos;
		next.lengthMs = msLeft;
		next.units = new Curve(outsideUnits(nowNanos), camera.cameraUnits, 0);
		next.size = new Curve(size(nowNanos), logSize(camera), (size(nowNanos) - size(before)) * msLeft);
		next.pitch = new Curve(pitchNow(nowNanos), camera.pitch, (pitchNow(nowNanos) - pitchNow(before)) * msLeft);
		bend = next;
		widestZoom = Math.min(widestZoom, camera.zoom);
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
		double units = targetUnits + between(outsideUnits(nowNanos), eyeUnits, progress(nowNanos));
		return Math.max(widestZoom, (int) Math.round((size(nowNanos) + Math.log(units)) / LOG_SCALE_PER_ZOOM));
	}

	int pitch(long nowNanos)
	{
		return (int) Math.round(pitchNow(nowNanos));
	}

	/** The rest of the way in tilts evenly from where the player steered to, whatever the way out had in mind. */
	void tiltFrom(int pitchNow, int pitchInTheEyes, long nowNanos)
	{
		eyePitch = pitchInTheEyes;
		outsidePitch = beyond(eyePitch, pitchNow, 1 - progress(nowNanos));
	}

	private double size(long nowNanos)
	{
		double progress = progress(nowNanos);
		return bend != null ? bend.size.at(bend.timeFraction(nowNanos)) : between(outsideSize, eyeSize, progress) - style.shrink(progress);
	}

	private double pitchNow(long nowNanos)
	{
		return bend != null ? bend.pitch.at(bend.timeFraction(nowNanos)) : between(outsidePitch, eyePitch, progress(nowNanos));
	}

	private double outsideUnits(long nowNanos)
	{
		return bend != null ? bend.units.at(bend.timeFraction(nowNanos)) : outsideUnits;
	}

	private double logSize(Framing framing)
	{
		return framing.zoom * LOG_SCALE_PER_ZOOM - Math.log(targetUnits + framing.cameraUnits);
	}

	private double timeFraction(long nowNanos)
	{
		return fraction(nowNanos - startNanos, lengthMs());
	}

	private int lengthMs()
	{
		return outward ? speed.outMs : speed.inMs;
	}

	private static double fraction(long nanos, double ms)
	{
		return ms <= 0 ? 1 : Math.max(0, Math.min(1, nanos / (ms * NANOS_PER_MS)));
	}

	private static double between(double from, double to, double progress)
	{
		return from + (to - from) * progress;
	}

	/** The far end of a line that starts at the eyes and has passed through here after this share of the way. */
	private static double beyond(double inTheEyes, double here, double share)
	{
		return share < NO_WAY_LEFT ? here : inTheEyes + (here - inTheEyes) / share;
	}

	private static final class Bend
	{
		private long startNanos;
		private double lengthMs;
		private Curve size;
		private Curve pitch;
		private Curve units;

		private double timeFraction(long nowNanos)
		{
			return fraction(nowNanos - startNanos, lengthMs);
		}
	}

	/** Sets off at the speed it is given and stops gently. A cubic with a starting slope of 0 to 3 never passes its end. */
	private static final class Curve
	{
		private static final double STEEPEST = 3;

		private final double from;
		private final double to;
		private final double slope;

		private Curve(double from, double to, double speed)
		{
			this.from = from;
			this.to = to;
			this.slope = from == to ? 0 : Math.max(0, Math.min(STEEPEST, speed / (to - from)));
		}

		private double at(double t)
		{
			return between(from, to, slope * t * (1 - t) * (1 - t) + t * t * (3 - 2 * t));
		}
	}
}
