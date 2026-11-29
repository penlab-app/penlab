package dev.penlab.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
  @Test
  fun `version is the tag without its v`() {
    assertEquals("0.1.0", Updates.versionOf("v0.1.0"))
    assertEquals("0.2.0-beta.1", Updates.versionOf("v0.2.0-beta.1"))
    assertNull(Updates.versionOf("latest"))
  }

  @Test
  fun `versions compare the semantic-versioning way`() {
    assertTrue(Updates.compareVersions("0.1.1", "0.1.0") > 0)
    assertTrue(Updates.compareVersions("0.10.0", "0.9.9") > 0) // numbers, not text
    assertTrue(Updates.compareVersions("0.2.0", "0.2.0-beta.1") > 0) // the release beats its beta
    assertTrue(Updates.compareVersions("0.2.0-beta.2", "0.2.0-beta.1") > 0)
    assertEquals(0, Updates.compareVersions("0.1.0+3.abc1234", "0.1.0")) // a dev build past the tag
    assertTrue(Updates.compareVersions("0.1.0", "garbage") > 0)
  }

  @Test
  fun `a dev build past a tag is not offered that same release again`() {
    val r = Updates.Release("v0.1.0", "0.1.0", "https://x/a.apk", "")
    assertFalse(Updates.isNewer(r, "0.1.0+4.abc1234"))
    assertTrue(Updates.isNewer(r, "0.0.0+90.abc1234"))
    assertTrue(Updates.isNewer(Updates.Release("v0.1.1", "0.1.1", "https://x/b.apk", ""), "0.1.0"))
  }

  @Test
  fun `latest release picks the apk asset`() {
    val json = """{"tag_name":"v0.1.0","body":"Fixes","assets":[
      {"name":"notes.txt","browser_download_url":"https://x/notes.txt"},
      {"name":"penlab-0.1.0.apk","browser_download_url":"https://x/penlab-0.1.0.apk"}]}"""
    val r = Updates.parseLatest(json)!!
    assertEquals("0.1.0", r.version)
    assertEquals("https://x/penlab-0.1.0.apk", r.apkUrl)
    assertEquals("Fixes", r.notes)
  }

  @Test
  fun `no apk or bad json gives null`() {
    assertNull(Updates.parseLatest("""{"tag_name":"v0.1.0","assets":[]}"""))
    assertNull(Updates.parseLatest("not json"))
  }

  private val hour = 60L * 60 * 1000

  @Test
  fun `automatic check runs when never checked or long enough ago`() {
    assertTrue(Updates.shouldAutoCheck(nowMs = 1_000 * hour, lastMs = 0))
    assertTrue(Updates.shouldAutoCheck(nowMs = 1_000 * hour, lastMs = 1_000 * hour - 20 * hour))
    assertTrue(Updates.shouldAutoCheck(nowMs = 1_000 * hour, lastMs = 1_000 * hour - 48 * hour))
  }

  @Test
  fun `automatic check waits when the last one was recent`() {
    assertFalse(Updates.shouldAutoCheck(nowMs = 1_000 * hour, lastMs = 1_000 * hour))
    assertFalse(Updates.shouldAutoCheck(nowMs = 1_000 * hour, lastMs = 1_000 * hour - 19 * hour))
  }

  @Test
  fun `automatic check runs when the clock went backwards`() {
    assertTrue(Updates.shouldAutoCheck(nowMs = 500 * hour, lastMs = 1_000 * hour))
  }

  @Test
  fun `a release is announced once`() {
    assertTrue(Updates.shouldAnnounce("v0.1.2", null))
    assertTrue(Updates.shouldAnnounce("v0.1.3", "v0.1.2"))
    assertFalse(Updates.shouldAnnounce("v0.1.2", "v0.1.2"))
  }
}
