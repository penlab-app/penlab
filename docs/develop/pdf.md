# PDF, export, Present and Projector view

How PenLab imports a PDF into a notebook, renders its pages under the ink, crops part of a PDF onto a page, exports a notebook as a PDF, and how Present mode and Projector view work inside.

Paths are relative to `app/src/main/kotlin/dev/penlab/app/`. The built-in PDF import and export run through the plugin registry; how plugins work is in [the plugin docs](../plugins/index.md), here we only describe what the PDF plugin does.

## Import

### What an imported PDF becomes

A PDF becomes an **A4-style paged notebook** (`NotebookKind.A4`) with:

- one notebook page per PDF page, at the PDF's own size (millimetres, taken from the **first** page: `PdfBackground.inspect(file)` returns `Triple(pageCount, widthMm, heightMm)`, converting points with `* 25.4 / 72`);
- `document.pdf` in the notebook folder: the original file, moved or copied in by `NotebookStore.createFromImport`;
- `pdfPages` in `notebook.properties`: for each notebook page, the PDF page under it. Right after import it is `0,1,2,...`. `-1` means "plain paper", which is what a page added later gets. The same list lives at runtime in `PageLayout.backgrounds` (`backgroundOf(page)`) and in `NotebookInfo.pdfPages`;
- no strokes file until you write.

```text
PdfPlugin.PdfImporter.import(source)           plugins/pdf/PdfPlugin.kt
   copy the stream to <work dir>/<uuid>.pdf
   PdfBackground.inspect(pdf)  → pages, widthMm, heightMm       (null = not a readable PDF → failed import)
   ImportedNotebook(title, widthMm, heightMm, List(pages) { ImportedPage(backgroundPdfPage = it) }, pdf)
        │
NotebookStore.createFromImport(imported, folder)               notes/NotebookStore.kt
   new UUID folder · move pdf → document.pdf (rename, else copy; on IO error the half-made folder is deleted)
   NotebookInfo(... A4, PageStyle.BLANK, pageCount, ..., pageWidthMm, pageHeightMm, pdfPages ...)
   write notebook.properties; (items/strokes only if the importer supplied some)
        │
MainActivity.importFile → writeCover(info)    the card never shows blank
```

Helpers `importedHasPdfBackground` and `resolveImportedPdfPages` (`notes/NotebookTurn.kt`) make sure a PDF file with no page that uses it is not flagged as a PDF notebook (an importer's non-PDF result keeps `pdfPages` empty).

### Entry points

| Entry | Code |
|---|---|
| Library **Import › Import PDF files** | `OpenMultipleDocuments` launcher in `MainActivity` → `importPdfs(uris, folder)`; each file → `importFile(uri, name, folder, tried)`; failures become `importFailureMessage` (`ui/LibraryLogic.kt`). |
| **Import folder** | `OpenDocumentTree` → `importFolder`; every readable file inside, sub-folders included. |
| "Open with" and "Share" | Manifest intent filters for `application/pdf` (`ACTION_VIEW`, `ACTION_SEND`) → `handleIncomingPdf(intent)`. `notes/IncomingPdf.pick(...)` returns the Uri only for a PDF that was not handled yet and did not come back from history; the intent is consumed (`handledExtra`, data and stream stripped) so rotating never imports twice. |
| Welcome sheet and empty library | Their **Import PDF** buttons call the same `onImportPdf`. |

`importFile` picks importers by MIME type or file extension from the plugin registry, falling back to `plugins.builtInImporters()` for a file nobody claims (never to a plugin app). `IncomingPdf.fileName` keeps a `.pdf` extension because the importer decides the type by extension.

### Rendering under the ink: `PdfBackground`

`ink/PdfBackground.kt` draws PDF pages as bitmaps for the canvas to put under the ink. Android's `PdfRenderer` allows **one page at a time from one thread**, so:

```text
canvas (UI thread)                     PdfBackground
  bitmapFor(pdfPage, wantedWidth, mayRender)
     lookingAt = pdfPage
     have  = cache.get(pdfPage)                 sharp pictures, LruCache = 1/3 of the heap
     shown = have ?: previews.get(pdfPage)      512 px RGB_565 previews of EVERY page, LruCache = 1/8 heap
     if (mayRender || shown == null) and the picture is < 80% of the wanted bucket width:
         render(pdfPage, bucket(width))  ───►  thread "penlab-pdf"  (single thread, owns renderer)
     return shown                                                  │ PdfRenderer.openPage → Bitmap (white) → render → prepareToDraw()
  onReady() ◄──────────────────────────────────────────────────────┘ main.post { cache.put; onReady() }
  prefetch(pdfPage, width)         pages just above/below the screen, when the view is still
  renderNow(pdfPage, width)        blocks on the PDF thread, OFF the main thread only (page pictures for plugins)

thread "penlab-pdf-previews": its own PdfRenderer; makes the 512 px preview of every page,
   nearest to `lookingAt` first, so scrolling always has something to show
```

- **Width buckets**: requested widths are rounded up to steps of 512 px, from 512 to 4096 (`bucket()`), so small zoom changes do not re-render.
- **Only when still**: `FinishedStrokesView.drawPages` passes `mayRender = (now - lastPanZoomTime >= PAN_ZOOM_SETTLE_MS)`; while fingers move, the preview shows, and a delayed invalidate asks for the sharper picture once still.
- Pages are painted white first (`eraseColor(WHITE)`): PDFs assume white paper. **PDF pages stay white on a dark theme** and ink on them keeps its true colour: `InkCanvasView.isLightPage(page)` is true when a PDF is present and the page has a background; `strokeBrushes`, `screenVersion`, `itemTextColor` and the projector use it to skip the dark-page inversion. A notebook made from a PDF also forces the canvas to light paper (`resolveCanvasDarkPage(mode, isPdfNotebook)`).
- `close()` shuts down the thread, closes the renderer and file descriptor and evicts both caches. `MainActivity` closes it whenever the notebook closes or another opens.
- `InkCanvasView.pdfPageReady()` (the `onReady` callback) invalidates the thumbnails that were drawn without their picture, the finished view and the projector.

Page thumbnails (`InkCanvasView.pageThumbnail`) use the same pictures, drawn on thread `penlab-thumbs`.

### Pages added to a PDF notebook

Inserting a page (`InkCanvasView.insertPage`) adds `-1` at that position in `backgrounds`; deleting removes the entry; both are one grouped undo step recorded as a `HistoryStates.PAGES` state (`SavedPages(count, bookmarks, backgrounds)`). `NotebookInfo.pdfPages` is kept in step by `syncNotebookMetadata`.

## Adding part of a PDF to a page ("Add from PDF")

`ui/PdfCropDialog.kt` (UI) and `ui/PdfCropGeometry.kt` (pure geometry), opened from **More › Insert › PDF** (`pickPdfFromCanvas` → `pdfCropRequest`).

- `PdfCropSession` (private class) owns **its own single thread** (`penlab-pdf-crop`), a **temporary copy** of the PDF in the cache dir (`pdf-crop-<uuid>.pdf`, deleted on `close()`), and a `PdfRenderer`. All `openPage` calls are serialized on that executor.
- Thumbnails of every page: 180 px wide, `LruCache` 16 MB. The page being cropped: 1280 px wide, `LruCache` 24 MB.
- The crop box is a `NormalizedCropRect` (0..1 of the page; `MIN_SPAN = 0.06`, `DEFAULT`, `FULL`, `fromDrag`).
- **Place on canvas** → `renderCroppedPng`: `computeHighResCropBounds(pageWidthPt, pageHeightPt, crop, targetLongSidePx = 2000, maxRenderDimPx = 3600)` picks a render scale so the crop's long side is about 2000 px without the full page exceeding 3600 px; the page is rendered with a translate/scale matrix so only the crop area is drawn, and saved as `images/pdf-crop-<uuid>.png`.
- The result is added with `InkCanvasView.addImage(fileName, adaptToDarkPaper)`: an `ImageItem` whose `isInk` flag is the **Adapt to dark paper** chip (shown only on dark paper), so on a dark page the picture is drawn through the lightness-inverting colour filter.
- Errors come from the session: "Permission denied to read this PDF.", "Could not open this PDF.", "Could not render this page preview.", "Could not crop this PDF page."

## Export

Entry: `MainActivity.startExport(info, share)` → (dark notebook: `ExportLookDialog`) → `buildExport(info, dark, share)` → `renderPdf(info, file, dark)`.

```text
renderPdf
  open notebook:   snapshot = canvas.snapshot()                       strokes (minus hidden layers), pageStyle, items
  closed notebook: notebooks.pageStore(info).load { page -> ... }     same, from disk (hidden layers from info.hiddenLayers)
  io.execute:
     exporter = plugins.exporter("application/pdf")                    the built-in PdfPlugin.PdfWriter
     source   = AppExportSource(info, strokes, items, pageStyle, pdfFile, imagesDir, dark, unitsPerMm)
     file.outputStream().use { out -> plugins.guardedBlocking(exporter.plugin) { exporter.capability.export(source, out) } }
     written && file.length() > 0 → ok
  file = cacheDir/exports/<title with / \ : * ? " < > | → _>.pdf
```

Then `share == true` opens the Android share sheet with a `FileProvider` Uri (`sharePdf`); otherwise the **save picker** (`CreateDocument("application/pdf")`, suggested name `<title>.pdf`) lets the user pick a place, and `saveExport` copies the cache file there. The picker is Android's own, which is why Drive appears in it.

### `PdfExporter` (`notes/PdfExporter.kt`)

Writes with `android.graphics.pdf.PdfDocument`. `PdfPlugin.PdfWriter` needs the app's own `AppExportSource` (exact brushes), not the plain copies other plugins get.

- **Pages** (`writePages`, A4 notebooks and PDF notebooks): the page size in points is `pageWidth * pointsPerUnit` with `POINTS_PER_MM = 72 / 25.4` and `PageLayout.UNITS_PER_MM`, so the PDF prints at the size it was written. For each page:
    1. fill the page with the paper colour (white, or the dark page colour if `dark`);
    2. if the page has a PDF background (`layout.backgroundOf(i) >= 0`): render that PDF page to a bitmap at **200 dpi** (`SLIDE_DPI`, `RENDER_MODE_FOR_PRINT`, white background) and draw it stretched to the page. Android can only draw PDF pages as pictures, so imported PDF pages are bitmaps in the export. Otherwise draw the ruling with `PageBackground.draw` (same code as the screen) at `info.rulingMm`;
    3. under a matrix that translates by `-top` and scales to points: **items first** (photos, text boxes, fills; `ItemPainter`, with text colours mapped for dark export), then the strokes whose middle is on this page, **in page order** (highlighters are already under the ink because of their position in the list).
- **Ink stays vector.** Strokes are drawn with `CanvasStrokeRenderer.draw(canvas, stroke, matrix)` on the PDF canvas. Strokes the screen has not built are built for the export on up to 4 cores in batches of `BATCH = 1500` (`prebuild`), then released, so a huge notebook never holds all its meshes at once; strokes already built by the open notebook are reused (`StrokeMeshes.ifBuilt`).
- **Endless canvas** (`writeCanvas`): one page just big enough for every stroke with a `40` unit margin, scaled so its long side is at most 2000 points.
- **Dark export** (`dark = true`): ink colours go through `InkColors.onScreen(paper, true)` and the page uses `InkColors.pageOnScreen(true)`. Without it, ink is in its **paper colour**, the colour it has on white paper. PDF notebooks always export light (`startExport` skips the question when `pdfPages` is not empty or the app is on light paper).
- Strokes on **hidden layers** are filtered out *before* the exporter runs (in `renderPdf`), so they never reach the PDF.
- Timings are logged under `PenLabPerf` (`export: pages ... ms (PDF pictures ..., ink ...), writing ...`).

## Present mode

Present mode is for a projector or screen that **mirrors** the tablet: nothing but the page and the ink is on screen.

The rules are a pure data class, `ScreenChrome` in `ui/PresentMode.kt`, built from three switches plus whether the toolbar is the corner wheel:

```kotlin
data class ScreenChrome(val fullScreen: Boolean = false, val present: Boolean = false,
                        val toolsPeeking: Boolean = false, val wheelDocked: Boolean = false) {
  val topBar get() = !fullScreen && !present
  val mediaPill get() = !present
  val toolbar get() = !present || toolsPeeking
  val messages get() = !present
  val selectionUi get() = !present
  val systemBarsHidden get() = fullScreen || present || (wheelDocked && toolbar)
  val keepScreenOn get() = present
  val backLeavesPresent get() = present
  ...
}
```

`ScreenChromeTest` pins these down. In `MainActivity.NoteScreen`:

- `enterPresent()` closes overlays, sets `present = true`, shows a short hint (`PRESENT_HINT_MESSAGE`, `PRESENT_HINT_MS`).
- `DisposableEffect(present)`: sets `canvas.presenting` (hides the selection box and handles, stops new selections, lets the first page start at the very top: `topClearancePx(presenting, density)` returns 0), **keeps the current view** in a `ViewMemory`, clears the toolbar side insets, and calls `canvas.fitToWidth()` so the page fills the screen. Leaving restores the insets and `viewBeforePresent.take()?.let(canvas::restoreView)`.
- `FLAG_KEEP_SCREEN_ON` is set while presenting (or while Projector view is on).
- The corner pill has two buttons: show/hide the pen tools (`toolsPeeking`) and exit.
- **Back peels layers** (`backAction(overlayOpen, present, fullScreen, selection)` in `ui/PresentMode.kt`): overlays → selection → Present → full screen → leave the notebook.

## Projector view

For a **second display** (cable or wireless) that Android lists as a *presentation display*. The tablet keeps its normal interface; the projector shows only the page.

```text
ProjectorController (projector/ProjectorController.kt)         one per activity: start()/stop() follow onStart/onStop
   DisplayManager.getDisplays(DISPLAY_CATEGORY_PRESENTATION) → available / offerPending
   "Projector connected · Show only the page" snackbar once per connection (shouldOfferProjector)
   begin(): ProjectorPresentation(activity, display).show()  → Presentation window with one ProjectorSurfaceView
   attach(canvas) / detach(canvas): follows whichever notebook is open (closing it leaves an empty background)

InkCanvasView (UI thread)                                        ProjectorSurfaceView (projector/ProjectorSurface.kt)
   projectorSink = surfaceView                                     HandlerThread "PenLabProjector" + its own Choreographer
   requestProjectorPublish()  (coalesced to one per frame)          draws each new snapshot as soon as it arrives
   publishProjector():
      fit the tablet's visible rect to the projector's aspect       ProjectorLogic.fitToAspect — widens or heightens, NEVER crops
      pageToProjector = rectToRect(...) × pageToScreen
      build ProjectorSnapshot (immutable): matrix, pages, committed strokes, items, live points, ...
      sink.onSnapshot(snapshot) ─────────────────────────────────► draws: desk, pages/PDF bitmaps, ruling, items, ink
```

- **Immutable hand-off.** `ProjectorSnapshot` holds only primitives, never-mutated arrays and lists, and immutable `InkStroke` / `PageItem` objects, so the render thread reads it with no locks. `sceneVersion` is bumped when static content changes.
- **Ink on the projector is drawn as round polylines** (`ProjectorInk(ink, color, size, highlighter)`; one `android.graphics.Path` per stroke cached in an `IdentityHashMap`), not with Ink's renderer, which draws nothing on that surface. So projected ink has the stroke's size and colour but not its pressure shape. Highlighters come first in the list so they sit under the ink.
- **Projector paper.** The projector has its own paper look (`ProjectorPaper`: Same as tablet / Light / Dark, stored in `ViewSettings`, set on the canvas as `projectorPaper`). `InkCanvasView.projectorDark` (`projectorIsDark(setting, darkPage)`) is the one value every projector colour comes from: desk, paper, edge, `ProjectorSnapshot.darkPage`, stroke and item colours (`projectorInkColor`, from the stored paper colour; a PDF page stays light), the live and pending lines (`LiveStrokeMirror` keeps the stroke's paper colour and whether it is on a PDF page) and the moving selection. When the setting or the tablet's paper changes, `projectorLookChanged()` bumps `projectorContentVersion` (each sink rebuilds its stroke, item and page lists, which moves its `sceneVersion` so the render thread drops its cached scene) and `projectorMovingVersion`. Screen recordings (`PageCaptureService`) are sinks of the same canvas, so they follow it.
- **Live line.** While a stroke is being written, `LiveStrokeMirror` copies its points (`livePoints`) so the projector shows it as it is drawn; after pen-up the line stays as a `PendingLine` until a snapshot containing the committed stroke has been published (Ink's hand-off is delayed and batched, so fast hatching would otherwise lose its last strokes for a moment).
- **Static scene cache.** `StaticCacheTracker` (`projector/ProjectorLogic.kt`) decides per frame between `DIRECT`, `USE_CACHE` and `REBUILD_CACHE` for the committed scene while a stroke is live, so frames stay cheap on dense pages. `maxCacheDimensionOk` guards against degenerate or huge surfaces (4096).
- **Lifecycle.** The projector window is dismissed in `ProjectorController.stop()` and comes back at the next `start()` if it was on. If the display goes away, `onWindowGone` ends it quietly; a display plugged in later is offered again. Toggling is `ProjectorController.toggle()` from the **⋮** menu (`FileOptionsPopover(projectorActive = ...)`; `null` hides the entry when no display is connected).
- **Layer and PDF rules apply**: hidden layers are filtered, PDF pages come from `PdfBackground.bitmapFor` (with the same "render only when still" rule), and items use the same dark-page colour mapping as the screen.
- It cannot be unit-tested (it needs a second display); `ProjectorLogic.kt` holds the parts that can (`ProjectorLogicTest`). Check changes on a real tablet with an external monitor.
