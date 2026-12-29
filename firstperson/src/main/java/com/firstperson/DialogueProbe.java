package com.firstperson;

import java.util.function.Consumer;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.eventbus.Subscribe;

/** ponytail: logging only, to settle the three open facts in ADR-0005. Delete it once they are answered. */
@Slf4j
class DialogueProbe
{
	private static final int NOTHING = -1;

	Consumer<String> out = log::info;

	private final Client client;
	private NPC clicked;
	private int portrait = NOTHING;
	private boolean wasOpen;
	private int ticksClosed;

	@Inject
	DialogueProbe(Client client)
	{
		this.client = client;
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		NPC npc = event.getMenuEntry().getNpc();
		if (npc != null)
		{
			clicked = npc;
		}
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		Widget head = client.getWidget(InterfaceID.ChatLeft.HEAD);
		boolean open = head != null || isOpen(InterfaceID.ChatRight.UNIVERSE) || isOpen(InterfaceID.Chatmenu.OPTIONS)
			|| isOpen(InterfaceID.Objectbox.UNIVERSE) || isOpen(InterfaceID.ChatBoth.UNIVERSE);
		if (open && !wasOpen)
		{
			out.accept("[FPV] dialogue opened, " + ticksClosed + " client ticks after the last one closed");
		}
		ticksClosed = open ? 0 : ticksClosed + 1;
		wasOpen = open;

		int shown = head == null ? NOTHING : head.getModelId();
		if (shown != portrait && shown != NOTHING)
		{
			out.accept("[FPV] portrait type " + head.getModelType() + " id " + shown + ", last clicked " + describe(clicked));
		}
		portrait = shown;
	}

	private boolean isOpen(int component)
	{
		return client.getWidget(component) != null;
	}

	private static String describe(NPC npc)
	{
		if (npc == null)
		{
			return "nobody";
		}
		NPCComposition plain = npc.getComposition();
		NPCComposition changed = npc.getTransformedComposition();
		return "npc id " + npc.getId() + ", plain " + (plain == null ? NOTHING : plain.getId())
			+ ", changed " + (changed == null ? NOTHING : changed.getId())
			+ ", height " + npc.getLogicalHeight() + ", model " + npc.getModelHeight();
	}
}
