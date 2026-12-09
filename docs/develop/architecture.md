# Architecture

The big picture: modules, packages and how they depend on each other, the main flows from pen to disk, which thread does what, and what happens when the app stops.

All paths are relative to the repository root. Kotlin sources of the app are in `app/src/main/kotlin/dev/penlab/app/`; this page writes them as `ink/...`, `notes/...` and so on. For a shorter tour first, read the [overview](index.md).

## Modules

```text
settings.gradle.kts:  :app   :plugin-api   :plugin-sdk   :sample-plugin

  :app  ──────────────►  :plugin-api   plain data types and interfaces (dev.penlab.plugin):
   │                                     Plugin, Capability, Selection, ImportedNotebook ...
   └───────────────────►  :plugin-sdk   AIDL, JSON wire format, service base class (dev.penlab.sdk)
                              ▲
  :sample-plugin ─────────────┘         a complete example plugin app (applicationId dev.penlab.sample)
```

| Module | Namespace | Notes |
|---|---|---|
| `:app` | `dev.penlab.app` | The app. `minSdk` 30, `compileSdk` and `targetSdk` 36. Depends on `:plugin-api` and `:plugin-sdk`. |
| `:plugin-api` | `dev.penlab.plugin` | Android library with no PenLab code. Files: `Plugin.kt`, `Capabilities.kt`, `Data.kt`. The built-in PDF plugin is written against it. |
| `:plugin-sdk` | `dev.penlab.sdk` | What a plugin **app** and PenLab share: `IPenLabPlugin.aidl`, `IPenLabHost.aidl`, `Wire.kt`, `PenLabPluginService.kt`, `StrokesBinary.kt`. |
| `:sample-plugin` | `dev.penlab.sample` | Depends only on `:plugin-sdk`. |

Everything plugin-related (manifest, capabilities, bridge, host code under `app/.../plugins/`) is documented in [the plugin docs](../plugins/index.md). This reference mentions plugins only where the app's own code calls into them.

Third-party libraries in `app` (from `gradle/libs.versions.toml`): Jetpack Ink 1.1.0-alpha13 (`androidx.ink:*`; 1.1 fixes artifacts in finished strokes on some devices), `androidx.input:input-motionprediction`, ML Kit Digital Ink (`com.google.mlkit:digital-ink-recognition`), Compose with Material 3, Phosphor icons (`com.adamglin:phosphor-icon`).

## Packages of the app and how they depend on each other

Counted from the `import` lines:

```text
                              MainActivity.kt
        (the glue: owns the open notebook, library state, settings,
         export / import, updates, plugin hosting)
                 │
                 ├──► ui/  ──► ui/components/ ──► ui/theme/
                 │     │
                 │     ├──► search/ ─┐
                 │     ├──► notes/ ──┤
                 │     └──► ink/ ◄───┤
                 │                   │
                 ├──► plugins/ ──────┤   (also depends on :plugin-api and :plugin-sdk)
                 ├──► search/ ───────┤
                 ├──► notes/ ────────┤
                 ├──► projector/ ──► ink/
                 └──► update/        (depends on nothing in the app)

  ink/ ──► projector/   (the canvas publishes snapshots to a projector sink)
  notes/, search/, plugins/, projector/, ui/ ──► ink/
  search/, plugins/, ui/ ──► notes/
```

In words:

- **`ink/`** is the core. It depends on nothing else in the app, except `projector/` (the canvas hands snapshots to a projector sink). It holds the drawing surface, the stroke model, history and the page file format.
- **`notes/`** (library on disk, trash, PDF export, cover images) depends on `ink/` for the page store and stroke types.
- **`search/`** depends on `ink/` (strokes, page layout) and `notes/` (where each notebook's `search.txt` is).
- **`projector/`** depends on `ink/` for stroke and item types.
- **`plugins/`** depends on `:plugin-api` / `:plugin-sdk`, and on `ink/` and `notes/` to turn plugin results into strokes, items and notebooks.
- **`ui/`** depends on `ink/`, `notes/`, `search/` and (once) `plugins/external`. `ui/components/` and `ui/theme/` sit below the screens.
- **`update/`** depends on nothing in the app.
- **`MainActivity.kt`** depends on all of them.

Rule of thumb when you add code: logic goes in `ink/`, `notes/` or `search/` as plain Kotlin where possible; composables go in `ui/`; wiring goes in `MainActivity.kt`.

## Main flows

### 1. Pen down to stroke on screen to disk

```text
pen touches glass
  │
  ▼  InkCanvasView.onTouchEvent (UI thread)
  │    - palm / finger rules, tool checks (see Ink engine page)
  │    - pen: startStroke() → InProgressStrokesView.startStroke(event, pointerId, brush, screenToPage, …)
  │      each MOVE:  trackForShape()  (records points for hold-to-snap)
  │                  MotionEventPredictor.predict()
  │                  InProgressStrokesView.addToStroke(event, …, predicted)
  │
  ▼  Jetpack Ink draws the live stroke straight to the front buffer   ← the low-latency path
  │
pen lifts: ACTION_UP → InProgressStrokesView.finishStroke()
  │
  ▼  Ink hands back the finished Stroke → onStrokesFinished listener
  │    store(drawn, pending) → InkStroke.from(...)         (points copied to plain arrays)
  │    addToPage() → history.add(stroke)                   (StrokeHistory, one undo step)
  │        └─ StrokeHistory.Listener → StrokeChunkCache.onInserted(...)   (only that chunk is re-recorded)
  │    pageChanged() → onHistoryChanged() → MainActivity.scheduleSave()
  │    the live stroke is removed from the top layer only after the bottom layer has it
  │
  ▼  scheduleSave(): dirty = true; post save() after AUTOSAVE_DELAY_MS (400 ms)
  │
  ▼  save() (UI thread, cheap): canvas.snapshot()  = references to strokes + items + view matrix
  │                             + the newest 100 undo steps
  │    PageStore.save(snapshot) → SAVE_THREAD (thread "penlab-save")
  │
  ▼  saveNow(): AtomicFile.startWrite → PageFile.write → finishWrite
                then the undo history file, with the same pattern
  after the page: reindex(notebook) → HandwritingIndex.update(...)      (search, background)
                  notes.write(info) on the io executor                  (notebook.properties)
```

Things to notice:

- The stroke is *committed* to the bottom layer before it leaves the top layer, so it never disappears for a frame.
- Saving copies references, not data. Strokes are immutable, so the save thread can read them while the user keeps writing.
- `scheduleSave()` ignores changes until the notebook has finished loading (`OpenNotebook.loaded`), and `save()` writes nothing if neither the content nor the view changed.

### 2. Open a notebook

```text
tap a card
  │
  ▼  MainActivity.openNotebook(info, jumpTo)
  │    - if another notebook is open: save(), saveCover(), close its PdfBackground and search index
  │    - tabs list updated (last 3 ids, SharedPreferences "tabs")
  │    - PageLayout.paged(...)         for A4 notebooks, null for endless canvases
  │    - PdfBackground(document.pdf)   only for PDF notebooks
  │    - InkCanvasView(context, darkPage, pageLayout, pdf, imagesDir)   a fresh canvas per notebook
  │    - apply settings: zoom/rotation locks, shape snapping, pressure, eraser scaling,
  │      fingerDrawEnabled { viewSettings.drawWithFinger }, pageStyle, rulingMm, layers
  │    - OpenNotebook(info, canvas, pageStore, pdf, HandwritingIndex(search.txt))
  │    - canvas.awaitingLoad = true    ← the pen draws nothing until the load callback runs
  │
  ▼  PageStore.load { page -> ... }    on SAVE_THREAD (so it waits behind any queued save)
  │    PageFile.read → HistoryFile.read (kept only if its stroke count matches) → toLoadedPage()
  │    posts the result to the UI thread
  │
  ▼  UI thread: canvas.awaitingLoad = false; canvas.load(page)
  │    history.load(strokes) (not undoable) → restoreSteps(undo, redo) → items → view matrix
  │    fit the page if there is no saved view; warmMeshes() builds drawable strokes in the background
  │    notebook.loaded = true; reindex(notebook)
```

No Activity recreation happens on rotation: `AndroidManifest.xml` lists the configuration changes (`orientation|screenSize|...`) in `android:configChanges`, and `InkCanvasView.onSizeChanged` re-fits the view (see [Ink engine](ink-and-canvas.md)).

### 3. Library load

```text
onCreate  →  io.execute { notebooks.migrateSinglePage(); refreshLibrary() }
refreshLibrary() (io thread):
   notebooks.list()          every folder in the library not starting with "." → readInfo() → sorted by modified
   notebooks.folders()       folders.txt ∪ folders used by notebooks ∪ all parents
   notebooks.folderColors()  folder-colors.txt
   main.post { library = list; libraryLoaded = true; folders = ...; folderColors = ...; backfillCovers() }
backfillCovers(): a low-priority thread draws missing cover.jpg / cover-dark.jpg, newest first.
LibraryScreen reads `library` (Compose state). Sorting and the Continue strip are pure functions in ui/LibrarySort.kt and ui/LibraryLogic.kt.
```

`onResume` calls `checkStorage()`, which re-reads the **All files access** permission; when the library moves to `Documents/PenLab`, `LibraryMigration` moves the private notebooks there (see [Storage](storage.md)).

### 4. Import a PDF

```text
Library › Import › Import PDF files   (OpenMultipleDocuments)       or  "Open with" / "Share" → handleIncomingPdf
  │
  ▼  MainActivity.importPdfs → importFile(uri, name, folder)   (io thread)
  │    mimeOf(fileName, contentResolver.getType(uri))
  │    candidates = plugins.importersFor(mime, fileName).ifEmpty { plugins.builtInImporters() }
  │    each candidate: ImportSource(fileName, mime, open(), workDir, title) → importer.import(source)
  │
  ▼  PdfPlugin.PdfImporter.import (plugins/pdf/PdfPlugin.kt)
  │    copies the file into a work folder, PdfBackground.inspect() → (pageCount, widthMm, heightMm)
  │    returns ImportedNotebook(title, widthMm, heightMm, pages = [ImportedPage(backgroundPdfPage = i)...], pdf)
  │
  ▼  NotebookStore.createFromImport(imported, folder)
  │    new id (UUID) folder; PDF moved/copied to document.pdf; notebook.properties written with
  │    pdfPages = [0,1,2,...]; writeCover() draws the first page
  │
  ▼  refreshLibrary(); the new notebook shows in the library (or opens, for "Open with")
```

Details are in [PDF, export, Present and Projector](pdf.md).

### 5. Export a PDF

```text
⋮ › Export PDF / Share           MainActivity.startExport(info, share)
  │   save()                      the open notebook is flushed first
  │   dark-paper notebook? → ExportLookDialog asks "Light paper" or "Dark page"
  ▼
buildExport → renderPdf:
   open notebook:  canvas.snapshot()   (strokes, style, items)        else  pageStore.load { ... }
   strokes on hidden layers are filtered out
   io.execute: plugins.exporter("application/pdf") → PdfPlugin.PdfWriter.export(AppExportSource, out)
               → PdfExporter.export(...)   android.graphics.pdf.PdfDocument, ink as vector
   file in cacheDir/exports/<title>.pdf
   share == true  → Android share sheet (FileProvider)
   share == false → CreateDocument("application/pdf") save picker → copy
```

### 6. Search indexing

```text
after every edited save()       reindex(notebook) → HandwritingIndex.update(strokes, layout, unitsPerMm)
                                  LineFinder.find()  groups strokes into lines     (main thread, ms)
                                  worker "penlab-search": reads only lines whose signature changed with ML Kit
                                  writes search.txt
library on screen               LibrarySearch.catchUp(): reads notebooks whose search.txt is older than their last save
typing in a search box          HandwritingIndex.search(query) / LibrarySearch.search(query, notebooks)
```

See [Handwriting search](search.md).

## Threading model

| Thread | Who | What it does |
|---|---|---|
| **UI (main) thread** | Android | Compose, all touch handling, `InkCanvasView.onDraw` of the bottom layer, the eraser's hit test, selection, `snapshot()`. |
| **RenderThread** | Android | Replays the recorded `RenderNode`s (one per stroke chunk) and draws bitmaps. |
| **Jetpack Ink front buffer** | `InProgressStrokesView` | Draws the live stroke straight to the screen, bypassing the frame queue. |
| `penlab-save` | `PageStore.SAVE_THREAD` | **One** shared thread for every `PageStore`: loading and saving pages and undo history, strictly in order. Minimum priority. |
| `io` (unnamed single thread) | `MainActivity.io` | Library listing, notebook metadata writes, imports, folder operations, cover writing. |
| `penlab-meshes` | `StrokeMeshes` | Builds drawable Ink strokes ahead of scrolling. |
| `penlab-pages`, `penlab-tiles` | `PageRasters`, `TileRasters` | Renders page / tile pictures when zoomed out. |
| `penlab-pdf`, `penlab-pdf-previews` | `PdfBackground` | The one thread `PdfRenderer` may use, and a second one that makes small previews of every page. |
| `penlab-pdf-crop` | `PdfCropDialog` | Rendering for the "Add from PDF" crop. |
| `penlab-thumbs` | `InkCanvasView` | Page thumbnails for the Pages tab. |
| `penlab-search`, `penlab-mlkit` | `HandwritingIndex` | Reading handwriting lines; ML Kit gets its own thread so the two never deadlock. |
| `penlab-library-search`, `penlab-library-read` | `LibrarySearch` | Searching the cached indexes; reading unread notebooks. |
| `penlab-covers`, `penlab-fill` | `MainActivity`, `InkCanvasView` | Backfilling covers; computing a region fill. |
| `PenLabProjector` | `ProjectorSurfaceView` | A `HandlerThread` with its own `Choreographer`: the projector's frames never wait for the UI thread. |
| `penlab-plugin` | plugin transport | Calls into plugin apps. See the plugin docs. |

Rules that follow from this:

- **Nothing on the draw or pen path may block on disk, the network, a plugin or a lock the background threads hold.** See [Ink engine and canvas](ink-and-canvas.md).
- Data crosses threads as **immutable values**: `InkStroke`, `PageItem`, `PageSnapshot`, `ProjectorSnapshot`.
- Results come back with `main.post { ... }` (a `Handler` on the main looper) or Compose state.

## Lifecycle

- **Autosave.** A change calls `scheduleSave()`; the page is written `AUTOSAVE_DELAY_MS` (400 ms) after the last change, so a burst of writing is one save. (Some KDoc in `MainActivity.kt` still says "one second"; the constant is 400.)
- **`onStop()`** calls `save()` at once (home, another app, screen off), then stops the projector and unregisters the package receiver. It writes only if the notebook changed or its view moved.
- **Closing a notebook, switching notebooks, opening another one** each call `save()` and `saveCover()` first, then close the PDF renderer and the search index. `openNotebook()` does this itself even when called without closing first.
- **Update install.** `installUpdate()` calls `save()` before it hands the APK to Android's installer, because installing stops the app.
- **Process death.** The page file is replaced atomically (`AtomicFile`), so a kill in the middle of a save leaves the last good file. What was typed after the last save (at most about 400 ms of work plus the time the save thread needed) can be lost; nothing older can. The undo history is a separate file, and is ignored (not trusted) if its stroke count does not match the page file.
- **Loading.** While a notebook is loading, the pen draws nothing (`InkCanvasView.awaitingLoad`), because `load()` replaces every stroke and ink written earlier would be wiped and never saved.
- **Rotation.** No recreation: the activity handles configuration changes, and the canvas fits or re-clamps the view in `onSizeChanged`.
- **Present and Projector view.** Projector view comes back at the next `onStart()` if it was on when the activity stopped (`ProjectorController.resumeAtStart`).

## Where to go next

- The canvas and everything it draws: [Ink engine and canvas](ink-and-canvas.md)
- Files and formats: [Storage](storage.md)
- Screens and shared components: [UI and theme](ui.md)
