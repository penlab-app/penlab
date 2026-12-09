package dev.penlab.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.penlab.app.notes.cleanFolder
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.flatCardSurface

/**
 * The one "Move to folder" dialog, for a notebook (from the library or from inside it) and for a
 * folder. The folders are a tree in a fixed-height list (the dialog keeps its size and the list
 * scrolls); the place it is in now is marked "Current" and cannot be picked, so Move only lights up
 * once another place is chosen. "New folder…" names a folder inside the chosen one and selects it;
 * it is only created by the move itself (the move makes the path), so Cancel leaves nothing behind.
 *
 * [current] is where the notebook or folder is now ("" = top level). For a folder, [movingFolder] is
 * its own path, so it and its subfolders are left out, and [onMove] gets the new parent.
 */
@Composable
fun MoveToFolderDialog(
  itemName: String,
  current: String,
  folders: List<String>,
  folderColors: Map<String, Int>,
  onDismiss: () -> Unit,
  movingFolder: String? = null,
  onMove: (String) -> Unit,
) {
  val here = remember(current) { cleanFolder(current) }
  var target by remember { mutableStateOf(here) }
  var pending by remember { mutableStateOf<String?>(null) }
  var naming by remember { mutableStateOf(false) }
  var newName by remember { mutableStateOf("") }
  val rows = remember(folders, here, movingFolder, pending) { folderTree(folders, here, movingFolder, pending) }
  val listState = rememberLazyListState()

  // Open with the current place in view, a row of context above it.
  LaunchedEffect(Unit) {
    val i = rows.indexOfFirst { it.isCurrent }
    if (i > 1) listState.scrollToItem(i - 1)
  }
  // A folder just named is selected; bring it into view.
  LaunchedEffect(pending) {
    val i = pending?.let { p -> rows.indexOfFirst { it.path == p } } ?: -1
    if (i >= 0) listState.animateScrollToItem((i - 1).coerceAtLeast(0))
  }

  val parentName = rows.firstOrNull { it.path == target }?.name ?: LIBRARY_ROOT_LABEL
  fun createFolder() {
    val path = newFolderPath(target, newName) ?: return
    // An existing folder of that name is simply selected.
    if (rows.none { it.path == path }) pending = path
    target = path
    naming = false
    newName = ""
  }

  PenLabDialog(
    title = "Move “$itemName”",
    subtitle = "Now in ${rows.firstOrNull { it.isCurrent }?.name ?: LIBRARY_ROOT_LABEL}. Choose where it goes.",
    onDismiss = onDismiss,
    primaryLabel = "Move",
    primaryEnabled = target != here,
    onPrimaryClick = { onMove(target) },
  ) {
    val scheme = MaterialTheme.colorScheme
    val idleTint = scheme.onSurfaceVariant
    LazyColumn(
      state = listState,
      contentPadding = PaddingValues(PenLabSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(2.dp),
      modifier =
        Modifier
          .fillMaxWidth()
          // Phone in landscape: the dialog is ~200 dp tall, so a fixed 336 dp list overflowed it. The list takes
          // at most 45% of the window's height there; on a tablet it is the usual 336 dp.
          .height(minOf(PenLabLayout.folderPickerHeight, (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f).dp))
          .flatCardSurface(PenLabShapes.medium, PenLabComponentTokens.dialogBg, PenLabComponentTokens.panelBorder)
          .selectableGroup(),
    ) {
      items(rows, key = { it.path }, contentType = { "folder" }) { row ->
        val colour = if (row.path.isEmpty()) null else folderColor(row.path, folderColors)
        FolderPickerRow(
          row = row,
          selected = row.path == target && !row.isCurrent,
          iconTint = colour?.let { Color(it) } ?: idleTint,
          onSelect = { target = row.path },
        )
      }
    }
    if (naming) {
      NewFolderField(
        value = newName,
        onValueChange = { newName = it },
        parentName = parentName,
        onCreate = ::createFolder,
        onCancel = {
          naming = false
          newName = ""
        },
      )
    } else {
      Row(
        Modifier
          .fillMaxWidth()
          .heightIn(min = PenLabSpacing.touchTarget)
          .clip(PenLabShapes.small)
          .clickable(role = Role.Button) { naming = true }
          .padding(horizontal = PenLabSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(PenLabIcons.FolderPlus, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(PenLabLayout.iconMedium))
        Spacer(Modifier.width(PenLabSpacing.md))
        Text("New folder in $parentName…", color = scheme.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/** One folder (or the top level) in the tree: icon in its folder colour, name, "Current" or a check. */
@Composable
private fun FolderPickerRow(row: FolderRow, selected: Boolean, iconTint: Color, onSelect: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val selectedBg = PenLabComponentTokens.chipSelectedBg
  val bg by animateColorAsState(if (selected) selectedBg else Color.Transparent, Motion.tween(120), label = "folderRowBg")
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = PenLabSpacing.touchTarget)
      .clip(PenLabShapes.small)
      .drawBehind { drawRect(bg) }
      .selectable(selected = selected, enabled = !row.isCurrent, role = Role.RadioButton, onClick = onSelect)
      .padding(start = PenLabSpacing.md + PenLabLayout.folderTreeIndent * row.depth, end = PenLabSpacing.md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      if (row.path.isEmpty()) PenLabIcons.AllNotebooks else PenLabIcons.Folder,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(PenLabLayout.iconMedium),
    )
    Spacer(Modifier.width(PenLabSpacing.md))
    Text(
      row.name,
      color = when {
        selected -> PenLabComponentTokens.chipSelectedContent
        row.isCurrent -> scheme.onSurfaceVariant
        else -> scheme.onSurface
      },
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (row.isCurrent) {
      Spacer(Modifier.width(PenLabSpacing.sm))
      Text("Current", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    } else if (selected) {
      Spacer(Modifier.width(PenLabSpacing.sm))
      Icon(PenLabIcons.CheckBare, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(PenLabLayout.iconSmall))
    }
  }
}

/** The name field that replaces the "New folder…" row: Done or Create makes it, the cross gives up. */
@Composable
private fun NewFolderField(value: String, onValueChange: (String) -> Unit, parentName: String, onCreate: () -> Unit, onCancel: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  // "/" is reported as soon as it is typed; an empty name just keeps Create off.
  val problem = newFolderNameProblem(value)?.takeIf { value.isNotBlank() }
  Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
    OutlinedTextField(
      value = value,
      onValueChange = onValueChange,
      label = { Text("New folder in $parentName") },
      singleLine = true,
      isError = problem != null,
      supportingText = problem?.let { { Text(it) } },
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { onCreate() }),
      shape = PenLabShapes.small,
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedTextColor = scheme.onSurface,
          unfocusedTextColor = scheme.onSurface,
          focusedBorderColor = scheme.primary,
          unfocusedBorderColor = scheme.outlineVariant,
          focusedLabelColor = scheme.primary,
          unfocusedLabelColor = scheme.onSurfaceVariant,
          cursorColor = scheme.primary,
        ),
      modifier = Modifier.weight(1f).focusRequester(focus),
    )
    Spacer(Modifier.width(PenLabSpacing.xs))
    TextButton(
      onClick = onCreate,
      enabled = newFolderNameProblem(value) == null,
      modifier = Modifier.padding(top = PenLabSpacing.sm).heightIn(min = PenLabSpacing.touchTarget),
    ) {
      Text("Create", style = MaterialTheme.typography.labelLarge)
    }
    PenLabIconButton(
      icon = PenLabIcons.Close,
      contentDescription = "Cancel new folder",
      onClick = onCancel,
      modifier = Modifier.padding(top = PenLabSpacing.xs),
    )
  }
}
