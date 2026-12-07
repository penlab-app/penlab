package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The laser pointer's fade and trail buffer (pure Kotlin; time is passed in, never read from a clock). */
class LaserTrailTest {
  private class Recorder : LaserTrail.Sink {
    class Seg(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val alpha: Float)
    val segments = ArrayList<Seg>()
    val tips = ArrayList<Pair<Float, Float>>()
    override fun segment(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float) { segments += Seg(x0, y0, x1, y1, alpha) }
    override fun tip(x: Float, y: Float) { tips += x to y }
  }

  private fun drawn(trail: LaserTrail, now: Long) = Recorder().also { trail.draw(now, it) }

  @Test
  fun theFadeStartsLitEndsAtZeroAndNeverRises() {
    assertEquals(1f, LaserFade.alpha(0), 0f)
    assertEquals(1f, LaserFade.alpha(-5), 0f) // a sample "from the future" (clock skew) is simply lit
    assertEquals(0f, LaserFade.alpha(LaserFade.DURATION_MS), 0f)
    assertEquals(0f, LaserFade.alpha(LaserFade.DURATION_MS + 1000), 0f)
    var last = 1f
    for (age in 0..LaserFade.DURATION_MS step 10) {
      val a = LaserFade.alpha(age)
      assertTrue("alpha rose at $age: $a > $last", a <= last)
      last = a
    }
  }

  @Test
  fun theFadeLastsBetweenSixTenthsAndOneSecond() {
    assertTrue(LaserFade.DURATION_MS in 600L..1000L)
    // Mostly gone well before the end, but still faintly there a little before it.
    assertTrue(LaserFade.alpha(LaserFade.DURATION_MS / 2) < 0.3f)
    assertTrue(LaserFade.alpha(LaserFade.DURATION_MS - 50) > 0f)
  }

  @Test
  fun anEmptyTrailIsNotVisibleAndDrawsNothing() {
    val t = LaserTrail()
    assertFalse(t.isVisible(0))
    val r = drawn(t, 0)
    assertTrue(r.segments.isEmpty() && r.tips.isEmpty())
  }

  @Test
  fun aTrailIsVisibleUntilItsNewestSampleHasFaded() {
    val t = LaserTrail()
    t.add(0f, 0f, 1000)
    t.add(10f, 0f, 1010)
    t.lift(1010)
    assertTrue(t.isVisible(1010))
    assertTrue(t.isVisible(1010 + LaserFade.DURATION_MS - 1))
    assertFalse(t.isVisible(1010 + LaserFade.DURATION_MS))
  }

  @Test
  fun theNewerPartIsBrighterThanTheOlderPart() {
    val t = LaserTrail()
    t.add(0f, 0f, 0)
    t.add(1f, 0f, 100)
    t.add(2f, 0f, 200)
    t.lift(200)
    val r = drawn(t, 300)
    assertEquals(2, r.segments.size)
    assertTrue(r.segments[0].alpha < r.segments[1].alpha)
    assertEquals(LaserFade.alpha(200), r.segments[0].alpha, 0f) // as bright as its newer end (age 200)
    assertEquals(LaserFade.alpha(100), r.segments[1].alpha, 0f)
  }

  @Test
  fun aLiftBreaksTheLineSoTwoStrokesAreNotJoined() {
    val t = LaserTrail()
    t.add(0f, 0f, 0)
    t.add(1f, 0f, 10)
    t.lift(10)
    t.add(100f, 100f, 50)
    t.add(101f, 100f, 60)
    val r = drawn(t, 70)
    assertEquals(2, r.segments.size) // 0-1 and 100-101, nothing from (1,0) to (100,100)
    assertTrue(r.segments.none { it.x0 == 1f && it.x1 == 100f })
  }

  @Test
  fun whileThePenIsDownTheTipStaysLitEvenWhenTheLineBehindItFaded() {
    val t = LaserTrail()
    t.add(5f, 6f, 0)
    // The pen holds still for ten seconds: pointing at one spot must still show something.
    val now = 10_000L
    t.prune(now)
    assertTrue(t.isVisible(now))
    val r = drawn(t, now)
    assertTrue(r.segments.isEmpty())
    assertEquals(listOf(5f to 6f), r.tips)
    t.lift(now)
    assertFalse(t.isVisible(now + LaserFade.DURATION_MS))
    assertTrue(drawn(t, now + LaserFade.DURATION_MS).tips.isEmpty())
  }

  @Test
  fun pruningForgetsFadedSamplesOnly() {
    val t = LaserTrail()
    for (i in 0 until 10) t.add(i.toFloat(), 0f, i * 100L)
    t.lift(900)
    t.prune(1000 + LaserFade.DURATION_MS - 450) // samples older than 800 ms are dropped: those at 0..400
    assertTrue(t.size in 5..6)
    t.prune(100_000)
    assertEquals(0, t.size)
  }

  @Test
  fun aFullBufferOverwritesTheOldestAndNeverGrows() {
    val t = LaserTrail(capacity = 8)
    for (i in 0 until 100) t.add(i.toFloat(), 0f, i.toLong())
    assertEquals(8, t.size)
    val r = drawn(t, 100)
    assertEquals(7, r.segments.size)
    assertEquals(92f, r.segments.first().x0, 0f) // the newest eight samples, 92..99
    assertEquals(99f, r.segments.last().x1, 0f)
  }

  @Test
  fun aCopyIsIndependentOfTheOriginal() {
    val t = LaserTrail()
    t.add(0f, 0f, 0)
    t.add(1f, 1f, 10)
    val c = t.copy()
    t.clear()
    assertFalse(t.isVisible(10))
    assertTrue(c.isVisible(10))
    val r = drawn(c, 10)
    assertEquals(1, r.segments.size)
    assertEquals(1, r.tips.size) // the pen was down when it was copied
    c.add(9f, 9f, 20) // changing the copy does not touch the original either
    assertEquals(0, t.size)
  }

  @Test
  fun clearEmptiesEverything() {
    val t = LaserTrail()
    t.add(0f, 0f, 0)
    t.clear()
    assertFalse(t.isVisible(0))
    assertEquals(0, t.size)
  }
}
