#!/usr/bin/env python3
"""Cuts a store clip for a plugin from a raw screen recording of the app.

Plugin clips can't be made by the demo player (the plugins are separate apps), so they were
recorded by hand with `screenrecord` and cut here. The tool clips use make_clip.py instead.

    FFMPEG=/path/to/ffmpeg tools/demos/cut_clip.py RAW.mp4 OUT.mp4 W:H:X:Y SEG [SEG...]

W:H:X:Y is the crop in screen pixels; keep it 16:10 and below the status bar. Each SEG is
start-end in seconds, optionally followed by @speed, +hold (still copy of its first frame) and
^hold (still copy of its last frame), e.g. 19.5-20.6 or 0.9-3.0@1.4 or 34.9-36.4^0.6.
Segments are joined by 0.3 s crossfades, and the end crossfades back to the first frame so the
clip loops. Output: 480 x 300 H.264 without audio, plus a webp poster.

screenrecord only writes a frame when the screen changes, so the input is first turned into a
constant 30 fps: otherwise a segment of a still screen has no frames to cut.
"""
import re
import sys

from make_clip import ffmpeg_bin, path_arg, run

FADE = 0.3
LOOP_FADE = 0.45
FPS = 30
SEG = re.compile(r"([\d.]+)-([\d.]+)(?:@([\d.]+))?(?:\+([\d.]+))?(?:\^([\d.]+))?")


def main():
    if len(sys.argv) < 5:
        sys.exit(__doc__)
    src, out, crop, segs = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]
    ff = ffmpeg_bin()
    look = f"crop={crop},scale=480:300:flags=lanczos"
    parts, durations = [], []
    for i, s in enumerate(segs):
        m = SEG.fullmatch(s) or sys.exit(f"bad segment: {s}")
        a, b = float(m[1]), float(m[2])
        speed, hold_start, hold_end = float(m[3] or 1), float(m[4] or 0), float(m[5] or 0)
        parts.append(
            f"[0:v]fps={FPS},trim={a}:{b},setpts=(PTS-STARTPTS)/{speed},fps={FPS},{look},"
            f"tpad=start_mode=clone:start_duration={hold_start}:stop_mode=clone:stop_duration={hold_end},"
            f"format=yuv420p,settb=1/{FPS}[s{i}]")
        durations.append((b - a) / speed + hold_start + hold_end)
    chain, last, t = [], "s0", durations[0]
    for i in range(1, len(segs)):
        chain.append(f"[{last}][s{i}]xfade=transition=fade:duration={FADE}:offset={t - FADE:.3f}[x{i}]")
        last, t = f"x{i}", t + durations[i] - FADE
    # The loop: fade into a still of the very first frame, then stop one frame short of it.
    start = float(SEG.fullmatch(segs[0])[1])
    parts.append(
        f"[0:v]fps={FPS},trim={start}:{start + 0.05},setpts=PTS-STARTPTS,{look},"
        f"tpad=stop_mode=clone:stop_duration={LOOP_FADE},trim=0:{LOOP_FADE},format=yuv420p,settb=1/{FPS}[first]")
    chain.append(f"[{last}][first]xfade=transition=fade:duration={LOOP_FADE}:offset={t - LOOP_FADE:.3f},"
                 f"trim=0:{t - 1 / FPS:.3f}[v]")
    run(ff, ["-i", path_arg(ff, src), "-filter_complex", ";".join(parts + chain), "-map", "[v]", "-an",
             "-c:v", "libx264", "-preset", "veryslow", "-crf", "30", "-g", "60", "-pix_fmt", "yuv420p",
             "-movflags", "+faststart", path_arg(ff, out)])
    run(ff, ["-i", path_arg(ff, out), "-frames:v", "1", "-quality", "80", path_arg(ff, out[:-4] + ".webp")])
    print(f"{out}  {t:.2f} s")


if __name__ == "__main__":
    main()
