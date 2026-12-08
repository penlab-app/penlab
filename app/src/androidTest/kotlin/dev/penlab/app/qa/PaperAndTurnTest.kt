package dev.penlab.app.qa

import dev.penlab.app.ink.PageStyle
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import org.junit.Assert.assertEquals
import org.junit.Test

/** Paper styles: every style draws (one screenshot each for a glance) and the chosen one is saved with the notebook. */
@Area("Paper styles")
class PaperTest : QaTest() {
  @Test
  fun everyPaperStyleShowsAndTheChoiceIsSaved() {
    val info = app.newNotebook("QA paper")
    app.selectPen()
    app.at(0.3f, 0.4f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(1)
    for (style in PageStyle.entries) {
      onMain { app.canvas.pageStyle = style }
      Qa.sleep(250)
      app.shot("paper-${style.name.lowercase()}")
    }
    onMain { app.canvas.pageStyle = PageStyle.GRID }
    app.closeNotebook()
    waitUntil("the paper saved in notebook.properties") { app.qa.store.list().first { it.id == info.id }.pageStyle == PageStyle.GRID }
    app.open(app.info(info.id))
    assertEquals(PageStyle.GRID, onMain { app.canvas.pageStyle })
    assertEquals(1, app.strokes().size)
  }
}

/** Turning a notebook to landscape and back puts every stroke back exactly where it was (TurnRecord). */
@Area("Notebook turn")
class TurnTest : QaTest() {
  @Test
  fun portraitLandscapePortraitRoundTrip() {
    val info = app.newNotebook("QA turn")
    app.selectPen()
    for (i in 0 until 3) app.at(0.3f, 0.3f + i * 0.07f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(3)
    val before = app.strokes().map { it.bounds }
    val pages = onMain { app.canvas.pageLayout!!.count }

    onMain { app.qa.turnOpen() }
    waitUntil("the notebook to reopen in landscape", 10_000) { app.qa.openLoaded && app.qa.openInfo?.pageWidthMm == 297f }
    app.waitOpen(info.id)
    assertEquals(3, app.strokes().size)
    app.shot("turn-01-landscape")
    val landscapePages = onMain { app.canvas.pageLayout!!.count }
    if (landscapePages != pages) Qa.note("Notebook turn", "landscape has $landscapePages pages, portrait had $pages (low ink can spill to a new page; known observation)")

    onMain { app.qa.turnOpen() }
    waitUntil("the notebook to reopen in portrait", 10_000) { app.qa.openLoaded && app.qa.openInfo?.pageWidthMm == 210f }
    app.waitOpen(info.id)
    val after = app.strokes().map { it.bounds }
    assertEquals(3, after.size)
    before.zip(after).forEachIndexed { i, (a, b) ->
      // 1 page unit = 0.1 mm.
      assertEquals("stroke $i left", a.left, b.left, 1f)
      assertEquals("stroke $i top", a.top, b.top, 1f)
      assertEquals("stroke $i right", a.right, b.right, 1f)
      assertEquals("stroke $i bottom", a.bottom, b.bottom, 1f)
    }
    app.shot("turn-02-back-to-portrait")
  }
}
