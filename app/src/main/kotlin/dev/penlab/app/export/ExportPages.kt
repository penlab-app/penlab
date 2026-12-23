package dev.penlab.app.export

/**
 * Reads page numbers the way people type them ("3, 5-7"), counting from 1. The result counts from 0, sorted, each page
 * once; null when it is not a list of pages of a notebook with [count] pages.
 */
fun parsePages(text: String, count: Int): List<Int>? {
  val pages = sortedSetOf<Int>()
  val parts = text.split(',', ';', '،').map { it.trim() }.filter { it.isNotEmpty() }
  for (part in parts) {
    val ends = part.split('-', '–').map { it.trim().toIntOrNull() ?: return null }
    val first = ends.first()
    val last = ends.last()
    if (ends.size > 2 || first < 1 || last > count || first > last) return null
    for (page in first..last) pages += page - 1
  }
  return pages.toList().ifEmpty { null }
}

/** [pages] (from 0, sorted) as [parsePages] reads them: "3, 5-7". */
fun pageNumbers(pages: List<Int>): String {
  val runs = mutableListOf<IntRange>()
  for (p in pages) {
    val last = runs.lastOrNull()
    if (last != null && p == last.last + 1) runs[runs.lastIndex] = last.first..p else runs += p..p
  }
  return runs.joinToString(", ") { if (it.first == it.last) "${it.first + 1}" else "${it.first + 1}-${it.last + 1}" }
}

/** "page 3" or "pages 3, 5-7". */
fun pagesLabel(pages: List<Int>): String = (if (pages.size == 1) "page " else "pages ") + pageNumbers(pages)

/** The exported file's title: the notebook's own for all pages (null), else with the pages, so files sent one by one differ. */
fun exportTitle(title: String, pages: List<Int>?): String {
  if (pages == null) return title
  val label = pagesLabel(pages)
  return "$title - " + if (label.length <= 40) label else "${pages.size} pages"
}
