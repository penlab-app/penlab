package dev.penlab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.search.FolderMatch
import dev.penlab.app.search.HandwritingIndex
import dev.penlab.app.search.NoteMatch
import dev.penlab.app.search.SearchGroups
import dev.penlab.app.search.SearchResults
import dev.penlab.app.search.SearchTarget
import dev.penlab.app.ui.components.PenLabIconButton
import dev.penlab.app.ui.components.PenLabPopoverSurface
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.flatCardSurface
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabTextStyles
import dev.penlab.app.ui.theme.floatingChromeSurface

/** Clamps a search match index into `[0, count - 1]` (or `0` when there are no matches). */
internal fun clampSearchStepperIndex(index: Int, count: Int): Int =
  if (count <= 0) 0 else index.coerceIn(0, count - 1)

/**
 * Handwriting search: a box, what the reader is doing, and the lines that matched.
 * Tapping a result jumps there (the panel closes; [SearchStepper] then steps through the rest).
 */
@Composable
fun SearchPanel(
  query: String,
  onQueryChange: (String) -> Unit,
  hits: List<HandwritingIndex.Hit>,
  status: HandwritingIndex.Status,
  paged: Boolean,
  onOpen: (index: Int) -> Unit,
  isPalm: () -> Boolean,
  modifier: Modifier = Modifier,
  activeIndex: Int? = null,
  onStepHit: ((index: Int) -> Unit)? = null,
) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  PenLabPopoverSurface(
    isPalm = isPalm,
    modifier = modifier.width(320.dp),
    verticalArrangement = Arrangement.spacedBy(PenLabSpacing.sm),
  ) {
    Text("Search handwriting", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    OutlinedTextField(
      value = query,
      onValueChange = onQueryChange,
      singleLine = true,
      placeholder = { Text("A word you wrote…", color = MaterialTheme.colorScheme.onSurfaceVariant) },
      trailingIcon =
        if (query.isNotEmpty()) {
          {
            PenLabIconButton(
              icon = PenLabIcons.Close,
              contentDescription = "Clear search",
              iconSize = PenLabLayout.iconCompact,
              onClick = { onQueryChange("") },
            )
          }
        } else null,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { if (hits.isNotEmpty()) onOpen(0) }),
      colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        cursorColor = MaterialTheme.colorScheme.primary,
      ),
      modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
    statusText(status)?.let { Text(it, color = PenLabColors.iconDisabled, style = MaterialTheme.typography.bodySmall) }
    if (query.isNotBlank()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val current = activeIndex?.let { clampSearchStepperIndex(it, hits.size) }
        Text(
          text =
            when {
              hits.isEmpty() -> "No matches"
              current != null -> "${current + 1} of ${hits.size}"
              hits.size == 1 -> "1 match"
              else -> "${hits.size} matches"
            },
          color = PenLabColors.icon,
          style = PenLabTextStyles.tabularLabel,
          modifier = Modifier.weight(1f),
        )
        if (hits.isNotEmpty()) {
          val step = onStepHit ?: onOpen
          val idx = current ?: -1
          StepperIconButton(PenLabIcons.Back, "Previous match", enabled = hits.size > 1 && idx > 0) {
            step(clampSearchStepperIndex(idx - 1, hits.size))
          }
          StepperIconButton(PenLabIcons.ChevronRight, "Next match", enabled = idx < hits.lastIndex) {
            step(clampSearchStepperIndex(if (idx < 0) 0 else idx + 1, hits.size))
          }
        }
      }
    }
    // Shrinks rather than slides under the keyboard: on a phone in landscape the keyboard leaves little room.
    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 360.dp)) {
      itemsIndexed(hits) { index, hit ->
        Row(
          Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpen(index) }.heightIn(min = PenLabSpacing.touchTarget).padding(horizontal = PenLabSpacing.sm, vertical = 10.dp)
            .semantics { contentDescription = (if (paged) "Page ${hit.line.page + 1}: " else "") + hit.line.text },
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (paged) {
            Text("p. ${hit.line.page + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = PenLabTextStyles.tabularMedium, modifier = Modifier.width(44.dp))
          }
          Text(highlighted(hit), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

/** After jumping to a result: "2 of 7" with previous / next, and close. */
@Composable
fun SearchStepper(index: Int, count: Int, onStep: (Int) -> Unit, onClose: () -> Unit, isPalm: () -> Boolean, modifier: Modifier = Modifier) {
  if (count <= 0) return
  val safeIndex = clampSearchStepperIndex(index, count)
  Row(
    modifier
      .floatingChromeSurface(
        shape = PenLabShapes.pill,
        background = PenLabComponentTokens.chromePillBg,
        elevation = 8.dp,
        subtleLightHairline = true,
        borderColor = PenLabComponentTokens.chromePillBorder,
        isDark = LocalPenLabColors.current.isDark,
      )
      .ignorePalm(isPalm)
      .padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    StepperIconButton(PenLabIcons.Back, "Previous match", enabled = safeIndex > 0) {
      onStep(clampSearchStepperIndex(safeIndex - 1, count))
    }
    Text("${safeIndex + 1} of $count", color = MaterialTheme.colorScheme.onSurface, style = PenLabTextStyles.tabularLabel, modifier = Modifier.padding(horizontal = PenLabSpacing.sm))
    StepperIconButton(PenLabIcons.ChevronRight, "Next match", enabled = safeIndex < count - 1) {
      onStep(clampSearchStepperIndex(safeIndex + 1, count))
    }
    StepperIconButton(PenLabIcons.Close, "Close search", enabled = true, onClick = onClose)
  }
}

@Composable
private fun StepperIconButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
  androidx.compose.foundation.layout.Box(
    modifier = Modifier
      .size(PenLabSpacing.touchTarget)
      .clip(PenLabShapes.pill)
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (enabled) MaterialTheme.colorScheme.onSurface else PenLabComponentTokens.toolIconDisabled,
      modifier = Modifier.size(PenLabLayout.iconCompact),
    )
  }
}

private fun statusText(status: HandwritingIndex.Status): String? = when (status) {
  HandwritingIndex.Status.Ready -> null
  HandwritingIndex.Status.Downloading -> "Downloading the handwriting reader (once, about 20 MB)…"
  is HandwritingIndex.Status.Reading -> "Reading your handwriting… ${status.done} of ${status.total} lines"
  is HandwritingIndex.Status.Failed -> status.message
}

/** The line's text with the matched words in bold (a match found only in a lesser guess shows plain). */
private fun highlighted(hit: HandwritingIndex.Hit): AnnotatedString {
  val text = hit.line.text.ifEmpty { "(unreadable line)" }
  return highlighted(text, hit.match?.takeIf { it.last < text.length })
}

/** [text] with [range] in bold; plain when there is no range. */
private fun highlighted(text: String, range: IntRange?): AnnotatedString = buildAnnotatedString {
  if (range == null) {
    append(text)
    return@buildAnnotatedString
  }
  append(text.substring(0, range.first))
  withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = PenLabColors.searchMatch)) { append(text.substring(range.first, range.last + 1)) }
  append(text.substring(range.last + 1))
}

/**
 * The library's search box: a 48dp pill that searches titles, folders and notes as you type. While the
 * handwriting of older notebooks is still being read ([reading] = notebooks read to notebooks
 * to read) a small spinner and the count sit at the end, so the user knows more matches may come.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PenLabSearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  reading: Pair<Int, Int>? = null,
  /** The keyboard's Search / Enter key: the caller opens the first result. */
  onSubmit: () -> Unit = {},
  /** Grey text in the empty field. */
  placeholder: String = "Search everything",
  /** What TalkBack calls the field. */
  description: String = "Search all notebooks",
) {
  // Only a touch may focus this field. When a notebook closes and the library comes back, Android
  // hands focus to the first focusable thing on the screen, which is this field: the cursor
  // blinked in it and the keyboard could pop up. So the field can't take focus at all until it is
  // touched (and forgets the touch once focus leaves). Clearing focus after it arrived instead
  // made Android hand it straight back: an endless loop and a StackOverflowError (26 Nov).
  var touched by remember { mutableStateOf(false) }
  // BACK only hides the keyboard; the field would keep focus and its cursor. So once the keyboard
  // that this focus brought up goes away again, let go of focus. This runs in an effect after the
  // keyboard change, never inside onFocusChanged (see above).
  var focused by remember { mutableStateOf(false) }
  var keyboardSeen by remember { mutableStateOf(false) }
  val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
  val imeVisible = WindowInsets.isImeVisible
  LaunchedEffect(imeVisible, focused) {
    if (imeVisible) keyboardSeen = true
    else if (focused && keyboardSeen) {
      keyboardSeen = false
      focusManager.clearFocus()
    }
    if (!focused) keyboardSeen = false
  }
  androidx.compose.foundation.text.BasicTextField(
    value = query,
    onValueChange = onQueryChange,
    singleLine = true,
    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
    cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
    modifier = modifier
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.any { it.pressed }) touched = true
          }
        }
      }
      .focusProperties { canFocus = touched }
      .onFocusChanged {
        focused = it.isFocused
        if (!it.isFocused && !it.hasFocus) touched = false
      }
      .semantics { contentDescription = description },
    decorationBox = { field ->
      Row(
        Modifier
          .fillMaxWidth()
          .heightIn(min = PenLabSpacing.touchTarget)
          .flatCardSurface(
            shape = PenLabShapes.pill,
            background = PenLabComponentTokens.cardBg,
            borderColor = PenLabComponentTokens.cardBorder,
          )
          .padding(start = PenLabSpacing.lg, end = PenLabSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          SearchIcon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(end = PenLabSpacing.sm).size(PenLabLayout.iconMedium),
        )
        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
          if (query.isEmpty()) Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          field()
        }
        if (reading != null) {
          // Indexing: spinner plus "3/12" (tabular so it doesn't jiggle as it counts).
          androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.size(PenLabLayout.iconSmall).semantics { contentDescription = "Reading handwriting" },
            strokeWidth = PenLabLayout.ringSelected,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            "${minOf(reading.first + 1, reading.second)}/${reading.second}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = PenLabTextStyles.tabularSmall,
            modifier = Modifier.padding(horizontal = PenLabSpacing.sm),
          )
        }
        if (query.isNotEmpty()) {
          androidx.compose.foundation.layout.Box(
            modifier = Modifier
              .size(PenLabSpacing.touchTarget)
              .clip(PenLabShapes.pill)
              .clickable(role = androidx.compose.ui.semantics.Role.Button) { onQueryChange("") }
              .semantics { contentDescription = "Clear search" },
            contentAlignment = Alignment.Center,
          ) {
            Icon(PenLabIcons.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(PenLabLayout.iconMedium))
          }
        }
      }
    },
  )
}

/** The three groups of library search results, in the order they are shown. */
private enum class ResultGroup(val heading: String) {
  NOTEBOOKS("Notebooks"),
  FOLDERS("Folders"),
  NOTES("In your notes"),
}

/**
 * What the search found, in three groups: notebooks (a title matched), folders (a folder's name
 * matched) and notes (typed text or handwriting, with the notebook, the page and the words). A
 * group shows its first few and a "Show all (N)" row; a tap on a row calls [onOpen].
 * [settled] is false while a newer search is still being made: the old results stay on screen
 * until then, so a pause in typing never flashes "No matches".
 */
@Composable
fun LibrarySearchResults(
  query: String,
  groups: SearchGroups,
  settled: Boolean,
  reading: Pair<Int, Int>?,
  onOpen: (SearchTarget) -> Unit,
) {
  var expanded by remember(query) { mutableStateOf(emptySet<ResultGroup>()) }
  fun isExpanded(group: ResultGroup) = group in expanded
  LazyColumn(
    modifier = Modifier.fillMaxWidth().imePadding().padding(horizontal = PenLabLayout.libraryGutter),
    contentPadding = PaddingValues(bottom = PenLabSpacing.xxl),
  ) {
    if (groups.isEmpty || reading != null) {
      item(key = "status") {
        Column(Modifier.padding(vertical = PenLabSpacing.sm)) {
          if (groups.isEmpty && settled) Text("No matches for “$query”", color = PenLabColors.icon, style = MaterialTheme.typography.titleSmall)
          // Nothing to show yet: the first search after launch reads every notebook once and can take a few seconds.
          if (groups.isEmpty && !settled) Text("Searching…", color = PenLabColors.iconDisabled, style = MaterialTheme.typography.titleSmall)
          if (reading != null) {
            Text(
              "Still reading handwriting: notebook ${reading.first + 1} of ${reading.second}. More matches may appear.",
              color = PenLabColors.iconDisabled,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
      }
    }
    resultGroup(ResultGroup.NOTEBOOKS, groups.notebooks, isExpanded(ResultGroup.NOTEBOOKS), { expanded = expanded + ResultGroup.NOTEBOOKS }) { notebook ->
      NotebookResultRow(notebook) { onOpen(SearchTarget.Notebook(notebook)) }
    }
    resultGroup(ResultGroup.FOLDERS, groups.folders, isExpanded(ResultGroup.FOLDERS), { expanded = expanded + ResultGroup.FOLDERS }) { folder ->
      FolderResultRow(folder) { onOpen(SearchTarget.Folder(folder.path)) }
    }
    resultGroup(ResultGroup.NOTES, groups.notes, isExpanded(ResultGroup.NOTES), { expanded = expanded + ResultGroup.NOTES }) { match ->
      NoteResultRow(match) { onOpen(SearchTarget.Note(match)) }
    }
  }
}

/** One group: a small heading with its count, the rows (the first few unless [expanded]) and "Show all (N)". */
private fun <T> LazyListScope.resultGroup(
  group: ResultGroup,
  all: List<T>,
  expanded: Boolean,
  onShowAll: () -> Unit,
  row: @Composable (T) -> Unit,
) {
  if (all.isEmpty()) return
  item(key = "${group.name}-heading") {
    Row(
      Modifier.fillMaxWidth().padding(top = PenLabSpacing.lg, bottom = PenLabSpacing.xs).semantics(mergeDescendants = true) { heading() },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(group.heading, color = PenLabColors.iconDisabled, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
      Text("${all.size}", color = PenLabColors.iconDisabled, style = PenLabTextStyles.tabularLabel)
    }
  }
  val shown = SearchGroups.visible(all, expanded)
  items(shown.size, key = { "${group.name}-$it" }) { row(shown[it]) }
  if (shown.size < all.size) {
    item(key = "${group.name}-all") {
      TextButton(onClick = onShowAll, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
        Text("Show all (${all.size})", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

@Composable
private fun ResultRowFrame(description: String, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = PenLabSpacing.touchTarget).clip(PenLabShapes.small).clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = PenLabSpacing.sm, vertical = PenLabSpacing.sm)
      .semantics(mergeDescendants = true) { contentDescription = description },
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}

@Composable
private fun NotebookResultRow(notebook: NotebookInfo, onClick: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  ResultRowFrame("Notebook ${notebook.title}", onClick) {
    Icon(PenLabIcons.Paper, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.padding(end = PenLabSpacing.md).size(PenLabLayout.iconMedium))
    Text(notebook.title, color = scheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    if (notebook.folder.isNotEmpty()) {
      Text(notebook.folder.replace("/", " › "), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = PenLabSpacing.md))
    }
  }
}

@Composable
private fun FolderResultRow(folder: FolderMatch, onClick: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  ResultRowFrame("Folder ${folder.name}", onClick) {
    Icon(PenLabIcons.Folder, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.padding(end = PenLabSpacing.md).size(PenLabLayout.iconMedium))
    Text(folder.name, color = scheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    if (folder.parent.isNotEmpty()) {
      Text(folder.parent.replace("/", " › "), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = PenLabSpacing.md))
    }
  }
}

/** A typed or handwritten match: "Notebook title · p. 3" over the words with the match in bold. */
@Composable
private fun NoteResultRow(match: NoteMatch, onClick: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val where = if (match.notebook.kind == NotebookKind.A4) "p. ${match.line.page + 1}" else "canvas"
  val (shown, range) = remember(match) { SearchResults.snippet(match.line.text.ifEmpty { "(unreadable line)" }, match.highlight) }
  ResultRowFrame("${match.notebook.title}, $where: $shown", onClick) {
    Column(Modifier.weight(1f)) {
      Row {
        Text(match.notebook.title, color = scheme.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text(where, color = scheme.onSurfaceVariant, style = PenLabTextStyles.tabularMedium, maxLines = 1, modifier = Modifier.padding(start = PenLabSpacing.md))
      }
      Text(highlighted(shown, range), color = PenLabColors.icon, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
  }
}
