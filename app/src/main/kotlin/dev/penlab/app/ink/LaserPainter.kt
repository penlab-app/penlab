package dev.penlab.app.ink

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path

/**
 * Draws a [LaserTrail] as a short red trail with a soft glow: the same look on the tablet's overlay and on the projector's
 * surface. Reused every frame, so drawing allocates nothing.
 *
 * The trail is smoothed by [LaserCurves] into one continuous curve and stroked as a few long paths, never as one
 * round-capped line per input sample: overlapping caps drew the see-through glow twice at every joint, which made a
 * moving laser look like dots. Consecutive pieces with the same (quantised) brightness share one path, so the fade still
 * shows as the trail ages, with only a handful of joins per trail.
 *
 * Two ways to use it, chosen by the caller:
 *  - the tablet overlay passes the page-to-screen [Matrix] (the trail is stored in page units) and a width in screen pixels;
 *  - the projector's canvas already has its matrix applied, so it passes null and a width in page units.
 */
internal class LaserPainter : LaserCurves.Pieces {
  private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.BUTT
    strokeJoin = Paint.Join.ROUND
    color = GLOW
  }
  private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.BUTT
    strokeJoin = Paint.Join.ROUND
    color = CORE
  }
  private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
  private val curves = LaserCurves(this)
  private val path = Path()
  private var pathLevel = -1 // brightness level of the path being collected; -1 = no path open
  private var lastX = Float.NaN // where the open path ends, so a new piece knows whether it continues it
  private var lastY = Float.NaN
  private val points = FloatArray(2)
  private var canvas: Canvas? = null
  private var matrix: Matrix? = null
  private var width = 1f

  /** Draws [trail] as it looks at [nowMs]. [width] is the core line's full width in the canvas's own units. */
  fun draw(target: Canvas, toCanvas: Matrix?, trail: LaserTrail, nowMs: Long, width: Float) {
    canvas = target
    matrix = toCanvas
    this.width = width
    trail.draw(nowMs, curves)
    curves.finish()
    flush()
    canvas = null
    matrix = null
  }

  override fun piece(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, alpha: Float) {
    val level = (alpha * LEVELS).toInt().coerceIn(1, LEVELS)
    if (level != pathLevel || x0 != lastX || y0 != lastY) {
      flush()
      path.moveTo(x0, y0)
      pathLevel = level
    }
    path.quadTo(cx, cy, x1, y1)
    lastX = x1
    lastY = y1
  }

  override fun endRun() = flush()

  /** Strokes the collected path (glow under core) at its brightness level, then starts empty. */
  private fun flush() {
    val c = canvas
    if (pathLevel >= 0 && c != null) {
      matrix?.let { path.transform(it) }
      val alpha = pathLevel.toFloat() / LEVELS
      // The old end of the trail is thinner and dimmer, like a real afterglow.
      val thin = 0.45f + 0.55f * alpha
      glow.strokeWidth = width * 2.4f * thin
      glow.alpha = (alpha * GLOW_ALPHA).toInt()
      c.drawPath(path, glow)
      core.strokeWidth = width * thin
      core.alpha = (alpha * 255f).toInt()
      c.drawPath(path, core)
    }
    path.rewind()
    pathLevel = -1
    lastX = Float.NaN
    lastY = Float.NaN
  }

  override fun tip(x: Float, y: Float) {
    flush()
    val c = canvas ?: return
    points[0] = x
    points[1] = y
    matrix?.mapPoints(points)
    fill.color = GLOW
    fill.alpha = GLOW_ALPHA.toInt()
    c.drawCircle(points[0], points[1], width * 1.9f, fill)
    fill.color = CORE
    c.drawCircle(points[0], points[1], width * 0.95f, fill)
  }

  private companion object {
    const val CORE = 0xFFFF2A2A.toInt()
    const val GLOW = 0xFFFF1744.toInt()
    const val GLOW_ALPHA = 70f

    /** Brightness steps along the fade: enough that the steps don't show, few enough that a trail is a handful of paths. */
    const val LEVELS = 24
  }
}
