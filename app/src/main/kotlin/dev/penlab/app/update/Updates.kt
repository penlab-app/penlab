package dev.penlab.app.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates without a store: PenLab is handed out as an APK, so it checks the project's public GitHub
 * releases itself, downloads the newer APK and gives it to Android's own installer (which asks the
 * user). The same installer path takes a plugin APK picked from the device's files.
 *
 * Release convention (tools/release.sh): tag `v1.0.<versionCode>`, one asset ending in `.apk`, signed
 * with the shared PenLab key so it installs over the running app.
 *
 * Nothing personal is sent: one anonymous GET to api.github.com, with a generic User-Agent.
 */
object Updates {
  const val REPO = "penlab-app/penlab"
  private const val UA = "PenLab-Android"

  /** A published release: its version (from the tag) and where its APK is. */
  data class Release(val tag: String, val versionCode: Int, val apkUrl: String, val notes: String)

  /** The version code in a tag like `v1.0.85` (its last number), or null. */
  fun versionCodeOf(tag: String): Int? = Regex("""(\d+)\D*$""").find(tag)?.groupValues?.get(1)?.toIntOrNull()

  /** Reads GitHub's "latest release" JSON; null when it has no tag version or no APK. */
  fun parseLatest(json: String): Release? {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val tag = root.optString("tag_name").ifBlank { return null }
    val code = versionCodeOf(tag) ?: return null
    val assets = root.optJSONArray("assets") ?: return null
    var url: String? = null
    for (i in 0 until assets.length()) {
      val a = assets.optJSONObject(i) ?: continue
      if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
        url = a.optString("browser_download_url").ifBlank { null }
        if (url != null) break
      }
    }
    return Release(tag, code, url ?: return null, root.optString("body"))
  }

  /** Network: the latest release, or throws (no connection, rate limit, no releases yet). Not on the main thread. */
  fun fetchLatest(): Release? {
    val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
    c.setRequestProperty("Accept", "application/vnd.github+json")
    c.setRequestProperty("User-Agent", UA)
    c.connectTimeout = 10_000
    c.readTimeout = 15_000
    try {
      if (c.responseCode == 404) return null // no release published yet
      if (c.responseCode !in 200..299) error("GitHub answered ${c.responseCode}")
      return parseLatest(c.inputStream.bufferedReader().use { it.readText() })
    } finally {
      c.disconnect()
    }
  }

  /** Network: downloads [url] to [dest] (through a .part file), reporting 0..1 when the size is known. */
  fun download(url: String, dest: File, onProgress: (Float) -> Unit = {}) {
    dest.parentFile?.mkdirs()
    val part = File(dest.path + ".part")
    val c = URL(url).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", UA)
    c.instanceFollowRedirects = true // GitHub sends asset downloads to its CDN
    c.connectTimeout = 10_000
    c.readTimeout = 30_000
    try {
      if (c.responseCode !in 200..299) error("Download failed (${c.responseCode})")
      val total = c.contentLengthLong
      var done = 0L
      c.inputStream.use { input ->
        part.outputStream().use { out ->
          val buf = ByteArray(64 * 1024)
          while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            if (total > 0) onProgress(done.toFloat() / total)
          }
        }
      }
      if (!part.renameTo(dest)) { dest.delete(); part.renameTo(dest) }
    } finally {
      c.disconnect()
      part.delete()
    }
  }

  /** Where downloaded and picked APKs wait for the installer (cache/apks, shared through the FileProvider). */
  fun apkDir(context: Context) = File(context.cacheDir, "apks").also { it.mkdirs() }

  /**
   * Hands an APK to Android's installer. The first time, Android needs "Install unknown apps" allowed for
   * PenLab: then this opens that switch instead and returns false (the user comes back and taps again).
   */
  fun install(context: Context, apk: File): Boolean {
    val pm = context.packageManager
    if (!pm.canRequestPackageInstalls()) {
      val allow = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      runCatching { context.startActivity(allow) }
      return false
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
    val view = Intent(Intent.ACTION_VIEW)
      .setDataAndType(uri, "application/vnd.android.package-archive")
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
      context.startActivity(view)
      true
    } catch (_: ActivityNotFoundException) {
      false
    }
  }
}
