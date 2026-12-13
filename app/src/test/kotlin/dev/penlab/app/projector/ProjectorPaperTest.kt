package dev.penlab.app.projector

import dev.penlab.app.ink.InkColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProjectorPaperTest {
  private val black = 0xFF000000.toInt()
  private val blue = 0xFF1F4FD8.toInt()
  private val highlight = 0x66FFEB3B // translucent yellow

  // ---- projectorIsDark: the setting against the tablet's paper -----------------------------

  @Test
  fun sameAsTabletFollowsTheTablet() {
    assertEquals(true, projectorIsDark(ProjectorPaper.SAME, tabletDark = true))
    assertEquals(false, projectorIsDark(ProjectorPaper.SAME, tabletDark = false))
  }

  @Test
  fun lightIsLightWhateverTheTabletShows() {
    assertEquals(false, projectorIsDark(ProjectorPaper.LIGHT, tabletDark = true))
    assertEquals(false, projectorIsDark(ProjectorPaper.LIGHT, tabletDark = false))
  }

  @Test
  fun darkIsDarkWhateverTheTabletShows() {
    assertEquals(true, projectorIsDark(ProjectorPaper.DARK, tabletDark = true))
    assertEquals(true, projectorIsDark(ProjectorPaper.DARK, tabletDark = false))
  }

  // ---- projectorInkColor: stroke colours in each case --------------------------------------

  @Test
  fun darkTabletWithLightProjectorShowsTheStoredPaperColours() {
    val dark = projectorIsDark(ProjectorPaper.LIGHT, tabletDark = true)
    for (c in listOf(black, blue, highlight)) assertEquals(c, projectorInkColor(c, dark, onLightPage = false))
  }

  @Test
  fun lightTabletWithDarkProjectorShowsTheInvertedColours() {
    val dark = projectorIsDark(ProjectorPaper.DARK, tabletDark = false)
    assertEquals(0xFFFFFFFF.toInt(), projectorInkColor(black, dark, onLightPage = false))
    for (c in listOf(black, blue, highlight)) {
      assertEquals(InkColors.onScreen(c, true), projectorInkColor(c, dark, onLightPage = false))
    }
  }

  @Test
  fun sameAsTabletMatchesWhatTheTabletShows() {
    for (tabletDark in listOf(true, false)) {
      val dark = projectorIsDark(ProjectorPaper.SAME, tabletDark)
      for (c in listOf(black, blue, highlight)) {
        assertEquals(InkColors.onScreen(c, tabletDark), projectorInkColor(c, dark, onLightPage = false))
      }
    }
  }

  @Test
  fun inkOnAPdfPageKeepsItsTrueColourInEveryMode() {
    for (setting in ProjectorPaper.entries) {
      for (tabletDark in listOf(true, false)) {
        val dark = projectorIsDark(setting, tabletDark)
        for (c in listOf(black, blue, highlight)) assertEquals(c, projectorInkColor(c, dark, onLightPage = true))
      }
    }
  }

  @Test
  fun darkHighlightIsFainterThanTheLightOne() {
    val light = projectorInkColor(highlight, projectorDark = false, onLightPage = false)
    val dark = projectorInkColor(highlight, projectorDark = true, onLightPage = false)
    assertNotEquals(light, dark)
    assertEquals(true, (dark ushr 24) < (light ushr 24))
  }

  // ---- Paper colours the snapshot uses -------------------------------------------------------

  @Test
  fun paperAndDeskColoursFollowTheProjectorsChoice() {
    val light = projectorIsDark(ProjectorPaper.LIGHT, tabletDark = true)
    val dark = projectorIsDark(ProjectorPaper.DARK, tabletDark = false)
    assertEquals(InkColors.pageOnScreen(false), InkColors.pageOnScreen(light))
    assertEquals(InkColors.deskOnScreen(false), InkColors.deskOnScreen(light))
    assertEquals(InkColors.pageOnScreen(true), InkColors.pageOnScreen(dark))
    assertNotEquals(InkColors.pageOnScreen(light), InkColors.pageOnScreen(dark))
  }

  // ---- Storage -------------------------------------------------------------------------------

  @Test
  fun storedChoiceRoundTripsAndUnknownMeansSameAsTablet() {
    for (p in ProjectorPaper.entries) assertEquals(p, projectorPaperFromStorage(p.name))
    assertEquals(ProjectorPaper.SAME, projectorPaperFromStorage(null))
    assertEquals(ProjectorPaper.SAME, projectorPaperFromStorage("Sepia"))
    assertEquals(ProjectorPaper.SAME, DEFAULT_PROJECTOR_PAPER)
  }
}
