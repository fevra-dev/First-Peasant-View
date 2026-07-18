package com.firstperson;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * The camera-distance and override-detector diagnostic readout, its own
 * managed overlay so it stacks against other overlays and can be
 * Alt-dragged out of the way (it previously drew at fixed pixels and
 * collided with whatever else lived in that corner — vitals card first,
 * then the chatbox).
 *
 * Line 1-2 reconcile two unit systems with no public conversion between
 * them: the native camera zoom scalar (opaque, converted to a position
 * inside Jagex's closed engine scripts) versus 117HD's NEAR_PLANE = 50
 * (FirstPersonPlugin.GPU_NEAR_PLANE, confirmed against the real
 * HdPlugin.java). It sidesteps the black box by measuring the live
 * camera-to-eye distance directly, in the same local-coordinate units.
 * With the live Closeness re-apply, this readout is also how to feel out
 * where the engine stops honoring higher zoom values: raise Closeness
 * and watch whether the number keeps dropping or plateaus.
 *
 * AXIS CONVENTION (corrected via this very readout, first in-client
 * session): getCameraX()/getCameraY() are the two HORIZONTAL axes
 * (matching LocalPoint#getX()/getY()) and getCameraZ() is HEIGHT
 * (matching getTileHeight()'s axis, negative upward), read directly off
 * Perspective#localToCanvasCpu's camera subtraction.
 *
 * Line 3 shows the override detector's inputs and verdict, so a stuck
 * detector is visible at a glance instead of manifesting as unrelated
 * dead features.
 *
 * The 0.9f eye-height fraction is an unverified guess; recalibrate by
 * eye against the readout.
 */
class FirstPersonDebugOverlay extends Overlay
{
	private static final int PAD = 8;
	private static final int LINE_HEIGHT = 16;
	private static final int PANEL_WIDTH = 340;

	private final Client client;
	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	@Inject
	private FirstPersonDebugOverlay(Client client, FirstPersonPlugin plugin, FirstPersonConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.ABOVE_CHATBOX_RIGHT);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	/**
	 * Live camera-to-eye distance in local units, or -1 when no player is
	 * loaded. Static and shared: the render path below uses it every
	 * frame, and FirstPersonPlugin uses it for the one-shot [FPV] log
	 * lines after a Closeness change. Must run on the client thread.
	 */
	static double camToEyeUnits(Client client)
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return -1;
		}

		LocalPoint lp = local.getLocalLocation();
		int groundZ = Perspective.getTileHeight(client, lp, client.getTopLevelWorldView().getPlane());
		int eyeZ = groundZ - Math.round(local.getLogicalHeight() * 0.9f);

		double dxEast = client.getCameraX() - lp.getX();
		double dyNorth = client.getCameraY() - lp.getY();
		double dzHeight = client.getCameraZ() - eyeZ;

		return Math.sqrt(dxEast * dxEast + dyNorth * dyNorth + dzHeight * dzHeight);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!plugin.isActive() || !config.showCameraDistanceDebug())
		{
			return null;
		}

		double distanceLocalUnits = camToEyeUnits(client);
		if (distanceLocalUnits < 0)
		{
			return null;
		}

		double distanceTiles = distanceLocalUnits / Perspective.LOCAL_TILE_SIZE;
		double marginVsNearPlane = distanceLocalUnits - FirstPersonPlugin.GPU_NEAR_PLANE;

		String line1 = String.format("cam-to-eye: %.0f units (%.2f tiles)", distanceLocalUnits, distanceTiles);
		String line2 = String.format("117HD near-plane margin: %.0f units", marginVsNearPlane);
		String line3 = String.format("yaw a/t: %d/%d  pitch a/t: %d/%d  streak %d  grace %d  override: %s",
			client.getCameraYaw(), client.getCameraYawTarget(),
			client.getCameraPitch(), client.getCameraPitchTarget(),
			plugin.getOverrideStreak(), plugin.getOverrideGraceFrames(),
			plugin.isCameraOverridden() ? "YES" : "no");
		// Phase 1b: the characterization session's primary instrument —
		// state, actual engine mode, guard ladder, engine-reset count.
		String line4 = String.format("state %s  mode %d  guard p%d v%d boost %d  roof %s  resets %d",
			plugin.getCameraState(), client.getCameraMode(),
			plugin.getOrbitGuard().getPhase(), plugin.getOrbitGuard().getLastVerdict(),
			plugin.getOrbitGuard().getZoomBoost(),
			plugin.getOrbitGuard().isPlayerUnderRoof() ? "Y" : "n",
			plugin.getStateMachine().getRecentResetCount());

		int height = PAD + 4 * LINE_HEIGHT + PAD / 2;
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 150));
		graphics.fillRoundRect(0, 0, PANEL_WIDTH, height, 8, 8);

		graphics.setFont(FontManager.getRunescapeSmallFont());
		int x = PAD;
		int y = PAD + 10;

		graphics.setColor(marginVsNearPlane < 0 ? Palette.SIGNAL_RED : Palette.LEAF_GREEN);
		graphics.drawString(line1, x, y);
		graphics.drawString(line2, x, y + LINE_HEIGHT);
		graphics.setColor(plugin.isCameraOverridden() ? Palette.SIGNAL_RED : Palette.withAlpha(Palette.PAPER, 200));
		graphics.drawString(line3, x, y + 2 * LINE_HEIGHT);
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 200));
		graphics.drawString(line4, x, y + 3 * LINE_HEIGHT);

		return new Dimension(PANEL_WIDTH, height);
	}
}
