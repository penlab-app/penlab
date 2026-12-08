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

  private fun clip(
    url: String = "$base/c-clip-1.mp4",
    poster: String = "$base/c-clip-1.webp",
    w: Int = 960,
    h: Int = 600,
    bytes: Long = 412_345,
    sha: String = "a".repeat(64),
  ) = JSONObject().put("url", url).put("poster", poster).put("width", w).put("height", h).put("bytes", bytes).put("sha256", sha).put("caption", "Lasso a formula")

  @Test
  fun `clips are read with their checks`() {
    val l = read(JSONObject().put("clips", JSONArray().put(clip(sha = "A".repeat(64)))))!!
    assertEquals(listOf(CatalogClip("$base/c-clip-1.mp4", "$base/c-clip-1.webp", 960, 600, 412_345, "a".repeat(64), "Lasso a formula")), l.clips)
  }

  @Test
  fun `a bad clip is dropped and the others kept, at most four`() {
    val bad =
      listOf(
        clip(url = "https://example.org/c.mp4"),
        clip(poster = "https://example.org/c.webp"),
        clip(w = 1920, h = 1080),
        clip(w = 1000, h = 1000),
        clip(w = 0),
        clip(bytes = 2_000_000),
        clip(bytes = 0),
        clip(sha = "a".repeat(63)),
        clip(sha = "a".repeat(65)),
        clip(sha = "g".repeat(64)),
        clip().apply { remove("sha256") },
      )
    bad.forEachIndexed { i, b ->
      val arr = JSONArray().put(b).put(clip(w = 600, h = 960)) // portrait is fine
      assertEquals("bad clip $i", listOf(600 to 960), read(JSONObject().put("clips", arr))!!.clips.map { it.width to it.height })
    }
    val many = JSONArray()
    repeat(6) { many.put(clip()) }
    assertEquals(4, read(JSONObject().put("clips", many))!!.clips.size)
    assertTrue(read(JSONObject().put("tagline", "x").put("clips", "not a list"))!!.clips.isEmpty())
  }
}
