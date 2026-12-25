package dev.penlab.app.qa

import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ways in which written notes were lost or hidden once: none of them may come back. */
@Area("Notes stay safe")
class NotesSafeTest : QaTest() {
  private fun line(y: Float) {
    val s = app.size
    app.pen.stroke(Pen.line(s.x * 0.25f, s.y * y, s.x * 0.55f, s.y * y))
  }

  private val pages: Int get() = onMain { app.canvas.pageLayout!!.count }

  private fun pageFile(info: NotebookInfo) = File(onMain { app.qa.store }.notebookDir(info), "notebook.graphite")

  /** Closes the notebook and opens it from its card in the same moment, before the library has been read again. */
  private fun closeAndTapItsCard(info: NotebookInfo) {
    onMain {
      app.qa.close()
      app.qa.open(app.qa.library.first { it.id == info.id })
    }
    app.waitOpen(info.id)
  }

  @Test
  fun pagesAddedJustBeforeClosingAreThereWhenTheCardIsTappedAtOnce() {
    val made = app.newNotebook("QA added pages")
    onMain { app.canvas.insertPage(1); app.canvas.insertPage(2); app.canvas.insertPage(3) }
    app.selectPen()
    line(0.5f)
    app.waitStrokes(1)
    closeAndTapItsCard(made)
    assertEquals("pages after coming back", 4, pages)
    line(0.6f) // a stroke now used to save the old number of pages for good
    app.waitStrokes(2)
    app.closeNotebook()
    waitUntil("the details to be saved") { app.info(made.id).pageCount == 4 }
  }

  @Test
  fun writingThatCouldNotBeSavedIsSavedOnceThereIsRoomAgain() {
    val made = app.newNotebook("QA storage full")
    app.selectPen()
    line(0.4f)
    app.waitStrokes(1)
    onMain { app.qa.save() }
    Qa.sleep(800)
    val dir = onMain { app.qa.store }.notebookDir(made)
    try {
      assertTrue(dir.setWritable(false)) // nothing can be written here, as with full storage
      line(0.5f)
      app.waitStrokes(2)
      Qa.sleep(1_200) // the autosave fails
      app.closeNotebook()
      Qa.sleep(600)
    } finally {
      dir.setWritable(true)
    }
    waitUntil("the kept writing to reach the disk", 15_000) { onMain { app.qa.store }.pageStore(made).readStrokesNow()?.size == 2 }
    app.open(app.info(made.id))
    app.waitStrokes(2, "the stroke that could not be saved at first")
  }

  @Test
  fun aDamagedPageFileIsLeftAloneAndSaidSo() {
    val made = app.newNotebook("QA damaged")
    app.selectPen()
    line(0.4f)
    app.waitStrokes(1)
    app.closeNotebook()
    Qa.sleep(600)
    val file = pageFile(made)
    val damaged = file.readBytes().let { it.copyOf(it.size / 2) }
    file.writeBytes(damaged)
    onMain { app.qa.open(app.qa.library.first { it.id == made.id }) }
    app.waitUntilNode(QaApp.hasLabel("could not be read", substring = true), "the message")
    Qa.sleep(1_000)
    assertNull("an empty page must not take its place", onMain { app.qa.openInfo })
    assertArrayEquals("the file is as it was", damaged, file.readBytes())
  }
}
