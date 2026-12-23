package dev.penlab.app.export

import dev.penlab.app.ui.dragPicked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExportPagesTest {
  @Test
  fun readsPagesAsTyped() {
    assertEquals(listOf(2, 4, 5, 6), parsePages("3, 5-7", 10))
    assertEquals("order and repeats do not matter", listOf(0, 1, 2), parsePages("3,1-2, 2", 3))
    assertEquals(listOf(9), parsePages(" 10 ", 10))
  }

  @Test
  fun refusesWhatIsNotInTheNotebook() {
    for (bad in listOf("", ",", "0", "11", "3-", "7-5", "1-2-3", "two", "-3")) assertNull(bad, parsePages(bad, 10))
  }

  @Test
  fun numbersReadBackTheSame() {
    val pages = listOf(0, 2, 4, 5, 6, 11)
    assertEquals("1, 3, 5-7, 12", pageNumbers(pages))
    assertEquals(pages, parsePages(pageNumbers(pages), 12))
    assertEquals("", pageNumbers(emptyList()))
  }

  @Test
  fun draggingPicksOrLeavesARun() {
    assertEquals(setOf(0, 3, 4, 5), dragPicked(setOf(0), 5, 3))
    assertEquals("from a picked page it takes the run away", setOf(0), dragPicked(setOf(0, 3, 4, 5), 3, 5))
    assertEquals("dragging back gives up what was passed", setOf(3), dragPicked(emptySet(), 3, 3))
  }

  @Test
  fun theFileNameSaysThePages() {
    assertEquals("Quiz", exportTitle("Quiz", null))
    assertEquals("Quiz - page 3", exportTitle("Quiz", listOf(2)))
    assertEquals("Quiz - pages 3, 5-7", exportTitle("Quiz", listOf(2, 4, 5, 6)))
    assertEquals("Quiz - 30 pages", exportTitle("Quiz", List(30) { it * 2 }))
  }
}
