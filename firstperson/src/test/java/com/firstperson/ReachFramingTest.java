package com.firstperson;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Expected zooms are the plan's table, worked out from the design's two limits: same size on screen, and the head in view. */
public class ReachFramingTest
{
	private static int zoom(int viewportHeight, double targetUnits, double targetHeight)
	{
		return ReachFraming.zoom(128, 472, viewportHeight, 400, targetUnits, targetHeight, 85);
	}

	@Test
	public void showsTheHeadWhenKeepingTheSizeWouldCutItOff()
	{
		assertEquals(542, zoom(600, 200, 240), 1);
		assertEquals(321, zoom(600, 300, 400), 1);
	}

	@Test
	public void keepsTheTargetTheSameSizeWhenTheHeadFits()
	{
		assertEquals(667, zoom(1200, 200, 240), 1);
		assertEquals(322, zoom(1200, 1200, 240), 1);
	}

	@Test
	public void staysWithinTheZoomRange()
	{
		assertEquals("a tower right in front of you", 128, zoom(300, 100, 2000));
		assertEquals("already zoomed in", 896, ReachFraming.zoom(800, 2922, 4000, 400, 200, 100, 85));
	}
}
