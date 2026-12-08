#!/usr/bin/env python3
"""Turn one raw screen recording of a demo script into a tool demo clip.

    tools/demos/make_clip.py RAW.mp4 NAME X Y W H OUTDIR [--scale 0.5]

RAW.mp4 is `adb shell screenrecord` output (--speed N if the script was played N times slower); X Y W H is the script's stage in screen pixels (the
`STAGE` line the debug demo player logs); --scale is recording size / screen size (record.sh
records at half size, so a 960 x 600 stage becomes 480 x 300). Writes to OUTDIR:

  NAME.mp4          the clip: H.264, no audio, 60 fps, faststart, short GOP; it loops seamlessly
  NAME.webp         poster: the finished result (shown with reduced motion and before playback)
  NAME-sheet.png    contact sheet: 8 frames, for review

How the loop is made: the player leaves a blank page before and after each script, so the
recording's last frame is the empty stage. The clip starts a quarter second before the script's
first stroke (the last stretch of change after half a second of blank page), ends where the page is cleared, and its last half second crossfades
back to that empty frame. No clock sync with the device is needed.

Needs ffmpeg (FFMPEG=/path/to/ffmpeg; a Windows ffmpeg.exe under WSL works, paths are converted).
Standard library only.
"""
import argparse
import os
import shutil
import subprocess
import sys

FPS = 60
FADE = 0.45
PRE_ROLL = 0.15
THRESHOLD = 28  # largest grey-level change (0..255) in the small analysis frame that counts as "something is on the page"


def ffmpeg_bin():
    return os.environ.get("FFMPEG") or shutil.which("ffmpeg") or sys.exit("ffmpeg not found: set FFMPEG")


def path_arg(ff, p):
    """A path ffmpeg can open: Windows form for a Windows ffmpeg.exe under WSL."""
    if ff.lower().endswith(".exe"):
        return subprocess.check_output(["wslpath", "-w", os.path.abspath(p)], text=True).strip()
    return p


def run(ff, args, **kw):
    return subprocess.run([ff, "-hide_banner", "-loglevel", "error", "-y"] + args, check=True, **kw)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("raw")
    ap.add_argument("name")
    ap.add_argument("x", type=int)
    ap.add_argument("y", type=int)
    ap.add_argument("w", type=int)
    ap.add_argument("h", type=int)
    ap.add_argument("outdir")
    ap.add_argument("--scale", type=float, default=0.5)
    ap.add_argument("--crf", type=int, default=30)
    ap.add_argument("--speed", type=float, default=1.0, help="speed-up for a script played slowed down (record.sh SLOW)")
    a = ap.parse_args()
    ff = ffmpeg_bin()
    os.makedirs(a.outdir, exist_ok=True)
    s = a.scale
    cw, ch = round(a.w * s) // 2 * 2, round(a.h * s) // 2 * 2
    crop = "setpts=PTS/%g,crop=%d:%d:%d:%d" % (a.speed, cw, ch, round(a.x * s), round(a.y * s))
    raw = path_arg(ff, a.raw)

    # Small grey frames at a constant 60 fps, to find where the script starts and ends.
    gw, gh = 120, 75
    data = run(ff, ["-i", raw, "-vf", "%s,fps=%d,scale=%d:%d,format=gray" % (crop, FPS, gw, gh), "-f", "rawvideo", "-"],
               capture_output=True).stdout
    n = len(data) // (gw * gh)
    if n < 10:
        sys.exit("recording too short")
    # The blank reference is the LAST frame: the player has cleared the page by then, while the
    # first frames may still show a menu that its opening tap closes.
    ref = data[(n - 1) * gw * gh:]

    def change(i):
        f = data[i * gw * gh:(i + 1) * gw * gh]
        return max(abs(p - q) for p, q in zip(f, ref))

    changed = [change(i) > THRESHOLD for i in range(n)]
    # Segments of change separated by at least half a second of blank page; the script is the
    # last one (before it: the player's opening tap and blank lead; after it: the cleared page).
    hits = [i for i in range(n) if changed[i]]
    if not hits:
        sys.exit("nothing happened on the stage: check the STAGE numbers")
    first = hits[0]
    for prev, cur in zip(hits, hits[1:]):
        if cur - prev > FPS // 2:
            first = cur
    last = hits[-1]
    start = max(0.0, first / FPS - PRE_ROLL)
    end = (last + 1) / FPS
    dur = end - start
    print("%s: content %.2f-%.2f s, clip %.2f s" % (a.name, first / FPS, end, dur))

    out = os.path.join(a.outdir, a.name + ".mp4")
    graph = (
        "[0:v]{crop},fps={fps},split[a][b];"
        "[a]trim=start={s}:end={e},setpts=PTS-STARTPTS[v];"
        "[b]reverse,trim=end_frame=1,setpts=PTS-STARTPTS,loop=loop=-1:size=1,trim=duration={d},format=yuva420p,"
        "fade=t=in:st={fs}:d={fd}:alpha=1[f];"
        "[v][f]overlay=shortest=1,format=yuv420p"
    ).format(crop=crop, fps=FPS, s=start, e=end, d=dur, fs=max(0.0, dur - FADE), fd=FADE)
    run(ff, ["-i", raw, "-filter_complex", graph, "-an", "-c:v", "libx264", "-preset", "veryslow", "-crf", str(a.crf),
             "-profile:v", "main", "-pix_fmt", "yuv420p", "-g", str(FPS), "-movflags", "+faststart", path_arg(ff, out)])

    # Poster: the result held, just before the fade.
    poster = os.path.join(a.outdir, a.name + ".webp")
    run(ff, ["-ss", "%.3f" % max(0.0, dur - FADE - 0.15), "-i", path_arg(ff, out), "-frames:v", "1", "-c:v", "libwebp",
             "-quality", "82", path_arg(ff, poster)])

    # Contact sheet: 8 frames across the clip.
    sheet = os.path.join(a.outdir, a.name + "-sheet.png")
    run(ff, ["-i", path_arg(ff, out), "-vf", "fps=8/%.3f,scale=240:-2,tile=4x2:padding=4:color=0x303236" % dur,
             "-frames:v", "1", path_arg(ff, sheet)])
    print("%s: %d bytes, poster %d bytes" % (out, os.path.getsize(out), os.path.getsize(poster)))


if __name__ == "__main__":
    main()
