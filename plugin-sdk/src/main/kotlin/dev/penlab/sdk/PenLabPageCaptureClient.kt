package dev.penlab.sdk

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Asks PenLab to draw only the page into a Surface of yours (see `docs/plugins/bridge.md`, "Recording the page"). A screen
 * recorder hands over its encoder's input Surface instead of a MediaProjection virtual display: the video then shows the
 * page without PenLab's toolbars, other apps or notifications, and Android's screen-capture dialog is not needed.
 *
 * PenLab only draws for a plugin that is switched on and declares a `pageCapture` capability in its manifest.
 *
 * ```
 * // In an activity, before deciding how to record (answers on the main thread):
 * PenLabPageCaptureClient.probe(this, "dev.example.recorder", 1500) { code ->
 *   if (code == PenLabBridge.PAGE_CAPTURE_OK) startPageRecording() else startScreenRecording()
 * }
 *
 * // In the recording service, off the main thread:
 * val capture = PenLabPageCaptureClient(applicationContext, "dev.example.recorder")
 * if (!capture.connect(2000)) fallBack()
 * val code = capture.start(encoderInputSurface, width, height)
 * ...
 * capture.release()   // stops drawing and unbinds
 * ```
 *
 * The client stays bound from [connect] to [release]. If PenLab's process restarts meanwhile, the capture is started again
 * on the same Surface once PenLab is back. [onLost] is called when it refuses, is not back within a few seconds, was updated, or
 * ended the capture itself (your plugin was switched off). With no PenLab, or a PenLab older
 * than page capture, [connect] returns false and [probe] answers [PenLabBridge.PAGE_CAPTURE_UNAVAILABLE].
 */
class PenLabPageCaptureClient(private val context: Context, private val pluginId: String) {
  private val lock = Object()
  private val watch = CaptureWatch() // guarded by [lock]
  private val main = Handler(Looper.getMainLooper())

  /** Sent with every call: PenLab watches it, lets go of the Surface when this process dies, and says on it when it ends the capture. */
  private val owner =
    object : IPenLabCaptureOwner.Stub() {
      override fun ended(code: Int) = lost(code) { watch.lost() }
    }
  /**
   * Held around every start and stop sent to PenLab (never while waiting for [lock]'s callbacks on the main thread), so a
   * restart after PenLab came back cannot reach PenLab after a [stop]: whichever goes second sees what the first did.
   */
  private val sendLock = Object()
  private var host: IPenLabPageCapture? = null
  private var connection: ServiceConnection? = null
  private var connected = CountDownLatch(1)
  /** What [start] sent, kept so the capture can be started again after PenLab restarts. */
  private var active: Triple<Surface, Int, Int>? = null

  /**
   * Called once (on a background thread) when a capture that was running is no longer drawn, so the Surface gets no new pictures:
   * PenLab ended it (your plugin was switched off), did not come back within a few seconds after its process died, was updated, or
   * came back and refused (its screen is not open, say). The code is one of `PAGE_CAPTURE_*`. End the recording and say why.
   */
  @Volatile var onLost: ((code: Int) -> Unit)? = null

  /** True while a new enough PenLab is connected. */
  val isConnected: Boolean get() = synchronized(lock) { host?.asBinder()?.isBinderAlive == true }

  /**
   * Binds PenLab's page capture service and waits up to [timeoutMs] for it. Returns true if a PenLab that speaks page
   * capture is connected. Blocks: never call it on the main thread (the connection is delivered there).
   */
  fun connect(timeoutMs: Long): Boolean {
    check(Looper.myLooper() != Looper.getMainLooper()) { "connect() waits for the main thread; call it from a worker" }
    val latch =
      synchronized(lock) {
        if (connection == null) {
          connected = CountDownLatch(1)
          if (!bind()) return false
        }
        connected
      }
    latch.await(timeoutMs, TimeUnit.MILLISECONDS)
    return isConnected
  }

  /** Whether [start] would be allowed now (a `PAGE_CAPTURE_*` code); [PenLabBridge.PAGE_CAPTURE_UNAVAILABLE] when not connected. */
  fun check(): Int {
    val h = synchronized(lock) { host } ?: return PenLabBridge.PAGE_CAPTURE_UNAVAILABLE
    return try { h.check(pluginId) } catch (e: Exception) { PenLabBridge.PAGE_CAPTURE_UNAVAILABLE }
  }

  /**
   * Asks PenLab to draw the page into [surface] ([width] x [height] pixels, its buffer size). Returns
   * [PenLabBridge.PAGE_CAPTURE_OK] or the reason it refused. Call [connect] first. A blocking binder call (short).
   */
  fun start(surface: Surface, width: Int, height: Int): Int {
    synchronized(sendLock) {
      val h = synchronized(lock) { host } ?: return PenLabBridge.PAGE_CAPTURE_UNAVAILABLE
      val code = send(h, surface, width, height)
      synchronized(lock) {
        active = if (code == PenLabBridge.PAGE_CAPTURE_OK) Triple(surface, width, height) else null
        if (active != null) watch.started() else watch.stopped()
      }
      return code
    }
  }

  /** Asks PenLab to stop drawing; returns once it no longer draws into the Surface (or PenLab is gone). */
  fun stop() {
    // Cleared first, outside sendLock: a restart waiting to send sees it and does not start again.
    synchronized(lock) { active = null; watch.stopped() }
    synchronized(sendLock) {
      // Again under sendLock: a start() that was sending meanwhile has set it after the first clear.
      val h = synchronized(lock) { active = null; watch.stopped(); host } ?: return
      runCatching { h.stop(pluginId, owner) }
    }
  }

  /** [stop], then lets go of PenLab. The client can be connected again afterwards. */
  fun release() {
    stop()
    synchronized(lock) {
      connection?.let { runCatching { context.unbindService(it) } }
      connection = null
      host = null
      connected.countDown()
    }
  }

  private fun send(h: IPenLabPageCapture, surface: Surface, width: Int, height: Int): Int {
    val args = Bundle().apply {
      putParcelable(PenLabBridge.PAGE_CAPTURE_SURFACE, surface)
      putInt(PenLabBridge.PAGE_CAPTURE_WIDTH, width)
      putInt(PenLabBridge.PAGE_CAPTURE_HEIGHT, height)
    }
    return try { h.start(pluginId, args, owner) } catch (e: Exception) { PenLabBridge.PAGE_CAPTURE_UNAVAILABLE }
  }

  /** Tells [onLost], on a thread of its own, if [really] (asked under [lock]) says that a running capture was lost. */
  private fun lost(code: Int, really: () -> Boolean) {
    synchronized(lock) {
      if (!really()) return
      active = null
    }
    Thread({ onLost?.invoke(code) }, "penlab-page-capture-lost").start()
  }

  /** Called with [lock] held. */
  private fun bind(): Boolean {
    val c =
      object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
          // apiVersion is a binder call: not on the main thread, and not under the lock.
          Thread({
            val h = IPenLabPageCapture.Stub.asInterface(service)
            val version = runCatching { h.apiVersion() }.getOrDefault(0)
            val hasRestart =
              synchronized(lock) {
                if (connection !== this) return@Thread // released meanwhile
                host = if (version >= PenLabBridge.PAGE_CAPTURE_API_VERSION) h else null
                connected.countDown()
                host != null && active != null
              }
            // PenLab came back after its process died while capturing: draw into the same Surface again. What to restart is
            // read again under sendLock: a stop() since then has cleared it, and its own stop is sent after this, not before.
            if (hasRestart) {
              val refusal =
                synchronized(sendLock) {
                  val restart = synchronized(lock) { active?.takeIf { host === h } } ?: return@Thread
                  val code = send(h, restart.first, restart.second, restart.third)
                  if (code == PenLabBridge.PAGE_CAPTURE_OK) {
                    synchronized(lock) { if (active === restart) watch.started() }
                    return@Thread
                  }
                  code
                }
              lost(refusal) { watch.lost() }
            }
          }, "penlab-page-capture").start()
        }

        override fun onServiceDisconnected(name: ComponentName) {
          // PenLab's process died. Android reconnects by itself while we stay bound; onServiceConnected starts again.
          val number = synchronized(lock) { host = null; watch.disconnected() }
          main.postDelayed({ lost(PenLabBridge.PAGE_CAPTURE_UNAVAILABLE) { watch.timedOut(number) } }, CaptureWatch.PATIENCE_MS)
        }

        /** PenLab was updated: this connection never comes back. */
        override fun onBindingDied(name: ComponentName) {
          synchronized(lock) { host = null }
          lost(PenLabBridge.PAGE_CAPTURE_UNAVAILABLE) { watch.lost() }
        }
      }
    val bound =
      try {
        context.bindService(serviceIntent(), c, Context.BIND_AUTO_CREATE)
      } catch (e: SecurityException) {
        false
      }
    if (bound) {
      connection = c
    } else {
      runCatching { context.unbindService(c) } // Android wants a failed binding released too
    }
    return bound
  }

  companion object {
    private fun serviceIntent() = Intent().setComponent(ComponentName(PenLabBridge.HOST_PACKAGE, PenLabBridge.HOST_PAGE_CAPTURE_SERVICE))

    /**
     * Asks PenLab whether [pluginId] may capture the page now, without starting anything: binds, asks
     * [IPenLabPageCapture.check], lets go. [answer] runs once on the main thread, within about [timeoutMs], with a
     * `PAGE_CAPTURE_*` code ([PenLabBridge.PAGE_CAPTURE_UNAVAILABLE] for no PenLab, an older one, or no answer in time).
     * Call it from the main thread, for example from the activity that decides how to record.
     */
    fun probe(context: Context, pluginId: String, timeoutMs: Long, answer: (Int) -> Unit) {
      val main = Handler(Looper.getMainLooper())
      val app = context.applicationContext
      val done = AtomicBoolean(false)
      var connection: ServiceConnection? = null
      fun finish(code: Int) {
        if (!done.compareAndSet(false, true)) return
        main.post {
          connection?.let { runCatching { app.unbindService(it) } }
          answer(code)
        }
      }
      val c =
        object : ServiceConnection {
          override fun onServiceConnected(name: ComponentName, service: IBinder) {
            Thread({
              val h = IPenLabPageCapture.Stub.asInterface(service)
              val code =
                try {
                  if (h.apiVersion() >= PenLabBridge.PAGE_CAPTURE_API_VERSION) h.check(pluginId) else PenLabBridge.PAGE_CAPTURE_UNAVAILABLE
                } catch (e: Exception) {
                  PenLabBridge.PAGE_CAPTURE_UNAVAILABLE
                }
              finish(code)
            }, "penlab-page-capture-probe").start()
          }

          override fun onServiceDisconnected(name: ComponentName) = finish(PenLabBridge.PAGE_CAPTURE_UNAVAILABLE)
        }
      val bound = try { app.bindService(serviceIntent(), c, Context.BIND_AUTO_CREATE) } catch (e: SecurityException) { false }
      if (!bound) {
        runCatching { app.unbindService(c) }
        main.post { if (done.compareAndSet(false, true)) answer(PenLabBridge.PAGE_CAPTURE_UNAVAILABLE) }
        return
      }
      connection = c
      main.postDelayed({ finish(PenLabBridge.PAGE_CAPTURE_UNAVAILABLE) }, timeoutMs)
    }

    /** A short reason for the user for a refusal code (for a toast when falling back to whole-screen recording). */
    fun describe(code: Int): String =
      when (code) {
        PenLabBridge.PAGE_CAPTURE_OK -> "PenLab draws the page."
        PenLabBridge.PAGE_CAPTURE_NOT_A_PLUGIN -> "PenLab doesn't list this app as a plugin."
        PenLabBridge.PAGE_CAPTURE_SWITCHED_OFF -> "This plugin is switched off in PenLab's Settings › Plugins."
        PenLabBridge.PAGE_CAPTURE_NOT_DECLARED -> "This plugin doesn't ask PenLab for page recording."
        PenLabBridge.PAGE_CAPTURE_BUSY -> "Another app is recording PenLab's page."
        PenLabBridge.PAGE_CAPTURE_BAD_REQUEST -> "PenLab couldn't use the video size."
        PenLabBridge.PAGE_CAPTURE_NO_SCREEN -> "PenLab isn't open."
        else -> "This PenLab can't record only the page."
      }
  }
}
