package dev.penlab.app.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.penlab.app.plugins.catalog.CatalogAction
import dev.penlab.app.plugins.catalog.CatalogChecks
import dev.penlab.app.plugins.catalog.CatalogController
import dev.penlab.app.plugins.catalog.CatalogController.ListState
import dev.penlab.app.plugins.catalog.CatalogController.NoteKind
import dev.penlab.app.plugins.catalog.CatalogController.Phase
import dev.penlab.app.plugins.catalog.CatalogDebug
import dev.penlab.app.plugins.catalog.CatalogPlugin
import dev.penlab.app.plugins.external.PluginRow
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabEmptyState
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.components.PenLabMenuItem
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles
import dev.penlab.app.ui.theme.softShadow

/**
 * "Get plugins": the plugins PenLab's catalog offers, each with one button (Install, Update, Open) or
 * the word Installed. Opened from Settings › Plugins (and from the toolbar's More panel when no plugin is
 * there yet). Laid out like Settings: one surface, hairlines, rows with an icon column. Every name and
 * line comes from the catalog at run time; nothing about any plugin is written here.
 *
 * The intro says up front what will be asked (Android's prompt, then PenLab's one-time consent for a
 * plugin from another developer), so the questions that follow are expected rather than surprising.
 */
@Composable
fun PluginCatalogSheet(
  catalog: CatalogController,
  /** The plugins PenLab found on the device, to say whether an installed one is switched on. */
  pluginRows: List<PluginRow>,
  /** The existing "Install a plugin from a file" picker; kept as the second way in. */
  onInstallFromFile: (() -> Unit)?,
  /** Checks for a newer PenLab (offered when the catalog is in a newer format); null hides it. */
  onCheckUpdates: (() -> Unit)?,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  LaunchedEffect(Unit) { catalog.refresh() }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
      Column(Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = PenLabSpacing.xl, end = PenLabSpacing.md, top = PenLabSpacing.lg, bottom = PenLabSpacing.md),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            "Get plugins",
            color = scheme.onSurface,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f).semantics { heading() },
          )
          PenLabIconButton(icon = PenLabIcons.Close, contentDescription = "Close Get plugins", onClick = onDismiss)
        }
        HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = PenLabSpacing.xl, vertical = PenLabSpacing.lg),
        ) {
          Text(
            "Plugins add features to PenLab. Each one is a small app from the PenLab plugins collection on GitHub. " +
              "Android asks you to confirm every install; a plugin from another developer then asks once before it is switched on. " +
              "This page fetches the list from GitHub; nothing about you is sent.",
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
          )
          catalog.testIndex?.let { url ->
            Spacer(Modifier.height(PenLabSpacing.sm))
            Text("Test list (debug build): $url", color = LocalPenLabColors.current.warning, style = MaterialTheme.typography.labelMedium)
          }
          Spacer(Modifier.height(PenLabSpacing.md))
          CatalogList(catalog, pluginRows, onInstallFromFile, onCheckUpdates)

          if (onInstallFromFile != null) {
            Spacer(Modifier.height(PenLabSpacing.md))
            HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)
            Spacer(Modifier.height(PenLabSpacing.xs))
            PenLabMenuItem(
              label = "Install a plugin from a file",
              subtitle = "For a plugin someone sent you as an .apk. Android asks before installing.",
              icon = PenLabIcons.FilePlus,
              horizontalPadding = 0.dp,
              showChevron = true,
              onClick = onInstallFromFile,
            )
          }
          if (CatalogDebug.AVAILABLE) TestIndexField(onChanged = catalog::refresh)
        }
      }
    }
  }

  catalog.permissionFor?.let { plugin ->
    PenLabDialog(
      title = "Allow PenLab to install plugins",
      onDismiss = catalog::dismissPermission,
      primaryLabel = "Open Android settings",
      onPrimaryClick = catalog::openInstallPermission,
    ) {
      Text(
        "Android asks once before an app may install other apps. On the next screen, switch on " +
          "“Allow from this source” for PenLab, then come back: “${plugin.name}” downloads and installs from there.",
        color = scheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
      )
    }
  }
}

@Composable
private fun CatalogList(
  catalog: CatalogController,
  pluginRows: List<PluginRow>,
  onInstallFromFile: (() -> Unit)?,
  onCheckUpdates: (() -> Unit)?,
) {
  val scheme = MaterialTheme.colorScheme
  when (val state = catalog.list) {
    ListState.Loading ->
      Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = PenLabSpacing.touchTarget).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CircularProgressIndicator(modifier = Modifier.size(PenLabLayout.iconMedium), strokeWidth = 2.dp)
        Spacer(Modifier.width(PenLabSpacing.md))
        Text("Getting the list…", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      }
    ListState.NotPublished ->
      CatalogEmpty(
        title = "No plugins published yet",
        description = "The PenLab plugins collection has no list yet. A plugin you have as a file can still be installed below.",
        onRetry = catalog::refresh,
      )
    is ListState.Unavailable ->
      CatalogEmpty(
        title = "Can't reach the plugin list",
        description = "Check the connection and try again. ${state.reason.replaceFirstChar { it.uppercase() }.trimEnd('.')}.",
        onRetry = catalog::refresh,
      )
    ListState.NeedsNewerPenLab ->
      CatalogEmpty(
        title = "Update PenLab to see plugins",
        description = "The plugin list is in a newer format than this version of PenLab reads.",
        onRetry = onCheckUpdates ?: catalog::refresh,
        retryLabel = if (onCheckUpdates != null) "Check for updates" else "Try again",
      )
    is ListState.Loaded -> {
      if (state.plugins.isEmpty()) {
        CatalogEmpty(
          title = "No plugins for this PenLab yet",
          description =
            if (state.needNewerPenLab > 0) "The collection's plugins need a newer PenLab. Settings › Updates checks for one."
            else "The collection is empty for now.",
          onRetry = catalog::refresh,
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(PenLabSpacing.xs)) {
          val busyHere = catalog.busy
          for (plugin in state.plugins) {
            CatalogRow(
              plugin = plugin,
              catalog = catalog,
              switchedOn = pluginRows.firstOrNull { it.packageName == plugin.packageName }?.switchOn,
              otherBusy = busyHere != null && busyHere.packageName != plugin.packageName,
            )
          }
          if (state.needNewerPenLab > 0) {
            Text(
              if (state.needNewerPenLab == 1) "One more plugin needs a newer PenLab." else "${state.needNewerPenLab} more plugins need a newer PenLab.",
              color = scheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.padding(top = PenLabSpacing.sm),
            )
          }
        }
      }
    }
  }
}

/** Calm, not alarming: nothing is broken in PenLab, the list just is not there. "Install from a file" stays right below. */
@Composable
private fun CatalogEmpty(title: String, description: String, onRetry: () -> Unit, retryLabel: String = "Try again") {
  PenLabEmptyState(
    icon = PenLabIcons.Plugin,
    title = title,
    description = description,
    primaryActionLabel = retryLabel,
    onPrimaryAction = onRetry,
    modifier = Modifier.fillMaxWidth(),
  )
}

/**
 * One plugin: icon, name, its line, "version · size", and the button. While it installs, a progress bar
 * and Cancel sit under it; afterwards the outcome stays there as one line, announced by TalkBack.
 */
@Composable
private fun CatalogRow(plugin: CatalogPlugin, catalog: CatalogController, switchedOn: Boolean?, otherBusy: Boolean) {
  val scheme = MaterialTheme.colorScheme
  val installed = catalog.installed[plugin.packageName]
  val action = CatalogChecks.action(installed?.versionCode, plugin.versionCode, installed?.hasLauncher == true)
  val busy = catalog.busy?.takeIf { it.packageName == plugin.packageName }
  val note = catalog.notes[plugin.packageName]
  val size = CatalogChecks.sizeLabel(plugin.sizeBytes)
  val textStart = PenLabLayout.iconMedium + PenLabSpacing.md

  Column(Modifier.fillMaxWidth().padding(vertical = PenLabSpacing.xs)) {
    Row(Modifier.fillMaxWidth().heightIn(min = PenLabSpacing.touchTarget), verticalAlignment = Alignment.CenterVertically) {
      Icon(PenLabIcons.Plugin, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
      Spacer(Modifier.width(PenLabSpacing.md))
      Column(Modifier.weight(1f).padding(end = PenLabSpacing.md), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(plugin.name, color = scheme.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (plugin.summary.isNotEmpty()) {
          Text(plugin.summary, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(metaLine(plugin, size, action, installed?.versionCode, switchedOn), color = scheme.onSurfaceVariant, style = PenLabTextStyles.tabularSmall)
      }
      if (busy == null) {
        CatalogActionButton(
          action = action,
          name = plugin.name,
          size = size,
          enabled = !otherBusy,
          onInstall = { catalog.install(plugin) },
          onOpen = { catalog.open(plugin) },
        )
      }
    }
    if (busy != null) {
      CatalogProgress(busy.phase, plugin.name, onCancel = catalog::cancel, modifier = Modifier.padding(start = textStart))
    } else if (note != null) {
      val colors = LocalPenLabColors.current
      val color =
        when (note.kind) {
          NoteKind.DONE -> colors.success
          NoteKind.INFO -> scheme.onSurfaceVariant
          NoteKind.WARNING -> colors.warning
          NoteKind.ERROR -> scheme.error
        }
      Text(
        note.text,
        color = color,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(start = textStart, top = PenLabSpacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
      )
    }
  }
}

/** "0.3.0 · 4.2 MB", plus what is on the tablet when that differs ("you have 0.2.x") or the plugin is off. */
private fun metaLine(plugin: CatalogPlugin, size: String, action: CatalogAction, installedCode: Long?, switchedOn: Boolean?): String =
  buildList {
    add(plugin.versionName)
    add(size)
    if (action == CatalogAction.UPDATE && installedCode != null) add("update available")
    if (action != CatalogAction.INSTALL && switchedOn == false) add("off: switch it on in Settings › Plugins")
  }.joinToString(" · ")

@Composable
private fun CatalogActionButton(action: CatalogAction, name: String, size: String, enabled: Boolean, onInstall: () -> Unit, onOpen: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  when (action) {
    CatalogAction.INSTALL, CatalogAction.UPDATE -> {
      val label = if (action == CatalogAction.INSTALL) "Install" else "Update"
      Button(
        onClick = onInstall,
        enabled = enabled,
        shape = PenLabShapes.pill,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
            disabledContainerColor = PenLabComponentTokens.chipIdleBg,
            disabledContentColor = scheme.onSurfaceVariant,
          ),
        contentPadding = PaddingValues(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.sm),
        modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).semantics { contentDescription = "$label $name, $size" },
      ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
      }
    }
    CatalogAction.OPEN ->
      OutlinedButton(
        onClick = onOpen,
        shape = PenLabShapes.pill,
        contentPadding = PaddingValues(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.sm),
        modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).semantics { contentDescription = "Open $name (installed)" },
      ) {
        Text("Open", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
      }
    CatalogAction.INSTALLED ->
      Row(
        modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).clearAndSetSemantics { contentDescription = "$name is installed" },
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(PenLabIcons.Check, contentDescription = null, tint = LocalPenLabColors.current.success, modifier = Modifier.size(PenLabLayout.iconSmall))
        Spacer(Modifier.width(PenLabSpacing.xs))
        Text("Installed", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
      }
  }
}

@Composable
private fun CatalogProgress(phase: Phase, name: String, onCancel: () -> Unit, modifier: Modifier = Modifier) {
  val scheme = MaterialTheme.colorScheme
  val status =
    when (phase) {
      is Phase.Downloading -> "Downloading… ${(phase.progress * 100).toInt()}%"
      Phase.Preparing -> "Checking the download…"
      Phase.WithAndroid -> "Waiting for Android's installer…"
    }
  Column(modifier.fillMaxWidth().padding(top = PenLabSpacing.xs)) {
    if (phase is Phase.Downloading) {
      LinearProgressIndicator(
        progress = { phase.progress.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = "Downloading $name, ${(phase.progress * 100).toInt()} percent" },
        color = scheme.primary,
        trackColor = PenLabComponentTokens.chipIdleBg,
      )
    } else {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = scheme.primary, trackColor = PenLabComponentTokens.chipIdleBg)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      // Not a live region: it changes at every percent, which TalkBack would read out one by one. The
      // bar carries the percentage; the outcome line under the row is announced instead.
      Text(
        status,
        color = scheme.onSurfaceVariant,
        style = PenLabTextStyles.tabularSmall,
        modifier = Modifier.weight(1f),
      )
      TextButton(
        onClick = onCancel,
        modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget).semantics { contentDescription = "Cancel installing $name" },
      ) {
        Text("Cancel", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

/**
 * Debug builds only (CatalogDebug.AVAILABLE): the address of a test index.json. Empty = the real catalog.
 * Release builds never draw this and have no override behind it.
 */
@Composable
private fun TestIndexField(onChanged: () -> Unit) {
  val context = LocalContext.current
  var text by remember { mutableStateOf(CatalogDebug.indexUrl(context).orEmpty()) }
  Spacer(Modifier.height(PenLabSpacing.lg))
  Text("Debug build: test catalog address", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
  Row(verticalAlignment = Alignment.CenterVertically) {
    OutlinedTextField(
      value = text,
      onValueChange = { text = it },
      singleLine = true,
      placeholder = { Text("http://localhost:8765/index.json") },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
      modifier = Modifier.weight(1f),
    )
    TextButton(
      onClick = {
        CatalogDebug.setIndexUrl(context, text.ifBlank { null })
        onChanged()
      },
      modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
    ) {
      Text("Use", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
  }
}
