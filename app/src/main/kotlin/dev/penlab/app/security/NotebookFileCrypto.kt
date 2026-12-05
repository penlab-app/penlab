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
