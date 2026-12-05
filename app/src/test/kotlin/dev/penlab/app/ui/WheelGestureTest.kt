package dev.penlab.app.ui

import androidx.compose.ui.geometry.Offset
import dev.penlab.app.ink.InkTool
import dev.penlab.app.ui.WheelGesture.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelGestureTest {
  private val pen = DockItem.Tool(0)
  private val other = DockItem.Tool(1)

  // ---- What letting go does ----

  @Test
  fun letGoOverNothingDoesNothing() {
    assertEquals(Release.NONE, WheelGesture.release(null, 0, targetHasOptions = false, dwelled = false))
    assertEquals(Release.NONE, WheelGesture.release(null, 0, targetHasOptions = false, dwelled = true))
  }

  @Test
  fun letGoOverAnotherToolPicksItOnceAndOverTheSelectedOneAlsoPicksOnce() {
    // The selected tool: the one call is the "again" that opens its options.
    assertEquals(Release.PICK, WheelGesture.release(pen, 0, targetHasOptions = true, dwelled = false))
    assertEquals(Release.PICK, WheelGesture.release(other, 0, targetHasOptions = true, dwelled = false))
  }

  @Test
  fun restingOnAnUnselectedToolSelectsItAndOpensItsOptionsInOneGesture() {
    assertEquals(Release.PICK_THEN_OPTIONS, WheelGesture.release(other, 0, targetHasOptions = true, dwelled = true))
  }

  @Test
  fun restingOnTheSelectedToolStillPicksOnlyOnceSoTheOptionsDoNotToggleShut() {
    assertEquals(Release.PICK, WheelGesture.release(pen, 0, targetHasOptions = true, dwelled = true))
  }

  @Test
  fun restingOnAToolWithoutOptionsOrOnAnActionOnlyPicksOnce() {
    assertEquals(Release.PICK, WheelGesture.release(other, 0, targetHasOptions = false, dwelled = true)) // lasso
    for (action in listOf(DockItem.Paper, DockItem.Instruments, DockItem.More, DockItem.Layers, DockItem.Clear, DockItem.Undo, DockItem.Redo)) {
      assertEquals(Release.PICK, WheelGesture.release(action, 0, targetHasOptions = false, dwelled = true))
    }
  }

  @Test
  fun theLassoHasNoOptionsAndEveryOtherToolHas() {
    assertFalse(WheelGesture.hasOptions(null))
    assertFalse(WheelGesture.hasOptions(InkTool(InkTool.Kind.LASSO, 0xFF000000.toInt(), 0f)))
    assertTrue(WheelGesture.hasOptions(InkTool(InkTool.Kind.PEN, 0xFF000000.toInt(), 2f)))
    assertTrue(WheelGesture.hasOptions(InkTool(InkTool.Kind.HIGHLIGHTER, 0xFFFFEB3B.toInt(), 12f)))
  }

  // ---- The cue on the cell ----

  @Test
  fun theCueShowsOnTheSelectedToolAtOnceAndOnAnotherToolOnlyOnceRestedOn() {
    assertTrue(WheelGesture.opensOptions(pen, 0, targetHasOptions = true, dwelled = false))
    assertFalse(WheelGesture.opensOptions(other, 0, targetHasOptions = true, dwelled = false))
    assertTrue(WheelGesture.opensOptions(other, 0, targetHasOptions = true, dwelled = true))
  }

  @Test
  fun noCueWithoutATargetOnAnActionOrOnAToolWithoutOptions() {
    assertFalse(WheelGesture.opensOptions(null, 0, targetHasOptions = false, dwelled = true))
    assertFalse(WheelGesture.opensOptions(DockItem.Paper, 0, targetHasOptions = false, dwelled = true))
    assertFalse(WheelGesture.opensOptions(pen, 0, targetHasOptions = false, dwelled = false)) // selected lasso
  }

  @Test
  fun theCueAndTheReleaseAgreeForEveryCombination() {
    val targets = listOf(null, pen, other, DockItem.Paper, DockItem.Undo)
    for (t in targets) for (sel in 0..1) for (opt in listOf(false, true)) for (d in listOf(false, true)) {
      val r = WheelGesture.release(t, sel, opt, d)
      val cue = WheelGesture.opensOptions(t, sel, opt, d)
      // A cue means a tool is picked; a double pick always has the cue.
      if (cue) assertTrue(r != Release.NONE)
      if (r == Release.PICK_THEN_OPTIONS) assertTrue(cue)
    }
  }

  @Test
  fun onlyUndoAndRedoKeepTheWheelOpen() {
    assertFalse(WheelGesture.closesWheel(DockItem.Undo))
    assertFalse(WheelGesture.closesWheel(DockItem.Redo))
    for (item in listOf(pen, DockItem.Paper, DockItem.Instruments, DockItem.More, DockItem.Layers, DockItem.Clear)) {
      assertTrue(WheelGesture.closesWheel(item))
    }
  }

  // ---- The pause ----

  @Test
  fun aCellPointedAtWithoutABreakDwellsAfterTheLimit() {
    val d = WheelGesture.Dwell(dwellMs = 400)
    assertFalse(d.update(3, 1000))
    assertFalse(d.update(3, 1399))
    assertTrue(d.update(3, 1400))
    assertTrue(d.update(3, 2000))
  }

  @Test
  fun movingToAnotherCellOrOffEveryCellRestartsTheTimer() {
    val d = WheelGesture.Dwell(dwellMs = 400)
    d.update(3, 0)
    assertTrue(d.update(3, 500))
    assertFalse(d.update(4, 510)) // new cell: starts again
    assertFalse(d.update(4, 900))
    assertTrue(d.update(4, 910))
    assertFalse(d.update(null, 920)) // nothing pointed at never dwells
    assertFalse(d.update(null, 5000))
    assertFalse(d.update(4, 5010)) // back on a cell: a fresh start, not the old one
  }

  @Test
  fun theDefaultPauseIsAboutAThirdToHalfASecond() {
    assertTrue(WheelGesture.DWELL_MS in 300L..600L)
  }

  // ---- Flick or swipe ----

  private val penA = DockItem.Tool(0)
  private val penB = DockItem.Tool(1)
  private val eraser = DockItem.Tool(5)
  private val fast = WheelGesture.FLICK_SPEED_DP_PER_S * 1.5f
  private val slow = WheelGesture.FLICK_SPEED_DP_PER_S * 0.3f
  private val longRest = WheelGesture.OUTER_REST_MS + 50
  private val shortRest = 30L

  @Test
  fun aFastFlickThatOvershootsIntoTheToolsPicksThePenItWasAimedAt() {
    assertEquals(penA, WheelGesture.releasePick(eraser, penA, onHub = false, outwardSpeedDpPerS = fast, outerRestMs = shortRest))
  }

  @Test
  fun aFlickThatFliesPastTheWheelStillPicksThePen() {
    assertEquals(penA, WheelGesture.releasePick(null, penA, onHub = false, outwardSpeedDpPerS = fast, outerRestMs = 0))
  }

  @Test
  fun aSlowSlideToAToolPicksTheTool() {
    assertEquals(eraser, WheelGesture.releasePick(eraser, penA, onHub = false, outwardSpeedDpPerS = slow, outerRestMs = longRest))
    assertEquals(eraser, WheelGesture.releasePick(eraser, penA, onHub = false, outwardSpeedDpPerS = slow, outerRestMs = shortRest))
  }

  @Test
  fun aSlowReleaseOverAPenPicksThatPenEvenIfThePathStartedTowardsAnother() {
    assertEquals(penB, WheelGesture.releasePick(penB, penA, onHub = false, outwardSpeedDpPerS = slow, outerRestMs = 0))
  }

  @Test
  fun restingInTheToolBandThenReleasingFastStillPicksTheTool() {
    assertEquals(eraser, WheelGesture.releasePick(eraser, penA, onHub = false, outwardSpeedDpPerS = fast, outerRestMs = longRest))
  }

  @Test
  fun aFlickWithNoPenInThatDirectionStillReachesTheToolItWasAimedAt() {
    assertEquals(eraser, WheelGesture.releasePick(eraser, null, onHub = false, outwardSpeedDpPerS = fast, outerRestMs = shortRest))
    assertEquals(null, WheelGesture.releasePick(null, null, onHub = false, outwardSpeedDpPerS = fast, outerRestMs = 0))
  }

  @Test
  fun releasingOnTheHubCancelsWhateverTheSpeed() {
    assertEquals(null, WheelGesture.releasePick(null, penA, onHub = true, outwardSpeedDpPerS = fast, outerRestMs = 0))
    assertEquals(null, WheelGesture.releasePick(eraser, penA, onHub = true, outwardSpeedDpPerS = slow, outerRestMs = 0))
  }

  @Test
  fun undoAndRedoAreOrdinaryCellsForFlicksAndSwipes() {
    assertEquals(DockItem.Undo, WheelGesture.releasePick(DockItem.Undo, penA, onHub = false, outwardSpeedDpPerS = slow, outerRestMs = 0))
    assertEquals(penA, WheelGesture.releasePick(DockItem.Redo, penA, onHub = false, outwardSpeedDpPerS = fast, outerRestMs = shortRest))
    assertFalse(WheelGesture.closesWheel(DockItem.Undo))
  }

  @Test
  fun theFlickLineIsExactlyTheThresholdAndTheRestLimitCountsAsRested() {
    assertTrue(WheelGesture.isFlick(WheelGesture.FLICK_SPEED_DP_PER_S, 0))
    assertFalse(WheelGesture.isFlick(WheelGesture.FLICK_SPEED_DP_PER_S - 1f, 0))
    assertFalse(WheelGesture.isFlick(fast, WheelGesture.OUTER_REST_MS))
    assertTrue(WheelGesture.isFlick(fast, WheelGesture.OUTER_REST_MS - 1))
  }

  @Test
  fun onlyTheSpeedAwayFromTheHubCounts() {
    // Finger to the right of the hub: moving right is outward, left is back to the hub, up is along the arc.
    assertEquals(3000f, WheelGesture.outwardSpeed(3000f, 0f, 200f, 0f), 0.01f)
    assertEquals(0f, WheelGesture.outwardSpeed(-3000f, 0f, 200f, 0f), 0.01f)
    assertEquals(0f, WheelGesture.outwardSpeed(0f, -3000f, 200f, 0f), 0.01f)
    assertEquals(0f, WheelGesture.outwardSpeed(3000f, 0f, 0f, 0f), 0.01f)
    assertEquals(3000f * 0.70710678f * 2, WheelGesture.outwardSpeed(3000f, 3000f, 100f, 100f), 0.5f)
  }

  // Hub bottom-left of a screen (y grows downwards); pens at 0, 56 and 112 degrees on a 140 px ring.
  private val hub = Offset(150f, 1450f)
  private fun spot(deg: Double, r: Float = 140f) =
    Offset(hub.x + r * Math.cos(Math.toRadians(deg)).toFloat(), hub.y - r * Math.sin(Math.toRadians(deg)).toFloat())
  private val pens = mapOf(0 to spot(0.0), 1 to spot(56.0), 2 to spot(112.0))
  private val tools = mapOf(5 to spot(30.0, 270f), 6 to spot(80.0, 270f))
  private val all = pens + tools
  private val penKeys = pens.keys
  private val tolerance = 56f * WheelGesture.FLICK_ANGLE_TOLERANCE_STEPS

  @Test
  fun theDirectionOfTheFlickFindsTheNearestPenByAngleWhateverTheDistance() {
    assertEquals(1, WheelGesture.nearestByAngle(all, penKeys, hub, spot(60.0, 150f), tolerance))
    assertEquals(1, WheelGesture.nearestByAngle(all, penKeys, hub, spot(50.0, 600f), tolerance))
    assertEquals(0, WheelGesture.nearestByAngle(all, penKeys, hub, spot(-5.0, 300f), tolerance))
  }

  @Test
  fun aFlickIntoTheGapBetweenPensChoosesTheNearerPen() {
    assertEquals(0, WheelGesture.nearestByAngle(all, penKeys, hub, spot(25.0), tolerance)) // 25 from pen 0, 31 from pen 1
    assertEquals(1, WheelGesture.nearestByAngle(all, penKeys, hub, spot(31.0), tolerance))
  }

  @Test
  fun aFlickFarBeyondTheLastPenChoosesNone() {
    assertEquals(null, WheelGesture.nearestByAngle(all, penKeys, hub, spot(112.0 + 50.0), tolerance))
    assertEquals(null, WheelGesture.nearestByAngle(all, penKeys, hub, spot(-60.0), tolerance))
    assertEquals(null, WheelGesture.nearestByAngle(all, emptySet(), hub, spot(10.0), tolerance))
    assertEquals(null, WheelGesture.nearestByAngle(all, penKeys, hub, hub, tolerance))
  }

  @Test
  fun toolsAreNeverAFlickTargetEvenWhenTheyLieExactlyInThatDirection() {
    assertEquals(0, WheelGesture.nearestByAngle(all, penKeys, hub, spot(30.0 - 2.0, 270f), tolerance)) // pen 0 (28) vs tool 5 (2)
    assertEquals(1, WheelGesture.nearestByAngle(all, penKeys, hub, spot(80.0, 270f), tolerance)) // not tool 6
  }

  @Test
  fun theFlickThresholdsAreSensible() {
    assertTrue(WheelGesture.FLICK_SPEED_DP_PER_S in 1000f..1600f)
    assertTrue(WheelGesture.OUTER_REST_MS in 100L..200L)
    assertTrue(WheelGesture.FLICK_ANGLE_TOLERANCE_STEPS in 0.5f..0.75f)
  }

  // ---- A flick as the tablet sees it (layout read off a Tab S9 screenshot, 2.125 px per dp) ----

  private val tabHub = Offset(154f, 1444f)
  private val tabDensity = 2.125f
  private val tabPens = mapOf(0 to Offset(62f, 1336f), 1 to Offset(194f, 1310f), 2 to Offset(288f, 1402f), 3 to Offset(260f, 1534f))
  private val tabTools = mapOf(10 to Offset(70f, 1190f), 11 to Offset(216f, 1184f), 12 to Offset(344f, 1254f), 13 to Offset(414f, 1384f), 14 to Offset(410f, 1532f))
  private val tabTargets = tabPens + tabTools
  private val tabTolerance = 56f * WheelGesture.FLICK_ANGLE_TOLERANCE_STEPS

  /** A straight line from the hub to [end] sampled [n] times over [ms], like `adb shell input swipe`; returns what the loop would see at the lift. */
  private fun flick(end: Offset, ms: Int, n: Int, seedWithDownAndFirstMove: Boolean = true): Triple<Float, Offset, Offset> {
    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
    var aim: Offset? = null
    var at = tabHub
    val from = if (seedWithDownAndFirstMove) 0 else n // unseeded: only the lift is seen
    for (i in 0..n) {
      val f = i / n.toFloat()
      at = tabHub + (end - tabHub) * f
      if (i >= from) tracker.addPosition((ms * f).toLong(), at)
      if (aim == null && (at - tabHub).getDistance() >= 117f) aim = at // the dead zone (55 dp)
    }
    val v = tracker.calculateVelocity()
    val speed = WheelGesture.outwardSpeed(v.x, v.y, at.x - tabHub.x, at.y - tabHub.y) / tabDensity
    return Triple(speed, aim!!, at)
  }

  private val tabItems = (tabPens + tabTools).keys.associateWith { DockItem.Tool(it) }

  @Test
  fun aStraightFastFlickThroughTheLightGreenPenIntoTheRulerPicksTheLightGreenPen() {
    // adb shell input swipe 154 1444 250 1128 70: through the pen at r=140 to r=330, in the ruler's direction.
    for (samples in listOf(3, 8, 15)) {
      val (speed, aim, end) = flick(Offset(250f, 1128f), ms = 70, n = samples)
      assertTrue("speed $speed with $samples samples", WheelGesture.isFlick(speed, 0))
      val pen = WheelGesture.nearestByAngle(tabTargets, tabPens.keys, tabHub, aim, tabTolerance)
      assertEquals(1, pen)
      val hot = tabTargets.minByOrNull { (it.value - end).getDistance() }!!.key // what the old rule picked: the ruler
      assertEquals(11, hot)
      assertEquals(tabItems[1], WheelGesture.releasePick(tabItems[hot], tabItems[pen], onHub = false, outwardSpeedDpPerS = speed, outerRestMs = 20))
    }
  }

  @Test
  fun theAimIsReadFromThePathSoItSurvivesCellPositionsThatAppearLate() {
    val (_, aim, _) = flick(Offset(250f, 1128f), ms = 70, n = 8)
    // Before the ring has been laid out the lookup finds nothing; the same aim finds the pen as soon as it is.
    assertEquals(null, WheelGesture.nearestByAngle(emptyMap(), tabPens.keys, tabHub, aim, tabTolerance))
    assertEquals(1, WheelGesture.nearestByAngle(tabTargets, tabPens.keys, tabHub, aim, tabTolerance))
  }

  @Test
  fun aFlickOnlyHasEnoughSamplesIfTheTrackerSawTheTouchDownAndTheDecidingMove() {
    val (seeded, _, _) = flick(Offset(250f, 1128f), ms = 70, n = 3)
    val (unseeded, _, _) = flick(Offset(250f, 1128f), ms = 70, n = 3, seedWithDownAndFirstMove = false)
    assertTrue(WheelGesture.isFlick(seeded, 0))
    assertEquals("one sample says nothing about speed", 0f, unseeded, 0.001f)
  }

  @Test
  fun theSameLineTakenSlowlyIsASwipeAndPicksTheToolUnderTheFinger() {
    val (speed, aim, end) = flick(Offset(250f, 1128f), ms = 600, n = 40)
    assertFalse(WheelGesture.isFlick(speed, 0))
    val pen = WheelGesture.nearestByAngle(tabTargets, tabPens.keys, tabHub, aim, tabTolerance)
    assertEquals(tabItems[11], WheelGesture.releasePick(tabItems[11], tabItems[pen!!], onHub = false, outwardSpeedDpPerS = speed, outerRestMs = 200))
    assertEquals(11, tabTargets.minByOrNull { (it.value - end).getDistance() }!!.key)
  }

  // ---- Too few samples for the tracker: the average speed from touch-down ----

  @Test
  fun threeEventsOver70msCoveringTheWholeThrowIsAFlickEvenIfTheTrackerReadsZero() {
    val avg = WheelGesture.averageOutwardSpeed(radialDownPx = 0f, radialNowPx = 330f, elapsedMs = 70, density = 2.125f)
    assertEquals(330f / 2.125f / 0.07f, avg, 1f) // about 2200 dp/s
    val speed = WheelGesture.flickSpeed(trackerDpPerS = 0f, averageDpPerS = avg, samples = 3)
    assertTrue(WheelGesture.isFlick(speed, outerRestMs = 19))
  }

  @Test
  fun theSameDistanceOver600msIsASwipe() {
    val avg = WheelGesture.averageOutwardSpeed(0f, 330f, 600, 2.125f)
    assertEquals(259f, avg, 1f)
    assertFalse(WheelGesture.isFlick(WheelGesture.flickSpeed(0f, avg, samples = 3), 0))
    // With plenty of samples the tracker (also slow) agrees.
    assertFalse(WheelGesture.isFlick(WheelGesture.flickSpeed(250f, avg, samples = 40), 0))
  }

  @Test
  fun withEnoughSamplesTheFasterOfTrackerAndAverageCounts() {
    assertEquals(2000f, WheelGesture.flickSpeed(2000f, 500f, samples = 10), 0.01f)
    assertEquals(1800f, WheelGesture.flickSpeed(300f, 1800f, samples = 10), 0.01f) // a short throw the tracker smoothed away
  }

  @Test
  fun aTrackerWithTooFewSamplesOrANanOrZeroReadingIsNotTrusted() {
    assertFalse(WheelGesture.trackerTrusted(5000f, samples = 3))
    assertFalse(WheelGesture.trackerTrusted(Float.NaN, samples = 20))
    assertFalse(WheelGesture.trackerTrusted(0f, samples = 20))
    assertTrue(WheelGesture.trackerTrusted(5000f, samples = WheelGesture.MIN_TRACKER_SAMPLES))
    assertEquals(900f, WheelGesture.flickSpeed(5000f, 900f, samples = 2), 0.01f) // too few samples: average only
    assertEquals(700f, WheelGesture.flickSpeed(Float.NaN, 700f, samples = 20), 0.01f)
  }

  @Test
  fun theAverageIsNeverNegativeAndNeedsTime() {
    assertEquals(0f, WheelGesture.averageOutwardSpeed(200f, 100f, 70, 2.125f), 0f) // moving back in
    assertEquals(0f, WheelGesture.averageOutwardSpeed(0f, 330f, 0, 2.125f), 0f)
    assertEquals(0f, WheelGesture.averageOutwardSpeed(0f, 330f, 70, 0f), 0f)
  }

  // ---- press or spin
  @Test
  fun aRingStartsSpinningOnlyAfterMoreThanAPressDrifts() {
    // At 2.125 px/dp: 16 dp is 34 px, past the 8 dp (17 px) touch slop.
    assertEquals(34f, WheelGesture.spinStartPx(touchSlopPx = 17f, density = 2.125f), 0.01f)
  }

  @Test
  fun aTouchSlopLargerThanThePressDriftStillWins() {
    assertEquals(60f, WheelGesture.spinStartPx(touchSlopPx = 60f, density = 2.125f), 0.01f)
  }

  @Test
  fun theSamePhysicalDriftIsAllowedOnAnyDensity() {
    val low = WheelGesture.spinStartPx(touchSlopPx = 8f, density = 1f) / 1f
    val high = WheelGesture.spinStartPx(touchSlopPx = 24f, density = 3f) / 3f
    assertEquals(low, high, 0.01f)
  }
}
