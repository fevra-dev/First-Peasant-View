package com.firstperson;

/** Where the camera is on its way between the normal camera and the eyes. */
final class Glide
{
	/** Fitted in the client: docs/superpowers/specs/2026-12-28-eye-view-home-evidence/run.sh */
	static final double LOG_SCALE_PER_ZOOM = 0.00271;
	private static final double NANOS_PER_MS = 1_000_000.0;
	private static final double NO_WAY_LEFT = 0.001;
	static final int IN_MS = 650;
	static final int OUT_MS = 400;

	private final double targetUnits;
	private final boolean cut;
	private double eyeSize;
	private final double eyeUnits;
	private double eyePitch;
	private double outsideSize;
	private double outsideUnits;
	private double outsidePitch;
	private Bend bend;
	private volatile boolean outward;
	private long startNanos;

	Glide(Framing orbit, Framing eye, double targetUnits, boolean cut, boolean outward, long nowNanos)
	{
		this.targetUnits = targetUnits;
		this.cut = cut;
		this.eyeSize = logSize(eye);
		this.eyeUnits = eye.cameraUnits;
		this.eyePitch = eye.pitch;
		this.outsideSize = logSize(orbit);
		this.outsideUnits = orbit.cameraUnits;
		this.outsidePitch = orbit.pitch;
		this.outward = outward;
		this.startNanos = nowNanos;
	}

	/** Turns back out from a zoom and tilt that something else chose on the way in. */
	void reverseFrom(int zoom, int pitch, long nowNanos)
	{
		double way = progress(nowNanos);
		double sizeNow = zoom * LOG_SCALE_PER_ZOOM - Math.log(targetUnits + cameraUnits(nowNanos));
		eyeSize = beyond(outsideSize, sizeNow, way);
		eyePitch = beyond(outsidePitch, pitch, way);
		reverse(nowNanos);
	}

	double msLeft(long nowNanos)
	{
		return (1 - timeFraction(nowNanos)) * lengthMs();
	}

	void reverse(long nowNanos)
	{
		double progress = progress(nowNanos);
		if (bend != null)
		{
			double size = size(nowNanos);
			double units = outsideUnits(nowNanos);
			double pitch = exactPitch(nowNanos);
			bend = null;
			outsideSize = beyond(eyeSize, size, 1 - progress);
			outsidePitch = beyond(eyePitch, pitch, 1 - progress);
			outsideUnits = units;
		}
		double left = 1 - timeFraction(nowNanos);
		outward = !outward;
		startNanos = nowNanos - Math.round(left * lengthMs() * NANOS_PER_MS);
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
		next.pitch = new Curve(exactPitch(nowNanos), camera.pitch, (exactPitch(nowNanos) - exactPitch(before)) * msLeft);
		bend = next;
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
		double t = timeFraction(nowNanos);
		double travelled = t * t * (3 - 2 * t);
		return outward ? 1 - travelled : travelled;
	}

	/** Solved so that whatever is targetUnits away changes size on screen evenly, however the camera's distance changes. */
	int zoom(long nowNanos)
	{
		return (int) Math.round(exactZoom(nowNanos));
	}

	double exactZoom(long nowNanos)
	{
		return (size(nowNanos) + Math.log(targetUnits + cameraUnits(nowNanos))) / LOG_SCALE_PER_ZOOM;
	}

	/** How far the camera is from the player's own eyes. */
	double cameraUnits(long nowNanos)
	{
		return between(outsideUnits(nowNanos), eyeUnits, progress(nowNanos));
	}

	int pitch(long nowNanos)
	{
		return (int) Math.round(exactPitch(nowNanos));
	}

	/** The rest of the way in tilts evenly from where the player steered to, whatever the way out had in mind. */
	void tiltFrom(int pitchNow, int pitchInTheEyes, long nowNanos)
	{
		eyePitch = pitchInTheEyes;
		outsidePitch = beyond(eyePitch, pitchNow, 1 - progress(nowNanos));
	}

	private double size(long nowNanos)
	{
		return bend != null ? bend.size.at(bend.timeFraction(nowNanos)) : between(outsideSize, eyeSize, progress(nowNanos));
	}

	double exactPitch(long nowNanos)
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
		if (cut)
		{
			return 0;
		}
		return outward ? OUT_MS : IN_MS;
	}

	private static double fraction(long nanos, double ms)
	{
		return ms <= 0 ? 1 : Math.max(0, Math.min(1, nanos / (ms * NANOS_PER_MS)));
	}

	private static double between(double from, double to, double progress)
	{
		return from + (to - from) * progress;
	}

	/** The far end of a line that starts at one end and has passed through here after this share of the way. */
	private static double beyond(double start, double here, double share)
	{
		return share < NO_WAY_LEFT ? here : start + (here - start) / share;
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
}
