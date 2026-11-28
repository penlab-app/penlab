package dev.penlab.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdatesTest {
  @Test
  fun `version code is the tag's last number`() {
    assertEquals(85, Updates.versionCodeOf("v1.0.85"))
    assertEquals(112, Updates.versionCodeOf("v1.0.112-beta"))
    assertNull(Updates.versionCodeOf("latest"))
  }

  @Test
  fun `latest release picks the apk asset`() {
    val json = """{"tag_name":"v1.0.90","body":"Fixes","assets":[
      {"name":"notes.txt","browser_download_url":"https://x/notes.txt"},
      {"name":"penlab-1.0.90.apk","browser_download_url":"https://x/penlab-1.0.90.apk"}]}"""
    val r = Updates.parseLatest(json)!!
    assertEquals(90, r.versionCode)
    assertEquals("https://x/penlab-1.0.90.apk", r.apkUrl)
    assertEquals("Fixes", r.notes)
  }

  @Test
  fun `no apk or bad json gives null`() {
    assertNull(Updates.parseLatest("""{"tag_name":"v1.0.90","assets":[]}"""))
    assertNull(Updates.parseLatest("not json"))
  }
}
