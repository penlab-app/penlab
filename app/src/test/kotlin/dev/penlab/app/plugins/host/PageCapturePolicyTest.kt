package dev.penlab.app.plugins.host

import dev.penlab.app.plugins.external.CapabilityDecl
import dev.penlab.app.plugins.external.ManifestParse
import dev.penlab.app.plugins.external.ManifestParser
import dev.penlab.sdk.PenLabBridge.PAGE_CAPTURE_BUSY
import dev.penlab.sdk.PenLabBridge.PAGE_CAPTURE_NOT_A_PLUGIN
import dev.penlab.sdk.PenLabBridge.PAGE_CAPTURE_NOT_DECLARED
import dev.penlab.sdk.PenLabBridge.PAGE_CAPTURE_NO_SCREEN
import dev.penlab.sdk.PenLabBridge.PAGE_CAPTURE_OK
import dev.penlab.sdk.PenLabBridge.PAGE_CAPTURE_SWITCHED_OFF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCapturePolicyTest {
  private val recorder = CaptureCaller("org.example.recorder", "org.example.recorder", declaresPageCapture = true, switchedOn = true)

  @Test
  fun aSwitchedOnPluginThatDeclaresItMayCaptureWhilePenLabIsOpen() {
    assertEquals(PAGE_CAPTURE_OK, PageCapturePolicy.decide("org.example.recorder", listOf(recorder), screenOpen = true))
  }

  @Test
  fun anAppThatIsNotAPluginOrSpeaksForAnotherIdIsRefused() {
    assertEquals(PAGE_CAPTURE_NOT_A_PLUGIN, PageCapturePolicy.decide("org.example.recorder", emptyList(), screenOpen = true))
    val notAPlugin = CaptureCaller("org.example.game", null, declaresPageCapture = false, switchedOn = false)
    assertEquals(PAGE_CAPTURE_NOT_A_PLUGIN, PageCapturePolicy.decide("org.example.recorder", listOf(notAPlugin), screenOpen = true))
    // A real plugin naming another plugin's id gets nothing, even though it is on and declares page capture itself.
    val other = CaptureCaller("org.example.other", "org.example.other", declaresPageCapture = true, switchedOn = true)
    assertEquals(PAGE_CAPTURE_NOT_A_PLUGIN, PageCapturePolicy.decide("org.example.recorder", listOf(other), screenOpen = true))
  }

  @Test
  fun theCapabilityMustBeDeclared() {
    val plain = recorder.copy(declaresPageCapture = false)
    assertEquals(PAGE_CAPTURE_NOT_DECLARED, PageCapturePolicy.decide("org.example.recorder", listOf(plain), screenOpen = true))
  }

  @Test
  fun aSwitchedOffPluginIsRefused() {
    val off = recorder.copy(switchedOn = false)
    assertEquals(PAGE_CAPTURE_SWITCHED_OFF, PageCapturePolicy.decide("org.example.recorder", listOf(off), screenOpen = true))
  }

  @Test
  fun aPluginSwitchedOffAfterACrashIsRefusedThoughTheUsersSwitchIsOn() {
    val crashed = recorder.copy(switchedOffThisSession = true)
    assertEquals(PAGE_CAPTURE_SWITCHED_OFF, PageCapturePolicy.decide("org.example.recorder", listOf(crashed), screenOpen = true))
  }

  @Test
  fun aCaptureEndsWhenItsPluginMayNoLongerCapture() {
    val sessions = PageCaptureSessions<String, String>()
    sessions.start("rec", 10, "owner-a", "capture-1")
    // Another plugin was switched off: this capture goes on.
    assertNull(sessions.stopUnless { it == "rec" })
    assertTrue(sessions.isCurrent("capture-1"))
    // Its own plugin was switched off (or crashed): it ends and is handed back to be let go of.
    assertSame("capture-1", sessions.stopUnless { it != "rec" }?.payload)
    assertNull(sessions.current)
    assertNull(sessions.stopUnless { false }) // nothing left to stop
  }

  @Test
  fun nothingIsCapturedWhilePenLabsScreenIsClosed() {
    assertEquals(PAGE_CAPTURE_NO_SCREEN, PageCapturePolicy.decide("org.example.recorder", listOf(recorder), screenOpen = false))
    // The permission problems come first: the plugin learns what to fix, not just "open PenLab".
    assertEquals(PAGE_CAPTURE_SWITCHED_OFF, PageCapturePolicy.decide("org.example.recorder", listOf(recorder.copy(switchedOn = false)), screenOpen = false))
  }

  @Test
  fun aSharedUidCountsIfOneOfItsPackagesQualifies() {
    val helper = CaptureCaller("org.example.helper", null, declaresPageCapture = false, switchedOn = false)
    assertEquals(PAGE_CAPTURE_OK, PageCapturePolicy.decide("org.example.recorder", listOf(helper, recorder), screenOpen = true))
  }

  @Test
  fun sizesAreBounded() {
    assertTrue(PageCapturePolicy.validSize(1728, 1080))
    assertTrue(PageCapturePolicy.validSize(16, 8192))
    assertFalse(PageCapturePolicy.validSize(0, 1080))
    assertFalse(PageCapturePolicy.validSize(1728, -1))
    assertFalse(PageCapturePolicy.validSize(8193, 1080))
  }

  @Test
  fun oneCaptureAtATimeAndOnlyItsOwnerStopsIt() {
    val sessions = PageCaptureSessions<String, String>()
    assertEquals(PAGE_CAPTURE_OK, sessions.availableFor(10))
    assertTrue(sessions.start("rec", 10, "owner-a", "capture-1") is PageCaptureSessions.StartResult.Started)
    // Another app is told "busy" and cannot take over or stop it.
    assertEquals(PAGE_CAPTURE_BUSY, sessions.availableFor(11))
    assertTrue(sessions.start("rec", 11, "owner-b", "capture-2") is PageCaptureSessions.StartResult.Busy)
    assertNull(sessions.stop("rec", 11))
    // The same app asking as another plugin id cannot stop it either.
    assertNull(sessions.stop("other", 10))
    assertTrue(sessions.isCurrent("capture-1"))
    assertEquals("capture-1", sessions.stop("rec", 10)?.payload)
    assertNull(sessions.current)
    assertEquals(PAGE_CAPTURE_OK, sessions.availableFor(11))
  }

  @Test
  fun theSameAppStartingAgainReplacesItsCapture() {
    val sessions = PageCaptureSessions<String, String>()
    sessions.start("rec", 10, "owner-a", "capture-1")
    assertEquals(PAGE_CAPTURE_OK, sessions.availableFor(10))
    val again = sessions.start("rec", 10, "owner-a", "capture-2") as PageCaptureSessions.StartResult.Started
    assertEquals("capture-1", again.replaced?.payload) // the caller lets go of the old Surface
    assertTrue(sessions.isCurrent("capture-2"))
    assertFalse(sessions.isCurrent("capture-1"))
  }

  @Test
  fun theOwnersDeathEndsItsCaptureOnly() {
    val sessions = PageCaptureSessions<String, String>()
    sessions.start("rec", 10, "owner-a", "capture-1")
    assertNull(sessions.ownerDied("owner-b"))
    assertSame("capture-1", sessions.ownerDied("owner-a")?.payload)
    assertNull(sessions.current)
    assertNull(sessions.ownerDied("owner-a"))
  }

  /** A screen recorder plugin's manifest as shipped (two screens plus page capture): it must pass the parser AND the policy. */
  @Test
  fun theScreenRecordersManifestIsAllowed() {
    val json =
      """
      {
        "id": "dev.penlab.recorder",
        "name": "Screen recorder",
        "apiVersion": 2,
        "settings": "settings",
        "capabilities": [
          { "kind": "screen", "id": "record", "label": "Record screen", "icon": "ic_record_screen", "activity": ".StartActivity", "placement": "topBar" },
          { "kind": "screen", "id": "settings", "label": "Screen recorder settings", "icon": "ic_recorder_settings", "activity": ".SettingsActivity", "placement": "moreMenu" },
          { "kind": "pageCapture", "id": "page", "label": "Record only the page" }
        ],
        "permissions": ["screen capture", "microphone", "notifications"]
      }
      """
    val m = (ManifestParser.parse(json) as ManifestParse.Ok).manifest
    val decl = m.capabilities.filterIsInstance<CapabilityDecl.PageCaptureDecl>().single()
    assertEquals("pageCapture", decl.kind)
    val caller = CaptureCaller("dev.penlab.recorder", m.id, m.capabilities.any { it is CapabilityDecl.PageCaptureDecl }, switchedOn = true)
    assertEquals(PAGE_CAPTURE_OK, PageCapturePolicy.decide("dev.penlab.recorder", listOf(caller), screenOpen = true))
  }

  @Test
  fun aPageCaptureWithoutIdOrLabelIsDroppedSoThePluginIsRefused() {
    val json =
      """
      { "id": "org.example.rec", "name": "Rec", "apiVersion": 2,
        "capabilities": [ { "kind": "pageCapture", "id": "page" }, { "kind": "pageCapture", "label": "Page" } ] }
      """
    val m = (ManifestParser.parse(json) as ManifestParse.Ok).manifest
    assertTrue(m.capabilities.isEmpty())
  }
}
