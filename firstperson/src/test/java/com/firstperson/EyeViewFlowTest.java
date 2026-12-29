package com.firstperson;

import static com.firstperson.CameraStateMachine.CamState.EYE;
import static com.firstperson.CameraStateMachine.CamState.OFF;
import static com.firstperson.CameraStateMachine.CamState.ORBIT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.runelite.api.GameState;
import net.runelite.api.Hitsplat;
import net.runelite.api.NPC;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.events.ConfigChanged;
import org.junit.Before;
import org.junit.Test;

/** ADR-0003 and ADR-0004, played through the real plugin: what the eye view key, fights, boats, logouts and errors do to the view. */
public class EyeViewFlowTest
{
	private static final int MODE_NORMAL = 0;
	private static final int MODE_DETACHED = 1;

	private final NPC goblin = FakeClient.proxy(NPC.class, (name, args) -> name.equals("getCombatLevel") ? 2 : null);
	private PluginRig rig;

	@Before
	public void setUp() throws Exception
	{
		rig = started();
	}

	private static PluginRig started() throws Exception
	{
		PluginRig rig = new PluginRig();
		rig.startPlugin();
		return rig;
	}

	private static PluginRig in(CameraStateMachine.CamState view) throws Exception
	{
		PluginRig rig = started();
		if (view == ORBIT)
		{
			rig.pressToggleKey();
		}
		else if (view == EYE)
		{
			rig.pressEyeKey();
		}
		assertView(view, rig);
		return rig;
	}

	private static void assertView(CameraStateMachine.CamState expected, PluginRig rig)
	{
		assertView("", expected, rig);
	}

	private static void assertView(String when, CameraStateMachine.CamState expected, PluginRig rig)
	{
		assertEquals(when, expected, rig.plugin.getCameraState());
		assertEquals(when + ": engine camera mode", expected == EYE ? MODE_DETACHED : MODE_NORMAL, rig.game.cameraMode);
	}

	@Test
	public void threeFromNormalPlayGoesToEyeView()
	{
		assertView(OFF, rig);
		rig.pressEyeKey();
		assertView(EYE, rig);
		rig.pressEyeKey();
		assertView(ORBIT, rig);
		rig.pressEyeKey();
		assertView(EYE, rig);
	}

	@Test
	public void theToggleKeyStillGoesToTheNormalCamera()
	{
		rig.pressToggleKey();
		assertView(ORBIT, rig);
		rig.pressToggleKey();
		assertView(OFF, rig);
	}

	@Test
	public void theToggleKeyLeavesEyeViewAltogether()
	{
		rig.pressEyeKey();
		rig.pressToggleKey();
		assertView(OFF, rig);
	}

	@Test
	public void turningOffGivesBackTheZoomFromBeforeEyeView()
	{
		rig.game.varcs.put(VarClientID.CAMERA_ZOOM_SMALL_MAX, 896);
		rig.game.varcs.put(VarClientID.CAMERA_ZOOM_BIG_MAX, 896);
		rig.game.varcs.put(VarClientID.CAMERA_ZOOM_SMALL, 700);
		rig.game.varcs.put(VarClientID.CAMERA_ZOOM_BIG, 700);
		rig.pressEyeKey();
		rig.pressToggleKey();
		assertEquals(700, rig.game.zoom);
		assertEquals(896, (int) rig.game.varcs.get(VarClientID.CAMERA_ZOOM_SMALL_MAX));
	}

	@Test
	public void enteringFromNormalPlayKeepsTheDirectionOnScreen()
	{
		rig.game.drawnYaw = 3000;
		rig.game.yawTarget = 9000;
		rig.pressEyeKey();
		assertEquals(3000, rig.game.yawTarget);
	}

	@Test
	public void typingThreeReachesTheGame() throws Exception
	{
		for (CameraStateMachine.CamState view : List.of(OFF, ORBIT, EYE))
		{
			PluginRig dialogue = in(view);
			dialogue.game.widgets.put(InterfaceID.Chatbox.MES_LAYER_HIDE, FakeClient.hiddenWidget());
			assertLeftToTheGame("dialogue", view, dialogue);

			PluginRig options = in(view);
			options.game.widgets.put(InterfaceID.Chatmenu.OPTIONS, FakeClient.visibleWidget());
			assertLeftToTheGame("dialogue options", view, options);

			PluginRig amount = in(view);
			amount.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.hiddenWidget());
			assertLeftToTheGame("amount box", view, amount);

			PluginRig pin = in(view);
			pin.game.widgets.put(InterfaceID.BankpinKeypad.UNIVERSE, FakeClient.visibleWidget());
			assertLeftToTheGame("bank pin", view, pin);

			PluginRig search = in(view);
			search.game.inputFieldFocused = true;
			assertLeftToTheGame("search box", view, search);

			PluginRig map = in(view);
			map.game.widgets.put(InterfaceID.Worldmap.MAPLIST_DISPLAY, FakeClient.visibleWidget());
			map.game.varcs.put(VarClientID.WORLDMAP_SEARCHING, 1);
			assertLeftToTheGame("map search", view, map);

			PluginRig report = in(view);
			report.game.widgets.put(InterfaceID.Reportabuse.UNIVERSE, FakeClient.visibleWidget());
			assertLeftToTheGame("report form", view, report);
		}
		for (CameraStateMachine.CamState view : List.of(OFF, ORBIT))
		{
			PluginRig chatting = in(view);
			chatting.game.chatLine = "w";
			assertLeftToTheGame("chat text", view, chatting);
		}
	}

	private static PluginRig talking(CameraStateMachine.CamState view, int keyCode, char character) throws Exception
	{
		PluginRig rig = in(view);
		rig.bindEyeKey(keyCode, character);
		rig.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.hiddenWidget());
		return rig;
	}

	private static PluginRig talking(CameraStateMachine.CamState view) throws Exception
	{
		return talking(view, KeyEvent.VK_BACK_QUOTE, '`');
	}

	@Test
	public void aSpareKeyChangesTheViewInADialogue() throws Exception
	{
		for (CameraStateMachine.CamState view : List.of(OFF, ORBIT, EYE))
		{
			PluginRig dialogue = talking(view);
			PluginRig options = in(view);
			options.bindEyeKey(KeyEvent.VK_BACK_QUOTE, '`');
			options.game.widgets.put(InterfaceID.Chatmenu.OPTIONS, FakeClient.visibleWidget());
			for (PluginRig rig : List.of(dialogue, options))
			{
				assertFalse("from " + view, rig.eyeKeyDown());
				rig.eyeKeyUp();
				rig.passMs(150);
				assertView("from " + view, view == EYE ? ORBIT : EYE, rig);
			}
		}
	}

	@Test
	public void aKeyThatCouldBeAnAnswerStaysTheGames() throws Exception
	{
		for (CameraStateMachine.CamState view : List.of(OFF, ORBIT, EYE))
		{
			assertLeftToTheGame("0", view, talking(view, KeyEvent.VK_0, '0'));
			assertLeftToTheGame("9", view, talking(view, KeyEvent.VK_9, '9'));
			assertLeftToTheGame("number pad 0", view, talking(view, KeyEvent.VK_NUMPAD0, '0'));
			assertLeftToTheGame("number pad 9", view, talking(view, KeyEvent.VK_NUMPAD9, '9'));
			assertLeftToTheGame("space", view, talking(view, KeyEvent.VK_SPACE, ' '));
			assertLeftToTheGame("the 3 key typing a quote", view, talking(view, KeyEvent.VK_3, '"'));
			assertLeftToTheGame("a key that types 3", view, talking(view, KeyEvent.VK_QUOTEDBL, '3'));
		}
	}

	@Test
	public void aRemappedKeyCountsAsWhatItWasAndWhatItBecame() throws Exception
	{
		assertLeftToTheGame("` turned into space", OFF, talkingWithRemappedKey(KeyEvent.VK_BACK_QUOTE, '`', KeyEvent.VK_SPACE));
		assertLeftToTheGame("3 turned into F3", OFF, talkingWithRemappedKey(KeyEvent.VK_3, '3', KeyEvent.VK_F3));
		assertLeftToTheGame("number pad 3 turned into F3", OFF, talkingWithRemappedKey(KeyEvent.VK_NUMPAD3, '3', KeyEvent.VK_F3));
	}

	private static PluginRig talkingWithRemappedKey(int keyCode, char character, int remappedTo) throws Exception
	{
		PluginRig rig = new PluginRig();
		rig.remapEyeKeyTo(remappedTo);
		rig.startPlugin();
		rig.bindEyeKey(keyCode, character);
		rig.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.hiddenWidget());
		return rig;
	}

	@Test
	public void aSpareKeyTypesInABox() throws Exception
	{
		for (CameraStateMachine.CamState view : List.of(OFF, ORBIT, EYE))
		{
			for (int mode : new int[] {7, -3})
			{
				PluginRig typing = talking(view);
				typing.game.varcs.put(VarClientID.MESLAYERMODE, mode);
				assertLeftToTheGame("box of kind " + mode, view, typing);
			}
			PluginRig pin = in(view);
			pin.bindEyeKey(KeyEvent.VK_BACK_QUOTE, '`');
			pin.game.widgets.put(InterfaceID.BankpinKeypad.UNIVERSE, FakeClient.visibleWidget());
			assertLeftToTheGame("bank pin", view, pin);
		}
	}

	@Test
	public void aStuckTypingModeDoesNotBlockTheWayOut() throws Exception
	{
		rig = in(EYE);
		rig.game.varcs.put(VarClientID.MESLAYERMODE, 7);
		rig.pressEyeKey();
		assertView(ORBIT, rig);
	}

	@Test
	public void aCutsceneCanBeLeftButNotEntered() throws Exception
	{
		for (PluginRig scene : List.of(in(OFF), in(ORBIT), talking(OFF), talking(ORBIT)))
		{
			CameraStateMachine.CamState before = scene.plugin.getCameraState();
			scene.game.varbits.put(VarbitID.CUTSCENE_STATUS, 1);
			scene.pressEyeKey();
			assertView("no way in", before, scene);
			scene.game.varbits.put(VarbitID.CUTSCENE_STATUS, 0);
			scene.pressEyeKey();
			assertView("afterwards", EYE, scene);
		}
		for (PluginRig scene : List.of(in(EYE), talking(EYE)))
		{
			scene.game.varbits.put(VarbitID.CUTSCENE_STATUS, 1);
			scene.pressEyeKey();
			assertView("the way out", ORBIT, scene);
		}
	}

	@Test
	public void aDialogueOpeningOrClosingDoesNotSplitAPress() throws Exception
	{
		rig = talking(ORBIT);
		assertFalse(rig.eyeKeyDown());
		rig.game.varcs.put(VarClientID.MESLAYERMODE, 7);
		assertFalse("the repeat stays ours", rig.eyeKeyDown());
		rig.eyeKeyUp();
		assertFalse(rig.plugin.eyeKey.isDown());
		rig.passMs(250);
		assertView("one press, one change", EYE, rig);

		assertTrue("typing", rig.eyeKeyDown());
		rig.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.visibleWidget());
		assertTrue("the repeat stays the game's", rig.eyeKeyDown());
		rig.eyeKeyUp();
		assertView(EYE, rig);
	}

	private static void assertLeftToTheGame(String what, CameraStateMachine.CamState view, PluginRig rig)
	{
		String when = what + " open in " + view;
		assertTrue(when, rig.eyeKeyDown());
		assertView(when, view, rig);
		rig.passMs(400);
		assertTrue(when + ", repeat", rig.eyeKeyDown());
		rig.eyeKeyUp();
		assertView(when + ", released", view, rig);
	}

	@Test
	public void theKeyIsOursWhenNothingIsBeingTyped() throws Exception
	{
		for (CameraStateMachine.CamState view : List.of(OFF, ORBIT, EYE))
		{
			PluginRig rig = in(view);
			assertFalse("from " + view, rig.eyeKeyDown());
			assertFalse("repeat from " + view, rig.eyeKeyDown());
			rig.passMs(150);
			assertView("from " + view, view == EYE ? ORBIT : EYE, rig);
		}
	}

	@Test
	public void otherKeysTypeWhileThreeIsHeld()
	{
		rig.eyeKeyDown();
		assertTrue(rig.typeReachesGame('w'));
		rig.eyeKeyUp();
		assertTrue("and three does again once released", rig.typeReachesGame('3'));
	}

	@Test
	public void holdingThreeLeavesEyeViewWithTextInTheChatLine() throws Exception
	{
		rig = in(EYE);
		rig.game.chatLine = "w";
		assertTrue("a short press types", rig.eyeKeyDown());
		rig.passMs(280);
		rig.eyeKeyUp();
		rig.passMs(400);
		assertView(EYE, rig);

		assertTrue(rig.eyeKeyDown());
		rig.passMs(280);
		assertView("just before the hold counts", EYE, rig);
		assertFalse("a repeat does not type", rig.eyeKeyDown());
		rig.passMs(20);
		rig.passMs(150);
		assertView("held", ORBIT, rig);
		rig.eyeKeyUp();
		assertView("released", ORBIT, rig);
	}

	@Test
	public void aDialogueAnsweredWithThreeDoesNotChangeTheViewOnTheRepeat() throws Exception
	{
		rig = in(ORBIT);
		rig.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.hiddenWidget());
		assertTrue(rig.eyeKeyDown());
		rig.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.visibleWidget());
		rig.eyeKeyDown();
		assertView(ORBIT, rig);
		rig.eyeKeyUp();
		rig.pressEyeKey();
		assertView("a new press", EYE, rig);
	}

	@Test
	public void aReleaseIsAlwaysHandled()
	{
		assertFalse(rig.eyeKeyDown());
		assertTrue(rig.plugin.eyeKey.isDown());
		rig.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.hiddenWidget());
		rig.eyeKeyUp();
		assertFalse(rig.plugin.eyeKey.isDown());
		rig.game.widgets.put(InterfaceID.Chatbox.CHATDISPLAY, FakeClient.visibleWidget());
		rig.pressEyeKey();
		assertView("the next press works", ORBIT, rig);
	}

	@Test
	public void losingFocusOrRebindingEndsThePress()
	{
		rig.eyeKeyDown();
		rig.loseFocus();
		assertFalse(rig.plugin.eyeKey.isDown());
		rig.pressEyeKey();
		assertView("after losing focus", ORBIT, rig);

		rig.eyeKeyDown();
		rig.set("firstperson", "eyeViewKey", net.runelite.client.config.Keybind.NOT_SET);
		rig.eyeKeyUp();
		assertFalse("rebound while held", rig.plugin.eyeKey.isDown());
	}

	@Test
	public void noEyeViewOnABoatOrLoggedOut() throws Exception
	{
		for (CameraStateMachine.CamState view : List.of(OFF, ORBIT))
		{
			PluginRig boat = in(view);
			boat.game.aboard = true;
			boat.pressEyeKey();
			assertView("on a boat", view, boat);
			boat.game.aboard = false;
			boat.pressEyeKey();
			assertView("ashore again", EYE, boat);

			PluginRig loggedOut = in(view);
			loggedOut.enter(GameState.LOGIN_SCREEN);
			assertTrue("a password gets its 3", loggedOut.eyeKeyDown());
			loggedOut.eyeKeyUp();
			assertView("logged out", view, loggedOut);

			PluginRig hopping = in(view);
			hopping.enter(GameState.HOPPING);
			hopping.pressEyeKey();
			assertView("hopping", view, hopping);
		}
	}

	@Test
	public void boardingABoatLandsInTheNormalCamera()
	{
		rig.pressEyeKey();
		float eyeEast = rig.game.focalEast;
		rig.game.aboard = true;
		rig.game.focalEast = eyeEast + 1;
		rig.beforeRender();
		assertEquals("the eye is not placed from boat coordinates", eyeEast + 1, rig.game.focalEast, 0);
		rig.drawComplete();
		assertView(ORBIT, rig);
	}

	@Test
	public void beingAttackedKeepsYouInEyeView()
	{
		rig.pressEyeKey();
		for (Runnable attack : attacks(rig))
		{
			attack.run();
			rig.frame();
			assertView(EYE, rig);
		}
	}

	@Test
	public void beingAttackedDropsYouIfYouAskedForIt() throws Exception
	{
		for (int kind = 0; kind < 3; kind++)
		{
			PluginRig rig = in(EYE);
			rig.set("firstperson", "autoDropOnCombat", true);
			attacks(rig).get(kind).run();
			assertView("attack " + kind, ORBIT, rig);
		}
	}

	private List<Runnable> attacks(PluginRig rig)
	{
		return List.of(
			() -> rig.eventBus.post(new InteractingChanged(goblin, rig.game.player)),
			() ->
			{
				HitsplatApplied hit = new HitsplatApplied();
				hit.setActor(rig.game.player);
				hit.setHitsplat(FakeClient.proxy(Hitsplat.class, (name, args) -> null));
				rig.eventBus.post(hit);
			},
			() -> rig.eventBus.post(new InteractingChanged(rig.game.player, goblin)));
	}

	@Test
	public void aKeyHeldThroughAnAutomaticExitDoesNothingUntilReleased() throws Exception
	{
		rig.set("firstperson", "autoDropOnCombat", true);
		rig.eyeKeyDown();
		assertView(EYE, rig);
		attacks(rig).get(0).run();
		assertView(ORBIT, rig);
		rig.eyeKeyDown();
		assertView("repeat", ORBIT, rig);
		rig.eyeKeyUp();
		assertView("release", ORBIT, rig);
		rig.pressEyeKey();
		assertView("new press", EYE, rig);
	}

	@Test
	public void aPressOvertakenByAnAutomaticExitDoesNotGoStraightBackIn() throws Exception
	{
		rig = in(EYE);
		rig.set("firstperson", "autoDropOnCombat", true);
		rig.plugin.eyeKey.pressed(0);
		attacks(rig).get(0).run();
		rig.frame();
		assertView(ORBIT, rig);
	}

	@Test
	public void aForcedExitWorksWhenAutomaticSwitchesAreUsedUp()
	{
		CameraStateMachine machine = new CameraStateMachine(rig.game.client);
		machine.submit(CameraStateMachine.CamEvent.ACTIVATE_EYE, 0);
		for (int i = 0; i < CameraStateMachine.GOV_BUDGET / 2; i++)
		{
			machine.submit(CameraStateMachine.CamEvent.COMBAT, 0);
			machine.submit(CameraStateMachine.CamEvent.AUTO_RETURN, 0);
		}
		assertEquals("used up", EYE, machine.submit(CameraStateMachine.CamEvent.COMBAT, 0));
		assertEquals(ORBIT, machine.submit(CameraStateMachine.CamEvent.FORCED_EXIT, 0));
		assertEquals(MODE_NORMAL, rig.game.cameraMode);
	}

	@Test
	public void logoutLandsInTheNormalCamera() throws Exception
	{
		for (GameState leaving : List.of(GameState.LOGIN_SCREEN, GameState.HOPPING))
		{
			PluginRig rig = in(EYE);
			rig.enter(leaving);
			assertView(leaving.name(), ORBIT, rig);
			rig.enter(GameState.LOGGED_IN);
			rig.pressEyeKey();
			assertView("back after " + leaving, EYE, rig);
		}
		rig = in(EYE);
		rig.enter(GameState.LOADING);
		assertView("LOADING", EYE, rig);
	}

	@Test
	public void aKeyHeldThroughALogoutWorksOnTheNextPress()
	{
		rig.eyeKeyDown();
		rig.enter(GameState.LOGIN_SCREEN);
		rig.eyeKeyUp();
		rig.enter(GameState.LOGGED_IN);
		rig.pressEyeKey();
		assertView(EYE, rig);
	}

	@Test
	public void anErrorInAnEyeFrameLandsInTheNormalCamera() throws Exception
	{
		rig = in(EYE);
		rig.game.failNext("getLocalPlayer");
		rig.beforeRender();
		rig.drawComplete();
		assertRecoveredFrom("placing the eye", rig);

		rig = in(EYE);
		rig.beforeRender();
		rig.game.failNext("getLocalPlayer");
		rig.drawComplete();
		assertRecoveredFrom("the frame driver", rig);

		rig = in(EYE);
		rig.beforeRender();
		rig.game.failNext("getLocalPlayer");
		assertTrue("an error hides nothing", rig.draws(goblin));
		rig.drawComplete();
		assertRecoveredFrom("the render callback", rig);

		rig = in(EYE);
		rig.plugin.getLookHandler().setLookHeld(true);
		rig.frame();
		rig.game.failNext("getMouseCanvasPosition");
		rig.frame();
		assertRecoveredFrom("steering", rig);
	}

	private static void assertRecoveredFrom(String where, PluginRig rig)
	{
		assertView("error in " + where, ORBIT, rig);
		rig.pressEyeKey();
		assertView("next press after an error in " + where, EYE, rig);
	}

	@Test
	public void anErrorWhileEnteringLandsInTheNormalCamera()
	{
		rig.game.failNext("runScript");
		rig.pressEyeKey();
		assertView(ORBIT, rig);
		rig.pressEyeKey();
		assertView("next press", EYE, rig);
	}

	@Test
	public void anErrorBeforeEnteringLeavesNormalPlayAlone()
	{
		rig.game.failNext("getVarcIntValue");
		rig.pressEyeKey();
		assertView(OFF, rig);
		assertFalse(rig.plugin.isActive());
		rig.pressEyeKey();
		assertView("next press", EYE, rig);
	}

	@Test
	public void aPressDoesNotOutliveThePlugin() throws Exception
	{
		rig.eyeKeyDown();
		rig.stopPlugin();
		assertView("stopped", OFF, rig);
		rig.startPlugin();
		rig.frame();
		assertView("started again", OFF, rig);
		rig.pressEyeKey();
		assertView("next press", EYE, rig);
	}

	@Test
	public void aPressStillWaitingWhenThePluginStopsIsForgotten() throws Exception
	{
		rig.plugin.eyeKey.pressed(0);
		rig.stopPlugin();
		rig.startPlugin();
		rig.frame();
		assertView(OFF, rig);
	}

	@Test
	public void theAutomaticReturnDoesNotHappenOnABoat() throws Exception
	{
		assertView(EYE, returnedAfterAFight(false));
		assertView(ORBIT, returnedAfterAFight(true));
	}

	private PluginRig returnedAfterAFight(boolean aboard) throws Exception
	{
		PluginRig rig = in(EYE);
		rig.set("firstperson", "autoDropOnCombat", true);
		attacks(rig).get(0).run();
		assertView(ORBIT, rig);
		rig.game.aboard = aboard;
		rig.frame();
		Thread.sleep(3050);
		rig.frame();
		return rig;
	}

	@Test
	public void theAutomaticReturnIsACut() throws Exception
	{
		assertEquals(128, returnedAfterAFight(false).game.zoom);
	}

	private static PluginRig zoomedTo(int zoom) throws Exception
	{
		PluginRig rig = new PluginRig();
		rig.set("firstperson", "lockZoom", false);
		rig.game.setZoomLimit(800);
		rig.game.zoomTo(zoom);
		rig.startPlugin();
		return rig;
	}

	private static double cameraToEyeUnits(PluginRig rig)
	{
		double index = rig.game.drawnPitch / (double) EyeOrbitTables.PITCH_SCALE;
		double[] orbit = EyeCameraDriver.eyeFocalPoint(0, 0, 0, rig.game.yawTarget,
			EyeCameraDriver.sampleTable(EyeOrbitTables.yAxisAbsoluteChange, index),
			EyeCameraDriver.sampleTable(EyeOrbitTables.xAndYAxisChangeWithPitch, index));
		double facing = rig.game.yawTarget * 2 * Math.PI / 16384;
		double east = rig.game.focalEast - orbit[0] - (6400 + 64 * Math.sin(facing));
		double height = rig.game.focalHeight - orbit[1] + 200;
		double north = rig.game.focalNorth - orbit[2] - (6400 - 64 * Math.cos(facing));
		return Math.sqrt(east * east + height * height + north * north);
	}

	private static void normalCameraLooksAt(PluginRig rig, float east, float height, float north)
	{
		rig.game.focalEast = east;
		rig.game.focalHeight = height;
		rig.game.focalNorth = north;
	}

	private static void assertFocus(String when, float east, float height, float north, PluginRig rig)
	{
		assertEquals(when + ": east", east, rig.game.focalEast, 0.5);
		assertEquals(when + ": height", height, rig.game.focalHeight, 0.5);
		assertEquals(when + ": north", north, rig.game.focalNorth, 0.5);
	}

	@Test
	public void glidesInOverAQuarterSecond() throws Exception
	{
		rig = zoomedTo(700);
		rig.game.pitchTarget = 1024;
		normalCameraLooksAt(rig, 6430, -85, 6390);
		rig.eyeKeyDown();
		rig.beforeRender();
		assertFocus("at 0 ms", 6430, -85, 6390, rig);
		assertEquals(700, rig.game.zoom);
		assertEquals(1024, rig.game.pitchTarget);

		rig.playMs(120);
		assertTrue("on the way, " + cameraToEyeUnits(rig), cameraToEyeUnits(rig) > 200);
		assertTrue("tilt on the way, " + rig.game.pitchTarget, rig.game.pitchTarget > 200 && rig.game.pitchTarget < 900);

		rig.passMs(130);
		assertEquals("at 250 ms", 0, cameraToEyeUnits(rig), 1);
		assertEquals(128, rig.game.zoom);
		assertEquals(1, rig.game.pitchTarget);
	}

	@Test
	public void glidesOutToYourOwnView() throws Exception
	{
		rig = zoomedTo(700);
		rig.pressToggleKey();
		rig.game.pitchTarget = 900;
		normalCameraLooksAt(rig, 6500, -85, 6400);
		rig.pressEyeKey();
		rig.playMs(200);

		rig.eyeKeyDown();
		rig.eyeKeyUp();
		rig.passMs(140);
		assertView("at 140 ms", EYE, rig);
		assertTrue("nearly there, " + rig.game.zoom, rig.game.zoom > 650 && rig.game.zoom < 700);
		rig.passMs(10);
		assertView("at 150 ms", ORBIT, rig);
		assertFocus("over the player, wherever the camera trailed on the way in", 6400, -85, 6400, rig);
		assertEquals(700, rig.game.zoom);
		assertEquals(900, rig.game.pitchTarget);
	}

	@Test
	public void leavingAfterEnteringFromNormalPlayGivesThePluginsNormalCamera() throws Exception
	{
		rig.pressEyeKey();
		rig.pressEyeKey();
		assertView(ORBIT, rig);
		assertEquals("Closeness", 1034, rig.game.zoom);
		assertEquals(300, rig.game.pitchTarget);

		rig = zoomedTo(700);
		rig.set("firstperson", "relaxPitch", false);
		rig.pressEyeKey();
		rig.pressEyeKey();
		assertView(ORBIT, rig);
		assertEquals("zoom not locked", 700, rig.game.zoom);
		assertEquals("pitch limit not relaxed", 1024, rig.game.pitchTarget);
	}

	@Test
	public void leavingEyeViewGivesBackThePlayersOwnZoom() throws Exception
	{
		rig = zoomedTo(700);
		rig.pressToggleKey();
		rig.pressEyeKey();
		assertEquals(128, rig.game.zoom);
		rig.pressEyeKey();
		assertEquals(700, rig.game.zoom);
		assertEquals(800, (int) rig.game.varcs.get(VarClientID.CAMERA_ZOOM_SMALL_MAX));
		assertEquals(800, (int) rig.game.varcs.get(VarClientID.CAMERA_ZOOM_BIG_MAX));
	}

	@Test
	public void leavingEyeViewKeepsLockedZoom() throws Exception
	{
		rig.set("firstperson", "zoomCloseness", 1400);
		rig.pressToggleKey();
		rig.pressEyeKey();
		assertEquals(128, rig.game.zoom);
		rig.tapEyeKey();
		rig.passMs(149);
		assertTrue("no jump at the end, " + rig.game.zoom, rig.game.zoom > 1390);
		rig.passMs(1);
		assertEquals(1400, rig.game.zoom);
	}

	@Test
	public void theGlideOutHeadsForTheZoomItWillLandOn() throws Exception
	{
		for (boolean lockedOnEntry : new boolean[]{false, true})
		{
			PluginRig rig = zoomedTo(400);
			rig.set("firstperson", "lockZoom", lockedOnEntry);
			rig.pressEyeKey();
			rig.set("firstperson", "lockZoom", !lockedOnEntry);
			rig.tapEyeKey();
			rig.passMs(149);
			int almost = rig.game.zoom;
			rig.passMs(1);
			assertView(ORBIT, rig);
			assertEquals("locked on entry: " + lockedOnEntry, lockedOnEntry ? 400 : 1034, rig.game.zoom);
			assertEquals("no jump, locked on entry: " + lockedOnEntry, rig.game.zoom, almost, 10);
		}
	}

	@Test
	public void pressingAgainTurnsTheGlideAround() throws Exception
	{
		rig = zoomedTo(700);
		rig.pressToggleKey();
		rig.tapEyeKey();
		rig.passMs(100);
		int zoom = rig.game.zoom;
		rig.tapEyeKey();
		assertEquals("from where it is", zoom, rig.game.zoom);
		rig.passMs(60);
		assertView("back in 40% of 150 ms", ORBIT, rig);
		assertEquals(700, rig.game.zoom);

		rig = in(EYE);
		rig.game.pitchTarget = 600;
		rig.playMs(40);
		rig.tapEyeKey();
		rig.passMs(75);
		rig.tapEyeKey();
		rig.passMs(125);
		rig.playMs(200);
		assertView("back in the eyes", EYE, rig);
		assertEquals(128, rig.game.zoom);
		assertEquals(600, rig.game.pitchTarget);
	}

	@Test
	public void glideOffIsACut() throws Exception
	{
		rig = zoomedTo(700);
		rig.set("firstperson", "glideSpeed", GlideSpeed.OFF);
		rig.game.pitchTarget = 900;
		rig.pressToggleKey();
		rig.game.pitchTarget = 900;
		rig.tapEyeKey();
		assertView(EYE, rig);
		assertEquals(128, rig.game.zoom);
		assertEquals(1, rig.game.pitchTarget);
		rig.frame();
		rig.frame();
		assertEquals(0, cameraToEyeUnits(rig), 1);
		rig.tapEyeKey();
		assertView(ORBIT, rig);
		assertEquals(700, rig.game.zoom);
		assertEquals(900, rig.game.pitchTarget);
	}

	private interface Exit
	{
		void happens(PluginRig rig) throws Exception;
	}

	@Test
	public void forcedExitIsACut() throws Exception
	{
		Map<String, Exit> exits = Map.of(
			"cutscene", rig ->
			{
				for (int i = 0; i < CameraStateMachine.RESET_CONFIRM_COUNT; i++)
				{
					rig.game.cameraMode = MODE_NORMAL;
					rig.frame();
				}
			},
			"conflict", rig ->
			{
				for (int i = 0; i < EyeCameraDriver.CONFLICT_CONFIRM_FRAMES; i++)
				{
					rig.game.focalEast += 100;
					rig.frame();
				}
			},
			"error", rig ->
			{
				rig.game.failNext("getLocalPlayer");
				rig.frame();
			},
			"logout", rig -> rig.enter(GameState.LOGIN_SCREEN),
			"boat", rig ->
			{
				rig.game.aboard = true;
				rig.frame();
			},
			"first person off", PluginRig::pressToggleKey,
			"plugin off", PluginRig::stopPlugin);
		for (Map.Entry<String, Exit> exit : exits.entrySet())
		{
			for (boolean outward : new boolean[]{false, true})
			{
				String when = exit.getKey() + (outward ? " on the way out" : " on the way in");
				PluginRig rig = zoomedTo(700);
				rig.pressToggleKey();
				rig.tapEyeKey();
				if (outward)
				{
					rig.passMs(250);
					rig.tapEyeKey();
				}
				rig.passMs(70);
				assertView(when, EYE, rig);
				assertTrue(when + ": mid-glide, " + rig.game.zoom, rig.game.zoom > 140 && rig.game.zoom < 690);

				exit.getValue().happens(rig);
				assertEquals(when, exit.getKey().endsWith("off") ? OFF : ORBIT, rig.plugin.getCameraState());
				assertEquals(when, MODE_NORMAL, rig.game.cameraMode);
				assertEquals(when, 700, rig.game.zoom);
				assertEquals(when, 800, (int) rig.game.varcs.get(VarClientID.CAMERA_ZOOM_SMALL_MAX));
				int pitch = rig.game.pitchTarget;
				rig.playMs(300);
				assertEquals(when + ": nothing keeps gliding", 700, rig.game.zoom);
				assertEquals(when + ": nothing keeps tilting", pitch, rig.game.pitchTarget);
			}
		}
	}

	@Test
	public void rememberedLookHeight() throws Exception
	{
		rig.pressEyeKey();
		rig.playMs(400);
		assertEquals("first entry", 1, rig.game.pitchTarget);

		rig.game.pitchTarget = 600;
		rig.playMs(40);
		rig.pressEyeKey();
		assertView(ORBIT, rig);
		assertEquals(300, rig.game.pitchTarget);
		rig.pressEyeKey();
		assertEquals("after leaving with the key", 600, rig.game.pitchTarget);

		rig.game.pitchTarget = 700;
		rig.playMs(40);
		rig.game.pitchTarget = 1024;
		rig.enter(GameState.LOGIN_SCREEN);
		rig.enter(GameState.LOGGED_IN);
		rig.pressEyeKey();
		assertEquals("after a logout, not what the engine had put there", 700, rig.game.pitchTarget);

		rig.pressToggleKey();
		rig.pressEyeKey();
		assertEquals("after turning first person off", 1, rig.game.pitchTarget);

		rig.game.pitchTarget = 600;
		rig.playMs(40);
		rig.stopPlugin();
		rig.startPlugin();
		rig.pressEyeKey();
		assertEquals("after a plugin restart", 1, rig.game.pitchTarget);
	}

	@Test
	public void leavingBeforeItSettlesKeepsTheRememberedLookHeight() throws Exception
	{
		rig.game.pitchFloor = 1024;
		rig.pressEyeKey();
		rig.playMs(100);
		assertTrue("still settling, " + rig.game.pitchTarget, rig.game.pitchTarget > 500);
		rig.pressEyeKey();
		assertEquals("the normal camera heads for its own tilt", 300, rig.game.pitchTarget);
		rig.game.pitchFloor = 1;
		rig.pressEyeKey();
		assertEquals(1, rig.game.pitchTarget);
	}

	@Test
	public void settlesEvenlyAfterTheGlideWhenTheEngineHoldsTheViewDown()
	{
		rig.game.pitchFloor = 1024;
		rig.game.pitchTarget = 1024;
		rig.tapEyeKey();
		rig.playMs(300);
		int drawn = rig.game.drawnPitch;
		for (int frame = 0; frame < 100; frame++)
		{
			rig.playMs(20);
			assertTrue("our target stays above the engine's limit: " + rig.game.pitchTarget + " under " + rig.game.pitchFloor,
				rig.game.pitchTarget >= Math.floor(rig.game.pitchFloor * 79 / 80));
			assertTrue("keeps settling", rig.game.drawnPitch < drawn);
			drawn = rig.game.drawnPitch;
		}
		rig.playMs(13_000);
		assertEquals(1, rig.game.drawnPitch);
	}

	@Test
	public void lookingAroundEndsTheSettling() throws Exception
	{
		rig.game.pitchFloor = 1024;
		rig.pressEyeKey();
		rig.playMs(100);
		int settling = rig.game.pitchTarget;
		rig.playMs(100);
		assertTrue("settling moves the view", rig.game.pitchTarget < settling);
		rig.game.pitchTarget = 1200;
		rig.playMs(500);
		assertEquals("after the glide", 1200, rig.game.pitchTarget);

		rig = zoomedTo(700);
		rig.game.pitchTarget = 1024;
		rig.tapEyeKey();
		rig.passMs(100);
		rig.game.pitchTarget = 1200;
		rig.playMs(400);
		assertEquals("during the glide", 1200, rig.game.pitchTarget);
		assertEquals("which still arrives", 128, rig.game.zoom);
		assertEquals(0, cameraToEyeUnits(rig), 1);
		rig.pressEyeKey();
		rig.pressEyeKey();
		assertEquals("and is what you come back to", 1200, rig.game.pitchTarget);
	}

	@Test
	public void scrolledZoomIsSaved() throws Exception
	{
		Map<String, Exit> exits = Map.of(
			"key", PluginRig::pressEyeKey,
			"logout", rig -> rig.enter(GameState.LOGIN_SCREEN),
			"first person off", PluginRig::pressToggleKey);
		for (Map.Entry<String, Exit> exit : exits.entrySet())
		{
			String how = exit.getKey();
			PluginRig rig = in(EYE);
			List<String> saved = new ArrayList<>();
			rig.eventBus.register(ConfigChanged.class, event ->
			{
				if (event.getKey().equals("eyeZoom"))
				{
					saved.add(event.getNewValue());
				}
			}, 0);
			rig.game.zoomTo(300);
			rig.playMs(40);
			assertEquals(how + ": scrolling works", 300, rig.game.zoom);
			exit.getValue().happens(rig);
			assertEquals(how, List.of("300"), saved);
			assertEquals(how + ": normal camera", how.equals("first person off") ? 0 : 1034, rig.game.zoom);

			rig.enter(GameState.LOGGED_IN);
			rig.pressEyeKey();
			assertEquals(how, 300, rig.game.zoom);
			exit.getValue().happens(rig);
			assertEquals(how + ": unchanged, not written again", List.of("300"), saved);
		}
	}

	@Test
	public void leavingMidGlideSavesNoZoom() throws Exception
	{
		rig.tapEyeKey();
		rig.passMs(100);
		rig.enter(GameState.LOGIN_SCREEN);
		assertNull(rig.get("firstperson", "eyeZoom", Integer.class));
	}

	@Test
	public void theEyeZoomSettingAppliesLive() throws Exception
	{
		rig.pressEyeKey();
		rig.set("firstperson", "eyeZoom", 400);
		rig.runClientThread();
		assertEquals(400, rig.game.zoom);
		rig.game.zoomTo(500);
		rig.playMs(40);
		assertEquals("and scrolling still works", 500, rig.game.zoom);

		rig = in(ORBIT);
		rig.tapEyeKey();
		rig.passMs(100);
		rig.set("firstperson", "eyeZoom", 400);
		rig.passMs(150);
		assertEquals("changed during the glide", 400, rig.game.zoom);
	}

	@Test
	public void automaticCameraWorkWaitsForTheGlide() throws Exception
	{
		rig = in(ORBIT);
		rig.game.underRoof = true;
		rig.playMs(600);
		assertTrue("the indoor view was raising the camera, " + rig.game.pitchTarget, rig.game.pitchTarget > 300);
		rig.game.pitchTarget = 300;
		rig.pressEyeKey();
		rig.playMs(600);
		assertEquals("in eye view", 1, rig.game.pitchTarget);

		rig.pressEyeKey();
		assertView(ORBIT, rig);
		assertEquals(300, rig.game.pitchTarget);
		rig.playMs(400);
		assertEquals("counts its frames from zero", 300, rig.game.pitchTarget);
		rig.playMs(600);
		assertTrue("then raises the camera again", rig.game.pitchTarget > 300);
	}

	@Test
	public void combatZoomWaitsForTheGlide() throws Exception
	{
		rig.set("firstperson", "combatCloseness", 600);
		rig.set("firstperson", "combatClosenessAuto", false);
		rig.pressToggleKey();
		rig.game.opponent = goblin;
		rig.playMs(200);
		assertTrue("closing in, " + rig.game.zoom, rig.game.zoom < 1034);
		rig.pressEyeKey();
		rig.playMs(200);
		assertEquals("in eye view", 128, rig.game.zoom);
		rig.tapEyeKey();
		rig.passMs(150);
		assertView(ORBIT, rig);
		assertEquals("back at Closeness", 1034, rig.game.zoom);
		rig.playMs(200);
		assertTrue("then closing in again, " + rig.game.zoom, rig.game.zoom < 1034 && rig.game.zoom > 800);
	}
}
