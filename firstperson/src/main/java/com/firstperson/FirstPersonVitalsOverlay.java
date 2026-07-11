package com.firstperson;

import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.Text;

/**
 * The vitals card, top-left: your own hitpoints, prayer, and combat level
 * while first-person is active, and your opponent's name, level, and
 * health while in combat (with a short linger so it doesn't strobe
 * between attacks). Replaces the information the hidden orbs/nameplates
 * would have carried, in one quiet surface.
 *
 * Design: the Rams reading of the three candidate mockups. The flat dark
 * card won over the gold-ornate frame — ornament is decoration, not
 * function — restated in this plugin's warm tokens (Palette). Two things
 * from the mockups deliberately do NOT appear, because the client has no
 * honest source for them: an actor portrait (no public API renders an
 * arbitrary actor to an image; the opponent is centered on screen anyway,
 * identification is already served) and the "% weakness" row (that data
 * lives outside the client; showing it would mean bundling and trusting
 * an external dataset — a later decision, not a default). The card only
 * ever displays what the game itself already exposes:
 * getBoostedSkillLevel/getRealSkillLevel for the two bars,
 * Actor#getHealthRatio/getHealthScale for the opponent bar (the same
 * mechanism the vanilla overhead health bar uses), names via
 * Text#removeTags. Display only, touches nothing.
 *
 * Color is function, one meaning each: leaf green = your health (turns
 * signal red at or below 25%, the same red that marks threats), prayer
 * cyan = prayer, signal red = the opponent's health (a threat's state,
 * red like its compass marker). Bar length always carries the same
 * information as the color, so color is never the only indicator.
 */
class FirstPersonVitalsOverlay extends Overlay
{
	private static final int MARGIN = 8;
	private static final int PAD = 8;
	private static final int CARD_WIDTH = 176;
	private static final int BAR_HEIGHT = 6;
	/** A bar row is bar + its numeric label side by side; text sets the height. */
	private static final int BAR_ROW_HEIGHT = 12;
	private static final int LABEL_WIDTH = 44;
	private static final int LINE_GAP = 4;
	private static final int CORNER_RADIUS = 8;

	/** Keep showing the opponent block this long after combat pauses. */
	private static final long OPPONENT_LINGER_MS = 3000;

	private final Client client;
	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	private Actor lastOpponent;
	private long lastOpponentSeenMs;
	private double lastOpponentHealthFraction = -1;

	@Inject
	private FirstPersonVitalsOverlay(Client client, FirstPersonPlugin plugin, FirstPersonConfig config)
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
		if (!plugin.isActive() || !config.showVitalsCard())
		{
			return null;
		}

		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return null;
		}

		trackOpponent(local);
		boolean showOpponent = lastOpponent != null
			&& System.currentTimeMillis() - lastOpponentSeenMs < OPPONENT_LINGER_MS;

		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		graphics.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = graphics.getFontMetrics();
		int lineHeight = fm.getAscent();

		int x = client.getViewportXOffset() + MARGIN;
		int y = client.getViewportYOffset() + MARGIN;

		int selfBlockHeight = PAD + lineHeight + LINE_GAP + BAR_ROW_HEIGHT + LINE_GAP + BAR_ROW_HEIGHT + PAD;
		int opponentBlockHeight = showOpponent ? 1 + PAD + lineHeight + LINE_GAP + BAR_ROW_HEIGHT + PAD : 0;
		int cardHeight = selfBlockHeight + opponentBlockHeight;

		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, 150));
		graphics.fillRoundRect(x, y, CARD_WIDTH, cardHeight, CORNER_RADIUS, CORNER_RADIUS);

		int innerX = x + PAD;
		int innerWidth = CARD_WIDTH - 2 * PAD;
		int cursorY = y + PAD;

		// Self: name left, combat level right, then the two bars.
		String name = Text.removeTags(local.getName() != null ? local.getName() : "");
		String level = Integer.toString(local.getCombatLevel());
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 220));
		graphics.drawString(name, innerX, cursorY + lineHeight - 1);
		graphics.setColor(Palette.withAlpha(Palette.PAPER, 140));
		graphics.drawString(level, innerX + innerWidth - fm.stringWidth(level), cursorY + lineHeight - 1);
		cursorY += lineHeight + LINE_GAP;

		int hp = client.getBoostedSkillLevel(Skill.HITPOINTS);
		int hpMax = client.getRealSkillLevel(Skill.HITPOINTS);
		boolean hpLow = hpMax > 0 && hp * 4 <= hpMax; // <= 25%
		drawBar(graphics, fm, innerX, cursorY, innerWidth,
			hpMax > 0 ? Math.min(1.0, hp / (double) hpMax) : 0,
			hpLow ? Palette.SIGNAL_RED : Palette.LEAF_GREEN, hp + "/" + hpMax);
		cursorY += BAR_ROW_HEIGHT + LINE_GAP;

		int prayer = client.getBoostedSkillLevel(Skill.PRAYER);
		int prayerMax = client.getRealSkillLevel(Skill.PRAYER);
		drawBar(graphics, fm, innerX, cursorY, innerWidth,
			prayerMax > 0 ? Math.min(1.0, prayer / (double) prayerMax) : 0,
			Palette.PRAYER_CYAN, prayer + "/" + prayerMax);
		cursorY += BAR_ROW_HEIGHT + PAD;

		if (showOpponent)
		{
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 40));
			graphics.drawLine(innerX, cursorY, innerX + innerWidth, cursorY);
			cursorY += 1 + PAD;

			String oppName = Text.removeTags(lastOpponent.getName() != null ? lastOpponent.getName() : "?");
			String oppLevel = Integer.toString(lastOpponent.getCombatLevel());
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 220));
			graphics.drawString(oppName, innerX, cursorY + lineHeight - 1);
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 140));
			graphics.drawString(oppLevel, innerX + innerWidth - fm.stringWidth(oppLevel), cursorY + lineHeight - 1);
			cursorY += lineHeight + LINE_GAP;

			if (lastOpponentHealthFraction >= 0)
			{
				drawBar(graphics, fm, innerX, cursorY, innerWidth,
					lastOpponentHealthFraction, Palette.SIGNAL_RED, null);
			}
		}

		return new Dimension(CARD_WIDTH, cardHeight);
	}

	private void trackOpponent(Player local)
	{
		Actor interacting = local.getInteracting();
		if (isCombatWorthy(interacting))
		{
			if (interacting != lastOpponent)
			{
				lastOpponentHealthFraction = -1;
			}
			lastOpponent = interacting;
			lastOpponentSeenMs = System.currentTimeMillis();
		}

		// getHealthRatio is only meaningful while the engine shows the
		// overhead health bar (a few seconds after a hit), -1 otherwise —
		// cache the last real reading so the card's bar doesn't strobe
		// between attacks, the same approach the Opponent Information
		// plugin uses.
		if (lastOpponent != null)
		{
			int ratio = lastOpponent.getHealthRatio();
			int scale = lastOpponent.getHealthScale();
			if (ratio >= 0 && scale > 0)
			{
				lastOpponentHealthFraction = ratio / (double) scale;
			}
		}
	}

	/**
	 * Interacting covers talking, trading, and following too. Only treat
	 * it as an opponent if it could actually fight: any Player, or an NPC
	 * with a combat level. Keeps shopkeepers and quest NPCs off the card.
	 */
	private static boolean isCombatWorthy(Actor actor)
	{
		if (actor instanceof NPC)
		{
			return actor.getCombatLevel() > 0;
		}
		return actor instanceof Player;
	}

	/**
	 * One bar row: the bar on the left, its numeric label right-aligned
	 * beside it (no label = bar takes the full width). The bar is
	 * vertically centered in the row so it lines up with the label text.
	 */
	private void drawBar(Graphics2D graphics, FontMetrics fm, int x, int rowY, int width, double fraction, java.awt.Color fill, String label)
	{
		int barWidth = label != null ? width - LABEL_WIDTH : width;
		int barY = rowY + (BAR_ROW_HEIGHT - BAR_HEIGHT) / 2;

		graphics.setColor(Palette.withAlpha(Palette.PAPER, 30));
		graphics.fillRect(x, barY, barWidth, BAR_HEIGHT);
		int fillWidth = (int) Math.round(Math.max(0, Math.min(1.0, fraction)) * barWidth);
		graphics.setColor(Palette.withAlpha(fill, 220));
		graphics.fillRect(x, barY, fillWidth, BAR_HEIGHT);

		if (label != null)
		{
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 150));
			graphics.drawString(label, x + width - fm.stringWidth(label), rowY + fm.getAscent());
		}
	}
}
