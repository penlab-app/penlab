package dev.penlab.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.penlab.app.ink.PressureSensitivity
import dev.penlab.app.projector.ProjectorPaper
import dev.penlab.app.ink.StrokeSmoothing
import dev.penlab.app.plugins.catalog.CatalogController
import dev.penlab.app.plugins.external.PluginRow
import dev.penlab.app.ui.store.PluginCatalogSheet
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.components.PenLabMenuItem
import dev.penlab.app.ui.components.PenLabSectionHeader
import dev.penlab.app.ui.components.PenLabSegmentedControl
import dev.penlab.app.ui.components.PenLabSwitchRow
import dev.penlab.app.ui.components.penLabSwitchColors
import dev.penlab.app.ui.theme.Accent
import dev.penlab.app.ui.theme.AccentTheme
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PageThemeMode
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles
import dev.penlab.app.ui.theme.ThemeMode
import dev.penlab.app.ui.theme.penLabColorScheme
import dev.penlab.app.ui.theme.softShadow

/**
 * Unified Settings modal sheet reachable from both the Library top bar and the Canvas menus.
 *
 * Uses a single elevated surface with subtle [MaterialTheme.colorScheme.outlineVariant] hairlines
 * between sections (no nested cards). All appearance, input, and storage changes apply live.
 */
@Composable
fun SettingsSheet(
  viewSettings: ViewSettings,
  toolbarConfig: ToolbarConfig,
  toolDock: ToolDock,
  storageShared: Boolean,
  onAllowStorage: () -> Unit,
  onDismiss: () -> Unit,
  /** Replays the Welcome sheet; only offered on the library (null hides the row). */
  onWelcomeGuide: (() -> Unit)? = null,
  /** Opens the Bug / idea form (null hides the row). */
  onReport: (() -> Unit)? = null,
  /** The plugin apps found on the device (Plugins section). */
  pluginRows: List<PluginRow> = emptyList(),
  /** Called when the section appears: rescans for plugin apps. */
  onPluginsShown: () -> Unit = {},
  /** The user flipped a plugin's switch; false means "ask for consent first" (then [onPluginConsent] runs on accept). */
  onPluginEnabled: (packageName: String, on: Boolean) -> Boolean = { _, _ -> true },
  onPluginConsent: (packageName: String) -> Unit = {},
  /** "Try again" on a plugin that crashed this session. */
  onPluginRetry: (packageName: String) -> Unit = {},
  /** Opens a plugin's own settings screen (its manifest `settings`); null hides the Settings buttons. */
  onPluginSettings: ((packageName: String) -> Unit)? = null,
  /** Picks a plugin's .apk from the device's files and hands it to Android's installer (null hides the row). */
  onInstallPlugin: (() -> Unit)? = null,
  /** Opens Android's uninstall prompt for a plugin app (null hides the button). */
  onUninstallPlugin: ((String) -> Unit)? = null,
  /** "Get plugins": the catalog of plugins to install with one tap (null hides the row). */
  catalog: CatalogController? = null,
  /** Open the catalog on top of Settings right away (the More panel's "Get plugins"). */
  openCatalogAtStart: Boolean = false,
  /** This build's version, shown in Updates ("1.0.81 (9496cd9)"). */
  appVersion: String = "",
  /** What the last update check found (null before any check). */
  updateStatus: String? = null,
  /** Checks GitHub for a newer PenLab (null hides the Updates section). */
  onCheckUpdates: (() -> Unit)? = null,
  /** Shown once a newer version is found: downloads and installs it. */
  onInstallUpdate: (() -> Unit)? = null,
  /** Opens the trash manager (restore or delete deleted notebooks); null hides the row. */
  onOpenTrash: (() -> Unit)? = null,
) {
  val scheme = MaterialTheme.colorScheme
  val extended = LocalPenLabColors.current
  val systemDark = isSystemInDarkTheme()
  var customizeToolbarExpanded by remember { mutableStateOf(false) }
  var consentFor by remember { mutableStateOf<PluginRow?>(null) }
  LaunchedEffect(Unit) { onPluginsShown() }
  var catalogOpen by remember { mutableStateOf(openCatalogAtStart && catalog != null) }
  // A plugin the catalog just installed: once its row appears, ask PenLab's usual consent for it here, so
  // installing from the catalog ends with the plugin switched on. Trusted, already consented or unusable
  // plugins are not asked about. Installed with the wrong certificate, it never gets here (kept off).
  // Several plugins installed at once queue up: the next one is asked about only once the open dialog is answered.
  val consentWanted = catalog?.consentWanted
  LaunchedEffect(pluginRows, consentWanted, consentFor) {
    if (consentFor != null) return@LaunchedEffect
    val row = pluginRows.firstOrNull { it.packageName == consentWanted } ?: return@LaunchedEffect
    catalog?.consentHandled()
    if (row.problem == null && !row.trusted && !row.enabled) consentFor = row
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier =
        Modifier
          .padding(horizontal = PenLabSpacing.xl, vertical = 20.dp)
          .widthIn(max = 620.dp)
          .heightIn(max = 660.dp)
          .fillMaxWidth()
          .softShadow(PenLabShapes.extraLarge, elevation = 16.dp),
      shape = PenLabShapes.extraLarge,
      color = PenLabComponentTokens.dialogBg,
      contentColor = scheme.onSurface,
      tonalElevation = 0.dp,
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Header
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(start = PenLabSpacing.xl, end = PenLabSpacing.md, top = PenLabSpacing.lg, bottom = PenLabSpacing.md),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Settings",
            color = scheme.onSurface,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f),
          )
          PenLabIconButton(
            icon = PenLabIcons.Close,
            contentDescription = "Close settings",
            onClick = onDismiss,
          )
        }
        HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)

        // Scrollable sections wrapped with clipToBounds + subtle top/bottom edge fades so rows
        // never bleed harshly under the sticky header or clip sharply at rounded bottom corners.
        val scrollState = rememberScrollState()
        val sheetBg = PenLabComponentTokens.dialogBg
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .clipToBounds(),
        ) {
          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(start = PenLabSpacing.xl, end = PenLabSpacing.xl, top = PenLabSpacing.lg, bottom = PenLabSpacing.xl),
          ) {
          // ---- Appearance ----
          PenLabSectionHeader(title = "Appearance", topPadding = 0.dp, bottomPadding = PenLabSpacing.md)

          SettingFieldLabel("App theme")
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSegmentedControl(
            options = ThemeMode.entries,
            selected = Accent.themeMode,
            onSelect = { Accent.setThemeMode(it, systemIsDark = systemDark) },
            label = { it.label },
            icon = { mode ->
              when (mode) {
                ThemeMode.LIGHT -> PenLabIcons.Sun
                ThemeMode.DARK -> PenLabIcons.Moon
                ThemeMode.SYSTEM -> PenLabIcons.DeviceTablet
              }
            },
          )

          Spacer(Modifier.height(PenLabSpacing.lg))

          SettingFieldLabel("Accent look")
          Spacer(Modifier.height(PenLabSpacing.xs))
          Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.md),
          ) {
            for (look in AccentTheme.entries) {
              AccentLookTile(
                look = look,
                isDark = extended.isDark,
                selected = Accent.theme == look,
                onClick = { Accent.set(look) },
                modifier = Modifier.weight(1f),
              )
            }
          }

          Spacer(Modifier.height(PenLabSpacing.lg))

          SettingFieldLabel("Paper background")
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSegmentedControl(
            options = PageThemeMode.entries,
            selected = Accent.pageThemeMode,
            onSelect = Accent::setPageThemeMode,
            label = { mode ->
              when (mode) {
                PageThemeMode.LIGHT -> "Light paper"
                PageThemeMode.DARK -> "Dark paper"
              }
            },
            icon = { mode ->
              when (mode) {
                PageThemeMode.LIGHT -> PenLabIcons.Sun
                PageThemeMode.DARK -> PenLabIcons.Moon
              }
            },
          )
          Spacer(Modifier.height(PenLabSpacing.xs))
          Text(
            text = "PDF pages always stay white.",
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
          )

          Spacer(Modifier.height(PenLabSpacing.lg))

          SettingFieldLabel("Projector paper")
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSegmentedControl(
            options = ProjectorPaper.entries,
            selected = viewSettings.projectorPaper,
            onSelect = viewSettings::setProjectorPaper,
            label = { it.label },
          )
          Spacer(Modifier.height(PenLabSpacing.xs))
          Text(
            text = "The paper shown by Projector view and screen recordings. Present mode mirrors the tablet.",
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
          )

          Spacer(Modifier.height(PenLabSpacing.xl))
          HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)

          // ---- Writing & input ----
          PenLabSectionHeader(title = "Writing & input", topPadding = PenLabSpacing.lg, bottomPadding = PenLabSpacing.sm)

          PenLabSwitchRow(
            label = "Draw with finger",
            subtitle = "Use a single finger to write and draw instead of panning.",
            checked = viewSettings.drawWithFinger,
            onCheckedChange = viewSettings::setDrawWithFinger,
            horizontalPadding = 0.dp,
          )
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSwitchRow(
            label = "Hold to snap shapes",
            subtitle = "Hold the stylus still at the end of a stroke to tidy lines and shapes.",
            checked = viewSettings.shapeSnapping,
            onCheckedChange = viewSettings::setShapeSnapping,
            horizontalPadding = 0.dp,
          )
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSwitchRow(
            label = "Tool demos on hover",
            subtitle = "Show a short demo when the pen hovers over a tool. With a finger, press and hold the tool.",
            checked = viewSettings.toolDemos,
            onCheckedChange = viewSettings::setToolDemos,
            horizontalPadding = 0.dp,
          )

          Spacer(Modifier.height(PenLabSpacing.md))
          SettingFieldLabel("Pressure sensitivity")
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSegmentedControl(
            options = PressureSensitivity.entries,
            selected = viewSettings.pressureSensitivity,
            onSelect = viewSettings::setPressureSensitivity,
            label = { it.label },
          )
          Spacer(Modifier.height(PenLabSpacing.xs))
          Text(
            text = "How strongly pen width responds to stylus pressure.",
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
          )

          Spacer(Modifier.height(PenLabSpacing.md))
          SettingFieldLabel("Stroke smoothing")
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSegmentedControl(
            options = StrokeSmoothing.entries,
            selected = viewSettings.strokeSmoothing,
            onSelect = viewSettings::setStrokeSmoothing,
            label = { it.label },
          )
          Spacer(Modifier.height(PenLabSpacing.xs))
          Text(
            text = "Evens out shaky lines in new strokes. The tip of the line stays under the pen.",
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
          )

          Spacer(Modifier.height(PenLabSpacing.md))
          SettingFieldLabel("Animations")
          Spacer(Modifier.height(PenLabSpacing.xs))
          PenLabSegmentedControl(
            options = MotionSpeed.entries,
            selected = Motion.speed,
            onSelect = Motion::set,
            label = { it.label },
            enabled = !Motion.systemOff,
          )
          if (Motion.systemOff) {
            Text(
              text = "Off because Android's Remove animations is on.",
              style = MaterialTheme.typography.bodySmall,
              color = scheme.onSurfaceVariant,
              modifier = Modifier.padding(top = PenLabSpacing.xs),
            )
          }

          Spacer(Modifier.height(PenLabSpacing.xl))
          HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)

          // ---- Toolbar ----
          PenLabSectionHeader(title = "Toolbar", topPadding = PenLabSpacing.lg, bottomPadding = PenLabSpacing.sm)

          // Pen slots stepper (− 4 +, range 1..6)
          Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = PenLabSpacing.touchTarget),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Pen slots",
                color = scheme.onSurface,
                style = MaterialTheme.typography.bodyLarge,
              )
              Text(
                text = "Quick-switch pens on the toolbar (1 to 6).",
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              PenLabIconButton(
                icon = PenLabIcons.Minus,
                contentDescription = "Fewer pen slots",
                enabled = toolbarConfig.penCount > MIN_PEN_COUNT,
                onClick = { toolbarConfig.setPenCount(toolbarConfig.penCount - 1) },
                iconSize = PenLabLayout.iconCompact,
              )
              Text(
                text = "${toolbarConfig.penCount}",
                color = scheme.onSurface,
                style = PenLabTextStyles.tabularLabel,
                modifier = Modifier.width(28.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
              )
              PenLabIconButton(
                icon = PenLabIcons.Plus,
                contentDescription = "More pen slots",
                enabled = toolbarConfig.penCount < MAX_PEN_COUNT,
                onClick = { toolbarConfig.setPenCount(toolbarConfig.penCount + 1) },
                iconSize = PenLabLayout.iconCompact,
              )
            }
          }

          Spacer(Modifier.height(PenLabSpacing.md))
          SettingFieldLabel("Dock position")
          Spacer(Modifier.height(PenLabSpacing.xs))
          val selectedDockOption = DockPositionOption.fromDockSide(toolDock.side)
          PenLabSegmentedControl(
            options = DockPositionOption.entries,
            selected = selectedDockOption,
            onSelect = { option ->
              val target = option.toDockSide(currentSide = toolDock.side)
              toolDock.dockTo(target)
            },
            label = { it.label },
          )

          Spacer(Modifier.height(PenLabSpacing.md))
          PenLabMenuItem(
            label = "Customise toolbar items",
            subtitle = "${toolbarConfig.visibleOrderedItems.size} items visible · tap to toggle or reorder",
            icon = PenLabIcons.PenTools,
            horizontalPadding = 0.dp, // the labels around it start at the section edge
            onClick = { customizeToolbarExpanded = !customizeToolbarExpanded },
            trailingContent = {
              Icon(
                imageVector = if (customizeToolbarExpanded) PenLabIcons.ChevronUp else PenLabIcons.ChevronDown,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(PenLabLayout.iconCompact),
              )
            },
          )

          AnimatedVisibility(visible = customizeToolbarExpanded) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(top = PenLabSpacing.xs),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              val order = toolbarConfig.order
              val visible = toolbarConfig.visible
              order.forEachIndexed { index, item ->
                val isVisible = item in visible
                val canDisable = !isVisible || visible.size > 1
                ToolbarItemCustomizeRow(
                  item = item,
                  penCount = toolbarConfig.penCount,
                  visible = isVisible,
                  canToggle = canDisable,
                  canMoveUp = index > 0,
                  canMoveDown = index < order.lastIndex,
                  onToggle = { toolbarConfig.toggleItem(item) },
                  onMoveUp = { toolbarConfig.moveItem(item, -1) },
                  onMoveDown = { toolbarConfig.moveItem(item, +1) },
                )
              }
            }
          }

          Spacer(Modifier.height(PenLabSpacing.sm))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(
              onClick = {
                toolbarConfig.reset()
                toolDock.dockTo(DockSide.TOP)
              },
              shape = PenLabShapes.pill,
              modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
              contentPadding = PaddingValues(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.sm),
            ) {
              Text("Reset toolbar", color = scheme.onSurface, style = MaterialTheme.typography.labelLarge)
            }
          }

          Spacer(Modifier.height(PenLabSpacing.xl))
          HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)

          // ---- Storage ----
          PenLabSectionHeader(title = "Storage", topPadding = PenLabSpacing.lg, bottomPadding = PenLabSpacing.sm)

          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = PenLabSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            // Same icon size and gap as the menu rows above, so the text lines up with theirs.
            Icon(
              imageVector = PenLabIcons.Folder,
              contentDescription = null,
              tint = if (storageShared) scheme.primary else scheme.onSurfaceVariant,
              modifier = Modifier.size(PenLabLayout.iconMedium),
            )
            Spacer(Modifier.width(PenLabSpacing.md))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = if (storageShared) "Documents/" + dev.penlab.app.notes.LibraryLocation.sharedFolderName(LocalContext.current.packageName) else "App storage",
                color = scheme.onSurface,
                style = MaterialTheme.typography.bodyLarge,
              )
              Text(
                text =
                  if (storageShared) "Shared storage is active. Notes survive reinstalling PenLab."
                  else "Notes are kept in private app storage. Allow access to store them in Documents/PenLab.",
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
              )
            }
            Spacer(Modifier.width(PenLabSpacing.md))
            if (storageShared) {
              Text(
                text = "Active",
                color = extended.success,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              )
            } else {
              Button(
                onClick = onAllowStorage,
                shape = PenLabShapes.pill,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                  ),
                modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
                contentPadding = PaddingValues(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.sm),
              ) {
                Text("Allow access", style = MaterialTheme.typography.labelLarge, maxLines = 1)
              }
            }
          }

          // Deleted notebooks wait in the trash: this is the one way to get them back later or free the space.
          if (onOpenTrash != null) {
            PenLabMenuItem(
              label = TRASH_TITLE,
              subtitle = "Restore deleted notebooks or remove them for good",
              icon = PenLabIcons.Delete,
              showChevron = true,
              horizontalPadding = 0.dp,
              onClick = onOpenTrash,
            )
          }

          // ---- Plugins ----
          Spacer(Modifier.height(PenLabSpacing.xl))
          HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)
          PenLabSectionHeader(title = "Plugins", topPadding = PenLabSpacing.lg, bottomPadding = PenLabSpacing.sm)
          if (pluginRows.isEmpty()) {
            Text(
              text =
                if (catalog != null) "No plugins installed yet. Get plugins below, or install one from a file; PenLab finds it by itself and lists it here."
                else "No plugins installed. A plugin is a separate app; PenLab finds it by itself and lists it here.",
              color = scheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodySmall,
            )
          } else {
            for (row in pluginRows) {
              PluginSettingsRow(
                row = row,
                onCheckedChange = { on -> if (!onPluginEnabled(row.packageName, on)) consentFor = row },
                onUninstall = onUninstallPlugin?.let { u -> { u(row.packageName) } },
                onSettings = onPluginSettings?.takeIf { row.canOpenSettings }?.let { open -> { open(row.packageName) } },
              )
              if (row.canRetry) {
                TextButton(
                  onClick = { onPluginRetry(row.packageName) },
                  modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
                ) {
                  Text("Try again", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
                }
              }
            }
          }

          if (catalog != null) {
            PenLabMenuItem(
              label = "Get plugins",
              subtitle = "Browse the PenLab plugins collection and install one with a tap.",
              icon = PenLabIcons.Download,
              horizontalPadding = 0.dp,
              showChevron = true,
              onClick = { catalogOpen = true },
            )
          }
          if (onInstallPlugin != null) {
            PenLabMenuItem(
              label = "Install a plugin from a file",
              subtitle = "Pick a plugin's .apk (from WhatsApp, Drive, Downloads). Android asks before installing.",
              icon = PenLabIcons.Plus,
              horizontalPadding = 0.dp,
              showChevron = true,
              onClick = onInstallPlugin,
            )
          }

          // ---- Updates ----
          if (onCheckUpdates != null) {
            Spacer(Modifier.height(PenLabSpacing.xl))
            HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)
            PenLabSectionHeader(title = "Updates", topPadding = PenLabSpacing.lg, bottomPadding = PenLabSpacing.sm)
            PenLabMenuItem(
              label = if (onInstallUpdate != null) "Install the update" else "Check for updates",
              subtitle = updateStatus ?: "PenLab $appVersion",
              icon = PenLabIcons.CloudSync,
              horizontalPadding = 0.dp,
              showChevron = true,
              onClick = onInstallUpdate ?: onCheckUpdates,
            )
            Spacer(Modifier.height(PenLabSpacing.xs))
            PenLabSwitchRow(
              label = "Check for updates automatically",
              subtitle = "About once a day PenLab looks for a newer version and tells you. Nothing personal is sent.",
              checked = viewSettings.autoUpdateCheck,
              onCheckedChange = viewSettings::setAutoUpdateCheckEnabled,
              horizontalPadding = 0.dp,
            )
          }

          // ---- Help & feedback ----
          if (onWelcomeGuide != null || onReport != null) {
            Spacer(Modifier.height(PenLabSpacing.xl))
            HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)
            PenLabSectionHeader(title = "Help & feedback", topPadding = PenLabSpacing.lg, bottomPadding = PenLabSpacing.sm)
            if (onWelcomeGuide != null) {
              PenLabMenuItem(
                label = "Welcome guide",
                subtitle = "Replay the quick look-and-paper setup.",
                icon = PenLabIcons.Sparkles,
                horizontalPadding = 0.dp,
                showChevron = true,
                onClick = onWelcomeGuide,
              )
            }
              if (onReport != null) {
                PenLabMenuItem(
                  label = "Bug / idea",
                  subtitle = "Tell us what broke or what you would like.",
                  icon = PenLabIcons.Idea,
                  horizontalPadding = 0.dp,
                  showChevron = true,
                  onClick = onReport,
                )
              }
            }
          }
          if (scrollState.canScrollBackward) {
            Box(
              Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(PenLabSpacing.md)
                .background(Brush.verticalGradient(listOf(sheetBg, Color.Transparent))),
            )
          }
          if (scrollState.canScrollForward) {
            Box(
              Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(PenLabSpacing.lg)
                .background(Brush.verticalGradient(listOf(Color.Transparent, sheetBg))),
            )
          }
        }
      }
    }
  }

  if (catalogOpen && catalog != null) {
    PluginCatalogSheet(
      catalog = catalog,
      pluginRows = pluginRows,
      onInstallFromFile = onInstallPlugin,
      onCheckUpdates = onCheckUpdates,
      onPluginSettings = onPluginSettings,
      onDismiss = { catalogOpen = false },
    )
  }

  consentFor?.let { row ->
    PenLabDialog(
      title = "Switch on “${row.name}”?",
      onDismiss = { consentFor = null },
      primaryLabel = "Switch on",
      onPrimaryClick = {
        consentFor = null
        onPluginConsent(row.packageName)
      },
    ) {
      Text(
        text = pluginConsentText(row),
        color = scheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
      )
    }
  }
}

/**
 * One installed plugin in Settings, laid out like the other rows (icon column, label, summary)
 * with its switch. "Details" opens the technical lines and, there, the Uninstall button: the
 * destructive action is one deliberate step away instead of a red word on every row.
 */
@Composable
private fun PluginSettingsRow(row: PluginRow, onCheckedChange: (Boolean) -> Unit, onUninstall: (() -> Unit)?, onSettings: (() -> Unit)? = null) {
  val scheme = MaterialTheme.colorScheme
  var showDetails by remember(row.packageName) { mutableStateOf(false) }
  val textStart = PenLabLayout.iconMedium + PenLabSpacing.md
  Column(Modifier.fillMaxWidth().padding(vertical = PenLabSpacing.xs)) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(min = PenLabSpacing.touchTarget)
          .clip(PenLabShapes.small)
          .toggleable(value = row.switchOn, enabled = row.switchEnabled, role = Role.Switch, onValueChange = onCheckedChange)
          .padding(vertical = PenLabSpacing.sm),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        PenLabIcons.Plugin,
        contentDescription = null,
        tint = scheme.onSurfaceVariant,
        modifier = Modifier.size(PenLabLayout.iconMedium),
      )
      Spacer(Modifier.width(PenLabSpacing.md))
      Column(Modifier.weight(1f).padding(end = PenLabSpacing.md), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(row.name, color = scheme.onSurface, style = MaterialTheme.typography.labelLarge)
        Text(pluginSummary(row), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
      }
      Switch(checked = row.switchOn, onCheckedChange = null, enabled = row.switchEnabled, colors = penLabSwitchColors())
    }
    Row(Modifier.padding(start = textStart - PenLabSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
      // The plugin's own settings, where people look for them (they were only in the More menu and a tile's long press).
      if (onSettings != null) {
        Row(
          modifier =
            Modifier
              .heightIn(min = PenLabSpacing.touchTarget)
              .clip(PenLabShapes.small)
              .clickable(role = Role.Button, onClickLabel = "Open ${row.name} settings", onClick = onSettings)
              .padding(horizontal = PenLabSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(PenLabIcons.Settings, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(PenLabLayout.iconSmall))
          Spacer(Modifier.width(PenLabSpacing.xs))
          Text("Settings", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(PenLabSpacing.sm))
      }
      Row(
        modifier =
          Modifier
            .heightIn(min = PenLabSpacing.touchTarget)
            .clip(PenLabShapes.small)
            .clickable(role = Role.Button) { showDetails = !showDetails }
            .padding(horizontal = PenLabSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Details", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(PenLabSpacing.xs))
        Icon(
          if (showDetails) PenLabIcons.ChevronUp else PenLabIcons.ChevronDown,
          contentDescription = null,
          tint = scheme.primary,
          modifier = Modifier.size(PenLabLayout.iconSmall),
        )
      }
    }
    AnimatedVisibility(visible = showDetails) {
      Column(
        Modifier.padding(start = textStart, bottom = PenLabSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(PenLabSpacing.md),
      ) {
        Text(pluginSubtitle(row), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        if (onUninstall != null) {
          OutlinedButton(
            onClick = onUninstall,
            shape = PenLabShapes.pill,
            border = BorderStroke(PenLabLayout.hairline, scheme.error.copy(alpha = 0.5f)),
            contentPadding = PaddingValues(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.sm),
          ) {
            Icon(PenLabIcons.Delete, contentDescription = null, tint = scheme.error, modifier = Modifier.size(PenLabLayout.iconSmall))
            Spacer(Modifier.width(PenLabSpacing.sm))
            Text("Uninstall ${row.name}", color = scheme.error, style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}

/**
 * The short line under a plugin's name: a problem if there is one, else what it adds to PenLab
 * and whether it is PenLab's own. The technical lines are in [pluginSubtitle], behind Details.
 */
internal fun pluginSummary(row: PluginRow): String {
  row.problem?.let { return "Cannot be used: $it" }
  if (row.switchedOff) return "Stopped working: off until PenLab restarts"
  if (row.changedSinceConsent) return "Changed since you switched it on: switch it on to review"
  val adds = row.capabilities.map { it.substringBefore(" · ") }.distinct()
  val what = if (adds.isEmpty()) null else "Adds " + adds.joinToString(", ")
  val trust = if (row.trusted) "Trusted" else "Not verified: from another developer"
  return listOfNotNull(what, trust).joinToString(" · ")
}

/** The technical lines behind a plugin's Details in Settings. */
internal fun pluginSubtitle(row: PluginRow): String =
  buildList {
    add(row.problem?.let { "Cannot be used: $it" } ?: if (row.trusted) "Signed with PenLab's own certificate" else "Not verified: from another developer")
    add(row.packageName)
    if (row.capabilities.isNotEmpty()) add(row.capabilities.joinToString(", "))
    if (row.readsFolderNotebooks) add("Reads notebook names in the folder it is opened from")
    if (row.capturesPage) add("Can record the open page while it records (only the page, not the rest of the screen)")
    add(if (row.permissions.isEmpty()) "Declares no permissions" else "Declares: " + row.permissions.joinToString(", "))
    if (row.switchedOff) add("Stopped working: off until PenLab restarts")
  }.joinToString("\n")

/** What the one-time consent dialog says a plugin can reach. */
internal fun pluginConsentText(row: PluginRow): String =
  (if (row.changedSinceConsent) "It changed since you switched it on (it can reach more, or it is signed by another certificate), so PenLab asks again.\n\n" else "") +
    "This plugin comes from another developer (${row.packageName}); PenLab cannot vouch for it.\n\n" +
    "When you use it, it receives what you give it: the ink and items you select, or the file you import with it. " +
    (if (row.readsFolderNotebooks) "It also reads the names of notebooks in the folder you open it from. " else "") +
    (if (row.capturesPage) "While you record with it, it receives a video picture of the open page (only the page, not the rest of the screen). " else "") +
    "It can add things to your pages. " +
    (if (row.permissions.isEmpty()) "It declares no extra permissions." else "It declares these permissions: ${row.permissions.joinToString(", ")}.") +
    "\n\nYou can switch it off here at any time."

@Composable
private fun SettingFieldLabel(text: String) {
  Text(
    text = text,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.labelLarge,
  )
}

private enum class DockPositionOption(val label: String) {
  TOP("Top"),
  BOTTOM("Bottom"),
  LEFT("Left"),
  RIGHT("Right"),
  FLOATING("Float"),
  CORNER("Corner");

  fun toDockSide(currentSide: DockSide): DockSide =
    when (this) {
      TOP -> DockSide.TOP
      BOTTOM -> DockSide.BOTTOM
      LEFT -> DockSide.LEFT
      RIGHT -> DockSide.RIGHT
      FLOATING -> DockSide.FLOATING
      CORNER -> if (currentSide.isCorner) currentSide else DockSide.BOTTOM_RIGHT
    }

  companion object {
    fun fromDockSide(side: DockSide): DockPositionOption =
      when {
        side == DockSide.TOP -> TOP
        side == DockSide.BOTTOM -> BOTTOM
        side == DockSide.LEFT -> LEFT
        side == DockSide.RIGHT -> RIGHT
        side == DockSide.FLOATING -> FLOATING
        else -> CORNER
      }
  }
}

private fun toolbarItemIcon(item: ToolbarItem): ImageVector =
  when (item) {
    ToolbarItem.PENS -> PenLabIcons.Pen
    ToolbarItem.ERASER -> PenLabIcons.Eraser
    ToolbarItem.SELECT -> PenLabIcons.Lasso
    ToolbarItem.FILL -> PenLabIcons.Fill
    ToolbarItem.TOOLS -> PenLabIcons.Ruler
    ToolbarItem.MORE -> PenLabIcons.ChevronDown
    ToolbarItem.UNDO_REDO -> PenLabIcons.Undo
    ToolbarItem.HIGHLIGHTER -> PenLabIcons.Highlighter
    ToolbarItem.TEXT -> PenLabIcons.Text
    ToolbarItem.LAYERS -> PenLabIcons.Layers
    ToolbarItem.CLEAR -> PenLabIcons.Clear
  }

@Composable
private fun ToolbarItemCustomizeRow(
  item: ToolbarItem,
  penCount: Int,
  visible: Boolean,
  canToggle: Boolean,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onToggle: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val displayLabel = if (item == ToolbarItem.PENS) "Pens ($penCount)" else item.label
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = PenLabSpacing.touchTarget)
        .clip(PenLabShapes.small)
        .padding(start = PenLabSpacing.sm, end = PenLabSpacing.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = toolbarItemIcon(item),
      contentDescription = null,
      tint = if (visible) scheme.onSurface else PenLabComponentTokens.toolIconDisabled,
      modifier = Modifier.size(19.dp),
    )
    Spacer(Modifier.width(PenLabSpacing.md))
    Text(
      text = displayLabel,
      color = if (visible) scheme.onSurface else scheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodyMedium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    val arrowTint = if (!visible) PenLabComponentTokens.toolIconDisabled else null
    PenLabIconButton(
      icon = PenLabIcons.ChevronUp,
      contentDescription = "Move ${item.label} up",
      enabled = canMoveUp,
      onClick = onMoveUp,
      iconSize = PenLabLayout.iconCompact,
      tint = arrowTint,
    )
    PenLabIconButton(
      icon = PenLabIcons.ChevronDown,
      contentDescription = "Move ${item.label} down",
      enabled = canMoveDown,
      onClick = onMoveDown,
      iconSize = PenLabLayout.iconCompact,
      tint = arrowTint,
    )
    Spacer(Modifier.width(PenLabSpacing.xs))
    Switch(
      checked = visible,
      onCheckedChange = { onToggle() },
      enabled = canToggle,
      colors = penLabSwitchColors(),
    )
  }
}

/**
 * Selectable swatch tile previewing an [AccentTheme]'s actual surface, background, and primary
 * tokens in the current Light/Dark mode.
 */
@Composable
internal fun AccentLookTile(
  look: AccentTheme,
  isDark: Boolean,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scheme = MaterialTheme.colorScheme
  val preview = penLabColorScheme(look, isDark)
  val borderColor by animateColorAsState(
    targetValue = if (selected) scheme.primary else scheme.outlineVariant,
    animationSpec = Motion.tween(140),
    label = "accentTileBorder",
  )
  val bgColor by animateColorAsState(
    targetValue = if (selected) scheme.primaryContainer else scheme.surface,
    animationSpec = Motion.tween(140),
    label = "accentTileBg",
  )
  val titleColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface
  val subtitleColor = if (selected) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant
  val description =
    when (look) {
      AccentTheme.BLUEPRINT -> "Cool slate & cobalt"
      AccentTheme.COPPER -> "Warm stone & clay"
    }

  Row(
    modifier =
      modifier
        .heightIn(min = 68.dp)
        .clip(PenLabShapes.medium)
        .background(bgColor)
        .border(if (selected) 2.dp else 1.dp, borderColor, PenLabShapes.medium)
        .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = PenLabSpacing.md, vertical = PenLabSpacing.md)
        .semantics { contentDescription = "${look.label} accent look, $description" },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Mini dual swatch: surface backdrop + primary accent dot
    Box(
      modifier =
        Modifier
          .size(36.dp)
          .clip(PenLabShapes.small)
          .background(preview.background)
          .border(1.dp, preview.outlineVariant, PenLabShapes.small),
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier =
          Modifier
            .size(18.dp)
            .clip(PenLabShapes.pill)
            .background(preview.primary),
      )
    }
    Spacer(Modifier.width(PenLabSpacing.md))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = look.label,
        color = titleColor,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
      )
      Text(
        text = description,
        color = subtitleColor,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
      )
    }
    if (selected) {
      Spacer(Modifier.width(PenLabSpacing.sm))
      Icon(
        imageVector = PenLabIcons.CheckBare,
        contentDescription = null,
        tint = scheme.primary,
        modifier = Modifier.size(PenLabLayout.iconMedium),
      )
    }
  }
}
