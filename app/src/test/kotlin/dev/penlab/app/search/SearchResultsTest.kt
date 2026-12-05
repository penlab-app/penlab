package dev.penlab.app.search

import dev.penlab.app.ink.PageStyle
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultsTest {
  private fun nb(id: String, modified: Long, title: String = id, folder: String = "") =
    NotebookInfo(id, title, folder, NotebookKind.A4, PageStyle.DOTTED, 3, emptyList(), 0L, modified)

  private fun typed(nb: String, page: Int, text: String, top: Float = 0f) =
    NoteLine(nb, page, Spot(0f, top, 10f, top + 5f), text, handwritten = false)

  private fun written(nb: String, page: Int, text: String, vararg guesses: String, top: Float = 0f) =
    NoteLine(nb, page, Spot(0f, top, 10f, top + 5f), text, handwritten = true, alternatives = guesses.toList())

  // ---- normalization
  @Test
  fun normalizeIgnoresCaseAccentsPunctuationAndSpaces() {
    assertEquals("resume", SearchText.normalize("Résumé"))
    assertEquals("diffeq", SearchText.normalize("Diff. Eq"))
    assertEquals("cafe2", SearchText.normalize("  CAFÉ-2! "))
    assertEquals("", SearchText.normalize("?! -"))
  }

  @Test
  fun normalizeKeepsLettersThatAreNotLatin() {
    assertEquals("ß", SearchText.normalize("ß"))
    assertEquals("ميكانيكا", SearchText.normalize("ميكانيكا"))
    assertEquals("ø", SearchText.normalize("Ø"))
  }

  @Test
  fun anAccentedQueryMatchesAnUnaccentedWordAndTheOtherWayRound() {
    assertEquals(listOf("a"), SearchResults.matchTitles("résumé", listOf(nb("a", 1, "Resume tips"))).map { it.id })
    assertEquals(listOf("a"), SearchResults.matchTitles("resume", listOf(nb("a", 1, "Résumé tips"))).map { it.id })
  }

  @Test
  fun theMatchedRangeIsInTheOriginalText() {
    assertEquals(0..5, SearchText.findRange("Résumé tips", "resume"))
    assertEquals(4..11, SearchText.findRange("The Diff. Eq. notes", "diffeq"))
    assertNull(SearchText.findRange("nothing here", "xyz"))
    assertNull(SearchText.findRange("anything", ""))
  }

  // ---- notebooks (titles)
  @Test
  fun titlesStartingWithTheQueryComeFirstThenNewest() {
    val list = listOf(nb("old-start", 1, "Calculus 1"), nb("new-inside", 9, "Notes on calculus"), nb("new-start", 5, "Calculus 2"), nb("other", 20, "Circuits"))
    assertEquals(listOf("new-start", "old-start", "new-inside"), SearchResults.matchTitles("calc", list).map { it.id })
  }

  @Test
  fun aBlankOrPunctuationOnlyQueryFindsNothing() {
    val list = listOf(nb("a", 1, "Circuits"))
    assertTrue(SearchResults.matchTitles("", list).isEmpty())
    assertTrue(SearchResults.matchTitles("  ?? ", list).isEmpty())
    assertTrue(SearchResults.search("  ", list, listOf("Circuits"), { listOf(typed("a", 0, "circuits")) }).isEmpty)
  }

  // ---- folders
  @Test
  fun foldersMatchTheirOwnNameNotTheirPath() {
    val folders = listOf("Fall 2026", "Fall 2026/Mechanics", "Fall 2026/Thermal", "Mechanics of materials")
    // "fall" is only in a term's name; its courses are not found through it.
    assertEquals(listOf("Fall 2026"), SearchResults.matchFolders("fall", folders).map { it.path })
    // Names starting with the words first, then the rest alphabetically.
    assertEquals(listOf("Fall 2026/Mechanics", "Mechanics of materials"), SearchResults.matchFolders("mechanics", folders).map { it.path })
    assertEquals("Mechanics", FolderMatch("Fall 2026/Mechanics").name)
    assertEquals("Fall 2026", FolderMatch("Fall 2026/Mechanics").parent)
    assertEquals("", FolderMatch("Mechanics").parent)
  }

  // ---- notes: typed text and handwriting
  @Test
  fun typedTextMatchesWithAHighlightInIt() {
    val notebook = nb("a", 1)
    val groups = SearchResults.search("Shear", listOf(notebook), emptyList(), { listOf(typed("a", 2, "Max shear force occurs at the support"), typed("a", 0, "Nothing")) })
    assertEquals(1, groups.notes.size)
    assertEquals(4..8, groups.notes[0].highlight)
    assertEquals(2, groups.notes[0].line.page)
    assertTrue(groups.notebooks.isEmpty() && groups.folders.isEmpty())
  }

  @Test
  fun handwritingMatchesItsBestGuessWithAHighlightAndALesserGuessWithout() {
    val notebook = nb("a", 1)
    val lines = listOf(
      written("a", 0, "deflection of beam", "deflection of bean"),
      written("a", 1, "bean theory", "beam theory"),
    )
    val notes = SearchResults.search("beam", listOf(notebook), emptyList(), { lines }).notes
    assertEquals(listOf(0, 1), notes.map { it.line.page })
    assertEquals(14..17, notes[0].highlight)
    assertNull(notes[1].highlight)
  }

  @Test
  fun notesComeNewestNotebookFirstThenByPageAndPosition() {
    val old = nb("old", 1)
    val new = nb("new", 9)
    val lines = mapOf(
      "old" to listOf(typed("old", 0, "force")),
      "new" to listOf(typed("new", 1, "force", top = 5f), typed("new", 0, "force", top = 80f), typed("new", 0, "force", top = 10f)),
    )
    val notes = SearchResults.search("force", listOf(old, new), emptyList(), { lines.getValue(it.id) }).notes
    assertEquals(
      listOf("new" to 10f, "new" to 80f, "new" to 5f, "old" to 0f),
      notes.map { it.notebook.id to it.line.spot.top },
    )
    assertEquals(listOf(0, 0, 1, 0), notes.map { it.line.page })
  }

  // ---- one query across all four sources
  @Test
  fun aTitleAFolderTypedTextAndHandwritingAreEachFoundInTheirOwnGroup() {
    val notebooks = listOf(nb("t", 5, "Thermal notes", folder = "Fall/Thermal"), nb("m", 3, "Midterm"))
    val folders = listOf("Fall", "Fall/Thermal")
    val lines = mapOf(
      "t" to listOf(typed("t", 0, "Thermal expansion table")),
      "m" to listOf(written("m", 2, "thermal conductivity", "thermal conductivity"), typed("m", 2, "unrelated")),
    )
    val groups = SearchResults.search("thermal", notebooks, folders, { lines.getValue(it.id) })
    assertEquals(listOf("t"), groups.notebooks.map { it.id })
    assertEquals(listOf("Fall/Thermal"), groups.folders.map { it.path })
    assertEquals(listOf("t" to false, "m" to true), groups.notes.map { it.notebook.id to it.line.handwritten })
  }

  // ---- group order, Enter, caps
  @Test
  fun enterOpensTheFirstNotebookThenTheFirstFolderThenTheFirstNote() {
    val notebook = nb("a", 1, "Alpha")
    val note = NoteMatch(notebook, typed("a", 0, "alpha"), 0..4)
    assertEquals(SearchTarget.Notebook(notebook), SearchGroups(listOf(notebook), listOf(FolderMatch("Alpha")), listOf(note)).first())
    assertEquals(SearchTarget.Folder("Alpha"), SearchGroups(emptyList(), listOf(FolderMatch("Alpha")), listOf(note)).first())
    assertEquals(SearchTarget.Note(note), SearchGroups(emptyList(), emptyList(), listOf(note)).first())
    assertNull(SearchGroups.NONE.first())
  }

  @Test
  fun aGroupShowsFiveUntilAskedForAll() {
    val seven = (1..7).toList()
    assertEquals(listOf(1, 2, 3, 4, 5), SearchGroups.visible(seven, expanded = false))
    assertEquals(seven, SearchGroups.visible(seven, expanded = true))
    assertEquals(listOf(1, 2, 3, 4, 5), SearchGroups.visible(listOf(1, 2, 3, 4, 5), expanded = false))
    assertEquals(emptyList<Int>(), SearchGroups.visible(emptyList<Int>(), expanded = false))
  }

  @Test
  fun capsOnlyCutWhatIsShownNotWhatIsCounted() {
    val notebooks = (1..8).map { nb("n$it", it.toLong(), "Fluids $it") }
    val groups = SearchResults.search("fluids", notebooks, emptyList(), { emptyList() })
    assertEquals(8, groups.notebooks.size)
    assertEquals(SearchGroups.CAP, SearchGroups.visible(groups.notebooks, expanded = false).size)
  }

  @Test
  fun aNewerSearchCancelsAnOlderOne() {
    var calls = 0
    val groups = SearchResults.search("a", listOf(nb("x", 1), nb("y", 2)), emptyList(), { calls++; emptyList() }, cancelled = { calls >= 1 })
    assertTrue(groups.isEmpty)
    assertEquals(1, calls)
  }

  // ---- snippets
  @Test
  fun aShortTextIsShownWhole() {
    assertEquals("short text" to (0..4), SearchResults.snippet("short text", 0..4))
  }

  @Test
  fun aLongTextIsCutAroundTheMatchWithEllipses() {
    val text = "a".repeat(100) + "NEEDLE" + "b".repeat(100)
    val (shown, range) = SearchResults.snippet(text, 100..105)
    assertTrue(shown.startsWith("…") && shown.endsWith("…"))
    assertEquals("NEEDLE", shown.substring(range!!.first, range.last + 1))
  }

  @Test
  fun aMatchNearTheStartKeepsTheStartAndOnlyCutsTheEnd() {
    val text = "needle " + "x".repeat(200)
    val (shown, range) = SearchResults.snippet(text, 0..5)
    assertTrue(!shown.startsWith("…") && shown.endsWith("…"))
    assertEquals(0..5, range)
  }

  @Test
  fun aLongTextWithoutAHighlightIsCutFromTheStart() {
    val (shown, range) = SearchResults.snippet("y".repeat(300), null)
    assertTrue(!shown.startsWith("…") && shown.endsWith("…"))
    assertNull(range)
  }
}
