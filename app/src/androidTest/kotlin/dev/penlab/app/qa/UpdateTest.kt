package dev.penlab.app.qa

import android.graphics.Matrix
import dev.penlab.app.ink.PageSnapshot
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The notes survive an update, also when the app is killed while it saves. Run by tools/update-test.sh, which installs the old
 * version, makes a library with it, installs the new one over it and then starts these one by one.
 */
@Area("Update")
class UpdateTest : QaTest() {
  private val phase = Qa.args.getString("qaPhase")
  private val marker get() = File(Qa.outDir, "update.txt")

  /** id of the notes, id of the big notebook, id of the one in the trash, strokes in the big one. */
  private fun state() = marker.readLines()

  private fun setBigCount(count: Int) = marker.writeText((state().take(3) + "$count").joinToString("\n"))

  private fun line(y: Float) = app.size.let { app.pen.stroke(Pen.line(it.x * 0.25f, it.y * y, it.x * 0.55f, it.y * y)) }

  @Test
  fun makeLibrary() {
    assumeTrue("run by tools/update-test.sh", phase == "update-make")
    val notes = app.newNotebook("Update notes", folder = "Term")
    app.selectPen()
    onMain { app.canvas.insertPage(1); app.canvas.insertPage(2); app.canvas.toggleBookmark(1) }
    for (i in 0 until 3) line(0.35f + i * 0.08f)
    app.waitStrokes(3)
    app.closeNotebook()
    val binned = app.newNotebook("Update binned")
    line(0.5f)
    app.waitStrokes(1)
    app.closeNotebook()
    onMain { app.qa.delete(binned) }
    val big = app.newNotebook("Update big")
    app.at(0.3f, 0.4f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(1)
    val one = app.strokes().single()
    app.closeNotebook()
    Qa.sleep(800)
    // Enough ink that writing the file takes a while: the kills have to land inside it.
    val many = List(BIG) { one.translated((it % 40) * 0.5f, (it / 40) * 1f) }
    onMain { app.qa.store.pageStore(big).save(PageSnapshot(many, PageStyle.BLANK, FloatArray(9).also { Matrix().getValues(it) })) }
    waitUntil("the big notebook on the disk", 20_000) { onMain { app.qa.store }.pageStore(big).readStrokesNow()?.size == BIG }
    marker.writeText(listOf(notes.id, big.id, binned.id, "$BIG").joinToString("\n"))
  }

  /** Writes a line and kills the app `qaDelay` ms after the save has begun. The line may be lost, nothing else. */
  @Test
  fun killWhileSaving() {
    assumeTrue("run by tools/update-test.sh", phase == "update-kill")
    val count = openBig()
    app.selectPen()
    line(0.7f)
    app.waitStrokes(count + 1) // without the line there is nothing to save, and the kill proves nothing
    onMain { app.qa.save() }
    Thread.sleep(Qa.args.getString("qaDelay", "0").toLong())
    setBigCount(count)
    android.os.Process.killProcess(android.os.Process.myPid())
  }

  @Test
  fun everythingIsThere() {
    assumeTrue("run by tools/update-test.sh", phase == "update-check")
    openBig()
    app.closeNotebook()
    val (notes, _, binned) = state()
    val info = app.info(notes)
    assertEquals("title", "Update notes", info.title)
    assertEquals("folder", "Term", info.folder)
    assertEquals("pages", 3, info.pageCount)
    assertEquals("bookmarks", listOf(1), info.bookmarks)
    app.open(info)
    assertEquals("ink", 3, app.strokes().size)
    app.shot("update-01-notes")
    app.closeNotebook()
    assertTrue("still in the trash", onMain { app.qa.store }.trashed().any { it.info.id == binned })
  }

  /** Opens the big notebook: every stroke from before the kill is there, and at most the last line is missing. */
  private fun openBig(): Int {
    app.waitLibrary()
    val id = state()[1]
    val before = state()[3].toInt()
    val dir = onMain { app.qa.store }.notebookDir(app.info(id))
    val halfWritten = dir.list().orEmpty().filter { it.endsWith(".new") }
    app.open(app.info(id))
    val now = app.strokes().size
    File(Qa.outDir, "update-rounds.txt").appendText("before=$before now=$now half-written=$halfWritten\n")
    assertTrue("$before strokes before the kill, $now after it", now == before || now == before + 1)
    assertTrue("no file was set aside as unreadable", dir.list().orEmpty().none { "unreadable" in it })
    return now
  }

  private companion object {
    const val BIG = 3000
  }
}
