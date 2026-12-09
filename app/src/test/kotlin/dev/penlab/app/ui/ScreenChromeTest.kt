package dev.penlab.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenChromeTest {
  @Test
  fun normalScreenShowsEverything() {
    val c = ScreenChrome()
    assertTrue(c.topBar && c.toolbar && c.messages && c.selectionUi)
    assertFalse(c.presentButtons || c.leaveFullScreenButton || c.systemBarsHidden || c.keepScreenOn)
  }

  @Test
  fun fullScreenHidesOnlyTheTopBar() {
    val c = ScreenChrome(fullScreen = true)
    assertFalse(c.topBar)
    assertTrue(c.toolbar && c.messages && c.selectionUi)
    assertTrue(c.leaveFullScreenButton && c.systemBarsHidden)
    assertFalse(c.keepScreenOn)
  }

  @Test
  fun presentShowsOnlyPageAndInk() {
    val c = ScreenChrome(present = true)
    assertFalse(c.topBar || c.toolbar || c.messages)
    assertTrue(c.selectionUi) // the lasso works in Present (its box and buttons show on the tablet)
    assertTrue(c.presentButtons && c.keepScreenOn && c.systemBarsHidden && c.backLeavesPresent)
    assertFalse(c.leaveFullScreenButton) // present has its own corner buttons
  }

  @Test
  fun presentWithFullScreenStillHidesTopBar() {
    val c = ScreenChrome(fullScreen = true, present = true)
    assertFalse(c.topBar)
    assertFalse(c.leaveFullScreenButton)
  }

  @Test
  fun peekBringsBackOnlyTheToolbar() {
    val c = ScreenChrome(present = true, toolsPeeking = true)
    assertTrue(c.toolbar && c.selectionUi)
    assertFalse(c.topBar || c.messages)
  }

  @Test
  fun peekFlagMeansNothingOutsidePresent() {
    assertTrue(ScreenChrome(toolsPeeking = true).toolbar)
    assertFalse(ScreenChrome(toolsPeeking = true).presentButtons)
  }

  @Test
  fun dockedWheelHidesOnlyTheSystemBars() {
    val c = ScreenChrome(wheelDocked = true)
    assertTrue(c.systemBarsHidden)
    assertTrue(c.topBar && c.toolbar && c.messages && c.selectionUi)
    assertFalse(c.leaveFullScreenButton || c.keepScreenOn)
  }

  @Test
  fun leavingTheWheelBringsTheBarsBackUnlessFullScreenHoldsThem() {
    assertFalse(ScreenChrome(wheelDocked = false).systemBarsHidden)
    assertTrue(ScreenChrome(wheelDocked = false, fullScreen = true).systemBarsHidden)
    assertTrue(ScreenChrome(wheelDocked = true, fullScreen = true).systemBarsHidden)
  }

  @Test
  fun wheelWithTheToolbarHiddenInPresentDoesNotChangeTheBars() {
    // Present hides the bars itself; the wheel flag adds nothing and removes nothing.
    assertTrue(ScreenChrome(present = true, wheelDocked = true).systemBarsHidden)
  }

  @Test
  fun topRowChromePillsStayUnshiftedWhenSidePillDocked() {
    val base = 12f
    for (side in DockSide.entries) {
      assertEquals(base, topChromeHorizontalPaddingDp(base, side), 0f)
    }
  }

  @Test
  fun presentCornerPillAddsExtraClearanceOnlyWhenPeekingToolbar() {
    assertEquals(16f to 16f, presentCornerPillMarginsDp(16f, toolsPeeking = false, side = DockSide.RIGHT, 70f, 60f))
    assertEquals(86f to 16f, presentCornerPillMarginsDp(16f, toolsPeeking = true, side = DockSide.RIGHT, 70f, 60f))
    assertEquals(16f to 76f, presentCornerPillMarginsDp(16f, toolsPeeking = true, side = DockSide.BOTTOM, 70f, 60f))
    assertEquals(16f to 76f, presentCornerPillMarginsDp(16f, toolsPeeking = true, side = DockSide.BOTTOM_RIGHT, 70f, 60f))
  }

  @Test
  fun topRowLeftOccupiedIncludesMediaPillWhenVisibleOnTopBar() {
    assertEquals(200f, topRowLeftOccupiedDp(200f, mediaPillVisibleOnTopBar = false, mediaPillWidthDp = 120f, gapDp = 8f), 0f)
    assertEquals(328f, topRowLeftOccupiedDp(200f, mediaPillVisibleOnTopBar = true, mediaPillWidthDp = 120f, gapDp = 8f), 0f)
  }

  @Test
  fun fileOptionsPopoverAnchorsUnderOverflowButton() {
    assertEquals(260, dev.penlab.app.fileOptionsPopoverOffsetPx(pillWidthPx = 356, popoverWidthPx = 568, buttonWidthPx = 96))
    assertEquals(100, dev.penlab.app.fileOptionsPopoverOffsetPx(pillWidthPx = 668, popoverWidthPx = 568, buttonWidthPx = 96))
  }

  @Test
  fun fileOptionsPopoverStaysOnScreen() {
    // Phone: the shift under the overflow button would push the popover past the right edge.
    assertEquals(40, dev.penlab.app.fileOptionsPopoverOffsetPx(pillWidthPx = 500, popoverWidthPx = 852, buttonWidthPx = 144, maxOffsetPx = 40))
    assertEquals(0, dev.penlab.app.fileOptionsPopoverOffsetPx(pillWidthPx = 500, popoverWidthPx = 852, buttonWidthPx = 144, maxOffsetPx = -10))
  }

  @Test
  fun topChromeFitByWindowWidth() {
    assertEquals(TopChromeFit.FULL, topChromeFit(600f)) // the smallest tablet keeps the full bar
    assertEquals(TopChromeFit.FULL, topChromeFit(1280f))
    assertEquals(TopChromeFit.COMPACT, topChromeFit(412f))
    assertEquals(TopChromeFit.COMPACT, topChromeFit(380f))
    assertEquals(TopChromeFit.NARROW, topChromeFit(360f))
    assertEquals(TopChromeFit.NARROW, topChromeFit(320f))
  }

  @Test
  fun fileTitleGetsWhatTheRightIslandLeaves() {
    // Tablet: the design's 160 dp cap.
    assertEquals(160f, fileTitleMaxWidthDp(rowWidthDp = 1256f, rightIslandDp = 335f, besideDp = 0f, gapDp = 8f), 0f)
    // 412 dp phone (row 388 dp), compact right island 194 dp: 82 dp of title.
    assertEquals(82f, fileTitleMaxWidthDp(rowWidthDp = 388f, rightIslandDp = 194f, besideDp = 0f, gapDp = 8f), 0f)
    // A recording pill beside the file island takes its share.
    assertEquals(0f, fileTitleMaxWidthDp(rowWidthDp = 388f, rightIslandDp = 194f, besideDp = 120f, gapDp = 8f), 0f)
    // Never negative.
    assertEquals(0f, fileTitleMaxWidthDp(rowWidthDp = 100f, rightIslandDp = 194f, besideDp = 0f, gapDp = 8f), 0f)
  }
}
