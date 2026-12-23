package dev.penlab.app.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import dev.penlab.app.ink.InkColors
import dev.penlab.app.ink.InkStroke
import dev.penlab.app.ink.ItemPainter
import dev.penlab.app.ink.PageBackground
import dev.penlab.app.ink.PageItem
import dev.penlab.app.ink.PageLayout
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.ink.StrokeMeshes
import dev.penlab.app.notes.NotebookInfo
import java.io.Closeable
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/** What a notebook's pages are drawn from. [deletePdf]: [pdf] is a readable copy of a locked one, thrown away at the end. */
class PageContent(
  val strokes: List<InkStroke>,
  val items: List<PageItem>,
  val style: PageStyle,
  val pdf: File?,
  val deletePdf: Boolean,
  val painter: ItemPainter,
)

/**
 * Small pictures of a notebook's pages for choosing which to share, whether the notebook is open or not. A page is drawn
 * when its tile asks for it; a tile that scrolls away before its turn is skipped, so a long PDF stays quick to scroll.
 */
class PagePictures(private val info: NotebookInfo, private val dark: Boolean, private val widthPx: Int) : Closeable {
  private val layout = PageLayout.paged(info.pageWidthMm, info.pageHeightMm, info.pageCount, info.bookmarks, info.pdfPages)
  val aspect = layout.pageWidth / layout.pageHeight

  private val worker = Executors.newSingleThreadExecutor { Thread(it, "penlab-page-pictures").apply { priority = Thread.NORM_PRIORITY - 1 } }
  private val dispatcher = worker.asCoroutineDispatcher()
  private val content = CompletableDeferred<PageContent>()
  private val cache =
    object : LruCache<Int, Bitmap>(CACHE_BYTES) {
      override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }

  // Used on the worker thread only.
  private var strokesOf: Map<Int, List<InkStroke>>? = null
  private var itemsOf: Map<Int, List<PageItem>> = emptyMap()
  private var descriptor: ParcelFileDescriptor? = null
  private var source: PdfRenderer? = null
  private val renderer by lazy { CanvasStrokeRenderer.create() }
  private val ruling by lazy {
    PageBackground(PageLayout.UNITS_PER_MM * 25.4f / 160f, darkPage = dark).apply {
      pageWidth = layout.pageWidth
      pageHeight = layout.pageHeight
      spacingMm = info.rulingMm
    }
  }

  /** Gives it the notebook's content, from any thread. If the chooser was closed meanwhile, only cleans up. */
  fun show(loaded: PageContent) {
    if (!content.complete(loaded) && loaded.deletePdf) loaded.pdf?.delete()
  }

  fun ready(page: Int): Bitmap? = cache.get(page)

  suspend fun picture(page: Int): Bitmap? {
    cache.get(page)?.let { return it }
    val from = content.await()
    return withContext(dispatcher) {
      try {
        draw(page, from).also { cache.put(page, it) }
      } catch (e: Exception) {
        android.util.Log.w("Export", "page ${page + 1} has no picture", e)
        null
      }
    }
  }

  private fun prepare(from: PageContent) {
    if (strokesOf != null) return
    strokesOf = from.strokes.groupBy { layout.pageAt(it.bounds.centerY()) }
    itemsOf = from.items.groupBy { layout.pageAt(it.cy) }
    from.pdf?.takeIf { it.exists() }?.let { file ->
      descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).also { source = PdfRenderer(it) }
    }
  }

  private fun draw(page: Int, from: PageContent): Bitmap {
    prepare(from)
    val scale = widthPx / layout.pageWidth
    val bitmap = Bitmap.createBitmap(widthPx, (layout.pageHeight * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(InkColors.pageOnScreen(dark))
    val slide = layout.backgroundOf(page)
    val pdf = source
    if (slide >= 0 && pdf != null && slide < pdf.pageCount) {
      pdf.openPage(slide).use { it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
    } else {
      canvas.save()
      canvas.scale(scale, scale)
      ruling.draw(canvas, from.style, RectF(0f, 0f, layout.pageWidth, layout.pageHeight), scale)
      canvas.restore()
    }
    val matrix = Matrix().apply {
      setTranslate(0f, -layout.top(page))
      postScale(scale, scale)
    }
    canvas.concat(matrix)
    for (item in itemsOf[page].orEmpty()) from.painter.draw(canvas, item) { InkColors.onScreen(it, dark) }
    for (ink in strokesOf?.get(page).orEmpty()) {
      val built = StrokeMeshes.ifBuilt(ink) ?: ink.build()
      val shown = if (dark) built.copy(built.brush.copyWithColorIntArgb(InkColors.onScreen(built.brush.colorIntArgb, true))) else built
      renderer.draw(canvas, shown, matrix)
    }
    bitmap.prepareToDraw() // uploaded now, off the main thread, not in the first frame that shows it
    return bitmap
  }

  override fun close() {
    content.cancel()
    worker.execute {
      source?.close()
      descriptor?.close()
      @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
      if (content.isCompleted && !content.isCancelled) content.getCompleted().let { if (it.deletePdf) it.pdf?.delete() }
    }
    worker.shutdown()
  }

  private companion object {
    const val CACHE_BYTES = 32 * 1024 * 1024
  }
}
