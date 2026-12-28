package com.firstperson;

import static com.firstperson.CameraStateMachine.CamState.EYE;
import static com.firstperson.CameraStateMachine.CamState.OFF;
import static com.firstperson.CameraStateMachine.CamState.ORBIT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import net.runelite.api.GameState;
import net.runelite.api.Hitsplat;
import net.runelite.api.NPC;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import org.junit.Before;
import org.junit.Test;

/** ADR-0003, played through the real plugin: what the eye view key, fights, boats, logouts and errors do to the view. */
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
}
