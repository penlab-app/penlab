package dev.penlab.app.ink

/**
 * The blank page that always waits after the last page of a paged notebook (pure rules, so they are
 * unit-tested; [InkCanvasView] draws it and applies them).
 *
 * The ghost is not a page. It is drawn faintly where page number [PageLayout.count] would be, and
 * nothing else knows it is there: [PageLayout.count], [PageLayout.totalHeight] and
 * [PageLayout.pageAt] leave it out, so the page counter, the page grid, PDF export, search, saving
 * and plugins (which all read those) never see it, and it never makes the notebook "changed".
 *
 * Content placed on it (a stroke, a paste, a dropped selection, a text box, a photo) makes it a real
 * page, in the same undo step as the content: undo takes both away and the ghost is back. A new
 * ghost then waits after the new page. Like everywhere else in a notebook, content belongs to the
 * page its middle ([centreY]) is on, the gap below a page included.
 *
 * Endless canvases have no pages, so no ghost.
 */
internal object GhostPage {
  /** Top of the ghost (page units): where page [count] would start. */
  fun top(count: Int, pitch: Float): Float = count * pitch

  /**
   * The ghost's bottom edge (page units), which is how far the notebook view reaches: the pan clamp
   * lets the view scroll until this rests at the bottom of the screen, with a page gap under it.
   */
  fun end(count: Int, pitch: Float, pageHeight: Float): Float = top(count, pitch) + pageHeight

  /**
   * Whether content whose middle is at [centreY] lands on the ghost, so the ghost must turn into a
   * real page first. Anything at or below the ghost's top counts: there is nothing further down to
   * belong to, and the view never reaches far past the ghost.
   */
  fun turnsReal(count: Int, pitch: Float, centreY: Float): Boolean = centreY >= top(count, pitch)

  /** The page count once content with its middle at [centreY] is placed: one more if it lands on the ghost. */
  fun countAfter(count: Int, pitch: Float, centreY: Float): Int = if (turnsReal(count, pitch, centreY)) count + 1 else count

  /**
   * Whether [centreY] is on the ghost itself (its paper or the gap below it), not further down.
   * Used when a notebook opens: ink saved on the ghost (the app stopped between saving the strokes
   * and saving the page count) brings its page back. Ink further down is left as it was, so a stray
   * stroke can never add a run of empty pages.
   */
  fun isOnGhost(count: Int, pitch: Float, centreY: Float): Boolean =
    centreY >= top(count, pitch) && centreY < top(count + 1, pitch)

  /** The page count to open with, given the middles of everything saved ([centres], page units). */
  fun repairedCount(count: Int, pitch: Float, centres: Sequence<Float>): Int =
    if (centres.any { isOnGhost(count, pitch, it) }) count + 1 else count

  /**
   * The PDF page under each page once the ghost becomes page [count]: plain paper (-1) for it.
   * A notebook without a PDF keeps its empty list.
   */
  fun backgroundsAfter(backgrounds: List<Int>): List<Int> = if (backgrounds.isEmpty()) backgrounds else backgrounds + -1

  /**
   * The page a new stroke starting at [y] is drawn on, for choosing its live colour: the ghost
   * ([count]) below the last page instead of the last page itself (on a PDF notebook the last page
   * may be white while the ghost is plain paper).
   */
  fun pageForLiveInk(count: Int, pitch: Float, y: Float, clampedPage: Int): Int = if (turnsReal(count, pitch, y)) count else clampedPage
}
