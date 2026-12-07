package dev.penlab.app.ink

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeSmoothingTest {
  private val bases = listOf("ballpoint", "pressure", "fountain")

  @Test
  fun familyIdsRoundTrip() {
    for (base in bases) {
      for (smoothing in StrokeSmoothing.entries) {
        val id = StrokeSmoothing.familyId(base, smoothing)
        assertEquals(id, base, StrokeSmoothing.baseOf(id))
        assertEquals(id, smoothing, StrokeSmoothing.ofFamilyId(id))
      }
    }
  }

  @Test
  fun lightKeepsThePlainNameSoOldFilesReadUnchanged() {
    // Every stroke saved before the setting existed used Ink's default model, which is Light.
    for (base in bases + "highlighter") {
      assertEquals(base, StrokeSmoothing.familyId(base, StrokeSmoothing.LIGHT))
      assertEquals(StrokeSmoothing.LIGHT, StrokeSmoothing.ofFamilyId(base))
      assertEquals(base, StrokeSmoothing.baseOf(base))
    }
  }

  @Test
  fun unknownSuffixFromANewerVersionFallsBackToLight() {
    assertEquals(StrokeSmoothing.LIGHT, StrokeSmoothing.ofFamilyId("pressure:silky"))
    assertEquals("pressure", StrokeSmoothing.baseOf("pressure:silky"))
  }

  @Test
  fun lightIsInksDefaultModelAndLevelsGrow() {
    // Ink's default SlidingWindowModel: 20 ms window, 1/180 s upsampling (brush_family.h).
    assertEquals(20L, StrokeSmoothing.LIGHT.windowMs)
    assertEquals(180, StrokeSmoothing.UPSAMPLING_HZ)
    assertTrue(StrokeSmoothing.OFF.windowMs < StrokeSmoothing.LIGHT.windowMs)
    assertTrue(StrokeSmoothing.LIGHT.windowMs < StrokeSmoothing.STRONG.windowMs)
    // The header's sensible range is 1 to 100 ms; the native code rejects negative windows.
    for (s in StrokeSmoothing.entries) assertTrue(s.windowMs in 1L..100L)
  }

  @Test
  fun storageFallsBackToTheDefault() {
    assertEquals(StrokeSmoothing.LIGHT, DEFAULT_STROKE_SMOOTHING)
    assertEquals(DEFAULT_STROKE_SMOOTHING, strokeSmoothingFromStorage(null))
    assertEquals(DEFAULT_STROKE_SMOOTHING, strokeSmoothingFromStorage("SILKY"))
    for (s in StrokeSmoothing.entries) assertEquals(s, strokeSmoothingFromStorage(s.name))
  }

  @Test
  fun smoothedFamilyIdSurvivesThePageFile() {
    val id = StrokeSmoothing.familyId("ballpoint", StrokeSmoothing.STRONG)
    val stroke = SavedStroke(id, 0, 1f, 0.1f, false, 2, -1f, FloatArray(10), LongArray(2))
    val out = ByteArrayOutputStream()
    PageFile.write(SavedPage("BLANK", FloatArray(9), listOf(stroke)), out)
    val back = PageFile.read(ByteArrayInputStream(out.toByteArray())).strokes.single()
    assertEquals(id, back.brushFamily)
    assertEquals(StrokeSmoothing.STRONG, StrokeSmoothing.ofFamilyId(back.brushFamily))
  }
}
