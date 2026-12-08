package dev.penlab.app.plugins.catalog

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.concurrent.Executors

/**
 * The state behind "Get plugins": the list from the catalog, what is installed, and the one install
 * that may be running. Compose state, changed on the main thread only; network and package work run on
 * background threads. MainActivity owns one for the whole session, so a download keeps going (and its
 * row keeps its progress) while the catalog is closed and reopened.
 *
 * The install path, in order: "Install unknown apps" allowed? (if not, explain once and send the user to
 * that switch, then carry on when they come back) → download, hashing as it goes → size and SHA-256 equal
 * the catalog's → the file is the listed package, signed with the listed certificate → PackageInstaller
 * session → Android's own prompt → after success the installed certificate is checked again and
 * [onInstalled] tells PenLab (which keeps a mismatching plugin off and asks its usual consent for the rest).
 *
 * [launch] starts Android's screens (install prompt, unknown-apps switch, a plugin's own screen) from the
 * Activity, so PenLab knows the user is in a screen it opened (locked folders stay unlocked meanwhile).
 */
class CatalogController(
  context: Context,
  private val launch: (Intent) -> Unit,
  /** A plugin finished installing. [signerOk]: its certificate is the one the catalog lists. [update]: it was there before. */
  private val onInstalled: (pkg: String, signerOk: Boolean, update: Boolean) -> Unit,
) {
  private val app = context.applicationContext
  private val main = Handler(Looper.getMainLooper())
  private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "plugin-catalog").apply { isDaemon = true } }

  /** What the list area shows. */
  sealed interface ListState {
    data object Loading : ListState

    class Loaded(val plugins: List<CatalogPlugin>, val needNewerPenLab: Int) : ListState

    /** The plugins repository has no catalog yet (404). */
    data object NotPublished : ListState

    /** No connection, GitHub down, or a file that is not a catalog. */
    class Unavailable(val reason: String) : ListState

    data object NeedsNewerPenLab : ListState
  }

  /** The plugin installing now and its step. Changes a few times per install, never per percent (see [progress]). */
  class Busy(val packageName: String, val step: InstallStep)

  /**
   * Several plugins being installed one after another (select mode), as the store's bottom bar shows it. [summary] is
   * set once all are done, until [dismissBatch].
   */
  class Batch(val total: Int, val done: Int, val current: String?, val summary: String?)

  enum class NoteKind { DONE, INFO, WARNING, ERROR }

  /** The last outcome on a row ("Installed.", "Install cancelled.", why a download was refused). */
  class Note(val text: String, val kind: NoteKind)

  var list by mutableStateOf<ListState>(ListState.Loading)
    private set

  /** Installed plugins among the listed ones, by package. */
  var installed by mutableStateOf<Map<String, CatalogInstaller.Installed>>(emptyMap())
    private set

  var busy by mutableStateOf<Busy?>(null)
    private set

  /**
   * The running download's fraction, 0..1. Its own state, apart from [busy], so a tick redraws only what reads it
   * (the button's fill, in the draw phase, and one small label) instead of the whole grid.
   */
  var progress by mutableFloatStateOf(0f)
    private set

  var batch by mutableStateOf<Batch?>(null)
    private set

  var notes by mutableStateOf<Map<String, Note>>(emptyMap())
    private set

  /** Set when an install needs "Install unknown apps" first: the catalog explains it before leaving PenLab. */
  var permissionFor by mutableStateOf<CatalogPlugin?>(null)
    private set

  /**
   * Plugins just installed for the first time with the right certificate, oldest first: Settings shows PenLab's usual
   * consent dialog for each once its row appears (nothing to ask if it is Trusted or already consented). A queue, so
   * installing several at once asks about every one of them, one at a time.
   */
  private var consentQueue by mutableStateOf<List<String>>(emptyList())

  /** The plugin whose consent Settings should ask for next, or null. */
  val consentWanted: String? get() = consentQueue.firstOrNull()

  /**
   * SHA-256s of PenLab's own signing certificates. A catalog entry signed with one of them is published by PenLab
   * itself (the plugins repository signs with PenLab's key); the store says "PenLab" only then. Read once, lazily.
   */
  private val ownSigners: Set<String> by lazy { runCatching { CatalogInstaller.installedSigners(app, app.packageName) }.getOrDefault(emptySet()) }

  /** "PenLab" when [plugin] is signed with PenLab's own key, else null (the catalog has no publisher field to trust). */
  fun publisher(plugin: CatalogPlugin): String? = if (plugin.signingCertSha256 in ownSigners) "PenLab" else null

  /** A debug build reading a test index (shown in the catalog so nobody mistakes it for the real one). */
  var testIndex by mutableStateOf<String?>(null)
    private set

  private var policy = UrlPolicy.Production
  private var listToken = 0
  private var op: Op? = null
  private var waitingForPermission: CatalogPlugin? = null

  /** Select mode's plugins, while they install. */
  private var queue: InstallQueue? = null
  private var queued: Map<String, CatalogPlugin> = emptyMap()

  /** Store pictures (icons, screenshots): two at a time, decoded small, kept in memory for the session. */
  private val pictureWorker = Executors.newFixedThreadPool(2) { r -> Thread(r, "plugin-catalog-pictures").apply { isDaemon = true } }
  private val pictures =
    object : LruCache<String, Bitmap>(PICTURE_CACHE_BYTES) {
      override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

  /**
   * A store picture, decoded to at most [maxSidePx] on its longer side, delivered on the main thread (null when it
   * could not be fetched or read). The address is checked against the same policy as the index; nothing about the
   * user is sent, as for the list itself.
   */
  fun loadPicture(url: String, maxSidePx: Int, onLoaded: (Bitmap?) -> Unit) {
    val key = "$maxSidePx|$url"
    pictures.get(key)?.let { return onLoaded(it) }
    val chosen = policy
    pictureWorker.execute {
      val bitmap = runCatching { CatalogDownloader(chosen).fetchImage(url)?.let { decode(it, maxSidePx) } }.getOrNull()
      main.post {
        if (bitmap != null) pictures.put(key, bitmap)
        onLoaded(bitmap)
      }
    }
  }

  /**
   * A listing's example clip as a checked local file (see [CatalogDownloader.downloadClip]), delivered on the main
   * thread; null when it could not be fetched or did not match. Kept in the app's cache (Android may clear it), and
   * only the newest few are kept there. The store asks only once the clip's poster is on screen and motion is on.
   */
  fun loadClip(clip: CatalogClip, onLoaded: (File?) -> Unit) {
    // One download per clip at a time: a second ask (the page reopened) waits for the first rather than writing the
    // same temporary file. Main thread only.
    clipWaiters[clip.sha256]?.let { it += onLoaded; return }
    clipWaiters[clip.sha256] = mutableListOf(onLoaded)
    val chosen = policy
    pictureWorker.execute {
      val dir = File(app.cacheDir, CLIP_DIR)
      val file = runCatching { CatalogDownloader(chosen).downloadClip(clip, dir) }.getOrNull()
      runCatching { trimClips(dir, keep = file) }
      main.post { clipWaiters.remove(clip.sha256)?.forEach { it(file) } }
    }
  }

  private val clipWaiters = HashMap<String, MutableList<(File?) -> Unit>>()

  /** Keeps the [MAX_CACHED_CLIPS] most recently used clips (and [keep]); about 6 MB at most. */
  private fun trimClips(dir: File, keep: File?) {
    keep?.setLastModified(System.currentTimeMillis())
    dir.listFiles { f -> f.name.endsWith(".mp4") }.orEmpty().sortedByDescending { it.lastModified() }.drop(MAX_CACHED_CLIPS)
      .forEach { if (it != keep) it.delete() }
  }

  /** Decodes [bytes] with a power-of-two sample size so the longer side ends up near [maxSidePx]. */
  private fun decode(bytes: ByteArray, maxSidePx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return null
    var sample = 1
    while (longest / (sample * 2) >= maxSidePx) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
  }

  /** One install: its own downloader (so cancel reaches it) and, once made, its session. */
  private inner class Op(val plugin: CatalogPlugin, val update: Boolean) {
    val downloader = CatalogDownloader(policy)

    @Volatile var cancelled = false

    @Volatile var sessionId = -1

    @Volatile var apk: File? = null
  }

  init {
    CatalogInstallEvents.listener = ::onInstallEvent
  }

  /** Fetches the catalog again (one anonymous GET). Called when the catalog opens and by "Try again". */
  fun refresh() {
    val token = ++listToken
    list = ListState.Loading
    val override = CatalogDebug.indexUrl(app)
    testIndex = override
    val url = override ?: UrlPolicy.INDEX_URL
    val chosen = if (override != null) UrlPolicy.withTestOrigin(override) else UrlPolicy.Production
    if (chosen == null) {
      list = ListState.Unavailable("The test address is not an http(s) URL.")
      return
    }
    policy = chosen
    worker.execute {
      val state = runCatching { readList(chosen, url) }.getOrElse { ListState.Unavailable(it.message ?: "unexpected error") }
      val inst = (state as? ListState.Loaded)?.let { runCatching { installedOf(it.plugins) }.getOrNull() }
      main.post {
        if (token != listToken) return@post
        list = state
        if (inst != null) installed = inst
      }
    }
  }

  /** Background: fetch and read the catalog file. */
  private fun readList(chosen: UrlPolicy, url: String): ListState =
    when (val fetched = CatalogDownloader(chosen).fetchIndex(url)) {
      IndexFetch.NotPublished -> ListState.NotPublished
      is IndexFetch.Failed -> ListState.Unavailable(fetched.reason)
      is IndexFetch.Ok ->
        when (val parsed = CatalogIndex.parse(fetched.json, chosen, ownPackage = app.packageName)) {
          is CatalogParse.Ok -> ListState.Loaded(parsed.plugins, parsed.needNewerPenLab)
          CatalogParse.NeedsNewerPenLab -> ListState.NeedsNewerPenLab
          is CatalogParse.Rejected -> ListState.Unavailable("The plugin list could not be read (${parsed.reason}).")
        }
    }

  /** Re-reads what is installed (after an install, an uninstall, coming back to PenLab). */
  fun refreshInstalled() {
    val plugins = (list as? ListState.Loaded)?.plugins ?: return
    worker.execute {
      val inst = runCatching { installedOf(plugins) }.getOrNull() ?: return@execute
      main.post { installed = inst }
    }
  }

  private fun installedOf(plugins: List<CatalogPlugin>): Map<String, CatalogInstaller.Installed> =
    plugins.mapNotNull { p -> CatalogInstaller.installed(app, p.packageName)?.let { p.packageName to it } }.toMap()

  /** Install or Update on a row. */
  fun install(plugin: CatalogPlugin) {
    if (op != null || queue != null) return
    notes = notes - plugin.packageName
    if (!app.packageManager.canRequestPackageInstalls()) {
      permissionFor = plugin
      return
    }
    start(plugin)
  }

  /**
   * Select mode's "Install N plugins": downloads, checks and installs [plugins] one after another, each exactly as a
   * single install (same checks, Android's own confirm for each first install). A failure is noted on its card and the
   * next one starts; [batch] counts them and ends with a summary.
   */
  fun installAll(plugins: List<CatalogPlugin>) {
    if (op != null || queue != null || plugins.isEmpty()) return
    if (plugins.size == 1) return install(plugins.first())
    val q = InstallQueue(plugins.map { it.packageName })
    queue = q
    queued = plugins.associateBy { it.packageName }
    notes = notes - q.order.toSet()
    batch = Batch(q.total, 0, null, null)
    if (!app.packageManager.canRequestPackageInstalls()) {
      // Asked once for the whole batch; the queue carries on from onResume.
      permissionFor = plugins.first()
      return
    }
    startNextQueued()
  }

  /** The bottom bar's Stop: cancels the running one and leaves the rest. */
  fun stopBatch() {
    val q = queue ?: return
    q.stop()
    if (op != null) cancel() else endQueue(q)
  }

  /** The summary's Done. */
  fun dismissBatch() {
    if (queue == null) batch = null
  }

  private fun startNextQueued() {
    val q = queue ?: return
    val next = q.advance()?.let(queued::get)
    if (next == null) return endQueue(q)
    batch = Batch(q.total, q.done, next.packageName, null)
    start(next)
  }

  private fun endQueue(q: InstallQueue) {
    queue = null
    queued = emptyMap()
    batch = Batch(q.total, q.done, null, q.summary())
  }

  /** The explanation's "Open Android settings": the install continues in [onResume] once allowed. */
  fun openInstallPermission() {
    val plugin = permissionFor ?: return
    permissionFor = null
    waitingForPermission = plugin
    launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
  }

  fun dismissPermission() {
    permissionFor = null
    queue?.let { q ->
      q.stop()
      endQueue(q)
    }
  }

  /** PenLab is in front again. */
  fun onResume() {
    waitingForPermission?.let { plugin ->
      waitingForPermission = null
      val q = queue
      if (app.packageManager.canRequestPackageInstalls()) {
        if (q != null) startNextQueued() else start(plugin)
      } else {
        notes = notes + (plugin.packageName to Note("PenLab is not allowed to install apps yet, so nothing was installed.", NoteKind.INFO))
        if (q != null) {
          q.stop()
          endQueue(q)
        }
      }
    }
    refreshInstalled()
  }

  /** Open on a row: the plugin's own screen. */
  fun open(plugin: CatalogPlugin) {
    app.packageManager.getLaunchIntentForPackage(plugin.packageName)?.let(launch)
  }

  /** Cancel on the running row: stops the download, or withdraws the session if Android's prompt is up. */
  fun cancel() {
    val o = op ?: return
    o.cancelled = true
    o.downloader.cancel()
    if (o.sessionId >= 0) CatalogInstaller.abandon(app, o.sessionId)
    finish(o, null)
  }

  /** Settings showed (or decided not to show) the consent dialog for [consentWanted]. */
  fun consentHandled() {
    consentQueue = consentQueue.drop(1)
  }

  private fun start(plugin: CatalogPlugin) {
    if (op != null) return
    val o = Op(plugin, update = installed.containsKey(plugin.packageName))
    op = o
    progress = 0f
    busy = Busy(plugin.packageName, InstallStep.Downloading)
    Thread(
      {
        // Anything unexpected ends this install with a message instead of taking PenLab down.
        try {
          run(o)
        } catch (e: Exception) {
          fail(o, Note("Something went wrong while installing. Try again.", NoteKind.ERROR))
        }
      },
      "plugin-download",
    ).start()
  }

  /** Background: download, check, hand to Android. Every way out ends in [finish] (on the main thread) or a committed session. */
  private fun run(o: Op) {
    val dir = File(app.cacheDir, "apks/catalog")
    var lastPercent = -1
    val result =
      o.downloader.downloadApk(o.plugin, dir) { f ->
        val percent = (f * 100).toInt()
        if (percent != lastPercent) {
          lastPercent = percent
          main.post { if (op === o) progress = f }
        }
      }
    val apk =
      when (result) {
        ApkDownload.Cancelled -> return fail(o, null)
        is ApkDownload.Failed -> return fail(o, Note(result.reason, NoteKind.ERROR))
        is ApkDownload.Ok -> result.file.also { o.apk = it }
      }
    if (o.cancelled) return fail(o, null)
    // The download only came back Ok because its size and SHA-256 equal the catalog's (CatalogDownloader checked both
    // while reading). The card ticks them off one at a time, a moment apart so they can be read, then the signer.
    step(o, InstallStep.Checking(passed = 1))
    Thread.sleep(CHECK_TICK_MS)
    step(o, InstallStep.Checking(passed = 2))
    Thread.sleep(CHECK_TICK_MS)
    val (problem, signerRead) = checkArchive(o.plugin, apk)
    problem?.let { return fail(o, Note(it, NoteKind.WARNING)) }
    // Certificates Android could not read from the file are not ticked: they are checked again after install.
    step(o, if (signerRead) InstallStep.Checking(passed = 3) else InstallStep.Checking(passed = 2, signerAfterInstall = true))
    Thread.sleep(CHECK_TICK_MS)
    if (o.cancelled) return fail(o, null)
    try {
      o.sessionId = CatalogInstaller.createSession(app, o.plugin.packageName, apk.length())
      if (o.cancelled) {
        CatalogInstaller.abandon(app, o.sessionId)
        return fail(o, null)
      }
      CatalogInstaller.commit(app, o.sessionId, apk)
      step(o, InstallStep.WithAndroid)
    } catch (e: Exception) {
      fail(o, Note("Could not hand the plugin to Android's installer.", NoteKind.ERROR))
    }
  }

  /** From the background thread: shows [s] on [o]'s card if it is still the running install. */
  private fun step(o: Op, s: InstallStep) {
    main.post { if (op === o) busy = Busy(o.plugin.packageName, s) }
  }

  /** From the background thread: [finish] on the main thread. */
  private fun fail(o: Op, note: Note?) {
    main.post { finish(o, note) }
  }

  /**
   * Before Android sees it: the file must be the package the catalog lists, signed with the certificate it
   * lists. The SHA-256 already ties the file to the index; this catches an index whose fields disagree with
   * its own file, before the user is asked anything. Gives the problem (null when fine) and whether the
   * certificates could be read and matched (false: they are checked after install instead).
   */
  private fun checkArchive(plugin: CatalogPlugin, apk: File): Pair<String?, Boolean> {
    val (pkg, signers) = CatalogInstaller.archive(app, apk) ?: return "Android cannot read the download as an app, so it was not installed." to false
    if (pkg != plugin.packageName) return "The download is a different app ($pkg) than the plugin list says, so it was not installed." to false
    // Empty: Android could not read the certificates from the file; they are checked again after install.
    if (signers.isEmpty()) return null to false
    if (!CatalogChecks.signerMatches(plugin, signers)) {
      return "The download is not signed with the key the plugin list names, so it was not installed." to false
    }
    return null to true
  }

  private fun onInstallEvent(e: InstallEvent) {
    val o = op?.takeIf { it.sessionId == e.sessionId && e.sessionId >= 0 } ?: return
    when (e.status) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        val confirm = e.confirm
        if (confirm == null) {
          CatalogInstaller.abandon(app, o.sessionId)
          finish(o, Note(CatalogChecks.installFailure(PackageInstaller.STATUS_FAILURE), NoteKind.ERROR))
        } else {
          busy = Busy(o.plugin.packageName, InstallStep.WithAndroid)
          launch(confirm)
        }
      }
      PackageInstaller.STATUS_SUCCESS -> {
        val pkg = o.plugin.packageName
        val signerOk = CatalogChecks.signerMatches(o.plugin, CatalogInstaller.installedSigners(app, pkg))
        val note =
          when {
            !signerOk -> Note("Installed, but it is not signed with the key the plugin list names. PenLab left it off: check it in Settings › Plugins before switching it on.", NoteKind.WARNING)
            o.update -> Note("Updated to ${o.plugin.versionName}.", NoteKind.DONE)
            else -> Note("Installed.", NoteKind.DONE)
          }
        if (signerOk && !o.update && pkg !in consentQueue) consentQueue = consentQueue + pkg
        onInstalled(pkg, signerOk, o.update)
        finish(o, note)
        refreshInstalled()
      }
      else -> {
        val kind = if (e.status == PackageInstaller.STATUS_FAILURE_ABORTED) NoteKind.INFO else NoteKind.ERROR
        finish(o, Note(CatalogChecks.installFailure(e.status), kind))
      }
    }
  }

  /**
   * Main thread: ends [o] (if it is still the running one), deletes its file, shows [note] on its row. May
   * run twice for one install (Cancel, then the background thread noticing): the second time only deletes.
   */
  private fun finish(o: Op, note: Note?) {
    val current = op === o
    if (current) {
      op = null
      busy = null
    }
    o.apk?.delete()
    if (note != null && current) notes = notes + (o.plugin.packageName to note)
    val q = queue
    if (current && q != null) {
      val outcome =
        when (note?.kind) {
          NoteKind.DONE -> InstallQueue.Outcome.INSTALLED
          // Installed, but with another key than listed: it is on the tablet (kept off), so not "failed".
          NoteKind.WARNING -> if (o.sessionId >= 0 && installedNow(o.plugin.packageName)) InstallQueue.Outcome.INSTALLED else InstallQueue.Outcome.FAILED
          NoteKind.ERROR -> InstallQueue.Outcome.FAILED
          NoteKind.INFO, null -> InstallQueue.Outcome.CANCELLED
        }
      q.record(o.plugin.packageName, outcome)
      batch = Batch(q.total, q.done, null, null)
      // Next one after this frame, so the finished card settles first and Android's previous screen is gone.
      main.post { if (queue === q && op == null) startNextQueued() }
    }
  }

  private fun installedNow(pkg: String): Boolean = runCatching { CatalogInstaller.installed(app, pkg) != null }.getOrDefault(false)

  private companion object {
    /** About a dozen screenshots at page size. */
    const val PICTURE_CACHE_BYTES = 24 * 1024 * 1024

    /** Folder in the app's cache for store clips. */
    const val CLIP_DIR = "catalog-clips"

    /** Four clips is one plugin's page at most. */
    const val MAX_CACHED_CLIPS = 4

    /**
     * Pause between two ticks of the checks list. The checks themselves take milliseconds; without a pause the card
     * would open and close before anyone could read it. Three ticks add about half a second to an install.
     */
    const val CHECK_TICK_MS = 180L
  }
}
