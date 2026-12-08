package dev.penlab.app.projector

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** The projector's copy of a lasso drag must put the selection exactly where the tablet's overlay draws it. */
class SelectionDragMatrixTest {
  private fun map(m: FloatArray, x: Float, y: Float): Pair<Float, Float> =
    (m[0] * x + m[1] * y + m[2]) to (m[3] * x + m[4] * y + m[5])

  private fun assertMaps(m: FloatArray, x: Float, y: Float, ex: Float, ey: Float) {
    val (mx, my) = map(m, x, y)
    assertEquals(ex, mx, 1e-3f)
    assertEquals(ey, my, 1e-3f)
  }

  @Test
  fun untouchedSelectionStaysWhereItIs() {
    val m = selectionDragMatrix(0f, 0f, 1f, 1f, 123f, 45f, 0f, 300f, 200f)
    assertArrayEquals(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), m, 1e-6f)
  }

  @Test
  fun dragMovesByThePenOffset() {
    val m = selectionDragMatrix(40f, -15f, 1f, 1f, 0f, 0f, 0f, 0f, 0f)
    assertMaps(m, 10f, 20f, 50f, 5f)
  }

  @Test
  fun resizeKeepsTheAnchorStillAndScalesAwayFromIt() {
    val m = selectionDragMatrix(0f, 0f, 2f, 0.5f, 100f, 100f, 0f, 0f, 0f)
    assertMaps(m, 100f, 100f, 100f, 100f)
    assertMaps(m, 150f, 140f, 200f, 120f)
  }

  @Test
  fun turnIsClockwiseOnScreenAboutTheCentre() {
    // Android's setRotate(90, cx, cy) takes (cx + 10, cy) to (cx, cy + 10): y points down, so that is clockwise on screen.
    val m = selectionDragMatrix(0f, 0f, 1f, 1f, 0f, 0f, 90f, 50f, 50f)
    assertMaps(m, 50f, 50f, 50f, 50f)
    assertMaps(m, 60f, 50f, 50f, 60f)
  }

  @Test
  fun composedInTheOverlaysOrderTranslateThenScaleThenRotate() {
    // The tablet overlay: pageToScreen.preTranslate(dx, dy).preScale(sx, sy, ax, ay).preRotate(deg, cx, cy),
    // so a point is turned first, then scaled, then moved.
    val m = selectionDragMatrix(5f, 7f, 2f, 3f, 10f, 20f, 90f, 0f, 0f)
    // (1, 0) -> turned (0, 1) -> scaled about (10, 20): (10 + 2 * (0 - 10), 20 + 3 * (1 - 20)) = (-10, -37) -> moved (-5, -30).
    assertMaps(m, 1f, 0f, -5f, -30f)
    assertEquals(1f, m[8], 0f)
  }
}
