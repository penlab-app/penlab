package dev.penlab.app.plugins.catalog

import android.content.pm.PackageInstaller
import java.security.MessageDigest
import java.util.Locale

/** What the button on a catalog row does, from what is installed and what the catalog offers. */
enum class CatalogAction {
  /** Not on the device. */
  INSTALL,

  /** On the device in an older version (lower versionCode). */
  UPDATE,

  /** Up to date, and it has nothing to open (most plugins are a service PenLab talks to, with no screen of their own). */
  INSTALLED,

  /** Up to date, and it has a launcher screen of its own (its settings, say): the button opens it. */
  OPEN,
}

/** Small decisions of the catalog, kept free of Android so they are unit tested. */
object CatalogChecks {
  /**
   * Install, Update, Installed or Open. Android compares versionCode, not the version name, so the
   * catalog does too. A newer build already on the device (a developer's own) counts as installed:
   * offering to "update" it would be a downgrade, which Android refuses.
   */
  fun action(installedVersionCode: Long?, catalogVersionCode: Long, hasLauncher: Boolean): CatalogAction =
    when {
      installedVersionCode == null -> CatalogAction.INSTALL
      installedVersionCode < catalogVersionCode -> CatalogAction.UPDATE
      hasLauncher -> CatalogAction.OPEN
      else -> CatalogAction.INSTALLED
    }

  /** Lower-case hex of [bytes]. */
  fun hexOf(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

  fun newSha256(): MessageDigest = MessageDigest.getInstance("SHA-256")

  fun sha256Hex(bytes: ByteArray): String = hexOf(newSha256().digest(bytes))

  /**
   * Whether a finished download is exactly the file the catalog lists. Null when it is; else the
   * reason, phrased for the user. Checked before anything is handed to Android's installer.
   */
  fun verifyDownload(plugin: CatalogPlugin, actualBytes: Long, actualSha256: String): String? =
    when {
      actualBytes != plugin.sizeBytes -> "The download is not the size the plugin list gives, so it was not installed."
      actualSha256.lowercase() != plugin.sha256 -> "The download does not match the plugin list's fingerprint (SHA-256), so it was not installed."
      else -> null
    }

  /**
   * Whether the signing certificates of an APK ([signers], SHA-256 hex) include the one the catalog
   * names. An empty set means the certificates could not be read, which is not a match.
   */
  fun signerMatches(plugin: CatalogPlugin, signers: Set<String>): Boolean = plugin.signingCertSha256 in signers

  /** "850 KB", "4.2 MB", "120 MB" (1 MB = 1,000,000 bytes, as Android's own storage screens count). */
  fun sizeLabel(bytes: Long): String =
    when {
      bytes < 1_000_000 -> "${((bytes + 999) / 1000).coerceAtLeast(1)} KB"
      bytes < 100_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
      else -> "${bytes / 1_000_000} MB"
    }

  /**
   * The sentence for an install that did not finish, from the session status Android reports. The user
   * pressing Cancel on Android's prompt is not an error, so it reads calmly.
   */
  fun installFailure(status: Int): String =
    when (status) {
      PackageInstaller.STATUS_FAILURE_ABORTED -> "Install cancelled."
      PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked the install (a device policy or Play Protect)."
      PackageInstaller.STATUS_FAILURE_CONFLICT -> "Android refused: an app with this name but another signature is installed. Uninstall it first."
      PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "This plugin does not run on this tablet's Android version or processor."
      PackageInstaller.STATUS_FAILURE_INVALID -> "Android says the file is not a valid app."
      PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough free space to install it."
      else -> "Android could not install it."
    }
}
