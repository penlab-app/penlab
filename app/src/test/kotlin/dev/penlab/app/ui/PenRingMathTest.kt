package dev.penlab.app.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PenRingMathTest {
  private val unit = 2f
  private val hub = Offset(200f, 1000f)
  private val geo = PenRingMath.geometry(unit, farX = 2400f, farY = 2000f)!!

  private fun assertOffset(expected: Offset, actual: Offset) {
    assertEquals(expected.x, actual.x, 0.01f)
    assertEquals(expected.y, actual.y, 0.01f)
  }

  // ---- Corners ----

  @Test
  fun pointAtMirrorsForEveryCorner() {
    // 0 degrees runs along the bottom/top edge into the screen, 90 along the side edge.
    assertOffset(Offset(300f, 1000f), PenRingMath.pointAt(hub, onLeft = true, onTop = false, radius = 100f, angleDeg = 0f))
    assertOffset(Offset(200f, 900f), PenRingMath.pointAt(hub, onLeft = true, onTop = false, radius = 100f, angleDeg = 90f))
    assertOffset(Offset(100f, 1000f), PenRingMath.pointAt(hub, onLeft = false, onTop = false, radius = 100f, angleDeg = 0f))
    assertOffset(Offset(200f, 900f), PenRingMath.pointAt(hub, onLeft = false, onTop = false, radius = 100f, angleDeg = 90f))
    assertOffset(Offset(300f, 1000f), PenRingMath.pointAt(hub, onLeft = true, onTop = true, radius = 100f, angleDeg = 0f))
    assertOffset(Offset(200f, 1100f), PenRingMath.pointAt(hub, onLeft = true, onTop = true, radius = 100f, angleDeg = 90f))
    assertOffset(Offset(100f, 1000f), PenRingMath.pointAt(hub, onLeft = false, onTop = true, radius = 100f, angleDeg = 0f))
    assertOffset(Offset(200f, 1100f), PenRingMath.pointAt(hub, onLeft = false, onTop = true, radius = 100f, angleDeg = 90f))
  }

  @Test
  fun angleOfIsTheInverseOfPointAtInEveryCorner() {
    for (onLeft in listOf(true, false)) for (onTop in listOf(true, false)) for (angle in listOf(0f, 20f, 45f, 70f, 90f)) {
      val p = PenRingMath.pointAt(hub, onLeft, onTop, 150f, angle)
      assertEquals(angle, PenRingMath.angleOf(p, hub, onLeft, onTop), 0.01f)
    }
  }

  @Test
  fun laneRunsDiagonallyAwayFromTheCorner() {
    assertEquals(-45f, PenRingMath.laneScreenDeg(onLeft = true, onTop = false), 0.01f) // up and right
    assertEquals(45f, PenRingMath.laneScreenDeg(onLeft = true, onTop = true), 0.01f) // down and right
    assertEquals(-135f, PenRingMath.laneScreenDeg(onLeft = false, onTop = false), 0.01f) // up and left
    assertEquals(135f, PenRingMath.laneScreenDeg(onLeft = false, onTop = true), 0.01f)
  }

  // ---- Where items sit ----

  @Test
  fun theItemAtThePositionSitsInTheLane() {
    assertEquals(PenRingMath.LANE_DEG, PenRingMath.itemAngle(3, 3f, 20f), 0.001f)
    assertEquals(PenRingMath.LANE_DEG + 20f, PenRingMath.itemAngle(4, 3f, 20f), 0.001f)
    assertEquals(PenRingMath.LANE_DEG - 40f, PenRingMath.itemAngle(1, 3f, 20f), 0.001f)
  }

  @Test
  fun itemsFadeNearTheEndsOfTheQuarter() {
    assertEquals(1f, PenRingMath.fade(45f), 0f)
    assertEquals(1f, PenRingMath.fade(10f), 0f)
    assertEquals(0.5f, PenRingMath.fade(0f), 0.001f)
    assertEquals(0f, PenRingMath.fade(-6f), 0f)
    assertEquals(0f, PenRingMath.fade(-30f), 0f)
    assertEquals(0.5f, PenRingMath.fade(90f), 0.001f)
    assertEquals(0f, PenRingMath.fade(96f), 0f)
    assertEquals(0f, PenRingMath.fade(200f), 0f)
  }

  @Test
  fun onlyTheNearestItemIsInTheLane() {
    assertTrue(PenRingMath.inLane(2, 2.3f))
    assertTrue(!PenRingMath.inLane(3, 2.3f))
    assertEquals(1f, PenRingMath.laneness(2, 2f), 0f)
    assertEquals(0f, PenRingMath.laneness(4, 2f), 0f)
  }

  // ---- Spacing and fit ----

  @Test
  fun neighbouringItemsAreAtLeastAStylusTargetApartOnEveryRing() {
    for (fit in listOf(1f, PenRingMath.MIN_FIT)) {
      val g = PenRingMath.Geometry(unit = 1f, fit = fit)
      for (ring in PenRing.entries) {
        val arc = g.radius(ring) * Math.toRadians(g.stepDeg(ring).toDouble()).toFloat()
        assertTrue("${ring.label} at fit $fit: arc $arc", arc >= 44f - 0.01f)
      }
    }
  }

  @Test
  fun ringsAreSeparatedBySlightlyMoreThanTheirItemsAreTall() {
    val g = PenRingMath.Geometry(1f, 1f)
    val radii = PenRing.entries.map { g.radius(it) }
    for (i in 1 until radii.size) assertTrue(radii[i] - radii[i - 1] >= 76f)
    assertTrue(g.outerRadius > radii.last())
    assertTrue(g.moreRadius + PenRingMath.MORE_HIT_DP < g.radius(PenRing.SIZE))
  }

  @Test
  fun roomyScreensGetFullSizeAndTightOnesShrinkOrFallBack() {
    val roomy = PenRingMath.geometry(1f, 900f, 900f)!!
    assertEquals(1f, roomy.fit, 0f)
    val tight = PenRingMath.geometry(1f, 900f, 380f)!!
    assertTrue(tight.fit < 1f && tight.fit >= PenRingMath.MIN_FIT)
    assertTrue(tight.outerRadius <= 380f + 0.01f)
    assertNull(PenRingMath.geometry(1f, 900f, 300f)) // would need rings smaller than they can be
    assertNull(PenRingMath.geometry(0f, 900f, 900f))
  }

  @Test
  fun aPhoneSizedWheelGetsRingsThatStillClearItsHubAndMoreButton() {
    // A 360 dp phone in portrait: the hub sits about 325 dp from the far edges, too close for full-size rings.
    assertNull(PenRingMath.geometry(1f, 325f, 325f))
    val phone = PenRingMath.geometry(1f, 325f, 325f, scale = 0.8f)!!
    assertTrue(phone.fit >= PenRingMath.PHONE_MIN_FIT && phone.fit < 1f)
    assertTrue(phone.outerRadius <= 325f + 0.01f)
    assertEquals(PenRingMath.HUB_DP * 0.8f, phone.hubRadius, 0.01f)
    // The size ring's 44 dp items stay clear of the smaller More button even at the smallest fit.
    val tightest = PenRingMath.Geometry(unit = 1f, fit = PenRingMath.PHONE_MIN_FIT, scale = 0.8f)
    assertTrue(tightest.moreRadius + tightest.moreVisible <= tightest.radius(PenRing.SIZE) - 22f + 0.01f)
    for (ring in PenRing.entries) {
      val arc = tightest.radius(ring) * Math.toRadians(tightest.stepDeg(ring).toDouble()).toFloat()
      assertTrue("${ring.label}: arc $arc", arc >= 44f - 0.01f)
    }
    // Too short even for that (a 320 dp landscape window): the panel instead.
    assertNull(PenRingMath.geometry(1f, 900f, 260f, scale = 0.8f))
  }

  // ---- Hit-testing ----

  @Test
  fun regionsFollowTheRadius() {
    fun at(r: Float, deg: Float = 20f): PenRingMath.Region {
      val a = Math.toRadians(deg.toDouble())
      return PenRingMath.regionAt((r * Math.cos(a)).toFloat(), (r * Math.sin(a)).toFloat(), geo)
    }
    assertEquals(PenRingMath.Region.Hub, at(10f))
    for (ring in PenRing.entries) assertEquals(PenRingMath.Region.OnRing(ring), at(geo.radius(ring)))
    assertEquals(PenRingMath.Region.None, at(geo.outerRadius + 5f))
  }

  @Test
  fun theMoreButtonOnTheLaneIsNotARing() {
    val a = Math.toRadians(PenRingMath.LANE_DEG.toDouble())
    val u = (geo.moreRadius * Math.cos(a)).toFloat()
    val v = (geo.moreRadius * Math.sin(a)).toFloat()
    assertEquals(PenRingMath.Region.More, PenRingMath.regionAt(u, v, geo))
  }

  @Test
  fun everyRadiusBetweenTheHubAndTheDiscIsOneRegionOnly() {
    // No gap and no overlap between the bands: the inner edge of each is the outer edge of the one inside it.
    for (i in 1 until PenRing.entries.size) {
      assertEquals(geo.bandOuter(PenRing.entries[i - 1]), geo.bandInner(PenRing.entries[i]), 0.001f)
    }
  }

  // ---- Dragging, settling, tapping ----

  @Test
  fun itemsFollowTheFinger() {
    val step = 20f
    val before = PenRingMath.itemAngle(2, 3f, step)
    val pos = PenRingMath.dragPos(3f, deltaDeg = 10f, step = step, lastIndex = 7)
    val after = PenRingMath.itemAngle(2, pos, step)
    assertEquals(before + 10f, after, 0.001f) // a counter-clockwise turn of 10 degrees moves the item 10 degrees
  }

  @Test
  fun aDragMayOvershootTheEndsOnlyALittle() {
    assertEquals(-PenRingMath.OVERSHOOT, PenRingMath.dragPos(0f, 500f, 20f, 5), 0.001f)
    assertEquals(5 + PenRingMath.OVERSHOOT, PenRingMath.dragPos(5f, -500f, 20f, 5), 0.001f)
  }

  @Test
  fun normalizeDeltaNeverJumpsAcrossTheSeam() {
    assertEquals(10f, PenRingMath.normalizeDelta(10f), 0.001f)
    assertEquals(-20f, PenRingMath.normalizeDelta(340f), 0.001f)
    assertEquals(20f, PenRingMath.normalizeDelta(-340f), 0.001f)
  }

  @Test
  fun settlingRoundsToAWholeItemAndNeverLandsOnTheActionSlot() {
    assertEquals(3, PenRingMath.settleIndex(2.6f, 0f, 20f, 7))
    assertEquals(0, PenRingMath.settleIndex(-0.3f, 0f, 20f, 7))
    // lastIndex excludes the colour ring's "+" slot, so a hard throw towards the end stops at the last colour.
    assertEquals(7, PenRingMath.settleIndex(6.9f, -2000f, 20f, 7))
    assertEquals(0, PenRingMath.settleIndex(0.5f, 2000f, 20f, 7))
  }

  @Test
  fun aFlickCarriesOnBeforeItSettles() {
    // Counter-clockwise 600 deg/s lowers pos: 0.1 s at 600 deg/s is 60 degrees = 3 items of 20 degrees.
    assertEquals(2, PenRingMath.settleIndex(5f, 600f, 20f, 9))
  }

  @Test
  fun aTapNamesTheItemAtThatAngleOrNothingPastTheEnds() {
    val step = 20f
    assertEquals(3, PenRingMath.tapIndex(3f, 45f, step, 8)) // the lane
    assertEquals(4, PenRingMath.tapIndex(3f, 65f, step, 8))
    assertEquals(2, PenRingMath.tapIndex(3f, 25f, step, 8))
    assertNull(PenRingMath.tapIndex(0f, 5f, step, 8)) // before the first item
    assertNull(PenRingMath.tapIndex(7f, 85f, step, 8)) // after the last
    assertNotNull(PenRingMath.tapIndex(7f, 45f, step, 8))
  }

  @Test
  fun sizeDotsGrowFromSmallToLarge() {
    assertEquals(4f, PenRingMath.dotDiameterDp(0, 6), 0.001f)
    assertEquals(22f, PenRingMath.dotDiameterDp(5, 6), 0.001f)
    assertTrue(PenRingMath.dotDiameterDp(2, 6) < PenRingMath.dotDiameterDp(3, 6))
  }

  @Test
  fun nearestIndexPicksTheClosestSize() {
    assertEquals(1, PenRingMath.nearestIndex(listOf(1f, 2f, 4f), 2.4f))
    assertEquals(2, PenRingMath.nearestIndex(listOf(1f, 2f, 4f), 3.5f))
  }
}
