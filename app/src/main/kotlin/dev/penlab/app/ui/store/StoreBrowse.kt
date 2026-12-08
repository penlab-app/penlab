package dev.penlab.app.ui.store

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.penlab.app.plugins.catalog.CatalogDebug
import dev.penlab.app.plugins.catalog.CatalogPlugin
import dev.penlab.app.plugins.catalog.CatalogStore
import dev.penlab.app.ui.Motion
import dev.penlab.app.ui.PenLabIcons
import dev.penlab.app.ui.PenLabSearchField
import dev.penlab.app.ui.components.PenLabChoiceChip
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles

// ---- Search and categories ------------------------------------------------------------------------------------------

/**
 * The store's search field: the library's pill, worded for plugins. Escape (a hardware keyboard) only leaves the
 * field: unhandled, Android turns it into Back, which would close the whole store.
 */
@Composable
fun StoreSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  PenLabSearchField(
    query = query,
    onQueryChange = onQueryChange,
    placeholder = "Search plugins",
    description = "Search plugins",
    onSubmit = { keyboard?.hide() },
    modifier =
      modifier.fillMaxWidth().onPreviewKeyEvent { event ->
        if (event.key != Key.Escape) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) {
          keyboard?.hide()
          focus.clearFocus()
        }
        true
      },
  )
}

/**
 * design pick 2, with the search he asked for on top: categories with their counts (under the search), and at the
 * bottom the second way in, a plugin someone sent as a file.
 */
@Composable
fun StoreSidebar(
  categories: List<CatalogStore.Category>,
  selected: String?,
  onSelect: (String?) -> Unit,
  query: String,
  onQueryChange: (String) -> Unit,
  onInstallFromFile: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Column(modifier.padding(PenLabSpacing.md)) {
    StoreSearchField(query, onQueryChange)
    Spacer(Modifier.height(PenLabSpacing.md))
    Column(Modifier.weight(1f, fill = true).verticalScroll(rememberScrollState())) {
      categories.forEach { c -> CategoryRow(c, selected = c.name.equals(selected, ignoreCase = true) || (c.name == null && selected == null), onClick = { onSelect(c.name) }) }
    }
    if (onInstallFromFile != null) {
      SidebarRow(PenLabIcons.FilePlus, "Install from a file", trailing = null, selected = false, onClick = onInstallFromFile, role = Role.Button)
    }
  }
}

@Composable
private fun CategoryRow(category: CatalogStore.Category, selected: Boolean, onClick: () -> Unit) {
  SidebarRow(
    icon = categoryIcon(category.name),
    label = category.name ?: "All",
    trailing = category.count.toString(),
    selected = selected,
    onClick = onClick,
    role = Role.Tab,
    description = "${category.name ?: "All plugins"}, ${category.count}",
  )
}

@Composable
private fun SidebarRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  trailing: String?,
  selected: Boolean,
  onClick: () -> Unit,
  role: Role,
  description: String = label,
) {
  val scheme = MaterialTheme.colorScheme
  val content = if (selected) PenLabComponentTokens.chipSelectedContent else scheme.onSurface
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = PenLabSpacing.touchTarget)
        .clip(PenLabShapes.pill)
        .background(if (selected) PenLabComponentTokens.chipSelectedBg else androidx.compose.ui.graphics.Color.Transparent)
        .selectable(selected = selected, role = role, onClick = onClick)
        .semantics { contentDescription = description }
        .padding(horizontal = PenLabSpacing.md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = if (selected) content else scheme.onSurfaceVariant, modifier = Modifier.size(SIDEBAR_ICON))
    Spacer(Modifier.width(PenLabSpacing.md))
    Text(label, color = content, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (trailing != null) Text(trailing, color = if (selected) content else scheme.onSurfaceVariant, style = PenLabTextStyles.tabularSmall)
  }
}

/** A narrow window (desktop freeform): the search on top and the categories as one scrolling row of chips. */
@Composable
fun StoreNarrowFilters(
  categories: List<CatalogStore.Category>,
  selected: String?,
  onSelect: (String?) -> Unit,
  query: String,
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier.padding(horizontal = PenLabSpacing.lg).padding(top = PenLabSpacing.md)) {
    StoreSearchField(query, onQueryChange)
    Spacer(Modifier.height(PenLabSpacing.sm))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.sm)) {
      categories.forEach { c ->
        val on = c.name.equals(selected, ignoreCase = true) || (c.name == null && selected == null)
        PenLabChoiceChip(label = "${c.name ?: "All"}  ${c.count}", selected = on, onClick = { onSelect(c.name) })
      }
    }
  }
}

// ---- The grid ------------------------------------------------------------------------------------------------------

/**
 * The cards, three or two to a row ([columns]), in a lazy list of rows: each row is measured to its tallest card so
 * every card in it has the same height and the buttons line up (a lazy grid lets each card keep its own height).
 * Rows are keyed by the packages they hold. [header] and [footer] are extra full-width items.
 */
@Composable
fun StoreGrid(
  plugins: List<CatalogPlugin>,
  columns: Int,
  listState: LazyListState,
  card: @Composable (CatalogPlugin, Modifier) -> Unit,
  header: (@Composable () -> Unit)?,
  footer: @Composable () -> Unit,
  bottomPadding: Dp,
) {
  val rows = remember(plugins, columns) { plugins.chunked(columns) }
  LazyColumn(
    state = listState,
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = PenLabSpacing.lg, end = PenLabSpacing.lg, top = PenLabSpacing.md, bottom = PenLabSpacing.lg + bottomPadding),
    verticalArrangement = Arrangement.spacedBy(GRID_GAP),
  ) {
    if (header != null) item(key = "header", contentType = "header") { header() }
    items(rows, key = { row -> row.joinToString("|") { it.packageName } }, contentType = { "cards" }) { row ->
      Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(GRID_GAP)) {
        row.forEach { plugin -> card(plugin, Modifier.weight(1f).fillMaxHeight()) }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
    item(key = "footer", contentType = "footer") { footer() }
  }
}

/**
 * Loading: the grid already has its shape (design pick 6). Grey blocks where the icon, name, lines, chip and button
 * will be, breathing gently unless animations are off.
 */
@Composable
fun StoreSkeleton(columns: Int) {
  val alpha =
    if (Motion.enabled) {
      val pulse = rememberInfiniteTransition(label = "storeSkeleton")
      pulse.animateFloat(0.55f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "storeSkeletonAlpha")
    } else {
      remember { mutableStateOf(1f) }
    }
  Column(
    Modifier.fillMaxSize().padding(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.md).semantics { stateDescription = "Getting the list" },
    verticalArrangement = Arrangement.spacedBy(GRID_GAP),
  ) {
    repeat(2) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GRID_GAP)) {
        repeat(columns) {
          Column(
            Modifier.weight(1f).graphicsLayer { this.alpha = alpha.value }.clip(PenLabShapes.large).background(storeCardBg()).padding(PenLabSpacing.lg),
          ) {
            Bone(Modifier.size(SKELETON_ICON), PenLabShapes.medium)
            Spacer(Modifier.height(PenLabSpacing.lg))
            Bone(Modifier.fillMaxWidth(0.6f).height(SKELETON_LINE))
            Spacer(Modifier.height(PenLabSpacing.sm))
            Bone(Modifier.fillMaxWidth(0.9f).height(SKELETON_LINE_SMALL))
            Spacer(Modifier.height(PenLabSpacing.xs + PenLabSpacing.xs / 2))
            Bone(Modifier.fillMaxWidth(0.75f).height(SKELETON_LINE_SMALL))
            Spacer(Modifier.height(PenLabSpacing.lg))
            Bone(Modifier.width(SKELETON_CHIP).height(SKELETON_LINE))
            Spacer(Modifier.height(PenLabSpacing.lg))
            Bone(Modifier.fillMaxWidth().height(PenLabSpacing.touchTarget), PenLabShapes.pill)
          }
        }
      }
    }
  }
}

@Composable
private fun Bone(modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = PenLabShapes.extraSmall) {
  Box(modifier.clip(shape).background(PenLabComponentTokens.chipIdleBg))
}

/**
 * Empty, offline, not published, too new: one message tile, and beside it the dashed "Install from a file" tile
 * (design pick 6), because a plugin someone sent still installs whatever the list says.
 */
@Composable
fun StoreMessage(
  title: String,
  body: String,
  actionLabel: String?,
  onAction: (() -> Unit)?,
  onInstallFromFile: (() -> Unit)?,
  columns: Int,
) {
  val scheme = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().padding(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.md).height(IntrinsicSize.Max),
    horizontalArrangement = Arrangement.spacedBy(GRID_GAP),
  ) {
    if (onInstallFromFile != null) {
      Column(
        Modifier
          .weight(1f)
          .fillMaxHeight()
          .clip(PenLabShapes.large)
          .dashedOutline(scheme.outline, LARGE_RADIUS)
          .clickable(role = Role.Button, onClickLabel = "Pick a file", onClick = onInstallFromFile)
          .padding(PenLabSpacing.lg),
      ) {
        Icon(PenLabIcons.FilePlus, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(SIDEBAR_ICON))
        Spacer(Modifier.height(PenLabSpacing.md))
        Text("Install from a file", color = scheme.onSurface, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(PenLabSpacing.xs))
        Text("An .apk someone sent you. Android asks before installing.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
      }
    }
    Column(Modifier.weight(1f).fillMaxHeight().clip(PenLabShapes.large).background(storeCardBg()).padding(PenLabSpacing.lg)) {
      Text(title, color = scheme.onSurface, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
      Spacer(Modifier.height(PenLabSpacing.xs))
      Text(body, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
      if (actionLabel != null && onAction != null) {
        Spacer(Modifier.weight(1f).heightIn(min = PenLabSpacing.sm))
        TextButton(onClick = onAction, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget), contentPadding = PaddingValues(horizontal = 0.dp)) {
          Text(actionLabel, color = scheme.primary, style = MaterialTheme.typography.labelLarge)
        }
      }
    }
    // Keeps the two tiles card-sized on a wide sheet instead of stretched across it.
    repeat((columns - if (onInstallFromFile != null) 2 else 1).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
  }
}

/** Search found nothing: say what was searched for and offer the way back. */
@Composable
fun StoreNoResults(query: String, category: String?, onClear: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Column(Modifier.fillMaxWidth().padding(horizontal = PenLabSpacing.xl, vertical = PenLabSpacing.xxl), horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(PenLabIcons.Search, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(PenLabSpacing.xxl))
    Spacer(Modifier.height(PenLabSpacing.md))
    Text(
      if (query.isNotBlank()) "No plugins match “${query.trim()}”" else "No plugins in ${category.orEmpty()}",
      color = scheme.onSurface,
      style = MaterialTheme.typography.titleMedium,
      modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(PenLabSpacing.xs))
    Text(
      if (category != null) "Search looks at names, descriptions and what each plugin can do, in $category." else "Search looks at names, descriptions and what each plugin can do.",
      color = scheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(PenLabSpacing.sm))
    TextButton(onClick = onClear, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget)) {
      Text(if (category != null) "Clear search and show all" else "Clear search", color = scheme.primary, style = MaterialTheme.typography.labelLarge)
    }
  }
}

/** Under the cards: what plugins are, in two sentences, and (debug builds) the test list tools. */
@Composable
fun StoreFooter(needNewerPenLab: Int, testIndex: String?, onTestIndexChanged: () -> Unit, previewOn: Boolean, onPreviewChange: (Boolean) -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Column(Modifier.fillMaxWidth().padding(top = PenLabSpacing.sm)) {
    if (needNewerPenLab > 0) {
      Text(
        if (needNewerPenLab == 1) "One more plugin needs a newer PenLab." else "$needNewerPenLab more plugins need a newer PenLab.",
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(bottom = PenLabSpacing.sm),
      )
    }
    Text(
      "Plugins are small apps that add features to PenLab. Android confirms every install, and a plugin from another " +
        "developer asks once before it is switched on. The list comes from GitHub; nothing about you is sent.",
      color = scheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodySmall,
    )
    if (CatalogDebug.AVAILABLE) {
      if (testIndex != null) {
        Spacer(Modifier.height(PenLabSpacing.sm))
        Text("Test list (debug build): $testIndex", color = LocalPenLabColors.current.warning, style = MaterialTheme.typography.labelMedium)
      }
      TestIndexField(onChanged = onTestIndexChanged)
      DebugPreviewToggle(previewOn, onPreviewChange)
    }
  }
}

/**
 * Debug builds only: the address of a test index.json. Empty = the real catalog. Release builds never draw this and
 * have no override behind it.
 */
@Composable
private fun TestIndexField(onChanged: () -> Unit) {
  val context = LocalContext.current
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  var text by remember { mutableStateOf(CatalogDebug.indexUrl(context).orEmpty()) }
  Spacer(Modifier.height(PenLabSpacing.lg))
  Text("Debug build: test catalog address", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
  Row(verticalAlignment = Alignment.CenterVertically) {
    OutlinedTextField(
      value = text,
      onValueChange = { text = it },
      singleLine = true,
      placeholder = { Text("http://localhost:8790/index.json") },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
      modifier =
        Modifier.weight(1f).onPreviewKeyEvent { event ->
          if (event.key != Key.Escape) return@onPreviewKeyEvent false
          if (event.type == KeyEventType.KeyUp) {
            keyboard?.hide()
            focus.clearFocus()
          }
          true
        },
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

/** Debug builds only: shows every install state on the cards at once, without installing anything (for screenshots). */
@Composable
private fun DebugPreviewToggle(on: Boolean, onChange: (Boolean) -> Unit) {
  TextButton(onClick = { onChange(!on) }, modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget), contentPadding = PaddingValues(horizontal = 0.dp)) {
    Text(
      if (on) "Debug: stop the state preview" else "Debug: preview every install state",
      color = MaterialTheme.colorScheme.primary,
      style = MaterialTheme.typography.labelLarge,
    )
  }
}

/** Space between cards, both ways. */
val GRID_GAP = 12.dp

/** The sidebar's width on a wide sheet. */
val SIDEBAR_WIDTH = 248.dp

private val SIDEBAR_ICON = 20.dp
private val LARGE_RADIUS = 18.dp
private val SKELETON_ICON = 44.dp
private val SKELETON_LINE = 14.dp
private val SKELETON_LINE_SMALL = 10.dp
private val SKELETON_CHIP = 88.dp
