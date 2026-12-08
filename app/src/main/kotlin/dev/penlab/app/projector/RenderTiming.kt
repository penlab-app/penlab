package dev.penlab.app.projector

import android.util.Log

/**
 * Cheap timing for Projector view and page capture, for measuring on a real tablet (also in release builds):
 *
 *     adb shell setprop log.tag.PageRenderer DEBUG     # then: adb logcat -s PageRenderer
 *     adb shell setprop log.tag.PageRenderer INFO      # off again
 *
 * Every frame adds two clock reads and a few sums; every [PERIOD_NS] the totals are logged (only when the tag is on;
 * the check is a system property read, so it is made once per period, never per frame) and start again. One instance
 * per thread: not thread-safe.
 */
internal class RenderTiming(private val label: String) {
  private val count = IntArray(SLOTS)
  private val sumNs = LongArray(SLOTS)
  private val maxNs = LongArray(SLOTS)
  private var periodStart = 0L

  /** Adds one timed piece of work of kind [slot] (0 until [SLOTS]) that took [ns]. */
  fun add(slot: Int, ns: Long) {
    count[slot]++
    sumNs[slot] += ns
    if (ns > maxNs[slot]) maxNs[slot] = ns
    val now = System.nanoTime()
    if (periodStart == 0L) periodStart = now
    if (now - periodStart >= PERIOD_NS) flush(now)
  }

  private fun flush(now: Long) {
    if (Log.isLoggable(TAG, Log.DEBUG)) {
      val seconds = (now - periodStart) / 1e9
      val text = StringBuilder(label)
      for (i in 0 until SLOTS) {
        if (count[i] == 0) continue
        text.append(String.format(java.util.Locale.ROOT, " | %s n=%d (%.1f/s) avg=%.2fms max=%.2fms",
          NAMES[i], count[i], count[i] / seconds, sumNs[i] / count[i] / 1e6, maxNs[i] / 1e6))
      }
      Log.d(TAG, text.toString())
    }
    count.fill(0)
    sumNs.fill(0)
    maxNs.fill(0)
    periodStart = now
  }

  companion object {
    const val TAG = "PageRenderer"
    const val PERIOD_NS = 2_000_000_000L
    /** Frame kinds on the render thread: how the static scene was drawn (a rebuild records it into the cache). */
    const val DIRECT = 0
    const val USE_CACHE = 1
    const val REBUILD = 2
    /** Main-thread work: one publish to every sink. */
    const val PUBLISH = 3
    /** Render thread: the part of a frame spent in unlockCanvasAndPost (handing the frame to Android's renderer). */
    const val POST = 4
    const val SLOTS = 5
    private val NAMES = arrayOf("direct", "cached", "rebuild", "publish", "post")
  }
}
