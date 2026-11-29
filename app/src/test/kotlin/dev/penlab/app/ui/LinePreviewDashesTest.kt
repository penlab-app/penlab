package dev.penlab.app.ui

import dev.penlab.app.ink.LineType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinePreviewDashesTest {
  // The panel's preview: LINE_PREVIEW_STROKE_DP wide, 40 dp box with a 3 dp inset each side.
  private val stroke = LINE_PREVIEW_STROKE_DP
  private val length40 = 40f - 2 * 3f

  private fun intervals(type: LineType, length: Float = length40) = previewDashIntervals(type.pattern!!, length, stroke)

  private fun ons(a: FloatArray) = a.filterIndexed { i, _ -> i % 2 == 0 }
  private fun gaps(a: FloatArray) = a.filterIndexed { i, _ -> i % 2 == 1 }

  @Test
  fun centreAndPhantomDiffer() {
    val centre = intervals(LineType.CENTRE)
    val phantom = intervals(LineType.PHANTOM)
    assertFalse(centre.contentEquals(phantom))
    assertEquals(4, centre.size) // long, gap, dot, gap
    assertEquals(6, phantom.size) // long, gap, dot, gap, dot, gap
  }

  @Test
  fun centreIsLongShortAndPhantomIsLongShortShort() {
    for (length in listOf(length40, 44f - 6f, 60f - 12f)) {
      val centre = ons(intervals(LineType.CENTRE, length))
      val phantom = ons(intervals(LineType.PHANTOM, length))
      // Dots are as long as the stroke is wide; the long dash is clearly longer.
      assertEquals(stroke, centre[1], 1e-4f)
      assertEquals(listOf(stroke, stroke), phantom.drop(1))
      assertTrue(centre[0] >= 3f * stroke)
      // Same long dash in both, as in real ink.
      assertEquals(centre[0], phantom[0], 1e-4f)
    }
  }

  @Test
  fun atLeastOneAndAHalfPeriodsFitIn40dpAndTheRingSizes() {
    for (length in listOf(length40, 44f - 6f, 60f - 12f)) {
      for (type in LineType.entries.filter { it.pattern != null }) {
        val periods = length / intervals(type, length).sum()
        assertTrue("${type.label} shows only $periods periods in $length dp", periods >= 1.5f)
      }
    }
  }

  @Test
  fun everyGapIsAtLeastTheStrokeWidth() {
    for (length in listOf(length40, 44f - 6f, 60f - 12f)) {
      for (type in LineType.entries.filter { it.pattern != null }) {
        for (gap in gaps(intervals(type, length))) {
          assertTrue("${type.label} gap $gap < stroke $stroke", gap >= stroke)
        }
      }
    }
  }

  @Test
  fun dottedAndDashedStayDistinctFromTheChainLines() {
    val dotted = ons(intervals(LineType.DOTTED))
    val dashed = ons(intervals(LineType.DASHED))
    val centre = ons(intervals(LineType.CENTRE))
    assertEquals(listOf(stroke), dotted) // dots only
    assertEquals(1, dashed.size) // evenly dashed, no dots
    assertTrue(dashed[0] > 2f * stroke)
    assertTrue(centre[0] > dashed[0]) // the centre line's long dash is longer than a hidden-edge dash
  }

  @Test
  fun tightSpacesKeepTheFloorsInsteadOfCollapsing() {
    // Far too short for two periods: the dash and dot floors still hold (it overflows, never fuses).
    val phantom = previewDashIntervals(LineType.PHANTOM.pattern!!, 10f, stroke)
    assertTrue(ons(phantom).first() >= 3f * stroke)
    assertTrue(gaps(phantom).all { it >= stroke })
  }

  @Test
  fun solidHasNoPattern() {
    assertEquals(0, previewDashIntervals(FloatArray(0), length40, stroke).size)
  }
}
