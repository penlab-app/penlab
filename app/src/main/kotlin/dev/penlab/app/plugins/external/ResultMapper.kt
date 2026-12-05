package dev.penlab.app.plugins.external

import android.graphics.RectF
import dev.penlab.plugin.ImportedNotebook
import dev.penlab.plugin.ImportedPage
import dev.penlab.plugin.PluginItem
import dev.penlab.plugin.PluginStroke
import dev.penlab.plugin.Tool
import dev.penlab.sdk.PenLabBridge
import dev.penlab.sdk.PluginResult as WireResult
import dev.penlab.sdk.ResultItem
import dev.penlab.sdk.SdkStroke
import dev.penlab.sdk.StrokeFamily
import dev.penlab.sdk.StrokesBinary
import dev.penlab.sdk.WireFormatException
import java.io.File
import java.io.IOException
import java.util.UUID
import dev.penlab.plugin.Result as PluginResult

/**
 * Turns what a plugin app answered (the SDK's wire result) into PenLab's v1 types. Only the wire
 * result and a [ResultFiles] go in, so it is tested without a device.
 *
 * Pictures and text become [PluginItem]s with the base's own type ids (`penlab.image`,
 * `penlab.ink-image`, `penlab.text`) and the bytes as payload: the host turns those into real
 * ImageItems (saved in the notebook's images/) and TextItems, never grey plugin boxes, so they draw and
 * export after the plugin is uninstalled (see PluginItemMaterialiser). A plugin's own type ids pass through untouched.
 *
 * Strokes (the result's strokes file, [StrokesBinary]) become [PluginStroke]s, still in millimetres; the
 * app turns them into real ink (see PluginStrokes).
 *
 * A malformed answer (missing file, a notebook where an action was asked) throws
 * [WireFormatException]: the plugin's fault, which the registry's crash isolation handles.
 */
object ResultMapper {
  /** Largest picture accepted from a plugin. */
  const val MAX_PICTURE_BYTES = 8L * 1024 * 1024

  /** Largest strokes file accepted from a plugin (about 4 million points). */
  const val MAX_STROKES_BYTES = 64L * 1024 * 1024

  /**
   * A page action's or screen's answer. [pluginName] is for the message when the plugin reports an error. [replaceable] are the
   * ids of the selected items this call's request listed: a result item's `replaces` is kept only if it is one of them (and only
   * for the first item that names it); any other `replaces` is dropped, so that item is just added and a plugin cannot delete
   * what it was not given. The default (none) is for callers that sent no items.
   */
  fun toResult(wire: WireResult, files: ResultFiles, pluginName: String, replaceable: Set<String> = emptySet()): PluginResult =
    when (wire) {
      is WireResult.Items -> {
        val taken = HashSet<String>()
        PluginResult.Items(wire.items.map { item(it, files, replaceable, taken) }, strokeSections(wire.strokesName, files).flatten(), wire.replacesSelection)
      }
      is WireResult.Text -> PluginResult.Text(wire.text)
      is WireResult.Message -> PluginResult.Message(wire.message)
      WireResult.None -> PluginResult.None
      is WireResult.Error -> PluginResult.Message("“$pluginName”: ${wire.message}")
      is WireResult.Rename -> cleanTitle(wire.title)?.let { PluginResult.Rename(it) } ?: PluginResult.Message("“$pluginName” suggested an empty name.")
      is WireResult.OpenNotebook -> {
        val t = wire.target
        val cleanedTitle = cleanTitle(t.title).orEmpty()
        if (t.notebookId.isNullOrBlank() && cleanedTitle.isEmpty()) {
          throw WireFormatException("open result needs a notebookId or non-empty title")
        }
        val items = t.items.map { item(it, files) }
        val strokes = strokeSections(t.strokesName, files).flatten()
        PluginResult.OpenNotebook(
          notebookId = t.notebookId?.trim()?.ifEmpty { null },
          folder = dev.penlab.app.notes.cleanFolder(t.folder),
          title = cleanedTitle,
          createIfMissing = t.createIfMissing,
          pageIndex = t.pageIndex,
          pageStyle = t.pageStyle.trim(),
          landscape = t.landscape,
          items = items,
          strokes = strokes,
        )
      }
      is WireResult.Notebook -> throw WireFormatException("a page action answered with a notebook")
    }

  /** Longest notebook title a plugin may set (characters). */
  const val MAX_TITLE_CHARS = 80

  /**
   * A notebook title from a plugin: line breaks and other control characters become spaces, runs of spaces collapse, the ends are
   * trimmed and it is cut to [MAX_TITLE_CHARS]. Null if nothing is left. (The plugin is not trusted with a title that could break a
   * file name, a list row or a dialog.)
   */
  fun cleanTitle(raw: String): String? =
    raw.map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }.joinToString("").replace(Regex(" {2,}"), " ").trim()
      .take(MAX_TITLE_CHARS).trim().ifEmpty { null }

  /**
   * An importer's answer. Null means "cannot read this file" (an error answer, or nothing): a failed
   * import, not a broken plugin. The background PDF is copied into [workDir].
   */
  fun toNotebook(wire: WireResult, files: ResultFiles, workDir: File): ImportedNotebook? =
    when (wire) {
      is WireResult.Error, WireResult.None -> null
      is WireResult.Notebook -> {
        val n = wire.notebook
        val pdf =
          n.backgroundPdfName?.let { name ->
            val target = File(workDir, "${UUID.randomUUID()}.pdf")
            if (!files.copyTo(name, target)) throw WireFormatException("the notebook's PDF \"$name\" is missing")
            target
          }
        val sections = strokeSections(n.strokesName, files)
        if (sections.size > n.pages.size) throw WireFormatException("the strokes file has ${sections.size} pages of ink for ${n.pages.size} pages")
        ImportedNotebook(
          n.title, n.pageWidthMm, n.pageHeightMm,
          n.pages.mapIndexed { i, page -> ImportedPage(if (pdf != null) page.backgroundPdfPage else -1, page.items.map { item(it, files) }, sections.getOrElse(i) { emptyList() }) },
          pdf,
        )
      }
      else -> throw WireFormatException("an importer answered with something other than a notebook")
    }

  /** The strokes file [name] as one list of strokes per section (page); empty if the result has none. */
  private fun strokeSections(name: String?, files: ResultFiles): List<List<PluginStroke>> {
    if (name == null) return emptyList()
    val bytes =
      try {
        files.readBytes(name, MAX_STROKES_BYTES)
      } catch (e: IOException) {
        throw WireFormatException("strokes file \"$name\" is too large")
      } ?: throw WireFormatException("strokes file \"$name\" is missing")
    return StrokesBinary.decodeSections(bytes).map { section -> section.map(::stroke) }
  }

  private fun stroke(s: SdkStroke) =
    PluginStroke(s.xs, s.ys, s.pressures, s.times, if (s.family == StrokeFamily.HIGHLIGHTER) Tool.HIGHLIGHTER else Tool.PEN, s.argb, s.widthMm, s.family.id, s.layer)

  private fun item(item: ResultItem, files: ResultFiles, replaceable: Set<String> = emptySet(), taken: MutableSet<String> = HashSet()): PluginItem {
    val payload =
      when {
        item.file != null -> {
          val limit = if (item.typeId == PenLabBridge.TYPE_IMAGE || item.typeId == PenLabBridge.TYPE_INK_IMAGE) MAX_PICTURE_BYTES else MAX_PAYLOAD_BYTES
          try {
            files.readBytes(item.file!!, limit)
          } catch (e: IOException) {
            throw WireFormatException("item file \"${item.file}\" is too large")
          } ?: throw WireFormatException("item file \"${item.file}\" is missing")
        }
        item.text != null -> item.text!!.toByteArray(Charsets.UTF_8)
        else -> ByteArray(0)
      }
    if ((item.typeId == PenLabBridge.TYPE_IMAGE || item.typeId == PenLabBridge.TYPE_INK_IMAGE) && payload.isEmpty()) throw WireFormatException("a picture item has no picture")
    val b = item.boundsMm
    return try {
      val replaces = item.replaces?.takeIf { it in replaceable && taken.add(it) }
      val rotation = if (item.rotationDeg.isFinite()) item.rotationDeg else 0f
      PluginItem(item.typeId, RectF(b[0], b[1], b[2], b[3]), payload, rotationDeg = rotation, replaces = replaces)
    } catch (e: IllegalArgumentException) {
      throw WireFormatException(e.message ?: "bad item")
    }
  }

  /** Largest payload of a plugin's own item type. */
  private const val MAX_PAYLOAD_BYTES = 1L * 1024 * 1024
}
