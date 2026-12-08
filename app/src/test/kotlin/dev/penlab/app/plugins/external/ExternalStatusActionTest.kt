package dev.penlab.app.plugins.external

import dev.penlab.app.plugins.PluginRegistry
import dev.penlab.app.plugins.ScreenPlacement
import dev.penlab.sdk.PenLabBridge
import dev.penlab.sdk.PluginRequest
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A status chip's button as PenLab sends it to the plugin, and the screens a chip and a Settings button open by id. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExternalStatusActionTest {
  @get:Rule val tmp = TemporaryFolder()

  private val manifest =
    (ManifestParser.parse(
      """{"id":"acme.rec","name":"Acme recorder","apiVersion":2,"settings":"prefs","capabilities":[
        {"kind":"screen","id":"record","label":"Record","activity":".Start","placement":"topBar"},
        {"kind":"screen","id":"prefs","label":"Recorder settings","activity":".Prefs","placement":"moreMenu"}
      ]}""",
    ) as ManifestParse.Ok).manifest

  private fun plugin(transport: PluginTransport) = ExternalPlugin(manifest, "acme.pkg", transport, ExternalEnv(File(tmp.root, "io")))

  @Test
  fun aButtonIsSentAsAStatusActionWithItsId() = runTest {
    var seenCapability = ""
    var seenJson = ""
    var seenTimeout = 0L
    val p = plugin { capability, json, _, timeoutMs ->
      seenCapability = capability
      seenJson = json
      seenTimeout = timeoutMs
      TransportOutcome.Ok("""{"type":"none"}""", ResultFiles.EMPTY)
    }
    assertNull(p.statusAction("pause"))
    assertEquals(PenLabBridge.CAP_STATUS_ACTION, seenCapability)
    assertEquals("pause", PluginRequest.fromJson(seenJson).action)
    assertEquals(PluginTimeouts.MEDIA_MS, seenTimeout)
  }

  @Test
  fun thePluginsWordsAreShownAndAFailureThrows() = runTest {
    assertEquals("Nothing is recording.", plugin { _, _, _, _ -> TransportOutcome.Ok("""{"type":"error","message":"Nothing is recording."}""", ResultFiles.EMPTY) }.statusAction("stop"))
    try {
      plugin { _, _, _, _ -> TransportOutcome.Failed(FailureKind.TIMEOUT, "slow") }.statusAction("stop")
      fail("a timeout must throw")
    } catch (e: ExternalPluginException) {
      assertEquals(FailureKind.TIMEOUT, e.kind)
    }
  }

  @Test
  fun screensAreFoundByIdWhateverTheirPlacement() {
    val r = PluginRegistry(emptyList())
    val p = plugin { _, _, _, _ -> TransportOutcome.Ok("""{"type":"none"}""", ResultFiles.EMPTY) }
    r.replaceExternal(listOf(p))
    assertEquals("prefs", p.settingsScreen)
    assertEquals(ScreenPlacement.MORE_MENU, (r.screen("acme.rec", "prefs")?.capability as ExternalScreen).placement)
    assertTrue(r.screen("acme.rec", "record")?.capability is ExternalScreen)
    assertNull(r.screen("acme.rec", "missing"))
    assertNull(r.screen("other.plugin", "prefs"))
    // A plugin that is switched off has no screens to open.
    r.disable(p, null)
    assertNull(r.screen("acme.rec", "prefs"))
  }
}
