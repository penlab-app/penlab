package dev.penlab.app.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatestInfosTest {
  private fun info(id: String, pages: Int) =
    NotebookInfo(id, id, "", NotebookKind.A4, dev.penlab.app.ink.PageStyle.BLANK, pages, emptyList(), 0, 0)

  @Test
  fun aListReadBeforeTheWriteDoesNotBringTheOldPageCountBack() {
    val latest = LatestInfos()
    val before = latest.onDisk()
    val read = listOf(info("a", 1), info("b", 1)) // the library is being read ...
    latest.changed(info("a", 4)) // ... while three pages are added
    assertEquals(listOf(4, 1), latest.over(read, before).map { it.pageCount })
    assertEquals("also for a card tapped before the next read", 4, latest.of("a")?.pageCount)
  }

  @Test
  fun onceReadBackTheDiskHasTheLastWord() {
    val latest = LatestInfos()
    val four = info("a", 4)
    latest.changed(four)
    latest.written(four)
    assertEquals(listOf(4), latest.over(listOf(info("a", 4)), latest.onDisk()).map { it.pageCount })
    assertNull("a later change made on the disk itself is not hidden", latest.of("a"))
  }

  @Test
  fun aWriteThatFailedKeepsWaitingAndAnOlderWriteDoesNotCountForANewerChange() {
    val latest = LatestInfos()
    val old = info("a", 2)
    latest.changed(old)
    latest.changed(info("a", 3))
    latest.written(old)
    assertEquals(listOf(3), latest.waiting().map { it.pageCount })
    assertEquals(listOf(3), latest.over(listOf(old), latest.onDisk()).map { it.pageCount })
  }
}
