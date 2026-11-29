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

  private val termFolders = listOf(
    "CP",
    "Fall 2026",
    "Fall 2026/Mechanics of Materials",
    "Fall 2026/Mechanics of Materials/Tutorials",
    "Fall 2026/Mechanics of Materials/Lectures",
    "Fall 2026/Struct and Prop of Materials",
    "Fall 2026/Struct and Prop of Materials/Lectures",
  )
  private val termNotebooks = listOf(
    inFolder("t1", "Fall 2026/Mechanics of Materials/Tutorials", 1),
    inFolder("l1", "Fall 2026/Mechanics of Materials/Lectures", 2),
    inFolder("s1", "Fall 2026/Struct and Prop of Materials/Lectures", 3),
    inFolder("cp1", "CP", 4),
    nb("loose", modified = 5),
  )

  @Test
  fun aTermFolderOpensUpIntoItsCourses() {
    assertEquals(
      listOf("CP", "Fall 2026/Mechanics of Materials", "Fall 2026/Struct and Prop of Materials"),
      courseFolders(termFolders, termNotebooks),
    )
  }

  @Test
  fun aFolderWithNotebooksDirectlyInItIsACourseNotATerm() {
    val folders = listOf("Fall 2026", "Fall 2026/Mechanics", "Fall 2026/Mechanics/Lectures")
    assertEquals(listOf("Fall 2026/Mechanics"), courseFolders(folders, emptyList()))
    assertEquals(listOf("Fall 2026"), courseFolders(folders, listOf(inFolder("x", "Fall 2026"))))
  }

  @Test
  fun aFolderWhoseSubFoldersAreLeavesIsACourse() {
    // CP > Week 1 has no folders of its own, so CP is not a term.
    assertEquals(listOf("CP"), courseFolders(listOf("CP", "CP/Week 1", "CP/Week 2"), emptyList()))
  }

  @Test
  fun theSidebarListsEachCourseUnderItsTermAToZWithEverythingBelowItCounted() {
    val courses = courseEntries(termFolders + "Empty", termNotebooks, Locale.ENGLISH)
    assertEquals(listOf("CP", "Empty", "Mechanics of Materials", "Struct and Prop of Materials"), courses.map { it.name })
    assertEquals(listOf(null, null, "Fall 2026", "Fall 2026"), courses.map { it.term })
    assertEquals(listOf("CP", "Empty", "Fall 2026/Mechanics of Materials", "Fall 2026/Struct and Prop of Materials"), courses.map { it.path })
    assertEquals(listOf(1, 0, 2, 1), courses.map { it.count })
  }

  @Test
  fun aTermsCoursesStayTogetherAndAreAToZInsideIt() {
    val folders = listOf("Zoology", "Spring", "Spring/B", "Spring/B/x", "Spring/A", "Spring/A/x", "Algebra")
    assertEquals(listOf("Algebra", "Spring/A", "Spring/B", "Zoology"), courseEntries(folders, emptyList(), Locale.ENGLISH).map { it.path })
  }

  @Test
  fun theSelectedCourseIsTheOneHoldingWhereYouAre() {
    val courses = courseEntries(termFolders, termNotebooks, Locale.ENGLISH)
    assertEquals(null, selectedCourse(courses, ""))
    assertEquals("CP", selectedCourse(courses, "CP"))
    assertEquals("Fall 2026/Mechanics of Materials", selectedCourse(courses, "Fall 2026/Mechanics of Materials/Tutorials"))
    // The term itself is no course, and a name that only starts the same is not inside one.
    assertEquals(null, selectedCourse(courses, "Fall 2026"))
    assertEquals(null, selectedCourse(courses, "CP2"))
  }

  @Test
  fun theListGroupsByCourseAtTheTopAndShowsOneFolderInside() {
    val courses = courseEntries(termFolders, termNotebooks, Locale.ENGLISH)
    val top = listGroups(termNotebooks, courses, "", LibrarySort.RECENT, Locale.ENGLISH)
    assertEquals(listOf("CP", "Fall 2026/Mechanics of Materials", "Fall 2026/Struct and Prop of Materials", null), top.map { it.first })
    assertEquals(listOf("l1", "t1"), ids(top[1].second)) // newest first, sub-folders included
    val inside = listGroups(termNotebooks, courses, "Fall 2026/Mechanics of Materials", LibrarySort.RECENT, Locale.ENGLISH)
    assertEquals(listOf<String?>(null), inside.map { it.first })
    assertEquals(emptyList<String>(), ids(inside.single().second)) // only the folder's own notebooks
  }

  @Test
  fun aNotebookInAFolderThatIsNoCourseIsGroupedUnderItsTopFolder() {
    val courses = courseEntries(listOf("A"), emptyList(), Locale.ENGLISH)
    val groups = listGroups(listOf(inFolder("a", "A"), inFolder("g", "Ghost/Sub")), courses, "", LibrarySort.RECENT, Locale.ENGLISH)
    assertEquals(listOf<String?>("A", "Ghost"), groups.map { it.first })
  }

}
