package com.firstperson;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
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

	/**
	 * Entity markers ride a thin rail along the strip's bottom edge —
	 * first-person surrenders peripheral vision, so the compass doubles
	 * as situational awareness. Color is classification, nothing else:
	 * players snow white, attackable NPCs signal red, everything else
	 * result yellow (see Palette). Range-capped so a crowded bank
	 * doesn't turn the rail into noise.
	 */
	private static final int ENTITY_RANGE_TILES = 25;
	private static final int ENTITY_RANGE_LOCAL = ENTITY_RANGE_TILES << 7; // * LOCAL_TILE_SIZE(128)
	private static final int ENTITY_DOT_SIZE = 4;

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

		if (config.showCompassEntities())
		{
			renderEntityMarkers(graphics, heading, viewportCenterX, halfWidth, top);
		}

		// Fixed center caret: a short vertical line just below the strip
		// pointing up at the current heading. Amber — the plugin's single
		// accent, reserved for "where you are pointing" (see Palette).
		graphics.setColor(CARET);
		graphics.drawLine(viewportCenterX, top + STRIP_HEIGHT + 2, viewportCenterX, top + STRIP_HEIGHT + 8);

		return null;
	}

	/**
	 * Draw order is deliberate: non-attackable NPCs (yellow) first, other
	 * players (white) over them, attackable NPCs (red) last — a threat
	 * marker is never buried under a crowd.
	 */
	private void renderEntityMarkers(Graphics2D graphics, double heading, int centerX, int halfWidth, int stripTop)
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint me = local.getLocalLocation();
		int railY = stripTop + STRIP_HEIGHT - 5;

		for (NPC npc : wv.npcs())
		{
			if (npc != null && !npc.isDead() && npc.getCombatLevel() == 0)
			{
				drawEntityDot(graphics, heading, me, npc.getLocalLocation(), centerX, halfWidth, railY, Palette.RESULT_YELLOW);
			}
		}
		for (Player player : wv.players())
		{
			if (player != null && player != local)
			{
				drawEntityDot(graphics, heading, me, player.getLocalLocation(), centerX, halfWidth, railY, Palette.SNOW_WHITE);
			}
		}
		for (NPC npc : wv.npcs())
		{
			if (npc != null && !npc.isDead() && npc.getCombatLevel() > 0)
			{
				drawEntityDot(graphics, heading, me, npc.getLocalLocation(), centerX, halfWidth, railY, Palette.SIGNAL_RED);
			}
		}
	}

	private void drawEntityDot(Graphics2D graphics, double heading, LocalPoint me, LocalPoint them,
		int centerX, int halfWidth, int railY, Color color)
	{
		if (them == null)
		{
			return;
		}
		int dxEast = them.getX() - me.getX();
		int dyNorth = them.getY() - me.getY();
		if (dxEast == 0 && dyNorth == 0)
		{
			return;
		}
		long distSq = (long) dxEast * dxEast + (long) dyNorth * dyNorth;
		if (distSq > (long) ENTITY_RANGE_LOCAL * ENTITY_RANGE_LOCAL)
		{
			return;
		}

		double bearing = CompassMath.bearingToTarget(dxEast, dyNorth);
		double fraction = CompassMath.screenOffsetFraction(
			CompassMath.signedDeltaDegrees(bearing, heading), HALF_SPAN_DEG);
		if (Math.abs(fraction) > 1.0)
		{
			return;
		}
		double edge = CompassMath.edgeAlpha(fraction, FADE_ZONE);
		if (edge <= 0)
		{
			return;
		}

		// Nearer reads stronger: linear distance falloff from 230 down to
		// 120 alpha at the range cap, times the strip's own edge fade.
		double distFraction = Math.sqrt((double) distSq) / ENTITY_RANGE_LOCAL;
		int alpha = (int) (edge * (230 - 110 * distFraction));

		int x = centerX + (int) Math.round(fraction * halfWidth);
		graphics.setColor(Palette.withAlpha(color, alpha));
		graphics.fillOval(x - ENTITY_DOT_SIZE / 2, railY - ENTITY_DOT_SIZE / 2, ENTITY_DOT_SIZE, ENTITY_DOT_SIZE);
	}
}
