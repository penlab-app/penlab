# Handwriting search

How PenLab reads your handwriting on the tablet and finds words: line finding, the ML Kit model, the per-notebook index file, in-notebook and library search, and the limits.

Paths are relative to `app/src/main/kotlin/dev/penlab/app/`. UI is in `ui/SearchUi.kt`; the engine is in `search/`.

## Overview

```text
 strokes ──► LineFinder.find()  ──► lines of writing (strokes, page, rect, signature)
                                        │  only lines whose signature is new or changed
                                        ▼
                     HandwritingIndex  ──► ML Kit Digital Ink (EN_US)  ──► up to 3 guesses per line
                                        │
                                        ▼
                                 search.txt  (per notebook, in its folder)
                                        ▲
        HandwritingIndex.search(query)  │   LibrarySearch.search(query, notebooks)
        (the open notebook)             │   (every notebook, from the library)
```

Everything runs **on the tablet**. Nothing about your notes is sent anywhere; the only network use is the one-time download of the recognition model (the manifest's `INTERNET` permission comment says exactly this). Search is an extra: whatever goes wrong in it must never close the app or lose ink, so `HandwritingIndex.update` catches `Throwable` and reports a status instead.

## Finding lines: `LineFinder`

`search/LineFinder.kt` is pure maths on bounding boxes (`group(boxes, unitsPerMm)` is unit-tested by `LineFinderTest`); `find(strokes, pageOf, unitsPerMm)` applies it page by page. Sizes are in millimetres times the canvas's units per mm (10 on notebooks, the screen's dots per mm on an endless canvas).

- **Left out**: strokes taller than 30 mm (`TOO_TALL_MM`: drawings, brackets round a block) and long flat strokes (wider than 80 mm and flatter than 15% of their width: underlines, rules).
- **Same line**: a stroke joins a line when its middle is within 0.75 of a letter height of the line's mean middle (`SAME_LINE`) and it is not more than 6 letter heights to the side (`SIDE_GAP`). A letter height counts as 3 to 15 mm (`MIN_LETTER_MM`, `MAX_LETTER_MM`), so dots and dashes join and tall letters do not swallow the next line. Strokes are visited top to bottom; a line more than twice the maximum letter height above can take no more.
- **Dots and accents**: a lone small stroke (like the dot of an "i" that sits high) is merged into the nearest line just below that it lies over.
- **Gaps**: a line is cut where there is a gap wider than 3 letter heights (`CUT_GAP`: two columns, or a label beside a diagram), so each part is found where it is.
- **Writing order** is the stroke order in the notebook (oldest first), which is how ML Kit expects it.
- Each `FoundLine` has a **signature**: a hash combined from every member stroke (`strokeHash`) and the stroke count. A line whose strokes did not change has the same signature, so it is not read again.

`LineFinder` runs in milliseconds, on the calling thread (`HandwritingIndex.update` calls it on the main thread right after a save; the page layout is read there too, because it changes on the main thread: `pageFinder(layout)` returns a plain function).

## Reading: `HandwritingIndex`

One `HandwritingIndex(file)` per notebook (`file` = `notebooks.searchFile(info)` = `search.txt`). `MainActivity.openNotebook` creates it and closes it when the notebook closes; the stress test makes one on a cache file.

- **Threads**: a single low-priority worker `penlab-search` does the work; ML Kit gets its **own** single thread `penlab-mlkit` (`DigitalInkRecognizerOptions.setExecutor`) because the worker blocks waiting for ML Kit, and one shared thread would deadlock.
- **`update(strokes, layout, unitsPerMm)`**: bumps a `generation` counter (any older run notices and stops), reads page boundaries now, and queues `index(run, ...)`. Called by `MainActivity.reindex` after each edited save and right after a notebook loads. The caller passes `canvas.searchableStrokes()`: visible layers only, no highlighter strokes, a copy.
- **`index`**: `LineFinder.find`, then lines whose signature is already in the saved list are **reused** (with their new page and rect); only the others are read. If nothing needs reading it just rewrites the file when the line set changed, or touches its modification time.
- **Recognising a line**: the line's strokes are turned into ML Kit `Ink` (`FoundLine.toInk`: points with times that keep going forward, with a 100 ms pause between strokes), with a `RecognitionContext` that has an empty pre-context and the line's `WritingArea(width, height)`. `Tasks.await(recognize(...), 10, SECONDS)`; the top `MAX_GUESSES = 3` candidates are kept, so a word the model misread as its second guess is still found. A failure on one line is logged and that line gets no guesses.
- **Progress** is published as `Status`: `Ready`, `Downloading`, `Reading(done, total)`, `Failed(message)` (always posted to the main thread, `onStatus`). The lines read so far are made searchable every `PUBLISH_EVERY = 20` lines, so search works while a big notebook is still being read.
- **Interruption**: if `generation` changes mid-run (the notebook changed, or library reading was interrupted), the lines read so far are saved and the file is **dated to 1970** (`setLastModified(1000L)`) so the rest is read later.
- **`cancel()`**, **`close()`** (cancels, closes the recognizer on the worker, shuts the worker down).

### The model

`recognizerOrNull(run)` builds `DigitalInkRecognitionModelIdentifier.EN_US` and uses `RemoteModelManager`: if `isModelDownloaded` is false it posts `Downloading` and downloads with default conditions (waiting up to 5 minutes). The UI says "Downloading the handwriting reader (once, about 20 MB)…". If the download fails: `Status.Failed("The handwriting model could not be downloaded (needs the internet once). Search will try again after the next change.")`. The R8 rules in `app/proguard-rules.pro` keep what ML Kit and WorkManager create by reflection (`RoomDatabase` constructors and `ComponentRegistrar`); without them the release build crashes at start-up.

## The index file: `search.txt`

A small text file, written with `android.util.AtomicFile` (`HandwritingIndex.writeLines`), read by `readLines`:

```text
GRSI 1                                         ← header (legacy name; another header = another version: read everything again)
<signature>\t<page>\t<left>\t<top>\t<right>\t<bottom>\t<guess1>\u001F<guess2>\u001F<guess3>
...
```

Tabs and newlines inside a guess are replaced by spaces on write. `page` is 0-based; the rectangle is in page units. The **file's modification time** is meaningful:

| mtime | Meaning |
|---|---|
| after the notebook's last save (`PageStore.savedAt`) | "checked and up to date" (also set when an index run finds nothing to read) |
| older than the last save, or the file is missing | the notebook needs reading (`LibrarySearch.catchUp` picks it) |
| 1970 (1000 ms) | an interrupted read; the rest is still to do |

## Matching

`HandwritingIndex.matches(lines, query)`:

1. `normalise(text)` = lower case, letters and digits only (so "Shear-force" finds "shear force" and "diffeq" finds "Diff. Eq").
2. A line is a hit if the **best guess** contains the query as typed (`indexOf(..., ignoreCase = true)`; the hit records the matched range so the UI can bold it), else if **any guess** contains the normalised query (a hit with no range, shown plain).
3. Results are sorted by page, then top, then left.

## In a notebook

`MainActivity.NoteScreen` holds `searchQuery`, `searchHits`, `searchShown`, `searchStatus` and calls `search.search(query)` on every change (and again whenever the status changes, so results fill in while reading). `SearchPanel` shows the field ("A word you wrote…"), the status text and a list of hits; `SearchStepper` has previous/next/close. Showing a hit calls `InkCanvasView.showSearchHit(rect)`: zoom to true size if the view is much smaller (never zoom out), centre the line (at 40% of the screen height), and draw a highlight that fades after `SEARCH_HIT_MS` (drawn by `selectionView`, off the ink path). The view before the first jump is remembered so a "Back to where I was" / "Back to page N" message can return (`jumpBack`).

## From the library: `LibrarySearch`

`search/LibrarySearch.kt` (one per activity; `endlessUnitsPerMm` is the screen's dots per mm for endless canvases).

- **`search(query, notebooks, onResults)`** on thread `penlab-library-search`: for each notebook (newest first) match its parsed index. Parsed files are kept in a `cache` keyed by notebook id with the file's modification time, so a changed index is re-read and an unchanged one is not. A newer query cancels an older one (`searches` counter). Results are `Result(notebook, hit)`, delivered on the main thread.
- **`catchUp(notebooks, onProgress)`** on thread `penlab-library-read`: while the library is on screen (`LaunchedEffect(library)` in `MainActivity`), every notebook whose `search.txt` is older than its page file is read one at a time: `readStrokesNow()` (no side effects), drop highlighter strokes and hidden layers, a throw-away `HandwritingIndex.indexNow(...)`. Progress `(done, total)` shows as "Still reading handwriting: notebook 3 of 40. More matches may appear." and `(0, 0)` when finished. Opening a notebook calls `stopCatchingUp()` (what was read is kept; the open notebook reads itself).
- The library box also matches **notebook titles** (`titleMatches` in `ui/LibraryLogic.kt`, same normalisation); titles are listed first, then lines of handwriting grouped by notebook, with the matched word in bold. Tapping a result calls `openNotebook(result.notebook, jumpTo = result.hit.line.rect)`, which shows the hit once the page has its size.

## Limits and honest caveats

- **English only.** The model is `EN_US`; other languages and scripts will read poorly or not at all. Supporting more means choosing a model identifier per notebook or per user and keeping an index per model.
- **Handwriting, not drawings.** Very tall strokes, long flat strokes, highlighter strokes and ink on hidden layers are not read. Equations and diagrams produce junk guesses.
- **Recognition quality** depends on the writer and on the line grouping heuristics above; the three guesses help but a badly read word will not be found.
- **First use needs internet** once. Without it search reports `Failed` and tries again after the next change.
- **Reading is slow for a big notebook** (one line at a time on a background thread, 10 s timeout per line) and is meant to run unattended; it uses low thread priority and never touches the pen path.
- **Printed text in PDFs is not searched**: only ink is read, not the PDF's own text.
- The index is **not** in the page file: deleting `search.txt` is always safe, it is rebuilt.

## Changing it

| To change... | Look at |
|---|---|
| How strokes are grouped into lines | `search/LineFinder.kt` (and add a case to `LineFinderTest`) |
| What a match is | `HandwritingIndex.matches`, `normalise` |
| The index format | `HandwritingIndex.readLines` / `writeLines` and `HEADER`: bump the header so older indexes are re-read |
| Language | `recognizerOrNull` (the model identifier) |
| Search UI | `ui/SearchUi.kt`, the search state at the top of `NoteScreen` |
| Library search | `search/LibrarySearch.kt`, `LibrarySearchResults` in `ui/SearchUi.kt` |
