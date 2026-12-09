package dev.penlab.sdk

import java.io.File
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * The JSON that crosses the bridge. Every position is in millimetres of paper (see the PenLab plugin
 * spec). Large things (pictures, PDFs, stroke lists) are never inside the JSON: they are files, named
 * in the JSON and sent as ParcelFileDescriptors next to it.
 */

/** The JSON was not in the shape the contract describes. Thrown by every decoder here. */
class WireFormatException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Where a call happens: the notebook, the page the user is on, and that page's size. */
class PageInfo(val notebookId: String, val pageIndex: Int, val widthMm: Float, val heightMm: Float, val darkPage: Boolean)

/**
 * What the user selected with the lasso. [boundsMm] is left, top, right, bottom. [imageFile] and
 * [strokesFile] name request files ([PenLabBridge.FILE_SELECTION_IMAGE], [PenLabBridge.FILE_STROKES]),
 * or are null when there is no such file. [items] lists the selected page items (see [SelectionItem]); it is
 * empty from a PenLab older than [PenLabBridge.ITEMS_FORMAT] (check [PluginRequest.itemsFormat]).
 */
class SelectionInfo(
  val boundsMm: FloatArray,
  val strokeCount: Int,
  val itemCount: Int,
  val imageFile: String? = null,
  val strokesFile: String? = null,
  val items: List<SelectionItem> = emptyList(),
)

/**
 * One selected page item (items format 1). [id] is the page item's id, which a result item names in
 * [ResultItem.replaces]. [boundsMm] is the item's UNROTATED box (left, top, right, bottom, notebook millimetres):
 * the rectangle before it is turned about its centre by [rotationDeg] degrees. [typeId] is [PenLabBridge.TYPE_TEXT],
 * [PenLabBridge.TYPE_IMAGE], [PenLabBridge.TYPE_INK_IMAGE] or a plugin's own id.
 *
 * Pictures: [file] names the request file holding the original picture ([PluginCall.itemBytes] reads it), at most
 * [PenLabBridge.ITEM_PICTURE_MAX_SIDE] px on the long side, and [mimeType] says what it is. [file] is null for a picture
 * PenLab did not send (more than [PenLabBridge.MAX_ITEM_FILES] in one call, or too large). Text items carry [text].
 */
class SelectionItem(
  val id: String,
  val typeId: String,
  val boundsMm: FloatArray,
  val rotationDeg: Float = 0f,
  val file: String? = null,
  val mimeType: String? = null,
  val text: String? = null,
) {
  init {
    require(boundsMm.size == 4) { "boundsMm is left, top, right, bottom" }
  }

  /** True for a photo or an ink picture. */
  val isPicture: Boolean get() = typeId == PenLabBridge.TYPE_IMAGE || typeId == PenLabBridge.TYPE_INK_IMAGE
}

/** The file an importer is asked to read; it is the request file named [file]. */
class SourceInfo(val displayName: String, val mimeType: String, val suggestedTitle: String, val file: String)

/**
 * The extra fields of a media call ([PenLabBridge.CAP_MEDIA_COMMAND], [PenLabBridge.CAP_MEDIA_SEEK]): at the top level of the
 * request JSON, next to `capabilityId`, exactly as the contract names them. [command] is one of the `MEDIA_*` constants;
 * [ref] and [positionMs] are a seek's target (the recording's reference as the plugin gave it, and milliseconds into it), and
 * [recordingIndex] is the recording's index in the notebook's list (the one a stroke's mark holds; -1 if unknown): a plugin
 * reports it back in `playbackPosition` so the glow follows even for a recording whose reference it does not recognise
 * (a notebook migrated from the older format). A `media:command` request also carries the open notebook in `page` (its `notebookId`).
 */
class MediaRequest(val command: String? = null, val ref: String? = null, val positionMs: Long = 0L, val recordingIndex: Int = -1)

/** What PenLab sends to `run`: which capability, and the context it runs in. Fields not relevant to the capability are null. */
class PluginRequest(
  val capabilityId: String,
  val page: PageInfo? = null,
  val selection: SelectionInfo? = null,
  val source: SourceInfo? = null,
  /**
   * The newest [StrokesBinary] format the host reads (0 = it cannot read a strokes file: an older PenLab,
   * which would ignore `strokesFile` and place no ink). A plugin that returns strokes checks this first.
   */
  val strokesFormat: Int = 0,
  /**
   * The newest items format the host speaks ([PenLabBridge.ITEMS_FORMAT]; 0 = an older PenLab, which sends no
   * [SelectionInfo.items] and ignores [ResultItem.replaces], so a plugin that wants to replace a selected item checks this first).
   */
  val itemsFormat: Int = 0,
  /** Only for the media capabilities (`media:command`, `media:seek`). */
  val media: MediaRequest? = null,
  /** Only for [PenLabBridge.CAP_WORK_RESULT]: the task id the screen gave in its "working" result. */
  val task: String? = null,
  /** Only for [PenLabBridge.CAP_STATUS_ACTION]: the id of the status chip's button the user tapped. */
  val action: String? = null,
) {
  /** The selected page items (empty when nothing is selected or the host is older than items format 1). */
  val selectionItems: List<SelectionItem> get() = selection?.items.orEmpty()

  /** True if the host sends [selectionItems] and honours [ResultItem.replaces]. */
  val canReplaceItems: Boolean get() = itemsFormat >= PenLabBridge.ITEMS_FORMAT

  fun toJson(): String =
    JSONObject().apply {
      put("apiVersion", PenLabBridge.API_VERSION)
      put("strokesFormat", strokesFormat)
      put("itemsFormat", itemsFormat)
      put("capabilityId", capabilityId)
      page?.let {
        put("page", JSONObject().put("notebookId", it.notebookId).put("pageIndex", it.pageIndex).put("widthMm", it.widthMm.toDouble()).put("heightMm", it.heightMm.toDouble()).put("darkPage", it.darkPage))
      }
      selection?.let {
        val selectionJson = JSONObject().put("boundsMm", floats(it.boundsMm)).put("strokeCount", it.strokeCount).put("itemCount", it.itemCount).putOpt("imageFile", it.imageFile).putOpt("strokesFile", it.strokesFile)
        if (it.items.isNotEmpty()) selectionJson.put("items", JSONArray().also { array -> it.items.forEach { item -> array.put(itemJson(item)) } })
        put("selection", selectionJson)
      }
      source?.let {
        put("source", JSONObject().put("displayName", it.displayName).put("mimeType", it.mimeType).put("suggestedTitle", it.suggestedTitle).put("file", it.file))
      }
      task?.let { put("task", it) }
      action?.let { put("action", it) }
      media?.let {
        it.command?.let { command -> put("command", command) }
        it.ref?.let { ref -> put("ref", ref) }
        if (capabilityId == PenLabBridge.CAP_MEDIA_SEEK) {
          put("positionMs", it.positionMs)
          put("recordingIndex", it.recordingIndex)
        }
      }
    }.toString()

  companion object {
    /** Reads a request; throws [WireFormatException] if it is malformed. */
    fun fromJson(json: String): PluginRequest =
      wire {
        val o = JSONObject(json)
        PluginRequest(
          o.getString("capabilityId"),
          o.optJSONObject("page")?.let { PageInfo(it.getString("notebookId"), it.getInt("pageIndex"), it.getDouble("widthMm").toFloat(), it.getDouble("heightMm").toFloat(), it.optBoolean("darkPage")) },
          o.optJSONObject("selection")?.let {
            SelectionInfo(readFloats(it.getJSONArray("boundsMm"), 4), it.getInt("strokeCount"), it.getInt("itemCount"), it.optString("imageFile").ifEmpty { null }, it.optString("strokesFile").ifEmpty { null }, readSelectionItems(it.optJSONArray("items")))
          },
          o.optJSONObject("source")?.let { SourceInfo(it.getString("displayName"), it.getString("mimeType"), it.getString("suggestedTitle"), it.getString("file")) },
          o.optInt("strokesFormat", 0),
          o.optInt("itemsFormat", 0),
          if (o.has("command") || o.has("ref")) MediaRequest(o.optString("command").ifEmpty { null }, o.optString("ref").ifEmpty { null }, o.optLong("positionMs", 0L), o.optInt("recordingIndex", -1)) else null,
          o.optString("task").ifEmpty { null },
          o.optString("action").ifEmpty { null },
        )
      }

    /**
     * The request JSON of a recording control: `{"command": [command], ...}` (see [PenLabBridge.CAP_MEDIA_COMMAND]), with the
     * open notebook in `page` when [page] is given (so recordings file under the right notebook).
     */
    fun mediaCommand(command: String, page: PageInfo? = null): String = PluginRequest(PenLabBridge.CAP_MEDIA_COMMAND, page = page, media = MediaRequest(command = command)).toJson()

    /**
     * The request JSON of a finger tap on marked ink: `{"ref": [ref], "positionMs": [positionMs], "recordingIndex": [recordingIndex], ...}`
     * (see [PenLabBridge.CAP_MEDIA_SEEK]). [recordingIndex] is -1 when unknown.
     */
    fun mediaSeek(ref: String, positionMs: Long, recordingIndex: Int = -1): String =
      PluginRequest(PenLabBridge.CAP_MEDIA_SEEK, media = MediaRequest(ref = ref, positionMs = positionMs.coerceAtLeast(0L), recordingIndex = recordingIndex.coerceAtLeast(-1))).toJson()

    /** The request JSON PenLab sends for [PenLabBridge.CAP_WORK_RESULT]: `{"task": [task], ...}`. */
    fun workResult(task: String): String = PluginRequest(PenLabBridge.CAP_WORK_RESULT, task = task).toJson()

    /** The request JSON PenLab sends for [PenLabBridge.CAP_STATUS_ACTION]: `{"action": [action], ...}`. */
    fun statusAction(action: String): String = PluginRequest(PenLabBridge.CAP_STATUS_ACTION, action = action).toJson()

    /** The selected items as the JSON array a request has under `selection.items` (a screen gets it as [PenLabScreenContract.EXTRA_SELECTION_ITEMS]). */
    fun selectionItemsJson(items: List<SelectionItem>): String = JSONArray().also { array -> items.forEach { array.put(itemJson(it)) } }.toString()

    /** Reads what [selectionItemsJson] wrote (items this SDK cannot read are skipped). */
    fun readSelectionItemsJson(json: String): List<SelectionItem> = readSelectionItems(JSONArray(json))

    private fun itemJson(item: SelectionItem): JSONObject =
      JSONObject().put("id", item.id).put("typeId", item.typeId).put("boundsMm", floats(item.boundsMm)).put("rotationDeg", finite(item.rotationDeg)).putOpt("file", item.file).putOpt("mimeType", item.mimeType).putOpt("text", item.text)

    /** Items this SDK cannot read (no id, type or box: a kind from a newer PenLab) are skipped rather than failing the call. */
    private fun readSelectionItems(array: JSONArray?): List<SelectionItem> {
      if (array == null) return emptyList()
      val items = ArrayList<SelectionItem>()
      for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val id = o.optString("id").ifEmpty { null } ?: continue
        val typeId = o.optString("typeId").ifEmpty { null } ?: continue
        val box = o.optJSONArray("boundsMm")?.takeIf { it.length() == 4 } ?: continue
        items += SelectionItem(id, typeId, readFloats(box), finite(o.optDouble("rotationDeg", 0.0).toFloat()), o.optString("file").ifEmpty { null }, o.optString("mimeType").ifEmpty { null }, if (o.has("text")) o.optString("text") else null)
      }
      return items
    }
  }
}

/**
 * One finished stroke. [xs], [ys], [pressures] have one entry per point (pressure 0..1, or -1 when the
 * pen gave none); [times] is milliseconds since the stroke began (empty when unknown: PenLab then
 * invents an even pace). [tool] is `PEN` or `HIGHLIGHTER`; [argb] the colour as stored (paper colours:
 * dark ink for a white page). [family] says which pen (see [StrokeFamily]; it defaults from [tool]) and
 * [layer] the 0-based layer, or -1 for the notebook's current layer.
 *
 * A plugin returns these in [PluginResult.Items.strokes] / [NotebookPage.strokes] (sent as the strokes
 * file, see [StrokesBinary]); PenLab also sends the selection's strokes this way in `strokes.json`.
 */
class SdkStroke(
  val xs: FloatArray,
  val ys: FloatArray,
  val pressures: FloatArray,
  val times: LongArray,
  val tool: String,
  val argb: Int,
  val widthMm: Float,
  val family: StrokeFamily = if (tool == "HIGHLIGHTER") StrokeFamily.HIGHLIGHTER else StrokeFamily.PRESSURE,
  val layer: Int = -1,
) {
  val pointCount: Int get() = xs.size
}

/** The strokes request file: `{"strokes":[{"tool","family","layer","argb","widthMm","xs","ys","pressures","times"}, ...]}` (`family` and `layer` are optional when reading). */
object StrokesJson {
  fun encode(strokes: List<SdkStroke>): String {
    val sb = StringBuilder("{\"strokes\":[")
    strokes.forEachIndexed { i, s ->
      if (i > 0) sb.append(',')
      sb.append("{\"tool\":").append(JSONObject.quote(s.tool)).append(",\"family\":").append(JSONObject.quote(s.family.id)).append(",\"layer\":").append(s.layer).append(",\"argb\":").append(s.argb).append(",\"widthMm\":").append(num(s.widthMm))
      sb.append(",\"xs\":"); floatsInto(sb, s.xs)
      sb.append(",\"ys\":"); floatsInto(sb, s.ys)
      sb.append(",\"pressures\":"); floatsInto(sb, s.pressures)
      sb.append(",\"times\":[")
      s.times.forEachIndexed { j, t -> if (j > 0) sb.append(','); sb.append(t) }
      sb.append("]}")
    }
    return sb.append("]}").toString()
  }

  fun decode(json: String): List<SdkStroke> =
    wire {
      val array = JSONObject(json).getJSONArray("strokes")
      List(array.length()) { i ->
        val o = array.getJSONObject(i)
        val times = o.getJSONArray("times")
        SdkStroke(readFloats(o.getJSONArray("xs")), readFloats(o.getJSONArray("ys")), readFloats(o.getJSONArray("pressures")), LongArray(times.length()) { times.getLong(it) }, o.getString("tool"), o.getInt("argb"), o.getDouble("widthMm").toFloat(), if (o.has("family")) StrokeFamily.fromId(o.getString("family")) else if (o.getString("tool") == "HIGHLIGHTER") StrokeFamily.HIGHLIGHTER else StrokeFamily.PRESSURE, o.optInt("layer", -1))
      }
    }

  private fun floatsInto(sb: StringBuilder, a: FloatArray) {
    sb.append('[')
    a.forEachIndexed { i, v -> if (i > 0) sb.append(','); sb.append(num(v)) }
    sb.append(']')
  }

  // JSON has no NaN or Infinity.
  private fun num(v: Float): String = if (v.isFinite()) v.toString() else "0"
}

/**
 * One thing a plugin asks PenLab to put on the page. [typeId] is [PenLabBridge.TYPE_TEXT],
 * [PenLabBridge.TYPE_IMAGE], [PenLabBridge.TYPE_INK_IMAGE], or a plugin's own id (shown as a grey box
 * if PenLab has no drawing for it). [boundsMm] is left, top, right, bottom: the UNROTATED box, which PenLab turns about its
 * centre by [rotationDeg] degrees (the same convention as [SelectionItem]). A plugin sets [text] or [data]
 * (picture bytes); when PenLab reads a result, [file] names the result file that holds the data.
 *
 * [replaces] (items format 1, see [PluginRequest.canReplaceItems]) is the [SelectionItem.id] of a selected item this one
 * takes the place of: PenLab removes that item and puts this one in the same spot of the stacking order, in the same
 * undo step as the rest of the result. It only works for ids listed in this call's request, each at most once; any other
 * value is ignored and the item is simply added. An empty box (right <= left or bottom <= top) with [replaces] keeps the
 * replaced item's position and turn and fits the new picture inside its old box.
 */
class ResultItem(
  val typeId: String,
  val boundsMm: FloatArray,
  val text: String? = null,
  val data: ByteArray? = null,
  val file: String? = null,
  val replaces: String? = null,
  val rotationDeg: Float = 0f,
) {
  init {
    require(boundsMm.size == 4) { "boundsMm is left, top, right, bottom" }
  }

  companion object {
    /** A text box of [text] over [boundsMm]. */
    fun text(text: String, left: Float, top: Float, right: Float, bottom: Float, rotationDeg: Float = 0f, replaces: String? = null) =
      ResultItem(PenLabBridge.TYPE_TEXT, floatArrayOf(left, top, right, bottom), text = text, replaces = replaces, rotationDeg = rotationDeg)

    /**
     * A picture ([png] or JPEG bytes) over [boundsMm], turned by [rotationDeg]; [ink] makes it ink (dark on transparent)
     * instead of a photo; [replaces] swaps it for the selected item with that id.
     */
    fun image(png: ByteArray, left: Float, top: Float, right: Float, bottom: Float, ink: Boolean = false, rotationDeg: Float = 0f, replaces: String? = null) =
      ResultItem(if (ink) PenLabBridge.TYPE_INK_IMAGE else PenLabBridge.TYPE_IMAGE, floatArrayOf(left, top, right, bottom), data = png, replaces = replaces, rotationDeg = rotationDeg)

    /**
     * Vector ink over [boundsMm]: [svg] is a flat SVG of filled shapes (`<path d>` and `<rect>`, each with at most one
     * `transform`, inside `<svg viewBox>`), drawn in the ink colour; it may carry its source in
     * `<metadata id="penlab-source" data-type="...">`. Only for a PenLab with [PenLabBridge.FEATURE_VECTOR_INK]; an
     * older one drops it, so send [image] there instead.
     */
    fun vectorInk(svg: String, left: Float, top: Float, right: Float, bottom: Float, rotationDeg: Float = 0f, replaces: String? = null) =
      ResultItem(PenLabBridge.TYPE_INK_IMAGE, floatArrayOf(left, top, right, bottom), data = svg.toByteArray(Charsets.UTF_8), replaces = replaces, rotationDeg = rotationDeg)
  }
}

/**
 * One page of an imported notebook: the PDF page shown under it (-1 for plain paper), its items and its
 * [strokes] (real ink), all in millimetres from this page's top-left.
 */
class NotebookPage(val backgroundPdfPage: Int = -1, val items: List<ResultItem> = emptyList(), val strokes: List<SdkStroke> = emptyList())

/**
 * An importer's notebook. [backgroundPdf] (a file of the plugin's) is sent to PenLab, which moves
 * it into the new notebook; when PenLab reads the result, [backgroundPdfName] names that result file.
 */
class NotebookResult(
  val title: String,
  val pageWidthMm: Float,
  val pageHeightMm: Float,
  val pages: List<NotebookPage>,
  val backgroundPdf: File? = null,
  val backgroundPdfName: String? = null,
  /** When PenLab reads a result: the result file holding the pages' strokes (section i = page i, see [StrokesBinary]); the pages' [NotebookPage.strokes] are then empty until it is read. */
  val strokesName: String? = null,
)

/**
 * A screen's request to open (or create, when [createIfMissing] is true) a notebook and optionally
 * jump to or append a page ([PenLabBridge.FEATURE_OPEN_TARGET]).
 *
 * Lookup prefers [notebookId] when non-null, falling back to [folder] + [title]. Initial [items]
 * and [strokes] (page-local millimetres) are placed ONLY on a newly created notebook or a newly
 * appended page ([PAGE_APPEND]), never over existing writing.
 */
class OpenNotebookTarget(
  val notebookId: String? = null,
  val folder: String = "",
  val title: String = "",
  val createIfMissing: Boolean = true,
  val pageIndex: Int = PAGE_DEFAULT,
  val pageStyle: String = "DOTTED",
  val landscape: Boolean = false,
  val items: List<ResultItem> = emptyList(),
  val strokes: List<SdkStroke> = emptyList(),
  val strokesName: String? = null,
) {
  companion object {
    /** Keep the notebook's existing view/page (or page 0 for a newly created notebook). */
    const val PAGE_DEFAULT = -1

    /** Append a new blank page at the end of the notebook and jump to it. */
    const val PAGE_APPEND = -2
  }
}

/** What a capability hands back. */
sealed interface PluginResult {
  /**
   * Things to place on the page (one undo step): [items] (text, pictures) and [strokes] (real ink, in
   * notebook millimetres like the items). When PenLab reads a result, [strokesName] names the result
   * file that holds the strokes and [strokes] is empty.
   *
   * [replacesSelection]: the result is a new version of the selected handwriting (the same equation
   * typeset, the same sketch redrawn). PenLab then lands it as a preview with a "Replace handwriting"
   * switch, so the user can swap it in for the handwriting in one step. Leave it false for results
   * that sit on top of or beside the selection (marks, notes, answers): those are placed and the
   * selection stays as it was. Older PenLabs ignore it.
   */
  class Items(
    val items: List<ResultItem>,
    val strokes: List<SdkStroke> = emptyList(),
    val strokesName: String? = null,
    val replacesSelection: Boolean = false,
  ) : PluginResult

  /** Text to show the user. */
  class Text(val text: String) : PluginResult

  /** A short message. */
  class Message(val message: String) : PluginResult

  /** Nothing to do. */
  data object None : PluginResult

  /** An importer's notebook. */
  class Notebook(val notebook: NotebookResult) : PluginResult

  /** The plugin could not do it and says why. Not a crash: PenLab shows the message and keeps the plugin on. */
  class Error(val message: String) : PluginResult

  /**
   * Rename the open notebook ([PenLabBridge.FEATURE_RENAME]; only a screen's result, and only send it when the screen was told the
   * feature exists: an older PenLab does not know the type and treats the answer as malformed).
   */
  class Rename(val title: String) : PluginResult

  /**
   * Open (or create) a target notebook/page ([PenLabBridge.FEATURE_OPEN_TARGET]; only send when the screen was told the
   * feature exists in [ScreenRequest.hostFeatures]).
   */
  class OpenNotebook(val target: OpenNotebookTarget) : PluginResult
}

/** A file in a result: bytes in memory, or a file on disk. */
sealed interface ResultFile {
  class Bytes(val bytes: ByteArray) : ResultFile

  class OnDisk(val file: File) : ResultFile
}

/** [json] plus the [files] it names. */
class EncodedResult(val json: String, val files: Map<String, ResultFile>)

/** Result JSON: `{"type":"items"|"text"|"message"|"none"|"notebook"|"error", ...}`. */
object ResultCodec {
  fun encode(result: PluginResult): EncodedResult {
    val files = LinkedHashMap<String, ResultFile>()
    val o = JSONObject()
    when (result) {
      is PluginResult.Items -> {
        o.put("type", "items").put("items", itemsJson(result.items, "item-", files))
        if (result.replacesSelection) o.put("replacesSelection", true)
        if (result.strokes.isNotEmpty()) {
          files[PenLabBridge.FILE_RESULT_STROKES] = ResultFile.Bytes(StrokesBinary.encode(result.strokes))
          o.put("strokesFile", PenLabBridge.FILE_RESULT_STROKES)
        }
      }
      is PluginResult.Text -> o.put("type", "text").put("text", result.text)
      is PluginResult.Message -> o.put("type", "message").put("message", result.message)
      PluginResult.None -> o.put("type", "none")
      is PluginResult.Error -> o.put("type", "error").put("message", result.message)
      is PluginResult.Rename -> o.put("type", "rename").put("title", result.title)
      is PluginResult.OpenNotebook -> {
        val t = result.target
        o.put("type", "open")
          .put("folder", t.folder)
          .put("title", t.title)
          .put("createIfMissing", t.createIfMissing)
          .put("pageIndex", t.pageIndex)
          .put("pageStyle", t.pageStyle)
          .put("landscape", t.landscape)
          .put("items", itemsJson(t.items, "item-", files))
        t.notebookId?.takeIf { it.isNotBlank() }?.let { o.put("notebookId", it) }
        if (t.strokes.isNotEmpty()) {
          files[PenLabBridge.FILE_RESULT_STROKES] = ResultFile.Bytes(StrokesBinary.encode(t.strokes))
          o.put("strokesFile", PenLabBridge.FILE_RESULT_STROKES)
        }
      }
      is PluginResult.Notebook -> {
        val n = result.notebook
        o.put("type", "notebook").put("title", n.title).put("pageWidthMm", n.pageWidthMm.toDouble()).put("pageHeightMm", n.pageHeightMm.toDouble())
        n.backgroundPdf?.let {
          files[PenLabBridge.FILE_PDF] = ResultFile.OnDisk(it)
          o.put("pdfFile", PenLabBridge.FILE_PDF)
        }
        if (n.pages.any { it.strokes.isNotEmpty() }) {
          files[PenLabBridge.FILE_RESULT_STROKES] = ResultFile.Bytes(StrokesBinary.encodeSections(n.pages.map { it.strokes }))
          o.put("strokesFile", PenLabBridge.FILE_RESULT_STROKES)
        }
        val pages = JSONArray()
        n.pages.forEachIndexed { i, page ->
          pages.put(JSONObject().put("backgroundPdfPage", page.backgroundPdfPage).put("items", itemsJson(page.items, "p$i-item-", files)))
        }
        o.put("pages", pages)
      }
    }
    return EncodedResult(o.toString(), files)
  }

  /** Reads result JSON; throws [WireFormatException] for anything outside the contract (including an unknown type). */
  fun decode(json: String): PluginResult =
    wire {
      val o = JSONObject(json)
      when (val type = o.getString("type")) {
        "items" ->
          PluginResult.Items(
            readItems(o.getJSONArray("items")),
            strokesName = o.optString("strokesFile").ifEmpty { null },
            replacesSelection = o.optBoolean("replacesSelection", false),
          )
        "text" -> PluginResult.Text(o.getString("text"))
        "message" -> PluginResult.Message(o.getString("message"))
        "none" -> PluginResult.None
        "error" -> PluginResult.Error(o.optString("message", "failed"))
        "rename" -> PluginResult.Rename(o.getString("title"))
        "open" -> PluginResult.OpenNotebook(
          OpenNotebookTarget(
            notebookId = o.optString("notebookId").ifBlank { null },
            folder = o.optString("folder", ""),
            title = o.optString("title", ""),
            createIfMissing = o.optBoolean("createIfMissing", true),
            pageIndex = o.optInt("pageIndex", OpenNotebookTarget.PAGE_DEFAULT),
            pageStyle = o.optString("pageStyle", "DOTTED"),
            landscape = o.optBoolean("landscape", false),
            items = readItems(o.optJSONArray("items") ?: JSONArray()),
            strokesName = o.optString("strokesFile").ifEmpty { null },
          )
        )
        "notebook" -> {
          val pages = o.getJSONArray("pages")
          PluginResult.Notebook(
            NotebookResult(
              o.getString("title"),
              o.getDouble("pageWidthMm").toFloat(),
              o.getDouble("pageHeightMm").toFloat(),
              List(pages.length()) { i ->
                val p = pages.getJSONObject(i)
                NotebookPage(p.optInt("backgroundPdfPage", -1), readItems(p.optJSONArray("items") ?: JSONArray()))
              },
              backgroundPdfName = o.optString("pdfFile").ifEmpty { null },
              strokesName = o.optString("strokesFile").ifEmpty { null },
            )
          )
        }
        else -> throw WireFormatException("unknown result type \"$type\"")
      }
    }

  private fun itemsJson(items: List<ResultItem>, prefix: String, files: MutableMap<String, ResultFile>): JSONArray {
    val array = JSONArray()
    items.forEach { item ->
      val o = JSONObject().put("typeId", item.typeId).put("boundsMm", floats(item.boundsMm))
      item.text?.let { o.put("text", it) }
      item.replaces?.let { o.put("replaces", it) }
      if (item.rotationDeg != 0f && item.rotationDeg.isFinite()) o.put("rotationDeg", item.rotationDeg.toDouble())
      val data = item.data
      if (data != null) {
        val name = "$prefix${files.size}"
        files[name] = ResultFile.Bytes(data)
        o.put("file", name)
      }
      array.put(o)
    }
    return array
  }

  private fun readItems(array: JSONArray): List<ResultItem> =
    List(array.length()) { i ->
      val o = array.getJSONObject(i)
      ResultItem(
        o.getString("typeId"), readFloats(o.getJSONArray("boundsMm"), 4), o.optString("text").ifEmpty { null }, null, o.optString("file").ifEmpty { null },
        o.optString("replaces").ifEmpty { null }, finite(o.optDouble("rotationDeg", 0.0).toFloat()),
      )
    }
}

/** JSON has no NaN or Infinity, and a turn of "not a number" means no turn. */
private fun finite(v: Float): Float = if (v.isFinite()) v else 0f

private fun floats(a: FloatArray): JSONArray = JSONArray().also { array -> a.forEach { array.put(if (it.isFinite()) it.toDouble() else 0.0) } }

private fun readFloats(a: JSONArray, expected: Int = -1): FloatArray {
  if (expected >= 0 && a.length() != expected) throw WireFormatException("expected $expected numbers, got ${a.length()}")
  return FloatArray(a.length()) { a.getDouble(it).toFloat() }
}

/** Runs [block], turning a JSON error into a [WireFormatException]. */
private inline fun <T> wire(block: () -> T): T =
  try {
    block()
  } catch (e: JSONException) {
    throw WireFormatException(e.message ?: "bad JSON", e)
  } catch (e: IllegalArgumentException) {
    throw WireFormatException(e.message ?: "bad value", e)
  }

/**
 * A screen's "working" result: `{"type":"working","task":...,"label":...}`. The screen closes and its work goes on; PenLab
 * shows [label] with a timer and asks for the result with [PenLabBridge.CAP_WORK_RESULT] and [task]. Only for a PenLab that
 * announced [PenLabBridge.FEATURE_BACKGROUND_WORK] (an older one rejects the unknown type as a malformed result).
 */
class WorkingResult(val task: String, val label: String) {
  fun toJson(): String = JSONObject().put("type", TYPE).put("task", task).put("label", label).toString()

  companion object {
    const val TYPE = "working"

    /** Longest task id and label PenLab accepts. */
    const val MAX_TASK = 64
    const val MAX_LABEL = 60

    /** The working result in [json], or null if it is another result (or a malformed working one: blank or overlong fields). */
    fun parse(json: String?): WorkingResult? {
      if (json == null) return null
      val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
      if (o.optString("type") != TYPE) return null
      val task = o.optString("task")
      val label = o.optString("label").trim()
      if (task.isBlank() || task.length > MAX_TASK || label.isEmpty() || label.length > MAX_LABEL) return null
      if (task.any { it.isISOControl() } || label.any { it.isISOControl() }) return null
      return WorkingResult(task, label)
    }
  }
}
