package dev.penlab.app.ui

import dev.penlab.app.ink.InkTool
import dev.penlab.app.ui.WheelGesture.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelGestureTest {
  private val pen = DockItem.Tool(0)
  private val other = DockItem.Tool(1)

  // ---- What letting go does ----

  @Test
  fun letGoOverNothingDoesNothing() {
    assertEquals(Release.NONE, WheelGesture.release(null, 0, targetHasOptions = false, dwelled = false))
    assertEquals(Release.NONE, WheelGesture.release(null, 0, targetHasOptions = false, dwelled = true))
  }

  @Test
  fun letGoOverAnotherToolPicksItOnceAndOverTheSelectedOneAlsoPicksOnce() {
    // The selected tool: the one call is the "again" that opens its options.
    assertEquals(Release.PICK, WheelGesture.release(pen, 0, targetHasOptions = true, dwelled = false))
    assertEquals(Release.PICK, WheelGesture.release(other, 0, targetHasOptions = true, dwelled = false))
  }

  @Test
  fun restingOnAnUnselectedToolSelectsItAndOpensItsOptionsInOneGesture() {
    assertEquals(Release.PICK_THEN_OPTIONS, WheelGesture.release(other, 0, targetHasOptions = true, dwelled = true))
  }

  @Test
  fun restingOnTheSelectedToolStillPicksOnlyOnceSoTheOptionsDoNotToggleShut() {
    assertEquals(Release.PICK, WheelGesture.release(pen, 0, targetHasOptions = true, dwelled = true))
  }

  @Test
  fun restingOnAToolWithoutOptionsOrOnAnActionOnlyPicksOnce() {
    assertEquals(Release.PICK, WheelGesture.release(other, 0, targetHasOptions = false, dwelled = true)) // lasso
    for (action in listOf(DockItem.Paper, DockItem.Instruments, DockItem.More, DockItem.Layers, DockItem.Clear, DockItem.Undo, DockItem.Redo)) {
      assertEquals(Release.PICK, WheelGesture.release(action, 0, targetHasOptions = false, dwelled = true))
    }
  }

  @Test
  fun theLassoHasNoOptionsAndEveryOtherToolHas() {
    assertFalse(WheelGesture.hasOptions(null))
    assertFalse(WheelGesture.hasOptions(InkTool(InkTool.Kind.LASSO, 0xFF000000.toInt(), 0f)))
    assertTrue(WheelGesture.hasOptions(InkTool(InkTool.Kind.PEN, 0xFF000000.toInt(), 2f)))
    assertTrue(WheelGesture.hasOptions(InkTool(InkTool.Kind.HIGHLIGHTER, 0xFFFFEB3B.toInt(), 12f)))
  }

  // ---- The cue on the cell ----

  @Test
  fun theCueShowsOnTheSelectedToolAtOnceAndOnAnotherToolOnlyOnceRestedOn() {
    assertTrue(WheelGesture.opensOptions(pen, 0, targetHasOptions = true, dwelled = false))
    assertFalse(WheelGesture.opensOptions(other, 0, targetHasOptions = true, dwelled = false))
    assertTrue(WheelGesture.opensOptions(other, 0, targetHasOptions = true, dwelled = true))
  }

  @Test
  fun noCueWithoutATargetOnAnActionOrOnAToolWithoutOptions() {
    assertFalse(WheelGesture.opensOptions(null, 0, targetHasOptions = false, dwelled = true))
    assertFalse(WheelGesture.opensOptions(DockItem.Paper, 0, targetHasOptions = false, dwelled = true))
    assertFalse(WheelGesture.opensOptions(pen, 0, targetHasOptions = false, dwelled = false)) // selected lasso
  }

  @Test
  fun theCueAndTheReleaseAgreeForEveryCombination() {
    val targets = listOf(null, pen, other, DockItem.Paper, DockItem.Undo)
    for (t in targets) for (sel in 0..1) for (opt in listOf(false, true)) for (d in listOf(false, true)) {
      val r = WheelGesture.release(t, sel, opt, d)
      val cue = WheelGesture.opensOptions(t, sel, opt, d)
      // A cue means a tool is picked; a double pick always has the cue.
      if (cue) assertTrue(r != Release.NONE)
      if (r == Release.PICK_THEN_OPTIONS) assertTrue(cue)
    }
  }

  @Test
  fun onlyUndoAndRedoKeepTheWheelOpen() {
    assertFalse(WheelGesture.closesWheel(DockItem.Undo))
    assertFalse(WheelGesture.closesWheel(DockItem.Redo))
    for (item in listOf(pen, DockItem.Paper, DockItem.Instruments, DockItem.More, DockItem.Layers, DockItem.Clear)) {
      assertTrue(WheelGesture.closesWheel(item))
    }
  }

  // ---- The pause ----

  @Test
  fun aCellPointedAtWithoutABreakDwellsAfterTheLimit() {
    val d = WheelGesture.Dwell(dwellMs = 400)
    assertFalse(d.update(3, 1000))
    assertFalse(d.update(3, 1399))
    assertTrue(d.update(3, 1400))
    assertTrue(d.update(3, 2000))
  }

  @Test
  fun movingToAnotherCellOrOffEveryCellRestartsTheTimer() {
    val d = WheelGesture.Dwell(dwellMs = 400)
    d.update(3, 0)
    assertTrue(d.update(3, 500))
    assertFalse(d.update(4, 510)) // new cell: starts again
    assertFalse(d.update(4, 900))
    assertTrue(d.update(4, 910))
    assertFalse(d.update(null, 920)) // nothing pointed at never dwells
    assertFalse(d.update(null, 5000))
    assertFalse(d.update(4, 5010)) // back on a cell: a fresh start, not the old one
  }

  @Test
  fun theDefaultPauseIsAboutAThirdToHalfASecond() {
    assertTrue(WheelGesture.DWELL_MS in 300L..600L)
  }
}
