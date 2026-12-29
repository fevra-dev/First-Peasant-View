package com.firstperson;

import com.firstperson.FirstPersonConfig.DamageLook;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.function.IntFunction;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.ui.FontManager;

/** One hit, drawn in one look with its middle at a point. Each look has one idea. */
final class HitMark
{
	static final int GAP_BELOW_CROSSHAIR = 24;

	private static final int NUMBER_UNDER_CIRCLE = 58;
	private static final int NUMBER_UNDER_LINE = 24;
	private static final double CROSSHAIR_GAP = 12;

	private static final double ENSO_RADIUS = 31;
	private static final double ENSO_THINNEST = 3;
	private static final double ENSO_THICKEST = 11;
	private static final double ENSO_FROM_DEGREES = 235;
	private static final double ENSO_SWEEP_DEGREES = 318;
	private static final double ENSO_DRAWN_AT = 0.22;
	private static final int ENSO_STEPS = 72;

	private static final double RIPPLE_FROM = 15;
	private static final double RIPPLE_TO = 46;
	private static final double RIPPLE_DELAY = 0.15;
	private static final int RIPPLE_MOST = 3;

	private static final int SEAL_SIZE = 24;

	private static final double DOT_SMALLEST = 11;
	private static final double DOT_LARGEST = 19;

	private static final double LINE_SHORTEST = 6;
	private static final double LINE_LONGEST = 56;

	private final Graphics2D graphics;
	private final int x;
	private final int y;
	private final DamageTaken.Hit hit;
	private final boolean aroundCrosshair;
	private final double share;
	private final double age;
	private final double opacity;

	HitMark(Graphics2D graphics, int x, int y, DamageTaken.Hit hit, boolean aroundCrosshair, int hitpoints, long nowMs)
	{
		this.graphics = graphics;
		this.x = x;
		this.y = y;
		this.hit = hit;
		this.aroundCrosshair = aroundCrosshair;
		this.share = hit.share(hitpoints);
		this.age = hit.age(nowMs);
		this.opacity = hit.opacity(nowMs);
	}

	static boolean leavesItsMiddleFree(DamageLook look)
	{
		return look == DamageLook.ENSO || look == DamageLook.RIPPLE || look == DamageLook.LINE;
	}

	static int halfHeight(DamageLook look)
	{
		switch (look)
		{
			case ENSO:
				return 38;
			case RIPPLE:
				return 48;
			case DOT:
				return 20;
			case LINE:
				return 2;
			default:
				return 13;
		}
	}

	void draw(DamageLook look, IntFunction<BufferedImage> gameImages)
	{
		Stroke before = graphics.getStroke();
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		switch (look)
		{
			case ENSO:
				drawEnso();
				drawNumber(aroundCrosshair ? NUMBER_UNDER_CIRCLE : 0, hit.color());
				break;
			case RIPPLE:
				drawRipple();
				drawNumber(aroundCrosshair ? NUMBER_UNDER_CIRCLE : 0, hit.color());
				break;
			case SEAL:
				drawStamp(new RoundRectangle2D.Double(x - SEAL_SIZE / 2.0, y - SEAL_SIZE / 2.0, SEAL_SIZE, SEAL_SIZE, 4, 4));
				break;
			case DOT:
				drawStamp(circle(between(DOT_SMALLEST, DOT_LARGEST, Math.sqrt(share))));
				break;
			case LINE:
				drawLine();
				drawNumber(NUMBER_UNDER_LINE, hit.color());
				break;
			case SPLAT:
				drawSplat(gameImages.apply(hit.isBlock() ? SpriteID.Hitmark.HITSPLAT_BLUE_MISS : SpriteID.Hitmark._1));
				break;
			case NUMBER:
				drawNumber(0, hit.color());
				break;
			default:
		}
		graphics.setStroke(before);
	}

	/** One stroke of a brush that starts wet and lifts before the circle closes. A heavier hit is a heavier brush. */
	private void drawEnso()
	{
		double drawn = Math.min(1, age / ENSO_DRAWN_AT);
		double eased = 1 - (1 - drawn) * (1 - drawn);
		int steps = Math.max(2, (int) Math.round(ENSO_STEPS * eased));
		double thickness = between(ENSO_THINNEST, ENSO_THICKEST, share);
		Path2D brush = new Path2D.Double();
		for (int i = 0; i <= steps; i++)
		{
			brushEdge(brush, i, i / (double) ENSO_STEPS, thickness / 2);
		}
		for (int i = steps; i >= 0; i--)
		{
			brushEdge(brush, 1, i / (double) ENSO_STEPS, -thickness / 2);
		}
		brush.closePath();
		fill(brush);
	}

	private void brushEdge(Path2D brush, int step, double along, double halfThickness)
	{
		double pressure = Math.min(1, 0.45 + along * 5) * (1 - 0.8 * along * along);
		double angle = Math.toRadians(ENSO_FROM_DEGREES - ENSO_SWEEP_DEGREES * along);
		double radius = ENSO_RADIUS + 1.5 * Math.sin(along * Math.PI * 2) + halfThickness * pressure;
		double atX = x + radius * Math.cos(angle);
		double atY = y - radius * Math.sin(angle);
		if (step == 0)
		{
			brush.moveTo(atX, atY);
		}
		else
		{
			brush.lineTo(atX, atY);
		}
	}

	/** A drop in still water. A bigger hit makes more rings. */
	private void drawRipple()
	{
		int rings = 1 + (int) Math.round(share * (RIPPLE_MOST - 1));
		for (int i = 0; i < rings; i++)
		{
			double since = age - i * RIPPLE_DELAY;
			if (since < 0)
			{
				return;
			}
			double outward = 1 - (1 - since) * (1 - since);
			line(circle(between(RIPPLE_FROM, RIPPLE_TO, outward)), 2, opacity * (1 - 0.4 * since));
		}
	}

	/** Pressed once, as a name is on a print, with the number in it. A block is the frame without the ink. */
	private void drawStamp(Shape shape)
	{
		if (hit.isBlock())
		{
			line(shape, 1.5f, opacity);
		}
		else
		{
			fill(shape);
		}
		drawNumber(0, hit.isBlock() ? hit.color() : Palette.PAPER);
	}

	/** As long as the hit is big, and it closes to its middle as it goes. */
	private void drawLine()
	{
		double half = between(LINE_SHORTEST, LINE_LONGEST, share) * (1 - age * age);
		if (aroundCrosshair)
		{
			line(new Line2D.Double(x - CROSSHAIR_GAP - half, y, x - CROSSHAIR_GAP, y), 2, opacity);
			line(new Line2D.Double(x + CROSSHAIR_GAP, y, x + CROSSHAIR_GAP + half, y), 2, opacity);
		}
		else
		{
			line(new Line2D.Double(x - half, y, x + half, y), 2, opacity);
		}
	}

	private void drawSplat(BufferedImage splat)
	{
		if (splat == null)
		{
			drawNumber(0, hit.color());
			return;
		}
		Composite before = graphics.getComposite();
		graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) opacity));
		graphics.drawImage(splat, x - splat.getWidth() / 2, y - splat.getHeight() / 2, null);
		graphics.setComposite(before);
		drawNumber(FontManager.getRunescapeSmallFont(), 1, Color.WHITE);
	}

	private void drawNumber(int below, Color color)
	{
		drawNumber(FontManager.getRunescapeBoldFont(), below, color);
	}

	private void drawNumber(Font font, int below, Color color)
	{
		graphics.setFont(font);
		FontMetrics metrics = graphics.getFontMetrics();
		String text = hit.text();
		int left = x - metrics.stringWidth(text) / 2;
		int baseline = y + below + metrics.getAscent() / 2 - 1;
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (opacity * 153)));
		graphics.drawString(text, left + 1, baseline + 1);
		graphics.setColor(Palette.withAlpha(color, (int) (opacity * 255)));
		graphics.drawString(text, left, baseline);
	}

	private Shape circle(double radius)
	{
		return new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2);
	}

	private void line(Shape shape, float width, double strength)
	{
		graphics.setStroke(new BasicStroke(width + 2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (strength * 90)));
		graphics.draw(shape);
		graphics.setStroke(new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		graphics.setColor(Palette.withAlpha(hit.color(), (int) (strength * 230)));
		graphics.draw(shape);
	}

	private void fill(Shape shape)
	{
		graphics.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (opacity * 90)));
		graphics.draw(shape);
		graphics.setColor(Palette.withAlpha(hit.color(), (int) (opacity * 230)));
		graphics.fill(shape);
	}

	private static double between(double from, double to, double part)
	{
		return from + (to - from) * part;
	}
}
