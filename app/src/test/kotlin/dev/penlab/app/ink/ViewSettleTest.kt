package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewSettleTest {
  @Test
  fun resizeMovesTheEndBackUpToTheBottomButNeverPastTheTopLimit() {
    // 600 px of empty space under the end, the content is scrolled 2000 px above its resting top: move down 600.
    assertEquals(600f, ViewSettle.shiftDown(pastEnd = 600f, pageTop = -2000f, topLimit = 80f), 0f)
    // A short notebook: its top is already at the limit, so nothing moves.
    assertEquals(0f, ViewSettle.shiftDown(pastEnd = 600f, pageTop = 80f, topLimit = 80f), 0f)
    // Only 100 px of room before the top reaches its limit: move just that far.
    assertEquals(100f, ViewSettle.shiftDown(pastEnd = 600f, pageTop = -20f, topLimit = 80f), 0f)
    // The end is still below the bottom of the screen: nothing to do.
    assertEquals(0f, ViewSettle.shiftDown(pastEnd = -300f, pageTop = -2000f, topLimit = 80f), 0f)
  }

  // ---- Resize settle: 4 A4 portrait pages (2100 x 2970 units) at 75%, Tab S9 ----------------------

  private val pageW = 2100f
  private val end = 4 * 2970f + 3 * 120f // the content's end in page units (pages + gaps)
  private val scale75 = 0.809f // 75% of true size at about 274 dpi: the page is 1700 px wide

  private fun resize(view: ViewSettle.Level, oldW: Float, oldH: Float, newW: Float, newH: Float, left: Float = 0f, right: Float = 0f) =
    ViewSettle.afterResize(view, pageW, end, oldW, oldH, newW, newH, left, right, 0f, 160f, 0.1f, 8f)

  @Test
  fun aFittedViewStaysFittedAfterARotation() {
    val fit = 2560f / pageW
    val view = ViewSettle.Level(fit, 0f, 1600f - end * fit) // fitted to landscape, end at the bottom
    val out = resize(view, 2560f, 1600f, 1600f, 2560f)
    assertEquals(1600f / pageW, out.scale, 1e-6f)
    assertEquals(0f, out.tx, 0f)
    assertEquals(2560f, out.ty + end * out.scale, 0.01f) // end rests at the bottom
  }

  @Test
  fun aNotebookOpenedWithItsMarginStaysFittedAfterARotation() {
    // How a notebook opens: fitted with a 24 dp margin each side (51 px at 340 dpi), a 4% gap from
    // edge-to-edge, which used to count as a custom zoom and left a portrait page wider than the screen.
    val m = 51f
    val fit = (2560f - 2 * m) / pageW
    val view = ViewSettle.Level(fit, m, 160f) // top of the notebook below the top buttons
    val out = ViewSettle.afterResize(view, pageW, end, 2560f, 1600f, 1600f, 2560f, 0f, 0f, 0f, 160f, 0.1f, 8f, fitMargin = m)
    assertEquals((1600f - 2 * m) / pageW, out.scale, 1e-6f)
    assertEquals(m, out.tx, 0.01f)
  }

  @Test
  fun aCustomZoomIsKeptAndOnlyClampedOnARotationAndBack() {
    // 75%: narrower than landscape (centred), wider than portrait (1700 > 1600). Zoom is the user's choice.
    val view = ViewSettle.Level(scale75, (2560f - pageW * scale75) / 2f, 1600f - end * scale75)
    val portrait = resize(view, 2560f, 1600f, 1600f, 2560f)
    assertEquals(scale75, portrait.scale, 0f)
    assertEquals(-50f, portrait.tx, 1f) // same page centre in the middle; edges beyond both screen edges
    assertTrue(portrait.tx <= 0f && portrait.tx + pageW * scale75 >= 1600f)
    assertEquals(2560f, portrait.ty + end * scale75, 0.01f) // end rests at the bottom
    val back = resize(portrait, 1600f, 2560f, 2560f, 1600f)
    assertEquals(scale75, back.scale, 0f) // not 113%
    assertEquals((2560f - pageW * scale75) / 2f, back.tx, 0.01f) // centred again
  }

  @Test
  fun aPageStillWiderThanTheViewKeepsItsEdgesBeyondTheScreenEdges() {
    // Zoomed in (page 3400 px) and scrolled sideways; a height-only change must not strand it right of the edge.
    val view = ViewSettle.Level(1.619f, 300f, -9000f)
    val out = resize(view, 1600f, 2560f, 1600f, 2000f)
    assertEquals(0f, out.tx, 0f) // clamped: left edge at the screen edge, never inside it
    assertTrue(out.tx + pageW * out.scale >= 1600f)
  }

  @Test
  fun aNarrowerPageIsCentredAfterTheResize() {
    val view = ViewSettle.Level(0.3f, 0f, 160f) // 630 px page
    val out = resize(view, 1600f, 2560f, 2560f, 1600f)
    assertEquals((2560f - pageW * out.scale) / 2f, out.tx, 0.01f)
  }

  @Test
  fun resizeUsesThePanClamp() {
    assertEquals(100f, ViewSettle.clampX(40f, 800f, 1000f, 100f, 100f), 0f) // narrower: centred in the free space
    assertEquals(0f, ViewSettle.clampX(410f, 1700f, 1600f, 0f, 0f), 0f) // wider: left edge at the screen edge at most
    assertEquals(-100f, ViewSettle.clampX(-500f, 1700f, 1600f, 0f, 0f), 0f) // right edge at the screen edge at least
    assertEquals(160f, ViewSettle.clampTop(300f, 160f), 0f)
  }

  @Test
  fun aSlipOfADegreeIsLevelButADeliberateTurnIsNot() {
    assertTrue(ViewSettle.isNearLevel(0.5f))
    assertTrue(ViewSettle.isNearLevel(-1f))
    assertFalse(ViewSettle.isNearLevel(5f))
  }

  @Test
  fun clampPagesInViewCentersNarrowLevelAndTurnedA4Pages() {
    // Landscape (turned) A4: 2970 x 2100 at 0.5x = 1485 px wide, narrower than 2560 px screen.
    val m = floatArrayOf(0.5f, 0f, 50f, 0f, 0.5f, 200f, 0f, 0f, 1f)
    val delta = ViewSettle.clampPagesInView(
      matrixValues = m,
      pageWidth = 2970f,
      pageHeight = 2100f,
      activePageTop = 0f,
      totalHeight = 2100f,
      screenWidth = 2560f,
      leftInset = 0f,
      rightInset = 0f,
      topLimit = 120f,
    )
    assertEquals((2560f - 1485f) / 2f - 50f, delta.dx, 1e-3f)
    assertEquals(120f - 200f, delta.dy, 1e-3f)
  }

  @Test
  fun clampPagesInViewUsesSwappedDimensionsAt90Degrees() {
    // 1-page Portrait A4 (2100 x 2970) rotated 90 deg CW at scale 1.0:
    // screen width becomes 2970 (> 2560), screen height becomes 2100.
    // Page [0..2100] x [0..2970] mapped by (sx=0, kx=-1, tx=3100, ky=1, sy=0, ty=160) occupies X=[130, 3100], Y=[160, 2260].
    val m = floatArrayOf(0f, -1f, 3100f, 1f, 0f, 160f, 0f, 0f, 1f)
    val delta = ViewSettle.clampPagesInView(
      matrixValues = m,
      pageWidth = 2100f,
      pageHeight = 2970f,
      activePageTop = 0f,
      totalHeight = 2970f,
      screenWidth = 2560f,
      leftInset = 0f,
      rightInset = 0f,
      topLimit = 120f,
    )
    // Left edge was pulled inside (130 > 0) while page is 2970 px wide: clamps left edge back to 0.
    assertEquals(-130f, delta.dx, 1e-3f)
    // Top edge at 160 > topLimit 120: pulls top back to 120.
    assertEquals(-40f, delta.dy, 1e-3f)
  }

  @Test
  fun clampPagesInViewHandles180DegreesWithoutNegativeScaleBug() {
    // Portrait A4 rotated 180 deg at scale 1.0: sx=-1, sy=-1, tx=2200, ty=3200 -> X=[100, 2200], Y=[230, 3200].
    val m = floatArrayOf(-1f, 0f, 2200f, 0f, -1f, 3200f, 0f, 0f, 1f)
    val delta = ViewSettle.clampPagesInView(
      matrixValues = m,
      pageWidth = 2100f,
      pageHeight = 2970f,
      activePageTop = 0f,
      totalHeight = 2970f,
      screenWidth = 2560f,
      leftInset = 0f,
      rightInset = 0f,
      topLimit = 100f,
    )
    // 2100 px page centered in 2560 px screen sits at X=230; currently X=100 -> dx = +130.
    assertEquals(130f, delta.dx, 1e-3f)
    // Top edge at Y=230 > topLimit 100 -> dy = -130.
    assertEquals(-130f, delta.dy, 1e-3f)
  }

  @Test
  fun clampPagesInViewAllowsMultiPageHorizontalScrollAtMinus90Degrees() {
    // 3-page A4 rotated -90 deg CCW at scale 0.5: ky=-1*0.5=-0.5, kx=0.5.
    // X spans 0..totalHeight*0.5; shifted far right so minX > leftInset must clamp back to leftInset.
    val totalH = 3 * 2970f + 2 * 120f
    val m = floatArrayOf(0f, 0.5f, 200f, -0.5f, 0f, 1100f, 0f, 0f, 1f)
    val delta = ViewSettle.clampPagesInView(
      matrixValues = m,
      pageWidth = 2100f,
      pageHeight = 2970f,
      activePageTop = 0f,
      totalHeight = totalH,
      screenWidth = 2560f,
      leftInset = 80f,
      rightInset = 0f,
      topLimit = 100f,
    )
    // minX = 200 > leftInset 80 while strip width = totalH*0.5 = 4575 > free -> dx = -120.
    assertEquals(-120f, delta.dx, 1e-3f)
    // minY = 1100 - 2100*0.5 = 50 <= 100 -> dy = 0.
    assertEquals(0f, delta.dy, 1e-3f)
  }

  // ---- The end of the notebook: the ghost page's bottom rests at the bottom of the screen ---------

  /** Level A4 pages at scale 0.5, scrolled so the top is at [ty]; screen 1600 x 2560, end at [end]. */
  private fun clampLevel(ty: Float, end: Float, bottomLimit: Float = 2560f, endPadding: Float = 0f) =
    ViewSettle.clampPagesInView(
      matrixValues = floatArrayOf(0.5f, 0f, 275f, 0f, 0.5f, ty, 0f, 0f, 1f),
      pageWidth = 2100f, pageHeight = 2970f, activePageTop = 0f, totalHeight = end,
      screenWidth = 1600f, leftInset = 0f, rightInset = 0f, topLimit = 100f,
      bottomLimit = bottomLimit, endPadding = endPadding,
    )

  @Test
  fun aScrollPastTheEndStopsWithTheEndAtTheBottom() {
    // Three pages plus the ghost: end = 4 * 2970 + 3 * 120 = 12240 units = 6120 px at 0.5.
    val end = 4 * 2970f + 3 * 120f
    // Scrolled so the end sits at 2000 px, 560 px above the screen's bottom: moved down 560.
    assertEquals(560f, clampLevel(ty = 2000f - end * 0.5f, end = end).dy, 1e-3f)
    // The end below the screen: free to scroll.
    assertEquals(0f, clampLevel(ty = 3000f - end * 0.5f, end = end).dy, 1e-3f)
    // With a page gap of padding (120 units = 60 px), the end rests 60 px above the bottom instead.
    assertEquals(500f, clampLevel(ty = 2000f - end * 0.5f, end = end, endPadding = 120f).dy, 1e-3f)
  }

  @Test
  fun aShortNotebookStaysAtTheTopInsteadOfFollowingTheEnd() {
    // One page plus the ghost (6060 units) zoomed out to 0.2 is 1212 px, shorter than the screen.
    val m = floatArrayOf(0.2f, 0f, 590f, 0f, 0.2f, 100f, 0f, 0f, 1f)
    val delta = ViewSettle.clampPagesInView(
      matrixValues = m, pageWidth = 2100f, pageHeight = 2970f, activePageTop = 0f, totalHeight = 2 * 2970f + 120f,
      screenWidth = 1600f, leftInset = 0f, rightInset = 0f, topLimit = 100f, bottomLimit = 2560f,
    )
    assertEquals(0f, delta.dy, 1e-3f)
  }

  @Test
  fun withoutABottomLimitTheEndIsFree() {
    val end = 4 * 2970f + 3 * 120f
    assertEquals(0f, clampLevel(ty = -1_000_000f, end = end, bottomLimit = Float.NEGATIVE_INFINITY).dy, 1e-3f)
  }

  @Test
  fun theTopLimitStillWinsWhenBothApply() {
    // Pulled down past the top limit: moved back up, whatever the end does.
    assertEquals(-400f, clampLevel(ty = 500f, end = 2 * 2970f + 120f).dy, 1e-3f)
  }

  @Test
  fun turnedViewsKeepAFreeBottomEvenWithTheEndLimitPassed() {
    val end = 4 * 2970f + 3 * 120f
    // 90°: the same matrix as clampPagesInViewUsesSwappedDimensionsAt90Degrees, now with the limit the
    // canvas passes. The page's width fits the screen height; it is not pinned to the top.
    val turned = ViewSettle.clampPagesInView(
      matrixValues = floatArrayOf(0f, -1f, 3100f, 1f, 0f, 100f, 0f, 0f, 1f),
      pageWidth = 2100f, pageHeight = 2970f, activePageTop = 0f, totalHeight = end,
      screenWidth = 2560f, leftInset = 0f, rightInset = 0f, topLimit = 120f,
      bottomLimit = 1600f, endPadding = 120f,
    )
    assertEquals(0f, turned.dy, 1e-3f)
    // 180°: the end is at the top of the screen; only the top limit applies, as before.
    val upsideDown = ViewSettle.clampPagesInView(
      matrixValues = floatArrayOf(-1f, 0f, 2200f, 0f, -1f, 3200f, 0f, 0f, 1f),
      pageWidth = 2100f, pageHeight = 2970f, activePageTop = 0f, totalHeight = 2970f,
      screenWidth = 2560f, leftInset = 0f, rightInset = 0f, topLimit = 100f,
      bottomLimit = 2560f, endPadding = 120f,
    )
    assertEquals(-130f, upsideDown.dy, 1e-3f)
  }

  @Test
  fun aSlightlyTurnedViewStillStopsAtTheEnd() {
    // 10° turn at scale 0.5, end far above the screen's bottom: pushed down.
    val a = Math.toRadians(10.0)
    val c = (0.5 * kotlin.math.cos(a)).toFloat()
    val sn = (0.5 * kotlin.math.sin(a)).toFloat()
    val end = 4 * 2970f + 3 * 120f
    val delta = ViewSettle.clampPagesInView(
      matrixValues = floatArrayOf(c, -sn, 400f, sn, c, -6000f, 0f, 0f, 1f),
      pageWidth = 2100f, pageHeight = 2970f, activePageTop = 0f, totalHeight = end,
      screenWidth = 1600f, leftInset = 0f, rightInset = 0f, topLimit = 100f, bottomLimit = 2560f,
    )
    val lowest = maxOf(c * end - 6000f, sn * 2100f + c * end - 6000f)
    assertEquals(2560f - lowest, delta.dy, 1e-2f)
  }
}
