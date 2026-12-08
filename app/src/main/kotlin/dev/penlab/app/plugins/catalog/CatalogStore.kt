package dev.penlab.app.plugins.catalog

import java.util.Locale

/**
 * The decisions behind the "Get plugins" store screen, free of Android and Compose so they are unit tested: what
 * search finds, the categories and their counts, how many columns fit, what each card's button and status line say,
 * and which mark a permission or a feature gets. The Compose side (ui/store/) only draws what these return.
 */
object CatalogStore {
  /** Below this sheet width (dp) the category sidebar folds into a row of chips under the search field. */
  const val NARROW_SHEET_DP = 840f

  /** The narrowest a card may get before the grid drops a column. */
  const val MIN_CARD_DP = 232f

  /** Three columns where they fit (the owner's pick: six cards fill one view), two when narrower, one on a phone-sized window. */
  fun columns(gridWidthDp: Float, gapDp: Float): Int =
    when {
      gridWidthDp >= 3 * MIN_CARD_DP + 2 * gapDp -> 3
      gridWidthDp >= 2 * MIN_CARD_DP + gapDp -> 2
      else -> 1
    }

  // ---- Search and categories --------------------------------------------------------------------------------------

  /**
   * Whether [plugin] matches what was typed. Every word must appear somewhere in the name, the card line (tagline or
   * summary), the summary, the category or the "what it can do" lines, in any order and case: "audio rec" finds
   * Lecture audio. A blank query matches everything.
   */
  fun matches(plugin: CatalogPlugin, query: String): Boolean {
    val words = words(query)
    if (words.isEmpty()) return true
    val haystack =
      buildString {
        append(plugin.name).append('\n')
        append(CatalogPage.cardLine(plugin)).append('\n')
        append(plugin.summary).append('\n')
        append(CatalogPage.category(plugin)).append('\n')
        plugin.listing?.features?.forEach { append(it).append('\n') }
      }.lowercase(Locale.ROOT)
    return words.all { it in haystack }
  }

  private fun words(query: String): List<String> = query.lowercase(Locale.ROOT).split(Regex("""\s+""")).filter { it.isNotEmpty() }

  /** One entry of the sidebar: [name] null is "All". */
  data class Category(val name: String?, val count: Int)

  /**
   * "All" first, then each category the plugins name, alphabetically, with how many plugins (matching [query]) it
   * holds. A category with no match is kept (count 0) so the sidebar does not jump while typing; a plugin without a
   * category is only under All.
   */
  fun categories(plugins: List<CatalogPlugin>, query: String = ""): List<Category> {
    val matching = plugins.filter { matches(it, query) }
    val names = plugins.map(CatalogPage::category).filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }
      .sortedBy { it.lowercase(Locale.ROOT) }
    return listOf(Category(null, matching.size)) +
      names.map { name -> Category(name, matching.count { CatalogPage.category(it).equals(name, ignoreCase = true) }) }
  }

  /** The cards to show: in [category] (null = all) and matching [query], in the catalog's order. */
  fun visible(plugins: List<CatalogPlugin>, category: String?, query: String): List<CatalogPlugin> =
    plugins.filter { (category == null || CatalogPage.category(it).equals(category, ignoreCase = true)) && matches(it, query) }

  /**
   * The chosen category, or null (All) when it no longer exists, e.g. after a refresh that dropped its last plugin.
   */
  fun validCategory(plugins: List<CatalogPlugin>, category: String?): String? =
    category?.takeIf { c -> plugins.any { CatalogPage.category(it).equals(c, ignoreCase = true) } }

  // ---- Chips ------------------------------------------------------------------------------------------------------

  /** At most [max] chips, and how many more there are (shown as "+N"). */
  fun <T> chips(items: List<T>, max: Int = 2): Pair<List<T>, Int> = items.take(max) to (items.size - max).coerceAtLeast(0)

  // ---- The button and the line above it ---------------------------------------------------------------------------

  /** Every face of the one install button (cards and the page's header use the same one). */
  sealed interface Button {
    data object Get : Button

    data class Update(val toVersion: String) : Button

    /** Filling with the download's progress; tapping it cancels. */
    data object Downloading : Button

    /** Size, SHA-256 and signer are being checked; the card opens to show them. */
    data object Checking : Button

    /** Handed to Android, whose confirm screen is up (or which is installing). */
    data object Installing : Button

    /** The plugin's own settings screen (its manifest `settings`). */
    data object Settings : Button

    /** The plugin's launcher screen (a plugin with an app screen of its own). */
    data object Open : Button

    /** Installed, with no screen of its own: PenLab's Settings › Plugins row is where it is switched and removed. */
    data object Manage : Button

    /** The last try failed before anything was installed. */
    data object Retry : Button
  }

  /**
   * The button for a plugin. [step] is the running install's step when this plugin is the one installing. [failed]:
   * the last try ended before anything was installed (refused download, Android error). [hasSettings]: PenLab can open
   * the plugin's settings screen.
   */
  fun button(action: CatalogAction, versionName: String, step: InstallStep?, failed: Boolean, hasSettings: Boolean): Button =
    when {
      step is InstallStep.Downloading -> Button.Downloading
      step is InstallStep.Checking -> Button.Checking
      step is InstallStep.WithAndroid -> Button.Installing
      action == CatalogAction.INSTALL -> if (failed) Button.Retry else Button.Get
      action == CatalogAction.UPDATE -> if (failed) Button.Retry else Button.Update(versionName)
      hasSettings -> Button.Settings
      action == CatalogAction.OPEN -> Button.Open
      else -> Button.Manage
    }

  /** Whether a note on a plugin means "this try failed, nothing installed" (so its button offers Retry). */
  fun failed(noteKind: CatalogController.NoteKind?, action: CatalogAction): Boolean =
    (noteKind == CatalogController.NoteKind.ERROR || noteKind == CatalogController.NoteKind.WARNING) &&
      (action == CatalogAction.INSTALL || action == CatalogAction.UPDATE)

  fun label(button: Button): String =
    when (button) {
      Button.Get -> "Get"
      is Button.Update -> "Update to ${button.toVersion}"
      Button.Downloading -> "" // the percentage is drawn in its place
      Button.Checking -> "Checking"
      Button.Installing -> "Installing"
      Button.Settings, Button.Manage -> "Settings"
      Button.Open -> "Open"
      Button.Retry -> "Retry"
    }

  /** What TalkBack reads for the button: the action and the plugin, plus the download size where one starts. */
  fun description(button: Button, name: String, sizeBytes: Long): String =
    when (button) {
      Button.Get -> "Get $name, ${CatalogChecks.sizeLabel(sizeBytes)}"
      is Button.Update -> "Update $name to ${button.toVersion}, ${CatalogChecks.sizeLabel(sizeBytes)}"
      Button.Downloading -> "Cancel downloading $name"
      Button.Checking -> "Checking $name"
      Button.Installing -> "Installing $name, Android asks to confirm"
      Button.Settings -> "Open $name's settings"
      Button.Open -> "Open $name"
      Button.Manage -> "Show $name in Settings, Plugins"
      Button.Retry -> "Try installing $name again"
    }

  /** The button acts when tapped (Checking and Installing only wait). */
  fun acts(button: Button): Boolean = button != Button.Checking && button != Button.Installing

  /** The card's line for an update: "New in 1.2 · <its first change>", or null when the notes are not for this version. */
  fun whatsNewLine(plugin: CatalogPlugin): String? = CatalogPage.whatsNew(plugin)?.let { "New in ${it.version} · ${it.items.first()}" }

  /** "1.2.31 · installed", with "switched off" when it is. */
  fun installedLine(versionName: String?, switchedOff: Boolean): String =
    listOfNotNull(versionName?.takeIf { it.isNotBlank() }, "installed", "switched off".takeIf { switchedOff }).joinToString(" · ")

  /** "1.2.28 → 1.2.31" for an update, when the installed version's name is known. */
  fun updateLine(installedVersionName: String?, offeredVersionName: String): String? =
    installedVersionName?.takeIf { it.isNotBlank() && it != offeredVersionName }?.let { "$it → $offeredVersionName" }

  /** "2.2 of 5.3 MB" while downloading. */
  fun downloadedLine(progress: Float, sizeBytes: Long): String {
    val done = (sizeBytes * progress.coerceIn(0f, 1f)).toLong()
    val total = CatalogChecks.sizeLabel(sizeBytes)
    // Same unit as the total, so the two numbers read together ("2.2 of 5.3 MB", not "2200 KB of 5.3 MB").
    val doneLabel = if (sizeBytes >= 1_000_000 && sizeBytes < 100_000_000) String.format(Locale.US, "%.1f", done / 1_000_000.0) else CatalogChecks.sizeLabel(done).substringBefore(' ')
    return "$doneLabel of $total"
  }

  /** The three checks made before Android sees the file, as the card lists them. */
  fun checkLines(sizeBytes: Long, step: InstallStep.Checking): List<Pair<String, CheckState>> {
    fun state(i: Int): CheckState =
      when {
        i < step.passed -> CheckState.PASSED
        i == InstallStep.CHECK_SIGNER && step.signerAfterInstall -> CheckState.LATER
        i == step.passed -> CheckState.RUNNING
        else -> CheckState.WAITING
      }
    return listOf(
      String.format(Locale.US, "Size: %,d bytes", sizeBytes) to state(InstallStep.CHECK_SIZE),
      "SHA-256 matches the list" to state(InstallStep.CHECK_SHA),
      (if (step.signerAfterInstall) "Signing certificate: checked after install" else "Signing certificate") to state(InstallStep.CHECK_SIGNER),
    )
  }

  enum class CheckState { WAITING, RUNNING, PASSED, LATER }

  // ---- Marks ------------------------------------------------------------------------------------------------------

  /** The icon for a permission, from its manifest name ("microphone", "network", "screen capture"). */
  fun permissionMark(name: String): Mark {
    val n = name.lowercase(Locale.ROOT)
    return when {
      "micro" in n || "record_audio" in n -> Mark.MICROPHONE
      "notif" in n -> Mark.NOTIFICATIONS
      "screen" in n || "projection" in n -> Mark.SCREEN
      "network" in n || "internet" in n -> Mark.INTERNET
      "camera" in n -> Mark.CAMERA
      "audio" in n || "file" in n || "storage" in n || "media" in n -> Mark.FILES
      else -> Mark.SHIELD
    }
  }

  /**
   * A mark for one "what it can do" line. The catalog carries the lines as plain text, so the mark is chosen from
   * their words, in this order (the first rule that fits wins), with a plain check when none does. A wrong guess only
   * costs a less fitting picture: the words are always there.
   */
  fun featureMark(text: String): Mark {
    val lower = text.lowercase(Locale.ROOT)
    val tokens = lower.split(Regex("""[^a-z0-9.]+""")).filter { it.isNotEmpty() }
    // A key with a space is a phrase; "=pen" is that word only (not "PenLab's"); any other key starts a word.
    fun has(vararg keys: String) =
      keys.any { k ->
        when {
          ' ' in k -> k in lower
          k.startsWith("=") -> tokens.any { t -> t == k.drop(1) }
          else -> tokens.any { t -> t.startsWith(k) }
        }
      }
    return when {
      has("only the page", "toolbar") -> Mark.PAGE
      has("voice", "sound", "microphone", "audio", "lecture") -> Mark.MICROPHONE
      has("pause", "resume") -> Mark.PAUSE
      has("notification") -> Mark.NOTIFICATIONS
      has("resolution", "frames") -> Mark.SCREEN
      has("crash", "unexpectedly") -> Mark.SHIELD
      has("latex", "formula", "typeset") -> Mark.MATHS
      has("offline", "without a connection", "no permissions") -> Mark.OFFLINE
      has("=key", "=keys", "spending") -> Mark.KEY
      has("photo", "picture", "image") -> Mark.IMAGE
      has("summar", "quiz", "chat", "ask about", "diagram", "suggest") -> Mark.AI
      has(".sdocx", "import", "pdf") -> Mark.IMPORT
      has("stroke", "=ink", "handwrit", "=pen", "=pens", "highlighter") -> Mark.PEN
      has("moment", "speed", "skip", "transcript", "time") -> Mark.CLOCK
      has("video", "mp4") -> Mark.VIDEO
      // "Records from the top bar" without the word video is the audio kind.
      has("record") -> Mark.MICROPHONE
      has("settings", "controls", "tile") -> Mark.SETTINGS
      else -> Mark.CHECK
    }
  }

  /** Pictures the store draws; ui/store maps each to a Phosphor icon, so this file needs no Compose. */
  enum class Mark { MICROPHONE, NOTIFICATIONS, SCREEN, INTERNET, CAMERA, FILES, SHIELD, PAGE, PAUSE, OFFLINE, KEY, MATHS, IMAGE, AI, IMPORT, PEN, CLOCK, VIDEO, SETTINGS, CHECK }
}

/** Where a running install is. Read by the store's button and status line. */
sealed interface InstallStep {
  /** Downloading; the fraction lives in [CatalogController.progress] so each percent redraws only the button. */
  data object Downloading : InstallStep

  /**
   * Checking the file before Android sees it. [passed] checks are done (0..3, in the order size, SHA-256, signer).
   * [signerAfterInstall]: Android could not read the file's certificates, so the signer is checked once installed.
   */
  data class Checking(val passed: Int, val signerAfterInstall: Boolean = false) : InstallStep

  /** Android's confirm screen is up, or Android is installing. */
  data object WithAndroid : InstallStep

  companion object {
    const val CHECK_SIZE = 0
    const val CHECK_SHA = 1
    const val CHECK_SIGNER = 2
  }
}

/**
 * Several plugins installed one after another (the store's select mode). Android-free so its rules are tested: the
 * order is kept, each plugin gets one outcome, a failure never stops the rest, and the summary counts them.
 */
class InstallQueue(packages: List<String>) {
  enum class Outcome { INSTALLED, FAILED, CANCELLED }

  val order: List<String> = packages.distinct()
  private var nextIndex = 0
  private val outcomes = LinkedHashMap<String, Outcome>()

  /** The plugin now installing (null before the first and after the last). */
  var current: String? = null
    private set

  val total: Int get() = order.size

  /** How many have an outcome. */
  val done: Int get() = outcomes.size

  val finished: Boolean get() = current == null && nextIndex >= order.size

  /** Moves on to the next plugin and returns it, or null when all are done. */
  fun advance(): String? {
    current = order.getOrNull(nextIndex)?.also { nextIndex++ }
    return current
  }

  /** The outcome for [pkg] (normally [current]); the queue then waits for [advance]. */
  fun record(pkg: String, outcome: Outcome) {
    if (pkg !in order || pkg in outcomes) return
    outcomes[pkg] = outcome
    if (pkg == current) current = null
  }

  /** Stops: the plugins not started yet are counted as cancelled. */
  fun stop() {
    order.drop(nextIndex).forEach { outcomes.putIfAbsent(it, Outcome.CANCELLED) }
    nextIndex = order.size
  }

  fun outcome(pkg: String): Outcome? = outcomes[pkg]

  fun count(outcome: Outcome): Int = outcomes.values.count { it == outcome }

  /** One line for the end: "3 plugins installed.", "2 installed, 1 failed: Retry is on its card.", ... */
  fun summary(): String {
    val installed = count(Outcome.INSTALLED)
    val failed = count(Outcome.FAILED)
    val cancelled = count(Outcome.CANCELLED)
    if (failed == 0 && cancelled == 0) return if (installed == 1) "1 plugin installed." else "$installed plugins installed."
    val parts = listOfNotNull("$installed installed", "$failed failed".takeIf { failed > 0 }, "$cancelled cancelled".takeIf { cancelled > 0 })
    val tail = when {
      failed == 1 -> ": Retry is on its card."
      failed > 1 -> ": Retry is on their cards."
      else -> "."
    }
    return parts.joinToString(", ") + tail
  }
}
