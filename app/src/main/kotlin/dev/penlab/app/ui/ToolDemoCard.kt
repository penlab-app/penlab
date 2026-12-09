package dev.penlab.app.ui

import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.penlab.app.ui.theme.LocalPenLabColors
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.floatingChromeSurface

/** The clips bundled in the app (the mp4 files in `assets/demos/`), read once. A missing clip gives a text-only card. */
private object BundledClips {
  @Volatile private var names: Set<String>? = null

  fun names(context: android.content.Context): Set<String> =
    names ?: (context.assets.list("demos")?.toSet().orEmpty()).also { names = it }
}

/**
 * The hover-demo card, drawn inside the dock's full-screen box. Reads [ToolDemoState.shownKey]
 * here and nowhere higher, so opening, moving or closing the card recomposes only this.
 */
@Composable
internal fun ToolDemoLayer(state: ToolDemoState, dock: ToolDock, side: DockSide) {
  val key = state.shownKey ?: return
  val demo = state.demoFor(key) ?: return
  ToolDemoCardHost(key, demo, dock, side)
}

@Composable
private fun ToolDemoCardHost(key: Int, demo: ToolDemo, dock: ToolDock, side: DockSide) {
  val context = LocalContext.current
  val bundled = remember { BundledClips.names(context) }
  val clips = demo.clips.filter { "$it.mp4" in bundled }
  val still = !Motion.enabled
  // One player for the whole time the card is up (moving to another tool reuses it); released when it closes.
  val view = LocalView.current
  val density = LocalDensity.current
  val overlay = remember {
    if (still) null
    else (view.rootView.findViewById<ViewGroup>(android.R.id.content))?.let { ClipOverlay(it, with(density) { ClipCorner.toPx() }) }
  }
  DisposableEffect(overlay) { onDispose { overlay?.release() } }

  val appear = remember { Animatable(0f) }
  LaunchedEffect(Unit) { appear.animateTo(1f, Motion.tween(140)) }
  val card: @Composable () -> Unit = {
    ToolDemoCard(
      demo = demo,
      clips = clips,
      overlay = overlay,
      // A fade only, no scale: the clip view outside Compose is placed from the card's laid-out
      // bounds, which a scaling layer would leave a few pixels off.
      modifier = Modifier.graphicsLayer { alpha = appear.value },
    )
  }
  Layout(content = card, modifier = Modifier.fillMaxSize().zIndex(3f)) { measurables, constraints ->
    val placeable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
      val cell = dock.cellCenters[key] ?: return@layout
      val (x, y) = toolDemoCardPosition(
        cardW = placeable.width, cardH = placeable.height, side = side, cell = cell,
        bar = if (side.isCorner) Rect.Zero else dock.barBounds,
        screenWidth = constraints.maxWidth, screenHeight = constraints.maxHeight,
        marginPx = PenLabSpacing.sm.roundToPx(), gapPx = PenLabSpacing.sm.roundToPx(), reachPx = 30.dp.toPx(),
      )
      placeable.place(x, y)
    }
  }
}

/**
 * The card: the clip on a window of dark paper, the tool's name and one line. Informative only:
 * no touch handling and no semantics (TalkBack users get each tool's own description), so a
 * pen landing on it writes on the page as if it were not there.
 */
@Composable
private fun ToolDemoCard(demo: ToolDemo, clips: List<String>, overlay: ClipOverlay?, modifier: Modifier) {
  val isDark = LocalPenLabColors.current.isDark
  val poster = rememberAssetPoster(clips.firstOrNull()?.let { "demos/$it.webp" })
  Column(
    modifier
      .width(if (clips.isEmpty()) TextCardWidth else ClipCardWidth)
      .clearAndSetSemantics {}
      .floatingChromeSurface(
        shape = PenLabShapes.large,
        background = PenLabComponentTokens.panelBg,
        elevation = 14.dp,
        subtleLightHairline = true,
        borderColor = PenLabComponentTokens.panelBorder,
        isDark = isDark,
      )
      .padding(PenLabSpacing.sm),
  ) {
    if (clips.isNotEmpty()) {
      Box(
        Modifier
          .fillMaxWidth()
          .aspectRatio(CLIP_ASPECT)
          .clip(PenLabShapes.medium)
          .background(ClipPaper)
          .onGloballyPositioned { c ->
            val r = c.boundsInWindow()
            overlay?.place(r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt())
          },
      ) {
        if (poster != null) Image(poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
      }
      // The clip surface is a plain view outside Compose, shared by every tool the card visits. It must be told
      // when this clip window goes away (a move to a text-only card such as Fill or Text) or the previous tool's
      // clip went on playing where its window had been (bug report, 9 Dec). Keyed on the clips, so a move to a tool
      // with other clips stops the old one before the new one starts.
      DisposableEffect(overlay, clips) {
        overlay?.player?.play(clips.map { ClipSource.Asset("demos/$it.mp4") })
        onDispose { overlay?.hide() }
      }
    }
    Column(Modifier.padding(start = PenLabSpacing.xs, end = PenLabSpacing.xs, top = PenLabSpacing.sm, bottom = PenLabSpacing.xs)) {
      Text(demo.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
      Text(
        demo.line,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp),
      )
    }
  }
}

/** Clips are 480 x 300 (16:10). */
private const val CLIP_ASPECT = 1.6f
private val ClipCardWidth = 280.dp
private val TextCardWidth = 240.dp
private val ClipCorner = 14.dp // PenLabShapes.medium

/** The dark paper the clips were recorded on, so the window matches before the first frame. */
private val ClipPaper = Color(dev.penlab.app.ink.InkColors.pageOnScreen(darkPage = true))
