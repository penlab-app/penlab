package dev.penlab.app.notes

/** A notebook waiting in the trash. [trashedAt] is null for notebooks deleted before PenLab wrote the time down. */
data class TrashedNotebook(val info: NotebookInfo, val trashedAt: Long?)

/** What [NotebookStore.restoreFromTrash] did: the notebook as it is now, and whether its folder was gone (so it is at the top level). */
data class RestoredNotebook(val info: NotebookInfo, val folderWasMissing: Boolean)

/**
 * Where a restored notebook goes: its own folder if that folder still exists, else the top
 * level. [existingFolders] must be read BEFORE the notebook is moved back: [NotebookStore.folders]
 * counts every folder a live notebook uses, so after the move the folder would always "exist".
 */
fun folderForRestore(original: String, existingFolders: Collection<String>): String {
  val clean = cleanFolder(original)
  return if (clean.isNotEmpty() && clean in existingFolders) clean else ""
}

/** Newest deletion first; notebooks with no recorded time last (most recently edited first), then by id so the order never jumps. */
fun sortTrashed(items: List<TrashedNotebook>): List<TrashedNotebook> =
  items.sortedWith(
    compareByDescending<TrashedNotebook> { it.trashedAt ?: Long.MIN_VALUE }
      .thenByDescending { it.info.modified }
      .thenBy { it.info.id },
  )
