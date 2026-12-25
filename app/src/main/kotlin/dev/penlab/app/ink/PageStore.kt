package dev.penlab.app.ink

import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import androidx.ink.brush.InputToolType
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.Executors

/**
 * What the canvas hands over for saving: the strokes themselves (they never change, so they
 * are safe to read on another thread), which of them are highlights, and the page settings.
 */
class PageSnapshot(
  val strokes: List<InkStroke>,
  val pageStyle: PageStyle,
  val view: FloatArray,
  val items: List<PageItem> = emptyList(),
  /** Undo and redo steps to keep (oldest first), or null to leave the saved history alone. */
  val history: Pair<List<StrokeHistory.Edit<InkStroke>>, List<StrokeHistory.Edit<InkStroke>>>? = null,
)

/** Kinds of non-stroke state in the undo history (see [StrokeHistory.recordState]). */
object HistoryStates {
  /** The photos and text boxes: a `List<PageItem>`. */
  const val ITEMS = 1

  /** Page count, bookmarks, PDF pages: a [SavedPages]. */
  const val PAGES = 2

  /** The layers' names, hidden indices, and current layer: a [SavedLayers]. */
  const val LAYERS = 3
}

/** A page read back from disk, ready for the canvas. */
class LoadedPage(
  val strokes: List<InkStroke>,
  val pageStyle: PageStyle,
  val view: FloatArray,
  val items: List<PageItem> = emptyList(),
  /** Saved undo and redo steps, if they match these strokes. */
  val history: Pair<List<StrokeHistory.Edit<InkStroke>>, List<StrokeHistory.Edit<InkStroke>>>? = null,
)

/**
 * Keeps the page on disk. All file work happens on one background thread, in order, so saving
 * never holds up the pen. Writes go through [AtomicFile]: the new file is written beside the
 * old one and swapped in only when complete, so a crash mid-save leaves the last good save.
 *
 * A file that cannot be read is left as it is and never overwritten, and a save that fails is tried again, so a
 * bug can cost the newest edits at worst, never the notes already saved.
 */
class PageStore(
  directory: File,
  private val fileName: String = "current-page.graphite",
  private val crypto: dev.penlab.app.security.NotebookCrypto? = null,
) {
  private val file = AtomicFile(File(directory, fileName))
  private val historyFileName = fileName.substringBeforeLast('.') + ".history"

  /** Undo history beside the strokes (`notebook.history`); losing it only loses undo. */
  private val historyFile = AtomicFile(File(directory, historyFileName))
  private val io = SAVE_THREAD
  private val main = Handler(Looper.getMainLooper())


  /** Called on the main thread when a save fails (storage full, ...); the last good save is kept. */
  var onSaveFailed: () -> Unit = {}

  /** Called on the main thread when what [onSaveFailed] was about has been saved after all. */
  var onSavedAfterAll: () -> Unit = {}

  /** Called on the main thread when the saved page is there but cannot be read; the file is left as it is and nothing is loaded. */
  var onUnreadable: (Exception) -> Unit = {}

  /** Called on the main thread when an encrypted page cannot be decrypted; the file is left untouched. */
  var onDecryptionFailed: (dev.penlab.app.security.NotebookDecryptionException) -> Unit = {}

  private fun openDecryptedStream(target: AtomicFile, relPath: String): java.io.InputStream {
    val base = target.baseFile
    if (!base.exists()) throw FileNotFoundException(base.path)
    if (crypto != null) {
      return java.io.ByteArrayInputStream(crypto.readBytes(base, relPath))
    }
    if (dev.penlab.app.security.EncryptedFileCodec.isEncrypted(base)) {
      throw dev.penlab.app.security.NotebookDecryptionException("Encrypted file requires decryption key")
    }
    return openCommitted(base)
  }

  /**
   * Reads the page in the background and hands it to [onLoaded] on the main thread (null if there is none yet). A page that is
   * there but cannot be read is not "none": an empty page in its place would be saved over it. Then [onUnreadable] or
   * [onDecryptionFailed] is called instead.
   */
  fun load(onLoaded: (LoadedPage?) -> Unit) {
    io.execute {
      // Writing that did not reach the disk yet is newer than the file.
      UNSAVED[file.baseFile.path]?.let { kept ->
        if (!saveNow(kept)) {
          val page = kept.toSavedPage().let { it.toLoadedPage(kept.savedHistory(it)) }
          main.post { onLoaded(page) }
          return@execute
        }
      }
      val read = readForRewrite(exists = { file.baseFile.exists() }) {
        val started = android.os.SystemClock.uptimeMillis()
        val saved = openDecryptedStream(file, fileName).use { PageFile.read(it) }
        val read = android.os.SystemClock.uptimeMillis()
        val history =
          try {
            openDecryptedStream(historyFile, historyFileName).use { HistoryFile.read(it) }.takeIf { it.matches(saved.strokes) }
          } catch (_: Exception) {
            null // no history yet, or unreadable: undo just starts fresh
          }
        saved.toLoadedPage(history).also {
          Log.i(PERF, "load: read ${read - started} ms, strokes ${android.os.SystemClock.uptimeMillis() - read} ms, ${it.strokes.size} strokes")
        }
      }
      when (read) {
        is PageRead.Read -> main.post { onLoaded(read.page) }
        PageRead.Missing -> main.post { onLoaded(null) }
        is PageRead.Locked -> {
          Log.w(TAG, "Encrypted page could not be decrypted; leaving file untouched")
          main.post { onDecryptionFailed(read.error) }
        }
        is PageRead.Unreadable -> {
          Log.e(TAG, "Saved page could not be read; leaving file untouched", read.error)
          main.post { onUnreadable(read.error) }
        }
      }
    }
  }

  /**
   * Just the strokes, read on the calling thread (a background thread), with no side effects:
   * an unreadable file is left alone here (opening the notebook deals with it). Null if none.
   */
  fun readStrokesNow(): List<InkStroke>? =
    try {
      openDecryptedStream(file, fileName).use { PageFile.read(it) }.toLoadedPage(null).strokes
    } catch (_: Exception) {
      null
    }

  /** Strokes and items (photos, text boxes, diagrams), read on the calling thread; null if none or unreadable. */
  fun readNow(): LoadedPage? =
    try {
      openDecryptedStream(file, fileName).use { PageFile.read(it) }.toLoadedPage(null)
    } catch (_: Exception) {
      null
    }

  /**
   * Just the typed text boxes, read on the calling thread: the strokes are read past but not made into
   * ink, so this is much lighter than [readNow]. Empty if there are none or the file is unreadable.
   */
  fun readTextItemsNow(): List<TextItem> =
    try {
      openDecryptedStream(file, fileName).use { PageFile.read(it) }.items.map { it.toItem() }.filterIsInstance<TextItem>()
    } catch (_: Exception) {
      emptyList()
    }

  /** When the strokes were last saved (0 if never). */
  val savedAt: Long
    get() = file.baseFile.lastModified()

  /** Forgets the undo history (after the strokes were changed outside the canvas). */
  fun clearHistoryNow() {
    historyFile.delete()
  }

  /** Writes the snapshot in the background. Calls queue up and run in order. */
  fun save(snapshot: PageSnapshot) {
    io.execute { saveNow(snapshot) }
  }

  /**
   * Clears history and writes [snapshot] strictly on [SAVE_THREAD] after any queued saves, then
   * invokes [onComplete] on the main thread.
   */
  fun saveFresh(snapshot: PageSnapshot, onComplete: () -> Unit = {}) {
    io.execute {
      clearHistoryNow()
      saveNow(snapshot)
      main.post(onComplete)
    }
  }

  /**
   * Reads the latest saved page, transforms it via [transform], clears history, and saves the
   * result strictly on [SAVE_THREAD] after any queued saves, then invokes [onComplete] on main.
   *
   * [transform] gets null only when there is no saved page yet. A page file that exists but cannot be
   * read (damaged, or encrypted and locked) is never overwritten: nothing is saved and [onFailed] runs on
   * main instead of [onComplete]. Treating it as "no page" would replace every note in it with only the
   * transform's result (a plugin adding one page to a notebook did exactly that).
   */
  fun transformAndSave(transform: (LoadedPage?) -> PageSnapshot?, onComplete: () -> Unit = {}, onFailed: () -> Unit = {}) {
    io.execute {
      val read = readForRewrite(exists = { file.baseFile.exists() }) { openDecryptedStream(file, fileName).use { PageFile.read(it) }.toLoadedPage(null) }
      val current =
        when (read) {
          is PageRead.Read -> read.page
          PageRead.Missing -> null
          is PageRead.Locked -> {
            Log.w(TAG, "Refusing to transform undecryptable page")
            main.post { onDecryptionFailed(read.error) }
            main.post(onFailed)
            return@execute
          }
          is PageRead.Unreadable -> {
            Log.e(TAG, "Saved page could not be read; not overwriting it", read.error)
            main.post(onFailed)
            return@execute
          }
        }
      val next = transform(current)
      if (next != null) {
        clearHistoryNow()
        saveNow(next)
      }
      main.post(onComplete)
    }
  }

  /**
   * Writes the snapshot on the calling thread (for imports, which already run in the background). False when it failed: the last
   * good save is kept, and so is the snapshot, which is tried again until it is written.
   */
  fun saveNow(snapshot: PageSnapshot): Boolean {
    val path = file.baseFile.path
    val started = android.os.SystemClock.uptimeMillis()
    try {
      val saved = snapshot.toSavedPage()
      val converted = android.os.SystemClock.uptimeMillis()
      if (crypto != null) {
        val bytes = java.io.ByteArrayOutputStream()
        PageFile.write(saved, bytes)
        crypto.writeBytes(file.baseFile, fileName, bytes.toByteArray())
      } else {
        val stream = file.startWrite()
        try {
          PageFile.write(saved, stream)
          file.finishWrite(stream)
        } catch (e: Exception) {
          file.failWrite(stream)
          throw e
        }
      }
      snapshot.savedHistory(saved)?.let(::saveHistory)
      Log.i(PERF, "save: convert ${converted - started} ms, write ${android.os.SystemClock.uptimeMillis() - converted} ms, ${snapshot.strokes.size} strokes, ${file.baseFile.length() / 1024} KB")
    } catch (e: Exception) {
      Log.e(TAG, "Saving failed; the previous save is kept, and this one is tried again", e)
      if (UNSAVED.put(path, snapshot) == null) main.post { onSaveFailed() }
      main.postDelayed({ tryAgain(snapshot) }, RETRY_MS)
      return false
    }
    if (UNSAVED.remove(path) != null) main.post { onSavedAfterAll() }
    return true
  }

  /** Writes [snapshot] again unless a newer one took its place or its notebook has been deleted since. */
  private fun tryAgain(snapshot: PageSnapshot) = io.execute {
    val path = file.baseFile.path
    if (UNSAVED[path] !== snapshot) return@execute
    if (file.baseFile.parentFile?.isDirectory == true) saveNow(snapshot) else UNSAVED.remove(path)
  }

  private fun saveHistory(history: SavedHistory) {
    val c = crypto
    if (c != null) {
      try {
        val baos = java.io.ByteArrayOutputStream()
        HistoryFile.write(history, baos)
        c.writeBytes(historyFile.baseFile, historyFileName, baos.toByteArray())
      } catch (e: Exception) {
        Log.e(TAG, "Saving undo history failed", e)
      }
      return
    }
    val stream = historyFile.startWrite()
    try {
      HistoryFile.write(history, stream)
      historyFile.finishWrite(stream)
    } catch (e: Exception) {
      Log.e(TAG, "Saving undo history failed", e)
      historyFile.failWrite(stream)
    }
  }

  companion object {
    private const val TAG = "PageStore"
    private const val PERF = "PenLabPerf"

    /** How long to wait before a save that failed is tried again. */
    private const val RETRY_MS = 5_000L

    /**
     * Pages that could not be written (storage full), by file, kept until they are: also after their notebook was closed. They
     * live as long as PenLab does.
     */
    private val UNSAVED = java.util.concurrent.ConcurrentHashMap<String, PageSnapshot>()

    /**
     * ONE thread for every PageStore, not one each (audit BUG-14). A notebook gets a new PageStore each time it is opened;
     * with a thread per store, closing a notebook and reopening it at once could read the file before the old store had
     * finished writing it: the last strokes were missing on screen, and the next autosave made that permanent. Sharing the
     * thread keeps save-then-load in order. It also stopped a thread leaking per open (they were never shut down).
     */
    private val SAVE_THREAD = Executors.newSingleThreadExecutor { Thread(it, "penlab-save").apply { priority = Thread.MIN_PRIORITY } }

    /** Blocks until every queued page save has flushed to disk (call from a background thread before file migration). */
    fun awaitPendingSaves() {
      SAVE_THREAD.submit {}.get()
    }
  }
}

/**
 * Opens the last complete save of an [AtomicFile] for reading, from any thread, without touching a save in progress.
 *
 * Not [AtomicFile.openRead]: since Android 11 a save writes `<name>.new` and renames it over the file at the end, and
 * `openRead()` deletes `<name>.new` whenever the file itself exists. Called from another thread while a save is running
 * (the library search and the covers read notebooks on their own threads), it deleted the half-written save; the save's
 * final rename then failed, which AtomicFile only logs, so the newest strokes were silently lost.
 *
 * Reading the file itself is safe at any moment: the rename that finishes a save is atomic, so an open stream sees
 * either the whole previous save or the whole new one, and keeps reading the one it opened even after it is replaced.
 * (AtomicFile's pre-Android 11 backup file, `<name>.bak`, is never written on the Android versions PenLab runs on.)
 */
internal fun openCommitted(base: File): java.io.InputStream {
  if (!base.exists()) throw FileNotFoundException(base.path)
  return java.io.FileInputStream(base)
}

/** What reading a page before rewriting it found ([readForRewrite]). */
internal sealed interface PageRead<out T> {
  class Read<T>(val page: T) : PageRead<T>

  /** No page file: nothing to keep, so writing a new one is fine. */
  data object Missing : PageRead<Nothing>

  /** Encrypted and the key is not available: must not be touched. */
  class Locked(val error: dev.penlab.app.security.NotebookDecryptionException) : PageRead<Nothing>

  /** The file is there but could not be read: must not be overwritten. */
  class Unreadable(val error: Exception) : PageRead<Nothing>
}

/**
 * Reads a page that is about to be rewritten and says whether overwriting it is safe. Only a file that really is absent
 * counts as [PageRead.Missing]: `FileInputStream` also throws [FileNotFoundException] for a file it may not open, which
 * must not be mistaken for "nothing saved yet".
 */
internal inline fun <T> readForRewrite(exists: () -> Boolean, read: () -> T): PageRead<T> =
  try {
    PageRead.Read(read())
  } catch (e: dev.penlab.app.security.NotebookDecryptionException) {
    PageRead.Locked(e)
  } catch (e: FileNotFoundException) {
    if (exists()) PageRead.Unreadable(e) else PageRead.Missing
  } catch (e: Exception) {
    PageRead.Unreadable(e)
  }

/** The undo steps to save beside [saved], or null when there are none to save. */
private fun PageSnapshot.savedHistory(saved: SavedPage): SavedHistory? =
  history?.let { (undo, redo) -> SavedHistory(saved.strokes.size, undo.map { it.toSaved() }, redo.map { it.toSaved() }, PageFile.strokesHash(saved.strokes)) }

// ---- Strokes <-> plain numbers -------------------------------------------------------------

private fun PageSnapshot.toSavedPage() =
  SavedPage(pageStyle.name, view, strokes.map { it.toSaved() }, items.map { it.toSaved() })

internal fun PageItem.toSaved(): SavedItem =
  when (this) {
    is ImageItem -> SavedItem(if (isInk) 2 else 0, id, cx, cy, width, height, rotation, fileName, 0, 0f)
    is TextItem -> SavedItem(1, id, cx, cy, width, height, rotation, text, paperColor, textSize)
    is PluginPageItem -> SavedItem(kind, id, cx, cy, width, height, rotation, content, color, textSize)
  }

internal fun SavedItem.toItem(): PageItem =
  when (kind) {
    0 -> ImageItem(id, content, cx, cy, width, height, rotation)
    2 -> ImageItem(id, content, cx, cy, width, height, rotation, isInk = true) // a typeset equation
    1 -> TextItem(id, content, color, textSize, cx, cy, width, height, rotation)
    // A plugin's item, or a kind from a newer version: kept untouched (see PluginPageItem).
    else -> PluginPageItem(id, kind, content, color, textSize, cx, cy, width, height, rotation)
  }

private fun InkStroke.toSaved() =
  SavedStroke(
    brushFamily = PenBrushes.idOf(brush.family),
    colorArgb = brush.colorIntArgb,
    size = brush.size,
    epsilon = brush.epsilon,
    isHighlighter = isHighlighter,
    toolType = toolType.value,
    strokeUnitLengthCm = unitLengthCm,
    points = points,
    times = times,
    layer = layer,
    mediaMark = mediaMark,
    group = group,
    lineType = lineType.ordinal, // LineType entries are only ever appended, so ordinals stay valid
  )

@Suppress("UNCHECKED_CAST")
private fun StrokeHistory.Edit<InkStroke>.toSaved(): SavedEdit =
  when (this) {
    is StrokeHistory.Edit.Add -> SavedEdit.Add(index, stroke.toSaved())
    is StrokeHistory.Edit.Remove -> SavedEdit.Remove(steps.map { step -> step.map { it.index to it.value.toSaved() } })
    is StrokeHistory.Edit.Replace -> SavedEdit.Replace(swaps.map { Triple(it.index, it.old.toSaved(), it.new.toSaved()) })
    is StrokeHistory.Edit.Insert -> SavedEdit.Insert(steps.map { it.index to it.value.toSaved() })
    is StrokeHistory.Edit.Group -> SavedEdit.Group(edits.map { it.toSaved() })
    is StrokeHistory.Edit.State ->
      when (kind) {
        HistoryStates.ITEMS -> SavedEdit.Items((before as List<PageItem>).map { it.toSaved() }, (after as List<PageItem>).map { it.toSaved() })
        HistoryStates.LAYERS -> SavedEdit.Layers(before as SavedLayers, after as SavedLayers)
        else -> SavedEdit.Pages(before as SavedPages, after as SavedPages)
      }
    is StrokeHistory.Edit.Action -> error("closures are never saved") // saveableSteps leaves them out
  }

private fun SavedEdit.toEdit(): StrokeHistory.Edit<InkStroke> =
  when (this) {
    is SavedEdit.Add -> StrokeHistory.Edit.Add(index, stroke.toStroke())
    is SavedEdit.Remove -> StrokeHistory.Edit.Remove(steps.map { step -> step.map { (i, s) -> IndexedValue(i, s.toStroke()) } }.toMutableList())
    is SavedEdit.Replace -> StrokeHistory.Edit.Replace(swaps.map { (i, old, new) -> StrokeHistory.Swap(i, old.toStroke(), new.toStroke()) })
    is SavedEdit.Insert -> StrokeHistory.Edit.Insert(steps.map { (i, s) -> IndexedValue(i, s.toStroke()) })
    is SavedEdit.Group -> StrokeHistory.Edit.Group(edits.map { it.toEdit() })
    is SavedEdit.Items -> StrokeHistory.Edit.State(HistoryStates.ITEMS, before.map { it.toItem() }, after.map { it.toItem() })
    is SavedEdit.Pages -> StrokeHistory.Edit.State(HistoryStates.PAGES, before, after)
    is SavedEdit.Layers -> StrokeHistory.Edit.State(HistoryStates.LAYERS, before, after)
  }

private fun SavedPage.toLoadedPage(history: SavedHistory? = null): LoadedPage {
  val style = PageStyle.entries.firstOrNull { it.name == pageStyle } ?: PageStyle.BLANK
  return LoadedPage(
    strokes = strokes.map { it.toStroke() },
    pageStyle = style,
    view = view,
    items = items.map { it.toItem() },
    history = history?.let { h -> h.undo.map { it.toEdit() } to h.redo.map { it.toEdit() } },
  )
}

/**
 * No mesh is built here: that happens only for strokes that come on screen (see [InkStroke]).
 * `InputToolType.fromInt` is the only way to restore the stored tool type; lint flags it as
 * library-group-only, but it is public in Ink 1.0.
 */
@android.annotation.SuppressLint("RestrictedApi")
private fun SavedStroke.toStroke() =
  InkStroke(
    Brushes.get(PenBrushes.familyById(brushFamily), colorArgb, size, epsilon),
    points,
    times,
    InputToolType.fromInt(toolType),
    strokeUnitLengthCm,
    isHighlighter,
    layer,
    mediaMark,
    group,
    LineType.entries.getOrElse(lineType) { LineType.SOLID },
  )
