package dev.penlab.app.ink

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRastersThresholdTest {
  @Test
  fun tabletKeepsTheFixedLimit() {
    // 2560 px wide tablet: 0.6 x 2560 = 1536, so the 1000 px limit decides, as before.
    assertTrue(PageRasters.drawsFromPicture(pageWidthPx = 999f, viewWidthPx = 2560))
    assertFalse(PageRasters.drawsFromPicture(pageWidthPx = 1000f, viewWidthPx = 2560))
  }

  @Test
  fun phonePageFittedToTheScreenIsDrawnLive() {
    // A page fitted to a 1080 px or 720 px phone screen is the normal view there, not "zoomed out".
    assertFalse(PageRasters.drawsFromPicture(pageWidthPx = 1040f, viewWidthPx = 1080))
    assertFalse(PageRasters.drawsFromPicture(pageWidthPx = 700f, viewWidthPx = 720))
    assertFalse(PageRasters.drawsFromPicture(pageWidthPx = 900f, viewWidthPx = 1080))
  }

  @Test
  fun phoneZoomedOutStillUsesPictures() {
    // Several pages across a 1080 px screen: pictures, so scrolling stays smooth.
    assertTrue(PageRasters.drawsFromPicture(pageWidthPx = 500f, viewWidthPx = 1080))
    assertTrue(PageRasters.drawsFromPicture(pageWidthPx = 300f, viewWidthPx = 720))
  }
}
