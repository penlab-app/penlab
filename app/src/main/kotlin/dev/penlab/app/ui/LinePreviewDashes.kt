package dev.penlab.app.ui

import androidx.compose.ui.graphics.PathEffect
import dev.penlab.app.ink.LineType

/**
 * Dash layout for the SMALL line-type pictures (the options panel cells, the pen ring items, the
 * hub sample). Real ink is cut by [dev.penlab.app.ink.LinePattern] in ISO proportions (centre line
 * = 24d dash, 3d gap, dot, 3d gap), which at a 40 dp preview is under one period long: the
 * Centre and Phantom pictures both showed "long dash, dot" and looked identical.
 *
 * So previews use their own scale: the pattern's lengths are shrunk until about
 * [PREVIEW_PERIODS] full periods of the longest pattern (Phantom) fit, with floors that keep it
 * readable at that size: a dot is as long as the stroke is wide, every gap is at least
 * [PREVIEW_MIN_GAP] stroke widths, a long dash at least [PREVIEW_MIN_DASH] stroke widths. The
 * order and the relative sizes of dash, dot and gap are kept; only the absolute scale changes.
 * One scale is shared by all patterns so Centre and Phantom show the same long dash, as they do
 * in real ink. Only previews use this: strokes drawn on the page are untouched.
 */
internal const val LINE_PREVIEW_STROKE_DP = 1.8f

/** Full periods of the longest pattern that a preview line should show. */
internal const val PREVIEW_PERIODS = 2f

/** Smallest gap, in stroke widths, so a dot never fuses with its neighbours. */
internal const val PREVIEW_MIN_GAP = 1.25f

/** Smallest long dash, in stroke widths, so it stays clearly longer than a dot. */
internal const val PREVIEW_MIN_DASH = 3f

/**
 * The on/off lengths (pixels, alternating, starting with "on") that draw [pattern] on a preview
 * line [lengthPx] long with a [strokePx] wide stroke. Meant for BUTT caps: the lengths are what
 * you see (a dot is a square [strokePx] long). Pure, so it is unit-tested without a canvas.
 */
internal fun previewDashIntervals(pattern: FloatArray, lengthPx: Float, strokePx: Float): FloatArray {
  if (pattern.isEmpty() || strokePx <= 0f) return FloatArray(0)
  return layout(pattern, previewScale(lengthPx, strokePx), strokePx)
}

/** Pixels per pattern unit shared by every preview: the largest that fits the longest pattern. */
private fun previewScale(lengthPx: Float, strokePx: Float): Float {
  val target = lengthPx / PREVIEW_PERIODS
  var best = strokePx // never bigger than the real proportions (one unit = one stroke width)
  for (type in LineType.entries) {
    val pattern = type.pattern ?: continue
    if (period(layout(pattern, best, strokePx)) <= target) continue
    var low = 0f
    var high = best
    repeat(24) {
      val mid = (low + high) / 2f
      if (period(layout(pattern, mid, strokePx)) <= target) low = mid else high = mid
    }
    best = low
  }
  return best
}

private fun period(intervals: FloatArray): Float = intervals.sum()

private fun layout(pattern: FloatArray, scale: Float, stroke: Float): FloatArray =
  FloatArray(pattern.size) { i ->
    val length = pattern[i] * scale
    if (i % 2 == 0) {
      if (pattern[i] <= 0f) stroke else maxOf(length, stroke * PREVIEW_MIN_DASH) // 0 = a dot
    } else {
      maxOf(length, stroke * PREVIEW_MIN_GAP)
    }
  }

/** The Compose path effect for [type]'s preview (null for solid); draw with a butt cap. */
internal fun previewDashEffect(type: LineType, lengthPx: Float, strokePx: Float): PathEffect? =
  type.pattern?.let { PathEffect.dashPathEffect(previewDashIntervals(it, lengthPx, strokePx)) }
