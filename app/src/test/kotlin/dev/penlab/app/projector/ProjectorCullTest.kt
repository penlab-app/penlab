package dev.penlab.app.projector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a projector sink's stroke and item lists are reused while the view moves, instead of rebuilt. */
class ProjectorCullTest {
  private val view = Box(1000f, 2000f, 2000f, 2600f) // 1000 x 600 page units

  @Test
  fun paddedCullAddsHalfTheViewOnEachSide() {
    val cull = paddedCull(view)
    assertEquals(Box(500f, 1700f, 2500f, 2900f), cull)
  }

  @Test
  fun panningWithinTheMarginKeepsTheLists() {
    val cull = paddedCull(view)
    assertTrue(cullStillCovers(cull, view))
    assertTrue(cullStillCovers(cull, Box(1400f, 2250f, 2400f, 2850f))) // moved by 400, 250
    assertTrue(cullStillCovers(cull, Box(500f, 1700f, 1500f, 2300f))) // right at the corner
  }

  @Test
  fun panningPastTheMarginRebuilds() {
    val cull = paddedCull(view)
    assertFalse(cullStillCovers(cull, Box(1600f, 2000f, 2600f, 2600f))) // 100 past the right edge
    assertFalse(cullStillCovers(cull, Box(1000f, 1600f, 2000f, 2200f))) // 100 past the top
  }

  @Test
  fun zoomingOutPastTheMarginRebuilds() {
    val cull = paddedCull(view)
    assertFalse(cullStillCovers(cull, Box(400f, 1600f, 2600f, 3000f)))
  }

  @Test
  fun zoomingFarInRebuildsSoTheListsStaySmall() {
    val cull = paddedCull(view) // 4x the view's area
    assertTrue(cullStillCovers(cull, Box(1125f, 2075f, 1875f, 2525f))) // 3/4 of the size: the cull is about 7x its area
    // A third of the size: the cull is 36x its area, over the limit of 9x, so the lists are rebuilt.
    assertFalse(cullStillCovers(cull, Box(1333f, 2200f, 1667f, 2400f), maxAreaRatio = 9f))
  }

  @Test
  fun anEmptyViewNeverReusesTheLists() {
    assertFalse(cullStillCovers(Box(0f, 0f, 0f, 0f), Box(0f, 0f, 0f, 0f)))
    assertFalse(cullStillCovers(paddedCull(view), Box(1500f, 2300f, 1500f, 2300f)))
  }
}
