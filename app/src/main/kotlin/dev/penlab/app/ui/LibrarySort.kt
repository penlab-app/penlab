package dev.penlab.app.ui

import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import java.text.Collator
import java.util.Locale

/*
 * How the library orders notebooks. Pure Kotlin (no Compose, no Android) so JVM tests can pin the
 * order down. Folders are not sorted here: they keep their own alphabetical order.
 */

/** The three orders of the library's Sort menu. [name] is what is stored in the preferences, so never rename an entry. */
enum class LibrarySort(val label: String, val hint: String) {
  RECENT("Recent", "Last edited first"),
  NAME("Name", "A to Z"),
  KIND("Kind", "Notebooks, canvases, PDFs"),
}

val DEFAULT_LIBRARY_SORT = LibrarySort.RECENT

/** Reads a stored choice; anything missing or unknown (an older or newer version) means [DEFAULT_LIBRARY_SORT]. */
fun librarySortFromStorage(stored: String?): LibrarySort = LibrarySort.entries.firstOrNull { it.name == stored } ?: DEFAULT_LIBRARY_SORT

/** What a notebook is, for the Kind order. A PDF notebook is told apart exactly like the card's PDF badge. */
enum class NotebookGroup(val heading: String) {
  NOTEBOOK("Notebooks"),
  CANVAS("Canvases"),
  PDF("PDFs"),
}

fun groupOf(notebook: NotebookInfo): NotebookGroup =
  when {
    notebook.pdfPages.isNotEmpty() -> NotebookGroup.PDF
    notebook.kind == NotebookKind.INFINITE -> NotebookGroup.CANVAS
    else -> NotebookGroup.NOTEBOOK
  }

/**
 * [notebooks] in the order [sort] asks for. Every order ends in "newest first, then id", so two
 * notebooks never swap places between redraws.
 *  - RECENT: last edited first.
 *  - NAME: A to Z, ignoring case and accents, by [locale]'s rules, with numbers in their natural
 *    order ("Lecture 2" before "Lecture 10").
 *  - KIND: notebooks, then endless canvases, then PDFs; each group last edited first.
 */
fun sortNotebooks(notebooks: List<NotebookInfo>, sort: LibrarySort, locale: Locale = Locale.getDefault()): List<NotebookInfo> {
  val recent = compareByDescending<NotebookInfo> { it.modified }.thenBy { it.id }
  val comparator: Comparator<NotebookInfo> =
    when (sort) {
      LibrarySort.RECENT -> recent
      LibrarySort.NAME -> {
        val titles = naturalComparator(locale)
        Comparator<NotebookInfo> { a, b -> titles.compare(a.title, b.title) }.then(recent)
      }
      LibrarySort.KIND -> compareBy<NotebookInfo> { groupOf(it).ordinal }.then(recent)
    }
  return notebooks.sortedWith(comparator)
}

/** [sorted] cut into its Kind groups, in group order (a group with nothing in it is left out). */
fun notebookGroups(sorted: List<NotebookInfo>): List<Pair<NotebookGroup, List<NotebookInfo>>> =
  sorted.groupBy(::groupOf).toList().sortedBy { it.first.ordinal }

/** The Sort button is only worth showing when there is something to put in order. */
fun showSortControl(notebookCount: Int): Boolean = notebookCount >= 2

/**
 * Compares two titles the way a person would: text by [locale]'s collation ignoring case and accents
 * ("apple" = "Apple"), runs of digits by their number ("2" < "10", also Arabic-Indic digits). Two
 * titles that differ only in case, accents or leading zeros compare equal; callers add a tie-break.
 */
internal fun naturalComparator(locale: Locale): Comparator<String> {
  val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
  return Comparator { a, b ->
    val left = chunks(a)
    val right = chunks(b)
    for (i in 0 until minOf(left.size, right.size)) {
      val x = left[i]
      val y = right[i]
      val c = if (x.isDigits && y.isDigits) compareNumbers(x.text, y.text) else collator.compare(x.text, y.text)
      if (c != 0) return@Comparator c
    }
    left.size - right.size
  }
}

private class Chunk(val text: String, val isDigits: Boolean)

/** "Lecture 12b" -> "Lecture ", "12", "b". */
private fun chunks(text: String): List<Chunk> {
  val out = ArrayList<Chunk>()
  var start = 0
  for (i in 1..text.length) {
    if (i == text.length || Character.isDigit(text[i]) != Character.isDigit(text[start])) {
      out.add(Chunk(text.substring(start, i), Character.isDigit(text[start])))
      start = i
    }
  }
  return out
}

/** Numbers of any length, no overflow: drop leading zeros, a longer number is bigger, else compare digit by digit. */
private fun compareNumbers(a: String, b: String): Int {
  val x = asciiDigits(a).trimStart('0')
  val y = asciiDigits(b).trimStart('0')
  return if (x.length != y.length) x.length - y.length else x.compareTo(y)
}

private fun asciiDigits(text: String): String = text.map { '0' + Character.digit(it, 10) }.joinToString("")

/**
 * The folders that count as courses: each top-level folder, except that a "term" folder opens up
 * into its children, recursively. A term is a folder with no notebooks directly in it, with
 * sub-folders, every one of which has sub-folders of its own (Fall 2026 > Mechanics > Lectures).
 * A folder with notebooks directly in it, or one whose sub-folders are leaves (CP > Week 1), is a
 * course itself. Order: the order of [folders], children in place of their term. The grid's course
 * shelves and the sidebar and list share this one rule.
 */
fun courseFolders(folders: List<String>, notebooks: List<NotebookInfo>): List<String> {
  fun childrenOf(folder: String) = folders.filter { it.substringBeforeLast("/", "") == folder }
  fun shelvesOf(folder: String): List<String> {
    val kids = childrenOf(folder)
    val direct = notebooks.any { it.folder == folder }
    val isTerm = !direct && kids.isNotEmpty() && kids.all { k -> childrenOf(k).isNotEmpty() }
    return if (isTerm) kids.flatMap(::shelvesOf) else listOf(folder)
  }
  return folders.filter { it.isNotEmpty() && '/' !in it }.flatMap(::shelvesOf)
}

/**
 * A course in the library sidebar and list: its full [path], its [name] (last segment), the [term]
 * folder it sits in (its parent path, null for a top-level course) and how many notebooks it holds,
 * sub-folders included.
 */
data class CourseEntry(val path: String, val name: String, val term: String?, val count: Int)

/**
 * One entry per course folder (see [courseFolders]), A to Z by the top-level name, each term's
 * courses A to Z inside it. Comparing whole paths segment by segment gives exactly that, so a
 * term's courses stay together.
 */
fun courseEntries(folders: List<String>, notebooks: List<NotebookInfo>, locale: Locale = Locale.getDefault()): List<CourseEntry> {
  val byName = naturalComparator(locale)
  val byPath = Comparator<String> { a, b ->
    val left = a.split("/")
    val right = b.split("/")
    for (i in 0 until minOf(left.size, right.size)) {
      val c = byName.compare(left[i], right[i])
      if (c != 0) return@Comparator c
    }
    left.size - right.size
  }
  return courseFolders(folders, notebooks).distinct().sortedWith(byPath).map { path ->
    CourseEntry(
      path = path,
      name = path.substringAfterLast("/"),
      term = path.substringBeforeLast("/", "").ifEmpty { null },
      count = notebooks.count { it.folder == path || it.folder.startsWith("$path/") },
    )
  }
}

/** The path of the course that holds [folder]: the longest course path equal to it or above it, or null. */
fun courseOf(courses: List<CourseEntry>, folder: String): String? =
  courses.filter { folder == it.path || folder.startsWith(it.path + "/") }.maxByOrNull { it.path.length }?.path

/** The sidebar row that is "here": the course [current] is in or below, or null at the top level or in a folder that is no course (a term). */
fun selectedCourse(courses: List<CourseEntry>, current: String): String? = courseOf(courses, current)

/**
 * The list view's groups. At the top level every notebook is shown, grouped under its course
 * (the key is the course's path, in the order of [courses]); a notebook in a folder that is no
 * course is grouped under its top-level folder after them, and one in no folder last under null.
 * Inside a folder, only its own notebooks, as one group. Each group is in [sort] order.
 */
fun listGroups(
  notebooks: List<NotebookInfo>,
  courses: List<CourseEntry>,
  current: String,
  sort: LibrarySort,
  locale: Locale = Locale.getDefault(),
): List<Pair<String?, List<NotebookInfo>>> {
  if (current.isNotEmpty()) return listOf(null to sortNotebooks(notebooks.filter { it.folder == current }, sort, locale))
  val grouped = notebooks.groupBy { courseOf(courses, it.folder) ?: it.folder.substringBefore("/").ifEmpty { null } }
  val known = courses.map { it.path }.filter { it in grouped }
  val byName = naturalComparator(locale)
  val strays = grouped.keys.filterNotNull().filter { it !in known }.sortedWith { a, b -> byName.compare(a, b) }
  val keys: List<String?> = known + strays + (if (null in grouped) listOf(null) else emptyList())
  return keys.map { key -> key to sortNotebooks(grouped.getValue(key), sort, locale) }
}
