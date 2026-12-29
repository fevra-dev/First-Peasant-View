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
import net.runelite.api.VarPlayer;
import net.runelite.client.game.NPCManager;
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
	private final NPCManager npcManager;

	private Actor lastOpponent;
	private long lastOpponentSeenMs;
	private double lastOpponentHealthFraction = -1;

	@Inject
	private FirstPersonVitalsOverlay(Client client, FirstPersonPlugin plugin, FirstPersonConfig config, NPCManager npcManager)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.npcManager = npcManager;
		// A managed, positioned overlay (not DYNAMIC): the overlay manager
		// stacks it against other managed overlays instead of letting them
		// pile up, and the player can Alt-drag it anywhere. Third
		// in-client session finding: a fixed-pixel card sat underneath
		// another plugin's top-left overlay with no way out.
		setPosition(OverlayPosition.TOP_LEFT);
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
		// Despawned actors lose their name; drop the block rather than
		// render a "?" card for a corpse that no longer exists.
		boolean showOpponent = lastOpponent != null
			&& lastOpponent.getName() != null
			&& System.currentTimeMillis() - lastOpponentSeenMs < OPPONENT_LINGER_MS;

		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		graphics.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = graphics.getFontMetrics();
		int lineHeight = fm.getAscent();

		// Positioned overlay: graphics origin is the card's own corner.
		int x = 0;
		int y = 0;

		int selfBlockHeight = PAD + lineHeight + 4 * (LINE_GAP + BAR_ROW_HEIGHT) + PAD;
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
		// Hit flash (sixth-session request): the bar blinks red briefly
		// when damage lands, pairing with the bottom-center hitsplat so
		// a hit registers even if the number is missed.
		boolean hitFlash = System.currentTimeMillis() - plugin.getLastOwnHitMs() < 350;
		drawBar(graphics, fm, innerX, cursorY, innerWidth,
			hpMax > 0 ? Math.min(1.0, hp / (double) hpMax) : 0,
			(hpLow || hitFlash) ? Palette.SIGNAL_RED : Palette.LEAF_GREEN, hp + "/" + hpMax);
		cursorY += BAR_ROW_HEIGHT + LINE_GAP;

		int prayer = client.getBoostedSkillLevel(Skill.PRAYER);
		int prayerMax = client.getRealSkillLevel(Skill.PRAYER);
		drawBar(graphics, fm, innerX, cursorY, innerWidth,
			prayerMax > 0 ? Math.min(1.0, prayer / (double) prayerMax) : 0,
			Palette.PRAYER_CYAN, prayer + "/" + prayerMax);
		cursorY += BAR_ROW_HEIGHT + LINE_GAP;

		// Run energy: getEnergy() is in 1/100ths of a percent (0-10000).
		int energy = client.getEnergy();
		drawBar(graphics, fm, innerX, cursorY, innerWidth,
			energy / 10000.0, Palette.RESULT_YELLOW, (energy / 100) + "%");
		cursorY += BAR_ROW_HEIGHT + LINE_GAP;

		// Special attack: varp is 0-1000. Shown regardless of whether the
		// wielded weapon HAS a special — the energy itself is real and
		// weapon-independent, and the client exposes no cheap honest way
		// to know if the current weapon can spend it.
		int spec = client.getVarpValue(VarPlayer.SPECIAL_ATTACK_PERCENT);
		drawBar(graphics, fm, innerX, cursorY, innerWidth,
			spec / 1000.0, Palette.SPEC_TEAL, (spec / 10) + "%");
		cursorY += BAR_ROW_HEIGHT + PAD;

		if (showOpponent)
		{
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 40));
			graphics.drawLine(innerX, cursorY, innerX + innerWidth, cursorY);
			cursorY += 1 + PAD;

			String oppName = Text.removeTags(lastOpponent.getName());
			// A dying/transforming NPC can briefly report a nonsense
			// combat level; only draw it while it's a real number.
			int oppCombat = lastOpponent.getCombatLevel();
			graphics.setColor(Palette.withAlpha(Palette.PAPER, 220));
			graphics.drawString(oppName, innerX, cursorY + lineHeight - 1);
			if (oppCombat > 0)
			{
				String oppLevel = Integer.toString(oppCombat);
				graphics.setColor(Palette.withAlpha(Palette.PAPER, 140));
				graphics.drawString(oppLevel, innerX + innerWidth - fm.stringWidth(oppLevel), cursorY + lineHeight - 1);
			}
			cursorY += lineHeight + LINE_GAP;

			if (lastOpponentHealthFraction >= 0)
			{
				drawBar(graphics, fm, innerX, cursorY, innerWidth,
					lastOpponentHealthFraction, Palette.SIGNAL_RED, opponentHealthLabel());
			}
		}

		return new Dimension(CARD_WIDTH, cardHeight);
	}

	private void trackOpponent(Player local)
	{
		Actor interacting = local.getInteracting();
		if (FirstPersonPlugin.isCombatWorthy(interacting))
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
	 * Numeric health for the opponent bar. The engine only exposes a
	 * FRACTION (healthRatio/healthScale); real numbers need the NPC's max
	 * hitpoints, which NPCManager provides from the same static dataset
	 * the Opponent Information plugin uses. Current HP is then the
	 * fraction times max — an estimate quantized exactly like the
	 * overhead health bar, not a server-truth value. Players and NPCs
	 * missing from the dataset fall back to a percentage, honest about
	 * what's actually known.
	 */
	private String opponentHealthLabel()
	{
		if (lastOpponent instanceof NPC)
		{
			Integer maxHp = npcManager.getHealth(((NPC) lastOpponent).getId());
			if (maxHp != null && maxHp > 0)
			{
				int current = (int) Math.round(lastOpponentHealthFraction * maxHp);
				return current + "/" + maxHp;
			}
		}
		return Math.round(lastOpponentHealthFraction * 100) + "%";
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
