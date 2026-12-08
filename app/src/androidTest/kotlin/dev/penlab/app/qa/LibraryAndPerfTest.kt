package dev.penlab.app.qa

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.ink.notebookStrokes
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Opens a notebook card's menu in the library (long press, as a person would). */
fun QaApp.cardMenu(title: String) {
  val matcher = QaApp.hasLabel("$title,", substring = true)
  waitUntilNode(matcher, "the card “$title”")
  compose.onAllNodes(matcher).onFirst().performTouchInput { longClick() }
  compose.waitForIdle()
}

/** Library actions through the real screens: delete with Undo, the trash, and new folders. */
@Area("Library")
class LibraryTest : QaTest() {
  @Test
  fun deleteWithUndoAndTrash() {
    app.waitLibrary()
    val store = onMain { app.qa.store }
    val keep = store.create("QA Library Undo", "", NotebookKind.A4, PageStyle.BLANK)
    val gone = store.create("QA Library Trash", "", NotebookKind.A4, PageStyle.BLANK)
    onMain { app.qa.refreshLibrary() }
    waitUntil("both in the library") { app.qa.library.map { it.id }.containsAll(listOf(keep.id, gone.id)) }

    // Delete from the card menu, then Undo on the snackbar.
    app.cardMenu(keep.title)
    app.click("Delete")
    waitUntil("the notebook to leave the library") { app.qa.library.none { it.id == keep.id } }
    app.shot("library-01-deleted-snackbar")
    app.click("Undo")
    waitUntil("Undo to bring it back") { app.qa.library.any { it.id == keep.id } }

    // Deleted for good from the trash (TrashGuard boxes this in).
    onMain { app.qa.delete(gone) }
    waitUntil("in the trash") { app.qa.store.trashed().any { it.info.id == gone.id } }
    assertTrue(store.deleteForever(gone.id))
    assertFalse(store.trashed().any { it.info.id == gone.id })

    // A new folder shows.
    store.createFolder("QA Library Folder")
    onMain { app.qa.refreshLibrary() }
    waitUntil("the new folder") { "QA Library Folder" in app.qa.folders }
    app.shot("library-02-folder")
  }
}

/** Move to folder: the shared folder-tree picker, from a card's menu, moves the notebook. */
@Area("Move to folder")
class MoveToFolderTest : QaTest() {
  @Test
  fun moveANotebookWithThePicker() {
    app.waitLibrary()
    val store = onMain { app.qa.store }
    store.createFolder("QA Move Target")
    val info = store.create("QA Move Me", "", NotebookKind.A4, PageStyle.BLANK)
    onMain { app.qa.refreshLibrary() }
    waitUntil("the notebook and folder") { app.qa.library.any { it.id == info.id } && "QA Move Target" in app.qa.folders }
    app.cardMenu(info.title)
    app.click("Move to folder")
    app.waitUntilNode(QaApp.hasLabel("Move “QA Move Me”"), "the Move dialog")
    app.clickInDialog("QA Move Target")
    app.shot("move-01-picker")
    app.clickInDialog("Move")
    waitUntil("the notebook to be in the folder") { app.qa.store.list().first { it.id == info.id }.folder == "QA Move Target" }
  }
}

/**
 * Performance smoke: a 3-page notebook with 900 strokes, then scripted writing and panning while FrameMetrics records
 * every frame of the window. Fails when the share of slow frames or the 90th percentile passes the thresholds
 * (instrument arguments qaJankMax, default 0.20, and qaP90MaxMs, default 20). Numbers go to perf.json so releases can
 * be compared. NOTE: the suite runs a debug build; compare like with like (the first run on a device is its baseline).
 *
 * With the instrument argument qaToolDemos=on|off (tools/qa.sh --tool-demos-ab runs both) the same script measures
 * what "Tool demos on hover" costs: the setting is switched as asked, every event enters through the activity like a
 * real pen's (so MainActivity's hover and touch hooks run), and the pen hovers over the page between strokes.
 */
@Area("Performance")
class PerfTest : QaTest() {
  @Test
  fun writeAndPanFrameTimes() {
    app.newNotebook("QA perf", style = PageStyle.LINED)
    onMain {
      val canvas = app.canvas
      canvas.insertPage(1)
      canvas.insertPage(2)
      val layout = canvas.pageLayout!!
      canvas.addStrokes(notebookStrokes(3, 300, canvas.brush, layout))
    }
    app.waitStrokes(900, "900 strokes on three pages")
    app.selectPen()
    val toolDemos = Qa.args.getString("qaToolDemos", "")
    if (toolDemos.isNotEmpty()) {
      require(toolDemos == "on" || toolDemos == "off") { "qaToolDemos is on or off, not $toolDemos" }
      onMain { app.qa.setToolDemos(toolDemos == "on") }
      // Through the activity the pen meets the screens' overlays: an options panel left open by selectPen swallows
      // pen presses until a finger touches the page (the canvas-view route never sees it). Close it as a person does.
      app.closePanels()
      app.pen.viaWindow = true
    }
    Qa.sleep(800) // meshes warm up

    val frames = ArrayList<Long>()
    val thread = HandlerThread("qa-frames").apply { start() }
    val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
      val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
      synchronized(frames) { frames += total }
    }
    val window = app.activity.window
    onMain { window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
    val started = android.os.SystemClock.uptimeMillis()
    try {
      val s = app.size
      // In the tool-demos runs the pen also rests on a tool once a round (its card opens and plays when on), then writes.
      val demoCell = if (toolDemos.isNotEmpty()) onMain { app.qa.toolDemoCells.values.firstOrNull() } else null
      repeat(3) { round ->
        if (demoCell != null) {
          val at = android.graphics.PointF(demoCell.x, demoCell.y)
          app.pen.hoverInWindow(listOf(at, android.graphics.PointF(at.x + 1, at.y), at), exit = false)
          Qa.sleep(dev.penlab.app.ui.ToolDemos.HOVER_DELAY_MS + 700) // pumps the Compose clock: the card opens and plays
          app.pen.hoverInWindow(listOf(at, at), exit = true)
        }
        for (i in 0 until 6) {
          val y = s.y * (0.3f + i * 0.07f)
          app.pen.stroke(Pen.squiggle(s.x * 0.2f, y, s.x * 0.5f, 40f, steps = 40))
          // A real pen hovers on to the next line between strokes (only in the tool-demos runs, to keep the baseline).
          if (toolDemos.isNotEmpty()) app.pen.hover(Pen.line(s.x * 0.7f, y + 20f, s.x * 0.2f, y + s.y * 0.07f, 12))
        }
        if (toolDemos.isNotEmpty()) {
          Qa.sleep(600) // past the palm rule's hover staleness, so the fingers below still pan
          Qa.note("Performance", "tool demos $toolDemos, round $round: ${app.strokes().size} strokes")
        }
        app.afterPen()
        app.pen.drag(s.x * 0.5f, s.y * 0.8f, s.x * 0.5f, s.y * 0.3f, steps = 30)
        Qa.sleep(300)
        app.pen.drag(s.x * 0.5f, s.y * 0.3f, s.x * 0.5f, s.y * 0.8f, steps = 30)
        Qa.sleep(300)
        app.pen.pinch(s.x * 0.5f, s.y * 0.5f, 300f, if (round % 2 == 0) 1.4f else 0.7f)
        Qa.sleep(300)
      }
    } finally {
      onMain { window.removeOnFrameMetricsAvailableListener(listener) }
      thread.quitSafely()
      app.pen.viaWindow = false
    }
    val seconds = (android.os.SystemClock.uptimeMillis() - started) / 1000.0
    val ms = synchronized(frames) { frames.map { it / 1_000_000.0 }.sorted() }
    assertTrue("frames were recorded (${ms.size})", ms.size > 30)
    val refresh = onMain { app.activity.display?.refreshRate ?: 60f }
    val budget = 1000.0 / refresh
    fun pct(p: Double) = ms[((ms.size - 1) * p).toInt()]
    val slow = ms.count { it > budget * 1.5 }.toDouble() / ms.size
    val jankMax = Qa.args.getString("qaJankMax", "0.20").toDouble()
    val p90Max = Qa.args.getString("qaP90MaxMs", "20").toDouble()
    val json = JSONObject()
      .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
      .put("refreshHz", refresh.toDouble())
      .put("frames", ms.size)
      .put("seconds", seconds)
      .put("p50ms", pct(0.5)).put("p90ms", pct(0.9)).put("p99ms", pct(0.99)).put("maxms", ms.last())
      .put("slowShare", slow)
      .put("slowMeans", "frames over 1.5 x the ${"%.1f".format(budget)} ms budget")
      .put("thresholds", JSONObject().put("qaJankMax", jankMax).put("qaP90MaxMs", p90Max))
      .put("build", "debug (the .qa copy); compare with earlier runs of the same build type")
      .put("toolDemos", toolDemos.ifEmpty { "default" })
      .put("route", if (toolDemos.isNotEmpty()) "activity" else "canvas view")
    File(Qa.outDir, "perf.json").writeText(json.toString(2))
    Qa.note("Performance", "frames=${ms.size} p50=${"%.1f".format(pct(0.5))} p90=${"%.1f".format(pct(0.9))} p99=${"%.1f".format(pct(0.99))} ms, slow=${"%.1f".format(slow * 100)}% at $refresh Hz")
    assertEquals(900 + 18, app.strokes().size)
    // On an emulator (software drawing) the numbers say nothing about the tablet: record them, report SKIP.
    org.junit.Assume.assumeFalse(
      "record only (qaPerfRecordOnly=1): slow ${"%.1f".format(slow * 100)}%, p90 ${"%.1f".format(pct(0.9))} ms",
      Qa.args.getString("qaPerfRecordOnly", "0") == "1",
    )
    assertTrue("slow frames ${"%.1f".format(slow * 100)}% > ${jankMax * 100}%", slow <= jankMax)
    assertTrue("p90 ${"%.1f".format(pct(0.9))} ms > $p90Max ms", pct(0.9) <= p90Max)
  }
}
