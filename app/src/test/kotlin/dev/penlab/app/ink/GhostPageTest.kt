package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ghost page's rules: where it is, when content makes it real, and what opening a notebook repairs. */
class GhostPageTest {
  // A4 portrait in page units: 2970 high, 120 gap.
  private val pageHeight = 2970f
  private val pitch = 2970f + 120f

  @Test
  fun theGhostSitsWherePageCountWouldStart() {
    val layout = PageLayout.a4(3)
    assertEquals(layout.top(3), GhostPage.top(3, layout.pitch), 0f)
    // Its top is one gap below the end of the real pages.
    assertEquals(layout.totalHeight + layout.gap, GhostPage.top(3, layout.pitch), 0f)
    assertEquals(GhostPage.top(3, pitch) + pageHeight, GhostPage.end(3, pitch, pageHeight), 0f)
  }

  @Test
  fun theGhostIsNotAPage() {
    // The layout every reader uses (counter, page grid, export, search, save, plugins) never includes it.
    val layout = PageLayout.a4(3)
    assertEquals(3, layout.count)
    assertEquals(3 * 2970f + 2 * 120f, layout.totalHeight, 0f)
    // A point on the ghost still maps to the last real page.
    assertEquals(2, layout.pageAt(GhostPage.top(3, layout.pitch) + 500f))
  }

  @Test
  fun contentOnTheLastPageOrItsGapDoesNotTurnTheGhostReal() {
    val lastTop = 2 * pitch
    assertFalse(GhostPage.turnsReal(3, pitch, lastTop + 100f))
    assertFalse(GhostPage.turnsReal(3, pitch, lastTop + pageHeight - 1f)) // the old "bottom fifth" rule no longer adds a page
    assertFalse(GhostPage.turnsReal(3, pitch, lastTop + pageHeight + 60f)) // the gap belongs to the page above
    assertEquals(3, GhostPage.countAfter(3, pitch, lastTop + pageHeight + 60f))
  }

  @Test
  fun contentWhoseMiddleIsOnTheGhostTurnsItReal() {
    val ghostTop = GhostPage.top(3, pitch)
    assertTrue(GhostPage.turnsReal(3, pitch, ghostTop))
    assertTrue(GhostPage.turnsReal(3, pitch, ghostTop + 1500f))
    assertEquals(4, GhostPage.countAfter(3, pitch, ghostTop + 1500f))
    // Only one page is added, however far down the middle is.
    assertEquals(4, GhostPage.countAfter(3, pitch, ghostTop + 10 * pitch))
  }

  @Test
  fun afterTurningRealTheNextGhostWaitsOnePageFurther() {
    val first = GhostPage.top(3, pitch) + 100f
    val count = GhostPage.countAfter(3, pitch, first)
    assertEquals(4, count)
    // The same spot is now on a real page; the new ghost starts one pitch lower.
    assertFalse(GhostPage.turnsReal(count, pitch, first))
    assertEquals(GhostPage.top(3, pitch) + pitch, GhostPage.top(count, pitch), 0f)
  }

  @Test
  fun aPdfNotebookGetsPlainPaperForTheNewPage() {
    assertEquals(listOf(0, 1, 2, -1), GhostPage.backgroundsAfter(listOf(0, 1, 2)))
    // A notebook without a PDF keeps no list at all.
    assertEquals(emptyList<Int>(), GhostPage.backgroundsAfter(emptyList()))
  }

  @Test
  fun liveInkOnTheGhostUsesTheGhostsPaperNotTheLastPage() {
    val ghostTop = GhostPage.top(3, pitch)
    assertEquals(3, GhostPage.pageForLiveInk(3, pitch, ghostTop + 10f, clampedPage = 2))
    assertEquals(2, GhostPage.pageForLiveInk(3, pitch, ghostTop - 10f, clampedPage = 2))
  }

  @Test
  fun openingRestoresThePageUnderInkSavedOnTheGhost() {
    val ghostTop = GhostPage.top(3, pitch)
    // The app stopped after saving the strokes but before saving the new count: the page comes back.
    assertEquals(4, GhostPage.repairedCount(3, pitch, sequenceOf(100f, ghostTop + 800f)))
    // The gap under the ghost still belongs to it.
    assertEquals(4, GhostPage.repairedCount(3, pitch, sequenceOf(ghostTop + pitch - 1f)))
    // Nothing on the ghost: unchanged.
    assertEquals(3, GhostPage.repairedCount(3, pitch, sequenceOf(100f, ghostTop - 1f)))
    assertEquals(3, GhostPage.repairedCount(3, pitch, emptySequence()))
    // A stray stroke far below never adds a run of empty pages.
    assertEquals(3, GhostPage.repairedCount(3, pitch, sequenceOf(ghostTop + 5 * pitch)))
  }

  // ---- Undo: the canvas records the new page and the content in one history group ----------------
  // (InkCanvasView.turnGhostRealFor records a PAGES state inside the group of the change that places
  // the content; this replays that sequence on the real StrokeHistory.)

  private class Notebook {
    var count = 3
    val history = StrokeHistory<String>().also { h ->
      h.stateHandler = { kind, state -> if (kind == HistoryStates.PAGES) count = state as Int }
    }

    fun write(stroke: String, centreY: Float) {
      history.grouped {
        if (GhostPage.turnsReal(count, pitch, centreY)) {
          val before = count
          count = GhostPage.countAfter(count, pitch, centreY)
          history.recordState(HistoryStates.PAGES, before, count)
        }
        history.add(stroke)
      }
    }

    private val pitch = 2970f + 120f
  }

  @Test
  fun theStrokeThatMadeThePageAndThePageAreOneUndoStep() {
    val nb = Notebook()
    nb.write("on page 3", 2 * pitch + 100f)
    nb.write("on the ghost", GhostPage.top(3, pitch) + 100f)
    assertEquals(4, nb.count)
    assertEquals(listOf("on page 3", "on the ghost"), nb.history.strokes)

    assertTrue(nb.history.undo())
    // Both gone in one step: the stroke and the page; the ghost is back where the page was.
    assertEquals(3, nb.count)
    assertEquals(listOf("on page 3"), nb.history.strokes)

    assertTrue(nb.history.redo())
    assertEquals(4, nb.count)
    assertEquals(listOf("on page 3", "on the ghost"), nb.history.strokes)
  }

  @Test
  fun aStrokeOnARealPageIsJustAStroke() {
    val nb = Notebook()
    nb.write("a", 100f)
    assertEquals(3, nb.count)
    nb.history.undo()
    assertEquals(3, nb.count)
    assertTrue(nb.history.strokes.isEmpty())
  }

  @Test
  fun erasingEverythingOnTheNewPageKeepsThePage() {
    val nb = Notebook()
    nb.write("on the ghost", GhostPage.top(3, pitch) + 100f)
    nb.history.removeAll { true }
    // Nothing deletes a page because it is empty again; only undoing the stroke that made it does.
    assertEquals(4, nb.count)
  }

  @Test
  fun theGroupedStepCanBeSavedSoUndoSurvivesClosing() {
    val nb = Notebook()
    nb.write("on the ghost", GhostPage.top(3, pitch) + 100f)
    val (undo, _) = nb.history.saveableSteps(100)
    assertEquals(1, undo.size)
    assertTrue(undo[0] is StrokeHistory.Edit.Group)
  }
}
