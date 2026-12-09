package dev.penlab.app.ink

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * The lasso and vector ink (a typeset equation): the item is picked up by its glyphs, with the rule strokes use, not by its
 * box. A loop must cover enough of the glyph ink ([isMostlyInside]); a drawn line must cross it ([crossesLine]). The glyph
 * outlines are flattened once on the Android side (ItemPainter) and handed here as polylines; everything below is plain
 * maths so it is unit tested.
 */

/** The most outline points kept per picture: enough to judge a loop, few enough to test on every lasso release. */
internal const val MAX_INK_SAMPLES = 512

/**
 * Points spread evenly along a picture's glyph outlines: x, y pairs in [xy]. Contour k (one closed outline) is the points
 * from `starts[k]` up to the next start, so segments are never drawn across from one glyph to another.
 */
internal class InkSamples(val xy: FloatArray, val starts: IntArray) {
  val size: Int get() = xy.size / 2

  fun contourEnd(k: Int): Int = if (k + 1 < starts.size) starts[k + 1] else size
}

/**
 * The contours in the output of Android's `Path.approximate` (fraction, x, y triples): a new contour starts where two points
 * share a fraction (the path jumps). Each contour comes back as x, y pairs; ones with fewer than [minPoints] are dropped.
 */
internal fun splitContours(approx: FloatArray, minPoints: Int): List<FloatArray> {
  val contours = ArrayList<FloatArray>()
  var start = 0
  for (i in 3..approx.size step 3) {
    if (i == approx.size || approx[i] == approx[i - 3]) {
      val n = (i - start) / 3
      if (n >= minPoints) contours += FloatArray(n * 2) { k -> approx[start + (k / 2) * 3 + 1 + k % 2] }
      start = i
    }
  }
  return contours
}

/**
 * At most [max] points spread evenly by length along closed [contours] (x, y pairs). Even spacing matters: a straight
 * fraction bar flattens to four points and a curly glyph to dozens, so raw points would weigh the "mostly inside" count
 * towards curves. Each contour gets its share of the points by length, and at least one while there are few contours, so a
 * dot or a short dash is never missed.
 */
internal fun sampleContours(contours: List<FloatArray>, max: Int = MAX_INK_SAMPLES): InkSamples {
  val lengths = FloatArray(contours.size) { closedLength(contours[it]) }
  val total = lengths.sum()
  val counts = IntArray(contours.size)
  val steps = FloatArray(contours.size) // spacing along each contour
  val offsets = FloatArray(contours.size) // where along it the first point goes
  if (total <= 0f || !total.isFinite()) {
    for (k in counts.indices) counts[k] = if (k < max && contours[k].isNotEmpty()) 1 else 0
  } else if (contours.size * 2 <= max) {
    val budget = max - contours.size
    for (k in counts.indices) {
      counts[k] = 1 + (budget * lengths[k] / total).toInt()
      steps[k] = lengths[k] / counts[k]
    }
  } else {
    // Many outlines (a long multi-line equation): one point every total / max along all of them in turn, so short outlines
    // share points by length instead of each claiming one.
    val step = total / max
    var walked = 0f
    var left = max
    for (k in counts.indices) {
      val first = kotlin.math.ceil(walked / step).toInt()
      val end = kotlin.math.ceil((walked + lengths[k]) / step).toInt()
      counts[k] = (end - first).coerceIn(0, left)
      left -= counts[k]
      steps[k] = step
      offsets[k] = (first * step - walked).coerceIn(0f, lengths[k])
      walked += lengths[k]
    }
  }
  val xy = FloatArray(counts.sum() * 2)
  val starts = ArrayList<Int>()
  var out = 0
  for ((k, c) in contours.withIndex()) {
    val n = counts[k]
    if (n == 0) continue
    starts += out / 2
    out = samplesAlong(c, n, steps[k], offsets[k], xy, out)
  }
  return InkSamples(xy, starts.toIntArray())
}

/** Length of the closed outline [c] (x, y pairs), including the segment back to its start. */
private fun closedLength(c: FloatArray): Float {
  val n = c.size / 2
  var length = 0f
  for (i in 0 until n) {
    val j = (i + 1) % n
    length += hypot(c[j * 2] - c[i * 2], c[j * 2 + 1] - c[i * 2 + 1])
  }
  return length
}

/**
 * Writes [count] points round the closed outline [c] into [out] from [at], the first [offset] along it and then every [step];
 * returns the next free index.
 */
private fun samplesAlong(c: FloatArray, count: Int, step: Float, offset: Float, out: FloatArray, at: Int): Int {
  var o = at
  val n = c.size / 2
  if (step <= 0f || n < 2) {
    repeat(count) { out[o++] = c[0]; out[o++] = c[1] }
    return o
  }
  var next = offset // distance along the outline of the next point to write
  var walked = 0f
  var written = 0
  for (i in 0 until n) {
    if (written == count) break
    val j = (i + 1) % n
    val ax = c[i * 2]; val ay = c[i * 2 + 1]
    val seg = hypot(c[j * 2] - ax, c[j * 2 + 1] - ay)
    while (written < count && next <= walked + seg) {
      val t = if (seg == 0f) 0f else (next - walked) / seg
      out[o++] = ax + (c[j * 2] - ax) * t
      out[o++] = ay + (c[j * 2 + 1] - ay) * t
      written++
      next = offset + written * step
    }
    walked += seg
  }
  // Rounding can leave the last point or two just past the end: they sit at the start, where the outline closes.
  while (written < count) { out[o++] = c[0]; out[o++] = c[1]; written++ }
  return o
}

/**
 * The samples in page units for an item showing a picture whose view box is ([minX], [minY], [viewWidth], [viewHeight]):
 * stretched to the item's [width] x [height], turned by [rotation] degrees about its centre and moved to ([cx], [cy]).
 * This is exactly what ItemPainter applies when it draws the paths (its `vectorToPage`).
 */
internal fun InkSamples.toPage(
  minX: Float, minY: Float, viewWidth: Float, viewHeight: Float,
  cx: Float, cy: Float, width: Float, height: Float, rotation: Float,
): InkSamples {
  val sx = width / viewWidth
  val sy = height / viewHeight
  val r = Math.toRadians(rotation.toDouble())
  val c = cos(r).toFloat()
  val s = sin(r).toFloat()
  val out = FloatArray(xy.size)
  for (i in 0 until size) {
    val px = (xy[i * 2] - minX) * sx - width / 2
    val py = (xy[i * 2 + 1] - minY) * sy - height / 2
    out[i * 2] = cx + px * c - py * s
    out[i * 2 + 1] = cy + px * s + py * c
  }
  return InkSamples(out, starts)
}

/** True if the loop [lasso] (page units) covers the ink by the strokes' rule ([coversEnough]): a loop round empty space in the box does not. */
internal fun InkSamples.isMostlyInside(lasso: List<Point>): Boolean {
  if (size == 0 || lasso.size < 3) return false
  var left = Float.POSITIVE_INFINITY; var top = Float.POSITIVE_INFINITY
  var right = Float.NEGATIVE_INFINITY; var bottom = Float.NEGATIVE_INFINITY
  for (p in lasso) {
    if (p.x < left) left = p.x
    if (p.x > right) right = p.x
    if (p.y < top) top = p.y
    if (p.y > bottom) bottom = p.y
  }
  var inside = 0
  for (i in 0 until size) {
    val x = xy[i * 2]; val y = xy[i * 2 + 1]
    if (x >= left && x <= right && y >= top && y <= bottom && contains(lasso, x, y)) inside++
  }
  return coversEnough(inside, size)
}

/**
 * True if the drawn line [line] crosses an outline or passes within [tolerance] of it (page units), as strokes are picked
 * up by a line ([crossesLine] on strokes). Passing through the box between glyphs does not count.
 */
internal fun InkSamples.crossesLine(line: List<Point>, tolerance: Float): Boolean {
  if (size == 0 || line.isEmpty()) return false
  for (k in starts.indices) {
    val from = starts[k]
    val to = contourEnd(k)
    for (i in from until to) {
      val ax = xy[i * 2]; val ay = xy[i * 2 + 1]
      if (distanceToPath(line, ax, ay) <= tolerance) return true
      if (to - from < 2) continue
      val j = if (i + 1 < to) i + 1 else from // the outline closes back to its first point
      val bx = xy[j * 2]; val by = xy[j * 2 + 1]
      for (m in 1 until line.size) {
        val p = line[m - 1]; val q = line[m]
        if (segmentsCross(ax, ay, bx, by, p.x, p.y, q.x, q.y)) return true
      }
    }
  }
  return false
}
