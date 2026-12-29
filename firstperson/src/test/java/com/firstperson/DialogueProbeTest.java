package com.firstperson;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.eventbus.EventBus;
import org.junit.Test;

public class DialogueProbeTest
{
	private final Map<Integer, Widget> widgets = new HashMap<>();
	private final List<String> lines = new ArrayList<>();
	private final EventBus eventBus = new EventBus(e ->
	{
		throw new AssertionError(e);
	});

	@Test
	public void writesOneLinePerPortraitAndPerOpening()
	{
		DialogueProbe probe = new DialogueProbe(FakeClient.proxy(Client.class, (name, args) -> name.equals("getWidget") ? widgets.get(args[0]) : null));
		probe.out = lines::add;
		eventBus.register(probe);

		ticks(3);
		click(null);
		portrait(7);
		ticks(2);
		assertEquals(List.of("[FPV] dialogue opened, 3 client ticks after the last one closed", "[FPV] portrait type 2 id 7, last clicked nobody"), lines);

		lines.clear();
		widgets.clear();
		ticks(5);
		click(npc());
		portrait(7);
		ticks(2);
		assertEquals(List.of("[FPV] dialogue opened, 5 client ticks after the last one closed",
			"[FPV] portrait type 2 id 7, last clicked npc id 6, plain 6, changed 7, height 200, model 190"), lines);

		lines.clear();
		widgets.clear();
		widgets.put(InterfaceID.ChatRight.UNIVERSE, FakeClient.hiddenWidget());
		ticks(4);
		assertEquals("your own line is part of the same dialogue", List.of(), lines);
	}

	private void ticks(int count)
	{
		for (int i = 0; i < count; i++)
		{
			eventBus.post(new ClientTick());
		}
	}

	private void click(NPC npc)
	{
		eventBus.post(new MenuOptionClicked(FakeClient.proxy(MenuEntry.class, (name, args) -> name.equals("getNpc") ? npc : null)));
	}

	private void portrait(int id)
	{
		widgets.put(InterfaceID.ChatLeft.HEAD, FakeClient.proxy(Widget.class, (name, args) ->
			name.equals("getModelId") ? (Object) id : name.equals("getModelType") ? (Object) 2 : null));
	}

	private static NPC npc()
	{
		return FakeClient.proxy(NPC.class, (name, args) ->
		{
			switch (name)
			{
				case "getId": return 6;
				case "getComposition": return composition(6);
				case "getTransformedComposition": return composition(7);
				case "getLogicalHeight": return 200;
				case "getModelHeight": return 190;
				default: return null;
			}
		});
	}

	private static NPCComposition composition(int id)
	{
		return FakeClient.proxy(NPCComposition.class, (name, args) -> name.equals("getId") ? id : null);
	}
}
