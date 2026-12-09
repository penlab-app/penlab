# Data model

This page describes the data that crosses between PenLab and a plugin: the coordinate system, colours, strokes, page items, the request and result JSON, and the files that travel beside it.

A plugin app uses only the types in the `plugin-sdk` module (package `dev.penlab.sdk`): `SdkStroke`, `SelectionItem`, `ResultItem`, `PluginResult` and friends. PenLab converts to and from them. The types in `plugin-api` (package `dev.penlab.plugin`) are the host-side mirror of the same data and are described at the [end of this page](#host-side-types-plugin-api) so you can follow what PenLab does with your answer. You never import them in a plugin app.

## Coordinates and units

**Everything is in millimetres of paper.** Pen widths, positions, sizes and page sizes use the same unit. You never see PenLab's internal units (10 per millimetre on notebook pages); PenLab converts when it reads and writes your data.

### Notebook space

Positions are in the notebook's own space:

- `x` is measured from the left edge of the page, to the right.
- `y` is measured from the top of the **first** page, downwards.
- Pages are stacked top to bottom, with a **12 mm gap** between them.
- Origin is the top-left corner of the first page.

For a notebook with pages `heightMm` tall, page number `i` (0-based) starts at

```text
top(i) = i * (heightMm + 12)
```

and the page containing a given `y` is `floor(y / (heightMm + 12))`. All pages of a notebook have the same size. The size is in `PageInfo.widthMm` / `heightMm` of every request (an A4 portrait page is 210 x 297; a notebook made from an imported PDF has that PDF's page size).

```text
        x ->
   (0,0) +---------------------+
     y   |      page 0         |  height = H
     |   |                     |
     v   +---------------------+  y = H
         |   12 mm gap         |
         +---------------------+  y = H + 12   = top(1)
         |      page 1         |
         +---------------------+
```

### Endless canvases

An endless canvas has no pages. The origin is the canvas origin and "millimetre" means a millimetre of the tablet's screen, from the screen's reported dots per inch. `PageInfo.widthMm` and `heightMm` are then the size of the visible area, not of a page, and `pageIndex` is meaningless. Write plugins so that they do not depend on page boundaries.

### Importers use page-local coordinates

An importer returns a notebook made of pages. Inside `NotebookPage`, positions are millimetres from the top-left corner of **that page**, not of the stacked notebook. PenLab adds the page's top for you.

## Colours

Colours are 32-bit ARGB integers (`0xAARRGGBB`, as `Int`).

PenLab stores ink in **paper colours**: the colour the ink has on a white page. Black ink is `0xFF000000` whatever the screen looks like. When the user has chosen a dark page, PenLab displays the same stored colours lightness-inverted, so black ink appears light. This means:

- Strokes you receive and return use paper colours. Return dark colours for ink that should read as normal handwriting.
- `selection.png` is dark ink on a transparent background, for the same reason.
- Page pictures you ask for with the `page` or `notebook` input are also paper colours on white paper, whether or not the user's page is dark. `darkPage` / `ScreenRequest.darkPage` tells you what the user is looking at, if you need it.
- A text item you add is always black paper ink at a fixed size (see [text](#text-penlabtext)), so it follows the dark page automatically.
- For a picture, `penlab.ink-image` means "dark on transparent, shown light on a dark page like handwriting", and `penlab.image` means "a photo, shown as it is".

For a highlighter, give the colour an alpha. PenLab's own highlighters use alpha `0x66`; an opaque highlighter colour from a plugin is drawn at that same 40 % (alpha `0x66`).

## Strokes

### `SdkStroke`

One finished stroke, in the SDK (`dev.penlab.sdk.SdkStroke`):

```kotlin
class SdkStroke(
  val xs: FloatArray,
  val ys: FloatArray,
  val pressures: FloatArray,
  val times: LongArray,
  val tool: String,            // "PEN" or "HIGHLIGHTER"
  val argb: Int,
  val widthMm: Float,
  val family: StrokeFamily = if (tool == "HIGHLIGHTER") StrokeFamily.HIGHLIGHTER else StrokeFamily.PRESSURE,
  val layer: Int = -1,
)
```

| Field | Meaning | Notes |
|---|---|---|
| `xs`, `ys` | One entry per point, millimetres, notebook space. | Same length. A point whose x or y is `NaN` or infinite is dropped when encoding. A stroke with no usable point is left out. |
| `pressures` | One per point, 0 to 1. | Use `-1` for "the pen gave none". May be empty. PenLab clamps values above 1. |
| `times` | One per point, milliseconds since the stroke began. | May be empty: PenLab then invents an even pace (8 ms between points). Values never go backwards: the encoder and PenLab both enforce that. |
| `tool` | `"PEN"` or `"HIGHLIGHTER"`. | Derived from `family` when strokes come back from PenLab. |
| `argb` | The stored (paper) colour. | See [colours](#colours). |
| `widthMm` | Pen width in millimetres of paper. | PenLab clamps it to 0.05 .. 50 mm. |
| `family` | Which pen. | See the table below. |
| `layer` | 0-based layer. | `-1` means "the notebook's current layer". Values beyond the notebook's layers are clamped. |

`pointCount` is a convenience property (`xs.size`).

### Pen families

`StrokeFamily` carries the names PenLab saves in its page files:

| Constant | `id` | `code` | Look |
|---|---|---|---|
| `PRESSURE` | `pressure` | 0 | Round tip whose width follows pressure. PenLab's default pen. |
| `BALLPOINT` | `ballpoint` | 1 | Round tip, one width however hard the pen presses. |
| `FOUNTAIN` | `fountain` | 2 | Flat nib held at an angle: thin and thick by direction, wider with pressure. |
| `HIGHLIGHTER` | `highlighter` | 3 | Wide and see-through, drawn under the ink of its layer. |

An unknown code or id reads as `PRESSURE` (`StrokeFamily.fromCode`, `fromId`; `pen` is read as `PRESSURE` too).

### What PenLab gives you in a request

!!! note "Family and layer are not filled in on the way out"
    In the strokes PenLab sends to you (`strokes.json` and `PluginCall.strokes()`), the `tool` is correct but `family` is always `pressure` or `highlighter`, and `layer` is always `-1`, whatever pen and layer the user used. Strokes you *return* may use all four families and any layer.

Strokes in a selection are only those that are selected **and** on a visible layer. Strokes on hidden layers are not sent.

### `strokes.json`

The selected strokes arrive as a request file named `strokes.json`:

```json
{
  "strokes": [
    {
      "tool": "PEN",
      "family": "pressure",
      "layer": -1,
      "argb": -16777216,
      "widthMm": 0.4,
      "xs": [10.0, 10.5, 11.2],
      "ys": [20.0, 20.4, 21.0],
      "pressures": [0.4, 0.6, 0.5],
      "times": [0, 8, 16]
    }
  ]
}
```

`argb` is the signed 32-bit integer (`0xFF000000` is `-16777216`). Read it with `PluginCall.strokes()` or `StrokesJson.decode(text)`; you rarely parse it yourself.

### Strokes file (`PLNK`) for results

JSON is too large for thousands of strokes, so strokes you **return** travel as a compact binary file. The SDK writes it for you when you return `PluginResult.Items(items, strokes)` or `NotebookPage(strokes = ...)`. You only need the layout if you talk to the bridge without the SDK.

`StrokesBinary` (version 1), big-endian:

```text
4 bytes   magic "PLNK"
u16       format version (1)
u32       section count
per section:                        (a page of an imported notebook; a page-action result has one section)
  u32     stroke count
  per stroke:
    u8    family code               0 pressure, 1 ballpoint, 2 fountain, 3 highlighter
    u8    flags                     bit 0: pressures follow, bit 1: times follow
    i32   argb
    f32   width                     millimetres
    i32   layer                     0-based, or -1 for the notebook's current layer
    u32   point count n
    n x (f32 x, f32 y)              millimetres
    n x f32 pressure                only with flag 0; 0..1, or -1 for none
    n x u32 time                    only with flag 1; milliseconds since the stroke began
```

Limits a reader enforces: 2,000,000 strokes in total, 2,000,000 points per stroke, 100,000 sections. A reader rejects a newer version number, a bad count or a file that ends early, and PenLab treats that as a malformed answer (see [bridge](bridge.md#what-happens-when-something-goes-wrong)). PenLab accepts a strokes file of at most 64 MB (about four million points).

`StrokesBinary` has `encode`, `encodeSections`, `decode` and `decodeSections`.

### How PenLab places returned strokes

PenLab converts your strokes into the same ink objects the pen makes, so they save in the normal page file and behave like handwriting: they erase, select, move and are found by handwriting search. Pen widths and positions are multiplied by the notebook's units per millimetre; layers are clamped to the notebook's layers; the strokes are sorted so layer 0 is at the bottom and, within a layer, highlighters sit under ink.

## Page items

A page item is an object on the page that is not ink.

### Type ids

`typeId` says what the item is. Three are PenLab's own and PenLab turns them into real, permanent page content:

| Constant | Value | Meaning |
|---|---|---|
| `PenLabBridge.TYPE_TEXT` | `penlab.text` | A typed text box. |
| `PenLabBridge.TYPE_IMAGE` | `penlab.image` | A picture (a photo). Shown as it is. |
| `PenLabBridge.TYPE_INK_IMAGE` | `penlab.ink-image` | A picture that is ink: dark on transparent, shown light on a dark page. |

Any other `typeId` is stored with its payload untouched and drawn as a plain grey box. Plugin apps cannot supply a drawing for their own type (the drawing hook, `PageItemType`, exists only inside the app), so a custom `typeId` is only useful as an opaque marker. Prefer the three standard types.

A `typeId` must be non-empty and a single line (no newline).

### `SelectionItem` (what you receive)

One selected item, in the request's `selection.items` (and in `ScreenRequest.selectionItemsJson`). Items without an id are not listed.

| Field | Type | Meaning |
|---|---|---|
| `id` | String | Stable id of the item in the notebook. Use it in a result's `replaces`. |
| `typeId` | String | One of the three types above, or a plugin's own id. |
| `boundsMm` | `FloatArray` of 4 | `[left, top, right, bottom]`, the **unrotated** box in notebook millimetres. |
| `rotationDeg` | Float | The item's turn in degrees about its centre (0 if none). |
| `file` | String? | Name of the request file with the original picture (pictures only; see below). |
| `mimeType` | String? | What `file` is: `image/png`, `image/jpeg`, `image/gif`, `image/webp`, `image/bmp`, or `application/octet-stream`. |
| `text` | String? | The text of a text item. |

`isPicture` is true for `penlab.image` and `penlab.ink-image`.

The box is the rectangle before the item is turned, the same convention a result uses, so you can hand `boundsMm` and `rotationDeg` straight back.

**Pictures.** PenLab sends the original picture, not a rendering. A picture whose long side is over 2048 px (`PenLabBridge.ITEM_PICTURE_MAX_SIDE`) is scaled down to 2048 px (re-encoded as PNG if it was a PNG or has transparency, else JPEG at quality 92); a smaller one is sent unchanged. At most 8 picture files go with one call (`MAX_ITEM_FILES`), each at most 32 MB (`MAX_ITEM_FILE_BYTES`). Any further picture, or one that cannot be read, is listed with `file = null`: fall back to `selection.png` for it. Read a picture with `PluginCall.itemBytes(item)` or `itemInputStream(item)`.

**Version check.** An older PenLab sends no items. `PluginRequest.itemsFormat` is `0` there (`canReplaceItems` is false). Check it before relying on `selectionItems` or `replaces`.

### `ResultItem` (what you return)

One item you ask PenLab to put on the page:

```kotlin
class ResultItem(
  val typeId: String,
  val boundsMm: FloatArray,       // left, top, right, bottom
  val text: String? = null,
  val data: ByteArray? = null,    // picture bytes (or a custom payload)
  val file: String? = null,       // set by PenLab when it reads a result; leave null
  val replaces: String? = null,
  val rotationDeg: Float = 0f,
)
```

Two factory functions cover the usual cases:

```kotlin
ResultItem.text(text, left, top, right, bottom, rotationDeg = 0f, replaces = null)
ResultItem.image(png, left, top, right, bottom, ink = false, rotationDeg = 0f, replaces = null)
```

`image(...)` takes PNG or JPEG bytes; `ink = true` makes it a `penlab.ink-image`.

| Field | Rules |
|---|---|
| `boundsMm` | `[left, top, right, bottom]` of the **unrotated** box. PenLab then turns it about its centre by `rotationDeg`. Must have four numbers. |
| `rotationDeg` | Degrees. A value that is not a finite number counts as 0. |
| `replaces` | See below. |

#### Text (`penlab.text`)

- The text is UTF-8. Colour (black paper ink) and font size (5 mm) are fixed; a plugin cannot style text.
- The box is taken from `left`, `right` and `top`. The width is `right - left`; if that is not positive, the box is 60 mm wide, centred on the middle of `left` and `right`. The **height is measured by PenLab** from the text, so `bottom` is ignored.
- If PenLab has to scale the result down (see [placement](bridge.md#where-the-result-lands)), the font size shrinks too, but never below 2.8 mm.

#### Pictures (`penlab.image`, `penlab.ink-image`)

- The bytes must be an image Android can decode (PNG or JPEG). A picture that cannot be decoded is dropped without a message (PenLab logs it). A picture item with no bytes at all is a malformed answer.
- PenLab saves the picture inside the notebook's own `images/` folder, so it still draws, exports and survives after your plugin is uninstalled. Largest accepted picture: 8 MB.
- With a box that has area, the picture is stretched to exactly that box. PenLab does not keep its aspect ratio, so compute the box from the picture's size.
- With an empty box (`right <= left` or `bottom <= top`), the picture is 60 mm wide at its own aspect ratio, centred on the middle of `left` and `right` / `top` and `bottom`. If the item also `replaces` another, it keeps the old item's position and turn and is fitted inside the old box.

#### Vector ink (`penlab.ink-image` as SVG)

A PenLab whose `hostFeatures` include `PenLabBridge.FEATURE_VECTOR_INK` (`"vector-ink"`) also takes an ink picture as SVG:
build it with `ResultItem.vectorInk(svg, left, top, right, bottom, replaces = ...)`. PenLab keeps the SVG in the
notebook's `images/` folder and draws it as filled paths in the ink colour, so it stays sharp at any zoom and in PDF
exports. An older PenLab drops an SVG without a word: check the feature first and send a PNG (`ResultItem.image`) there.

PenLab reads a flat subset of SVG, nothing more:

- `<svg viewBox="minX minY width height">` (or `width` and `height` when there is no `viewBox`) sets the coordinates;
- every `<path d="...">` and `<rect x y width height>` is filled. Each may carry one `transform`: `matrix(a,b,c,d,e,f)`,
  `translate(x[,y])` or `scale(sx[,sy])`, in the svg's own coordinates. Flatten groups into each shape's matrix: groups,
  `<use>`, styles, strokes and colours are ignored, and a shape with any other transform is left out;
- `<metadata id="penlab-source" data-type="latex">...</metadata>` (escaped text) names what the picture was made from.
  PenLab does not read it; it stays in the file.

At most 4 MB and 20,000 shapes. The box works as for any picture (stretched to it; compute it from the view box).

PenLab trims the picture to its ink when it is placed: the view box shrinks to the box the shapes cover (curves count by
their control points) and the page item to the matching part of your box, turned with it. So a typeset equation's item
hugs its glyphs, not the typesetter's line height and margins, and a plugin need not trim it first. The file that comes
back to a screen is the trimmed one. On the page the equation is picked up by its glyphs (a tap in a gap reaches what is
under it; a lasso loop must cover enough of the glyphs, as for handwriting, and a lasso line must cross them), and selected on its own it shows as a film wrapped round the glyphs instead of a box.

A selected vector picture comes back to a screen that declared the `items` input as its file, with `mimeType`
`image/svg+xml`, unchanged. So a plugin can read its own `penlab-source`, let the user edit the equation, and send the
new one with `replaces` set to the item's `id`.

#### `replaces`

`replaces` is the `id` of a selected item listed in **this call's** request. PenLab removes that item and puts the new one at the same place in the stacking order, in the same single undo step as the rest of the result, and the new item takes over the selection. The old picture file stays in the notebook's `images/` folder because undo needs it.

PenLab honours it only for ids this call listed, and each id once. Anything else (an unknown id, an id from another call, a second item naming the same id, or an item the user deleted meanwhile) is ignored and the item is simply added. A plugin cannot delete things it was not given. For a screen, `replaces` works only if the screen declared the `items` input.

Plugins that replace should check `PluginRequest.canReplaceItems` first and otherwise add their result next to the original.

## Wire format

This is the JSON PenLab sends and the JSON you return. The SDK reads and writes it for you (`PluginRequest`, `ResultCodec`); read this section for what is in it and how to talk to the bridge without the SDK.

### Request

`PluginRequest` is what `PluginCall.request` holds. Its JSON:

```json
{
  "apiVersion": 2,
  "strokesFormat": 1,
  "itemsFormat": 1,
  "capabilityId": "count",
  "page": {
    "notebookId": "3f2a1c9e-...",
    "pageIndex": 0,
    "widthMm": 210.0,
    "heightMm": 297.0,
    "darkPage": false
  },
  "selection": {
    "boundsMm": [30.0, 40.0, 120.0, 90.0],
    "strokeCount": 12,
    "itemCount": 1,
    "imageFile": "selection.png",
    "strokesFile": "strokes.json",
    "items": [
      { "id": "9b1c...", "typeId": "penlab.image", "boundsMm": [30.0, 40.0, 80.0, 70.0],
        "rotationDeg": 20.0, "file": "item-0", "mimeType": "image/jpeg" },
      { "id": "4e07...", "typeId": "penlab.text", "boundsMm": [30.0, 75.0, 120.0, 90.0],
        "rotationDeg": 0.0, "text": "Remember to check units" }
    ]
  }
}
```

| Key | Type | Present | Meaning |
|---|---|---|---|
| `apiVersion` | int | always | The bridge version (2). |
| `strokesFormat` | int | always | The newest strokes-file version PenLab reads (`StrokesBinary.VERSION`, 1). `0` from an older PenLab, which would ignore a strokes file and place no ink. |
| `itemsFormat` | int | always | The newest items format PenLab speaks (`PenLabBridge.ITEMS_FORMAT`, 1). Sent as 0 for importers and media calls. |
| `capabilityId` | string | always | Your capability's `id`. |
| `page` | object | page actions, media `command` | See `PageInfo` below. Not sent to importers or to media `seek`. |
| `selection` | object | page actions with something selected | See `SelectionInfo` below. Absent when nothing is selected. |
| `source` | object | importers | The file to read. |
| `command`, `ref`, `positionMs`, `recordingIndex` | | media calls | See [media](media.md). |

**`PageInfo`** (`page`):

| Field | Meaning |
|---|---|
| `notebookId` | An opaque id of the open notebook. It stays the same for that notebook. |
| `pageIndex` | 0-based number of the page the user is on. |
| `widthMm`, `heightMm` | That page's size in millimetres. |
| `darkPage` | Whether the page is dark. **Page actions always receive `false`**: PenLab only knows it for screens. Do not rely on it in a page action. |

**`SelectionInfo`** (`selection`):

| Field | Meaning |
|---|---|
| `boundsMm` | `[left, top, right, bottom]` of everything selected, notebook millimetres. |
| `strokeCount` | Number of selected strokes. |
| `itemCount` | Number of selected page items (including ones that are not listed in `items`). |
| `imageFile` | Request file name of the selection picture, or absent. |
| `strokesFile` | Request file name of the strokes, or absent. |
| `items` | Listed items; empty and omitted from an older PenLab or when none have ids. |

**`SourceInfo`** (`source`, importers only):

| Field | Meaning |
|---|---|
| `displayName` | The file's name as the user sees it. |
| `mimeType` | MIME type PenLab determined (from the extension first, then the provider's report; `application/octet-stream` if unknown). |
| `suggestedTitle` | The file name without its extension: a good default for the notebook title. |
| `file` | Name of the request file holding the bytes (`source`). |

### Request files

Large things are never inside the JSON. They are files, named in the JSON and sent as `ParcelFileDescriptor`s next to it.

| File name | Constant | Content | When |
|---|---|---|---|
| `selection.png` | `PenLabBridge.FILE_SELECTION_IMAGE` | Picture of exactly the selected ink and items, dark ink on transparent, at most 1200 px on the long side. | Page action with a selection. |
| `strokes.json` | `PenLabBridge.FILE_STROKES` | The selected strokes (see above). | Page action with a selection. |
| `item-0`, `item-1`, ... | `PenLabBridge.itemFileName(n)` | The original picture of a selected photo. | Page action with selected pictures. |
| `source` | `PenLabBridge.FILE_SOURCE` | The file the user chose. | Importer. |

`PluginCall` reads them: `selectionImage()`, `strokes()`, `itemBytes(item)`, `itemInputStream(item)`, `source()`, plus the general `readBytes(name)` and `inputStream(name)`. `readBytes` fails with an `IOException` beyond 64 MB (`PluginFiles.MAX_BYTES`) unless you pass another limit.

### Result

What you return is a `PluginResult`. Its JSON, in the `result` entry of the Bundle `IPenLabPlugin.run` returns, is `{"type": ..., ...}`:

| Kotlin | `type` | JSON fields | What PenLab does |
|---|---|---|---|
| `PluginResult.Items(items, strokes)` | `items` | `items` (array), optional `strokesFile` | Places them as one undo step. |
| `PluginResult.Text(text)` | `text` | `text` | Shows a dialog titled "Plugin result". |
| `PluginResult.Message(message)` | `message` | `message` | A short message (snackbar). |
| `PluginResult.None` | `none` | | Nothing. |
| `PluginResult.Error(message)` | `error` | `message` | Shows the message as "Name: message". The plugin stays on. |
| `PluginResult.Rename(title)` | `rename` | `title` | Renames the open notebook (see below). |
| `PluginResult.OpenNotebook(target)` | `open` | `notebookId`, `folder`, `title`, `createIfMissing`, `pageIndex`, `pageStyle`, `landscape`, `items`, optional `strokesFile` | Opens (or creates) a notebook and optionally jumps to or appends a page (`FEATURE_OPEN_TARGET`). |
| `PluginResult.Notebook(notebook)` | `notebook` | See below | Importers only. |

An unknown `type` is a malformed answer and switches the plugin off.

Item JSON inside an `items` result:

```json
{ "typeId": "penlab.text", "boundsMm": [30.0, 95.0, 120.0, 110.0], "text": "Result: 42", "rotationDeg": 0, "replaces": "4e07..." }
```

`rotationDeg` is written only when it is not zero. A picture's bytes are never in the JSON: the item names a result file in `file` (`item-0`, `item-1`, ... in a page-action result, `p<i>-item-<n>` in a notebook result, where `i` is the page).

**Rename.** `Rename` renames the open notebook. PenLab cleans the title first: control characters and line breaks become spaces, runs of spaces collapse, the ends are trimmed and the title is cut to 80 characters. If nothing is left, the user sees "Name suggested an empty name." instead. A page action's result may carry `Rename` as well, even though the SDK's comment says "a screen's answer"; for a screen, check `ScreenRequest.hostFeatures` for `rename` first (an older PenLab treats the unknown type as a malformed answer).

**Notebook (importers).**

```json
{
  "type": "notebook",
  "title": "Imported sheet",
  "pageWidthMm": 210.0,
  "pageHeightMm": 297.0,
  "pdfFile": "pdf",
  "strokesFile": "strokes.bin",
  "pages": [
    { "backgroundPdfPage": 0, "items": [ ... ] },
    { "backgroundPdfPage": -1, "items": [ ... ] }
  ]
}
```

In Kotlin:

```kotlin
class NotebookResult(
  val title: String,
  val pageWidthMm: Float,
  val pageHeightMm: Float,
  val pages: List<NotebookPage>,
  val backgroundPdf: File? = null,
  val backgroundPdfName: String? = null,   // set when PenLab reads a result
  val strokesName: String? = null,         // set when PenLab reads a result
)

class NotebookPage(
  val backgroundPdfPage: Int = -1,         // page of backgroundPdf under this page, -1 = plain paper
  val items: List<ResultItem> = emptyList(),
  val strokes: List<SdkStroke> = emptyList(),
)
```

- `backgroundPdf` is a file of yours (any readable `File`). It travels as the result file `pdf` (`PenLabBridge.FILE_PDF`) and PenLab moves it into the new notebook. If no page uses a PDF page (all `-1`), the PDF is not used.
- All pages' strokes go in one strokes file, section *i* for page *i*. A strokes file with more sections than the notebook has pages is a malformed answer.
- PenLab creates the layers the strokes name (at most 16). Without strokes the notebook has one layer.
- An empty `pages` list means there is nothing to make a notebook from, and the import fails.

### Files in a result

Result files travel as `ParcelFileDescriptor`s in the returned Bundle (page actions and importers) or as content URIs (screens). The SDK handles both. Limits PenLab applies to what it reads:

| What | Limit |
|---|---|
| Picture (`penlab.image`, `penlab.ink-image`) | 8 MB |
| Payload of a custom `typeId` | 1 MB |
| Strokes file | 64 MB |
| Notebook title (from `Rename`) | 80 characters |

A file larger than its limit, or a file the JSON names but the result does not contain, is a malformed answer.

## Limits at a glance

| Limit | Value | Where it applies |
|---|---|---|
| Manifest size | 256 KB | Reading `penlab_plugin.json` |
| Selection picture | 1200 px on the long side | `selection.png` |
| Selected-picture files per call | 8, each at most 32 MB, long side at most 2048 px | `item-<n>` |
| Page picture | 1400 px wide JPEG (quality 90) | `page` input |
| Notebook pictures | at most 60 pages, 900 px wide JPEG | `notebook` input |
| Result picture | 8 MB | `penlab.image`, `penlab.ink-image` |
| Result custom payload | 1 MB | other type ids |
| Result strokes file | 64 MB, 2,000,000 strokes, 2,000,000 points each | `strokesFile` |
| Pen width | 0.05 to 50 mm (clamped) | Returned strokes |
| Imported layers | 16 | Importer strokes |
| Rename title | 80 characters | `Rename` |
| Page action time | 60 s | Binding plus call |
| Importer time | 180 s | Binding plus call |

## Host-side types (`plugin-api`)

These live in `plugin-api/src/main/kotlin/dev/penlab/plugin/Data.kt`. Plugin apps do not use them, but PenLab's own adapters convert your data into them, and they are the vocabulary of the in-process API.

| Type | Fields | Counterpart in the SDK |
|---|---|---|
| `Tool` | `PEN`, `HIGHLIGHTER` | `SdkStroke.tool` (a string) |
| `PluginStroke` | `xs`, `ys`, `pressures`, `times`, `tool`, `argb`, `widthMm`, `family` (a string), `layer` | `SdkStroke` |
| `PageRef` | `notebookId`, `pageIndex`, `widthMm`, `heightMm` | `PageInfo` (without `darkPage`) |
| `PluginItem` | `typeId`, `boundsMm` (`RectF`), `payload` (`ByteArray`), `id`, `rotationDeg`, `unrotatedBoundsMm`, `replaces` | `SelectionItem` and `ResultItem` |
| `Selection` | `strokes`, `items`, `boundsMm`, `bitmap`, `imageFiles` | `SelectionInfo` plus the request files |
| `Result` | `Items`, `Text`, `Message`, `None`, `Rename` | `PluginResult` |

One difference matters if you read PenLab's source. In a host-side `Selection`, `PluginItem.boundsMm` is the **axis-aligned box of the turned item**, and `unrotatedBoundsMm` is the exact rectangle. On the bridge, `SelectionItem.boundsMm` is always the unrotated box. Use the bridge's convention in a plugin app.
