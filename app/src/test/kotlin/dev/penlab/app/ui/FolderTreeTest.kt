package dev.penlab.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FolderTreeTest {
  private fun tree(folders: List<String>, current: String = "", moving: String? = null, pending: String? = null) =
    folderTree(folders, current, moving, pending, Locale.ENGLISH)

  @Test
  fun topLevelComesFirstThenEachFolderFollowedByItsSubfolders() {
    val rows = tree(listOf("Physics", "Math/Lectures", "Math", "Art", "Math/Exams"))
    assertEquals(listOf("", "Art", "Math", "Math/Exams", "Math/Lectures", "Physics"), rows.map { it.path })
    assertEquals(listOf(0, 0, 0, 1, 1, 0), rows.map { it.depth })
    assertEquals(LIBRARY_ROOT_LABEL, rows.first().name)
    assertEquals("Lectures", rows[4].name)
  }

  @Test
  fun missingParentsAreAdded() {
    val rows = tree(listOf("Spring 2026/Mechanics/Labs"))
    assertEquals(listOf("", "Spring 2026", "Spring 2026/Mechanics", "Spring 2026/Mechanics/Labs"), rows.map { it.path })
    assertEquals(listOf(0, 0, 1, 2), rows.map { it.depth })
  }

  @Test
  fun siblingsUseTheLibrarysNaturalOrder() {
    val rows = tree(listOf("Week 10", "week 2", "Week 1"))
    assertEquals(listOf("Week 1", "week 2", "Week 10"), rows.drop(1).map { it.name })
  }

  @Test
  fun theCurrentPlaceIsMarkedAndOnlyThatOne() {
    val rows = tree(listOf("Math", "Math/Exams"), current = "Math/Exams")
    assertEquals(listOf("Math/Exams"), rows.filter { it.isCurrent }.map { it.path })
    assertTrue(tree(listOf("Math")).first().isCurrent)
  }

  @Test
  fun aMovedFolderLeavesOutItselfAndEverythingInsideButNotLookalikes() {
    val rows = tree(listOf("Math", "Math/Exams", "Math/Exams/2025", "Maths", "Physics"), current = "", moving = "Math")
    assertEquals(listOf("", "Maths", "Physics"), rows.map { it.path })
  }

  @Test
  fun aMovedSubfolderStillOffersItsParentAsTheCurrentPlace() {
    val rows = tree(listOf("Math", "Math/Exams"), current = "Math", moving = "Math/Exams")
    assertEquals(listOf("", "Math"), rows.map { it.path })
    assertTrue(rows.single { it.path == "Math" }.isCurrent)
  }

  @Test
  fun aPendingNewFolderAppearsInItsPlace() {
    val rows = tree(listOf("Math"), pending = "Math/New one")
    assertEquals(listOf("", "Math", "Math/New one"), rows.map { it.path })
    assertEquals(1, rows.last().depth)
  }

  @Test
  fun messyPathsAreCleanedAndNotDuplicated() {
    val rows = tree(listOf(" Math / Exams ", "Math", "", "/"))
    assertEquals(listOf("", "Math", "Math/Exams"), rows.map { it.path })
  }

  @Test
  fun newFolderNamesAreCheckedAndPlacedInTheChosenParent() {
    assertEquals("Math/Exams", newFolderPath("Math", "  Exams "))
    assertEquals("Exams", newFolderPath("", "Exams"))
    assertNull(newFolderPath("Math", "   "))
    assertNull(newFolderPath("Math", "a/b"))
    assertNotNull(newFolderNameProblem(""))
    assertNotNull(newFolderNameProblem("x/y"))
    assertNull(newFolderNameProblem("Exams"))
  }

  @Test
  fun insideMeansTheFolderOrBelowIt() {
    assertTrue(isSameOrInside("Math", "Math"))
    assertTrue(isSameOrInside("Math/Exams", "Math"))
    assertFalse(isSameOrInside("Maths", "Math"))
    assertFalse(isSameOrInside("Mat", "Math"))
  }
}
