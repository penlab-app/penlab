package dev.penlab.app.demo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthetic, handwriting-like pen strokes for the tool demo clips (debug builds only).
 *
 * Plain Kotlin with no Android types, so the same paths feed the in-app demo player
 * ([DemoPlayer], which turns them into stylus MotionEvents) and the JVM tool that writes a
 * throwaway notebook ([DemoNotebookWriter]). No one's real handwriting is used: the letters are
 * a small single-stroke alphabet drawn for this file, smoothed with a Catmull-Rom spline and given
 * a seeded wobble, slant and speed profile so a word looks written rather than plotted.
 */
data class PenSample(
  /** Milliseconds from the start of the script. */
  val t: Double,
  val x: Float,
  val y: Float,
  val pressure: Float,
  /** Radians from the screen's normal (0 = upright). */
  val tilt: Float,
  /** Radians; where the pen points, as Android reports AXIS_ORIENTATION. */
  val orientation: Float,
)

/** One pen-down to pen-up. Times are absolute within the script. */
class PenStroke(val samples: List<PenSample>) {
  val start: Double get() = samples.first().t
  val end: Double get() = samples.last().t
}

/** A point in the glyph box: x to the right, y UP from the baseline, 1 = x-height. */
private data class G(val x: Float, val y: Float)

private fun g(vararg xy: Float): List<G> = (xy.indices step 2).map { G(xy[it], xy[it + 1]) }

/**
 * The alphabet: each glyph is its strokes (lists of control points) and its advance. Only the
 * characters the demo scripts write; add more here if a script needs them.
 */
private object Glyphs {
  class Glyph(val strokes: List<List<G>>, val advance: Float)

  private val table: Map<Char, Glyph> = mapOf(
    'a' to Glyph(listOf(g(0.85f, 0.8f, 0.55f, 1.0f, 0.15f, 0.85f, 0.02f, 0.4f, 0.25f, 0.0f, 0.6f, 0.12f, 0.82f, 0.55f, 0.86f, 1.0f, 0.85f, 0.3f, 0.92f, 0.02f, 1.05f, 0.05f)), 1.15f),
    'b' to Glyph(listOf(g(0.12f, 1.85f, 0.08f, 0.9f, 0.07f, 0.05f, 0.1f, 0.5f, 0.45f, 0.95f, 0.85f, 0.75f, 0.85f, 0.25f, 0.45f, 0.0f, 0.1f, 0.15f)), 1.0f),
    'c' to Glyph(listOf(g(0.85f, 0.8f, 0.55f, 1.0f, 0.15f, 0.8f, 0.05f, 0.35f, 0.35f, 0.0f, 0.75f, 0.08f, 0.9f, 0.2f)), 0.95f),
    'd' to Glyph(listOf(g(0.8f, 0.75f, 0.5f, 1.0f, 0.12f, 0.8f, 0.05f, 0.35f, 0.3f, 0.0f, 0.65f, 0.15f, 0.82f, 0.6f, 0.85f, 1.85f, 0.84f, 0.5f, 0.88f, 0.05f, 1.0f, 0.05f)), 1.1f),
    'e' to Glyph(listOf(g(0.1f, 0.5f, 0.85f, 0.55f, 0.75f, 0.95f, 0.4f, 1.0f, 0.08f, 0.7f, 0.1f, 0.2f, 0.45f, 0.0f, 0.8f, 0.1f, 0.92f, 0.25f)), 1.0f),
    'h' to Glyph(listOf(g(0.12f, 1.85f, 0.09f, 0.0f, 0.12f, 0.6f, 0.45f, 1.0f, 0.78f, 0.85f, 0.8f, 0.3f, 0.85f, 0.02f, 0.98f, 0.05f)), 1.05f),
    'i' to Glyph(listOf(g(0.2f, 0.95f, 0.18f, 0.3f, 0.25f, 0.02f, 0.4f, 0.05f), g(0.2f, 1.4f, 0.23f, 1.43f)), 0.5f),
    'l' to Glyph(listOf(g(0.25f, 1.85f, 0.2f, 0.3f, 0.32f, 0.0f, 0.5f, 0.06f)), 0.6f),
    'n' to Glyph(listOf(g(0.1f, 0.95f, 0.1f, 0.0f, 0.12f, 0.6f, 0.45f, 1.0f, 0.78f, 0.85f, 0.8f, 0.3f, 0.85f, 0.02f, 0.98f, 0.05f)), 1.05f),
    'o' to Glyph(listOf(g(0.5f, 1.0f, 0.12f, 0.8f, 0.05f, 0.3f, 0.4f, 0.0f, 0.85f, 0.2f, 0.9f, 0.7f, 0.55f, 1.0f, 0.35f, 0.95f)), 1.0f),
    's' to Glyph(listOf(g(0.82f, 0.85f, 0.5f, 1.0f, 0.15f, 0.85f, 0.25f, 0.6f, 0.7f, 0.42f, 0.82f, 0.15f, 0.45f, 0.0f, 0.08f, 0.12f)), 0.95f),
    't' to Glyph(listOf(g(0.35f, 1.6f, 0.32f, 0.3f, 0.45f, 0.0f, 0.7f, 0.08f), g(0.05f, 1.0f, 0.7f, 1.02f)), 0.8f),
    'x' to Glyph(listOf(g(0.05f, 1.0f, 0.85f, 0.0f), g(0.85f, 1.0f, 0.05f, 0.0f)), 0.95f),
    'y' to Glyph(listOf(g(0.08f, 1.0f, 0.1f, 0.4f, 0.4f, 0.02f, 0.78f, 0.4f, 0.82f, 1.0f, 0.8f, -0.4f, 0.5f, -0.8f, 0.12f, -0.62f)), 1.0f),
    '1' to Glyph(listOf(g(0.15f, 1.4f, 0.5f, 1.8f, 0.48f, 0.0f)), 0.7f),
    '2' to Glyph(listOf(g(0.1f, 1.45f, 0.45f, 1.8f, 0.85f, 1.55f, 0.75f, 1.05f, 0.1f, 0.0f, 0.95f, 0.02f)), 1.05f),
    '+' to Glyph(listOf(g(0.1f, 0.6f, 0.9f, 0.6f), g(0.5f, 1.0f, 0.5f, 0.2f)), 1.0f),
    '=' to Glyph(listOf(g(0.1f, 0.8f, 0.9f, 0.8f), g(0.1f, 0.35f, 0.9f, 0.35f)), 1.0f),
  )

  fun of(c: Char): Glyph? = table[c]

  val SPACE = 0.6f
  val LETTER_GAP = 0.18f
}

/** How a stroke is timed and pressed. Speeds are in pixels per millisecond. */
data class Hand(
  val seed: Int = 7,
  /** Top speed on straight parts. About 25 cm/s at 274 dpi would be 2.7; handwriting is far slower. */
  val topSpeed: Float = 1.1f,
  /** Pause between strokes (pen in the air). */
  val liftMs: Double = 110.0,
  val basePressure: Float = 0.55f,
  val slant: Float = 0.16f,
  /** Wobble of each control point, as a fraction of the x-height. */
  val wobble: Float = 0.025f,
  /** Samples per second the "pen" reports (the S Pen reports at 240 Hz or more). */
  val sampleHz: Double = 240.0,
)

/**
 * Builds strokes on a timeline: [write] for words, [path] for free shapes, [pause] for holds.
 * Coordinates are pixels in the space the caller chooses (the demo stage).
 */
class InkTimeline(private val hand: Hand = Hand(), startMs: Double = 0.0) {
  private val rnd = Random(hand.seed)
  var now: Double = startMs
    private set
  val strokes = mutableListOf<PenStroke>()

  fun pause(ms: Double) {
    now += ms
  }

  /**
   * Writes [text] with its baseline starting at ([x], [baselineY]); [xHeight] in pixels. Returns
   * the x where the next word would start.
   */
  fun write(text: String, x: Float, baselineY: Float, xHeight: Float, speed: Float = 1f): Float {
    var penX = x
    for (c in text) {
      if (c == ' ') {
        penX += Glyphs.SPACE * xHeight
        continue
      }
      val glyph = Glyphs.of(c) ?: error("No demo glyph for '$c'")
      val size = xHeight * (1f + (rnd.nextFloat() - 0.5f) * 0.08f)
      val lift = (rnd.nextFloat() - 0.5f) * 0.06f * xHeight
      for (controls in glyph.strokes) {
        val pts = controls.map { p ->
          val jx = (rnd.nextFloat() - 0.5f) * 2f * hand.wobble
          val jy = (rnd.nextFloat() - 0.5f) * 2f * hand.wobble
          val gx = p.x + jx + hand.slant * p.y
          val gy = p.y + jy
          Pt(penX + gx * size, baselineY + lift - gy * size)
        }
        stroke(smooth(pts), speed)
      }
      penX += (glyph.advance + Glyphs.LETTER_GAP) * size
    }
    return penX
  }

  /** A free path through [controls] (smoothed unless [sharp]); for shapes, loops and sweeps. */
  fun path(controls: List<Pt>, speed: Float = 1f, sharp: Boolean = false, holdAtEndMs: Double = 0.0, pressure: Float = hand.basePressure) {
    stroke(if (sharp) densify(controls) else smooth(controls), speed, holdAtEndMs, pressure)
  }

  private fun stroke(points: List<Pt>, speed: Float, holdAtEndMs: Double = 0.0, pressure: Float = hand.basePressure) {
    if (points.size < 2) return
    if (strokes.isNotEmpty()) now += hand.liftMs * (0.8 + rnd.nextDouble() * 0.5)
    val samples = timeStroke(points, now, hand.topSpeed * speed, pressure, holdAtEndMs)
    strokes += PenStroke(samples)
    now = samples.last().t
  }

  private fun timeStroke(points: List<Pt>, t0: Double, top: Float, pressure: Float, holdMs: Double): List<PenSample> {
    // Arc length and a speed per point: slow in curves, slow at both ends (a bell-shaped
    // velocity, as in real handwriting), never below a floor so a stroke always moves.
    val n = points.size
    val s = DoubleArray(n)
    for (i in 1 until n) s[i] = s[i - 1] + hypot((points[i].x - points[i - 1].x).toDouble(), (points[i].y - points[i - 1].y).toDouble())
    val total = s[n - 1].coerceAtLeast(1.0)
    val v = DoubleArray(n)
    for (i in 0 until n) {
      val turn = if (i == 0 || i == n - 1) 0.0 else turnAngle(points[i - 1], points[i], points[i + 1])
      val curveFactor = 1.0 / (1.0 + 9.0 * turn)
      val u = s[i] / total
      val bell = 0.25 + 0.75 * sin(PI * u.coerceIn(0.0, 1.0))
      v[i] = max(0.12, top * curveFactor * bell)
    }
    // Light smoothing of the speed so it does not jump between neighbours.
    val vs = DoubleArray(n) { i -> (v[max(0, i - 2)] + v[max(0, i - 1)] + v[i] + v[min(n - 1, i + 1)] + v[min(n - 1, i + 2)]) / 5.0 }
    val time = DoubleArray(n)
    for (i in 1 until n) time[i] = time[i - 1] + (s[i] - s[i - 1]) / ((vs[i] + vs[i - 1]) / 2.0)
    // A dot is still a touch of 30 ms or so, not a single sample.
    if (time[n - 1] < MIN_STROKE_MS) {
      val stretch = MIN_STROKE_MS / time[n - 1].coerceAtLeast(1e-3)
      for (i in 0 until n) time[i] *= stretch
    }
    val duration = time[n - 1]
    val dt = 1000.0 / hand.sampleHz
    val out = ArrayList<PenSample>()
    var k = 0
    var t = 0.0
    val tiltBase = 0.65f + (rnd.nextFloat() - 0.5f) * 0.1f
    while (t <= duration) {
      while (k < n - 2 && time[k + 1] < t) k++
      val span = (time[k + 1] - time[k]).coerceAtLeast(1e-6)
      val f = ((t - time[k]) / span).coerceIn(0.0, 1.0).toFloat()
      val x = points[k].x + (points[k + 1].x - points[k].x) * f
      val y = points[k].y + (points[k + 1].y - points[k].y) * f
      val u = (t / duration.coerceAtLeast(1.0)).toFloat()
      // Pressure: a quick ramp in and out, a little higher where the pen slows down.
      val ramp = min(1f, min(u / 0.08f, (1f - u) / 0.1f)).coerceIn(0f, 1f)
      val slow = (1f - (vs[k] / top).toFloat().coerceIn(0f, 1f)) * 0.12f
      val p = (0.18f + (pressure + slow - 0.18f) * smoothStep(ramp)).coerceIn(0.05f, 1f)
      val tilt = tiltBase + 0.05f * sin(u * PI.toFloat() * 2f)
      out += PenSample(t0 + t, x, y, p, tilt, -0.75f + 0.04f * cos(u * PI.toFloat()))
      t += dt
    }
    // Hold still at the end (hold-to-snap): tiny sub-pixel tremor, as a real hand has, so the
    // canvas keeps getting samples but never moves past its hold slop.
    if (holdMs > 0) {
      val last = out.last()
      var h = dt
      while (h <= holdMs) {
        val jitter = 0.25f * sin((h / 37.0).toFloat())
        out += last.copy(t = last.t + h, x = last.x + jitter, y = last.y - jitter)
        h += dt
      }
    }
    return out
  }

  companion object {
    private const val MIN_STROKE_MS = 30.0

    private fun smoothStep(x: Float) = x * x * (3f - 2f * x)

    private fun turnAngle(a: Pt, b: Pt, c: Pt): Double {
      val a1 = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
      val a2 = atan2((c.y - b.y).toDouble(), (c.x - b.x).toDouble())
      var d = abs(a2 - a1)
      if (d > PI) d = 2 * PI - d
      return d
    }
  }
}

data class Pt(val x: Float, val y: Float)

/** Catmull-Rom through every control point, about one point per 2 px. */
fun smooth(controls: List<Pt>): List<Pt> {
  if (controls.size < 3) return densify(controls)
  val out = ArrayList<Pt>()
  for (i in 0 until controls.size - 1) {
    val p0 = controls[max(0, i - 1)]
    val p1 = controls[i]
    val p2 = controls[i + 1]
    val p3 = controls[min(controls.size - 1, i + 2)]
    val steps = max(2, (hypot(p2.x - p1.x, p2.y - p1.y) / 2f).toInt())
    for (j in 0 until steps) {
      val t = j.toFloat() / steps
      out += catmull(p0, p1, p2, p3, t)
    }
  }
  out += controls.last()
  return out
}

/** Straight segments, about one point per 2 px. */
fun densify(controls: List<Pt>): List<Pt> {
  val out = ArrayList<Pt>()
  for (i in 0 until controls.size - 1) {
    val a = controls[i]
    val b = controls[i + 1]
    val steps = max(1, (hypot(b.x - a.x, b.y - a.y) / 2f).toInt())
    for (j in 0 until steps) {
      val t = j.toFloat() / steps
      out += Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }
  }
  out += controls.last()
  return out
}

private fun catmull(p0: Pt, p1: Pt, p2: Pt, p3: Pt, t: Float): Pt {
  val t2 = t * t
  val t3 = t2 * t
  fun c(a: Float, b: Float, c: Float, d: Float) = 0.5f * (2f * b + (-a + c) * t + (2f * a - 5f * b + 4f * c - d) * t2 + (-a + 3f * b - 3f * c + d) * t3)
  return Pt(c(p0.x, p1.x, p2.x, p3.x), c(p0.y, p1.y, p2.y, p3.y))
}

/** A hand-drawn closed loop round a box (the lasso): slightly uneven, overlapping at the end. */
fun looseLoop(cx: Float, cy: Float, rx: Float, ry: Float, seed: Int = 3, points: Int = 14): List<Pt> {
  val rnd = Random(seed)
  return (0..points + 1).map { i ->
    val a = -PI / 2 + 2 * PI * i / points
    val r = 1f + (rnd.nextFloat() - 0.5f) * 0.12f
    Pt(cx + (rx * r * cos(a)).toFloat(), cy + (ry * r * sin(a)).toFloat())
  }
}
