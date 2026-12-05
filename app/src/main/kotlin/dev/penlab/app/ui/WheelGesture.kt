package dev.penlab.app.ui

import androidx.compose.ui.geometry.Offset
import dev.penlab.app.ink.InkTool

/**
 * What letting go does at the end of a press-and-slide on the corner wheel, and how long a pause
 * on a tool counts as "open its options too". Pure, so the rules are unit-tested on the JVM
 * (WheelGestureTest) and the gesture handler in ToolDock only has to feed it facts.
 *
 * Why it exists: a tool is picked by sliding from the hub to it. Reaching that tool's options
 * (size, colour...) used to need a second full slide, hub to tool again, because options open on
 * the second pick of an already-selected tool. A pause on the tool at the end of the slide now
 * does both in one gesture. Tapping works the same way without any slide: tap the hub (the ring
 * stays open), tap a tool to select it, tap the selected tool again for its options.
 */
internal object WheelGesture {
  /**
   * How long the finger rests on one tool, during a slide, before letting go also opens that tool's
   * options. Long enough that steering onto a tool (which slows down but rarely stops) never
   * reaches it, short enough to feel like a deliberate pause.
   */
  const val DWELL_MS = 400L

  // ---- Press or spin ----
  //
  // A finger on a ring cell can do two things: press it (select it) or drag along the ring (spin
  // it). A press is never perfectly still: Android's touch slop is 8 dp, and a thumb pressing firmly
  // drifts further than that. A ring that started spinning at the slop took the drift for a spin,
  // consumed the touch (so the cell's click never came) and settled back where it was: the press
  // seemed to do nothing, and only a slide from the hub picked a tool.

  /**
   * How far (dp) a finger may drift from where it touched a ring and still be pressing, not
   * spinning. Twice Android's touch slop: a firm press stays inside it, a deliberate spin leaves
   * it in a few millimetres. An estimate from the sizes (a cell is 50 dp), to be tuned on the
   * tablet. In dp so the same hand gives the same result on any screen density.
   */
  const val PRESS_DRIFT_DP = 16f

  /** The distance (px) a finger must travel on a ring before it is spinning it: [PRESS_DRIFT_DP], or the system's touch slop if that is larger. */
  fun spinStartPx(touchSlopPx: Float, density: Float): Float = maxOf(touchSlopPx, PRESS_DRIFT_DP * density)

  // ---- Flick or swipe ----
  //
  // Two ways of reaching a cell from the hub. A SWIPE is deliberate: the finger travels at a normal
  // pace, so wherever it lets go is what it meant (pens on the inner band, tools on the outer one).
  // A FLICK is a fast throw in the direction of a cell: the finger overshoots, because nobody stops
  // a fast flick at an exact radius, and the overshoot used to land on the tool band behind the pen
  // (flicking at a pen picked the tool beyond it). So a flick picks the cell it was aimed at: the
  // pen the path crossed on its way out, wherever the finger ended up.

  /**
   * Outward release speed (dp per second, along the line from the hub to the finger) from which a
   * release counts as a flick. 1200 dp/s = 1.2 dp/ms: a hub-to-pen throw (about 66 dp) in under
   * 55 ms, or a throw to the tool band (about 127 dp) in under 105 ms. A deliberate slide to a
   * tool is expected to take 250 ms or more (about 500 dp/s) and a flick of the same length 60 to
   * 90 ms (1400 to 2100 dp/s), so the line sits in the gap between the two. An estimate from the
   * geometry, to be tuned on the tablet. In dp so the same hand gives the same result on any
   * screen density.
   */
  const val FLICK_SPEED_DP_PER_S = 1200f

  /**
   * How long the finger must have been in the outer (tool) band before a fast release still counts
   * as aimed at a tool and not as an overshoot past a pen. A flick passes through the band in
   * roughly 20 to 50 ms; 130 ms is clearly longer than that and still short enough that "go to
   * the tool, hold for a beat, let go quickly" feels natural.
   */
  const val OUTER_REST_MS = 130L

  /**
   * How far (in ring steps, the angle between two neighbouring cells) from a pen the direction of
   * a flick may be and still choose that pen. 0.6 of a step covers the whole gap between two pens
   * (half a step reaches the midpoint) plus a little past the last pen's centre; beyond that the
   * flick was not aimed at any pen.
   */
  const val FLICK_ANGLE_TOLERANCE_STEPS = 0.6f

  /**
   * After this long without a pointer event the finger is taken to be holding still: touch screens
   * send nothing while it does, so the last velocity would otherwise stay "fast" for ever. A
   * moving finger reports every few milliseconds, so 50 ms is a clear stop.
   */
  const val STALE_POINTER_MS = 50L

  /**
   * The part of the velocity ([vx], [vy], px/s) that points away from the hub, as a speed (never
   * negative: a fast pull back to the hub or along the arc is not a flick). ([dx], [dy]) is the
   * vector from the hub to the finger.
   */
  fun outwardSpeed(vx: Float, vy: Float, dx: Float, dy: Float): Float {
    val len = kotlin.math.hypot(dx, dy)
    if (len < 1e-3f) return 0f
    return ((vx * dx + vy * dy) / len).coerceAtLeast(0f)
  }

  /**
   * Fewer samples than this (touch-down included) and the velocity tracker is not trusted: a flick
   * can be over in two or three events (an `adb input swipe` of 70 ms was), and a tracker given
   * that little, or a long gap before the lift, reads 0. A hand-made flick sends dozens.
   */
  const val MIN_TRACKER_SAMPLES = 4

  /**
   * The average speed away from the hub over the whole touch, in dp/s: how much further from the
   * hub the finger is now ([radialNowPx]) than at touch-down ([radialDownPx]), over [elapsedMs]
   * from touch-down to the last event, at [density] px per dp. Never negative; 0 for no time.
   * Needs only two points, so it works when the tracker has too little to go on. It under-reads
   * a flick that follows a long rest, which is why [flickSpeed] only relies on it alone for short
   * gestures.
   */
  fun averageOutwardSpeed(radialDownPx: Float, radialNowPx: Float, elapsedMs: Long, density: Float): Float {
    if (elapsedMs <= 0L || density <= 0f) return 0f
    return ((radialNowPx - radialDownPx) / density * 1000f / elapsedMs).coerceAtLeast(0f)
  }

  /** True if the tracker's reading ([trackerDpPerS], from [samples] points) can be used: enough samples and a real, non-zero number. */
  fun trackerTrusted(trackerDpPerS: Float, samples: Int): Boolean =
    samples >= MIN_TRACKER_SAMPLES && !trackerDpPerS.isNaN() && trackerDpPerS > 0f

  /**
   * The speed the flick rule uses: the average ([averageDpPerS]) when the tracker cannot be trusted
   * ([trackerTrusted]), else the faster of the two, so a short fast throw is not under-read by a
   * tracker smoothing it over its last 100 ms.
   */
  fun flickSpeed(trackerDpPerS: Float, averageDpPerS: Float, samples: Int): Float =
    if (trackerTrusted(trackerDpPerS, samples)) maxOf(trackerDpPerS, averageDpPerS) else averageDpPerS

  /**
   * True if a release at [outwardSpeedDpPerS] is a flick: fast, and the finger has not spent
   * [OUTER_REST_MS] in the outer band (then it was aimed at a tool, not thrown past a pen).
   */
  fun isFlick(outwardSpeedDpPerS: Float, outerRestMs: Long): Boolean =
    outwardSpeedDpPerS >= FLICK_SPEED_DP_PER_S && outerRestMs < OUTER_REST_MS

  /**
   * The cell a release picks, and the one the wheel highlights meanwhile (so what is shown is what
   * happens). [hot] is the cell under the finger (null: none within reach), [flickPen] the pen the
   * path crossed leaving the hub (null: none was in that direction), [onHub] true while the finger
   * is on the dead zone round the hub, [outwardSpeedDpPerS] how fast it moves away from the hub
   * and [outerRestMs] how long it has been in the outer band.
   *
   *  - on the hub: nothing, the pull is cancelled;
   *  - a flick: the pen it was aimed at, even if the finger overshot onto the tools or past the
   *    wheel. With no pen in that direction there is nothing to correct, so it is [hot] as before
   *    (a flick straight at a tool still reaches it);
   *  - anything else (a swipe, or a rest on the tool band): [hot], as it always was. Undo and redo
   *    are ordinary cells here; they only differ in leaving the wheel open ([closesWheel]).
   */
  fun releasePick(hot: DockItem?, flickPen: DockItem?, onHub: Boolean, outwardSpeedDpPerS: Float, outerRestMs: Long): DockItem? = when {
    onHub -> null
    isFlick(outwardSpeedDpPerS, outerRestMs) -> flickPen ?: hot
    else -> hot
  }

  /**
   * Among the cells in [keys] that have a spot in [targets] (screen positions by cell key), the one
   * whose direction from [hub] is nearest the direction of [at], if within [toleranceDeg] degrees.
   * Used to find the pen a flick was aimed at from where the path left the hub: by angle, so the
   * answer does not depend on how far out the finger happened to be sampled.
   */
  fun nearestByAngle(targets: Map<Int, Offset>, keys: Set<Int>, hub: Offset, at: Offset, toleranceDeg: Float): Int? {
    val ax = at.x - hub.x
    val ay = at.y - hub.y
    if (ax * ax + ay * ay < 1e-6f) return null
    val aim = Math.atan2(ay.toDouble(), ax.toDouble())
    var best: Int? = null
    var bestDeg = Double.MAX_VALUE
    for (key in keys) {
      val p = targets[key] ?: continue
      var d = Math.abs(Math.atan2((p.y - hub.y).toDouble(), (p.x - hub.x).toDouble()) - aim)
      if (d > Math.PI) d = 2 * Math.PI - d
      val deg = Math.toDegrees(d)
      if (deg < bestDeg) {
        bestDeg = deg
        best = key
      }
    }
    return if (best != null && bestDeg <= toleranceDeg) best else null
  }

  /** What a release does to the toolbar's callback (`onItem`). */
  enum class Release {
    /** Nothing was pointed at. */
    NONE,

    /** The tool or action is passed to `onItem` once (an already-selected tool then opens its options). */
    PICK,

    /** A tool that was not selected: `onItem` runs twice, first to select it, then to open its options. */
    PICK_THEN_OPTIONS,
  }

  /** True for a tool that has an options panel (the lasso has none). */
  fun hasOptions(tool: InkTool?): Boolean = tool != null && !tool.isLasso

  /**
   * The outcome of letting go over [target] (null: nothing pointed at). [selectedIndex] is the tool
   * in use now, [dwelled] whether the finger rested on [target] for [DWELL_MS], [targetHasOptions]
   * whether [target] is a tool with an options panel ([hasOptions]).
   */
  fun release(target: DockItem?, selectedIndex: Int, targetHasOptions: Boolean, dwelled: Boolean): Release = when {
    target == null -> Release.NONE
    dwelled && target is DockItem.Tool && target.index != selectedIndex && targetHasOptions -> Release.PICK_THEN_OPTIONS
    else -> Release.PICK
  }

  /**
   * True if letting go over [target] right now would end with its options open: a dwell on a tool
   * (see [release]), or the tool that is already selected. The wheel draws a cue on that cell so the
   * outcome is known before the finger lifts.
   */
  fun opensOptions(target: DockItem?, selectedIndex: Int, targetHasOptions: Boolean, dwelled: Boolean): Boolean {
    if (target !is DockItem.Tool || !targetHasOptions) return false
    return target.index == selectedIndex || release(target, selectedIndex, targetHasOptions, dwelled) == Release.PICK_THEN_OPTIONS
  }

  /** Undo and redo keep the wheel open for another go; every other pick closes it. */
  fun closesWheel(picked: DockItem): Boolean = picked != DockItem.Undo && picked != DockItem.Redo

  /**
   * Times how long the pointed-at cell stays the same. Feed it the cell (by key) on every frame
   * of the slide; [dwelled] turns true once one cell has been pointed at for [DWELL_MS] and drops
   * as soon as the finger points at another cell or at nothing.
   */
  class Dwell(private val dwellMs: Long = DWELL_MS) {
    private var key: Int? = null
    private var since = 0L

    /** Updates with what is pointed at ([target] key or null) at [nowMs]; returns [dwelled]. */
    fun update(target: Int?, nowMs: Long): Boolean {
      if (target != key) {
        key = target
        since = nowMs
      }
      return dwelled(nowMs)
    }

    /** True if a cell has been pointed at without a break for [dwellMs] by [nowMs]. */
    fun dwelled(nowMs: Long): Boolean = key != null && nowMs - since >= dwellMs
  }
}
