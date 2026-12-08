package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The laser trail's smoothing: pieces join end to end, runs keep their ends, lifts still break the line. */
class LaserCurvesTest {
  private class Recorder : LaserCurves.Pieces {
    class P(val x0: Float, val y0: Float, val cx: Float, val cy: Float, val x1: Float, val y1: Float, val alpha: Float)
    val pieces = ArrayList<P>()
    var runs = 0
    var tips = 0
    override fun piece(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, alpha: Float) {
      pieces += P(x0, y0, cx, cy, x1, y1, alpha)
    }
    override fun endRun() { runs++ }
    override fun tip(x: Float, y: Float) { tips++ }
  }

  private fun smooth(trail: LaserTrail, now: Long) = Recorder().also { r ->
    val c = LaserCurves(r)
    trail.draw(now, c)
    c.finish()
  }

  @Test
  fun aRunBecomesJoinedPiecesFromTheFirstSampleToTheLast() {
    val t = LaserTrail()
    for (i in 0..5) t.add(i * 10f, (i % 2) * 10f, i * 10L) // a zigzag: the case that showed corners and dots
    t.lift(50)
    val r = smooth(t, 60)
    assertEquals(5, r.pieces.size) // one piece per gap between samples
    assertEquals(1, r.runs)
    assertEquals(0f, r.pieces.first().x0, 0f) // starts exactly at the oldest sample
    assertEquals(50f, r.pieces.last().x1, 0f) // ends exactly at the newest
    for (i in 1 until r.pieces.size) {
      // Each piece starts where the previous one ended: no gap and no overlap to draw twice.
      assertEquals(r.pieces[i - 1].x1, r.pieces[i].x0, 0f)
      assertEquals(r.pieces[i - 1].y1, r.pieces[i].y0, 0f)
    }
    // Inner joins are at the midpoints between samples, bent towards the sample itself.
    // The first piece: from sample 0 to the midpoint of samples 1 and 2, bent towards sample 1 at (10, 10).
    assertEquals(15f, r.pieces[0].x1, 0f)
    assertEquals(5f, r.pieces[0].y1, 0f)
    assertEquals(10f, r.pieces[0].cx, 0f)
    assertEquals(10f, r.pieces[0].cy, 0f)
  }

  @Test
  fun theJoinsAreSmoothTheTangentCarriesOver() {
    val t = LaserTrail()
    t.add(0f, 0f, 0); t.add(10f, 10f, 10); t.add(20f, 0f, 20); t.add(30f, 10f, 30)
    t.lift(30)
    val p = smooth(t, 40).pieces
    for (i in 1 until p.size) {
      // Out of piece i-1: (end - control). Into piece i: (control - start). Same direction = no corner.
      val ox = p[i - 1].x1 - p[i - 1].cx; val oy = p[i - 1].y1 - p[i - 1].cy
      val ix = p[i].cx - p[i].x0; val iy = p[i].cy - p[i].y0
      assertEquals(0f, ox * iy - oy * ix, 1e-3f)
      assertTrue(ox * ix + oy * iy > 0f)
    }
  }

  @Test
  fun aLiftStillBreaksTheLineIntoTwoRuns() {
    val t = LaserTrail()
    t.add(0f, 0f, 0); t.add(1f, 0f, 10); t.lift(10)
    t.add(100f, 100f, 50); t.add(101f, 100f, 60)
    val r = smooth(t, 70)
    assertEquals(2, r.runs)
    assertTrue(r.pieces.none { it.x0 == 1f && it.x1 == 100f })
    assertEquals(1, r.tips) // the second line's pen is still down
  }

  @Test
  fun newerPiecesAreBrighter() {
    val t = LaserTrail()
    t.add(0f, 0f, 0); t.add(1f, 0f, 100); t.add(2f, 0f, 200); t.add(3f, 0f, 300)
    t.lift(300)
    val p = smooth(t, 400).pieces
    for (i in 1 until p.size) assertTrue(p[i - 1].alpha <= p[i].alpha)
  }

  @Test
  fun aSingleSegmentIsOneStraightPiece() {
    val t = LaserTrail()
    t.add(0f, 0f, 0); t.add(10f, 0f, 10); t.lift(10)
    val p = smooth(t, 20).pieces
    assertEquals(1, p.size)
    assertEquals(0f, p[0].x0, 0f); assertEquals(10f, p[0].x1, 0f); assertEquals(5f, p[0].cx, 0f)
  }
}
