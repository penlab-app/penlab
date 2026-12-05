package dev.penlab.app.ink

/**
 * A plugin result that has just landed on the page and can still be kept, discarded or swapped
 * in for the handwriting it was made from. Pure decisions only (no views), so they are unit
 * tested; the canvas does the undoing and removing.
 *
 * Everything is judged against [StrokeHistory.position]. The preview is "intact" while the page
 * has had no step but the placement and the user's own moves of the result ([resync]). Any
 * other step (a new stroke, an erase, a text edit, an undo) makes it not intact, and then
 * nothing may be undone on its behalf: undoing past such a step would take away work that is
 * not part of the preview.
 *
 * [T] is a stroke in the app.
 */
class ResultPreview<T> private constructor(
  private val before: Int,
  private var expected: Int,
  /** The handwriting the result was made from (what was selected when the action started). */
  val source: List<T>,
) {
  /** Whether [source] is shown as swapped out: Keep then also removes it. */
  var replaceSource = false
    private set

  /** There is handwriting to swap out. */
  val canReplace: Boolean
    get() = source.isNotEmpty()

  fun setReplaceSource(on: Boolean) {
    replaceSource = on && canReplace
  }

  /** The user moved, resized or turned the result: that step belongs to the preview. */
  fun resync(position: Int) {
    expected = position
  }

  /** True while the page is exactly as the placement and the user's own edits of it left it. */
  fun isIntact(position: Int): Boolean = position == expected

  /** Keep removes [source] only when the user asked for it and nothing else has changed. */
  fun removeSourceOnKeep(position: Int): Boolean = replaceSource && isIntact(position)

  /** How many steps Discard undoes: all of the preview's, or none if the page moved on. */
  fun stepsToDiscard(position: Int): Int = if (isIntact(position)) position - before else 0

  companion object {
    /**
     * Whether a result lands as a preview (selected, with keep and discard). Yes when nothing was
     * selected (a new thing to put somewhere) and when it is a new version of the selection. No for
     * a result made from a selection that is not a new version of it (marks on a puzzle, a note
     * beside the work): it belongs where the plugin put it, and the selection must stay for the
     * next action (Check, then Hint, on the same puzzle).
     */
    fun landsAsPreview(wasEmpty: Boolean, replacesSelection: Boolean): Boolean = wasEmpty || replacesSelection

    /**
     * A preview of one undo step recorded between positions [before] and [after]. Null when the
     * placement did not make exactly one step (nothing placed, or folded into a larger group):
     * Discard could not be exact, so there is nothing to offer.
     */
    fun <T> begin(before: Int, after: Int, source: List<T>): ResultPreview<T>? =
      if (after == before + 1) ResultPreview(before, after, source) else null
  }
}

/**
 * Where the preview's two round buttons go, in canvas pixels: Discard at the box's top-right
 * corner, Keep at its bottom-right corner (both already turned with the page and selection).
 */
class ResultPreviewAnchors(
  val discardX: Float,
  val discardY: Float,
  val keepX: Float,
  val keepY: Float,
  val canReplace: Boolean,
  val replaceOn: Boolean,
)
