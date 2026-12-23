package dev.penlab.app.ink

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import java.io.Closeable
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Draws the pages of an imported PDF as pictures for the canvas to put under the ink.
 *
 * Android's PdfRenderer works on one page at a time from one thread, so all rendering happens
 * on a single background thread. The canvas asks for a page at the width it needs
 * ([bitmapFor]); it gets the best picture already made (or null) straight away, and [onReady]
 * is called when a sharper one is finished. Pictures are kept in a memory-limited cache.
 *
 * Whole-page pictures stop at 4096 px wide. Zoomed in past what that gives, [updateDetail] also
 * renders just the visible part of the page at screen resolution ([detailFor]), drawn over the
 * whole-page picture.
 */
class PdfBackground(
  private val file: File,
  private val deleteOnClose: Boolean = false,
  private val onReady: () -> Unit,
) : Closeable {
  private val thread = Executors.newSingleThreadExecutor { Thread(it, "penlab-pdf").apply { priority = Thread.NORM_PRIORITY - 1 } }
  private val main = Handler(Looper.getMainLooper())
  private var descriptor: ParcelFileDescriptor? = null
  private var renderer: PdfRenderer? = null
  private val pending = HashSet<Int>() // main thread only

  private val cache =
    // A third of the memory: room for the pages just above and below too.
    object : LruCache<Int, Bitmap>((Runtime.getRuntime().maxMemory() / 3).toInt()) {
      override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }

  // Previews: a small picture of EVERY page, made on a second thread with its own PdfRenderer
  // as soon as the notebook opens, nearest the page being looked at first. Scrolling then always
  // has something to show while the sharp picture is made (user request: "other apps do this
  // fine"). 512 px wide in RGB_565: about 0.75 MB a page.
  private val previews =
    object : LruCache<Int, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
      override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }
  @Volatile private var lookingAt = 0
  @Volatile private var closed = false
  private val previewThread = Thread({ makePreviews(file) }, "penlab-pdf-previews").apply {
    priority = Thread.MIN_PRIORITY
    isDaemon = true
  }

  private fun makePreviews(file: File) {
    try {
      ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { pdf ->
          val done = BooleanArray(pdf.pageCount)
          var left = pdf.pageCount
          while (left > 0 && !closed) {
            // The nearest page to the one in view that has no preview yet.
            val at = lookingAt.coerceIn(0, pdf.pageCount - 1)
            var next = -1
            for (d in 0 until pdf.pageCount) {
              if (at + d < pdf.pageCount && !done[at + d]) { next = at + d; break }
              if (at - d >= 0 && !done[at - d]) { next = at - d; break }
            }
            if (next < 0) break
            done[next] = true
            left--
            val bitmap = pdf.openPage(next).use { page ->
              val height = (PREVIEW_WIDTH.toLong() * page.height / page.width).toInt().coerceAtLeast(1)
              val argb = Bitmap.createBitmap(PREVIEW_WIDTH, height, Bitmap.Config.ARGB_8888)
              argb.eraseColor(Color.WHITE)
              page.render(argb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              argb.copy(Bitmap.Config.RGB_565, false).also { argb.recycle(); it.prepareToDraw() }
            }
            val page = next
            main.post {
              previews.put(page, bitmap)
              if (cache.get(page) == null) onReady()
            }
          }
        }
      }
    } catch (e: Exception) {
      Log.e(TAG, "Could not make PDF previews", e)
    }
  }

  init {
    previewThread.start()
    thread.execute {
      try {
        descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(descriptor!!)
      } catch (e: Exception) {
        Log.e(TAG, "Could not open the PDF", e)
      }
    }
  }

  /**
   * The picture of PDF page [pdfPage], or null if none is ready yet. If the one in the cache is
   * much narrower than [wantedWidth] pixels (and [mayRender] is true), a sharper one is made in
   * the background. Main thread only.
   */
  fun bitmapFor(pdfPage: Int, wantedWidth: Int, mayRender: Boolean): Bitmap? {
    lookingAt = pdfPage
    val have = cache.get(pdfPage)
    val shown = have ?: previews.get(pdfPage)
    if (pdfPage in pending) return shown
    // Capped so the pages in view always fit in the cache together (see PdfCacheBudget.kt).
    val target = renderWidth(pdfPage, wantedWidth)
    // The sharp picture is made once the view is still; until then the preview shows. With no
    // preview yet (just opened), a sharp one is made straight away.
    if ((mayRender || shown == null) && (have == null || have.width < target * PdfDetail.KEEP_BACKDROP)) render(pdfPage, target)
    return shown
  }

  // ---- Detail layer: the visible part of a zoomed-in page, sharp ------------------------------
  // All of this state is main-thread only. The two buffers are only touched by the PDF thread
  // (the finished one is also held by [front] for drawing), and one render at a time is
  // allowed, so the buffer being filled is never the one on screen.

  /** A finished detail picture: [bitmap] holds the page part [plan] describes, in its top-left [src]. */
  class Detail(
    val pdfPage: Int,
    val bitmap: Bitmap,
    val slot: Int,
    /** Page size in canvas units when it was made; a different size means the layout changed. */
    val pageWidth: Float,
    val plan: PdfDetail.Plan,
    /** The part of [bitmap] that is picture (the buffer is a little bigger than needed). */
    val src: Rect,
  )

  private class DetailRequest(
    val pdfPage: Int, val pageWidth: Float, val pageHeight: Float,
    val bufferWidth: Int, val bufferHeight: Int, val plan: PdfDetail.Plan,
  )

  private val buffers = arrayOfNulls<Bitmap>(2) // PDF thread only
  private var front: Detail? = null
  private var detailBusy = false
  private var nextDetail: DetailRequest? = null // the newest request that arrived during a render
  private var detailEpoch = 0 // bumped when the detail is dropped, so a render in flight is thrown away
  private val wanted = PdfDetail.Plan() // reused every frame: no allocation when nothing changes

  /** The detail picture for [pdfPage] if there is one (to draw into `plan.region` of that page), else null. */
  fun detailFor(pdfPage: Int): Detail? = front?.takeIf { it.pdfPage == pdfPage }

  /**
   * Keeps the detail layer right for the view. Call once per still frame with the PDF page that
   * fills most of the view ([pdfPage], or -1 for none), the page's rect and the visible area in
   * canvas units, the zoom (px per unit) and the view's size. Does nothing when the current
   * detail still covers the view at about this zoom. Main thread only.
   */
  fun updateDetail(pdfPage: Int, wantedWidth: Int, pageRect: RectF, visible: RectF, zoom: Float, viewWidth: Int, viewHeight: Int) {
    if (closed) return
    val bufferWidth = PdfDetail.bufferSize(viewWidth)
    val bufferHeight = PdfDetail.bufferSize(viewHeight)
    val backdropWidth = if (pdfPage >= 0) cache.get(pdfPage)?.width ?: 0 else 0
    val usable =
      pdfPage >= 0 &&
        PdfDetail.needed(wantedWidth, backdropWidth, renderWidth(pdfPage, wantedWidth)) &&
        wanted.compute(
          visible.left - pageRect.left, visible.top - pageRect.top, visible.right - pageRect.left, visible.bottom - pageRect.top,
          pageRect.width(), pageRect.height(), zoom, bufferWidth, bufferHeight,
        ) &&
        wanted.isSharperThan(backdropWidth, pageRect.width())
    if (!usable) {
      dropDetail() // zoomed back out, or the page is gone from view
      return
    }
    val current = front
    if (current != null && current.pdfPage == pdfPage && current.matchesSize(pageRect.width(), bufferWidth, bufferHeight) &&
      current.plan.isGoodEnoughFor(wanted)
    ) {
      nextDetail = null
      return
    }
    val request = DetailRequest(pdfPage, pageRect.width(), pageRect.height(), bufferWidth, bufferHeight, PdfDetail.Plan().also { it.copyFrom(wanted) })
    // Only one render at a time and only the newest request waits: a stale one is replaced.
    if (detailBusy) nextDetail = request else renderDetail(request)
  }

  private fun Detail.matchesSize(pageWidthNow: Float, bufferWidth: Int, bufferHeight: Int) =
    abs(pageWidth - pageWidthNow) < 0.01f && bitmap.width == bufferWidth && bitmap.height == bufferHeight

  private fun dropDetail() {
    if (front == null && nextDetail == null && !detailBusy) return
    detailEpoch++
    front = null
    nextDetail = null
  }

  private fun renderDetail(request: DetailRequest) {
    detailBusy = true
    val epoch = detailEpoch
    val slot = if (front?.slot == 0) 1 else 0 // the buffer that is not on screen
    thread.execute {
      val detail =
        try {
          renderer?.let { pdf ->
            if (request.pdfPage !in 0 until pdf.pageCount) return@let null
            val plan = request.plan
            val buffer = buffers[slot]?.takeIf { it.width == request.bufferWidth && it.height == request.bufferHeight }
              ?: Bitmap.createBitmap(request.bufferWidth, request.bufferHeight, Bitmap.Config.ARGB_8888).also { buffers[slot] = it }
            pdf.openPage(request.pdfPage).use { page ->
              buffer.eraseColor(Color.WHITE) // PDFs assume white paper
              val t = plan.transform(request.pageWidth, request.pageHeight, page.width, page.height)
              val matrix = Matrix().apply { setScale(t.scaleX, t.scaleY); postTranslate(t.translateX, t.translateY) }
              val src = Rect(0, 0, plan.widthPx, plan.heightPx)
              // Clip to the part that is used so the renderer does not draw the page beyond it.
              page.render(buffer, src, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              buffer.prepareToDraw() // upload now, off the main thread, as for whole pages
              Detail(request.pdfPage, buffer, slot, request.pageWidth, plan, src)
            }
          }
        } catch (e: Exception) {
          Log.e(TAG, "Could not draw PDF detail for page ${request.pdfPage}", e)
          null
        } catch (e: OutOfMemoryError) {
          buffers[0] = null; buffers[1] = null
          Log.e(TAG, "Out of memory drawing PDF detail", e)
          null
        }
      main.post {
        detailBusy = false
        if (closed) return@post
        if (epoch == detailEpoch && detail != null) {
          front = detail
          // If a newer request came in while rendering, it is only worth a render if this one
          // does not already cover it.
          nextDetail?.let { next ->
            nextDetail = null
            if (!detail.plan.isGoodEnoughFor(next.plan)) renderDetail(next)
          }
          onReady()
        } else if (epoch == detailEpoch) {
          nextDetail = null // failed: do not retry until the next redraw asks again
        } else {
          nextDetail?.let { nextDetail = null; renderDetail(it) } // dropped meanwhile, but a newer one waits
        }
      }
    }
  }

  /**
   * Renders a page that is about to come into view (the ones just above and below), if it has no
   * picture, around PDF page [around] (the one in view). It only does so when the picture fits in
   * the cache beside the ones already there: making a neighbour must never push out the page
   * being looked at (that made the page flicker between sharp and blurry, see PdfCacheBudget.kt).
   * Pages far from [around] are dropped first to make room.
   */
  fun prefetch(pdfPage: Int, wantedWidth: Int, around: Int) {
    if (pdfPage < 0 || cache.get(pdfPage) != null || pdfPage in pending) return
    for (far in pdfPagesToDrop(cache.snapshot().keys, around)) cache.remove(far)
    val width = renderWidth(pdfPage, wantedWidth)
    val bytes = pdfBitmapBytes(width, aspectOf(pdfPage))
    if (!pdfPrefetchFits(cache.size().toLong(), reserved.values.sum(), bytes, cache.maxSize().toLong())) return
    reserved[pdfPage] = bytes
    render(pdfPage, width)
  }

  /** Bytes promised to neighbour pages being made ahead of time (main thread only). */
  private val reserved = HashMap<Int, Long>()

  /** Height / width of a PDF page, from its preview once there is one. */
  private fun aspectOf(pdfPage: Int): Float =
    previews.get(pdfPage)?.let { it.height.toFloat() / it.width } ?: PDF_DEFAULT_ASPECT

  private fun renderWidth(pdfPage: Int, wantedWidth: Int): Int =
    pdfRenderWidth(wantedWidth, aspectOf(pdfPage), cache.maxSize().toLong() / PDF_PAGES_THAT_MUST_FIT)

  private fun render(pdfPage: Int, width: Int) {
    if (closed) return // the view can draw one more frame after the notebook closed: that crashed (the thread is gone)
    pending += pdfPage
    thread.execute {
      val bitmap =
        try {
          renderer?.let { pdf ->
            if (pdfPage !in 0 until pdf.pageCount) return@let null
            pdf.openPage(pdfPage).use { page ->
              val height = (width.toLong() * page.height / page.width).toInt().coerceAtLeast(1)
              Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE) // PDFs assume white paper
                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                // Hand it to the GPU now, off the main thread: the first frame that drew a new
                // page picture used to stall uploading it ("slow bitmap uploads" while scrolling).
                it.prepareToDraw()
              }
            }
          }
        } catch (e: Exception) {
          Log.e(TAG, "Could not draw PDF page $pdfPage", e)
          null
        }
      main.post {
        pending -= pdfPage
        reserved -= pdfPage
        if (bitmap != null) {
          cache.put(pdfPage, bitmap)
          onReady()
        }
      }
    }
  }

  /**
   * Renders PDF page [pdfPage] [width] px wide and waits for it, bypassing the cache (the caller
   * owns the bitmap). NEVER on the main thread: it blocks until the PDF thread is free.
   */
  fun renderNow(pdfPage: Int, width: Int): Bitmap? =
    try {
      thread.submit<Bitmap?> {
        renderer?.let { pdf ->
          if (pdfPage !in 0 until pdf.pageCount) return@let null
          pdf.openPage(pdfPage).use { page ->
            val height = (width.toLong() * page.height / page.width).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
              it.eraseColor(Color.WHITE)
              page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
          }
        }
      }.get()
    } catch (e: Exception) {
      Log.e(TAG, "Could not draw PDF page $pdfPage", e)
      null
    }

  override fun close() {
    closed = true
    front = null
    nextDetail = null
    detailEpoch++
    thread.execute {
      buffers[0] = null
      buffers[1] = null
      renderer?.close()
      descriptor?.close()
      if (deleteOnClose) file.delete()
    }
    thread.shutdown()
    cache.evictAll()
    previews.evictAll()
  }

  companion object {
    private const val TAG = "PdfBackground"

    /** Width of the quick first picture of a page (fast to render, sharp enough mid-scroll). */
    private const val PREVIEW_WIDTH = 512

    /** Page count and the first page's size in millimetres, or null if it is not a readable PDF. */
    fun inspect(file: File): Triple<Int, Float, Float>? =
      try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
          PdfRenderer(fd).use { pdf ->
            if (pdf.pageCount == 0) return null
            pdf.openPage(0).use { page ->
              // PDF sizes are in points: 72 per inch.
              Triple(pdf.pageCount, page.width * 25.4f / 72f, page.height * 25.4f / 72f)
            }
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Not a readable PDF", e)
        null
      }

    /** Every page's size in millimetres (width, height), or null if it is not a readable PDF. */
    fun pageSizes(file: File): List<Pair<Float, Float>>? =
      try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
          PdfRenderer(fd).use { pdf ->
            List(pdf.pageCount) { i -> pdf.openPage(i).use { it.width * 25.4f / 72f to it.height * 25.4f / 72f } }
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Not a readable PDF", e)
        null
      }
  }
}
