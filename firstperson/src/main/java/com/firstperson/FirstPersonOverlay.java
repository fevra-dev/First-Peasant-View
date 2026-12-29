package com.firstperson;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import javax.inject.Inject;
import java.awt.FontMetrics;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.Perspective;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.Text;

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

		if (config.showLookRadius() && plugin.getLookHandler().isCursorSteering())
		{
			renderLookRadius(graphics);
		}

		if (config.showActionLabel() && !client.isMenuOpen() && !plugin.getLookHandler().isLookHeld())
		{
			renderActionLabel(graphics);
		}

		if (config.showOwnHitsplats())
		{
			renderOwnHitsplats(graphics);
		}

		return null;
	}

	// Own-hitsplat display (sixth-session request): with your model
	// hidden or the camera zoomed past it, the overhead hitsplats are
	// invisible — damage you take rises and fades bottom-center instead,
	// stacked newest-lowest, paired with the vitals card's HP-bar flash.
	static final long HITSPLAT_LIFE_MS = 1100;
	static final int HITSPLAT_RISE_PX = 26;
	static final int HITSPLAT_STACK_PX = 18;
	static final int HITSPLAT_BOTTOM_MARGIN_PX = 72;

	/**
	 * Pure fade curve, mirrored in FirstPersonMathTest
	 * testOwnHitsplatFade(): fully opaque for the first 55% of life,
	 * then a linear fade to zero. Returns 0..1; 0 outside the lifetime.
	 */
	static double hitsplatAlpha(long ageMs, long lifeMs)
	{
		if (ageMs < 0 || ageMs >= lifeMs)
		{
			return 0;
		}
		double t = ageMs / (double) lifeMs;
		return t <= 0.55 ? 1.0 : (1.0 - t) / 0.45;
	}

	/** Pure rise curve, mirrored alongside: linear upward drift. */
	static int hitsplatRise(long ageMs, long lifeMs, int risePx)
	{
		if (ageMs < 0 || ageMs >= lifeMs)
		{
			return risePx;
		}
		return (int) Math.round(risePx * (ageMs / (double) lifeMs));
	}

	private void renderOwnHitsplats(Graphics2D graphics)
	{
		long now = System.currentTimeMillis();
		long[][] hits = plugin.getRecentOwnHits();

		int cx = client.getViewportWidth() / 2 + client.getViewportXOffset();
		int baseY = client.getViewportYOffset() + client.getViewportHeight() - HITSPLAT_BOTTOM_MARGIN_PX;

		graphics.setFont(FontManager.getRunescapeBoldFont());
		FontMetrics fm = graphics.getFontMetrics();

		int stack = 0;
		for (long[] hit : hits)
		{
			long atMs = hit[1];
			if (atMs == 0)
			{
				continue;
			}
			long age = now - atMs;
			double alpha = hitsplatAlpha(age, HITSPLAT_LIFE_MS);
			if (alpha <= 0)
			{
				continue;
			}
			int amount = (int) hit[0];
			String text = Integer.toString(amount);
			int x = cx - fm.stringWidth(text) / 2;
			int y = baseY - stack * HITSPLAT_STACK_PX - hitsplatRise(age, HITSPLAT_LIFE_MS, HITSPLAT_RISE_PX);

			int a = (int) Math.round(alpha * 255);
			// Zero = a block (vanilla's blue splat); damage = signal red.
			java.awt.Color fill = amount > 0 ? Palette.SIGNAL_RED : Palette.PRAYER_CYAN;
			graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (a * 0.6)));
			graphics.drawString(text, x + 1, y + 1);
			graphics.setColor(Palette.withAlpha(fill, a));
			graphics.drawString(text, x, y);
			stack++;
		}
	}

	/**
	 * The crosshair action label from the UX mockups ("Chop Oak tree"):
	 * names what a left-click would do right now, as a quiet paper label
	 * riding below-right of the cursor. Reads the client's own live menu
	 * (Client#getMenu()#getMenuEntries(), the current non-deprecated
	 * path; the top entry — last in the array — is the left-click
	 * action), so it can never disagree with what a click actually does.
	 * Display only.
	 *
	 * Deliberately silent for plain walking and cancel (signal, not
	 * noise), while the right-click menu is open (the menu already shows
	 * everything), and while steering with hold-to-look (you're
	 * navigating, not aiming a click; it returns on release).
	 */
	private void renderActionLabel(Graphics2D graphics)
	{
		MenuEntry[] entries = client.getMenu().getMenuEntries();
		if (entries.length == 0)
		{
			return;
		}
		MenuEntry top = entries[entries.length - 1];
		String option = Text.removeTags(top.getOption());
		if (!shouldShowAction(option))
		{
			return;
		}
		String target = Text.removeTags(top.getTarget());
		String label = target.isEmpty() ? option : option + " " + target;

		Point mouse = client.getMouseCanvasPosition();
		if (mouse == null || (mouse.getX() == -1 && mouse.getY() == -1))
		{
			return;
		}

		graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		graphics.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = graphics.getFontMetrics();

		int textWidth = fm.stringWidth(label);
		int boxWidth = textWidth + 12;
		int boxHeight = fm.getHeight() + 6;

		// Below-right of the pointer, clamped to the viewport so it never
		// runs off screen at the edges.
		int x = mouse.getX() + 14;
		int y = mouse.getY() + 22;
		int maxX = client.getViewportXOffset() + client.getViewportWidth() - boxWidth - 4;
		int maxY = client.getViewportYOffset() + client.getViewportHeight() - boxHeight - 4;
		x = Math.min(x, maxX);
		y = Math.min(y, maxY);

		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 150));
		graphics.fillRoundRect(x, y, boxWidth, boxHeight, 8, 8);
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 220));
		graphics.drawString(label, x + 6, y + 3 + fm.getAscent());
	}

	/**
	 * Pure filter, mirrored in FirstPersonMathTest: only name actions
	 * worth naming. Plain movement and cancel are the default state of
	 * the cursor, not information.
	 */
	static boolean shouldShowAction(String option)
	{
		return option != null
			&& !option.isEmpty()
			&& !"Walk here".equals(option)
			&& !"Cancel".equals(option);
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

		if (plugin.isSettlingForInput())
		{
			// Camera in flight after a view switch: clicks are guarded
			// for ~0.4s, the amber dot says "one beat". Amber = the
			// steering accent, shared with the compass caret.
			graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 120));
			graphics.fillOval(cx - 3, cy - 3, 7, 7);
			graphics.setColor(Palette.AMBER);
			graphics.fillOval(cx - 2, cy - 2, 4, 4);
			return;
		}

		if (plugin.getCameraState() == CameraStateMachine.CamState.EYE)
		{
			// Open ring: look-only. Answers "why won't it click" on
			// screen instead of in a settings page (spec HUD section).
			graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 120));
			graphics.drawOval(cx - 4, cy - 4, 9, 9);
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 230));
			graphics.drawOval(cx - 3, cy - 3, 7, 7);
			return;
		}

		// ORBIT: the original solid interactive dot.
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
