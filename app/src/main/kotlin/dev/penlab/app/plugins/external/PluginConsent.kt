package dev.penlab.app.plugins.external

import android.content.Context
import dev.penlab.sdk.PenLabBridge

/**
 * What the user agreed to when switching a plugin on: the sensitive things it could reach then ([ConsentScope]) and the
 * SHA-256 digests (hex) of the certificate(s) it was signed with. Empty [certificates] means they could not be read then.
 */
data class ConsentRecord(val sensitive: Set<String>, val certificates: Set<String>)

/** A saved consent: one with a [ConsentRecord], or one from before PenLab kept records (0.1.4 and older). */
sealed interface StoredConsent {
  /** "Consented" with nothing about what to: adopts what the plugin is when next seen ([PluginConsent.migrate]). */
  data object Legacy : StoredConsent

  data class Given(val record: ConsentRecord) : StoredConsent
}

/**
 * A plugin app as installed now, as far as consent goes: [sensitive] is [ConsentScope.of] its manifest, [currentCertificates]
 * what it is signed with now, [knownCertificates] those plus the earlier certificates its signing lineage proves it rotated
 * from (Android key rotation).
 */
data class ConsentSubject(
  val pkg: String,
  val trusted: Boolean,
  val sensitive: Set<String>,
  val currentCertificates: Set<String>,
  val knownCertificates: Set<String> = currentCertificates,
)

/** Where a plugin's on/off choice and consent are remembered (by package name). */
interface ConsentStore {
  /** The user's switch for [pkg], or null if never touched. */
  fun enabled(pkg: String): Boolean?

  fun setEnabled(pkg: String, enabled: Boolean)

  /** What the user consented to for [pkg], or null if never. */
  fun consent(pkg: String): StoredConsent?

  fun setConsent(pkg: String, record: ConsentRecord)
}

/** What flipping a plugin's switch needs. */
sealed interface ConsentStep {
  /** Just do it: set the switch to [on]. */
  class Apply(val on: Boolean) : ConsentStep

  /** Show the consent dialog first; apply only if the user accepts. */
  data object AskConsent : ConsentStep
}

/** The things a consent covers. The consent dialog (SettingsSheet's pluginConsentText) names each of them. */
object ConsentScope {
  const val PAGE_CAPTURE = "pageCapture"
  const val FOLDER_NOTEBOOKS = "folderNotebooks"
  const val PERMISSION = "permission:"

  /**
   * The sensitive reach of a plugin with [manifest]: page capture, reading notebook names in a folder, and each permission
   * it declares. Gaining any of these asks again. Page actions, importers, screens and the like are not listed: every
   * plugin "receives what you give it and can add things to your pages", which the dialog says for all of them.
   */
  fun of(manifest: ExternalManifest?): Set<String> {
    if (manifest == null) return emptySet()
    val caps = manifest.capabilities
    return buildSet {
      if (caps.any { it is CapabilityDecl.PageCaptureDecl }) add(PAGE_CAPTURE)
      if (caps.any { it is CapabilityDecl.ScreenDecl && PenLabBridge.INPUT_FOLDER_NOTEBOOKS in it.inputs }) add(FOLDER_NOTEBOOKS)
      manifest.permissions.forEach { add(PERMISSION + it) }
    }
  }
}

/**
 * Who is switched on. A plugin signed with PenLab's own certificate ("Trusted") is on until the user switches it off; any
 * other plugin is off until the user switches it on, which goes through a consent dialog naming what it can reach.
 *
 * The consent is for the plugin as it was then: its sensitive reach and its signing certificate. A plugin that gains
 * something sensitive (page capture, say) or comes signed by another certificate is off again until the user agrees
 * again. A certificate the plugin proves it rotated from (Android's signing lineage) still counts as the same developer.
 * Consents saved before PenLab kept records are taken as covering the plugin as it is when first seen after the update
 * ([migrate]): nobody is asked again just because PenLab was updated.
 */
class PluginConsent(private val store: ConsentStore) {
  fun isEnabled(s: ConsentSubject): Boolean {
    val choice = store.enabled(s.pkg)
    if (s.trusted) return choice ?: true
    return choice == true && covers(store.consent(s.pkg), s)
  }

  /** The user had [s] on, but it changed since (new sensitive reach or certificate): it is off until they agree again. */
  fun changedSinceConsent(s: ConsentSubject): Boolean {
    if (s.trusted || store.enabled(s.pkg) != true) return false
    val stored = store.consent(s.pkg) ?: return false
    return !covers(stored, s)
  }

  /** What to do when the user asks to set [s]'s switch to [wantOn]. Switching off never asks. */
  fun step(s: ConsentSubject, wantOn: Boolean): ConsentStep =
    if (wantOn && !s.trusted && !covers(store.consent(s.pkg), s)) ConsentStep.AskConsent else ConsentStep.Apply(wantOn)

  fun apply(pkg: String, on: Boolean) = store.setEnabled(pkg, on)

  /** The user accepted the dialog for [s] as it is now: remembered, and the plugin is switched on. */
  fun accept(s: ConsentSubject) {
    store.setConsent(s.pkg, ConsentRecord(s.sensitive, s.currentCertificates))
    store.setEnabled(s.pkg, true)
  }

  /**
   * A consent from before PenLab kept records becomes one for [s] as it is now (once, the first time it is seen after the
   * update). Call it with a plugin whose manifest could be read; on the main thread, not on a binder thread's read path.
   */
  fun migrate(s: ConsentSubject) {
    // Without its certificate the record would match any certificate for good: leave it for the next scan.
    if (s.currentCertificates.isEmpty()) return
    if (store.consent(s.pkg) == StoredConsent.Legacy) store.setConsent(s.pkg, ConsentRecord(s.sensitive, s.currentCertificates))
  }

  companion object {
    /** Whether [stored] covers [s] as it is now. */
    fun covers(stored: StoredConsent?, s: ConsentSubject): Boolean =
      when (stored) {
        null -> false
        StoredConsent.Legacy -> true // until migrate() records what it covers
        is StoredConsent.Given -> {
          val r = stored.record
          // The certificates consented to must all still be the plugin's (now, or proven earlier in its lineage); if they
          // could not be read at the time, only the reach is compared.
          val sameDeveloper = r.certificates.isEmpty() || s.knownCertificates.containsAll(r.certificates)
          sameDeveloper && r.sensitive.containsAll(s.sensitive)
        }
      }
  }
}

/** [ConsentStore] in a private SharedPreferences file, so the choice survives restarts. */
class PrefsConsentStore(context: Context) : ConsentStore {
  private val prefs = context.getSharedPreferences("plugins", Context.MODE_PRIVATE)

  override fun enabled(pkg: String): Boolean? = if (prefs.contains("enabled.$pkg")) prefs.getBoolean("enabled.$pkg", false) else null

  override fun setEnabled(pkg: String, enabled: Boolean) = prefs.edit().putBoolean("enabled.$pkg", enabled).apply()

  override fun consent(pkg: String): StoredConsent? {
    val certs = prefs.getStringSet("consent.certs.$pkg", null)
    if (certs != null) return StoredConsent.Given(ConsentRecord(prefs.getStringSet("consent.sensitive.$pkg", null).orEmpty().toSet(), certs.toSet()))
    return if (prefs.getBoolean("consented.$pkg", false)) StoredConsent.Legacy else null // the key 0.1.4 and older wrote
  }

  override fun setConsent(pkg: String, record: ConsentRecord) =
    prefs.edit()
      .putStringSet("consent.sensitive.$pkg", record.sensitive)
      .putStringSet("consent.certs.$pkg", record.certificates)
      .putBoolean("consented.$pkg", true) // kept, so an older PenLab installed over this one still sees the consent
      .apply()
}
