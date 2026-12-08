package dev.penlab.app.plugins.host

import dev.penlab.sdk.PluginStatus

/** A plugin app PenLab hosts right now (switched on, not crashed): its manifest id and its Android package. */
data class HostedPlugin(val pluginId: String, val packageName: String)

/** A status the screen may show: from a plugin that is hosted right now (on, not crashed), with its package for the chip's actions. */
data class ShownStatus(val pluginId: String, val packageName: String, val status: PluginStatus)

/**
 * The plugin statuses PenLab knows of ([PluginStatus], the top-bar chips), kept apart from Android so the rules can be
 * unit-tested. [O] is the owner token (a binder in the app, anything in tests).
 *
 * Who may set what: entries are keyed by plugin id AND calling UID, so an app naming another plugin's id can only ever add
 * its own entry, never replace the real one. Whether an entry is shown is decided at display time ([visible]): the
 * caller's packages must include the package that owns that plugin id among the plugins PenLab hosts right now. That one
 * rule covers a plugin switched off (its chip goes, and comes back if it is switched on while the plugin still runs), an
 * app that is not a plugin, and a status that arrived while PenLab had no screen to check against (the plugin started from
 * a quick-settings tile before PenLab was opened).
 *
 * Not thread-safe by itself: [PluginStatusHost] holds the lock.
 */
class PluginStatusStore<O : Any> {
  /** What a plugin process set. [order] keeps chips in the order they first appeared, so they do not swap places. */
  class Entry<O>(val pluginId: String, val uid: Int, val callerPackages: List<String>, val status: PluginStatus, val owner: O, val order: Long)

  private val entries = LinkedHashMap<Pair<String, Int>, Entry<O>>()
  private var nextOrder = 0L

  /**
   * Sets [pluginId]'s status for the caller [uid]. Returns the entry it replaced (the caller then stops watching its owner
   * if it changed), or null. Refused (returns [Refused]) when that UID already has [MAX_PER_UID] other statuses: a broken or
   * hostile app cannot grow this without bound.
   */
  fun set(pluginId: String, uid: Int, callerPackages: List<String>, status: PluginStatus, owner: O): SetResult<O> {
    val key = pluginId to uid
    val old = entries[key]
    if (old == null && entries.values.count { it.uid == uid } >= MAX_PER_UID) return SetResult.Refused()
    entries[key] = Entry(pluginId, uid, callerPackages, status, owner, old?.order ?: nextOrder++)
    return SetResult.Set(old)
  }

  /** Removes [pluginId]'s status set by [uid]; returns it, or null if there was none. */
  fun clear(pluginId: String, uid: Int): Entry<O>? = entries.remove(pluginId to uid)

  /** [owner]'s process died: removes every status it set and returns them. */
  fun ownerDied(owner: O): List<Entry<O>> {
    val gone = entries.values.filter { it.owner == owner }
    gone.forEach { entries.remove(it.pluginId to it.uid) }
    return gone
  }

  /** True if some entry still uses [owner] (so it must stay watched). */
  fun isWatched(owner: O): Boolean = entries.values.any { it.owner == owner }

  /** The statuses to show, oldest first, for the plugins in [hosted] (see the class comment). At most [MAX_SHOWN]. */
  fun visible(hosted: List<HostedPlugin>): List<ShownStatus> =
    entries.values
      .sortedBy { it.order }
      .mapNotNull { e ->
        val plugin = hosted.firstOrNull { it.pluginId == e.pluginId && it.packageName in e.callerPackages } ?: return@mapNotNull null
        ShownStatus(e.pluginId, plugin.packageName, e.status)
      }
      .distinctBy { it.pluginId }
      .take(MAX_SHOWN)

  sealed interface SetResult<O> {
    class Set<O>(val replaced: Entry<O>?) : SetResult<O>

    class Refused<O> : SetResult<O>
  }

  companion object {
    /** Statuses one app may hold at once (one per plugin id it speaks for). */
    const val MAX_PER_UID = 4

    /**
     * Chips shown at once. The top row is shared with the file island, the recording pill and the tool bar when it is
     * docked on top; two chips still fit on a tablet in portrait. Any more wait until one ends.
     */
    const val MAX_SHOWN = 2
  }
}
