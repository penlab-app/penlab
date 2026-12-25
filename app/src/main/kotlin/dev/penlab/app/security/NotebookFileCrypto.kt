package dev.penlab.app.security

import java.io.File
import java.util.UUID
import javax.crypto.SecretKey

/**
 * Per-notebook file encryption facade used by `PageStore`, `HandwritingIndex`, `ItemPainter`,
 * `PluginItemMaterialiser`, and `NotebookStore`.
 *
 * Reads detect `PLEN` automatically; writes encrypt whenever the notebook's folder currently has
 * an active encryption key. Throws [NotebookDecryptionException] without modifying disk if a `PLEN`
 * file cannot be decrypted.
 */
class NotebookCrypto(
  val notebookId: String,
  private val writeKey: () -> Pair<String, SecretKey>?,
  private val readKey: (guardId: String) -> SecretKey?,
) {
  /** Reads [file], decrypting if it starts with `PLEN`. Never modifies [file] on failure. */
  fun readBytes(file: File, relPath: String): ByteArray =
    EncryptedFileCodec.readFileBytes(file, "$notebookId/$relPath", readKey)

  /** Atomically writes [plaintext] to [file], encrypting if this notebook's folder is encrypted. */
  fun writeBytes(file: File, relPath: String, plaintext: ByteArray) =
    EncryptedFileCodec.writeFileAtomic(file, "$notebookId/$relPath", plaintext, writeKey())

  /** Whether what is written now gets encrypted. */
  val encrypts: Boolean get() = writeKey() != null

  /**
   * Encrypts what an older PenLab left readable in the encrypted notebook at [dir] (fills, PDF crops, pasted photos). Each file is
   * read back before it is swapped in; one that fails stays as it was. Null if the folder is not encrypted. Not on the main thread.
   */
  fun encryptLeftovers(dir: File): MigrationResult? =
    writeKey()?.let { (guardId, key) -> FolderEncryptionMigration.encryptNotebooks(listOf(dir), guardId, key) }

  /** Puts the finished [file] at [target]. Only an encrypted folder needs it in memory: a scanned book can be larger than that. */
  fun moveIn(file: File, target: File, relPath: String) {
    if (encrypts) {
      writeBytes(target, relPath, file.readBytes())
      file.delete()
    } else if (!file.renameTo(target)) {
      file.copyTo(target, overwrite = true)
      file.delete()
    }
  }

  /** True if [file] on disk begins with the `PLEN` magic header. */
  fun isEncryptedFile(file: File): Boolean = EncryptedFileCodec.isEncrypted(file)
}

/**
 * Library-wide crypto coordinator connecting [FolderKeyRing] and current [FolderGuards].
 */
class LibraryCrypto(
  val keyRing: FolderKeyRing,
  private val guardsProvider: () -> FolderGuards,
) {
  /** Returns a [NotebookCrypto] scoped to [notebookId] and its current [folder]. */
  fun forNotebook(notebookId: String, folder: String): NotebookCrypto =
    NotebookCrypto(
      notebookId = notebookId,
      writeKey = {
        val guardId = guardsProvider().encryptionGuardIdFor(folder)
        guardId?.let { id -> keyRing.keyFor(id)?.let { id to it } }
      },
      readKey = keyRing::keyFor,
    )

  /** Reads `notebook.properties` before the notebook's folder path is known. */
  fun readMetadata(notebookId: String, metaFile: File): ByteArray =
    EncryptedFileCodec.readFileBytes(metaFile, "$notebookId/notebook.properties", keyRing::keyFor)

  /**
   * Returns a readable PDF file for `PdfRenderer`: if [pdfFile] is plain, returns `(pdfFile, false)`;
   * if `PLEN`-encrypted, decrypts into an ephemeral file under [scratchDir] and returns `(tempFile, true)`.
   * Caller must delete the temp file when closing the PDF and on lock teardown.
   */
  fun prepareReadablePdf(notebookId: String, pdfFile: File, scratchDir: File): Pair<File, Boolean> {
    if (!EncryptedFileCodec.isEncrypted(pdfFile)) return pdfFile to false
    val plain = EncryptedFileCodec.readFileBytes(pdfFile, "$notebookId/document.pdf", keyRing::keyFor)
    scratchDir.mkdirs()
    val tmp = File(scratchDir, "${UUID.randomUUID()}.pdf")
    tmp.writeBytes(plain)
    return tmp to true
  }
}

/**
 * A notebook's pictures (`images/<name>`), read and written as its folder wants them. [crypto] is null only where a notebook has
 * no keys at all (tests).
 */
class NotebookPictures(val dir: File, private val crypto: NotebookCrypto?) {
  fun write(name: String, bytes: ByteArray) {
    dir.mkdirs()
    val file = File(dir, name)
    if (crypto != null) crypto.writeBytes(file, "images/$name", bytes) else file.writeBytes(bytes)
  }

  fun read(name: String): ByteArray = File(dir, name).let { crypto?.readBytes(it, "images/$name") ?: it.readBytes() }

  /** Brings the picture [name] over from another notebook. The bytes on the disk are no use here: they are tied to that notebook. */
  fun adopt(name: String, from: NotebookPictures) {
    if (from.dir != dir && !File(dir, name).exists()) write(name, from.read(name))
  }
}
