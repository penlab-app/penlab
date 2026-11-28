package dev.penlab.app.ui

import dev.penlab.app.notes.TrashedNotebook
import java.time.ZoneId
import java.util.Locale

/*
 * The words of the trash manager, kept out of the composables so tests can read them.
 * Short and plain: say what happens and whether it can be undone.
 */

const val TRASH_TITLE = "Trash"
const val TRASH_SUBTITLE = "Deleted notebooks wait here until you remove them for good."
const val TRASH_EMPTY_TITLE = "Trash is empty"
const val TRASH_EMPTY_BODY = "Notebooks you delete show up here, so you can bring them back."

/** "1 notebook in the trash", "3 notebooks in the trash". */
fun trashCountLabel(count: Int): String = "${notebooksLabel(count)} in the trash"

/** "Deleted today", "Deleted 3 days ago", "Deleted 26 Nov"; empty when the time was never recorded. */
fun deletedLabel(nowMs: Long, thenMs: Long?, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
  if (thenMs == null) return ""
  val relative = relativeDayLabel(nowMs, thenMs, zone)
  return "Deleted " + (relative?.replaceFirstChar { it.lowercase(locale) } ?: cardDateLabel(nowMs, thenMs, zone, locale))
}

/**
 * The grey line under a trashed notebook's title: "A4 notebook · 12 pages · from Mechanics ·
 * Deleted 3 days ago". The folder is named so Restore is not a surprise; parts that do not apply are left out.
 */
fun trashMeta(item: TrashedNotebook, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
  val info = item.info
  val kind =
    when (groupOf(info)) {
      NotebookGroup.PDF -> "PDF"
      NotebookGroup.CANVAS -> "Canvas"
      NotebookGroup.NOTEBOOK -> "Notebook"
    }
  val pages = if (groupOf(info) == NotebookGroup.CANVAS) null else pagesLabel(info.pageCount)
  val from = info.folder.takeIf { it.isNotEmpty() }?.let { "from " + it.replace("/", " › ") }
  return listOfNotNull(kind, pages, from, deletedLabel(nowMs, item.trashedAt, zone, locale).ifEmpty { null }).joinToString(" · ")
}

/** Where Restore put a notebook, for the line under the list. */
fun restoredMessage(title: String, folder: String, folderWasMissing: Boolean): String =
  when {
    folderWasMissing -> "Restored “$title” to Notebooks. Its folder is no longer there."
    folder.isEmpty() -> "Restored “$title” to Notebooks."
    else -> "Restored “$title” to ${folder.substringAfterLast("/")}."
  }

/** The question before one permanent delete. */
fun deleteForeverTitle(title: String): String = "Delete “$title” for good?"

const val DELETE_FOREVER_BODY = "It will be removed from this tablet. You can’t get it back."

/** The question before Empty trash. */
fun emptyTrashBody(count: Int): String =
  if (count == 1) "The notebook in the trash will be removed from this tablet. You can’t get it back."
  else "All $count notebooks in the trash will be removed from this tablet. You can’t get them back."
