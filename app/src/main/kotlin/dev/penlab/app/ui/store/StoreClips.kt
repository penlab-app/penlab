package dev.penlab.app.ui.store

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.penlab.app.plugins.catalog.CatalogClip
import dev.penlab.app.ui.ClipSource
import dev.penlab.app.ui.LoopingClip
import dev.penlab.app.ui.Motion
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import java.io.File

/**
 * Which of a plugin page's example clips may play: at most one, the one most in view (at least half of it on screen),
 * and none while the app is not on screen. The strip is a plain scrolling Row inside a scrolling page, so every clip
 * stays composed; without this all of them would decode at once, even scrolled away.
 */
@Stable
class ClipStripState {
  private val shown = mutableStateMapOf<Int, Float>()

  /** The clip that plays, or null. Changes only when the winner changes, so scrolling does not recompose the strip. */
  val playing: Int? by derivedStateOf {
    shown.entries.filter { it.value >= MIN_SHOWN }.maxWithOrNull(compareBy<Map.Entry<Int, Float>> { it.value }.thenByDescending { it.key })?.key
  }

  /** How much of clip [index] is on screen, 0..1 (rounded to tenths so a scroll writes only when it matters). */
  fun report(index: Int, fraction: Float) {
    val f = (fraction.coerceIn(0f, 1f) * 10).toInt() / 10f
    if (shown[index] != f) shown[index] = f
  }

  private companion object {
    const val MIN_SHOWN = 0.5f
  }
}

/**
 * One example clip in the screenshot strip: muted and looping, its poster first. The clip file is fetched (and
 * checked, see CatalogController.loadClip) only once the poster is on screen, this clip is the one in view and
 * motion is on; with reduced motion only the poster is ever shown and nothing more is downloaded.
 */
@Composable
fun StoreClip(
  clip: CatalogClip,
  index: Int,
  count: Int,
  name: String,
  pictures: StorePictures,
  strip: ClipStripState,
  height: Dp,
) {
  val aspect = clip.width.toFloat() / clip.height
  val width = height * aspect
  val maxSide = if (aspect >= 1f) (pictures.shotPx * aspect).toInt() else pictures.shotPx
  val poster by produceState<ImageBitmap?>(null, clip.poster, maxSide) {
    pictures.catalog.loadPicture(clip.poster, maxSide) { value = it?.asImageBitmap() }
  }
  val started by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val motion = Motion.enabled
  val play = motion && poster != null && strip.playing == index && started.isAtLeast(Lifecycle.State.STARTED)
  var file by remember(clip) { mutableStateOf<File?>(null) }
  LaunchedEffect(clip, play) {
    if (play && file == null) pictures.catalog.loadClip(clip) { file = it }
  }
  Column(Modifier.width(width)) {
    LoopingClip(
      clips = file?.let { listOf(ClipSource.LocalFile(it)) }.orEmpty(),
      still = !play,
      poster = poster,
      contentDescription = clip.caption.ifEmpty { "$name, example clip ${index + 1} of $count" },
      modifier =
        Modifier.width(width).height(height).clip(PenLabShapes.medium).background(storeCardBg()).onGloballyPositioned { c ->
          val area = c.size.width.toFloat() * c.size.height
          val b = c.boundsInWindow() // clipped by the strip's and the page's scrolling viewports
          strip.report(index, if (area <= 0f) 0f else b.width * b.height / area)
        },
    )
    if (clip.caption.isNotEmpty()) {
      Text(
        clip.caption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = PenLabSpacing.xs).clearAndSetSemantics {},
      )
    }
  }
}
