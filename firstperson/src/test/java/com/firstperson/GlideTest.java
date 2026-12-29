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

	private static Glide glide(boolean outward)
	{
		return new Glide(ORBIT, EYE, MONSTER_UNITS, false, outward, START);
	}

	private static long after(double ms)
	{
		return START + Math.round(ms * 1_000_000);
	}

	@Test
	public void endsAreExact()
	{
		for (boolean outward : new boolean[]{false, true})
		{
			String which = outward ? "out" : "in";
			int ms = outward ? 400 : 650;
			Glide glide = glide(outward);
			assertAt(which + " start", outward ? EYE : ORBIT, glide, START);
			assertFalse(which, glide.isDone(after(ms - 1)));
			assertAt(which + " end", outward ? ORBIT : EYE, glide, after(ms));
			assertTrue(which, glide.isDone(after(ms)));
			assertAt(which + " later", outward ? ORBIT : EYE, glide, after(ms + 5000));

			Glide cut = new Glide(ORBIT, EYE, MONSTER_UNITS, true, outward, START);
			assertAt(which + " cut", outward ? ORBIT : EYE, cut, START);
			assertTrue(which + " cut", cut.isDone(START));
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
		Glide glide = glide(false);
		assertEquals(0.5, glide.progress(after(325)), 1e-9);
		assertTrue(glide.progress(after(65)) < 0.05);
		assertTrue(glide.progress(after(585)) > 0.95);
	}

	@Test
	public void sizeOnScreenChangesEvenly()
	{
		for (boolean outward : new boolean[]{false, true})
		{
			Glide glide = glide(outward);
			double atOrbit = logSize(ORBIT.zoom, ORBIT.cameraUnits);
			double atEye = logSize(EYE.zoom, EYE.cameraUnits);
			int between = 0;
			for (int ms = 0; ms <= 650; ms += 10)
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
	public void reversingNeverJumps()
	{
		for (boolean outward : new boolean[]{false, true})
		{
			Glide glide = glide(outward);
			long turn = after(110);
			double progress = glide.progress(turn);
			int zoom = glide.zoom(turn);
			glide.reverse(turn);
			assertEquals("progress", progress, glide.progress(turn), 1e-6);
			assertEquals("zoom", zoom, glide.zoom(turn), 1);
		}
	}

	@Test
	public void bendingGoesStraightToTheOtherCameraWithoutAJump()
	{
		for (int turnMs : new int[] {0, 50, 150, 300, 399})
		{
			for (Framing own : new Framing[] {new Framing(300, 300, 850), new Framing(600, 300, 850), new Framing(1000, 1500, 1150), EYE, ORBIT})
			{
				assertBends(turnMs, own);
			}
		}
	}

	private static void assertBends(int turnMs, Framing own)
	{
		String which = "at " + turnMs + " ms to " + own.zoom;
		Glide glide = glide(true);
		long turn = after(turnMs);
		int zoom = glide.zoom(turn);
		int pitch = glide.pitch(turn);
		glide.bendTowards(own, turn);
		assertEquals(which, zoom, glide.zoom(turn), 1);
		assertEquals(which, pitch, glide.pitch(turn), 1);
		boolean tiltsDown = own.pitch > pitch;
		int last = pitch;
		for (int ms = turnMs; ms <= 400; ms += 5)
		{
			int now = glide.pitch(after(ms));
			assertTrue(which + " tilts one way, at " + ms, tiltsDown ? now >= last && now <= own.pitch : now <= last && now >= own.pitch);
			last = now;
		}
		assertFalse(which, glide.isDone(after(399)));
		assertTrue(which, glide.isDone(after(400)));
		assertAt(which, own, glide, after(400));

		glide = glide(true);
		glide.bendTowards(own, turn);
		long back = after(turnMs + (400 - turnMs) / 2);
		zoom = glide.zoom(back);
		pitch = glide.pitch(back);
		glide.reverse(back);
		assertEquals(which + " and back", zoom, glide.zoom(back), 1);
		assertEquals(which + " and back", pitch, glide.pitch(back), 1);
		assertAt(which + " and back", EYE, glide, after(1100));
	}

	@Test
	public void bendingKeepsTheSpeedItHas()
	{
		Glide glide = glide(true);
		double before = glide.pitch(after(160)) - glide.pitch(after(150));
		glide.bendTowards(new Framing(600, 1500, 1150), after(160));
		double next = glide.pitch(after(170)) - glide.pitch(after(160));
		assertTrue("moving, " + before, Math.abs(before) > 10);
		assertEquals(before, next, Math.abs(before) * 0.35);
	}

	@Test
	public void reversingContinuesFromWhereItIs()
	{
		Glide glide = glide(false);
		long turn = after(0.3 * 650);
		double before = glide.progress(turn);
		glide.reverse(turn);
		assertTrue(glide.isOutward());
		assertEquals(before, glide.progress(turn), 1e-6);
		double last = before;
		for (int ms = 5; ms <= 120; ms += 10)
		{
			double now = glide.progress(turn + ms * 1_000_000L);
			assertTrue("falls at " + ms + " ms", now < last);
			last = now;
		}
		assertFalse("30% of the way takes 30% of the 400 ms out", glide.isDone(turn + 119_000_000));
		assertTrue(glide.isDone(turn + 120_000_001));

		glide.reverse(turn + 50_000_000);
		assertFalse("and back in again", glide.isOutward());
		assertAt("in after all", EYE, glide, after(1000));
	}
}
