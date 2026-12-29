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
		return glide(speed, GlideStyle.SMOOTH, outward);
	}

	private static Glide glide(GlideSpeed speed, GlideStyle style, boolean outward)
	{
		return new Glide(ORBIT, EYE, MONSTER_UNITS, speed, style, outward, START);
	}

	private static long after(double ms)
	{
		return START + Math.round(ms * 1_000_000);
	}

	@Test
	public void endsAreExact()
	{
		for (GlideStyle style : GlideStyle.values())
		{
			for (GlideSpeed speed : GlideSpeed.values())
			{
				assertEndsAreExact(speed, style, false);
				assertEndsAreExact(speed, style, true);
			}
		}
	}

	private static void assertEndsAreExact(GlideSpeed speed, GlideStyle style, boolean outward)
	{
		String which = speed + " " + style + (outward ? " out" : " in");
		int ms = outward ? speed.outMs : speed.inMs;
		Glide glide = glide(speed, style, outward);
		if (speed != GlideSpeed.OFF)
		{
			assertAt(which + " start", outward ? EYE : ORBIT, glide, START);
			assertFalse(which, glide.isDone(after(ms - 1)));
		}
		assertAt(which + " end", outward ? ORBIT : EYE, glide, after(ms));
		assertTrue(which, glide.isDone(after(ms)));
		assertAt(which + " later", outward ? ORBIT : EYE, glide, after(ms + 5000));
	}

	@Test
	public void theStylesTravelDifferently()
	{
		for (boolean outward : new boolean[]{false, true})
		{
			assertTrue("gentle leaves later", travelled(GlideStyle.GENTLE, 0.2, outward) < travelled(GlideStyle.SMOOTH, 0.2, outward) - 0.03);
			assertTrue("and arrives earlier", travelled(GlideStyle.GENTLE, 0.8, outward) > travelled(GlideStyle.SMOOTH, 0.8, outward) + 0.03);
			assertTrue("soft landing leaves at once", travelled(GlideStyle.SOFT_LANDING, 0.2, outward) > 0.4);
			assertTrue("and slows into place", travelled(GlideStyle.SOFT_LANDING, 0.9, outward) - travelled(GlideStyle.SOFT_LANDING, 0.8, outward) < 0.01);
		}
	}

	private static double travelled(GlideStyle style, double timeFraction, boolean outward)
	{
		int ms = outward ? GlideSpeed.SLOW.outMs : GlideSpeed.SLOW.inMs;
		double progress = glide(GlideSpeed.SLOW, style, outward).progress(after(ms * timeFraction));
		return outward ? 1 - progress : progress;
	}

	@Test
	public void rushShrinksTheMonsterOnTheWayAndNeverLeavesTheZoomRange()
	{
		Glide rush = glide(GlideSpeed.SLOW, GlideStyle.RUSH, false);
		Glide smooth = glide(GlideSpeed.SLOW, GlideStyle.SMOOTH, false);
		assertTrue("halfway", rush.zoom(after(200)) < smooth.zoom(after(200)) - 60);
		Framing widest = new Framing(EYE.zoom, 1024, 1229);
		Glide fromWidest = new Glide(widest, EYE, MONSTER_UNITS, GlideSpeed.SLOW, GlideStyle.RUSH, false, START);
		for (int ms = 0; ms <= 400; ms += 5)
		{
			assertTrue("at " + ms + " ms", fromWidest.zoom(after(ms)) >= EYE.zoom);
		}
	}

	private static void assertAt(String when, Framing expected, Glide glide, long now)
	{
		assertEquals(when + " zoom", expected.zoom, glide.zoom(now));
		assertEquals(when + " pitch", expected.pitch, glide.pitch(now));
		assertEquals(when + " progress", glide.isOutward() == glide.isDone(now) ? 0 : 1, glide.progress(now), 0);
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
	public void reversingNeverJumpsInAnyStyle()
	{
		for (GlideStyle style : GlideStyle.values())
		{
			for (boolean outward : new boolean[]{false, true})
			{
				Glide glide = glide(GlideSpeed.SLOW, style, outward);
				long turn = after(70);
				double progress = glide.progress(turn);
				int zoom = glide.zoom(turn);
				glide.reverse(turn);
				assertEquals(style + " progress", progress, glide.progress(turn), 1e-6);
				assertEquals(style + " zoom", zoom, glide.zoom(turn), 1);
			}
		}
	}

	@Test
	public void bendingGoesStraightToTheOtherCameraWithoutAJump()
	{
		for (GlideStyle style : GlideStyle.values())
		{
			for (int turnMs : new int[] {0, 30, 100, 200, 239})
			{
				for (Framing own : new Framing[] {new Framing(300, 300, 850), new Framing(600, 300, 850), new Framing(1000, 1500, 1150), EYE, ORBIT})
				{
					assertBends(style, turnMs, own);
				}
			}
		}
	}

	private static void assertBends(GlideStyle style, int turnMs, Framing own)
	{
		String which = style + " at " + turnMs + " ms to " + own.zoom;
		Glide glide = glide(GlideSpeed.SLOW, style, true);
		long turn = after(turnMs);
		int zoom = glide.zoom(turn);
		int pitch = glide.pitch(turn);
		glide.bendTowards(own, turn);
		assertEquals(which, zoom, glide.zoom(turn), 1);
		assertEquals(which, pitch, glide.pitch(turn), 1);
		boolean tiltsDown = own.pitch > pitch;
		int last = pitch;
		for (int ms = turnMs; ms <= 240; ms += 5)
		{
			int now = glide.pitch(after(ms));
			assertTrue(which + " tilts one way, at " + ms, tiltsDown ? now >= last && now <= own.pitch : now <= last && now >= own.pitch);
			last = now;
		}
		assertFalse(which, glide.isDone(after(239)));
		assertTrue(which, glide.isDone(after(240)));
		assertAt(which, own, glide, after(240));

		glide = glide(GlideSpeed.SLOW, style, true);
		glide.bendTowards(own, turn);
		long back = after(turnMs + (240 - turnMs) / 2);
		zoom = glide.zoom(back);
		pitch = glide.pitch(back);
		glide.reverse(back);
		assertEquals(which + " and back", zoom, glide.zoom(back), 1);
		assertEquals(which + " and back", pitch, glide.pitch(back), 1);
		assertAt(which + " and back", EYE, glide, after(1000));
	}

	@Test
	public void bendingKeepsTheSpeedItHas()
	{
		Glide glide = glide(GlideSpeed.SLOW, true);
		double before = glide.pitch(after(100)) - glide.pitch(after(90));
		glide.bendTowards(new Framing(600, 1500, 1150), after(100));
		double next = glide.pitch(after(110)) - glide.pitch(after(100));
		assertTrue("moving, " + before, Math.abs(before) > 10);
		assertEquals(before, next, Math.abs(before) * 0.35);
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
