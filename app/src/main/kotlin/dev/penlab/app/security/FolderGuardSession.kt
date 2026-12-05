package dev.penlab.app.security

import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.TrashedNotebook
import dev.penlab.app.notes.cleanFolder

/**
 * In-memory unlock session for locked folders, backed by a monotonic clock (`elapsedRealtime`).
 *
 * Security invariants:
 * - Never persisted to disk or SharedPreferences, so process death always resets to locked.
 * - Backgrounding the app locks all folders immediately unless PenLab itself is waiting on a
 *   launched plugin screen activity ([onAppBackgrounded]).
 * - Foreground inactivity expires each unlocked root after [idleTimeoutMs] (default 5 minutes).
 */
class FolderGuardSession(
  private val idleTimeoutMs: Long = DEFAULT_IDLE_MS,
  private val clockMs: () -> Long,
) {
  /** Monotonic timestamp of the most recent activity per unlocked root folder. */
  private val unlockedAt = HashMap<String, Long>()

  /** Marks [root] unlocked right now. */
  @Synchronized
  fun unlock(root: String) {
    val clean = cleanFolder(root)
    if (clean.isNotEmpty()) unlockedAt[clean] = clockMs()
  }

  /** Refreshes the idle timer if [root] is currently unlocked (and has not already expired). */
  @Synchronized
  fun touch(root: String) {
    val clean = cleanFolder(root)
    val at = unlockedAt[clean] ?: return
    val now = clockMs()
    if (now - at >= idleTimeoutMs) {
      unlockedAt.remove(clean)
    } else {
      unlockedAt[clean] = now
    }
  }

  /** True if [root] is currently unlocked and within [idleTimeoutMs]. Evicts expired entries. */
  @Synchronized
  fun isUnlocked(root: String): Boolean {
    val clean = cleanFolder(root)
    val at = unlockedAt[clean] ?: return false
    val now = clockMs()
    if (now - at >= idleTimeoutMs) {
      unlockedAt.remove(clean)
      return false
    }
    return true
  }

  /** Currently unlocked root paths (after pruning any expired entries). */
  @Synchronized
  fun unlockedRoots(): Set<String> {
    pruneExpired()
    return unlockedAt.keys.toSet()
  }

  /** Evicts any unlocked roots whose idle window has elapsed. Returns true if at least one expired. */
  @Synchronized
  fun pruneExpired(): Boolean {
    val now = clockMs()
    val before = unlockedAt.size
    unlockedAt.entries.removeIf { (_, at) -> now - at >= idleTimeoutMs }
    return unlockedAt.size < before
  }

  /** True if [folder] belongs to a guarded root that is currently locked. */
  fun isLocked(folder: String, guards: FolderGuards): Boolean {
    val root = guards.guardRootOf(folder) ?: return false
    return !isUnlocked(root)
  }

  /** Locks one root immediately. */
  @Synchronized
  fun lock(root: String) {
    unlockedAt.remove(cleanFolder(root))
  }

  /** Locks every unlocked folder immediately. Returns true if anything was unlocked. */
  @Synchronized
  fun lockAll(): Boolean {
    if (unlockedAt.isEmpty()) return false
    unlockedAt.clear()
    return true
  }

  /** Renames an unlocked root key when the user renames/moves an unlocked guarded folder. */
  @Synchronized
  fun renamed(from: String, to: String) {
    val src = cleanFolder(from)
    val dst = cleanFolder(to)
    if (src.isEmpty() || dst.isEmpty() || dst == src || dst.startsWith("$src/")) return
    val moved = HashMap<String, Long>()
    for ((k, v) in unlockedAt) {
      val nk = if (k == src || k.startsWith("$src/")) dst + k.removePrefix(src) else k
      moved[nk] = v
    }
    unlockedAt.clear()
    unlockedAt.putAll(moved)
  }

  /**
   * Called from `MainActivity.onStop()`.
   * Locks all folders immediately unless [awaitingChildScreen] is true (PenLab itself launched a
   * plugin screen for a result and is waiting for it to return). Returns true if any folder locked.
   */
  fun onAppBackgrounded(awaitingChildScreen: Boolean): Boolean =
    if (awaitingChildScreen) false else lockAll()

  companion object {
    /** Default foreground inactivity timeout before an unlocked folder auto-locks (5 minutes). */
    const val DEFAULT_IDLE_MS: Long = 5L * 60L * 1000L
  }
}

/**
 * Pure hiding & blocking rules for locked/guarded folders, shared by the library, search, covers,
 * recents, trash, share/export, and window flags so every surface enforces one consistent policy.
 */
object FolderGuardRules {

  /** Notebooks visible in the library right now (excludes anything inside a currently locked folder). */
  fun visibleNotebooks(
    notebooks: List<NotebookInfo>,
    guards: FolderGuards,
    session: FolderGuardSession,
  ): List<NotebookInfo> = notebooks.filter { !session.isLocked(it.folder, guards) }

  /**
   * Folders visible in the library right now: locked root folders themselves remain visible (so the
   * user can tap them to unlock), while all nested subfolders inside a locked folder are hidden.
   */
  fun visibleFolders(
    folders: List<String>,
    guards: FolderGuards,
    session: FolderGuardSession,
  ): List<String> =
    folders.filter { path ->
      val root = guards.guardRootOf(path) ?: return@filter true
      path == root || session.isUnlocked(root)
    }

  /** Notebooks eligible for library search and background handwriting indexing (excludes locked). */
  fun searchableNotebooks(
    notebooks: List<NotebookInfo>,
    guards: FolderGuards,
    session: FolderGuardSession,
  ): List<NotebookInfo> = notebooks.filter { !session.isLocked(it.folder, guards) }

  /** Folders eligible for library search results (excludes locked roots and their subfolders). */
  fun searchableFolders(
    folders: List<String>,
    guards: FolderGuards,
    session: FolderGuardSession,
  ): List<String> = folders.filter { !session.isLocked(it, guards) }

  /**
   * Notebooks eligible for top-level Continue/recents and persisted open tabs (`tabPrefs`).
   * Guarded notebooks are always excluded so their titles/ids never leak onto the top-level screen
   * or into SharedPreferences.
   */
  fun continueAndRecentCandidates(
    notebooks: List<NotebookInfo>,
    guards: FolderGuards,
  ): List<NotebookInfo> = notebooks.filter { !guards.isGuarded(it.folder) }

  /** Trashed notebooks visible in the Trash dialog (hides trashed entries of locked folders). */
  fun visibleTrashed(
    trashed: List<TrashedNotebook>,
    guards: FolderGuards,
    session: FolderGuardSession,
  ): List<TrashedNotebook> = trashed.filter { !session.isLocked(it.info.folder, guards) }

  /** True if `cover.jpg` / `cover-dark.jpg` may be written to disk for [notebookFolder]. Always false for guarded folders. */
  fun shouldWriteCover(notebookFolder: String, guards: FolderGuards): Boolean =
    !guards.isGuarded(notebookFolder)

  /** True if [notebookFolder] may be exported or shared right now (blocked while locked). */
  fun canShareOrExport(notebookFolder: String, guards: FolderGuards, session: FolderGuardSession): Boolean =
    !session.isLocked(notebookFolder, guards)

  /**
   * True if `WindowManager.LayoutParams.FLAG_SECURE` must be set on the window: whenever either
   * the open notebook OR the currently browsed library folder is inside a guarded folder.
   */
  fun shouldFlagSecure(openNotebookFolder: String?, libraryFolder: String, guards: FolderGuards): Boolean =
    (openNotebookFolder != null && guards.isGuarded(openNotebookFolder)) || guards.isGuarded(libraryFolder)

  /** IDs of all notebooks belonging to any guarded folder (used to purge in-memory caches on lock). */
  fun guardedNotebookIds(notebooks: List<NotebookInfo>, guards: FolderGuards): Set<String> =
    notebooks.filter { guards.isGuarded(it.folder) }.mapTo(HashSet()) { it.id }

  /**
   * Notebooks whose read-only metadata may be sent in `EXTRA_FOLDER_NOTEBOOKS` for a screen
   * launched with [folderRoot].
   *
   * Security rule: if [folderRoot] is NOT itself a configured guard root (e.g. launched from top
   * level `""` or from a plain folder), **every** guarded notebook is excluded even if currently
   * unlocked, so a plugin opened outside a locked folder can never read guarded titles/ids.
   */
  fun notebooksForFolderInput(
    notebooks: List<NotebookInfo>,
    guards: FolderGuards,
    session: FolderGuardSession,
    folderRoot: String,
  ): List<NotebookInfo> {
    val cleanRoot = cleanFolder(folderRoot)
    val rootIsGuard = guards.isGuardRoot(cleanRoot)
    return notebooks.filter { nb ->
      if (session.isLocked(nb.folder, guards)) return@filter false
      if (!rootIsGuard && guards.isGuarded(nb.folder)) return@filter false
      cleanRoot.isEmpty() || nb.folder == cleanRoot || nb.folder.startsWith("$cleanRoot/")
    }
  }
}
