package dev.penlab.app.ui

import dev.penlab.app.plugins.external.ScreenLaunch
import dev.penlab.sdk.PenLabBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkPillTest {
  @Test
  fun thePillCountsSecondsThenMinutes() {
    assertEquals("Drawing · 0 s", workPillText("Drawing", 0))
    assertEquals("Drawing · 59 s", workPillText("Drawing", 59_999))
    assertEquals("Drawing · 1 min 5 s", workPillText("Drawing", 65_000))
    assertEquals("Drawing · 0 s", workPillText("Drawing", -10))
  }

  @Test
  fun backgroundWorkIsOfferedOnlyWhenPenLabCanTakeItOver() {
    assertTrue(PenLabBridge.FEATURE_BACKGROUND_WORK in ScreenLaunch.hostFeatures(backgroundWork = true))
    assertFalse(PenLabBridge.FEATURE_BACKGROUND_WORK in ScreenLaunch.hostFeatures(backgroundWork = false))
    // The other features are always there.
    assertTrue(ScreenLaunch.HOST_FEATURES.all { it in ScreenLaunch.hostFeatures(backgroundWork = false) })
  }
}
