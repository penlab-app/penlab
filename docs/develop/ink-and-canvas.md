# Ink engine and canvas

How `InkCanvasView` and the `ink/` package turn pen, finger and stylus-button input into strokes on screen: input rules, the Jetpack Ink path, the caches that keep 120 Hz, view maths, the lasso, shapes, erasers, layers, items and undo.

Paths are relative to `app/src/main/kotlin/dev/penlab/app/`. Line numbers are deliberately not given, because `ink/InkCanvasView.kt` is about 5000 lines and changes often; search for the function names instead.

## What `InkCanvasView` is

```kotlin
class InkCanvasView(
  context: Context,
  darkPage: Boolean = true,
  val pageLayout: PageLayout? = null,      // pages of paper (A4 notebook), or null = one endless canvas
  private val pdf: PdfBackground? = null,  // the imported PDF's pages, for PDF notebooks
  private val imagesDir: java.io.File? = null,  // the notebook's images/ folder
) : FrameLayout(context)
```

One canvas is made **per open notebook** (`MainActivity.openNotebook`); nothing carries over between notebooks except the shared clipboard (`SharedClipboard`). Its child views, bottom to top (see the `init` block):

| Child | Class (inner) | Role |
|---|---|---|
| `finishedView` | `FinishedStrokesView` | Paper, ruling, PDF page pictures, photos/text, then every finished stroke. Drawn the normal Android way. |
| `instrumentView` | `InstrumentView` | The ruler and protractor. |
| `inProgressView` | `androidx.ink.authoring.InProgressStrokesView` | The stroke under the pen right now, drawn to the front buffer. |
| `selectionView` | `SelectionView` | Lasso path, selection box and handles, search highlight, rubber-band line. |
| `eraserCursor` | `EraserCursorView` | The circle that shows what the eraser covers. |

The view hands state out through plain callbacks (`onHistoryChanged`, `onSelectionChanged`, `onViewChanged`, `onPageTouched`, `onPasteMenu`, `onNotice`, ...) that `MainActivity.NoteScreen` assigns. Compose never reads canvas state per frame.

## Coordinate systems

- **Page coordinates** ("page units") are where a stroke sits on paper. Strokes are stored in them and never change when you pan or zoom.
- **Screen coordinates** are pixels on the tablet.
- `pageToScreen: Matrix` is the **only** thing pan, zoom and rotation change; `screenToPage` is its inverse (recomputed in `viewMoved()`).

Units (see `PageLayout` and `InkCanvasView.unitsPerMm`):

| Canvas | One page unit is | Notes |
|---|---|---|
| A4 / PDF notebook | 0.1 mm of paper (`PageLayout.UNITS_PER_MM = 10`) | A4 is 2100 x 2970 units; pages are stacked with a 12 mm gap (`gap = 12 * UNITS_PER_MM`). `pitch = pageHeight + gap`. |
| Endless canvas | one screen pixel at 100% | `unitsPerMm = xdpi / 25.4`. |

`trueSizeZoom` is the zoom at which a page shows at true paper size (`xdpi / 25.4 / UNITS_PER_MM` for notebooks, 1 for endless). The zoom readout is `pageToScreen.mapRadius(1f) / trueSizeZoom * 100`. Limits: `minZoomFor` / `maxZoomFor` in `ink/InkCanvasHelpers.kt` (`BASE_MIN_ZOOM = 0.25`, `BASE_MAX_ZOOM = 8`, scaled with `trueSizeZoom`).

Pen widths are in dp and become page units through `strokeUnitsPerDp`, so on a notebook a 0.4 mm pen is 0.4 mm on any screen.

## Input handling

Everything starts in `InkCanvasView.onTouchEvent`. It **always returns true**: if a palm lands first and the view refused that gesture, Android would also withhold the pen that joins it a moment later.

Order of work for each event (read the function for the exact flow):

1. If `awaitingLoad` is set and the event is a stylus or eraser, ignore it (the page is still loading).
2. A new `ACTION_DOWN` stops any fling.
3. **Eyedropper**: if `onColorSampled` is set, the next touch up samples a colour and nothing else happens.
4. `handleInstrumentFingers`: fingers on the ruler / protractor move and turn it.
5. `handleSelectionFinger`: a single finger on a selection moves or resizes it like the pen would; a second finger hands the gesture back to pan/zoom.
6. `tapDetector` (`FingerTapDetector`) and `prepareFingerPen` (see "Draw with finger").
7. `panZoomDetector` (`PanZoomDetector`), told whether the pen is nearby (`penNearby || fingerPenActive`).
8. The `when (event.actionMasked)` block: the **pen** (`event.isPen(index)`, i.e. `TOOL_TYPE_STYLUS` or `TOOL_TYPE_ERASER`) starts one of: erasing, a lasso gesture, a text-box tap, a fill, a ruler stroke or a normal stroke. Moves and lifts continue the same gesture.
9. After the block: fling or snap on the last finger lifting.

### Stylus versus finger

- Pen down: `startStroke`, `startErasing`, `startLasso`, ... depending on `tool` (`InkTool.Kind`: `PEN`, `HIGHLIGHTER`, `ERASER`, `LASSO`, `TEXT`, `FILL`).
- `isErasing(event, index)` is true if the eraser tool is picked, **or** the tool type is `TOOL_TYPE_ERASER`, **or** `BUTTON_STYLUS_PRIMARY` is down. Letting go of the button mid-gesture keeps erasing until the pen lifts (`erasingGesture`).
- Fingers: one finger pans, two or more pan, zoom and rotate (`PanZoomDetector`).
- A press that only closed a panel, menu or the wheel must not also leave ink: the host sets `closedSomethingAt` and the canvas checks `pressOnlyClosed(downTime, closedSomethingAt)`.

### Palm rule

```kotlin
private val penNearby: Boolean
  get() = penPointerId != INVALID_POINTER_ID ||
          (penHovering && now - lastHoverTime < HOVER_STALE_MS) ||     // 600 ms
          now - lastPenEventTime < PEN_NEARBY_GRACE_MS                  // 250 ms
```

A finger that lands while `penNearby` is treated as the writing hand's palm and ignored until it lifts (`PanZoomDetector` documents this; `panZoomDetector.cancel()` drops fingers already followed when the pen touches down). Hover events arrive in `dispatchHoverEvent`. Hover state is reset in `onWindowFocusChanged`, because a dialog is a separate window and the canvas never gets `HOVER_EXIT` when the pen leaves over one. The staleness limit (`HOVER_STALE_MS`) exists for the same reason. A `PalmRule` log line (`adb logcat -s PalmRule`) says why a finger was ignored.

### Draw with finger

`fingerDrawEnabled: () -> Boolean` is set by the host and asked at every touch, so the setting takes effect at once. When it is true and a lone finger lands with no pen near, `prepareFingerPen` sets `fingerPenActive`, and `runFingerPenCopy` re-feeds a **copy of the finger's events, relabelled as `TOOL_TYPE_STYLUS` with fixed pressure `FINGER_PEN_PRESSURE = 0.5f`**, through `onTouchEvent` again (`runningFingerPenCopy` guards recursion). So a drawing finger draws, erases and lassos exactly like the pen. A second finger or a pen landing cancels that stroke (`cancelStroke`, nothing committed) and the finger joins the pinch (`panZoomDetector.adopt`).

The default for the setting is a pure function in `ui/ViewSettings.kt`: `fingerDrawDefault(stylusSeen, userChoice)`.

### Finger taps

`FingerTapDetector` reports taps with 2 or more fingers: no pen touched during the gesture, no finger slid more than `maxMovePx`, over within `TAP_TIMEOUT_MS = 300`, and Android flagged no contact as a palm. `InkCanvasView` maps 2 → `undo()` and 3 → `redo()`. The detector and `PanZoomDetector` share one movement threshold (`FINGER_SLOP_FACTOR * touch slop`), so a touch is either a tap or a pan, never both.

Other finger taps (`trackFingerTap`): a quick tap (under `FINGER_TAP_MS = 300`, no pen near) on a photo or text box selects it (`hitTestTopItem`, `ITEM_TAP_TOLERANCE_DP = 8`) when the Text tool is not active and either the lasso is picked or fingers do not draw; on empty paper, a second quick tap within `DOUBLE_TAP_MS = 320` near the first calls `fitPage()` (fit to width on a notebook; 100% and level on an endless canvas). With a media mark on the ink, a tap can seek a recording (see the plugin docs).

## The Jetpack Ink path

The live stroke:

```kotlin
val id = inProgressView.startStroke(event, penPointerId, screenBrush, screenToPage, identity)
...
inProgressView.addToStroke(event, penPointerId, strokeId, predictedEvent)   // each ACTION_MOVE
inProgressView.finishStroke(event, penPointerId, id)                        // ACTION_UP
```

`screenToPage` is passed as the pointer-to-world transform, so the `Stroke` Ink returns is already in page coordinates. `MotionEventPredictor` (`androidx.input:input-motionprediction`) supplies a predicted event so the line reaches the tip sooner. `requestUnbufferedDispatch(event)` asks for pen samples as they arrive (up to 240 per second). `inProgressView.eagerInit()` in `init` creates the front buffer early, avoiding a first-stroke hitch.

**Two brushes per stroke.** `strokeBrushes(pageY)` returns `paperBrush` (stored; the colour the ink has on white paper) and `screenBrush` (drawn live; lightness-inverted on a dark page unless the stroke is on a white PDF page). `pendingStrokes: HashMap<InProgressStrokeId, PendingStroke>` remembers the paper brush until Ink reports the finished stroke. Brush `epsilon` (detail) follows zoom: `PEN_DETAIL_PX / pageToScreen.mapRadius(1f)`, so curves are equally smooth at any zoom.

**Commit.** `inProgressView.addFinishedStrokesListener` fires `onStrokesFinished`: each stroke goes through `store()` which builds an `InkStroke` (paper brush for dark pages, the screen version cached in `screenVersions`), then `addToPage()`, `liveMirror.committed(...)` for the projector, `pageChanged()`, and **only then** `inProgressView.removeFinishedStrokes(ids)` so the stroke never vanishes for a frame.

**Brushes** are in `ink/PenBrushes.kt`: `ballpoint = StockBrushes.marker()`, `highlighter = StockBrushes.highlighter()`, and custom pressure and fountain families built with Ink's custom-brush API (`BrushBehavior` on `NORMALIZED_PRESSURE` → `SIZE_MULTIPLIER`), one pre-built family per `PressureSensitivity` so starting a stroke never allocates. The pressure curves are plain data in `ink/PressureCurve.kt` (`PressureCurveSpec`, `pressureCurveFor(style, sensitivity)`), which is why they can be unit-tested without the native Ink library. The fountain nib is a flat tip (`scaleY = NIB_THICKNESS = 0.3`, `rotationDegrees = -45`). `PenBrushes.idOf` / `familyById` give the names saved in files (`"ballpoint"`, `"pressure"`, `"fountain"`, `"highlighter"`): **never rename them**. Pen families also come in one variant per **stroke smoothing** level (`ink/StrokeSmoothing.kt`: Off, Light, Strong), which only changes Ink's input model (`BrushFamily.SlidingWindowModel`, a 1, 20 or 40 ms averaging window). Light is Ink's default model, so Light families are the old objects and keep the plain names; the others are saved as `"ballpoint:off"`, `"pressure:strong"`, and so on (an older PenLab reads those as a pressure pen). Plugins only ever see the plain name (`PenBrushes.baseIdOf`). Ink narrows the window near the newest point, so smoothing never delays the tip of the live line; only its last half-window settles as new points arrive. Pressure sensitivity is still not saved per stroke: a stroke reopens with the Balanced curve. `Brushes` (in `ink/InkStroke.kt`) interns one `Brush` per distinct family, colour, size and detail.

## The stroke model: `InkStroke`, `StrokeMeshes`

`ink/InkStroke.kt`. Keeping Jetpack Ink `Stroke` objects for every stroke does not scale (a `Stroke` carries its mesh; the comment there measured about 16 KB per handwritten letter, 650 MB for a 100-page notebook). So:

- `InkStroke` holds the points as plain arrays (`FLOATS_PER_POINT = 5`: x, y, pressure, tilt, orientation) plus `times`, `brush`, `toolType`, `unitLengthCm`, `isHighlighter`, `layer`, `mediaMark` and the patterned-line `group` / `lineType`. It never changes: moving or recolouring creates a new one. Identity is the object itself; sets of strokes use identity sets (`Collections.newSetFromMap(IdentityHashMap())`).
- `bounds` is a `lazy(LazyThreadSafetyMode.PUBLICATION)` value (two threads read it; `NONE` crashed).
- The drawable `Stroke` is built on demand by `InkStroke.build()` and cached by `StrokeMeshes` (`ink/InkStroke.kt`): an access-ordered `LinkedHashMap` with a budget of `BUDGET_POINTS = 700_000` points; going over it evicts least-recently-used entries down to 90%. `StrokeMeshes.prefetch(strokes, onReady)` builds missing ones on thread `penlab-meshes`.
- `InkStroke.from(stroke, isHighlighter, layer, mediaMark)` takes a stroke Ink just drew and puts its mesh straight into the cache.

## The 120 Hz render path

`FinishedStrokesView.onDraw` → `drawFrame` does the following per frame, in order:

1. `visiblePage` = the screen rectangle mapped to page units.
2. Under `pageToScreen`: paper, ruling and page edge (`drawPages`), PDF page pictures (`PdfBackground.bitmapFor`), or for an endless canvas `pageBackground.draw`; then `drawItems` (photos and text, **under the ink**).
3. Ink, by whichever cache fits the zoom:
   - **Zoomed out on a notebook** (`page width on screen < PageRasters.RASTER_BELOW_PX = 1000` and the page is level): `drawPagePictures` draws one bitmap per page from `PageRasters`.
   - **Endless canvas with many strokes on screen** (`TileRasters`): hysteresis between `ENTER_STROKES = 1800` and `EXIT_STROKES = 1200` strokes switches tile mode on and off.
   - Otherwise `chunkCache.draw(canvas, pageToScreen, visiblePage, refreshForZoom = pageIsStill)`.

### `StrokeChunkCache` (`ink/StrokeChunkCache.kt`)

The default way to draw strokes. Turning a stroke into drawing commands is the slow part (the comment says about 20 µs each), so strokes are grouped in **chunks** of at most `CHUNK_SIZE = 16`, in drawing order, and each chunk is recorded once into a `RenderNode`. A frame just replays the recordings of chunks on screen.

- It is a `StrokeHistory.Listener`: `onInserted` appends to the last chunk (or starts one), or splits a chunk that grew past `2 * CHUNK_SIZE`; `onRemoved` removes and marks the chunk stale. Only the changed chunk is re-recorded.
- **Zones** around the visible area (in screens): *near* (`near` rectangle: one screen left/right, two up/down) chunks are prepared ahead (their strokes built in the background, then recorded, at most `PREPARES_PER_FRAME = 6` per frame); *far* (beyond three screens sideways or four vertically) chunks get `discardDisplayList()` to free GPU memory. A 100-page notebook then costs about what a few pages cost.
- **On-screen strokes not yet built**: up to `SYNC_BUILD_LIMIT = 12` are built straight away (what was just written); more than that are prefetched in the background and the chunk is skipped until ready, so opening a huge notebook does not stall the first frame.
- **Zoom**: recordings are replayed scaled (vectors stay sharp); once the page is still (`PAN_ZOOM_SETTLE_MS = 120` since the last view change) chunks recorded at another zoom are re-recorded, at most `ZOOM_REFRESHES_PER_FRAME = 8` per frame, and `draw` returns `true` ("more to do") so `FinishedStrokesView` calls `postInvalidateOnAnimation()`.
- Android may throw a recording away when a node stops being drawn, so every chunk within the far zone is drawn every frame (the renderer rejects off-screen ones by bounds almost for free) and `hasDisplayList()` is checked before use.
- `setHidden(strokes)` leaves strokes (a selection being dragged) out of the recordings; `hiddenLayers` leaves layers out. Both re-record only affected chunks.
- `strokesIn(area)` and `countIn(area)` use chunk bounds to rule most strokes out at once (used by hit tests, fills, the projector and tile mode).

### `PageRasters` and `TileRasters`

- `ink/PageRasters.kt`: one bitmap of each page's **ink only** (paper, ruling, PDF pages and photos are still drawn live), made on thread `penlab-pages`, in an `LruCache` of 96 MB. A page whose ink changed keeps showing its old picture plus its newest strokes drawn live (`freshInk`) until the new picture arrives.
- `ink/TileRasters.kt`: the endless canvas has no pages, so it is cut into square tiles of `TILE_PX = 512`, in levels that double in size so a tile shows at about 380–770 px; an `LruCache` of 80 MB; one `version` counter makes every tile stale after any ink change (`freshTileInk` bridges the gap).
- Both are invalidated by `inkChanged`, `layersVisibilityChanged` and `setDarkPage`.

### Performance rules

What must **never** happen on the pen path or in `onDraw`:

- Disk, network or plugin calls; anything that waits on `SAVE_THREAD`, the PDF thread or ML Kit.
- Allocating per pen sample (the code reuses `pointBuffer`, `eraserPoint`, `matrixValues`; brush families and `Brush` objects are pre-built or interned).
- Building meshes for many strokes synchronously (`SYNC_BUILD_LIMIT`).
- Recording more than a few chunks per frame.
- Reading Compose state in the canvas (the canvas has its own copies: `zoomLocked`, `shapeSnappingEnabled`, `pressureSensitivity`, ...).
- Plugin code of any kind.

Safety nets that exist: `FinishedStrokesView.onDraw` logs frames over 12 ms (a 120 Hz frame is 8.3 ms) with where the time went, at most twice a second: `adb logcat -s PenLabPerf`. Save and load also log timings under that tag. `adb logcat -s PenStart` (`ink/PenStartLog.kt`) prints one line per pen stroke: how it was routed (stroke, erase, lasso, closed-panel, ruler), the first move after the touch (time, batched samples, jump), the last hover position before the touch, and whether Android cancelled the gesture. It is on in debug builds; on a release build switch it on with `adb shell setprop log.tag.PenStart DEBUG`. A debug stress mode builds fake handwriting: `adb shell am start -n dev.penlab.app/.MainActivity --ei stress_strokes 2000` (a throwaway canvas, never saved) or `--ei stress_pages 100 --ei stress_per_page 400` (a real notebook in a `Stress tests` folder; handled in `MainActivity.openStressTestIfRequested`, generated by `ink/StressStrokes.kt`). Re-run the stress test after any change to the drawing path. The activity also asks Android for the fastest display mode at the current resolution (`requestHighestRefreshRate`).

`MainActivity` asks for the notebook's meshes to be built in the background right after opening (`InkCanvasView.warmMeshes`: nearest first, up to 3/4 of the mesh budget, in batches of 300).

## Zoom, pan and rotation

`PanZoomDetector` turns finger movement into `panZoomBy(dx, dy, scaleFactor, rotationDegrees, focusX, focusY)`:

- One finger pans. Two or more pan, zoom and turn together around their middle.
- Turning only starts after `ROTATE_START_DEGREES = 8` of turn, so a plain pinch never tilts the page.
- Nothing moves until a finger has travelled `startSlopPx`, so a multi-finger tap never nudges the page.

`panZoomBy` (in `InkCanvasView`):

- `postRotate` unless `rotationLocked`; `postScale` clamped to `[minZoom, maxZoom]` unless `zoomLocked`.
- Calls `viewMoved()`: re-inverts the matrix, runs `keepPagesInView()`, invalidates the views, reports the view to the UI (`reportView()`), and posts one more draw `PAN_ZOOM_SETTLE_MS` later to refresh caches.

Related functions: `setView(zoom, angleDegrees)` (the presets; keeps the screen's middle fixed), `fitToWidth()` (the Fit button), `fitPage()`, `goHome()` (endless: newest stroke at 100%), `snapToWidthIfClose()` (a pinch ending within `FIT_SNAP_SHARE = 0.06` of screen width snaps to exactly screen-wide), and momentum (`recordPanStep`, `startFlingIfFast`; a release slower than `FLING_MIN_SPEED_DP` just stops, decay constant `FLING_TIME_CONSTANT_S`).

### `ViewSettle` (in `ink/ViewSettle.kt`)

The view's resting rules, **pure and unit-tested** (`internal object ViewSettle`):

- `clampX`, `clampTop`, `shiftDown`: a page narrower than the free space stays centred; wider, its edges never come inside the screen edges; the first page's top cannot be pulled below `topLimit`.
- `clampPagesInView(matrixValues, ...)`: the same clamp for any rotation, using the active page when near-vertical and the whole strip when turned sideways. With `bottomLimit`, in an upright view (turned less than 45°; turned further, the bottom stays free as before), it also stops the end of the notebook (the ghost page's bottom, plus `endPadding` = one page gap) at the bottom of the screen above `bottomInset`; the top limit wins, so a notebook shorter than the screen stays at the top. `keepPagesInView` passes the ghost-inclusive height, and a fling that hits the top or the end stops.
- `afterResize(...)`: where a level view lands after the size changed (rotation, split screen): a view that was fitted stays fitted; any other zoom is the person's choice and is kept with the page point at the top-centre kept where the clamp allows. Called from `InkCanvasView.onSizeChanged`.
- `isNearLevel(angle)`: a view turned by 1° or less (`LEVEL_TOLERANCE_DEG`) counts as level and is straightened on resize.

### The ghost page (`ink/GhostPage.kt`)

A paged notebook always shows a faint blank page after its last page; writing on it makes it real. It replaced pull-to-add-page (too much drag and a hold) and the old "bottom 20% of the last page adds a page" rule (that one left a saved, exported empty page at the end of every notebook, which is exactly what the ghost avoids).

- **It is not in `PageLayout`.** `count`, `totalHeight` and `pageAt` leave it out, so the page counter, page grid, thumbnails, PDF export, search, saving, the projector / page capture snapshots and plugins (`PageRef`) never see it, and it never makes the notebook "changed". It sits where page `count` would be (`GhostPage.top`).
- **Drawing**: after the real pages, `drawPages` draws it with the same `drawPlainPaper` (paper colour + `pageBackground` in the notebook's style; plain paper in a PDF notebook too) and edge, then a desk-coloured scrim (`GHOST_SCRIM_ALPHA`). No offscreen layer; only when it is in view. It shows in Present mode (the tablet screen is what the projector mirrors, and with the chrome hidden it is the only way to get a new page). The Projector view and page capture snapshots are built from `0 until count`, so they show only real pages: what the class or the recording sees is the notebook, and the ghost appears there the moment it holds ink.
- **Turning real**: `turnGhostRealFor(centreY)` runs `changePages(count + 1, backgrounds + -1)` (a `PAGES` state, so undo survives closing) when content's middle is at or below the ghost's top (`GhostPage.turnsReal`). It is called inside the history group of the change that places the content, before placing it, so content and page are one undo step: `addToPage` (pen, shapes, dashed lines), `placeCopies` (paste, duplicate), `transformSelection` (lasso move, resize, turn, mirror), `dropLineEnd`, `commitText` (new box), `addImage`, plugin results. It never uses `insertPage`, which would shift the new content down a page and clear the selection. On the pen path the check is one comparison at commit; the page work happens once per new page.
- **Undo** puts the count back; when the count goes down, `applyPages` posts `viewMoved()` so the clamp only moves the view if it is now past the end (the ghost reappears where the page was). Deleting the last page while viewing it leaves the view on the ghost, pulled up only as far as the clamp needs.
- **Clear** does nothing while the middle of the screen is on the ghost (`middleOnGhost`, checked in `clear()`), so it can never clear the page above. Erasing a page empty never deletes it.
- **Live ink colour** (dark paper, PDF notebook): `strokeBrushes` and the rubber line pick the ghost's paper (`GhostPage.pageForLiveInk`), not the clamped last page, which may be a white PDF page.
- **Opening**: `restorePageUnderGhostInk()` (in `load`) adds the page back if anything saved has its middle on the ghost (`GhostPage.repairedCount`), and posts a history change so the restored count is saved. Strokes (`PageStore`, save thread) and the page count (`notebooks.write`, another thread) are written separately; the app stopping in between must not leave the first stroke of a new page on the ghost. Ink further down is left alone, so a stray stroke never adds a run of pages. The same rule also gives a page to ink that older versions let you write in the margin just below the last page, or that turning a notebook moved past it (until now it never exported).

## Shapes: hold to snap

- Every move records points in page units (`trackForShape` → `recordPoint`); `restartHoldTimer()` posts `snapToShape` after `HOLD_MS = 500` and restarts it whenever the pen moves more than `HOLD_SLOP_DP = 6`. Not for the eraser or lasso.
- `replaceWithShape()`: if the pen never moved (`!movedFromDown`) it is a press-and-hold, which opens the paste menu (lasso: the same 0.5 s; pen: an extra `PEN_PASTE_EXTRA_HOLD_MS = 600`). Otherwise, if `shapeSnappingEnabled`, there are at least 3 points and the stroke is at least `MIN_SHAPE_DP = 48` long on screen, `ShapeRecognizer.recognize(points)` runs.
- `ink/ShapeRecognizer.kt` (pure Kotlin) tests in order: **line** (path nearly as short as the chord), **arc** (open; follows a circle through start, middle, end), **closed shapes** (an overshoot past the start is trimmed; the outline is simplified to corners: 3 = triangle, 4 = rectangle, with a near-square becoming a square), and **ellipse** (a closed path close to an ellipse through its bounding box; near-equal axes become a circle). Lines within a few degrees of 0°, 45° or 90° snap exactly (`snapLineEnd`).
- A **line** becomes a live **rubber-band line** (`LiveRubberLine`, `RubberBandLineState` in `ink/InkCanvasHelpers.kt`): the start stays put and the end follows the pen until it lifts (`updateRubberLine`, `finishRubberLine`). Any other shape is replaced at once: `strokeAlong(points, brush, pressure, spacing)` (`ink/ShapeStrokes.kt`) makes a stroke with points every `SHAPE_POINT_SPACING_PX / zoom`, added with `addToPage`. The hand-drawn live stroke is cancelled on the next frame (`postOnAnimation { inProgressView.cancelStroke(id) }`) so there is no blank frame.
- Feedback: `performHapticFeedback(HapticFeedbackConstants.CONFIRM)`. One undo removes the shape.
- Patterned lines: `ink/LinePattern.kt` (`LineType`: `SOLID`, `DOTTED`, `DASHED`, `CENTRE`, `PHANTOM`) cuts a stroke into dashes that share a `group` id, so lasso, erase and move treat them as one line. `LineType` entries are only ever appended (ordinals are saved).

## Erasers

All in `InkCanvasView` ("Erasing" section) and `ink/PartialEraser.kt`:

- `startErasing` opens a history group (`history.beginGroup()`), so the whole drag is **one undo step**; `endPenGesture` ends it. `eraseAlong` runs per event.
- The eraser circle is **swept** along the segment between the last two pen positions (`ImmutableParallelogram.fromSegmentAndPadding`), so a fast swipe cannot jump over a stroke. Hit test: a cheap `RectF.intersects(stroke.bounds, erasedArea)` first, then the exact `stroke.shape.intersects(swept, AffineTransform.IDENTITY)`. This runs on the UI thread on the touch path, so it must stay cheap.
- **Whole stroke** (`partialErase = false`): `history.removeAll(mergeIntoPrevious = erasedDuringGesture) { it in touched }`; the members of a patterned-line `group` go with it.
- **Partial** (`partialErase = true`): `cutStrokes` uses `PartialEraser`: points are densified to at most half the cut width apart, every point closer than `reach` to the eraser path is dropped, and each remaining run of two or more points becomes a new stroke with the same brush. `cutStrokes` then does `history.removeAll { it === stroke }` followed by `history.addAll(pieces)` at the old position, inside the drag's group.
- **Speed scaling**: `computeVelocityScaledFactor` (in `ink/InkCanvasHelpers.kt`): the radius multiplier ramps from 1.0 at 250 dp/s to `ERASER_VEL_MAX_FACTOR = 2.2` at 1400 dp/s, smoothed with an EMA (`tau` 80 ms); off when `eraserVelocityScalingEnabled` is false.
- **Fills** are pictures, not strokes: `eraseFills` removes a whole fill picture when the circle touches a coloured pixel of it (`touchesFill`, using a downsampled alpha copy).
- Erased strokes also leave the current selection.

## Lasso: select, move, resize, rotate

State: `lassoGesture: LassoGesture` (`NONE`, `DRAWING`, `MOVING`, `RESIZING`, `ROTATING`, `LINE_END`), `lassoPath`, `selection: MutableSet<InkStroke>` (identity set), `selectedItems: LinkedHashSet<String>` (item ids), `selectionBounds`.

`startLasso` decides what the pen went down on, in order: a **line end handle** (a selection that is one straight line has two end handles instead of a box; `ink/StraightLine.kt`), the **rotate handle** (a knob above the box, at `ROTATE_HANDLE_OFFSET_DP = 26`, flipping below the box if it would hit the top buttons), a **resize handle** (`ink/Lasso.kt`: four corners keep proportions; four edge midpoints stretch one way; `ResizeHandle`), the **selection box** (move), or empty page (start drawing a new lasso loop; `lassoHold` opens the paste menu after `HOLD_MS` if the pen has not moved).

- Resizing is limited to `MIN_SCALE = 0.1` .. `MAX_SCALE = 10`; corners never mirror (the scale goes to the minimum if dragged past the anchor).
- Rotation is any angle, kept in -180..180, no snapping.
- In a notebook a dragged selection stops at the paper's edges (`keepMoveOnPaper`).
- While a gesture changes the selection, the originals are hidden (`hideSelection(true)` → `chunkCache.setHidden`, `hiddenFromRasters`) and the selection overlay draws them moving; on finish, `history.replace(...)` swaps in moved copies in one undo step.
- `selectInsideLasso()` (on pen-up): a very short gesture is a tap and selects the top item under it (`hitTestTopItem`); an **open line** (`isOpenLine`) selects every stroke it crosses within about 10 dp (`crossesLine`) and every photo or text box whose box it touches (`lineTouchesRect`); a **closed loop** selects strokes that are mostly inside (`isMostlyInside`: at least a fifth of their points, `coversEnough`) and every photo or text box the loop covers any part of (`loopTouchesRect`). Vector ink (an equation) goes by its glyphs instead (`ink/LassoInk.kt`): `ItemPainter.inkSamples` gives up to 512 points spread evenly along the glyph outlines, in page units (flattened once per picture from the paths already parsed for drawing, mapped once per item placement, both cached), and the loop must cover a fifth of them (`InkSamples.isMostlyInside`) or the line cross or pass within the same tolerance of an outline (`InkSamples.crossesLine`). The box tests still run first, to rule items out cheaply. `addGroupMates()` then adds the rest of any patterned line. Hidden layers are never selected.
- Clipboard: `SharedClipboard` (a top-level `object` in `InkCanvasView.kt`) holds strokes, items, bounds, `unitsPerMm` and `imagesDir`, shared by all notebooks. `adoptClipboard()` rescales if it was copied where a millimetre is a different number of units (notebook vs endless canvas) and copies the photos into this notebook's `images/` before pasting. Pasted and duplicated copies are offset by `nudge()` (`PASTE_OFFSET_DP = 24` dp, converted to page units) so they do not land exactly on the original; `placeCopies` adds them as one undo step and selects them.

### Edge scrolling

Dragging a selection (or a resize handle, or a line end) within `EDGE_ZONE_DP = 56` of an edge of the visible area scrolls the page. `LassoGesture.edgeScrolls` is true for `MOVING`, `RESIZING` and `LINE_END`. `noteDragPosition` arms and starts `edgeScrollStep`, which each animation frame translates `pageToScreen` by `-speed * dt` and re-applies the lasso point under the unmoved pen. Speed is `depth * |depth| * EDGE_MAX_SPEED_DP (1400) * density`, so it eases in across the zone. `edgeArmed` is set only once the pen has been away from the edges, so grabbing something that sits near an edge does not scroll at once. It also covers the toolbars (`leftInset`, `rightInset`, `bottomInset`, `topClearance()`), and in a notebook it stops at the end of the ghost page (the pan clamp). A selection can be dropped on the ghost (`keepMoveOnPaper` allows down to its bottom), which makes it real.

## Layers

`InkCanvasView.Layers(names, hidden, current)` is an immutable data class; `layers` is replaced on every change. Each `InkStroke` carries a `layer` index. Operations: `addLayer`, `renameLayer`, `deleteLayer(index)` (removes its ink, renumbers higher layers with `history.replace`, all in one group), `selectLayer` (also un-hides it), `setLayerVisible`.

- Pure state transitions are in `ink/InkCanvasHelpers.kt` (`addLayerSaved`, `renameLayerSaved`, `deleteLayerSaved`, `applySavedLayers`) so undo/redo of layer changes can be tested.
- Layer changes (except visibility toggles) are recorded as `HistoryStates.LAYERS` states, so they undo, and they are saved in the history file.
- `layersVisibilityChanged()` pushes hidden layers into `chunkCache.hiddenLayers`, invalidates rasters, tiles and thumbnails, and informs the host. Hidden layers are skipped by drawing, hit tests, search reading and PDF export. The last layer cannot be deleted.

## Items: photos, text boxes, fills

`ink/PageItems.kt`:

```kotlin
sealed class PageItem { id, cx, cy, width, height, rotation; mapped(matrix); bounds() }
data class ImageItem(id, fileName, cx, cy, width, height, rotation = 0f, isInk = false)
data class TextItem(id, text, paperColor, textSize, cx, cy, width, height, rotation = 0f)
data class PluginPageItem(...)   // kept untouched when its plugin is absent; drawn as a grey box
```

Items are **immutable like strokes** (a move or edit makes a new item with the same `id`) and are all drawn **under** all strokes, in list order. They are changed only through `changeItems { list -> ... }`, which compares before/after and records a `HistoryStates.ITEMS` state, so changes undo and are saved. Drawing goes through `ItemPainter` (a bitmap `LruCache` of 1/8 of the heap). `isInk` pictures (fills, "adapt to dark paper" PDF crops) are drawn through a colour filter on dark pages: lightness inverted with the hue kept (RGB inverted, then hue turned 180°; `inkInvertPaint` in `ItemPainter`). `TextItems.layout` uses `StaticLayout`. A new text box is `TEXT_BOX_WIDTH_MM = 90` wide and grows downwards; text size is in millimetres.

Fills (`ink/RegionFill.kt`): `fillAt(strokes, area, x, y, colour, wallExtra)` renders the strokes as walls into an `ALPHA_8` bitmap (at most 1800 px on the long side), flood-fills from the tap, and returns a picture and its bounds; it returns null if the tap is on ink or the region leaks out of the visible area. `InkCanvasView.fillAt` runs it on thread `penlab-fill`, retrying with `wallExtra = 2.5 mm` (to seal gaps in dashed outlines), and adds the result as an `ImageItem(isInk = true)` named `fill-*` under the ink.

## Undo and redo

### `StrokeHistory<T>` (`ink/StrokeHistory.kt`)

Generic over the stroke type so it is tested with `String`s. It owns the stroke list (draw order = list order) and two stacks of `Edit`s:

```kotlin
sealed interface Edit<T> {
  class Add(index, stroke);  class Remove(steps);  class Replace(swaps);  class Insert(steps)
  class Group(edits);        class Action(undo, redo)   // closures: not saveable
  class State(kind, before, after)                      // saveable plain states
}
```

- Mutators: `add`, `removeAll(mergeIntoPrevious, predicate)`, `addAll`, `replace(Map<T,T>)`, `clear`, and the non-stroke recorders `recordAction(undo, redo)` and `recordState(kind, before, after)`.
- **Grouping**: `grouped { ... }` runs a block as one undo step; `beginGroup()` / `endGroup()` span many touch events (one eraser drag). Inserting a page, deleting a page, clearing a page and deleting a layer are each one group. `endGroup()` returns whether it recorded something, because the Undo button must be told only then.
- A `Listener` hears every single insert and remove with its index; `StrokeChunkCache` and `InkCanvasView.inkChanged` are the listeners.
- In-memory limit `MAX_UNDO_STEPS = 500`. A new change clears the redo stack.
- `stateHandler(kind, state)` applies a recorded state on undo/redo. `InkCanvasView` handles `HistoryStates.ITEMS` (`setItems`), `PAGES` (`applyPages`: page count, bookmarks, PDF backgrounds, as `SavedPages`) and `LAYERS` (`applyLayers`).
- `load(strokes)` fills the page without an undo step; `saveableSteps(max)` returns the newest `max` undo and redo steps, stopping at the first `Action` (closures cannot be saved); `restoreSteps(undo, redo)` puts them back.

### `HistoryFile` (`ink/HistoryFile.kt`)

Saves those steps beside the strokes so undo survives closing a notebook. Only `MAX_SAVED_UNDO_STEPS = 100` steps are written. `SavedHistory.strokeCount` is checked on load: if the page file has a different number of strokes (one file saved, the other not) the history is **ignored rather than trusted** (`PageStore.load`). The byte layout is in [Storage](storage.md).

## Where things are, by task

| To change... | Look at |
|---|---|
| What a new tool does on pen-down | `InkCanvasView.onTouchEvent` (the `when` that picks `startErasing` / `startLasso` / ...), `InkTool.Kind` in `ink/InkTool.kt` |
| Pen feel (width, pressure) | `ink/PenBrushes.kt`, `ink/PressureCurve.kt` |
| Palm rule | `penNearby`, `PEN_NEARBY_GRACE_MS`, `HOVER_STALE_MS`, `dispatchHoverEvent` |
| Gestures with fingers | `ink/PanZoomDetector.kt`, `ink/FingerTapDetector.kt`, `panZoomBy`, `trackFingerTap` |
| Drawing speed when zoomed out | `ink/PageRasters.kt`, `ink/TileRasters.kt`, `drawFrame` |
| Page layout / paper | `ink/PageLayout.kt`, `ink/PageBackground.kt` |
| View limits after rotation | `ink/ViewSettle.kt` (`ViewSettle`), `onSizeChanged` |
| The blank page after the last one | `ink/GhostPage.kt`, `turnGhostRealFor`, `drawPages` |
| Shapes | `ink/ShapeRecognizer.kt`, `replaceWithShape` |
| Lasso handles and rotation | `ink/Lasso.kt`, `ink/SelectionHit.kt`, `startLasso`, `applyLassoPoint` |
| Undo semantics | `ink/StrokeHistory.kt`, `ink/HistoryFile.kt` |
