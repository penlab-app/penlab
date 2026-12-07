package dev.penlab.app.ink

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Diagnostic for the "short strokes lose their start" report: one log line per pen stroke saying
 * how it began, so a stroke that looked cut can be matched to what Android delivered.
 *
 * Off unless the app is a debug build or it is switched on for a release build with
 * `adb shell setprop log.tag.PenStart DEBUG` (and off again with `... PenStart INFO`). Read it with
 * `adb logcat -s PenStart`. When it is off, every hook returns at its first line; when it is on,
 * the only work per pen sample is a few float operations, and strings are built once per stroke.
 *
 * Removable: delete this file and the `penStartLog` calls in [InkCanvasView].
 */
internal class PenStartLog(context: Context) {
  private val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
  private val pxPerMm = context.resources.displayMetrics.xdpi / 25.4f

  /** Decided once per pen-down, so `setprop` takes effect from the next stroke. */
  private var on = false

  // The last two hover samples before the pen touched (screen px, uptime ms).
  private var hoverX = 0f
  private var hoverY = 0f
  private var hoverT = 0L
  private var prevHoverX = 0f
  private var prevHoverY = 0f
  private var prevHoverT = 0L

  // The current pen gesture.
  private var downX = 0f
  private var downY = 0f
  private var downT = 0L
  private var downLine = ""
  private var moves = 0
  private var firstMoveLine = "none"
  private var lastX = 0f
  private var lastY = 0f
  private var pathPx = 0f
  private var foreign = 0

  /** Every pen hover event: remembers where the pen was just before it touched. */
  fun hover(event: MotionEvent) {
    prevHoverX = hoverX
    prevHoverY = hoverY
    prevHoverT = hoverT
    hoverX = event.x
    hoverY = event.y
    hoverT = event.eventTime
  }

  /** The pen touched; [route] is what the canvas does with this gesture (stroke, erase, lasso, ...). */
  fun down(event: MotionEvent, index: Int, route: String) {
    on = debuggable || Log.isLoggable(TAG, Log.DEBUG)
    if (!on) return
    downX = event.getX(index)
    downY = event.getY(index)
    downT = event.eventTime
    lastX = downX
    lastY = downY
    pathPx = 0f
    moves = 0
    foreign = 0
    firstMoveLine = "none"
    val hoverGap = downT - hoverT
    val hoverDist = hypot(downX - hoverX, downY - hoverY) / pxPerMm
    val hoverDt = (hoverT - prevHoverT).coerceAtLeast(1L)
    val hoverSpeed = hypot(hoverX - prevHoverX, hoverY - prevHoverY) / pxPerMm / hoverDt * 1000f
    downLine =
      "route=$route action=${MotionEvent.actionToString(event.actionMasked)} device=${event.deviceId} pointers=${event.pointerCount} " +
        "p=${fmt(event.getPressure(index))} buttons=${event.buttonState} " +
        "lastHover=${hoverGap}ms/${fmt(hoverDist)}mm hoverSpeed=${fmt(hoverSpeed)}mm/s"
  }

  /** A pen move of the current gesture ([index] is the pen's pointer). */
  fun move(event: MotionEvent, index: Int) {
    if (!on) return
    if (moves == 0) {
      val firstX = if (event.historySize > 0) event.getHistoricalX(index, 0) else event.getX(index)
      val firstY = if (event.historySize > 0) event.getHistoricalY(index, 0) else event.getY(index)
      val firstT = if (event.historySize > 0) event.getHistoricalEventTime(0) else event.eventTime
      firstMoveLine =
        "dt=${firstT - downT}ms history=${event.historySize} jump=${fmt(hypot(firstX - downX, firstY - downY) / pxPerMm)}mm " +
          "p=${fmt(if (event.historySize > 0) event.getHistoricalPressure(index, 0) else event.getPressure(index))}"
    }
    moves++
    for (h in 0 until event.historySize) step(event.getHistoricalX(index, h), event.getHistoricalY(index, h))
    step(event.getX(index), event.getY(index))
  }

  private fun step(x: Float, y: Float) {
    pathPx += hypot(x - lastX, y - lastY)
    lastX = x
    lastY = y
  }

  /** An event of another device or finger that carries the pen's pointer id while the pen is down. */
  fun foreignPointer() {
    if (on) foreign++
  }

  /**
   * A pen move arrived with no stroke in progress, so the stroke starts here: whatever the pen
   * drew since it touched is not in it.
   */
  fun startedLate(event: MotionEvent) {
    if (!on) return
    Log.w(TAG, "stroke STARTED ON A MOVE ${event.eventTime - downT}ms after the pen touched: its start is missing | $downLine")
  }

  /**
   * The pen lifted, or Android cancelled the gesture ([cancelled]: whatever the pen drew is
   * dropped). [snapped] = the stroke became a shape or the paste menu took the gesture.
   */
  fun end(event: MotionEvent, cancelled: Boolean, snapped: Boolean) {
    if (!on) return
    on = false
    val how = if (cancelled) "CANCEL (stroke dropped)" else "up"
    val detail = "snapped=$snapped"
    val dx = lastX - downX
    val dy = lastY - downY
    val shape = if (abs(dy) > 2 * abs(dx)) (if (dy > 0) "down" else "up") else if (abs(dx) > 2 * abs(dy)) "sideways" else "diagonal"
    val line =
      "$how after ${event.eventTime - downT}ms moves=$moves path=${fmt(pathPx / pxPerMm)}mm span=${fmt(hypot(dx, dy) / pxPerMm)}mm $shape " +
        "$detail foreign=$foreign | $downLine | firstMove $firstMoveLine"
    if (cancelled) Log.w(TAG, line) else Log.d(TAG, line)
  }

  private fun fmt(v: Float) = "%.2f".format(v)

  companion object {
    const val TAG = "PenStart"
  }
}
