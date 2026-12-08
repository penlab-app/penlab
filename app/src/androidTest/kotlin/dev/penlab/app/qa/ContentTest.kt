package dev.penlab.app.qa

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import dev.penlab.app.search.SearchGroups
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Copy in one notebook, paste in another (an endless canvas): same colours, one undo step. */
@Area("Copy across notebooks")
class ClipboardTest : QaTest() {
  @Test
  fun copyInOneNotebookPasteInAnother() {
    app.newNotebook("QA copy from")
    app.selectPen("Black")
    app.at(0.3f, 0.4f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.selectPen("Blue")
    app.at(0.3f, 0.5f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(2)
    val colours = app.strokes().map { it.brush.colorIntArgb }
    assertTrue("two different pen colours", colours.distinct().size == 2)
    val box = android.graphics.RectF(app.screenBounds(app.strokes()[0].bounds)).apply { union(app.screenBounds(app.strokes()[1].bounds)) }
    app.selectLasso()
    app.pen.stroke(Pen.loopAround(box.left, box.top, box.right, box.bottom, pad = 60f))
    waitUntil("both strokes selected") { app.canvas.selectedStrokes().size == 2 }
    onMain { app.canvas.copySelection() }

    val target = app.qa.store.create("QA copy to", "", NotebookKind.INFINITE, dev.penlab.app.ink.PageStyle.BLANK)
    onMain { app.qa.refreshLibrary() }
    onMain { app.qa.switchTo(target) }
    app.waitOpen(target.id)
    assertTrue("the clipboard is shared across notebooks", onMain { app.canvas.hasClipboard })
    onMain { app.canvas.paste() }
    app.waitStrokes(2, "paste in the other notebook")
    assertEquals("same colours", colours.sorted(), app.strokes().map { it.brush.colorIntArgb }.sorted())
    app.shot("copy-01-pasted-in-endless")
    onMain { app.canvas.undo() }
    app.waitStrokes(0, "one undo removes the paste")
    onMain { app.canvas.clearClipboard() }
  }
}

/** Waits for an import through the same importer the library uses. */
fun QaApp.importAsset(asset: String): NotebookInfo {
  val file = File(Qa.context.cacheDir, asset)
  Qa.instrumentation.context.assets.open(asset).use { input -> file.outputStream().use { input.copyTo(it) } }
  val latch = CountDownLatch(1)
  var made: NotebookInfo? = null
  onMain { qa.importFile(Uri.fromFile(file), asset, "") { made = it; latch.countDown() } }
  assertTrue("the import finished", latch.await(20, TimeUnit.SECONDS))
  return checkNotNull(made) { "the PDF import failed" }
}

/** Renders a PDF page to a white bitmap (Android's own PdfRenderer: what any viewer would show). */
fun renderPdfPage(file: File, page: Int, width: Int = 800): Pair<Int, Bitmap> =
  ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
    PdfRenderer(fd).use { r ->
      r.openPage(page).use { p ->
        val bmp = Bitmap.createBitmap(width, (width * p.height / p.width.toFloat()).toInt(), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        r.pageCount to bmp
      }
    }
  }

fun darkPixels(b: Bitmap): Int {
  val p = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
  return p.count { Color.red(it) + Color.green(it) + Color.blue(it) < 200 }
}

/** PDF import: a bundled two-page A4 PDF becomes a two-page notebook on white paper, and the pen writes on it. */
@Area("PDF import")
class PdfImportTest : QaTest() {
  @Test
  fun importTwoPagePdfAndWriteOnIt() {
    app.waitLibrary()
    val info = app.importAsset("qa-test.pdf")
    assertEquals(2, info.pageCount)
    assertEquals(listOf(0, 1), info.pdfPages)
    assertEquals(210f, info.pageWidthMm, 1f)
    assertEquals(297f, info.pageHeightMm, 1f)
    assertTrue("document.pdf copied into the notebook", onMain { app.qa.store.pdfFile(info) }.length() > 0)
    app.open(info)
    app.selectPen()
    app.at(0.3f, 0.5f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(1)
    Qa.sleep(1_200) // the sharp PDF picture renders once the page is still
    app.shot("pdf-01-imported-with-ink")
  }
}

/** PDF export: the same rendering as Export PDF, into the copy's cache (no save picker), checked with PdfRenderer. */
@Area("PDF export")
class PdfExportTest : QaTest() {
  private fun export(info: NotebookInfo, dark: Boolean, name: String): File {
    val file = File(Qa.context.cacheDir, name).apply { delete() }
    val latch = CountDownLatch(1)
    var ok = false
    onMain { app.qa.renderPdf(info, file, dark) { ok = it; latch.countDown() } }
    assertTrue("export finished", latch.await(30, TimeUnit.SECONDS))
    assertTrue("export succeeded", ok && file.length() > 0)
    return file
  }

  @Test
  fun exportPdfNotebookAndPlainNotebook() {
    app.waitLibrary()
    val pdf = app.importAsset("qa-test.pdf")
    app.open(pdf)
    app.selectPen()
    app.at(0.3f, 0.5f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 400f, 60f)) }
    app.waitStrokes(1)
    val out = export(app.info(pdf.id), dark = false, "qa-export.pdf")
    val (pages, first) = renderPdfPage(out, 0)
    assertEquals("both PDF pages exported", 2, pages)
    assertTrue("the page has the PDF's text and the ink", darkPixels(first) > 500)
    Qa.save(first, "pdf-02-export-page1")
    ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
      PdfRenderer(fd).use { r -> r.openPage(0).use { p -> assertEquals("A4 width in points", 595, p.width.toDouble(), 2.0) } }
    }

    // A plain notebook on dark paper, exported as "Dark page".
    val plain = app.newNotebook("QA export plain")
    app.selectPen()
    app.at(0.3f, 0.5f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 400f, 60f)) }
    app.waitStrokes(1)
    val dark = export(plain, dark = true, "qa-export-dark.pdf")
    val (_, darkPage) = renderPdfPage(dark, 0)
    assertTrue("a dark export has a dark page", darkPixels(darkPage) > darkPage.width * darkPage.height / 2)
    Qa.save(darkPage, "pdf-03-export-dark")
  }
}

private fun assertEquals(message: String, expected: Int, actual: Double, delta: Double) = org.junit.Assert.assertEquals(message, expected.toDouble(), actual, delta)

/**
 * Search: the library search finds notebooks by title and the typed text of text boxes (the same LibrarySearch the
 * search box uses), and the in-notebook search opens. Reading handwriting needs ML Kit's model (a ~20 MB download in
 * a fresh copy), so it runs only with `qaHandwriting=1` (tools/qa.sh --handwriting).
 */
@Area("Search")
class SearchTest : QaTest() {
  private fun search(query: String): SearchGroups {
    val latch = CountDownLatch(1)
    var result = SearchGroups.NONE
    onMain { app.qa.searchLibrary(query) { result = it; latch.countDown() } }
    assertTrue("search finished", latch.await(15, TimeUnit.SECONDS))
    return result
  }

  @Test
  fun libraryFindsTitlesAndTypedText() {
    app.waitLibrary()
    val store = onMain { app.qa.store }
    val alpha = store.create("QA Search Alpha", "", NotebookKind.A4, dev.penlab.app.ink.PageStyle.BLANK)
    store.create("QA Search Beta", "", NotebookKind.A4, dev.penlab.app.ink.PageStyle.BLANK)
    val typed = app.newNotebook("QA Search Typed")
    onMain { app.canvas.commitText(null, "Oatmeal porridge recipe") }
    waitUntil("the text box") { app.canvas.snapshot().items.size == 1 }
    app.closeNotebook()
    waitUntil("the library lists the new notebooks") { app.qa.library.any { it.id == alpha.id } }

    val byTitle = search("search alpha")
    assertEquals(listOf(alpha.id), byTitle.notebooks.map { it.id })
    val byText = search("porridge")
    assertTrue("typed text is found (${byText.notes.size} notes)", byText.notes.any { it.notebook.id == typed.id })

    app.open(app.info(typed.id))
    app.click("Search handwriting")
    Qa.sleep(300)
    app.shot("search-01-in-notebook")
  }

  @Test
  fun handwritingIsReadAndFound() {
    assumeTrue("handwriting reading runs with qaHandwriting=1 (needs ML Kit's model download)", Qa.args.getString("qaHandwriting") == "1")
    app.newNotebook("QA Search Handwriting")
    app.selectPen()
    val s = app.size
    // Block capitals "OAT", drawn as a person would (one or two strokes a letter).
    val x = s.x * 0.3f
    val y = s.y * 0.4f
    val h = 120f
    app.pen.stroke(Pen.circle(x + h * 0.35f, y + h / 2, h / 2, steps = 36))
    app.pen.stroke(Pen.line(x + h * 1.0f, y + h, x + h * 1.35f, y, 12) + Pen.line(x + h * 1.35f, y, x + h * 1.7f, y + h, 12).drop(1))
    app.pen.stroke(Pen.line(x + h * 1.15f, y + h * 0.6f, x + h * 1.55f, y + h * 0.6f, 8))
    app.pen.stroke(Pen.line(x + h * 1.9f, y, x + h * 2.6f, y, 10))
    app.pen.stroke(Pen.line(x + h * 2.25f, y, x + h * 2.25f, y + h, 10))
    app.waitStrokes(5)
    onMain { app.qa.save() }
    waitUntil("ML Kit to read the line (first run downloads the model)", 120_000) { app.qa.openSearch?.search("oat")?.isNotEmpty() == true }
    app.shot("search-02-handwriting")
  }
}

