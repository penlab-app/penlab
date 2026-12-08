package dev.penlab.app.demo

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Matrix
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.InputDevice
import android.view.MotionEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.activity.ComponentActivity
import dev.penlab.app.ink.InkCanvasView

/**
 * Debug builds only: plays [DemoScripts] on the open canvas by sending it real stylus
 * MotionEvents (tool type stylus, pressure, tilt, orientation), paced by Choreographer at the
 * display's rate with every pen sample in between batched as history, the way Android delivers
 * a real S Pen. `adb shell input` cannot do this (about 110 ms per command, straight segments).
 *
 * Driven over adb (see tools/demos/README.md):
 *
 *     adb shell am start -n <pkg>/dev.penlab.app.MainActivity --ez demo_canvas true
 *     adb shell am broadcast -p <pkg> -a dev.penlab.app.debug.DEMO --es script pens
 *     adb shell am broadcast -p <pkg> -a dev.penlab.app.debug.DEMO --ei hover_x 60 --ei hover_y 400 --ei hover_ms 1500
 *
 * Events enter through [Activity.dispatchTouchEvent] / [Activity.dispatchGenericMotionEvent]
 * in window coordinates, so they take the same path as real input (Compose, the hover-demo
 * tracker, the canvas). The release build has a no-op twin of [DemoHooks] and none of this code.
 */
internal class DemoPlayer(private val activity: Activity, private val canvasOf: () -> InkCanvasView?) {
  private var running = false

  /**
   * Plays script [name]. [slow] > 1 plays it that many times slower, event times included (the
   * recording is sped up again by make_clip.py --speed): a slow emulator then still yields
   * smooth clips. Effects on their own clocks (laser fade, snapping) then look faster.
   */
  fun play(name: String, slow: Float = 1f) {
    val script = DemoScripts.all[name]
    val canvas = canvasOf()
    if (script == null || canvas == null) {
      Log.w(TAG, "penlab-demo-player: no script '$name' or no open canvas (names: ${DemoScripts.all.keys})")
      return
    }
    if (running) {
      Log.w(TAG, "busy")
      return
    }
    running = true
    Run(canvas, script, slow.coerceIn(1f, 8f)).start()
  }

  /** Holds a stylus over window point ([x], [y]) for [ms], then lifts it out of range (the hover-demo card). */
  fun hover(x: Float, y: Float, ms: Long, exit: Boolean) {
    val start = SystemClock.uptimeMillis()
    sendHover(MotionEvent.ACTION_HOVER_ENTER, start, x, y)
    val choreographer = Choreographer.getInstance()
    choreographer.postFrameCallback(object : Choreographer.FrameCallback {
      override fun doFrame(frameTimeNanos: Long) {
        val now = SystemClock.uptimeMillis()
        val wobble = (now - start) / 120f
        if (now - start < ms) {
          sendHover(MotionEvent.ACTION_HOVER_MOVE, now, x + kotlin.math.sin(wobble) * 1.5f, y + kotlin.math.cos(wobble) * 1.5f)
          choreographer.postFrameCallback(this)
        } else {
          if (exit) sendHover(MotionEvent.ACTION_HOVER_EXIT, now, x, y)
          Log.i(TAG, "HOVER_DONE")
        }
      }
    })
  }

  private fun sendHover(action: Int, time: Long, x: Float, y: Float) {
    val e = obtain(time, time, action, x, y, 0f, 0.6f, -0.75f)
    activity.dispatchGenericMotionEvent(e)
    e.recycle()
  }

  /** One script run: a small state machine advanced once per frame. */
  private inner class Run(private val canvas: InkCanvasView, private val script: DemoScript, private val slow: Float) : Choreographer.FrameCallback {
    private val steps = ArrayDeque<DemoStep>()
    private var stepStart = 0L
    private var started = false
    private var stageX = 0f
    private var stageY = 0f
    private var laserWanted = false
    private var selection: RectF? = null
    private val previousSelectionListener = canvas.onSelectionChanged
    private val previousEraser = canvas.eraserRadiusDp to canvas.partialErase

    // The stroke being sent: index into the current Draw step, next sample, its down time.
    private var draw: List<PenStroke> = emptyList()
    private var strokeIndex = 0
    private var sampleIndex = 0
    private var downTime = 0L

    fun start() {
      canvas.onSelectionChanged = { r ->
        selection = r?.let(::RectF)
        previousSelectionListener(r)
      }
      canvas.rulerVisible = script.stageFollowsRuler // a ruler clip leaves it up (see DemoScripts.ruler)
      // After the ruler (if any) has settled where the canvas puts it: the stage is measured from it.
      if (script.stageFollowsRuler) canvas.postDelayed({ begin() }, 400) else canvas.post { begin() }
    }

    private fun begin() {
      val loc = IntArray(2)
      canvas.getLocationInWindow(loc)
      val centreY = if (script.stageFollowsRuler) rulerCentreY() ?: (canvas.height / 2f) else canvas.height / 2f
      stageX = loc[0] + canvas.width / 2f - DemoScripts.STAGE_W / 2f
      stageY = loc[1] + centreY - DemoScripts.STAGE_H / 2f
      val screen = IntArray(2)
      canvas.getLocationOnScreen(screen)
      val sx = stageX - loc[0] + screen[0]
      val sy = stageY - loc[1] + screen[1]
      // tools/demos/record.sh reads this line to crop the recording to the stage.
      Log.i(TAG, "STAGE ${script.name} ${sx.toInt()} ${sy.toInt()} ${DemoScripts.STAGE_W.toInt()} ${DemoScripts.STAGE_H.toInt()}")
      // A pen tap first: an open panel, menu or wheel closes on any press (without drawing), and
      // would otherwise swallow the script's first stroke. If nothing was open, the dot it leaves
      // goes with the clear below.
      val tap = PenSample(0.0, 12f, 12f, 0.4f, 0.6f, -0.7f)
      stepStart = SystemClock.uptimeMillis()
      downTime = stepStart
      dispatch(MotionEvent.ACTION_DOWN, listOf(tap), 0.0)
      dispatch(MotionEvent.ACTION_UP, listOf(tap.copy(t = 30.0)), 0.0)
      canvas.postDelayed({
        clearPage()
        steps.clear()
        steps += DemoStep.Wait(LEAD_MS)
        steps += script.steps
        steps += DemoStep.Wait(1) // marks the end of the script: the page is cleared here
        Choreographer.getInstance().postFrameCallback(this)
      }, 120)
    }

    override fun doFrame(frameTimeNanos: Long) {
      val now = SystemClock.uptimeMillis()
      if (laserWanted && !canvas.laserActive) {
        Log.w(TAG, "laser was switched off by the screen; switching it back on")
        canvas.laserActive = true
      }
      while (true) {
        val step = steps.firstOrNull() ?: return finish()
        if (!started) {
          started = true
          stepStart = now
          enter(step)
        }
        if (!advance(step, now)) break
        steps.removeFirst()
        started = false
        if (steps.isEmpty()) {
          // The script has ended: the page goes blank, then a blank tail for the recording.
          clearPage()
          canvas.postDelayed({ finish() }, (TAIL_MS * slow).toLong())
          return
        }
      }
      Choreographer.getInstance().postFrameCallback(this)
    }

    private fun enter(step: DemoStep) {
      when (step) {
        is DemoStep.UseTool -> {
          canvas.tool = step.tool
          // The screen sets these from the eraser tool (sendToolsToCanvas); canvas.tool alone does not.
          if (step.tool.isEraser) {
            canvas.eraserRadiusDp = step.tool.sizeDp
            canvas.partialErase = step.tool.partialErase
          }
        }
        is DemoStep.Laser -> {
          laserWanted = step.on
          canvas.laserActive = step.on
        }
        is DemoStep.Ruler -> canvas.rulerVisible = step.visible
        is DemoStep.Draw -> startDraw(step.strokes)
        is DemoStep.Dynamic -> startDraw(step.build(context()))
        is DemoStep.Wait -> Unit
      }
    }

    /** True when [step] is done. */
    private fun advance(step: DemoStep, now: Long): Boolean =
      when (step) {
        is DemoStep.Wait -> now - stepStart >= step.ms * slow
        is DemoStep.Draw, is DemoStep.Dynamic -> sendDue(now)
        else -> true
      }

    private fun startDraw(strokes: List<PenStroke>) {
      draw = strokes
      strokeIndex = 0
      sampleIndex = 0
    }

    /** Sends every sample that is due by [now]; true when the whole Draw step has been sent. */
    private fun sendDue(now: Long): Boolean {
      val elapsed = (now - stepStart).toDouble() / slow
      val first = draw.firstOrNull()?.start ?: 0.0
      while (strokeIndex < draw.size) {
        val stroke = draw[strokeIndex]
        val samples = stroke.samples
        if (sampleIndex == 0) {
          if (samples.first().t - (draw.first().start) > elapsed) return false
          val s = samples.first()
          downTime = eventTime(s.t, first)
          dispatch(MotionEvent.ACTION_DOWN, listOf(s), first)
          sampleIndex = 1
        }
        val due = ArrayList<PenSample>()
        while (sampleIndex < samples.size && samples[sampleIndex].t - draw.first().start <= elapsed) {
          due += samples[sampleIndex++]
        }
        if (due.isNotEmpty()) dispatch(MotionEvent.ACTION_MOVE, due, first)
        if (sampleIndex < samples.size) return false
        dispatch(MotionEvent.ACTION_UP, listOf(samples.last()), first)
        strokeIndex++
        sampleIndex = 0
      }
      return true
    }

    /** Uptime of a sample at script time [t] in a Draw step whose first sample is at [first]. */
    private fun eventTime(t: Double, first: Double) = (stepStart + (t - first) * slow).toLong()

    private fun dispatch(action: Int, samples: List<PenSample>, first: Double) {
      val s0 = samples.first()
      val e = obtain(downTime, eventTime(s0.t, first), action, stageX + s0.x, stageY + s0.y, s0.pressure, s0.tilt, s0.orientation)
      for (i in 1 until samples.size) {
        val s = samples[i]
        e.addBatch(eventTime(s.t, first), arrayOf(coords(stageX + s.x, stageY + s.y, s.pressure, s.tilt, s.orientation)), 0)
      }
      activity.dispatchTouchEvent(e)
      e.recycle()
    }

    private fun context(): DemoContext {
      val loc = IntArray(2)
      canvas.getLocationInWindow(loc)
      // The reported rect includes the handles' radius; the handles sit on the box itself.
      val r = canvas.resources.displayMetrics.density * HANDLE_RADIUS_DP
      val box = selection?.let { Box(loc[0] + it.left + r - stageX, loc[1] + it.top + r - stageY, loc[0] + it.right - r - stageX, loc[1] + it.bottom - r - stageY) }
      val edge = rulerTopEdgeY()?.let { loc[1] + it - stageY }
      return DemoContext(box, edge)
    }

    private fun clearPage() {
      canvas.clearSelection()
      canvas.laserActive = false
      laserWanted = false
      canvas.clear()
    }

    private fun finish() {
      canvas.onSelectionChanged = previousSelectionListener
      canvas.eraserRadiusDp = previousEraser.first
      canvas.partialErase = previousEraser.second
      canvas.tool = DemoScripts.pen
      running = false
      Log.i(TAG, "DONE ${script.name}")
    }

    // ---- The ruler's place (private in the canvas; read by reflection, debug builds only) ----

    private fun rulerGeometry(): Triple<Float, Float, Float>? = runCatching {
      val ruler = InkCanvasView::class.java.getDeclaredField("ruler").apply { isAccessible = true }.get(canvas) as? dev.penlab.app.ink.Ruler ?: return null
      Triple(ruler.cx, ruler.cy, ruler.widthMm * ruler.unitsPerMm / 2f)
    }.getOrNull()

    private fun pageToScreen(): Matrix? = runCatching {
      InkCanvasView::class.java.getDeclaredField("pageToScreen").apply { isAccessible = true }.get(canvas) as Matrix
    }.getOrNull()

    private fun rulerCentreY(): Float? {
      val (cx, cy, _) = rulerGeometry() ?: return null
      val p = floatArrayOf(cx, cy)
      pageToScreen()?.mapPoints(p) ?: return null
      return p[1]
    }

    private fun rulerTopEdgeY(): Float? {
      val (cx, cy, half) = rulerGeometry() ?: return null
      val p = floatArrayOf(cx, cy - half)
      pageToScreen()?.mapPoints(p) ?: return null
      return p[1]
    }
  }

  companion object {
    const val TAG = "PenLabDemo"
    const val ACTION = "dev.penlab.app.debug.DEMO"

    /** Blank page before and after each script, so the recording can be trimmed by looking at it. */
    const val LEAD_MS = 1200L
    const val TAIL_MS = 1200L

    /** InkCanvasView.HANDLE_RADIUS_DP (private there): the reported selection rect is inflated by it. */
    private const val HANDLE_RADIUS_DP = 7f

    private fun coords(x: Float, y: Float, pressure: Float, tilt: Float, orientation: Float) =
      MotionEvent.PointerCoords().apply {
        this.x = x
        this.y = y
        this.pressure = pressure
        this.size = 0.01f
        this.orientation = orientation
        setAxisValue(MotionEvent.AXIS_TILT, tilt)
      }

    private fun obtain(down: Long, time: Long, action: Int, x: Float, y: Float, pressure: Float, tilt: Float, orientation: Float): MotionEvent {
      val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
      return MotionEvent.obtain(
        down, time, action, 1, props, arrayOf(coords(x, y, pressure, tilt, orientation)),
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN, 0,
      )
    }
  }
}

/**
 * Debug builds: the demo player's entry points. The release twin (src/release) has the same
 * members doing nothing, so MainActivity calls them unconditionally.
 */
object DemoHooks {
  const val AVAILABLE = true

  /** `--ez demo_canvas true`: open a blank, never-saved canvas instead of the library. */
  fun opensDemoCanvas(intent: Intent): Boolean = intent.getBooleanExtra("demo_canvas", false)

  /** Listens for the demo broadcast while [activity] lives. */
  fun attach(activity: ComponentActivity, canvas: () -> InkCanvasView?) {
    val player = DemoPlayer(activity, canvas)
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        val hoverMs = intent.getIntExtra("hover_ms", 0)
        when {
          hoverMs > 0 -> player.hover(intent.getIntExtra("hover_x", 0).toFloat(), intent.getIntExtra("hover_y", 0).toFloat(), hoverMs.toLong(), intent.getBooleanExtra("hover_exit", true))
          else -> player.play(intent.getStringExtra("script").orEmpty(), intent.getFloatExtra("slow", 1f))
        }
      }
    }
    activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
      override fun onCreate(owner: LifecycleOwner) {
        ContextCompat.registerReceiver(activity, receiver, IntentFilter(DemoPlayer.ACTION), ContextCompat.RECEIVER_EXPORTED)
      }

      override fun onDestroy(owner: LifecycleOwner) {
        activity.unregisterReceiver(receiver)
      }
    })
  }
}
