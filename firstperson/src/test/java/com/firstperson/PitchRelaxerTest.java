package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.runelite.client.events.ConfigChanged;
import org.junit.Before;
import org.junit.Test;

/** Eye view can look up at once only if the engine's pitch limit was already low, so the plugin keeps it low while it is enabled. */
public class PitchRelaxerTest
{
	private static final int OLD_LIMIT = 1024;
	private PluginRig rig;

	@Before
	public void setUp() throws Exception
	{
		rig = new PluginRig();
	}

	@Test
	public void relaxerIsOnFromPluginStartToPluginStop() throws Exception
	{
		assertFalse(rig.game.pitchRelaxed);
		rig.startPlugin();
		assertTrue("after start", rig.game.pitchRelaxed);
		rig.pressToggleKey();
		assertTrue("first person on", rig.game.pitchRelaxed);
		rig.set("firstperson", "relaxPitch", false);
		rig.runClientThread();
		assertTrue("Relax pitch off", rig.game.pitchRelaxed);
		rig.pressToggleKey();
		assertTrue("first person off", rig.game.pitchRelaxed);
		rig.stopPlugin();
		assertFalse("after stop", rig.game.pitchRelaxed);
	}

	@Test
	public void stoppingGivesBackTheCameraPluginsChoice() throws Exception
	{
		assertFalse("neither set", relaxedAfterStop(null, null));
		assertFalse(relaxedAfterStop(false, false));
		assertFalse(relaxedAfterStop(false, true));
		assertFalse(relaxedAfterStop(true, false));
		assertTrue(relaxedAfterStop(true, true));
	}

	private static boolean relaxedAfterStop(Boolean cameraEnabled, Boolean cameraRelaxes) throws Exception
	{
		PluginRig rig = new PluginRig();
		if (cameraEnabled != null)
		{
			rig.set("runelite", "cameraplugin", cameraEnabled);
			rig.set("zoom", "relaxCameraPitch", cameraRelaxes);
		}
		rig.startPlugin();
		rig.pressToggleKey();
		rig.stopPlugin();
		return rig.game.pitchRelaxed;
	}

	@Test
	public void cameraPluginCannotSwitchItOff() throws Exception
	{
		rig.startPlugin();
		rig.startCameraPlugin();
		assertTrue("Camera plugin started", rig.game.pitchRelaxed);
		rig.set("zoom", "invertYaw", true);
		rig.runClientThread();
		assertTrue("Camera plugin setting changed", rig.game.pitchRelaxed);
		rig.stopCameraPlugin();
		assertTrue("Camera plugin stopped", rig.game.pitchRelaxed);
	}

	@Test
	public void cameraPluginCannotSwitchItOffEvenIfTheClientThreadIsQuick() throws Exception
	{
		rig.startPlugin();
		rig.startCameraPlugin();
		rig.eventBus.register(ConfigChanged.class, event -> rig.runClientThread(), 0);
		rig.set("zoom", "invertYaw", true);
		rig.runClientThread();
		assertTrue(rig.game.pitchRelaxed);
	}

	@Test
	public void normalCameraStillStopsAtTheOldLimit() throws Exception
	{
		rig.set("firstperson", "relaxPitch", false);
		rig.startPlugin();
		rig.pressToggleKey();
		assertEquals("entry", OLD_LIMIT, rig.game.pitchTarget);
		rig.lookUpFor(30);
		assertEquals("steering up", OLD_LIMIT, rig.game.pitchTarget);

		rig.game.pitchTarget = 500;
		rig.lookUpFor(30);
		assertEquals("already dragged lower", 500, rig.game.pitchTarget);
		rig.lookDownFor(1);
		assertTrue("steering down moves on from there, got " + rig.game.pitchTarget,
			rig.game.pitchTarget > 500 && rig.game.pitchTarget < OLD_LIMIT);
	}

	@Test
	public void relaxedNormalCameraEntersNearLevel() throws Exception
	{
		rig.startPlugin();
		rig.pressToggleKey();
		assertEquals(300, rig.game.pitchTarget);
	}

	@Test
	public void eyeViewLooksUpToLevel() throws Exception
	{
		rig.set("firstperson", "relaxPitch", false);
		rig.startPlugin();
		rig.pressToggleKey();
		rig.pressEyeKey();
		assertEquals(CameraStateMachine.CamState.EYE, rig.plugin.getCameraState());
		rig.game.pitchTarget = 1500;
		rig.frame();
		rig.lookUpFor(120);
		assertEquals(1, rig.game.pitchTarget);
	}
}
