package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EyeKeyTest
{
	private final EyeKey key = new EyeKey();

	@Test
	public void shortPressIsATapAndLongerIsAHold()
	{
		assertEquals(EyeKey.Release.TAP, releasedAfter(299));
		assertEquals(EyeKey.Release.HOLD, releasedAfter(300));
	}

	private EyeKey.Release releasedAfter(long ms)
	{
		key.pressed(1000);
		key.released(1000 + ms);
		return key.takeRelease();
	}

	@Test
	public void aClickMakesThatPressAHoldAndNotTheNext()
	{
		key.pressed(0);
		key.clickLanded();
		key.released(100);
		assertEquals(EyeKey.Release.HOLD, key.takeRelease());
		assertEquals(EyeKey.Release.TAP, releasedAfter(100));

		key.clickLanded();
		assertEquals("a click with the key up counts for nothing", EyeKey.Release.TAP, releasedAfter(100));
	}

	@Test
	public void eachTakeAnswersOnce()
	{
		key.pressed(0);
		assertTrue(key.takePress());
		assertFalse(key.takePress());
		assertEquals(EyeKey.Release.NONE, key.takeRelease());
		key.released(100);
		assertEquals(EyeKey.Release.TAP, key.takeRelease());
		assertEquals(EyeKey.Release.NONE, key.takeRelease());
	}

	@Test
	public void repeatsWhileHeldAreOnePress()
	{
		key.pressed(0);
		assertTrue(key.takePress());
		key.pressed(250);
		assertFalse(key.takePress());
		key.released(310);
		assertEquals("timed from the first press", EyeKey.Release.HOLD, key.takeRelease());
	}

	@Test
	public void aClearedPressDoesNothingUntilItIsReleased()
	{
		key.pressed(0);
		key.clear();
		assertFalse(key.takePress());
		assertFalse(key.isDown());
		key.pressed(400);
		assertFalse(key.takePress());
		key.released(500);
		assertEquals(EyeKey.Release.NONE, key.takeRelease());
		key.pressed(600);
		assertTrue(key.takePress());
	}

	@Test
	public void clearingWithTheKeyUpKeepsTheNextPress()
	{
		key.pressed(0);
		key.released(100);
		key.clear();
		assertFalse(key.takePress());
		assertEquals(EyeKey.Release.NONE, key.takeRelease());
		key.pressed(200);
		assertTrue(key.takePress());
		assertTrue(key.isDown());
	}

	@Test
	public void aPressThatWasTypedOnlyCountsOnceHeld()
	{
		key.pressedIntoChat(0);
		assertFalse(key.takePress());
		assertFalse(key.takeHeldPress(299));
		assertFalse("not acted on yet", key.isDown());
		assertTrue(key.takeHeldPress(300));
		assertFalse(key.takeHeldPress(301));
		assertTrue(key.isDown());
		key.released(320);
		assertEquals(EyeKey.Release.HOLD, key.takeRelease());

		key.pressedIntoChat(1000);
		key.released(1100);
		assertFalse(key.takeHeldPress(1400));
		assertEquals(EyeKey.Release.NONE, key.takeRelease());
	}
}
