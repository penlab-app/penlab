package dev.penlab.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.penlab.app.export.PagePictures
import dev.penlab.app.export.pageNumbers
import dev.penlab.app.export.parsePages
import dev.penlab.app.ui.components.PenLabChoiceChip
import dev.penlab.app.ui.components.PenLabDialog
import dev.penlab.app.ui.theme.PenLabComponentTokens
import dev.penlab.app.ui.theme.PenLabLayout
import dev.penlab.app.ui.theme.PenLabShapes
import dev.penlab.app.ui.theme.PenLabSpacing
import dev.penlab.app.ui.theme.PenLabTextStyles
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

/** From this many pages on, page numbers can be typed as well: scrolling to page 140 is no fun. */
private const val TYPED_FROM = 13
private val TILE_WIDTH = 132.dp

/**
 * Choosing pages by their pictures: tap a page to pick it or leave it, hold and drag to pick a run. Opens at the page on
 * screen, which is picked already.
 */
@Composable
fun PagePickerDialog(
  pageCount: Int,
  /** The page on screen (from 0), or null when the notebook isn't open. */
  currentPage: Int?,
  share: Boolean,
  askLook: Boolean,
  pictures: (widthPx: Int) -> PagePictures,
  onPick: (dark: Boolean, pages: List<Int>) -> Unit,
  onBack: () -> Unit,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val widthPx = with(LocalDensity.current) { TILE_WIDTH.roundToPx() }
  val source = remember { pictures(widthPx) }
  DisposableEffect(source) { onDispose { source.close() } }
  var picked by remember { mutableStateOf(setOfNotNull(currentPage)) }
  var typed by remember { mutableStateOf(pageNumbers(picked.toList())) }
  var dark by remember { mutableStateOf(false) }
  val grid = rememberLazyGridState(initialFirstVisibleItemIndex = currentPage ?: 0)
  val scope = rememberCoroutineScope()
  val pick: (Set<Int>) -> Unit = {
    picked = it
    typed = pageNumbers(it.sorted())
  }
  val typedWrong = typed.isNotBlank() && parsePages(typed, pageCount) == null
  val verb = if (share) "Share" else "Export"

  PenLabDialog(
    title = "Choose pages",
    onDismiss = onDismiss,
    primaryLabel = if (picked.isEmpty()) verb else if (picked.size == 1) "$verb 1 page" else "$verb ${picked.size} pages",
    primaryEnabled = picked.isNotEmpty() && !typedWrong,
    onPrimaryClick = { onPick(dark, picked.sorted()) },
    secondaryLabel = "Back",
    onSecondaryClick = onBack,
    maxWidth = 720.dp,
    bodyScrolls = false,
  ) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = if (picked.isEmpty()) "Tap the pages you want" else "Hold and drag to pick several",
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.weight(1f),
      )
      TextButton(onClick = { pick((0 until pageCount).toSet()) }, enabled = picked.size < pageCount) { Text("Select all") }
      TextButton(onClick = { pick(emptySet()) }, enabled = picked.isNotEmpty()) { Text("Clear") }
    }
    if (pageCount >= TYPED_FROM) {
      PenLabTextField(
        value = typed,
        onChange = { text ->
          typed = text
          if (text.isBlank()) {
            picked = emptySet()
          } else {
            parsePages(text, pageCount)?.toSet()?.let { now ->
              // Show the page just typed, so it can be checked by eye.
              (now - picked).minOrNull()?.let { page -> scope.launch { grid.scrollToItem(page) } }
              picked = now
            }
          }
        },
        label = if (typedWrong) "Pages 1 to $pageCount, like 3, 5-7" else "Or type page numbers, like 3, 5-7",
      )
    }
    LazyVerticalGrid(
      columns = GridCells.Adaptive(TILE_WIDTH),
      state = grid,
      contentPadding = PaddingValues(vertical = PenLabSpacing.xs),
      horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.md),
      verticalArrangement = Arrangement.spacedBy(PenLabSpacing.md),
      modifier = Modifier.fillMaxWidth().weight(1f, fill = false).dragToPick(grid, { picked }, pick),
    ) {
      items(pageCount, key = { it }, contentType = { "page" }) { page ->
        val image by produceState(source.ready(page), page) { if (value == null) value = source.picture(page) }
        PickTile(
          page = page,
          current = page == currentPage,
          picked = page in picked,
          image = image,
          aspect = source.aspect,
          onToggle = { pick(if (page in picked) picked - page else picked + page) },
        )
      }
    }
    if (askLook) {
      Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(PenLabSpacing.sm)) {
        PenLabChoiceChip("Light paper", !dark, { dark = false })
        PenLabChoiceChip("Dark page", dark, { dark = true })
      }
    }
  }
}

@Composable
private fun PickTile(page: Int, current: Boolean, picked: Boolean, image: Bitmap?, aspect: Float, onToggle: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Column(
    modifier =
      Modifier
        .clip(PenLabShapes.small)
        .toggleable(value = picked, role = Role.Checkbox) { onToggle() }
        .semantics(mergeDescendants = true) { contentDescription = "Page ${page + 1}" + if (current) ", on screen now" else "" },
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      Modifier
        .fillMaxWidth()
        .aspectRatio(aspect)
        .clip(PenLabShapes.small)
        .background(scheme.surface)
        .border(if (picked) 3.dp else 1.dp, if (picked) scheme.primary else scheme.outline, PenLabShapes.small),
    ) {
      image?.let { Image(remember(it) { it.asImageBitmap() }, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
      Box(
        modifier =
          Modifier
            .align(Alignment.TopEnd)
            .padding(PenLabSpacing.sm)
            .size(26.dp)
            .clip(CircleShape)
            .background(if (picked) scheme.primary else PenLabComponentTokens.chromePillBg.copy(alpha = 0.12f))
            .border(1.5.dp, if (picked) scheme.onPrimary else scheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        if (picked) Icon(PenLabIcons.CheckBare, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(PenLabLayout.iconSmall))
      }
    }
    Text(
      text = if (current) "${page + 1} · on screen" else "${page + 1}",
      color = if (picked) scheme.primary else scheme.onSurface,
      style = PenLabTextStyles.tabularMedium.copy(fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Medium),
      modifier = Modifier.heightIn(min = 24.dp).padding(top = PenLabSpacing.xs),
    )
  }
}

/** The pages after dragging from [from] to [to]: that run gets what the first page got, the rest stays as in [before]. */
internal fun dragPicked(before: Set<Int>, from: Int, to: Int): Set<Int> {
  val run = min(from, to)..max(from, to)
  return if (from in before) before - run else before + run
}

/**
 * Hold a page, then drag over others. Watches before the tiles and the grid do (Initial pass), so that a hold is neither
 * a tap nor a scroll, and everything shorter stays theirs. Near the top or bottom edge the grid scrolls along.
 */
@Composable
private fun Modifier.dragToPick(grid: LazyGridState, picked: () -> Set<Int>, onPick: (Set<Int>) -> Unit): Modifier {
  val haptics = LocalHapticFeedback.current
  val edge = with(LocalDensity.current) { 56.dp.toPx() }
  var speed by remember { mutableFloatStateOf(0f) }
  var finger by remember { mutableStateOf(Offset.Zero) }
  var before by remember { mutableStateOf(emptySet<Int>()) }
  var from by remember { mutableStateOf<Int?>(null) }

  fun pageAt(at: Offset): Int? =
    grid.layoutInfo.visibleItemsInfo.firstOrNull {
      at.x >= it.offset.x && at.x < it.offset.x + it.size.width && at.y >= it.offset.y && at.y < it.offset.y + it.size.height
    }?.index

  fun drag() {
    val start = from ?: return
    val to = pageAt(finger) ?: return
    val next = dragPicked(before, start, to)
    if (next != picked()) onPick(next)
  }

  LaunchedEffect(speed != 0f) {
    while (speed != 0f) {
      withFrameNanos { }
      grid.scrollBy(speed)
      drag()
    }
  }
  return pointerInput(grid) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      val moved =
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
          while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
          }
          true
        }
      if (moved != null) return@awaitEachGesture
      val start = pageAt(down.position) ?: return@awaitEachGesture
      before = picked()
      from = start
      finger = down.position
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
      drag()
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id }
          event.changes.forEach { it.consume() }
          if (change == null || !change.pressed) break
          finger = change.position
          speed = when {
            finger.y < edge -> -(edge - finger.y) / 4
            finger.y > size.height - edge -> (finger.y - (size.height - edge)) / 4
            else -> 0f
          }
          drag()
        }
      } finally {
        speed = 0f
        from = null
      }
    }
  }
}
