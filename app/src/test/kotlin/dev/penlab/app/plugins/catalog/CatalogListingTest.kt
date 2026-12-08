package dev.penlab.app.plugins.catalog

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogListingTest {
  private val base = "https://github.com/penlab-app/plugins/releases/download/v1"

  private fun read(o: JSONObject): CatalogListing? = CatalogListingReader.read(o, UrlPolicy.Production)

  private fun image(url: String = "$base/a.png", w: Int = 2560, h: Int = 1600) = JSONObject().put("url", url).put("width", w).put("height", h)

  @Test
  fun `not an object, or nothing usable, is no listing`() {
    assertNull(CatalogListingReader.read(null, UrlPolicy.Production))
    assertNull(CatalogListingReader.read("text", UrlPolicy.Production))
    assertNull(read(JSONObject()))
    assertNull(read(JSONObject().put("tagline", "  ").put("features", JSONArray())))
  }

  @Test
  fun `text is trimmed, white space folded, and capped`() {
    val l = read(JSONObject().put("tagline", "  Two\n  words  ").put("description", JSONArray().put("a  b").put(3).put("").put("c")))!!
    assertEquals("Two words", l.tagline)
    assertEquals(listOf("a b", "c"), l.description)
    assertEquals(100, read(JSONObject().put("tagline", "x".repeat(500)))!!.tagline.length)
  }

  @Test
  fun `one bad field drops only that field`() {
    val l =
      read(
        JSONObject()
          .put("tagline", "Fine")
          .put("features", "not a list")
          .put("whatsNew", JSONObject().put("version", "1.0"))
          .put("updated", "yesterday")
          .put("accent", "blue")
          .put("sourceUrl", "http://example.org"),
      )!!
    assertEquals("Fine", l.tagline)
    assertTrue(l.features.isEmpty())
    assertNull(l.whatsNew)
    assertNull(l.updated)
    assertNull(l.accentArgb)
    assertNull("only https", l.sourceUrl)
  }

  @Test
  fun `permissions need a name and a reason, the label falls back to the name`() {
    val perms =
      JSONArray()
        .put(JSONObject().put("name", "microphone").put("why", "To record."))
        .put(JSONObject().put("name", "network").put("label", "Internet").put("why", "To ask."))
        .put(JSONObject().put("name", "camera"))
        .put("x")
    val l = read(JSONObject().put("permissions", perms))!!
    assertEquals(listOf(PermissionNote("microphone", "Microphone", "To record."), PermissionNote("network", "Internet", "To ask.")), l.permissions)
  }

  @Test
  fun `pictures must come from the plugins repository and have a size`() {
    val shots =
      JSONArray()
        .put(image().put("caption", "Page"))
        .put(image(url = "https://evil.example/a.png"))
        .put(image(url = "https://objects.githubusercontent.com/a.png"))
        .put(image(w = 0))
        .put(JSONObject().put("url", "$base/b.png"))
    val l = read(JSONObject().put("tagline", "t").put("screenshots", shots))!!
    assertEquals(listOf(CatalogImage("$base/a.png", 2560, 1600, "Page")), l.screenshots)
  }

  @Test
  fun `an icon must be square`() {
    assertNull(read(JSONObject().put("tagline", "t").put("icon", image(w = 512, h = 256)))!!.icon)
    assertEquals(512, read(JSONObject().put("icon", image(w = 512, h = 512)))!!.icon!!.width)
  }

  @Test
  fun `at most eight screenshots`() {
    val shots = JSONArray().apply { repeat(12) { put(image()) } }
    assertEquals(8, read(JSONObject().put("screenshots", shots))!!.screenshots.size)
  }

  @Test
  fun `a debug test origin may serve pictures`() {
    val policy = UrlPolicy.withTestOrigin("http://127.0.0.1:8765/index.json")!!
    val l = CatalogListingReader.read(JSONObject().put("icon", image(url = "http://127.0.0.1:8765/icon.png", w = 64, h = 64)), policy)!!
    assertEquals("http://127.0.0.1:8765/icon.png", l.icon!!.url)
  }
}
