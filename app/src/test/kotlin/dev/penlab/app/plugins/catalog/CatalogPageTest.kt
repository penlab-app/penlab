package dev.penlab.app.plugins.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogPageTest {
  private fun plugin(summary: String = "One line.", versionName: String = "1.2.31", listing: CatalogListing? = null) =
    CatalogPlugin(
      packageName = "org.example.tick",
      pluginId = "tick",
      name = "Tick",
      summary = summary,
      versionCode = 31,
      versionName = versionName,
      url = "https://github.com/penlab-app/plugins/releases/download/v1/tick.apk",
      sha256 = "a".repeat(64),
      sizeBytes = 5_302_141,
      signingCertSha256 = "b".repeat(64),
      minHostApi = 2,
      listing = listing,
    )

  @Test
  fun `without a listing the card uses the summary and the page has no About`() {
    val p = plugin()
    assertEquals("One line.", CatalogPage.cardLine(p))
    assertTrue(CatalogPage.paragraphs(p).isEmpty())
    assertTrue(CatalogPage.paragraphs(plugin(listing = CatalogListing(tagline = "Short."))).isEmpty())
    assertEquals("", CatalogPage.category(p))
    assertEquals(CatalogPage.Permissions.Unknown, CatalogPage.permissions(p))
    assertNull(CatalogPage.whatsNew(p))
    assertTrue(CatalogPage.paragraphs(plugin(summary = "")).isEmpty())
  }

  @Test
  fun `with a listing the tagline and description win`() {
    val p = plugin(listing = CatalogListing(tagline = "Short.", category = "Recording", description = listOf("A.", "B.")))
    assertEquals("Short.", CatalogPage.cardLine(p))
    assertEquals(listOf("A.", "B."), CatalogPage.paragraphs(p))
    assertEquals("Recording", CatalogPage.category(p))
    assertEquals("One line.", CatalogPage.cardLine(plugin(listing = CatalogListing(category = "Recording"))))
  }

  @Test
  fun `what's new shows only for its own version series`() {
    val news = WhatsNew("1.2", listOf("Page only."))
    assertEquals(news, CatalogPage.whatsNew(plugin(listing = CatalogListing(whatsNew = news))))
    assertNull(CatalogPage.whatsNew(plugin(versionName = "1.3.40", listing = CatalogListing(whatsNew = news))))
    assertNull(CatalogPage.whatsNew(plugin(versionName = "1.20.1", listing = CatalogListing(whatsNew = news))))
    assertTrue(CatalogPage.versionInSeries("1.2", "1.2"))
    assertFalse(CatalogPage.versionInSeries("11.2.3", "1.2"))
  }

  @Test
  fun `permissions are listed, declared none, or left out`() {
    val note = PermissionNote("microphone", "Microphone", "To record.")
    assertEquals(CatalogPage.Permissions.Listed(listOf(note)), CatalogPage.permissions(plugin(listing = CatalogListing(permissions = listOf(note)))))
    assertEquals(CatalogPage.Permissions.None("No permissions."), CatalogPage.permissions(plugin(listing = CatalogListing(noPermissions = "No permissions."))))
    assertEquals(CatalogPage.Permissions.Unknown, CatalogPage.permissions(plugin(listing = CatalogListing(tagline = "t"))))
  }

  @Test
  fun `details carry version, size, date, needs, licence and package`() {
    val p = plugin(listing = CatalogListing(updated = "2026-12-08", requirements = listOf("A", "B"), license = "Free."))
    assertEquals(
      listOf(
        CatalogPage.Fact("Version", "1.2.31"),
        CatalogPage.Fact("On this tablet", "1.1.20"),
        CatalogPage.Fact("Size", "5.3 MB"),
        CatalogPage.Fact("Updated", "8 Dec 2026"),
        CatalogPage.Fact("Needs", listOf("A", "B")),
        CatalogPage.Fact("Licence", "Free."),
        CatalogPage.Fact("Package", "org.example.tick"),
      ),
      CatalogPage.facts(p, installedVersionName = "1.1.20"),
    )
    assertEquals(listOf("Version", "Size", "Package"), CatalogPage.facts(plugin(), "1.2.31").map { it.label })
  }

  @Test
  fun `day labels`() {
    assertEquals("1 Jan 2027", CatalogPage.dayLabel("2027-01-01"))
    assertNull(CatalogPage.dayLabel("2026-13-01"))
    assertNull(CatalogPage.dayLabel("soon"))
  }
}
