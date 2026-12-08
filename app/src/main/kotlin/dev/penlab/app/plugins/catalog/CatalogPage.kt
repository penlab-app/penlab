package dev.penlab.app.plugins.catalog

/**
 * What "Get plugins" shows for a plugin, decided here, free of Android and Compose, so the fallbacks are unit tested.
 * A plugin from an older index has no [CatalogListing]: its card and page are built from name and summary alone,
 * and sections the index says nothing about (permissions, what's new) are left out rather than guessed.
 */
object CatalogPage {
  /** The line under the name on a card: the listing's tagline, else the summary (may be empty). */
  fun cardLine(plugin: CatalogPlugin): String = plugin.listing?.tagline?.takeIf { it.isNotEmpty() } ?: plugin.summary

  /** The category label, or empty for none. */
  fun category(plugin: CatalogPlugin): String = plugin.listing?.category.orEmpty()

  /**
   * The page's About paragraphs: the listing's description, else nothing. The summary is not repeated here: the
   * page's header already shows it (as the card line), so a plugin without a description gets no About section.
   */
  fun paragraphs(plugin: CatalogPlugin): List<String> = plugin.listing?.description.orEmpty()

  /**
   * "What's new", only when the notes are for the version on offer: notes for "1.2" belong to 1.2.31 but not to
   * 1.3.2. The plugins repository already leaves stale notes out; this keeps a hand-edited index honest too.
   */
  fun whatsNew(plugin: CatalogPlugin): WhatsNew? = plugin.listing?.whatsNew?.takeIf { versionInSeries(plugin.versionName, it.version) }

  fun versionInSeries(versionName: String, series: String): Boolean = versionName == series || versionName.startsWith("$series.")

  /** What the page says about permissions. */
  sealed interface Permissions {
    data class Listed(val notes: List<PermissionNote>) : Permissions

    /** The listing says the plugin asks for none, in its own words. */
    data class None(val text: String) : Permissions

    /** The index does not say: the section is left out (a plugin without a listing could still ask for some). */
    data object Unknown : Permissions
  }

  fun permissions(plugin: CatalogPlugin): Permissions {
    val listing = plugin.listing ?: return Permissions.Unknown
    return when {
      listing.permissions.isNotEmpty() -> Permissions.Listed(listing.permissions)
      listing.noPermissions != null -> Permissions.None(listing.noPermissions)
      else -> Permissions.Unknown
    }
  }

  /** One row of the Details table. Most facts are one line; "Needs" has one line per requirement. */
  data class Fact(val label: String, val lines: List<String>) {
    constructor(label: String, value: String) : this(label, listOf(value))
  }

  /**
   * The Details table: version, size, last updated, what it needs, licence, package. [installedVersionName] adds what
   * is on the tablet when it differs from the offered version.
   */
  fun facts(plugin: CatalogPlugin, installedVersionName: String? = null): List<Fact> =
    buildList {
      add(Fact("Version", plugin.versionName))
      if (installedVersionName != null && installedVersionName != plugin.versionName) add(Fact("On this tablet", installedVersionName))
      add(Fact("Size", CatalogChecks.sizeLabel(plugin.sizeBytes)))
      plugin.listing?.updated?.let(::dayLabel)?.let { add(Fact("Updated", it)) }
      plugin.listing?.requirements?.takeIf { it.isNotEmpty() }?.let { add(Fact("Needs", it)) }
      plugin.listing?.license?.let { add(Fact("Licence", it)) }
      add(Fact("Package", plugin.packageName))
    }

  private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

  /** "2026-12-08" as "8 Dec 2026" (the app's English wording); null for anything that is not a real day. */
  fun dayLabel(day: String): String? {
    val parts = day.split('-').mapNotNull { it.toIntOrNull() }
    if (parts.size != 3) return null
    val (y, m, d) = parts
    if (m !in 1..12 || d !in 1..31) return null
    return "$d ${MONTHS[m - 1]} $y"
  }
}
