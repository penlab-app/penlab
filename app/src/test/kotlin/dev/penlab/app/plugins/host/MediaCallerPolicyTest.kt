package dev.penlab.app.plugins.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Who may call the exported media service: only a hosted media plugin, and only as itself. */
class MediaCallerPolicyTest {
  private val audio = MediaPluginRef("org.example.recorder", "org.example.recorder")
  private val other = MediaPluginRef("com.other.rec", "com.other.pkg")
  private val hosted = listOf(audio, other)

  @Test
  fun aHostedPluginMayCallAsItself() {
    assertEquals(audio, MediaCallerPolicy.resolve(listOf("org.example.recorder"), "org.example.recorder", hosted))
    // A UID can hold several packages (shared UID): any of them may be the plugin's.
    assertEquals(other, MediaCallerPolicy.resolve(listOf("x.y", "com.other.pkg"), "com.other.rec", hosted))
  }

  @Test
  fun anEnabledPluginCannotSpeakAsAnother() {
    assertNull(MediaCallerPolicy.resolve(listOf("com.other.pkg"), "org.example.recorder", hosted))
  }

  @Test
  fun anAppThatIsNotAPluginIsRefused() {
    assertNull(MediaCallerPolicy.resolve(listOf("dev.evil.app"), "org.example.recorder", hosted))
    assertNull(MediaCallerPolicy.resolve(listOf("dev.evil.app"), "dev.evil.app", hosted))
  }

  @Test
  fun aPluginThatIsOffOrCrashedIsNotInTheListAndIsRefused() {
    assertNull(MediaCallerPolicy.resolve(listOf("org.example.recorder"), "org.example.recorder", emptyList()))
    assertNull(MediaCallerPolicy.resolve(listOf("org.example.recorder"), "org.example.recorder", listOf(other)))
  }

  @Test
  fun anUnknownCallerWithNoVisiblePackageIsRefused() {
    assertNull(MediaCallerPolicy.resolve(emptyList(), "org.example.recorder", hosted))
  }

  @Test
  fun aPluginIdThatIsAPrefixOrCaseVariantDoesNotMatch() {
    assertNull(MediaCallerPolicy.resolve(listOf("org.example.recorder"), "org.example", hosted))
    assertNull(MediaCallerPolicy.resolve(listOf("org.example.recorder"), "ORG.EXAMPLE.RECORDER", hosted))
  }
}
