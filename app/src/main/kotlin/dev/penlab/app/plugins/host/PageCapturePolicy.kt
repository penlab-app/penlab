package dev.penlab.app.plugins.host

import dev.penlab.sdk.PenLabBridge

/**
 * One of the calling app's packages as PenLab sees it when a plugin asks for page capture: the manifest id it declares
 * (null when the package is not a usable plugin app), whether that manifest has a `pageCapture` capability, and whether
 * the user has the plugin switched on (the saved choice, with the "Trusted" default).
 */
data class CaptureCaller(
  val packageName: String,
  val manifestId: String?,
  val declaresPageCapture: Boolean,
  val switchedOn: Boolean,
  /** Switched off for this session after a crash or timeout (PluginRegistry.isSwitchedOff), whatever the user's switch says. */
  val switchedOffThisSession: Boolean = false,
)

/**
 * Who may have PenLab draw its page into a Surface ([PageCaptureService]). Kept apart from Android so the rules are
 * unit-tested. Stricter than plugin statuses, because page pixels are private: the decision is made when capture starts,
 * from the caller's own packages, and every condition must hold.
 */
object PageCapturePolicy {
  /** Smallest and largest Surface side PenLab draws into. */
  const val MIN_SIDE = 16
  const val MAX_SIDE = 8192

  /**
   * The answer for a caller whose packages are [callers] asking as [pluginId] (a `PAGE_CAPTURE_*` code):
   *  - one of its packages must be a plugin app whose manifest id is [pluginId] (an app cannot speak for another's id);
   *  - that plugin must declare `pageCapture`;
   *  - it must be switched on in PenLab, and not switched off for this session after a crash;
   *  - PenLab's screen must be open ([screenOpen]): a capture asked for while PenLab is not in use (a quick-settings tile
   *    in another app) is refused so the plugin records something else rather than an hour of empty desk.
   * Whether another app is already capturing is decided by [PageCaptureSessions].
   */
  fun decide(pluginId: String, callers: List<CaptureCaller>, screenOpen: Boolean): Int {
    val mine = callers.filter { it.manifestId == pluginId }
    if (mine.isEmpty()) return PenLabBridge.PAGE_CAPTURE_NOT_A_PLUGIN
    val declaring = mine.filter { it.declaresPageCapture }
    if (declaring.isEmpty()) return PenLabBridge.PAGE_CAPTURE_NOT_DECLARED
    if (declaring.none { it.switchedOn && !it.switchedOffThisSession }) return PenLabBridge.PAGE_CAPTURE_SWITCHED_OFF
    if (!screenOpen) return PenLabBridge.PAGE_CAPTURE_NO_SCREEN
    return PenLabBridge.PAGE_CAPTURE_OK
  }

  /** A Surface size PenLab will draw into. */
  fun validSize(width: Int, height: Int): Boolean = width in MIN_SIDE..MAX_SIDE && height in MIN_SIDE..MAX_SIDE
}

/**
 * The page capture going on, if any: one at a time, process-wide. [O] is the owner token (the plugin's binder in the app,
 * anything in tests) and [P] what the app keeps for a capture (its renderer and Surface). Not thread-safe by itself:
 * [PageCaptureHost] holds the lock.
 */
class PageCaptureSessions<O : Any, P : Any> {
  class Session<O, P>(val pluginId: String, val uid: Int, val owner: O, val payload: P)

  sealed interface StartResult<O, P> {
    /** Started; [replaced] is the same app's earlier capture, to be let go of. */
    class Started<O, P>(val replaced: Session<O, P>?) : StartResult<O, P>

    /** Another app is capturing. */
    class Busy<O, P> : StartResult<O, P>
  }

  var current: Session<O, P>? = null
    private set

  /** [PenLabBridge.PAGE_CAPTURE_BUSY] if another app ([uid] differs) is capturing, else [PenLabBridge.PAGE_CAPTURE_OK]. */
  fun availableFor(uid: Int): Int = if (current.let { it == null || it.uid == uid }) PenLabBridge.PAGE_CAPTURE_OK else PenLabBridge.PAGE_CAPTURE_BUSY

  /** Starts a capture for [uid]. The same app starting again replaces its capture (a restarted recording). */
  fun start(pluginId: String, uid: Int, owner: O, payload: P): StartResult<O, P> {
    val old = current
    if (old != null && old.uid != uid) return StartResult.Busy()
    current = Session(pluginId, uid, owner, payload)
    return StartResult.Started(old)
  }

  /** Stops [uid]'s capture as [pluginId]; returns it, or null when that app was not capturing (nobody else's can be stopped). */
  fun stop(pluginId: String, uid: Int): Session<O, P>? {
    val s = current ?: return null
    if (s.uid != uid || s.pluginId != pluginId) return null
    current = null
    return s
  }

  /** [owner]'s process died: its capture (if it is the current one) ends and is returned. */
  fun ownerDied(owner: O): Session<O, P>? {
    val s = current ?: return null
    if (s.owner != owner) return null
    current = null
    return s
  }

  /**
   * Ends the capture going on if its plugin may no longer capture ([allowed] is false for its plugin id: switched off,
   * crashed, or no longer declaring `pageCapture`) and returns it; null when it may go on or nothing is capturing.
   */
  fun stopUnless(allowed: (pluginId: String) -> Boolean): Session<O, P>? {
    val s = current ?: return null
    if (allowed(s.pluginId)) return null
    current = null
    return s
  }

  /** True while [payload] is the capture going on (a late step for one that was already stopped is skipped). */
  fun isCurrent(payload: P): Boolean = current?.payload === payload
}
