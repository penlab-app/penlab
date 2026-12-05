package dev.penlab.app.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Keeps the launcher icon in step with the app's look: Blueprint or Copper, light or dark (Settings > Appearance).
 *
 * Android has no API to change an app's icon, so the manifest declares one launcher entry (`activity-alias`) per look,
 * each with its own icon and all opening MainActivity; this enables the wanted one and disables the rest. "System" mode
 * uses whatever the system is set to when the app goes to the background.
 *
 * Called from MainActivity.onStop, not when the setting changes: switching the entry the app was started from while it
 * is on screen can close it on some launchers. It does nothing when the right entry is already on, because disabling an
 * entry removes a home-screen shortcut that points at it on some launchers (One UI among them).
 */
object LauncherIcon {
  /** The alias class names, as in AndroidManifest.xml. The first one is enabled by the manifest itself. */
  internal val ALIASES = listOf("LauncherBlueprintDark", "LauncherBlueprintLight", "LauncherCopperDark", "LauncherCopperLight")

  internal fun aliasFor(accent: AccentTheme, dark: Boolean): String =
    when (accent) {
      AccentTheme.BLUEPRINT -> if (dark) "LauncherBlueprintDark" else "LauncherBlueprintLight"
      AccentTheme.COPPER -> if (dark) "LauncherCopperDark" else "LauncherCopperLight"
    }

  fun apply(context: Context) {
    val want = aliasFor(Accent.theme, Accent.isDark)
    val pm = context.packageManager
    // The class names use the namespace, the package uses applicationId (which may carry a suffix for side-by-side copies).
    fun component(alias: String) = ComponentName(context.packageName, "dev.penlab.app.$alias")
    fun isOn(alias: String) =
      when (pm.getComponentEnabledSetting(component(alias))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == ALIASES.first()
        else -> false
      }
    runCatching {
      if (ALIASES.all { isOn(it) == (it == want) }) return
      // Turn the new entry on before the old ones off, so there is never a moment with no launcher entry at all.
      pm.setComponentEnabledSetting(component(want), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
      for (alias in ALIASES) {
        if (alias != want && isOn(alias)) {
          pm.setComponentEnabledSetting(component(alias), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
      }
    }
  }
}
