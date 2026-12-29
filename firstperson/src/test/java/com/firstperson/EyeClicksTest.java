package com.firstperson;

import static net.runelite.api.MenuAction.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.EnumMap;
import java.util.Map;
import net.runelite.api.MenuAction;
import org.junit.Test;

/** ADR-0003 rule 5, one line per action. An action RuneLite adds fails here until someone decides about it. */
public class EyeClicksTest
{
	private enum Answer { PASSES, WALKS, SWALLOWED }

	private static final Map<MenuAction, Answer> EXPECTED = new EnumMap<>(MenuAction.class);

	private static void expect(Answer answer, MenuAction... actions)
	{
		for (MenuAction action : actions)
		{
			assertEquals(action + " is listed twice", null, EXPECTED.put(action, answer));
		}
	}

	static
	{
		expect(Answer.PASSES, CC_OP, CC_OP_LOW_PRIORITY);
		expect(Answer.PASSES, ITEM_FIRST_OPTION, ITEM_SECOND_OPTION, ITEM_THIRD_OPTION, ITEM_FOURTH_OPTION, ITEM_FIFTH_OPTION);
		expect(Answer.PASSES, ITEM_USE, ITEM_USE_ON_ITEM);
		expect(Answer.PASSES, WIDGET_FIRST_OPTION, WIDGET_SECOND_OPTION, WIDGET_THIRD_OPTION, WIDGET_FOURTH_OPTION, WIDGET_FIFTH_OPTION);
		expect(Answer.PASSES, WIDGET_TYPE_1, WIDGET_TYPE_4, WIDGET_TYPE_5, WIDGET_CLOSE, WIDGET_CONTINUE);
		expect(Answer.PASSES, WIDGET_TARGET, WIDGET_TARGET_ON_WIDGET, WIDGET_USE_ON_ITEM);
		expect(Answer.PASSES, CANCEL);
		expect(Answer.PASSES, EXAMINE_OBJECT, EXAMINE_NPC, EXAMINE_ITEM_GROUND, EXAMINE_ITEM, EXAMINE_WORLD_ENTITY);
		expect(Answer.PASSES, RUNELITE, RUNELITE_WIDGET, RUNELITE_HIGH_PRIORITY, RUNELITE_LOW_PRIORITY, RUNELITE_OVERLAY,
			RUNELITE_OVERLAY_CONFIG, RUNELITE_PLAYER, RUNELITE_INFOBOX);
		expect(Answer.WALKS, WALK);
		expect(Answer.SWALLOWED, ITEM_USE_ON_GAME_OBJECT, WIDGET_TARGET_ON_GAME_OBJECT, GAME_OBJECT_FIRST_OPTION, GAME_OBJECT_SECOND_OPTION,
			GAME_OBJECT_THIRD_OPTION, GAME_OBJECT_FOURTH_OPTION, GAME_OBJECT_FIFTH_OPTION);
		expect(Answer.SWALLOWED, ITEM_USE_ON_NPC, WIDGET_TARGET_ON_NPC, NPC_FIRST_OPTION, NPC_SECOND_OPTION, NPC_THIRD_OPTION,
			NPC_FOURTH_OPTION, NPC_FIFTH_OPTION);
		expect(Answer.SWALLOWED, ITEM_USE_ON_PLAYER, WIDGET_TARGET_ON_PLAYER, PLAYER_FIRST_OPTION, PLAYER_SECOND_OPTION, PLAYER_THIRD_OPTION,
			PLAYER_FOURTH_OPTION, PLAYER_FIFTH_OPTION, PLAYER_SIXTH_OPTION, PLAYER_SEVENTH_OPTION, PLAYER_EIGHTH_OPTION);
		expect(Answer.SWALLOWED, ITEM_USE_ON_GROUND_ITEM, WIDGET_TARGET_ON_GROUND_ITEM, GROUND_ITEM_FIRST_OPTION, GROUND_ITEM_SECOND_OPTION,
			GROUND_ITEM_THIRD_OPTION, GROUND_ITEM_FOURTH_OPTION, GROUND_ITEM_FIFTH_OPTION);
		expect(Answer.SWALLOWED, WORLD_ENTITY_FIRST_OPTION, WORLD_ENTITY_SECOND_OPTION, WORLD_ENTITY_THIRD_OPTION, WORLD_ENTITY_FOURTH_OPTION,
			WORLD_ENTITY_FIFTH_OPTION, SET_HEADING);
		expect(Answer.SWALLOWED, UNKNOWN);
	}

	@Test
	public void everyActionHasItsAnswer()
	{
		for (MenuAction action : MenuAction.values())
		{
			Answer expected = EXPECTED.get(action);
			assertTrue(action + ": decide whether it may be clicked in eye view", expected != null);
			assertEquals(action + ", walking on", expected != Answer.SWALLOWED, EyeClicks.passes(action, true));
			assertEquals(action + ", walking off", expected == Answer.PASSES, EyeClicks.passes(action, false));
			assertEquals(action + ", in the scene", expected != Answer.PASSES, EyeClicks.isSceneAction(action));
		}
	}
}
