package dev.penlab.app.ink

import dev.penlab.app.security.NotebookDecryptionException
import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [readForRewrite]: only a page that is really absent may be replaced by a transform's result (PageStore.transformAndSave). */
class ReadForRewriteTest {
  @Test
  fun aReadPageIsHandedOn() {
    val r = readForRewrite(exists = { true }) { "page" }
    assertEquals("page", (r as PageRead.Read).page)
  }

  @Test
  fun noFileMeansNothingToKeep() {
    assertEquals(PageRead.Missing, readForRewrite<String>(exists = { false }) { throw FileNotFoundException("x") })
  }

  @Test
  fun aFileThatExistsButWillNotOpenIsNotMissing() {
    // FileInputStream throws FileNotFoundException for "permission denied" too.
    assertTrue(readForRewrite<String>(exists = { true }) { throw FileNotFoundException("EACCES") } is PageRead.Unreadable)
  }

  @Test
  fun aDamagedFileIsUnreadableNotEmpty() {
    assertTrue(readForRewrite<String>(exists = { true }) { throw IOException("not a PenLab page") } is PageRead.Unreadable)
    assertTrue(readForRewrite<String>(exists = { true }) { throw IllegalArgumentException("bad count") } is PageRead.Unreadable)
  }

  @Test
  fun aLockedFileIsLocked() {
    assertTrue(readForRewrite<String>(exists = { true }) { throw NotebookDecryptionException("locked") } is PageRead.Locked)
  }
}
