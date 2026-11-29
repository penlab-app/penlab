package dev.penlab.app.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestShareTextTest {
  @Test
  fun `bug report carries the text, where, app and device`() {
    val text = RequestList.shareText("Bug", "Diff Eq T3, page 2", "  eraser misses thin lines ", "1.0", "example Tablet X1", "16")
    assertEquals(
      "PenLab bug report\neraser misses thin lines\n\nWhere: Diff Eq T3, page 2\nApp: 1.0 · Device: example Tablet X1 · Android 16",
      text,
    )
  }

  @Test
  fun `feature idea and blank where`() {
    val text = RequestList.shareText("Feature", "", "sort by name", "1.0", "Lenovo TB", "14")
    assertTrue(text.startsWith("PenLab feature idea\n"))
    assertTrue(text.contains("Where: app\n"))
  }
}
