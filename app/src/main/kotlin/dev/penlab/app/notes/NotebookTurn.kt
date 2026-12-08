package dev.penlab.app.notes

import android.graphics.RectF
import dev.penlab.app.ink.ImageItem
import dev.penlab.app.ink.InkStroke
import dev.penlab.app.ink.PageItem
import dev.penlab.app.ink.PageLayout
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.ink.PluginPageItem
import dev.penlab.app.ink.TextItem
import dev.penlab.plugin.ImportedNotebook

/** True when [imported] actually references at least one PDF background page alongside a PDF file. */
internal fun importedHasPdfBackground(imported: ImportedNotebook): Boolean =
  imported.backgroundPdf != null && imported.pages.any { it.backgroundPdfPage >= 0 }

/** Returns per-page PDF page numbers only when [imported] actually uses a background PDF; empty otherwise. */
internal fun resolveImportedPdfPages(imported: ImportedNotebook): List<Int> =
  if (importedHasPdfBackground(imported)) imported.pages.map { it.backgroundPdfPage } else emptyList()

/**
 * Merges live canvas metadata into [info] without clobbering identity/organisation fields such as
 * [NotebookInfo.title], [NotebookInfo.folder], or [NotebookInfo.recordings].
 */
internal fun syncNotebookMetadata(
  info: NotebookInfo,
  pageStyle: PageStyle,
  rulingMm: Float,
  layerNames: List<String>,
  hiddenLayers: Set<Int>,
  currentLayer: Int,
  pageCount: Int,
  bookmarks: Set<Int>,
  pdfPages: List<Int>,
  now: Long,
): NotebookInfo {
  val safeCount = pageCount.coerceAtLeast(1)
  val safeNames = layerNames.ifEmpty { listOf("Layer 1") }
  return info.copy(
    modified = now,
    pageStyle = pageStyle,
    rulingMm = rulingMm,
    layerNames = safeNames.toList(),
    hiddenLayers = hiddenLayers.filter { it in safeNames.indices }.sorted(),
    currentLayer = currentLayer.coerceIn(0, safeNames.lastIndex),
    pageCount = safeCount,
    bookmarks = bookmarks.filter { it in 0 until safeCount }.sorted(),
    pdfPages = pdfPages.toList(),
  )
}


/**
 * Returns [info] with swapped portrait/landscape page dimensions if it is a plain A4 notebook, or
 * null if it cannot be turned (infinite canvas or PDF-backed notebook). The content is moved by
 * [turnContent], which also gives the [NotebookInfo.turn] record to store.
 */
internal fun turnNotebookInfo(info: NotebookInfo, now: Long): NotebookInfo? {
  if (info.kind != NotebookKind.A4 || info.pdfPages.isNotEmpty()) return null
  return info.copy(
    pageWidthMm = info.pageHeightMm,
    pageHeightMm = info.pageWidthMm,
    modified = now,
  )
}

/** A notebook's strokes and items after a turn, and the record of the turn to store with it. */
internal class TurnedContent(val strokes: List<InkStroke>, val items: List<PageItem>, val record: TurnRecord)

/**
 * Moves every stroke and item of a notebook shaped like [from] onto the pages of [to] (the same
 * notebook turned, see [turnNotebookInfo]) by the rules in PageTurn.kt: each page's content stays on
 * its own page, fitted to the turned page, and the previous turn is undone exactly where it is safe.
 * Plain arithmetic on the points, so it can run on any thread.
 */
internal fun turnContent(strokes: List<InkStroke>, items: List<PageItem>, from: NotebookInfo, to: NotebookInfo): TurnedContent {
  val oldLayout = PageLayout.paged(from.pageWidthMm, from.pageHeightMm, from.pageCount, emptyList(), emptyList())
  val newLayout = PageLayout.paged(to.pageWidthMm, to.pageHeightMm, from.pageCount, emptyList(), emptyList())
  val count = oldLayout.count
  val oldPitch = oldLayout.pitch
  val newPitch = newLayout.pitch
  val rect = RectF()
  val strokePage = IntArray(strokes.size)
  val itemPage = IntArray(items.size)
  val boxes = List(count) { ArrayList<TurnBox>() }
  fun localBox(r: RectF, page: Int): TurnBox {
    val top = page * oldPitch
    return TurnBox(r.left, r.top - top, r.right, r.bottom - top)
  }
  strokes.forEachIndexed { i, s ->
    val b = s.bounds
    val page = turnPageOf(b.centerY(), oldPitch, count)
    strokePage[i] = page
    boxes[page] += localBox(b, page)
  }
  items.forEachIndexed { i, item ->
    val b = item.bounds(rect)
    val page = turnPageOf(b.centerY(), oldPitch, count)
    itemPage[i] = page
    boxes[page] += localBox(b, page)
  }
  val plan = planTurn(boxes, oldLayout.pageWidth, oldLayout.pageHeight, newLayout.pageWidth, newLayout.pageHeight, oldLayout.gap, from.turn)

  // Page-local placement, then from the old page's top to the new page's top. Doubles, so turning
  // back and forth does not drift.
  fun mapX(p: PagePlacement, x: Float): Float = (p.scale.toDouble() * x + p.dx).toFloat()
  fun mapY(p: PagePlacement, page: Int, y: Float): Float =
    (p.scale.toDouble() * (y - page * oldPitch.toDouble()) + p.dy + page * newPitch.toDouble()).toFloat()

  val newStrokes = strokes.mapIndexed { i, s ->
    val page = strokePage[i]
    val p = plan.placements[page]
    if (p.isIdentity && (page == 0 || oldPitch == newPitch)) s else s.remapped(p.scale, { mapX(p, it) }, { mapY(p, page, it) })
  }
  val newItems = items.mapIndexed { i, item ->
    val page = itemPage[i]
    val p = plan.placements[page]
    val cx = mapX(p, item.cx)
    val cy = mapY(p, page, item.cy)
    // Set directly rather than through PageItem.mapped: a text box would re-measure its height there,
    // so turning back would not give the same box.
    when (item) {
      is ImageItem -> item.copy(cx = cx, cy = cy, width = item.width * p.scale, height = item.height * p.scale)
      is TextItem -> item.copy(cx = cx, cy = cy, width = item.width * p.scale, height = item.height * p.scale, textSize = item.textSize * p.scale)
      is PluginPageItem -> item.copy(cx = cx, cy = cy, width = item.width * p.scale, height = item.height * p.scale)
    }
  }
  return TurnedContent(newStrokes, newItems, plan.record)
}
