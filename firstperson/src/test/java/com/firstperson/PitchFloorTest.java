package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.junit.Test;

/** Recorded turns come from docs/superpowers/specs/2026-12-28-eye-view-home-evidence/extract_turns.py. */
public class PitchFloorTest
{
	private static final long LONGEST_FRAME_TENTH_MS = 1500;
	private static final int EASE_MS = 250;

	@Test
	public void placedPitchMatchesRecordedFrames() throws IOException
	{
		for (List<Turn> round : recordedRounds())
		{
			List<Integer> misses = new ArrayList<>();
			PitchFloor floor = new PitchFloor();
			Turn last = null;
			boolean lastFollowed = false;
			for (Turn turn : round)
			{
				boolean follows = last != null && turn.tenthMs - last.tenthMs <= LONGEST_FRAME_TENTH_MS;
				if (!follows)
				{
					floor.reset();
				}
				else if (lastFollowed && (turn.drawnPitch != last.drawnPitch || last.pitchTarget != last.drawnPitch))
				{
					misses.add(Math.abs(floor.nextDrawnPitch() - turn.drawnPitch));
				}
				floor.observe(turn.drawnPitch, turn.pitchTarget, turn.tenthMs * 100_000);
				floor.noteTarget(turn.pitchTarget);
				lastFollowed = follows;
				last = turn;
			}
			Collections.sort(misses);
			assertTrue("enough moving frames to judge, got " + misses.size(), misses.size() > 500);
			int worstOf99Percent = misses.get((int) (misses.size() * 0.99));
			assertTrue("99% of " + misses.size() + " frames within " + worstOf99Percent, worstOf99Percent <= 5);
		}
	}

	@Test
	public void yawNeedsNoPrediction() throws IOException
	{
		int turning = 0;
		for (List<Turn> round : recordedRounds())
		{
			for (int i = 1; i < round.size(); i++)
			{
				Turn last = round.get(i - 1);
				Turn turn = round.get(i);
				if (turn.tenthMs - last.tenthMs <= LONGEST_FRAME_TENTH_MS)
				{
					assertEquals("at " + turn.tenthMs, last.yawTarget, turn.drawnYaw);
					turning += turn.drawnYaw != last.drawnYaw ? 1 : 0;
				}
			}
		}
		assertTrue("the recording turns, got " + turning, turning > 500);
	}

	@Test
	public void settlingStaysAboveTheFloor()
	{
		for (int engineFloor : new int[]{1024, 750, 1})
		{
			for (int frameMs : new int[]{20, 28, 40})
			{
				Settling run = settle(engineFloor, frameMs, engineFloor == 1 ? 400 : engineFloor);
				String at = "floor " + engineFloor + " at " + frameMs + " ms: " + run.drawn;
				assertTrue(run.framesBelowTheFloor + " frames below, " + at, run.framesBelowTheFloor <= 1);
				assertEquals("reaches level, " + at, 1, (int) run.drawn.get(run.drawn.size() - 1));
				for (int i = 7; i + 1 < run.drawn.size(); i++)
				{
					int before = run.drawn.get(i - 1) - run.drawn.get(i);
					int after = run.drawn.get(i) - run.drawn.get(i + 1);
					assertTrue("step " + i + " grew from " + before + " to " + after + ", " + at, after <= before + 2);
				}
			}
		}
	}

	@Test
	public void settlesFastWhenTheFloorIsLow()
	{
		for (int frameMs : new int[]{20, 28, 40})
		{
			Settling run = settle(1, frameMs, 400);
			int framesIn250Ms = 250 / frameMs;
			assertTrue(frameMs + " ms: " + run.drawn, run.drawn.get(framesIn250Ms) <= 50);
		}
	}

	@Test
	public void draggingTheViewDownIsNotTheEnginesLimit()
	{
		PitchFloor dragged = new PitchFloor();
		dragged.observe(1, 1, 0);
		dragged.noteTarget(1);
		dragged.observe(600, 600, 20_000_000);
		assertEquals(300, dragged.easeTowards(300));

		PitchFloor held = new PitchFloor();
		held.observe(600, 1, 0);
		held.noteTarget(1);
		held.observe(600, 1, 20_000_000);
		assertTrue("a real limit is still respected", held.easeTowards(300) > 580);
	}

	private static final class Settling
	{
		private final List<Integer> drawn = new ArrayList<>();
		private int framesBelowTheFloor;
	}

	private static Settling settle(int startFloor, int frameMs, int startPitch)
	{
		Settling run = new Settling();
		PitchFloor pitchFloor = new PitchFloor();
		double floor = startFloor;
		int target = startPitch;
		pitchFloor.observe(startPitch, target, 0);
		pitchFloor.noteTarget(target);
		run.drawn.add(startPitch);
		for (int ms = frameMs; ms <= 15_000; ms += frameMs)
		{
			for (int tick = (ms - frameMs) / 20; tick < ms / 20; tick++)
			{
				floor = 1 + (floor - 1) * 79 / 80;
			}
			int drawn = Math.max(target, (int) Math.round(floor));
			run.framesBelowTheFloor += target < Math.round(floor) ? 1 : 0;
			run.drawn.add(drawn);
			pitchFloor.observe(drawn, target, ms * 1_000_000L);
			double t = Math.min(1.0, ms / (double) EASE_MS);
			int wanted = (int) Math.round(startPitch + (1 - startPitch) * t * t * (3 - 2 * t));
			target = pitchFloor.easeTowards(wanted);
			pitchFloor.noteTarget(target);
		}
		return run;
	}

	private static final class Turn
	{
		private final long tenthMs;
		private final int drawnYaw;
		private final int yawTarget;
		private final int drawnPitch;
		private final int pitchTarget;

		private Turn(String line)
		{
			long[] n = Arrays.stream(line.split(",")).mapToLong(Long::parseLong).toArray();
			tenthMs = n[0];
			drawnYaw = (int) n[1];
			yawTarget = (int) n[2];
			drawnPitch = (int) n[3];
			pitchTarget = (int) n[4];
		}
	}

	private static List<List<Turn>> recordedRounds() throws IOException
	{
		List<List<Turn>> rounds = new ArrayList<>();
		rounds.add(new ArrayList<>());
		try (BufferedReader in = new BufferedReader(new InputStreamReader(
			new GZIPInputStream(PitchFloorTest.class.getResourceAsStream("/turns.csv.gz")))))
		{
			for (String line = in.readLine(); line != null; line = in.readLine())
			{
				if (line.isEmpty())
				{
					rounds.add(new ArrayList<>());
				}
				else
				{
					rounds.get(rounds.size() - 1).add(new Turn(line));
				}
			}
		}
		assertEquals(2, rounds.size());
		return rounds;
	}
}
