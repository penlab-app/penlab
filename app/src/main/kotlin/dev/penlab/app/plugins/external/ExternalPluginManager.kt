package dev.penlab.app.plugins.external

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import dev.penlab.app.plugins.PluginRegistry
import dev.penlab.sdk.PenLabBridge
import java.io.File
import java.util.concurrent.Executor

/** A plugin app found on the device: its manifest (or why it is unusable), who it is, and whether it shares PenLab's certificate. */
class DiscoveredPlugin(
  val packageName: String,
  val serviceName: String,
  /** The manifest, or null when [problem] says why not. */
  val manifest: ExternalManifest?,
  val problem: String?,
  /** Signed with the same certificate as PenLab. */
  val trusted: Boolean,
  /** Loaded capability icons keyed by manifest drawable name. */
  val icons: Map<String, ImageBitmap> = emptyMap(),
  /** SHA-256 (hex) of the certificate(s) it is signed with now; empty if they could not be read. */
  val currentCertificates: Set<String> = emptySet(),
  /** [currentCertificates] plus the earlier ones its signing lineage proves it rotated from. */
  val knownCertificates: Set<String> = currentCertificates,
) {
  /** This plugin as [PluginConsent] sees it. */
  fun consentSubject() = ConsentSubject(packageName, trusted, ConsentScope.of(manifest), currentCertificates, knownCertificates)
}

/** What Settings → Plugins shows for one plugin. */
class PluginRow(
  val packageName: String,
  val name: String,
  /** "Word count · page action" per capability. */
  val capabilities: List<String>,
  /** The permissions the plugin declares. */
  val permissions: List<String>,
  val trusted: Boolean,
  /** The user's saved choice (trusted default included), whatever happened this session. */
  val enabled: Boolean,
  /**
   * Crashed or timed out this session: off until PenLab restarts or the user presses "Try again".
   * Kept apart from [enabled], which is only the user's saved choice and survives a crash.
   */
  val switchedOff: Boolean,
  /** Why it cannot be used (another bridge version, a broken manifest), or null. */
  val problem: String?,
  /** True if any declared screen asks for `folderNotebooks` (reads notebook names in the folder it opens from). */
  val readsFolderNotebooks: Boolean = false,
  /** The plugin declares a settings screen (manifest `settings`): the row shows a Settings button while the plugin is on. */
  val hasSettings: Boolean = false,
  /** The plugin declares `pageCapture`: it may have PenLab draw the open page into its own video while it records. */
  val capturesPage: Boolean = false,
  /** The user had it on, but it gained something sensitive or a new certificate since: off until they agree again. */
  val changedSinceConsent: Boolean = false,
) {
  /** What the switch shows: on only if the user wants it AND it is not crashed right now. */
  val switchOn: Boolean get() = enabled && !switchedOff

  /** Whether the switch can be flipped: not while it is crashed (use [canRetry]) or unusable. */
  val switchEnabled: Boolean get() = problem == null && !switchedOff

  /** Show "Try again": the user wants it on and it crashed this session. */
  val canRetry: Boolean get() = enabled && switchedOff

  /** Show the Settings button: it declares a settings screen and is on (an off plugin's screens are not hosted). */
  val canOpenSettings: Boolean get() = hasSettings && switchOn && problem == null
}

/** Finds plugin apps: every exported service with the `dev.penlab.PLUGIN` action (PenLab's manifest asks for visibility of those with `<queries>`). */
class PluginScanner(private val context: Context) {
  fun scan(): List<DiscoveredPlugin> = discover(context.packageManager.queryIntentServices(Intent(PenLabBridge.ACTION), PackageManager.GET_META_DATA), withIcons = true)

  /**
   * The plugin apps among [packages] only, without icons: what [dev.penlab.app.plugins.host.PageCaptureService] reads for
   * the app that calls it (a binder thread; nothing here touches the screen).
   */
  fun scanPackages(packages: Collection<String>): List<DiscoveredPlugin> =
    discover(packages.flatMap { context.packageManager.queryIntentServices(Intent(PenLabBridge.ACTION).setPackage(it), PackageManager.GET_META_DATA) }, withIcons = false)

  @Suppress("DEPRECATION")
  private fun discover(found: List<android.content.pm.ResolveInfo>, withIcons: Boolean): List<DiscoveredPlugin> {
    val pm = context.packageManager
    return found
      .mapNotNull { it.serviceInfo }
      .filter { it.exported && it.packageName != context.packageName }
      .map { si ->
        val trusted = pm.checkSignatures(context.packageName, si.packageName) == PackageManager.SIGNATURE_MATCH
        val (current, known) = certificates(si.packageName)
        val resource = si.metaData?.getInt(PenLabBridge.META_MANIFEST, 0) ?: 0
        if (resource == 0) {
          DiscoveredPlugin(si.packageName, si.name, null, "no ${PenLabBridge.META_MANIFEST} meta-data", trusted, currentCertificates = current, knownCertificates = known)
        } else {
          val text =
            try {
              pm.getResourcesForApplication(si.applicationInfo).openRawResource(resource).use { dev.penlab.sdk.PluginFiles.readLimited(it, MAX_MANIFEST_BYTES) }.toString(Charsets.UTF_8)
            } catch (e: Exception) {
              Log.w(TAG, "Cannot read the manifest of ${si.packageName}", e)
              null
            }
          when (val parsed = text?.let(ManifestParser::parse)) {
            null -> DiscoveredPlugin(si.packageName, si.name, null, "the manifest could not be read", trusted, currentCertificates = current, knownCertificates = known)
            is ManifestParse.Rejected -> DiscoveredPlugin(si.packageName, si.name, null, parsed.reason, trusted, currentCertificates = current, knownCertificates = known)
            is ManifestParse.Ok -> {
              val icons: Map<String, ImageBitmap> = if (!withIcons) emptyMap() else buildMap {
                for (cap in parsed.manifest.capabilities) {
                  val iconName = cap.icon ?: continue
                  if (iconName !in this) {
                    ExternalPluginIcons.load(context, si.packageName, iconName)?.let { put(iconName, it) }
                  }
                }
              }
              DiscoveredPlugin(si.packageName, si.name, parsed.manifest, null, trusted, icons, current, known)
            }
          }
        }
      }
      .sortedBy { it.packageName }
  }

  /**
   * The SHA-256s of [pkg]'s signing certificates: (current, current plus those its lineage proves it rotated from). With
   * several signers, all of them are current. Empty sets if Android does not say.
   */
  private fun certificates(pkg: String): Pair<Set<String>, Set<String>> {
    val si = runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo }.getOrNull()
      ?: return emptySet<String>() to emptySet()
    fun hex(sig: android.content.pm.Signature) = dev.penlab.app.plugins.catalog.CatalogChecks.sha256Hex(sig.toByteArray())
    if (si.hasMultipleSigners()) {
      val all = si.apkContentsSigners.orEmpty().map(::hex).toSet()
      return all to all
    }
    // Oldest first, the current certificate last.
    val history = si.signingCertificateHistory.orEmpty().map(::hex)
    return setOfNotNull(history.lastOrNull()) to history.toSet()
  }

  private companion object {
    const val TAG = "PluginScanner"
    const val MAX_MANIFEST_BYTES = 256L * 1024
  }
}

/**
 * Keeps the registry's plugin apps in step with the device: [rescan] looks for plugin apps (on resume, when
 * Settings → Plugins opens, when a package is added or removed), applies the user's switches, and swaps the
 * enabled ones into the [PluginRegistry]. Menus read [version] so they redraw after a swap.
 */
class ExternalPluginManager(
  private val context: Context,
  private val registry: PluginRegistry,
  private val consent: PluginConsent,
  private val worker: Executor,
  private val scanner: PluginScanner = PluginScanner(context),
  private val transportFor: (ComponentName) -> PluginTransport = { BoundServiceTransport(context, it) },
) {
  private val main = Handler(Looper.getMainLooper())
  private val env = ExternalEnv(File(context.cacheDir, "plugin-io"))
  private var discovered: List<DiscoveredPlugin> = emptyList()

  /** [discovered] is a real scan (before the first one, an empty list must not stop a running page capture). Main thread. */
  private var hasScanned = false

  init {
    // A crash switch-off happens inside a call, on any thread: a page capture the plugin started must stop as well.
    registry.onSwitchedOff = { main.post(::syncPageCapture) }
  }

  /** What Settings lists. */
  var rows by mutableStateOf<List<PluginRow>>(emptyList())
    private set

  /** Bumped whenever the set of hosted plugins changes (read it in composition to redraw menus). */
  var version by mutableIntStateOf(0)
    private set

  /** The folder for scratch files (`cache/plugin-io`): leftover sessions are purged. */
  val ioRoot: File get() = env.ioRoot

  /** Looks for plugin apps now (off the main thread) and applies the result on the main thread. */
  fun rescan() {
    ExternalPluginIcons.clear()
    worker.execute {
      val scanned =
        try {
          IoSession.purge(env.ioRoot)
          scanner.scan()
        } catch (e: Exception) {
          Log.e(TAG, "Plugin scan failed", e)
          return@execute
        }
      main.post {
        discovered = scanned
        hasScanned = true
        apply()
      }
    }
  }

  /** The user flipped [pkg]'s switch. Returns false if a consent dialog must be shown first ([accept] finishes it). */
  fun setEnabled(pkg: String, on: Boolean): Boolean {
    val plugin = discovered.firstOrNull { it.packageName == pkg } ?: return true
    return when (val step = consent.step(plugin.consentSubject(), on)) {
      is ConsentStep.Apply -> {
        consent.apply(pkg, step.on)
        apply()
        true
      }
      ConsentStep.AskConsent -> false
    }
  }

  /** "Try again": clears [pkg]'s session crash flag (the user's choice is untouched) and rescans. */
  fun retry(pkg: String) {
    discovered.firstOrNull { it.packageName == pkg }?.manifest?.id?.let(registry::reenable)
    apply()
    rescan()
  }

  /**
   * Switches [pkg] off whatever its signature says: the catalog installed it, but its certificate is not
   * the one the catalog lists, so it must not start on its own (a Trusted plugin otherwise would, and an
   * old consent kept by package name would too). The user can still switch it on in Settings.
   */
  fun holdOff(pkg: String) {
    consent.apply(pkg, false)
    apply()
  }

  /** The user accepted [pkg]'s consent dialog. */
  fun accept(pkg: String) {
    val plugin = discovered.firstOrNull { it.packageName == pkg } ?: return
    consent.accept(plugin.consentSubject())
    apply()
  }

  /** Recomputes [rows] and swaps the enabled plugins into the registry. Main thread. */
  private fun apply() {
    // Consents saved before PenLab kept records cover each plugin as it is now (once): nobody is asked again for that.
    if (hasScanned) discovered.filter { it.manifest != null }.forEach { consent.migrate(it.consentSubject()) }
    val enabled = discovered.filter { it.manifest != null && consent.isEnabled(it.consentSubject()) }
    registry.replaceExternal(
      enabled.map { ExternalPlugin(it.manifest!!, it.packageName, transportFor(ComponentName(it.packageName, it.serviceName)), env, it.icons) }
    )
    // The registry skips a plugin whose id an earlier one already uses; say so on its row instead of
    // leaving its switch on with nothing happening (a copied sample-plugin that kept the sample's id).
    val duplicates = PluginRows.duplicateIdProblems(enabled)
    rows = discovered.map {
      val subject = it.consentSubject()
      PluginRows.row(it, consent.isEnabled(subject), it.manifest?.id?.let(registry::isSwitchedOff) == true, duplicates[it.packageName], consent.changedSinceConsent(subject))
    }
    version++
    syncPageCapture()
  }

  /** Tells page capture which plugins may still capture, so one switched off (or crashed) stops recording the page. Main thread. */
  private fun syncPageCapture() {
    if (!hasScanned) return
    val ids = discovered.mapNotNull { it.manifest?.id }
    val mayCapture = discovered
      .filter { p -> p.manifest?.capabilities.orEmpty().any { it is CapabilityDecl.PageCaptureDecl } && consent.isEnabled(p.consentSubject()) }
      .mapNotNull { it.manifest?.id }
      .filter(registry::isEnabled)
      .toSet()
    dev.penlab.app.plugins.host.PageCaptureHost.pluginsChanged(mayCapture, ids.filter(registry::isSwitchedOff).toSet())
  }

  private companion object {
    const val TAG = "ExternalPlugins"
  }
}

/** Turning discovered plugins into what Settings shows. */
object PluginRows {
  /**
   * For each plugin in [plugins] (in load order) whose manifest id an earlier one already uses: the
   * problem to show on its row. The registry loads only the first of them.
   */
  fun duplicateIdProblems(plugins: List<DiscoveredPlugin>): Map<String, String> {
    val firstById = HashMap<String, DiscoveredPlugin>()
    val problems = HashMap<String, String>()
    for (p in plugins) {
      val id = p.manifest?.id ?: continue
      val first = firstById.putIfAbsent(id, p) ?: continue
      problems[p.packageName] = "uses the same id (\"$id\") as ${first.manifest?.name ?: first.packageName}; give it its own \"id\" in penlab_plugin.json"
    }
    return problems
  }

  fun row(plugin: DiscoveredPlugin, enabled: Boolean, switchedOff: Boolean, extraProblem: String? = null, changedSinceConsent: Boolean = false): PluginRow {
    val m = plugin.manifest
    val readsFolderNames = m?.capabilities.orEmpty().any {
      it is CapabilityDecl.ScreenDecl && PenLabBridge.INPUT_FOLDER_NOTEBOOKS in it.inputs
    }
    return PluginRow(
      packageName = plugin.packageName,
      name = m?.name ?: plugin.packageName,
      capabilities = m?.capabilities.orEmpty().map { "${it.label} · ${kindLabel(it)}" },
      permissions = m?.permissions.orEmpty(),
      trusted = plugin.trusted,
      enabled = enabled && m != null,
      switchedOff = switchedOff && enabled,
      problem = plugin.problem ?: extraProblem,
      readsFolderNotebooks = readsFolderNames,
      hasSettings = m?.settingsScreen != null,
      capturesPage = m?.capabilities.orEmpty().any { it is CapabilityDecl.PageCaptureDecl },
      changedSinceConsent = changedSinceConsent,
    )
  }

  private fun kindLabel(c: CapabilityDecl): String =
    when (c) {
      is CapabilityDecl.PageActionDecl -> "page action"
      is CapabilityDecl.ImporterDecl -> "importer"
      is CapabilityDecl.ScreenDecl -> "screen"
      is CapabilityDecl.RecogniserDecl -> "recogniser (not used yet)"
      is CapabilityDecl.MediaDecl -> "recording"
      is CapabilityDecl.PageCaptureDecl -> "page recording"
    }
}
