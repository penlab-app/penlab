package dev.penlab.app.plugins.host

import android.os.Binder
import android.os.IBinder

/**
 * The owner token a plugin sends with a page capture or a status: PenLab watches it with `linkToDeath` and lets go when the
 * plugin's process dies. Only a binder from another process can be watched. A binder that lives in PenLab's own process
 * (a plugin can hand back one PenLab gave it, such as the service's own binder) is a plain [Binder] here, its
 * `linkToDeath` does nothing, and a capture or chip tied to it would never be cleaned up. Such tokens are refused.
 */
object OwnerTokens {
  /** True if [owner] is a proxy for a binder in another process, so its death can be watched. */
  fun isRemote(owner: IBinder): Boolean = owner !is Binder
}
