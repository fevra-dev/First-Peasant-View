package com.firstperson;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetModelType;

/** Who you clicked last, and whether a dialogue is open. ADR-0005 rule 10: ids only, never what is said. */
class Conversation
{
	private static final long OVER_AFTER_NANOS = 1_200_000_000L;
	private static final int[] DIALOGUES = {InterfaceID.ChatLeft.HEAD, InterfaceID.ChatRight.UNIVERSE, InterfaceID.Chatmenu.OPTIONS,
		InterfaceID.Objectbox.UNIVERSE, InterfaceID.ChatBoth.UNIVERSE};

	private final Client client;
	private NPC clicked;
	private long lastOpenNanos;
	private boolean over = true;

	@Inject
	Conversation(Client client)
	{
		this.client = client;
	}

	void clicked(NPC npc)
	{
		clicked = npc;
	}

	void gone(NPC npc)
	{
		if (npc == clicked)
		{
			clicked = null;
		}
	}

	void frame(long nowNanos)
	{
		if (isDialogueOpen())
		{
			lastOpenNanos = nowNanos;
			over = false;
		}
		else if (nowNanos - lastOpenNanos > OVER_AFTER_NANOS)
		{
			over = true;
		}
	}

	/** No dialogue is open, and none has been for longer than the gap between two lines. */
	boolean isOver()
	{
		return over;
	}

	/** The one you last clicked, while their portrait is showing, or null. */
	NPC speaker()
	{
		Widget portrait = client.getWidget(InterfaceID.ChatLeft.HEAD);
		boolean theirs = clicked != null && portrait != null && portrait.getModelType() == WidgetModelType.NPC_CHATHEAD
			&& isIdOf(clicked, portrait.getModelId());
		return theirs ? clicked : null;
	}

	private boolean isDialogueOpen()
	{
		for (int dialogue : DIALOGUES)
		{
			if (client.getWidget(dialogue) != null)
			{
				return true;
			}
		}
		return false;
	}

	/** A quest can change an NPC's id. Its portrait then has the plain one, measured 2026-12-28. */
	private static boolean isIdOf(NPC npc, int id)
	{
		NPCComposition plain = npc.getComposition();
		return id == npc.getId() || plain != null && id == plain.getId();
	}
}
