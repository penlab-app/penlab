package dev.penlab.app.plugins.catalog

import dev.penlab.app.plugins.catalog.CatalogController.NoteKind
import dev.penlab.app.plugins.catalog.CatalogStore.Button
import dev.penlab.app.plugins.catalog.CatalogStore.CheckState
import dev.penlab.app.plugins.catalog.CatalogStore.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogStoreTest {
  private fun plugin(
    pkg: String,
    name: String,
    category: String = "",
    tagline: String = "",
    features: List<String> = emptyList(),
    summary: String = "",
    versionName: String = "1.2.31",
    whatsNew: WhatsNew? = null,
  ) = CatalogPlugin(
    packageName = pkg,
    pluginId = pkg.substringAfterLast('.'),
    name = name,
    summary = summary,
    versionCode = 31,
    versionName = versionName,
    url = "https://github.com/penlab-app/plugins/releases/download/v1/x.apk",
    sha256 = "a".repeat(64),
    sizeBytes = 5_302_141,
    signingCertSha256 = "b".repeat(64),
    minHostApi = 2,
    listing = if (category.isEmpty() && tagline.isEmpty() && features.isEmpty() && whatsNew == null) null
    else CatalogListing(tagline = tagline, category = category, features = features, whatsNew = whatsNew),
  )

  private val audio = plugin("dev.penlab.audio", "Lecture audio", "Recording", "Record the lecture as you write.", listOf("Tap any ink to play from the moment it was written"))
  private val recorder = plugin("dev.penlab.recorder", "Screen recorder", "Recording", "Record your page as sharp video.", listOf("Pause and resume into one file"))
  private val bg = plugin("dev.penlab.bg", "Remove background", "Images", "Lift the subject out of a photo.")
  private val bare = plugin("org.example.bare", "Bare", summary = "No listing at all.")
  private val all = listOf(audio, recorder, bg, bare)

  @Test
  fun `search matches every word in name, line, category or features, any case and order`() {
    assertTrue(CatalogStore.matches(audio, ""))
    assertTrue(CatalogStore.matches(audio, "  "))
    assertTrue(CatalogStore.matches(audio, "LECTURE"))
    assertTrue(CatalogStore.matches(audio, "rec lect")) // category + name
    assertTrue(CatalogStore.matches(recorder, "resume")) // a feature line
    assertTrue(CatalogStore.matches(bg, "photo")) // the tagline
    assertTrue(CatalogStore.matches(bare, "listing")) // summary of an entry without a listing
    assertFalse(CatalogStore.matches(audio, "lecture video"))
    assertEquals(listOf(audio, recorder), CatalogStore.visible(all, null, "record"))
  }

  @Test
  fun `categories are All then alphabetical, counted under the query, and kept at zero`() {
    assertEquals(
      listOf(CatalogStore.Category(null, 4), CatalogStore.Category("Images", 1), CatalogStore.Category("Recording", 2)),
      CatalogStore.categories(all),
    )
    assertEquals(
      listOf(CatalogStore.Category(null, 1), CatalogStore.Category("Images", 0), CatalogStore.Category("Recording", 1)),
      CatalogStore.categories(all, "pause"),
    )
  }

  @Test
  fun `a category filters, combines with search, and falls back to All when it is gone`() {
    assertEquals(listOf(audio, recorder), CatalogStore.visible(all, "recording", ""))
    assertEquals(listOf(recorder), CatalogStore.visible(all, "Recording", "screen"))
    assertTrue(CatalogStore.visible(all, "Images", "lecture").isEmpty())
    assertEquals("Images", CatalogStore.validCategory(all, "Images"))
    assertNull(CatalogStore.validCategory(listOf(audio), "Images"))
    assertNull(CatalogStore.validCategory(all, null))
  }

  @Test
  fun `three columns where they fit, then two, then one`() {
    assertEquals(3, CatalogStore.columns(900f, 12f))
    assertEquals(2, CatalogStore.columns(600f, 12f))
    assertEquals(1, CatalogStore.columns(400f, 12f))
  }

  @Test
  fun `two chips and the rest counted`() {
    assertEquals(listOf("a", "b") to 1, CatalogStore.chips(listOf("a", "b", "c")))
    assertEquals(listOf("a") to 0, CatalogStore.chips(listOf("a")))
    assertEquals(emptyList<String>() to 0, CatalogStore.chips(emptyList<String>()))
  }

  @Test
  fun `the button follows the install step, then failure, then what is installed`() {
    fun b(action: CatalogAction, step: InstallStep? = null, failed: Boolean = false, settings: Boolean = false) =
      CatalogStore.button(action, "1.2.31", step, failed, settings)
    assertEquals(Button.Get, b(CatalogAction.INSTALL))
    assertEquals(Button.Update("1.2.31"), b(CatalogAction.UPDATE))
    assertEquals(Button.Downloading, b(CatalogAction.INSTALL, InstallStep.Downloading))
    assertEquals(Button.Checking, b(CatalogAction.UPDATE, InstallStep.Checking(1)))
    assertEquals(Button.Installing, b(CatalogAction.INSTALL, InstallStep.WithAndroid))
    assertEquals(Button.Retry, b(CatalogAction.INSTALL, failed = true))
    assertEquals(Button.Retry, b(CatalogAction.UPDATE, failed = true))
    // Installed: its own settings first, then its own screen, else its row in Settings › Plugins. Never a dead pill.
    assertEquals(Button.Settings, b(CatalogAction.OPEN, settings = true))
    assertEquals(Button.Settings, b(CatalogAction.INSTALLED, settings = true))
    assertEquals(Button.Open, b(CatalogAction.OPEN))
    assertEquals(Button.Manage, b(CatalogAction.INSTALLED))
  }

  @Test
  fun `only a refused or failed try that left nothing installed offers Retry`() {
    assertTrue(CatalogStore.failed(NoteKind.ERROR, CatalogAction.INSTALL))
    assertTrue(CatalogStore.failed(NoteKind.WARNING, CatalogAction.UPDATE))
    assertFalse(CatalogStore.failed(NoteKind.INFO, CatalogAction.INSTALL)) // cancelled: calm, Get again
    assertFalse(CatalogStore.failed(NoteKind.DONE, CatalogAction.INSTALLED))
    // Installed with another key than listed: on the tablet (kept off), so no Retry.
    assertFalse(CatalogStore.failed(NoteKind.WARNING, CatalogAction.INSTALLED))
    assertFalse(CatalogStore.failed(null, CatalogAction.INSTALL))
  }

  @Test
  fun `button words and what TalkBack reads`() {
    assertEquals("Get", CatalogStore.label(Button.Get))
    assertEquals("Update to 1.0.31", CatalogStore.label(Button.Update("1.0.31")))
    assertEquals("Settings", CatalogStore.label(Button.Settings))
    assertEquals("Settings", CatalogStore.label(Button.Manage))
    assertEquals("Retry", CatalogStore.label(Button.Retry))
    assertEquals("Get Tick, 5.3 MB", CatalogStore.description(Button.Get, "Tick", 5_302_141))
    assertEquals("Update Tick to 1.0.31, 5.3 MB", CatalogStore.description(Button.Update("1.0.31"), "Tick", 5_302_141))
    assertEquals("Show Tick in Settings, Plugins", CatalogStore.description(Button.Manage, "Tick", 1))
    assertFalse(CatalogStore.acts(Button.Checking))
    assertFalse(CatalogStore.acts(Button.Installing))
    assertTrue(CatalogStore.acts(Button.Downloading)) // tapping it cancels
  }

  @Test
  fun `status lines`() {
    val news = plugin("p.q", "Q", category = "X", versionName = "1.0.31", whatsNew = WhatsNew("1.0", listOf("It won't start while recording.", "Second.")))
    assertEquals("New in 1.0 · It won't start while recording.", CatalogStore.whatsNewLine(news))
    assertNull(CatalogStore.whatsNewLine(plugin("p.r", "R", category = "X", versionName = "1.1.0", whatsNew = WhatsNew("1.0", listOf("Old.")))))
    assertEquals("1.2.31 · installed", CatalogStore.installedLine("1.2.31", switchedOff = false))
    assertEquals("1.2.31 · installed · switched off", CatalogStore.installedLine("1.2.31", switchedOff = true))
    assertEquals("installed", CatalogStore.installedLine(null, switchedOff = false))
    assertEquals("1.2.28 → 1.2.31", CatalogStore.updateLine("1.2.28", "1.2.31"))
    assertNull(CatalogStore.updateLine(null, "1.2.31"))
    assertEquals("2.2 of 5.3 MB", CatalogStore.downloadedLine(0.42f, 5_302_141))
    assertEquals("0.0 of 5.3 MB", CatalogStore.downloadedLine(0f, 5_302_141))
    assertEquals("400 of 850 KB", CatalogStore.downloadedLine(400f / 850f, 850_000))
  }

  @Test
  fun `checks tick in order, and an unread signer is not ticked`() {
    fun states(step: InstallStep.Checking) = CatalogStore.checkLines(5_302_141, step).map { it.second }
    assertEquals("Size: 5,302,141 bytes", CatalogStore.checkLines(5_302_141, InstallStep.Checking(0)).first().first)
    assertEquals(listOf(CheckState.RUNNING, CheckState.WAITING, CheckState.WAITING), states(InstallStep.Checking(0)))
    assertEquals(listOf(CheckState.PASSED, CheckState.PASSED, CheckState.RUNNING), states(InstallStep.Checking(2)))
    assertEquals(listOf(CheckState.PASSED, CheckState.PASSED, CheckState.PASSED), states(InstallStep.Checking(3)))
    val later = InstallStep.Checking(2, signerAfterInstall = true)
    assertEquals(listOf(CheckState.PASSED, CheckState.PASSED, CheckState.LATER), states(later))
    assertEquals("Signing certificate: checked after install", CatalogStore.checkLines(1, later).last().first)
  }

  @Test
  fun `permission marks come from the manifest names`() {
    assertEquals(Mark.MICROPHONE, CatalogStore.permissionMark("microphone"))
    assertEquals(Mark.NOTIFICATIONS, CatalogStore.permissionMark("notifications"))
    assertEquals(Mark.SCREEN, CatalogStore.permissionMark("screen capture"))
    assertEquals(Mark.INTERNET, CatalogStore.permissionMark("network"))
    assertEquals(Mark.FILES, CatalogStore.permissionMark("audio files"))
    assertEquals(Mark.SHIELD, CatalogStore.permissionMark("something new"))
  }

  @Test
  fun `feature marks for the real listings, with a plain check when nothing fits`() {
    assertEquals(Mark.PAGE, CatalogStore.featureMark("Records only the page, without the toolbar or notifications"))
    assertEquals(Mark.SCREEN, CatalogStore.featureMark("Up to the tablet's full resolution at 60 frames a second"))
    assertEquals(Mark.MICROPHONE, CatalogStore.featureMark("Records your voice with the video"))
    assertEquals(Mark.PAUSE, CatalogStore.featureMark("Pause and resume into one file"))
    assertEquals(Mark.NOTIFICATIONS, CatalogStore.featureMark("Controls in PenLab's top bar, the notification and a quick-settings tile"))
    assertEquals(Mark.SHIELD, CatalogStore.featureMark("Keeps a playable video after a crash"))
    assertEquals(Mark.OFFLINE, CatalogStore.featureMark("Works without a connection once the model is downloaded"))
    assertEquals(Mark.KEY, CatalogStore.featureMark("Works with your own API keys"))
    assertEquals(Mark.MATHS, CatalogStore.featureMark("Reads a selected handwritten formula into LaTeX, offline"))
    assertEquals(Mark.IMPORT, CatalogStore.featureMark("Imports .sdocx files from PenLab's Import menu"))
    // "ai" must be a word: "again" or "paint" do not make a line about AI.
    assertEquals(Mark.MICROPHONE, CatalogStore.featureMark("Records from PenLab's top bar while you write"))
    assertEquals(Mark.CLOCK, CatalogStore.featureMark("Playback speed, 10-second skips, rename, and delete with undo"))
    assertEquals(Mark.CHECK, CatalogStore.featureMark("Try again with paint"))
  }
}

class InstallQueueTest {
  @Test
  fun `plugins go one at a time, in order, and a failure does not stop the rest`() {
    val q = InstallQueue(listOf("a", "b", "c", "a"))
    assertEquals(3, q.total)
    assertEquals("a", q.advance())
    q.record("a", InstallQueue.Outcome.INSTALLED)
    assertEquals("b", q.advance())
    q.record("b", InstallQueue.Outcome.FAILED)
    assertFalse(q.finished)
    assertEquals("c", q.advance())
    q.record("c", InstallQueue.Outcome.INSTALLED)
    assertNull(q.advance())
    assertTrue(q.finished)
    assertEquals(3, q.done)
    assertEquals("2 installed, 1 failed: Retry is on its card.", q.summary())
  }

  @Test
  fun `stop counts the rest as cancelled`() {
    val q = InstallQueue(listOf("a", "b", "c"))
    q.advance()
    q.record("a", InstallQueue.Outcome.INSTALLED)
    q.advance()
    q.stop()
    q.record("b", InstallQueue.Outcome.CANCELLED)
    assertNull(q.advance())
    assertTrue(q.finished)
    assertEquals(InstallQueue.Outcome.CANCELLED, q.outcome("c"))
    assertEquals("1 installed, 2 cancelled.", q.summary())
  }

  @Test
  fun `one outcome per plugin, and summaries`() {
    val q = InstallQueue(listOf("a", "b"))
    q.advance()
    q.record("a", InstallQueue.Outcome.INSTALLED)
    q.record("a", InstallQueue.Outcome.FAILED) // second report for the same plugin is ignored
    q.record("zzz", InstallQueue.Outcome.FAILED) // not in the queue
    assertEquals(InstallQueue.Outcome.INSTALLED, q.outcome("a"))
    q.advance()
    q.record("b", InstallQueue.Outcome.INSTALLED)
    assertEquals("2 plugins installed.", q.summary())
    val one = InstallQueue(listOf("x")).apply { advance(); record("x", InstallQueue.Outcome.INSTALLED) }
    assertEquals("1 plugin installed.", one.summary())
    val two = InstallQueue(listOf("x", "y")).apply {
      advance(); record("x", InstallQueue.Outcome.FAILED); advance(); record("y", InstallQueue.Outcome.FAILED)
    }
    assertEquals("0 installed, 2 failed: Retry is on their cards.", two.summary())
  }
}
