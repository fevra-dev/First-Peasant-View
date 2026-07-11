package com.firstperson;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Player;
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

		if (config.showCameraDistanceDebug())
		{
			renderCameraDistanceDebug(graphics);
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

	/**
	 * Reconciles two unit systems with no public conversion between them: the
	 * native camera zoom VarClientID scalar (opaque, the actual position it
	 * produces is computed by Jagex's closed engine scripts, not exposed by
	 * any open RuneLite source) versus 117HD's NEAR_PLANE = 50
	 * (FirstPersonPlugin.GPU_NEAR_PLANE, confirmed against the real
	 * HdPlugin.java). Sidesteps the zoom black box entirely: measures the
	 * actual live camera-to-eye distance using already-verified position
	 * APIs, in the same local-coordinate units NEAR_PLANE uses.
	 *
	 * AXIS CORRECTION, found by this very readout in the first in-client
	 * session (it reported an impossible 84-tile distance): a previous
	 * revision mapped getCameraY() as height and getCameraZ() as
	 * horizontal, inferred from Zoinkwiz's code. Wrong. The authoritative
	 * source is Perspective#localToCanvasCpu's camera subtraction, which
	 * lines the axes up directly: getCameraX()/getCameraY() are the two
	 * HORIZONTAL axes (matching LocalPoint#getX()/getY()), and
	 * getCameraZ() is HEIGHT (matching getTileHeight()'s axis, negative
	 * upward). The old mapping subtracted a horizontal coordinate from a
	 * height, producing scene-sized garbage distances.
	 *
	 * The 0.9f eye-height fraction below is an unverified guess, not
	 * measured, expect to recalibrate by eye against the readout.
	 */
	private void renderCameraDistanceDebug(Graphics2D graphics)
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return;
		}

		LocalPoint lp = local.getLocalLocation();
		int groundZ = Perspective.getTileHeight(client, lp, client.getTopLevelWorldView().getPlane());
		int eyeZ = groundZ - Math.round(local.getLogicalHeight() * 0.9f);

		double dxEast = client.getCameraX() - lp.getX();
		double dyNorth = client.getCameraY() - lp.getY();
		double dzHeight = client.getCameraZ() - eyeZ;

		double distanceLocalUnits = Math.sqrt(dxEast * dxEast + dyNorth * dyNorth + dzHeight * dzHeight);
		double distanceTiles = distanceLocalUnits / Perspective.LOCAL_TILE_SIZE;
		double marginVsNearPlane = distanceLocalUnits - FirstPersonPlugin.GPU_NEAR_PLANE;

		String line1 = String.format("cam-to-eye: %.0f units (%.2f tiles)", distanceLocalUnits, distanceTiles);
		String line2 = String.format("117HD near-plane margin: %.0f units", marginVsNearPlane);
		// Override-detector state, so a stuck detector is visible in one
		// glance instead of manifesting as three unrelated dead features.
		String line3 = String.format("yaw a/t: %d/%d  pitch a/t: %d/%d  streak %d  grace %d  override: %s",
			client.getCameraYaw(), client.getCameraYawTarget(),
			client.getCameraPitch(), client.getCameraPitchTarget(),
			plugin.getOverrideStreak(), plugin.getOverrideGraceFrames(),
			plugin.isCameraOverridden() ? "YES" : "no");

		// Bottom-left: the vitals card owns top-left now, and a diagnostic
		// belongs at the edge of attention anyway.
		int x = client.getViewportXOffset() + 10;
		int y = client.getViewportYOffset() + client.getViewportHeight() - 56;

		graphics.setColor(marginVsNearPlane < 0 ? Palette.SIGNAL_RED : Palette.LEAF_GREEN);
		graphics.drawString(line1, x, y);
		graphics.drawString(line2, x, y + 16);
		graphics.setColor(plugin.isCameraOverridden() ? Palette.SIGNAL_RED : Palette.withAlpha(Palette.PAPER, 200));
		graphics.drawString(line3, x, y + 32);
	}
}
