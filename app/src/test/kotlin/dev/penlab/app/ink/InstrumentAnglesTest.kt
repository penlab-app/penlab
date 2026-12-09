package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstrumentAnglesTest {

  @Test
  fun aRulerThatDriftedAFewDegreesGoesBackToLevel() {
    assertEquals(0f, InstrumentAngles.settle(3.5f), 0f)
    assertEquals(0f, InstrumentAngles.settle(-3.9f), 0f)
    assertEquals(90f, InstrumentAngles.settle(93f), 0f)
    assertEquals(180f, InstrumentAngles.settle(177f), 0f)
    assertEquals(-90f, InstrumentAngles.settle(-87f), 0f)
  }

  @Test
  fun theFifteenDegreeStepsPullLessThanLevel() {
    assertEquals(45f, InstrumentAngles.settle(46.5f), 0f)
    assertEquals(30f, InstrumentAngles.settle(28.2f), 0f)
    // 3 degrees off a step that is not level: left where the fingers put it.
    assertEquals(48f, InstrumentAngles.settle(48f), 0f)
    // Between steps: untouched.
    assertEquals(7.5f, InstrumentAngles.settle(7.5f), 0f)
  }

  @Test
  fun moreThanOneTurnStillSnaps() {
    assertEquals(360f, InstrumentAngles.settle(362f), 0f)
    assertEquals(405f, InstrumentAngles.settle(404f), 0f)
  }

  @Test
  fun snappedAnglesAreRecognised() {
    assertTrue(InstrumentAngles.isSnapped(0f))
    assertTrue(InstrumentAngles.isSnapped(45f))
    assertTrue(InstrumentAngles.isSnapped(-90f))
    assertFalse(InstrumentAngles.isSnapped(44f))
  }
}
