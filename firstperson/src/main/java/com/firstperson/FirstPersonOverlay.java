package com.firstperson;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.Perspective;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

class FirstPersonOverlay extends Overlay
{
	private final Client client;
	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	@Inject
	private FirstPersonOverlay(Client client, FirstPersonPlugin plugin, FirstPersonConfig config)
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
		if (!plugin.isActive())
		{
			return null;
		}

		if (config.showTileHighlight())
		{
			renderAimTile(graphics);
		}

		if (config.showCrosshair())
		{
			renderCrosshair(graphics);
		}

		if (config.showLookRadius() && plugin.getLookHandler().isLookHeld())
		{
			renderLookRadius(graphics);
		}

		return null;
	}

	private void renderAimTile(Graphics2D graphics)
	{
		WorldPoint aimTile = plugin.getAimTile();
		if (aimTile == null)
		{
			return;
		}

		LocalPoint local = LocalPoint.fromWorld(client.getTopLevelWorldView(), aimTile);
		if (local == null)
		{
			return;
		}

		Polygon poly = Perspective.getCanvasTilePoly(client, local);
		if (poly == null)
		{
			return;
		}

		graphics.setColor(Palette.withAlpha(Palette.PAPER, 40));
		graphics.fillPolygon(poly);
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 140));
		graphics.drawPolygon(poly);
	}

	/**
	 * A small dot, not a cross (matches the UX mockups, and a dot is the
	 * least screen a crosshair can occupy — Rams principle 5/10). Drawn as
	 * a paper dot over a slightly larger warm-black disc so it stays
	 * visible on both bright sky and dark dungeon floors without any glow.
	 */
	private void renderCrosshair(Graphics2D graphics)
	{
		int cx = client.getViewportWidth() / 2 + client.getViewportXOffset();
		int cy = client.getViewportHeight() / 2 + client.getViewportYOffset();

		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 120));
		graphics.fillOval(cx - 3, cy - 3, 7, 7);
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 230));
		graphics.fillOval(cx - 2, cy - 2, 4, 4);
	}

	private void renderLookRadius(Graphics2D graphics)
	{
		int cx = client.getViewportWidth() / 2 + client.getViewportXOffset();
		int cy = client.getViewportHeight() / 2 + client.getViewportYOffset();

		int radius = Math.max(1, config.lookRadiusPixels());
		int deadzone = Math.min(Math.max(0, config.lookDeadzonePixels()), radius - 1);

		graphics.setColor(Palette.withAlpha(Palette.PAPER, 40));
		graphics.drawOval(cx - radius, cy - radius, radius * 2, radius * 2);
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 70));
		graphics.drawOval(cx - deadzone, cy - deadzone, deadzone * 2, deadzone * 2);

		// Amber: the single accent, shared with the compass caret because
		// both mean the same thing — where you are pointing/steering.
		int dotX = cx + plugin.getLookHandler().getLastOffsetX();
		int dotY = cy + plugin.getLookHandler().getLastOffsetY();
		graphics.setColor(Palette.AMBER);
		graphics.fillOval(dotX - 3, dotY - 3, 6, 6);
	}

}
