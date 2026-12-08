package dev.penlab.app.qa

import kotlin.math.abs

import android.graphics.PointF
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Pans to the end of a paged notebook with slow finger drags (no glide) until the view stops moving. Returns the drags it took. */
fun QaApp.panToEnd(maxDrags: Int = 12): Int {
  val s = size
  var last = onMain { canvas.currentView() }
  for (i in 1..maxDrags) {
    val track = Pen.line(s.x * 0.5f, s.y * 0.85f, s.x * 0.5f, s.y * 0.2f, 16) + List(6) { PointF(s.x * 0.5f, s.y * 0.2f) }
    pen.fingers(listOf(track))
    // Let any settle animation finish (slow on an emulator): read until two reads 150 ms apart agree.
    var now = onMain { canvas.currentView() }
    for (k in 0 until 20) {
      Qa.sleep(150)
      val again = onMain { canvas.currentView() }
      if (again.contentEquals(now)) break
      now = again
    }
    if (now.indices.all { abs(now[it] - last[it]) < 1.5f }) return i
    last = now
  }
  return maxDrags
}

/**
 * The ghost page: the faint page after the last one. Panning stops at its end; writing on it makes it a real page in
 * the same undo step as the ink; Clear never acts on it; a lasso drag onto it makes it real; insert and delete pages.
 */
@Area("Ghost page")
class GhostPageTest : QaTest() {
  private fun ghostPoint(fy: Float = 0.3f): PointF {
    val layout = onMain { checkNotNull(app.canvas.pageLayout) }
    val (w, count, top, h) = onMain { listOf(layout.pageWidth, layout.count.toFloat(), layout.top(layout.count), layout.pageHeight) }
    assertTrue(count >= 1f)
    return app.toScreen(w / 2f, top + h * fy)
  }

  @Test
  fun panStopsAtTheGhostAndWritingThereAddsAPage() {
    app.newNotebook("QA ghost write")
    app.selectPen()
    val drags = app.panToEnd()
    assertTrue("the pan stops at the end of the ghost page", drags < 12)
    // At the end of the pan the lower part of the ghost is on screen (a page is taller than the screen).
    val g = ghostPoint(0.85f)
    assertTrue("the ghost page is on screen after panning to the end ($g)", g.y > 0 && g.y < app.size.y)
    app.shot("ghost-01-end")
    assertFalse("Clear does nothing while looking at the ghost", onMain { app.canvas.canClearCurrentPage && app.canvas.clear() })
    app.pen.stroke(Pen.squiggle(g.x - 150f, g.y, 300f, 40f))
    app.waitStrokes(1)
    waitUntil("the ghost to turn into page 2") { app.canvas.pageLayout?.count == 2 }
    app.shot("ghost-02-written")
    onMain { app.canvas.undo() }
    waitUntil("one undo to remove the ink and the page") { app.canvas.pageLayout?.count == 1 && app.canvas.snapshot().strokes.isEmpty() }
  }

  @Test
  fun lassoDragOntoTheGhostMakesItReal() {
    app.newNotebook("QA ghost lasso")
    app.selectPen()
    // Pan until the ghost's top edge is a little below the middle: the bottom of page 1 above it, the ghost below.
    val s = app.size
    for (i in 0 until 12) {
      val delta = ghostPoint(0f).y - s.y * 0.6f
      if (abs(delta) < 60f) break
      val move = delta.coerceIn(-s.y * 0.55f, s.y * 0.55f)
      val y0 = s.y * 0.5f + move / 2f
      val y1 = s.y * 0.5f - move / 2f
      app.pen.fingers(listOf(Pen.line(s.x * 0.5f, y0, s.x * 0.5f, y1, 16) + List(6) { PointF(s.x * 0.5f, y1) }))
      Qa.sleep(400)
    }
    val layout = onMain { checkNotNull(app.canvas.pageLayout) }
    val (w, h) = onMain { layout.pageWidth to layout.pageHeight }
    val onPage1 = app.toScreen(w / 2f, h * 0.93f)
    val g = ghostPoint(0.12f)
    assertTrue("page 1's bottom and the ghost are both on screen ($onPage1, $g)", onPage1.y > 120f && g.y < s.y - 40f && onPage1.y < g.y)
    app.pen.stroke(Pen.squiggle(onPage1.x - 100f, onPage1.y, 200f, 30f))
    app.waitStrokes(1)
    val box = app.screenBounds(app.strokes().single().bounds)
    app.selectLasso()
    app.pen.stroke(Pen.loopAround(box.left, box.top, box.right, box.bottom, pad = 50f))
    waitUntil("the lasso to select the stroke") { app.canvas.selectedStrokes().size == 1 }
    val sel = app.screenBounds(checkNotNull(onMain { app.canvas.selectionRect?.let { android.graphics.RectF(it) } }))
    app.pen.stroke(Pen.line(sel.centerX(), sel.centerY(), sel.centerX(), g.y, 24))
    waitUntil("dropping the selection on the ghost to add page 2") { app.canvas.pageLayout?.count == 2 }
    app.shot("ghost-03-lasso-onto-ghost")
    onMain { app.canvas.undo() }
    waitUntil("one undo to move it back and remove the page") { app.canvas.pageLayout?.count == 1 }
  }

  @Test
  fun insertAndDeletePagesAreOneUndoStepEach() {
    app.newNotebook("QA pages insert")
    app.selectPen()
    app.at(0.3f, 0.45f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(1)
    val y0 = app.strokes().single().bounds.centerY()
    val pitch = onMain { app.canvas.pageLayout!!.pitch }
    onMain { app.canvas.insertPage(0) } // a page before page 1: the ink moves down one page
    waitUntil("insert before") { app.canvas.pageLayout?.count == 2 }
    assertEquals(y0 + pitch, app.strokes().single().bounds.centerY(), 1f)
    onMain { app.canvas.insertPage(2) } // after the last page
    waitUntil("insert after") { app.canvas.pageLayout?.count == 3 }
    onMain { app.canvas.deletePage(2) }
    waitUntil("delete the last page") { app.canvas.pageLayout?.count == 2 }
    onMain { app.canvas.undo() }
    waitUntil("undo the delete") { app.canvas.pageLayout?.count == 3 }
    onMain { app.canvas.undo(); app.canvas.undo() }
    waitUntil("undo both inserts") { app.canvas.pageLayout?.count == 1 }
    assertEquals(y0, app.strokes().single().bounds.centerY(), 1f)
  }
}

/**
 * Saving: ink and undo survive closing a notebook, restarting the app, and quick close/reopen cycles (the save
 * thread ordering). Autosave reaches the disk while the notebook stays open (what a force-stop would keep).
 */
@Area("Save and reopen")
class SaveTest : QaTest() {
  @Test
  fun closeAndReopenKeepsInkAndUndo() {
    val info = app.newNotebook("QA save reopen")
    app.selectPen()
    for (i in 0 until 3) app.at(0.3f, 0.35f + i * 0.08f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(3)
    val before = app.strokes().map { it.bounds.toShortString() }
    app.closeNotebook()
    app.open(app.info(info.id))
    assertEquals("the same ink after reopening", before, app.strokes().map { it.bounds.toShortString() })
    assertTrue("undo is kept across closing", onMain { app.canvas.canUndo })
    onMain { app.canvas.undo() }
    app.waitStrokes(2, "undo after reopening removes the last stroke")
  }

  @Test
  fun restartingTheAppKeepsInk() {
    val info = app.newNotebook("QA save restart")
    app.selectPen()
    repeat(2) { i -> app.at(0.3f, 0.4f + i * 0.1f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) } }
    app.waitStrokes(2)
    val again = relaunch() // the activity stops (saving in onStop) and starts fresh
    again.waitLibrary()
    again.open(again.info(info.id))
    assertEquals(2, again.strokes().size)
  }

  @Test
  fun autosaveReachesTheDiskWhileOpen() {
    val info = app.newNotebook("QA save autosave")
    app.selectPen()
    repeat(2) { i -> app.at(0.3f, 0.4f + i * 0.1f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) } }
    app.waitStrokes(2)
    val store = onMain { app.qa.store.pageStore(info) }
    // Read the file from this (test) thread, as a fresh start would, until the autosave (400 ms + the save thread) lands.
    val end = android.os.SystemClock.uptimeMillis() + 4_000
    while (store.readStrokesNow()?.size != 2) {
      assertTrue("the autosave did not write both strokes within 4 s", android.os.SystemClock.uptimeMillis() < end)
      Qa.sleep(100)
    }
  }

  @Test
  fun quickCloseAndReopenRepeatedly() {
    val info = app.newNotebook("QA save quick")
    app.selectPen()
    for (round in 1..4) {
      app.at(0.25f, 0.3f + round * 0.07f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 250f, 30f)) }
      app.waitStrokes(round)
      app.closeNotebook() // at once, while the save may still be queued
      app.open(app.info(info.id))
      assertEquals("round $round: nothing lost by a quick close and reopen", round, app.strokes().size)
    }
  }
}

/**
 * Force-stop: run by tools/qa.sh in two separate instrument runs. `qaPhase=forcestop-write` writes, waits two seconds
 * with the notebook still open, then force-stops the copy (no onStop, no save on the way out). `qaPhase=forcestop-verify`
 * starts it again and checks the ink is there. In a normal run both are skipped.
 */
@Area("Force-stop")
class ForceStopTest : QaTest() {
  private val marker get() = File(Qa.outDir, "forcestop.txt")

  @Test
  fun writeThenForceStop() {
    assumeTrue("run by tools/qa.sh (qaPhase=forcestop-write)", Qa.args.getString("qaPhase") == "forcestop-write")
    val info = app.newNotebook("QA force-stop")
    app.selectPen()
    for (i in 0 until 3) app.at(0.3f, 0.35f + i * 0.08f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(3)
    Qa.sleep(2_000) // as in the manual QA: force-stop two seconds after the last stroke
    marker.writeText("${info.id}\n3\n")
    File(Qa.outDir, "results.tsv").appendText("Force-stop\tForceStopTest.writeThenForceStop\tPASS\t0\twrote 3 strokes, force-stopping now\n")
    // Kills this process (and this test with it) the way Settings' Force stop does: no onStop, no last save.
    Qa.instrumentation.uiAutomation.executeShellCommand("am force-stop ${QaRunner.QA_PACKAGE}").close()
    Qa.sleep(10_000)
  }

  @Test
  fun verifyAfterForceStop() {
    assumeTrue("run by tools/qa.sh (qaPhase=forcestop-verify)", Qa.args.getString("qaPhase") == "forcestop-verify")
    assertTrue("the write phase left its marker", marker.exists())
    val (id, count) = marker.readLines().let { it[0] to it[1].toInt() }
    app.waitLibrary()
    app.open(app.info(id))
    assertEquals("ink written 2 s before a force-stop is kept", count, app.strokes().size)
    app.shot("forcestop-01-after")
  }
}
