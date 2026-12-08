package dev.penlab.app.plugins.catalog

import org.json.JSONArray
import org.json.JSONObject

/**
 * A plugin's page in "Get plugins": the `store` object of its catalog entry. The plugins repository writes it from
 * each plugin's `store/listing.json` (next to the plugin's code), so the words are the plugin authors', not PenLab's.
 *
 * Everything here is optional. An entry without `store` (every index made before December 2026) has no listing and
 * the catalog shows the plugin's name and summary, as before. Nothing in a listing is trusted for installing: the
 * APK's address, hash, size and signer stay in [CatalogPlugin] and are checked exactly as they were.
 */
data class CatalogListing(
  /** One line for the card. Empty when the listing has none (the card then uses the summary). */
  val tagline: String = "",
  /** A short label such as "Recording". Empty when none. */
  val category: String = "",
  /** The page's paragraphs, in order. */
  val description: List<String> = emptyList(),
  /** "What it can do": one plain sentence each. */
  val features: List<String> = emptyList(),
  /** Each permission the plugin asks for, with what it is used for. */
  val permissions: List<PermissionNote> = emptyList(),
  /** Said instead of the permission list by a plugin that asks for none. Null when the listing does not say. */
  val noPermissions: String? = null,
  val whatsNew: WhatsNew? = null,
  /** What the plugin needs ("A 64-bit ARM tablet"), shown under Details. */
  val requirements: List<String> = emptyList(),
  val license: String? = null,
  /** An https address for the plugin's source, when it is published. */
  val sourceUrl: String? = null,
  /** The plugin's own colour (ARGB), carried from the index. Not drawn: the store uses PenLab's tokens only. */
  val accentArgb: Int? = null,
  val icon: CatalogImage? = null,
  val screenshots: List<CatalogImage> = emptyList(),
  /** Short silent example clips, shown before the screenshots (docs/plugins/store-clips.md). */
  val clips: List<CatalogClip> = emptyList(),
  /** The day the plugin last changed, as YYYY-MM-DD. */
  val updated: String? = null,
)

/** One permission in plain words: [name] as in the plugin's manifest ("microphone"), [label] for people, [why]. */
data class PermissionNote(val name: String, val label: String, val why: String)

/** Notes for one version series ([version] = "1.2" covers 1.2.31, 1.2.40, ...). */
data class WhatsNew(val version: String, val items: List<String>)

/** A picture of the release (icon or screenshot). Its address passed the catalog's URL policy. */
data class CatalogImage(val url: String, val width: Int, val height: Int, val caption: String = "")

/**
 * A short, silent example clip of the plugin at work. [url] (an MP4) and [poster] (a still of the finished result)
 * both passed the catalog's URL policy. The clip is downloaded only to a file named by [sha256] and kept only when
 * its size is exactly [bytes] and its SHA-256 matches, like an APK; the poster is a store picture.
 */
data class CatalogClip(
  val url: String,
  val poster: String,
  val width: Int,
  val height: Int,
  val bytes: Long,
  val sha256: String,
  val caption: String = "",
)

/**
 * Reads `store`. Lenient on purpose, and kept apart from the entry's own checks: a listing that is missing, of the
 * wrong type or broken in any field never hides the plugin; the bad field is dropped and the rest is kept. Picture
 * addresses must pass [UrlPolicy.allowsListed] like an APK's, so a listing cannot make PenLab fetch from elsewhere.
 */
object CatalogListingReader {
  private const val MAX_TAGLINE = 100
  private const val MAX_CATEGORY = 30
  private const val MAX_PARAGRAPHS = 6
  private const val MAX_PARAGRAPH = 900
  private const val MAX_ITEMS = 12
  private const val MAX_ITEM = 400
  private const val MAX_SHOTS = 8
  private const val MAX_IMAGE_SIDE = 8192
  private const val MAX_CLIPS = 4

  /** The plugins repository publishes clips of at most 1280 x 800 (either way round) and 1.5 MB. */
  private const val MAX_CLIP_LONG_SIDE = 1280
  private const val MAX_CLIP_SHORT_SIDE = 800
  const val MAX_CLIP_BYTES = 1_572_864L
  private val SHA256 = Regex("^[0-9a-f]{64}$")
  private val DAY = Regex("""^\d{4}-\d{2}-\d{2}$""")
  private val ACCENT = Regex("""^#[0-9a-fA-F]{6}$""")

  /** The listing in [raw] (the entry's `store` value), or null when there is nothing usable in it. */
  fun read(raw: Any?, policy: UrlPolicy): CatalogListing? {
    val o = raw as? JSONObject ?: return null
    return runCatching { listing(o, policy) }.getOrNull()?.takeUnless { it == CatalogListing() }
  }

  private fun listing(o: JSONObject, policy: UrlPolicy): CatalogListing =
    CatalogListing(
      tagline = text(o.opt("tagline"), MAX_TAGLINE).orEmpty(),
      category = text(o.opt("category"), MAX_CATEGORY).orEmpty(),
      description = texts(o.opt("description"), MAX_PARAGRAPHS, MAX_PARAGRAPH),
      features = texts(o.opt("features"), MAX_ITEMS, MAX_ITEM),
      permissions = objects(o.opt("permissions"), MAX_ITEMS).mapNotNull(::permission),
      noPermissions = text(o.opt("noPermissions"), MAX_ITEM),
      whatsNew = (o.opt("whatsNew") as? JSONObject)?.let(::whatsNew),
      requirements = texts(o.opt("requirements"), MAX_ITEMS, MAX_ITEM),
      license = text(o.opt("license"), MAX_ITEM),
      sourceUrl = text(o.opt("sourceUrl"), MAX_ITEM)?.takeIf { it.startsWith("https://") && ' ' !in it },
      accentArgb = text(o.opt("accent"), 7)?.takeIf(ACCENT::matches)?.let { (0xFF000000 or it.drop(1).toLong(16)).toInt() },
      icon = (o.opt("icon") as? JSONObject)?.let { image(it, policy) }?.takeIf { it.width == it.height },
      screenshots = objects(o.opt("screenshots"), MAX_SHOTS).mapNotNull { image(it, policy) },
      clips = objects(o.opt("clips"), MAX_CLIPS).mapNotNull { clip(it, policy) },
      updated = text(o.opt("updated"), 10)?.takeIf(DAY::matches),
    )

  private fun permission(o: JSONObject): PermissionNote? {
    val name = text(o.opt("name"), 40) ?: return null
    val why = text(o.opt("why"), MAX_ITEM) ?: return null
    return PermissionNote(name, text(o.opt("label"), 40) ?: name.replaceFirstChar { it.uppercase() }, why)
  }

  private fun whatsNew(o: JSONObject): WhatsNew? {
    val version = text(o.opt("version"), 20) ?: return null
    return texts(o.opt("items"), MAX_ITEMS, MAX_ITEM).takeIf { it.isNotEmpty() }?.let { WhatsNew(version, it) }
  }

  private fun image(o: JSONObject, policy: UrlPolicy): CatalogImage? {
    val url = text(o.opt("url"), 600)?.takeIf(policy::allowsListed) ?: return null
    val w = (o.opt("width") as? Number)?.toInt()?.takeIf { it in 1..MAX_IMAGE_SIDE } ?: return null
    val h = (o.opt("height") as? Number)?.toInt()?.takeIf { it in 1..MAX_IMAGE_SIDE } ?: return null
    return CatalogImage(url, w, h, text(o.opt("caption"), MAX_ITEM).orEmpty())
  }

  /** A clip entry, or null when any part of it is missing or out of range (the other clips are kept). */
  private fun clip(o: JSONObject, policy: UrlPolicy): CatalogClip? {
    val url = text(o.opt("url"), 600)?.takeIf(policy::allowsListed) ?: return null
    val poster = text(o.opt("poster"), 600)?.takeIf(policy::allowsListed) ?: return null
    val w = (o.opt("width") as? Number)?.toInt() ?: return null
    val h = (o.opt("height") as? Number)?.toInt() ?: return null
    if (minOf(w, h) < 1 || maxOf(w, h) > MAX_CLIP_LONG_SIDE || minOf(w, h) > MAX_CLIP_SHORT_SIDE) return null
    val bytes = (o.opt("bytes") as? Number)?.toLong()?.takeIf { it in 1..MAX_CLIP_BYTES } ?: return null
    val sha = (o.opt("sha256") as? String)?.trim()?.lowercase()?.takeIf(SHA256::matches) ?: return null
    return CatalogClip(url, poster, w, h, bytes, sha, text(o.opt("caption"), MAX_ITEM).orEmpty())
  }

  /** A trimmed string with runs of white space made one space, at most [max] characters; null when blank or not a string. */
  private fun text(v: Any?, max: Int): String? = (v as? String)?.replace(Regex("""\s+"""), " ")?.trim()?.ifEmpty { null }?.take(max)

  private fun texts(v: Any?, count: Int, max: Int): List<String> {
    val a = v as? JSONArray ?: return emptyList()
    return (0 until minOf(a.length(), count)).mapNotNull { text(a.opt(it), max) }
  }

  private fun objects(v: Any?, count: Int): List<JSONObject> {
    val a = v as? JSONArray ?: return emptyList()
    return (0 until minOf(a.length(), count)).mapNotNull { a.opt(it) as? JSONObject }
  }
}
