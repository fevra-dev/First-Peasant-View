package com.firstperson;

import com.firstperson.FirstPersonConfig.DamageLook;
import com.firstperson.FirstPersonConfig.DamagePosition;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntFunction;
import net.runelite.api.HitsplatID;

/** Shows the hits you take, which the game draws above a head that is out of view in first person. Client thread only. */
class DamageTaken
{
	static final long LIFE_MS = 1100;

	private static final int MOST_AT_ONCE = 5;
	private static final int BOTTOM_MARGIN = 72;
	private static final int RISE = 26;
	private static final int NUMBER_SPACING = 18;
	private static final int SPLAT_SPACING = 26;

	private final Deque<Hit> hits = new ArrayDeque<>();
	private final IntFunction<BufferedImage> gameImages;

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

	void draw(Graphics2D graphics, Rectangle view, DamageLook look, DamagePosition position, int hitpoints, long nowMs)
	{
		if (look == DamageLook.OFF || !isShowing(nowMs))
		{
			return;
		}
		int x = view.x + view.width / 2;
		int y = middleOf(look, position, view);
		int nth = 0;
		for (Hit hit : hits)
		{
			new HitMark(graphics, x, y + offset(look, position, nth, hit.age(nowMs)), hit, position == DamagePosition.CENTER, hitpoints, nowMs)
				.draw(look, gameImages);
			nth++;
			if (!isStacked(look))
			{
				return;
			}
		}
	}

	boolean coversCrosshair(DamageLook look, DamagePosition position, long nowMs)
	{
		return position == DamagePosition.CENTER && look != DamageLook.OFF && !HitMark.leavesItsMiddleFree(look) && isShowing(nowMs);
	}

	private boolean isShowing(long nowMs)
	{
		hits.removeIf(hit -> nowMs - hit.atMs >= LIFE_MS);
		return !hits.isEmpty();
	}

	private static int middleOf(DamageLook look, DamagePosition position, Rectangle view)
	{
		int crosshair = view.y + view.height / 2;
		switch (position)
		{
			case BELOW:
				return crosshair + HitMark.GAP_BELOW_CROSSHAIR + HitMark.halfHeight(look);
			case BOTTOM:
				return view.y + view.height - BOTTOM_MARGIN;
			default:
				return crosshair;
		}
	}

	private static boolean isStacked(DamageLook look)
	{
		return look == DamageLook.NUMBER || look == DamageLook.SPLAT;
	}

	/** At the bottom hits rise and pile up. Near the crosshair they stand still and pile down, away from it. */
	private static int offset(DamageLook look, DamagePosition position, int nth, double age)
	{
		if (!isStacked(look))
		{
			return 0;
		}
		int pile = nth * (look == DamageLook.SPLAT ? SPLAT_SPACING : NUMBER_SPACING);
		return position == DamagePosition.BOTTOM ? -pile - (int) Math.round(RISE * age) : pile;
	}

	static final class Hit
	{
		private static final double FADES_FROM = 0.55;

		private final int amount;
		private final long atMs;

		private Hit(int amount, long atMs)
		{
			this.amount = amount;
			this.atMs = atMs;
		}

		String text()
		{
			return Integer.toString(amount);
		}

		boolean isBlock()
		{
			return amount == 0;
		}

		Color color()
		{
			return isBlock() ? Palette.BLOCK_BLUE : Palette.SIGNAL_RED;
		}

		double age(long nowMs)
		{
			return Math.max(0, Math.min(1, (nowMs - atMs) / (double) LIFE_MS));
		}

		double opacity(long nowMs)
		{
			return Math.min(1, (1 - age(nowMs)) / (1 - FADES_FROM));
		}

		/** From 0 for a block to 1: half your hitpoints at once is as strong as it gets. */
		double share(int hitpoints)
		{
			return Math.min(1, 2.0 * amount / Math.max(1, hitpoints));
		}
	}
}
