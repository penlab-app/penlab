# Automated release QA

`tools/qa.sh` runs the release QA on a tablet or an emulator in one go: it builds a side-by-side copy of PenLab and an
instrumented test suite, runs every area, pulls screenshots and numbers, writes `qa-report.md`, puts back the one
setting it changes and uninstalls the copy. The manual QA it replaces took about 95 minutes; the suite takes minutes.

## Run it

```sh
tools/qa.sh --list                   # the areas and tests; no device, no build
tools/qa.sh --dry-run                # every step it would take; no device, no build
tools/qa.sh --self-test              # checks the report parser on canned output
tools/qa.sh --serial <tablet serial> --real-device   # build, run everything, report (the tablet)
tools/qa.sh --serial emulator-5554   # the same on the laptop's emulator (docs/develop/emulator.md)
```

The emulator runs on its own Linux adb server (port 5038), apart from the adb that sees the real tablet, so for an
`emulator-*` serial the script uses `~/Android/Sdk/platform-tools/adb` with `ANDROID_ADB_SERVER_PORT=5038` (override
with `QA_ADB` and `ANDROID_ADB_SERVER_PORT`). It also waits for the shared lock `$PENLAB_LOCK_DIR/penlab-emulator.lock`
(`PENLAB_LOCK_DIR` defaults to `$TMPDIR`, else `/tmp`)
(set `QA_EMULATOR_LOCK=` empty when the emulator was handed to you; `QA_LOCK_WAIT` seconds, default 1800). Run on the
emulator first; the real tablet gets the final run.

The script never picks a device by itself, and a serial that is not `emulator-*` also needs `--real-device`: a real
tablet is someone's daily tablet, so the run has to be meant. Each test class runs in its own `am instrument`, so a
crash costs one class and the rest still report. On an emulator the script adds `qaSlow 4` (waits may take four times
longer; the app's own timers are unchanged) and `qaPerfRecordOnly 1` (frame times recorded, Performance reported as
SKIP, because software drawing says nothing about the tablet).

Other options: `--no-build` (reuse the APKs in `app/build/outputs`), `--build mac|laptop` (default: the Mac through
`mac-build.sh`, the laptop under `flock $PENLAB_LOCK_DIR/penlab-gradle.lock` if the Mac is busy), `--class
dev.penlab.app.qa.InkTest` (one class; the force-stop runs are skipped), `--handwriting` (also reads real handwriting
with ML Kit, which downloads its ~20 MB model into the fresh copy first), `--keep` (leave the copy installed to look
at it), `--force` (run even though the real PenLab is open in a window), `--out <dir>`.

`--tool-demos-ab` runs the Performance test twice more after the suite, with **Tool demos on hover** ON and then OFF
(instrument argument `qaToolDemos`). In those runs every event enters through the activity, as a real pen's does, so
MainActivity's hover and touch hooks are part of what is measured; the pen hovers between strokes and rests on a tool
once a round. The evidence goes to `tool-demos-on/` and `tool-demos-off/`, and the report ends with both runs side by
side and the default the numbers support: ON only if the ON run passes the thresholds and its p90 is at most
max(1 ms, 10%) and its slow-frame share at most 2 points above OFF; otherwise OFF. Only a real tablet gives a verdict
(an emulator records frame times only).

The evidence lands in `build/qa/<date-time>/`:

| File | What |
|---|---|
| `qa-report.md` | PASS / FAIL / SKIP / NOT RUN per area with timings, failures, observations, performance, the isolation proof, the screenshot list |
| `device/shots/*.png` | One or more screenshots per area (the app's own window only), and `FAIL-<test>.png` for a failure |
| `device/results.tsv` | One line per test: area, test, status, milliseconds, message |
| `device/perf.json` | Frame times of the performance smoke |
| `device/isolation.txt` | Where the copy keeps its notebooks (see below) |
| `run1.txt`, `run2-*.txt`, `run3-*.txt` | Raw `am instrument` output; a test that started and never finished is reported as CRASH |
| `crash.txt` | Crash-buffer lines of the copy only |

The script exits 0 only when every area that ran passed. `am instrument` itself exits 0 even when tests fail, so the
script reads its output and `results.tsv` instead; an area with no result at all is NOT RUN, never PASS.

## Safety: the real app is never touched

The suite runs on the owner's daily tablet, next to his real notebooks. It is built so it cannot reach them:

- **A separate app.** The suite is built with `-Ppenlab.idSuffix=.qa`: application id `dev.penlab.app.qa`, its own data
  folder, its own preferences. Android keeps one app's private files away from every other app.
- **Its own library.** Notebooks go where `LibraryLocation` says. Without **All files access** that is the copy's
  private `files/library`; with it, it would be `Documents/PenLab.qa` (`sharedFolderName`), still not
  `Documents/PenLab`. The suite never grants that permission, and checks at start that it is not granted.
- **Three guards refuse a wrong build.** Gradle fails any `connected*` or androidTest install task without the `.qa`
  suffix; `QaRunner` refuses to start unless the app under test is exactly `dev.penlab.app.qa`; `qa.sh` reads both
  APKs' package names (`aapt2`) and signers before touching the device.
- **Proof in every report.** `Qa.prepare()`, called by `QaRunner` before any test or activity starts, stops the whole run if the library root is not inside the copy's private
  folder; `IsolationTest` creates a notebook and checks where it went. `isolation.txt` records the paths. Nothing in the
  suite lists or reads `Documents/PenLab` to "check": that would read the real library.
- **Input reaches only the copy.** Pen and finger events are handed to the copy's own canvas view inside its process
  (no `adb shell input`, no system-wide injection), so even if the copy crashed mid-test no stroke could land in the
  real PenLab.
- **Plugins stay off.** The copy can see the owner's installed plugin apps. Before the first launch the suite switches every
  one of them off in the copy's preferences, so the copy never binds to or calls them.
- **Packages.** The script only ever installs, force-stops and uninstalls `dev.penlab.app.qa` and
  `dev.penlab.app.qa.test` (literals in the script). `dev.penlab.app` is only read: if it is open (resumed in any window) the script stops,
  because someone may be writing.
- **Settings.** The only device setting changed is `stay_on_while_plugged_in` (so the screen stays on), put back by a
  `trap` even on Ctrl-C.
- **Pickers.** Android's file pickers, the save dialog and the share sheet are other apps that show the owner's own files,
  so the suite never opens them: imports use a bundled test PDF (`app/src/androidTest/assets/qa-test.pdf`) through the
  same importer, exports render into the copy's cache.

## What it covers

| Area | How | Automated? |
|---|---|---|
| Isolation | library root inside the copy's private folder, no All files access, probe notebook | automated |
| Plugins | the copy finds the same plugin apps as the package manager, all kept off, none hosted; untrusted ones ask for consent; built-in PDF importer and exporter present | partial (no real plugin installs) |
| Ink | pens, highlighter under the ink, eraser whole and partial, S Pen side button, eraser tip, Clear + undo, two-finger undo, three-finger redo, fingers pan, pinch zoom, palm ignored while the pen hovers, the tool demo card on hover (opens, closes, a stroke still draws, off means off) | automated |
| Shapes | held rectangle, line (snaps level), circle become clean shapes; one undo | automated |
| Lasso | select, move, resize by the corner handle, copy/paste, duplicate, cut, delete, undo; pen hold (1.1 s) opens Paste at that point | automated |
| Ghost page | pan stops at its end; writing on it adds a page (one undo step with the ink); Clear does nothing there; a lasso drag onto it makes it real; insert before/after and delete pages, each one undo step | automated |
| Save and reopen | close and reopen (ink and undo kept), app restart, autosave on disk while open, four quick close/reopen rounds | automated |
| Force-stop | write, wait 2 s, `am force-stop` the copy (no onStop), start again: the ink is there (two extra instrument runs) | automated |
| Paper styles | every style drawn (one screenshot each), the choice saved with the notebook | automated (look: screenshots) |
| Notebook turn | portrait → landscape → portrait puts every stroke back within 0.1 mm | automated |
| Present | only the page shows (no top bar), the pen writes, the view from before comes back on exit | automated |
| Laser | one continuous curve per pen-down (counted through `LaserCurves`, as the painter draws it), fades within ~1 s, no stroke, no undo step, nothing saved | automated |
| Projector | a pretend presentation display (`VirtualDisplay` into an `ImageReader`): Projector view shows ink live, never the selection box, follows zoom, shows the laser and its fade, turns off | automated where the device lists the pretend display (else SKIP with a note) |
| Copy across notebooks | copy two colours in an A4 notebook, paste in an endless canvas: same colours, one undo | automated |
| PDF import | bundled 2-page A4 PDF → 2-page notebook, white pages, the pen writes | automated |
| PDF export | export of the PDF notebook (2 pages, A4 in points, text + ink present) and a dark-page export of a plain notebook, checked with `PdfRenderer` | automated |
| Search | library search by title and by a text box's typed text; in-notebook search opens; real handwriting with `--handwriting` | partial (handwriting opt-in) |
| Library | delete with the snackbar's Undo, delete for good from the trash, new folder | automated |
| Move to folder | the folder-tree picker from a card's menu moves the notebook | automated |
| Performance | 900-stroke notebook, scripted writing, panning and pinching, `FrameMetrics` per frame: fails if slow frames > `qaJankMax` (0.20) or p90 > `qaP90MaxMs` (20 ms) | automated (see note) |

**Performance note.** The suite runs a debug build (instrumented tests need it), which is slower than the release
build the owner uses. The thresholds are a smoke alarm, not a verdict on feel; compare `perf.json` with earlier runs on the
same device, and treat the first run on a device as its baseline. Pass different limits with
`am instrument -e qaJankMax 0.1 -e qaP90MaxMs 12` if you run by hand.

## Runtime and known issues

Measured 9 Dec 2026 on the Galaxy Tab S9 (debug .qa copy, arm64): a full pass took 176 s (tests 165 s, install 10 s,
build skipped; a Mac build adds about a minute), all 20 areas PASS. Frame times there: p50 10.5 ms, p90 12.1 ms,
p99 28.7 ms, 5.8% slow frames at 120 Hz. On the laptop emulator (`penlab-tab`, software drawing) a pass takes about
8.5 minutes.

On WSL the adb that sees the tablet is Windows' `adb.exe`; the script hands it Windows paths (`wslpath -w`) and strips
its `\r` line ends. Installs use `adb install -r -t` only, never an on-screen installer.

- On the emulator, `SaveTest.quickCloseAndReopenRepeatedly` crashed the copy in two of three runs with a native
  SIGSEGV in `libhwui` (RenderThread, `DrawFrameTask::postAndWait`) during the fast close/reopen rounds. It is not yet
  known whether this is the emulator's software renderer, the test's frame-clock pumping, or a real bug when a notebook
  is closed and reopened very quickly. `TurnTest` (which also closes and reopens) crashed once with no log captured,
  possibly the same. Neither crashed on the tablet (SaveTest 4/4 in three tablet runs), so it is likely the emulator's
  renderer; keep an eye on it.
- Performance is reported as SKIP on an emulator (frames there are 200+ ms; they say nothing about the tablet).

## Still needs a person

- A **real projector** or monitor on a cable or wireless display (the pretend display checks the pixels, not the
  hardware or the system's display handling).
- **How it feels**: latency, pressure, palm resting with a real hand, hold-to-snap timing. Events in the suite are
  perfect; a hand is not.
- **Real plugin installs** (Get plugins, consent dialog), the **updater's install** (Settings › Updates), and the system
  pickers: Import, the Export save dialog (Drive), photo insert, Share.
- **The light-paper theme** and anything a screenshot shows but no assertion checks: glance through `device/shots/`.

## How it works (for changing it)

- Tests are in `app/src/androidTest/kotlin/dev/penlab/app/qa/`, one class per area (`@Area("…")`). `QaTest` is the
  base: a fresh activity per test (`AppRule`), a screenshot on failure, one line per test in `results.tsv`.
- `Pen` builds real `MotionEvent`s (tool type, pressure, button state, several pointers, hover) with real times and
  hands them to the canvas on the main thread. It follows the app's timers: fingers are ignored for 250 ms after the
  pen lifts (`QaApp.afterPen()`), multi-finger taps end within 300 ms, a still pen snaps a shape after 500 ms and opens
  Paste after about 1.1 s, the laser fades in 800 ms.
- Under a Compose test rule the app's composition only recomposes when the test synchronises: the test owns the frame
  clock. `Qa.waitUntil` and `Qa.sleep` therefore pump it (`Qa.pump()`, one frame per poll). Wait with these, never with
  `SystemClock.sleep`, or a screen changed from outside Compose (a notebook opening) never appears.
- Toolbar taps within 250 ms of a pen lift are ignored by the app (palm rule); `QaApp.click` and `selectTool` wait it
  out (`waitPenAway`). A pen press while a panel is open only closes it: `QaApp.closePanels()` taps the page first.
- Click nodes with `tap()` (the semantics click action), not `performClick()`: that injects a touch at the node's
  centre, and a matching node laid out elsewhere (the toolbar keeps other shapes' cells) can hit something else. On
  the tablet a "Lasso select" click landed on Redo.
- `InkCanvasView.selectionRect` is in page units; map it with `QaApp.screenBounds` before dragging it.
- Assertions read the model, not pixels: `InkCanvasView.snapshot()`, `canUndo`/`canRedo`, `selectedStrokes()`,
  `hasClipboard`, `pageLayout`, the page file on disk (`PageStore.readStrokesNow()`), `NotebookStore`, projector snapshots
  (a second `ProjectorSink`). Screens are driven through their labels with Compose UI test (`File options`, `Present
  mode`, tool cells, the card menu, the folder picker).
- `MainActivity.qa` (`QaHooks`) is the only seam added for the suite: read-only views and calls into the private
  functions the buttons use (open, close, save, turn, import, export to a file, library search). It changes no behaviour.
- Add an area: a new class with `@Area("Name")` extending `QaTest`, and the name in `AREAS` in `tools/qa.sh`.

## Notes survive an update

`tools/update-test.sh --serial <serial> --old <old .qa app.apk>` makes a library with an old version of the `.qa` copy, installs the new
one over it, kills it ten times while it saves a big notebook, and checks that all ink, pages, bookmarks, folders and the trash are still
there. At most the line written in the moment of a kill may be missing. It takes about three minutes.
