package dev.penlab.app.ui

import dev.penlab.app.ink.InkTool
import dev.penlab.app.ink.InkTools
import dev.penlab.app.ink.LineType
import dev.penlab.app.ink.PenStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PenRingChoicesTest {
  // Slots 0..3 are pens, 4 the eraser, 5 the lasso, 6 the fill, 7 the highlighter, 8 the text box (the toolbar's defaults).
  private val tools = InkTools.defaults
  private val highlighter = tools.indexOfFirst { it.kind == InkTool.Kind.HIGHLIGHTER }

  @Test
  fun onlyPensAndHighlightersGetRings() {
    assertTrue(PenRingChoices.supports(tools[0]))
    assertTrue(PenRingChoices.supports(tools[highlighter]))
    for (kind in listOf(InkTool.Kind.ERASER, InkTool.Kind.LASSO, InkTool.Kind.TEXT, InkTool.Kind.FILL)) {
      assertFalse(PenRingChoices.supports(tools.first { it.kind == kind }))
    }
    assertFalse(PenRingChoices.supports(null))
  }

  // ---- What the rings hold ----

  @Test
  fun sizesAreSortedDistinctAndInsideTheRange() {
    for (kind in listOf(InkTool.Kind.PEN, InkTool.Kind.HIGHLIGHTER)) {
      val range = InkTools.sizeRange(kind)
      val sizes = PenRingChoices.sizes(kind, InkTools.sizesFor(kind), InkTools.sizesFor(kind)[1])
      assertEquals(sizes.sorted(), sizes)
      assertTrue(sizes.size >= 6)
      assertTrue(sizes.all { it in range })
      for (i in 1 until sizes.size) assertTrue(sizes[i] - sizes[i - 1] >= 0.05f)
    }
  }

  @Test
  fun favouritesAndTheCurrentSizeAlwaysHaveAPlace() {
    val sizes = PenRingChoices.sizes(InkTool.Kind.PEN, listOf(1.23f, 5.5f), 3.14f)
    assertTrue(1.23f in sizes)
    assertTrue(5.5f in sizes)
    assertTrue(3.14f in sizes)
  }

  @Test
  fun aFavouriteBeatsTheLadderStepItMergesWith() {
    val sizes = PenRingChoices.sizes(InkTool.Kind.PEN, listOf(2.21f), 2.21f)
    assertTrue(2.21f in sizes)
    assertFalse(2.2f in sizes)
  }

  @Test
  fun penColoursAreThePaletteThenRecentsThenACustomCurrent() {
    val recents = listOf(0xFF123456.toInt(), InkTools.penColors[0].paperColor)
    val colours = PenRingChoices.colours(InkTool.Kind.PEN, recents, 0xFF654321.toInt())
    assertEquals(InkTools.penColors.map { it.paperColor }, colours.take(InkTools.penColors.size).map { it.paperColor })
    assertEquals(0xFF123456.toInt(), colours[InkTools.penColors.size].paperColor) // recent already in the palette is not repeated
    assertEquals("Custom colour", colours.last().name)
    assertEquals(colours.size, colours.map { it.paperColor }.distinct().size)
  }

  @Test
  fun highlighterColoursAreTranslucentPaletteWithoutRecents() {
    val colours = PenRingChoices.colours(InkTool.Kind.HIGHLIGHTER, listOf(0xFF123456.toInt()), InkTools.highlighterColors[1].paperColor)
    assertEquals(InkTools.highlighterColors.map { it.paperColor }, colours.map { it.paperColor })
  }

  @Test
  fun penRingHasTheThreeNibsAndTheHighlighterWhenThereIsOne() {
    assertEquals(listOf(PenPick.BALLPOINT, PenPick.PRESSURE, PenPick.FOUNTAIN, PenPick.HIGHLIGHTER), PenRingChoices.pens(true))
    assertEquals(listOf(PenPick.BALLPOINT, PenPick.PRESSURE, PenPick.FOUNTAIN), PenRingChoices.pens(false))
  }

  @Test
  fun lineRingHasEveryPatternAndOnlyPensUseIt() {
    assertEquals(LineType.entries, PenRingChoices.lines)
    assertTrue(PenRingChoices.lineEnabled(tools[0]))
    assertFalse(PenRingChoices.lineEnabled(tools[highlighter]))
  }

  @Test
  fun penPickReflectsStyleOrHighlighter() {
    assertEquals(PenPick.FOUNTAIN, PenRingChoices.penPickOf(tools[0].copy(style = PenStyle.FOUNTAIN)))
    assertEquals(PenPick.HIGHLIGHTER, PenRingChoices.penPickOf(tools[highlighter]))
  }

  // ---- What a pick does to the toolbar ----

  @Test
  fun sizeColourAndLineEditTheOpenPen() {
    val size = PenRingChoices.resolve(tools, 1, 1, RingChoice.Size(2.8f))!!
    assertEquals(1, size.index)
    assertEquals(2.8f, size.tool.sizeDp, 0.001f)
    val colour = PenRingChoices.resolve(tools, 1, 1, RingChoice.Colour(0xFFABCDEF.toInt()))!!
    assertEquals(0xFFABCDEF.toInt(), colour.tool.paperColor)
    val line = PenRingChoices.resolve(tools, 1, 1, RingChoice.Line(LineType.DASHED))!!
    assertEquals(LineType.DASHED, line.tool.line)
  }

  @Test
  fun aNibRestylesThePenThatIsOpen() {
    val edit = PenRingChoices.resolve(tools, 2, 2, RingChoice.Pen(PenPick.FOUNTAIN))!!
    assertEquals(2, edit.index)
    assertEquals(PenStyle.FOUNTAIN, edit.tool.style)
    assertEquals(tools[2].paperColor, edit.tool.paperColor)
  }

  @Test
  fun pickingTheNibAlreadyInUseChangesNothing() {
    assertNull(PenRingChoices.resolve(tools, 0, 0, RingChoice.Pen(tools[0].style.let { s -> PenPick.entries.first { it.style == s } })))
  }

  @Test
  fun theHighlighterEntrySelectsTheHighlighterToolAsItIs() {
    val edit = PenRingChoices.resolve(tools, 1, 1, RingChoice.Pen(PenPick.HIGHLIGHTER))!!
    assertEquals(highlighter, edit.index)
    assertEquals(tools[highlighter], edit.tool)
  }

  @Test
  fun theHighlighterEntryDoesNothingWhileItIsOpenOrMissing() {
    assertNull(PenRingChoices.resolve(tools, highlighter, 1, RingChoice.Pen(PenPick.HIGHLIGHTER)))
    val noHighlighter = tools.filter { it.kind != InkTool.Kind.HIGHLIGHTER }
    assertNull(PenRingChoices.resolve(noHighlighter, 0, 0, RingChoice.Pen(PenPick.HIGHLIGHTER)))
  }

  @Test
  fun aNibFromTheHighlighterGoesBackToTheLastPenAndRestylesIt() {
    val edit = PenRingChoices.resolve(tools, highlighter, 2, RingChoice.Pen(PenPick.BALLPOINT))!!
    assertEquals(2, edit.index)
    assertEquals(PenStyle.BALLPOINT, edit.tool.style)
    assertEquals(tools[2].paperColor, edit.tool.paperColor) // the pen's own colour and size come back
    assertEquals(tools[2].sizeDp, edit.tool.sizeDp, 0f)
  }

  @Test
  fun aStaleLastPenFallsBackToTheFirstPen() {
    assertEquals(0, PenRingChoices.penTarget(tools, 99))
    assertEquals(0, PenRingChoices.penTarget(tools, highlighter)) // the remembered slot is no longer a pen
    assertEquals(3, PenRingChoices.penTarget(tools, 3))
    assertNull(PenRingChoices.penTarget(tools.filter { it.kind != InkTool.Kind.PEN }, 0))
  }

  @Test
  fun lineIsRefusedForTheHighlighter() {
    assertNull(PenRingChoices.resolve(tools, highlighter, 0, RingChoice.Line(LineType.DOTTED)))
  }

  @Test
  fun sizeAndColourOnTheHighlighterEditTheHighlighter() {
    val edit = PenRingChoices.resolve(tools, highlighter, 0, RingChoice.Colour(InkTools.highlighterColors[2].paperColor))!!
    assertEquals(highlighter, edit.index)
    assertNotNull(edit.tool)
    assertEquals(InkTool.Kind.HIGHLIGHTER, edit.tool.kind)
  }

  @Test
  fun descriptionsNameWhatTheyChoose() {
    assertEquals("Pen Fountain", PenRingChoices.describePen(PenPick.FOUNTAIN))
    assertEquals("Line Dashed", PenRingChoices.describeLine(LineType.DASHED))
    assertEquals("Colour Blue", PenRingChoices.describeColour(InkTools.penColors[2]))
    assertEquals("Custom colour", PenRingChoices.describeColour(dev.penlab.app.ink.NamedColor("Custom colour", 0)))
    assertEquals("Size 0.50 mm", PenRingChoices.describeSize(InkTool.Kind.PEN, 2f, 0.25f))
  }
}
