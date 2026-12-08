package dev.penlab.app.ink

/**
 * Turns the laser trail's straight sample-to-sample pieces into one smooth, continuous curve.
 *
 * Why: drawing each piece as its own round-capped line made every joint overlap the next piece, and with a see-through
 * glow each overlap was drawn twice, so a moving laser looked like a string of dots (reported 8 Dec on 0.1.4). Here a run
 * of samples p0..pn becomes quadratic pieces that meet at the midpoints between samples, with the sample itself as the
 * control point (a quadratic B-spline). Neighbouring pieces share an end point and a tangent, so they join without a
 * corner, a gap or an overlap; [LaserPainter] then strokes runs of them as one path.
 *
 * Pure (no Android), so it is unit-tested. Allocates nothing per piece: it keeps the last two points in fields.
 */
internal class LaserCurves(private val out: Pieces) : LaserTrail.Sink {
  /** Receives the smoothed trail, oldest to newest. */
  interface Pieces {
    /** A quadratic piece from (x0,y0) to (x1,y1) bent towards (cx,cy), at opacity [alpha] (0..1]. */
    fun piece(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, alpha: Float)

    /** The previous pieces form a finished run (the pen lifted, or the trail ended): stroke what was collected. */
    fun endRun()

    /** The lit tip while the pen is down. */
    fun tip(x: Float, y: Float)
  }

  private var open = false // a run is in progress: (startX, startY) and the pending sample are valid
  private var startX = 0f
  private var startY = 0f
  private var pendX = 0f // the newest sample seen, not yet drawn up to: it becomes the next piece's control point
  private var pendY = 0f
  private var pendAlpha = 0f

  override fun segment(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float) {
    if (open && x0 == pendX && y0 == pendY) {
      // Same run: draw from the last midpoint, through the pending sample, to the midpoint of this segment.
      val mx = (x0 + x1) * 0.5f
      val my = (y0 + y1) * 0.5f
      out.piece(startX, startY, pendX, pendY, mx, my, pendAlpha)
      startX = mx
      startY = my
    } else {
      finish()
      open = true
      startX = x0
      startY = y0
    }
    pendX = x1
    pendY = y1
    pendAlpha = alpha
  }

  override fun tip(x: Float, y: Float) {
    finish()
    out.tip(x, y)
  }

  /** Ends the run in progress with a straight last piece to its newest sample. Call after the trail has drawn itself. */
  fun finish() {
    if (!open) return
    open = false
    val cx = (startX + pendX) * 0.5f
    val cy = (startY + pendY) * 0.5f
    out.piece(startX, startY, cx, cy, pendX, pendY, pendAlpha)
    out.endRun()
  }
}
