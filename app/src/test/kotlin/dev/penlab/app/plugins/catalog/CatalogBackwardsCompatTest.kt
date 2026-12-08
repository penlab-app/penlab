package dev.penlab.app.plugins.catalog

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.penlab.app.plugins.catalog.legacy.CatalogIndex as CatalogIndexV014
import dev.penlab.app.plugins.catalog.legacy.CatalogParse as CatalogParseV014

/**
 * index.json files with store pages must still work on the PenLab releases already out there, and today's PenLab
 * must still read the files made before store pages existed.
 *
 * `catalog/index-with-store.json` was written by the plugins repository's real `tools/make-index.py` (its
 * build_index, run on a made-up repo of three plugins with fake APKs): one with a full listing, icon and screenshot;
 * one whose "what's new" is for another version (left out by the script); one with no listing at all. That repository's
 * `tools/catalog-fixture.py` writes it again after a change to the script. The 0.1.3 /
 * 0.1.4 reader is a frozen copy in `legacy/` (PenLab 0.1.2 and older have no catalog at all).
 */
class CatalogBackwardsCompatTest {
  private val withStore: String = javaClass.classLoader!!.getResource("catalog/index-with-store.json")!!.readText()

  @Test
  fun `PenLab 0_1_4 reads an index with store pages and lists every plugin`() {
    val r = CatalogIndexV014.parse(withStore, hostApi = 2) as CatalogParseV014.Ok
    assertEquals(0, r.skipped)
    assertEquals(0, r.needNewerPenLab)
    assertEquals(listOf("Word count", "Metronome", "Plain"), r.plugins.map { it.name })
    // A manifest without a summary gets the listing's tagline there, so old PenLabs show a line too.
    assertEquals(
      listOf("Counts the words you wrote on each page.", "Ticks while you practise.", "A plugin without a store listing."),
      r.plugins.map { it.summary },
    )
  }

  @Test
  fun `the install fields are the same for both readers`() {
    val old = (CatalogIndexV014.parse(withStore, hostApi = 2) as CatalogParseV014.Ok).plugins
    val new = (CatalogIndex.parse(withStore, hostApi = 2) as CatalogParse.Ok).plugins
    assertEquals(old.size, new.size)
    old.zip(new).forEach { (o, n) ->
      assertEquals(o.packageName, n.packageName)
      assertEquals(o.url, n.url)
      assertEquals(o.sha256, n.sha256)
      assertEquals(o.sizeBytes, n.sizeBytes)
      assertEquals(o.signingCertSha256, n.signingCertSha256)
      assertEquals(o.versionCode, n.versionCode)
      assertEquals(o.minHostApi, n.minHostApi)
    }
  }

  @Test
  fun `today's PenLab reads the store pages`() {
    val plugins = (CatalogIndex.parse(withStore, hostApi = 2) as CatalogParse.Ok).plugins
    val words = plugins[0].listing!!
    assertEquals("Writing", words.category)
    assertEquals(2, words.description.size)
    assertEquals("Needs no permissions.", words.noPermissions)
    assertEquals(WhatsNew("0.3", listOf("Counts a selection too.")), words.whatsNew)
    assertEquals(512, words.icon!!.width)
    assertEquals("The count under the page", words.screenshots.single().caption)
    assertEquals("2026-12-08", words.updated)
    assertEquals(0xFF3366CC.toInt(), words.accentArgb)
    assertNull("stale notes are left out by make-index", plugins[1].listing!!.whatsNew)
    assertNull(plugins[2].listing)
  }

  @Test
  fun `an index from before store pages reads as before, with no listings`() {
    val old = JSONObject(withStore)
    val list = old.getJSONArray("plugins")
    for (i in 0 until list.length()) list.getJSONObject(i).remove("store")
    val plugins = (CatalogIndex.parse(old.toString(), hostApi = 2) as CatalogParse.Ok).plugins
    assertEquals(3, plugins.size)
    assertTrue(plugins.all { it.listing == null })
    assertEquals("Ticks while you practise.", CatalogPage.cardLine(plugins[1]))
  }

  @Test
  fun `a broken store object costs neither reader the plugin`() {
    val broken = JSONObject(withStore)
    val list = broken.getJSONArray("plugins")
    list.getJSONObject(0).put("store", "not an object")
    list.getJSONObject(1).put("store", JSONObject().put("tagline", 5).put("screenshots", "x").put("permissions", JSONArray().put(7)))
    list.getJSONObject(2).put("store", JSONArray())
    val json = broken.toString()
    assertEquals(3, (CatalogIndexV014.parse(json, hostApi = 2) as CatalogParseV014.Ok).plugins.size)
    val plugins = (CatalogIndex.parse(json, hostApi = 2) as CatalogParse.Ok).plugins
    assertEquals(3, plugins.size)
    assertNull(plugins[0].listing)
    assertNull("nothing usable left", plugins[1].listing)
    assertNull(plugins[2].listing)
  }

  /**
   * Example clips (docs/plugins/store-clips.md) are a new key inside `store`. The fixture comes from the real
   * make-index.py, which does not write clips yet, so they are added here in the documented shape.
   */
  @Test
  fun `store clips change nothing for PenLab 0_1_4 and are read by today's PenLab`() {
    val withClips = JSONObject(withStore)
    val tag = "https://github.com/penlab-app/plugins/releases/download/v20261208-0000000"
    val clip =
      JSONObject()
        .put("url", "$tag/wordcount-clip-1.mp4")
        .put("poster", "$tag/wordcount-clip-1.webp")
        .put("width", 960)
        .put("height", 600)
        .put("bytes", 412345)
        .put("sha256", "b".repeat(64))
        .put("caption", "Counting as you write")
    withClips.getJSONArray("plugins").getJSONObject(0).getJSONObject("store").put("clips", JSONArray().put(clip))
    val json = withClips.toString()
    val old = (CatalogIndexV014.parse(json, hostApi = 2) as CatalogParseV014.Ok).plugins
    val before = (CatalogIndexV014.parse(withStore, hostApi = 2) as CatalogParseV014.Ok).plugins
    assertEquals(before, old)
    val words = (CatalogIndex.parse(json, hostApi = 2) as CatalogParse.Ok).plugins[0].listing!!
    assertEquals("Counting as you write", words.clips.single().caption)
    assertEquals("The count under the page", words.screenshots.single().caption)
  }

  @Test
  fun `the fixture is still format 1`() {
    assertEquals(1, JSONObject(withStore).getInt("formatVersion"))
    assertNotNull(JSONObject(withStore).getJSONArray("plugins").getJSONObject(0).optJSONObject("store"))
  }
}
