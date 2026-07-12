package com.firstperson;

import java.awt.Color;

/**
 * The plugin's entire color vocabulary, in one place. Braun-derived warm
 * neutrals (Rams: color as function, one accent per view) chosen to sit
 * inside RuneScape's parchment-and-gold aesthetic rather than fight it.
 *
 * Rules this file enforces by construction:
 * - One accent: AMBER, and it means exactly one thing — "where you are
 *   pointing/steering" (compass caret, look-steering dot). Nothing else
 *   may be amber.
 * - Marks and text are aged paper, never pure white: pure #FFFFFF reads
 *   as UI chrome laid over the scene; paper reads as part of the world.
 * - Surfaces are warm black, never pure black or cool gray.
 * - Red and green appear only in the diagnostic readout, as function
 *   (inside/clear of the near plane), never as decoration.
 */
final class Palette
{
	/** Aged paper — primary marks, letters, ticks, tile outlines. */
	static final Color PAPER = new Color(0xD4, 0xCC, 0xBC);

	/** Warm black — strip and panel surfaces. */
	static final Color WARM_BLACK = new Color(0x0A, 0x09, 0x07);

	/** The single accent: dial-illumination amber. Pointing/steering only. */
	static final Color AMBER = new Color(0xE8, 0xA0, 0x20);

	/**
	 * Diagnostic "inside near plane", and compass marker for attackable
	 * NPCs (combat level &gt; 0) — red = threat, the one meaning red has
	 * everywhere.
	 */
	static final Color SIGNAL_RED = new Color(0xD6, 0x45, 0x45);

	/** Diagnostic "clear of near plane". */
	static final Color LEAF_GREEN = new Color(0x6F, 0xA8, 0x4C);

	/**
	 * Compass marker for other players. Braun snow white — deliberately
	 * brighter than PAPER so player dots read above the tape's own marks.
	 */
	static final Color SNOW_WHITE = new Color(0xF5, 0xF2, 0xED);

	/**
	 * Compass marker for non-attackable NPCs. Braun result yellow (the
	 * ET-calculator "=" key), kept clearly yellower than AMBER so the
	 * pointing accent stays unique.
	 */
	static final Color RESULT_YELLOW = new Color(0xD4, 0xB8, 0x00);

	/**
	 * Prayer bar fill. Muted cyan — a cold color, normally against the
	 * warm-palette rule, allowed here precisely because prayer's
	 * established in-game identity IS blue: color as function means
	 * matching the meaning players already know, desaturated to sit
	 * quietly. Nothing else in the plugin may be blue.
	 */
	static final Color PRAYER_CYAN = new Color(0x7A, 0xB0, 0xBE);

	/**
	 * Special-attack bar fill. Muted teal, matching the vanilla spec
	 * orb's established identity, kept clearly greener than PRAYER_CYAN
	 * so the two energy bars never read as one.
	 */
	static final Color SPEC_TEAL = new Color(0x54, 0xA0, 0x8C);

	private Palette()
	{
	}

	static Color withAlpha(Color base, int alpha)
	{
		return new Color(base.getRed(), base.getGreen(), base.getBlue(), alpha);
	}
}
