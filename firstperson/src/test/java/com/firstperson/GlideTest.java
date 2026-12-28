package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GlideTest
{
	private static final Framing ORBIT = new Framing(700, 1024, 1229);
	private static final Framing EYE = new Framing(128, 1, 64);
	private static final double MONSTER_UNITS = 200;
	private static final long START = 5_000_000_000L;

	private static Glide glide(GlideSpeed speed, boolean outward)
	{
		return new Glide(ORBIT, EYE, MONSTER_UNITS, speed.inMs, speed.outMs, outward, START);
	}

	private static long after(double ms)
	{
		return START + Math.round(ms * 1_000_000);
	}

	@Test
	public void endsAreExact()
	{
		for (GlideSpeed speed : GlideSpeed.values())
		{
			for (boolean outward : new boolean[]{false, true})
			{
				String which = speed + (outward ? " out" : " in");
				int ms = outward ? speed.outMs : speed.inMs;
				Glide glide = glide(speed, outward);
				if (speed != GlideSpeed.OFF)
				{
					assertAt(which + " start", outward ? EYE : ORBIT, glide, START);
					assertFalse(which, glide.isDone(after(ms - 1)));
				}
				assertAt(which + " end", outward ? ORBIT : EYE, glide, after(ms));
				assertTrue(which, glide.isDone(after(ms)));
				assertAt(which + " later", outward ? ORBIT : EYE, glide, after(ms + 5000));
			}
		}
	}

	private static void assertAt(String when, Framing expected, Glide glide, long now)
	{
		assertEquals(when + " zoom", expected.zoom, glide.zoom(now));
		assertEquals(when + " pitch", expected.pitch, glide.pitch(now));
		assertEquals(when + " progress", expected == EYE ? 1 : 0, glide.progress(now), 0);
	}

	@Test
	public void startsAndStopsGently()
	{
		Glide glide = glide(GlideSpeed.NORMAL, false);
		assertEquals(0.5, glide.progress(after(125)), 1e-9);
		assertTrue(glide.progress(after(25)) < 0.05);
		assertTrue(glide.progress(after(225)) > 0.95);
	}

	@Test
	public void sizeOnScreenChangesEvenly()
	{
		for (boolean outward : new boolean[]{false, true})
		{
			Glide glide = glide(GlideSpeed.SLOW, outward);
			double atOrbit = logSize(ORBIT.zoom, ORBIT.cameraUnits);
			double atEye = logSize(EYE.zoom, EYE.cameraUnits);
			int between = 0;
			for (int ms = 0; ms <= 400; ms += 10)
			{
				double progress = glide.progress(after(ms));
				between += progress > 0 && progress < 1 ? 1 : 0;
				double cameraUnits = ORBIT.cameraUnits + (EYE.cameraUnits - ORBIT.cameraUnits) * progress;
				assertEquals("at " + ms + " ms", atOrbit + (atEye - atOrbit) * progress,
					logSize(glide.zoom(after(ms)), cameraUnits), Glide.LOG_SCALE_PER_ZOOM);
			}
			assertTrue("samples on the way: " + between, between > 20);
		}
	}

	private static double logSize(int zoom, double cameraUnits)
	{
		return Glide.LOG_SCALE_PER_ZOOM * zoom - Math.log(MONSTER_UNITS + cameraUnits);
	}

	@Test
	public void reversingContinuesFromWhereItIs()
	{
		Glide glide = glide(GlideSpeed.NORMAL, false);
		long turn = after(0.3 * 250);
		double before = glide.progress(turn);
		glide.reverse(turn);
		assertTrue(glide.isOutward());
		assertEquals(before, glide.progress(turn), 1e-6);
		double last = before;
		for (int ms = 5; ms <= 45; ms += 5)
		{
			double now = glide.progress(turn + ms * 1_000_000L);
			assertTrue("falls at " + ms + " ms", now < last);
			last = now;
		}
		assertFalse("30% of the way takes 30% of the 150 ms out", glide.isDone(turn + 44_000_000));
		assertTrue(glide.isDone(turn + 45_000_001));

		glide.reverse(turn + 20_000_000);
		assertFalse("and back in again", glide.isOutward());
		assertAt("in after all", EYE, glide, after(1000));
	}
}
