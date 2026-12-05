package dev.penlab.app.security

import dev.penlab.app.ink.PageStyle
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.notes.TrashedNotebook
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderGuardTest {

  private fun nb(id: String, title: String, folder: String, modified: Long = 100L) =
    NotebookInfo(id, title, folder, NotebookKind.A4, PageStyle.DOTTED, 1, emptyList(), 10L, modified)

  @Test
  fun folderGuardsEnforcePrefixMatchingNoNestedLocksAndRename() {
    var guards = FolderGuards()
    assertFalse(guards.canLock(""))
    assertTrue(guards.canLock("Private"))

    guards = guards.withLocked("Private")
    assertEquals("Private", guards.guardRootOf("Private"))
    assertEquals("Private", guards.guardRootOf("Private/2026/12"))
    assertNull(guards.guardRootOf("PrivateNotes")) // prefix boundary must be "/"
    assertNull(guards.guardRootOf("Courses/Math"))

    // Nested or ancestor locks are rejected.
    assertFalse(guards.canLock("Private"))
    assertFalse(guards.canLock("Private/2026"))
    guards = guards.withLocked("Work/Personal")
    assertFalse(guards.canLock("Work"))

    // Renaming updates locked root atomically.
    val renamed = guards.renamed("Private", "Archive/Private")
    assertTrue(renamed.isGuardRoot("Archive/Private"))
    assertFalse(renamed.isGuardRoot("Private"))
    assertEquals("Archive/Private", renamed.folderRootFor("Archive/Private/2026"))
    assertEquals("Courses/Math", renamed.folderRootFor("Courses/Math"))
  }

  @Test
  fun sessionUnlockExpiresOnIdleTimeoutAndLocksOnExternalBackgrounding() {
    var now = 1_000L
    val session = FolderGuardSession(idleTimeoutMs = 5 * 60_000L) { now }
    val guards = FolderGuards(setOf("Private"))

    assertTrue(session.isLocked("Private", guards))
    assertTrue(session.isLocked("Private/Sub", guards))
    assertFalse(session.isLocked("Public", guards))

    session.unlock("Private")
    assertFalse(session.isLocked("Private", guards))
    assertFalse(session.isLocked("Private/Sub", guards))

    // Activity at 4 minutes extends the idle window.
    now += 4 * 60_000L
    session.touch("Private")
    now += 4 * 60_000L
    assertTrue(session.isUnlocked("Private"))

    // Waiting for a launched plugin screen keeps the session unlocked across onStop().
    assertFalse(session.onAppBackgrounded(awaitingChildScreen = true))
    assertTrue(session.isUnlocked("Private"))

    // Idle past 5 minutes expires automatically.
    now += 5 * 60_000L
    assertFalse(session.isUnlocked("Private"))
    assertTrue(session.isLocked("Private", guards))

    // External backgrounding locks immediately.
    session.unlock("Private")
    assertTrue(session.isUnlocked("Private"))
    assertTrue(session.onAppBackgrounded(awaitingChildScreen = false))
    assertTrue(session.isLocked("Private", guards))
  }

  @Test
  fun hidingRulesMatchLockedAndUnlockedStates() {
    var now = 10_000L
    val session = FolderGuardSession { now }
    val guards = FolderGuards(setOf("Private"))

    val pubNb = nb("1", "Physics", "Courses/Physics")
    val privNb = nb("2", "Daily", "Private/2026/12")
    val allNotebooks = listOf(pubNb, privNb)
    val allFolders = listOf("Courses", "Courses/Physics", "Private", "Private/2026", "Private/2026/12")
    val trashed = listOf(TrashedNotebook(pubNb, 1L), TrashedNotebook(privNb, 2L))

    // While LOCKED:
    assertEquals(listOf(pubNb), FolderGuardRules.visibleNotebooks(allNotebooks, guards, session))
    assertEquals(listOf("Courses", "Courses/Physics", "Private"), FolderGuardRules.visibleFolders(allFolders, guards, session))
    assertEquals(listOf(pubNb), FolderGuardRules.searchableNotebooks(allNotebooks, guards, session))
    assertEquals(listOf("Courses", "Courses/Physics"), FolderGuardRules.searchableFolders(allFolders, guards, session))
    assertEquals(listOf(pubNb), FolderGuardRules.continueAndRecentCandidates(allNotebooks, guards))
    assertEquals(listOf(pubNb.id), FolderGuardRules.visibleTrashed(trashed, guards, session).map { it.info.id })
    assertFalse(FolderGuardRules.canShareOrExport(privNb.folder, guards, session))
    assertTrue(FolderGuardRules.canShareOrExport(pubNb.folder, guards, session))

    // Covers are NEVER written to disk for guarded folders (locked or unlocked).
    assertFalse(FolderGuardRules.shouldWriteCover("Private", guards))
    assertFalse(FolderGuardRules.shouldWriteCover("Private/2026/12", guards))
    assertTrue(FolderGuardRules.shouldWriteCover("Courses/Physics", guards))

    // FLAG_SECURE activates whenever an open notebook or browsed folder is inside a guarded tree.
    assertFalse(FolderGuardRules.shouldFlagSecure(null, "", guards))
    assertFalse(FolderGuardRules.shouldFlagSecure("Courses/Physics", "Courses/Physics", guards))
    assertTrue(FolderGuardRules.shouldFlagSecure(null, "Private", guards))
    assertTrue(FolderGuardRules.shouldFlagSecure(null, "Private/2026", guards))
    assertTrue(FolderGuardRules.shouldFlagSecure("Private/2026/12", "", guards))

    // While UNLOCKED:
    session.unlock("Private")
    assertEquals(allNotebooks, FolderGuardRules.visibleNotebooks(allNotebooks, guards, session))
    assertEquals(allFolders, FolderGuardRules.visibleFolders(allFolders, guards, session))
    assertEquals(allNotebooks, FolderGuardRules.searchableNotebooks(allNotebooks, guards, session))
    assertEquals(allFolders, FolderGuardRules.searchableFolders(allFolders, guards, session))
    assertEquals(listOf(pubNb), FolderGuardRules.continueAndRecentCandidates(allNotebooks, guards)) // still out of Continue
    assertEquals(2, FolderGuardRules.visibleTrashed(trashed, guards, session).size)
    assertTrue(FolderGuardRules.canShareOrExport(privNb.folder, guards, session))
    assertFalse(FolderGuardRules.shouldWriteCover(privNb.folder, guards))
  }

  @Test
  fun folderGuardStoreRoundTripsAtomicallyAndRecoversFromCorruption() {
    val dir = Files.createTempDirectory("folder-guard-store-test").toFile()
    try {
      val file = File(dir, "folder-guards.json")
      val store = FolderGuardStore(file)
      assertTrue(store.load().lockedRoots.isEmpty())

      val saved = FolderGuards(setOf("Private", "Work/Confidential"))
      store.save(saved)
      assertEquals(saved, store.load())

      file.writeText("not-json")
      assertTrue(store.load().lockedRoots.isEmpty())

      // Uncleaned folder keys in encryptedGuardIds still look up their guardId by raw key.
      file.writeText("""{"version":2,"lockedFolders":["/Private/"],"encryptedGuardIds":{"/Private/":"guard-123"}}""")
      val loaded = store.load()
      assertEquals(setOf("Private"), loaded.lockedRoots)
      assertEquals("guard-123", loaded.encryptionGuardIdFor("Private"))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun folderGuardStoreMirrorsLockedRootsForReinstallFailClosed() {
    val dir = Files.createTempDirectory("folder-guard-mirror-test").toFile()
    try {
      val primary = File(dir, "app-private/folder-guards.json")
      val mirror = File(dir, "shared/.keys/locks.json")
      val store = FolderGuardStore(primary) { mirror }

      store.save(FolderGuards(setOf("Private", "Work/Personal")))
      assertTrue(primary.isFile)
      assertTrue(mirror.isFile)

      // Simulated uninstall/reinstall: app-private file disappears, shared mirror stays.
      primary.delete()
      val afterReinstall = store.load()
      assertEquals(setOf("Private", "Work/Personal"), afterReinstall.lockedRoots)

      // Removing a lock (after unlocking) updates both primary and mirror so it stays removed.
      store.save(afterReinstall.withRemoved("Private"))
      assertEquals(setOf("Work/Personal"), store.load().lockedRoots)
      primary.delete()
      assertEquals(setOf("Work/Personal"), store.load().lockedRoots)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun notebooksForFolderInputNeverLeaksGuardedTitlesOutsideGuardRoot() {
    var now = 1_000L
    val session = FolderGuardSession { now }
    val guards = FolderGuards(setOf("Private", "Secret"))

    val rootNb = nb("r1", "Scratchpad", "")
    val plainNb = nb("c1", "Physics", "Courses/Physics")
    val privNb = nb("p1", "Daily 1", "Private/2026/12")
    val secretNb = nb("s1", "Confidential", "Secret")
    val all = listOf(rootNb, plainNb, privNb, secretNb)

    // Unlock BOTH guarded folders to prove that unlocking never leaks titles outside a guard root.
    session.unlock("Private")
    session.unlock("Secret")

    // 1. Launched from top-level root ("") while guarded folders are unlocked -> excludes all guarded notebooks.
    val fromRoot = FolderGuardRules.notebooksForFolderInput(all, guards, session, "")
    assertEquals(listOf(rootNb, plainNb), fromRoot)

    // 2. Launched from inside guard root ("Private") -> includes ONLY "Private" notebooks (not "Secret" or public).
    val fromPrivate = FolderGuardRules.notebooksForFolderInput(all, guards, session, "Private")
    assertEquals(listOf(privNb), fromPrivate)

    // 3. Launched from a plain folder ("Courses") -> includes ONLY plain notebooks under "Courses".
    val fromPlain = FolderGuardRules.notebooksForFolderInput(all, guards, session, "Courses")
    assertEquals(listOf(plainNb), fromPlain)

    // 4. Locking "Private" excludes its notebooks even if folderRoot is "Private".
    session.lock("Private")
    assertTrue(FolderGuardRules.notebooksForFolderInput(all, guards, session, "Private").isEmpty())
  }

  @Test
  fun pruneExpiredReportsEvictionExactlyOnce() {
    var now = 1_000L
    val session = FolderGuardSession(idleTimeoutMs = 5 * 60_000L) { now }
    session.unlock("Private")
    assertFalse(session.pruneExpired())

    now += 4 * 60_000L
    session.touch("Private")
    now += 4 * 60_000L
    assertFalse(session.pruneExpired())
    assertTrue(session.isUnlocked("Private"))

    now += 5 * 60_000L
    assertTrue(session.pruneExpired())
    assertFalse(session.pruneExpired())
    assertFalse(session.isUnlocked("Private"))
  }
}
