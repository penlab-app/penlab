# Storage

Where PenLab keeps your notebooks, every file in a notebook folder, the binary formats (page file and undo history), how saving and recovery work, how the library moves between app storage and shared storage, and which settings live in which preferences file.

Paths in code blocks are on the tablet. Source paths are relative to `app/src/main/kotlin/dev/penlab/app/`. Several formats keep **legacy names, kept for compatibility** (`notebook.graphite`, magic bytes `GRPH`, `GRHS`, header `GRSI`): do not rename them, existing notebooks use them.

## Where the library lives: `LibraryLocation`

`notes/LibraryLocation.kt` is the **one place** that decides where notebooks are. Nothing else builds a path to the library by hand: `NotebookStore` asks `location.root`, and everything else asks `NotebookStore`.

| Mode | `root` | When |
|---|---|---|
| **Shared storage** | `<external storage>/Documents/PenLab` | `Environment.isExternalStorageManager()` is true (**All files access** granted) and the folder exists or can be created. Survives uninstalling the app. |
| **App storage** | `<app files dir>/library` | Otherwise. Deleted with the app. |

```kotlin
class LibraryLocation(val privateDir: File, val sharedLibrary: File, private val hasAllFilesAccess: () -> Boolean) {
  val privateLibrary = File(privateDir, "library")
  fun refresh(): Boolean                  // re-reads the permission; true if the library moved
  val isShared: Boolean
  val root: File                          // always exists (mkdirs)
  companion object {
    fun forApp(context: Context): LibraryLocation
    fun sharedFolderName(packageName: String): String = "PenLab" + packageName.removePrefix("dev.penlab.app")
  }
}
```

- `root` reads a **cached** answer. Call `refresh()` when the permission may have changed (the activity does on `onResume`, via `MainActivity.checkStorage()`), never per file.
- **Test copies** installed with `-Ppenlab.idSuffix=.fresh` have application id `dev.penlab.app.fresh`, so `sharedFolderName` gives `PenLab.fresh`: the test copy can never touch the real `Documents/PenLab`. (Build option: see [Building](building.md).)
- The manifest holds `MANAGE_EXTERNAL_STORAGE` because notebooks are plain `java.io.File` trees; the comment there says a Storage Access Framework rewrite would be needed before any Play Store release.
- `LibraryLocationTest` builds a `LibraryLocation` with a temporary folder and a permission lambda.

### Migration into shared storage: `LibraryMigration`

`notes/LibraryMigration.kt`. When the permission is granted while the library is on screen, `MainActivity.checkStorage()` runs `LibraryMigration.run(source = privateLibrary, target = root)` on the `io` executor. It never risks a notebook:

1. `plan(source, target)`: for each notebook folder in the source: copy it if the id is free; if an *identical* folder (same files, same sizes: `fingerprint` / `sameContents`) is already there, just remove the private copy (an earlier interrupted move); if a *different* folder with that id exists, the incoming notebook gets a new id `<id>-moved` (`-moved-2`, ...).
2. Copy into a hidden staging folder `.migrating-<id>` in the target (`copyTree`: each file is `fsync`ed, modification times kept).
3. Verify with `sameContents`, then **rename** the staging folder into place.
4. Remove the private original: first renamed to `.migrated-<id>`, then deleted.
5. The same for `.trash/`. Then `folders.txt` and `folder-colors.txt` are **merged** (union; on a colour clash the target's colour wins) and the private copies removed only after a clean run.

Any failure stops the move and leaves what remains in the private library untouched; `migrating` stays true for the session so it is not retried until the next launch. Leftover `.migrating-*` and `.migrated-*` folders from an interrupted run are cleaned at the start of the next one. The result message ("Moved N notebooks to Documents/PenLab. ...") is built in `MainActivity.checkStorage()`.

The migration is also skipped while a notebook is open (its files are in use at the old place).

## The library folder

```text
Documents/PenLab/                       (or <files>/library/ in app storage)
├── <notebook id>/                      one folder per notebook; the folder name IS the id (a UUID)
│     └── ... see "A notebook folder"
├── <notebook id>/
├── folders.txt                         folder list
├── folder-colors.txt                   folder colours
├── .trash/                             deleted notebooks, kept until removed for good
│     └── <notebook id>/                the same layout plus ".trashed-at"
├── .migrating-<id>/                    only during or after an interrupted migration
└── .migrated-<id>/                     same
```

A folder whose name **starts with a dot is never a notebook** (`NotebookStore.list()` and `LibraryMigration.notebookDirs` both skip them).

### `folders.txt`

One folder path per line, `/`-separated (`Fall 2026/Mechanics/Lectures`), sorted and de-duplicated, written with `AtomicFile`. It exists so **empty folders** exist. `NotebookStore.folders()` returns the union of the file, every folder some notebook uses, and every parent of those. Folders are paths, not objects: a notebook's `folder` property is just the path string. Renaming or moving a folder (`renameFolder(from, to)`) rewrites the list, every affected notebook's `folder` property and the colour keys. `deleteFolder(path)` refuses unless the folder holds no notebooks and no sub-folders; `restoreFolder` is its undo.

### `folder-colors.txt`

One line per coloured folder: `<path>` TAB `<colour>`, where colour is `Integer.toHexString` of the ARGB int (read back with `toLong(16).toInt()`). A folder without its own colour shows its parent's (`ui/LibraryScreen.kt: folderColor(path, colors)`). A broken file only loses colours.

## A notebook folder

```text
<id>/
├── notebook.properties     title, folder, kind, page count, page style, layers, ...   (Java Properties text)
├── notebook.graphite       the strokes and items of every page                           (binary; legacy name)
├── notebook.history        undo / redo steps                                              (binary, gzip)
├── search.txt              handwriting search index                                       (tab-separated text)
├── cover.jpg               library card picture, 360 px wide                              (JPEG, quality 85)
├── cover-dark.jpg          the same on dark paper; plain notebooks only
├── document.pdf            the imported PDF, PDF notebooks only
└── images/                 pictures used by items
      <uuid>.jpg            photos added with More › Insert › Image (long side at most 2400 px, JPEG 90)
      fill-<uuid>.png       fills (colour on transparent)
      pdf-crop-<uuid>.png   crops placed with More › Insert › PDF
      ...                   pictures that plugin results placed (copied here so they survive the plugin)
```

While a file is being rewritten there may also be a temporary sibling (see "Atomic writes"). `cover.jpg` is written through `cover.jpg.tmp` and renamed.

### `notebook.properties`

Standard `java.util.Properties` text with a `#PenLab notebook` comment, written by `NotebookStore.write(info)` through `AtomicFile`. The notebook **id is the folder name**, not a property. Keys (see `NotebookStore.write` / `readInfo`; every key has a default if missing):

| Key | Meaning | Default when missing |
|---|---|---|
| `title` | Notebook title | `Untitled` |
| `folder` | Folder path, `""` for the top level | `""` |
| `kind` | `A4` or `INFINITE` (`NotebookKind`) | `A4` |
| `pageStyle` | `PageStyle` enum **name** (`BLANK`, `LINED`, `DOTTED`, `GRID`, `ENGINEERING`, `GRAPH`, `CORNELL`, `ISOMETRIC`, `CP` = Worksheet) | `BLANK` |
| `pageCount` | Number of pages (at least 1) | 1 |
| `bookmarks` | Comma-separated 0-based page numbers | none |
| `created`, `modified` | Milliseconds since the epoch | the folder's last-modified time |
| `pageWidthMm`, `pageHeightMm` | Page size; A4 unless made from a PDF or turned to landscape (297 x 210) | 210 x 297 |
| `pdfPages` | For each page, the page of `document.pdf` under it, `-1` = plain paper; empty = no PDF | empty |
| `rulingMm` | Ruling spacing chosen for the notebook; `0` = the paper's usual | 0 |
| `layers` | Layer names, bottom first, joined by U+001F (Unit Separator) | `Layer 1` |
| `hiddenLayers` | Comma-separated hidden layer indices | none |
| `currentLayer` | The layer the pen draws on | 0 |
| `recordings` | A list kept for media plugins (U+001F-joined, append-only; see the plugin docs) | none |
| `turn` | What the last portrait/landscape turn did to each page (`TurnRecord.encode` in `notes/PageTurn.kt`: `v1;fromWidth;fromHeight;` then per page `scale,dx,dy,undoScale,undoDx,undoDy[,left,top,right,bottom]`, `|`-separated, empty for an untouched page), so turning back is exact | none (the next turn just fits) |

`PageStyle` and `LineType` and other enums are stored **by name** (or, for `LineType`, by ordinal, with entries only ever appended). Never rename or reorder them.

`NotebookInfo` (in `notes/NotebookStore.kt`) is the in-memory form; `syncNotebookMetadata` (in `notes/NotebookTurn.kt`) merges the live canvas state (page style, ruling, layers, page count, bookmarks, PDF pages) into it without touching `title`, `folder` or `recordings`. `MainActivity.save()` writes it on the `io` executor after every edited save.

### Covers

`MainActivity.saveCover` draws the first page small when a notebook is closed or switched away from after being edited (`canvas.pagePicture(page = 0, widthPx = 360, ...)`) and writes the JPEGs on `io`. `backfillCovers()` makes missing ones for notebooks that have none (imported, migrated) on thread `penlab-covers`, newest first. `notes/CoverMaker.kt` draws a cover from a closed notebook's files (page 0, or the padded bounds of everything on an endless canvas). The library's `Covers` object caches decoded bitmaps and is told to `forget(id)` when a cover changes.

## The trash

`NotebookStore.delete(info)` **renames** the notebook folder to `.trash/<id>/` and writes `.trashed-at` (the time in milliseconds) inside it, so the time travels with the notebook (and with `LibraryMigration`). `restore(info)` is the reverse rename (Undo right after a delete: same folder as before). The trash manager uses `trashed()`, `restoreFromTrash(id)` (restores to the notebook's own folder if that folder still exists, else the top level; refuses if a notebook with that id is already in the library) and `deleteForever(id)` / `emptyTrash()`.

**Permanent deletion is boxed in** (`notes/TrashGuard.kt`): `isInside(trash, target)` must prove the canonical path is strictly below `.trash` (a bad id such as `../abc`, a symlink out of the trash, or a sibling like `.trash2` is refused), and `deleteTree` walks without following symlinks (Kotlin's `deleteRecursively()` would follow a linked directory). Nothing purges the trash by itself.

## The page file: `notebook.graphite`

`ink/PageFile.kt` (format and byte order), `ink/PageStore.kt` (conversion and threads). The file is **plain bytes** written with `DataOutputStream` (**big-endian**) since 20 November; older files were gzip-compressed, and the reader detects gzip by its magic (`0x1f 0x8b`, `unpacked()`), so both read. **Every older version still reads.** A newer version than the app knows is refused (`page file version N is newer than this app`).

```text
int     magic     0x47525048  ("GRPH", legacy name)
int     version   currently 5
utf     page style name (PageStyle.name; unknown names load as BLANK)
9 x float   the view: the page-to-screen matrix, row-major (pan / zoom / rotation when last saved)
int     stroke count, then each stroke (below)
int     item count        ← version 2 and later only; then each item
```

**Stroke** (`SavedStroke`, `PageFile.writeStroke` / `readStroke`):

| Field | Type | Since |
|---|---|---|
| brush family id | `utf`: `"ballpoint"`, `"pressure"`, `"fountain"`, `"highlighter"` | v1 |
| colour (ARGB, **paper colour**) | `int` | v1 |
| brush size | `float` | v1 |
| epsilon (brush detail) | `float` | v1 |
| is highlighter | `boolean` | v1 |
| tool type | `int` (Android `InputToolType` value) | v1 |
| stroke unit length (cm) | `float` | v1 |
| point count | `int` (must be 0..10,000,000) | v1 |
| points: for each point `x, y, pressure, tilt, orientation` (`float` each) then `time` (`long`, ms from stroke start) | 28 bytes per point, written as one block | v1 |
| layer | `int` | **v3** (0 when reading older files) |
| media mark | `long`, `-1` = none | **v4** (-1 when older) |
| patterned-line group id | `long`, `0` = on its own | **v5** (0 when older) |
| line type | `int`, ordinal in `LineType.entries` | **v5** (0 = solid when older) |

**Item** (`SavedItem`, `PageFile.writeItem` / `readItem`), version 2 and later:

| Field | Type |
|---|---|
| kind | `int`: `0` photo, `1` text box, `2` ink picture (fills, "adapt to dark paper" crops; shown inverted on dark paper), `3` (`PluginPageItem.KIND_PLUGIN`) and any unknown kind = a plugin's item, kept untouched |
| id | `utf` (a UUID) |
| cx, cy, width, height, rotation | `float` each (page units; rotation in degrees) |
| content | length-prefixed UTF-8: `int` byte length (must be 0..10,000,000) then the bytes. Photo and ink picture: the file name in `images/`. Text: the text. Plugin item: type id, newline, base64 payload. |
| colour | `int` (a text box's paper colour; 0 otherwise) |
| text size | `float` (page units; 0 otherwise) |

Version history in one line each: **1** strokes only; **2** adds items after the strokes; **3** adds each stroke's layer; **4** its media mark; **5** its patterned-line group and line type.

Conversion (`ink/PageStore.kt`): `InkStroke.toSaved()` / `SavedStroke.toStroke()`, `PageItem.toSaved()` / `SavedItem.toItem()`. **No mesh is built when loading**; only strokes that come on screen are built (see [Ink engine](ink-and-canvas.md)).

### The undo history: `notebook.history`

`ink/HistoryFile.kt`. The file name is the strokes file's name with its extension replaced by `.history`. Contents are **gzip-compressed** and big-endian:

```text
int  magic     0x47524853  ("GRHS")
int  version   currently 5   (2: strokes carry their layer; 3: and their media mark; 4: and their line group;
                              5: layer edits carry the hidden set and the current layer)
int  strokeCount     how many strokes the PAGE file had when this was written
list undo steps      int count, then each step
list redo steps      same
step = byte tag + data:  1 Add  2 Remove  3 Replace  4 Insert  5 Group  6 Items  7 Pages  8 Layers
```

Strokes inside a step use `PageFile.writeStroke`. `SavedEdit.Items` carries before/after item lists, `Pages` carries `SavedPages(count, bookmarks, backgrounds)` and `Layers` carries `SavedLayers(names, hidden, current)`. Only the newest `MAX_SAVED_UNDO_STEPS = 100` steps are saved (and `recordAction` closures, which cannot be saved, cut the list: older steps are dropped). On load, `strokeCount` must equal the page file's stroke count or the history is ignored: **a lost undo history is acceptable, a wrong one is not**.

### `search.txt`

See [Handwriting search](search.md): header `GRSI 1`, then one tab-separated row per line of writing.

## Saving, atomic writes and recovery

`PageStore(directory, fileName)` keeps the page on disk:

- **One shared thread.** Every `PageStore` runs on `PageStore.SAVE_THREAD` (thread `penlab-save`, minimum priority). A notebook gets a new `PageStore` every time it is opened; with a thread each, closing and reopening quickly could read the file before the old store finished writing it, and the next autosave would make the loss permanent (audit BUG-14). Sharing one thread keeps save-then-load in order.
- **Atomic writes.** Writes go through `android.util.AtomicFile`: `startWrite()` gives a stream to a temporary sibling file, `finishWrite()` swaps it in, `failWrite()` discards it. A crash mid-save leaves the last good file. `notebook.properties`, `folders.txt`, `folder-colors.txt` and `search.txt` use `AtomicFile` too (`androidx.core.util.AtomicFile` in `NotebookStore`).
- **Unreadable files are kept aside.** If `PageFile.read` throws (anything except "file not found"), the file is **renamed** to `<name>.unreadable-<millis>` and never overwritten, then the notebook opens empty. So a bug can cost the newest edits at worst, never the notes already saved. A missing file means a new notebook.
- **A failed save** (storage full, ...) keeps the previous file and posts `onSaveFailed` to the UI (`MainActivity` shows "Couldn't save “title”. Is the tablet's storage full? Your last save is safe.").
- **History** is written after the page succeeded, and is optional: any read error just means "undo starts fresh".
- Entry points: `load`, `save(snapshot)` (queued), `saveNow(snapshot)` (calling thread, for imports), `saveFresh(snapshot, onComplete)` (clears history first; used by "turn notebook"), `transformAndSave(transform, onComplete)` (read, transform, clear history, write; used to turn a closed notebook), `readNow()` / `readStrokesNow()` (read on the calling thread with no side effects; used by covers and library search), `savedAt` (the file's modification time).
- **What `snapshot()` holds**: references to the strokes and items (immutable), the page style, the view matrix and the saveable undo steps. See [Architecture](architecture.md) for when saves happen.

## Other files the app writes

| Where | What |
|---|---|
| `<files dir>/current-page.graphite` | The page saved before notebooks existed (legacy). `NotebookStore.migrateSinglePage()` renames it into a notebook called "First notes" (an endless canvas) when the library is empty. |
| `<cache dir>/exports/` | PDFs built for **Export PDF** / **Share** (emptied at the next export). Shared through the `FileProvider` (`res/xml/file_paths.xml`). |
| `<cache dir>/apks/` | Downloaded updates and plugin APKs picked from files (`Updates.apkDir`). |
| `<cache dir>/imports/<uuid>/` | Scratch space for one import; deleted afterwards. |
| `<cache dir>/plugin-io/` | Scratch files for plugin calls; purged at the next scan. |
| `<external files dir>/requests.md` | The Bug / idea list (`notes/RequestList.kt`): `- [ ] Bug · 2026-11-12 19:40 · where · text`, ticked `[x]` when fixed, never deleted. |

## Preferences (`SharedPreferences`)

| File | Class | Keys |
|---|---|---|
| `look` | `ui/theme/Color.kt` `Accent`; `MainActivity` | `accent` (`AccentTheme` name), `theme_mode` (`ThemeMode` name; default `DARK`), `page_theme_mode` (`PageThemeMode` name; default `DARK`), `first_launch_done` (`FIRST_LAUNCH_DONE_KEY`, in `ui/LibraryLogic.kt`) |
| `view` | `ui/ViewSettings.kt` | `zoom_presets`, `angle_presets` (comma lists; defaults 50,100,200 and 0,90,-90), `zoom_locked`, `rotation_locked`, `stylus_seen`, `finger_draw` (absent until the user touches the switch), `shape_snapping` (default true), `pressure_sensitivity` (`PressureSensitivity` name), `library_sort` (`LibrarySort` name), `eraser_velocity_scaling` (default true) |
| `motion` | `ui/Motion.kt` | `speed` (`MotionSpeed` name; absent = follow Android's animation scale) |
| `toolbar` | `ui/ToolDock.kt`, `ui/ToolbarConfig.kt` | dock: `side` (`DockSide` name; default `TOP`), `along`, `float_x`, `float_y`, `collapsed`; config: `config_v1` (`v1|penCount=4|order=...|visible=...`) |
| `tools` | `ui/ToolSettings.kt` | `tools` and `pen_pool` (`;`-separated `KIND:colourHex:size:style:whole|part:LINE`), `selected`, `favourites_<KIND>` (comma-separated sizes), `recent_colors` (hex list), `pens_reset_2026_11_13` (a one-time migration flag) |
| `tabs` | `MainActivity` | `ids` (the last three opened notebook ids, newest first) |
| `folder_paper` | `ui/NewNotebookDialog.kt`, `ui/LibraryLogic.kt` | key = folder path (or `/` for the top level), value = `STYLE:KIND:portrait|landscape`; a folder without an entry inherits its parent's (`paperDefaultsFor`) |
| `plugins` | `plugins/external/PluginConsent.kt` | `enabled.<package>`, `consented.<package>` |

Conventions: values that are enums are stored by `name` and read with a safe fallback (`entries.firstOrNull { it.name == stored } ?: default`), so an older or newer version never crashes on an unknown value.

## Rules for changing storage

1. **Old files must still read.** Add a new version number, read old versions with defaults for missing fields, and write the newest. Add a test next to `PageFileTest` / `HistoryFileTest`.
2. Never rename an enum entry that is stored by name; append to enums stored by ordinal.
3. Never delete files outside `.trash/` through anything but `TrashGuard`.
4. Writes of anything a user would miss go through `AtomicFile`.
5. File work belongs on `SAVE_THREAD` (pages and history) or the `io` executor (library files), never on the main thread, and never on the pen path.
