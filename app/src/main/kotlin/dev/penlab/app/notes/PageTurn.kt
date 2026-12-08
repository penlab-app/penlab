package dev.penlab.app.notes

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * Turning a paged notebook between portrait and landscape: where each page's content goes.
 *
 * The rules (pure maths, unit-tested in PageTurnTest; MainActivity applies them to the strokes and
 * items through [turnContent]):
 *
 * 1. Content stays on its own page. A stroke or item belongs to the page its middle is on (the gap
 *    below a page included), the same rule as everywhere else in a notebook. The page count never
 *    changes.
 * 2. Each page gets one placement: a uniform scale about the page's top-left corner, then a move.
 *    The writing stays upright and keeps its proportions.
 *    - Content that already fits the turned page stays exactly where it is.
 *    - Content that does not fit is scaled down just enough to fit, keeping its distance from the
 *      top-left corner in proportion (a full portrait page becomes a smaller page in the left part
 *      of the landscape page), and moved in if it hung over an edge. Nothing is left off the paper
 *      or hidden, and every middle stays on its page, so the "page under ink on the ghost" rule on
 *      opening (GhostPage.repairedCount) can never add a page after a turn.
 * 3. Turning back is exact. The notebook stores what the last turn did ([TurnRecord], in
 *    notebook.properties). The next turn undoes it per page when that is safe: everything still
 *    lands on the page (or where it was before the first turn). Ink added while turned can make it
 *    unsafe (for example writing in the right part of a landscape page that the portrait page does
 *    not have); that page is then fitted again under rule 2 instead, so nothing ends up off the
 *    paper. Unchanged pages always come back to where they started.
 *
 * A rigid 90° rotation of each page would also fit exactly, but it puts the handwriting sideways
 * against the ruling, so it was not chosen.
 */

/** A rectangle in page-local units: x from the page's left edge, y from its top edge. */
data class TurnBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
  val centerY: Float get() = (top + bottom) / 2

  fun union(other: TurnBox) = TurnBox(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

  /** Whether this box lies inside [outer] grown by [slack] on every side. */
  fun isInside(outer: TurnBox, slack: Float = 0f): Boolean =
    left >= outer.left - slack && top >= outer.top - slack && right <= outer.right + slack && bottom <= outer.bottom + slack
}

/** A uniform scale about the page's top-left corner, then a move (page units): x' = scale * x + dx. */
data class PagePlacement(val scale: Float, val dx: Float, val dy: Float) {
  val isIdentity: Boolean get() = scale == 1f && dx == 0f && dy == 0f

  fun mapX(x: Float): Float = (scale.toDouble() * x + dx).toFloat()

  fun mapY(y: Float): Float = (scale.toDouble() * y + dy).toFloat()

  fun map(box: TurnBox) = TurnBox(mapX(box.left), mapY(box.top), mapX(box.right), mapY(box.bottom))

  /** The placement that puts everything back. */
  fun inverse(): PagePlacement =
    if (isIdentity) IDENTITY else PagePlacement((1.0 / scale).toFloat(), (-dx.toDouble() / scale).toFloat(), (-dy.toDouble() / scale).toFloat())

  companion object {
    val IDENTITY = PagePlacement(1f, 0f, 0f)
  }
}

/**
 * What one page went through in the last turn: [applied] moved its content, [undo] puts it back
 * (kept rather than recomputed, so turning back and forth never drifts), [before] is the box its
 * content covered before the turn (null: the page was empty).
 */
data class TurnedPage(val applied: PagePlacement, val undo: PagePlacement, val before: TurnBox?) {
  companion object {
    val UNTOUCHED = TurnedPage(PagePlacement.IDENTITY, PagePlacement.IDENTITY, null)
  }
}

/**
 * What the last turn of a notebook did, so the next one can undo it: the page size it turned from
 * (page units) and one [TurnedPage] per page. Stored in notebook.properties as one line ([encode]).
 */
data class TurnRecord(val fromWidth: Float, val fromHeight: Float, val pages: List<TurnedPage>) {
  /** One line: `v1;width;height;page|page|...`, a page `s,dx,dy,us,udx,udy[,l,t,r,b]`, empty for an untouched page. */
  fun encode(): String = buildString {
    append("v1;").append(fromWidth).append(';').append(fromHeight).append(';')
    pages.forEachIndexed { i, page ->
      if (i > 0) append('|')
      if (page == TurnedPage.UNTOUCHED) return@forEachIndexed
      val a = page.applied
      val u = page.undo
      append(a.scale).append(',').append(a.dx).append(',').append(a.dy).append(',')
      append(u.scale).append(',').append(u.dx).append(',').append(u.dy)
      page.before?.let { append(',').append(it.left).append(',').append(it.top).append(',').append(it.right).append(',').append(it.bottom) }
    }
  }

  companion object {
    /** Reads [encode]'s line; null for a missing or damaged one (the next turn then simply fits). */
    fun decode(text: String?): TurnRecord? {
      if (text.isNullOrBlank()) return null
      val parts = text.split(';')
      if (parts.size != 4 || parts[0] != "v1") return null
      val width = parts[1].toFloatOrNull() ?: return null
      val height = parts[2].toFloatOrNull() ?: return null
      val pages = parts[3].split('|').map { entry ->
        if (entry.isEmpty()) return@map TurnedPage.UNTOUCHED
        val n = entry.split(',').map { it.toFloatOrNull() ?: return null }
        if (n.size != 6 && n.size != 10) return null
        if (n[0] <= 0f || n[3] <= 0f) return null
        TurnedPage(PagePlacement(n[0], n[1], n[2]), PagePlacement(n[3], n[4], n[5]), if (n.size == 10) TurnBox(n[6], n[7], n[8], n[9]) else null)
      }
      return TurnRecord(width, height, pages)
    }
  }
}

/** The outcome of [planTurn]: one placement per page and the record to store with the turned notebook. */
class TurnPlan(val placements: List<PagePlacement>, val record: TurnRecord)

/** How far a box may poke past the page and still count as on it (page units; 1 mm). Strokes' boxes include a margin. */
internal const val TURN_FIT_SLACK = 10f

/** The page (0-based) the content with its middle at [centreY] belongs to: the gap below a page counts as that page. */
internal fun turnPageOf(centreY: Float, pitch: Float, pageCount: Int): Int =
  floor(centreY / pitch).toInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0))

/**
 * Decides where each page's content goes when pages of [oldWidth] x [oldHeight] become
 * [newWidth] x [newHeight] (page units; pages are stacked with [gap] between them).
 *
 * [pages] holds, for each page, the boxes of the strokes and items on it in page-local units (see
 * [turnPageOf] for which page). [record] is what the previous turn stored, or null.
 */
internal fun planTurn(
  pages: List<List<TurnBox>>,
  oldWidth: Float,
  oldHeight: Float,
  newWidth: Float,
  newHeight: Float,
  gap: Float,
  record: TurnRecord?,
): TurnPlan {
  val count = pages.size
  val newPitch = newHeight + gap
  val newPage = TurnBox(0f, 0f, newWidth, newHeight)
  // The record undoes the last turn only if it turned from the shape we are going back to, with
  // the same pages (inserting or deleting pages since then makes it meaningless).
  val undoable = record != null && record.pages.size == count &&
    near(record.fromWidth, newWidth) && near(record.fromHeight, newHeight)

  val placements = ArrayList<PagePlacement>(count)
  val turned = ArrayList<TurnedPage>(count)
  for (i in 0 until count) {
    val boxes = pages[i]
    if (boxes.isEmpty()) {
      placements += PagePlacement.IDENTITY
      turned += TurnedPage.UNTOUCHED
      continue
    }
    val content = boxes.reduce(TurnBox::union)
    // Every middle must stay on page i: at or above the next page's top (else it would belong to
    // the next page, or to the ghost after the last one), and not above this page's top except on
    // the first page (nothing is above it to belong to).
    fun keepsPage(p: PagePlacement) = boxes.all { val c = p.mapY(it.centerY); c < newPitch && (i == 0 || c >= 0f) }

    val previous = if (undoable) record.pages[i] else null
    val back = previous?.undo
    val choice: TurnedPage =
      if (back != null && back.map(content).isInside(previous.before?.union(newPage) ?: newPage, TURN_FIT_SLACK) && keepsPage(back)) {
        TurnedPage(back, previous.applied, content)
      } else if (content.isInside(newPage, TURN_FIT_SLACK) && keepsPage(PagePlacement.IDENTITY)) {
        TurnedPage(PagePlacement.IDENTITY, PagePlacement.IDENTITY, content)
      } else {
        val fit = fitPlacement(content, newWidth, newHeight)
        TurnedPage(fit, fit.inverse(), content)
      }
    placements += choice.applied
    turned += choice
  }
  return TurnPlan(placements, TurnRecord(oldWidth, oldHeight, turned))
}

/**
 * Scale (never up) about the top-left corner so [content] fits a [width] x [height] page, then move
 * it in if it hung over an edge. Distances from the corner shrink in proportion, so margins look
 * the same.
 */
internal fun fitPlacement(content: TurnBox, width: Float, height: Float): PagePlacement {
  // How far the content reaches from the corner (or its full size, if part of it is above or left
  // of the page): that is what must fit.
  val reachX = content.right - min(0f, content.left)
  val reachY = content.bottom - min(0f, content.top)
  val scale = minOf(1f, if (reachX > 0f) width / reachX else 1f, if (reachY > 0f) height / reachY else 1f)
  val left = content.left * scale
  val right = content.right * scale
  val top = content.top * scale
  val bottom = content.bottom * scale
  val dx = if (left < 0f) -left else if (right > width) width - right else 0f
  val dy = if (top < 0f) -top else if (bottom > height) height - bottom else 0f
  return PagePlacement(scale, dx, dy)
}

private fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < 0.5f
