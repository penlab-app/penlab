package dev.penlab.app.ui

import dev.penlab.app.ink.PageStyle
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySortTest {
  private fun nb(id: String, title: String = id, modified: Long = 0, kind: NotebookKind = NotebookKind.A4, pdf: Boolean = false) =
    NotebookInfo(id, title, "", kind, PageStyle.BLANK, 1, emptyList(), 0L, modified, pdfPages = if (pdf) listOf(0) else emptyList())

  private fun ids(list: List<NotebookInfo>) = list.map { it.id }

  // ---- Recent

  @Test
  fun recentIsNewestFirstWithIdAsTheTieBreak() {
    val list = listOf(nb("a", modified = 1), nb("c", modified = 5), nb("b", modified = 5))
    assertEquals(listOf("b", "c", "a"), ids(sortNotebooks(list, LibrarySort.RECENT)))
  }

  // ---- Name

  @Test
  fun nameIsAToZIgnoringCase() {
    val list = listOf(nb("1", "banana"), nb("2", "Apple"), nb("3", "cherry"), nb("4", "apricot"))
    assertEquals(listOf("Apple", "apricot", "banana", "cherry"), sortNotebooks(list, LibrarySort.NAME, Locale.ENGLISH).map { it.title })
  }

  @Test
  fun nameUsesTheLocalesRulesForAccents() {
    // Swedish puts a-with-ring after z; English sorts it with a.
    val list = listOf(nb("1", "Zebra"), nb("2", "Åke"), nb("3", "Apple"))
    assertEquals(listOf("Åke", "Apple", "Zebra"), sortNotebooks(list, LibrarySort.NAME, Locale.ENGLISH).map { it.title })
    assertEquals(listOf("Apple", "Zebra", "Åke"), sortNotebooks(list, LibrarySort.NAME, Locale.forLanguageTag("sv")).map { it.title })
  }

  @Test
  fun nameReadsNumbersAsNumbers() {
    val list = listOf(nb("1", "Lecture 10"), nb("2", "Lecture 2"), nb("3", "Lecture 1"), nb("4", "Lecture 2b"))
    assertEquals(listOf("Lecture 1", "Lecture 2", "Lecture 2b", "Lecture 10"), sortNotebooks(list, LibrarySort.NAME, Locale.ENGLISH).map { it.title })
  }

  @Test
  fun hugeNumbersDoNotOverflow() {
    val big = "9".repeat(40)
    val bigger = "1" + "0".repeat(40)
    val list = listOf(nb("1", "Week $bigger"), nb("2", "Week $big"))
    assertEquals(listOf("Week $big", "Week $bigger"), sortNotebooks(list, LibrarySort.NAME, Locale.ENGLISH).map { it.title })
  }

  @Test
  fun arabicIndicDigitsCountAsNumbersToo() {
    val ten = "١٠"
    val two = "٢"
    val list = listOf(nb("1", "Week $ten"), nb("2", "Week $two"))
    assertEquals(listOf("Week $two", "Week $ten"), sortNotebooks(list, LibrarySort.NAME, Locale.ENGLISH).map { it.title })
  }

  @Test
  fun equalNamesFallBackToNewestThenId() {
    val list = listOf(nb("a", "Notes", modified = 1), nb("c", "notes", modified = 9), nb("b", "NOTES", modified = 9))
    assertEquals(listOf("b", "c", "a"), ids(sortNotebooks(list, LibrarySort.NAME, Locale.ENGLISH)))
  }

  @Test
  fun aPrefixSortsBeforeALongerTitle() {
    val list = listOf(nb("1", "Notes 2024 final"), nb("2", "Notes 2024"), nb("3", ""))
    assertEquals(listOf("", "Notes 2024", "Notes 2024 final"), sortNotebooks(list, LibrarySort.NAME, Locale.ENGLISH).map { it.title })
  }

  // ---- Kind

  @Test
  fun kindGroupsNotebooksThenCanvasesThenPdfsNewestFirstInEach() {
    val list =
      listOf(
        nb("pdf-old", modified = 1, pdf = true),
        nb("canvas", modified = 9, kind = NotebookKind.INFINITE),
        nb("book-old", modified = 2),
        nb("pdf-new", modified = 8, pdf = true),
        nb("book-new", modified = 7),
      )
    assertEquals(listOf("book-new", "book-old", "canvas", "pdf-new", "pdf-old"), ids(sortNotebooks(list, LibrarySort.KIND)))
  }

  @Test
  fun aPdfNotebookIsAPdfEvenThoughItIsPagedLikeANotebook() {
    assertEquals(NotebookGroup.PDF, groupOf(nb("x", pdf = true)))
    assertEquals(NotebookGroup.CANVAS, groupOf(nb("x", kind = NotebookKind.INFINITE)))
    assertEquals(NotebookGroup.NOTEBOOK, groupOf(nb("x")))
  }

  @Test
  fun groupsAreCutInOrderAndEmptyOnesAreLeftOut() {
    val sorted = sortNotebooks(listOf(nb("p", pdf = true), nb("b")), LibrarySort.KIND)
    val groups = notebookGroups(sorted)
    assertEquals(listOf(NotebookGroup.NOTEBOOK, NotebookGroup.PDF), groups.map { it.first })
    assertEquals(listOf(listOf("b"), listOf("p")), groups.map { ids(it.second) })
  }

  @Test
  fun sortingNeverLosesOrDuplicatesNotebooks() {
    val list = (1..30).map { nb("n$it", "Title ${it % 7}", modified = (it % 5).toLong(), kind = if (it % 3 == 0) NotebookKind.INFINITE else NotebookKind.A4, pdf = it % 4 == 0) }
    for (sort in LibrarySort.entries) assertEquals(list.map { it.id }.toSet(), sortNotebooks(list, sort).map { it.id }.toSet())
    for (sort in LibrarySort.entries) assertEquals(30, sortNotebooks(list, sort).size)
  }

  // ---- storage and control

  @Test
  fun storedChoiceIsReadBackAndAnythingUnknownMeansRecent() {
    assertEquals(LibrarySort.RECENT, DEFAULT_LIBRARY_SORT)
    for (sort in LibrarySort.entries) assertEquals(sort, librarySortFromStorage(sort.name))
    assertEquals(LibrarySort.RECENT, librarySortFromStorage(null))
    assertEquals(LibrarySort.RECENT, librarySortFromStorage("OLDEST"))
    assertEquals(LibrarySort.RECENT, librarySortFromStorage(""))
  }

  @Test
  fun storedNamesAreStable() {
    // These strings are in people's preferences files: changing one silently resets their choice.
    assertEquals(listOf("RECENT", "NAME", "KIND"), LibrarySort.entries.map { it.name })
  }

  @Test
  fun sortControlOnlyAppearsWhenThereIsSomethingToSort() {
    assertFalse(showSortControl(0))
    assertFalse(showSortControl(1))
    assertTrue(showSortControl(2))
  }

  private fun inFolder(id: String, folder: String, modified: Long = 0) = nb(id, modified = modified).copy(folder = folder)

  @Test
  fun theSidebarListsTopLevelFoldersAToZWithEverythingBelowThemCounted() {
    val notebooks = listOf(inFolder("a", "Mechanics"), inFolder("b", "Mechanics/Lectures"), inFolder("c", "Diff Eq"), nb("d"))
    val courses = courseEntries(listOf("Mechanics", "Mechanics/Lectures", "Diff Eq", "Empty"), notebooks, Locale.ENGLISH)
    assertEquals(listOf("Diff Eq", "Empty", "Mechanics"), courses.map { it.name })
    assertEquals(listOf(1, 0, 2), courses.map { it.count })
  }

  @Test
  fun theSelectedCourseIsTheTopFolderOfWhereYouAre() {
    assertEquals(null, selectedCourse(""))
    assertEquals("Mechanics", selectedCourse("Mechanics/Lectures"))
  }

  @Test
  fun theListGroupsByCourseAtTheTopAndShowsOneFolderInside() {
    val notebooks = listOf(inFolder("m1", "Mechanics", 1), inFolder("m2", "Mechanics/Lectures", 2), inFolder("d1", "Diff Eq", 3), nb("loose", modified = 4))
    val top = listGroups(notebooks, "", LibrarySort.RECENT, Locale.ENGLISH)
    assertEquals(listOf("Diff Eq", "Mechanics", null), top.map { it.first })
    assertEquals(listOf("m2", "m1"), ids(top[1].second)) // newest first, sub-folders included
    val inside = listGroups(notebooks, "Mechanics", LibrarySort.RECENT, Locale.ENGLISH)
    assertEquals(listOf<String?>(null), inside.map { it.first })
    assertEquals(listOf("m1"), ids(inside.single().second))
  }

}
