package dev.penlab.app.projector

import android.content.Context
import android.graphics.Bitmap
import android.view.SurfaceHolder
import android.view.SurfaceView
import dev.penlab.app.ink.InkCanvasView
import dev.penlab.app.ink.InkStroke
import dev.penlab.app.ink.PageItem
import dev.penlab.app.ink.PageStyle
import java.io.File

/** A visible page slice in a [ProjectorSnapshot] (page units). */
class ProjectorPage(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
  val isPdf: Boolean,
  val pdfBitmap: Bitmap?,
)

/** A visible non-ink page item in a [ProjectorSnapshot] along with whether it sits on dark paper. */
class ProjectorItem(val item: PageItem, val onDarkPage: Boolean)

/**
 * Immutable hand-off from the tablet's main thread to the projector's render thread.
 * Everything here is either a primitive, a never-mutated array/list, or an immutable ink [InkStroke] /
 * [PageItem], so the render thread can read it without locks.
 */
class ProjectorSnapshot(
  /** page -> projector pixels (9 values), null until the surface has a size. */
  val matrix: FloatArray?,
  val deskColor: Int,
  /** Paper colour for plain pages; 0 on an endless canvas (the desk colour is the page). */
  val pageColor: Int,
  val pages: List<ProjectorPage> = emptyList(),
  val strokes: List<ProjectorInk>,
  val items: List<ProjectorItem> = emptyList(),
  val imagesDir: File? = null,
  /** Live stroke points x,y,x,y... (page units) or null when no stroke is live. */
  val livePoints: FloatArray?,
  val liveCount: Int,
  val liveColor: Int,
  val liveSize: Float,
  /** Strokes whose pen has lifted but whose committed version is not in [strokes] yet; drawn like the live line. */
  val pendingLines: List<dev.penlab.app.ink.PendingLine> = emptyList(),
  /** Paper ruling; null style = none (e.g. empty snapshot). */
  val pageStyle: PageStyle? = null,
  val spacingMm: Float = 0f,
  val unitsPerDp: Float = 1f,
  val darkPage: Boolean = false,
  /** Page size in page units (Cornell etc.); 0 on an endless canvas. */
  val pageWidth: Float = 0f,
  val pageHeight: Float = 0f,
  /** The visible area in page units: left,top,right,bottom. */
  val visible: FloatArray? = null,
  /** Projector pixels per page unit. */
  val zoom: Float = 1f,
  /** Page edge colour (ARGB) and its width in projector pixels. */
  val edgeColor: Int = 0,
  val edgeWidthPx: Float = 1f,
  /** Monotonic version bumped whenever static scene contents change on the main thread. */
  val sceneVersion: Long = 0L,
  /** The laser pointer's trail in page units (an independent copy, never changed), or null when none is visible. */
  val laser: dev.penlab.app.ink.LaserTrail? = null,
  /** The laser line's width in page units (the same size on screen as on the tablet). */
  val laserWidth: Float = 0f,
  /**
   * A lasso selection being dragged, resized or turned: its strokes and items (left out of [strokes] and [items]
   * meanwhile), drawn over the page moved by [movingMatrix]. Never the selection's box or handles: those are the
   * tablet's controls, not part of the page. Empty when nothing is being moved.
   */
  val movingStrokes: List<ProjectorInk> = emptyList(),
  val movingItems: List<ProjectorItem> = emptyList(),
  /** Page -> page (9 values, android.graphics.Matrix order) for [movingStrokes] and [movingItems]; null = where they are. */
  val movingMatrix: FloatArray? = null,
)

/** A committed stroke for the projector: the immutable ink, drawn as a round polyline in its screen colour. */
class ProjectorInk(val ink: InkStroke, val color: Int, val size: Float, val highlighter: Boolean)

/** What the canvas publishes to. */
interface ProjectorSink {
  val targetWidth: Int
  val targetHeight: Int
  fun onSnapshot(s: ProjectorSnapshot)
}

/**
 * The projector's own surface. Its [PageRenderer] has its own render thread (HandlerThread + Choreographer on that
 * thread), so projector frames never wait for the tablet's UI thread or RenderThread queue.
 */
internal class ProjectorSurfaceView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, ProjectorSink {
  @Volatile override var targetWidth = 0
  @Volatile override var targetHeight = 0

  /** The tablet canvas being followed; main thread only. Used to ask for a republish on resize. */
  var source: InkCanvasView? = null

  private val renderer = PageRenderer("PenLabProjector", drawOnSubmit = true)

  init {
    holder.addCallback(this)
  }

  override fun onSnapshot(s: ProjectorSnapshot) = renderer.submit(s)

  override fun surfaceCreated(holder: SurfaceHolder) {
    renderer.attachSurface(holder.surface)
  }

  override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
    targetWidth = w
    targetHeight = h
    source?.requestProjectorPublish()
    renderer.redraw()
  }

  override fun surfaceDestroyed(holder: SurfaceHolder) {
    // Wait until the render thread let go of the surface before it is torn down.
    renderer.detachSurface()
  }

  /** Called by the presentation when it stops. */
  fun shutdown() = renderer.shutdown()
}
