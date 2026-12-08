package dev.penlab.app.update

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The updater's download step ([Updates.saveDownload]) and its one-at-a-time guard ([Updates.SingleFlight]). */
class SaveDownloadTest {
  private val dir = Files.createTempDirectory("updates").toFile()

  @Test
  fun aDownloadLandsWholeAndLeavesNoTemporaryFile() {
    val dest = File(dir, "penlab-1.0.0.apk")
    val progress = ArrayList<Float>()
    Updates.saveDownload(ByteArrayInputStream(ByteArray(200_000) { 3 }), dest, 200_000) { progress += it }
    assertEquals(200_000L, dest.length())
    assertEquals(1f, progress.last(), 0f)
    assertEquals(listOf(dest.name), dir.list()!!.toList())
  }

  @Test
  fun twoDownloadsAtOnceDoNotWriteIntoEachOther() {
    val dest = File(dir, "penlab-1.0.0.apk")
    // The first download is still writing when the second one runs from start to finish.
    var second = false
    val first = object : InputStream() {
      private var n = 0
      override fun read(): Int = if (n++ < 10) 1 else -1
      override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (!second) {
          second = true
          Updates.saveDownload(ByteArrayInputStream(byteArrayOf(2, 2, 2)), dest, 3)
          assertArrayEquals(byteArrayOf(2, 2, 2), dest.readBytes())
        }
        return super.read(b, off, len)
      }
    }
    Updates.saveDownload(first, dest, 10)
    assertArrayEquals(ByteArray(10) { 1 }, dest.readBytes()) // one whole file, never a mix
    assertEquals(listOf(dest.name), dir.list()!!.toList())
  }

  @Test
  fun aDownloadThatCannotBeMovedIntoPlaceFailsLoudly() {
    val dest = File(dir, "penlab-1.0.0.apk").apply { mkdirs(); File(this, "inside").writeText("x") } // a folder that cannot be deleted
    try {
      Updates.saveDownload(ByteArrayInputStream(byteArrayOf(1)), dest, 1)
      fail("expected an IOException")
    } catch (_: IOException) {
    }
    assertTrue(dest.isDirectory)
    assertEquals(listOf(dest.name), dir.list()!!.toList()) // the temporary file is gone too
  }

  @Test
  fun onlyOneJobRunsAtATime() {
    val guard = Updates.SingleFlight()
    assertTrue(guard.tryStart())
    assertFalse(guard.tryStart()) // the second tap
    assertTrue(guard.isRunning)
    guard.finish()
    assertTrue(guard.tryStart())
  }
}
