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

/** A top-level folder (a course) in the library sidebar: its path, name and how many notebooks it holds, sub-folders included. */
data class CourseEntry(val path: String, val name: String, val count: Int)

/** The top-level folders for the sidebar, A to Z, each with the notebooks in it and below it. */
fun courseEntries(folders: List<String>, notebooks: List<NotebookInfo>, locale: Locale = Locale.getDefault()): List<CourseEntry> {
  val tops = (folders.map { it.substringBefore("/") } + notebooks.map { it.folder.substringBefore("/") }).filter { it.isNotEmpty() }.distinct()
  val byName = naturalComparator(locale)
  return tops.sortedWith { a, b -> byName.compare(a, b) }.map { top ->
    CourseEntry(top, top, notebooks.count { it.folder == top || it.folder.startsWith("$top/") })
  }
}

/** The sidebar row that is "here": the course [current] is in, or null at the top level. */
fun selectedCourse(current: String): String? = current.substringBefore("/").ifEmpty { null }

/**
 * The list view's groups. At the top level every notebook is shown, grouped by course (A to Z), the
 * ones in no folder last under null; inside a folder, only its own notebooks, as one group. Each
 * group is in [sort] order.
 */
fun listGroups(notebooks: List<NotebookInfo>, current: String, sort: LibrarySort, locale: Locale = Locale.getDefault()): List<Pair<String?, List<NotebookInfo>>> {
  if (current.isNotEmpty()) return listOf(null to sortNotebooks(notebooks.filter { it.folder == current }, sort, locale))
  val byName = naturalComparator(locale)
  val grouped = notebooks.groupBy { it.folder.substringBefore("/").ifEmpty { null } }
  val courses = grouped.keys.filterNotNull().sortedWith { a, b -> byName.compare(a, b) }
  val keys: List<String?> = courses + (if (null in grouped) listOf(null) else emptyList())
  return keys.map { key -> key to sortNotebooks(grouped.getValue(key), sort, locale) }
}
