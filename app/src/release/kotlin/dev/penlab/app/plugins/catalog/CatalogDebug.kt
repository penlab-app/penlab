package dev.penlab.app.plugins.catalog

import android.content.Context

/**
 * Release builds: the catalog always reads the real index (UrlPolicy.INDEX_URL). The debug twin in
 * src/debug lets a tester point it elsewhere; nothing of that exists in a release build.
 */
object CatalogDebug {
  const val AVAILABLE = false

  @Suppress("UNUSED_PARAMETER")
  fun indexUrl(context: Context): String? = null

  @Suppress("UNUSED_PARAMETER")
  fun setIndexUrl(context: Context, url: String?) = Unit
}
