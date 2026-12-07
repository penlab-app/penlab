package dev.penlab.app.plugins.catalog

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogIndexTest {
  private val sha = "a".repeat(64)
  private val cert = "b".repeat(64)
  private val tag = "plugins-2026.12.07"

  /** A valid entry; [change] edits it (put/remove) before it is written. */
  private fun entry(pkg: String = "org.example.wordcount", change: JSONObject.() -> Unit = {}): JSONObject =
    JSONObject()
      .put("packageName", pkg)
      .put("pluginId", "wordcount")
      .put("name", "Word count")
      .put("summary", "Counts the words you wrote.")
      .put("versionCode", 12)
      .put("versionName", "0.3.0")
      .put("apk", "wordcount.apk")
      .put("url", "https://github.com/penlab-app/plugins/releases/download/$tag/wordcount.apk")
      .put("sha256", sha)
      .put("sizeBytes", 1234567)
      .put("signingCertSha256", cert)
      .put("minHostApi", 2)
      .apply(change)

  private fun index(vararg entries: JSONObject, format: Any = 1): String =
    JSONObject()
      .put("formatVersion", format)
      .put("generatedAt", "2026-12-07T10:00:00Z")
      .put("release", tag)
      .put("plugins", JSONArray(entries.toList()))
      .toString()

  private fun ok(json: String, hostApi: Int = 2): CatalogParse.Ok = CatalogIndex.parse(json, hostApi = hostApi) as CatalogParse.Ok

  @Test
  fun `a valid index is read field by field`() {
    val r = ok(index(entry()))
    assertEquals(tag, r.release)
    assertEquals(0, r.skipped)
    val p = r.plugins.single()
    assertEquals("org.example.wordcount", p.packageName)
    assertEquals("wordcount", p.pluginId)
    assertEquals("Word count", p.name)
    assertEquals("Counts the words you wrote.", p.summary)
    assertEquals(12L, p.versionCode)
    assertEquals("0.3.0", p.versionName)
    assertEquals(sha, p.sha256)
    assertEquals(1234567L, p.sizeBytes)
    assertEquals(cert, p.signingCertSha256)
    assertEquals(2, p.minHostApi)
  }

  @Test
  fun `unknown fields are ignored at both levels`() {
    val json = JSONObject(index(entry { put("screenshots", JSONArray().put("x.png")); put("rating", 5) }))
      .put("mirrors", JSONArray())
      .toString()
    assertEquals(1, ok(json).plugins.size)
  }

  @Test
  fun `optional fields fall back`() {
    val r = ok(index(entry { remove("summary"); remove("versionName"); remove("pluginId"); remove("minHostApi") }))
    val p = r.plugins.single()
    assertEquals("", p.summary)
    assertEquals("12", p.versionName)
    assertEquals("", p.pluginId)
    assertEquals(1, p.minHostApi)
  }

  @Test
  fun `hex accepts upper case and colons`() {
    val colons = cert.uppercase().chunked(2).joinToString(":")
    assertEquals(cert, ok(index(entry { put("signingCertSha256", colons) })).plugins.single().signingCertSha256)
  }

  @Test
  fun `malformed entries are skipped, the rest are kept`() {
    val bad =
      listOf(
        entry("no.name") { remove("name") },
        entry("blank.name") { put("name", "   ") },
        entry("bad pkg"),
        entry("nodots"),
        entry("zero.version") { put("versionCode", 0) },
        entry("string.version") { put("versionCode", "12") },
        entry("fraction.version") { put("versionCode", 1.5) },
        entry("short.sha") { put("sha256", "abc") },
        entry("nonhex.sha") { put("sha256", "z".repeat(64)) },
        entry("no.cert") { remove("signingCertSha256") },
        entry("zero.size") { put("sizeBytes", 0) },
        entry("huge.size") { put("sizeBytes", CatalogIndex.MAX_APK_BYTES + 1) },
        entry("text.api") { put("minHostApi", "2") },
        entry("no.url") { remove("url") },
      )
    val r = ok(index(*(bad + entry()).toTypedArray()))
    assertEquals(listOf("org.example.wordcount"), r.plugins.map { it.packageName })
    assertEquals(bad.size, r.skipped)
  }

  @Test
  fun `a non-object entry is skipped`() {
    val json = JSONObject(index(entry())).apply { getJSONArray("plugins").put("oops").put(JSONObject.NULL).put(7) }.toString()
    val r = ok(json)
    assertEquals(1, r.plugins.size)
    assertEquals(3, r.skipped)
  }

  @Test
  fun `entries pointing anywhere but the plugins repository are skipped`() {
    val elsewhere =
      listOf(
        "https://github.com/someone/plugins/releases/download/x/a.apk",
        "https://github.com/penlab-app/plugins-evil/releases/download/x/a.apk",
        "https://github.com.evil.com/penlab-app/plugins/a.apk",
        "https://github.com@evil.com/penlab-app/plugins/a.apk",
        "http://github.com/penlab-app/plugins/releases/download/x/a.apk",
        "https://objects.githubusercontent.com/github-production-release-asset/a.apk",
        "https://gist.githubusercontent.com/x/raw/a.apk",
        "https://github.com/penlab-app/plugins/../other/a.apk",
        "https://github.com/penlab-app/plugins/%2e%2e/other/a.apk",
        "file:///sdcard/a.apk",
      )
    val r = ok(index(*elsewhere.mapIndexed { i, u -> entry("p.n$i") { put("url", u) } }.toTypedArray()))
    assertTrue(r.plugins.isEmpty())
    assertEquals(elsewhere.size, r.skipped)
  }

  @Test
  fun `entries that need a newer bridge are counted, not listed`() {
    val r = ok(index(entry(), entry("org.example.future") { put("minHostApi", 3) }), hostApi = 2)
    assertEquals(listOf("org.example.wordcount"), r.plugins.map { it.packageName })
    assertEquals(1, r.needNewerPenLab)
    assertEquals(0, r.skipped)
  }

  @Test
  fun `the contract example entry is listed by this PenLab`() {
    // The example in the catalog contract says minHostApi 2: it must not be confused with HOST_API_VERSION (1).
    assertEquals(1, (CatalogIndex.parse(index(entry())) as CatalogParse.Ok).plugins.size)
  }

  @Test
  fun `a package listed twice keeps its first entry`() {
    val r = ok(index(entry(), entry { put("versionCode", 99) }))
    assertEquals(12L, r.plugins.single().versionCode)
    assertEquals(1, r.skipped)
  }

  @Test
  fun `PenLab itself is never offered`() {
    val r = CatalogIndex.parse(index(entry("dev.penlab.app")), ownPackage = "dev.penlab.app") as CatalogParse.Ok
    assertTrue(r.plugins.isEmpty())
  }

  @Test
  fun `a newer format asks for a newer PenLab`() {
    assertEquals(CatalogParse.NeedsNewerPenLab, CatalogIndex.parse(index(entry(), format = 2)))
  }

  @Test
  fun `files that are not a catalog are rejected`() {
    assertTrue(CatalogIndex.parse("") is CatalogParse.Rejected)
    assertTrue(CatalogIndex.parse("<html>Not Found</html>") is CatalogParse.Rejected)
    assertTrue(CatalogIndex.parse("[]") is CatalogParse.Rejected)
    assertTrue(CatalogIndex.parse("""{"plugins":[]}""") is CatalogParse.Rejected)
    assertTrue(CatalogIndex.parse("""{"formatVersion":"1","plugins":[]}""") is CatalogParse.Rejected)
    assertTrue(CatalogIndex.parse("""{"formatVersion":0,"plugins":[]}""") is CatalogParse.Rejected)
    assertTrue(CatalogIndex.parse("""{"formatVersion":1}""") is CatalogParse.Rejected)
    assertTrue(CatalogIndex.parse("""{"formatVersion":1,"plugins":{}}""") is CatalogParse.Rejected)
  }

  @Test
  fun `an empty list is a valid catalog`() {
    assertTrue(ok("""{"formatVersion":1,"plugins":[]}""").plugins.isEmpty())
  }

  @Test
  fun `long text is cut and whitespace folded`() {
    val p = ok(index(entry { put("name", "A\n\tname " + "x".repeat(200)); put("summary", "y".repeat(500)) })).plugins.single()
    assertTrue(p.name.startsWith("A name x"))
    assertTrue(p.name.length <= 60)
    assertTrue(p.summary.length <= 160)
  }

  @Test
  fun `a debug test origin lets its own entries in`() {
    val policy = UrlPolicy.withTestOrigin("http://localhost:8765/index.json")!!
    val local = entry { put("url", "http://localhost:8765/wordcount.apk") }
    assertEquals(1, (CatalogIndex.parse(index(local), policy) as CatalogParse.Ok).plugins.size)
    // ... and the normal policy still refuses them.
    assertEquals(0, ok(index(local)).plugins.size)
  }
}
