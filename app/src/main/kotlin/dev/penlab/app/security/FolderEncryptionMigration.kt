package dev.penlab.app.security

import java.io.File
import java.io.IOException
import javax.crypto.SecretKey

/** Summary of an atomic folder encryption or decryption migration. */
data class MigrationResult(
  val filesMigrated: Int,
  val coversDeleted: Int,
  val error: String? = null,
) {
  val ok: Boolean get() = error == null
}

/**
 * Atomic, fail-safe migration for enabling or disabling encryption on all notebooks in a folder.
 *
 * For every notebook file (`notebook.graphite`, `notebook.history`, `search.txt`, `document.pdf`,
 * files inside `images/`, `notebook.properties`):
 * 1. Read original bytes.
 * 2. Write transformed bytes to a sibling `.mig.tmp` file.
 * 3. **Verify round-trip** by reading `.mig.tmp` back from disk and asserting the decrypted bytes
 *    equal the original plaintext (when encrypting) or the plaintext matches (when decrypting).
 * 4. Atomically rename `.mig.tmp` over the original file.
 * 5. On ANY failure, delete `.mig.tmp` and halt immediately without touching any remaining original
 *    files. Because the reader detects `PLEN` per file, a halted migration leaves every file readable
 *    (already-swapped files via the folder key, remaining files as plaintext) and can be resumed safely.
 */
object FolderEncryptionMigration {

  private val COVER_FILES = setOf("cover.jpg", "cover-dark.jpg")
  private val CORE_FILES = listOf("notebook.graphite", "notebook.history", "search.txt", "document.pdf", "notebook.properties")

  /** Encrypts every plaintext file in [notebookDirs] using [guardId] + [key], deleting any cover JPEGs. */
  fun encryptNotebooks(
    notebookDirs: List<File>,
    guardId: String,
    key: SecretKey,
    beforeSwap: (File) -> Unit = {},
  ): MigrationResult {
    var migrated = 0
    var coversDeleted = 0
    try {
      for (dir in notebookDirs) {
        if (!dir.isDirectory) continue
        val notebookId = dir.name
        // Delete unencrypted covers first so thumbnails never linger on disk.
        for (coverName in COVER_FILES) {
          val cover = File(dir, coverName)
          if (cover.isFile && cover.delete()) coversDeleted++
        }
        for ((relPath, file) in filesToMigrate(dir)) {
          if (EncryptedFileCodec.isEncrypted(file)) continue // idempotent resume
          val lenBefore = file.length()
          val modBefore = file.lastModified()
          val plaintext = file.readBytes()
          val logicalPath = "$notebookId/$relPath"
          val ciphertext = EncryptedFileCodec.encryptBytes(guardId, key, logicalPath, plaintext)

          val tmp = File(file.parentFile, "${file.name}.mig.tmp")
          try {
            tmp.outputStream().use { out ->
              out.write(ciphertext)
              out.fd.sync()
            }
            // Verify by reading back from disk and decrypting before touching the original.
            val readBack = EncryptedFileCodec.decryptBytes(logicalPath, tmp.readBytes()) { id -> if (id == guardId) key else null }
            if (!readBack.contentEquals(plaintext)) {
              throw IOException("Verification mismatch after encrypting $relPath")
            }
            beforeSwap(file)
            if (file.length() != lenBefore || file.lastModified() != modBefore) {
              throw IOException("File changed during migration: $relPath")
            }
            if (!tmp.renameTo(file)) {
              file.writeBytes(ciphertext)
              tmp.delete()
            }
            migrated++
          } catch (e: Throwable) {
            tmp.delete()
            throw e
          }
        }
      }
      return MigrationResult(migrated, coversDeleted, error = null)
    } catch (e: Throwable) {
      return MigrationResult(migrated, coversDeleted, error = e.message ?: "Encryption migration failed")
    }
  }

  /** Decrypts every `PLEN` file in [notebookDirs] back to plaintext atomically. */
  fun decryptNotebooks(
    notebookDirs: List<File>,
    keyLookup: (guardId: String) -> SecretKey?,
    beforeSwap: (File) -> Unit = {},
  ): MigrationResult {
    var migrated = 0
    try {
      for (dir in notebookDirs) {
        if (!dir.isDirectory) continue
        val notebookId = dir.name
        for ((relPath, file) in filesToMigrate(dir)) {
          if (!EncryptedFileCodec.isEncrypted(file)) continue
          val lenBefore = file.length()
          val modBefore = file.lastModified()
          val logicalPath = "$notebookId/$relPath"
          val plaintext = EncryptedFileCodec.readFileBytes(file, logicalPath, keyLookup)

          val tmp = File(file.parentFile, "${file.name}.mig.tmp")
          try {
            tmp.outputStream().use { out ->
              out.write(plaintext)
              out.fd.sync()
            }
            if (!tmp.readBytes().contentEquals(plaintext)) {
              throw IOException("Verification mismatch after decrypting $relPath")
            }
            beforeSwap(file)
            if (file.length() != lenBefore || file.lastModified() != modBefore) {
              throw IOException("File changed during migration: $relPath")
            }
            if (!tmp.renameTo(file)) {
              file.writeBytes(plaintext)
              tmp.delete()
            }
            migrated++
          } catch (e: Throwable) {
            tmp.delete()
            throw e
          }
        }
      }
      return MigrationResult(migrated, coversDeleted = 0, error = null)
    } catch (e: Throwable) {
      return MigrationResult(migrated, coversDeleted = 0, error = e.message ?: "Decryption migration failed")
    }
  }

  /** Lists `(relativePath, file)` pairs for every content/metadata file inside one notebook directory. */
  internal fun filesToMigrate(notebookDir: File): List<Pair<String, File>> {
    val result = ArrayList<Pair<String, File>>()
    for (name in CORE_FILES) {
      val f = File(notebookDir, name)
      if (f.isFile) result += name to f
    }
    val imagesDir = File(notebookDir, "images")
    if (imagesDir.isDirectory) {
      imagesDir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") }
        ?.sortedBy { it.name }
        ?.forEach { img -> result += "images/${img.name}" to img }
    }
    return result
  }

  /**
   * Scans [libraryRoot] (including `.trash/`, excluding `.keys/` and `.tmp` files) and returns
   * every file whose `PLEN` header still references [guardId].
   *
   * Must be checked before removing a folder encryption key so a moved or trashed notebook is
   * never left permanently unreadable.
   */
  fun filesUsingGuardId(libraryRoot: File, guardId: String): List<File> {
    if (!libraryRoot.isDirectory) return emptyList()
    val keysDir = File(libraryRoot, ".keys")
    val found = ArrayList<File>()
    fun walk(dir: File) {
      val entries = dir.listFiles() ?: return
      for (entry in entries) {
        if (entry == keysDir) continue
        if (entry.isDirectory) {
          walk(entry)
        } else if (entry.isFile && !entry.name.endsWith(".tmp")) {
          if (EncryptedFileCodec.peekGuardId(entry) == guardId) found += entry
        }
      }
    }
    walk(libraryRoot)
    return found
  }
}
