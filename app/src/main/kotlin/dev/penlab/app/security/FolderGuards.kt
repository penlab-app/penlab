package dev.penlab.app.security

import dev.penlab.app.notes.cleanFolder
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Immutable set of locked root folder paths (e.g. `"Private"` or `"Work/Personal"`) and optional
 * per-root encryption key ids ([encryptedGuardIds]: locked root path -> `guardId` UUID).
 *
 * Locking a root folder locks that folder and every descendant (`path == root || path.startsWith("$root/")`).
 * Nested locks inside an already-locked tree (or locking an ancestor of a locked folder) are rejected so
 * every folder has at most one governing lock root.
 */
data class FolderGuards(
  val lockedRoots: Set<String> = emptySet(),
  val encryptedGuardIds: Map<String, String> = emptyMap(),
) {

  companion object {
    /** While a folder's notebooks go from their names in [before] to those in [after]: both are locked, with their keys. */
    fun during(before: FolderGuards, after: FolderGuards) =
      FolderGuards(before.lockedRoots + after.lockedRoots, before.encryptedGuardIds + after.encryptedGuardIds)
  }

  /** Returns the governing locked root path containing [folder], or null if [folder] is not guarded. */
  fun guardRootOf(folder: String): String? {
    val clean = cleanFolder(folder)
    if (clean.isEmpty()) return null
    return lockedRoots.firstOrNull { root -> clean == root || clean.startsWith("$root/") }
  }

  /** True if [folder] is a locked root or inside one. */
  fun isGuarded(folder: String): Boolean = guardRootOf(folder) != null

  /** True if [folder] is itself a configured locked root. */
  fun isGuardRoot(folder: String): Boolean = cleanFolder(folder) in lockedRoots

  /** Returns the encryption `guardId` governing [folder], or null if [folder] is not encrypted. */
  fun encryptionGuardIdFor(folder: String): String? {
    val root = guardRootOf(folder) ?: return null
    return encryptedGuardIds[root]
  }

  /** True if [folder] is inside an encrypted locked root. */
  fun isEncrypted(folder: String): Boolean = encryptionGuardIdFor(folder) != null

  /**
   * True if [folder] may have a new lock attached: non-empty, not already inside a locked folder,
   * and not an ancestor of an already-locked folder.
   */
  fun canLock(folder: String): Boolean {
    val clean = cleanFolder(folder)
    if (clean.isEmpty()) return false
    return lockedRoots.none { root ->
      clean == root || clean.startsWith("$root/") || root.startsWith("$clean/")
    }
  }

  /** Adds [folder] as a locked root if [canLock] allows it. */
  fun withLocked(folder: String): FolderGuards {
    val clean = cleanFolder(folder)
    if (!canLock(clean)) return this
    return copy(lockedRoots = lockedRoots + clean)
  }

  /** Associates encryption [guardId] with locked root [folder] (locking it too if needed). */
  fun withEncrypted(folder: String, guardId: String): FolderGuards {
    val clean = cleanFolder(folder)
    if (clean.isEmpty()) return this
    val roots = if (clean in lockedRoots) lockedRoots else if (canLock(clean)) lockedRoots + clean else return this
    return copy(lockedRoots = roots, encryptedGuardIds = encryptedGuardIds + (clean to guardId))
  }

  /** Clears encryption metadata from [folder] while keeping its lock intact. */
  fun withoutEncryption(folder: String): FolderGuards {
    val clean = cleanFolder(folder)
    return if (clean in encryptedGuardIds) copy(encryptedGuardIds = encryptedGuardIds - clean) else this
  }

  /** Removes [folder] from the locked roots set (and any encryption entry for it). */
  fun withRemoved(folder: String): FolderGuards {
    val clean = cleanFolder(folder)
    return if (clean in lockedRoots || clean in encryptedGuardIds) {
      copy(lockedRoots = lockedRoots - clean, encryptedGuardIds = encryptedGuardIds - clean)
    } else this
  }

  /**
   * Updates locked root paths (and encryption map keys) when a folder [from] is renamed or moved to [to].
   * Matches [dev.penlab.app.notes.NotebookStore.renameFolder]'s prefix-rewrite semantics.
   */
  fun renamed(from: String, to: String): FolderGuards {
    val src = cleanFolder(from)
    val dst = cleanFolder(to)
    if (src.isEmpty() || dst.isEmpty() || dst == src || dst.startsWith("$src/")) return this
    fun move(path: String): String =
      if (path == src || path.startsWith("$src/")) dst + path.removePrefix(src) else path
    return FolderGuards(
      lockedRoots = lockedRoots.map(::move).toSet(),
      encryptedGuardIds = encryptedGuardIds.mapKeys { (k, _) -> move(k) },
    )
  }

  /**
   * The folder root scope reported to a `folderMenu` / `folderNotebooks` plugin screen:
   * the governing locked root if [folder] is guarded, else [folder] itself.
   */
  fun folderRootFor(folder: String): String = guardRootOf(folder) ?: cleanFolder(folder)
}

/**
 * Persists [FolderGuards] in app-private storage (`filesDir/folder-guards.json`) and optionally
 * mirrors the locked root list to `<libraryRoot>/.keys/locks.json`.
 *
 * [load] reads the **union** of both files so an uninstall/reinstall fails closed (even an
 * unencrypted locked folder comes back locked). [save] updates both files atomically whenever a
 * lock is added, renamed, or removed (removing a lock always requires unlocking first).
 */
class FolderGuardStore(
  private val file: File,
  private val mirrorFileProvider: (() -> File?)? = null,
) {

  fun load(): FolderGuards {
    val primary = readFile(file)
    val mirror = mirrorFileProvider?.invoke()?.let(::readFile) ?: FolderGuards()
    return FolderGuards(
      lockedRoots = primary.lockedRoots + mirror.lockedRoots,
      encryptedGuardIds = mirror.encryptedGuardIds + primary.encryptedGuardIds,
    )
  }

  fun save(guards: FolderGuards) {
    val arr = JSONArray()
    for (root in guards.lockedRoots.sorted()) arr.put(root)
    val encObj = JSONObject()
    for ((k, v) in guards.encryptedGuardIds.entries.sortedBy { it.key }) {
      encObj.put(k, v)
    }
    val json = JSONObject()
      .put("version", 2)
      .put("lockedFolders", arr)
      .put("encryptedGuardIds", encObj)
      .toString()

    writeAtomic(file, json)

    // Mirror locked root names to Documents/PenLab/.keys/locks.json so reinstall fails closed.
    val mirrorFile = mirrorFileProvider?.invoke()
    if (mirrorFile != null) {
      val mirrorJson = JSONObject()
        .put("version", 1)
        .put("lockedFolders", arr)
        .toString()
      runCatching { writeAtomic(mirrorFile, mirrorJson) }
    }
  }

  private fun readFile(source: File): FolderGuards {
    if (!source.isFile) return FolderGuards()
    return try {
      val obj = JSONObject(source.readText(Charsets.UTF_8))
      val arr = obj.optJSONArray("lockedFolders") ?: JSONArray()
      val roots = LinkedHashSet<String>()
      for (i in 0 until arr.length()) {
        val clean = cleanFolder(arr.optString(i))
        if (clean.isNotEmpty()) roots += clean
      }
      val encMap = LinkedHashMap<String, String>()
      val encObj = obj.optJSONObject("encryptedGuardIds")
      if (encObj != null) {
        val keys = encObj.keys()
        while (keys.hasNext()) {
          val rawKey = keys.next()
          val k = cleanFolder(rawKey)
          val v = encObj.optString(rawKey).trim()
          if (k.isNotEmpty() && v.isNotEmpty()) {
            roots += k
            encMap[k] = v
          }
        }
      }
      FolderGuards(roots, encMap)
    } catch (_: Exception) {
      FolderGuards()
    }
  }

  private fun writeAtomic(target: File, text: String) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, "${target.name}.tmp")
    tmp.outputStream().use { out ->
      out.write(text.toByteArray(Charsets.UTF_8))
      out.fd.sync()
    }
    if (!tmp.renameTo(target)) {
      target.writeText(text, Charsets.UTF_8)
      tmp.delete()
    }
  }
}
