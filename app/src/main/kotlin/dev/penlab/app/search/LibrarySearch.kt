package dev.penlab.app.search

import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import dev.penlab.app.ink.PageLayout
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.notes.NotebookStore
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Search across every notebook, from the library.
 *
 * Each notebook keeps what was read of its handwriting in `search.txt` (see [HandwritingIndex]);
 * its typed text is read from the page file. Searching reads those (kept in memory until the
 * notebook is saved again), so it is quick and needs no notebook to be open. What matches, and
 * how it is grouped, is in [SearchResults].
 *
 * Catching up: notebooks written in before search existed, imported PDFs and any
 * saved after their last read are read here, one at a time, while the library is on screen.
 * Opening a notebook stops it ([stopCatchingUp]); the open notebook reads itself.
 */
class LibrarySearch(private val store: NotebookStore, private val endlessUnitsPerMm: Float) {

  private val main = Handler(Looper.getMainLooper())
  private val searcher = Executors.newSingleThreadExecutor { lowPriority(it, "penlab-library-search") }
  private val reader = Executors.newSingleThreadExecutor { lowPriority(it, "penlab-library-read") }
  private val searches = AtomicInteger()
  private val catchUps = AtomicInteger()
  @Volatile private var reading: HandwritingIndex? = null

  /** The typing that has not been searched for yet (see [search]); main thread only. */
  private var waiting: Runnable? = null

  /** Parsed index files by notebook id, with the file date they were read at. */
  private val cache = HashMap<String, Pair<Long, List<NoteLine>>>()

  /** The typed text of each notebook (its text boxes), with the date of the page file it was read from. */
  private val typedCache = HashMap<String, Pair<Long, List<NoteLine>>>()

  /**
   * Searches for [query] in the background: notebook titles, [folders], the typed text of text
   * boxes and handwriting. [onResults] gets the groups on the main thread. Typing is given
   * [DEBOUNCE_MS] to settle first, and a newer search replaces an older one, so a burst of keystrokes costs one search.
   */
  fun search(query: String, notebooks: List<NotebookInfo>, folders: List<String>, onResults: (SearchGroups) -> Unit) {
    val id = searches.incrementAndGet()
    waiting?.let(main::removeCallbacks)
    waiting = null
    if (query.isBlank()) {
      onResults(SearchGroups.NONE)
      return
    }
    val start = Runnable {
      waiting = null
      searcher.execute {
        val groups = SearchResults.search(query, notebooks, folders, ::linesOf) { searches.get() != id } // out of date: typed on
        main.post { if (searches.get() == id) onResults(groups) }
      }
    }
    waiting = start
    main.postDelayed(start, DEBOUNCE_MS)
  }

  /** Everything searchable in [notebook]: typed text, then handwriting. */
  private fun linesOf(notebook: NotebookInfo): List<NoteLine> = typedLinesOf(notebook) + handwritingLinesOf(notebook)

  private fun handwritingLinesOf(notebook: NotebookInfo): List<NoteLine> {
    val file = store.searchFile(notebook)
    val date = file.lastModified()
    synchronized(cache) { cache[notebook.id]?.let { (at, lines) -> if (at == date) return lines } }
    val lines = HandwritingIndex.readLines(file, store.cryptoFor(notebook)).map { line ->
      val r = line.rect
      NoteLine(notebook.id, line.page, Spot(r.left, r.top, r.right, r.bottom), line.text, handwritten = true, alternatives = line.guesses.drop(1))
    }
    synchronized(cache) { cache[notebook.id] = date to lines }
    return lines
  }

  /** One line per paragraph of every text box in [notebook], read again only after the notebook was saved. */
  private fun typedLinesOf(notebook: NotebookInfo): List<NoteLine> {
    val pages = store.pageStore(notebook)
    val date = pages.savedAt
    synchronized(typedCache) { typedCache[notebook.id]?.let { (at, lines) -> if (at == date) return lines } }
    val layout = if (notebook.kind == NotebookKind.A4) PageLayout.paged(notebook.pageWidthMm, notebook.pageHeightMm, notebook.pageCount, notebook.bookmarks, notebook.pdfPages) else null
    val pageOf = HandwritingIndex.pageFinder(layout)
    val lines = pages.readTextItemsNow().flatMap { item ->
      val box = item.bounds()
      val spot = Spot(box.left, box.top, box.right, box.bottom)
      item.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { NoteLine(notebook.id, pageOf(item.cy), spot, it, handwritten = false) }
    }
    synchronized(typedCache) { typedCache[notebook.id] = date to lines }
    return lines
  }

  /**
   * Reads the handwriting of every notebook in [notebooks] whose index is missing or older than
   * its last save. [onProgress] (main thread) gets (notebooks done, notebooks to read), and
   * (0, 0) when there is nothing (left) to read.
   */
  fun catchUp(notebooks: List<NotebookInfo>, onProgress: (done: Int, total: Int) -> Unit) {
    val run = catchUps.incrementAndGet()
    reader.execute {
      val stale = notebooks.filter { notebook ->
        val saved = store.pageStore(notebook).savedAt
        saved > 0 && store.searchFile(notebook).lastModified() < saved
      }
      stale.forEachIndexed { done, notebook ->
        if (catchUps.get() != run) return@execute
        main.post { if (catchUps.get() == run) onProgress(done, stale.size) }
        try {
          read(notebook)
        } catch (e: Throwable) {
          Log.e(TAG, "Could not read ${notebook.title}", e) // the next notebook still gets read
        }
      }
      main.post { if (catchUps.get() == run) onProgress(0, 0) }
    }
  }

  private fun read(notebook: NotebookInfo) {
    val strokes = store.pageStore(notebook).readStrokesNow() ?: return
    val hidden = notebook.hiddenLayers.toSet()
    val searchable = strokes.filter { !it.isHighlighter && it.layer !in hidden }
    val paged = notebook.kind == NotebookKind.A4
    val layout = if (paged) PageLayout.paged(notebook.pageWidthMm, notebook.pageHeightMm, notebook.pageCount, notebook.bookmarks, notebook.pdfPages) else null
    val index = HandwritingIndex(store.searchFile(notebook), store.cryptoFor(notebook))
    reading = index
    try {
      index.indexNow(searchable, HandwritingIndex.pageFinder(layout), if (paged) PageLayout.UNITS_PER_MM else endlessUnitsPerMm)
    } finally {
      reading = null
      index.close()
    }
  }

  /** Stops catching up (a notebook is being opened); what was read so far is kept. */
  fun stopCatchingUp() {
    catchUps.incrementAndGet()
    reading?.cancel()
  }

  /** Purges cached handwriting and typed-text lines for [notebookIds] (called when a locked folder re-locks). */
  fun forget(notebookIds: Set<String>) {
    if (notebookIds.isEmpty()) return
    searches.incrementAndGet()
    waiting?.let(main::removeCallbacks)
    waiting = null
    synchronized(cache) { notebookIds.forEach(cache::remove) }
    synchronized(typedCache) { notebookIds.forEach(typedCache::remove) }
  }

  private companion object {
    const val TAG = "LibrarySearch"

    /** How long typing must pause before a search starts. */
    const val DEBOUNCE_MS = 150L

    fun lowPriority(task: Runnable, name: String) =
      Thread({
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        task.run()
      }, name)
  }
}
