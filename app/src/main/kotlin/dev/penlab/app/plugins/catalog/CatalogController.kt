package dev.penlab.app.plugins.catalog

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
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

  /** The running install's step, for its row. */
  sealed interface Phase {
    class Downloading(val progress: Float) : Phase

    /** Checking the file and handing it to Android. */
    data object Preparing : Phase

    /** Android's install prompt is up (or Android is installing). */
    data object WithAndroid : Phase
  }

  class Busy(val packageName: String, val phase: Phase)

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

  var notes by mutableStateOf<Map<String, Note>>(emptyMap())
    private set

  /** Set when an install needs "Install unknown apps" first: the catalog explains it before leaving PenLab. */
  var permissionFor by mutableStateOf<CatalogPlugin?>(null)
    private set

  /**
   * A plugin just installed for the first time with the right certificate: Settings shows PenLab's usual
   * consent dialog for it once its row appears (nothing to ask if it is Trusted or already consented).
   */
  var consentWanted by mutableStateOf<String?>(null)
    private set

  /** A debug build reading a test index (shown in the catalog so nobody mistakes it for the real one). */
  var testIndex by mutableStateOf<String?>(null)
    private set

  private var policy = UrlPolicy.Production
  private var listToken = 0
  private var op: Op? = null
  private var waitingForPermission: CatalogPlugin? = null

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
    if (op != null) return
    notes = notes - plugin.packageName
    if (!app.packageManager.canRequestPackageInstalls()) {
      permissionFor = plugin
      return
    }
    start(plugin)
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
  }

  /** PenLab is in front again. */
  fun onResume() {
    waitingForPermission?.let { plugin ->
      waitingForPermission = null
      if (app.packageManager.canRequestPackageInstalls()) {
        start(plugin)
      } else {
        notes = notes + (plugin.packageName to Note("PenLab is not allowed to install apps yet, so nothing was installed.", NoteKind.INFO))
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
    consentWanted = null
  }

  private fun start(plugin: CatalogPlugin) {
    if (op != null) return
    val o = Op(plugin, update = installed.containsKey(plugin.packageName))
    op = o
    busy = Busy(plugin.packageName, Phase.Downloading(0f))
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
          main.post { if (op === o) busy = Busy(o.plugin.packageName, Phase.Downloading(f)) }
        }
      }
    val apk =
      when (result) {
        ApkDownload.Cancelled -> return fail(o, null)
        is ApkDownload.Failed -> return fail(o, Note(result.reason, NoteKind.ERROR))
        is ApkDownload.Ok -> result.file.also { o.apk = it }
      }
    if (o.cancelled) return fail(o, null)
    main.post { if (op === o) busy = Busy(o.plugin.packageName, Phase.Preparing) }
    checkArchive(o.plugin, apk)?.let { return fail(o, Note(it, NoteKind.WARNING)) }
    try {
      o.sessionId = CatalogInstaller.createSession(app, o.plugin.packageName, apk.length())
      if (o.cancelled) {
        CatalogInstaller.abandon(app, o.sessionId)
        return fail(o, null)
      }
      CatalogInstaller.commit(app, o.sessionId, apk)
      main.post { if (op === o) busy = Busy(o.plugin.packageName, Phase.WithAndroid) }
    } catch (e: Exception) {
      fail(o, Note("Could not hand the plugin to Android's installer.", NoteKind.ERROR))
    }
  }

  /** From the background thread: [finish] on the main thread. */
  private fun fail(o: Op, note: Note?) {
    main.post { finish(o, note) }
  }

  /**
   * Before Android sees it: the file must be the package the catalog lists, signed with the certificate it
   * lists. The SHA-256 already ties the file to the index; this catches an index whose fields disagree with
   * its own file, before the user is asked anything. Null when fine.
   */
  private fun checkArchive(plugin: CatalogPlugin, apk: File): String? {
    val (pkg, signers) = CatalogInstaller.archive(app, apk) ?: return "Android cannot read the download as an app, so it was not installed."
    if (pkg != plugin.packageName) return "The download is a different app ($pkg) than the plugin list says, so it was not installed."
    // Empty: Android could not read the certificates from the file; they are checked again after install.
    if (signers.isNotEmpty() && !CatalogChecks.signerMatches(plugin, signers)) {
      return "The download is not signed with the key the plugin list names, so it was not installed."
    }
    return null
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
          busy = Busy(o.plugin.packageName, Phase.WithAndroid)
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
        if (signerOk && !o.update) consentWanted = pkg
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
  }
}
