package dev.penlab.app.plugins.catalog

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/** What fetching the catalog file gave. */
sealed interface IndexFetch {
  class Ok(val json: String) : IndexFetch

  /** 404: the plugins repository has no release with an index yet. Not an error for the user. */
  data object NotPublished : IndexFetch

  /** No connection, GitHub down, a redirect somewhere not allowed, a file too big. */
  class Failed(val reason: String) : IndexFetch
}

/** What downloading one APK gave. */
sealed interface ApkDownload {
  /** [file] has exactly the size and SHA-256 the catalog lists. */
  class Ok(val file: File) : ApkDownload

  data object Cancelled : ApkDownload

  class Failed(val reason: String) : ApkDownload
}

/**
 * The catalog's network side. Privacy as in update/Updates.kt: anonymous GETs with a generic
 * User-Agent, no cookies, nothing about the user or the device. Not on the main thread.
 *
 * Unlike Updates.download, redirects are followed by hand: HttpURLConnection would follow one to any
 * host, and a catalog download must only ever come from GitHub (each hop is checked against
 * [policy]). Sizes are enforced while reading, not taken from Content-Length, which a server may omit
 * or get wrong.
 */
class CatalogDownloader(private val policy: UrlPolicy) {
  /** The connection in use, so [cancel] can drop it and unblock a read that waits on the network. */
  @Volatile private var live: HttpURLConnection? = null
  private val cancelled = AtomicBoolean(false)

  /** Stops a running [downloadApk] (any thread): it returns [ApkDownload.Cancelled] and leaves no file. */
  fun cancel() {
    cancelled.set(true)
    live?.disconnect()
  }

  fun fetchIndex(url: String): IndexFetch {
    if (!policy.allowsListed(url)) return IndexFetch.Failed("the catalog address is not allowed")
    return try {
      val c = open(url)
      try {
        when (c.responseCode) {
          404 -> IndexFetch.NotPublished
          in 200..299 -> {
            val bytes = c.inputStream.use { dev.penlab.sdk.PluginFiles.readLimited(it, CatalogIndex.MAX_INDEX_BYTES) }
            IndexFetch.Ok(bytes.toString(Charsets.UTF_8))
          }
          else -> IndexFetch.Failed("GitHub answered ${c.responseCode}")
        }
      } finally {
        c.disconnect()
      }
    } catch (e: IOException) {
      IndexFetch.Failed(e.message ?: "no connection")
    }
  }

  /**
   * A store picture (a plugin's icon or screenshot) as bytes, or null on any failure: a missing picture only leaves
   * a gap on the plugin's page. Same rules as everything else here: the address must be one the index may name,
   * every redirect is checked, and at most [maxBytes] are read.
   */
  fun fetchImage(url: String, maxBytes: Long = MAX_IMAGE_BYTES): ByteArray? {
    if (!policy.allowsListed(url)) return null
    return try {
      val c = open(url)
      try {
        if (c.responseCode in 200..299) c.inputStream.use { dev.penlab.sdk.PluginFiles.readLimited(it, maxBytes) } else null
      } finally {
        c.disconnect()
      }
    } catch (e: IOException) {
      null
    }
  }

  /**
   * A listing's example clip as a file in [dir], or null on any failure (the page then keeps the poster). Checked like
   * an APK, not like a picture: the file is named by the listed SHA-256 (never by a name from the index), at most
   * [CatalogClip.bytes] are read, and it is kept only when its size and SHA-256 match exactly. A file already there
   * from an earlier visit is hashed again before use. MediaPlayer only ever gets this local file, never an address.
   */
  fun downloadClip(clip: CatalogClip, dir: File): File? {
    val dest = File(dir, "${clip.sha256}.mp4")
    if (dest.isFile && dest.length() == clip.bytes && runCatching { sha256Of(dest) }.getOrNull() == clip.sha256) return dest
    dest.delete()
    if (!policy.allowsListed(clip.url) || clip.bytes > CatalogListingReader.MAX_CLIP_BYTES) return null
    dir.mkdirs()
    val part = File(dir, "${clip.sha256}.part")
    try {
      val c = open(clip.url)
      try {
        if (c.responseCode !in 200..299) return null
        val digest = CatalogChecks.newSha256()
        var done = 0L
        c.inputStream.use { input ->
          part.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              if (cancelled.get()) return null
              val n = input.read(buf)
              if (n < 0) break
              done += n
              if (done > clip.bytes) return null // more than listed is already wrong
              digest.update(buf, 0, n)
              out.write(buf, 0, n)
            }
          }
        }
        if (done != clip.bytes || CatalogChecks.hexOf(digest.digest()) != clip.sha256) return null
        return if (part.renameTo(dest)) dest else null
      } finally {
        c.disconnect()
      }
    } catch (e: IOException) {
      return null
    } finally {
      live = null
      part.delete()
    }
  }

  private fun sha256Of(file: File): String {
    val digest = CatalogChecks.newSha256()
    file.inputStream().use { input ->
      val buf = ByteArray(64 * 1024)
      while (true) {
        val n = input.read(buf)
        if (n < 0) break
        digest.update(buf, 0, n)
      }
    }
    return CatalogChecks.hexOf(digest.digest())
  }

  /**
   * Downloads [plugin]'s APK into [dir] (named by its SHA-256, never by a name from the index), hashing
   * as it goes, and keeps it only if size and SHA-256 match the catalog. [onProgress] gets 0..1.
   */
  fun downloadApk(plugin: CatalogPlugin, dir: File, onProgress: (Float) -> Unit): ApkDownload {
    // No reset of [cancelled] here: one downloader per install, and a Cancel that lands before this
    // thread starts must still count.
    if (cancelled.get()) return ApkDownload.Cancelled
    dir.mkdirs()
    val dest = File(dir, "${plugin.sha256}.apk")
    val part = File(dir, "${plugin.sha256}.part")
    try {
      val c = open(plugin.url)
      try {
        if (c.responseCode !in 200..299) return ApkDownload.Failed("Download failed (GitHub answered ${c.responseCode}).")
        val digest = CatalogChecks.newSha256()
        var done = 0L
        c.inputStream.use { input ->
          part.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              if (cancelled.get()) return ApkDownload.Cancelled
              val n = input.read(buf)
              if (n < 0) break
              done += n
              // More than listed is already wrong: stop here rather than fill the tablet.
              if (done > plugin.sizeBytes) return ApkDownload.Failed(CatalogChecks.verifyDownload(plugin, done, "")!!)
              digest.update(buf, 0, n)
              out.write(buf, 0, n)
              onProgress(done.toFloat() / plugin.sizeBytes)
            }
          }
        }
        CatalogChecks.verifyDownload(plugin, done, CatalogChecks.hexOf(digest.digest()))?.let { return ApkDownload.Failed(it) }
        dest.delete()
        if (!part.renameTo(dest)) return ApkDownload.Failed("Could not save the download.")
        return ApkDownload.Ok(dest)
      } finally {
        c.disconnect()
      }
    } catch (e: IOException) {
      return if (cancelled.get()) ApkDownload.Cancelled else ApkDownload.Failed("Download failed (no connection?).")
    } finally {
      live = null
      part.delete()
    }
  }

  /**
   * Opens [start] and follows up to [MAX_HOPS] redirects, each checked against [policy]. Returns the
   * connection with the final answer (2xx, 404, ...), or throws.
   */
  private fun open(start: String): HttpURLConnection {
    var url = start
    repeat(MAX_HOPS + 1) {
      if (!policy.allowsHop(url)) throw IOException("redirected to an address that is not allowed")
      val c = URL(url).openConnection() as HttpURLConnection
      live = c
      c.instanceFollowRedirects = false
      c.useCaches = false
      c.setRequestProperty("User-Agent", USER_AGENT)
      c.connectTimeout = 10_000
      c.readTimeout = 30_000
      val code = c.responseCode
      if (code !in 300..399) return c
      val location = c.getHeaderField("Location")
      c.disconnect()
      if (location.isNullOrBlank()) throw IOException("redirect without a Location")
      url = URL(URL(url), location).toString() // a relative Location is resolved against the current address
    }
    throw IOException("too many redirects")
  }

  companion object {
    /** The plugins repository publishes screenshots of at most 1.5 MB; a little room above that. */
    const val MAX_IMAGE_BYTES = 2L * 1024 * 1024

    /** The same generic name Updates.kt sends: it says which app asks, nothing about who. */
    private const val USER_AGENT = "PenLab-Android"

    /** latest/download → tagged download → file host is two; a few spare. */
    private const val MAX_HOPS = 5
  }
}
