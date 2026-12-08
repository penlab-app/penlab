package dev.penlab.app.ink

import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule behind [openCommitted]: a read from another thread must never disturb a save in progress. AtomicFile itself is
 * a stub on the JVM, so this plays its save by hand (write `<name>.new`, rename it over the file) around a read.
 */
class OpenCommittedTest {
  private val dir = Files.createTempDirectory("open-committed").toFile()

  @Test
  fun aReadDuringASaveLeavesTheSaveInProgressAlone() {
    val base = File(dir, "notebook.graphite").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val pending = File(dir, "notebook.graphite.new")
    pending.outputStream().use { save ->
      save.write(byteArrayOf(4, 5))
      // Another thread reads while the save is half written: it gets the last complete save...
      assertArrayEquals(byteArrayOf(1, 2, 3), openCommitted(base).use { it.readBytes() })
      // ...and the half-written save is still there (AtomicFile.openRead() deleted it).
      assertTrue(pending.exists())
      save.write(byteArrayOf(6))
    }
    assertTrue("the save's final rename works", pending.renameTo(base))
    assertArrayEquals(byteArrayOf(4, 5, 6), base.readBytes())
  }

  @Test
  fun aStreamOpenedBeforeTheRenameKeepsReadingTheWholeOldSave() {
    val base = File(dir, "notebook.graphite").apply { writeBytes(ByteArray(100_000) { 7 }) }
    val stream = openCommitted(base)
    File(dir, "notebook.graphite.new").apply { writeBytes(byteArrayOf(9)) }.renameTo(base)
    val read = stream.use { it.readBytes() }
    assertEquals(100_000, read.size)
    assertTrue(read.all { it == 7.toByte() })
  }

  @Test(expected = FileNotFoundException::class)
  fun noFileIsNotFound() {
    openCommitted(File(dir, "missing.graphite"))
  }
}
