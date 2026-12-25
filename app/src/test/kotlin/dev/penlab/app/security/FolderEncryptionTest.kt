package dev.penlab.app.security

import dev.penlab.app.ink.PageFile
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.ink.SavedItem
import dev.penlab.app.ink.SavedPage
import dev.penlab.app.notes.LibraryLocation
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.notes.NotebookStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderEncryptionTest {

  private fun tempDir(prefix: String): File = Files.createTempDirectory(prefix).toFile()

  @Test
  fun plenEnvelopeRoundTripsAndFailsSafelyOnWrongKeyTamperOrAadMismatch() {
    val dir = tempDir("plen-codec-test")
    try {
      val keyRight = generateAes256Key()
      val keyWrong = generateAes256Key()
      val guardId = "guard-uuid-1"
      val logicalPath = "nb-123/notebook.graphite"
      val secretPlaintext = "Private handwritten entry — never readable over USB".toByteArray(Charsets.UTF_8)

      val file = File(dir, "notebook.graphite")
      EncryptedFileCodec.writeFileAtomic(file, logicalPath, secretPlaintext, guardId to keyRight)

      val onDisk = file.readBytes()
      assertTrue("File must start with PLEN magic", EncryptedFileCodec.isEncrypted(onDisk))
      assertEquals(guardId, EncryptedFileCodec.peekGuardId(onDisk))
      assertFalse("Ciphertext must not contain plaintext", String(onDisk, Charsets.ISO_8859_1).contains("Private handwritten"))

      // Correct key + correct AAD decrypts identically.
      val decrypted = EncryptedFileCodec.readFileBytes(file, logicalPath) { id -> if (id == guardId) keyRight else null }
      assertArrayEquals(secretPlaintext, decrypted)

      // Wrong key throws NotebookDecryptionException and leaves ciphertext byte-for-byte untouched.
      var threwWrongKey = false
      try {
        EncryptedFileCodec.readFileBytes(file, logicalPath) { keyWrong }
      } catch (_: NotebookDecryptionException) {
        threwWrongKey = true
      }
      assertTrue("Wrong key must fail with NotebookDecryptionException", threwWrongKey)
      assertArrayEquals("Ciphertext must remain untouched after wrong-key attempt", onDisk, file.readBytes())

      // Missing key throws NotebookDecryptionException and leaves file untouched.
      var threwMissing = false
      try {
        EncryptedFileCodec.readFileBytes(file, logicalPath) { null }
      } catch (_: NotebookDecryptionException) {
        threwMissing = true
      }
      assertTrue(threwMissing)
      assertArrayEquals(onDisk, file.readBytes())

      // AAD mismatch (ciphertext swapped to another notebook) fails authentication.
      var threwAad = false
      try {
        EncryptedFileCodec.readFileBytes(file, "other-nb/notebook.graphite") { keyRight }
      } catch (_: NotebookDecryptionException) {
        threwAad = true
      }
      assertTrue("Swapped notebook AAD must fail GCM auth", threwAad)

      // Single-bit ciphertext tamper fails authentication.
      val tampered = onDisk.copyOf()
      tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()
      var threwTamper = false
      try {
        EncryptedFileCodec.decryptBytes(logicalPath, tampered) { keyRight }
      } catch (_: NotebookDecryptionException) {
        threwTamper = true
      }
      assertTrue("Tampered ciphertext must fail GCM auth", threwTamper)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun recoveryCodeRewrapsAfterSimulatedReinstallAndWrongCodeFailsSafely() {
    val dir = tempDir("recovery-test")
    try {
      val sharedKeysDir = File(dir, "shared/.keys")
      val device1Private = File(dir, "device1/folder-keys")
      val device1Ring = FolderKeyRing(
        privateKeysDir = device1Private,
        sharedKeysDirProvider = { sharedKeysDir },
        masterKey = SoftwareMasterKey(),
        pbkdf2Iterations = 10_000, // fast iterations for multi-step test; 600k verified in dedicated test below
      )

      val created = device1Ring.createKeyForFolder("Private")
      assertEquals(RecoveryCode.CODE_LENGTH, RecoveryCode.normalize(created.recoveryCode).length)
      assertTrue(File(sharedKeysDir, "${created.guardId}.json").isFile)
      assertTrue(device1Ring.hasUsableKey(created.guardId))

      val payload = "Entry written before uninstall".toByteArray(Charsets.UTF_8)
      val cipherBlob = EncryptedFileCodec.encryptBytes(created.guardId, created.dataKey, "nb-1/notebook.graphite", payload)

      // Simulate app reinstall / new tablet: fresh Keystore master key + empty app-private folder-keys.
      val device2Private = File(dir, "device2/folder-keys")
      val device2Master = SoftwareMasterKey()
      val device2Ring = FolderKeyRing(
        privateKeysDir = device2Private,
        sharedKeysDirProvider = { sharedKeysDir },
        masterKey = device2Master,
        pbkdf2Iterations = 10_000,
      )
      assertFalse(device2Ring.hasUsableKey(created.guardId))
      val pending = device2Ring.discoverPendingRecoveries()
      assertEquals(1, pending.size)
      assertEquals("Private", pending[0].folder)
      assertEquals(created.guardId, pending[0].guardId)

      // Wrong recovery code fails safely with NotebookDecryptionException.
      var wrongThrew = false
      try {
        device2Ring.recoverWithCode(created.guardId, "AAAA-BBBB-CCCC-DDDD-EEEE-FFFF")
      } catch (_: NotebookDecryptionException) {
        wrongThrew = true
      }
      assertTrue(wrongThrew)
      assertFalse("Wrong code must not write any private wrap", device2Ring.hasUsableKey(created.guardId))
      assertEquals(1, device2Ring.discoverPendingRecoveries().size)

      // Correct recovery code (even lowercase without dashes) recovers AND re-wraps under device2's master key.
      val noisyInput = RecoveryCode.normalize(created.recoveryCode).lowercase()
      val recoveredKey = device2Ring.recoverWithCode(created.guardId, noisyInput)
      assertArrayEquals(created.dataKey.encoded, recoveredKey.encoded)
      assertTrue("Pending recoveries should now be empty", device2Ring.discoverPendingRecoveries().isEmpty())

      // Clear memory cache to prove daily use now unwraps transparently via device2's Keystore wrap.
      device2Ring.clearMemoryCache()
      val fromKeystore = device2Ring.keyFor(created.guardId)
      assertNotNull(fromKeystore)
      val plainAfterReinstall = EncryptedFileCodec.decryptBytes("nb-1/notebook.graphite", cipherBlob, device2Ring::keyFor)
      assertArrayEquals(payload, plainAfterReinstall)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun productionPbkdf2600kIterationsRoundTripsCleanly() {
    val rawKey = generateAes256Key().encoded
    val code = RecoveryCode.generate()
    val salt = ByteArray(RecoveryCode.SALT_BYTES) { (it * 7 + 3).toByte() }

    val wrapped = RecoveryCode.wrapDataKey(rawKey, "guard-600k", code, salt, RecoveryCode.PRODUCTION_PBKDF2_ITERATIONS)
    val unwrapped = RecoveryCode.unwrapDataKey(wrapped, "guard-600k", code, salt, RecoveryCode.PRODUCTION_PBKDF2_ITERATIONS)
    assertArrayEquals(rawKey, unwrapped)
  }

  @Test
  fun migrationHaltsCleanlyOnMidWayFailureWithoutDataLossAndResumesCleanly() {
    val dir = tempDir("migration-test")
    try {
      val nbDir = File(dir, "nb-uuid-1").apply { mkdirs() }
      val imgDir = File(nbDir, "images").apply { mkdirs() }

      val pageBytes = ByteArrayOutputStream().apply {
        PageFile.write(SavedPage("DOTTED", FloatArray(9), emptyList(), listOf(SavedItem(1, "t1", 10f, 10f, 50f, 10f, 0f, "Secret text", 0xFF000000.toInt(), 50f))), this)
      }.toByteArray()
      val searchBytes = "GRSI 1\n1\t0\t0\t0\t10\t10\tMy private handwriting\n".toByteArray(Charsets.UTF_8)
      val imgBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
      val propsBytes = "title=2026-12-05\nfolder=Private/2026/12\n".toByteArray(Charsets.UTF_8)

      File(nbDir, "notebook.graphite").writeBytes(pageBytes)
      File(nbDir, "search.txt").writeBytes(searchBytes)
      File(imgDir, "photo.png").writeBytes(imgBytes)
      File(nbDir, "notebook.properties").writeBytes(propsBytes)
      File(nbDir, "cover.jpg").writeBytes(byteArrayOf(1, 2, 3))
      File(nbDir, "cover-dark.jpg").writeBytes(byteArrayOf(4, 5, 6))

      val key = generateAes256Key()
      val guardId = "guard-mig"

      // Inject an IO failure mid-way (on the 2nd file, before swapping it).
      var calls = 0
      val partial = FolderEncryptionMigration.encryptNotebooks(listOf(nbDir), guardId, key) {
        calls++
        if (calls == 2) throw IOException("Simulated disk full mid-migration")
      }
      assertFalse("Migration must report failure", partial.ok)
      assertEquals(1, partial.filesMigrated)
      assertEquals(2, partial.coversDeleted)
      assertFalse(File(nbDir, "cover.jpg").exists())
      assertFalse(File(nbDir, "cover-dark.jpg").exists())
      assertTrue("No .mig.tmp files may remain after failure", nbDir.walkTopDown().none { it.name.endsWith(".mig.tmp") })

      // Every single file is still 100% readable (1st file decrypted, remaining files intact plaintext).
      assertArrayEquals(pageBytes, EncryptedFileCodec.readFileBytes(File(nbDir, "notebook.graphite"), "nb-uuid-1/notebook.graphite") { key })
      assertArrayEquals(searchBytes, EncryptedFileCodec.readFileBytes(File(nbDir, "search.txt"), "nb-uuid-1/search.txt") { key })
      assertArrayEquals(imgBytes, EncryptedFileCodec.readFileBytes(File(imgDir, "photo.png"), "nb-uuid-1/images/photo.png") { key })
      assertArrayEquals(propsBytes, EncryptedFileCodec.readFileBytes(File(nbDir, "notebook.properties"), "nb-uuid-1/notebook.properties") { key })

      // Resuming migration finishes the remaining 3 files cleanly and idempotently.
      val resumed = FolderEncryptionMigration.encryptNotebooks(listOf(nbDir), guardId, key)
      assertTrue(resumed.ok)
      assertEquals(3, resumed.filesMigrated)
      assertTrue(EncryptedFileCodec.isEncrypted(File(nbDir, "notebook.graphite")))
      assertTrue(EncryptedFileCodec.isEncrypted(File(nbDir, "search.txt")))
      assertTrue(EncryptedFileCodec.isEncrypted(File(imgDir, "photo.png")))
      assertTrue(EncryptedFileCodec.isEncrypted(File(nbDir, "notebook.properties")))

      // Plaintext words must not appear on disk in search.txt or notebook.properties.
      assertFalse(File(nbDir, "search.txt").readText(Charsets.ISO_8859_1).contains("private handwriting"))
      assertFalse(File(nbDir, "notebook.properties").readText(Charsets.ISO_8859_1).contains("2026-12-05"))

      // Decrypt migration restores original bytes identically.
      val decRes = FolderEncryptionMigration.decryptNotebooks(listOf(nbDir), { id -> if (id == guardId) key else null })
      assertTrue(decRes.ok)
      assertEquals(4, decRes.filesMigrated)
      assertArrayEquals(pageBytes, File(nbDir, "notebook.graphite").readBytes())
      assertArrayEquals(searchBytes, File(nbDir, "search.txt").readBytes())
      assertArrayEquals(imgBytes, File(imgDir, "photo.png").readBytes())
      assertArrayEquals(propsBytes, File(nbDir, "notebook.properties").readBytes())
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun notebookStoreEncryptsMetadataAndSkipsUnrecoveredNotebooksSafely() {
    val dir = tempDir("store-crypto-test")
    try {
      val privateDir = File(dir, "private")
      val sharedDir = File(dir, "shared").apply { mkdirs() }
      val location = LibraryLocation(privateDir, sharedDir) { true }

      val keyRing = FolderKeyRing(
        privateKeysDir = File(privateDir, "folder-keys"),
        sharedKeysDirProvider = { File(location.root, ".keys") },
        masterKey = SoftwareMasterKey(),
        pbkdf2Iterations = 10_000,
      )
      val created = keyRing.createKeyForFolder("Private")
      var guards = FolderGuards(setOf("Private"), mapOf("Private" to created.guardId))
      val crypto = LibraryCrypto(keyRing) { guards }
      val store = NotebookStore(location, crypto)

      val privNb = store.create("Secret Title", "Private/2026/12", NotebookKind.A4, PageStyle.DOTTED)
      val pubNb = store.create("Public Notes", "Courses", NotebookKind.A4, PageStyle.LINED)

      val privMeta = File(store.notebookDir(privNb), "notebook.properties")
      val pubMeta = File(store.notebookDir(pubNb), "notebook.properties")
      assertTrue("Encrypted folder metadata must be PLEN ciphertext", EncryptedFileCodec.isEncrypted(privMeta))
      assertFalse("Encrypted metadata must hide title on disk", privMeta.readText(Charsets.ISO_8859_1).contains("Secret Title"))
      assertFalse("Public folder metadata stays plain", EncryptedFileCodec.isEncrypted(pubMeta))

      // With key present, list() reads both notebooks (and skips `.keys/`).
      val listed = store.list()
      assertEquals(setOf(privNb.id, pubNb.id), listed.map { it.id }.toSet())
      assertEquals("Secret Title", listed.first { it.id == privNb.id }.title)

      // Simulated reinstall without recovery: private notebook is skipped safely without touching its files.
      val freshRing = FolderKeyRing(
        privateKeysDir = File(dir, "fresh-private/folder-keys"),
        sharedKeysDirProvider = { File(location.root, ".keys") },
        masterKey = SoftwareMasterKey(),
        pbkdf2Iterations = 10_000,
      )
      val freshStore = NotebookStore(location, LibraryCrypto(freshRing) { FolderGuards() })
      val beforeBytes = privMeta.readBytes()
      val listedUnrecovered = freshStore.list()
      assertEquals(listOf(pubNb.id), listedUnrecovered.map { it.id })
      assertArrayEquals("Unrecovered encrypted metadata must remain byte-for-byte intact", beforeBytes, privMeta.readBytes())

      // Recovering with the recovery code makes the encrypted notebook readable again immediately.
      freshRing.recoverWithCode(created.guardId, created.recoveryCode)
      val listedRecovered = freshStore.list()
      assertEquals(setOf(privNb.id, pubNb.id), listedRecovered.map { it.id }.toSet())
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun migrationDetectsConcurrentFileWriteBeforeSwapAndPreservesNewerData() {
    val dir = tempDir("migration-race-test")
    try {
      val nbDir = File(dir, "nb-race-1").apply { mkdirs() }
      val pageFile = File(nbDir, "notebook.graphite")
      val originalPlain = "older strokes v1".toByteArray(Charsets.UTF_8)
      val newerPlain = "newer strokes saved concurrently during migration v2!".toByteArray(Charsets.UTF_8)
      pageFile.writeBytes(originalPlain)
      pageFile.setLastModified(1_700_000_000_000L)

      val key = generateAes256Key()
      val guardId = "guard-race"

      // Encrypt case: simulate an autosave writing newer plaintext right before swap.
      val encRes = FolderEncryptionMigration.encryptNotebooks(listOf(nbDir), guardId, key) { target ->
        if (target == pageFile) {
          target.writeBytes(newerPlain)
          target.setLastModified(1_700_000_005_000L)
        }
      }
      assertFalse("Migration must halt when target file changed before swap", encRes.ok)
      assertEquals(0, encRes.filesMigrated)
      assertArrayEquals("Newer plaintext must not be overwritten by stale ciphertext", newerPlain, pageFile.readBytes())
      assertTrue("No .mig.tmp files may remain", nbDir.walkTopDown().none { it.name.endsWith(".mig.tmp") })

      // Now encrypt cleanly, then test decrypt race: simulate a newer encrypted save before swap.
      assertTrue(FolderEncryptionMigration.encryptNotebooks(listOf(nbDir), guardId, key).ok)
      pageFile.setLastModified(1_700_000_010_000L)
      val newerPlainV3 = "even newer strokes v3 saved while decrypting!".toByteArray(Charsets.UTF_8)
      val newerCipherV3 = EncryptedFileCodec.encryptBytes(guardId, key, "nb-race-1/notebook.graphite", newerPlainV3)

      val decRes = FolderEncryptionMigration.decryptNotebooks(listOf(nbDir), { id -> if (id == guardId) key else null }) { target ->
        if (target == pageFile) {
          target.writeBytes(newerCipherV3)
          target.setLastModified(1_700_000_015_000L)
        }
      }
      assertFalse("Decrypt migration must halt when target file changed before swap", decRes.ok)
      assertEquals(0, decRes.filesMigrated)
      assertArrayEquals(
        "Newer encrypted content must remain intact",
        newerPlainV3,
        EncryptedFileCodec.readFileBytes(pageFile, "nb-race-1/notebook.graphite") { key },
      )
      assertTrue(nbDir.walkTopDown().none { it.name.endsWith(".mig.tmp") })
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun removeKeyIfUnusedScansLibraryAndTrashAndKeepsKeyWhilePlenFilesRemain() {
    val dir = tempDir("remove-key-scan-test")
    try {
      val privateKeysDir = File(dir, "private/folder-keys")
      val libraryRoot = File(dir, "shared").apply { mkdirs() }
      val keyRing = FolderKeyRing(
        privateKeysDir = privateKeysDir,
        sharedKeysDirProvider = { File(libraryRoot, ".keys") },
        masterKey = SoftwareMasterKey(),
        pbkdf2Iterations = 10_000,
      )
      val created = keyRing.createKeyForFolder("Private")
      val guardId = created.guardId

      // Active notebook + trashed notebook both encrypted under guardId.
      val activeDir = File(libraryRoot, "nb-active").apply { mkdirs() }
      val trashDir = File(libraryRoot, ".trash/nb-trashed").apply { mkdirs() }
      val activePayload = "Active note bytes".toByteArray(Charsets.UTF_8)
      val trashPayload = "Trashed note bytes".toByteArray(Charsets.UTF_8)
      File(activeDir, "notebook.graphite").writeBytes(activePayload)
      File(trashDir, "notebook.graphite").writeBytes(trashPayload)

      assertTrue(FolderEncryptionMigration.encryptNotebooks(listOf(activeDir, trashDir), guardId, created.dataKey).ok)
      assertEquals(2, FolderEncryptionMigration.filesUsingGuardId(libraryRoot, guardId).size)

      // Decrypt active notebook, leaving only the trashed notebook encrypted.
      assertTrue(FolderEncryptionMigration.decryptNotebooks(listOf(activeDir), keyRing::keyFor).ok)
      val remainingInTrash = FolderEncryptionMigration.filesUsingGuardId(libraryRoot, guardId)
      assertEquals(1, remainingInTrash.size)
      assertEquals(File(trashDir, "notebook.graphite"), remainingInTrash[0])

      // removeKeyIfUnused MUST refuse to delete the key while .trash/ still has a PLEN file for guardId.
      assertFalse(keyRing.removeKeyIfUnused(guardId, libraryRoot))
      assertTrue("Private wrap must be kept", File(privateKeysDir, "$guardId.wrap").isFile)
      assertTrue("Recovery bundle must be kept", File(libraryRoot, ".keys/$guardId.json").isFile)
      assertArrayEquals(
        "Trashed notebook must remain decryptable",
        trashPayload,
        EncryptedFileCodec.readFileBytes(File(trashDir, "notebook.graphite"), "nb-trashed/notebook.graphite", keyRing::keyFor),
      )

      // Once the trashed notebook is permanently deleted, removeKeyIfUnused cleans up both wraps.
      trashDir.deleteRecursively()
      assertTrue(FolderEncryptionMigration.filesUsingGuardId(libraryRoot, guardId).isEmpty())
      assertTrue(keyRing.removeKeyIfUnused(guardId, libraryRoot))
      assertFalse(File(privateKeysDir, "$guardId.wrap").exists())
      assertFalse(File(libraryRoot, ".keys/$guardId.json").exists())
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun movingNotebookAcrossEncryptionBoundaryEncryptsIntoAndDecryptsOutOfFolder() {
    val dir = tempDir("move-boundary-test")
    try {
      val privateDir = File(dir, "private")
      val sharedDir = File(dir, "shared").apply { mkdirs() }
      val location = LibraryLocation(privateDir, sharedDir) { true }
      val keyRing = FolderKeyRing(
        privateKeysDir = File(privateDir, "folder-keys"),
        sharedKeysDirProvider = { File(location.root, ".keys") },
        masterKey = SoftwareMasterKey(),
        pbkdf2Iterations = 10_000,
      )
      val created = keyRing.createKeyForFolder("Private")
      val guards = FolderGuards(setOf("Private"), mapOf("Private" to created.guardId))
      val store = NotebookStore(location, LibraryCrypto(keyRing) { guards })

      // Create a plain notebook with strokes, search index, image, and cover.
      val nb = store.create("Lab Entry", "Courses", NotebookKind.A4, PageStyle.LINED)
      val nbDir = store.notebookDir(nb)
      val imgDir = File(nbDir, "images").apply { mkdirs() }
      val pageBytes = "plain strokes".toByteArray(Charsets.UTF_8)
      val searchBytes = "GRSI 1\n1\t0\t0\t0\t10\t10\tlab notes\n".toByteArray(Charsets.UTF_8)
      val imgBytes = byteArrayOf(10, 20, 30, 40)
      File(nbDir, "notebook.graphite").writeBytes(pageBytes)
      File(nbDir, "search.txt").writeBytes(searchBytes)
      File(imgDir, "diagram.png").writeBytes(imgBytes)
      File(nbDir, "cover.jpg").writeBytes(byteArrayOf(1, 2, 3))

      // Move INTO encrypted folder: write updated metadata + encrypt all remaining files.
      val movedIn = nb.copy(folder = "Private")
      store.write(movedIn)
      val encRes = FolderEncryptionMigration.encryptNotebooks(listOf(nbDir), created.guardId, created.dataKey)
      assertTrue(encRes.ok)
      assertFalse("Cover must be deleted when moving into encrypted folder", File(nbDir, "cover.jpg").exists())
      assertTrue(EncryptedFileCodec.isEncrypted(File(nbDir, "notebook.properties")))
      assertTrue(EncryptedFileCodec.isEncrypted(File(nbDir, "notebook.graphite")))
      assertTrue(EncryptedFileCodec.isEncrypted(File(nbDir, "search.txt")))
      assertTrue(EncryptedFileCodec.isEncrypted(File(imgDir, "diagram.png")))
      assertEquals("Private", store.list().single().folder)

      // Move OUT without key fails BEFORE changing metadata: files stay encrypted and unmoved.
      val failedDec = FolderEncryptionMigration.decryptNotebooks(listOf(nbDir), { null })
      assertFalse(failedDec.ok)
      assertEquals("Private", store.list().single().folder)
      assertTrue(EncryptedFileCodec.isEncrypted(File(nbDir, "notebook.graphite")))

      // Move OUT with key present: decrypt BEFORE writing updated plain metadata.
      val decRes = FolderEncryptionMigration.decryptNotebooks(listOf(nbDir), keyRing::keyFor)
      assertTrue(decRes.ok)
      val movedOut = movedIn.copy(folder = "Courses")
      store.write(movedOut)
      assertFalse(EncryptedFileCodec.isEncrypted(File(nbDir, "notebook.properties")))
      assertFalse(EncryptedFileCodec.isEncrypted(File(nbDir, "notebook.graphite")))
      assertFalse(EncryptedFileCodec.isEncrypted(File(nbDir, "search.txt")))
      assertFalse(EncryptedFileCodec.isEncrypted(File(imgDir, "diagram.png")))
      assertArrayEquals(pageBytes, File(nbDir, "notebook.graphite").readBytes())
      assertArrayEquals(searchBytes, File(nbDir, "search.txt").readBytes())
      assertArrayEquals(imgBytes, File(imgDir, "diagram.png").readBytes())
      assertTrue(FolderEncryptionMigration.filesUsingGuardId(location.root, created.guardId).isEmpty())
      assertEquals("Courses", store.list().single().folder)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun aHugePdfForAPlainFolderIsMovedNotReadIntoMemory() {
    val root = tempDir("huge-pdf")
    try {
      val location = LibraryLocation(File(root, "files").apply { mkdirs() }, File(root, "Documents/PenLab")) { false }
      val ring = FolderKeyRing(File(root, "folder-keys"), { File(location.root, ".keys") }, SoftwareMasterKey(), pbkdf2Iterations = 10_000)
      val pdf = File(root, "scan.pdf")
      java.io.RandomAccessFile(pdf, "rw").use { it.setLength(3L * 1024 * 1024 * 1024) } // sparse: takes no room
      val made = NotebookStore(location, LibraryCrypto(ring) { FolderGuards() }).createFromImport(
        dev.penlab.plugin.ImportedNotebook("Scan", 210f, 297f, listOf(dev.penlab.plugin.ImportedPage(backgroundPdfPage = 0)), backgroundPdf = pdf), "",
      )!!
      assertEquals(3L * 1024 * 1024 * 1024, NotebookStore(location).pdfFile(made).length())
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun aPictureGoesFromOneNotebookToAnotherWhateverTheirFoldersAre() {
    val root = tempDir("pictures")
    try {
      val key = generateAes256Key()
      fun pictures(id: String, encrypted: Boolean) =
        NotebookPictures(File(root, "$id/images"), NotebookCrypto(id, writeKey = { if (encrypted) "guard" to key else null }, readKey = { key }))
      val photo = "a photo".toByteArray()
      for ((from, to) in listOf(true to false, false to true, true to true, false to false)) {
        val source = pictures("from-$from-$to", from)
        val target = pictures("to-$from-$to", to)
        source.write("p.jpg", photo)
        target.adopt("p.jpg", source)
        assertArrayEquals("encrypted $from to $to", photo, target.read("p.jpg"))
        assertEquals("on the disk as its folder wants it", to, EncryptedFileCodec.isEncrypted(File(target.dir, "p.jpg")))
      }
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun renamingAnEncryptedFolderNeverWritesTheTitlesReadable() {
    val root = tempDir("rename-encrypted")
    try {
      val location = LibraryLocation(File(root, "private"), File(root, "shared").apply { mkdirs() }) { true }
      val ring = FolderKeyRing(File(root, "folder-keys"), { File(location.root, ".keys") }, SoftwareMasterKey(), pbkdf2Iterations = 10_000)
      val id = ring.createKeyForFolder("Private").guardId
      val before = FolderGuards(setOf("Private"), mapOf("Private" to id))
      val after = before.renamed("Private", "Diary")
      var guards = before
      val store = NotebookStore(location, LibraryCrypto(ring) { guards })
      val made = store.create("Secret title", "Private", NotebookKind.A4, PageStyle.DOTTED)
      guards = FolderGuards.during(before, after)
      store.renameFolder("Private", "Diary")
      assertTrue(EncryptedFileCodec.isEncrypted(File(store.notebookDir(made), "notebook.properties")))
      guards = after
      assertEquals("Diary", store.list().single().folder)
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun whatAnOlderVersionLeftReadableIsEncryptedAndStillReads() {
    val root = tempDir("leftovers")
    try {
      val key = generateAes256Key()
      val dir = File(root, "nb")
      fun crypto(encrypted: Boolean) = NotebookCrypto("nb", writeKey = { if (encrypted) "guard" to key else null }, readKey = { key })
      val fill = "a fill".toByteArray()
      val page = "a page".toByteArray()
      NotebookPictures(File(dir, "images"), crypto(false)).write("fill-1.png", fill)
      crypto(true).writeBytes(File(dir, "notebook.graphite"), "notebook.graphite", page)

      assertEquals("nothing happens in a plain folder", null, crypto(false).encryptLeftovers(dir))
      val done = crypto(true).encryptLeftovers(dir)!!
      assertTrue(done.ok)
      assertEquals("only the readable one", 1, done.filesMigrated)
      assertTrue(EncryptedFileCodec.isEncrypted(File(dir, "images/fill-1.png")))
      assertArrayEquals(fill, NotebookPictures(File(dir, "images"), crypto(true)).read("fill-1.png"))
      assertArrayEquals(page, crypto(true).readBytes(File(dir, "notebook.graphite"), "notebook.graphite"))
      assertEquals("a second time there is nothing left", 0, crypto(true).encryptLeftovers(dir)!!.filesMigrated)
    } finally {
      root.deleteRecursively()
    }
  }
}
