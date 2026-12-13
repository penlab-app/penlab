package dev.penlab.app.projector

import dev.penlab.app.ink.InkColors

/**
 * The parts of Projector view that are plain logic, free of Android so they can be unit-tested:
 * fitting the tablet's view to the projector's shape and deciding when to offer the feature.
 */

/** A rectangle as four numbers (android.graphics.RectF cannot be used in plain JVM tests). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
  val width: Float get() = right - left
  val height: Float get() = bottom - top
  val centerX: Float get() = (left + right) / 2f
  val centerY: Float get() = (top + bottom) / 2f
}

/**
 * [view] widened or heightened (never shrunk) around its centre so that its width / height equals
 * [aspect] (the projector's width / height). The teacher's view is kept whole and the projector
 * shows a little more page beside or above and below it: nothing is ever cropped.
 */
fun fitToAspect(view: Box, aspect: Float): Box {
  if (view.width <= 0f || view.height <= 0f || aspect <= 0f || aspect.isNaN()) return view
  return if (view.width / view.height < aspect) {
    val half = view.height * aspect / 2f
    Box(view.centerX - half, view.top, view.centerX + half, view.bottom)
  } else {
    val half = view.width / aspect / 2f
    Box(view.left, view.centerY - half, view.right, view.centerY + half)
  }
}

/**
 * Whether to show the "Projector connected" offer now: a presentation display exists, a notebook
 * is open, Projector view is not already on, and this display has not been offered already
 * (the offer is made once per connection, not at every notebook switch).
 */
fun shouldOfferProjector(hasDisplay: Boolean, notebookOpen: Boolean, active: Boolean, alreadyOffered: Boolean): Boolean =
  hasDisplay && notebookOpen && !active && !alreadyOffered

/** How the projector render thread draws the committed static scene for a frame. */
enum class ProjectorDrawMode { DIRECT, USE_CACHE, REBUILD_CACHE }

/** Guards offscreen static-scene bitmap allocation against degenerate or oversized surfaces. */
fun maxCacheDimensionOk(width: Int, height: Int, maxDim: Int = 4096): Boolean =
  width in 1..maxDim && height in 1..maxDim

/**
 * Pure policy for deciding when the projector render thread can reuse a cached offscreen bitmap
 * of the committed static scene instead of redrawing every path, item, and page ruling each
 * live-stroke frame.
 */
class StaticCacheTracker {
  private var cachedWidth = 0
  private var cachedHeight = 0
  private var cachedSceneVersion = -1L
  private var cachedMatrix: FloatArray? = null
  private var valid = false

  fun decide(
    width: Int,
    height: Int,
    sceneVersion: Long,
    matrix: FloatArray?,
    hasLiveOverlay: Boolean,
  ): ProjectorDrawMode {
    if (matrix == null || width <= 0 || height <= 0) return ProjectorDrawMode.DIRECT
    val prevMatrix = cachedMatrix
    if (valid &&
      width == cachedWidth &&
      height == cachedHeight &&
      sceneVersion == cachedSceneVersion &&
      prevMatrix != null &&
      matrix.contentEquals(prevMatrix)
    ) {
      return ProjectorDrawMode.USE_CACHE
    }
    if (hasLiveOverlay) return ProjectorDrawMode.REBUILD_CACHE
    invalidate()
    return ProjectorDrawMode.DIRECT
  }

  fun markBuilt(width: Int, height: Int, sceneVersion: Long, matrix: FloatArray) {
    cachedWidth = width
    cachedHeight = height
    cachedSceneVersion = sceneVersion
    cachedMatrix = matrix.copyOf()
    valid = true
  }

  fun invalidate() {
    valid = false
    cachedMatrix = null
  }
}

/**
 * Where a lasso selection is drawn while it is dragged, resized or turned, as a page-to-page matrix in
 * android.graphics.Matrix value order (scaleX, skewX, transX, skewY, scaleY, transY, 0, 0, 1).
 *
 * The same composition the tablet's selection overlay uses: move by ([dx], [dy]) after scaling by ([sx], [sy]) about
 * ([ax], [ay]) after turning by [degrees] (clockwise on screen) about ([cx], [cy]); i.e. translate · scale · rotate.
 * Untouched values (0 move, scale 1, 0 degrees) give the identity. Pure so the projector's copy of the drag can be
 * tested against the tablet's.
 */
fun selectionDragMatrix(
  dx: Float,
  dy: Float,
  sx: Float,
  sy: Float,
  ax: Float,
  ay: Float,
  degrees: Float,
  cx: Float,
  cy: Float,
): FloatArray {
  val radians = Math.toRadians(degrees.toDouble())
  val cos = kotlin.math.cos(radians).toFloat()
  val sin = kotlin.math.sin(radians).toFloat()
  // Rotation about (cx, cy).
  val rotTx = cx - cos * cx + sin * cy
  val rotTy = cy - sin * cx - cos * cy
  return floatArrayOf(
    sx * cos, -sx * sin, sx * rotTx + ax * (1f - sx) + dx,
    sy * sin, sy * cos, sy * rotTy + ay * (1f - sy) + dy,
    0f, 0f, 1f,
  )
}

/**
 * The area a projector sink's stroke and item lists were culled to: the visible area grown by [pad] of its size on
 * every side, so that panning within it reuses the lists (the main thread rebuilds them only when the view leaves the
 * area or zooms in far enough that most of it is off screen). The render thread still skips what is outside the
 * visible area, so the extra margin costs it a bounds check per stroke, not a draw.
 */
fun paddedCull(visible: Box, pad: Float = CULL_PAD): Box {
  val dx = visible.width * pad
  val dy = visible.height * pad
  return Box(visible.left - dx, visible.top - dy, visible.right + dx, visible.bottom + dy)
}

/** Whether lists culled to [cull] still serve [visible]: it lies inside and is not a small part of it (zoomed far in). */
fun cullStillCovers(cull: Box, visible: Box, maxAreaRatio: Float = CULL_MAX_AREA_RATIO): Boolean {
  if (visible.width <= 0f || visible.height <= 0f) return false
  val inside = visible.left >= cull.left && visible.top >= cull.top && visible.right <= cull.right && visible.bottom <= cull.bottom
  return inside && cull.width * cull.height <= maxAreaRatio * visible.width * visible.height
}

const val CULL_PAD = 0.5f
const val CULL_MAX_AREA_RATIO = 9f

/**
 * Which paper the projector (and a screen recording of the page) shows, whatever the tablet shows. The tablet's dark
 * paper is display-only (strokes are stored in paper colours), so the projector can pick its own look from the same
 * notebook. [name] is what is stored in the preferences, so never rename an entry.
 */
enum class ProjectorPaper(val label: String) {
  SAME("Same as tablet"),
  LIGHT("Light"),
  DARK("Dark"),
}

val DEFAULT_PROJECTOR_PAPER = ProjectorPaper.SAME

/** Reads a stored choice; anything missing or unknown (an older or newer version) means [DEFAULT_PROJECTOR_PAPER]. */
fun projectorPaperFromStorage(stored: String?): ProjectorPaper =
  ProjectorPaper.entries.firstOrNull { it.name == stored } ?: DEFAULT_PROJECTOR_PAPER

/** Whether the projector draws dark paper: its own choice, or the tablet's ([tabletDark]) for [ProjectorPaper.SAME]. */
fun projectorIsDark(setting: ProjectorPaper, tabletDark: Boolean): Boolean =
  when (setting) {
    ProjectorPaper.SAME -> tabletDark
    ProjectorPaper.LIGHT -> false
    ProjectorPaper.DARK -> true
  }

/**
 * The colour the projector draws ink or text with, from its colour as stored ([paperColor], its colour on white paper).
 * On dark paper it is the lightness-inverted twin the tablet shows in dark mode; a PDF page ([onLightPage]) stays white in
 * every mode, so its ink keeps its true colour.
 */
fun projectorInkColor(paperColor: Int, projectorDark: Boolean, onLightPage: Boolean): Int =
  InkColors.onScreen(paperColor, projectorDark && !onLightPage)
