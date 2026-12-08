package dev.penlab.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.penlab.app.ink.InkTool
import dev.penlab.app.ink.InkTools
import dev.penlab.app.ink.PenStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolDemosTest {
  /** A clock the test moves by hand. */
  private class FakeClock : DemoClock {
    var now = 0L
    private val tasks = mutableListOf<Triple<Long, () -> Unit, BooleanArray>>()

    override fun schedule(delayMs: Long, block: () -> Unit): () -> Unit {
      val cancelled = BooleanArray(1)
      tasks += Triple(now + delayMs, block, cancelled)
      return { cancelled[0] = true }
    }

    fun advance(ms: Long) {
      val until = now + ms
      while (true) {
        val next = tasks.filter { !it.third[0] && it.first <= until }.minByOrNull { it.first } ?: break
        tasks.remove(next)
        now = next.first
        next.second()
      }
      now = until
    }
  }

  private val pen = InkTool(InkTool.Kind.PEN, 0xFF1565C0.toInt(), 2.2f, PenStyle.FOUNTAIN)
  private val tools = listOf(pen, InkTool(InkTool.Kind.ERASER, 0, 14f, partialErase = true), InkTool(InkTool.Kind.LASSO, 0, 0f))

  private fun state(clock: FakeClock, blocked: Boolean = false) = ToolDemoState(clock).apply {
    demoFor = { key -> if (key == DockItem.Undo.key) null else ToolDemo("t$key", "line") }
    this.blocked = { blocked }
  }

  // ---- What each cell shows --------------------------------------------------------------

  @Test fun pensNameTheirColourAndStyleAndShareThePenClip() {
    val demo = ToolDemos.forItem(DockItem.Tool(0), tools)!!
    assertEquals("Blue fountain pen", demo.title)
    assertEquals(listOf("pens"), demo.clips)
    assertTrue(demo.line.contains("slanted nib"))
  }

  @Test fun eraserClipFollowsItsMode() {
    assertEquals(listOf("partial-eraser"), ToolDemos.forTool(tools[1]).clips)
    assertEquals(listOf("eraser"), ToolDemos.forTool(tools[1].copy(partialErase = false)).clips)
  }

  @Test fun everyToolKindHasACardAndActionsHaveNone() {
    InkTool.Kind.entries.forEach { kind -> assertTrue(ToolDemos.forTool(InkTool(kind, 0, 4f)).title.isNotBlank()) }
    listOf(DockItem.Undo, DockItem.Redo, DockItem.More, DockItem.Paper, DockItem.Layers, DockItem.Clear).forEach {
      assertNull("$it", ToolDemos.forItem(it, tools))
    }
    assertNotNull(ToolDemos.forItem(DockItem.Instruments, tools))
    assertNotNull(ToolDemos.forItem(DockItem.Laser, tools))
  }

  @Test fun textsAreOneShortLine() {
    val all = InkTools.defaults.map(ToolDemos::forTool) + listOfNotNull(ToolDemos.forItem(DockItem.Instruments, tools), ToolDemos.forItem(DockItem.Laser, tools))
    all.forEach {
      assertTrue(it.title, it.title.length <= 28)
      assertTrue(it.line, it.line.length <= 120)
      assertFalse(it.line, it.line.contains('!'))
    }
  }

  // ---- Which cell the pen is over --------------------------------------------------------

  @Test fun hitTestPicksTheNearestCellWithinReach() {
    val centres = mapOf(1 to Offset(30f, 100f), 2 to Offset(30f, 148f))
    assertEquals(1, hoveredCell(32f, 110f, centres, 26f))
    assertEquals(2, hoveredCell(28f, 130f, centres, 26f))
    assertNull(hoveredCell(200f, 110f, centres, 26f))
    assertNull(hoveredCell(30f, 100f, emptyMap(), 26f))
  }

  // ---- When the card opens and closes ----------------------------------------------------

  @Test fun penHoverOpensAfterTheDelayOnly() {
    val clock = FakeClock()
    val s = state(clock)
    s.hover(3)
    clock.advance(ToolDemos.HOVER_DELAY_MS - 1)
    assertNull(s.shownKey)
    clock.advance(1)
    assertEquals(3, s.shownKey)
  }

  @Test fun movingOnBeforeTheDelayRestartsIt() {
    val clock = FakeClock()
    val s = state(clock)
    s.hover(3)
    clock.advance(400)
    s.hover(4)
    clock.advance(400)
    assertNull(s.shownKey)
    clock.advance(200)
    assertEquals(4, s.shownKey)
  }

  @Test fun anOpenCardFollowsThePenAtOnceAndClosesWhenItLeaves() {
    val clock = FakeClock()
    val s = state(clock)
    s.hover(3)
    clock.advance(ToolDemos.HOVER_DELAY_MS)
    s.hover(4)
    assertEquals(4, s.shownKey)
    s.hover(null)
    assertEquals(4, s.shownKey) // crossing a divider: a short grace
    s.hover(5)
    clock.advance(ToolDemos.HIDE_GRACE_MS)
    assertEquals(5, s.shownKey)
    s.hover(null)
    clock.advance(ToolDemos.HIDE_GRACE_MS)
    assertNull(s.shownKey)
  }

  @Test fun cellsWithoutADemoCountAsNoCell() {
    val clock = FakeClock()
    val s = state(clock)
    s.hover(DockItem.Undo.key)
    clock.advance(2000)
    assertNull(s.shownKey)
  }

  @Test fun liftingThePenAwayOrTouchingClosesAtOnce() {
    val clock = FakeClock()
    val s = state(clock)
    s.hover(3)
    clock.advance(ToolDemos.HOVER_DELAY_MS)
    s.penLeft()
    assertNull(s.shownKey)
    s.hover(3)
    clock.advance(ToolDemos.HOVER_DELAY_MS)
    s.dismiss()
    assertNull(s.shownKey)
    clock.advance(5000)
    assertNull(s.shownKey)
  }

  @Test fun neverWhileBlockedOrSwitchedOff() {
    val clock = FakeClock()
    val blocked = state(clock, blocked = true)
    blocked.hover(3)
    clock.advance(2000)
    assertNull(blocked.shownKey)

    val off = state(clock).apply { enabled = false }
    off.hover(3)
    off.fingerDown(3)
    clock.advance(2000)
    assertNull(off.shownKey)
  }

  @Test fun switchingOffClosesAnOpenCard() {
    val clock = FakeClock()
    val s = state(clock)
    s.hover(3)
    clock.advance(ToolDemos.HOVER_DELAY_MS)
    s.enabled = false
    assertNull(s.shownKey)
  }

  @Test fun becomingBlockedDuringTheDelayStopsTheCard() {
    val clock = FakeClock()
    var writing = false
    val s = state(clock).apply { blocked = { writing } }
    s.hover(3)
    writing = true
    clock.advance(ToolDemos.HOVER_DELAY_MS)
    assertNull(s.shownKey)
  }

  @Test fun fingerLongPressOpensSlidesAndSwallowsTheLift() {
    val clock = FakeClock()
    val s = state(clock)
    s.fingerDown(3)
    clock.advance(ToolDemos.LONG_PRESS_MS)
    assertEquals(3, s.shownKey)
    s.fingerMoved(4, beyondSlop = true)
    assertEquals(4, s.shownKey) // slide to browse
    assertTrue(s.fingerUp()) // the lift must not pick the tool
    assertNull(s.shownKey)
  }

  @Test fun aQuickTapIsJustATap() {
    val clock = FakeClock()
    val s = state(clock)
    s.fingerDown(3)
    clock.advance(200)
    assertFalse(s.fingerUp())
    clock.advance(1000)
    assertNull(s.shownKey)
  }

  @Test fun aDragBeforeTheLongPressCancelsIt() {
    val clock = FakeClock()
    val s = state(clock)
    s.fingerDown(3)
    clock.advance(200)
    s.fingerMoved(null, beyondSlop = true)
    clock.advance(1000)
    assertNull(s.shownKey)
    assertFalse(s.fingerUp())
  }

  @Test fun fingerOffTheToolbarDoesNothing() {
    val clock = FakeClock()
    val s = state(clock)
    s.fingerDown(null)
    clock.advance(1000)
    assertNull(s.shownKey)
    assertFalse(s.fingerHolding)
  }

  // ---- Where the card goes ---------------------------------------------------------------

  @Test fun cardSitsBesideALeftRailAndBelowATopBar() {
    val rail = Rect(12f, 300f, 66f, 900f)
    val (x, y) = toolDemoCardPosition(560, 420, DockSide.LEFT, Offset(39f, 500f), rail, 2560, 1600, 16, 16, 60f)
    assertEquals(66 + 16, x)
    assertEquals(500 - 210, y)

    val bar = Rect(800f, 40f, 1760f, 136f)
    val (bx, by) = toolDemoCardPosition(560, 420, DockSide.TOP, Offset(1000f, 88f), bar, 2560, 1600, 16, 16, 60f)
    assertEquals(1000 - 280, bx)
    assertEquals(136 + 16, by)
  }

  @Test fun cardFromACornerWheelGoesTowardsTheMiddleAndStaysOnScreen() {
    val (x, y) = toolDemoCardPosition(560, 420, DockSide.BOTTOM_RIGHT, Offset(2400f, 1450f), Rect.Zero, 2560, 1600, 16, 16, 60f)
    assertTrue(x + 560 <= 2400)
    assertTrue(y + 420 <= 1450)
    val (x2, y2) = toolDemoCardPosition(560, 420, DockSide.TOP_LEFT, Offset(20f, 20f), Rect.Zero, 2560, 1600, 16, 16, 60f)
    assertTrue(x2 >= 16 && y2 >= 16)
    val (x3, _) = toolDemoCardPosition(560, 420, DockSide.TOP_RIGHT, Offset(300f, 30f), Rect.Zero, 400, 800, 16, 16, 60f)
    assertEquals(16, x3) // clamped inside a narrow window
  }
}
