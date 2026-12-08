# Testing

Where the unit tests are, what they cover, how to run one, the conventions that keep logic testable, the QA helper scripts, and how to test on a real device.

## Unit tests

- **Where**: `app/src/test/kotlin/dev/penlab/app/`, one folder per source package (`ink/`, `notes/`, `plugins/`, `projector/`, `search/`, `ui/`, `update/`), about 600 `@Test` functions in 62 files. The plugin modules have their own: `plugin-api/src/test/kotlin/dev/penlab/plugin/PluginDataTest.kt` and `plugin-sdk/src/test/kotlin/dev/penlab/sdk/` (`WireTest`, `StrokesBinaryTest`, `CallerPolicyTest`).
- **How they run**: plain JVM tests with **JUnit 4** (`org.junit.Test`, `org.junit.Assert`, `TemporaryFolder` rules), no emulator or device. `app/build.gradle.kts` sets `testOptions.unitTests.isReturnDefaultValues = true`, so calls to `android.util.Log` and similar stubs in `android.jar` return defaults instead of throwing. JSON tests use the real `org.json` (`testImplementation(libs.org.json)`), because `android.jar`'s `org.json` is a stub. `kotlinx-coroutines-test` is available. The **instrumented** release QA suite (`app/src/androidTest`, run with `tools/qa.sh`) is described in [Automated release QA](qa.md).
- **Working directory**: Gradle runs unit tests with the module directory (`app/`) as the working directory, which `TypographyDisciplineTest` relies on to read `src/main/kotlin`.

### Run them

```sh
./gradlew :app:testDebugUnitTest                  # all app tests
./gradlew testDebugUnitTest                       # app, plugin-api and plugin-sdk
./gradlew :app:testDebugUnitTest --tests "dev.penlab.app.ink.StrokeHistoryTest"            # one class
./gradlew :app:testDebugUnitTest --tests "dev.penlab.app.ink.StrokeHistoryTest.undoAndRedoAnAddedStroke"   # one test
./gradlew :app:testDebugUnitTest --tests "dev.penlab.app.ui.*"                              # a package
./gradlew lintRelease                             # Android lint (also run before releasing)
```

Reports are in `app/build/reports/tests/testDebugUnitTest/index.html`. Output of `println` in a test (for example `PageFileSpeedTest`'s timings) is in the report.

### What the tests cover

| Package | Tests | What they pin down |
|---|---|---|
| `ink/` | `StrokeHistoryTest`, `HistoryFileTest`, `PageFileTest`, `PageFileGzipTest`, `PageFileSpeedTest` | Undo/redo, groups, replace; both file formats round-trip, every older version still reads, gzip files still read; a 10,000-stroke page writes and reads fast. |
| | `ShapeRecognizerTest`, `StraightLineTest`, `SelectionHitTest`, `RotateKnobTest`, `InstrumentsTest` | Pure geometry: shape recognition, straight-line handles, handle hit tests, rotate knob placement, ruler and protractor. |
| | `ViewSettleTest`, `GhostPageTest`, `ViewMemoryTest`, `CanvasInvariantsTest` | `ViewSettle` rules (clamps including the end, resize), the ghost page (when it turns real, one undo step, the repair on opening), clear-page rules, zoom limits, layer state transitions, line snap, velocity-scaled eraser, tap hit-testing (the helpers in `InkCanvasHelpers.kt`). |
| | `PressureCurveTest`, `InkColorsTest`, `PressOnlyClosedTest`, `PluginItemTest` | Pressure presets, lightness inversion and contrast maths, "the press that closed a panel draws nothing", plugin items kept byte for byte. |
| `notes/` | `LibraryLocationTest`, `LibraryMigrationTest`, `TrashTest`, `FolderUndoTest`, `NotebookInvariantsTest` | Storage mode choice, safe migration (never overwrites, interrupted runs, merging lists), trash restore and guarded deletion, folder operations, import invariants. |
| | `IncomingPdfTest`, `RequestShareTextTest` | "Open with" / "Share" PDF rules; the bug-report text. |
| `ui/` | `LibraryLogicTest`, `LibrarySortTest`, `CoversTest`, `TrashTextTest` | Breadcrumbs, import menu, Continue strip, dates, first-run gate, sort orders, cover geometry, trash wording. |
| | `ScreenChromeTest`, `SelectionAndPresentTest`, `ToolbarConfigTest`, `ToolbarPlacementTest`, `WheelGeometryTest`, `ToolPanelHelpersTest`, `ViewSettingsLogicTest`, `FingerDrawDefaultTest`, `PdfCropGeometryTest`, `MotionTest` | What shows in normal, full-screen and Present modes; Back order; toolbar customisation; dock drop targets and flicks; wheel geometry; panel helpers; settings defaults; crop maths; animation speed rules. |
| | `ThemeTokensTest`, `TypographyDisciplineTest` | Every look and mode combination (contrast, distinct tokens); **a source-scanning guard**: no literal `.sp` outside `ui/theme/`. |
| `search/` | `LineFinderTest` | Line grouping rules on plain boxes. |
| `projector/` | `ProjectorLogicTest` | Fitting the view to a projector's shape, when to offer the feature, the static-cache tracker. |
| `update/` | `UpdatesTest` | Semantic version comparison, parsing GitHub's release JSON. |
| `plugins/` | `PluginRegistryTest`, `PluginRegistryExternalTest`, `PluginConsentTest`, `ExternalManifestTest`, `ResultMapperTest`, `PluginStrokesTest`, `PluginItemMaterialiserTest`, and the `external/` and `host/` tests | Plugin plumbing. Described in [the plugin docs](../plugins/index.md). |

## Conventions: make logic testable

The code is organised so that anything with a rule in it can be tested on the JVM:

1. **Split the rule out of the Android class.** A composable or view calls a **pure function** or a small plain class; the test calls the same function. Examples: `ScreenChrome` and `backAction` (`ui/PresentMode.kt`), `sortNotebooks` (`ui/LibrarySort.kt`), `firstLaunchAction` and `importMenuEntries` (`ui/LibraryLogic.kt`), `ViewSettle` (`ink/ViewSettle.kt`), `GhostPage`, `ShapeRecognizer`, `LineFinder.group`, `WheelGeometry`, `DockDrop`, `ToolbarConfigState`, `computeHighResCropBounds`, `fitToAspect`.
2. **Avoid native and Android types in tested code.** Jetpack Ink's classes need native libraries that do not exist on the JVM, so tested logic uses plain numbers and its own small types (`Point`, `Box`, `PressureCurveSpec`, `SavedPage`/`SavedStroke` for the file format, `RectF` only where `isReturnDefaultValues` makes it harmless). `StrokeHistory<T>` is generic so tests use `String`s. `ink/PressureCurve.kt` says outright that it is kept pure for this reason.
3. **Inject what varies.** `LibraryLocation` takes the folders and a `() -> Boolean` for the permission; `NotebookStore` tests build one over a `TemporaryFolder`. Time and locale are parameters (`deletedLabel(nowMs, thenMs, zone, locale)`).
4. **Test names say what must hold**, in plain camel case (`createFromImportDoesNotFlagNonPdfImportEvenIfBackgroundPdfFileIsPresent`). Group related tests in one class per unit; several files use `// ---- section ----` comments.
5. **Files that read or write use `TemporaryFolder`** and plain `java.io`; they never touch real storage.
6. **A bug fix comes with a test that fails without it** where the logic can be reached without a device.
7. **Source-scanning guards** are allowed for rules a compiler cannot see (`TypographyDisciplineTest`). If you add one, give it a "scanner recognises the pattern" test too, as that file does.

What is **not** unit-tested, by nature: drawing on `InkCanvasView`, the Ink pen path, Compose layout, `ProjectorPresentation`, real PDF rendering, ML Kit. The instrumented suite (`tools/qa.sh`, [Automated release QA](qa.md)) covers most of them on a device; the rest is checked by hand (below).

## QA helper scripts (`tools/qa/`)

Self-contained helpers for installing and checking a build on a tablet over `adb`. Read `tools/qa/README.md` for the details; in short:

| File | What it does |
|---|---|
| `tablet-install.sh <apk>` | Checks the package name is `dev.penlab.app`, prints the badging and signer (`apksigner`, `aapt2`), then installs **in place** with `adb install -r` (never uninstalls or clears data; it stops on a signing-certificate mismatch). |
| `tablet-cap.sh <out.jpg>` | Takes a downscaled screenshot, but only if PenLab is the focused, resumed app (a privacy guard: it aborts otherwise). Uses `PenLabCap.java` / `penlab-cap.jar` to downscale on the device so pulls stay small. |
| `ui_stress_audit.py` | A Python 3 standard-library driver that walks the UI and reports defects: zero-size or off-screen controls, overlapping targets, touch targets under 44 dp, unlabeled controls, top-chrome shifts between dock modes, fatal log errors. `--self-test` checks the detectors offline with no device. |

These helpers are meant to be safe to run on a device that has other apps on it: they only ever act on `dev.penlab.app`.

## Testing on a device

1. **Build and install.** Daily use is the **release** build (R8-shrunk, not debuggable): `./gradlew assembleRelease`, then `adb install -r app/build/outputs/apk/release/app-release.apk` (or `tools/qa/tablet-install.sh`). A debug build (`assembleDebug`) is slower; some bugs only appear with R8, so **test tool switching and gestures on release**. Use wireless debugging (`adb pair`, `adb connect`) or USB. `adb shell svc power stayon usb` keeps the screen on while plugged in (undo with `adb shell svc power stayon false`).
2. **A true first run** without touching your notebooks: build the throw-away copy `./gradlew installDebug -Ppenlab.idSuffix=.fresh`. It is a separate app (`dev.penlab.app.fresh`) with its own settings and its own `Documents/PenLab.fresh` folder, so you can see the Welcome sheet, the storage banner and the permission flow again. Never hand such a build to anyone.
3. **Never clear data or uninstall the real app** to get a first run; use the `.fresh` copy. Updating over a build signed with a different key will be refused by Android (see [Building](building.md)).
4. **Simulated input.** `adb shell input` can tap and swipe, and `adb shell input stylus motionevent DOWN/MOVE/UP x y` plus `sleep` can simulate a pen stroke or a held stroke. It cannot press the pen's side button, do multi-touch (pinch, two- and three-finger taps), so those need a person. Wait at least half a second after a simulated stroke before tapping a toolbar button: fingers are ignored for 250 ms after the pen lifts (the palm rule). An open panel covers part of the page. If the tablet is in a desktop-style windowed mode the app opens in a window and tap coordinates are relative to its bounds (`dumpsys activity activities | grep mBounds`).
5. **Performance checks.** `adb logcat -s PenLabPerf` shows slow frames (over 12 ms), save, load and export timings. The stress modes build fake handwriting: `adb shell am start -n dev.penlab.app/.MainActivity --ei stress_strokes 2000` (a throw-away canvas that is never saved) or `--ei stress_pages 100 --ei stress_per_page 400` (a real notebook in a "Stress tests" folder, handy for opening, saving and scrolling a huge file). Re-run after any change to the drawing path and compare. `adb logcat -s PalmRule` explains why a finger was ignored.
6. **Check on the pen.** Things only a human with a stylus can judge: latency, pressure feel, the side-button eraser, palm resting, two- and three-finger taps, pinch and rotate, hold-to-snap, the lasso, edge scrolling, and the projector with a real second display. Write down what you did and what you saw.

### A short manual checklist before a release

Run `tools/qa.sh` first ([Automated release QA](qa.md)); then check by hand what it cannot:


- Fresh copy (`.fresh`): Welcome sheet, first notebook, write, close, reopen (the ink is there).
- Quick close and reopen a few times with new ink each time (the save thread ordering).
- Open a big notebook and write at once (the pen waits for the load; nothing is lost).
- Import a PDF, write on it, **Export PDF**, open the result elsewhere.
- Undo after reopening; pages: add, insert, delete, undo.
- Rotate the tablet with a notebook open; Present mode and back; Projector view with a second display.
- Update check with a published release (**Settings › Updates**), and the **Install unknown apps** flow.
- Settings changes survive restarting the app.
