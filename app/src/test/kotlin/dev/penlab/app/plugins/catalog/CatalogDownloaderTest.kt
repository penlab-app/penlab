package dev.penlab.app.plugins.catalog

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The downloader against a real HTTP server on 127.0.0.1 (the JDK's), through the debug test-origin policy:
 * redirects followed by hand and checked, size and hash enforced, nothing left behind on failure, cancel.
 */
class CatalogDownloaderTest {
  @get:Rule val tmp = TemporaryFolder()

  private lateinit var server: HttpServer
  private lateinit var other: HttpServer
  private lateinit var base: String
  private lateinit var dir: File
  private val apk = ByteArray(300_000) { (it * 31 % 251).toByte() }

  private fun send(ex: HttpExchange, code: Int, body: ByteArray = ByteArray(0), location: String? = null) {
    location?.let { ex.responseHeaders.add("Location", it) }
    ex.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
    if (body.isNotEmpty()) ex.responseBody.use { it.write(body) } else ex.close()
  }

  @Before
  fun start() {
    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    other = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    base = "http://127.0.0.1:${server.address.port}"
    val otherBase = "http://127.0.0.1:${other.address.port}"
    server.createContext("/apk") { send(it, 200, apk) }
    server.createContext("/hop1") { send(it, 302, location = "/hop2") } // relative Location
    server.createContext("/hop2") { send(it, 302, location = "$base/apk") }
    server.createContext("/loop") { send(it, 302, location = "/loop") }
    server.createContext("/elsewhere") { send(it, 302, location = "$otherBase/apk") }
    server.createContext("/index.json") { send(it, 200, """{"formatVersion":1,"plugins":[]}""".toByteArray()) }
    server.createContext("/latest/index.json") { send(it, 302, location = "/index.json") }
    server.createContext("/big.json") { send(it, 200, ByteArray(CatalogIndex.MAX_INDEX_BYTES.toInt() + 1) { ' '.code.toByte() }) }
    server.createContext("/missing.json") { send(it, 404) }
    other.createContext("/apk") { send(it, 200, apk) }
    server.start()
    other.start()
    dir = tmp.newFolder("apks")
  }

  @After
  fun stop() {
    server.stop(0)
    other.stop(0)
  }

  private val policy get() = UrlPolicy.withTestOrigin("$base/index.json")!!

  private fun plugin(path: String, bytes: ByteArray = apk, size: Long = bytes.size.toLong()) =
    CatalogPlugin(
      packageName = "org.example.p",
      pluginId = "p",
      name = "P",
      summary = "",
      versionCode = 1,
      versionName = "1",
      url = "$base$path",
      sha256 = CatalogChecks.sha256Hex(bytes),
      sizeBytes = size,
      signingCertSha256 = "c".repeat(64),
      minHostApi = 2,
    )

  private fun assertNothingLeft() = assertTrue(dir.listFiles().orEmpty().joinToString { it.name }, dir.listFiles().orEmpty().isEmpty())

  @Test
  fun `store pictures follow checked redirects and are capped in size`() {
    val d = CatalogDownloader(policy)
    assertArrayEquals(apk, d.fetchImage("$base/hop1"))
    assertEquals(null, d.fetchImage("$base/apk", maxBytes = 1000)) // bigger than allowed
    assertEquals(null, d.fetchImage("$base/elsewhere")) // a redirect off the allowed origin
    assertEquals(null, d.fetchImage("https://evil.example/a.png")) // never listed
    assertEquals(null, d.fetchImage("$base/missing.json")) // 404: just no picture
  }

  @Test
  fun `a redirect chain is followed and the exact file kept`() {
    val r = CatalogDownloader(policy).downloadApk(plugin("/hop1"), dir) {}
    val file = (r as ApkDownload.Ok).file
    assertArrayEquals(apk, file.readBytes())
    assertEquals("${CatalogChecks.sha256Hex(apk)}.apk", file.name)
    assertEquals(listOf(file.name), dir.list()!!.toList()) // no .part left
  }

  @Test
  fun `a redirect to another origin is refused`() {
    assertTrue(CatalogDownloader(policy).downloadApk(plugin("/elsewhere"), dir) {} is ApkDownload.Failed)
    assertNothingLeft()
  }

  @Test
  fun `endless redirects give up`() {
    assertTrue(CatalogDownloader(policy).downloadApk(plugin("/loop"), dir) {} is ApkDownload.Failed)
  }

  @Test
  fun `a file bigger than listed is stopped and removed`() {
    assertTrue(CatalogDownloader(policy).downloadApk(plugin("/apk", size = apk.size - 1L), dir) {} is ApkDownload.Failed)
    assertNothingLeft()
  }

  @Test
  fun `a file smaller than listed is removed`() {
    assertTrue(CatalogDownloader(policy).downloadApk(plugin("/apk", size = apk.size + 1L), dir) {} is ApkDownload.Failed)
    assertNothingLeft()
  }

  @Test
  fun `a wrong hash is removed`() {
    val other = apk.copyOf().also { it[0] = (it[0] + 1).toByte() }
    assertTrue(CatalogDownloader(policy).downloadApk(plugin("/apk", bytes = other), dir) {} is ApkDownload.Failed)
    assertNothingLeft()
  }

  @Test
  fun `cancel during the download leaves nothing`() {
    val d = CatalogDownloader(policy)
    assertEquals(ApkDownload.Cancelled, d.downloadApk(plugin("/apk"), dir) { d.cancel() })
    assertNothingLeft()
  }

  @Test
  fun `a cancel before the download starts still counts`() {
    val d = CatalogDownloader(policy)
    d.cancel()
    assertEquals(ApkDownload.Cancelled, d.downloadApk(plugin("/apk"), dir) {})
    assertNothingLeft()
  }

  @Test
  fun `the production policy refuses a local address outright`() {
    assertTrue(CatalogDownloader(UrlPolicy.Production).downloadApk(plugin("/apk"), dir) {} is ApkDownload.Failed)
    assertTrue(CatalogDownloader(UrlPolicy.Production).fetchIndex("$base/index.json") is IndexFetch.Failed)
  }

  @Test
  fun `the index is fetched through a redirect`() {
    val r = CatalogDownloader(policy).fetchIndex("$base/latest/index.json")
    assertTrue((r as IndexFetch.Ok).json.contains("formatVersion"))
  }

  @Test
  fun `a missing index is not published, not an error`() {
    assertEquals(IndexFetch.NotPublished, CatalogDownloader(policy).fetchIndex("$base/missing.json"))
  }

  @Test
  fun `an index over the cap is refused`() {
    assertTrue(CatalogDownloader(policy).fetchIndex("$base/big.json") is IndexFetch.Failed)
  }

  // ---- Store clips ------------------------------------------------------------------------------------------------

  private val clipBytes = ByteArray(40_000) { (it * 7 % 253).toByte() }

  private fun clip(path: String, bytes: ByteArray = clipBytes, size: Long = bytes.size.toLong()) =
    CatalogClip(url = "$base$path", poster = "$base/poster.webp", width = 960, height = 600, bytes = size, sha256 = CatalogChecks.sha256Hex(bytes))

  private fun serveClip() {
    server.createContext("/clip.mp4") { send(it, 200, clipBytes) }
    server.createContext("/cliphop") { send(it, 302, location = "/clip.mp4") }
  }

  @Test
  fun `a clip is kept only as the listed file, named by its hash`() {
    serveClip()
    val c = clip("/cliphop")
    val f = CatalogDownloader(policy).downloadClip(c, dir)!!
    assertEquals("${c.sha256}.mp4", f.name)
    assertArrayEquals(clipBytes, f.readBytes())
    assertEquals(listOf(f.name), dir.listFiles()!!.map { it.name })
  }

  @Test
  fun `a clip with the wrong hash, size or host leaves nothing`() {
    serveClip()
    val d = CatalogDownloader(policy)
    assertEquals(null, d.downloadClip(clip("/clip.mp4", bytes = ByteArray(40_000)), dir))
    assertEquals(null, d.downloadClip(clip("/clip.mp4", size = 39_999), dir))
    assertEquals(null, d.downloadClip(clip("/clip.mp4", size = 40_001), dir))
    assertEquals(null, d.downloadClip(clip("/elsewhere"), dir))
    assertEquals(null, CatalogDownloader(UrlPolicy.Production).downloadClip(clip("/clip.mp4"), dir))
    assertNothingLeft()
  }

  @Test
  fun `a clip already downloaded is reused only while it still matches`() {
    serveClip()
    val c = clip("/clip.mp4")
    val f = CatalogDownloader(policy).downloadClip(c, dir)!!
    server.removeContext("/clip.mp4")
    assertEquals(f, CatalogDownloader(policy).downloadClip(c, dir)) // no network needed
    f.writeBytes(ByteArray(clipBytes.size)) // same size, other bytes
    assertEquals(null, CatalogDownloader(policy).downloadClip(c, dir))
    assertNothingLeft()
  }
}
