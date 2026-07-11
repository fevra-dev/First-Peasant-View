package com.firstpersonmovement;

import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.client.callback.Hooks;

/**
 * Controls whether the local player model is visible in first-person.
 */
@Singleton
public class PlayerBodyViewHandler
{
	@Inject
	private Client client;

	@Inject
	private Hooks hooks;

	@Inject
	private FirstPersonMovementConfig config;

	private boolean active;
	private int savedModelHeight;

	private final Hooks.RenderableDrawListener drawListener = (renderable, drawingUI) -> {
		if (!active || drawingUI)
		{
			return true;
		}
		if (renderable instanceof Player && renderable == client.getLocalPlayer())
		{
			return config.bodyViewMode() != FirstPersonMovementConfig.BodyViewMode.EYES_ONLY;
		}
		return true;
	};

	public void enable()
	{
		active = true;
		applyBodyView();
		hooks.registerRenderableDrawListener(drawListener);
	}

	public void disable()
	{
		active = false;
		hooks.unregisterRenderableDrawListener(drawListener);
		restoreModelHeight();
	}

	public void applyBodyView()
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return;
		}

		switch (config.bodyViewMode())
		{
			case EYES_ONLY:
				// Full model hidden via draw listener; reset height offset
				local.setModelHeight(0);
				break;
			case EQUIPMENT_VISIBLE:
				// Chest-height view: sink torso so weapon/shield sit in lower FOV
				local.setModelHeight(-80);
				break;
		}
	}

	private void restoreModelHeight()
	{
		Player local = client.getLocalPlayer();
		if (local != null)
		{
			local.setModelHeight(savedModelHeight);
		}
	}

	public void captureModelHeight()
	{
		Player local = client.getLocalPlayer();
		savedModelHeight = local != null ? local.getModelHeight() : 0;
	}
}
