package dev.penlab.app.ui

import dev.penlab.app.notes.cleanFolder
import java.util.Locale

/*
 * The folder tree behind the Move dialog (FolderPicker.kt). Pure, so the rules are unit-tested in
 * FolderTreeTest: which folders are offered, in what order, which one is the current place, and
 * what a typed new folder name becomes.
 */

/** What the library calls its top level (the first breadcrumb); the picker's first row uses it too. */
const val LIBRARY_ROOT_LABEL = "Notebooks"

/**
 * One row of the picker: [path] ("" = the top level), the [name] shown, how deep it sits ([depth] 0
 * for the top level and for folders directly in it), and whether it is where the thing being moved
 * already is ([isCurrent]: shown, marked, not a target).
 */
data class FolderRow(val path: String, val name: String, val depth: Int, val isCurrent: Boolean)

/**
 * The rows of the picker: the top level first, then every folder as a tree (each folder followed by
 * its subfolders, siblings in the library's natural order). Missing parents are added, so
 * "Term/Course" alone still shows "Term".
 *
 * [current] is where the moved notebook or folder is now. [moving] is a folder being moved: it and
 * everything inside it are left out (a folder cannot go inside itself). [pending] is a folder typed
 * in the dialog that does not exist yet; it is shown like the others so it can be picked.
 */
fun folderTree(
  folders: Collection<String>,
  current: String,
  moving: String? = null,
  pending: String? = null,
  locale: Locale = Locale.getDefault(),
): List<FolderRow> {
  val excluded = moving?.let(::cleanFolder)?.takeIf { it.isNotEmpty() }
  val all = sortedSetOf<String>()
  for (raw in folders + listOfNotNull(pending)) {
    var path = cleanFolder(raw)
    while (path.isNotEmpty()) {
      all += path
      path = path.substringBeforeLast('/', "")
    }
  }
  val offered = all.filterNot { excluded != null && isSameOrInside(it, excluded) }
  val children = offered.groupBy { it.substringBeforeLast('/', "") }
  val byName = naturalComparator(locale)
  val order = Comparator<String> { a, b ->
    val x = a.substringAfterLast('/')
    val y = b.substringAfterLast('/')
    byName.compare(x, y).takeIf { it != 0 } ?: x.compareTo(y)
  }
  val here = cleanFolder(current)
  val rows = ArrayList<FolderRow>(offered.size + 1)
  rows += FolderRow("", LIBRARY_ROOT_LABEL, 0, isCurrent = here.isEmpty())
  fun addChildren(parent: String, depth: Int) {
    for (path in children[parent].orEmpty().sortedWith(order)) {
      rows += FolderRow(path, path.substringAfterLast('/'), depth, isCurrent = path == here)
      addChildren(path, depth + 1)
    }
  }
  addChildren("", 0)
  return rows
}

/** Whether [path] is [folder] itself or somewhere inside it ("Math" is not inside "Maths"). */
fun isSameOrInside(path: String, folder: String): Boolean = path == folder || path.startsWith("$folder/")

/** Why a typed new folder name cannot be used, or null if it can. */
fun newFolderNameProblem(name: String): String? {
  val trimmed = name.trim()
  return when {
    trimmed.isEmpty() -> "Type a name for the folder."
    '/' in trimmed -> "A folder name can’t contain “/”."
    else -> null
  }
}

/** The path a new folder [name] gets inside [parent] ("" = the top level), or null if the name cannot be used. */
fun newFolderPath(parent: String, name: String): String? {
  if (newFolderNameProblem(name) != null) return null
  val clean = cleanFolder(parent)
  val trimmed = name.trim()
  return if (clean.isEmpty()) trimmed else "$clean/$trimmed"
}
