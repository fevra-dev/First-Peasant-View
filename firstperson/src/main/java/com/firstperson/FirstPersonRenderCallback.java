package com.firstperson;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.client.callback.RenderCallback;

/**
 * Hides the local player's own rendered model while first-person mode is
 * active and the config option is on. Solves the near-plane
 * head/helmet/weapon clipping problem completely, rather than trying to
 * render around it: nothing drawn can't clip.
 *
 * Real, current, non-deprecated mechanism, not invented for this project.
 * RuneLite's own built-in Entity Hider plugin already ships a "hide local
 * player" option (confirmed via real player usage discussions: hiding
 * yourself to see falling-hands mechanics clearly in ToB's bloat room, and
 * to see Nightmare P5's portals). Pulled the real EntityHiderPlugin.java
 * source to find the exact mechanism rather than guessing at one:
 *
 *   boolean shouldDraw(Renderable renderable, boolean drawingUI) {
 *       ...
 *       if (player == local) {
 *           return !(drawingUI ? hideLocalPlayer2D : hideLocalPlayer);
 *       }
 *       ...
 *   }
 *
 * registered via the now-deprecated Hooks.RenderableDrawListener. This
 * class uses the current replacement directly instead:
 * RenderCallbackManager#register(RenderCallback), added 2025 per its real
 * source's copyright header. RenderCallbackManager holds a plain
 * CopyOnWriteArrayList<RenderCallback> and AND-combines every registered
 * callback (any one returning false vetoes drawing, first false wins).
 * That's confirmed important, not incidental: it means this callback
 * composes safely whether or not the person also runs Entity Hider, no
 * conflict, no exclusive ownership. Also confirmed this is architecturally
 * separate from Client#setDrawCallbacks(), the single-slot mechanism the
 * base GPU plugin and 117HD each exclusively occupy to replace the whole
 * rendering pipeline: RenderCallbackManager is a pre-filter every renderer
 * consults, not a competing renderer, so this works unmodified regardless
 * of whether the person is on CPU rendering, base GPU, or 117HD.
 *
 * Confirmed Player is directly a Renderable (Player extends Actor extends
 * Renderable, runelite-api source), so one reference-equality check
 * against Client#getLocalPlayer() covers the whole composited draw call:
 * body, equipped gear, and weapon together, not a fragment of it. This is
 * what makes it a complete fix for own-model clipping rather than a
 * partial one, there's no separate "hide the helmet specifically" step
 * needed, the kind of dynamic per-sub-mesh masking system the original
 * (fabricated) research document proposed. One simple, already-proven API
 * call replaces that entire planned subsystem.
 *
 * SCOPE BOUNDARY, deliberate: this hides the Player renderable only, not
 * separate Projectile or GraphicsObject renderables (spell-cast spotanims,
 * prayer activation glows, incoming projectile visuals) even when they
 * originate from or target the local player. RenderCallback#addEntity's
 * own javadoc confirms it's called for "players, npcs, projectiles,
 * spotanims, etc" as distinct renderable instances, not one bundled
 * concept of "everything about you." Not extended to cover those here,
 * on purpose: they often carry gameplay-relevant information (a special
 * attack graphic, a prayer flash) worth keeping visible even with your
 * body hidden, the same reasoning the original research document had
 * right when it proposed diegetic status cues instead of removing
 * information. Practical effect: a self-targeted spell effect may
 * visibly play with no body under it. Not a bug, a scope decision, noted
 * here so it reads as intentional in-client rather than looking broken.
 *
 * LOCAL-ONLY, worth stating plainly since it's an easy assumption to get
 * backwards: this is a client-side draw filter, it only changes what
 * renders on the screen it's running on. Other players' clients are
 * completely unaffected and continue to see you normally. Nothing here
 * touches game state, network packets, or how you appear to anyone else.
 *
 * FAILS OPEN: RenderCallbackManager wraps every registered callback's
 * addEntity() in its own try/catch (confirmed in its real source) and
 * treats a thrown exception as "move on to the next callback" rather
 * than "hide this," so a bug in here means your model becomes visible
 * again, not a client crash or a stuck-invisible player. The one real
 * null risk (getLocalPlayer() before the world has loaded) is already
 * guarded below.
 *
 * What this does NOT solve: camera mode 0's zoom floor
 * (FirstPersonPlugin#INNER_ZOOM_LIMIT). Hiding your own model doesn't let
 * the camera get physically closer, it just means whatever the camera can
 * already get close to is never your own geometry. Useful immediately at
 * the current zoom limit regardless (removes your own back/head as a
 * large on-screen obstruction even without any GPU-shader work), and
 * removes an entire planned subsystem from Phase 1b's eye-level placement
 * work if that's ever pursued.
 */
class FirstPersonRenderCallback implements RenderCallback
{
	private final Client client;
	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	@Inject
	FirstPersonRenderCallback(Client client, FirstPersonPlugin plugin, FirstPersonConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public boolean addEntity(Renderable renderable, boolean ui)
	{
		try
		{
			return shouldDraw(renderable);
		}
		catch (RuntimeException ex)
		{
			plugin.eyeFrameFailed(ex);
			return true;
		}
	}

	private boolean shouldDraw(Renderable renderable)
	{
		if (renderable instanceof NPC && plugin.isBehindTheEyes((NPC) renderable))
		{
			return false;
		}

		// ui distinguishes 2D overhead elements (nameplate, hitpoints bar)
		// from the 3D model itself. Deliberately not distinguished here,
		// same outcome either way: there's no strong reason to want your
		// own floating nameplate visible in a first-person view if the
		// body underneath it is already hidden, unlike Entity Hider's
		// real config, which exposes hideLocalPlayer and hideLocalPlayer2D
		// as two separate options for its more general use case.
		Player local = client.getLocalPlayer();
		boolean isLocalPlayerRenderable = local != null && renderable == local;

		return shouldDraw(
			plugin.isActive(),
			config.hideOwnModel(),
			isLocalPlayerRenderable,
			plugin.getCameraState() == CameraStateMachine.CamState.EYE || plugin.isReaching()
		);
	}

	/**
	 * Pure decision function, no RuneLite types, so it's directly unit
	 * testable from FirstPersonMathTest.java without stubbing the API.
	 *
	 * DECOUPLED from the override detector, second in-client session
	 * finding: the original design showed the model again during a
	 * detected camera override so cutscenes would look right, but any
	 * transient detector wobble (combat camera nudges, pitch pinned at
	 * its clamp by arrow keys) made the player model flash into view
	 * mid-play — a constant, jarring cost for a rare, cosmetic benefit.
	 * Hiding is now unconditional while the plugin is active and the
	 * option is on. A real cutscene showing an invisible player is the
	 * accepted trade, documented here so it reads as a decision.
	 */
	static boolean shouldDraw(boolean pluginActive, boolean hideOwnModelEnabled,
		boolean isLocalPlayerRenderable, boolean inTheWay)
	{
		if (!pluginActive || !isLocalPlayerRenderable)
		{
			return true;
		}
		if (inTheWay)
		{
			// At the eyes the player would look at the inside of their own
			// head, and in a reach they would stand in front of the target.
			// Forced, not config-gated.
			return false;
		}
		return !hideOwnModelEnabled;
	}
}
