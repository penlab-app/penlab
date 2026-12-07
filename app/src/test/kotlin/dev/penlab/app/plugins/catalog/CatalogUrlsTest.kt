package dev.penlab.app.plugins.catalog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogUrlsTest {
  private val p = UrlPolicy.Production
  private val repo = "https://github.com/penlab-app/plugins/releases/download/plugins-1/a.apk"

  @Test
  fun `the index address itself is allowed`() {
    assertTrue(p.allowsListed(UrlPolicy.INDEX_URL))
    assertTrue(p.allowsHop(UrlPolicy.INDEX_URL))
  }

  @Test
  fun `the repository is allowed, with or without the default port`() {
    assertTrue(p.allowsListed(repo))
    assertTrue(p.allowsListed("https://GitHub.com/penlab-app/plugins/releases/download/plugins-1/a.apk"))
    assertTrue(p.allowsListed("https://github.com:443/penlab-app/plugins/releases/download/plugins-1/a.apk"))
  }

  @Test
  fun `look-alikes are refused`() {
    for (url in listOf(
      "http://github.com/penlab-app/plugins/releases/download/plugins-1/a.apk", // not https
      "https://github.com:8443/penlab-app/plugins/a.apk", // another port
      "https://github.com/penlab-app/plugins-evil/a.apk", // prefix trick
      "https://github.com/penlab-app/pluginsx", // no slash after the repo
      "https://github.com/penlab-app/plugins", // the bare repo page, no file
      "https://github.com/penlab-app/penlab/releases/download/v1/a.apk", // another repo of the org
      "https://github.com.evil.com/penlab-app/plugins/a.apk",
      "https://evilgithub.com/penlab-app/plugins/a.apk",
      "https://github.com@evil.com/penlab-app/plugins/a.apk", // user info
      "https://user:pw@github.com/penlab-app/plugins/a.apk",
      "https://github.com./penlab-app/plugins/a.apk", // trailing dot is another name
      "https://github.com/penlab-app/plugins/../penlab/a.apk",
      "https://github.com/penlab-app/plugins/./a.apk",
      "https://github.com/penlab-app/plugins/%2E%2E/penlab/a.apk",
      "https://github.com/penlab-app/plugins%2Fx/a.apk",
      "ftp://github.com/penlab-app/plugins/a.apk",
      "github.com/penlab-app/plugins/a.apk", // not absolute
      "javascript:alert(1)",
      "",
      "not a url at all",
    )) {
      assertFalse(url, p.allowsListed(url))
      assertFalse(url, p.allowsHop(url))
    }
  }

  @Test
  fun `GitHub's file hosts are redirect targets only`() {
    val cdn = "https://release-assets.githubusercontent.com/github-production-release-asset/1/abc?sp=r&sig=x"
    val old = "https://objects.githubusercontent.com/github-production-release-asset-2e65be/1/abc"
    assertTrue(p.allowsHop(cdn))
    assertTrue(p.allowsHop(old))
    assertFalse(p.allowsListed(cdn))
    assertFalse(p.allowsListed(old))
    assertFalse(p.allowsHop("http://release-assets.githubusercontent.com/x"))
    assertFalse(p.allowsHop("https://raw.githubusercontent.com/penlab-app/plugins/main/a.apk"))
    assertFalse(p.allowsHop("https://evil.objects.githubusercontent.com/x"))
  }

  @Test
  fun `a test origin adds its own scheme, host and port only`() {
    val t = UrlPolicy.withTestOrigin("http://localhost:8765/catalog/index.json")!!
    assertTrue(t.allowsListed("http://localhost:8765/catalog/a.apk"))
    assertTrue(t.allowsListed("http://localhost:8765/other.apk"))
    assertTrue(t.allowsListed(repo)) // the real catalog still works
    assertFalse(t.allowsListed("http://localhost:9999/a.apk"))
    assertFalse(t.allowsListed("https://localhost:8765/a.apk"))
    assertFalse(t.allowsListed("http://127.0.0.1:8765/a.apk"))
  }

  @Test
  fun `a test origin must be an http address`() {
    assertNull(UrlPolicy.withTestOrigin("file:///sdcard/index.json"))
    assertNull(UrlPolicy.withTestOrigin("not a url"))
  }
}
