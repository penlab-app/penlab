// A frozen copy of app/src/main/kotlin/dev/penlab/app/plugins/catalog/CatalogIndex.kt as released in PenLab 0.1.3
// and 0.1.4 (identical in both; `git show v0.1.4:<that path>`), moved to its own package so it can sit next to
// today's reader. It exists only so CatalogBackwardsCompatTest can prove that index.json files made today still read
// on those releases. Never edit it: it stands for code that is already on people's tablets. Changes below the
// header: the package line, and an import of UrlPolicy (same package in the original).
package dev.penlab.app.plugins.catalog.legacy

import dev.penlab.app.plugins.catalog.UrlPolicy
import dev.penlab.sdk.PenLabBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * One plugin the catalog offers, as listed in `index.json` (made by the plugins repository's CI).
 * Hex values are stored lower-case without separators, so comparing them is a plain `==`.
 */
data class CatalogPlugin(
  val packageName: String,
  /** The plugin id from its manifest; informational (PenLab finds plugins by package). May be empty. */
  val pluginId: String,
  val name: String,
  /** One line saying what it adds. May be empty. */
  val summary: String,
  val versionCode: Long,
  val versionName: String,
  /** The APK's address; always passes [UrlPolicy.allowsListed]. */
  val url: String,
  /** SHA-256 of the APK file. */
  val sha256: String,
  val sizeBytes: Long,
  /** SHA-256 of the certificate the APK is signed with (what `apksigner verify --print-certs` prints). */
  val signingCertSha256: String,
  /** The lowest bridge API version the plugin works with. */
  val minHostApi: Int,
)

/** What reading `index.json` gave. */
sealed interface CatalogParse {
  /**
   * A usable list. [skipped] entries were malformed or pointed somewhere not allowed (left out quietly:
   * one broken entry should not hide the others); [needNewerPenLab] entries want a newer bridge API.
   */
  data class Ok(val release: String, val plugins: List<CatalogPlugin>, val skipped: Int, val needNewerPenLab: Int) : CatalogParse

  /** The file is in a newer format than this PenLab reads: the user should update PenLab. */
  data object NeedsNewerPenLab : CatalogParse

  /** Not a catalog at all (not JSON, no format version, no plugin list). */
  data class Rejected(val reason: String) : CatalogParse
}

/**
 * Reads the catalog file. Strict about what matters for safety (addresses, hashes, sizes, package
 * names), relaxed about everything else: unknown fields are ignored so the CI can add some later
 * without breaking older PenLabs, and optional text fields fall back to something sensible.
 */
object CatalogIndex {
  /** The only format this PenLab reads. A file with a higher number gets [CatalogParse.NeedsNewerPenLab]. */
  const val FORMAT_VERSION = 1

  /** index.json is a few KB; anything far bigger is not ours. */
  const val MAX_INDEX_BYTES = 256L * 1024

  /** A plugin APK is a few MB; the cap keeps a bad entry from filling the tablet. */
  const val MAX_APK_BYTES = 150L * 1024 * 1024

  private const val MAX_NAME = 60
  private const val MAX_SUMMARY = 160
  private val PACKAGE = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$""")

  /**
   * [hostApi] is the bridge version this PenLab speaks ([PenLabBridge.API_VERSION]); entries asking for
   * more are counted, not listed. [ownPackage] (PenLab's own id) is never offered as a plugin.
   */
  fun parse(
    json: String,
    policy: UrlPolicy = UrlPolicy.Production,
    hostApi: Int = PenLabBridge.API_VERSION,
    ownPackage: String? = null,
  ): CatalogParse {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return CatalogParse.Rejected("not a JSON object")
    val format = intOrNull(root.opt("formatVersion")) ?: return CatalogParse.Rejected("no formatVersion")
    if (format > FORMAT_VERSION) return CatalogParse.NeedsNewerPenLab
    if (format < 1) return CatalogParse.Rejected("formatVersion $format")
    val list = root.opt("plugins") as? JSONArray ?: return CatalogParse.Rejected("no plugins list")

    val plugins = ArrayList<CatalogPlugin>()
    val seen = HashSet<String>()
    var skipped = 0
    var tooNew = 0
    for (i in 0 until list.length()) {
      val entry = list.opt(i) as? JSONObject
      val plugin = entry?.let { entry(it, policy) }
      when {
        plugin == null -> skipped++
        plugin.packageName == ownPackage -> skipped++
        plugin.minHostApi > hostApi -> tooNew++
        !seen.add(plugin.packageName) -> skipped++ // listed twice: the first one wins
        else -> plugins += plugin
      }
    }
    return CatalogParse.Ok(root.optString("release"), plugins, skipped, tooNew)
  }

  /** One entry, or null when anything that matters is missing or wrong. */
  private fun entry(o: JSONObject, policy: UrlPolicy): CatalogPlugin? {
    val pkg = text(o, "packageName")?.takeIf { PACKAGE.matches(it) } ?: return null
    val name = text(o, "name")?.take(MAX_NAME) ?: return null
    val versionCode = longOrNull(o.opt("versionCode"))?.takeIf { it > 0 } ?: return null
    val url = text(o, "url")?.takeIf(policy::allowsListed) ?: return null
    val sha = hex(text(o, "sha256")) ?: return null
    val size = longOrNull(o.opt("sizeBytes"))?.takeIf { it in 1..MAX_APK_BYTES } ?: return null
    val cert = hex(text(o, "signingCertSha256")) ?: return null
    val minHostApi = if (o.has("minHostApi")) intOrNull(o.opt("minHostApi")) ?: return null else 1
    return CatalogPlugin(
      packageName = pkg,
      pluginId = text(o, "pluginId").orEmpty(),
      name = name,
      summary = text(o, "summary").orEmpty().take(MAX_SUMMARY),
      versionCode = versionCode,
      versionName = text(o, "versionName")?.take(MAX_NAME) ?: versionCode.toString(),
      url = url,
      sha256 = sha,
      sizeBytes = size,
      signingCertSha256 = cert,
      minHostApi = minHostApi,
    )
  }

  /**
   * A SHA-256 written as 64 hex digits, lower-cased; colons are dropped first so the form keytool and
   * apksigner print (`AB:CD:...`) is accepted too. Null for anything else.
   */
  fun hex(raw: String?): String? {
    val h = raw?.replace(":", "")?.trim()?.lowercase() ?: return null
    return h.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
  }

  /** A trimmed, single-line string field, or null when it is missing, not a string, or blank. */
  private fun text(o: JSONObject, key: String): String? =
    (o.opt(key) as? String)?.replace(Regex("""\s+"""), " ")?.trim()?.ifEmpty { null }

  /**
   * A whole number (JSON numbers only: "12" as a string is not a version code). Android's org.json gives
   * Int/Long/Double, the desktop one used by unit tests may give BigDecimal, hence the general branch.
   */
  private fun longOrNull(v: Any?): Long? =
    when (v) {
      is Int -> v.toLong()
      is Long -> v
      is Number -> v.toDouble().takeIf { it % 1.0 == 0.0 && kotlin.math.abs(it) <= 9.0e15 }?.toLong()
      else -> null
    }

  private fun intOrNull(v: Any?): Int? = longOrNull(v)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
}
