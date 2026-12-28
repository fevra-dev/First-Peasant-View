#!/usr/bin/env bash
# Repeats the [measured] camera numbers in ../2026-12-28-eye-view-home-design.md.
set -euo pipefail
cd "$(dirname "$0")"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
gunzip -c round3.log.gz > "$T/r3.log"; gunzip -c round4.log.gz > "$T/r4.log"; gunzip -c round5.log.gz > "$T/r5.log"
for job in "fit.py r3.log" "fit2.py r3.log" "fit4.py r4.log" "slopes.py r3.log" "entry.py r4.log" "entry.py r5.log"; do
  set -- $job; echo "== $1 $2"; uv run --no-project python -I "$1" "$T/$2"
done
echo "== settle_sim.py"; uv run --no-project python -I settle_sim.py "$T"
