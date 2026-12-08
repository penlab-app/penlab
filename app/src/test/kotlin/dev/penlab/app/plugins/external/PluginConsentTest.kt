package dev.penlab.app.plugins.external

import dev.penlab.app.ui.pluginConsentText
import dev.penlab.app.ui.pluginSubtitle
import dev.penlab.app.ui.pluginSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginConsentTest {
  private class MemoryStore : ConsentStore {
    val enabled = HashMap<String, Boolean>()
    val consents = HashMap<String, StoredConsent>()
    override fun enabled(pkg: String) = enabled[pkg]
    override fun setEnabled(pkg: String, enabled: Boolean) { this.enabled[pkg] = enabled }
    override fun consent(pkg: String) = consents[pkg]
    override fun setConsent(pkg: String, record: ConsentRecord) { consents[pkg] = StoredConsent.Given(record) }
  }

  private val store = MemoryStore()
  private val consent = PluginConsent(store)

  private val certA = "aa".repeat(32)
  private val certB = "bb".repeat(32)

  private fun trusted(pkg: String = "trusted.pkg") = ConsentSubject(pkg, trusted = true, sensitive = emptySet(), currentCertificates = setOf(certA))

  private fun other(pkg: String = "other.pkg", sensitive: Set<String> = emptySet(), cert: String = certA, lineage: Set<String> = setOf(cert)) =
    ConsentSubject(pkg, trusted = false, sensitive = sensitive, currentCertificates = setOf(cert), knownCertificates = lineage)

  @Test
  fun trustedIsOnByDefaultAndOthersAreOff() {
    assertTrue(consent.isEnabled(trusted()))
    assertFalse(consent.isEnabled(other()))
  }

  @Test
  fun theUsersChoiceBeatsTheDefault() {
    consent.apply("trusted.pkg", false)
    assertFalse(consent.isEnabled(trusted()))
    consent.apply("trusted.pkg", true)
    assertTrue(consent.isEnabled(trusted()))
  }

  @Test
  fun anUntrustedPluginAsksOnceThenNeverAgain() {
    assertTrue(consent.step(other(), wantOn = true) is ConsentStep.AskConsent)
    consent.accept(other()) // the user pressed "Switch on"
    assertTrue(consent.isEnabled(other()))
    consent.apply("other.pkg", false) // switched off later
    assertFalse(consent.isEnabled(other()))
    val again = consent.step(other(), wantOn = true)
    assertTrue(again is ConsentStep.Apply && again.on) // no second dialog
  }

  @Test
  fun decliningTheDialogChangesNothing() {
    consent.step(other(), wantOn = true) // the dialog is shown, the user cancels: accept() never runs
    assertFalse(consent.isEnabled(other()))
    assertNull(store.enabled("other.pkg"))
    assertNull(store.consent("other.pkg"))
  }

  @Test
  fun switchingOffAndTrustedNeverAsk() {
    val off = consent.step(other(), wantOn = false)
    assertTrue(off is ConsentStep.Apply && !off.on)
    val on = consent.step(trusted(), wantOn = true)
    assertTrue(on is ConsentStep.Apply && on.on)
  }

  @Test
  fun consentOfOnePluginDoesNotCoverAnother() {
    consent.accept(other("a.pkg"))
    assertTrue(consent.step(other("b.pkg"), wantOn = true) is ConsentStep.AskConsent)
  }

  @Test
  fun gainingPageCaptureAsksAgainAndSwitchesItOffMeanwhile() {
    consent.accept(other())
    val updated = other(sensitive = setOf(ConsentScope.PAGE_CAPTURE))
    assertFalse(consent.isEnabled(updated)) // already on, but it does not keep running with the new reach
    assertTrue(consent.changedSinceConsent(updated))
    assertTrue(consent.step(updated, wantOn = true) is ConsentStep.AskConsent)
    consent.accept(updated)
    assertTrue(consent.isEnabled(updated))
    assertFalse(consent.changedSinceConsent(updated))
  }

  @Test
  fun aNewPermissionAsksAgainButLosingOneDoesNot() {
    consent.accept(other(sensitive = setOf("permission:network", ConsentScope.PAGE_CAPTURE)))
    assertTrue(consent.isEnabled(other(sensitive = setOf(ConsentScope.PAGE_CAPTURE))))
    assertFalse(consent.isEnabled(other(sensitive = setOf("permission:network", "permission:microphone", ConsentScope.PAGE_CAPTURE))))
  }

  @Test
  fun anotherCertificateAsksAgain() {
    consent.accept(other(cert = certA))
    val resigned = other(cert = certB) // same package, someone else's key
    assertFalse(consent.isEnabled(resigned))
    assertTrue(consent.changedSinceConsent(resigned))
    assertTrue(consent.step(resigned, wantOn = true) is ConsentStep.AskConsent)
  }

  @Test
  fun aKeyRotationTheLineageProvesDoesNotAsk() {
    consent.accept(other(cert = certA))
    // Signed with a new key AND carrying Android's proof that it rotated from the consented one: the same developer.
    val rotated = other(cert = certB, lineage = setOf(certA, certB))
    assertTrue(consent.isEnabled(rotated))
    assertFalse(consent.changedSinceConsent(rotated))
  }

  @Test
  fun aConsentFromBeforeRecordsIsKeptAndThenRecordsThePluginAsItIs() {
    store.enabled["other.pkg"] = true
    store.consents["other.pkg"] = StoredConsent.Legacy // what 0.1.4 saved
    val now = other(sensitive = setOf(ConsentScope.PAGE_CAPTURE))
    assertTrue(consent.isEnabled(now)) // no question just because PenLab was updated
    consent.migrate(now)
    assertEquals(StoredConsent.Given(ConsentRecord(setOf(ConsentScope.PAGE_CAPTURE), setOf(certA))), store.consent("other.pkg"))
    assertTrue(consent.isEnabled(now))
    // From then on, a change is noticed.
    assertFalse(consent.isEnabled(now.copy(sensitive = setOf(ConsentScope.PAGE_CAPTURE, ConsentScope.FOLDER_NOTEBOOKS))))
    assertFalse(consent.isEnabled(other(sensitive = setOf(ConsentScope.PAGE_CAPTURE), cert = certB)))
  }

  @Test
  fun aConsentFromBeforeRecordsIsNotMigratedWithoutTheCertificate() {
    store.consents["other.pkg"] = StoredConsent.Legacy
    consent.migrate(ConsentSubject("other.pkg", trusted = false, sensitive = emptySet(), currentCertificates = emptySet()))
    assertEquals(StoredConsent.Legacy, store.consent("other.pkg")) // tried again on the next scan
  }

  @Test
  fun migratingLeavesARecordedConsentAlone() {
    consent.accept(other())
    consent.migrate(other(sensitive = setOf(ConsentScope.PAGE_CAPTURE)))
    assertFalse(consent.isEnabled(other(sensitive = setOf(ConsentScope.PAGE_CAPTURE))))
  }

  @Test
  fun anUntrustedPluginOnWithoutAnyConsentIsOff() {
    // Switched on while it was Trusted (it shared PenLab's certificate then): now another developer's, it must ask.
    store.enabled["other.pkg"] = true
    assertFalse(consent.isEnabled(other()))
    assertTrue(consent.step(other(), wantOn = true) is ConsentStep.AskConsent)
  }

  @Test
  fun theScopeNamesWhatTheDialogNames() {
    val json = """{ "id": "x", "name": "X", "apiVersion": 2, "permissions": ["network"], "capabilities": [
      { "kind": "pageCapture", "id": "page", "label": "Record only the page" },
      { "kind": "pageAction", "id": "a", "label": "A" } ] }"""
    val manifest = (ManifestParser.parse(json) as ManifestParse.Ok).manifest
    assertEquals(setOf(ConsentScope.PAGE_CAPTURE, "permission:network"), ConsentScope.of(manifest))
    assertEquals(emptySet<String>(), ConsentScope.of(null))
  }

  @Test
  fun theDialogSaysWhenItAsksAgain() {
    val row = PluginRow("x.pkg", "X", emptyList(), emptyList(), trusted = false, enabled = false, switchedOff = false, problem = null, changedSinceConsent = true)
    assertTrue("asks again" in pluginConsentText(row))
    assertTrue("Changed since you switched it on" in pluginSummary(row)) // the row says so before the switch is touched
    assertFalse("asks again" in pluginConsentText(PluginRow("x.pkg", "X", emptyList(), emptyList(), trusted = false, enabled = false, switchedOff = false, problem = null)))
  }

  @Test
  fun settingsTextSaysWhatThePluginCanReach() {
    val row = PluginRow("x.pkg", "X", listOf("Do it · page action"), listOf("network"), trusted = false, enabled = false, switchedOff = false, problem = null)
    assertTrue("Not verified" in pluginSubtitle(row))
    assertTrue("Declares: network" in pluginSubtitle(row))
    assertTrue("network" in pluginConsentText(row))
    assertTrue("select" in pluginConsentText(row))
    val trusted = PluginRow("y.pkg", "Y", emptyList(), emptyList(), trusted = true, enabled = true, switchedOff = true, problem = null)
    assertTrue("PenLab's own certificate" in pluginSubtitle(trusted))
    assertTrue("Declares no permissions" in pluginSubtitle(trusted))
    assertTrue("off until PenLab restarts" in pluginSubtitle(trusted))
    assertEquals(1, pluginSubtitle(row.let { PluginRow(it.packageName, it.name, emptyList(), emptyList(), true, true, false, "needs bridge API 3") }).lines().count { "Cannot be used" in it })
  }

  @Test
  fun settingsSummarySaysWhatThePluginAddsAndHidesThePackage() {
    val row = PluginRow("x.pkg", "X", listOf("Word count · page action", "Word count · page action", "Example notes (.ink) · importer"), listOf("network"), trusted = false, enabled = true, switchedOff = false, problem = null)
    assertEquals("Adds Word count, Example notes (.ink) · Not verified: from another developer", pluginSummary(row))
    assertFalse("x.pkg" in pluginSummary(row))
    val trusted = PluginRow("y.pkg", "Y", emptyList(), emptyList(), trusted = true, enabled = true, switchedOff = false, problem = null)
    assertEquals("Trusted", pluginSummary(trusted))
    val broken = PluginRow("z.pkg", "Z", listOf("A · page action"), emptyList(), trusted = true, enabled = true, switchedOff = true, problem = "needs bridge API 3")
    assertEquals("Cannot be used: needs bridge API 3", pluginSummary(broken))
    assertTrue("off until PenLab restarts" in pluginSummary(PluginRow("w", "W", emptyList(), emptyList(), true, true, true, null)))
  }
}

/** A plugin that may record the page says so before it is switched on, and in its details. */
class PluginPageCaptureConsentTest {
  @Test
  fun theConsentAndDetailsSayItCanRecordThePage() {
    val capturing = PluginRow("x.pkg", "X", listOf("Record only the page · page recording"), emptyList(), trusted = false, enabled = false, switchedOff = false, problem = null, capturesPage = true)
    assertTrue("open page" in pluginConsentText(capturing))
    assertTrue("not the rest of the screen" in pluginConsentText(capturing))
    assertTrue("record the open page" in pluginSubtitle(capturing))
    val plain = PluginRow("y.pkg", "Y", emptyList(), emptyList(), trusted = false, enabled = false, switchedOff = false, problem = null)
    assertFalse("open page" in pluginConsentText(plain))
    assertFalse("record the open page" in pluginSubtitle(plain))
  }

  @Test
  fun theRowKnowsFromTheManifest() {
    val json = """{ "id": "x", "name": "X", "apiVersion": 2, "capabilities": [ { "kind": "pageCapture", "id": "page", "label": "Record only the page" } ] }"""
    val manifest = (ManifestParser.parse(json) as ManifestParse.Ok).manifest
    val row = PluginRows.row(DiscoveredPlugin("x.pkg", "x.Service", manifest, null, trusted = false), enabled = false, switchedOff = false)
    assertTrue(row.capturesPage)
    assertEquals(listOf("Record only the page · page recording"), row.capabilities)
  }
}

/** The Settings button on a plugin's row: only for a plugin that declares a settings screen and is on. */
class PluginSettingsButtonTest {
  private fun row(hasSettings: Boolean, enabled: Boolean = true, switchedOff: Boolean = false, problem: String? = null) =
    PluginRow("x.pkg", "X", emptyList(), emptyList(), trusted = true, enabled = enabled, switchedOff = switchedOff, problem = problem, hasSettings = hasSettings)

  @Test
  fun theButtonShowsOnlyWhenThereIsAScreenToOpen() {
    assertTrue(row(hasSettings = true).canOpenSettings)
    assertFalse(row(hasSettings = false).canOpenSettings)
    assertFalse(row(hasSettings = true, enabled = false).canOpenSettings) // an off plugin's screens are not hosted
    assertFalse(row(hasSettings = true, switchedOff = true).canOpenSettings)
    assertFalse(row(hasSettings = true, problem = "needs bridge API 3").canOpenSettings)
  }
}

/** The honest state of a plugin row after a crash, and "Try again". */
class PluginCrashStateTest {
  private class P(override val id: String) : dev.penlab.plugin.Plugin {
    override val apiVersion = dev.penlab.plugin.API_VERSION
    override val name = "P $id"
    override fun capabilities() = emptyList<dev.penlab.plugin.Capability>()
  }

  private fun row(enabled: Boolean, crashed: Boolean, problem: String? = null) =
    PluginRow("x.pkg", "X", emptyList(), emptyList(), trusted = true, enabled = enabled, switchedOff = crashed, problem = problem)

  @Test
  fun aCrashedPluginShowsTheSwitchOffAndOffersTryAgain() {
    val r = row(enabled = true, crashed = true)
    assertTrue(r.enabled) // the saved choice is kept
    assertFalse(r.switchOn) // but the switch does not lie
    assertFalse(r.switchEnabled)
    assertTrue(r.canRetry)
  }

  @Test
  fun aHealthyOrUserDisabledPluginHasNoTryAgain() {
    assertTrue(row(enabled = true, crashed = false).let { it.switchOn && it.switchEnabled && !it.canRetry })
    assertTrue(row(enabled = false, crashed = false).let { !it.switchOn && it.switchEnabled && !it.canRetry })
  }

  @Test
  fun rowsBuiltFromTheRegistryFlagKeepTheUsersChoiceSeparate() {
    val plugin = DiscoveredPlugin("x.pkg", "x.Svc", null, "broken", trusted = true)
    val crashed = PluginRows.row(plugin, enabled = true, switchedOff = true)
    assertFalse(crashed.switchOn)
    val userOff = PluginRows.row(plugin, enabled = false, switchedOff = true)
    assertFalse(userOff.canRetry) // crash flag is irrelevant when the user had it off
  }

  @Test
  fun reenableClearsOnlyTheSessionFlag() {
    val store = HashMap<String, Boolean>()
    val consent = PluginConsent(
      object : ConsentStore {
        override fun enabled(pkg: String) = store[pkg]
        override fun setEnabled(pkg: String, enabled: Boolean) { store[pkg] = enabled }
        override fun consent(pkg: String): StoredConsent = StoredConsent.Legacy
        override fun setConsent(pkg: String, record: ConsentRecord) {}
      },
    )
    val registry = dev.penlab.app.plugins.PluginRegistry(emptyList())
    val plugin = P("p.id")
    registry.replaceExternal(listOf(plugin))
    registry.disable(plugin, RuntimeException("boom"))
    assertTrue(registry.isSwitchedOff("p.id"))
    assertTrue(consent.isEnabled(ConsentSubject("x.pkg", trusted = true, sensitive = emptySet(), currentCertificates = emptySet()))) // crash did not touch the saved choice
    registry.reenable("p.id")
    assertFalse(registry.isSwitchedOff("p.id"))
    assertTrue(registry.isEnabled("p.id"))
  }

  @Test
  fun aSecondPluginWithTheSameIdSaysWhyItDoesNothing() {
    fun manifest(id: String, name: String) =
      (ManifestParser.parse("""{"id":"$id","name":"$name","apiVersion":2,"capabilities":[{"kind":"pageAction","id":"a","label":"A"}]}""") as ManifestParse.Ok).manifest
    val first = DiscoveredPlugin("a.pkg", "a.Svc", manifest("dev.example.same", "First"), null, trusted = false)
    val copy = DiscoveredPlugin("b.pkg", "b.Svc", manifest("dev.example.same", "Copy"), null, trusted = false)
    val other = DiscoveredPlugin("c.pkg", "c.Svc", manifest("dev.example.other", "Other"), null, trusted = false)
    val problems = PluginRows.duplicateIdProblems(listOf(first, copy, other))
    assertEquals(setOf("b.pkg"), problems.keys)
    assertTrue("First" in problems.getValue("b.pkg"))
    val row = PluginRows.row(copy, enabled = true, switchedOff = false, extraProblem = problems["b.pkg"])
    assertTrue("Cannot be used" in pluginSummary(row))
  }

}
