package dev.penlab.app.plugins.host

import dev.penlab.sdk.PluginStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The top-bar chips' bookkeeping: who may set what, what is shown, and what goes when a plugin's process dies. */
class PluginStatusStoreTest {
  private val recorder = HostedPlugin("org.example.recorder", "org.example.recorder")
  private val sync = HostedPlugin("org.example.sync", "org.example.sync")
  private val recording = PluginStatus("Recording", elapsedMs = 0L)
  private val syncing = PluginStatus("Syncing", live = false)

  private fun store() = PluginStatusStore<String>()

  @Test
  fun aHostedPluginsStatusIsShownAndReplaced() {
    val s = store()
    s.set(recorder.pluginId, 10, listOf(recorder.packageName), recording, "owner-a")
    assertEquals(listOf(ShownStatus(recorder.pluginId, recorder.packageName, recording)), s.visible(listOf(recorder)))
    val paused = recording.copy(paused = true)
    val replaced = s.set(recorder.pluginId, 10, listOf(recorder.packageName), paused, "owner-a") as PluginStatusStore.SetResult.Set
    assertEquals(recording, replaced.replaced?.status)
    assertEquals(paused, s.visible(listOf(recorder)).single().status)
  }

  @Test
  fun aPluginThatIsNotHostedShowsNothingUntilItIsSwitchedOn() {
    val s = store()
    // Set while PenLab had no screen to check against, or while the plugin was switched off.
    s.set(recorder.pluginId, 10, listOf(recorder.packageName), recording, "owner-a")
    assertTrue(s.visible(emptyList()).isEmpty())
    assertEquals(1, s.visible(listOf(recorder)).size)
  }

  @Test
  fun anotherAppCannotShowOrReplaceAPluginsStatus() {
    val s = store()
    s.set(recorder.pluginId, 10, listOf(recorder.packageName), recording, "owner-a")
    // Another app names the recorder's id: it gets its own entry, which is never shown, and the real one stays.
    s.set(recorder.pluginId, 66, listOf("dev.evil.app"), syncing, "owner-evil")
    assertEquals(recording, s.visible(listOf(recorder)).single().status)
    // And its own id is not a hosted plugin either.
    s.set("dev.evil.app", 66, listOf("dev.evil.app"), syncing, "owner-evil")
    assertEquals(1, s.visible(listOf(recorder)).size)
  }

  @Test
  fun anAppCannotHoldMoreThanItsShare() {
    val s = store()
    repeat(PluginStatusStore.MAX_PER_UID) { s.set("id.$it", 66, listOf("dev.evil.app"), syncing, "o") }
    assertTrue(s.set("id.more", 66, listOf("dev.evil.app"), syncing, "o") is PluginStatusStore.SetResult.Refused)
    // Replacing one it already has is fine, and other apps are not affected.
    assertTrue(s.set("id.0", 66, listOf("dev.evil.app"), recording, "o") is PluginStatusStore.SetResult.Set)
    assertTrue(s.set(recorder.pluginId, 10, listOf(recorder.packageName), recording, "owner-a") is PluginStatusStore.SetResult.Set)
  }

  @Test
  fun clearingAndDeathTakeTheChipDown() {
    val s = store()
    s.set(recorder.pluginId, 10, listOf(recorder.packageName), recording, "owner-a")
    s.set(sync.pluginId, 11, listOf(sync.packageName), syncing, "owner-b")
    assertEquals(2, s.visible(listOf(recorder, sync)).size)

    assertNull(s.clear(sync.pluginId, 66)) // only the app that set it can clear it
    assertEquals(sync.pluginId, s.clear(sync.pluginId, 11)?.pluginId)
    assertFalse(s.isWatched("owner-b"))

    assertEquals(listOf(recorder.pluginId), s.ownerDied("owner-a").map { it.pluginId })
    assertTrue(s.visible(listOf(recorder, sync)).isEmpty())
    assertFalse(s.isWatched("owner-a"))
  }

  @Test
  fun chipsKeepTheirOrderAndAreCapped() {
    val s = store()
    val third = HostedPlugin("org.example.third", "org.example.third")
    s.set(recorder.pluginId, 10, listOf(recorder.packageName), recording, "a")
    s.set(sync.pluginId, 11, listOf(sync.packageName), syncing, "b")
    s.set(third.pluginId, 12, listOf(third.packageName), syncing, "c")
    // An update does not move the first chip to the end.
    s.set(recorder.pluginId, 10, listOf(recorder.packageName), recording.copy(paused = true), "a")
    val shown = s.visible(listOf(recorder, sync, third))
    assertEquals(PluginStatusStore.MAX_SHOWN, shown.size)
    assertEquals(listOf(recorder.pluginId, sync.pluginId), shown.map { it.pluginId })
    // When one ends, the waiting one appears.
    s.clear(recorder.pluginId, 10)
    assertEquals(listOf(sync.pluginId, third.pluginId), s.visible(listOf(recorder, sync, third)).map { it.pluginId })
  }
}
