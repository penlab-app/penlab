package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * The lasso picks up vector ink (an equation) by its glyphs, not its box. The picture here has two square "glyphs" in
 * opposite corners of a 100 x 50 view box and nothing in between, so the box rule and the ink rule disagree.
 */
class LassoInkTest {
  /** A closed square outline from ([l], [t]) to ([r], [b]), as Path.approximate would flatten it (x, y pairs). */
  private fun square(l: Float, t: Float, r: Float, b: Float) = floatArrayOf(l, t, r, t, r, b, l, b)

  /** A loop round the rectangle ([l], [t]) to ([r], [b]), page units. */
  private fun loop(l: Float, t: Float, r: Float, b: Float) = listOf(Point(l, t), Point(r, t), Point(r, b), Point(l, b))

  private val glyphs = listOf(square(0f, 0f, 10f, 10f), square(90f, 40f, 100f, 50f))

  /** The picture placed as an item centred at (500, 300), 200 x 100 (twice its own size), turned [rotation] degrees. */
  private fun placed(rotation: Float = 0f) =
    sampleContours(glyphs).toPage(0f, 0f, 100f, 50f, cx = 500f, cy = 300f, width = 200f, height = 100f, rotation = rotation)

  // Unturned, the item's box is x 400..600, y 250..350. Glyph A is x 400..420, y 250..270; glyph B x 580..600, y 330..350.

  @Test
  fun aLoopRoundTheGlyphsSelects() {
    assertTrue(placed().isMostlyInside(loop(390f, 240f, 610f, 360f)))
    // Round one glyph only: half the ink, more than the fifth strokes need.
    assertTrue(placed().isMostlyInside(loop(395f, 245f, 425f, 275f)))
  }

  @Test
  fun aLoopRoundAnEmptyCornerOfTheBoxDoesNotSelect() {
    // The box's top-right corner: inside the item's box, but no ink there. The old box rule picked this up.
    assertFalse(placed().isMostlyInside(loop(560f, 240f, 610f, 290f)))
    // The empty middle between the glyphs.
    assertFalse(placed().isMostlyInside(loop(440f, 270f, 560f, 330f)))
  }

  @Test
  fun aLoopThatOnlyGrazesTheInkDoesNotSelect() {
    // Covers only the top edge of glyph A (y 250..252 of 250..270): about 15% of the outline points, under the fifth.
    assertFalse(placed().isMostlyInside(loop(390f, 240f, 430f, 252f)))
  }

  @Test
  fun itemsUseTheStrokesFifth() {
    // A big glyph and a small one whose outline is under a fifth of the total: the small one alone is not enough.
    val ink = sampleContours(listOf(square(0f, 0f, 100f, 100f), square(200f, 0f, 220f, 20f)))
      .toPage(0f, 0f, 220f, 100f, cx = 110f, cy = 50f, width = 220f, height = 100f, rotation = 0f)
    assertFalse(ink.isMostlyInside(loop(195f, -5f, 225f, 25f))) // 80 / 480 of the outline
    assertTrue(ink.isMostlyInside(loop(-5f, -5f, 105f, 105f)))
    assertTrue(coversEnough(1, 5))
    assertFalse(coversEnough(1, 6))
  }

  @Test
  fun aTurnedItemIsPickedUpWhereItsGlyphsAreDrawn() {
    // Turned 90° clockwise about its centre: (px, py) from the centre goes to (-py, px). Glyph A moves to x 530..550, y 200..220.
    val turned = placed(rotation = 90f)
    assertTrue(turned.isMostlyInside(loop(525f, 195f, 555f, 225f)))
    // Where glyph A was before the turn: nothing there now.
    assertFalse(turned.isMostlyInside(loop(395f, 245f, 425f, 275f)))
  }

  @Test
  fun aLineCrossingTheGlyphsSelects() {
    val line = listOf(Point(380f, 260f), Point(620f, 260f)) // through glyph A
    assertTrue(placed().crossesLine(line, tolerance = 5f))
  }

  @Test
  fun aLineThroughTheBoxBetweenTheGlyphsDoesNot() {
    val line = listOf(Point(380f, 300f), Point(620f, 300f)) // across the middle of the box, 30 units from either glyph
    assertFalse(placed().crossesLine(line, tolerance = 5f))
  }

  @Test
  fun aLinePassingCloseToTheInkUsesTheStrokesTolerance() {
    // Glyph A's top edge is y = 250, x 400..420.
    assertTrue(placed().crossesLine(listOf(Point(380f, 246f), Point(440f, 246f)), tolerance = 5f))
    assertFalse(placed().crossesLine(listOf(Point(380f, 240f), Point(440f, 240f)), tolerance = 5f))
  }

  @Test
  fun aLineCrossingATurnedItem() {
    val turned = placed(rotation = 90f)
    assertTrue(turned.crossesLine(listOf(Point(540f, 150f), Point(540f, 260f)), tolerance = 5f)) // through A at x 530..550
    assertFalse(turned.crossesLine(listOf(Point(410f, 150f), Point(410f, 260f)), tolerance = 5f)) // where A was
  }

  @Test
  fun samplesAreCappedAndEven() {
    // A long outline flattened to many points still gives at most MAX_INK_SAMPLES, evenly spaced.
    val circle = FloatArray(4000) { i -> val a = (i / 2) * Math.PI * 2 / 2000; if (i % 2 == 0) (100 * Math.cos(a)).toFloat() else (100 * Math.sin(a)).toFloat() }
    val s = sampleContours(listOf(circle))
    assertTrue(s.size <= MAX_INK_SAMPLES)
    assertTrue(s.size > MAX_INK_SAMPLES - 5)
    val gaps = (1 until s.size).map { hypot(s.xy[it * 2] - s.xy[it * 2 - 2], s.xy[it * 2 + 1] - s.xy[it * 2 - 1]) }
    assertTrue(gaps.max() - gaps.min() < 0.05f * gaps.average().toFloat())
    // A square of side 10 with 4 points: spread by length, not bunched at the corners.
    val sq = sampleContours(listOf(square(0f, 0f, 10f, 10f)), max = 8)
    assertEquals(8, sq.size)
    assertEquals(5f, sq.xy[2], 1e-4f) // the second point is half way along the top edge
  }

  @Test
  fun aDotStillGetsAPoint() {
    val s = sampleContours(listOf(square(0f, 0f, 1000f, 10f), square(500f, 50f, 501f, 51f)))
    assertEquals(2, s.starts.size)
    assertTrue(s.contourEnd(1) - s.starts[1] >= 1)
    assertTrue(s.size <= MAX_INK_SAMPLES)
  }

  @Test
  fun manyOutlinesShareThePointsByLength() {
    // A long multi-line equation: more outlines than points. Every point is still spread along them, none is lost.
    val many = List(600) { i -> square(i * 20f, 0f, i * 20f + 10f, 10f) }
    val s = sampleContours(many)
    assertTrue(s.size in (MAX_INK_SAMPLES - 2)..MAX_INK_SAMPLES)
    // Equal outlines get about the same share: each of the 600 gets 0 or 1 point, and the points cover the whole width.
    assertTrue((0 until s.starts.size).all { s.contourEnd(it) - s.starts[it] <= 1 })
    assertTrue(s.xy[0] < 20f && s.xy[s.xy.size - 2] > 11_000f)
    // A loop round the left half picks up about half the points: enough for the strokes' fifth.
    val ink = s.toPage(0f, 0f, 12_000f, 10f, cx = 6_000f, cy = 5f, width = 12_000f, height = 10f, rotation = 0f)
    assertTrue(ink.isMostlyInside(loop(-5f, -5f, 6_000f, 15f)))
    assertFalse(ink.isMostlyInside(loop(-5f, -5f, 1_000f, 15f)))
  }

  @Test
  fun approximateOutputSplitsAtJumps() {
    // Two contours: fractions 0, .25, .5 then a jump (.5 repeated) to the second, as Path.approximate reports a move.
    val approx = floatArrayOf(0f, 0f, 0f, .25f, 1f, 0f, .5f, 1f, 1f, .5f, 5f, 5f, .75f, 6f, 5f, 1f, 6f, 6f)
    val contours = splitContours(approx, minPoints = 2)
    assertEquals(2, contours.size)
    assertEquals(listOf(0f, 0f, 1f, 0f, 1f, 1f), contours[0].toList())
    assertEquals(listOf(5f, 5f, 6f, 5f, 6f, 6f), contours[1].toList())
  }
}
