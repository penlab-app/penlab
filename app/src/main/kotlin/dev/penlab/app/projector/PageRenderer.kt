package dev.penlab.app.projector

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import dev.penlab.app.ink.InkColors
import dev.penlab.app.ink.InkStroke
import dev.penlab.app.ink.ItemPainter
import dev.penlab.app.ink.PageBackground
import java.io.File
import java.util.IdentityHashMap

/**
 * Draws [ProjectorSnapshot]s (only the page: paper, ruling, PDF, items, committed ink, the live line, the laser) into any
 * [Surface], on its own render thread (HandlerThread + Choreographer on that thread), so frames never wait for the
 * tablet's UI thread. Draws only when a new snapshot arrived or a stroke is live, caching the committed static scene
 * during live writing so frames stay fast even on dense pages: in a GPU layer on a hardware canvas ([sceneNode]), in a
 * software bitmap only after the software fallback.
 *
 * Used by the projector's window ([ProjectorSurfaceView]) and by page capture
 * ([dev.penlab.app.plugins.host.PageCaptureHost], a plugin's video). The drawing code is the projector's, moved here
 * unchanged.
 *
 * [softwareFallback]: if `lockHardwareCanvas` throws, try `lockCanvas` from then on (page capture: the Surface belongs to
 * another app). The projector keeps its old behaviour (skip the frame).
 *
 * [drawOnSubmit]: draw a new snapshot as soon as it arrives instead of at this thread's next frame callback (the
 * projector). The canvas already publishes at most once per frame, on the same vsync this thread would wake on, so
 * waiting for the next one shows every snapshot a frame late; and when the two threads wake in a different order from
 * one frame to the next, a snapshot is replaced before it is drawn (measured on a Tab S9 and a 60 Hz projector: 11% of
 * scroll frames lost, each frame taking about 1 ms to draw).
 */
internal class PageRenderer(
  threadName: String,
  private val softwareFallback: Boolean = false,
  private val drawOnSubmit: Boolean = false,
) {
  @Volatile private var snapshot: ProjectorSnapshot? = null

  private val thread = HandlerThread(threadName).also { it.start() }
  private val handler = Handler(thread.looper)
  private var choreographer: Choreographer? = null // created ON the render thread
  private var surface: Surface? = null // render thread only
  private var scheduled = false // render thread only
  private var lastDrawn: ProjectorSnapshot? = null // render thread only

  // Render thread only: one Path per committed stroke, built once, plus cached static scene bitmap.
  private val pathCache = IdentityHashMap<InkStroke, android.graphics.Path>()
  private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  private val pdfBitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
  private val whitePaint = Paint().apply { color = Color.WHITE }
  private val ruled = RectF()
  private val vis = RectF()
  private var background: PageBackground? = null
  private var backgroundKey: List<Any>? = null
  private var itemPainter: ItemPainter? = null
  private var itemPainterDir: File? = null
  private val cacheTracker = StaticCacheTracker()
  private var staticCache: Bitmap? = null
  private var staticCacheCanvas: Canvas? = null

  private fun itemPainterFor(dir: File?): ItemPainter {
    var painter = itemPainter
    if (painter == null || dir != itemPainterDir) {
      painter = ItemPainter(dir)
      itemPainter = painter
      itemPainterDir = dir
    }
    return painter
  }

  private fun ensureStaticCache(width: Int, height: Int): Bitmap? {
    val existing = staticCache
    if (existing != null && !existing.isRecycled && existing.width == width && existing.height == height) {
      return existing
    }
    staticCache?.recycle()
    staticCache = null
    staticCacheCanvas = null
    return try {
      val created = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      staticCache = created
      staticCacheCanvas = Canvas(created)
      created
    } catch (_: OutOfMemoryError) {
      staticCache = null
      staticCacheCanvas = null
      null
    }
  }

  /**
   * The static scene while a line is live, on a hardware canvas (the projector; page capture unless it fell back to
   * software): recorded in projector pixels into a RenderNode drawn through a GPU layer, so live frames only composite
   * that layer under the line, and a rebuild (a stroke committed, or the view moved while a line is live) is a GPU
   * redraw instead of a CPU raster of every path plus an 8 MB texture upload. The layer is the canvas's size and drawn
   * unscaled at (0, 0), so its pixels are the ones a direct draw would give. Render thread only.
   */
  private val sceneNode = android.graphics.RenderNode("PenLabProjectorScene").apply { setUseCompositingLayer(true, null) }

  private fun recordScene(s: ProjectorSnapshot, width: Int, height: Int) {
    sceneNode.setPosition(0, 0, width, height)
    val recording = sceneNode.beginRecording(width, height)
    try {
      drawStaticScene(recording, s)
    } finally {
      sceneNode.endRecording()
    }
  }

  private fun releaseRenderResources() {
    cacheTracker.invalidate()
    sceneNode.discardDisplayList()
    staticCache?.recycle()
    staticCache = null
    staticCacheCanvas = null
    movingPathCache.clear()
    movingPathsFor = null
    itemPainter = null
    itemPainterDir = null
  }

  private fun backgroundFor(s: ProjectorSnapshot): PageBackground {
    val key = listOf(s.unitsPerDp, s.darkPage, s.pageWidth, s.pageHeight)
    var b = background
    if (b == null || key != backgroundKey) {
      b = PageBackground(s.unitsPerDp, s.darkPage)
      b.pageWidth = s.pageWidth
      b.pageHeight = s.pageHeight
      background = b
      backgroundKey = key
    }
    b.spacingMm = s.spacingMm
    return b
  }

  private fun pathOf(ink: InkStroke, cache: IdentityHashMap<InkStroke, android.graphics.Path> = pathCache): android.graphics.Path {
    cache[ink]?.let { return it }
    val p = android.graphics.Path()
    val n = ink.pointCount
    if (n > 0) {
      p.moveTo(ink.x(0), ink.y(0))
      if (n == 1) p.lineTo(ink.x(0) + 0.01f, ink.y(0))
      for (i in 1 until n) p.lineTo(ink.x(i), ink.y(i))
    }
    if (cache.size > 4000) cache.clear()
    cache[ink] = p
    return p
  }

  // Render thread only: paths of the selection being moved, kept apart from [pathCache] because a dragged line end
  // brings new stroke objects at every step; emptied when the moving list changes.
  private val movingPathCache = IdentityHashMap<InkStroke, android.graphics.Path>()
  private var movingPathsFor: List<ProjectorInk>? = null
  private val movingMatrix = Matrix()

  /** The lasso selection being moved, over the page: page units, moved by the drag. Never its box or handles. */
  private fun drawMoving(canvas: Canvas, s: ProjectorSnapshot, m: FloatArray) {
    if (s.movingStrokes !== movingPathsFor) {
      movingPathCache.clear()
      movingPathsFor = s.movingStrokes
    }
    if (s.movingStrokes.isEmpty() && s.movingItems.isEmpty()) return
    matrix.setValues(m)
    canvas.save()
    canvas.concat(matrix)
    s.movingMatrix?.let {
      movingMatrix.setValues(it)
      canvas.concat(movingMatrix)
    }
    if (s.movingItems.isNotEmpty()) {
      val painter = itemPainterFor(s.imagesDir)
      for (pi in s.movingItems) painter.draw(canvas, pi.item, if (pi.onDarkPage) DARK_COLOR_MAP else LIGHT_COLOR_MAP)
    }
    for (pi in s.movingStrokes) {
      inkPaint.color = pi.color
      inkPaint.strokeWidth = pi.size
      canvas.drawPath(pathOf(pi.ink, movingPathCache), inkPaint)
    }
    canvas.restore()
  }
  private val matrix = Matrix()
  private val paint = Paint()
  private val rect = RectF()
  private val liveStroke = android.graphics.Path()
  private val laserPainter = dev.penlab.app.ink.LaserPainter()
  private var laserShown = false // render thread only: the last frame drew a laser, so one more frame must clear it
  private val livePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }

  init {
    handler.post { choreographer = Choreographer.getInstance() }
  }

  /** A new snapshot to draw: right away with [drawOnSubmit], else at the next frame. Any thread. */
  fun submit(s: ProjectorSnapshot) {
    snapshot = s
    handler.post(poke)
  }

  private val poke = Runnable { if (drawOnSubmit) drawLatest() else schedule() }

  private fun schedule() {
    val c = choreographer ?: return
    if (scheduled || surface == null) return
    scheduled = true
    c.postFrameCallback(frame)
  }

  private val frame = Choreographer.FrameCallback {
    scheduled = false
    drawLatest()
  }

  /** Draws the newest snapshot unless it is already on the surface. Render thread. */
  private fun drawLatest() {
    val s = snapshot ?: return
    val surf = surface ?: return
    val now = android.os.SystemClock.uptimeMillis()
    val laserVisible = s.laser?.isVisible(now) == true
    val live = s.livePoints != null || laserVisible
    // With drawOnSubmit the canvas drives every frame: it publishes each frame while a line is live, a lifted one is
    // waiting or the laser is fading, and once more without the trail. Drawing the same snapshot again would only queue
    // a duplicate ahead of the next real one.
    if (s === lastDrawn && (drawOnSubmit || (!live && !laserShown))) return
    draw(surf, s, now, laserVisible)
    lastDrawn = s
    if (live && !drawOnSubmit) schedule()
  }

  private fun drawStaticScene(canvas: Canvas, s: ProjectorSnapshot) {
    canvas.drawColor(s.deskColor)
    val m = s.matrix ?: return
    matrix.setValues(m)
    val style = s.pageStyle
    val v = s.visible
    if (v != null) vis.set(v[0], v[1], v[2], v[3])
    canvas.save()
    canvas.concat(matrix)
    if (s.pages.isNotEmpty()) {
      for (p in s.pages) {
        rect.set(p.left, p.top, p.right, p.bottom)
        if (p.isPdf) {
          canvas.drawRect(rect, whitePaint)
          val bmp = p.pdfBitmap
          if (bmp != null && !bmp.isRecycled) {
            canvas.drawBitmap(bmp, null, rect, pdfBitmapPaint)
          }
        } else {
          if (s.pageColor != 0) {
            paint.color = s.pageColor
            canvas.drawRect(rect, paint)
          }
          if (style != null && v != null) {
            canvas.save()
            canvas.clipRect(rect)
            canvas.translate(0f, rect.top)
            ruled.set(vis)
            ruled.intersect(rect)
            ruled.offset(0f, -rect.top)
            backgroundFor(s).draw(canvas, style, ruled, s.zoom)
            canvas.restore()
          }
        }
        if (s.edgeColor != 0) {
          edgePaint.color = s.edgeColor
          edgePaint.strokeWidth = s.edgeWidthPx / s.zoom
          canvas.drawRect(rect, edgePaint)
        }
      }
    } else if (s.pageColor == 0 && style != null && v != null) {
      backgroundFor(s).draw(canvas, style, vis, s.zoom)
    }
    // The canvas sends what lies near the view (it keeps the same lists while the view moves a little): only what is in
    // view is drawn, as before, so a moving view costs no more than it did.
    val cull = v != null
    if (s.items.isNotEmpty()) {
      val painter = itemPainterFor(s.imagesDir)
      for (pi in s.items) {
        if (cull && !RectF.intersects(pi.item.bounds(itemBounds), vis)) continue
        painter.draw(canvas, pi.item, if (pi.onDarkPage) DARK_COLOR_MAP else LIGHT_COLOR_MAP)
      }
    }
    // Committed ink as round polylines (Ink's renderer draws nothing on this surface). Highlighters come first in the list.
    for (pi in s.strokes) {
      if (cull && !RectF.intersects(pi.ink.bounds, vis)) continue
      inkPaint.color = pi.color
      inkPaint.strokeWidth = pi.size
      canvas.drawPath(pathOf(pi.ink), inkPaint)
    }
    canvas.restore()
  }

  private val itemBounds = RectF()

  private val timing = RenderTiming(threadName)
  private var frameKind = RenderTiming.DIRECT

  private fun draw(surf: Surface, s: ProjectorSnapshot, now: Long, laserVisible: Boolean) {
    val started = System.nanoTime()
    android.os.Trace.beginSection("PageRenderer.draw")
    try {
      drawLocked(surf, s, now, laserVisible)
    } finally {
      android.os.Trace.endSection()
      timing.add(frameKind, System.nanoTime() - started)
    }
  }

  private fun drawLocked(surf: Surface, s: ProjectorSnapshot, now: Long, laserVisible: Boolean) {
    frameKind = RenderTiming.DIRECT
    val canvas: Canvas = lock(surf) ?: return
    try {
      val m = s.matrix
      if (m == null) {
        canvas.drawColor(s.deskColor)
        return
      }
      val pts = s.livePoints
      val hasLive = (pts != null && s.liveCount > 0) || s.pendingLines.isNotEmpty() || laserVisible
      val hardware = canvas.isHardwareAccelerated
      val mode =
        if (maxCacheDimensionOk(canvas.width, canvas.height)) {
          cacheTracker.decide(canvas.width, canvas.height, s.sceneVersion, m, hasLive)
        } else {
          cacheTracker.invalidate()
          ProjectorDrawMode.DIRECT
        }
      frameKind = when (mode) {
        ProjectorDrawMode.USE_CACHE -> RenderTiming.USE_CACHE
        ProjectorDrawMode.REBUILD_CACHE -> RenderTiming.REBUILD
        ProjectorDrawMode.DIRECT -> RenderTiming.DIRECT
      }
      when (mode) {
        ProjectorDrawMode.USE_CACHE -> if (hardware) {
          // Android drops a RenderNode's recording (and its layer) once it is no longer drawn: check before use.
          if (sceneNode.hasDisplayList()) {
            canvas.drawRenderNode(sceneNode)
          } else {
            cacheTracker.invalidate()
            drawStaticScene(canvas, s)
          }
        } else {
          val bmp = staticCache
          if (bmp != null && !bmp.isRecycled) {
            canvas.drawBitmap(bmp, 0f, 0f, null)
          } else {
            cacheTracker.invalidate()
            drawStaticScene(canvas, s)
          }
        }
        ProjectorDrawMode.REBUILD_CACHE -> if (hardware) {
          recordScene(s, canvas.width, canvas.height)
          cacheTracker.markBuilt(canvas.width, canvas.height, s.sceneVersion, m)
          canvas.drawRenderNode(sceneNode)
        } else {
          val bmp = ensureStaticCache(canvas.width, canvas.height)
          val cacheCanvas = if (bmp != null) staticCacheCanvas else null
          if (bmp != null && cacheCanvas != null) {
            drawStaticScene(cacheCanvas, s)
            cacheTracker.markBuilt(canvas.width, canvas.height, s.sceneVersion, m)
            canvas.drawBitmap(bmp, 0f, 0f, null)
          } else {
            cacheTracker.invalidate()
            drawStaticScene(canvas, s)
          }
        }
        ProjectorDrawMode.DIRECT -> drawStaticScene(canvas, s)
      }
      drawMoving(canvas, s, m)
      if (hasLive) {
        matrix.setValues(m)
        canvas.save()
        canvas.concat(matrix)
        // Lines the pen has lifted from but the page has not committed yet, oldest first, then the live one.
        for (line in s.pendingLines) drawLine(canvas, line.points, line.count, line.color, line.size)
        if (pts != null && s.liveCount > 0) drawLine(canvas, pts, s.liveCount, s.liveColor, s.liveSize)
        canvas.restore()
      }
      laserShown = laserVisible
      val laser = s.laser
      if (laserVisible && laser != null) {
        matrix.setValues(m)
        canvas.save()
        canvas.concat(matrix)
        laserPainter.draw(canvas, null, laser, now, s.laserWidth)
        canvas.restore()
      }
    } finally {
      val posting = System.nanoTime()
      surf.unlockCanvasAndPost(canvas)
      timing.add(RenderTiming.POST, System.nanoTime() - posting)
    }
  }

  /** One hand-drawn line (x,y pairs in page units) as a round polyline; the canvas already maps page units. */
  private fun drawLine(canvas: Canvas, pts: FloatArray, count: Int, color: Int, size: Float) {
    if (count <= 0) return
    livePaint.color = color
    livePaint.strokeWidth = size
    if (count == 1) {
      canvas.drawPoint(pts[0], pts[1], livePaint)
    } else {
      liveStroke.rewind()
      liveStroke.moveTo(pts[0], pts[1])
      for (i in 1 until count) liveStroke.lineTo(pts[2 * i], pts[2 * i + 1])
      canvas.drawPath(liveStroke, livePaint)
    }
  }

  /** Locks [surf] for drawing (see [softwareFallback]); null skips the frame. Render thread. */
  private fun lock(surf: Surface): Canvas? {
    if (!software) {
      try {
        return surf.lockHardwareCanvas()
      } catch (e: Exception) {
        if (!softwareFallback) return null
        Log.w(TAG, "lockHardwareCanvas failed; drawing in software from now on", e)
        software = true
        cacheTracker.invalidate() // a scene cached in the GPU layer is no use to a software canvas
      }
    }
    return try {
      surf.lockCanvas(null)
    } catch (e: Exception) {
      Log.w(TAG, "lockCanvas failed", e)
      null
    }
  }

  private var software = false // render thread only

  /** Draw into [surf] from now on. Returns at once; the render thread switches at its next turn. */
  fun attachSurface(surf: Surface) {
    handler.post { surface = surf; lastDrawn = null; schedule() }
  }

  /** The surface changed size or needs a full redraw: draw the current snapshot again at the next frame. */
  fun redraw() {
    handler.post { lastDrawn = null; schedule() }
  }

  /** Stops drawing into the surface and frees the caches; waits (at most 200 ms) until the render thread let go of it. */
  fun detachSurface() {
    val latch = java.util.concurrent.CountDownLatch(1)
    if (handler.post {
        surface = null
        releaseRenderResources()
        latch.countDown()
      }
    ) {
      latch.await(200, java.util.concurrent.TimeUnit.MILLISECONDS)
    }
  }

  /**
   * Stops for good: lets go of the surface and the caches (waits at most 200 ms) and ends the render thread. [afterLast]
   * runs on the render thread once no frame can be drawn any more (or right here if the thread is already gone): page
   * capture releases the Surface there, so a slow last frame can never post into a released Surface.
   */
  fun shutdown(afterLast: (() -> Unit)? = null) {
    handler.removeCallbacksAndMessages(null)
    val latch = java.util.concurrent.CountDownLatch(1)
    if (handler.post {
        surface = null
        releaseRenderResources()
        afterLast?.invoke()
        latch.countDown()
      }
    ) {
      latch.await(200, java.util.concurrent.TimeUnit.MILLISECONDS)
    } else {
      afterLast?.invoke()
    }
    thread.quitSafely()
  }

  private companion object {
    const val TAG = "PageRenderer"
    val LIGHT_COLOR_MAP: (Int) -> Int = { it }
    val DARK_COLOR_MAP: (Int) -> Int = { InkColors.onScreen(it, true) }
  }
}
