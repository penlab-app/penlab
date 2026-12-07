package dev.penlab.app.ink

/** How the laser pointer's trail fades. Pure, so it can be unit-tested. */
object LaserFade {
  /** A trail point is gone this long after it was made (the owner asked for 0.6 to 1 s). */
  const val DURATION_MS = 800L

  /**
   * Opacity (0..1) of a point that is [ageMs] old: fully lit when new, then an ease-out curve (it drops fast
   * at first and lingers at the end, like a real afterglow), and 0 from [DURATION_MS] on.
   */
  fun alpha(ageMs: Long): Float {
    if (ageMs <= 0L) return 1f
    if (ageMs >= DURATION_MS) return 0f
    val left = 1f - ageMs.toFloat() / DURATION_MS
    return left * left
  }
}

/**
 * The laser pointer's short fading trail: a ring buffer of the pen's recent positions with the time each was made.
 *
 * It is a model only. Nothing here touches Android, ink, undo or files: the laser is never saved, never undoable,
 * never sent to a plugin and never exported, because it is not part of the page at all. The canvas feeds it pen
 * positions ([add]), lifts ([lift]) and asks it to draw itself into a [Sink] on the overlay.
 *
 * PERFORMANCE CONTRACT. [add] stores three numbers into arrays allocated once at construction (the oldest sample is
 * overwritten when full), so there is no allocation per input sample. [draw] and [prune] allocate nothing either.
 * A [copy] (which does allocate) is only taken for the projector, once per frame, and only while the trail is visible.
 *
 * Coordinates are whatever the caller stores (the canvas stores page units, so the trail stays on the paper if the
 * view moves and the projector can map it with its own matrix). Not thread-safe: the main thread owns it; a [copy]
 * is handed to other threads and never changed again.
 */
class LaserTrail(capacity: Int = DEFAULT_CAPACITY) {
  private val xs = FloatArray(capacity)
  private val ys = FloatArray(capacity)
  private val times = LongArray(capacity)
  private var first = 0

  /** Samples held, including break markers. */
  var size = 0
    private set

  /** The pen is down: the tip stays lit at the last position even if the pen holds still and the line behind it faded. */
  var tipDown = false
    private set

  private var tipX = 0f
  private var tipY = 0f

  /** Receives what [draw] works out. One object, so drawing allocates nothing. */
  interface Sink {
    /** A line from (x0,y0) to (x1,y1) at opacity [alpha] (0..1], thinner as it fades. */
    fun segment(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float)

    /** The lit tip while the pen is down. */
    fun tip(x: Float, y: Float)
  }

  /** A sample at ([x],[y]) made at [timeMs] (uptime, the same clock as MotionEvent.eventTime). */
  fun add(x: Float, y: Float, timeMs: Long) {
    push(x, y, timeMs)
    tipDown = true
    tipX = x
    tipY = y
  }

  /** The pen lifted at [timeMs]: the line ends here (the next [add] starts a new, unconnected line) and the tip goes out. */
  fun lift(timeMs: Long) {
    tipDown = false
    if (size > 0) push(Float.NaN, Float.NaN, timeMs)
  }

  fun clear() {
    first = 0
    size = 0
    tipDown = false
  }

  private fun push(x: Float, y: Float, timeMs: Long) {
    val cap = xs.size
    val at = (first + size) % cap
    xs[at] = x
    ys[at] = y
    times[at] = timeMs
    if (size < cap) size++ else first = (first + 1) % cap
  }

  /** Forgets samples older than the fade, so a long laser session never grows or draws dead lines. */
  fun prune(nowMs: Long) {
    val cap = xs.size
    while (size > 0 && nowMs - times[first] >= LaserFade.DURATION_MS) {
      first = (first + 1) % cap
      size--
    }
  }

  /** True while there is anything to draw: the tip (pen down) or a sample younger than the fade. */
  fun isVisible(nowMs: Long): Boolean {
    if (tipDown) return true
    if (size == 0) return false
    val newest = (first + size - 1) % xs.size
    return nowMs - times[newest] < LaserFade.DURATION_MS
  }

  /** Walks the trail oldest to newest and hands every visible piece to [sink]. */
  fun draw(nowMs: Long, sink: Sink) {
    val cap = xs.size
    for (i in 1 until size) {
      val a = (first + i - 1) % cap
      val b = (first + i) % cap
      val x1 = xs[b]
      val x0 = xs[a]
      if (x0.isNaN() || x1.isNaN()) continue
      // A piece is as bright as its newer end.
      val alpha = LaserFade.alpha(nowMs - times[b])
      if (alpha > 0f) sink.segment(x0, ys[a], x1, ys[b], alpha)
    }
    if (tipDown) sink.tip(tipX, tipY)
  }

  /** An independent snapshot, for another thread (the projector). Allocates; take it only while [isVisible]. */
  fun copy(): LaserTrail {
    val c = LaserTrail(size.coerceAtLeast(1))
    for (i in 0 until size) {
      val at = (first + i) % xs.size
      c.push(xs[at], ys[at], times[at])
    }
    c.tipDown = tipDown
    c.tipX = tipX
    c.tipY = tipY
    return c
  }

  companion object {
    /** 0.8 s at the pen's 240 reports a second is about 200 samples; the rest is room for fast bursts. */
    const val DEFAULT_CAPACITY = 512
  }
}
