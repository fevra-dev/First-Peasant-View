package com.firstperson;

import static com.firstperson.CameraStateMachine.CamState.EYE;
import static com.firstperson.CameraStateMachine.CamState.OFF;
import static com.firstperson.CameraStateMachine.CamState.ORBIT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.runelite.api.GameState;
import net.runelite.api.Hitsplat;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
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
	private static final int STARTING_LOOK_HEIGHT = 220;
	private static final int IN_MS = 650;
	private static final int OUT_MS = 400;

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
				rig.passMs(OUT_MS);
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
		rig.passMs(IN_MS);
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
			rig.passMs(OUT_MS);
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
		rig.passMs(OUT_MS);
		assertView("held", ORBIT, rig);
		rig.eyeKeyUp();
		assertView("released", EYE, rig);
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
			rig.set("firstperson", "combatView", FirstPersonConfig.CombatView.LEAVE);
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
	public void aHitIsShownInTheLookYouPicked() throws Exception
	{
		PluginRig rig = in(EYE);
		rig.set("firstperson", "damagePosition", FirstPersonConfig.DamagePosition.BOTTOM);
		rig.set("firstperson", "damageLook", FirstPersonConfig.DamageLook.OFF);
		int without = rig.pixelsDrawnOverTheGame();
		attacks(rig).get(1).run();
		assertEquals("Off", without, rig.pixelsDrawnOverTheGame());
		rig.set("firstperson", "damageLook", FirstPersonConfig.DamageLook.NUMBER);
		assertTrue("Number", rig.pixelsDrawnOverTheGame() > without);
	}

	@Test
	public void aHitOnTheCrosshairTakesItsPlaceForAMoment() throws Exception
	{
		PluginRig rig = in(EYE);
		rig.set("firstperson", "damageLook", FirstPersonConfig.DamageLook.SEAL);
		attacks(rig).get(1).run();
		assertEquals("center", 0, crosshairPixels(rig));
		rig.set("firstperson", "damagePosition", FirstPersonConfig.DamagePosition.BELOW);
		assertTrue("below", crosshairPixels(rig) > 0);
	}

	private static int crosshairPixels(PluginRig rig)
	{
		int with = rig.pixelsDrawnOverTheGame();
		rig.set("firstperson", "showCrosshair", false);
		int without = rig.pixelsDrawnOverTheGame();
		rig.set("firstperson", "showCrosshair", true);
		return with - without;
	}

	@Test
	public void aKeyHeldThroughAnAutomaticExitDoesNothingUntilReleased() throws Exception
	{
		rig.set("firstperson", "combatView", FirstPersonConfig.CombatView.LEAVE);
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
		rig.set("firstperson", "combatView", FirstPersonConfig.CombatView.LEAVE);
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
		assertView(EYE, afterAFight(FirstPersonConfig.CombatView.RETURN, false));
		assertView(ORBIT, afterAFight(FirstPersonConfig.CombatView.RETURN, true));
	}

	@Test
	public void leavingInCombatIsForGoodUnlessYouChoseToReturn() throws Exception
	{
		assertView(ORBIT, afterAFight(FirstPersonConfig.CombatView.LEAVE, false));
	}

	private PluginRig afterAFight(FirstPersonConfig.CombatView choice, boolean aboard) throws Exception
	{
		PluginRig rig = in(EYE);
		rig.set("firstperson", "combatView", choice);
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
		assertEquals(128, afterAFight(FirstPersonConfig.CombatView.RETURN, false).game.zoom);
	}

	private static PluginRig reaching() throws Exception
	{
		PluginRig rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(OUT_MS);
		assertView("reaching", ORBIT, rig);
		return rig;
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
	public void glidesInOverTwoThirdsOfASecond() throws Exception
	{
		rig = zoomedTo(700);
		rig.game.pitchTarget = 1024;
		normalCameraLooksAt(rig, 6430, -85, 6390);
		rig.eyeKeyDown();
		rig.beforeRender();
		assertFocus("at 0 ms", 6430, -85, 6390, rig);
		assertEquals(700, rig.game.zoom);
		assertEquals(1024, rig.game.pitchTarget);

		rig.playMs(320);
		assertTrue("on the way, " + cameraToEyeUnits(rig), cameraToEyeUnits(rig) > 200);
		assertTrue("tilt on the way, " + rig.game.pitchTarget, rig.game.pitchTarget > 200 && rig.game.pitchTarget < 900);

		rig.passMs(330);
		assertEquals("at 650 ms", 0, cameraToEyeUnits(rig), 1);
		assertEquals(128, rig.game.zoom);
		assertEquals(STARTING_LOOK_HEIGHT, rig.game.pitchTarget);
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
		rig.passMs(390);
		assertView("at 390 ms", EYE, rig);
		int almost = rig.game.zoom;
		rig.passMs(10);
		assertView("at 400 ms", ORBIT, rig);
		assertFocus("over the player, wherever the camera trailed on the way in", 6400, -85, 6400, rig);
		assertEquals("no jump at the end", almost, rig.game.zoom, 20);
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
		rig.passMs(OUT_MS - 1);
		assertTrue("no jump at the end, " + rig.game.zoom, rig.game.zoom > 1390);
		rig.passMs(1);
		assertEquals(1400, rig.game.zoom);
	}

	@Test
	public void theWayOutHeadsForTheZoomItWillLandOn() throws Exception
	{
		for (boolean lockedOnEntry : new boolean[]{false, true})
		{
			PluginRig rig = zoomedTo(400);
			rig.set("firstperson", "lockZoom", lockedOnEntry);
			rig.pressEyeKey();
			rig.set("firstperson", "lockZoom", !lockedOnEntry);
			rig.tapEyeKey();
			rig.passMs(OUT_MS - 1);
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
		rig.passMs(260);
		int zoom = rig.game.zoom;
		rig.tapEyeKey();
		assertEquals("from where it is", zoom, rig.game.zoom, 1);
		rig.passMs(159);
		assertView("not yet", EYE, rig);
		rig.passMs(1);
		assertView("back in 40% of 400 ms", ORBIT, rig);
		assertEquals(700, rig.game.zoom);

		rig = in(EYE);
		rig.game.pitchTarget = 600;
		rig.playMs(40);
		rig.tapEyeKey();
		rig.passMs(OUT_MS / 2);
		rig.tapEyeKey();
		rig.passMs(IN_MS / 2);
		rig.playMs(200);
		assertView("back in the eyes", EYE, rig);
		assertEquals(128, rig.game.zoom);
		assertEquals(600, rig.game.pitchTarget);
	}

	@Test
	public void glideOffIsACut() throws Exception
	{
		rig = zoomedTo(700);
		rig.set("firstperson", "glide", false);
		rig.game.pitchTarget = 900;
		rig.pressToggleKey();
		rig.game.pitchTarget = 900;
		rig.tapEyeKey();
		assertView(EYE, rig);
		assertEquals(128, rig.game.zoom);
		assertEquals(STARTING_LOOK_HEIGHT, rig.game.pitchTarget);
		rig.frame();
		rig.frame();
		assertEquals(0, cameraToEyeUnits(rig), 1);
		rig.tapEyeKey();
		assertView(ORBIT, rig);
		assertEquals(700, rig.game.zoom);
		assertEquals(900, rig.game.pitchTarget);

		rig.tapEyeKey();
		assertView(EYE, rig);
		rig.eyeKeyDown();
		rig.passMs(200);
		assertView("out before the tap is over", ORBIT, rig);
		rig.eyeKeyUp();
		assertView("and stays out", ORBIT, rig);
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
					rig.passMs(IN_MS);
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
		assertEquals("first entry", STARTING_LOOK_HEIGHT, rig.game.pitchTarget);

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
		assertEquals("after turning first person off", STARTING_LOOK_HEIGHT, rig.game.pitchTarget);

		rig.game.pitchTarget = 600;
		rig.playMs(40);
		rig.stopPlugin();
		rig.startPlugin();
		rig.pressEyeKey();
		assertEquals("after a plugin restart", STARTING_LOOK_HEIGHT, rig.game.pitchTarget);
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
		assertEquals(STARTING_LOOK_HEIGHT, rig.game.pitchTarget);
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
		assertEquals(STARTING_LOOK_HEIGHT, rig.game.drawnPitch);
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
		rig.playMs(600);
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
		assertEquals(128, (int) rig.get("firstperson", "eyeZoom", Integer.class));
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
		rig.passMs(IN_MS - 100);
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
		assertEquals("in eye view", STARTING_LOOK_HEIGHT, rig.game.pitchTarget);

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
		rig.passMs(OUT_MS);
		assertView(ORBIT, rig);
		assertEquals("back at Closeness", 1034, rig.game.zoom);
		rig.playMs(200);
		assertTrue("then closing in again, " + rig.game.zoom, rig.game.zoom < 1034 && rig.game.zoom > 800);
	}

	@Test
	public void holdThenReleaseReturnsToTheEyes() throws Exception
	{
		rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(OUT_MS);
		assertView("leaning out", ORBIT, rig);
		assertTrue("tilt " + rig.game.pitchTarget, rig.game.pitchTarget >= 400);
		rig.passMs(400);
		assertView("for as long as it is held", ORBIT, rig);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		rig.frame();
		assertView("released", EYE, rig);
		assertEquals(0, cameraToEyeUnits(rig), 1);
		assertEquals(128, rig.game.zoom);
		assertEquals(STARTING_LOOK_HEIGHT, rig.game.pitchTarget);
	}

	@Test
	public void reachingFramesWhoeverYouAreFighting() throws Exception
	{
		assertEquals("nobody: 200 away and 240 tall", ReachFraming.zoom(128, 472, 600, 400, 200, 240, 85), reachZoomTowards(null));
		NPC far = rig.game.npcAt(0, 1200, null);
		assertEquals(ReachFraming.zoom(128, 472, 600, 400, 1200, 240, 85), reachZoomTowards(far));
		NPC onTopOfYou = rig.game.npcAt(0, 20, null);
		assertEquals("never nearer than 100", ReachFraming.zoom(128, 472, 600, 400, 100, 240, 85), reachZoomTowards(onTopOfYou));
	}

	private static int reachZoomTowards(NPC opponent) throws Exception
	{
		PluginRig rig = started();
		normalCameraLooksAt(rig, 6400, -85, 6400);
		rig.pressEyeKey();
		rig.game.opponent = opponent;
		rig.eyeKeyDown();
		rig.passMs(OUT_MS);
		return rig.game.zoom;
	}

	@Test
	public void tapStaysOutAtYourOwnZoom() throws Exception
	{
		rig = zoomedTo(700);
		rig.pressToggleKey();
		rig.game.pitchTarget = 900;
		rig.pressEyeKey();
		tapOutFor(100, rig);
		assertEquals(700, rig.game.zoom);
		assertEquals(900, rig.game.pitchTarget);
		assertEquals("and your own limit", 800, (int) rig.game.varcs.get(VarClientID.CAMERA_ZOOM_BIG_MAX));

		rig = in(EYE);
		tapOutFor(100, rig);
		assertEquals("Closeness, after entering from normal play", 1034, rig.game.zoom);
		assertEquals(300, rig.game.pitchTarget);

		rig = in(EYE);
		tapOutFor(299, rig);
		assertEquals("let go at the last moment", 1034, rig.game.zoom);
	}

	private static void tapOutFor(int ms, PluginRig rig)
	{
		rig.eyeKeyDown();
		rig.passMs(ms);
		rig.eyeKeyUp();
		rig.passMs(OUT_MS - ms);
		assertView("arrived", ORBIT, rig);
		rig.passMs(OUT_MS);
		assertView("stays out", ORBIT, rig);
	}

	@Test
	public void pressingAgainDuringAGlideReversesIt() throws Exception
	{
		rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(OUT_MS / 2);
		int zoom = rig.game.zoom;
		rig.eyeKeyUp();
		rig.tapEyeKey();
		assertEquals("out, turned round where it is", zoom, rig.game.zoom, 1);
		rig.passMs(IN_MS / 2);
		assertView("half of 650 ms", EYE, rig);
		assertEquals(128, rig.game.zoom);

		rig = reaching();
		rig.passMs(400);
		int reachZoom = rig.game.zoom;
		rig.eyeKeyUp();
		rig.passMs(IN_MS / 2);
		zoom = rig.game.zoom;
		rig.eyeKeyDown();
		assertEquals("in, turned round where it is", zoom, rig.game.zoom, 1);
		rig.passMs(OUT_MS / 2);
		assertView("half of 400 ms", ORBIT, rig);
		assertEquals("to the same reach", reachZoom, rig.game.zoom);
		rig.passMs(400);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		assertView("and that press is a reach too", EYE, rig);
	}

	@Test
	public void lettingGoAfterAHoldInTheMiddleOfTheWayOutTurnsRound() throws Exception
	{
		rig = in(EYE);
		rig.game.chatLine = "w";
		rig.eyeKeyDown();
		rig.passMs(300);
		rig.passMs(OUT_MS / 2);
		rig.eyeKeyUp();
		rig.passMs(IN_MS / 2);
		assertView(EYE, rig);
		assertEquals(128, rig.game.zoom);
	}

	@Test
	public void reachingKeepsYourOwnZoomAndLookHeight() throws Exception
	{
		rig = zoomedTo(700);
		rig.pressToggleKey();
		rig.game.pitchTarget = 900;
		rig.pressEyeKey();
		rig.game.pitchTarget = 600;
		rig.playMs(40);
		rig.eyeKeyDown();
		rig.playMs(OUT_MS);
		rig.game.pitchTarget = 1500;
		rig.game.zoomTo(1000);
		assertEquals("scrolling stops at eye view's limit", 896, rig.game.zoom);
		rig.playMs(200);
		assertEquals("you steer the tilt", 1500, rig.game.pitchTarget);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		rig.frame();
		assertEquals("back at your look height", 600, rig.game.pitchTarget);
		assertEquals("and eye zoom", 128, rig.game.zoom);
		rig.pressEyeKey();
		assertEquals(700, rig.game.zoom);
		assertEquals(900, rig.game.pitchTarget);
	}

	@Test
	public void steeringOnTheWayOutKeepsTheTiltAndTheLookHeight() throws Exception
	{
		rig = in(EYE);
		rig.eyeKeyDown();
		rig.game.pitchTarget = 2;
		rig.passMs(OUT_MS / 2);
		rig.passMs(OUT_MS / 2);
		assertView(ORBIT, rig);
		assertEquals("still tilts far enough to reach", 400, rig.game.pitchTarget);

		rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(50);
		rig.game.pitchTarget = 900;
		rig.passMs(25);
		assertEquals("lower is yours to choose", 900, rig.game.pitchTarget);
		rig.eyeKeyUp();
		rig.tapEyeKey();
		assertEquals("turns round from where you steered it", 900, rig.game.pitchTarget, 1);
		rig.passMs(60);
		assertTrue("on the way back, " + rig.game.pitchTarget, rig.game.pitchTarget > STARTING_LOOK_HEIGHT && rig.game.pitchTarget < 900);
		rig.passMs(65);
		rig.frame();
		assertView(EYE, rig);
		assertEquals("the look height you had", STARTING_LOOK_HEIGHT, rig.game.pitchTarget);
	}

	@Test
	public void lookingAroundEndsTheTiltAfterATap() throws Exception
	{
		rig = in(EYE);
		rig.tapEyeKey();
		rig.passMs(100);
		rig.game.pitchTarget = 1200;
		rig.passMs(100);
		rig.passMs(OUT_MS - 200);
		assertView(ORBIT, rig);
		assertEquals(1200, rig.game.pitchTarget);
		assertEquals("the zoom still arrives", 1034, rig.game.zoom);
	}

	@Test
	public void aReleaseThatCannotReturnGivesYouYourOwnCamera() throws Exception
	{
		rig = reaching();
		rig.passMs(400);
		rig.game.gameState = GameState.LOADING;
		rig.eyeKeyUp();
		rig.passMs(OUT_MS);
		assertView(ORBIT, rig);
		assertEquals(1034, rig.game.zoom);
	}

	@Test
	public void losingFocusEndsTheReach() throws Exception
	{
		rig = reaching();
		rig.passMs(400);
		rig.loseFocus();
		assertTrue(rig.draws(behind(rig)));
		rig.passMs(IN_MS);
		assertView(EYE, rig);
		assertEquals(128, rig.game.zoom);
	}

	private static NPC behind(PluginRig rig)
	{
		rig.game.yawTarget = 0;
		return rig.game.npcAt(0, -128, null);
	}

	@Test
	public void threeDoesNotSwitchOffTheLookKey() throws Exception
	{
		rig = in(EYE);
		assertFalse("the cursor does nothing in eye view", rig.cursorSteers());
		rig.eyeKeyDown();
		rig.passMs(300);
		assertTrue("steers while held", rig.cursorSteers());
		rig.passMs(400);
		rig.eyeKeyUp();
		assertFalse("not after", rig.cursorSteers());

		rig = in(EYE);
		rig.plugin.getLookHandler().setLookHeld(true);
		rig.eyeKeyDown();
		rig.passMs(400);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		assertTrue("the look key was on and still is", rig.cursorSteers());

		rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(299);
		assertFalse("it may still be a tap", rig.cursorSteers());
		rig.passMs(1);
		assertView("a hold, on the way out", EYE, rig);
		assertTrue("a hold, on the way out", rig.cursorSteers());
	}

	@Test
	public void aTapIsOneMovementToYourOwnCamera() throws Exception
	{
		for (int ownZoom : new int[] {300, 500, 790})
		{
			String which = "to " + ownZoom;
			PluginRig rig = zoomedTo(ownZoom);
			rig.pressToggleKey();
			rig.game.pitchTarget = 300;
			rig.tapEyeKey();
			rig.passMs(IN_MS);
			assertView(which, EYE, rig);

			rig.eyeKeyDown();
			rig.passMs(60);
			rig.eyeKeyUp();
			List<Double> sizes = new ArrayList<>();
			for (int ms = 80; ms <= 380; ms += 20)
			{
				sizes.add(sizeOfSomethingClose(rig));
				rig.passMs(20);
			}
			sizes.add(sizeOfSomethingClose(rig));
			assertChangesOneWay(which, sizes);
			assertView(which + " still on the way", EYE, rig);
			rig.passMs(20);
			assertView(which + " in the time of one way out", ORBIT, rig);
			assertEquals(which, ownZoom, rig.game.zoom);
			assertEquals(which, 300, rig.game.pitchTarget);
			rig.passMs(400);
			assertView(which + " and that was all", ORBIT, rig);
			assertEquals(which, ownZoom, rig.game.zoom);
			assertEquals(which, 300, rig.game.pitchTarget);
		}
	}

	private static double sizeOfSomethingClose(PluginRig rig)
	{
		return rig.game.zoom * Glide.LOG_SCALE_PER_ZOOM - Math.log(200 + cameraToEyeUnits(rig));
	}

	private static void assertChangesOneWay(String which, List<Double> sizes)
	{
		double direction = Math.signum(sizes.get(sizes.size() - 1) - sizes.get(0));
		for (int i = 1; i < sizes.size(); i++)
		{
			double change = (sizes.get(i) - sizes.get(i - 1)) * direction;
			assertTrue(which + " turns back at step " + i + ": " + sizes, change > -0.02);
		}
	}

	@Test
	public void lettingGoDoesNotMakeTheCameraJump() throws Exception
	{
		rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(200);
		int zoom = rig.game.zoom;
		int pitch = rig.game.pitchTarget;
		rig.eyeKeyUp();
		assertEquals(zoom, rig.game.zoom, 1);
		assertEquals(pitch, rig.game.pitchTarget, 1);
		rig.passMs(100);
		zoom = rig.game.zoom;
		rig.tapEyeKey();
		assertEquals("turning round after a tap", zoom, rig.game.zoom, 1);
		rig.passMs(650);
		assertView(EYE, rig);
		assertEquals(128, rig.game.zoom);
	}

	@Test
	public void reachingHasItsOwnSensitivity() throws Exception
	{
		rig = in(EYE);
		rig.set("firstperson", "lookSensitivity", 10);
		rig.set("firstperson", "reachSensitivity", 2);
		rig.plugin.getLookHandler().setLookHeld(true);
		int looking = turnedInOneFrame(rig);
		rig.eyeKeyDown();
		rig.passMs(400);
		int reaching = turnedInOneFrame(rig);
		assertEquals("a fifth, also with the look key on", looking / 5.0, reaching, looking * 0.05);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		assertEquals("back in your eyes", looking, turnedInOneFrame(rig), looking * 0.2);
	}

	private static int turnedInOneFrame(PluginRig rig) throws Exception
	{
		rig.game.yawTarget = 8000;
		rig.game.mouseX = 0;
		rig.frame();
		int before = rig.game.yawTarget;
		rig.steeringFrame();
		rig.game.mouseX = FakeClient.CENTER_X;
		return rig.game.yawTarget - before;
	}

	private static final List<MenuAction> IN_THE_SCENE = List.of(MenuAction.NPC_SECOND_OPTION, MenuAction.GROUND_ITEM_THIRD_OPTION, MenuAction.WALK);

	private static void assertScene(String when, boolean clickable, PluginRig rig)
	{
		assertInterfaceWorks(when, rig);
		for (MenuAction action : IN_THE_SCENE)
		{
			assertEquals(when + ": " + action, clickable, rig.actionReachesGame(action));
		}
	}

	private static void assertInterfaceWorks(String when, PluginRig rig)
	{
		assertTrue(when + ": the press on the inventory", rig.clickReachesGame(650, 400));
		assertTrue(when + ": the item", rig.actionReachesGame(MenuAction.CC_OP));
	}

	@Test
	public void theInventoryWorksWhileTheViewMoves() throws Exception
	{
		rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(OUT_MS / 2);
		assertView("no click has cut the glide short", EYE, rig);
		assertScene("on the way out", false, rig);
		rig.passMs(OUT_MS / 2);
		assertView(ORBIT, rig);
		assertScene("held", true, rig);
		rig.eyeKeyUp();
		assertInterfaceWorks("on the way in", rig);

		rig.passMs(IN_MS);
		rig.tapEyeKey();
		rig.passMs(OUT_MS);
		assertView(ORBIT, rig);
		assertScene("just out after a tap", false, rig);
		rig.passMs(400);
		assertScene("out", true, rig);
	}

	@Test
	public void inEyeViewYouCanOnlyWalk() throws Exception
	{
		assertTrue("off", rig.actionReachesGame(MenuAction.NPC_SECOND_OPTION));
		rig = in(EYE);
		assertTrue(rig.actionReachesGame(MenuAction.WALK));
		assertFalse(rig.actionReachesGame(MenuAction.NPC_SECOND_OPTION));
		rig.set("firstperson", "clickToWalkInEyeView", false);
		assertFalse("walking switched off", rig.actionReachesGame(MenuAction.WALK));
		assertInterfaceWorks("walking switched off", rig);
		assertView("clicks do not leave", EYE, rig);
	}

	@Test
	public void nothingIsAttackedUntilTheGameHasItsCameraBack() throws Exception
	{
		rig = in(ORBIT);
		assertTrue(rig.actionReachesGame(MenuAction.NPC_SECOND_OPTION));
		rig.game.cameraMode = MODE_DETACHED;
		assertFalse(rig.actionReachesGame(MenuAction.NPC_SECOND_OPTION));
		assertInterfaceWorks("detached", rig);
	}

	@Test
	public void leaveOnClickIsForTheSceneOnly() throws Exception
	{
		rig = in(EYE);
		rig.set("firstperson", "autoDropOnClick", true);
		assertInterfaceWorks("in eye view", rig);
		rig.frame();
		assertView("the inventory is not the scene", EYE, rig);
		assertFalse("used up", rig.actionReachesGame(MenuAction.WALK));
		rig.frame();
		assertView(ORBIT, rig);
	}

	@Test
	public void aLandedClickMakesAShortPressAReach() throws Exception
	{
		for (MenuAction action : List.of(MenuAction.NPC_FIRST_OPTION, MenuAction.GROUND_ITEM_THIRD_OPTION))
		{
			assertView(action + " landed", EYE, afterAShortPressWith(action));
		}
		assertView("an item is not a reach", ORBIT, afterAShortPressWith(MenuAction.CC_OP));
	}

	private static PluginRig afterAShortPressWith(MenuAction action) throws Exception
	{
		PluginRig rig = in(EYE);
		rig.set("firstperson", "glide", false);
		rig.eyeKeyDown();
		rig.passMs(200);
		assertTrue(rig.actionReachesGame(action));
		rig.passMs(50);
		rig.eyeKeyUp();
		return rig;
	}

	@Test
	public void combatZoomWaitsForTheReach() throws Exception
	{
		rig = in(EYE);
		rig.set("firstperson", "combatCloseness", 600);
		rig.set("firstperson", "combatClosenessAuto", false);
		rig.game.opponent = goblin;
		rig.eyeKeyDown();
		rig.passMs(OUT_MS);
		int reachZoom = rig.game.zoom;
		rig.playMs(400);
		assertEquals("held", reachZoom, rig.game.zoom);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		rig.tapEyeKey();
		rig.passMs(OUT_MS);
		assertEquals("at Closeness first", 1034, rig.game.zoom);
		rig.playMs(200);
		assertTrue("then closing in, " + rig.game.zoom, rig.game.zoom < 1034);
	}

	@Test
	public void indoorViewWaitsForTheReach() throws Exception
	{
		rig = in(EYE);
		rig.game.underRoof = true;
		rig.eyeKeyDown();
		rig.playMs(1000);
		assertView(ORBIT, rig);
		assertEquals("held", 400, rig.game.pitchTarget);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		rig.pressEyeKey();
		assertEquals("your own tilt", 300, rig.game.pitchTarget);
		rig.playMs(1000);
		assertTrue("then rising, " + rig.game.pitchTarget, rig.game.pitchTarget > 300);
	}

	@Test
	public void changingTheNormalCamerasZoomWaitsForTheReach() throws Exception
	{
		rig = reaching();
		int reachZoom = rig.game.zoom;
		rig.set("firstperson", "zoomCloseness", 1200);
		rig.passMs(20);
		assertEquals(reachZoom, rig.game.zoom);
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		rig.pressEyeKey();
		assertEquals("applied on the way out", 1200, rig.game.zoom);
	}

	@Test
	public void hidesOnlyNpcsBehindYouWhileHeld() throws Exception
	{
		rig = in(EYE);
		rig.game.yawTarget = 0;
		rig.frame();
		NPC justBehind = rig.game.npcAt(0, -65, null);
		assertTrue("in your eyes", rig.draws(justBehind));
		rig.eyeKeyDown();
		assertFalse("gliding out", rig.draws(justBehind));
		rig.passMs(OUT_MS);
		assertFalse("held", rig.draws(justBehind));
		assertTrue("beside you", rig.draws(rig.game.npcAt(500, -64, null)));
		assertTrue("in front", rig.draws(rig.game.npcAt(0, 128, null)));
		assertTrue("targeting you", rig.draws(rig.game.npcAt(0, -65, rig.game.player)));
		assertFalse("targeting someone else", rig.draws(rig.game.npcAt(0, -65, goblin)));
		rig.game.opponent = justBehind;
		assertTrue("your opponent", rig.draws(justBehind));
		rig.game.opponent = null;
		assertTrue("a player", rig.draws(FakeClient.proxy(Player.class, (name, args) ->
			name.equals("getLocalLocation") ? new LocalPoint(6400, 6400 - 128, -1) : null)));

		rig.game.yawTarget = 4096;
		assertTrue("facing west, someone south", rig.draws(justBehind));
		assertFalse("facing west, someone east", rig.draws(rig.game.npcAt(65, 0, null)));

		rig = in(EYE);
		tapOutFor(100, rig);
		assertTrue("after a tap", rig.draws(behind(rig)));

		rig = in(ORBIT);
		rig.eyeKeyDown();
		assertTrue("a press that goes in", rig.draws(behind(rig)));
	}

	@Test
	public void hiddenNpcsComeBack() throws Exception
	{
		Map<String, Exit> exits = Map.of(
			"cutscene", rig -> rig.game.varbits.put(VarbitID.CUTSCENE_STATUS, 1),
			"error", rig ->
			{
				rig.passMs(OUT_MS);
				rig.frame();
				rig.game.failNext("getMouseCanvasPosition");
			},
			"logout", rig -> rig.enter(GameState.LOGIN_SCREEN),
			"hop", rig -> rig.enter(GameState.HOPPING),
			"boat", rig -> rig.game.aboard = true,
			"first person off", PluginRig::pressToggleKey,
			"plugin off", PluginRig::stopPlugin);
		for (Map.Entry<String, Exit> exit : exits.entrySet())
		{
			String when = exit.getKey();
			PluginRig rig = reaching();
			assertFalse(when, rig.draws(behind(rig)));
			exit.getValue().happens(rig);
			rig.frame();
			assertTrue(when, rig.draws(behind(rig)));
			boolean off = when.endsWith("off");
			assertView(when, off ? OFF : ORBIT, rig);
			assertEquals(when + ": your own zoom at once", off ? 0 : 1034, rig.game.zoom);
			assertFalse(when + ": the cursor lets go", rig.cursorSteers());

			rig.game.varbits.clear();
			rig.game.aboard = false;
			rig.enter(GameState.LOGGED_IN);
			rig.eyeKeyDown();
			assertView(when + ": a repeat does nothing", off ? OFF : ORBIT, rig);
			rig.passMs(400);
			rig.eyeKeyUp();
			assertView(when + ": nor does letting go", off ? OFF : ORBIT, rig);

			if (when.equals("plugin off"))
			{
				rig.startPlugin();
			}
			if (off)
			{
				rig.pressToggleKey();
			}
			assertView(when, ORBIT, rig);
			assertFalse(when + ": nothing of the reach is left", rig.cursorSteers());
			rig.pressEyeKey();
			assertView(when + ": the next press works", EYE, rig);
		}
	}

	@Test
	public void anExitOnTheWayOutBringsHiddenNpcsBack() throws Exception
	{
		rig = in(EYE);
		rig.set("firstperson", "combatView", FirstPersonConfig.CombatView.LEAVE);
		rig.eyeKeyDown();
		rig.passMs(50);
		assertFalse(rig.draws(behind(rig)));
		attacks(rig).get(0).run();
		assertView(ORBIT, rig);
		assertTrue(rig.draws(behind(rig)));
		assertFalse(rig.cursorSteers());
	}

	@Test
	public void hiddenNpcsComeBackAfterTenSecondsAndTheReachGoesOn() throws Exception
	{
		rig = in(EYE);
		rig.eyeKeyDown();
		rig.passMs(9_999);
		assertFalse(rig.draws(behind(rig)));
		rig.passMs(1);
		assertTrue(rig.draws(behind(rig)));
		assertView(ORBIT, rig);
		assertTrue("still steering", rig.cursorSteers());
		rig.eyeKeyUp();
		rig.passMs(IN_MS);
		assertView(EYE, rig);
		rig.eyeKeyDown();
		assertFalse("the next press counts from its own start", rig.draws(behind(rig)));
		rig.eyeKeyUpBeforeTheNextFrame();
		assertTrue("and the release ends it at once", rig.draws(behind(rig)));
	}

	@Test
	public void lookingUpInAReachStopsWhereYouCanStillReach() throws Exception
	{
		rig = reaching();
		rig.lookUpFor(50);
		assertEquals(400, rig.game.pitchTarget);
		rig.lookDownFor(10);
		assertTrue("down is free, " + rig.game.pitchTarget, rig.game.pitchTarget > 400);
		rig.eyeKeyUp();
		rig.passMs(OUT_MS);
		rig.lookUpFor(100);
		assertEquals("in your own camera, with the pitch limit relaxed", 1, rig.game.pitchTarget);
	}

	@Test
	public void ownModelIsHiddenWhileReaching() throws Exception
	{
		for (boolean hideOwnModel : new boolean[]{false, true})
		{
			PluginRig rig = in(EYE);
			rig.set("firstperson", "hideOwnModel", hideOwnModel);
			rig.eyeKeyDown();
			rig.passMs(OUT_MS / 2);
			assertFalse("gliding out", rig.draws(rig.game.player));
			rig.passMs(OUT_MS / 2);
			assertView(ORBIT, rig);
			assertFalse("held", rig.draws(rig.game.player));
			rig.passMs(400);
			rig.eyeKeyUp();
			rig.passMs(IN_MS / 2);
			assertFalse("gliding back", rig.draws(rig.game.player));
			rig.passMs(IN_MS / 2);
			tapOutFor(100, rig);
			assertEquals("after a tap", !hideOwnModel, rig.draws(rig.game.player));
		}
	}
}
