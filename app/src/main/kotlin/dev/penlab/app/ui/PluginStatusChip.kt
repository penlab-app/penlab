package dev.penlab.app.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.penlab.app.ui.components.PenLabChromePill
import dev.penlab.app.ui.components.insetPillClickable
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles
import dev.penlab.sdk.PluginStatus
import kotlinx.coroutines.delay

/** The icons a status chip's buttons can have ([PluginStatus.ICON_PAUSE], ...); any other name is drawn as the button's label. */
enum class StatusIcon {
  PAUSE,
  RESUME,
  STOP;

  companion object {
    fun of(name: String?): StatusIcon? =
      when (name) {
        PluginStatus.ICON_PAUSE -> PAUSE
        PluginStatus.ICON_RESUME -> RESUME
        PluginStatus.ICON_STOP -> STOP
        else -> null
      }
  }
}

/**
 * One chip as the note screen draws it: whose status it is ([pluginId], [pluginName]), the [status], and whether its time opens a
 * screen ([canOpen]: the plugin's `open` names a screen PenLab hosts) and whether it has a gear ([hasSettings]: manifest `settings`).
 */
data class StatusChip(val pluginId: String, val pluginName: String, val status: PluginStatus, val canOpen: Boolean, val hasSettings: Boolean)

/** "12:34", "1:02:05 · paused", or the label when there is no timer: the chip's text. */
fun statusChipText(status: PluginStatus, elapsedMs: Long?): String {
  val main = elapsedMs?.let(::formatRecordingTime) ?: status.label
  return if (status.paused) "$main · paused" else main
}

/** What a screen reader says for the chip's dot and text: whose it is, what is going on, the time, and whether it is paused. */
fun statusChipDescription(pluginName: String, status: PluginStatus, elapsedMs: Long?): String =
  buildString {
    append(pluginName).append(": ").append(status.label)
    elapsedMs?.let { append(", ").append(formatRecordingTime(it)) }
    if (status.paused) append(", paused")
  }

/**
 * A plugin's ongoing state in the top bar (`docs/plugins/bridge.md`, "Showing an ongoing state"): a dot (red while [PluginStatus.live]),
 * the running time or the label, the plugin's buttons, and a gear for its settings. The same chrome pill as the recording pill, so it
 * sits in the top row like the other islands, rejects the palm, and every button is a 48 dp target.
 *
 * A tap on the dot and time opens the plugin's [PluginStatus.open] screen ([onOpen] null: not tappable). The clock ticks here, once a
 * second on the second, so the page screen does not recompose for it; paused, it does not tick at all.
 */
@Composable
fun PluginStatusChip(
  pluginName: String,
  status: PluginStatus,
  onOpen: (() -> Unit)?,
  onAction: (String) -> Unit,
  onSettings: (() -> Unit)?,
  isPalm: () -> Boolean,
  modifier: Modifier = Modifier,
) {
  var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
  LaunchedEffect(status) {
    now = SystemClock.elapsedRealtime()
    if (status.elapsedMs == null || status.paused) return@LaunchedEffect
    while (true) {
      val shown = status.elapsedAt(now) ?: 0L
      delay(1000L - shown % 1000L) // the next whole second of the plugin's clock
      now = SystemClock.elapsedRealtime()
    }
  }
  val elapsed = status.elapsedAt(now)
  val scheme = MaterialTheme.colorScheme
  val dot =
    when {
      status.paused -> scheme.onSurfaceVariant
      status.live -> scheme.error
      else -> scheme.primary
    }
  PenLabChromePill(
    modifier = modifier,
    isPalm = isPalm,
    contentPadding = PaddingValues(horizontal = PenLabSpacing.xs),
    horizontalArrangement = Arrangement.spacedBy(0.dp),
  ) {
    val interaction = remember { MutableInteractionSource() }
    Row(
      modifier =
        Modifier
          .heightIn(min = PenLabSpacing.touchTarget)
          .then(if (onOpen != null) Modifier.insetPillClickable(interaction, onOpen) else Modifier)
          .padding(horizontal = PenLabSpacing.sm)
          .clearAndSetSemantics { contentDescription = statusChipDescription(pluginName, status, elapsed) + if (onOpen != null) ". Opens the controls" else "" },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
      Spacer(Modifier.width(PenLabSpacing.sm))
      Text(text = statusChipText(status, elapsed), color = scheme.onSurface, style = PenLabTextStyles.tabularLabel, maxLines = 1)
    }
    for (action in status.actions) {
      val icon = StatusIcon.of(action.icon)?.vector()
      if (icon != null) {
        ChromePillIconButton(icon = icon, contentDescription = "${action.label}, $pluginName", onClick = { onAction(action.id) })
      } else {
        TextChipButton(action.label, onClick = { onAction(action.id) })
      }
    }
    if (onSettings != null) {
      Box(Modifier.padding(horizontal = PenLabSpacing.xs).width(1.dp).height(20.dp).background(scheme.outlineVariant))
      ChromePillIconButton(icon = PenLabIcons.Settings, contentDescription = "$pluginName settings", onClick = onSettings)
    }
  }
}

private fun StatusIcon.vector(): ImageVector =
  when (this) {
    StatusIcon.PAUSE -> PenLabIcons.Pause
    StatusIcon.RESUME -> PenLabIcons.Play
    StatusIcon.STOP -> PenLabIcons.Stop
  }

/** A button with a plugin's own words, for a status action whose icon PenLab does not draw. */
@Composable
private fun TextChipButton(label: String, onClick: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  Box(
    modifier =
      Modifier
        .heightIn(min = PenLabSpacing.touchTarget)
        .widthIn(min = PenLabSpacing.touchTarget)
        .insetPillClickable(interaction, onClick)
        .padding(horizontal = PenLabSpacing.sm)
        .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
  }
}
