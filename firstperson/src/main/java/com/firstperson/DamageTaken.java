package com.firstperson;

import com.firstperson.FirstPersonConfig.DamageLook;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntFunction;
import net.runelite.api.HitsplatID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.ui.FontManager;

/** Shows the hits you take, which the game draws above a head that is out of view in first person. Client thread only. */
class DamageTaken
{
	static final long LIFE_MS = 1100;

	private static final int MOST_AT_ONCE = 5;
	private static final int BOTTOM_MARGIN = 72;
	private static final int RISE = 26;
	private static final int NUMBER_SPACING = 18;
	private static final int SPLAT_SPACING = 26;
	private static final int RING_WIDE = 40;
	private static final int RING_NARROW = 26;
	private static final double EDGE_SHARE_OF_HEIGHT = 0.14;
	private static final double EDGE_FAINTEST = 0.2;
	private static final double EDGE_STRONGEST = 0.6;

	private final Deque<Hit> hits = new ArrayDeque<>();
	private final IntFunction<BufferedImage> gameImages;
	private BufferedImage edges;

	DamageTaken(IntFunction<BufferedImage> gameImages)
	{
		this.gameImages = gameImages;
	}

	void add(int type, int amount, long nowMs)
	{
		if (!takesHitpoints(type))
		{
			return;
		}
		hits.addFirst(new Hit(amount, nowMs));
		if (hits.size() > MOST_AT_ONCE)
		{
			hits.removeLast();
		}
	}

	private static boolean takesHitpoints(int type)
	{
		switch (type)
		{
			case HitsplatID.HEAL:
			case HitsplatID.DISEASE:
			case HitsplatID.DISEASE_BLOCKED:
			case HitsplatID.PRAYER_DRAIN:
			case HitsplatID.SANITY_DRAIN:
			case HitsplatID.SANITY_RESTORE:
				return false;
			default:
				return true;
		}
	}

	void draw(Graphics2D graphics, Rectangle view, DamageLook look, int hitpoints, long nowMs)
	{
		hits.removeIf(hit -> nowMs - hit.atMs >= LIFE_MS);
		if (hits.isEmpty())
		{
			return;
		}
		switch (look)
		{
			case NUMBER:
				drawStack(graphics, view, false, nowMs);
				break;
			case SPLAT:
				drawStack(graphics, view, true, nowMs);
				break;
			case EDGES:
				drawEdges(graphics, view, hitpoints, nowMs);
				break;
			case RING:
				drawRing(graphics, view, hits.getFirst(), nowMs);
				break;
			default:
		}
	}

	private void drawStack(Graphics2D graphics, Rectangle view, boolean asSplats, long nowMs)
	{
		int x = view.x + view.width / 2;
		int bottom = view.y + view.height - BOTTOM_MARGIN;
		int above = 0;
		for (Hit hit : hits)
		{
			int y = bottom - (int) Math.round(RISE * hit.age(nowMs));
			BufferedImage splat = asSplats ? gameImages.apply(hit.isBlock() ? SpriteID.Hitmark.HITSPLAT_BLUE_MISS : SpriteID.Hitmark._1) : null;
			if (splat == null)
			{
				drawNumber(graphics, hit, x, y - above * NUMBER_SPACING, hit.color(), hit.opacity(nowMs));
			}
			else
			{
				drawSplat(graphics, splat, hit, x, y - above * SPLAT_SPACING, hit.opacity(nowMs));
			}
			above++;
		}
	}

	private static void drawSplat(Graphics2D graphics, BufferedImage splat, Hit hit, int x, int y, double opacity)
	{
		Composite before = graphics.getComposite();
		graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) opacity));
		graphics.drawImage(splat, x - splat.getWidth() / 2, y - splat.getHeight() / 2, null);
		graphics.setComposite(before);
		graphics.setFont(FontManager.getRunescapeSmallFont());
		drawNumber(graphics, hit, x, y + graphics.getFontMetrics().getAscent() / 2, Color.WHITE, opacity, graphics.getFontMetrics());
	}

	private static void drawNumber(Graphics2D graphics, Hit hit, int x, int y, Color color, double opacity)
	{
		graphics.setFont(FontManager.getRunescapeBoldFont());
		drawNumber(graphics, hit, x, y, color, opacity, graphics.getFontMetrics());
	}

	private static void drawNumber(Graphics2D graphics, Hit hit, int x, int y, Color color, double opacity, FontMetrics font)
	{
		String text = Integer.toString(hit.amount);
		int left = x - font.stringWidth(text) / 2;
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (opacity * 153)));
		graphics.drawString(text, left + 1, y + 1);
		graphics.setColor(Palette.withAlpha(color, (int) (opacity * 255)));
		graphics.drawString(text, left, y);
	}

	private void drawEdges(Graphics2D graphics, Rectangle view, int hitpoints, long nowMs)
	{
		double strongest = 0;
		for (Hit hit : hits)
		{
			strongest = Math.max(strongest, hit.weight(hitpoints) * hit.opacity(nowMs));
		}
		if (edges == null || edges.getWidth() != view.width || edges.getHeight() != view.height)
		{
			edges = paintEdges(view.width, view.height);
		}
		int depth = edgeDepth(view.height);
		Composite before = graphics.getComposite();
		graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) strongest));
		copyEdges(graphics, view, 0, 0, view.width, depth);
		copyEdges(graphics, view, 0, view.height - depth, view.width, view.height);
		copyEdges(graphics, view, 0, depth, depth, view.height - depth);
		copyEdges(graphics, view, view.width - depth, depth, view.width, view.height - depth);
		graphics.setComposite(before);
	}

	private void copyEdges(Graphics2D graphics, Rectangle view, int left, int top, int right, int bottom)
	{
		graphics.drawImage(edges, view.x + left, view.y + top, view.x + right, view.y + bottom, left, top, right, bottom, null);
	}

	/** Painted once and then faded: painting it every frame took 6 ms, copying it takes less than one. */
	private static BufferedImage paintEdges(int width, int height)
	{
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
		Graphics2D graphics = image.createGraphics();
		graphics.setComposite(AlphaComposite.Src);
		int depth = edgeDepth(height);
		for (int inset = 0; inset <= depth; inset++)
		{
			double nearness = 1 - inset / (double) depth;
			graphics.setColor(Palette.withAlpha(Palette.SIGNAL_RED, (int) (255 * nearness * nearness)));
			graphics.fillRect(inset, inset, width - 2 * inset, height - 2 * inset);
		}
		graphics.dispose();
		return image;
	}

	private static int edgeDepth(int height)
	{
		return (int) (height * EDGE_SHARE_OF_HEIGHT);
	}

	private static void drawRing(Graphics2D graphics, Rectangle view, Hit hit, long nowMs)
	{
		int x = view.x + view.width / 2;
		int y = view.y + view.height / 2;
		int radius = (int) Math.round(RING_WIDE + (RING_NARROW - RING_WIDE) * hit.age(nowMs));
		double opacity = hit.opacity(nowMs);
		Stroke before = graphics.getStroke();
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setStroke(new BasicStroke(4));
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (opacity * 90)));
		graphics.drawOval(x - radius, y - radius, radius * 2, radius * 2);
		graphics.setStroke(new BasicStroke(2));
		graphics.setColor(Palette.withAlpha(hit.color(), (int) (opacity * 230)));
		graphics.drawOval(x - radius, y - radius, radius * 2, radius * 2);
		graphics.setStroke(before);
		drawNumber(graphics, hit, x, y + RING_WIDE + NUMBER_SPACING, hit.color(), opacity);
	}

	private static final class Hit
	{
		private static final double FADES_FROM = 0.55;

		private final int amount;
		private final long atMs;

		private Hit(int amount, long atMs)
		{
			this.amount = amount;
			this.atMs = atMs;
		}

		private boolean isBlock()
		{
			return amount == 0;
		}

		private Color color()
		{
			return isBlock() ? Palette.BLOCK_BLUE : Palette.SIGNAL_RED;
		}

		private double age(long nowMs)
		{
			return Math.max(0, Math.min(1, (nowMs - atMs) / (double) LIFE_MS));
		}

		private double opacity(long nowMs)
		{
			return Math.min(1, (1 - age(nowMs)) / (1 - FADES_FROM));
		}

		/** Half your hitpoints at once is as strong as it gets. */
		private double weight(int hitpoints)
		{
			if (isBlock())
			{
				return 0;
			}
			double share = Math.min(1, 2.0 * amount / Math.max(1, hitpoints));
			return EDGE_FAINTEST + (EDGE_STRONGEST - EDGE_FAINTEST) * share;
		}
	}
}
