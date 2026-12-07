package dev.penlab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.penlab.app.ui.components.PenLabChromePill
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles
import kotlinx.coroutines.delay

/** A plugin screen's work that PenLab now waits for (see `PenLabBridge.FEATURE_BACKGROUND_WORK`): what it says and when it started. */
class BackgroundWork(val label: String, val startedAtElapsedMs: Long)

/** "Drawing the diagram · 12 s": the work pill's text (minutes once past a minute). */
fun workPillText(label: String, elapsedMs: Long): String {
  val s = elapsedMs.coerceAtLeast(0L) / 1000
  return if (s < 60) "$label · $s s" else "$label · ${s / 60} min ${s % 60} s"
}

/**
 * The pill PenLab shows while a plugin screen's work goes on in the background: a spinner, the screen's label with a timer, and
 * stop. PenLab draws it, not the plugin, so the plugin's screen can close and the page (text boxes and their keyboard included)
 * works as usual meanwhile. Same chrome pill as the recording pill: palm rejection built in, 48 dp stop target.
 *
 * The timer ticks here, once a second, so the page screen does not recompose for it.
 */
@Composable
fun WorkPill(work: BackgroundWork, onStop: () -> Unit, isPalm: () -> Boolean, modifier: Modifier = Modifier) {
  var now by remember(work) { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
  LaunchedEffect(work) {
    while (true) {
      now = android.os.SystemClock.elapsedRealtime()
      delay(1000)
    }
  }
  val scheme = MaterialTheme.colorScheme
  PenLabChromePill(
    modifier = modifier,
    isPalm = isPalm,
    contentPadding = PaddingValues(start = PenLabSpacing.md, end = PenLabSpacing.xs),
    horizontalArrangement = Arrangement.spacedBy(0.dp),
  ) {
    CircularProgressIndicator(Modifier.size(16.dp), color = scheme.primary, strokeWidth = 2.dp, trackColor = scheme.outlineVariant)
    Spacer(Modifier.width(PenLabSpacing.sm))
    Text(
      text = workPillText(work.label, now - work.startedAtElapsedMs),
      color = scheme.onSurface,
      style = PenLabTextStyles.tabularLabel,
    )
    Spacer(Modifier.width(PenLabSpacing.xs))
    ChromePillIconButton(icon = PenLabIcons.Stop, contentDescription = "Stop ${work.label}", onClick = onStop)
  }
}
