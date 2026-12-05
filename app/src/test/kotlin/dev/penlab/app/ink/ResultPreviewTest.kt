package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultPreviewTest {

  private fun preview(source: List<String> = listOf("a")) = ResultPreview.begin(before = 4, after = 5, source = source)!!

  @Test
  fun aPreviewNeedsExactlyOnePlacementStep() {
    assertNotNull(ResultPreview.begin(4, 5, emptyList<String>()))
    assertNull(ResultPreview.begin(4, 4, emptyList<String>())) // nothing recorded
    assertNull(ResultPreview.begin(4, 6, emptyList<String>())) // more than the placement
  }

  @Test
  fun discardUndoesOnlyThePlacement() {
    assertEquals(1, preview().stepsToDiscard(5))
  }

  @Test
  fun discardAlsoUndoesTheUsersMovesOfTheResult() {
    val p = preview()
    p.resync(6) // a move
    p.resync(7) // a resize

    assertTrue(p.isIntact(7))
    assertEquals(3, p.stepsToDiscard(7))
  }

  @Test
  fun discardNeverUndoesWorkThatIsNotThePreview() {
    val p = preview()
    assertEquals(0, p.stepsToDiscard(6)) // a stroke was drawn after the placement
    assertEquals(0, p.stepsToDiscard(4)) // the placement was undone
    assertEquals(0, p.stepsToDiscard(3))
  }

  @Test
  fun aMoveFollowedByAForeignStepIsNoLongerIntact() {
    val p = preview()
    p.resync(6)
    assertFalse(p.isIntact(7))
    assertEquals(0, p.stepsToDiscard(7))
  }

  @Test
  fun replacingNeedsHandwritingToReplace() {
    val none = preview(source = emptyList())
    none.setReplaceSource(true)
    assertFalse(none.canReplace)
    assertFalse(none.replaceSource)

    val some = preview()
    assertTrue(some.canReplace)
    assertFalse(some.replaceSource) // off until asked for
    some.setReplaceSource(true)
    assertTrue(some.replaceSource)
  }

  @Test
  fun keepRemovesTheHandwritingOnlyWhenAskedAndIntact() {
    val p = preview()
    assertFalse(p.removeSourceOnKeep(5))
    p.setReplaceSource(true)
    assertTrue(p.removeSourceOnKeep(5))
    assertFalse(p.removeSourceOnKeep(6))
  }

  @Test
  fun marksOnASelectionAreNotAPreview() {
    assertTrue("nothing selected: a new thing to place", ResultPreview.landsAsPreview(wasEmpty = true, replacesSelection = false))
    assertTrue("a new version of the selection", ResultPreview.landsAsPreview(wasEmpty = false, replacesSelection = true))
    assertFalse("marks on the selection stay put and keep the selection", ResultPreview.landsAsPreview(wasEmpty = false, replacesSelection = false))
  }
}
