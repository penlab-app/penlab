package dev.penlab.app.plugins.catalog

import android.content.Context

/**
 * Debug builds only (src/debug; the release twin in src/release has no override): lets a tester point the
 * catalog at another index.json, such as one served from a laptop, without the real plugins repository.
 * The address is typed into the field at the bottom of "Get plugins" and kept in a private preference.
 * UrlPolicy.withTestOrigin then also allows that address's origin (and plain http, which src/debug's
 * manifest permits) for the APKs it lists.
 */
object CatalogDebug {
  const val AVAILABLE = true

  private fun prefs(context: Context) = context.getSharedPreferences("catalog-debug", Context.MODE_PRIVATE)

  /** The test index address, or null for the real catalog. */
  fun indexUrl(context: Context): String? = prefs(context).getString("indexUrl", null)?.trim()?.ifEmpty { null }

  fun setIndexUrl(context: Context, url: String?) {
    prefs(context).edit().putString("indexUrl", url?.trim().orEmpty()).apply()
  }
}
