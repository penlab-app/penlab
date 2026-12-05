package dev.penlab.plugin

import android.graphics.Bitmap
import android.graphics.RectF
import java.io.File

/*
 * Plain data: what crosses the plugin boundary. No PenLab or Ink types, so the same shapes can later
 * be sent to a plugin in another app (v2). Every position is in MILLIMETRES of paper, in the
 * notebook's own space: x from the left edge, y from the top of the first page (pages are stacked
 * top to bottom with a gap between them); on an endless canvas, from the canvas origin.
 */

/** Which pen made a stroke. */
enum class Tool { PEN, HIGHLIGHTER }

/**
 * One finished stroke. [xs], [ys] and [pressures] have one entry per point (pressure 0..1, or -1
 * when the pen gave none); [times] is milliseconds since the stroke began. [argb] is the colour as
 * stored (paper colours, i.e. dark ink for a white page) and [widthMm] the pen width. [family] is
 * the pen as PenLab names it in its page files (`pressure`, `ballpoint`, `fountain`, `highlighter`; it
 * defaults from [tool]) and [layer] the 0-based layer, or -1 for "the notebook's current layer".
 * [times] may be empty when a plugin did not know them (PenLab then invents an even pace).
 */
class PluginStroke(
  val xs: FloatArray,
  val ys: FloatArray,
  val pressures: FloatArray,
  val times: LongArray,
  val tool: Tool,
  val argb: Int,
  val widthMm: Float,
  val family: String = if (tool == Tool.HIGHLIGHTER) "highlighter" else "pressure",
  val layer: Int = -1,
) {
  val pointCount: Int get() = xs.size
}

/** Where a call happens: the notebook, the page the user is on, and that page's size. */
class PageRef(val notebookId: String, val pageIndex: Int, val widthMm: Float, val heightMm: Float)

/**
 * A page object that is not ink. [typeId] says what it is (a plugin's own id, or `penlab.text` /
 * `penlab.image` / `penlab.ink-image` for the base's); [payload] is whatever bytes the plugin needs.
 * PenLab stores [typeId] and [payload] untouched and gives them back after any number of saves, even in a
 * build where the plugin is absent (it then shows as a grey box). [boundsMm] is the area it covers.
 *
 * The rest is the items format 1 of the plugin bridge (all optional, so older callers compile unchanged):
 * - [id] is the page item's id in a [Selection] (null for an item a plugin is returning); [rotationDeg] its turn in
 *   degrees about its centre.
 * - [unrotatedBoundsMm] is the box before the turn. In a [Selection], [boundsMm] is the turned item's axis-aligned
 *   box and this is the exact rectangle; they are the same when [rotationDeg] is 0. In a result, [boundsMm] is
 *   already the unrotated box, turned by [rotationDeg].
 * - [replaces] (results only) is the id of a selected item this one takes the place of, in the same undo step.
 */
class PluginItem(
  val typeId: String,
  val boundsMm: RectF,
  val payload: ByteArray,
  val id: String? = null,
  val rotationDeg: Float = 0f,
  val unrotatedBoundsMm: RectF = boundsMm,
  val replaces: String? = null,
) {
  init {
    require(typeId.isNotEmpty() && '\n' !in typeId) { "typeId must be a non-empty single line" }
  }
}

/**
 * What the user has selected with the lasso. [strokes] and [items] are the selected ones, [boundsMm]
 * their common area, and [bitmap] a picture of exactly them (dark ink on a transparent
 * background, at most 1200 px on the long side; null when the selection is empty). The host owns the bitmap:
 * copy it if it is needed after the call returns. [imageFiles] maps the id of each selected picture item to its
 * original file in the notebook (read-only; nothing is read or copied until a plugin app needs it).
 */
class Selection(
  val strokes: List<PluginStroke>,
  val items: List<PluginItem>,
  val boundsMm: RectF,
  val bitmap: Bitmap?,
  val imageFiles: Map<String, File> = emptyMap(),
) {
  val isEmpty: Boolean get() = strokes.isEmpty() && items.isEmpty()

  companion object {
    /** Nothing selected. */
    fun empty() = Selection(emptyList(), emptyList(), RectF(), null)
  }
}

/** What a [PageAction] hands back. */
sealed interface Result {
  /**
   * Items and strokes for PenLab to put on the page (one undo step). With an empty selection they are centred
   * on the visible page (as one group); with a selection, [PluginItem.boundsMm] and the strokes' millimetres are used as given.
   * [replacesSelection]: the result is a new version of the selected handwriting, so PenLab offers to swap it in.
   */
  class Items(val items: List<PluginItem>, val strokes: List<PluginStroke> = emptyList(), val replacesSelection: Boolean = false) : Result

  /** Text to show the user (a result, an explanation). */
  class Text(val text: String) : Result

  /** A short message, shown briefly. */
  class Message(val message: String) : Result

  /** Nothing to show. */
  data object None : Result

  /** Rename the open notebook to [title] (a screen's answer, see the bridge docs; the host cleans the title before using it). */
  class Rename(val title: String) : Result

  /**
   * Open (or create) a target notebook and optionally jump to or append a page with initial [items]
   * and [strokes] (only placed when creating a new notebook or appending a new page).
   */
  class OpenNotebook(
    val notebookId: String? = null,
    val folder: String = "",
    val title: String = "",
    val createIfMissing: Boolean = true,
    val pageIndex: Int = -1,
    val pageStyle: String = "DOTTED",
    val landscape: Boolean = false,
    val items: List<PluginItem> = emptyList(),
    val strokes: List<PluginStroke> = emptyList(),
  ) : Result
}
