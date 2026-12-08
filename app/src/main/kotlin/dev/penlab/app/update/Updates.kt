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
 * Release convention (tools/release.sh): tag `v<MAJOR.MINOR.PATCH>` (e.g. `v0.1.0`), one asset ending
 * in `.apk`, signed with the shared PenLab key so it installs over the running app. The app's own
 * versionName is the same number (build.gradle.kts), so this updater and Obtainium agree.
 *
 * Nothing personal is sent: one anonymous GET to api.github.com, with a generic User-Agent.
 */
object Updates {
  const val REPO = "penlab-app/penlab"
  private const val UA = "PenLab-Android"

  /** A published release: its version (the tag without the `v`) and where its APK is. */
  data class Release(val tag: String, val version: String, val apkUrl: String, val notes: String)

  /** The version in a tag like `v0.1.0` or `v0.2.0-beta.1`, or null when it is not one. */
  fun versionOf(tag: String): String? = Regex("""^v?(\d+\.\d+\.\d+(?:-[0-9A-Za-z.]+)?)""").find(tag.trim())?.groupValues?.get(1)

  /**
   * Compares two versions the semantic-versioning way: MAJOR.MINOR.PATCH by number, then a version
   * without a pre-release part ("0.2.0") above one with ("0.2.0-beta.1"); build metadata after `+`
   * (a build some commits past a tag, "0.1.0+3.abc1234") and anything after a space are ignored.
   * An unreadable version counts as 0.0.0, so a real release is always offered over it.
   */
  fun compareVersions(a: String, b: String): Int {
    fun parse(v: String): Pair<List<Int>, String?> {
      val core = v.trim().removePrefix("v").substringBefore(' ').substringBefore('+')
      val nums = core.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
      val pre = core.substringAfter('-', "").ifEmpty { null }
      return (nums + listOf(0, 0, 0)).take(3) to pre
    }
    val (na, pa) = parse(a)
    val (nb, pb) = parse(b)
    for (i in 0 until 3) if (na[i] != nb[i]) return na[i].compareTo(nb[i])
    return when {
      pa == pb -> 0
      pa == null -> 1
      pb == null -> -1
      else -> pa.compareTo(pb)
    }
  }

  /**
   * How long to wait between automatic checks. A bit under a day, so an app opened at the same time
   * each morning checks every day instead of drifting to every other day.
   */
  const val AUTO_CHECK_INTERVAL_MS = 20L * 60 * 60 * 1000

  /**
   * Whether it is time for the automatic check: never checked ([lastMs] of 0), long enough ago, or the
   * clock went backwards (a [lastMs] in the future would otherwise block checking until it catches up).
   */
  fun shouldAutoCheck(nowMs: Long, lastMs: Long, intervalMs: Long = AUTO_CHECK_INTERVAL_MS): Boolean =
    lastMs <= 0L || nowMs < lastMs || nowMs - lastMs >= intervalMs

  /** Whether to tell the user about [tag]: each release is announced once, not at every daily check. */
  fun shouldAnnounce(tag: String, lastAnnouncedTag: String?): Boolean = tag != lastAnnouncedTag

  /** Whether [release] is newer than the installed [installedVersion] (the app's versionName). */
  fun isNewer(release: Release, installedVersion: String): Boolean = compareVersions(release.version, installedVersion) > 0

  /** Reads GitHub's "latest release" JSON; null when it has no tag version or no APK. */
  fun parseLatest(json: String): Release? {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val tag = root.optString("tag_name").ifBlank { return null }
    val version = versionOf(tag) ?: return null
    val assets = root.optJSONArray("assets") ?: return null
    var url: String? = null
    for (i in 0 until assets.length()) {
      val a = assets.optJSONObject(i) ?: continue
      if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
        url = a.optString("browser_download_url").ifBlank { null }
        if (url != null) break
      }
    }
    return Release(tag, version, url ?: return null, root.optString("body"))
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

  /** Network: downloads [url] to [dest] (through a temporary file of its own), reporting 0..1 when the size is known. */
  fun download(url: String, dest: File, onProgress: (Float) -> Unit = {}) {
    val c = URL(url).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", UA)
    c.instanceFollowRedirects = true // GitHub sends asset downloads to its CDN
    c.connectTimeout = 10_000
    c.readTimeout = 30_000
    try {
      if (c.responseCode !in 200..299) error("Download failed (${c.responseCode})")
      c.inputStream.use { saveDownload(it, dest, c.contentLengthLong, onProgress) }
    } finally {
      c.disconnect()
    }
  }

  /**
   * Writes [input] to [dest] through a temporary file unique to this call, and moves it into place only when complete.
   * Throws if it cannot be moved: the caller must never hand a missing or half-written APK to the installer. (One shared
   * `.part` file let two downloads write into each other, and an unchecked rename then deleted the finished APK.)
   */
  fun saveDownload(input: java.io.InputStream, dest: File, total: Long, onProgress: (Float) -> Unit = {}) {
    val dir = dest.absoluteFile.parentFile ?: throw java.io.IOException("No folder for $dest")
    dir.mkdirs()
    val part = File.createTempFile(dest.name + ".", ".part", dir)
    try {
      var done = 0L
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
      if (!part.renameTo(dest)) {
        dest.delete()
        if (!part.renameTo(dest)) throw java.io.IOException("Could not move the download to $dest")
      }
    } finally {
      part.delete() // gone already after a successful move
    }
  }

  /**
   * Lets one job run at a time (the updater's download: a second tap on "Install the update" while it runs does nothing).
   * [tryStart] is true for the caller that may go ahead, which must call [finish] when done, whatever happened.
   */
  class SingleFlight {
    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    fun tryStart(): Boolean = running.compareAndSet(false, true)

    fun finish() = running.set(false)

    val isRunning: Boolean get() = running.get()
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
