package dev.penlab.app.plugins.catalog

import java.net.URI

/**
 * Which addresses the plugin catalog may fetch. Everything the catalog downloads is code that ends up
 * installed, so the list is short and exact: the plugins repository's own release pages on github.com,
 * and the two hosts GitHub hands release files out from.
 *
 * Two questions, kept apart on purpose:
 * - [allowsListed]: may the index (or the index URL itself) name this address? Only the repository.
 * - [allowsHop]: may a redirect lead here? The repository, or GitHub's file hosts. GitHub answers a
 *   release download with a 302 to a signed, short-lived URL on `release-assets.githubusercontent.com`
 *   (older releases used `objects.githubusercontent.com`), so both are allowed as redirect targets
 *   only; an index entry that names them directly is refused.
 *
 * Parsing uses java.net.URI (not android.net.Uri) so the rules run in plain JVM unit tests.
 */
class UrlPolicy private constructor(private val listed: List<Rule>, private val hops: List<Rule>) {
  /** One allowed place: scheme(s), exact host, port (-1 = the scheme's default) and a path prefix. */
  private data class Rule(val schemes: Set<String>, val host: String, val port: Int, val pathPrefix: String) {
    fun matches(u: Parts): Boolean =
      u.scheme in schemes && u.host == host && u.port == port && u.path.startsWith(pathPrefix)
  }

  /** The parts of a URL that matter here, normalised (lower-case scheme and host, default port as -1). */
  private data class Parts(val scheme: String, val host: String, val port: Int, val path: String)

  fun allowsListed(url: String): Boolean = parts(url)?.let { p -> listed.any { it.matches(p) } } == true

  fun allowsHop(url: String): Boolean = parts(url)?.let { p -> hops.any { it.matches(p) } } == true

  companion object {
    /** Where the catalog lives: the newest release of the plugins repository always has this file. */
    const val INDEX_URL = "https://github.com/penlab-app/plugins/releases/latest/download/index.json"

    private val REPO = Rule(setOf("https"), "github.com", -1, "/penlab-app/plugins/")
    private val CDN =
      listOf(
        Rule(setOf("https"), "release-assets.githubusercontent.com", -1, "/"),
        Rule(setOf("https"), "objects.githubusercontent.com", -1, "/"),
      )

    /** The policy every normal build uses. */
    val Production = UrlPolicy(listed = listOf(REPO), hops = listOf(REPO) + CDN)

    /**
     * Debug builds only (see CatalogDebug): the production rules plus the origin (scheme, host, port)
     * of [overrideUrl], any path, so a test index on a laptop can list test APKs next to it. Plain
     * http is accepted here because a local test server has no certificate. Null when [overrideUrl]
     * is not a usable http(s) address.
     */
    fun withTestOrigin(overrideUrl: String): UrlPolicy? {
      val p = parts(overrideUrl) ?: return null
      val origin = Rule(setOf(p.scheme), p.host, p.port, "/")
      return UrlPolicy(listed = listOf(REPO, origin), hops = listOf(REPO, origin) + CDN)
    }

    /**
     * Null for anything that is not a plain absolute http(s) URL: user info (`github.com@evil.com`),
     * a missing host, dot segments or encoded dots/slashes in the path (a way to climb out of
     * `/penlab-app/plugins/`). Whether http is acceptable is up to the rules (only the test origin is).
     */
    private fun parts(url: String): Parts? {
      val u = runCatching { URI(url.trim()) }.getOrNull() ?: return null
      if (u.isOpaque || u.rawUserInfo != null) return null
      val scheme = u.scheme?.lowercase() ?: return null
      if (scheme != "https" && scheme != "http") return null
      val host = u.host?.lowercase() ?: return null
      val defaultPort = if (scheme == "https") 443 else 80
      val port = if (u.port == defaultPort) -1 else u.port
      val path = u.rawPath.orEmpty()
      if (path.split('/').any { it == "." || it == ".." }) return null
      if (Regex("%(2e|2f|5c)", RegexOption.IGNORE_CASE).containsMatchIn(path) || '\\' in path) return null
      return Parts(scheme, host, port, path)
    }
  }
}
