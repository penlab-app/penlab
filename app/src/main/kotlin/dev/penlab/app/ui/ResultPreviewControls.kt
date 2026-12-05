package dev.penlab.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.penlab.app.ink.ResultPreviewAnchors
import dev.penlab.app.ui.components.penLabSwitchColors
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.floatingChromeSurface
import androidx.compose.foundation.shape.CircleShape

/**
 * The two round buttons on a plugin result that has just landed: a cross at the selection box's
 * top-right corner (take it off the page) and a tick, in the accent colour, at its bottom-right
 * corner (keep it). When the result was made from handwriting there is also a "Replace
 * handwriting" switch beside the tick: on, the tick keeps the result and removes that handwriting.
 *
 * [anchors] is read while laying out, not while composing, so following a pan or zoom does not
 * recompose anything. Each button is a 48 dp target around a smaller circle, set 24 dp out from
 * the corner so it never covers the corner's resize handle, and kept inside the clearances.
 */
@Composable
fun ResultPreviewControls(
  anchors: () -> ResultPreviewAnchors?,
  onKeep: () -> Unit,
  onDiscard: () -> Unit,
  onReplaceChange: (Boolean) -> Unit,
  isPalm: () -> Boolean,
  leftClearancePx: Int,
  topClearancePx: Int,
  rightClearancePx: Int,
  bottomClearancePx: Int,
  modifier: Modifier = Modifier,
) {
  val canReplace by remember(anchors) { derivedStateOf { anchors()?.canReplace == true } }
  val replaceOn by remember(anchors) { derivedStateOf { anchors()?.replaceOn == true } }

  Layout(
    modifier = modifier,
    content = {
      RoundResultButton(icon = PenLabIcons.Close, description = "Discard result", accent = false, onClick = onDiscard, isPalm = isPalm)
      RoundResultButton(icon = PenLabIcons.CheckBare, description = "Keep result", accent = true, onClick = onKeep, isPalm = isPalm)
      if (canReplace) ReplaceHandwritingSwitch(on = replaceOn, onChange = onReplaceChange, isPalm = isPalm)
    },
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val placed = measurables.map { it.measure(loose) }
    layout(constraints.maxWidth, constraints.maxHeight) {
      val a = anchors() ?: return@layout
      val out = 24.dp.roundToPx()
      val gap = 4.dp.roundToPx()
      val minX = leftClearancePx
      val minY = topClearancePx
      fun maxX(width: Int) = maxOf(minX, constraints.maxWidth - rightClearancePx - width)
      fun maxY(height: Int) = maxOf(minY, constraints.maxHeight - bottomClearancePx - height)

      val discard = placed[0]
      val discardX = (a.discardX + out - discard.width / 2f).toInt().coerceIn(minX, maxX(discard.width))
      val discardY = (a.discardY - out - discard.height / 2f).toInt().coerceIn(minY, maxY(discard.height))
      discard.place(discardX, discardY)

      val keep = placed[1]
      val keepX = (a.keepX + out - keep.width / 2f).toInt().coerceIn(minX, maxX(keep.width))
      val keepY = (a.keepY + out - keep.height / 2f).toInt().coerceIn(minY, maxY(keep.height))
      keep.place(keepX, keepY)

      if (placed.size > 2) {
        // Beside the tick, on its left, so it reads "Replace handwriting [switch] (tick)". This band
        // is the one place the selection bar never goes: the bar sits above the box, or
        // SELECTION_BAR_GAP_DP (56 dp) below it, and the switch spans 8..56 dp below the box (the
        // 8 dp keeps the bottom-middle resize handle free). On the right of the tick when the left
        // runs out of room.
        val chip = placed[2]
        val left = keepX - gap - chip.width
        val x = if (left >= minX) left else (keepX + keep.width + gap).coerceIn(minX, maxX(chip.width))
        val y = (a.keepY + 8.dp.toPx()).toInt().coerceIn(minY, maxY(chip.height))
        chip.place(x, y)
      }
    }
  }
}

/** A 48 dp touch target around a 32 dp circle: the tick is filled with the accent, the cross is a plain floating chip. */
@Composable
private fun RoundResultButton(
  icon: ImageVector,
  description: String,
  accent: Boolean,
  onClick: () -> Unit,
  isPalm: () -> Boolean,
) {
  val scheme = MaterialTheme.colorScheme
  val isDark = LocalPenLabColors.current.isDark
  Box(
    modifier =
      Modifier
        .size(PenLabSpacing.touchTarget)
        .ignorePalm(isPalm)
        .clip(CircleShape)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier
          .size(32.dp)
          .floatingChromeSurface(
            shape = CircleShape,
            background = if (accent) scheme.primary else PenLabComponentTokens.chromePillBg,
            elevation = 4.dp,
            subtleLightHairline = !accent,
            borderColor = PenLabComponentTokens.chromePillBorder,
            isDark = isDark,
          ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (accent) scheme.onPrimary else scheme.onSurfaceVariant,
        modifier = Modifier.size(PenLabLayout.iconMedium),
      )
    }
  }
}

/** "Replace handwriting": off until asked for; the tick then also removes the handwriting the result came from. */
@Composable
private fun ReplaceHandwritingSwitch(on: Boolean, onChange: (Boolean) -> Unit, isPalm: () -> Boolean) {
  val scheme = MaterialTheme.colorScheme
  Row(
    modifier =
      Modifier
        .ignorePalm(isPalm)
        .floatingChromeSurface(
          shape = PenLabShapes.pill,
          background = PenLabComponentTokens.chromePillBg,
          elevation = 4.dp,
          subtleLightHairline = true,
          borderColor = PenLabComponentTokens.chromePillBorder,
          isDark = LocalPenLabColors.current.isDark,
        )
        .heightIn(min = PenLabSpacing.touchTarget)
        .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
        .padding(start = PenLabSpacing.md, end = PenLabSpacing.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text("Replace handwriting", color = scheme.onSurface, style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.width(PenLabSpacing.sm))
    Switch(checked = on, onCheckedChange = null, colors = penLabSwitchColors())
  }
}
