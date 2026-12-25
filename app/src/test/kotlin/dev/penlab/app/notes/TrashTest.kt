package dev.penlab.app.notes

import dev.penlab.app.ink.PageStyle
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The trash manager: what it lists, where Restore puts things, and that permanent delete cannot leave `.trash/`. */
class TrashTest {
  @get:Rule val tmp = TemporaryFolder()

  private val library by lazy { File(tmp.root, "Documents/PenLab").also { it.mkdirs() } }
  private val trashDir get() = File(library, ".trash")
  private val store by lazy { NotebookStore(LibraryLocation(tmp.newFolder("files"), library) { true }) }

  private fun make(title: String, folder: String = "") = store.create(title, folder, NotebookKind.A4, PageStyle.BLANK)

  // ---- the guard

  @Test
  fun guardAcceptsOnlyPathsBelowTheTrash() {
    val trash = tmp.newFolder("lib", ".trash")
    assertTrue(TrashGuard.isInside(trash, File(trash, "abc")))
    assertTrue(TrashGuard.isInside(trash, File(trash, "abc/images/photo.png")))
  }

  @Test
  fun guardRefusesTheTrashItselfItsSiblingsAndParents() {
    val lib = tmp.newFolder("lib2")
    val trash = File(lib, ".trash").also { it.mkdirs() }
    assertFalse("the trash itself", TrashGuard.isInside(trash, trash))
    assertFalse("a live notebook", TrashGuard.isInside(trash, File(lib, "live-notebook")))
    assertFalse("a sibling whose name starts like the trash", TrashGuard.isInside(trash, File(lib, ".trash2/abc")))
    assertFalse("the library", TrashGuard.isInside(trash, lib))
    assertFalse("a path that climbs out", TrashGuard.isInside(trash, File(trash, "../live-notebook")))
    assertFalse("a path outside altogether", TrashGuard.isInside(trash, tmp.newFolder("elsewhere")))
  }

  @Test
  fun deleteTreeRefusesAPathOutsideTheTrashAndKeepsItsFiles() {
    val lib = tmp.newFolder("lib3")
    val trash = File(lib, ".trash").also { it.mkdirs() }
    val live = File(lib, "live").also { it.mkdirs() }
    File(live, "notebook.graphite").writeText("ink")
    assertFalse(TrashGuard.deleteTree(trash, live))
    assertFalse(TrashGuard.deleteTree(trash, trash))
    assertFalse(TrashGuard.deleteTree(trash, File(trash, "../live")))
    assertEquals("ink", File(live, "notebook.graphite").readText())
  }

  @Test
  fun deleteTreeRemovesAFolderTreeAndAnAlreadyMissingOneCountsAsDone() {
    val trash = tmp.newFolder("lib4", ".trash")
    val nb = File(trash, "abc/images").also { it.mkdirs() }
    File(nb, "p.png").writeText("x")
    assertTrue(TrashGuard.deleteTree(trash, File(trash, "abc")))
    assertFalse(File(trash, "abc").exists())
    assertTrue(TrashGuard.deleteTree(trash, File(trash, "abc")))
  }

  @Test
  fun deleteTreeDoesNotFollowASymlinkOutOfTheNotebook() {
    val lib = tmp.newFolder("lib5")
    val trash = File(lib, ".trash").also { it.mkdirs() }
    val outside = tmp.newFolder("outside")
    File(outside, "precious.txt").writeText("keep me")
    val notebook = File(trash, "abc").also { it.mkdirs() }
    Files.createSymbolicLink(File(notebook, "link").toPath(), outside.toPath())

    assertTrue(TrashGuard.deleteTree(trash, notebook))
    assertFalse(notebook.exists())
    assertEquals("keep me", File(outside, "precious.txt").readText())
  }

  @Test
  fun deleteTreeRefusesATrashedEntryThatIsALinkToOutside() {
    val lib = tmp.newFolder("lib6")
    val trash = File(lib, ".trash").also { it.mkdirs() }
    val outside = tmp.newFolder("outside2")
    File(outside, "precious.txt").writeText("keep me")
    Files.createSymbolicLink(File(trash, "abc").toPath(), outside.toPath())

    assertFalse(TrashGuard.deleteTree(trash, File(trash, "abc")))
    assertEquals("keep me", File(outside, "precious.txt").readText())
  }

  // ---- restore folder rule

  @Test
  fun restoreKeepsAnExistingFolderAndFallsBackToTheTopLevel() {
    assertEquals("Mechanics/Lectures", folderForRestore("Mechanics/Lectures", listOf("Mechanics", "Mechanics/Lectures")))
    assertEquals("", folderForRestore("Mechanics/Lectures", listOf("Mechanics")))
    assertEquals("", folderForRestore("", listOf("Mechanics")))
    assertEquals("Mechanics", folderForRestore(" Mechanics /", listOf("Mechanics")))
  }

  @Test
  fun trashedAreListedNewestDeletionFirstAndUnknownTimesLast() {
    fun item(id: String, trashedAt: Long?, modified: Long) =
      TrashedNotebook(NotebookInfo(id, id, "", NotebookKind.A4, PageStyle.BLANK, 1, emptyList(), 0L, modified), trashedAt)
    val sorted = sortTrashed(listOf(item("old-unknown", null, 5), item("a", 100, 0), item("b", 300, 0), item("new-unknown", null, 9), item("c", 300, 0)))
    assertEquals(listOf("b", "c", "a", "new-unknown", "old-unknown"), sorted.map { it.info.id })
  }

  // ---- the store

  @Test
  fun deleteRecordsWhenAndTrashedListsIt() {
    val nb = make("Lecture 1", "Mechanics")
    val before = System.currentTimeMillis()
    assertTrue(store.delete(nb))
    val listed = store.trashed().single()
    assertEquals(nb.id, listed.info.id)
    assertEquals("Lecture 1", listed.info.title)
    assertEquals("Mechanics", listed.info.folder)
    assertTrue(listed.trashedAt!! >= before)
  }

  @Test
  fun anOldTrashedNotebookWithoutATimeIsStillListed() {
    val nb = make("Old")
    store.delete(nb)
    File(trashDir, "${nb.id}/.trashed-at").delete()
    assertNull(store.trashed().single().trashedAt)
  }

  @Test
  fun undoAfterDeleteStillWorksAndLeavesNoTimeFileBehind() {
    val nb = make("Undo me", "Physics")
    store.delete(nb)
    assertTrue(store.restore(nb))
    assertEquals("Physics", store.list().single().folder)
    assertFalse(File(library, "${nb.id}/.trashed-at").exists())
    assertTrue(store.trashed().isEmpty())
  }

  @Test
  fun restoreFromTrashPutsTheNotebookBackInItsFolderWhenThatFolderStillExists() {
    store.createFolder("Mechanics") // a listed folder survives its notebooks being deleted
    val nb = make("Lecture 1", "Mechanics")
    store.delete(nb)
    val result = store.restoreFromTrash(nb.id)!!
    assertFalse(result.folderWasMissing)
    assertEquals("Mechanics", store.list().single().folder)
    assertFalse(File(library, "${nb.id}/.trashed-at").exists())
    assertTrue(store.trashed().isEmpty())
  }

  @Test
  fun restoreFromTrashGoesToTheTopLevelWhenTheFolderWasDeletedAndDoesNotBringTheFolderBack() {
    store.createFolder("Mechanics")
    val nb = make("Lecture 1", "Mechanics")
    store.delete(nb)
    assertTrue("an empty folder can be deleted", store.deleteFolder("Mechanics"))
    assertFalse("Mechanics" in store.folders())

    val result = store.restoreFromTrash(nb.id)!!
    assertTrue(result.folderWasMissing)
    assertEquals("", result.info.folder)
    assertEquals("", store.list().single().folder) // saved to disk, not just returned
    assertFalse("the deleted folder must not reappear", "Mechanics" in store.folders())
  }

  @Test
  fun restoreFromTrashRefusesAnIdThatClimbsOutOfTheTrash() {
    val live = make("Live", "")
    assertNull(store.restoreFromTrash("../${live.id}"))
    assertNull(store.restoreFromTrash(""))
    assertNull(store.restoreFromTrash("no-such-id"))
    assertEquals(live.id, store.list().single().id)
  }

  @Test
  fun deleteForeverRemovesOnlyThatNotebook() {
    val a = make("A")
    val b = make("B")
    val live = make("Live")
    store.delete(a)
    store.delete(b)
    assertTrue(store.deleteForever(a.id))
    assertEquals(listOf(b.id), store.trashed().map { it.info.id })
    assertEquals(live.id, store.list().single().id)
  }

  @Test
  fun deleteForeverRefusesALiveNotebookReachedWithDotDot() {
    val live = make("Live")
    File(library, "${live.id}/notebook.graphite").writeText("ink")
    store.delete(make("Something else")) // makes sure .trash exists
    assertFalse(store.deleteForever("../${live.id}"))
    assertFalse(store.deleteForever(".."))
    assertFalse(store.deleteForever(""))
    assertFalse(store.deleteForever("."))
    assertEquals("ink", File(library, "${live.id}/notebook.graphite").readText())
    assertTrue(trashDir.isDirectory)
  }

  @Test
  fun deleteForeverDoesNotFollowASymlinkInsideATrashedNotebook() {
    val nb = make("Linked")
    store.delete(nb)
    val outside = tmp.newFolder("outside3")
    File(outside, "precious.txt").writeText("keep me")
    Files.createSymbolicLink(File(trashDir, "${nb.id}/link").toPath(), outside.toPath())
    assertTrue(store.deleteForever(nb.id))
    assertFalse(File(trashDir, nb.id).exists())
    assertEquals("keep me", File(outside, "precious.txt").readText())
  }

  @Test
  fun emptyTrashRemovesEverythingInTheTrashEvenABrokenNotebookAndNothingElse() {
    val live = make("Live", "Keep")
    val gone1 = make("Gone 1")
    val gone2 = make("Gone 2")
    store.delete(gone1)
    store.delete(gone2)
    File(trashDir, "unreadable").mkdirs() // no notebook.properties
    File(trashDir, "stray.txt").writeText("junk")

    assertEquals(4, store.emptyTrash())
    assertTrue(trashDir.listFiles().orEmpty().isEmpty())
    assertEquals(live.id, store.list().single().id)
    assertNotNull(File(library, "${live.id}/notebook.properties").takeIf { it.isFile })
    assertEquals(0, store.emptyTrash())
  }

  @Test
  fun emptyingTheTrashLeavesWhatWasNotShown() {
    val shown = store.create("Shown", "", NotebookKind.A4, PageStyle.BLANK)
    val hidden = store.create("In a locked folder", "Private", NotebookKind.A4, PageStyle.BLANK)
    store.delete(shown)
    store.delete(hidden)
    assertEquals(1, store.emptyTrash(keep = setOf(hidden.id)))
    assertEquals(listOf(hidden.id), store.trashed().map { it.info.id })
  }
}
