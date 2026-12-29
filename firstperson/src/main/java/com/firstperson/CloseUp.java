package com.firstperson;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.config.ConfigManager;

/** ADR-0005: in eye view, a dialogue you started turns the camera to whoever speaks and moves in, once, until it is over. */
class CloseUp
{
	static final int MOST_CLOSENESS = 400;
	private static final double FARTHEST_UNITS = 5 * Perspective.LOCAL_TILE_SIZE;
	private static final int TURNED_AWAY_JAU14 = 400;
	private static final double WALKED_UNITS = 48;
	private static final double NANOS_PER_MS = 1_000_000.0;

	private final Client client;
	private final ConfigManager configManager;
	private final FirstPersonConfig config;
	private final AutoCameraWriter autoWriter;
	private final Conversation conversation;

	private NPC shown;
	private NPC leftDuringTheTalk;
	private boolean on;
	private boolean interrupted;
	private boolean turning;
	private boolean tiltIsYours;
	private EyeMove move;
	private Spring yawSpring;
	private Spring sizeSpring;
	private Spring pitchSpring;
	private double framedUnits;
	private double units;
	private int framedZoom;
	private int closeness;
	private int zoom;
	private double pitch;
	private long lastFrameNanos;

	@Inject
	CloseUp(Client client, ConfigManager configManager, FirstPersonConfig config, AutoCameraWriter autoWriter, Conversation conversation)
	{
		this.client = client;
		this.configManager = configManager;
		this.config = config;
		this.autoWriter = autoWriter;
		this.conversation = conversation;
	}

	void clicked(NPC npc)
	{
		conversation.clicked(npc);
	}

	void gone(NPC npc)
	{
		conversation.gone(npc);
		if (npc == leftDuringTheTalk)
		{
			leftDuringTheTalk = null;
		}
		if (npc == shown)
		{
			interrupted = true;
		}
	}

	void hit()
	{
		interrupted = true;
		if (leftDuringTheTalk != null)
		{
			shown = leftDuringTheTalk;
			leftDuringTheTalk = null;
		}
	}

	void attackedBy(NPC npc)
	{
		if (npc != shown && npc != leftDuringTheTalk)
		{
			hit();
		}
	}

	/** Every frame, in any view. */
	void watch(long now)
	{
		conversation.frame(now);
		if (conversation.isOver() && !on)
		{
			shown = null;
			leftDuringTheTalk = null;
		}
	}

	/** Whoever speaks, or whoever was speaking when you left with the eye view key, for as long as that conversation lasts. */
	private NPC partner()
	{
		NPC speaker = conversation.speaker();
		return speaker != null ? speaker : leftDuringTheTalk;
	}

	/** Whether the zoom and tilt are not the player's own: close, or on the way back. */
	boolean isBusy()
	{
		return on || move != null;
	}

	boolean isMoving()
	{
		return move != null || isFollowing();
	}

	private boolean isFollowing()
	{
		return yawSpring != null;
	}

	/** Whether they walked, since the camera came to rest on them. */
	boolean hasLostThem()
	{
		if (!on || isMoving() || tiltIsYours)
		{
			return false;
		}
		int yaw = client.getCameraYawTarget();
		return Math.abs(EyeMove.angle(yawToShown(yaw), yaw)) > TURNED_AWAY_JAU14 || Math.abs(unitsTo(shown) - framedUnits) > WALKED_UNITS;
	}

	void follow(long now)
	{
		units = unitsTo(shown);
		yawSpring = new Spring(client.getCameraYawTarget());
		sizeSpring = new Spring(EyeMove.size(zoom, units + EyeCameraDriver.LEAN_BACK_UNITS));
		pitchSpring = new Spring(client.getCameraPitchTarget());
		autoWriter.reset();
		lastFrameNanos = now;
	}

	private void stopFollowing()
	{
		yawSpring = null;
	}

	boolean isTiltYours()
	{
		return tiltIsYours;
	}

	double pitch()
	{
		return pitch;
	}

	int zoom()
	{
		return zoom;
	}

	/** Whether the close-up should begin now. Steering, cutscenes and glides out are the caller's to know. */
	boolean isWanted()
	{
		NPC speaker = partner();
		return config.dialogueCloseUp() && speaker != null && speaker != shown && unitsTo(speaker) <= FARTHEST_UNITS && !isFought(speaker);
	}

	boolean isOver()
	{
		return on && (interrupted || conversation.isOver() || !config.dialogueCloseUp() || unitsTo(shown) > FARTHEST_UNITS);
	}

	void begin(Glide glide, int zoomNow, long now)
	{
		if (!on)
		{
			closeness = config.dialogueCloseness();
		}
		shown = partner();
		leftDuringTheTalk = null;
		units = unitsTo(shown);
		on = true;
		interrupted = false;
		turning = true;
		autoWriter.reset();
		int yaw = client.getCameraYawTarget();
		move(glide, zoomNow, yaw, yawToShown(yaw), config.glide() ? Glide.IN_MS : 0, now);
	}

	/** Back to the player's own zoom and tilt, still facing the same way. */
	void goBack(Glide glide, int zoomNow, double lengthMs, long now)
	{
		boolean keepTilt = isBusy() && tiltIsYours;
		save();
		on = false;
		turning = false;
		autoWriter.reset();
		int yaw = client.getCameraYawTarget();
		move(glide, zoomNow, yaw, yaw, lengthMs, now);
		tiltIsYours = keepTilt;
	}

	private void move(Glide glide, int zoomNow, int yaw, int goalYaw, double lengthMs, long now)
	{
		double sizeNow = EyeMove.size(zoomNow, units + cameraUnits(glide, now));
		double sizePerMs = 0;
		double pitchPerMs = 0;
		if (glide != null && !glide.isDone(now) && move == null)
		{
			long before = now - (long) NANOS_PER_MS;
			sizePerMs = glideSize(glide, now) - glideSize(glide, before);
			pitchPerMs = glide.exactPitch(now) - glide.exactPitch(before);
		}
		stopFollowing();
		move = new EyeMove(sizeNow, sizePerMs, client.getCameraPitchTarget(), pitchPerMs, yaw, goalYaw, lengthMs, now);
		tiltIsYours = false;
		zoom = zoomNow;
		lastFrameNanos = now;
	}

	private double glideSize(Glide glide, long now)
	{
		return EyeMove.size(glide.exactZoom(now), units + glide.cameraUnits(now));
	}

	private static double cameraUnits(Glide glide, long now)
	{
		return glide == null ? EyeCameraDriver.LEAN_BACK_UNITS : glide.cameraUnits(now);
	}

	/** Left with the eye view key: coming back in the same conversation brings it back. */
	void leave()
	{
		NPC partner = on && !interrupted ? shown : null;
		stop();
		if (partner != null)
		{
			leftDuringTheTalk = partner;
			shown = null;
		}
	}

	/** Dropped, wherever it was. This conversation gets no other. */
	void stop()
	{
		if (!isBusy())
		{
			return;
		}
		save();
		on = false;
		move = null;
		stopFollowing();
		turning = false;
		autoWriter.reset();
	}

	void playerSteers()
	{
		tiltIsYours = true;
		stopFollowing();
		stopTurning();
	}

	private void stopTurning()
	{
		turning = false;
		autoWriter.reset();
	}

	void playerScrolled(int zoomNow)
	{
		if (on && zoomNow != zoom)
		{
			closeness = FirstPersonPlugin.withinEyeZoom(framedZoom + closeness) + zoomNow - zoom - framedZoom;
			zoom = zoomNow;
		}
	}

	void closenessChanged()
	{
		if (on)
		{
			closeness = config.dialogueCloseness();
			zoom = FirstPersonPlugin.withinEyeZoom(framedZoom + closeness);
		}
	}

	void advance(Glide glide, int ownZoom, int ownPitch, long now)
	{
		if (isFollowing())
		{
			advanceFollowing(now);
		}
		else
		{
			advanceMove(glide, ownZoom, ownPitch, now);
		}
		lastFrameNanos = now;
	}

	private Framing frameThem()
	{
		units = unitsTo(shown);
		framedUnits = units;
		Framing framing = CloseUpFraming.of(zoom, client.getScale(), client.getViewportHeight(), units, shown.getLogicalHeight());
		framedZoom = framing.zoom;
		return framing;
	}

	private void advanceFollowing(long now)
	{
		double seconds = (now - lastFrameNanos) / 1_000_000_000.0;
		Framing framing = frameThem();
		int goalZoom = FirstPersonPlugin.withinEyeZoom(framing.zoom + closeness);
		double distance = units + EyeCameraDriver.LEAN_BACK_UNITS;
		zoom = FirstPersonPlugin.withinEyeZoom(EyeMove.zoom(sizeSpring.follow(EyeMove.size(goalZoom, distance), seconds), distance));
		pitch = pitchSpring.follow(framing.pitch, seconds);

		int yaw = client.getCameraYawTarget();
		int goalYaw = yawToShown(yaw);
		double springYaw = yawSpring.value();
		double wanted = yawSpring.follow(springYaw + EyeMove.angle(goalYaw, Math.floorMod((int) Math.round(springYaw), AutoCameraWriter.JAU14_FULL_CIRCLE)), seconds);
		if (!autoWriter.turnInEyeView(Math.floorMod((int) Math.round(wanted), AutoCameraWriter.JAU14_FULL_CIRCLE), seconds))
		{
			playerSteers();
		}
		else if (client.getCameraYawTarget() == goalYaw && zoom == goalZoom && Math.round(pitch) == framing.pitch)
		{
			stopFollowing();
			stopTurning();
		}
	}

	private void advanceMove(Glide glide, int ownZoom, int ownPitch, long now)
	{
		int goalZoom = ownZoom;
		int goalPitch = ownPitch;
		if (on)
		{
			Framing framing = frameThem();
			goalZoom = FirstPersonPlugin.withinEyeZoom(framing.zoom + closeness);
			goalPitch = framing.pitch;
		}
		double size = move.sizeAt(now, EyeMove.size(goalZoom, units + EyeCameraDriver.LEAN_BACK_UNITS));
		zoom = (int) Math.round(EyeMove.zoom(size, units + cameraUnits(glide, now)));
		pitch = move.pitchAt(now, goalPitch);
		if (turning)
		{
			turn(now);
		}
		if (move.isDone(now) && !turning)
		{
			move = null;
		}
	}

	private void turn(long now)
	{
		int yaw = client.getCameraYawTarget();
		int wanted = move.yawAt(now, yawToShown(yaw));
		double seconds = move.isCut() ? Double.POSITIVE_INFINITY : (now - lastFrameNanos) / 1_000_000_000.0;
		if (!autoWriter.turnInEyeView(wanted, seconds))
		{
			playerSteers();
		}
		else if (move.isDone(now) && client.getCameraYawTarget() == wanted)
		{
			stopTurning();
		}
	}

	private void save()
	{
		int kept = Math.max(-MOST_CLOSENESS, Math.min(MOST_CLOSENESS, closeness));
		if (on && kept != config.dialogueCloseness())
		{
			on = false;
			configManager.setConfiguration("firstperson", "dialogueCloseness", kept);
		}
	}

	private double unitsTo(NPC npc)
	{
		return Math.max(FirstPersonPlugin.NEAREST_TARGET_UNITS, client.getLocalPlayer().getLocalLocation().distanceTo(npc.getLocalLocation()));
	}

	private int yawToShown(int yawNow)
	{
		LocalPoint here = client.getLocalPlayer().getLocalLocation();
		LocalPoint there = shown.getLocalLocation();
		int east = there.getX() - here.getX();
		int north = there.getY() - here.getY();
		return east == 0 && north == 0 ? yawNow : CompassMath.yawForBearing(CompassMath.bearingToTarget(east, north));
	}

	private boolean isFought(NPC speaker)
	{
		Player local = client.getLocalPlayer();
		for (NPC npc : client.getTopLevelWorldView().npcs())
		{
			if (npc != null && npc != speaker && npc.getInteracting() == local && FirstPersonPlugin.isCombatWorthy(npc))
			{
				return true;
			}
		}
		return false;
	}
}
