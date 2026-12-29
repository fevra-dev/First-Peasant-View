package com.firstperson;

import static net.runelite.api.MenuAction.*;

import java.util.EnumSet;
import java.util.Set;
import net.runelite.api.MenuAction;

final class EyeClicks
{
	private static final Set<MenuAction> OUTSIDE_THE_SCENE = EnumSet.of(CANCEL,
		CC_OP, CC_OP_LOW_PRIORITY,
		ITEM_FIRST_OPTION, ITEM_SECOND_OPTION, ITEM_THIRD_OPTION, ITEM_FOURTH_OPTION, ITEM_FIFTH_OPTION, ITEM_USE, ITEM_USE_ON_ITEM,
		WIDGET_FIRST_OPTION, WIDGET_SECOND_OPTION, WIDGET_THIRD_OPTION, WIDGET_FOURTH_OPTION, WIDGET_FIFTH_OPTION,
		WIDGET_TYPE_1, WIDGET_TYPE_4, WIDGET_TYPE_5, WIDGET_TARGET, WIDGET_TARGET_ON_WIDGET, WIDGET_USE_ON_ITEM, WIDGET_CLOSE, WIDGET_CONTINUE,
		EXAMINE_OBJECT, EXAMINE_NPC, EXAMINE_ITEM_GROUND, EXAMINE_ITEM, EXAMINE_WORLD_ENTITY,
		RUNELITE, RUNELITE_WIDGET, RUNELITE_HIGH_PRIORITY, RUNELITE_LOW_PRIORITY,
		RUNELITE_OVERLAY, RUNELITE_OVERLAY_CONFIG, RUNELITE_PLAYER, RUNELITE_INFOBOX);

	static boolean isSceneAction(MenuAction action)
	{
		return !OUTSIDE_THE_SCENE.contains(action);
	}

	static boolean passes(MenuAction action, boolean clickToWalk)
	{
		return !isSceneAction(action) || action == WALK && clickToWalk;
	}
}
