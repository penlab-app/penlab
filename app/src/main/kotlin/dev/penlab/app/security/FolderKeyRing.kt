package dev.penlab.app.security

import dev.penlab.app.notes.cleanFolder
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** Result of creating a new per-folder encryption key (recovery code shown to the user once). */
data class CreatedFolderKey(
  val guardId: String,
  val dataKey: SecretKey,
  val recoveryCode: String,
)

/**
 * A recovery bundle found in `Documents/PenLab/.keys/<guardId>.json` whose local Keystore wrap is
 * missing or unusable (e.g. after reinstalling PenLab or moving `Documents/PenLab` to a new tablet).
 */
data class PendingRecovery(
  val guardId: String,
  val folder: String,
  val bundleFile: File,
)

/**
 * Manages per-folder 256-bit AES data keys wrapped twice:
 * 1. By the device's [MasterKeyWrapper] (Android Keystore) in app-private `privateKeysDir/<guardId>.wrap`
 *    for transparent daily use.
 * 2. By a user-saved 24-character recovery code (PBKDF2-HMAC-SHA256, >= 600k iterations, random salt)
 *    in `<libraryRoot>/.keys/<guardId>.json` so an app reinstall or new tablet never loses encrypted notes.
 *
 * Never logs keys or recovery codes.
 */
class FolderKeyRing(
  private val privateKeysDir: File,
  private val sharedKeysDirProvider: () -> File,
  private val masterKey: MasterKeyWrapper,
  private val pbkdf2Iterations: Int = RecoveryCode.PRODUCTION_PBKDF2_ITERATIONS,
) {
  private val cache = ConcurrentHashMap<String, SecretKey>()
  private val secureRandom = SecureRandom()

  /**
   * Generates a fresh 256-bit data key + 24-char recovery code for [folder], wraps the data key
   * twice (Keystore + recovery bundle in `.keys/<guardId>.json`), caches it, and returns the
   * one-time recovery code to show the user.
   */
  fun createKeyForFolder(folder: String, guardId: String = UUID.randomUUID().toString()): CreatedFolderKey {
    val clean = cleanFolder(folder)
    require(clean.isNotEmpty()) { "Folder path cannot be empty" }

    val rawKey = ByteArray(32).also(secureRandom::nextBytes)
    val dataKey: SecretKey = SecretKeySpec(rawKey, "AES")
    val recoveryCode = RecoveryCode.generate()
    val salt = ByteArray(RecoveryCode.SALT_BYTES).also(secureRandom::nextBytes)

    // 1. Wrap with device Keystore master key into app-private storage.
    writePrivateWrap(guardId, rawKey)

    // 2. Wrap with recovery code into Documents/PenLab/.keys/<guardId>.json.
    val recoveryWrapped = RecoveryCode.wrapDataKey(rawKey, guardId, recoveryCode, salt, pbkdf2Iterations)
    writeRecoveryBundle(guardId, clean, salt, pbkdf2Iterations, recoveryWrapped)

    rawKey.fill(0)
    cache[guardId] = dataKey
    return CreatedFolderKey(guardId, dataKey, recoveryCode)
  }

  /**
   * Returns the unwrapped 256-bit data key for [guardId] (from cache or by unwrapping
   * `privateKeysDir/<guardId>.wrap` via Keystore), or null if unavailable on this install.
   */
  fun keyFor(guardId: String): SecretKey? {
    cache[guardId]?.let { return it }
    val wrapFile = privateWrapFile(guardId)
    if (!wrapFile.isFile) return null
    return try {
      val wrapped = wrapFile.readBytes()
      val raw = masterKey.unwrap(wrapped, keystoreAad(guardId))
      if (raw.size != 32) return null
      val key = SecretKeySpec(raw, "AES")
      raw.fill(0)
      cache[guardId] = key
      key
    } catch (_: Exception) {
      null
    }
  }

  /** True if [guardId] can be unwrapped on this device right now without recovery. */
  fun hasUsableKey(guardId: String): Boolean = keyFor(guardId) != null

  /**
   * Scans `<libraryRoot>/.keys/<guardId>.json` and returns every recovery bundle whose data key
   * cannot be unwrapped with this device's Keystore (reinstall or new tablet).
   */
  fun discoverPendingRecoveries(): List<PendingRecovery> {
    val dir = sharedKeysDirProvider()
    if (!dir.isDirectory) return emptyList()
    val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && f.name != "locks.json" } ?: return emptyList()
    return files.mapNotNull { file ->
      try {
        val o = JSONObject(file.readText(Charsets.UTF_8))
        val guardId = o.optString("guardId").ifBlank { return@mapNotNull null }
        val folder = cleanFolder(o.optString("folder"))
        if (folder.isEmpty()) return@mapNotNull null
        if (hasUsableKey(guardId)) null else PendingRecovery(guardId, folder, file)
      } catch (_: Exception) {
        null
      }
    }.sortedBy { it.folder }
  }

  /**
   * Recovers [guardId] using [recoveryCode] from `.keys/<guardId>.json`, re-wraps the recovered
   * data key under this device's [masterKey] into app-private storage, caches it, and returns it.
   *
   * Throws [NotebookDecryptionException] if the code is wrong or the bundle is missing/invalid,
   * leaving all files completely untouched.
   */
  fun recoverWithCode(guardId: String, recoveryCode: String): SecretKey {
    val bundleFile = recoveryBundleFile(guardId)
    if (!bundleFile.isFile) {
      throw NotebookDecryptionException("Recovery bundle not found for folder", guardId = guardId)
    }
    val o = try {
      JSONObject(bundleFile.readText(Charsets.UTF_8))
    } catch (e: Exception) {
      throw NotebookDecryptionException("Recovery bundle is unreadable", guardId = guardId, cause = e)
    }
    val iterations = o.optInt("iterations", 0)
    if (iterations < 1) {
      throw NotebookDecryptionException("Recovery bundle has invalid PBKDF2 iterations", guardId = guardId)
    }
    val salt = Base64.getDecoder().decode(o.getString("salt"))
    val wrapped = Base64.getDecoder().decode(o.getString("wrappedKey"))

    val rawKey = RecoveryCode.unwrapDataKey(wrapped, guardId, recoveryCode, salt, iterations)
    if (rawKey.size != 32) {
      rawKey.fill(0)
      throw NotebookDecryptionException("Recovered key has unexpected length", guardId = guardId)
    }
    // Re-wrap under this device's Keystore so subsequent opens work transparently.
    writePrivateWrap(guardId, rawKey)
    val key = SecretKeySpec(rawKey, "AES")
    rawKey.fill(0)
    cache[guardId] = key
    return key
  }

  /** Updates the stored folder path in `.keys/<guardId>.json` when an encrypted folder is renamed/moved. */
  fun updateFolderPath(guardId: String, newFolder: String) {
    val file = recoveryBundleFile(guardId)
    if (!file.isFile) return
    try {
      val o = JSONObject(file.readText(Charsets.UTF_8))
      o.put("folder", cleanFolder(newFolder))
      writeTextAtomic(file, o.toString())
    } catch (_: Exception) {
      // Non-fatal: the recovery bundle still holds the valid wrapped key.
    }
  }

  /**
   * Removes both key wraps for [guardId] ONLY if no `PLEN` files anywhere under [libraryRoot]
   * (including `.trash/`) still reference [guardId].
   *
   * Returns `true` if the key and recovery bundle were deleted, or `false` if any encrypted file
   * still depends on [guardId] (in which case both wraps are kept intact).
   */
  fun removeKeyIfUnused(guardId: String, libraryRoot: File): Boolean {
    if (FolderEncryptionMigration.filesUsingGuardId(libraryRoot, guardId).isNotEmpty()) return false
    cache.remove(guardId)
    privateWrapFile(guardId).delete()
    recoveryBundleFile(guardId).delete()
    return true
  }

  /** Clears the in-memory unwrapped key cache (e.g. for testing re-unwrap from Keystore). */
  fun clearMemoryCache() {
    cache.clear()
  }

  private fun privateWrapFile(guardId: String): File = File(privateKeysDir, "$guardId.wrap")

  private fun recoveryBundleFile(guardId: String): File = File(sharedKeysDirProvider(), "$guardId.json")

  private fun keystoreAad(guardId: String): ByteArray = "keystore:$guardId".toByteArray(Charsets.UTF_8)

  private fun writePrivateWrap(guardId: String, rawKey: ByteArray) {
    privateKeysDir.mkdirs()
    val wrapped = masterKey.wrap(rawKey, keystoreAad(guardId))
    val file = privateWrapFile(guardId)
    val tmp = File(privateKeysDir, "${file.name}.tmp")
    tmp.outputStream().use { out ->
      out.write(wrapped)
      out.fd.sync()
    }
    if (!tmp.renameTo(file)) {
      file.writeBytes(wrapped)
      tmp.delete()
    }
  }

  private fun writeRecoveryBundle(
    guardId: String,
    folder: String,
    salt: ByteArray,
    iterations: Int,
    wrappedKey: ByteArray,
  ) {
    val dir = sharedKeysDirProvider().apply { mkdirs() }
    val json = JSONObject()
      .put("version", 1)
      .put("guardId", guardId)
      .put("folder", folder)
      .put("kdf", "PBKDF2WithHmacSHA256")
      .put("iterations", iterations)
      .put("salt", Base64.getEncoder().encodeToString(salt))
      .put("wrappedKey", Base64.getEncoder().encodeToString(wrappedKey))
      .toString()
    writeTextAtomic(File(dir, "$guardId.json"), json)
  }

  private fun writeTextAtomic(file: File, text: String) {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, "${file.name}.tmp")
    tmp.outputStream().use { out ->
      out.write(text.toByteArray(Charsets.UTF_8))
      out.fd.sync()
    }
    if (!tmp.renameTo(file)) {
      file.writeText(text, Charsets.UTF_8)
      tmp.delete()
    }
  }
}
