package dev.penlab.sdk

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureWatchTest {
  private val watch = CaptureWatch().apply { started() }

  @Test
  fun penLabEndingTheCaptureIsReportedOnce() {
    assertTrue(watch.lost())
    assertFalse(watch.lost())
  }

  @Test
  fun penLabNotComingBackIsALoss() {
    val n = watch.disconnected()
    assertTrue(watch.timedOut(n))
    assertFalse(watch.timedOut(n))
  }

  @Test
  fun penLabComingBackInTimeIsNot() {
    val n = watch.disconnected()
    watch.started() // drawing into the same Surface again
    assertFalse(watch.timedOut(n))
    assertTrue(watch.lost()) // and it can still be lost later
  }

  @Test
  fun anOldTimerDoesNotCutTheNextInterruptionShort() {
    val first = watch.disconnected()
    watch.started()
    val second = watch.disconnected()
    assertFalse(watch.timedOut(first))
    assertTrue(watch.timedOut(second))
  }

  @Test
  fun nothingIsReportedAfterAStop() {
    val n = watch.disconnected()
    watch.stopped()
    assertFalse(watch.timedOut(n))
    assertFalse(watch.lost())
  }
}
