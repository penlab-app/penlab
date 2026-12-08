package dev.penlab.sdk

import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginStatusTest {
  private val recording =
    PluginStatus(
      label = "Recording",
      elapsedMs = 65_000L,
      atElapsedRealtimeMs = 1_000_000L,
      paused = false,
      live = true,
      actions = listOf(StatusAction("pause", "Pause", PluginStatus.ICON_PAUSE), StatusAction("stop", "Stop and save", PluginStatus.ICON_STOP)),
      open = "record",
    )

  @Test
  fun aStatusRoundTrips() {
    assertEquals(recording, PluginStatus.parse(recording.toJson()))
    val bare = PluginStatus("Syncing", live = false)
    assertEquals(bare, PluginStatus.parse(bare.toJson()))
  }

  @Test
  fun theTimerRunsFromItsBaseAndStandsStillWhenPaused() {
    assertEquals(65_000L, recording.elapsedAt(1_000_000L))
    assertEquals(75_500L, recording.elapsedAt(1_010_500L))
    // A clock reading from before the base (it cannot happen on one device, but never count backwards).
    assertEquals(65_000L, recording.elapsedAt(999_000L))
    assertEquals(65_000L, recording.copy(paused = true).elapsedAt(2_000_000L))
    assertNull(PluginStatus("Syncing").elapsedAt(2_000_000L))
  }

  @Test
  fun aStatusThatCannotBeShownIsRefused() {
    assertNull(PluginStatus.parse(null))
    assertNull(PluginStatus.parse("not json"))
    assertNull(PluginStatus.parse("""{"live":true}"""))
    assertNull(PluginStatus.parse("""{"label":"   "}"""))
    assertNull(PluginStatus.parse("""{"label":"${"x".repeat(PluginStatus.MAX_LABEL + 1)}"}"""))
    assertNull(PluginStatus.parse("""{"label":"a\u0007b"}"""))
  }

  @Test
  fun badPartsAreLeftOutAndTheRestIsShown() {
    val parsed =
      PluginStatus.parse(
        """
        {"label":" Recording ","timer":{"elapsedMs":-5},"open":"not a plain id",
         "actions":[
           {"id":"pause","label":"Pause","icon":"pause"},
           {"id":"bad id","label":"x"},
           {"id":"blank","label":""},
           {"id":"pause","label":"Pause again"},
           {"id":"stop","label":"Stop","icon":"stop"},
           {"id":"mark","label":"Mark","icon":"some new icon"},
           {"id":"fourth","label":"Too many"}
         ]}
        """.trimIndent()
      )!!
    assertEquals("Recording", parsed.label)
    assertNull(parsed.elapsedMs) // a negative timer is no timer
    assertNull(parsed.open)
    assertEquals(listOf("pause", "stop", "mark"), parsed.actions.map { it.id })
    assertNull(parsed.actions[2].icon) // not a plain name: shown as its label
    assertTrue(parsed.live) // the default
    assertFalse(parsed.paused)
  }

  @Test
  fun theStatusActionRequestCarriesTheButton() {
    val request = PluginRequest.fromJson(PluginRequest.statusAction("pause"))
    assertEquals(PenLabBridge.CAP_STATUS_ACTION, request.capabilityId)
    assertEquals("pause", request.action)
    assertNull(PluginRequest.fromJson(PluginRequest.workResult("t")).action)
  }

  @Test
  fun onlyAStatusActionCallExposesItsButton() {
    assertEquals("stop", PluginCall(PenLabBridge.CAP_STATUS_ACTION, PluginRequest(PenLabBridge.CAP_STATUS_ACTION, action = "stop"), Bundle()).statusAction)
    assertNull(PluginCall("other", PluginRequest("other", action = "stop"), Bundle()).statusAction)
  }
}
