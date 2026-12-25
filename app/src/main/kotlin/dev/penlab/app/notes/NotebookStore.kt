package dev.penlab.app.notes

import android.util.Log
import androidx.core.util.AtomicFile
import dev.penlab.app.ink.PageStore
import dev.penlab.app.ink.PageStyle
import java.io.File
import java.util.Properties
import java.util.UUID

/** A4 pages stacked like a notebook, or one endless canvas. */
enum class NotebookKind { A4, INFINITE }

/**
 * What the library knows about a notebook without opening it. [folder] is a path such as
 * "Mechanics/Lectures" ("" = no folder). [bookmarks] are page numbers, starting at 0.
 */
data class NotebookInfo(
  val id: String,
  val title: String,
  val folder: String,
  val kind: NotebookKind,
  val pageStyle: PageStyle,
  val pageCount: Int,
  val bookmarks: List<Int>,
  val created: Long,
  val modified: Long,
  /** Page size; A4 unless the notebook was made from a PDF. */
  val pageWidthMm: Float = 210f,
  val pageHeightMm: Float = 297f,
  /** For each page, the page of `document.pdf` under it (-1 = plain paper). Empty: no PDF. */
  val pdfPages: List<Int> = emptyList(),
  /** Ruling spacing in mm chosen for this notebook (0 = the paper's usual spacing). */
  val rulingMm: Float = 0f,
  /** Layer names, bottom first; which are hidden; which one the pen draws on. */
  val layerNames: List<String> = listOf("Layer 1"),
  /**
   * The notebook's recordings: opaque references a media plugin gave (a URI, a path; older notebooks used paths). A stroke's
   * MediaMark holds an index into this list, so entries are only ever appended (see RecordingRefs). PenLab owns the list.
   */
  val recordings: List<String> = emptyList(),
  val hiddenLayers: List<Int> = emptyList(),
  val currentLayer: Int = 0,
  /**
   * What the last portrait/landscape turn did to each page, so turning back puts everything where it
   * was (see PageTurn.kt). Null if the notebook was never turned.
   */
  val turn: TurnRecord? = null,
)

/**
 * The library on disk: one folder per notebook under [LibraryLocation.root] (Documents/PenLab, or
 * the app's private `files/library/` without "All files access"), each holding
 * `notebook.properties` (title, folder, kind, page count, ...) and `notebook.graphite` (the
 * strokes, see PageFile). Deleting moves a notebook to `.trash/` beside them, so it can be
 * brought back.
 *
 * All methods do file work; call them off the main thread except where noted.
 */
class NotebookStore(
  private val location: LibraryLocation,
  private val crypto: dev.penlab.app.security.LibraryCrypto? = null,
) {
  // Read from the location each time: it moves to Documents/PenLab when "All files access" is granted.
  private val library: File get() = location.root
  private val trash: File get() = File(library, ".trash")
  /** Where recovery-wrapped folder keys live (`Documents/PenLab/.keys/`). Dot-prefixed so it stays out of the library and search. */
  val keysDir: File get() = File(library, ".keys")
  private val oldSinglePage get() = File(location.privateDir, "current-page.graphite")
  private val folderList: File get() = File(library, "folders.txt")
  private val folderColorList: File get() = File(library, "folder-colors.txt")

  /** Returns the notebook's directory on disk. */
  fun notebookDir(info: NotebookInfo): File = File(library, info.id)

  /** Returns the per-notebook encryption helper, or null when encryption is not wired. */
  fun cryptoFor(info: NotebookInfo): dev.penlab.app.security.NotebookCrypto? =
    crypto?.forNotebook(info.id, info.folder)

  /**
   * Every folder, as paths like "Mechanics" and "Mechanics/Lectures". Kept in `folders.txt` so
   * empty folders exist too; folders used by notebooks are always included, and so is every
   * parent of a listed folder.
   */
  fun folders(): List<String> {
    val listed = if (folderList.exists()) folderList.readLines().map(::cleanFolder) else emptyList()
    val used = list().map { it.folder }
    return (listed + used).filter { it.isNotEmpty() }.flatMap(::withParents).distinct().sorted()
  }

  fun createFolder(path: String) {
    val clean = cleanFolder(path)
    if (clean.isEmpty()) return
    writeFolders(folders() + clean)
  }

  /**
   * Renames a folder and everything inside it (subfolders and notebooks). Moving a folder is a
   * rename too: "Mechanics" -> "Fall 2026/Mechanics".
   */
  fun renameFolder(from: String, to: String) {
    val target = cleanFolder(to)
    if (target.isEmpty() || target == from || target.startsWith("$from/")) return // not into itself
    fun moved(path: String) = if (path == from || path.startsWith("$from/")) target + path.removePrefix(from) else path
    writeFolders(folders().map(::moved))
    for (info in list()) if (info.folder != moved(info.folder)) write(info.copy(folder = moved(info.folder)))
    // Colours move with their folders.
    val colors = folderColors()
    if (colors.keys.any { it == from || it.startsWith("$from/") }) writeFolderColors(colors.mapKeys { moved(it.key) })
  }

  /**
   * Folder colours (ARGB), by folder path, from `folder-colors.txt` ("path<TAB>colour" per line).
   * A folder without its own colour shows its parent's (see [colorOf]).
   */
  fun folderColors(): Map<String, Int> =
    try {
      if (!folderColorList.exists()) emptyMap()
      else folderColorList.readLines().mapNotNull { line ->
        val tab = line.lastIndexOf('\t')
        if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1).toLong(16).toInt()
      }.toMap()
    } catch (e: Exception) {
      emptyMap() // a broken colours file only loses colours
    }

  /** Sets (or with null, clears) a folder's own colour. */
  fun setFolderColor(path: String, color: Int?) {
    val colors = folderColors().toMutableMap()
    if (color == null) colors.remove(path) else colors[path] = color
    writeFolderColors(colors)
  }

  private fun writeFolderColors(colors: Map<String, Int>) {
    val file = AtomicFile(folderColorList)
    val out = file.startWrite()
    try {
      out.write(colors.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}\t${Integer.toHexString(it.value)}" }.toByteArray())
      file.finishWrite(out)
    } catch (e: Exception) {
      file.failWrite(out)
    }
  }

  /**
   * Removes an empty folder and its own colour (a new folder of the same name must not come back
   * coloured). Returns false if it still holds notebooks or folders.
   */
  fun deleteFolder(path: String): Boolean {
    val all = folders()
    if (list().any { it.folder == path || it.folder.startsWith("$path/") }) return false
    if (all.any { it.startsWith("$path/") }) return false
    writeFolders(all - path)
    if (path in folderColors()) setFolderColor(path, null)
    return true
  }

  /** Undo of [deleteFolder]: the folder back under its parent, with the colour it had of its own (null = none). */
  fun restoreFolder(path: String, color: Int?) {
    createFolder(path)
    if (color != null) setFolderColor(path, color)
  }

  private fun writeFolders(paths: List<String>) {
    val file = AtomicFile(folderList)
    val out = file.startWrite()
    try {
      out.write(paths.distinct().sorted().joinToString("\n").toByteArray())
      file.finishWrite(out)
    } catch (e: Exception) {
      file.failWrite(out)
    }
  }

  private fun withParents(path: String): List<String> {
    val parts = path.split("/")
    return parts.indices.map { parts.subList(0, it + 1).joinToString("/") }
  }

  fun list(): List<NotebookInfo> =
    library.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
      ?.mapNotNull(::readInfo)
      ?.sortedByDescending { it.modified }
      .orEmpty()

  fun create(title: String, folder: String, kind: NotebookKind, pageStyle: PageStyle): NotebookInfo {
    val now = System.currentTimeMillis()
    val info = NotebookInfo(UUID.randomUUID().toString(), title.trim().ifEmpty { "Untitled" }, cleanFolder(folder), kind, pageStyle, 1, emptyList(), now, now)
    File(library, info.id).mkdirs()
    write(info)
    return info
  }

  /** Saves changed details (title, folder, page count, bookmarks, ...). */
  fun write(info: NotebookInfo): Boolean {
    val props = Properties().apply {
      setProperty("title", info.title)
      setProperty("folder", info.folder)
      setProperty("kind", info.kind.name)
      setProperty("pageStyle", info.pageStyle.name)
      setProperty("pageCount", info.pageCount.toString())
      setProperty("bookmarks", info.bookmarks.joinToString(","))
      setProperty("created", info.created.toString())
      setProperty("modified", info.modified.toString())
      setProperty("pageWidthMm", info.pageWidthMm.toString())
      setProperty("pageHeightMm", info.pageHeightMm.toString())
      setProperty("pdfPages", info.pdfPages.joinToString(","))
      setProperty("rulingMm", info.rulingMm.toString())
      // Names separated by a character nobody types (Unit Separator).
      setProperty("layers", info.layerNames.joinToString("\u001F"))
      setProperty("recordings", dev.penlab.app.plugins.host.RecordingRefs.encode(info.recordings))
      setProperty("hiddenLayers", info.hiddenLayers.joinToString(","))
      setProperty("currentLayer", info.currentLayer.toString())
      info.turn?.let { setProperty("turn", it.encode()) }
    }
    val targetFile = File(File(library, info.id), META)
    return try {
      val nbCrypto = cryptoFor(info)
      if (nbCrypto != null) {
        val bytes = java.io.ByteArrayOutputStream()
        props.store(bytes, "PenLab notebook")
        nbCrypto.writeBytes(targetFile, META, bytes.toByteArray())
      } else {
        val file = AtomicFile(targetFile)
        val out = file.startWrite()
        try {
          props.store(out, "PenLab notebook")
          file.finishWrite(out)
        } catch (e: Exception) {
          file.failWrite(out)
          throw e
        }
      }
      true
    } catch (e: Exception) {
      Log.e(TAG, "Could not save notebook details", e)
      false
    }
  }

  /**
   * Moves the notebook to the trash (`.trash/<id>/`, everything kept, so [restore] is a rename
   * back). Returns false if it was not found. The time is written inside the notebook's own
   * folder so it travels with it (see LibraryMigration); failing to write it never fails the delete.
   */
  fun delete(info: NotebookInfo): Boolean {
    trash.mkdirs()
    val target = File(trash, info.id)
    val moved = File(library, info.id).renameTo(target)
    if (moved) {
      try {
        File(target, TRASHED_AT).writeText(System.currentTimeMillis().toString())
      } catch (e: Exception) {
        Log.w(TAG, "Could not note when ${info.id} was deleted", e)
      }
    }
    return moved
  }

  /** Brings a deleted notebook back from the trash (Undo right after a delete: same folder as before). */
  fun restore(info: NotebookInfo): Boolean {
    val back = File(library, info.id)
    val moved = File(trash, info.id).renameTo(back)
    if (moved) File(back, TRASHED_AT).delete()
    return moved
  }

  /** What is in the trash, newest deletion first. Notebooks whose details cannot be read are not listed (Empty trash still removes them). */
  fun trashed(): List<TrashedNotebook> =
    sortTrashed(
      trash.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
        ?.mapNotNull { dir -> readInfo(dir)?.let { TrashedNotebook(it, readTrashedAt(dir)) } }
        .orEmpty(),
    )

  /**
   * Trash manager "Restore": the notebook goes back to its own folder if that folder still exists,
   * else to the top level. Returns null if there is nothing to restore (unknown id, unreadable
   * details, or a notebook with this id is already in the library).
   */
  fun restoreFromTrash(id: String): RestoredNotebook? {
    val dir = File(trash, id)
    if (!TrashGuard.isInside(trash, dir) || !dir.isDirectory) return null
    val info = readInfo(dir) ?: return null
    val back = File(library, id)
    if (back.exists()) return null
    // Read the folders BEFORE moving: afterwards the notebook itself would make its folder "exist".
    val folder = folderForRestore(info.folder, folders())
    if (!dir.renameTo(back)) return null
    File(back, TRASHED_AT).delete()
    val missing = folder != cleanFolder(info.folder)
    val restored = if (folder != info.folder) info.copy(folder = folder).also(::write) else info
    return RestoredNotebook(restored, missing)
  }

  /** "Delete permanently" for one trashed notebook. Only ever touches `.trash/<id>/` (see [TrashGuard]). */
  fun deleteForever(id: String): Boolean = TrashGuard.deleteTree(trash, File(trash, id))

  /**
   * "Empty trash": removes everything in `.trash/`, walking the folder itself rather than the
   * list of readable notebooks so a broken one cannot stay behind. What the person was not shown stays: the notebooks in
   * [keep] (their folder is locked) and any whose details are encrypted and cannot be read here. Returns how many entries went.
   */
  fun emptyTrash(keep: Set<String> = emptySet()): Int {
    val readable = trashed().mapTo(HashSet()) { it.info.id }
    fun hidden(dir: File) = dir.name in keep || (dir.name !in readable && dev.penlab.app.security.EncryptedFileCodec.isEncrypted(File(dir, META)))
    return trash.listFiles().orEmpty().filterNot(::hidden).count { TrashGuard.deleteTree(trash, it) }
  }

  private fun readTrashedAt(dir: File): Long? =
    try {
      File(dir, TRASHED_AT).readText().trim().toLongOrNull()
    } catch (e: Exception) {
      null // deleted before the time was recorded
    }

  /** The notebook's photos folder (created on demand). Safe to call on the main thread. */
  fun imagesDir(info: NotebookInfo) = File(File(library, info.id), "images")

  /** The notebook's imported PDF (may not exist). Safe to call on the main thread. */
  fun pdfFile(info: NotebookInfo) = File(File(library, info.id), PDF)

  /** What handwriting search has read in this notebook (see HandwritingIndex). */
  fun searchFile(info: NotebookInfo) = File(File(library, info.id), "search.txt")

  /**
   * Makes a notebook from what an importer produced (see the plugin API's ImportedNotebook): one
   * page per imported page at the given page size. A background PDF is moved in as `document.pdf`
   * (page numbers in [dev.penlab.plugin.ImportedPage.backgroundPdfPage] refer to it); page items
   * are saved into the notebook. Returns null if there is nothing to make a notebook from.
   */
  fun createFromImport(imported: dev.penlab.plugin.ImportedNotebook, folder: String): NotebookInfo? {
    if (imported.pages.isEmpty()) return null
    val id = UUID.randomUUID().toString()
    val dir = File(library, id).apply { mkdirs() }
    val pdf = imported.backgroundPdf
    val hasPdfBackground = importedHasPdfBackground(imported)
    val nbCrypto = crypto?.forNotebook(id, cleanFolder(folder))
    try {
      if (hasPdfBackground && pdf != null) {
        val target = File(dir, PDF)
        if (nbCrypto != null) {
          nbCrypto.moveIn(pdf, target, PDF)
        } else if (!pdf.renameTo(target)) {
          pdf.copyTo(target, overwrite = true)
        }
      }
    } catch (e: Throwable) { // an encrypted folder can run out of memory with a huge one
      dir.deleteRecursively() // no half-made notebook
      throw e
    }
    val pageCount = imported.pages.size
    val now = System.currentTimeMillis()
    val pdfPages = resolveImportedPdfPages(imported)
    // Imported strokes may name layers beyond the first; the notebook gets one layer for each (capped).
    val layerCount = (imported.pages.maxOf { page -> page.strokes.maxOfOrNull { it.layer } ?: 0 } + 1).coerceIn(1, MAX_IMPORT_LAYERS)
    val defaultTitle = if (hasPdfBackground) "Imported PDF" else "Imported notebook"
    val info = NotebookInfo(
      id, imported.title.ifBlank { defaultTitle }, cleanFolder(folder), NotebookKind.A4, PageStyle.BLANK, pageCount, emptyList(), now, now,
      imported.pageWidthMm, imported.pageHeightMm, pdfPages, layerNames = List(layerCount) { "Layer ${it + 1}" },
    )
    write(info)
    if (imported.pages.any { it.items.isNotEmpty() || it.strokes.isNotEmpty() }) {
      val layout = dev.penlab.app.ink.PageLayout.paged(info.pageWidthMm, info.pageHeightMm, pageCount, emptyList(), emptyList())
      // Pictures are saved into the notebook's images/ and text becomes real text boxes (not grey plugin boxes).
      val images = imagesDir(info)
      val items = imported.pages.flatMapIndexed { index, page ->
        dev.penlab.app.plugins.PluginItemMaterialiser.stage(page.items, images, nbCrypto).map {
          dev.penlab.app.plugins.PluginItemMaterialiser.toPageItem(it, dev.penlab.app.ink.PageLayout.UNITS_PER_MM, 0f, layout.top(index))
        }
      }
      // Strokes become ordinary ink (same objects as pen strokes), page by page, in the saved draw order; this all runs on the importer's worker thread.
      val strokes = dev.penlab.app.plugins.PluginStrokes.inDrawOrder(
        imported.pages.flatMapIndexed { index, page ->
          page.strokes.mapNotNull { dev.penlab.app.plugins.PluginStrokes.toInk(it, dev.penlab.app.ink.PageLayout.UNITS_PER_MM, 0f, layout.top(index), 0, layerCount) }
        }
      )
      val identity = FloatArray(9).also { android.graphics.Matrix().getValues(it) }
      pageStore(info).saveNow(dev.penlab.app.ink.PageSnapshot(strokes, PageStyle.BLANK, identity, items))
    }
    return info
  }

  /** Where this notebook's strokes are saved. Safe to call on the main thread. */
  fun pageStore(info: NotebookInfo) = PageStore(File(library, info.id), STROKES, cryptoFor(info))

  /**
   * The app saved one page before notebooks existed. On first launch with notebooks, that page
   * becomes a notebook called "First notes" (an infinite canvas, like it was).
   */
  fun migrateSinglePage() {
    if (!oldSinglePage.exists() || list().isNotEmpty()) return
    val info = create("First notes", "", NotebookKind.INFINITE, PageStyle.BLANK)
    val target = File(File(library, info.id), STROKES)
    if (!oldSinglePage.renameTo(target)) Log.e(TAG, "Could not move the old page into a notebook")
  }

  private fun readInfo(dir: File): NotebookInfo? {
    val metaFile = File(dir, META)
    // A folder without notebook details is not a notebook (a leftover "stress" folder, something
    // copied in over USB): skip it quietly. It logged on every library refresh, 60 times a session.
    if (!metaFile.exists()) {
      if (File(dir, STROKES).exists()) logOnce(dir, "Notebook details missing in ${dir.name}; it is left out of the library", null)
      return null
    }
    return try {
      val props = Properties().apply {
        val c = crypto
        if (c != null) {
          java.io.ByteArrayInputStream(c.readMetadata(dir.name, metaFile)).use(::load)
        } else if (dev.penlab.app.security.EncryptedFileCodec.isEncrypted(metaFile)) {
          throw dev.penlab.app.security.NotebookDecryptionException("Encrypted notebook requires decryption key")
        } else {
          metaFile.inputStream().use(::load)
        }
      }
      NotebookInfo(
        id = dir.name,
        title = props.getProperty("title", "Untitled"),
        folder = props.getProperty("folder", ""),
        kind = NotebookKind.entries.firstOrNull { it.name == props.getProperty("kind") } ?: NotebookKind.A4,
        pageStyle = PageStyle.entries.firstOrNull { it.name == props.getProperty("pageStyle") } ?: PageStyle.BLANK,
        pageCount = props.getProperty("pageCount")?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
        bookmarks = props.getProperty("bookmarks", "").split(",").mapNotNull { it.trim().toIntOrNull() },
        created = props.getProperty("created")?.toLongOrNull() ?: dir.lastModified(),
        modified = props.getProperty("modified")?.toLongOrNull() ?: dir.lastModified(),
        pageWidthMm = props.getProperty("pageWidthMm")?.toFloatOrNull() ?: 210f,
        pageHeightMm = props.getProperty("pageHeightMm")?.toFloatOrNull() ?: 297f,
        pdfPages = props.getProperty("pdfPages", "").split(",").mapNotNull { it.trim().toIntOrNull() },
        rulingMm = props.getProperty("rulingMm")?.toFloatOrNull() ?: 0f,
        layerNames = props.getProperty("layers")?.split("\u001F")?.filter { it.isNotEmpty() }?.ifEmpty { null } ?: listOf("Layer 1"),
        recordings = dev.penlab.app.plugins.host.RecordingRefs.decode(props.getProperty("recordings")),
        hiddenLayers = props.getProperty("hiddenLayers", "").split(",").mapNotNull { it.trim().toIntOrNull() },
        currentLayer = props.getProperty("currentLayer")?.toIntOrNull() ?: 0,
        turn = TurnRecord.decode(props.getProperty("turn")),
      )
    } catch (_: dev.penlab.app.security.NotebookDecryptionException) {
      // Encrypted with a key not yet recovered on this device: skip cleanly without touching the folder.
      null
    } catch (e: Exception) {
      logOnce(dir, "Unreadable notebook details in ${dir.name}", e)
      null
    }
  }

  /** Logs a problem with notebook folder [dir] once per app session, not on every library refresh. */
  private fun logOnce(dir: File, message: String, e: Exception?) {
    if (loggedFolders.add(dir.absolutePath)) Log.e(TAG, message, e)
  }

  private companion object {
    const val TAG = "NotebookStore"
    const val META = "notebook.properties"
    const val STROKES = "notebook.graphite"
    const val PDF = "document.pdf"

    /** Notebook folders whose problem was already logged this session (see [logOnce]). */
    val loggedFolders: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /** Written inside a trashed notebook: when it was deleted (milliseconds). Removed again on restore. */
    const val TRASHED_AT = ".trashed-at"

    /** Most layers an import creates (a plugin cannot make an unusable layer list). */
    const val MAX_IMPORT_LAYERS = 16
  }
}

/** "  Mechanics / Lectures/ " → "Mechanics/Lectures". */
fun cleanFolder(folder: String): String = folder.split("/").map { it.trim() }.filter { it.isNotEmpty() }.joinToString("/")
