package dev.penlab.app.plugins.host

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import dev.penlab.sdk.IPenLabStatusHost
import dev.penlab.sdk.PenLabBridge
import dev.penlab.sdk.PluginStatus

/**
 * The process-wide plugin statuses (the top-bar chips): written by [PluginStatusService] on binder threads, read by the
 * screen. Process-wide rather than the activity's because a plugin may report before PenLab's screen exists (a recording
 * started from a quick-settings tile) and the screen can be recreated while a status is up.
 */
object PluginStatusHost {
  private val store = PluginStatusStore<IBinder>()
  private val watchers = HashMap<IBinder, IBinder.DeathRecipient>()

  /**
   * Called (on a binder thread) after any change; the screen posts to the main thread and reads [visible]. The plugin id
   * is given for a new status (the screen skips the redraw when that plugin is not on), null when statuses went away.
   */
  @Volatile var listener: ((pluginId: String?) -> Unit)? = null

  /** The statuses to show for the plugins hosted now. */
  @Synchronized
  fun visible(hosted: List<HostedPlugin>): List<ShownStatus> = store.visible(hosted)

  /** Sets a status for the caller; false if refused (too many). Watches [owner] so the status goes when its process dies. */
  fun set(pluginId: String, uid: Int, callerPackages: List<String>, status: PluginStatus, owner: IBinder): Boolean {
    synchronized(this) {
      when (val r = store.set(pluginId, uid, callerPackages, status, owner)) {
        is PluginStatusStore.SetResult.Refused -> return false
        is PluginStatusStore.SetResult.Set -> {
          r.replaced?.owner?.takeIf { it !== owner }?.let(::unwatchIfUnused)
          if (owner !in watchers && !watch(owner)) {
            // The owner died before we could watch it: nothing can clear this status later, so do not keep it.
            store.ownerDied(owner)
            return false
          }
        }
      }
    }
    listener?.invoke(pluginId)
    return true
  }

  /** Removes the caller's status for [pluginId] (the user stopped, or the plugin is done). */
  fun clear(pluginId: String, uid: Int) {
    synchronized(this) {
      val gone = store.clear(pluginId, uid) ?: return
      unwatchIfUnused(gone.owner)
    }
    listener?.invoke(null)
  }

  private fun watch(owner: IBinder): Boolean {
    val recipient =
      IBinder.DeathRecipient {
        synchronized(this) {
          store.ownerDied(owner)
          watchers.remove(owner)
        }
        listener?.invoke(null)
      }
    return try {
      owner.linkToDeath(recipient, 0)
      watchers[owner] = recipient
      true
    } catch (e: RemoteException) {
      false
    }
  }

  private fun unwatchIfUnused(owner: IBinder) {
    if (store.isWatched(owner)) return
    watchers.remove(owner)?.let { runCatching { owner.unlinkToDeath(it, 0) } }
  }
}

/**
 * Runs [action] through [post] at most once per burst: signals that arrive while a run is already posted share it. Plugin
 * statuses use it so a plugin sending many updates costs one main-thread redraw per frame, not one each.
 */
class CoalescedSignal(private val post: (Runnable) -> Unit, private val action: () -> Unit) {
  private val pending = java.util.concurrent.atomic.AtomicBoolean(false)
  private val run = Runnable {
    pending.set(false) // before the action: a signal during it posts again, so nothing is missed
    action()
  }

  /** Any thread. */
  fun signal() {
    if (pending.compareAndSet(false, true)) post(run)
  }
}

/**
 * PenLab's side of plugin statuses (`docs/plugins/bridge.md`, "Showing an ongoing state"): the exported service any plugin
 * app binds ([dev.penlab.sdk.PenLabStatusClient]) to put a chip in the top bar while something it does is going on.
 *
 * Exported, so every call is checked: the caller must be a PenLab plugin app (it declares a `dev.penlab.PLUGIN` service;
 * PenLab can see those through its `<queries>`), and whether its status is shown is decided again at display time against
 * the plugins that are switched on ([PluginStatusStore]). A malformed status is ignored. Nothing here touches the canvas.
 */
class PluginStatusService : Service() {
  private val binder =
    object : IPenLabStatusHost.Stub() {
      override fun apiVersion(): Int = PenLabBridge.STATUS_API_VERSION

      override fun setStatus(pluginId: String?, statusJson: String?, owner: IBinder?) {
        val uid = Binder.getCallingUid()
        if (pluginId == null || owner == null) return
        if (!OwnerTokens.isRemote(owner)) {
          Log.w(TAG, "Ignored a status from $pluginId: its owner token cannot be watched") // see OwnerTokens
          return
        }
        val status =
          PluginStatus.parse(statusJson) ?: run {
            Log.w(TAG, "Ignored a malformed status from $pluginId")
            return
          }
        val packages = callerPluginPackages(uid) ?: return
        if (!PluginStatusHost.set(pluginId, uid, packages, status, owner)) Log.w(TAG, "Refused a status from $pluginId")
      }

      override fun clearStatus(pluginId: String?, owner: IBinder?) {
        if (pluginId == null) return
        PluginStatusHost.clear(pluginId, Binder.getCallingUid())
      }
    }

  override fun onBind(intent: Intent?): IBinder = binder

  /** The caller's packages if one of them is a PenLab plugin app, else null (the call is dropped). */
  private fun callerPluginPackages(uid: Int): List<String>? {
    val packages = packageManager.getPackagesForUid(uid)?.toList().orEmpty()
    val isPlugin =
      packages.any { pkg ->
        // Asked with PenLab's own package visibility, which covers plugin apps (the manifest's <queries> on the action).
        packageManager.queryIntentServices(Intent(PenLabBridge.ACTION).setPackage(pkg), 0).isNotEmpty()
      }
    return if (isPlugin) packages else null.also { Log.w(TAG, "Status from an app that is not a plugin: $packages") }
  }

  private companion object {
    const val TAG = "PluginStatus"
  }
}
