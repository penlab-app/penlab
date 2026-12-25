package dev.penlab.app.plugins.host

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.util.Log
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.penlab.app.ink.InkCanvasView
import dev.penlab.app.ink.InkColors
import dev.penlab.app.plugins.external.CapabilityDecl
import dev.penlab.app.plugins.external.PluginConsent
import dev.penlab.app.plugins.external.PluginScanner
import dev.penlab.app.plugins.external.PrefsConsentStore
import dev.penlab.app.projector.PageRenderer
import dev.penlab.app.projector.ProjectorSink
import dev.penlab.app.projector.ProjectorSnapshot
import dev.penlab.sdk.IPenLabCaptureOwner
import dev.penlab.sdk.IPenLabPageCapture
import dev.penlab.sdk.PenLabBridge

/**
 * Page capture, PenLab's side, process-wide (a plugin's recording outlives a recreated activity, and starts before or
 * after a notebook opens). While a capture runs, the open notebook's canvas publishes its page to one more sink (next to
 * the projector, if that is on), and a [PageRenderer] draws it into the plugin's Surface.
 *
 * What the video shows when there is no page to follow:
 *  - at start with no notebook open (the library): an empty desk until a notebook opens;
 *  - notebook closed (back to the library, or a locked folder's notebook closed when PenLab is left): an empty desk,
 *    after [DESK_DELAY_MS] so a recreated activity (rotation) does not flash it; the closed page is not kept on screen;
 *  - PenLab's screen left (home, another app) with the notebook still open: the last frame stays. The canvas does not
 *    change while PenLab is not in front, so nothing new could be drawn anyway; the plugin repeats the last frame;
 *  - another notebook opened, or the activity recreated (rotation): the new canvas is followed from its first frame.
 *
 * PenLab holds the Surface only while capturing: it is let go of on stop, on a replacing start, and when the plugin's
 * process dies (owner binder). The canvas is touched on the main thread only.
 */
object PageCaptureHost {
  /** What PenLab keeps for one capture. */
  private class Capture(val renderer: PageRenderer, val sink: CaptureSink, val surface: Surface) {
    var death: IBinder.DeathRecipient? = null
  }

  /** The capture's sink: a fixed size (the plugin's Surface); snapshots go straight to its renderer. Ignores late snapshots once closed. */
  private class CaptureSink(override val targetWidth: Int, override val targetHeight: Int, private val renderer: PageRenderer) : ProjectorSink {
    @Volatile var closed = false

    override fun onSnapshot(s: ProjectorSnapshot) {
      if (!closed) renderer.submit(s)
    }
  }

  private val main = Handler(Looper.getMainLooper())

  /** Stops captures whose plugin was switched off ([pluginsChanged]): stopping waits up to 200 ms for the render thread. */
  private val stopper = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "penlab-capture-stop") }

  /** Plugin ids switched off for this session after a crash or timeout (the screen's PluginRegistry; the service has none). */
  @Volatile private var switchedOffThisSession: Set<String> = emptySet()

  private val sessions = PageCaptureSessions<IBinder, Capture>() // guarded by this
  private var canvas: InkCanvasView? = null // main thread
  private var attachedTo: Pair<InkCanvasView, CaptureSink>? = null // main thread

  /** PenLab's main screen is started (between onStart and onStop). Page capture is refused while it is not. */
  @Volatile var screenOpen = false

  /** A page capture is running (the laser is offered meanwhile, as while the screen is recorded). Main-thread writes. */
  var capturing by mutableStateOf(false)
    private set

  /** A notebook's canvas is on screen: a running capture follows it. Main thread. */
  fun attach(canvas: InkCanvasView) {
    this.canvas = canvas
    follow()
  }

  /** The notebook closed: a running capture shows an empty desk unless another canvas comes within [DESK_DELAY_MS]. Main thread. */
  fun detach(canvas: InkCanvasView) {
    if (this.canvas !== canvas) return
    this.canvas = null
    follow()
    main.removeCallbacks(showDesk)
    main.postDelayed(showDesk, DESK_DELAY_MS)
  }

  private val showDesk = Runnable {
    if (canvas != null) return@Runnable
    synchronized(this) { sessions.current?.payload }?.renderer?.submit(emptyDesk())
  }

  private fun emptyDesk() = ProjectorSnapshot(null, InkColors.deskOnScreen(false), 0, emptyList(), emptyList(), emptyList(), null, null, 0, 0, 1f)

  /** A `PAGE_CAPTURE_*` code for [uid] given the policy's [decision] (only "busy" is decided here). */
  @Synchronized
  fun availableFor(uid: Int, decision: Int): Int = if (decision != PenLabBridge.PAGE_CAPTURE_OK) decision else sessions.availableFor(uid)

  /** Starts drawing into [surface] for [uid] (already allowed by [PageCapturePolicy]). Binder thread. */
  fun start(pluginId: String, uid: Int, owner: IBinder, surface: Surface, width: Int, height: Int): Int {
    val renderer = PageRenderer("PenLabPageCapture", softwareFallback = true)
    val capture = Capture(renderer, CaptureSink(width, height, renderer), surface)
    val replaced: PageCaptureSessions.Session<IBinder, Capture>?
    synchronized(this) {
      when (val r = sessions.start(pluginId, uid, owner, capture)) {
        is PageCaptureSessions.StartResult.Busy -> {
          renderer.shutdown(afterLast = surface::release) // never hold another app's Surface without drawing into it
          return PenLabBridge.PAGE_CAPTURE_BUSY
        }
        is PageCaptureSessions.StartResult.Started -> replaced = r.replaced
      }
      val recipient = IBinder.DeathRecipient { onOwnerDied(owner) }
      try {
        owner.linkToDeath(recipient, 0)
        capture.death = recipient
      } catch (e: RemoteException) {
        // The plugin's process is already gone: nothing could stop this capture later, so do not start it.
        sessions.ownerDied(owner)
        release(capture, owner)
        replaced?.let { release(it.payload, it.owner) }
        return PenLabBridge.PAGE_CAPTURE_BAD_REQUEST
      }
    }
    // The same app started again (a restarted recording): its earlier capture lets go of its Surface first.
    replaced?.let { release(it.payload, it.owner) }
    renderer.attachSurface(surface)
    main.post {
      capturing = true
      // No canvas to follow yet (the library is open): an empty desk, so frames reach the plugin from the start.
      if (canvas == null && synchronized(this) { sessions.isCurrent(capture) }) renderer.submit(emptyDesk())
      follow()
    }
    return PenLabBridge.PAGE_CAPTURE_OK
  }

  /** Stops [uid]'s capture and lets go of its Surface; returns once nothing draws into it any more. Binder thread. */
  fun stop(pluginId: String, uid: Int, owner: IBinder?) {
    val gone = synchronized(this) { sessions.stop(pluginId, uid) } ?: return
    release(gone.payload, gone.owner)
  }

  /** True if [pluginId] crashed or timed out and is off until PenLab restarts (as last told by [pluginsChanged]). */
  fun isSwitchedOffThisSession(pluginId: String): Boolean = pluginId in switchedOffThisSession

  /**
   * The plugins in use changed (a switch flipped, consent given, a rescan, a crash switch-off): [mayCapture] are the plugin
   * ids that may capture now (on, not crashed, declaring `pageCapture`), [switchedOff] those off for this session after a
   * crash. A running capture whose plugin is not in [mayCapture] is stopped, on a thread of its own, so this is safe to
   * call from the main thread. Whether PenLab's screen is open is not checked here: a capture keeps its last frame while
   * PenLab is left, on purpose (see [PageCaptureHost]).
   */
  fun pluginsChanged(mayCapture: Set<String>, switchedOff: Set<String>) {
    switchedOffThisSession = switchedOff
    stopper.execute {
      val gone = synchronized(this) { sessions.stopUnless { it in mayCapture } } ?: return@execute
      Log.i(TAG, "The capturing plugin was switched off: page capture stopped")
      release(gone.payload, gone.owner)
      // The plugin must know: it would go on repeating the last picture, with the microphone on.
      runCatching { IPenLabCaptureOwner.Stub.asInterface(gone.owner).ended(PenLabBridge.PAGE_CAPTURE_SWITCHED_OFF) }
    }
  }

  private fun onOwnerDied(owner: IBinder) {
    val gone = synchronized(this) { sessions.ownerDied(owner) } ?: return
    Log.i(TAG, "The capturing plugin's process died: page capture stopped")
    release(gone.payload, null)
  }

  /** Lets go of one capture: off the canvas, renderer stopped, Surface released by the render thread after its last frame. */
  private fun release(capture: Capture, owner: IBinder?) {
    capture.sink.closed = true
    if (owner != null) capture.death?.let { runCatching { owner.unlinkToDeath(it, 0) } }
    capture.renderer.shutdown(afterLast = capture.surface::release) // on the render thread, after its last frame
    main.post { follow() }
  }

  /** Puts the current capture's sink on the current canvas (and only there). Main thread. */
  private fun follow() {
    val current = synchronized(this) { sessions.current?.payload }
    val wanted = if (current != null) canvas?.let { it to current.sink } else null
    val had = attachedTo
    if (had?.first !== wanted?.first || had?.second !== wanted?.second) {
      had?.let { (c, s) -> c.removeProjectorSink(s) }
      wanted?.let { (c, s) -> c.addProjectorSink(s) }
      attachedTo = wanted
    }
    capturing = current != null
  }

  private const val TAG = "PageCapture"

  /** How long a closed notebook's last frame may stay before the desk replaces it (a rotation re-attaches sooner). */
  private const val DESK_DELAY_MS = 400L
}

/**
 * PenLab's side of page capture (`docs/plugins/bridge.md`, "Recording the page"): the exported service a plugin app binds
 * ([dev.penlab.sdk.PenLabPageCaptureClient]) to have PenLab draw only the page into the plugin's Surface.
 *
 * Exported, so every call is checked, and more strictly than plugin statuses because page pixels are private: at
 * [IPenLabPageCapture.check] and [IPenLabPageCapture.start], the calling app (its UID's packages, read fresh) must be an
 * installed plugin app whose manifest has the plugin id it sends and declares `pageCapture`, the user must have it
 * switched on, and PenLab's screen must be open ([PageCapturePolicy]). One capture at a time. Switching the plugin off
 * (or a crash switching it off) later stops its capture ([PageCaptureHost.pluginsChanged]). Nothing here touches the
 * canvas itself.
 */
class PageCaptureService : Service() {
  private val binder =
    object : IPenLabPageCapture.Stub() {
      override fun apiVersion(): Int = PenLabBridge.PAGE_CAPTURE_API_VERSION

      override fun check(pluginId: String?): Int {
        val uid = Binder.getCallingUid()
        if (pluginId == null) return PenLabBridge.PAGE_CAPTURE_BAD_REQUEST
        return PageCaptureHost.availableFor(uid, decide(pluginId, uid))
      }

      override fun start(pluginId: String?, args: Bundle?, owner: IBinder?): Int {
        val uid = Binder.getCallingUid()
        if (pluginId == null || args == null || owner == null) return PenLabBridge.PAGE_CAPTURE_BAD_REQUEST
        // Before the Surface is unparcelled: a token whose death cannot be watched would leave the capture running.
        if (!OwnerTokens.isRemote(owner)) return PenLabBridge.PAGE_CAPTURE_BAD_REQUEST
        val allowed = PageCaptureHost.availableFor(uid, decide(pluginId, uid))
        if (allowed != PenLabBridge.PAGE_CAPTURE_OK) {
          Log.w(TAG, "Refused page capture to $pluginId ($allowed)")
          return allowed
        }
        args.classLoader = Surface::class.java.classLoader
        @Suppress("DEPRECATION") // getParcelable(String, Class) needs API 33; minSdk is 30
        val surface = runCatching { args.getParcelable<Surface>(PenLabBridge.PAGE_CAPTURE_SURFACE) }.getOrNull()
        val width = args.getInt(PenLabBridge.PAGE_CAPTURE_WIDTH)
        val height = args.getInt(PenLabBridge.PAGE_CAPTURE_HEIGHT)
        if (surface == null || !surface.isValid || !PageCapturePolicy.validSize(width, height)) {
          surface?.release()
          return PenLabBridge.PAGE_CAPTURE_BAD_REQUEST
        }
        return PageCaptureHost.start(pluginId, uid, owner, surface, width, height)
      }

      override fun stop(pluginId: String?, owner: IBinder?) {
        if (pluginId == null) return
        PageCaptureHost.stop(pluginId, Binder.getCallingUid(), owner)
      }
    }

  override fun onBind(intent: Intent?): IBinder = binder

  /** The policy's answer for [uid] asking as [pluginId], from its own packages read now. */
  private fun decide(pluginId: String, uid: Int): Int {
    val packages = packageManager.getPackagesForUid(uid)?.toList().orEmpty()
    val consent = PluginConsent(PrefsConsentStore(this))
    val callers =
      try {
        PluginScanner(this).scanPackages(packages).map { p ->
          val m = p.manifest
          CaptureCaller(
            packageName = p.packageName,
            manifestId = m?.id,
            declaresPageCapture = m?.capabilities.orEmpty().any { it is CapabilityDecl.PageCaptureDecl },
            switchedOn = m != null && consent.isEnabled(p.consentSubject()),
            switchedOffThisSession = m != null && PageCaptureHost.isSwitchedOffThisSession(m.id),
          )
        }
      } catch (e: Exception) {
        Log.w(TAG, "Could not read the caller's plugin manifest", e)
        emptyList()
      }
    return PageCapturePolicy.decide(pluginId, callers, PageCaptureHost.screenOpen)
  }

  private companion object {
    const val TAG = "PageCapture"
  }
}
