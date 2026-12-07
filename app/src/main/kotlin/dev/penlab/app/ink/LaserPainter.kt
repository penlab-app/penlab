package dev.penlab.app.ink

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint

/**
 * Draws a [LaserTrail] as a short red trail with a soft glow: the same look on the tablet's overlay and on the projector's
 * surface. Reused every frame, so drawing allocates nothing.
 *
 * Two ways to use it, chosen by the caller:
 *  - the tablet overlay passes the page-to-screen [Matrix] (the trail is stored in page units) and a width in screen pixels;
 *  - the projector's canvas already has its matrix applied, so it passes null and a width in page units.
 */
internal class LaserPainter : LaserTrail.Sink {
  private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = GLOW
  }
  private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = CORE
  }
  private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
  private val points = FloatArray(4)
  private var canvas: Canvas? = null
  private var matrix: Matrix? = null
  private var width = 1f

  /** Draws [trail] as it looks at [nowMs]. [width] is the core line's full width in the canvas's own units. */
  fun draw(target: Canvas, toCanvas: Matrix?, trail: LaserTrail, nowMs: Long, width: Float) {
    canvas = target
    matrix = toCanvas
    this.width = width
    trail.draw(nowMs, this)
    canvas = null
    matrix = null
  }

  override fun segment(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float) {
    val c = canvas ?: return
    points[0] = x0
    points[1] = y0
    points[2] = x1
    points[3] = y1
    matrix?.mapPoints(points)
    // The old end of the trail is thinner and dimmer, like a real afterglow.
    val thin = 0.45f + 0.55f * alpha
    glow.strokeWidth = width * 2.4f * thin
    glow.alpha = (alpha * GLOW_ALPHA).toInt()
    c.drawLine(points[0], points[1], points[2], points[3], glow)
    core.strokeWidth = width * thin
    core.alpha = (alpha * 255f).toInt()
    c.drawLine(points[0], points[1], points[2], points[3], core)
  }

  override fun tip(x: Float, y: Float) {
    val c = canvas ?: return
    points[0] = x
    points[1] = y
    matrix?.mapPoints(points, 0, points, 0, 1)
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
  }
}
