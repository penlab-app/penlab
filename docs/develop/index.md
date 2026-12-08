# Developer overview

How the PenLab app is put together: the main packages, what each one is for, and the rules that keep the pen fast.

PenLab is a Kotlin and Jetpack Compose app. The ink canvas itself is a classic Android `View`; the rest of the interface is Compose. The code is in `app/src/main/kotlin/dev/penlab/app/`. To build it, see [Building and releasing](building.md).

## Gradle modules

| Module | What it is |
|---|---|
| `:app` | The PenLab app (application id `dev.penlab.app`). |
| `:plugin-api` | The in-process plugin API: plain data types and interfaces (`dev.penlab.plugin`). See the [plugin developer guide](../plugins/index.md) and [capabilities](../plugins/capabilities.md). |
| `:plugin-sdk` | What a plugin **app** and PenLab share: the AIDL interface, the JSON wire format, the service base class (`dev.penlab.sdk`). See the [bridge](../plugins/bridge.md). |
| `:sample-plugin` | A complete, tiny plugin app to copy from. |

## The one rule: nothing on the ink path

Priority one is that ink, erasing, panning and zooming feel instant (120 Hz where the tablet supports it). Everything else follows from that:

- No plugin or background code runs while the pen is down. Callbacks run after pen-up, off the main thread.
- Toolbar state changes on page changes, never per pen sample.
- File work (saving, loading, search reading, PDF rendering) happens on background threads.
- Strokes are immutable. Moving or recolouring a stroke makes a new one, which keeps undo simple and makes strokes safe to read from any thread.

Read [`DESIGN.md`](https://github.com/penlab-app/penlab/blob/main/DESIGN.md) before changing the toolbar or the look.

## Packages

Everything below is under `dev.penlab.app`.

### `MainActivity.kt`

The single activity. It owns the open notebook, the library state, settings, export and import, the update flow and the plugin hosting, and hosts the Compose screens (`LibraryScreen`, `NoteScreen`). It is large because it is the glue; logic that can be tested without Android has been moved out into small pure files (for example `ui/LibraryLogic.kt`, `ui/PresentMode.kt`).

### `ink/`: the ink engine and the canvas

| File | What it does |
|---|---|
| `InkCanvasView.kt` | The drawing surface. Two layers: a bottom view of finished strokes, and a top Jetpack Ink `InProgressStrokesView` for the stroke under the pen (drawn straight to the front buffer, which is where the low latency comes from). It also handles every touch rule: pen vs finger, palm rejection, tap detection, lasso, erasing, shapes, the ghost page after the last one, edge scrolling. |
| `InkStroke.kt` | A finished stroke as plain numbers (points, pressure, tilt, times, brush). The drawable Ink `Stroke` is built only when needed and kept in a small least-recently-used cache. This is what lets a 100-page notebook fit in memory. |
| `StrokeChunkCache.kt` | Draws finished strokes fast by recording groups ("chunks") of them as `RenderNode`s. Only chunks near the screen stay recorded. |
| `PageRasters.kt`, `TileRasters.kt` | Pictures of the ink for when you are zoomed far out: one bitmap per page for notebooks, square tiles for endless canvases. |
| `PageLayout.kt` | A4 pages stacked top to bottom in "page units" (10 per millimetre), so what you measure on screen matches paper. |
| `PageBackground.kt` | The paper: `PageStyle` (Blank, Lined, Dotted, Grid, Engineering, Graph, Cornell, Isometric, Worksheet) and how each is drawn. |
| `PdfBackground.kt` | Renders imported PDF pages as pictures under the ink, on one thread, with a bounded cache. |
| `StrokeHistory.kt`, `HistoryFile.kt` | The strokes plus the undo and redo stacks, including non-stroke state (page changes, layers, items) and saving the last 100 steps. |
| `PageFile.kt`, `PageStore.kt` | The on-disk page format (below) and the single background thread that reads and writes it atomically. |
| `PanZoomDetector.kt`, `FingerTapDetector.kt` | Finger gestures: pan, pinch, turn, and the two- and three-finger taps. |
| `PenBrushes.kt`, `PressureCurve.kt`, `LinePattern.kt` | Pen families (Ballpoint, Pressure, Fountain, Highlighter), the pressure presets, and dotted, dashed, centre and phantom lines. |
| `ShapeRecognizer.kt`, `ShapeStrokes.kt`, `StraightLine.kt` | Hold-to-snap shapes and straight-line geometry. |
| `PartialEraser.kt`, `RegionFill.kt` | Cutting strokes under the eraser, and tap-to-fill. |
| `Lasso.kt`, `SelectionHit.kt`, `PageItems.kt` | Selection handles and hit tests; page items (photos and text boxes) that are not ink. |
| `Instruments.kt` | The ruler and the protractor. |
| `InkColors.kt` | Paper colours versus screen colours (see the dark page below). |
| `ViewMemory.kt`, `ViewSettle.kt`, `GhostPage.kt`, `LiveStrokeMirror.kt`, `StressStrokes.kt` | Small pure helpers: remembering the view, the pan clamp and resize rules, the ghost page's rules, projector hand-off, and a repeatable stress test. |

Pure Kotlin helpers sit apart from the `View` on purpose (`InkCanvasHelpers.kt`, `PressureCurve.kt`), so they can be unit-tested on the JVM without the native Ink library.

**Colours.** Every stroke is stored in its *paper colour*: what it looks like on white paper. With **Dark paper** the screen shows the page lightness-inverted (`InkColors`), but nothing stored changes, so exports can always be ink on white. PDF pages stay white and ink on them keeps its true colour.

### `notes/`: notebooks on disk

| File | What it does |
|---|---|
| `NotebookStore.kt` | The library on disk: one folder per notebook, folders, folder colours, the trash. `NotebookInfo` is what the library knows without opening a notebook. |
| `LibraryLocation.kt` | The one place that decides where the library lives: `Documents/PenLab` with the **All files access** permission, otherwise the app's private `files/library`. |
| `LibraryMigration.kt` | Moves notebooks from private storage to `Documents/PenLab` safely (copy, verify, then rename into place; never overwrite). |
| `TrashLogic.kt`, `TrashGuard.kt` | Restore rules, and the only code allowed to delete notebook files for good (refuses anything outside `.trash/`, never follows symlinks). |
| `PdfExporter.kt` | Writes a notebook as a PDF with vector ink and real page sizes. |
| `IncomingPdf.kt` | Decides which PDF another app handed to PenLab ("Open with", "Share"). |
| `NotebookTurn.kt`, `PageTurn.kt`, `CoverMaker.kt` | Portrait and landscape turning (`PageTurn.kt` holds the rules and their reasons: each page fitted on its own page, exact turn back); library cover images. |
| `RequestList.kt` | The Bug / idea list (`requests.md`) and the share text. |

A notebook folder holds, among other things: `notebook.properties` (title, folder, kind, page count, layers, ...), the strokes file, `notebook.history` (undo), `search.txt` (handwriting index), `images/`, and `document.pdf` for PDF notebooks. The strokes file and a few other formats keep legacy names (`notebook.graphite`, magic bytes `GRPH`) for compatibility with existing notebooks. The page file is plain bytes (older files were gzip-compressed; both still read), currently format version 5, and every older version still reads. The exact layouts are in [Storage](storage.md).

**Saving.** All saves go through one shared background thread (`PageStore.SAVE_THREAD`) using `AtomicFile`: the new file is written beside the old and swapped in only when complete. A file that cannot be read is renamed `*.unreadable-<time>` and never overwritten. The pen ignores input until a notebook has finished loading (`InkCanvasView.awaitingLoad`), so a load can never wipe fresh ink.

### `search/`: handwriting search

`HandwritingIndex` reads each notebook's lines with Google's on-device ML Kit Digital Ink model (English; downloaded once, about 20 MB). `LineFinder` first groups strokes into lines of writing. The result is stored in `search.txt` and re-read only for lines whose signature changed. `LibrarySearch` searches all notebooks from the library and reads unread ones in the background.

### `projector/`: Present and Projector view

`ProjectorController` watches for a presentation display, offers Projector view once per connection and shows a `ProjectorPresentation` window on it. The canvas publishes immutable snapshots to the projector's own render thread (`ProjectorSurface`). `ProjectorLogic.kt` holds the testable parts (fitting the view to the projector's shape, when to make the offer). Present mode itself (hiding all but the page) is `ui/PresentMode.kt`.

### `plugins/`: built-in and external plugins

- `PluginRegistry.kt` is the single place every call into a plugin goes through, with crash isolation: anything a plugin throws switches that plugin off for the session and shows one message.
- `BuiltInPlugins.kt` lists the plugins compiled into the app by hand. Today that is only PDF (`plugins/pdf/PdfPlugin.kt`: the PDF importer and exporter, written against the plugin API to prove it).
- `plugins/external/` is the bridge to plugin **apps**: `ExternalPluginManager` finds them (intent action `dev.penlab.PLUGIN`), `PluginConsent` holds the on/off and consent choices, `ExternalManifest` parses a plugin's manifest, `PluginTransport` binds its service, and `ResultMapper` turns its answer into page items and strokes.
- `plugins/host/` is what plugin apps can call back into (media hosting).
- `PluginConvert.kt`, `PluginStrokes.kt` and `PluginItemMaterialiser.kt` convert between page objects and the API's plain data (page units versus millimetres).

The contracts are in the [plugin developer guide](../plugins/index.md): the [data model](../plugins/data-model.md) and the [bridge](../plugins/bridge.md).

### `update/`

`Updates.kt` checks GitHub's latest release (one anonymous request, only when the user taps **Check for updates**), compares versions the semantic-versioning way, downloads the APK into `cache/apks` and hands it to Android's installer through a `FileProvider`. The same path installs a plugin APK picked from a file.

### `ui/`: screens, toolbar and theme

| Area | Files |
|---|---|
| Library | `LibraryScreen.kt`, `LibraryCards.kt`, `LibraryLogic.kt`, `LibrarySort.kt`, `NewNotebookDialog.kt`, `TrashDialog.kt`, `TrashText.kt`, `Covers.kt` |
| Notebook chrome | `CanvasTopChrome.kt` (file pill, page-config pill, popovers), `PagesPanel.kt`, `ViewReadout.kt`, `PresentMode.kt`, `SearchUi.kt`, `MediaPill.kt` |
| Toolbar | `ToolDock.kt` (rail, bar, wheel, floating, the drag-to-a-ball behaviour), `ToolPanels.kt` (pen, eraser, paper, layers and selection panels), `ToolbarConfig.kt`, `ToolSettings.kt`, `WheelGeometry.kt`, `ColorWheel.kt`, `MarkerWheel.kt`, `InkToolbar.kt` |
| Settings and first run | `SettingsSheet.kt`, `ViewSettings.kt`, `FirstLaunchSheet.kt`, `RequestDialog.kt` |
| Export and PDF | `ExportLookDialog.kt`, `PdfCropDialog.kt`, `PdfCropGeometry.kt` |
| Building blocks | `components/` (`ChromeComponents.kt`, `MenuAndDialogComponents.kt`), `Icons.kt`, `Motion.kt` |
| Theme | `theme/`: `Color.kt` (three layers: primitives, Material scheme, PenLab tokens; two looks, Blueprint and Copper), `Type.kt` (Bricolage Grotesque for titles, system face for body), `Shape.kt`, `Spacing.kt`, `FolderPalette.kt`, `Theme.kt` |

Conventions that are worth knowing before you change UI:

- Animated values are read in the draw phase (`graphicsLayer`), so an animation frame never re-runs a composition.
- Fingers on the toolbar are ignored while the pen is writing and briefly after (`ignorePalm`).
- Almost every action can be undone, so confirmation dialogs are kept for things that cannot be, such as permanent deletion.
- Screen decisions that can be pure functions are written as pure functions with a unit test next to them.

## Tests

Unit tests live in `app/src/test/kotlin/dev/penlab/app/` (one folder per package above), plus tests for the plugin API and SDK in their own modules. They run on the JVM with no device. The instrumented release QA suite is in `app/src/androidTest` and runs with `tools/qa.sh` (see [Automated release QA](qa.md)). The `tools/qa/` folder has helper scripts for checking a build on a real tablet over `adb`.

## Where to read next

The detailed reference for each area:

- [Architecture](architecture.md): modules, packages, main flows, threads, lifecycle
- [Ink engine and canvas](ink-and-canvas.md): `InkCanvasView` and everything it draws and handles
- [Storage](storage.md): files on disk and their formats
- [PDF, export, Present and Projector](pdf.md)
- [UI and theme](ui.md): Compose structure, tokens, shared components
- [Handwriting search](search.md)
- [Testing](testing.md) and [Contributing](contributing.md)

Also:

- [Building and releasing](building.md)
- The [tablet emulator](emulator.md): a Tab S9-sized Android emulator on the laptop for screenshots
- The [plugin developer guide](../plugins/index.md) for the plugin contracts
- [`DESIGN.md`](https://github.com/penlab-app/penlab/blob/main/DESIGN.md) for UI rules and the reasons behind them
