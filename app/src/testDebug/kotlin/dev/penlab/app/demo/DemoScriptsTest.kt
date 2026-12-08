package dev.penlab.app.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** The demo scripts (debug builds only): every stroke is plausible pen input, on the stage, and repeatable. */
class DemoScriptsTest {
  private fun drawSteps(script: DemoScript) = script.steps.filterIsInstance<DemoStep.Draw>()

  @Test fun theClipsAreAllThere() {
    assertEquals(setOf("pens", "highlighter", "eraser", "partial-eraser", "lasso", "shapes", "laser", "ruler"), DemoScripts.all.keys)
  }

  @Test fun strokesStayOnTheStageWithSaneSamples() {
    for (script in DemoScripts.all.values) {
      for (step in drawSteps(script)) {
        var last = Double.NEGATIVE_INFINITY
        for (stroke in step.strokes) {
          assertTrue("${script.name}: strokes overlap in time", stroke.start >= last)
          assertTrue("${script.name}: a stroke needs several samples", stroke.samples.size >= 3) // the dot on an i is short
          stroke.samples.zipWithNext { a, b ->
            assertTrue("${script.name}: time goes forward", b.t > a.t)
            assertTrue("${script.name}: about 240 samples a second", b.t - a.t < 4.3)
            assertTrue("${script.name}: no jumps (${hypot(b.x - a.x, b.y - a.y)} px)", hypot(b.x - a.x, b.y - a.y) < 12f)
          }
          for (s in stroke.samples) {
            assertTrue("${script.name}: x ${s.x}", s.x in 0f..DemoScripts.STAGE_W)
            assertTrue("${script.name}: y ${s.y}", s.y in 0f..DemoScripts.STAGE_H)
            assertTrue(s.pressure in 0.05f..1f)
            assertTrue(s.tilt in 0f..1.2f)
          }
          last = stroke.end
        }
      }
    }
  }

  @Test fun clipsAreShort() {
    for (script in DemoScripts.all.values) {
      val drawn = drawSteps(script).sumOf { s -> s.strokes.last().end - s.strokes.first().start }
      val waits = script.steps.filterIsInstance<DemoStep.Wait>().sumOf { it.ms }.toDouble()
      val total = drawn + waits
      println("duration ${script.name} ${total.toInt()} ms")
      // Dynamic steps (the ruler's line, the lasso's resize) add their own time on the device.
      val floor = if (script.steps.any { it is DemoStep.Dynamic }) 1000.0 else 1500.0
      assertTrue("${script.name} lasts $total ms", total in floor..7000.0)
    }
  }

  @Test fun shapesHoldStillLongEnoughToSnap() {
    for (stroke in drawSteps(DemoScripts.all.getValue("shapes")).flatMap { it.strokes }) {
      val end = stroke.end
      val held = stroke.samples.filter { it.t >= end - 600 }
      val first = held.first()
      assertTrue("held ${end - first.t} ms", end - first.t >= 590)
      assertTrue(held.all { hypot(it.x - first.x, it.y - first.y) < 2f }) // inside the canvas's hold slop
    }
  }

  @Test fun scriptsAreTheSameEveryTime() {
    val a = InkTimeline(Hand(seed = 5)).apply { write("ideas", 10f, 300f, 90f) }.strokes
    val b = InkTimeline(Hand(seed = 5)).apply { write("ideas", 10f, 300f, 90f) }.strokes
    assertEquals(a.size, b.size)
    a.zip(b).forEach { (x, y) -> assertEquals(x.samples, y.samples) }
  }

  @Test fun writingPressesSoftlyAtTheEnds() {
    val stroke = InkTimeline().apply { path(listOf(Pt(0f, 0f), Pt(200f, 10f), Pt(400f, 0f))) }.strokes.single()
    val mid = stroke.samples[stroke.samples.size / 2].pressure
    assertTrue(stroke.samples.first().pressure < mid)
    assertTrue(stroke.samples.last().pressure < mid)
  }

  @Test fun everyGlyphTheScriptsNeedExists() {
    // write() throws on a missing glyph; the notebook generator's words too.
    InkTimeline().apply { write("abcdehilnostxy12+= ", 0f, 100f, 20f) }
  }
}
