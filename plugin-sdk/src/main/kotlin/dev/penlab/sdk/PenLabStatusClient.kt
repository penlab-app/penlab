package dev.penlab.sdk

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder

/**
 * Shows a plugin's ongoing state as a chip in PenLab's top bar ([PluginStatus], see `docs/plugins/bridge.md`, "Showing an
 * ongoing state"). Call [show] whenever the state changes and [clear] when it is over:
 *
 * ```
 * val status = PenLabStatusClient(applicationContext, "dev.example.recorder")   // your manifest id
 * status.show(PluginStatus("Recording", elapsedMs = 0, atElapsedRealtimeMs = SystemClock.elapsedRealtime(),
 *   actions = listOf(StatusAction("stop", "Stop", PluginStatus.ICON_STOP))))
 * ...
 * status.clear()
 * ```
 *
 * [show] binds PenLab's status service the first time and stays bound until [clear]; the last status is sent again whenever
 * the connection comes back (PenLab restarted), so a plugin never has to track PenLab's process. Without PenLab, or with a
 * PenLab older than the status service, every call quietly does nothing. Calls never block: they are oneway binder calls,
 * safe on the main thread. If your process dies, PenLab clears the chip by itself.
 *
 * Use one client for one ongoing state, from any thread.
 */
class PenLabStatusClient(private val context: Context, private val pluginId: String) {
  /** Sent with every call: PenLab watches it to clear the chip when this process dies. */
  private val owner = Binder()
  private var host: IPenLabStatusHost? = null
  private var connection: ServiceConnection? = null
  private var last: PluginStatus? = null

  /** True while PenLab's status service is connected (and new enough). */
  @get:Synchronized
  val isConnected: Boolean get() = host?.asBinder()?.isBinderAlive == true

  /** Shows [status] (replacing the previous one). Binds PenLab first if needed; the status is sent once connected. */
  @Synchronized
  fun show(status: PluginStatus) {
    last = status
    if (connection == null) bind() else send(status)
  }

  /** Takes the chip down and lets go of PenLab. */
  @Synchronized
  fun clear() {
    last = null
    host?.let { h -> runCatching { h.clearStatus(pluginId, owner) } }
    connection?.let { runCatching { context.unbindService(it) } }
    connection = null
    host = null
  }

  private fun bind() {
    val c =
      object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
          val h = IPenLabStatusHost.Stub.asInterface(service)
          // A version this SDK does not know (or a call that fails) means: do not use it.
          val version = runCatching { h.apiVersion() }.getOrDefault(0)
          synchronized(this@PenLabStatusClient) {
            if (connection !== this) return // cleared meanwhile
            host = if (version >= PenLabBridge.STATUS_API_VERSION) h else null
            last?.let(::send)
          }
        }

        override fun onServiceDisconnected(name: ComponentName) {
          // PenLab's process died; Android reconnects by itself while we stay bound, and onServiceConnected re-sends.
          synchronized(this@PenLabStatusClient) { host = null }
        }
      }
    val bound =
      try {
        context.bindService(Intent().setComponent(ComponentName(PenLabBridge.HOST_PACKAGE, PenLabBridge.HOST_STATUS_SERVICE)), c, Context.BIND_AUTO_CREATE)
      } catch (e: SecurityException) {
        false
      }
    if (bound) {
      connection = c
    } else {
      // Not installed, or an older PenLab without the service. Android wants the failed binding released too.
      runCatching { context.unbindService(c) }
    }
  }

  private fun send(status: PluginStatus) {
    val h = host ?: return
    try {
      h.setStatus(pluginId, status.toJson(), owner)
    } catch (e: Exception) {
      host = null // PenLab died between the check and the call; the reconnect sends it again
    }
  }
}
