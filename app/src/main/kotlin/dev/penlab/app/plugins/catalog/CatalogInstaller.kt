package dev.penlab.app.plugins.catalog

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.IntentCompat
import java.io.File

/**
 * Installing a verified catalog APK with Android's PackageInstaller session API, and reading what is
 * installed. The session API (rather than handing the file to the installer screen, as Updates.install
 * does) lets PenLab name the package it expects, so Android itself refuses a file that is some other
 * app, and reports the outcome back so the catalog row can show it.
 */
object CatalogInstaller {
  /** What PackageManager says about an installed plugin. */
  class Installed(val versionCode: Long, val hasLauncher: Boolean, val versionName: String? = null)

  fun installed(context: Context, pkg: String): Installed? {
    val pm = context.packageManager
    val info = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull() ?: return null
    return Installed(info.longVersionCode, pm.getLaunchIntentForPackage(pkg) != null, info.versionName)
  }

  /** The SHA-256s of the certificates [pkg] is signed with (current and, after key rotation, past ones). Empty if unknown. */
  fun installedSigners(context: Context, pkg: String): Set<String> =
    signers(runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES) }.getOrNull())

  /** The same for an APK file that is not installed yet, plus its package name (null when Android cannot read it). */
  @Suppress("DEPRECATION") // the PackageInfoFlags overload is API 33+; minSdk is 30
  fun archive(context: Context, apk: File): Pair<String, Set<String>>? {
    val info = context.packageManager.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return null
    return info.packageName to signers(info)
  }

  private fun signers(info: android.content.pm.PackageInfo?): Set<String> {
    val si = info?.signingInfo ?: return emptySet()
    val certs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
    return certs.orEmpty().map { CatalogChecks.sha256Hex(it.toByteArray()) }.toSet()
  }

  /**
   * Opens an install session for [pkg] and returns its id. Kept apart from [commit] so the caller knows
   * the id before Android can answer about it (the answers are matched by id).
   */
  fun createSession(context: Context, pkg: String, sizeBytes: Long): Int {
    val params =
      PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(pkg) // Android refuses the session if the APK is another package
        setSize(sizeBytes)
        setInstallReason(PackageManager.INSTALL_REASON_USER)
        // An update of a plugin PenLab installed itself can then go through without a second prompt
        // (Android decides; it still asks for a first install). Needs UPDATE_PACKAGES_WITHOUT_USER_ACTION.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
      }
    return context.packageManager.packageInstaller.createSession(params)
  }

  /**
   * Writes [apk] into session [sessionId] and commits it. Android answers through [InstallResultReceiver]:
   * usually first "needs the user" with its confirmation screen to show, then success or failure.
   * Throws on I/O errors, having abandoned the session.
   */
  fun commit(context: Context, sessionId: Int, apk: File) {
    try {
      context.packageManager.packageInstaller.openSession(sessionId).use { session ->
        session.openWrite("base.apk", 0, apk.length()).use { out ->
          apk.inputStream().use { it.copyTo(out) }
          session.fsync(out)
        }
        // Explicit (our own receiver, by class), so it may be mutable on API 34+; mutable because
        // Android fills in the status extras.
        val intent = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getBroadcast(context, sessionId, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
        session.commit(pending.intentSender)
      }
    } catch (e: Exception) {
      abandon(context, sessionId)
      throw e
    }
  }

  /** Drops a session that is open or waiting for the user (the user cancelled in PenLab). */
  fun abandon(context: Context, sessionId: Int) {
    runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
  }
}

/** One answer from Android about an install session. [confirm] is set for [PackageInstaller.STATUS_PENDING_USER_ACTION]. */
class InstallEvent(val sessionId: Int, val status: Int, val confirm: Intent?)

/**
 * Carries [InstallEvent]s from the receiver to whoever listens (the catalog, while PenLab runs), on the
 * main thread. Process-wide because Android delivers them to a manifest receiver, not to an object.
 */
object CatalogInstallEvents {
  private val main = Handler(Looper.getMainLooper())

  @Volatile var listener: ((InstallEvent) -> Unit)? = null

  fun post(event: InstallEvent) {
    main.post { listener?.invoke(event) }
  }
}

/**
 * Receives the session status PendingIntent of [CatalogInstaller.commit]. Not exported: only that
 * PendingIntent (sent with PenLab's own identity) can reach it.
 */
class InstallResultReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
    val confirm =
      if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
      else null
    CatalogInstallEvents.post(InstallEvent(sessionId, status, confirm))
  }
}
