package dev.penlab.app.ui.store

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.penlab.app.plugins.catalog.CatalogChecks
import dev.penlab.app.plugins.catalog.CatalogPage
import dev.penlab.app.plugins.catalog.CatalogPlugin
import dev.penlab.app.plugins.catalog.CatalogStore
import dev.penlab.app.ui.PenLabIcons
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles

/**
 * One plugin in the grid: design pick 7 and 8 made one outlined card. Icon and size on top; the name with its
 * category as quiet text; up to three lines of what it does; what it asks for as chips (two and "+N"); then, at the
 * bottom, the status line (an update's first change, the installed version, the download, the checks) and the
 * full-width install button. Cards in a row share one height (the grid row measures them), so buttons line up.
 *
 * In select mode the whole card is a checkbox; cards that cannot be installed (already up to date, or installing)
 * are faded and do not take part.
 */
@Composable
fun StoreCard(
  plugin: CatalogPlugin,
  state: StoreItemState,
  pictures: StorePictures,
  progress: () -> Float,
  selecting: Boolean,
  /** Read here, in the card's own scope, so ticking one card does not recompose the others. */
  isSelected: () -> Boolean,
  onToggle: () -> Unit,
  onOpenPage: () -> Unit,
  onAction: () -> Unit,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scheme = MaterialTheme.colorScheme
  val shape = PenLabShapes.large
  val button = state.button(plugin)
  val selected = selecting && isSelected()
  val interactive =
    if (selecting) {
      Modifier.toggleable(value = selected, enabled = state.selectable, role = Role.Checkbox, onValueChange = { onToggle() })
    } else {
      Modifier.clickable(onClickLabel = "Show details", role = Role.Button, onClick = onOpenPage)
    }
  Column(
    modifier
      .graphicsLayer { alpha = if (selecting && !state.selectable) FADED else 1f }
      .clip(shape)
      .background(storeCardBg())
      .border(PenLabLayout.hairline, if (selecting && selected) scheme.primary else storeCardBorder(), shape)
      .then(interactive)
      .padding(PenLabSpacing.lg),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      PluginIconTile(plugin, pictures, CARD_ICON)
      Spacer(Modifier.weight(1f))
      Text(CatalogChecks.sizeLabel(plugin.sizeBytes), color = scheme.onSurfaceVariant, style = PenLabTextStyles.tabularSmall)
      if (selecting) {
        // The card itself is the toggle (TalkBack reads it once); the box only shows the state.
        Checkbox(
          checked = selected,
          onCheckedChange = null,
          enabled = state.selectable,
          colors = CheckboxDefaults.colors(checkedColor = scheme.primary, checkmarkColor = scheme.onPrimary),
          modifier = Modifier.padding(start = PenLabSpacing.sm),
        )
      }
    }
    Spacer(Modifier.height(PenLabSpacing.md))
    Row(verticalAlignment = Alignment.Bottom) {
      Text(
        plugin.name,
        color = scheme.onSurface,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
      )
      val category = CatalogPage.category(plugin)
      if (category.isNotEmpty()) {
        Spacer(Modifier.width(PenLabSpacing.sm))
        Text(category, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
      }
    }
    Spacer(Modifier.height(PenLabSpacing.xs))
    Text(
      CatalogPage.cardLine(plugin),
      color = scheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodySmall,
      minLines = 3,
      maxLines = 3,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(PenLabSpacing.md))
    PermissionChips(plugin)
    // Pushes status and button to the bottom, so a row of cards lines its buttons up.
    Spacer(Modifier.weight(1f).heightIn(min = PenLabSpacing.md))
    StoreStatus(plugin, state, progress, onCancel)
    Spacer(Modifier.height(PenLabSpacing.sm))
    StoreActionButton(
      button = button,
      description = CatalogStore.description(button, plugin.name, plugin.sizeBytes),
      progress = progress,
      onClick = if (button == CatalogStore.Button.Downloading) onCancel else onAction,
      // While picking, a tap anywhere on the card ticks it; a live Get there would install behind the selection.
      enabled = state.buttonEnabled(button) && !selecting,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

/**
 * Up to two permission chips, then "+N" for the rest; "No permissions" for a plugin that says it asks for none;
 * nothing when unknown. A chip that does not fit whole goes into the "+N" count instead of being cut off.
 */
@Composable
private fun PermissionChips(plugin: CatalogPlugin) {
  when (val permissions = CatalogPage.permissions(plugin)) {
    is CatalogPage.Permissions.Listed -> {
      val (shown, _) = CatalogStore.chips(permissions.notes)
      FittingChips(count = shown.size, total = permissions.notes.size, chip = { i -> StoreChip(shown[i].label, icon = markIcon(CatalogStore.permissionMark(shown[i].name))) })
    }
    is CatalogPage.Permissions.None -> Box(Modifier.heightIn(min = CARD_CHIP_ROW)) { StoreChip("No permissions", icon = PenLabIcons.ShieldCheck) }
    CatalogPage.Permissions.Unknown -> Spacer(Modifier.height(CARD_CHIP_ROW))
  }
}

/**
 * Lays out the first [count] chips in a row, as many as fit whole, then "+N" for the [total] minus those placed.
 * The first chip is always placed (ellipsised only if it alone is wider than the card). A plain Layout, not
 * SubcomposeLayout, because the card rows ask for intrinsic heights; the possible "+N" labels are composed up front.
 */
@Composable
private fun FittingChips(count: Int, total: Int, chip: @Composable (Int) -> Unit) {
  val gap = PenLabSpacing.xs
  // "+N" for every number of chips that might be placed (1..count); only the one used is placed.
  val moreCounts = (1..count).map { total - it }.filter { it > 0 }
  Layout(
    content = {
      repeat(count) { chip(it) }
      moreCounts.forEach { MoreChipsLabel(it) }
    },
    modifier = Modifier.heightIn(min = CARD_CHIP_ROW),
  ) { measurables, constraints ->
    val gapPx = gap.roundToPx()
    val loose = Constraints(maxHeight = constraints.maxHeight)
    val moreSizes = moreCounts.zip(measurables.drop(count)).associate { (n, m) -> n to m.measure(loose) }
    fun moreWidth(n: Int) = moreSizes[n]?.let { it.width + gapPx } ?: 0
    val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
    // The first chip gets the width left after the "+N" it would need alone; it ellipsises only if that is too little.
    val firstMax = if (maxW == Int.MAX_VALUE) Constraints.Infinity else (maxW - moreWidth(total - 1)).coerceAtLeast(0)
    val chips = measurables.take(count).mapIndexed { i, m -> m.measure(if (i == 0) loose.copy(maxWidth = firstMax) else loose) }
    var placed = minOf(1, chips.size)
    var used = chips.firstOrNull()?.width ?: 0
    for (i in 1 until chips.size) {
      val after = used + gapPx + chips[i].width
      if (after + moreWidth(total - i - 1) > maxW) break
      used = after
      placed = i + 1
    }
    val row = chips.take(placed).toMutableList()
    val more = moreSizes[total - placed]
    val height = maxOf(constraints.minHeight, (row + listOfNotNull(more)).maxOfOrNull { it.height } ?: 0)
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else used + moreWidth(total - placed)
    layout(width, height) {
      var x = 0
      row.forEach { p -> p.placeRelative(x, (height - p.height) / 2); x += p.width + gapPx }
      more?.placeRelative(x, (height - more.height) / 2)
    }
  }
}

/** The card's surface: one step lighter than the sheet in dark looks, white on the light sheet. */
@Composable
fun storeCardBg(): Color = if (LocalPenLabColors.current.isDark) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLowest

@Composable
fun storeCardBorder(): Color = MaterialTheme.colorScheme.outlineVariant

/** Icon square on a card. */
private val CARD_ICON = 44.dp

/** Height kept for the chip row even when a plugin has no chips, so cards keep one shape. */
private val CARD_CHIP_ROW = 28.dp

/** A card that cannot be selected, in select mode. */
private const val FADED = 0.45f
