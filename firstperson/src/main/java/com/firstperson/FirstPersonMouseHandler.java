package com.firstperson;

import java.awt.event.MouseEvent;
import javax.inject.Inject;
import net.runelite.client.input.MouseAdapter;

/**
 * Three jobs, all passive (nothing is ever synthesized):
 * 1. Click-drop: a left-press on the game scene while in EYE requests
 *    the EYE -> ORBIT transition; that press is consumed — "the click
 *    is spent on the transition" (spec).
 * 2. Settle window (grill finding #4): for SETTLE_MS after an
 *    EYE -> ORBIT drop the camera is still travelling, so scene
 *    left-presses are consumed to prevent the structurally-guaranteed
 *    misclick against a projection in flight. Config
 *    guardTransitionClicks gates this half.
 * 3. Glide out: a scene press on the way out of eye view is consumed, so
 *    an early attack click cannot turn into a walk.
 *
 * AWT thread: this class only reads state the plugin exposes through
 * volatile-backed accessors and flags a pending transition; the
 * client-thread frame driver performs the actual state change
 * (ADR-0002 rule 5).
 */
class FirstPersonMouseHandler extends MouseAdapter
{
	static final long SETTLE_MS = 400;

	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	@Inject
	FirstPersonMouseHandler(FirstPersonPlugin plugin, FirstPersonConfig config)
	{
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public MouseEvent mousePressed(MouseEvent e)
	{
		if (e.getButton() != MouseEvent.BUTTON1)
		{
			return e;
		}
		// Minimap clicks are never a scene click: they don't depend on
		// the 3D projection (no misclick risk mid-settle) and in EYE
		// they pass through so minimap walking can keep the eye view
		// (eighth-session request).
		if (plugin.isPointOverMinimap(e.getX(), e.getY()))
		{
			return e;
		}
		if (plugin.isGlidingOutForInput())
		{
			e.consume();
			return e;
		}
		if (plugin.isEyeStateForInput() && config.autoDropOnClick())
		{
			plugin.requestClickDrop();
			e.consume();
			return e;
		}
		if (config.guardTransitionClicks() && plugin.isSettlingForInput())
		{
			e.consume();
		}
		return e;
	}
}
