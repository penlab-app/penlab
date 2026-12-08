package dev.penlab.app.ui

import dev.penlab.sdk.PluginStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a plugin status chip says, which buttons get an icon, and where it is shown. */
class PluginStatusChipTest {
  private val recording = PluginStatus("Recording", elapsedMs = 754_000L)

  @Test
  fun theChipShowsTheTimeOrTheLabelAndSaysWhenPaused() {
    assertEquals("12:34", statusChipText(recording, 754_000L))
    assertEquals("1:02:05 · paused", statusChipText(recording.copy(paused = true), 3_725_000L))
    assertEquals("Syncing", statusChipText(PluginStatus("Syncing"), null))
    assertEquals("Syncing · paused", statusChipText(PluginStatus("Syncing", paused = true), null))
  }

  @Test
  fun aScreenReaderHearsWhoseItIsAndWhatGoesOn() {
    assertEquals("Screen recorder: Recording, 12:34", statusChipDescription("Screen recorder", recording, 754_000L))
    assertEquals("Screen recorder: Recording, 12:34, paused", statusChipDescription("Screen recorder", recording.copy(paused = true), 754_000L))
    assertEquals("Sync: Syncing", statusChipDescription("Sync", PluginStatus("Syncing"), null))
  }

  @Test
  fun onlyKnownIconNamesGetAnIcon() {
    assertEquals(StatusIcon.PAUSE, StatusIcon.of(PluginStatus.ICON_PAUSE))
    assertEquals(StatusIcon.RESUME, StatusIcon.of(PluginStatus.ICON_RESUME))
    assertEquals(StatusIcon.STOP, StatusIcon.of(PluginStatus.ICON_STOP))
    assertNull(StatusIcon.of("bookmark")) // drawn as its label
    assertNull(StatusIcon.of(null))
  }

  @Test
  fun chipsShowInNormalAndFullScreenAndInPresentOnlyWithTheTools() {
    assertTrue(ScreenChrome().pluginStatus)
    assertTrue(ScreenChrome(fullScreen = true).pluginStatus)
    // Today's recorder captures the whole screen, and the projector mirrors it: nothing on a clean page while presenting.
    assertFalse(ScreenChrome(present = true).pluginStatus)
    assertTrue(ScreenChrome(present = true, toolsPeeking = true).pluginStatus)
  }
}
