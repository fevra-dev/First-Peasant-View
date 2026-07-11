package com.firstpersonmovement;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Draws a crosshair at the centre of the viewport when FP mode is active.
 *
 * <p>The crosshair is a simple "+" with a 1-pixel gap at the centre so it
 * doesn't fully obscure the click-target point.  Color is configurable.
 */
public class CrosshairOverlay extends Overlay
{
    /** Half-length of each crosshair arm in pixels. */
    private static final int ARM_LENGTH = 8;
    /** Gap from centre before the arm begins. */
    private static final int GAP = 2;
    /** Thickness of the crosshair lines. */
    private static final float LINE_WIDTH = 1.5f;
    /** Dark outline to keep crosshair visible on any background. */
    private static final Color OUTLINE_COLOR = new Color(0, 0, 0, 160);

    @Inject
    private FirstPersonMovementConfig config;

    @Inject
    public CrosshairOverlay()
    {
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_SCENE);
        // Don't move or resize it — it's always centred
        setMovable(false);
        setResizable(false);
        setSnappable(false);
    }

    @Override
    public Dimension render(Graphics2D graphics)
    {
        if (!config.showCrosshair())
        {
            return null;
        }

        Dimension screen = graphics.getClipBounds().getSize();
        int cx = screen.width  / 2;
        int cy = screen.height / 2;

        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Stroke stroke = new BasicStroke(LINE_WIDTH, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        graphics.setStroke(stroke);

        // Draw dark outline first for contrast
        graphics.setColor(OUTLINE_COLOR);
        drawCross(graphics, cx, cy, 1);

        // Draw main crosshair
        graphics.setColor(config.crosshairColor());
        drawCross(graphics, cx, cy, 0);

        return null;
    }

    /**
     * Draws the four arms of the crosshair, offset outward by {@code extra}
     * pixels (used for the outline pass).
     */
    private void drawCross(Graphics2D g, int cx, int cy, int extra)
    {
        int inner = GAP + extra;
        int outer = GAP + ARM_LENGTH + extra;

        // Horizontal left/right arms
        g.drawLine(cx - outer, cy, cx - inner, cy);
        g.drawLine(cx + inner, cy, cx + outer, cy);

        // Vertical top/bottom arms
        g.drawLine(cx, cy - outer, cx, cy - inner);
        g.drawLine(cx, cy + inner, cx, cy + outer);
    }
}
