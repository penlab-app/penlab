package dev.penlab.app.notes

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * The only code that may delete notebook files for good. A permanent delete is the one thing in
 * PenLab that cannot be undone, so it is boxed in twice:
 *
 *  1. [isInside]: the target must resolve (symlinks and `..` followed) to a path strictly below
 *     the trash folder. A bad id such as `../abc` or a link pointing out of the trash is refused.
 *  2. [deleteTree] removes a folder WITHOUT following symlinks. Kotlin's `File.deleteRecursively()`
 *     walks into a linked directory and deletes what is behind it, so it is not used here.
 */
object TrashGuard {
  /** True only when [target] is somewhere below [trash] (not [trash] itself, not a sibling like `.trash2`). */
  fun isInside(trash: File, target: File): Boolean =
    try {
      val root = trash.canonicalFile.toPath()
      val path = target.canonicalFile.toPath()
      path != root && path.startsWith(root) // Path.startsWith compares whole names, so ".trash2" is not inside ".trash"
    } catch (e: IOException) {
      false // cannot prove it is inside: refuse
    }

  /**
   * Deletes [target] and everything in it, but only if [isInside] says it is in [trash]. A symlink
   * met on the way is removed as a link; what it points to is left alone. Returns true when
   * [target] no longer exists (also when it never did), false if refused or a file could not be removed.
   */
  fun deleteTree(trash: File, target: File): Boolean {
    if (!isInside(trash, target)) return false
    if (!Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS)) return true
    return try {
      Files.walkFileTree(
        target.toPath(),
        object : SimpleFileVisitor<Path>() {
          // Without FOLLOW_LINKS a symlink arrives here as a plain file: Files.delete removes the link only.
          override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            Files.delete(file)
            return FileVisitResult.CONTINUE
          }

          override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
            if (exc != null) throw exc
            Files.delete(dir)
            return FileVisitResult.CONTINUE
          }
        },
      )
      true
    } catch (e: IOException) {
      false
    }
  }
}
