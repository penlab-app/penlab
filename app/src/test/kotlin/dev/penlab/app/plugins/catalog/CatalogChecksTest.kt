package dev.penlab.app.plugins.catalog

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogChecksTest {
  private val bytes = "a plugin, pretend".toByteArray()
  private val plugin =
    CatalogPlugin(
      packageName = "org.example.p",
      pluginId = "p",
      name = "P",
      summary = "",
      versionCode = 12,
      versionName = "0.3.0",
      url = "https://github.com/penlab-app/plugins/releases/download/t/p.apk",
      sha256 = CatalogChecks.sha256Hex(bytes),
      sizeBytes = bytes.size.toLong(),
      signingCertSha256 = "c".repeat(64),
      minHostApi = 2,
    )

  @Test
  fun `sha256 of a known value`() {
    assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", CatalogChecks.sha256Hex(ByteArray(0)))
    assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", CatalogChecks.sha256Hex("abc".toByteArray()))
  }

  @Test
  fun `the exact file passes`() {
    assertNull(CatalogChecks.verifyDownload(plugin, bytes.size.toLong(), CatalogChecks.sha256Hex(bytes)))
    assertNull(CatalogChecks.verifyDownload(plugin, bytes.size.toLong(), CatalogChecks.sha256Hex(bytes).uppercase()))
  }

  @Test
  fun `a wrong size or hash fails`() {
    assertNotNull(CatalogChecks.verifyDownload(plugin, bytes.size + 1L, CatalogChecks.sha256Hex(bytes)))
    val other = bytes.copyOf().also { it[0] = 'b'.code.toByte() }
    assertNotNull(CatalogChecks.verifyDownload(plugin, other.size.toLong(), CatalogChecks.sha256Hex(other)))
  }

  @Test
  fun `the signer must be among the APK's certificates`() {
    assertTrue(CatalogChecks.signerMatches(plugin, setOf("d".repeat(64), "c".repeat(64))))
    assertFalse(CatalogChecks.signerMatches(plugin, setOf("d".repeat(64))))
    assertFalse(CatalogChecks.signerMatches(plugin, emptySet()))
  }

  @Test
  fun `the button follows the installed versionCode`() {
    assertEquals(CatalogAction.INSTALL, CatalogChecks.action(null, 12, hasLauncher = true))
    assertEquals(CatalogAction.UPDATE, CatalogChecks.action(11, 12, hasLauncher = true))
    assertEquals(CatalogAction.INSTALLED, CatalogChecks.action(12, 12, hasLauncher = false))
    assertEquals(CatalogAction.OPEN, CatalogChecks.action(12, 12, hasLauncher = true))
    // A newer build already installed (a developer's own) is never "updated" down.
    assertEquals(CatalogAction.INSTALLED, CatalogChecks.action(13, 12, hasLauncher = false))
  }

  @Test
  fun `sizes read like Android's`() {
    assertEquals("1 KB", CatalogChecks.sizeLabel(10))
    assertEquals("850 KB", CatalogChecks.sizeLabel(850_000))
    assertEquals("1.2 MB", CatalogChecks.sizeLabel(1_234_567))
    assertEquals("150 MB", CatalogChecks.sizeLabel(150_000_000))
  }

  @Test
  fun `a cancelled install reads calmly`() {
    assertEquals("Install cancelled.", CatalogChecks.installFailure(PackageInstaller.STATUS_FAILURE_ABORTED))
    assertTrue(CatalogChecks.installFailure(PackageInstaller.STATUS_FAILURE_CONFLICT).contains("signature"))
    assertEquals("Android could not install it.", CatalogChecks.installFailure(12345))
  }
}
