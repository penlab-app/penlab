package dev.penlab.app.search

import dev.penlab.app.notes.NotebookInfo
import java.text.Normalizer

/**
 * The library search, without Android: what matches a query, and how the matches are grouped.
 * Plain strings and numbers only (no RectF), so every rule here is unit-tested on the JVM.
 *
 * Four things can match: a notebook's title, a folder's name, the typed text of a text box and a
 * line of handwriting. They are shown in three groups, in this order: [SearchGroups.notebooks],
 * [SearchGroups.folders], [SearchGroups.notes] (typed text and handwriting together).
 */
object SearchText {
  /**
   * The form two texts are compared in: lower case, accents taken off ("Résumé" = "resume"), and
   * only letters and digits left, so "Diff. Eq" finds "diffeq". Accents are removed by splitting
   * each letter from its mark (NFD) and dropping the marks: letters are never turned into ASCII,
   * so "ß", "ø" and every script other than Latin stay searchable.
   */
  fun normalize(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

  /**
   * Where [wanted] (already normalized) sits in [text], as a range of [text]'s own characters, or
   * null if it does not. Accents and punctuation inside the match are covered, so the bold part
   * of "Résumé tips" for "resume" is "Résumé".
   */
  fun findRange(text: String, wanted: String): IntRange? {
    if (wanted.isEmpty()) return null
    val kept = StringBuilder()
    val origin = ArrayList<Int>() // for each kept character, where it came from in [text]
    text.forEachIndexed { i, ch ->
      for (c in normalize(ch.toString())) {
        kept.append(c)
        origin += i
      }
    }
    val at = kept.indexOf(wanted)
    return if (at < 0) null else origin[at]..origin[at + wanted.length - 1]
  }
}

/** Where a result is on its page, in page units: the part the notebook scrolls to when it opens. */
data class Spot(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * One line of searchable text in a notebook: a paragraph of a text box ([handwritten] false) or a
 * line of handwriting ([handwritten] true; [text] is the reader's best guess, [alternatives] its
 * lesser ones). [page] counts from 0.
 */
data class NoteLine(
  val notebookId: String,
  val page: Int,
  val spot: Spot,
  val text: String,
  val handwritten: Boolean,
  val alternatives: List<String> = emptyList(),
)

/** A [NoteLine] that matched; [highlight] is the part of its text to show in bold, if the match is in it. */
data class NoteMatch(val notebook: NotebookInfo, val line: NoteLine, val highlight: IntRange?)

/** A folder that matched: its [path] ("Fall 2026/Mechanics"), shown by its last part. */
data class FolderMatch(val path: String) {
  val name: String get() = path.substringAfterLast('/')
  val parent: String get() = path.substringBeforeLast('/', "")
}

/** What a tap or Enter on a result does. */
sealed interface SearchTarget {
  data class Notebook(val notebook: NotebookInfo) : SearchTarget
  data class Folder(val path: String) : SearchTarget
  data class Note(val match: NoteMatch) : SearchTarget
}

/** The three groups of results, each complete; the screen shows the first [SearchGroups.CAP] of a group until asked for all. */
data class SearchGroups(
  val notebooks: List<NotebookInfo> = emptyList(),
  val folders: List<FolderMatch> = emptyList(),
  val notes: List<NoteMatch> = emptyList(),
) {
  val isEmpty: Boolean get() = notebooks.isEmpty() && folders.isEmpty() && notes.isEmpty()

  /** What Enter opens: the first notebook, else the first folder, else the first note; null with no results. */
  fun first(): SearchTarget? =
    notebooks.firstOrNull()?.let { SearchTarget.Notebook(it) }
      ?: folders.firstOrNull()?.let { SearchTarget.Folder(it.path) }
      ?: notes.firstOrNull()?.let { SearchTarget.Note(it) }

  companion object {
    /** How many results one group shows before "Show all". */
    const val CAP = 5

    val NONE = SearchGroups()

    /** [all] cut to [CAP] unless [expanded]. */
    fun <T> visible(all: List<T>, expanded: Boolean): List<T> = if (expanded || all.size <= CAP) all else all.take(CAP)
  }
}

/** Matching and grouping, in the order the screen shows the results. */
object SearchResults {

  /**
   * Notebooks whose title contains [query], titles starting with it first, then newest first
   * (see [SearchText.normalize] for what "contains" means).
   */
  fun matchTitles(query: String, notebooks: List<NotebookInfo>): List<NotebookInfo> {
    val wanted = SearchText.normalize(query)
    if (wanted.isEmpty()) return emptyList()
    return notebooks
      .map { it to SearchText.normalize(it.title) }
      .filter { (_, title) -> title.contains(wanted) }
      .sortedWith(compareByDescending<Pair<NotebookInfo, String>> { (_, title) -> title.startsWith(wanted) }.thenByDescending { (nb, _) -> nb.modified })
      .map { it.first }
  }

  /**
   * Folders whose own name (the last part of the path, which is what is shown) contains [query];
   * names starting with it first, then alphabetically.
   */
  fun matchFolders(query: String, folders: List<String>): List<FolderMatch> {
    val wanted = SearchText.normalize(query)
    if (wanted.isEmpty()) return emptyList()
    return folders
      .map { FolderMatch(it) to SearchText.normalize(it.substringAfterLast('/')) }
      .filter { (_, name) -> name.contains(wanted) }
      .sortedWith(compareByDescending<Pair<FolderMatch, String>> { (_, name) -> name.startsWith(wanted) }.thenBy { (_, name) -> name }.thenBy { (folder, _) -> folder.path })
      .map { it.first }
  }

  /** How a line matched: [highlight] is the bold part of its text, null when only a lesser handwriting guess contained the words. */
  class LineMatch(val highlight: IntRange?)

  /** How [line] matches [wanted] (normalized), or null if it does not. */
  fun matchLine(line: NoteLine, wanted: String): LineMatch? {
    SearchText.findRange(line.text, wanted)?.let { return LineMatch(it) }
    return if (line.alternatives.any { SearchText.normalize(it).contains(wanted) }) LineMatch(null) else null
  }

  /**
   * Everything [query] finds. [notebooks] are searched newest first, so their notes come in that order (and by
   * page, then top to bottom, left to right within a notebook). [linesOf] gives the searchable
   * lines of one notebook (typed and handwritten), [cancelled] says a newer search replaced this one.
   */
  fun search(
    query: String,
    notebooks: List<NotebookInfo>,
    folders: List<String>,
    linesOf: (NotebookInfo) -> List<NoteLine>,
    cancelled: () -> Boolean = { false },
  ): SearchGroups {
    val wanted = SearchText.normalize(query)
    if (wanted.isEmpty()) return SearchGroups.NONE
    val notes = ArrayList<NoteMatch>()
    for (notebook in notebooks.sortedByDescending { it.modified }) {
      if (cancelled()) return SearchGroups.NONE
      val found = linesOf(notebook).mapNotNull { line ->
        matchLine(line, wanted)?.let { NoteMatch(notebook, line, it.highlight) }
      }
      notes += found.sortedWith(compareBy({ it.line.page }, { it.line.spot.top }, { it.line.spot.left }))
    }
    return SearchGroups(matchTitles(query, notebooks), matchFolders(query, folders), notes)
  }

  /**
   * A short piece of [text] around [highlight] for a result row: at most [max] characters, cut at
   * the start and the end with "…" and the range moved to fit the shortened text.
   */
  fun snippet(text: String, highlight: IntRange?, max: Int = SNIPPET_MAX): Pair<String, IntRange?> {
    if (text.length <= max) return text to highlight
    val centre = highlight?.let { (it.first + it.last) / 2 } ?: 0
    val start = (centre - max / 2).coerceIn(0, text.length - max)
    val end = start + max
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < text.length) "…" else ""
    val shown = prefix + text.substring(start, end) + suffix
    val moved = highlight?.let { (it.first - start + prefix.length)..(minOf(it.last, end - 1) - start + prefix.length) }
      ?.takeIf { it.first >= prefix.length && it.first <= it.last }
    return shown to moved
  }

  private const val SNIPPET_MAX = 90
}
