# Tool demo clips

The short looping clips in the toolbar's hover cards (`app/src/main/assets/demos/`) are recorded
from the app itself, on dark paper, by a **debug-only demo player** that replays synthetic
handwriting as real stylus input. Nobody's real handwriting is used: the strokes come from a small
single-stroke alphabet in `app/src/debug/kotlin/dev/penlab/app/demo/DemoInk.kt`.

| File | What it does |
|---|---|
| `app/src/debug/.../demo/DemoInk.kt` | the alphabet, Catmull-Rom smoothing, a bell-shaped speed profile (slow in curves and at both ends), pressure ramps, tilt, 240 samples a second, a still hold for shape snapping |
| `app/src/debug/.../demo/DemoScripts.kt` | one script per clip (pens, highlighter, eraser, partial-eraser, lasso, shapes, laser, ruler) on a 960 x 600 px stage |
| `app/src/debug/.../demo/DemoPlayer.kt` | plays a script: stylus `MotionEvent`s (pressure, tilt, orientation, batched history) paced by `Choreographer`, sent through `Activity.dispatchTouchEvent` like real input; also simulated pen hover for testing the cards |
| `app/src/release/.../demo/DemoHooks.kt` | the release twin: does nothing, so release builds contain none of the above |
| `record.sh` | records each script with `screenrecord`, pulls it and calls `make_clip.py` |
| `make_clip.py` | crops to the stage, trims to the last stretch of activity (compared with the blank last frame: the player clears the page and holds it at the end), crossfades the end back to the blank page (a seamless loop), encodes the mp4, a poster and a contact sheet |
| `cut_clip.py` | cuts a **plugin** store clip from a hand-made screen recording: crop, segments with speed and holds, crossfades, a loop back to the first frame |
| `make_photo.py` | draws the synthetic photo (a red ball on a table) used by the Remove background clip; no real photo is involved |

## Making the clips

Use the laptop emulator (`docs/develop/emulator.md`) or a tablet you may use. Install a
**side-by-side** debug copy, never over the real app:

```sh
./gradlew :app:assembleDebug -Ppenlab.idSuffix=.demos
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | head -1   # must say dev.penlab.app.demos
adb -s <serial> install app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> shell am start -n dev.penlab.app.demos/dev.penlab.app.MainActivity --ez demo_canvas true
FFMPEG=/path/to/ffmpeg tools/demos/record.sh <serial> /tmp/demos            # every script, or name some
SLOW=3 FFMPEG=... tools/demos/record.sh <serial> /tmp/demos                  # on the emulator
```

Every run starts with one pen tap in the stage's corner (it closes any open panel), then a
1.2 s pause. The emulator draws only about 20 frames a second while ink is moving, so clips made
there step visibly; `SLOW=3` plays each script (event times included) three times slower and
`make_clip.py --speed 3` speeds the recording back up. The laser always plays at real speed,
because its trail fades on its own clock.

`demo_canvas` opens a blank canvas that is never saved (like the stress test). Check each
contact sheet (`<name>-sheet.png`), then copy `<name>.mp4` and `<name>.webp` into
`app/src/main/assets/demos/`. Targets: 480 x 300, 2 to 4 s, H.264 without audio, under about
250 KB (`make_clip.py --crf` trades size for quality).

To try one script by hand:

```sh
adb shell am broadcast -p dev.penlab.app.demos -a dev.penlab.app.debug.DEMO --es script lasso
adb logcat -s PenLabDemo     # STAGE <name> x y w h (screen px) ... DONE <name>
```

To see a hover card without a pen (window pixels of a toolbar cell, e.g. from `uiautomator dump`):

```sh
adb shell am broadcast -p dev.penlab.app.demos -a dev.penlab.app.debug.DEMO --ei hover_x 1180 --ei hover_y 88 --ei hover_ms 2500 --ez hover_exit false
```

## Adding a clip

Write a script in `DemoScripts.kt` (stage pixels, start on a blank page, end holding the result),
add its name to `DemoScriptsTest`, map a tool to it in `ToolDemos.forItem`, record it, and add
the two files to `assets/demos/`. The throwaway notebook used for plugin clips is written by
`DemoNotebookWriter` (a debug unit test) into `app/build/outputs/demo-notebook/`.

## Plugin clips (store listings)

The plugins are separate apps, so the player can't drive them. Their clips (Samsung import,
Remove background, Lecture audio, Screen recorder, LaTeX) were recorded on a tablet by hand on
8 Dec 2026, in a throwaway notebook that was deleted afterwards. Rules followed, and worth keeping:

- Only synthetic content: the notebook from `DemoNotebookWriter` (photo from `make_photo.py`), a
  synthetic `.sdocx`, and strokes sent with `adb shell input stylus motionevent`.
- No library on screen (it shows the owner's notebook titles and covers): cut it out, as
  `cut_clip.py` segments allow.
- Crop below the status bar (notification icons) and away from the green microphone dot.
- No voice: the lecture audio file is deleted at once and never pulled. **The Screen recorder
  plugin records the microphone by default**, so strip the audio from its output before keeping
  it anywhere (`ffmpeg -i in.mp4 -map 0:v -c copy -an out.mp4`).
- No other plugins: switch every plugin off for the session and check every frame of every clip.

```sh
FFMPEG=... tools/demos/cut_clip.py raw/latex.mp4 latex.mp4 1800:1125:380:380 15.3-16.4 19.5-20.6 34.9-36.4^0.6
```

Find segment times by stepping through a contact sheet of the raw recording (one frame a second).
