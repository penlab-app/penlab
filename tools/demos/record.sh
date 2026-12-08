#!/usr/bin/env bash
# Record the tool demo clips with the debug demo player (see README.md in this folder).
#
#   tools/demos/record.sh <adb serial> <outdir> [script ...]      (default: every script)
#
# Needs a debug build installed as a side-by-side copy (-Ppenlab.idSuffix=.demos) and that copy
# open on its blank demo canvas:
#   adb -s <serial> shell am start -n dev.penlab.app.demos/dev.penlab.app.MainActivity --ez demo_canvas true
# For each script: screenrecord at half the screen size, play the script, wait for the player's
# DONE line, stop, pull, delete the file on the device, and cut the clip with make_clip.py.
set -euo pipefail
serial=${1:?usage: record.sh <serial> <outdir> [script ...]}
out=${2:?usage: record.sh <serial> <outdir> [script ...]}
shift 2
scripts=("$@")
[ ${#scripts[@]} -gt 0 ] || scripts=(pens highlighter eraser partial-eraser lasso shapes laser ruler)
pkg=${PENLAB_DEMO_PKG:-dev.penlab.app.demos}
# SLOW=3 plays each script three times slower and speeds the recording up again: smooth clips
# from a slow emulator (about 20 fps while drawing). The laser always plays at real speed, since
# its trail fades on its own clock.
slow_default=${SLOW:-1}
here=$(cd "$(dirname "$0")" && pwd)
a() { "${ADB:-adb}" -s "$serial" "$@"; }

size=$(a shell wm size | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)
read -r sw sh <<<"$size"
[ "$sw" -lt "$sh" ] && { t=$sw; sw=$sh; sh=$t; } # landscape
rw=$((sw / 2)); rh=$((sh / 2))
mkdir -p "$out/raw"

front=$(a shell dumpsys activity activities | grep -m1 'topResumedActivity' || true)
case "$front" in *"$pkg/"*) ;; *) echo "The demo copy ($pkg) is not in front: $front" >&2; exit 3 ;; esac

for name in "${scripts[@]}"; do
  remote=/data/local/tmp/penlab-demo-$name.mp4
  slow=$slow_default; [ "$name" = laser ] && slow=1
  a logcat -c
  a shell screenrecord --size "${rw}x${rh}" --bit-rate 20000000 "$remote" &
  rec=$!
  sleep 1.2
  a shell am broadcast -p "$pkg" -a dev.penlab.app.debug.DEMO --es script "$name" --ef slow "$slow" >/dev/null
  for _ in $(seq 1 240); do
    a logcat -d -s PenLabDemo:I | grep -q "DONE $name" && break
    sleep 0.25
  done
  stage=$(a logcat -d -s PenLabDemo:I | grep "STAGE $name " | tail -1 | sed 's/.*STAGE //')
  sleep 0.3
  a shell pkill -INT screenrecord || true
  wait "$rec" || true
  sleep 0.5
  a pull "$remote" "$out/raw/$name.mp4" >/dev/null
  a shell rm -f "$remote"
  read -r _ x y w h <<<"$stage"
  python3 "$here/make_clip.py" "$out/raw/$name.mp4" "$name" "$x" "$y" "$w" "$h" "$out" --scale "$(python3 -c "print($rw/$sw)")" --speed "$slow"
done
