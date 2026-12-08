package dev.penlab.app.qa

import android.graphics.PointF
import android.view.MotionEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import dev.penlab.app.ink.InkTool
import dev.penlab.app.ui.ToolDemos
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Picks a toolbar tool by what its cell says (InkTools.describe), through the real toolbar, and waits for the canvas to get it. */
/** A toolbar tool cell (a radio button) whose description matches [describe]. */
fun toolCell(describe: (String) -> Boolean) = SemanticsMatcher("tool cell") { node ->
  node.config.getOrNull(SemanticsProperties.ContentDescription)?.any(describe) == true &&
    node.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.RadioButton
}

fun QaApp.selectTool(kind: InkTool.Kind, describe: (String) -> Boolean) {
  val matcher = toolCell(describe)
  waitPenAway()
  waitUntilNode(matcher, "the $kind tool on the toolbar")
  compose.onAllNodes(matcher).onFirst().tap()
  compose.waitForIdle()
  waitUntil("the canvas to use the $kind tool") { canvas.tool.kind == kind }
}

fun QaApp.selectPen(color: String = "Black") = selectTool(InkTool.Kind.PEN) { it.startsWith("$color ") && " pen" in it }

fun QaApp.selectEraser() = selectTool(InkTool.Kind.ERASER) { it.startsWith("Eraser") }

fun QaApp.selectLasso() = selectTool(InkTool.Kind.LASSO) { it.startsWith("Lasso") }

/** The highlighter has no cell of its own in the default toolbar: it is under More tools › Highlighter. */
fun QaApp.selectHighlighter() {
  if (onMain { canvas.tool.kind } == InkTool.Kind.HIGHLIGHTER) return
  if (compose.onAllNodes(toolCell { "highlighter" in it }).fetchSemanticsNodes().isNotEmpty()) return selectTool(InkTool.Kind.HIGHLIGHTER) { "highlighter" in it }
  click("More tools")
  click("Highlighter")
  waitUntil("the canvas to use the highlighter") { canvas.tool.kind == InkTool.Kind.HIGHLIGHTER }
  // Choosing it opens its options panel; a pen press would only close it, so close it first.
  closePanels()
}

/**
 * Ink: pens, the highlighter under the ink, erasers (whole stroke, partial, the S Pen side button, an eraser tip),
 * two- and three-finger taps for undo and redo, Clear and its undo, fingers that pan instead of drawing, pinch zoom,
 * and the palm rule while the pen hovers. These are the gestures adb could never send.
 */
@Area("Ink")
class InkTest : QaTest() {
  @Test
  fun penStrokesAndFingerTapUndoRedo() {
    app.newNotebook("QA ink pens")
    app.selectPen()
    for (i in 0 until 3) {
      val a = app.at(0.3f, 0.35f + i * 0.08f)
      app.pen.stroke(Pen.squiggle(a.x, a.y, app.size.x * 0.4f, 40f))
    }
    app.waitStrokes(3)
    val strokes = app.strokes()
    assertTrue("pen strokes come from the stylus", strokes.all { !it.isHighlighter })
    app.shot("ink-01-pens")
    app.afterPen()
    val mid = app.at(0.4f, 0.5f)
    app.pen.tap(2, mid.x, mid.y)
    app.waitStrokes(2, "a two-finger tap to undo one stroke")
    app.pen.tap(2, mid.x, mid.y)
    app.waitStrokes(1, "a second two-finger tap to undo another")
    assertTrue(onMain { app.canvas.canRedo })
    app.pen.tap(3, mid.x, mid.y)
    app.waitStrokes(2, "a three-finger tap to redo")
  }

  @Test
  fun highlighterGoesUnderTheInk() {
    app.newNotebook("QA ink highlighter")
    app.selectPen()
    val a = app.at(0.3f, 0.45f)
    app.pen.stroke(Pen.line(a.x, a.y, a.x + app.size.x * 0.4f, a.y))
    app.waitStrokes(1)
    app.selectHighlighter()
    app.pen.stroke(Pen.line(a.x, a.y + 5f, a.x + app.size.x * 0.4f, a.y + 5f))
    app.waitStrokes(2)
    val strokes = app.strokes()
    assertTrue("the highlight is drawn first (under the ink)", strokes[0].isHighlighter && !strokes[1].isHighlighter)
    app.shot("ink-02-highlighter")
  }

  @Test
  fun erasersWholePartialSideButtonAndTip() {
    app.newNotebook("QA ink erasers")
    app.selectPen()
    val w = app.size.x
    val y1 = app.at(0f, 0.4f).y
    val y2 = app.at(0f, 0.55f).y
    app.pen.stroke(Pen.line(w * 0.3f, y1, w * 0.7f, y1))
    app.pen.stroke(Pen.line(w * 0.3f, y2, w * 0.7f, y2))
    app.waitStrokes(2)

    // The S Pen side button erases with the pen tool still selected.
    app.pen.stroke(Pen.line(w * 0.5f, y1 - 60f, w * 0.5f, y1 + 60f), buttons = MotionEvent.BUTTON_STYLUS_PRIMARY)
    app.waitStrokes(1, "the side button to erase the top line")
    assertEquals(InkTool.Kind.PEN, onMain { app.canvas.tool.kind })
    onMain { app.canvas.undo() }
    app.waitStrokes(2, "undo to bring it back in one step")

    // An eraser tip (TOOL_TYPE_ERASER) erases too.
    app.pen.stroke(Pen.line(w * 0.5f, y2 - 60f, w * 0.5f, y2 + 60f), tool = MotionEvent.TOOL_TYPE_ERASER)
    app.waitStrokes(1, "the eraser tip to erase the bottom line")
    onMain { app.canvas.undo() }
    app.waitStrokes(2)

    // The eraser tool, whole strokes: one drag over both lines is one undo step.
    app.selectEraser()
    app.pen.stroke(Pen.line(w * 0.45f, y1 - 60f, w * 0.45f, y2 + 60f))
    app.waitStrokes(0, "the eraser to remove both lines")
    app.shot("ink-03-erased")
    onMain { app.canvas.undo() }
    app.waitStrokes(2, "one undo to restore the whole eraser drag")

    // Partial eraser: cutting through the middle of a line leaves two pieces.
    onMain { app.canvas.partialErase = true }
    try {
      app.pen.stroke(Pen.line(w * 0.5f, y1 - 60f, w * 0.5f, y1 + 60f))
      app.waitStrokes(3, "the partial eraser to cut the top line in two")
      app.shot("ink-04-partial")
    } finally {
      onMain { app.canvas.partialErase = false }
    }

    // A new pen stroke still draws after all that (the pen came back from the eraser).
    app.selectPen()
    app.pen.stroke(Pen.squiggle(w * 0.3f, app.at(0f, 0.65f).y, w * 0.3f, 40f))
    app.waitStrokes(4)
  }

  @Test
  fun clearAndUndo() {
    app.newNotebook("QA ink clear")
    app.selectPen()
    repeat(2) { i -> app.at(0.3f, 0.4f + i * 0.1f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) } }
    app.waitStrokes(2)
    assertTrue(onMain { app.canvas.canClearCurrentPage })
    assertTrue(onMain { app.canvas.clear() })
    app.waitStrokes(0, "Clear to empty the page")
    onMain { app.canvas.undo() }
    app.waitStrokes(2, "undo to bring the cleared page back")
  }

  @Test
  fun fingersPanAndPinchButNeverDraw() {
    app.newNotebook("QA ink fingers")
    val before = onMain { app.canvas.currentView() }
    val s = app.size
    app.pen.drag(s.x * 0.5f, s.y * 0.7f, s.x * 0.5f, s.y * 0.4f)
    Qa.sleep(600) // any glide
    assertEquals("a finger never draws", 0, app.strokes().size)
    assertFalse("a finger drag pans the page", before.contentEquals(onMain { app.canvas.currentView() }))
    val zoom0 = onMain { app.canvas.zoomPercent }
    app.pen.pinch(s.x * 0.5f, s.y * 0.5f, 300f, 1.8f)
    Qa.sleep(300)
    val zoom1 = onMain { app.canvas.zoomPercent }
    assertTrue("spreading two fingers zooms in ($zoom0% -> $zoom1%)", zoom1 > zoom0 * 1.3f)
    assertEquals(0, app.strokes().size)
    app.shot("ink-05-pinched")
  }

  @Test
  fun palmIsIgnoredWhileThePenHovers() {
    app.newNotebook("QA ink palm")
    val s = app.size
    val before = onMain { app.canvas.currentView() }
    // The pen hovers over the page (and stays near), then the palm slides: the page must not move.
    app.pen.hover(Pen.line(s.x * 0.4f, s.y * 0.4f, s.x * 0.45f, s.y * 0.42f, 6), exit = false)
    app.pen.drag(s.x * 0.6f, s.y * 0.75f, s.x * 0.6f, s.y * 0.45f)
    Qa.sleep(300)
    assertTrue("a palm landing while the pen hovers is ignored", before.contentEquals(onMain { app.canvas.currentView() }))
    // Pen away: the same finger drag pans.
    app.pen.hover(listOf(android.graphics.PointF(s.x * 0.45f, s.y * 0.42f), android.graphics.PointF(s.x * 0.46f, s.y * 0.42f)), exit = true)
    Qa.sleep(900) // past the hover staleness limit (600 ms) and the pen grace (250 ms)
    app.pen.drag(s.x * 0.6f, s.y * 0.75f, s.x * 0.6f, s.y * 0.45f)
    Qa.sleep(600)
    assertNotEquals("with the pen gone, a finger pans", before.toList(), onMain { app.canvas.currentView() }.toList())
  }

  /**
   * Tool demos on hover (ui/ToolDemos.kt), through the route a real S Pen takes: hover enters through the activity
   * (MainActivity.dispatchGenericMotionEvent), not straight into the canvas. Hovering a tool opens its card, the pen
   * leaving closes it, a pen stroke closes it and is still drawn, and with the setting off nothing opens.
   */
  @Test
  fun toolDemoCardOnHover() {
    app.newNotebook("QA tool demos")
    app.selectPen()
    app.closePanels() // an open panel blocks the cards (and would take the first pen press)
    onMain { app.qa.setToolDemos(true) }
    waitUntil("the toolbar cells with a demo card") { app.qa.toolDemoCells.isNotEmpty() }
    val (key, centre) = onMain { app.qa.toolDemoCells.entries.first().let { it.key to it.value } }
    val cell = PointF(centre.x, centre.y)
    fun hoverTool(ms: Long) {
      val steps = (ms / app.pen.stepMs).toInt().coerceAtLeast(2)
      app.pen.hoverInWindow((0..steps).map { PointF(cell.x + it % 3, cell.y) }, exit = false)
    }
    hoverTool(ToolDemos.HOVER_DELAY_MS + 300)
    waitUntil("the tool demo card to open on hover") { app.qa.toolDemoShown == key }
    app.shot("ink-06-tool-demo-card")
    app.pen.hoverInWindow(listOf(cell, cell), exit = true)
    waitUntil("the card to close when the pen leaves") { app.qa.toolDemoShown == null }

    // Open it again, then write: the stroke closes the card and is drawn as usual.
    hoverTool(ToolDemos.HOVER_DELAY_MS + 300)
    waitUntil("the card to open again") { app.qa.toolDemoShown == key }
    val before = app.strokes().size
    val a = app.at(0.45f, 0.5f)
    app.pen.viaWindow = true
    try {
      app.pen.stroke(Pen.squiggle(a.x, a.y, app.size.x * 0.3f, 40f))
    } finally {
      app.pen.viaWindow = false
    }
    app.waitStrokes(before + 1, "the stroke written while the card was open")
    assertNull("a pen stroke closes the card", onMain { app.qa.toolDemoShown })

    // Setting off: hovering the tool opens nothing.
    onMain { app.qa.setToolDemos(false) }
    Qa.sleep(300)
    hoverTool(ToolDemos.HOVER_DELAY_MS + 400)
    Qa.sleep(300)
    assertNull("no card with Tool demos on hover switched off", onMain { app.qa.toolDemoShown })
    app.pen.hoverInWindow(listOf(cell, cell), exit = true)
    onMain { app.qa.setToolDemos(true) }
  }
}
