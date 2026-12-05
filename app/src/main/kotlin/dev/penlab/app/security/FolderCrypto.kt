package dev.penlab.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Thrown when an encrypted (`PLEN`) notebook file cannot be decrypted (missing key, wrong key,
 * wrong recovery code, AAD mismatch, or tampered ciphertext).
 *
 * Callers MUST treat this distinctly from corrupt plaintext: never rename, truncate, delete, or
 * overwrite the ciphertext file on disk.
 */
class NotebookDecryptionException(
  message: String,
  val guardId: String? = null,
  cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Wraps and unwraps per-folder 256-bit AES data keys using a device-bound master key.
 * Abstracted so JVM unit tests can run real AES-256-GCM wrapping without Android Keystore.
 */
interface MasterKeyWrapper {
  fun wrap(rawDataKey: ByteArray, aad: ByteArray): ByteArray
  fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray
}

/**
 * Production [MasterKeyWrapper] backed by `AndroidKeyStore`.
 *
 * `setUserAuthenticationRequired(false)` is intentional: background autosaves (e.g. `onStop()` on
 * `SAVE_THREAD`) must never fail with `UserNotAuthenticatedException`, and enrolling a new
 * fingerprint must not invalidate access to saved notes. UI access is gated by the folder lock
 * session and `BiometricPrompt`.
 */
class AndroidKeystoreMasterKey(
  private val alias: String = DEFAULT_ALIAS,
) : MasterKeyWrapper {

  private fun getOrCreateKey(): SecretKey {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = ks.getKey(alias, null) as? SecretKey
    if (existing != null) return existing
    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
      alias,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .setRandomizedEncryptionRequired(true)
      .setUserAuthenticationRequired(false)
      .build()
    gen.init(spec)
    return gen.generateKey()
  }

  override fun wrap(rawDataKey: ByteArray, aad: ByteArray): ByteArray {
    val key = getOrCreateKey()
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key)
    cipher.updateAAD(aad)
    val iv = cipher.iv
    val ct = cipher.doFinal(rawDataKey)
    return packIvAndCiphertext(iv, ct)
  }

  override fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val key = ks.getKey(alias, null) as? SecretKey
      ?: throw NotebookDecryptionException("Device keystore key is not available")
    return try {
      val (iv, ct) = unpackIvAndCiphertext(wrapped)
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD(aad)
      cipher.doFinal(ct)
    } catch (e: GeneralSecurityException) {
      throw NotebookDecryptionException("Could not unwrap folder key with device keystore", cause = e)
    }
  }

  companion object {
    const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    const val DEFAULT_ALIAS = "dev.penlab.app.folder_guard.master.v1"
  }
}

/** Pure-JVM [MasterKeyWrapper] using standard `javax.crypto` AES-256-GCM (for JVM unit tests). */
class SoftwareMasterKey(
  private val key: SecretKey = generateAes256Key(),
  private val random: SecureRandom = SecureRandom(),
) : MasterKeyWrapper {

  override fun wrap(rawDataKey: ByteArray, aad: ByteArray): ByteArray {
    val iv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
    cipher.updateAAD(aad)
    return packIvAndCiphertext(iv, cipher.doFinal(rawDataKey))
  }

  override fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray =
    try {
      val (iv, ct) = unpackIvAndCiphertext(wrapped)
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD(aad)
      cipher.doFinal(ct)
    } catch (e: GeneralSecurityException) {
      throw NotebookDecryptionException("Could not unwrap folder key", cause = e)
    }
}

/**
 * Self-identifying binary envelope (`PLEN` v1) and AES-256-GCM file codec for encrypted notebooks.
 *
 * Wire layout:
 * ```
 * 4 bytes   magic "PLEN" (0x50 0x4C 0x45 0x4E)
 * 1 byte    version (1)
 * 1 byte    guardId UTF-8 byte length L (1..128)
 * L bytes   guardId UTF-8
 * 1 byte    IV length (12)
 * 12 bytes  random 96-bit GCM IV
 * N bytes   AES-256-GCM ciphertext + 16-byte auth tag
 * ```
 *
 * AAD binds `"$guardId/$logicalPath"` (e.g. `"<guardId>/<notebookId>/notebook.graphite"`) so
 * ciphertext cannot be silently swapped between notebooks or files.
 */
object EncryptedFileCodec {
  private val MAGIC = byteArrayOf(0x50, 0x4C, 0x45, 0x4E) // "PLEN"
  private const val VERSION: Byte = 1
  private val secureRandom = SecureRandom()

  /** True if [bytes] begins with the 4-byte `PLEN` magic header. */
  fun isEncrypted(bytes: ByteArray): Boolean =
    bytes.size >= 4 &&
      bytes[0] == MAGIC[0] &&
      bytes[1] == MAGIC[1] &&
      bytes[2] == MAGIC[2] &&
      bytes[3] == MAGIC[3]

  /** True if [file] exists and begins with the 4-byte `PLEN` magic header. */
  fun isEncrypted(file: File): Boolean {
    if (!file.isFile || file.length() < 4) return false
    return try {
      val header = ByteArray(4)
      file.inputStream().use { inp -> inp.read(header) == 4 && isEncrypted(header) }
    } catch (_: IOException) {
      false
    }
  }

  /** Reads the governing `guardId` from a `PLEN` file header without decrypting, or null if plain. */
  fun peekGuardId(bytes: ByteArray): String? {
    if (!isEncrypted(bytes) || bytes.size < 6) return null
    val ver = bytes[4]
    if (ver != VERSION) return null
    val len = bytes[5].toInt() and 0xFF
    if (len <= 0 || bytes.size < 6 + len) return null
    return String(bytes, 6, len, Charsets.UTF_8)
  }

  /** Reads the governing `guardId` from [file]'s `PLEN` header without loading the whole file, or null if plain. */
  fun peekGuardId(file: File): String? {
    if (!file.isFile || file.length() < 6) return null
    return try {
      val header = ByteArray(134) // 4 magic + 1 ver + 1 len + max 128 guardId
      val n = file.inputStream().use { it.read(header) }
      if (n < 6) null else peekGuardId(if (n == header.size) header else header.copyOf(n))
    } catch (_: IOException) {
      null
    }
  }

  /** Encrypts [plaintext] into a `PLEN` envelope bound to [guardId] and [logicalPath]. */
  fun encryptBytes(
    guardId: String,
    key: SecretKey,
    logicalPath: String,
    plaintext: ByteArray,
  ): ByteArray {
    val idBytes = guardId.toByteArray(Charsets.UTF_8)
    require(idBytes.size in 1..128) { "guardId length must be 1..128 bytes" }
    val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
    cipher.updateAAD(aadBytes(guardId, logicalPath))
    val ciphertext = cipher.doFinal(plaintext)

    val baos = ByteArrayOutputStream(4 + 1 + 1 + idBytes.size + 1 + iv.size + ciphertext.size)
    DataOutputStream(baos).use { out ->
      out.write(MAGIC)
      out.writeByte(VERSION.toInt())
      out.writeByte(idBytes.size)
      out.write(idBytes)
      out.writeByte(iv.size)
      out.write(iv)
      out.write(ciphertext)
    }
    return baos.toByteArray()
  }

  /**
   * Decrypts a `PLEN` envelope using [keyLookup].
   * Throws [NotebookDecryptionException] if the key is missing, wrong, AAD differs, or bytes are truncated/tampered.
   */
  fun decryptBytes(
    logicalPath: String,
    blob: ByteArray,
    keyLookup: (guardId: String) -> SecretKey?,
  ): ByteArray {
    if (!isEncrypted(blob)) return blob
    val inp = DataInputStream(ByteArrayInputStream(blob))
    val magic = ByteArray(4)
    inp.readFully(magic)
    val version = try { inp.readByte() } catch (e: IOException) {
      throw NotebookDecryptionException("Truncated encrypted header", cause = e)
    }
    if (version != VERSION) {
      throw NotebookDecryptionException("Unsupported encrypted file version $version")
    }
    val idLen = try { inp.readUnsignedByte() } catch (e: IOException) {
      throw NotebookDecryptionException("Truncated encrypted guard id length", cause = e)
    }
    if (idLen == 0 || idLen > 128) throw NotebookDecryptionException("Invalid guard id length $idLen")
    val idBytes = ByteArray(idLen)
    try { inp.readFully(idBytes) } catch (e: IOException) {
      throw NotebookDecryptionException("Truncated encrypted guard id", cause = e)
    }
    val guardId = String(idBytes, Charsets.UTF_8)
    val ivLen = try { inp.readUnsignedByte() } catch (e: IOException) {
      throw NotebookDecryptionException("Truncated IV length", guardId = guardId, cause = e)
    }
    if (ivLen != GCM_IV_BYTES) {
      throw NotebookDecryptionException("Invalid GCM IV length $ivLen", guardId = guardId)
    }
    val iv = ByteArray(ivLen)
    try { inp.readFully(iv) } catch (e: IOException) {
      throw NotebookDecryptionException("Truncated IV", guardId = guardId, cause = e)
    }
    val ciphertext = inp.readBytes()
    if (ciphertext.size < GCM_TAG_BITS / 8) {
      throw NotebookDecryptionException("Truncated ciphertext", guardId = guardId)
    }

    val key = keyLookup(guardId)
      ?: throw NotebookDecryptionException("Folder encryption key is not available on this device", guardId = guardId)

    return try {
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD(aadBytes(guardId, logicalPath))
      cipher.doFinal(ciphertext)
    } catch (e: GeneralSecurityException) {
      throw NotebookDecryptionException("Could not decrypt file (wrong key or modified data)", guardId = guardId, cause = e)
    }
  }

  /**
   * Reads [file] and decrypts if it is a `PLEN` file, otherwise returns the plaintext bytes as-is.
   * Never modifies [file] on decryption failure.
   */
  fun readFileBytes(
    file: File,
    logicalPath: String,
    keyLookup: (guardId: String) -> SecretKey?,
  ): ByteArray {
    val raw = file.readBytes()
    return if (isEncrypted(raw)) decryptBytes(logicalPath, raw, keyLookup) else raw
  }

  /**
   * Atomically writes [plaintext] to [file], encrypting into `PLEN` when [encryptWith] is non-null.
   * Writes to a sibling `.tmp` file first and swaps into place so crashes never leave half-written files.
   */
  fun writeFileAtomic(
    file: File,
    logicalPath: String,
    plaintext: ByteArray,
    encryptWith: Pair<String, SecretKey>?,
  ) {
    val payload = if (encryptWith != null) {
      encryptBytes(encryptWith.first, encryptWith.second, logicalPath, plaintext)
    } else {
      plaintext
    }
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, "${file.name}.tmp")
    try {
      tmp.outputStream().use { out ->
        out.write(payload)
        out.fd.sync()
      }
      if (!tmp.renameTo(file)) {
        // Fallback when rename across same directory fails on some FUSE volumes.
        file.writeBytes(payload)
        tmp.delete()
      }
    } catch (e: Throwable) {
      tmp.delete()
      throw e
    }
  }

  private fun aadBytes(guardId: String, logicalPath: String): ByteArray =
    "$guardId/$logicalPath".toByteArray(Charsets.UTF_8)
}

/**
 * Recovery code generation and PBKDF2-HMAC-SHA256 key derivation.
 *
 * Uses an unambiguous 31-character uppercase alphabet (omitting `0`, `O`, `1`, `I`, `L`) in
 * 6 groups of 4 characters = 24 characters (~119 bits of entropy).
 */
object RecoveryCode {
  private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
  const val CODE_LENGTH = 24
  const val GROUP_SIZE = 4
  const val SALT_BYTES = 16
  const val PRODUCTION_PBKDF2_ITERATIONS = 600_000
  const val MIN_ACCEPTED_ITERATIONS = 600_000
  private val secureRandom = SecureRandom()

  /** Generates a fresh 24-character recovery code formatted as `XXXX-XXXX-XXXX-XXXX-XXXX-XXXX`. */
  fun generate(): String {
    val chars = CharArray(CODE_LENGTH) { ALPHABET[secureRandom.nextInt(ALPHABET.length)] }
    return formatGrouped(String(chars))
  }

  /** Strips spaces/hyphens and uppercases user input so pasting with or without dashes works. */
  fun normalize(input: String): String =
    input.uppercase().filter { it.isLetterOrDigit() }

  /** Formats a normalized 24-char code into 4-character hyphenated groups. */
  fun formatGrouped(normalized: String): String =
    normalized.chunked(GROUP_SIZE).joinToString("-")

  /** Derives a 256-bit AES wrapping key from [code] and [salt] via PBKDF2-HMAC-SHA256. */
  fun deriveKey(code: String, salt: ByteArray, iterations: Int = PRODUCTION_PBKDF2_ITERATIONS): SecretKey {
    val clean = normalize(code)
    require(clean.isNotEmpty()) { "Recovery code cannot be empty" }
    require(salt.size >= SALT_BYTES) { "Salt must be at least $SALT_BYTES bytes" }
    require(iterations >= 1) { "Iterations must be positive" }
    val spec = PBEKeySpec(clean.toCharArray(), salt, iterations, 256)
    return try {
      val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
      SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    } finally {
      spec.clearPassword()
    }
  }

  /** Wraps [rawDataKey] under a key derived from [recoveryCode] + [salt]. */
  fun wrapDataKey(
    rawDataKey: ByteArray,
    guardId: String,
    recoveryCode: String,
    salt: ByteArray,
    iterations: Int = PRODUCTION_PBKDF2_ITERATIONS,
  ): ByteArray {
    val kek = deriveKey(recoveryCode, salt, iterations)
    val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
    cipher.updateAAD("recovery:$guardId".toByteArray(Charsets.UTF_8))
    return packIvAndCiphertext(iv, cipher.doFinal(rawDataKey))
  }

  /** Unwraps a recovery-wrapped folder data key. Wrong code throws [NotebookDecryptionException]. */
  fun unwrapDataKey(
    wrapped: ByteArray,
    guardId: String,
    recoveryCode: String,
    salt: ByteArray,
    iterations: Int,
  ): ByteArray {
    val clean = normalize(recoveryCode)
    if (clean.isEmpty()) throw NotebookDecryptionException("Recovery code is empty", guardId = guardId)
    val kek = deriveKey(clean, salt, iterations)
    return try {
      val (iv, ct) = unpackIvAndCiphertext(wrapped)
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD("recovery:$guardId".toByteArray(Charsets.UTF_8))
      cipher.doFinal(ct)
    } catch (e: GeneralSecurityException) {
      throw NotebookDecryptionException("Incorrect recovery code", guardId = guardId, cause = e)
    }
  }
}

internal const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
internal const val GCM_IV_BYTES = 12
internal const val GCM_TAG_BITS = 128

internal fun generateAes256Key(random: SecureRandom = SecureRandom()): SecretKey {
  val raw = ByteArray(32).also(random::nextBytes)
  return SecretKeySpec(raw, "AES")
}

internal fun packIvAndCiphertext(iv: ByteArray, ciphertext: ByteArray): ByteArray {
  val out = ByteArray(1 + iv.size + ciphertext.size)
  out[0] = iv.size.toByte()
  iv.copyInto(out, destinationOffset = 1)
  ciphertext.copyInto(out, destinationOffset = 1 + iv.size)
  return out
}

internal fun unpackIvAndCiphertext(packed: ByteArray): Pair<ByteArray, ByteArray> {
  if (packed.size < 1 + GCM_IV_BYTES + GCM_TAG_BITS / 8) {
    throw GeneralSecurityException("Truncated wrapped key")
  }
  val ivLen = packed[0].toInt() and 0xFF
  if (ivLen != GCM_IV_BYTES || packed.size <= 1 + ivLen) {
    throw GeneralSecurityException("Bad wrapped IV length $ivLen")
  }
  val iv = packed.copyOfRange(1, 1 + ivLen)
  val ct = packed.copyOfRange(1 + ivLen, packed.size)
  return iv to ct
}
