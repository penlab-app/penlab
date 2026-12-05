# Capabilities

A capability is one thing your plugin adds to PenLab. You list capabilities in the [manifest](manifest.md); PenLab shows them in its menus and calls your plugin when the user uses them.

## At a glance

| Kind | What it is | Where the user finds it | Your code receives | You return |
|---|---|---|---|---|
| [`pageAction`](#page-actions) | A button that works on the selection or the page | Lasso **More** menu, file menu | Selection (strokes, items, picture), page info | Items, strokes, text, a message, a rename, or nothing |
| [`screen`](#screens) | Your own activity, opened for a result | Lasso **More** menu, toolbar **More** panel, file menu, top bar, or library folder menu | The same, plus optional page, notebook, item, or folder-listing inputs | The same as a page action, plus opening/creating a notebook |
| [`importer`](#importers) | Reads a file type into a new notebook | The library's **Import** | The file | A notebook |
| [`media`](media.md) | Records or plays media in step with writing | File menu, toolbar **More** panel or top bar | Commands from PenLab | Status |
| [`recogniser`](#recognisers) | Reserved | Nowhere yet | | |

Plugin apps cannot add exporters, new page-item drawings, settings screens, panels or stroke listeners. See [what plugin apps cannot do](#what-plugin-apps-cannot-do).

## Where entries appear

PenLab draws each plugin's entries in a card headed by the plugin's `name` with a small "Plugin" tag, so users can tell what PenLab does from what an add-on does. The menus in question:

| Place | How the user opens it | What can be listed there |
|---|---|---|
| **Lasso More menu** | Select something with the lasso, then tap **More** in the selection bar | `pageAction` with `selection` `required` or `any`; `screen` with `placement` `selectionMenu` |
| **File menu** | The **⋮** (File options) button at the top left of an open notebook | `pageAction` with `selection` `none` or `any`; `screen` with `placement` `fileMenu`; `media` with `placement` `fileMenu` |
| **Toolbar More panel** | The **More** cell of the toolbar, Plugins group | `screen` with `placement` `moreMenu` (the default); `media` with `placement` `moreMenu` |
| **Top bar** | A button of its own at the right of the top bar, beside search | `screen` with `placement` `topBar`; `media` with `placement` `topBar` |
| **Library folder menu & header** | A folder's **⋮** menu in the library, and the header bar when inside a folder | `screen` with `placement` `folderMenu` (unlocks first if the folder is locked) |
| **Library Import** | **Import** in the library; also folder import | `importer` |

Summary by manifest value:

| `kind` | Setting | Appears in |
|---|---|---|
| `pageAction` | `selection: "required"` | Lasso More menu |
| `pageAction` | `selection: "none"` | File menu |
| `pageAction` | `selection: "any"` (default) | Lasso More menu **and** file menu |
| `screen` | `placement: "selectionMenu"` | Lasso More menu |
| `screen` | `placement: "moreMenu"` (default) | Toolbar More panel |
| `screen` | `placement: "fileMenu"` | File menu |
| `screen` | `placement: "topBar"` | Top bar button |
| `screen` | `placement: "folderMenu"` | Library folder **⋮** menu and folder header |

!!! warning "`selection` decides where the entry is listed, not what it receives"
    PenLab builds the request from whatever is selected at the moment the user taps, and it does not check the manifest's `selection` value then. An entry listed in the file menu (`none` or `any`) can therefore receive a selection if the user still has one. Handle both cases whatever you declared, and use the `selection` field only to choose where the button shows up.

Only one plugin action or screen runs at a time. While one is running, PenLab shows "Running “Label”…" with a **Cancel** action and ignores other plugin taps.

### Icons and menu entries

An entry's icon comes from the manifest's `icon` (see [icons](manifest.md#icons)). Without one, PenLab picks a fallback, and that fallback depends on the menu:

- File menu and toolbar More panel: a general idea icon, or a recording icon if the label contains "record", "audio" or "mic".
- Lasso More menu: it looks at your capability id and label. Words such as "latex", "tex", "math" or "equation" get a function icon; "diagram", "figure", "geometry" or "clean" get a shapes icon; anything else a sparkle icon. Because the matching is by substring, a label such as "Extract text" matches "tex".
- Top bar: the general idea icon.

The simple rule is to always give an `icon`.

## Page actions

A page action is the simplest capability: PenLab sends your service the selection, you compute something, you return a result.

**Manifest**

```json
{ "kind": "pageAction", "id": "measure", "label": "Measure selection",
  "icon": "@drawable/ic_measure", "selection": "required" }
```

**Request.** Your service's `onRun` is called with `call.capabilityId == "measure"` and

- `call.request.page`: `notebookId`, `pageIndex`, `widthMm`, `heightMm` (`darkPage` is always false here),
- `call.request.selection`: bounds, counts, and the file names below; null when nothing is selected,
- `call.strokes()`, `call.selectionImage()`, `call.selectionItems`, `call.itemBytes(item)`.

See the [data model](data-model.md) for every field, the coordinate system and the limits.

**Result.** Return a `PluginResult`:

| Return | Effect |
|---|---|
| `PluginResult.Items(items, strokes)` | Places them as one undo step. Items and strokes are in notebook millimetres. |
| `PluginResult.Text(text)` | Dialog "Plugin result". |
| `PluginResult.Message(text)` | A short message. |
| `PluginResult.Error(text)` | The message "“Name”: text"; the plugin stays on. |
| `PluginResult.Rename(title)` | Renames the open notebook. |
| `PluginResult.None` | Nothing. |

A `PluginResult.Items` whose lists are both empty does nothing.

**Placement.** With nothing selected, results are centred on the visible part of the page and scaled down if they are very large. With a selection they go where their millimetres say, and are scaled down if much larger than the selection. See [where the result lands](bridge.md#where-the-result-lands).

**Time.** 60 seconds, counting from the tap, binding included. Return as soon as you can; if you need longer, use a [screen](#screens).

### Example: label the selection with its size

An invented example that reads the selection's bounds and places a text box under it.

```kotlin
import dev.penlab.sdk.PenLabPluginService
import dev.penlab.sdk.PluginCall
import dev.penlab.sdk.PluginResult
import dev.penlab.sdk.ResultItem
import java.util.Locale

class MeasureService : PenLabPluginService() {
  override fun onRun(call: PluginCall): PluginResult {
    if (call.capabilityId != "measure") return PluginResult.Error("Unknown capability ${call.capabilityId}")
    val bounds = call.request.selection?.boundsMm ?: return PluginResult.Error("Select something first.")
    val (left, top, right, bottom) = bounds            // millimetres, notebook space
    val label = String.format(Locale.US, "%.0f x %.0f mm", right - left, bottom - top)
    // A text box 2 mm below the selection. PenLab measures the height itself, so `bottom` is ignored.
    return PluginResult.Items(listOf(ResultItem.text(label, left, bottom + 2f, right, bottom + 10f)))
  }
}
```

### Example: return real ink

Strokes you return behave like handwriting (they erase, select and are searched). Check `strokesFormat` first, because an older PenLab would ignore them.

```kotlin
import dev.penlab.sdk.SdkStroke
import dev.penlab.sdk.StrokeFamily

override fun onRun(call: PluginCall): PluginResult {
  if (call.request.strokesFormat < 1) return PluginResult.Error("Update PenLab to place ink.")
  val bounds = call.request.selection?.boundsMm ?: return PluginResult.Error("Select something first.")
  val underline = SdkStroke(
    xs = floatArrayOf(bounds[0], bounds[2]),
    ys = floatArrayOf(bounds[3] + 2f, bounds[3] + 2f),
    pressures = floatArrayOf(),           // empty: no pressure data
    times = longArrayOf(),                // empty: PenLab invents an even pace
    tool = "PEN",
    argb = 0xFFC62828.toInt(),            // a paper colour: how the ink looks on white paper
    widthMm = 0.6f,
    family = StrokeFamily.BALLPOINT,
  )
  return PluginResult.Items(items = emptyList(), strokes = listOf(underline))
}
```

### Example: replace a selected picture

The selected photo's original arrives as a file. Return a new picture with `replaces` set to its id, and PenLab swaps it in place in the same undo step.

```kotlin
override fun onRun(call: PluginCall): PluginResult {
  val photo = call.selectionItems.firstOrNull { it.isPicture && it.file != null }
    ?: return PluginResult.Error("Select a picture.")
  if (!call.request.canReplaceItems) return PluginResult.Error("Update PenLab to replace pictures.")
  val original = call.itemBytes(photo) ?: return PluginResult.Error("Could not read the picture.")
  val edited: ByteArray = process(original)          // your image work: PNG or JPEG bytes out
  val b = photo.boundsMm
  return PluginResult.Items(
    listOf(ResultItem.image(edited, b[0], b[1], b[2], b[3], rotationDeg = photo.rotationDeg, replaces = photo.id))
  )
}
```

Pass an empty box (`0f, 0f, 0f, 0f`) to keep the old item's position and turn and fit the new picture inside the old box. Keep the output's aspect ratio equal to the original's if you give an explicit box, because PenLab stretches the picture to the box.

## Screens

A screen is an activity of yours. Use one when you need your own interface (a chat, a form, a long job with progress), or when you need the page or notebook rendered as pictures.

**Manifest**

```json
{ "kind": "screen", "id": "panel", "label": "Demo panel",
  "activity": ".PanelActivity", "placement": "moreMenu", "icon": "@drawable/ic_panel",
  "inputs": ["page"] }
```

**Your activity** must be declared with `android:exported="true"`, because PenLab starts it by component name. Because any app can start an exported activity, begin with the caller check and read the request:

```kotlin
class PanelActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (!PenLabScreenContract.isCalledByPenLab(this)) { finish(); return }
    val request = PenLabScreenContract.readRequest(intent)
    val theme = PenLabScreenContract.theme(intent)
    // ... build the UI; match theme.darkUi and theme.accentArgb if you like ...
  }
}
```

**What the screen receives:** the notebook and page facts, the selection (when there is one), the theme, and, if you declared them in `inputs`, pictures. Every extra is listed in the [bridge page](bridge.md#what-the-activity-receives).

| `inputs` value | What PenLab prepares | `ScreenRequest` field |
|---|---|---|
| `page` | The current page as a JPEG, 1400 px wide, paper colours on white. | `pageImage` |
| `notebook` | The written pages as JPEGs, at most 60, 900 px wide, with their 1-based numbers. | `notebookImages`, `notebookPages` |
| `items` | The selected items as JSON plus their original pictures; lets your result use `replaces`. | `selectionItemsJson`, `selectionItemFiles` |
| `folderNotebooks` | Read-only metadata (`id`, `title`, `folder`, `pageCount`, `modified`) of notebooks under `folderRoot` (never ink, text, or images). Settings tells the user your plugin reads notebook names. | `folderRoot`, `folderNotebooksJson` |

Declare an input only on the capability that needs it. A `notebook` input renders up to 60 pages every time the screen opens.

**Answer** with a result and finish:

```kotlin
val result = PluginResult.Items(listOf(ResultItem.text("Hello", 0f, 0f, 60f, 15f)))
setResult(RESULT_OK, PenLabScreenContract.resultIntent(this, result))
finish()
```

Pressing back or finishing without `RESULT_OK` places nothing. The accepted results are the same as for a page action (`Items`, `Text`, `Message`, `Error`, `Rename`, `None`); a notebook result is invalid for a screen.

### Example: read the page picture

```kotlin
// manifest: "inputs": ["page"]
val request = PenLabScreenContract.readRequest(intent)
val jpeg: ByteArray? = request.pageImage?.let { uri ->
  contentResolver.openInputStream(uri)?.use { it.readBytes() }
}
// jpeg is the current page, 1400 px wide. Do your work (off the main thread), then:
setResult(RESULT_OK, PenLabScreenContract.resultIntent(this, PluginResult.Text("Looks like a page.")))
finish()
```

For a complete, runnable screen, see `HelloActivity` in the [quickstart](quickstart.md#the-screen-activity).

### Renaming the notebook

A result of `PluginResult.Rename(title)` renames the open notebook. Before you send it from a screen, check that this PenLab knows it:

```kotlin
if (PenLabBridge.FEATURE_RENAME in request.hostFeatures) {
  setResult(RESULT_OK, PenLabScreenContract.resultIntent(this, PluginResult.Rename("Week 3 notes")))
}
```

An older PenLab treats the result type as malformed and switches your plugin off.

### Opening or creating a notebook

A screen may return `PluginResult.OpenNotebook(OpenNotebookTarget(...))` to open an existing notebook (by `notebookId`, or falling back to `folder` + `title`) or create one when `createIfMissing` is true, optionally jumping to a page or appending a new page (`OpenNotebookTarget.PAGE_APPEND`). Any `items` and `strokes` you include are placed **only** on a newly created notebook or a newly appended page — never over existing writing. If the target folder is locked, PenLab unlocks it first and cancels cleanly if the user cancels.

Check `PenLabBridge.FEATURE_OPEN_TARGET in request.hostFeatures` before returning it so an older PenLab does not treat it as malformed.

## Importers

An importer reads a file type into a new notebook.

**Manifest**

```json
{ "kind": "importer", "id": "csv", "label": "Spreadsheet (CSV)",
  "mimeTypes": ["text/csv"], "extensions": ["csv"] }
```

**How PenLab picks an importer.** The user picks files with **Import** in the library (or imports a whole folder). For each file PenLab works out a MIME type: from the file name's extension if Android knows it, otherwise what the file provider reports, otherwise `application/octet-stream`. It then asks, in registry order (PenLab's own importers first, then plugins):

1. every importer whose `mimeTypes` match, or whose `extensions` contain the file's extension;
2. if nobody claims the file, only PenLab's own importers, never a plugin.

The first importer that returns a notebook wins. An importer that answers `PluginResult.Error` or `PluginResult.None` means "I cannot read this file", and PenLab tries the next one. If none can, the user sees a message such as "“file” could not be read by the X importer." The importers' `label`s are shown in the library's Import menu.

Folder import skips any file no importer claims, and does not import a file again if a notebook with the same title already exists in that folder.

**Request.** `call.request.source` holds `displayName`, `mimeType`, `suggestedTitle` and `file`. PenLab first copies the file into a scratch folder; read it with `call.source()` (an `InputStream`) or `call.readBytes(PenLabBridge.FILE_SOURCE)`. No `page` or `selection` is sent.

**Result.** Return `PluginResult.Notebook(NotebookResult(...))`. See the [data model](data-model.md#result) for the fields, and remember that coordinates inside a page are measured from that page's top-left corner.

**Time.** 180 seconds.

### Example: a text-only importer

```kotlin
class CsvService : PenLabPluginService() {
  override fun onRun(call: PluginCall): PluginResult {
    val input = call.source() ?: return PluginResult.Error("No file.")
    val rows = input.bufferedReader().use { reader -> reader.readLines() }.take(35)
    if (rows.isEmpty()) return PluginResult.Error("The file is empty.")
    val items = rows.mapIndexed { i, row ->
      val top = 15f + i * 7f
      ResultItem.text(row.replace(",", "  |  "), 15f, top, 195f, top + 6f)
    }
    val title = call.request.source?.suggestedTitle ?: "Spreadsheet"
    return PluginResult.Notebook(NotebookResult(title, 210f, 297f, listOf(NotebookPage(items = items))))
  }
}
```

This is an invented example: it turns the first 35 lines into text boxes on one A4 page. A real importer would handle quoting, more pages, and so on.

An importer may return a background PDF (`backgroundPdf`) and real strokes per page; see [importers in the data model](data-model.md#result).

## Media

A plugin that records or plays media in step with the user's writing. It needs a second channel back to PenLab and has its own page: [media](media.md).

## Recognisers

`recogniser` is parsed from the manifest, but PenLab does nothing with it: there is no host support yet. PenLab lists it in Settings as "recogniser (not used yet)". Do not rely on it.

## What plugin apps cannot do

The in-process API in `plugin-api` (module `dev.penlab.plugin`) defines more extension points than plugin apps can reach. They are for plugins compiled into PenLab itself. This is the real status in the current code.

| Interface | Purpose | Status |
|---|---|---|
| `PageAction`, `Importer` | The in-process forms of page actions and importers. Plugin apps reach them through adapters. | Wired. |
| `Exporter` | Write a notebook as a file type. | Wired only for `application/pdf`, where PenLab's built-in PDF plugin is the exporter. There is no manifest kind for an exporter: **a plugin app cannot add one.** |
| `PageItemType` | Draw and hit-test a new kind of page object. | Defined, not wired. Items with an unknown `typeId` are stored byte for byte and drawn as a grey box. |
| `Recogniser` | Handwriting to LaTeX, text or SVG. | Defined, not wired. |
| `SettingsEntry` | A settings screen drawn by PenLab. | Defined, not wired. Keep your own settings inside your app (a screen of yours, or an Android settings activity). |
| `Panel` | A side sheet with Compose content. | Defined, not wired, in-process only. |
| `StrokeListener` | Told about strokes after the pen lifts. | Defined, not wired, in-process only. |

Beyond that, a plugin cannot draw on the live canvas, run while the user is writing, add pens or tools, change PenLab's settings, or read notebooks it was not given. All plugin calls happen after a tap on a menu entry, off the ink path.
