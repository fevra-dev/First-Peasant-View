"""Writes the recorded turns PitchFloorTest replays. Usage: extract_turns.py OUT.csv.gz

One line per frame: tenthMs,drawnYaw,yawTarget,drawnPitch,pitchTarget. An empty line separates the rounds."""
import gzip
import re
import sys
from pathlib import Path

FRAME = re.compile(r"\[TRACE\] (\d+) yaw ([-\d ]+) pitch ([-\d ]+) drift")


def frames(log):
    with gzip.open(log, "rt") as lines:
        for line in lines:
            if found := FRAME.search(line):
                yaw, pitch = found[2].split(), found[3].split()
                yield ",".join((found[1], yaw[-1], yaw[0], pitch[-1], pitch[0]))


here = Path(__file__).parent
rounds = ["\n".join(frames(here / f"round{n}.log.gz")) for n in (4, 5)]
with open(sys.argv[1], "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", filename="", mtime=0) as out:
    out.write(("\n\n".join(rounds) + "\n").encode())
