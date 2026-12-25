package dev.penlab.sdk

/**
 * Decides when a running page capture counts as lost ([PenLabPageCaptureClient.onLost]). Without it a recorder goes on repeating the
 * last picture for the rest of a lecture. Each loss is reported once, and nothing is reported after a stop.
 *
 * Pure logic, so it is unit-tested; the client calls it under its lock.
 */
internal class CaptureWatch {
  private var running = false
  /** Counts the interruptions, so that an old timer cannot end a capture that PenLab has taken up again. */
  private var interruption = 0
  private var interrupted = false

  fun started() {
    running = true
    interrupted = false
  }

  fun stopped() {
    running = false
  }

  /** PenLab's process went away; ask [timedOut] with the returned number after [PATIENCE_MS]. */
  fun disconnected(): Int {
    interrupted = true
    return ++interruption
  }

  /** True if PenLab has not come back since [number], and the capture is therefore lost. */
  fun timedOut(number: Int): Boolean = interrupted && number == interruption && lost()

  /** PenLab ended the capture or can never come back on this connection. True if a capture was running. */
  fun lost(): Boolean = running.also { running = false }

  companion object {
    const val PATIENCE_MS = 5_000L
  }
}
