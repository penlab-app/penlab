package dev.penlab.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the laser pointer is offered and when it switches itself off. */
class LaserAvailabilityTest {
  @Test
  fun availableInPresentProjectorOrWhileRecordingAndNowhereElse() {
    assertFalse(laserAvailable(present = false, projectorActive = false, screenRecording = false))
    assertTrue(laserAvailable(present = true, projectorActive = false, screenRecording = false))
    assertTrue(laserAvailable(present = false, projectorActive = true, screenRecording = false))
    assertTrue(laserAvailable(present = false, projectorActive = false, screenRecording = true))
    assertTrue(laserAvailable(present = true, projectorActive = true, screenRecording = true))
  }

  @Test
  fun everyCombinationFollowsTheRuleExactly() {
    for (p in listOf(false, true)) for (j in listOf(false, true)) for (r in listOf(false, true)) {
      assertEquals("$p $j $r", p || j || r, laserAvailable(p, j, r))
    }
  }

  @Test
  fun activeAndNowUnavailableMeansOff() {
    assertFalse(nextLaserOn(on = true, available = false))
    assertTrue(nextLaserOn(on = true, available = true))
    assertFalse(nextLaserOn(on = false, available = true))
    assertFalse(nextLaserOn(on = false, available = false))
  }

  @Test
  fun itDoesNotComeBackByItselfWhenAvailableAgain() {
    var on = true
    on = nextLaserOn(on, available = false) // presenting ended
    on = nextLaserOn(on, available = true) // presenting again
    assertFalse(on)
  }

  @Test
  fun aTapTogglesItButNeverSwitchesItOnWhenUnavailable() {
    assertTrue(laserAfterTap(on = false, available = true))
    assertFalse(laserAfterTap(on = true, available = true))
    assertFalse(laserAfterTap(on = false, available = false))
    assertFalse(laserAfterTap(on = true, available = false))
  }

  @Test
  fun theButtonSitsRightAfterTheLastToolAndIsAbsentWhenUnavailable() {
    val items = listOf(DockItem.Tool(0), DockItem.Tool(1), DockItem.Tool(4), DockItem.Instruments, DockItem.More, DockItem.Undo, DockItem.Redo)
    assertSame(items, withLaserCell(items, available = false))
    assertEquals(
      listOf(DockItem.Tool(0), DockItem.Tool(1), DockItem.Tool(4), DockItem.Laser, DockItem.Instruments, DockItem.More, DockItem.Undo, DockItem.Redo),
      withLaserCell(items, available = true),
    )
    // Not added twice, and without any tool cell it goes last.
    assertEquals(1, withLaserCell(withLaserCell(items, true), true).count { it is DockItem.Laser })
    assertEquals(listOf(DockItem.Undo, DockItem.Laser), withLaserCell(listOf(DockItem.Undo), true))
  }

  @Test
  fun theLaserCellHasItsOwnKeyAndStaysOnTheWheel() {
    val keys = listOf(DockItem.Undo, DockItem.Redo, DockItem.Paper, DockItem.Instruments, DockItem.Clear, DockItem.Layers, DockItem.More, DockItem.Laser).map { it.key }
    assertEquals(keys.size, keys.toSet().size)
    val (inner, outer) = wheelRingItems(listOf(DockItem.Laser), emptyList())
    assertTrue(inner.isEmpty())
    assertEquals(listOf<DockItem>(DockItem.Laser), outer)
  }

  @Test
  fun androidsRecordingStateMapsToABoolean() {
    assertTrue(isScreenRecordingState(1)) // SCREEN_RECORDING_STATE_VISIBLE
    assertFalse(isScreenRecordingState(0)) // SCREEN_RECORDING_STATE_NOT_VISIBLE
  }
}
