package dev.penlab.app.ink

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Saved undo history is applied only to the strokes it was saved for ([SavedHistory.matches]). */
class HistoryMatchTest {
  private fun stroke(x: Float, color: Int = 1) = SavedStroke("pen", color, 2f, 0.1f, false, 2, -1f, FloatArray(10) { x + it }, LongArray(2) { it * 4L })

  private fun roundTrip(h: SavedHistory): SavedHistory =
    HistoryFile.read(ByteArrayInputStream(ByteArrayOutputStream().also { HistoryFile.write(h, it) }.toByteArray()))

  @Test
  fun theSameStrokesMatch() {
    val strokes = listOf(stroke(1f), stroke(2f))
    val back = roundTrip(SavedHistory(2, emptyList(), emptyList(), PageFile.strokesHash(strokes)))
    assertTrue(back.matches(listOf(stroke(1f), stroke(2f))))
  }

  @Test
  fun theSameCountWithOtherStrokesDoesNotMatch() {
    val saved = SavedHistory(2, emptyList(), emptyList(), PageFile.strokesHash(listOf(stroke(1f), stroke(2f))))
    assertFalse(saved.matches(listOf(stroke(1f), stroke(3f)))) // a stroke replaced
    assertFalse(saved.matches(listOf(stroke(2f), stroke(1f)))) // reordered: undo steps use positions
    assertFalse(saved.matches(listOf(stroke(1f), stroke(2f, color = 5)))) // recoloured
    assertFalse(saved.matches(listOf(stroke(1f)))) // the count differs
  }

  @Test
  fun aHistoryFromBeforeTheHashIsDropped() {
    // A version 5 file: magic, version, stroke count, no hash, then empty undo and redo lists.
    val bytes = ByteArrayOutputStream().also { out ->
      DataOutputStream(GZIPOutputStream(out)).use { d ->
        d.writeInt(0x47524853)
        d.writeInt(5)
        d.writeInt(1)
        d.writeInt(0)
        d.writeInt(0)
      }
    }.toByteArray()
    val old = HistoryFile.read(ByteArrayInputStream(bytes))
    assertEquals(1, old.strokeCount)
    assertNull(old.strokeHash)
    assertFalse(old.matches(listOf(stroke(1f))))
  }

  @Test
  fun theHashSurvivesThePageFile() {
    // Saving hashes the strokes in memory, opening hashes what PageFile.read gives back: they must agree.
    val strokes = listOf(
      SavedStroke("pen", 0x7F123456, 1.5f, 0.05f, true, 3, 0.0254f, FloatArray(10) { it * 0.1f - 3f }, LongArray(2) { 1_700_000_000_000L + it }, layer = 2, mediaMark = 123_456L, group = 99L, lineType = 1),
      stroke(5f),
    )
    val bytes = ByteArrayOutputStream().also { PageFile.write(SavedPage("BLANK", FloatArray(9), strokes), it) }.toByteArray()
    val readBack = PageFile.read(ByteArrayInputStream(bytes)).strokes
    assertEquals(PageFile.strokesHash(strokes), PageFile.strokesHash(readBack))
    assertTrue(roundTrip(SavedHistory(2, emptyList(), emptyList(), PageFile.strokesHash(strokes))).matches(readBack))
  }

  @Test
  fun anEmptyPageHasAStableHash() {
    assertEquals(PageFile.strokesHash(emptyList()), PageFile.strokesHash(emptyList()))
    assertTrue(SavedHistory(0, emptyList(), emptyList(), PageFile.strokesHash(emptyList())).matches(emptyList()))
  }
}
