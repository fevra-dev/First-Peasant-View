package com.firstperson;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Horizontal compass strip at the top of the viewport, the standard FPS
 * "heading tape": a fixed center caret marks where the camera points, and
 * the tape of ticks and cardinal letters slides under it as the camera
 * turns. Reads Client#getCameraYaw() (the actual camera, so it stays
 * truthful during a cutscene override too) and draws with plain
 * Graphics2D. No game state is touched, display only.
 *
 * All angle math lives in CompassMath, which is pure and covered by
 * FirstPersonMathTest — including the yaw-direction convention (camera
 * yaw counterclockwise, compass bearing clockwise) that an earlier
 * revision of this project's docs had 180 degrees wrong. Turning the
 * camera right (clockwise, e.g. north to east) increases bearing, and
 * the tape correctly slides left.
 */
class FirstPersonCompassOverlay extends Overlay
{
	/** Degrees visible from center to each edge of the strip. */
	private static final double HALF_SPAN_DEG = 60.0;
	/** Outer fraction of each strip half over which elements fade out. */
	private static final double FADE_ZONE = 0.22;
	private static final int MINOR_TICK_STEP_DEG = 15;

	// Spacing on the 8dp grid (Rams/ET66 discipline, see Palette.java for
	// the color rules).
	private static final int STRIP_HEIGHT = 24;
	private static final int TOP_MARGIN = 8;
	private static final int MIN_WIDTH = 240;
	private static final int MAX_WIDTH = 480;

	private static final Color BACKGROUND = Palette.withAlpha(Palette.WARM_BLACK, 80);
	private static final Color CARET = Palette.withAlpha(Palette.AMBER, 230);
	private static final String[] CARDINAL_LETTERS = {"N", "E", "S", "W"};

	private final Client client;
	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	@Inject
	private FirstPersonCompassOverlay(Client client, FirstPersonPlugin plugin, FirstPersonConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!plugin.isActive() || !config.showCompassStrip())
		{
			return null;
		}

		int viewportCenterX = client.getViewportWidth() / 2 + client.getViewportXOffset();
		int stripWidth = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, (int) (client.getViewportWidth() * 0.40)));
		int halfWidth = stripWidth / 2;
		int top = client.getViewportYOffset() + TOP_MARGIN;
		int midY = top + STRIP_HEIGHT / 2;

		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

		graphics.setColor(BACKGROUND);
		graphics.fillRoundRect(viewportCenterX - halfWidth, top, stripWidth, STRIP_HEIGHT, STRIP_HEIGHT, STRIP_HEIGHT);

		double heading = CompassMath.bearingDegrees(client.getCameraYaw());

		Font letterFont = FontManager.getRunescapeSmallFont();
		graphics.setFont(letterFont);
		FontMetrics fm = graphics.getFontMetrics();

		for (int bearing = 0; bearing < 360; bearing += MINOR_TICK_STEP_DEG)
		{
			double delta = CompassMath.signedDeltaDegrees(bearing, heading);
			double fraction = CompassMath.screenOffsetFraction(delta, HALF_SPAN_DEG);
			if (Math.abs(fraction) > 1.0)
			{
				continue;
			}
			double alpha = CompassMath.edgeAlpha(fraction, FADE_ZONE);
			if (alpha <= 0)
			{
				continue;
			}
			int x = viewportCenterX + (int) Math.round(fraction * halfWidth);

			if (bearing % 90 == 0)
			{
				String letter = CARDINAL_LETTERS[bearing / 90];
				graphics.setColor(Palette.withAlpha(Palette.PAPER, (int) (220 * alpha)));
				graphics.drawString(letter, x - fm.stringWidth(letter) / 2, midY + fm.getAscent() / 2 - 1);
			}
			else if (bearing % 45 == 0)
			{
				graphics.setColor(Palette.withAlpha(Palette.PAPER, (int) (140 * alpha)));
				graphics.drawLine(x, midY - 5, x, midY + 5);
			}
			else
			{
				graphics.setColor(Palette.withAlpha(Palette.PAPER, (int) (80 * alpha)));
				graphics.drawLine(x, midY - 3, x, midY + 3);
			}
		}

		// Fixed center caret: a short vertical line just below the strip
		// pointing up at the current heading. Amber — the plugin's single
		// accent, reserved for "where you are pointing" (see Palette).
		graphics.setColor(CARET);
		graphics.drawLine(viewportCenterX, top + STRIP_HEIGHT + 2, viewportCenterX, top + STRIP_HEIGHT + 8);

		return null;
	}
}
