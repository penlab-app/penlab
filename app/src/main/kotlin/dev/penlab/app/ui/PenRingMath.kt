package dev.penlab.app.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The four bands of the pen-options rings, inner to outer. Each is a quarter circle round the
 * wheel's hub; [radiusDp] is the circle the item centres sit on and [spacingDp] the arc length
 * between two neighbouring item centres (never below the 44 dp stylus target, and wide enough
 * for the item's own shape: the pen and line pictures are 60 dp wide, so on the 45 degree lane
 * they need more room than a round swatch).
 */
internal enum class PenRing(val label: String, val radiusDp: Float, val spacingDp: Float) {
  SIZE("Size", 116f, 46f),
  COLOUR("Colour", 194f, 46f),
  PEN("Pen", 276f, 76f),
  LINE("Line", 358f, 72f),
}

/**
 * The pen rings' pure geometry and gesture arithmetic, in the same hub-relative frame as
 * [WheelGeometry]: angle 0 runs along the screen's bottom (or top) edge into the screen and 90
 * along its side edge, so one set of formulas serves all four corners, and the corner only
 * mirrors the final screen position ([pointAt]). No Compose state and no Android classes, so it is
 * unit-tested on the JVM (PenRingMathTest).
 *
 * How the rings behave: every item of a ring sits at angle `LANE_DEG + (index - pos) * step`,
 * where `pos` is that ring's scroll position (a float; whole numbers are the resting places). The
 * item whose index is `pos` rounded sits in the lane, a soft band on the 45 degree diagonal, and
 * is the chosen value. Spinning a ring changes `pos`; letting go snaps it to a whole number.
 */
internal object PenRingMath {
  /** The diagonal the chosen item rests on. */
  const val LANE_DEG = 45f

  /** Items fade out over this many degrees round either end of the visible 0..90 quarter. */
  const val FADE_DEG = 12f

  /** Where the wheel's hub circle ends (dp), and the preview hub drawn over it. */
  const val HUB_DP = 36f

  /** Extra reach of a tap on the hub, so a slightly off tap still closes the menu. */
  const val HUB_SLOP_DP = 4f

  /** The "More options" button: its centre sits on the lane inside the SIZE ring. */
  const val MORE_RADIUS_DP = 64f

  /** The button's visible radius, and the radius a press counts as on it (a 44 dp target). */
  const val MORE_VISIBLE_DP = 18f
  const val MORE_HIT_DP = 22f

  /** The disc reaches this far past the outermost ring's centres (the pictures' half-extent plus air). */
  const val OUTER_PAD_DP = 46f

  /** Rings shrink at most to this fraction of their nominal radii; below it the menu does not fit. */
  const val MIN_FIT = 0.9f

  /** How far past the first and last item a spin may go (in items) before it resists, then springs back. */
  const val OVERSHOOT = 0.4f

  /** How long the release speed is carried on after the finger lifts (the "light inertia"). */
  const val COAST_SECONDS = 0.1f

  /**
   * The rings' sizes for one screen: [unit] is pixels per dp and [fit] the factor (at most 1) the
   * nominal ring radii are scaled by so the whole disc stays on screen. Create with [geometry].
   */
  class Geometry(val unit: Float, val fit: Float, val scale: Float = 1f) {
    val hubRadius: Float = HUB_DP * scale * unit
    val moreRadius: Float = MORE_RADIUS_DP * scale * unit
    val moreVisible: Float = MORE_VISIBLE_DP * scale * unit
    val moreHit: Float = MORE_HIT_DP * scale * unit

    fun radius(ring: PenRing): Float = ring.radiusDp * fit * unit

    /** Degrees between two neighbouring items of [ring] (the chord of its spacing). */
    fun stepDeg(ring: PenRing): Float {
      val half = (ring.spacingDp * unit / (2f * radius(ring))).toDouble().coerceAtMost(1.0)
      return Math.toDegrees(2.0 * asin(half)).toFloat()
    }

    /** The disc behind the rings. */
    val outerRadius: Float = (PenRing.LINE.radiusDp * fit + OUTER_PAD_DP * scale) * unit

    /** Inner and outer radius of the band a press counts as on [ring]: halfway to the neighbouring rings. */
    fun bandInner(ring: PenRing): Float {
      val i = ring.ordinal
      return if (i == 0) radius(ring) - (radius(PenRing.entries[1]) - radius(ring)) / 2f
      else (radius(PenRing.entries[i - 1]) + radius(ring)) / 2f
    }

    fun bandOuter(ring: PenRing): Float {
      val i = ring.ordinal
      return if (i == PenRing.entries.lastIndex) outerRadius else (radius(ring) + radius(PenRing.entries[i + 1])) / 2f
    }
  }

  /**
   * The rings' geometry for a hub with [farX] and [farY] pixels of screen between it and the
   * opposite edges, or null when even slightly shrunk rings would run off the screen (a small or
   * freeform window): the caller then keeps the rectangular options panel.
   */
  fun geometry(unit: Float, farX: Float, farY: Float, scale: Float = 1f): Geometry? {
    if (unit <= 0f) return null
    // The pad belongs to the disc, not to the items: only the ring radii scale to make it fit.
    val availableDp = minOf(farX, farY) / unit
    val fit = ((availableDp - OUTER_PAD_DP * scale) / PenRing.LINE.radiusDp).coerceAtMost(1f)
    // A smaller wheel (a phone, [scale] under 1) has a smaller hub and More button, so the rings may close in further.
    val minFit = if (scale < 1f) PHONE_MIN_FIT else MIN_FIT
    return if (fit >= minFit) Geometry(unit, fit, scale) else null
  }

  /**
   * How far the rings may shrink round a phone-sized wheel. At this fit the size ring (88 dp) still clears the scaled
   * More button (51 +/- 14 dp) by half a stylus target, and the rings stay more than 44 dp apart: enough for a 360 dp
   * phone upright and for a 384 dp-tall one on its side.
   */
  const val PHONE_MIN_FIT = 0.76f

  // ---- Corner mirroring ----

  /** The angle (degrees, see the class comment) a screen point [p] is at, seen from [hub]. */
  fun angleOf(p: Offset, hub: Offset, onLeft: Boolean, onTop: Boolean): Float {
    val u = if (onLeft) p.x - hub.x else hub.x - p.x
    val v = if (onTop) p.y - hub.y else hub.y - p.y
    return Math.toDegrees(atan2(v.toDouble(), u.toDouble())).toFloat()
  }

  /** The screen position of the point at [radius] and [angleDeg] from [hub], mirrored for the corner. */
  fun pointAt(hub: Offset, onLeft: Boolean, onTop: Boolean, radius: Float, angleDeg: Float): Offset {
    val a = Math.toRadians(angleDeg.toDouble())
    val u = (radius * Math.cos(a)).toFloat()
    val v = (radius * Math.sin(a)).toFloat()
    return Offset(hub.x + if (onLeft) u else -u, hub.y + if (onTop) v else -v)
  }

  /** The lane band's direction in screen terms, as an angle for a rotated draw (0 = to the right, clockwise). */
  fun laneScreenDeg(onLeft: Boolean, onTop: Boolean): Float {
    val dx = if (onLeft) 1.0 else -1.0
    val dy = if (onTop) 1.0 else -1.0
    return Math.toDegrees(atan2(dy, dx)).toFloat()
  }

  // ---- Where an item sits ----

  /** The angle of item [index] of a ring scrolled to [pos], with [step] degrees between items. */
  fun itemAngle(index: Int, pos: Float, step: Float): Float = LANE_DEG + (index - pos) * step

  /** How visible an item at [angleDeg] is: 1 inside the quarter, fading to 0 over [FADE_DEG] round its two ends. */
  fun fade(angleDeg: Float): Float {
    val half = FADE_DEG / 2f
    return when {
      angleDeg <= -half || angleDeg >= 90f + half -> 0f
      angleDeg < half -> (angleDeg + half) / FADE_DEG
      angleDeg > 90f - half -> (90f + half - angleDeg) / FADE_DEG
      else -> 1f
    }
  }

  /** 1 for the item in the lane, falling to 0 a whole item away: drives the slight emphasis. */
  fun laneness(index: Int, pos: Float): Float = (1f - kotlin.math.abs(index - pos)).coerceIn(0f, 1f)

  /** True for the item that currently counts as chosen (the one nearest the lane). */
  fun inLane(index: Int, pos: Float): Boolean = kotlin.math.abs(index - pos) < 0.5f

  // ---- Gestures ----

  /** What a press at hub-relative [u], [v] (pixels into the screen along each edge) is on. */
  sealed interface Region {
    data object Hub : Region

    data object More : Region

    data class OnRing(val ring: PenRing) : Region

    data object None : Region
  }

  fun regionAt(u: Float, v: Float, geo: Geometry): Region {
    val d = hypot(u, v)
    if (d <= geo.hubRadius + HUB_SLOP_DP * geo.unit) return Region.Hub
    val lane = Math.toRadians(LANE_DEG.toDouble())
    val mx = (geo.moreRadius * Math.cos(lane)).toFloat()
    val my = (geo.moreRadius * Math.sin(lane)).toFloat()
    if (hypot(u - mx, v - my) <= geo.moreHit) return Region.More
    for (ring in PenRing.entries) {
      if (d >= geo.bandInner(ring) && d < geo.bandOuter(ring)) return Region.OnRing(ring)
    }
    return Region.None
  }

  /** An angle difference brought into -180..180, so crossing the +-180 seam never jumps. */
  fun normalizeDelta(deltaDeg: Float): Float {
    var d = deltaDeg % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
  }

  /**
   * The scroll position after the finger moved [deltaDeg] round the hub (counter-clockwise from the
   * edge into the screen is positive). Items follow the finger: a positive turn raises their angle,
   * which lowers `pos`. [lastIndex] is the last whole position; a little past either end is allowed
   * ([OVERSHOOT]) and the release snaps back.
   */
  fun dragPos(pos: Float, deltaDeg: Float, step: Float, lastIndex: Int): Float {
    if (step <= 0f) return pos
    return (pos - deltaDeg / step).coerceIn(-OVERSHOOT, lastIndex + OVERSHOOT)
  }

  /**
   * Where a ring comes to rest after a spin released at [velocityDegPerSec] (positive = counter-
   * clockwise): the position, carried on for [COAST_SECONDS], rounded to a whole item and kept in
   * 0..[lastIndex]. The action slot after the last value is never a resting place (see [lastIndex]).
   */
  fun settleIndex(pos: Float, velocityDegPerSec: Float, step: Float, lastIndex: Int): Int {
    if (step <= 0f || lastIndex < 0) return 0
    val projected = pos - velocityDegPerSec * COAST_SECONDS / step
    return projected.roundToInt().coerceIn(0, lastIndex)
  }

  /**
   * The item a tap at [angleDeg] means, for a ring scrolled to [pos] with [count] items in all
   * (values and action slots): the item whose slot is nearest that angle, or null past either end.
   */
  fun tapIndex(pos: Float, angleDeg: Float, step: Float, count: Int): Int? {
    if (step <= 0f) return null
    val index = (pos + (angleDeg - LANE_DEG) / step).roundToInt()
    return index.takeIf { it in 0 until count }
  }

  /** The nearest resting position to [value] in a sorted [list], by absolute difference. */
  fun nearestIndex(list: List<Float>, value: Float): Int {
    var best = 0
    for (i in list.indices) if (kotlin.math.abs(list[i] - value) < kotlin.math.abs(list[best] - value)) best = i
    return best
  }

  /** The diameter (dp) of a size dot: grows from 4 dp for the smallest size to 22 dp for the largest. */
  fun dotDiameterDp(index: Int, count: Int): Float {
    if (count <= 1) return 12f
    return 4f + 18f * index / (count - 1)
  }
}
