package com.firstperson;

import static com.firstperson.CameraStateMachine.CamState.EYE;
import static com.firstperson.CameraStateMachine.CamState.ORBIT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.runelite.api.GameState;
import net.runelite.api.Hitsplat;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetModelType;
import org.junit.Before;
import org.junit.Test;

/** ADR-0005, played through the real plugin at 50 frames a second. */
public class DialogueCloseUpTest
{
	private static final int OWN_ZOOM = 128;
	private static final int OWN_LOOK_HEIGHT = 220;
	private static final int NORTH = 0;
	private static final int TILE = 128;
	private static final double DEGREE = 16384 / 360.0;
	private static final int HEAD_LINE = 225;
	private static final int BOTTOM_EDGE = -300;

	private PluginRig rig;
	private FakeClient.Person man;

	@Before
	public void setUp() throws Exception
	{
		inEyeView();
	}

	private void inEyeView() throws Exception
	{
		rig = new PluginRig();
		rig.game.yawTarget = NORTH;
		rig.game.pitchFloor = 1;
		rig.bindEyeKey(KeyEvent.VK_BACK_QUOTE, '`');
		rig.startPlugin();
		rig.pressEyeKey();
		assertEquals(EYE, rig.plugin.getCameraState());
		man = rig.game.new Person(0, TILE);
	}

	private void click(FakeClient.Person person)
	{
		boolean fromYourEyes = rig.plugin.getCameraState() == EYE;
		if (fromYourEyes)
		{
			rig.eyeKeyDown();
			rig.passMs(Glide.OUT_MS);
		}
		assertTrue("the click lands", rig.actionReachesGame(MenuAction.NPC_FIRST_OPTION, person.npc));
		if (fromYourEyes)
		{
			rig.eyeKeyUp();
			rig.passMs(Glide.IN_MS);
		}
	}

	private void speaks(int type, int id)
	{
		says(InterfaceID.ChatLeft.HEAD, FakeClient.proxy(Widget.class, (name, args) ->
			name.equals("getModelId") ? (Object) id : name.equals("getModelType") ? (Object) type : null));
	}

	private void speaks(FakeClient.Person person)
	{
		speaks(WidgetModelType.NPC_CHATHEAD, person.id);
	}

	private void says(int component, Widget widget)
	{
		silence();
		rig.game.widgets.put(component, widget);
	}

	private void silence()
	{
		for (int component : new int[] {InterfaceID.ChatLeft.HEAD, InterfaceID.ChatRight.UNIVERSE, InterfaceID.Chatmenu.OPTIONS,
			InterfaceID.Objectbox.UNIVERSE, InterfaceID.ChatBoth.UNIVERSE})
		{
			rig.game.widgets.remove(component);
		}
	}

	private void talkTo(FakeClient.Person person)
	{
		click(person);
		speaks(person);
		rig.playMs(2000);
	}

	private void closeUpOnTheMan()
	{
		talkTo(man);
		assertTrue("close-up on", isCloseUp());
	}

	private boolean isCloseUp()
	{
		return rig.game.zoom != OWN_ZOOM;
	}

	/** Pixels above the middle of the screen, for something straight ahead. */
	private double onScreen(double height, double units)
	{
		double up = Math.atan2(height - 200, units + 64) + rig.game.pitchTarget * 2 * Math.PI / 16384;
		return rig.game.client.getScale() * Math.tan(up);
	}

	private void assertOwnView(String when)
	{
		assertEquals(when + ": zoom", OWN_ZOOM, rig.game.zoom);
		assertEquals(when + ": look height", OWN_LOOK_HEIGHT, rig.game.pitchTarget);
	}

	@Test
	public void showsHeadAndShouldersOfAnyone() throws Exception
	{
		for (int height : new int[] {185, 196, 235})
		{
			for (int tiles : new int[] {1, 3})
			{
				inEyeView();
				man.height = height;
				man.north = tiles * TILE;
				closeUpOnTheMan();
				String who = height + " tall, " + tiles + " tiles away";
				assertEquals(who + ": top of the head", HEAD_LINE, onScreen(height, man.north), 4);
				assertEquals(who + ": 40% down", BOTTOM_EDGE, onScreen(height * 0.6, man.north), 4);
			}
		}
	}

	@Test
	public void showsAllOfSomeoneSmall()
	{
		man.height = 128;
		closeUpOnTheMan();
		assertEquals("top of the head", HEAD_LINE, onScreen(128, TILE), 4);
		assertEquals("feet", -HEAD_LINE, onScreen(0, TILE), 4);
		assertEquals("as in the operator's goblin picture, at 440", 440, rig.game.zoom, 60);
		assertEquals("and 1488", 1488, rig.game.pitchTarget, 60);
	}

	@Test
	public void aGiantIsSeenFromAsFarAsEyeViewAllows() throws Exception
	{
		rig.set("firstperson", "eyeZoom", 300);
		rig.playMs(100);
		man.height = 500;
		talkTo(man);
		assertEquals(128, rig.game.zoom);
		assertEquals("level", 1, rig.game.pitchTarget);
	}

	@Test
	public void turnsToFaceThem() throws Exception
	{
		int[][] places = {{0, 200, 0}, {-200, 0, 4096}, {0, -200, 8192}, {200, 0, 12288}};
		for (int[] place : places)
		{
			inEyeView();
			man.east = place[0];
			man.north = place[1];
			closeUpOnTheMan();
			rig.playMs(1000);
			assertEquals(place[2], rig.game.yawTarget, 2);
		}
	}

	@Test
	public void onlyWhenNothingSpeaksAgainstIt() throws Exception
	{
		assertStarts("the control", true, () -> { });
		assertStarts("as changed by a quest, portrait plain", true, () -> man.shownId = 99);
		assertStarts("as changed by a quest, portrait changed", true, () -> man.id = 99, 7);
		assertStarts("a stranger's portrait", false, () -> { }, 8);
		assertStarts("six tiles away", false, () -> man.north = 6 * TILE);
		assertStarts("in a cutscene", false, () -> rig.game.varbits.put(VarbitID.CUTSCENE_STATUS, 1));
		assertStarts("while you look around", false, () -> rig.plugin.getLookHandler().setLookHeld(true));
		assertStarts("switched off", false, () -> rig.set("firstperson", "dialogueCloseUp", false));
		assertStarts("in a fight", false, () ->
		{
			FakeClient.Person goblin = rig.game.new Person(TILE, 0);
			goblin.combatLevel = 2;
			goblin.target = rig.game.player;
		});
		assertStarts("someone harmless follows you", true, () -> rig.game.new Person(TILE, 0).target = rig.game.player);
		assertStarts("they can fight, and face you to talk", true, () ->
		{
			man.combatLevel = 2;
			man.target = rig.game.player;
		});
		assertStarts("gone", false, () -> rig.eventBus.post(new NpcDespawned(man.npc)));
	}

	private void assertStarts(String when, boolean expected, Runnable circumstance) throws Exception
	{
		assertStarts(when, expected, circumstance, 7);
	}

	private void assertStarts(String when, boolean expected, Runnable circumstance, int portrait) throws Exception
	{
		inEyeView();
		click(man);
		circumstance.run();
		speaks(WidgetModelType.NPC_CHATHEAD, portrait);
		rig.playMs(1000);
		assertEquals(when, expected, isCloseUp());
	}

	@Test
	public void onlyForSomeoneYouClicked()
	{
		speaks(man);
		rig.playMs(1000);
		assertOwnView("nobody clicked");

		FakeClient.Person twin = rig.game.new Person(TILE, 0);
		talkTo(twin);
		assertTrue(isCloseUp());
		assertEquals("the one you clicked, to the east", 12288, rig.game.yawTarget, 2);
	}

	@Test
	public void notForYourOwnPortrait()
	{
		click(man);
		speaks(WidgetModelType.LOCAL_PLAYER_CHATHEAD, man.id);
		rig.playMs(1000);
		assertOwnView("your own line");
	}

	@Test
	public void theNormalCameraIsLeftAlone()
	{
		rig.pressEyeKey();
		assertEquals(ORBIT, rig.plugin.getCameraState());
		int zoom = rig.game.zoom;
		int pitch = rig.game.pitchTarget;
		talkTo(man);
		assertEquals(zoom, rig.game.zoom);
		assertEquals(pitch, rig.game.pitchTarget);
	}

	@Test
	public void lettingGoOfTheKeyGoesStraightToTheCloseUp()
	{
		rig.eyeKeyDown();
		rig.playMs(800);
		click(man);
		speaks(man);
		rig.playMs(100);
		assertEquals(ORBIT, rig.plugin.getCameraState());
		rig.eyeKeyUp();
		assertGrowsSteadily("from the reach", 700);
		assertEquals(HEAD_LINE, onScreen(man.height, man.north), 4);
	}

	@Test
	public void aDialogueThatOpensOnTheWayInBendsTheWay()
	{
		rig.eyeKeyDown();
		rig.playMs(800);
		click(man);
		rig.eyeKeyUp();
		rig.playMs(300);
		speaks(man);
		assertGrowsSteadily("from halfway", 700);
		assertEquals(HEAD_LINE, onScreen(man.height, man.north), 4);
	}

	@Test
	public void bendingTheWayInDoesNotStopTheZoom()
	{
		rig.eyeKeyDown();
		rig.playMs(800);
		click(man);
		rig.eyeKeyUp();
		rig.playMs(300);
		double before = sizeOfTheMan();
		rig.playMs(20);
		double pace = sizeOfTheMan() / before;
		speaks(man);
		rig.playMs(20);
		before = sizeOfTheMan();
		rig.playMs(20);
		assertEquals("pace", pace, sizeOfTheMan() / before, (pace - 1) / 2);
	}

	private void assertGrowsSteadily(String from, int ms)
	{
		List<Double> sizes = new ArrayList<>();
		for (int played = 0; played < ms; played += 20)
		{
			rig.playMs(20);
			sizes.add(sizeOfTheMan());
		}
		for (int i = 1; i < sizes.size(); i++)
		{
			assertTrue(from + ", frame " + i + " " + sizes, sizes.get(i) > sizes.get(i - 1) * 0.997);
		}
		assertTrue(from + ": ends much larger", sizes.get(sizes.size() - 1) > sizes.get(0) * 1.5);
	}

	private double sizeOfTheMan()
	{
		double facing = rig.game.yawTarget * 2 * Math.PI / 16384;
		double tilt = rig.game.pitchTarget * 2 * Math.PI / 16384;
		double back = EyeCameraDriver.orbitDistance(rig.game.pitchTarget) * Math.cos(tilt);
		double cameraNorth = rig.game.focalNorth - back * Math.cos(facing);
		return rig.game.client.getScale() / Math.max(1, 6400 + man.north - cameraNorth);
	}

	@Test
	public void aHalfTurnTakesItsTime()
	{
		man.north = -TILE;
		click(man);
		speaks(man);
		int before = rig.game.yawTarget;
		int ms = 0;
		while (Math.abs(rig.game.yawTarget - 8192) > 2)
		{
			rig.playMs(20);
			ms += 20;
			int turned = Math.abs(FirstPersonPlugin.signedCircularDiff(rig.game.yawTarget, before, 16384));
			assertTrue("turned " + turned / DEGREE + " degrees in a frame", turned <= 160 * DEGREE * 0.02 + 1);
			before = rig.game.yawTarget;
			assertTrue("arrives, " + rig.game.yawTarget, ms < 3000);
		}
		assertTrue("took " + ms, ms >= 1100);
	}

	@Test
	public void turnTiltAndZoomArriveTogether()
	{
		man.east = 10;
		man.north = -TILE;
		click(man);
		speaks(man);
		rig.playMs(840);
		int[] halfway = {rig.game.zoom, rig.game.pitchTarget, rig.game.yawTarget};
		rig.playMs(1500);
		int[] there = {rig.game.zoom, rig.game.pitchTarget, rig.game.yawTarget};
		int[] start = {OWN_ZOOM, OWN_LOOK_HEIGHT, 16384};
		for (int i = 0; i < 3; i++)
		{
			double share = (halfway[i] - start[i]) / (double) (there[i] - start[i]);
			assertTrue("part " + i + " was " + share + " of the way", share > 0.3 && share < 0.7);
		}
	}

	@Test
	public void withoutGlideItIsACut()
	{
		rig.set("firstperson", "glide", false);
		man.north = -TILE;
		click(man);
		speaks(man);
		rig.playMs(40);
		assertEquals(8192, rig.game.yawTarget, 2);
		assertEquals(HEAD_LINE, onScreen(man.height, TILE), 4);
		silence();
		rig.playMs(1300);
		assertOwnView("and back");
	}

	@Test
	public void nothingInTheConversationMovesIt()
	{
		closeUpOnTheMan();
		int[] framed = {rig.game.zoom, rig.game.pitchTarget, rig.game.yawTarget};
		assertStays("your line", framed, () -> says(InterfaceID.ChatRight.UNIVERSE, FakeClient.visibleWidget()), 3000);
		assertStays("a menu", framed, () -> says(InterfaceID.Chatmenu.OPTIONS, FakeClient.visibleWidget()), 3000);
		assertStays("someone else", framed, () -> speaks(WidgetModelType.NPC_CHATHEAD, 55), 3000);
		assertStays("they shift their weight", framed, () -> man.east = 15, 1000);
		assertStays("a gap", framed, this::silence, 1100);
		assertStays("the same one again", framed, () -> speaks(man), 3000);
	}

	private void assertStays(String when, int[] framed, Runnable event, int ms)
	{
		event.run();
		rig.playMs(ms);
		assertEquals(when + ": zoom", framed[0], rig.game.zoom);
		assertEquals(when + ": tilt", framed[1], rig.game.pitchTarget);
		assertEquals(when + ": direction", framed[2], rig.game.yawTarget);
	}

	/** One tile a game tick, as they walk. */
	private void walk(int tilesEast, int tilesNorth, Runnable eachFrame)
	{
		int tiles = Math.max(Math.abs(tilesEast), Math.abs(tilesNorth));
		int frames = tiles * 30;
		int east = man.east;
		int north = man.north;
		for (int i = 1; i <= frames; i++)
		{
			man.east = east + tilesEast * TILE * i / frames;
			man.north = north + tilesNorth * TILE * i / frames;
			rig.playMs(20);
			eachFrame.run();
		}
	}

	private double degreesOffCentre()
	{
		double bearing = Math.toDegrees(Math.atan2(-man.east, man.north));
		double off = bearing - rig.game.yawTarget / DEGREE;
		return Math.abs(off - 360 * Math.round(off / 360));
	}

	@Test
	public void followsThemWhenTheyWalk() throws Exception
	{
		int[][] walks = {{1, 0}, {0, 2}, {-2, 1}, {2, -2}};
		for (int[] walk : walks)
		{
			inEyeView();
			man.north = 2 * TILE;
			closeUpOnTheMan();
			int[] yaw = {rig.game.yawTarget};
			walk(walk[0], walk[1], () ->
			{
				assertTrue("in view, " + degreesOffCentre() + " degrees off", degreesOffCentre() < 20);
				int turned = Math.abs(FirstPersonPlugin.signedCircularDiff(rig.game.yawTarget, yaw[0], 16384));
				assertTrue("calmly, " + turned, turned <= 160 * DEGREE * 0.02 + 1);
				yaw[0] = rig.game.yawTarget;
			});
			rig.playMs(2000);
			assertEquals("faces them", 0, degreesOffCentre(), 0.2);
			assertEquals("head", HEAD_LINE, onScreen(man.height, Math.hypot(man.east, man.north)), 6);
			int[] framed = {rig.game.zoom, rig.game.pitchTarget, rig.game.yawTarget};
			assertStays("then rests", framed, () -> { }, 1000);
		}
	}

	@Test
	public void setsOffGentlyWhenTheyWalk()
	{
		man.north = 2 * TILE;
		closeUpOnTheMan();
		int[] before = {rig.game.yawTarget, 0};
		walk(1, 0, () ->
		{
			int speed = Math.abs(FirstPersonPlugin.signedCircularDiff(rig.game.yawTarget, before[0], 16384));
			assertTrue("from " + before[1] + " to " + speed, Math.abs(speed - before[1]) < 1.2 * DEGREE * 0.5);
			before[0] = rig.game.yawTarget;
			before[1] = speed;
		});
	}

	@Test
	public void followsWithTheClosenessYouScrolledTo()
	{
		closeUpOnTheMan();
		rig.game.zoomTo(rig.game.zoom - 100);
		rig.playMs(100);
		walk(0, 1, () -> { });
		rig.playMs(2000);
		int followed = rig.game.zoom;
		silence();
		rig.playMs(2000);
		assertEquals(-100, (int) rig.get("firstperson", "dialogueCloseness", Integer.class));
		speaks(man);
		rig.playMs(1500);
		assertEquals("as a close-up starting there", rig.game.zoom, followed, 2);
	}

	@Test
	public void followsNobodyOnceYouLookAround() throws Exception
	{
		closeUpOnTheMan();
		rig.lookDownFor(10);
		int[] yours = {rig.game.zoom, rig.game.pitchTarget, rig.game.yawTarget};
		assertStays("before they walk", yours, () -> man.east = TILE, 1000);

		inEyeView();
		closeUpOnTheMan();
		walk(1, 0, () -> { });
		rig.lookDownFor(10);
		int[] during = {rig.game.zoom, rig.game.pitchTarget, rig.game.yawTarget};
		assertStays("while following", during, () -> man.east = 2 * TILE, 1000);
	}

	@Test
	public void letsThemGoWhenTheyWalkFarAway()
	{
		closeUpOnTheMan();
		walk(0, 5, () -> { });
		rig.playMs(1500);
		assertEquals(OWN_ZOOM, rig.game.zoom);
		assertEquals(OWN_LOOK_HEIGHT, rig.game.pitchTarget);
	}

	@Test
	public void endsAfterTheLastLineAndKeepsFacingThem()
	{
		man.east = -TILE;
		man.north = 0;
		closeUpOnTheMan();
		int facing = rig.game.yawTarget;
		int zoom = rig.game.zoom;
		silence();
		rig.playMs(1300);
		assertTrue("on the way back", rig.game.zoom < zoom);
		rig.playMs(700);
		assertOwnView("back");
		assertEquals(facing, rig.game.yawTarget);

		speaks(man);
		rig.playMs(1000);
		assertEquals("a new conversation gets one too", zoom, rig.game.zoom);
	}

	@Test
	public void someoneElseYouClickIsANewConversation()
	{
		closeUpOnTheMan();
		FakeClient.Person neighbour = rig.game.new Person(TILE, 0);
		neighbour.id = 8;
		talkTo(neighbour);
		assertEquals(12288, rig.game.yawTarget, 2);
		silence();
		rig.playMs(2000);
		assertOwnView("back");
	}

	@Test
	public void lookingAroundStopsTheTurnAndKeepsYourTilt() throws Exception
	{
		man.north = -TILE;
		click(man);
		speaks(man);
		rig.playMs(400);
		rig.lookDownFor(10);
		int yaw = rig.game.yawTarget;
		int tilt = rig.game.pitchTarget;
		rig.playMs(2000);
		assertEquals("turn", yaw, rig.game.yawTarget);
		assertEquals("tilt", tilt, rig.game.pitchTarget);
		assertTrue("the zoom arrives", rig.game.zoom > 400);
		silence();
		rig.playMs(2000);
		assertEquals("zoom goes back", OWN_ZOOM, rig.game.zoom);
		assertEquals("your tilt stays", tilt, rig.game.pitchTarget);
	}

	@Test
	public void holdingTheLookKeyIsEnoughToStopTheTurn()
	{
		man.north = -TILE;
		click(man);
		speaks(man);
		rig.playMs(400);
		int yaw = rig.game.yawTarget;
		int tilt = rig.game.pitchTarget;
		assertNotEquals("turning", NORTH, yaw);
		rig.plugin.getLookHandler().setLookHeld(true);
		rig.playMs(1000);
		assertEquals(yaw, rig.game.yawTarget);
		assertEquals(tilt, rig.game.pitchTarget);
	}

	@Test
	public void aTiltFromTheMouseWheelButtonStaysToo()
	{
		closeUpOnTheMan();
		rig.game.pitchTarget = 900;
		rig.playMs(100);
		silence();
		rig.playMs(2000);
		assertEquals(OWN_ZOOM, rig.game.zoom);
		assertEquals(900, rig.game.pitchTarget);
	}

	@Test
	public void aDialogueOpeningOnTheWayOutDoesNotDisturbTheReach() throws Exception
	{
		int[] zooms = new int[2];
		for (int i = 0; i < 2; i++)
		{
			inEyeView();
			click(man);
			rig.eyeKeyDown();
			rig.playMs(100);
			if (i == 1)
			{
				speaks(man);
			}
			rig.playMs(200);
			assertEquals("still on the way", EYE, rig.plugin.getCameraState());
			zooms[i] = rig.game.zoom;
		}
		assertEquals(zooms[0], zooms[1]);
	}

	@Test
	public void theNormalCameraStillTurnsToAnOpponentAfterwards()
	{
		man.north = -TILE;
		click(man);
		speaks(man);
		rig.playMs(400);
		rig.eyeKeyDown();
		rig.playMs(800);
		rig.game.yawTarget = 2000;
		FakeClient.Person goblin = rig.game.new Person(TILE, 0);
		goblin.combatLevel = 2;
		rig.game.opponent = goblin.npc;
		rig.eventBus.post(new InteractingChanged(rig.game.player, goblin.npc));
		rig.game.gameState = GameState.LOADING;
		rig.eyeKeyUp();
		rig.playMs(200);
		assertNotEquals("turning", 2000, rig.game.yawTarget);
	}

	@Test
	public void lookingAroundOnceItIsThereKeepsYourTiltToo() throws Exception
	{
		closeUpOnTheMan();
		rig.lookDownFor(10);
		int tilt = rig.game.pitchTarget;
		silence();
		rig.playMs(2000);
		assertEquals(OWN_ZOOM, rig.game.zoom);
		assertEquals(tilt, rig.game.pitchTarget);
	}

	@Test
	public void anotherHandOnTheDirectionStopsTheTurn()
	{
		man.north = -TILE;
		click(man);
		speaks(man);
		rig.playMs(400);
		rig.game.yawTarget = 14000;
		rig.playMs(2000);
		assertEquals(14000, rig.game.yawTarget);
	}

	@Test
	public void scrollingIsSavedForConversationsOnly()
	{
		closeUpOnTheMan();
		int zoom = rig.game.zoom;
		rig.game.zoomTo(zoom + 100);
		rig.playMs(1000);
		assertEquals("stays where you scrolled", zoom + 100, rig.game.zoom);
		silence();
		rig.playMs(2000);
		assertOwnView("back");
		assertEquals(100, (int) rig.get("firstperson", "dialogueCloseness", Integer.class));
		speaks(man);
		rig.playMs(1000);
		assertEquals("next time", zoom + 100, rig.game.zoom, 1);
	}

	@Test
	public void scrollingOnTheWayCountsToo()
	{
		closeUpOnTheMan();
		int zoom = rig.game.zoom;
		silence();
		rig.playMs(2000);
		speaks(man);
		rig.playMs(300);
		rig.game.zoomTo(rig.game.zoom - 60);
		rig.playMs(1000);
		assertEquals(zoom - 60, rig.game.zoom, 1);
	}

	@Test
	public void scrollingBackFromTheLimitCountsFromTheLimit()
	{
		rig.set("firstperson", "dialogueCloseness", 400);
		closeUpOnTheMan();
		assertEquals("at the limit", 896, rig.game.zoom);
		rig.game.zoomTo(846);
		rig.playMs(100);
		silence();
		rig.playMs(2000);
		speaks(man);
		rig.playMs(1000);
		assertEquals("next time", 846, rig.game.zoom, 1);
	}

	@Test
	public void aClickDoesNotOutliveThePlugin() throws Exception
	{
		click(man);
		rig.stopPlugin();
		rig.startPlugin();
		rig.pressEyeKey();
		speaks(man);
		rig.playMs(1000);
		assertOwnView("clicked before the restart");
		talkTo(man);
		assertTrue("clicked after it", isCloseUp());
	}

	@Test
	public void scrollingIsSavedWhenTheCloseUpIsCutShort()
	{
		closeUpOnTheMan();
		rig.game.zoomTo(rig.game.zoom + 100);
		rig.playMs(100);
		rig.pressToggleKey();
		assertEquals(100, (int) rig.get("firstperson", "dialogueCloseness", Integer.class));
	}

	@Test
	public void theClosenessSettingAppliesLive()
	{
		closeUpOnTheMan();
		int zoom = rig.game.zoom;
		rig.set("firstperson", "dialogueCloseness", -150);
		rig.playMs(100);
		assertEquals(zoom - 150, rig.game.zoom, 1);
	}

	@Test
	public void theKeyLeavesFromTheCloseUpAndComingBackBringsItBack() throws Exception
	{
		Runnable theirLine = () -> speaks(man);
		Runnable yourLine = () -> says(InterfaceID.ChatRight.UNIVERSE, FakeClient.visibleWidget());
		Runnable aMenu = () -> says(InterfaceID.Chatmenu.OPTIONS, FakeClient.visibleWidget());
		for (Runnable showing : List.of(theirLine, yourLine, aMenu))
		{
			inEyeView();
			closeUpOnTheMan();
			int[] framed = {rig.game.zoom, rig.game.pitchTarget, rig.game.yawTarget};
			showing.run();
			rig.eyeKeyDown();
			assertEquals("no jump", framed[0], rig.game.zoom, 5);
			rig.playMs(800);
			assertEquals(ORBIT, rig.plugin.getCameraState());
			rig.game.yawTarget = 2000;
			rig.eyeKeyUp();
			rig.playMs(2000);
			assertEquals(EYE, rig.plugin.getCameraState());
			assertStays("as before", framed, () -> { }, 100);
			assertNull("you never scrolled", rig.get("firstperson", "dialogueCloseness", Integer.class));
		}
	}

	@Test
	public void comingBackAfterTheConversationIsYourOwnView()
	{
		closeUpOnTheMan();
		rig.eyeKeyDown();
		rig.playMs(800);
		silence();
		rig.playMs(1300);
		says(InterfaceID.ChatRight.UNIVERSE, FakeClient.visibleWidget());
		rig.eyeKeyUp();
		rig.playMs(1000);
		assertOwnView("this is another conversation");
	}

	@Test
	public void comingBackAfterAHitIsYourOwnView()
	{
		closeUpOnTheMan();
		hit();
		rig.playMs(1000);
		rig.eyeKeyDown();
		rig.playMs(800);
		rig.eyeKeyUp();
		rig.playMs(2000);
		assertOwnView("the hit ended it");
	}

	@Test
	public void aHitWhileYouAreOutCountsToo()
	{
		closeUpOnTheMan();
		rig.eyeKeyDown();
		rig.playMs(800);
		hit();
		rig.eyeKeyUp();
		rig.playMs(2000);
		assertOwnView("hit while out");
	}

	@Test
	public void comingBackToSomeoneWhoLeftIsYourOwnView()
	{
		closeUpOnTheMan();
		says(InterfaceID.ChatRight.UNIVERSE, FakeClient.visibleWidget());
		rig.eyeKeyDown();
		rig.playMs(800);
		rig.eventBus.post(new NpcDespawned(man.npc));
		rig.eyeKeyUp();
		rig.playMs(2000);
		assertOwnView("gone");
	}

	private void hit()
	{
		HitsplatApplied hit = new HitsplatApplied();
		hit.setActor(rig.game.player);
		hit.setHitsplat(FakeClient.proxy(Hitsplat.class, (name, args) -> null));
		rig.eventBus.post(hit);
	}

	@Test
	public void theKeyTurnsAMovementAroundWithoutAJump()
	{
		rig.eyeKeyDown();
		rig.playMs(800);
		click(man);
		speaks(man);
		rig.eyeKeyUp();
		rig.playMs(400);
		int zoom = rig.game.zoom;
		int tilt = rig.game.pitchTarget;
		rig.eyeKeyDown();
		assertEquals("zoom", zoom, rig.game.zoom, 5);
		assertEquals("tilt", tilt, rig.game.pitchTarget, 20);
		rig.playMs(800);
		assertEquals(ORBIT, rig.plugin.getCameraState());
	}

	@Test
	public void changingYourMindOnTheWayOutBringsYouBackSmoothly() throws Exception
	{
		int closeUp = zoomAfterChangingYourMind(() -> { });
		assertTrue("the close-up, " + closeUp, closeUp > 400);
		inEyeView();
		assertEquals("your own view, once they are done", OWN_ZOOM, zoomAfterChangingYourMind(() ->
		{
			silence();
			rig.eventBus.post(new NpcDespawned(man.npc));
		}));
	}

	private int zoomAfterChangingYourMind(Runnable meanwhile)
	{
		closeUpOnTheMan();
		rig.eyeKeyDown();
		meanwhile.run();
		rig.playMs(320);
		int zoom = rig.game.zoom;
		rig.eyeKeyUp();
		assertEquals("no jump", zoom, rig.game.zoom, 12);
		for (int frame = 0; frame < 50; frame++)
		{
			int before = rig.game.zoom;
			rig.playMs(20);
			assertEquals("frame " + frame, before, rig.game.zoom, 60);
		}
		assertEquals(EYE, rig.plugin.getCameraState());
		return rig.game.zoom;
	}

	@Test
	public void troubleEndsIt() throws Exception
	{
		assertEndsWith("a hit", this::hit);
		assertEndsWith("an attacker", () ->
		{
			FakeClient.Person goblin = rig.game.new Person(TILE, 0);
			goblin.combatLevel = 2;
			goblin.target = rig.game.player;
			rig.eventBus.post(new InteractingChanged(goblin.npc, rig.game.player));
		});
		assertEndsWith("they disappear", () -> rig.eventBus.post(new NpcDespawned(man.npc)));
		assertEndsWith("switched off", () -> rig.set("firstperson", "dialogueCloseUp", false));

		inEyeView();
		closeUpOnTheMan();
		man.combatLevel = 2;
		rig.eventBus.post(new InteractingChanged(man.npc, rig.game.player));
		rig.playMs(1000);
		assertTrue("they turn to you to talk", isCloseUp());
	}

	private void assertEndsWith(String trouble, Runnable event) throws Exception
	{
		inEyeView();
		closeUpOnTheMan();
		event.run();
		rig.playMs(3000);
		assertEquals(EYE, rig.plugin.getCameraState());
		assertOwnView(trouble);
	}

	@Test
	public void yourOwnFramingIsNeverTouched() throws Exception
	{
		Consumer<PluginRig> logout = r -> r.enter(GameState.LOGIN_SCREEN);
		for (int ms : new int[] {300, 2000, 3500})
		{
			for (Consumer<PluginRig> exit : List.of(logout, PluginRig::pressToggleKey, PluginRig::pressEyeKey))
			{
				inEyeView();
				rig.game.pitchTarget = 500;
				rig.playMs(100);
				click(man);
				speaks(man);
				rig.playMs(Math.min(ms, 2000));
				silence();
				rig.playMs(Math.max(0, ms - 2000));
				exit.accept(rig);
				assertNotEquals(EYE, rig.plugin.getCameraState());
				assertEquals("after " + ms, OWN_ZOOM, (int) rig.get("firstperson", "eyeZoom", Integer.class));
				if (exit == logout)
				{
					rig.enter(GameState.LOGGED_IN);
					rig.playMs(1300);
					rig.pressEyeKey();
					rig.playMs(1000);
					assertEquals("look height after " + ms, 500, rig.game.pitchTarget);
				}
			}
		}
	}

	@Test
	public void keysAndClicksReachTheGame()
	{
		click(man);
		speaks(man);
		rig.playMs(200);
		assertTrue(isCloseUp());
		assertTrue(rig.typeReachesGame(' '));
		assertTrue(rig.actionReachesGame(MenuAction.WIDGET_CONTINUE));
		rig.playMs(1000);
		assertTrue(rig.typeReachesGame('1'));
		assertTrue(rig.actionReachesGame(MenuAction.WIDGET_CONTINUE));
	}

	@Test
	public void theNormalCameraIsNotFoughtAfterwards()
	{
		closeUpOnTheMan();
		rig.pressEyeKey();
		assertEquals(ORBIT, rig.plugin.getCameraState());
		int yaw = rig.game.yawTarget;
		rig.playMs(1000);
		assertEquals(yaw, rig.game.yawTarget);
		assertFalse(rig.plugin.isCameraOverridden());
	}
}
