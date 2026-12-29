package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Container;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import net.runelite.api.NPC;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.InteractingChanged;
import org.junit.Test;

/** Turning to face an opponent gives way to the player, however they steer. */
public class FaceOpponentTest
{
	private static final int NORTH = 0;
	private static final int WEST = 4096;

	private final NPC giantToTheNorth = FakeClient.proxy(NPC.class, (name, args) ->
	{
		switch (name)
		{
			case "getCombatLevel": return 28;
			case "getLocalLocation": return new LocalPoint(6400, 6400 + 128, -1);
			default: return null;
		}
	});

	private PluginRig fightingWhileFacing(int yaw) throws Exception
	{
		PluginRig rig = new PluginRig();
		rig.startPlugin();
		rig.pressToggleKey();
		rig.game.yawTarget = yaw;
		rig.game.opponent = giantToTheNorth;
		rig.eventBus.post(new InteractingChanged(rig.game.player, giantToTheNorth));
		rig.frame();
		return rig;
	}

	@Test
	public void turnsToTheOpponentWhenNobodySteers() throws Exception
	{
		PluginRig rig = fightingWhileFacing(WEST);
		for (int i = 0; i < 100; i++)
		{
			frameLasting(1000.0 / 50, rig);
		}
		assertTrue("yaw " + rig.game.yawTarget, rig.game.yawTarget <= AutoCameraWriter.FACE_TURN_DONE_JAU14);
	}

	@Test
	public void arrowKeysAreNeverPulledBack() throws Exception
	{
		for (int fps : new int[]{20, 30, 50, 100, 144, 240})
		{
			PluginRig rig = fightingWhileFacing(NORTH);
			FirstPersonLookHandler look = rig.plugin.getLookHandler();
			look.keyPressed(leftKey(KeyEvent.KEY_PRESSED));
			rig.frame();
			for (int i = 0; i < fps; i++)
			{
				int before = rig.game.yawTarget;
				frameLasting(1000.0 / fps, rig);
				int turned = rig.game.yawTarget - before;
				assertTrue("frame " + i + " at " + fps + " fps turned " + turned, turned > 0);
			}
			look.keyReleased(leftKey(KeyEvent.KEY_RELEASED));
			int letGoAt = rig.game.yawTarget;
			for (int i = 0; i < fps; i++)
			{
				frameLasting(1000.0 / fps, rig);
			}
			assertEquals("stays where you left it at " + fps + " fps", letGoAt, rig.game.yawTarget);
		}
	}

	private static void frameLasting(double ms, PluginRig rig) throws Exception
	{
		long length = (long) (ms * 1_000_000);
		startClock(rig.plugin.getLookHandler(), rig.plugin.nanoClock.getAsLong() - length);
		Field writer = FirstPersonPlugin.class.getDeclaredField("autoWriter");
		writer.setAccessible(true);
		startClock(writer.get(rig.plugin), System.nanoTime() - length);
		rig.frame();
	}

	private static void startClock(Object owner, long nanos) throws Exception
	{
		Field last = owner.getClass().getDeclaredField("lastFrameNanos");
		last.setAccessible(true);
		last.setLong(owner, nanos);
	}

	private static KeyEvent leftKey(int id)
	{
		return new KeyEvent(new Container(), id, 0, 0, KeyEvent.VK_LEFT, KeyEvent.CHAR_UNDEFINED);
	}
}
