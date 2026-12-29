package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Canvas;
import java.awt.FontMetrics;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Keybind;
import net.runelite.client.ui.FontManager;
import org.junit.Test;

/** RuneLite cuts off a name that is too long, never wraps a tooltip, and sorts by name whatever has no position. */
public class SettingsPanelTest
{
	private static final FontMetrics FONT = new Canvas().getFontMetrics(FontManager.getRunescapeFont());
	private static final int BESIDE_A_CHECKBOX = FONT.stringWidth("Scale combat zoom by target si");
	private static final int BESIDE_A_BOX = FONT.stringWidth("Sensitivity while rea");
	private static final int TOOLTIP_CHARACTERS = 80;

	@Test
	public void everySettingHasItsOwnPlaceInASection() throws Exception
	{
		Map<String, Set<Integer>> places = new HashMap<>();
		Map<String, Set<String>> names = new HashMap<>();
		for (Field field : FirstPersonConfig.class.getDeclaredFields())
		{
			if (field.isAnnotationPresent(ConfigSection.class))
			{
				places.put((String) field.get(null), new HashSet<>());
				names.put((String) field.get(null), new HashSet<>());
			}
		}
		for (Method method : FirstPersonConfig.class.getDeclaredMethods())
		{
			ConfigItem item = method.getAnnotation(ConfigItem.class);
			assertTrue(item.keyName() + " has no section", places.containsKey(item.section()));
			assertTrue(item.keyName() + " shares its position", places.get(item.section()).add(item.position()));
			assertTrue(item.keyName() + " shares its name", names.get(item.section()).add(item.name()));
			assertEquals("one name in the code and the profile", method.getName(), item.keyName());
		}
		assertFalse("an empty section", places.containsValue(Set.of()));
	}

	@Test
	public void namesAndTooltipsFit()
	{
		for (Method method : FirstPersonConfig.class.getDeclaredMethods())
		{
			ConfigItem item = method.getAnnotation(ConfigItem.class);
			int room = method.getReturnType() == boolean.class ? BESIDE_A_CHECKBOX : BESIDE_A_BOX;
			assertTrue(item.name() + " is cut off", FONT.stringWidth(item.name()) <= room);
			assertFalse(item.name() + " has no description", item.description().isEmpty());
			for (String line : item.description().split("<br>"))
			{
				assertTrue(line.length() + " characters: " + line, line.length() <= TOOLTIP_CHARACTERS);
			}
		}
	}

	@Test
	public void keysStartUnset()
	{
		FirstPersonConfig defaults = new FirstPersonConfig()
		{
		};
		assertEquals(Keybind.NOT_SET, defaults.toggleKey());
		assertEquals(Keybind.NOT_SET, defaults.eyeViewKey());
		assertEquals(Keybind.NOT_SET, defaults.lookKey());
	}
}
