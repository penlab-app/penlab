package dev.penlab.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherIconTest {
  @Test fun everyLookHasItsOwnLauncherEntry() {
    val picked = AccentTheme.entries.flatMap { a -> listOf(true, false).map { LauncherIcon.aliasFor(a, it) } }
    assertEquals(LauncherIcon.ALIASES.toSet(), picked.toSet())
    assertEquals(picked.size, picked.toSet().size)
  }

  @Test fun theDefaultLookUsesTheEntryTheManifestEnables() {
    assertEquals(LauncherIcon.ALIASES.first(), LauncherIcon.aliasFor(AccentTheme.BLUEPRINT, dark = true))
  }
}
