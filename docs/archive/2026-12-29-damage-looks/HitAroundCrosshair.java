package com.firstperson;

import com.firstperson.FirstPersonConfig.DamageLook;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import net.runelite.client.ui.FontManager;

/** The looks that show the latest hit around the crosshair, each with one idea, and all of them clear of the crosshair itself. */
final class HitAroundCrosshair
{
	private static final int NUMBER_BELOW = 58;

	private static final int RING_WIDE = 40;
	private static final int RING_NARROW = 26;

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
	private static final int SEAL_BELOW = 44;

	private static final int DIAL_MARKS = 21;
	private static final double DIAL_DEGREES = 240;
	private static final double DIAL_INNER = 32;
	private static final double DIAL_OUTER = 39;

	private static final int DOT_BELOW = 34;
	private static final double DOT_SMALLEST = 3;
	private static final double DOT_LARGEST = 13;

	private static final int LINE_BELOW = 34;
	private static final double LINE_SHORTEST = 6;
	private static final double LINE_LONGEST = 56;

	private final Graphics2D graphics;
	private final double x;
	private final double y;
	private final DamageTaken.Hit hit;
	private final double share;
	private final double age;
	private final double opacity;

	private HitAroundCrosshair(Graphics2D graphics, int x, int y, DamageTaken.Hit hit, int hitpoints, long nowMs)
	{
		this.graphics = graphics;
		this.x = x;
		this.y = y;
		this.hit = hit;
		this.share = hit.share(hitpoints);
		this.age = hit.age(nowMs);
		this.opacity = hit.opacity(nowMs);
	}

	static void draw(Graphics2D graphics, int x, int y, DamageLook look, DamageTaken.Hit hit, int hitpoints, long nowMs)
	{
		Stroke before = graphics.getStroke();
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		new HitAroundCrosshair(graphics, x, y, hit, hitpoints, nowMs).draw(look);
		graphics.setStroke(before);
	}

	private void draw(DamageLook look)
	{
		switch (look)
		{
			case RING:
				drawRing();
				drawNumberBelow();
				break;
			case ENSO:
				drawEnso();
				drawNumberBelow();
				break;
			case RIPPLE:
				drawRipple();
				drawNumberBelow();
				break;
			case SEAL:
				drawSeal();
				break;
			case DIAL:
				drawDial();
				drawNumberBelow();
				break;
			case DOT:
				drawDot();
				break;
			case LINE:
				drawLine();
				drawNumberBelow();
				break;
			default:
		}
	}

	private void drawRing()
	{
		line(circle(between(RING_WIDE, RING_NARROW, age)), 2, hit.color(), opacity);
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
		fill(brush, hit.color(), opacity);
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
			line(circle(between(RIPPLE_FROM, RIPPLE_TO, outward)), 2, hit.color(), opacity * (1 - 0.4 * since));
		}
	}

	/** Pressed once under the crosshair, as a name is on a print. A block is the frame without the ink. */
	private void drawSeal()
	{
		double left = x - SEAL_SIZE / 2.0;
		Shape seal = new RoundRectangle2D.Double(left, y + SEAL_BELOW - SEAL_SIZE / 2.0, SEAL_SIZE, SEAL_SIZE, 4, 4);
		if (hit.isBlock())
		{
			line(seal, 1.5f, hit.color(), opacity);
		}
		else
		{
			fill(seal, hit.color(), opacity);
		}
		graphics.setFont(FontManager.getRunescapeBoldFont());
		int baseline = (int) y + SEAL_BELOW + graphics.getFontMetrics().getAscent() / 2 - 1;
		DamageTaken.drawNumber(graphics, hit, (int) x, baseline, hit.isBlock() ? hit.color() : Palette.PAPER, opacity);
	}

	/** An instrument: the marks that light up are the part of your hitpoints this hit took. */
	private void drawDial()
	{
		int lit = (int) Math.ceil(share * DIAL_MARKS);
		for (int i = 0; i < DIAL_MARKS; i++)
		{
			double angle = Math.toRadians(90 + DIAL_DEGREES / 2 - DIAL_DEGREES * i / (DIAL_MARKS - 1));
			Shape mark = new Line2D.Double(x + DIAL_INNER * Math.cos(angle), y - DIAL_INNER * Math.sin(angle),
				x + DIAL_OUTER * Math.cos(angle), y - DIAL_OUTER * Math.sin(angle));
			if (hit.isBlock())
			{
				line(mark, 1.5f, hit.color(), opacity * 0.7);
			}
			else if (i < lit)
			{
				line(mark, 2, hit.color(), opacity);
			}
			else
			{
				line(mark, 1.5f, Palette.PAPER, opacity * 0.5);
			}
		}
	}

	/** One lamp and nothing to read: its size is the hit. */
	private void drawDot()
	{
		double radius = between(DOT_SMALLEST, DOT_LARGEST, Math.sqrt(share));
		fill(new Ellipse2D.Double(x - radius, y + DOT_BELOW - radius, radius * 2, radius * 2), hit.color(), opacity);
	}

	/** As long as the hit is big, and it closes to its middle as it goes. */
	private void drawLine()
	{
		double half = between(LINE_SHORTEST, LINE_LONGEST, share) * (1 - age * age);
		line(new Line2D.Double(x - half, y + LINE_BELOW, x + half, y + LINE_BELOW), 2, hit.color(), opacity);
	}

	private void drawNumberBelow()
	{
		DamageTaken.drawNumber(graphics, hit, (int) x, (int) y + NUMBER_BELOW, hit.color(), opacity);
	}

	private Shape circle(double radius)
	{
		return new Arc2D.Double(x - radius, y - radius, radius * 2, radius * 2, 0, 360, Arc2D.OPEN);
	}

	private void line(Shape shape, float width, Color color, double strength)
	{
		graphics.setStroke(new BasicStroke(width + 2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (strength * 90)));
		graphics.draw(shape);
		graphics.setStroke(new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		graphics.setColor(Palette.withAlpha(color, (int) (strength * 230)));
		graphics.draw(shape);
	}

	private void fill(Shape shape, Color color, double strength)
	{
		graphics.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		graphics.setColor(Palette.withAlpha(Palette.WARM_BLACK, (int) (strength * 90)));
		graphics.draw(shape);
		graphics.setColor(Palette.withAlpha(color, (int) (strength * 230)));
		graphics.fill(shape);
	}

	private static double between(double from, double to, double part)
	{
		return from + (to - from) * part;
	}
}
