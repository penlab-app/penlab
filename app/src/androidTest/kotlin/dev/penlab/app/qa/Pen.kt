package dev.penlab.app.qa

import android.app.Activity
import android.graphics.PointF
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pen and finger input for the canvas, built as real [MotionEvent]s (tool type, pressure, button state, several
 * pointers) and handed straight to the canvas view on the main thread, with real `uptimeMillis` times.
 *
 * Why not `adb shell input` or system-wide injection: those take ~110 ms per command, cannot press the S Pen button
 * or put down several fingers, and a system-wide event lands on whatever app is in front. If the copy ever crashed
 * mid-test, injected strokes could hit the real PenLab. Handing events to our own view can only ever reach our view.
 *
 * Coordinates are canvas pixels (the view's own coordinates). Timing follows the app's rules (see docs/develop/qa.md):
 * fingers are ignored for 250 ms after the pen lifts, multi-finger taps must end within 300 ms, a still pen snaps a
 * shape after 500 ms.
 */
class Pen(private val view: () -> View, private val activity: (() -> Activity)? = null) {
  /** Time between pen reports. The S Pen reports at 240 Hz; 8 ms keeps strokes realistic and the suite fast. */
  var stepMs = 8L

  /**
   * False (the default): events go straight to the canvas view, as above. True: the same events (still given in canvas
   * pixels) enter through the activity in window coordinates, the way a real pen's do, so they pass the activity's own
   * hooks first (MainActivity.dispatchTouchEvent / dispatchGenericMotionEvent: the tool demos, the palm rule's notes).
   * Used to measure what those hooks cost. They can only reach this copy's own window.
   */
  var viaWindow = false

  /** Draws one stroke along [points]. [holdEndMs] keeps the pen still on the last point before lifting (shape snap). */
  fun stroke(
    points: List<PointF>,
    tool: Int = MotionEvent.TOOL_TYPE_STYLUS,
    buttons: Int = 0,
    pressure: Float = 0.6f,
    holdEndMs: Long = 0,
    lift: Boolean = true,
  ) {
    require(points.size >= 2)
    val down = SystemClock.uptimeMillis()
    send(down, MotionEvent.ACTION_DOWN, listOf(points[0]), tool, buttons, pressure, STYLUS_SOURCE)
    for (i in 1 until points.size) {
      SystemClock.sleep(stepMs)
      send(down, MotionEvent.ACTION_MOVE, listOf(points[i]), tool, buttons, pressure, STYLUS_SOURCE)
    }
    val last = points.last()
    val holdUntil = SystemClock.uptimeMillis() + holdEndMs
    while (SystemClock.uptimeMillis() < holdUntil) {
      SystemClock.sleep(stepMs)
      send(down, MotionEvent.ACTION_MOVE, listOf(last), tool, buttons, pressure, STYLUS_SOURCE) // a held pen still reports
    }
    if (lift) {
      SystemClock.sleep(stepMs)
      send(down, MotionEvent.ACTION_UP, listOf(last), tool, buttons, pressure, STYLUS_SOURCE)
      penDownTime = 0
    } else {
      penDownTime = down
      penLast = last
      penTool = tool
    }
  }

  private var penDownTime = 0L
  private var penLast = PointF()
  private var penTool = MotionEvent.TOOL_TYPE_STYLUS

  /** Lifts a pen left down by `stroke(lift = false)`. */
  fun lift() {
    check(penDownTime != 0L) { "no pen is down" }
    send(penDownTime, MotionEvent.ACTION_UP, listOf(penLast), penTool, 0, 0.6f, STYLUS_SOURCE)
    penDownTime = 0
  }

  /** The pen hovering (not touching) along [points]: HOVER_ENTER, moves, and HOVER_EXIT if [exit]. */
  fun hover(points: List<PointF>, exit: Boolean = true) {
    val down = SystemClock.uptimeMillis()
    points.forEachIndexed { i, p ->
      if (i > 0) SystemClock.sleep(stepMs)
      sendGeneric(down, if (i == 0) MotionEvent.ACTION_HOVER_ENTER else MotionEvent.ACTION_HOVER_MOVE, p)
    }
    if (exit) {
      SystemClock.sleep(stepMs)
      sendGeneric(down, MotionEvent.ACTION_HOVER_EXIT, points.last())
    }
  }

  /**
   * The pen hovering along [windowPoints] (window pixels, e.g. over a toolbar cell), always through the activity like a
   * real pen's hover: HOVER_ENTER, moves, and HOVER_EXIT if [exit].
   */
  fun hoverInWindow(windowPoints: List<PointF>, exit: Boolean = true) {
    val down = SystemClock.uptimeMillis()
    windowPoints.forEachIndexed { i, p ->
      if (i > 0) SystemClock.sleep(stepMs)
      sendGeneric(down, if (i == 0) MotionEvent.ACTION_HOVER_ENTER else MotionEvent.ACTION_HOVER_MOVE, p, window = true)
    }
    if (exit) {
      SystemClock.sleep(stepMs)
      sendGeneric(down, MotionEvent.ACTION_HOVER_EXIT, windowPoints.last(), window = true)
    }
  }

  /** Where the canvas view's (0, 0) is in the window. */
  private fun viewOrigin(): PointF {
    val loc = IntArray(2)
    view().getLocationInWindow(loc)
    return PointF(loc[0].toFloat(), loc[1].toFloat())
  }

  /**
   * Fingers: each of [tracks] is one finger's path (all the same length). The fingers land one after another in the
   * first event pairs, move together, and lift in reverse order.
   */
  fun fingers(tracks: List<List<PointF>>, stepMs: Long = this.stepMs) {
    val n = tracks.size
    val steps = tracks[0].size
    require(n >= 1 && tracks.all { it.size == steps })
    val down = SystemClock.uptimeMillis()
    fun at(step: Int, count: Int) = (0 until count).map { tracks[it][step] }
    send(down, MotionEvent.ACTION_DOWN, at(0, 1), MotionEvent.TOOL_TYPE_FINGER, 0, 1f, FINGER_SOURCE)
    for (k in 1 until n) send(down, pointerAction(MotionEvent.ACTION_POINTER_DOWN, k), at(0, k + 1), MotionEvent.TOOL_TYPE_FINGER, 0, 1f, FINGER_SOURCE)
    for (s in 1 until steps) {
      SystemClock.sleep(stepMs)
      send(down, MotionEvent.ACTION_MOVE, at(s, n), MotionEvent.TOOL_TYPE_FINGER, 0, 1f, FINGER_SOURCE)
    }
    SystemClock.sleep(stepMs)
    for (k in n - 1 downTo 1) send(down, pointerAction(MotionEvent.ACTION_POINTER_UP, k), at(steps - 1, k + 1), MotionEvent.TOOL_TYPE_FINGER, 0, 1f, FINGER_SOURCE)
    send(down, MotionEvent.ACTION_UP, at(steps - 1, 1), MotionEvent.TOOL_TYPE_FINGER, 0, 1f, FINGER_SOURCE)
  }

  /** A quick tap with [count] fingers side by side around ([x], [y]) (2 = undo, 3 = redo). Over in well under 300 ms. */
  fun tap(count: Int, x: Float, y: Float) {
    val tracks = (0 until count).map { i -> listOf(PointF(x + i * 120f, y), PointF(x + i * 120f, y)) }
    fingers(tracks, stepMs = 30)
  }

  /** One finger dragging from ([x0],[y0]) to ([x1],[y1]). */
  fun drag(x0: Float, y0: Float, x1: Float, y1: Float, steps: Int = 20) = fingers(listOf(line(x0, y0, x1, y1, steps)))

  /** Two fingers spreading ([factor] > 1) or pinching around ([cx], [cy]). */
  fun pinch(cx: Float, cy: Float, startSpan: Float, factor: Float, steps: Int = 20) {
    val a = ArrayList<PointF>()
    val b = ArrayList<PointF>()
    for (i in 0..steps) {
      val half = startSpan / 2f * (1f + (factor - 1f) * i / steps)
      a += PointF(cx - half, cy)
      b += PointF(cx + half, cy)
    }
    fingers(listOf(a, b))
  }

  private fun pointerAction(action: Int, index: Int) = action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

  private fun send(down: Long, action: Int, points: List<PointF>, tool: Int, buttons: Int, pressure: Float, source: Int) {
    val now = SystemClock.uptimeMillis()
    val props = Array(points.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = tool } }
    val coords = Array(points.size) { i ->
      MotionEvent.PointerCoords().apply {
        x = points[i].x
        y = points[i].y
        this.pressure = pressure
        size = 0.02f
        touchMajor = 6f
        touchMinor = 6f
      }
    }
    val event = MotionEvent.obtain(down, now, action, points.size, props, coords, 0, buttons, 1f, 1f, DEVICE_ID, 0, source, 0)
    try {
      Qa.instrumentation.runOnMainSync {
        if (viaWindow) {
          val o = viewOrigin()
          event.offsetLocation(o.x, o.y)
          checkNotNull(activity) { "viaWindow needs the activity" }().dispatchTouchEvent(event)
        } else {
          view().dispatchTouchEvent(event)
        }
      }
    } finally {
      event.recycle()
    }
  }

  /** A hover event at [p]: canvas pixels (to the view, or through the activity with [viaWindow]), or with [window] window pixels to the activity. */
  private fun sendGeneric(down: Long, action: Int, p: PointF, window: Boolean = false) {
    val now = SystemClock.uptimeMillis()
    val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
    val coords = arrayOf(MotionEvent.PointerCoords().apply { x = p.x; y = p.y })
    val event = MotionEvent.obtain(down, now, action, 1, props, coords, 0, 0, 1f, 1f, DEVICE_ID, 0, STYLUS_SOURCE, 0)
    try {
      Qa.instrumentation.runOnMainSync {
        when {
          window -> checkNotNull(activity) { "hover in the window needs the activity" }().dispatchGenericMotionEvent(event)
          viaWindow -> {
            val o = viewOrigin()
            event.offsetLocation(o.x, o.y)
            checkNotNull(activity) { "viaWindow needs the activity" }().dispatchGenericMotionEvent(event)
          }
          else -> view().dispatchGenericMotionEvent(event)
        }
      }
    } finally {
      event.recycle()
    }
  }

  companion object {
    private const val STYLUS_SOURCE = InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN
    private const val FINGER_SOURCE = InputDevice.SOURCE_TOUCHSCREEN
    private const val DEVICE_ID = 7

    fun line(x0: Float, y0: Float, x1: Float, y1: Float, steps: Int = 24): List<PointF> =
      (0..steps).map { i -> PointF(x0 + (x1 - x0) * i / steps, y0 + (y1 - y0) * i / steps) }

    /** A short handwriting-like squiggle in a box at ([x],[y]) of size [w] x [h]. */
    fun squiggle(x: Float, y: Float, w: Float, h: Float, steps: Int = 30): List<PointF> =
      (0..steps).map { i ->
        val t = i.toFloat() / steps
        PointF(x + w * t, y + h / 2f + h / 2f * sin(t * 4 * Math.PI).toFloat())
      }

    fun circle(cx: Float, cy: Float, r: Float, steps: Int = 48, wobble: Float = 0f): List<PointF> =
      (0..steps).map { i ->
        val a = 2 * Math.PI * i / steps
        val rr = r + wobble * sin(a * 5).toFloat()
        PointF(cx + rr * cos(a).toFloat(), cy + rr * sin(a).toFloat())
      }

    /** A closed loop round a rectangle (a lasso), slightly outside it. */
    fun loopAround(left: Float, top: Float, right: Float, bottom: Float, pad: Float = 40f): List<PointF> {
      val l = left - pad
      val t = top - pad
      val r = right + pad
      val b = bottom + pad
      return line(l, t, r, t, 10) + line(r, t, r, b, 10).drop(1) + line(r, b, l, b, 10).drop(1) + line(l, b, l, t, 10).drop(1)
    }

    /** A hand-drawn rectangle: four sides with a gentle wave of [wave] px, ending where it began. */
    fun wobblyRect(left: Float, top: Float, right: Float, bottom: Float, wave: Float): List<PointF> {
      fun side(x0: Float, y0: Float, x1: Float, y1: Float): List<PointF> {
        val n = 24
        val nx = -(y1 - y0)
        val ny = x1 - x0
        val len = kotlin.math.hypot(nx, ny)
        return (0..n).map { i ->
          val t = i.toFloat() / n
          val off = wave * sin(t * Math.PI).toFloat()
          PointF(x0 + (x1 - x0) * t + nx / len * off, y0 + (y1 - y0) * t + ny / len * off)
        }
      }
      return side(left, top, right, top) + side(right, top, right, bottom).drop(1) + side(right, bottom, left, bottom).drop(1) + side(left, bottom, left, top).drop(1)
    }
  }
}
