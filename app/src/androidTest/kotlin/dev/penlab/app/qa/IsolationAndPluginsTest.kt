package dev.penlab.app.qa

import android.os.Environment
import dev.penlab.app.plugins.external.ExternalPlugin
import dev.penlab.app.plugins.external.PluginConsent
import dev.penlab.app.plugins.external.PrefsConsentStore
import dev.penlab.app.plugins.external.ConsentStep
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The suite never touches the real app's notebooks: proved from inside the running copy (the same LibraryLocation the
 * app uses), before anything else runs. QaRunner and Qa.prepare already refuse to start otherwise; this test puts the
 * evidence in the report.
 */
@Area("Isolation")
class IsolationTest : QaTest() {
  @Test
  fun libraryIsTheCopysPrivateFolder() {
    val ctx = Qa.context
    assertEquals(QaRunner.QA_PACKAGE, ctx.packageName)
    assertFalse("the copy must not have All files access", Environment.isExternalStorageManager())
    val root = onMain { app.qa.libraryRoot }.canonicalFile
    val shared = onMain { app.qa.libraryIsShared }
    assertFalse("library must not be on shared storage", shared)
    assertTrue("library $root must be inside ${ctx.filesDir}", root.path.startsWith(ctx.filesDir.canonicalPath + File.separator))
    // Everything the copy makes lands under that root: create one notebook and look where it went.
    val info = app.newNotebook("QA isolation probe")
    val dir = onMain { app.qa.store.notebookDir(info) }.canonicalFile
    assertTrue("notebook folder $dir must be inside $root", dir.path.startsWith(root.path + File.separator))
    File(Qa.outDir, "isolation.txt").appendText("runningAppLibraryRoot=$root\nprobeNotebookDir=$dir\n")
    assertTrue(Qa.isolationProblems().isEmpty())
  }
}

/**
 * Plugins, read-only: the copy finds the same plugin apps the package manager lists, shows a row for each, keeps every
 * one of them OFF (the suite switched them off before the first scan: the copy must never call the real plugin
 * apps), and a plugin that is not signed like the copy asks for consent before it can be switched on. The built-in
 * PDF importer and exporter are there. Installing plugins is left to a person (docs/develop/qa.md).
 */
@Area("Plugins")
class PluginsTest : QaTest() {
  @Test
  fun discoveryAndConsentStateWithoutCallingAnyPlugin() {
    app.waitLibrary()
    val expected = Qa.scannedPluginPackages().toSet()
    waitUntil("the plugin scan", 10_000) { app.qa.pluginRows.map { it.packageName }.toSet() == expected }
    val rows = onMain { app.qa.pluginRows }
    rows.forEach { assertFalse("${it.packageName} must stay off in the QA copy", it.enabled) }
    val hosted = onMain { app.qa.plugins.plugins.filterIsInstance<ExternalPlugin>() }
    assertTrue("no plugin app may be hosted by the QA copy, found ${hosted.map { it.id }}", hosted.isEmpty())
    assertNotNull("built-in PDF exporter", onMain { app.qa.plugins.exporter("application/pdf") })
    assertTrue("built-in importers", onMain { app.qa.plugins.builtInImporters() }.isNotEmpty())
    // Consent: an untrusted plugin (not signed like this copy) must ask before it can be switched on. Pure check, no binding.
    val consent = PluginConsent(PrefsConsentStore(Qa.context))
    val untrusted = rows.filter { !it.trusted }
    val discovered = dev.penlab.app.plugins.external.PluginScanner(Qa.context).scan()
    for (row in untrusted) {
      val subject = discovered.first { it.packageName == row.packageName }.consentSubject()
      assertTrue("${row.packageName}: switching on must ask for consent", consent.step(subject, wantOn = true) is ConsentStep.AskConsent)
    }
    Qa.note("Plugins", "found ${rows.size} plugin apps (${rows.count { it.trusted }} signed like the copy), all kept off: ${rows.joinToString { it.packageName }}")
  }
}
