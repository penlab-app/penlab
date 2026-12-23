package dev.penlab.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ripple
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.penlab.app.ui.PenLabIcons
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles
import dev.penlab.app.ui.theme.floatingChromeSurface
import dev.penlab.app.ui.theme.softShadow

/**
 * Consistent menu row: optional Phosphor Duotone leading icon, clear sans label, optional
 * subtitle or trailing badge/chevron, optional [destructive] error tint, and >=48dp touch height.
 */
@Composable
fun PenLabMenuItem(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  subtitle: String? = null,
  trailingText: String? = null,
  showChevron: Boolean = false,
  destructive: Boolean = false,
  enabled: Boolean = true,
  trailingContent: (@Composable () -> Unit)? = null,
  /** Side padding; 0 where the row sits in a column whose labels start at the edge (Settings). */
  horizontalPadding: Dp = PenLabSpacing.md,
  /** Popover menus: the icon sits in an accent-tinted well (see [PenLabIconWell]). */
  iconWell: Boolean = false,
) {
  val scheme = MaterialTheme.colorScheme
  val primaryTint =
    when {
      !enabled -> PenLabComponentTokens.toolIconDisabled
      destructive -> scheme.error
      else -> scheme.onSurface
    }
  val secondaryTint =
    when {
      !enabled -> PenLabComponentTokens.toolIconDisabled
      destructive -> scheme.error.copy(alpha = 0.8f)
      else -> scheme.onSurfaceVariant
    }

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = PenLabSpacing.touchTarget)
        .clip(PenLabShapes.small)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = horizontalPadding, vertical = PenLabSpacing.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null && iconWell) {
      val wellTint =
        when {
          !enabled -> PenLabComponentTokens.toolIconDisabled
          destructive -> scheme.error
          else -> scheme.primary
        }
      PenLabIconWell(tint = wellTint) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = wellTint,
          modifier = Modifier.size(PenLabLayout.iconCompact),
        )
      }
      Spacer(Modifier.width(PenLabSpacing.md))
    } else if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (destructive || !enabled) primaryTint else scheme.onSurfaceVariant,
        modifier = Modifier.size(PenLabLayout.iconMedium),
      )
      Spacer(Modifier.width(PenLabSpacing.md))
    }
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = label,
        color = primaryTint,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (subtitle != null) {
        Text(
          text = subtitle,
          color = secondaryTint,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (trailingText != null) {
      Spacer(Modifier.width(PenLabSpacing.sm))
      Text(
        text = trailingText,
        color = secondaryTint,
        style = PenLabTextStyles.tabularMedium,
        maxLines = 1,
      )
    }
    if (trailingContent != null) {
      Spacer(Modifier.width(PenLabSpacing.sm))
      trailingContent()
    }
    if (showChevron) {
      Spacer(Modifier.width(PenLabSpacing.xs))
      Icon(
        imageVector = PenLabIcons.ChevronRight,
        contentDescription = null,
        tint = secondaryTint,
        modifier = Modifier.size(PenLabLayout.iconCompact),
      )
    }
  }
}

/**
 * The accent-tinted square behind a menu icon, the same device as the icon wells on the accent
 * cards. In a column of rows it gives the eye a place to start each row; [tint] is the accent, or
 * the error colour for a destructive row.
 */
@Composable
fun PenLabIconWell(
  tint: Color,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Box(
    modifier =
      modifier
        .size(PenLabLayout.menuIconWell)
        .clip(PenLabShapes.small)
        .background(tint.copy(alpha = 0.14f)),
    contentAlignment = Alignment.Center,
  ) {
    content()
  }
}

/** A group title inside a popover menu ("Share this notebook", "In class"): firmer than a hint. */
@Composable
fun PenLabMenuSectionTitle(text: String, modifier: Modifier = Modifier) {
  Text(
    text = text,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
    modifier =
      modifier.padding(
        start = PenLabSpacing.md,
        end = PenLabSpacing.md,
        top = PenLabSpacing.sm,
        bottom = PenLabSpacing.xs,
      ),
  )
}

/**
 * One plugin's actions in their own card, headed by the plugin's name and a "Plugin" tag, so a
 * reader can tell what PenLab does from what an installed add-on does.
 */
@Composable
fun PenLabPluginGroup(
  name: String,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        // Space above only: below, the menu's own padding is the gap, the same as at the sides.
        .padding(top = PenLabSpacing.xs)
        .clip(PenLabShapes.medium)
        .background(PenLabComponentTokens.chipIdleBg)
        // No side padding: the rows inside keep their own, so their icons line up with the rows above.
        .padding(vertical = PenLabSpacing.xs),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(start = PenLabSpacing.md, end = PenLabSpacing.sm, top = PenLabSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = name,
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(PenLabSpacing.sm))
      Text(
        text = "Plugin",
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall,
        modifier =
          Modifier
            .clip(PenLabShapes.pill)
            .background(scheme.surfaceContainerHigh)
            .padding(horizontal = PenLabSpacing.sm, vertical = 2.dp),
      )
    }
    content()
  }
}

/**
 * A row of large tap targets at the top of a menu, like the pen-type tiles: for the two or three
 * things done all the time (Insert: PDF, image, text).
 */
@Composable
fun PenLabMenuTiles(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  Row(
    modifier = modifier.fillMaxWidth().padding(horizontal = PenLabSpacing.xs, vertical = PenLabSpacing.xs),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    content = content,
  )
}

@Composable
fun RowScope.PenLabMenuTile(label: String, icon: ImageVector, onClick: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Column(
    modifier =
      Modifier
        .weight(1f)
        .heightIn(min = 72.dp)
        .clip(PenLabShapes.medium)
        .background(PenLabComponentTokens.chipIdleBg)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = PenLabSpacing.xs, vertical = PenLabSpacing.md),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = scheme.primary,
      modifier = Modifier.size(PenLabLayout.iconDefault),
    )
    Text(
      text = label,
      color = scheme.onSurface,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
    )
  }
}

/**
 * Clean section heading with more space above than below. No kickers, eyebrows, or section numbers.
 */
@Composable
fun PenLabSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  topPadding: Dp = PenLabSpacing.lg,
  bottomPadding: Dp = PenLabSpacing.sm,
) {
  Text(
    text = title,
    color = MaterialTheme.colorScheme.onSurface,
    style = MaterialTheme.typography.titleMedium,
    modifier = modifier.padding(top = topPadding, bottom = bottomPadding),
  )
}

/**
 * Shared Material 3 [Switch] colors across Light and Dark themes: crisp white thumb over a
 * saturated accent track (avoiding dark/black thumbs on dark mode) and clean unchecked/disabled tokens.
 */
@Composable
fun penLabSwitchColors(): SwitchColors {
  val scheme = MaterialTheme.colorScheme
  val isDark = LocalPenLabColors.current.isDark
  return SwitchDefaults.colors(
    checkedThumbColor = PenLabComponentTokens.switchCheckedThumb,
    checkedTrackColor = PenLabComponentTokens.switchCheckedTrack,
    checkedBorderColor = PenLabComponentTokens.switchCheckedBorder,
    uncheckedThumbColor = scheme.outline,
    uncheckedTrackColor = scheme.surfaceContainerHighest,
    uncheckedBorderColor = scheme.outline,
    disabledCheckedThumbColor = if (isDark) scheme.onSurfaceVariant else scheme.surface,
    disabledCheckedTrackColor = scheme.onSurface.copy(alpha = 0.24f),
    disabledCheckedBorderColor = Color.Transparent,
    disabledUncheckedThumbColor = scheme.onSurface.copy(alpha = 0.38f),
    disabledUncheckedTrackColor = scheme.surfaceContainerHighest.copy(alpha = 0.5f),
    disabledUncheckedBorderColor = scheme.outlineVariant,
  )
}

/**
 * Full-width switch row with >=48dp touch height, optional Phosphor Duotone leading icon and
 * supporting subtitle, and a Material 3 [Switch] styled via [penLabSwitchColors].
 */
@Composable
fun PenLabSwitchRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  subtitle: String? = null,
  enabled: Boolean = true,
  /** Side padding; 0 where the row sits in a column of labels that start at the edge (Settings). */
  horizontalPadding: Dp = PenLabSpacing.xs,
  /** Menu look: the label and icon use the same style and size as [PenLabMenuItem], for popover menus. */
  menuStyle: Boolean = false,
) {
  val scheme = MaterialTheme.colorScheme
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = PenLabSpacing.touchTarget)
        .clip(PenLabShapes.small)
        .toggleable(
          value = checked,
          enabled = enabled,
          role = Role.Switch,
          onValueChange = onCheckedChange,
        )
        .padding(horizontal = horizontalPadding, vertical = PenLabSpacing.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint =
          when {
            !enabled -> PenLabComponentTokens.toolIconDisabled
            checked -> scheme.primary
            else -> scheme.onSurfaceVariant
          },
        modifier = Modifier.size(if (menuStyle) PenLabLayout.iconMedium else PenLabLayout.iconDefault),
      )
      Spacer(Modifier.width(PenLabSpacing.md))
    }
    Column(
      modifier = Modifier.weight(1f).padding(end = PenLabSpacing.md),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        color = if (enabled) scheme.onSurface else PenLabComponentTokens.toolIconDisabled,
        style = if (menuStyle) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
      )
      if (subtitle != null) {
        Text(
          text = subtitle,
          color = if (enabled) scheme.onSurfaceVariant else PenLabComponentTokens.toolIconDisabled,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    Switch(
      checked = checked,
      onCheckedChange = null,
      enabled = enabled,
      colors = penLabSwitchColors(),
    )
  }
}

/**
 * Slider control with title, tabular value readout ([PenLabTextStyles.tabularLabel]), primary-tinted
 * Material 3 [Slider], and optional editable favourite chips (tap to apply, long-press to remove,
 * plus button to save current value).
 *
 * [verticalSpacing] is the gap between the header, the slider and the chips. The tool options
 * panel passes 0: the slider and each chip already carry invisible touch padding, so any gap on
 * top of that only makes the panel taller.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PenLabSliderRow(
  title: String,
  valueText: String,
  value: Float,
  onValueChange: (Float) -> Unit,
  valueRange: ClosedFloatingPointRange<Float>,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  leadingPreview: (@Composable () -> Unit)? = null,
  favourites: List<Float> = emptyList(),
  favouriteLabel: ((Float) -> String)? = null,
  isFavouriteSelected: ((Float) -> Boolean)? = null,
  onSelectFavourite: ((Float) -> Unit)? = null,
  onRemoveFavourite: ((Float) -> Unit)? = null,
  onAddFavourite: (() -> Unit)? = null,
  addFavouriteDescription: String = "Save favourite",
  verticalSpacing: Dp = PenLabSpacing.xs,
) {
  val scheme = MaterialTheme.colorScheme
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(verticalSpacing)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (leadingPreview != null) {
        leadingPreview()
        Spacer(Modifier.width(PenLabSpacing.sm))
      }
      Text(
        text = title,
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = valueText,
        color = scheme.onSurface,
        style = PenLabTextStyles.tabularLabel,
      )
    }
    val sliderColors =
      SliderDefaults.colors(
        thumbColor = scheme.primary,
        activeTrackColor = scheme.primary,
        inactiveTrackColor = scheme.outlineVariant,
      )
    Slider(
      value = value.coerceIn(valueRange),
      onValueChange = onValueChange,
      valueRange = valueRange,
      enabled = enabled,
      colors = sliderColors,
      track = { state ->
        SliderDefaults.Track(
          sliderState = state,
          colors = sliderColors,
          drawStopIndicator = null,
          thumbTrackGapSize = 0.dp,
        )
      },
      modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
    )
    if (favourites.isNotEmpty() || onAddFavourite != null) {
      // No spacing: each compact chip's 48 dp touch box already leaves a gap between the visible boxes.
      FlowRow {
        for (fav in favourites) {
          val selected = isFavouriteSelected?.invoke(fav) == true
          val chipText = favouriteLabel?.invoke(fav) ?: "%.1f".format(fav)
          PenLabCompactChip(
            onClick = { onSelectFavourite?.invoke(fav) },
            onLongClick = { onRemoveFavourite?.invoke(fav) },
            enabled = enabled,
            selected = selected,
            modifier =
              Modifier.semantics {
                contentDescription = "$chipText. Long press to remove."
                this.selected = selected
              },
          ) {
            Text(
              text = chipText,
              color = if (selected) PenLabComponentTokens.chipSelectedContent else scheme.onSurface,
              style = PenLabTextStyles.tabularMedium,
            )
          }
        }
        if (onAddFavourite != null) {
          val dashColor = if (enabled) scheme.outline else PenLabComponentTokens.toolIconDisabled
          PenLabCompactChip(
            onClick = onAddFavourite,
            enabled = enabled,
            filled = false,
            modifier = Modifier.semantics { contentDescription = addFavouriteDescription },
            visual =
              Modifier.drawBehind {
                val strokeWidth = 1.25.dp.toPx()
                val inset = strokeWidth / 2f
                val corner = PenLabSpacing.sm.toPx()
                drawRoundRect(
                  color = dashColor,
                  topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                  size = androidx.compose.ui.geometry.Size(size.width - strokeWidth, size.height - strokeWidth),
                  cornerRadius = CornerRadius(corner, corner),
                  style = Stroke(
                    width = strokeWidth,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                  ),
                )
              },
          ) {
            Icon(
              imageVector = PenLabIcons.Plus,
              contentDescription = null,
              tint = if (enabled) scheme.primary else PenLabComponentTokens.toolIconDisabled,
              modifier = Modifier.size(PenLabLayout.iconCompact),
            )
          }
        }
      }
    }
  }
}

/**
 * A small chip for a short value ("5", "100%", "45°"). The VISIBLE box hugs its content
 * ([PenLabLayout.compactChipHeight] tall, [PenLabLayout.compactChipMinWidth] at least, 12 dp side
 * padding) while the touch target stays 48 dp: the click sits on an outer box that is padded out
 * to [PenLabSpacing.touchTarget], and the ripple is drawn on the smaller inner box so it matches
 * what the eye sees. Lay chips out with no extra spacing: the outer boxes already leave a gap.
 *
 * Put semantics (content description, selected state) in [modifier]. [filled] = false draws no
 * fill (the caller draws its own outline through [visual], e.g. the dashed "+" chip).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PenLabCompactChip(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  enabled: Boolean = true,
  selected: Boolean = false,
  filled: Boolean = true,
  visual: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val shape = PenLabShapes.small
  val interaction = remember { MutableInteractionSource() }
  Box(
    modifier =
      modifier
        .combinedClickable(
          interactionSource = interaction,
          indication = null,
          enabled = enabled,
          role = Role.Button,
          onClick = onClick,
          onLongClick = onLongClick,
        )
        .heightIn(min = PenLabSpacing.touchTarget)
        .padding(horizontal = PenLabLayout.chipTouchInset),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier
          .heightIn(min = PenLabLayout.compactChipHeight)
          .widthIn(min = PenLabLayout.compactChipMinWidth)
          .clip(shape)
          .then(
            if (filled) Modifier.background(if (selected) PenLabComponentTokens.chipSelectedBg else PenLabComponentTokens.chipIdleBg)
            else Modifier
          )
          .then(
            if (selected) Modifier.border(PenLabLayout.ringSelected, MaterialTheme.colorScheme.primary, shape)
            else Modifier
          )
          .then(visual)
          .indication(interaction, ripple(bounded = true))
          .padding(horizontal = PenLabSpacing.md),
      contentAlignment = Alignment.Center,
      content = content,
    )
  }
}

/** Windows narrower than this (phones) get tighter dialog padding. */
internal const val COMPACT_DIALOG_BELOW_DP = 600

/**
 * Polished Material 3 dialog container using [PenLabShapes.extraLarge] (24dp), Bricolage Grotesque
 * title, scrollable body slot, and consistent Secondary + Primary/Destructive action row.
 */
@Composable
fun PenLabDialog(
  title: String,
  onDismiss: () -> Unit,
  primaryLabel: String,
  onPrimaryClick: () -> Unit,
  modifier: Modifier = Modifier,
  primaryEnabled: Boolean = true,
  destructive: Boolean = false,
  secondaryLabel: String? = "Cancel",
  onSecondaryClick: (() -> Unit)? = onDismiss,
  subtitle: String? = null,
  maxWidth: Dp = PenLabLayout.dialogMaxWidth,
  /** False when the body has a scrolling list of its own: give that `weight(1f, fill = false)`. */
  bodyScrolls: Boolean = true,
  body: @Composable ColumnScope.() -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  // Phones: 24 dp outside plus 24 dp inside left a 360 dp phone 264 dp of content, and the 320 dp minimum width
  // did not fit a 320 dp screen at all. There both paddings are 16 dp and the minimum gives way.
  val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < COMPACT_DIALOG_BELOW_DP
  val outerPad = if (compact) PenLabSpacing.lg else PenLabSpacing.xl
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    Surface(
      modifier =
        modifier
          // The window is edge to edge: keep clear of the keyboard, the system bars and a cutout.
          .safeDrawingPadding()
          .padding(horizontal = outerPad, vertical = PenLabSpacing.lg)
          .widthIn(min = if (compact) 0.dp else 320.dp, max = maxWidth)
          .heightIn(max = 720.dp)
          .fillMaxWidth()
          .softShadow(PenLabShapes.extraLarge, elevation = 16.dp),
      shape = PenLabShapes.extraLarge,
      color = PenLabComponentTokens.dialogBg,
      contentColor = scheme.onSurface,
      tonalElevation = 0.dp,
    ) {
      Column(modifier = Modifier.padding(outerPad)) {
        // Title and body scroll together; only the action row is pinned. With the keyboard open the
        // window is short, and a fixed title would squeeze the body to a sliver.
        Column(modifier = Modifier.weight(1f, fill = false).then(if (bodyScrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
          Text(
            text = title,
            color = scheme.onSurface,
            style = MaterialTheme.typography.headlineSmall,
          )
          if (subtitle != null) {
            Spacer(Modifier.height(PenLabSpacing.xs))
            Text(
              text = subtitle,
              color = scheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
          Spacer(Modifier.height(PenLabSpacing.lg))
          Column(
            verticalArrangement = Arrangement.spacedBy(PenLabSpacing.md),
            content = body,
          )
        }
        Spacer(Modifier.height(PenLabSpacing.xl))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (secondaryLabel != null && onSecondaryClick != null) {
            TextButton(
              onClick = onSecondaryClick,
              modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
            ) {
              Text(
                text = secondaryLabel,
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
              )
            }
            Spacer(Modifier.width(PenLabSpacing.sm))
          }
          Button(
            onClick = onPrimaryClick,
            enabled = primaryEnabled,
            shape = PenLabShapes.pill,
            colors =
              if (destructive) {
                ButtonDefaults.buttonColors(
                  containerColor = scheme.error,
                  contentColor = scheme.onError,
                  disabledContainerColor = PenLabComponentTokens.chipIdleBg,
                  disabledContentColor = scheme.onSurfaceVariant,
                )
              } else {
                ButtonDefaults.buttonColors(
                  containerColor = scheme.primary,
                  contentColor = scheme.onPrimary,
                  disabledContainerColor = PenLabComponentTokens.chipIdleBg,
                  disabledContentColor = scheme.onSurfaceVariant,
                )
              },
            modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
            contentPadding = PaddingValues(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.sm),
          ) {
            Text(text = primaryLabel, style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}

/**
 * Floating inverse-surface toast with crisp contrast in both Light and Dark themes and an
 * optional accent action button (e.g. "Undo").
 */
@Composable
fun PenLabSnackbar(
  message: String,
  modifier: Modifier = Modifier,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
) {
  val isDark = LocalPenLabColors.current.isDark
  Row(
    modifier =
      modifier
        .floatingChromeSurface(
          shape = PenLabShapes.medium,
          background = PenLabComponentTokens.snackbarBg,
          elevation = 10.dp,
          subtleLightHairline = false,
          isDark = isDark,
        )
        .heightIn(min = PenLabSpacing.touchTarget)
        .padding(start = PenLabSpacing.lg, end = if (actionLabel != null) PenLabSpacing.xs else PenLabSpacing.lg),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = message,
      color = PenLabComponentTokens.snackbarContent,
      style = MaterialTheme.typography.bodyMedium,
      modifier = Modifier.padding(vertical = PenLabSpacing.md),
    )
    if (actionLabel != null && onAction != null) {
      Spacer(Modifier.width(PenLabSpacing.sm))
      TextButton(
        onClick = onAction,
        modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
      ) {
        Text(
          text = actionLabel,
          color = PenLabComponentTokens.snackbarAction,
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}

/**
 * Calm, centered empty state with a soft tonal Phosphor Duotone icon container, Bricolage
 * Grotesque heading, concise description, primary pill CTA, and optional secondary action.
 */
@Composable
fun PenLabEmptyState(
  icon: ImageVector,
  title: String,
  description: String,
  modifier: Modifier = Modifier,
  primaryActionLabel: String? = null,
  primaryActionIcon: ImageVector? = null,
  onPrimaryAction: (() -> Unit)? = null,
  secondaryActionLabel: String? = null,
  onSecondaryAction: (() -> Unit)? = null,
) {
  val scheme = MaterialTheme.colorScheme
  Column(
    modifier = modifier.padding(PenLabSpacing.xl).widthIn(max = 400.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Box(
      modifier =
        Modifier
          .size(64.dp)
          .clip(PenLabShapes.large)
          .background(scheme.primaryContainer),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = scheme.onPrimaryContainer,
        modifier = Modifier.size(32.dp),
      )
    }
    Spacer(Modifier.height(PenLabSpacing.lg))
    Text(
      text = title,
      color = scheme.onSurface,
      style = MaterialTheme.typography.headlineSmall,
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(PenLabSpacing.sm))
    Text(
      text = description,
      color = scheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodyMedium,
      textAlign = TextAlign.Center,
    )
    if (primaryActionLabel != null && onPrimaryAction != null) {
      Spacer(Modifier.height(PenLabSpacing.xl))
      Row(
        horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = onPrimaryAction,
          shape = PenLabShapes.pill,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = scheme.primary,
              contentColor = scheme.onPrimary,
            ),
          modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
          contentPadding = PaddingValues(horizontal = PenLabSpacing.xl, vertical = PenLabSpacing.sm),
        ) {
          if (primaryActionIcon != null) {
            Icon(
              imageVector = primaryActionIcon,
              contentDescription = null,
              modifier = Modifier.size(PenLabLayout.iconCompact),
            )
            Spacer(Modifier.width(PenLabSpacing.sm))
          }
          Text(text = primaryActionLabel, style = MaterialTheme.typography.labelLarge)
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
          OutlinedButton(
            onClick = onSecondaryAction,
            shape = PenLabShapes.pill,
            modifier = Modifier.heightIn(min = PenLabSpacing.touchTarget),
            contentPadding = PaddingValues(horizontal = PenLabSpacing.lg, vertical = PenLabSpacing.sm),
          ) {
            Text(
              text = secondaryActionLabel,
              color = scheme.onSurface,
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}
