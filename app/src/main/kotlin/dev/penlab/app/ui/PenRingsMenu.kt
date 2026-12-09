package dev.penlab.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.penlab.app.ink.InkColors
import dev.penlab.app.ink.InkTool
import dev.penlab.app.ink.LineType
import dev.penlab.app.ui.theme.PenLabColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The rings' geometry for the dock's corner, or null when the dock is not a corner wheel or the
 * rings would not fit on this screen or window (see [PenRingMath.geometry]): the caller then keeps
 * the rectangular options panel. [unit] is pixels per dp.
 */
internal fun ToolDock.penRingGeometry(unit: Float): PenRingMath.Geometry? {
  if (!side.isCorner || screenWidth <= 0 || screenHeight <= 0) return null
  val c = cornerLayout(side)
  val onLeft = side == DockSide.TOP_LEFT || side == DockSide.BOTTOM_LEFT
  val onTop = side == DockSide.TOP_LEFT || side == DockSide.TOP_RIGHT
  val farX = if (onLeft) screenWidth - c.hubX else c.hubX
  val farY = if (onTop) screenHeight - c.hubY else c.hubY
  return PenRingMath.geometry(unit, farX, farY, wheelScale)
}

/**
 * The pen options for a corner wheel: four quarter-ring bands round the hub, inner to outer
 * [PenRing.SIZE], [PenRing.COLOUR], [PenRing.PEN] (drawn as stroke pictures) and [PenRing.LINE]
 * (drawn as real dashed lines). Each ring spins on its own with a drag along it and comes to rest
 * with one item in the lane (the soft diagonal band from the hub); that item is the choice and is
 * applied to [tool] when the ring settles ([onChoose]; see [PenRingChoices.resolve] for how it maps
 * onto the toolbar). A tap on an item brings it into the lane. The hub shows a live preview of what
 * the lanes hold, so a spin can be judged before it is let go. Tapping the hub closes the menu.
 *
 * Why it is built this way, for speed (the page underneath keeps drawing at 120 Hz and this is
 * Compose over it, never part of it):
 *  - each ring's position is an [Animatable] that is read only in the items' graphics layers and
 *    draw blocks, so a spin invalidates draw, not composition or layout;
 *  - items are lightweight boxes drawn with one `drawBehind` each (about 40 in all), not images;
 *  - one `pointerInput` on the whole disc does the hit-testing by angle and radius, so a tap on the
 *    gap between two items still means the nearest one, and no item has its own gesture handler.
 *
 * The lists the rings show are fixed while the menu is open (they are rebuilt only when the tool's
 * kind changes), so a pick never shifts an item under the finger.
 *
 * Touches on the disc are taken here: the page underneath never sees them, so a stylus stroke or a
 * finger on a ring cannot draw.
 */
@Composable
internal fun PenRingsMenu(
  dock: ToolDock,
  toolIndex: Int,
  tool: InkTool,
  hasHighlighter: Boolean,
  darkPage: Boolean,
  mmPerDp: Float,
  favourites: List<Float>,
  recentColors: List<Int>,
  onChoose: (RingChoice) -> Unit,
  onMoreColors: () -> Unit,
  onMoreOptions: () -> Unit,
  onClose: () -> Unit,
  isPalm: () -> Boolean,
) {
  val density = LocalDensity.current
  val geo = dock.penRingGeometry(density.density) ?: return
  val view = LocalView.current
  val scope = rememberCoroutineScope()
  val side = dock.side
  val onLeft = side == DockSide.TOP_LEFT || side == DockSide.BOTTOM_LEFT
  val onTop = side == DockSide.TOP_LEFT || side == DockSide.TOP_RIGHT
  val corner = dock.cornerLayout(side)
  val hub = Offset(corner.hubX, corner.hubY)
  val outer = geo.outerRadius
  val scheme = MaterialTheme.colorScheme
  val wheelCore = scheme.surfaceContainerHighest

  // ---- What the rings hold (fixed while open) ----
  val sizes = remember(toolIndex, tool.kind, favourites) { PenRingChoices.sizes(tool.kind, favourites, tool.sizeDp) }
  val colours = remember(toolIndex, tool.kind, recentColors) { PenRingChoices.colours(tool.kind, recentColors, tool.paperColor) }
  val pens = remember(hasHighlighter) { PenRingChoices.pens(hasHighlighter) }
  val lines = PenRingChoices.lines
  val highlighterSlot = pens.indexOf(PenPick.HIGHLIGHTER)
  // The colour ring has one more slot than colours: "More colours", an action, never a resting place.
  val counts = intArrayOf(sizes.size, colours.size + 1, pens.size, lines.size)
  val lastValue = intArrayOf(sizes.lastIndex, colours.lastIndex, pens.lastIndex, lines.lastIndex)
  val selected =
    intArrayOf(
      PenRingMath.nearestIndex(sizes, tool.sizeDp),
      colours.indexOfFirst { it.paperColor == tool.paperColor }.coerceAtLeast(0),
      pens.indexOf(PenRingChoices.penPickOf(tool)).coerceAtLeast(0),
      lines.indexOf(tool.line).coerceAtLeast(0),
    )
  val enabled = booleanArrayOf(true, true, true, PenRingChoices.lineEnabled(tool))

  // ---- Where each ring is turned to, starting at what is chosen ----
  val spins = remember { Array(PenRing.entries.size) { Animatable(selected[it].toFloat()) } }
  val touching = remember { BooleanArray(PenRing.entries.size) }
  for (ring in PenRing.entries) {
    val i = ring.ordinal
    // The tool changed from outside the ring (the highlighter swaps what size and colour mean):
    // spin that ring to where the new tool's value is.
    LaunchedEffect(toolIndex, tool.kind, selected[i], counts[i]) {
      if (!touching[i]) spins[i].animateTo(selected[i].toFloat(), Motion.spring(0.85f, 320f))
    }
  }
  fun laneIndex(ring: PenRing): Int = spins[ring.ordinal].value.roundToInt().coerceIn(0, lastValue[ring.ordinal])

  val open = remember { Animatable(0f) }
  LaunchedEffect(Unit) { open.animateTo(1f, Motion.spring(1f, 420f)) }

  // A dial: a light tick each time a ring passes an item, while a finger is spinning it.
  LaunchedEffect(Unit) {
    var first = true
    snapshotFlow { (0 until spins.size).fold(0) { acc, i -> acc * 64 + spins[i].value.roundToInt().coerceIn(0, 63) } }
      .collect {
        if (!first && touching.any { t -> t }) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        first = false
      }
  }

  // While the rings are open their disc is kept out of the system Back gesture and counts as the
  // dock for outside-tap detection (the wheel itself is folded away meanwhile).
  val maxExclusion = with(density) { WheelGeometry.MAX_EXCLUSION_HEIGHT_DP.dp.toPx() }
  DisposableEffect(outer, onLeft, onTop, hub) {
    dock.ringsRadiusPx = outer
    dock.ringsExclusion =
      WheelGeometry.exclusionRects(onLeft, onTop, dock.screenWidth.toFloat(), dock.screenHeight.toFloat(), corner, outer, maxExclusion)
    setGestureExclusion(view, dock.gestureRects())
    onDispose {
      dock.ringsRadiusPx = 0f
      dock.ringsExclusion = emptyList()
      setGestureExclusion(view, dock.gestureRects())
    }
  }

  // ---- Choosing ----
  val commit: (PenRing, Int) -> Unit = { ring, index ->
    if (index != selected[ring.ordinal]) {
      val choice =
        when (ring) {
          PenRing.SIZE -> RingChoice.Size(sizes[index])
          PenRing.COLOUR -> RingChoice.Colour(colours[index].paperColor)
          PenRing.PEN -> RingChoice.Pen(pens[index])
          PenRing.LINE -> RingChoice.Line(lines[index])
        }
      onChoose(choice)
    }
  }
  val activate: (PenRing, Int) -> Unit = { ring, index ->
    if (enabled[ring.ordinal]) {
      if (ring == PenRing.COLOUR && index == colours.size) {
        onMoreColors()
      } else {
        scope.launch { spins[ring.ordinal].animateTo(index.toFloat(), Motion.spring(1f, 380f)) }
        commit(ring, index)
      }
    }
  }
  // The pointer handler lives for many gestures and must see the latest of all of these.
  val geoNow by rememberUpdatedState(geo)
  val countsNow by rememberUpdatedState(counts)
  val lastNow by rememberUpdatedState(lastValue)
  val enabledNow by rememberUpdatedState(enabled)
  val commitNow by rememberUpdatedState(commit)
  val activateNow by rememberUpdatedState(activate)
  val onCloseNow by rememberUpdatedState(onClose)
  val onMoreNow by rememberUpdatedState(onMoreOptions)

  // ---- Live values (read in draw blocks only) ----
  val inkColour: () -> Color = { Color(InkColors.onScreen(colours[laneIndex(PenRing.COLOUR)].paperColor, darkPage) or 0xFF000000.toInt()) }
  val livePen: () -> PenPick = { pens[laneIndex(PenRing.PEN)] }
  val paper = Color(InkColors.pageOnScreen(darkPage))
  val edge = PenLabColors.swatchEdge
  val accent = PenLabColors.accent
  val hairline = PenLabColors.hairline
  val laneDeg = PenRingMath.laneScreenDeg(onLeft, onTop)

  Box(
    Modifier
      // The disc is wider than a small window, and `size` would clamp it to its parent (then the
      // middle would no longer be the hub). So it is measured at its true size, reports the
      // parent's own size, and is placed with its middle on the hub, like the wheel's disc.
      .layout { measurable, constraints ->
        val d = (outer * 2f).roundToInt()
        val placeable = measurable.measure(Constraints.fixed(d, d))
        layout(constraints.maxWidth, constraints.maxHeight) {
          placeable.place((hub.x - outer).roundToInt(), (hub.y - outer).roundToInt())
        }
      }
      .ignorePalm(isPalm)
      // Before the scaling layer below, so pointer positions stay real (a scaled node reports
      // positions that came out infinite while it was at scale 0).
      .pointerInput(onLeft, onTop) {
        val tracker = VelocityTracker()
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          if (down.isConsumed) return@awaitEachGesture // a palm the toolbar already ignored
          val g = geoNow
          // A press drifts: only a real drag spins a ring, so a press on an item still chooses it (see WheelGesture).
          val slop = WheelGesture.spinStartPx(viewConfiguration.touchSlop, density.density)
          val centre = Offset(size.width / 2f, size.height / 2f)
          fun uv(p: Offset): Offset = Offset(if (onLeft) p.x - centre.x else centre.x - p.x, if (onTop) p.y - centre.y else centre.y - p.y)
          val local = uv(down.position)
          val region = PenRingMath.regionAt(local.x, local.y, g)
          if (region == PenRingMath.Region.None) return@awaitEachGesture // outside: the page-level handler closes the menu
          down.consume()
          val ring = (region as? PenRingMath.Region.OnRing)?.ring?.takeIf { enabledNow[it.ordinal] }
          val step = ring?.let { g.stepDeg(it) } ?: 1f
          var last = PenRingMath.angleOf(down.position, centre, onLeft, onTop)
          var turned = 0f
          var moved = false
          var at = down.position
          tracker.resetTracking()
          while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            at = change.position
            if (!change.pressed) break
            if (!moved && (at - down.position).getDistance() > slop) {
              moved = true
              last = PenRingMath.angleOf(at, centre, onLeft, onTop)
              if (ring != null) {
                touching[ring.ordinal] = true
                scope.launch { spins[ring.ordinal].stop() }
              }
            }
            if (!moved || ring == null) continue
            change.consume() // a spin, not a tap on an item
            val a = PenRingMath.angleOf(at, centre, onLeft, onTop)
            val delta = PenRingMath.normalizeDelta(a - last)
            last = a
            turned += delta
            tracker.addPosition(change.uptimeMillis, Offset(turned, 0f))
            val i = ring.ordinal
            val lastIndex = lastNow[i]
            scope.launch { spins[i].snapTo(PenRingMath.dragPos(spins[i].value, delta, step, lastIndex)) }
          }
          when {
            region == PenRingMath.Region.Hub -> if (!moved) onCloseNow()
            region == PenRingMath.Region.More -> if (!moved) onMoreNow()
            ring == null -> Unit
            moved -> {
              val i = ring.ordinal
              touching[i] = false
              val velocity = tracker.calculateVelocity().x // degrees per second, counter-clockwise positive
              val target = PenRingMath.settleIndex(spins[i].value, velocity, step, lastNow[i])
              scope.launch {
                spins[i].animateTo(target.toFloat(), Motion.spring(0.85f, 320f), initialVelocity = -velocity / step)
              }
              commitNow(ring, target)
            }
            else -> {
              val a = PenRingMath.angleOf(at, centre, onLeft, onTop)
              PenRingMath.tapIndex(spins[ring.ordinal].value, a, step, countsNow[ring.ordinal])?.let { activateNow(ring, it) }
            }
          }
        }
      }
      .graphicsLayer {
        val p = open.value
        scaleX = 0.82f + 0.18f * p
        scaleY = 0.82f + 0.18f * p
        alpha = (p * 3f).coerceIn(0f, 1f)
        shape = CircleShape
        clip = true
        shadowElevation = 18.dp.toPx() * p.coerceIn(0f, 1f)
      }
      .drawWithCache {
        val c = Offset(size.width / 2f, size.height / 2f)
        val disc = Brush.radialGradient(0f to wheelCore, 1f to PenLabColors.toolbar, center = c, radius = outer)
        val a = accent.copy(alpha = 0.10f)
        val laneBrush =
          Brush.horizontalGradient(0f to Color.Transparent, 0.22f to a, 1f to a, startX = c.x, endX = c.x + outer)
        onDrawBehind {
          drawCircle(disc, radius = outer, center = c)
          for (ring in PenRing.entries) {
            drawCircle(hairline.copy(alpha = 0.7f), radius = geo.radius(ring), center = c, style = Stroke(1.dp.toPx()))
          }
          drawCircle(hairline, radius = outer - 0.5.dp.toPx(), center = c, style = Stroke(1.dp.toPx()))
          // The lane: a soft accent band along the diagonal the chosen items rest on.
          rotate(laneDeg, pivot = c) {
            drawRoundRect(laneBrush, Offset(c.x, c.y - 23.dp.toPx()), Size(outer, 46.dp.toPx()), CornerRadius(23.dp.toPx()))
          }
        }
      }
      .semantics { contentDescription = "Pen options" },
    contentAlignment = Alignment.Center,
  ) {
    // The items of all four rings, ring by ring. Placed once; spinning only moves their layers.
    Layout(
      modifier = Modifier.fillMaxSize(),
      content = {
        for (ring in PenRing.entries) {
          val i = ring.ordinal
          val pos: () -> Float = { spins[i].value }
          for (index in 0 until counts[i]) {
            val isSelected = index == selected[i]
            when (ring) {
              PenRing.SIZE ->
                SizeItem(
                  index, sizes.size, pos, PenRingChoices.describeSize(tool.kind, sizes[index], mmPerDp), isSelected,
                ) { activate(ring, index) }
              PenRing.COLOUR ->
                if (index < colours.size) {
                  ColourItem(
                    Color(InkColors.onScreen(colours[index].paperColor, darkPage) or 0xFF000000.toInt()), index, pos,
                    PenRingChoices.describeColour(colours[index]), isSelected, edge,
                  ) { activate(ring, index) }
                } else {
                  MoreColoursItem { activate(ring, index) }
                }
              PenRing.PEN ->
                PenItem(pens[index], index, pos, inkColour, paper, edge, PenRingChoices.describePen(pens[index]), isSelected) { activate(ring, index) }
              PenRing.LINE ->
                LineItem(lines[index], index, pos, inkColour, paper, edge, PenRingChoices.describeLine(lines[index]), isSelected, enabled[i]) { activate(ring, index) }
            }
          }
        }
      },
    ) { measurables, constraints ->
      val placeables = measurables.map { it.measure(Constraints()) }
      layout(constraints.maxWidth, constraints.maxHeight) {
        val cx = constraints.maxWidth / 2f
        val cy = constraints.maxHeight / 2f
        var k = 0
        for (ring in PenRing.entries) {
          val r = geo.radius(ring)
          val step = geo.stepDeg(ring)
          val spin = spins[ring.ordinal]
          for (index in 0 until counts[ring.ordinal]) {
            val p = placeables[k++]
            p.placeWithLayer((cx - p.width / 2f).roundToInt(), (cy - p.height / 2f).roundToInt()) {
              val a = PenRingMath.itemAngle(index, spin.value, step)
              val off = PenRingMath.pointAt(Offset.Zero, onLeft, onTop, r, a)
              translationX = off.x
              translationY = off.y
              // The line ring dims as soon as the pen ring points at the highlighter (it has no line pattern).
              val dim = if (ring == PenRing.LINE && (!enabled[PenRing.LINE.ordinal] || (highlighterSlot >= 0 && laneIndex(PenRing.PEN) == highlighterSlot))) 0.35f else 1f
              alpha = PenRingMath.fade(a) * dim
              val s = 1f + 0.1f * PenRingMath.laneness(index, spin.value)
              scaleX = s
              scaleY = s
            }
          }
        }
      }
    }

    // The "More options" button, on the lane inside the size ring: the full rectangular panel.
    val moreAt = PenRingMath.pointAt(Offset.Zero, onLeft, onTop, geo.moreRadius, PenRingMath.LANE_DEG)
    Box(
      Modifier
        .offset { IntOffset(moreAt.x.roundToInt(), moreAt.y.roundToInt()) }
        .size((PenRingMath.MORE_HIT_DP * 2 * geo.scale).dp)
        .semantics {
          contentDescription = "More options"
          role = Role.Button
          onClick(label = "Open all pen options") { onMoreOptions(); true }
        }
        .drawBehind {
          val c = Offset(size.width / 2f, size.height / 2f)
          val r = geo.moreVisible
          drawCircle(wheelCore, r, c)
          drawCircle(hairline, r - 0.5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
          val dot = 2.dp.toPx()
          for (dx in -1..1) drawCircle(PenLabColors.icon, dot, Offset(c.x + dx * 7.dp.toPx(), c.y))
        },
    )

    // The hub: a live preview of the choice, over the wheel's own button. Tap to close.
    Box(
      Modifier
        .size((PenRingMath.HUB_DP * 2 * geo.scale).dp)
        .semantics {
          contentDescription =
            "Close pen options. Now: " + PenRingChoices.describePen(PenRingChoices.penPickOf(tool)) + ", " +
              PenRingChoices.describeSize(tool.kind, tool.sizeDp, mmPerDp) + ", " + tool.line.label + " line"
          role = Role.Button
          onClick(label = "Close") { onClose(); true }
        }
        .drawBehind {
          val c = Offset(size.width / 2f, size.height / 2f)
          val r = size.minDimension / 2f
          drawCircle(wheelCore, r, c)
          drawCircle(paper, r - 7.dp.toPx(), c)
          drawCircle(accent, r - 1.5.dp.toPx(), c, style = Stroke(3.dp.toPx()))
          val pick = livePen()
          val ink = inkColour()
          val sizeDp = sizes[laneIndex(PenRing.SIZE)]
          val highlighter = pick == PenPick.HIGHLIGHTER
          val lineType = lines[laneIndex(PenRing.LINE)]
          val area = Rect(c.x - 27.dp.toPx(), c.y - 13.dp.toPx(), c.x + 27.dp.toPx(), c.y + 13.dp.toPx())
          // Pen width on screen: grows with the size, clamped so the sample stays inside the hub.
          val width = (sizeDp * 1.6f).coerceIn(1.5f, 10f).dp.toPx()
          if (highlighter) drawPenPicture(pick, ink, area, (sizeDp * 0.7f).coerceIn(6f, 16f).dp.toPx() / HIGHLIGHT_BAND)
          else if (lineType.pattern != null) drawDashedSample(lineType, ink, area, width)
          else drawPenPicture(pick, ink, area, width)
        },
    )
  }
}

// ---- Items ----

/** Marks a ring item for screen readers: its name, whether it is the chosen one, and a tap that chooses it. */
private fun Modifier.ringItem(description: String, isSelected: Boolean, isEnabled: Boolean = true, onChoose: () -> Unit): Modifier =
  semantics {
    contentDescription = description
    role = Role.RadioButton
    selected = isSelected
    if (!isEnabled) disabled()
    onClick(label = "Choose") {
      onChoose()
      true
    }
  }

/** A size: a dot that grows with the size, in the neutral icon colour (size does not depend on the colour). */
@Composable
private fun SizeItem(index: Int, count: Int, pos: () -> Float, description: String, isSelected: Boolean, onChoose: () -> Unit) {
  val dot = PenRingMath.dotDiameterDp(index, count)
  Box(
    Modifier
      .size(44.dp)
      .ringItem(description, isSelected, onChoose = onChoose)
      .drawBehind {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        laneChrome(PenRingMath.inLane(index, pos()), c, r - 2.dp.toPx())
        drawCircle(PenLabColors.icon, dot.dp.toPx() / 2f, c)
      },
  )
}

/** A colour: a round swatch in the colour as it looks on this page. */
@Composable
private fun ColourItem(display: Color, index: Int, pos: () -> Float, description: String, isSelected: Boolean, edge: Color, onChoose: () -> Unit) {
  Box(
    Modifier
      .size(44.dp)
      .ringItem(description, isSelected, onChoose = onChoose)
      .drawBehind {
        val c = Offset(size.width / 2f, size.height / 2f)
        laneChrome(PenRingMath.inLane(index, pos()), c, 21.dp.toPx(), plate = false)
        drawCircle(display, 16.dp.toPx(), c)
        drawCircle(edge, 16.dp.toPx(), c, style = Stroke(1.dp.toPx()))
      },
  )
}

/** The action after the last colour: opens the colour wheel. A plus sign, never a resting place. */
@Composable
private fun MoreColoursItem(onChoose: () -> Unit) {
  Box(
    Modifier
      .size(44.dp)
      .semantics {
        contentDescription = "More colours"
        role = Role.Button
        onClick(label = "Open the colour wheel") {
          onChoose()
          true
        }
      }
      .drawBehind {
        val c = Offset(size.width / 2f, size.height / 2f)
        val arm = 7.dp.toPx()
        drawCircle(PenLabColors.hairline, 16.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
        drawLine(PenLabColors.icon, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 2.dp.toPx(), StrokeCap.Round)
        drawLine(PenLabColors.icon, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 2.dp.toPx(), StrokeCap.Round)
      },
  )
}

/** A pen: its stroke drawn on a paper-coloured well in the colour the colour ring points at. */
@Composable
private fun PenItem(
  pick: PenPick, index: Int, pos: () -> Float, ink: () -> Color, paper: Color, edge: Color,
  description: String, isSelected: Boolean, onChoose: () -> Unit,
) {
  Box(
    Modifier
      .size(60.dp, 44.dp)
      .ringItem(description, isSelected, onChoose = onChoose)
      .drawBehind {
        val well = Rect(0f, 2.dp.toPx(), size.width, size.height - 2.dp.toPx())
        drawWell(well, paper, edge, PenRingMath.inLane(index, pos()))
        drawPenPicture(pick, ink(), Rect(well.left + 4.dp.toPx(), well.top, well.right - 4.dp.toPx(), well.bottom), 2.4.dp.toPx())
      },
  )
}

/** A line pattern: a real dashed line on a paper-coloured well. */
@Composable
private fun LineItem(
  type: LineType, index: Int, pos: () -> Float, ink: () -> Color, paper: Color, edge: Color,
  description: String, isSelected: Boolean, isEnabled: Boolean, onChoose: () -> Unit,
) {
  Box(
    Modifier
      .size(60.dp, 44.dp)
      .ringItem(description, isSelected, isEnabled, onChoose)
      .drawBehind {
        val well = Rect(0f, 4.dp.toPx(), size.width, size.height - 4.dp.toPx())
        drawWell(well, paper, edge, PenRingMath.inLane(index, pos()))
        val d = LINE_PREVIEW_STROKE_DP.dp.toPx()
        val y = size.height / 2f
        val inset = 6.dp.toPx()
        val cap = if (type.pattern == null) StrokeCap.Round else StrokeCap.Butt
        drawLine(ink(), Offset(well.left + inset, y), Offset(well.right - inset, y), d, cap, previewDashEffect(type, well.width - inset * 2f, d))
      },
  )
}

// ---- Drawing helpers ----

/** The emphasis behind a round item that is in the lane: a tinted plate and the accent ring. */
private fun DrawScope.laneChrome(inLane: Boolean, centre: Offset, radius: Float, plate: Boolean = true) {
  if (!inLane) return
  if (plate) drawCircle(PenLabColors.optionSelected, radius, centre)
  drawCircle(PenLabColors.accent, radius, centre, style = Stroke(2.dp.toPx()))
}

/** A paper-coloured rounded well for a stroke picture; the accent border marks the item in the lane. */
private fun DrawScope.drawWell(well: Rect, paper: Color, edge: Color, inLane: Boolean) {
  val corner = CornerRadius(12.dp.toPx())
  drawRoundRect(paper, well.topLeft, well.size, corner)
  drawRoundRect(edge, well.topLeft, well.size, corner, style = Stroke(0.5.dp.toPx()))
  if (inLane) drawRoundRect(PenLabColors.accent, well.topLeft, well.size, corner, style = Stroke(2.dp.toPx()))
}

/** A highlighter's band is this many times a pen's base width. */
private const val HIGHLIGHT_BAND = 3.6f

/**
 * The picture of a pen inside [area]: a wavy stroke, drawn the way the pen behaves: an even line
 * for the ballpoint, one that swells in the middle for the pressure pen, thick and thin with the
 * direction of travel for the fountain pen, and a wide see-through band for the highlighter.
 * [base] is the ballpoint's width in pixels.
 */
private fun DrawScope.drawPenPicture(pick: PenPick, color: Color, area: Rect, base: Float) {
  if (pick == PenPick.HIGHLIGHTER) {
    val path =
      Path().apply {
        moveTo(area.left, area.center.y + area.height * 0.1f)
        cubicTo(area.left + area.width * 0.3f, area.center.y - area.height * 0.2f, area.left + area.width * 0.6f, area.center.y + area.height * 0.25f, area.right, area.center.y - area.height * 0.1f)
      }
    drawPath(path, color.copy(alpha = 0.45f), style = Stroke(base * HIGHLIGHT_BAND, cap = StrokeCap.Butt))
    return
  }
  val steps = 28
  var previous = Offset(area.left, area.center.y)
  for (i in 1..steps) {
    val t = i / steps.toFloat()
    val point = Offset(area.left + t * area.width, area.center.y - sin(t * 2f * PI.toFloat()) * area.height * 0.28f)
    val width =
      when (pick) {
        PenPick.BALLPOINT -> base
        PenPick.PRESSURE -> base * (0.42f + 1.25f * sin(t * PI.toFloat()))
        PenPick.FOUNTAIN -> base * (0.35f + 1.55f * abs(sin(atan2(point.y - previous.y, point.x - previous.x) + PI.toFloat() / 4f)))
        PenPick.HIGHLIGHTER -> base
      }
    drawLine(color, previous, point, strokeWidth = width, cap = StrokeCap.Round)
    previous = point
  }
}

/**
 * A wavy sample line with the dashes of [type], of constant width: how a patterned line looks in
 * the hub. The stroke is capped at 3 dp for patterns: dashes are laid out in stroke widths, and a
 * 10 dp pen would leave no room for a long dash and two dots in a 54 dp sample (the size lane
 * already shows the real width).
 */
private fun DrawScope.drawDashedSample(type: LineType, color: Color, area: Rect, width: Float) {
  val stroke = minOf(width, 3.dp.toPx())
  // The curve is a little longer than the box it fits in.
  val length = area.width * 1.15f
  val path =
    Path().apply {
      moveTo(area.left, area.bottom - area.height * 0.2f)
      cubicTo(area.left + area.width * 0.3f, area.top - area.height * 0.2f, area.left + area.width * 0.55f, area.bottom + area.height * 0.2f, area.right, area.top + area.height * 0.15f)
    }
  drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Butt, pathEffect = previewDashEffect(type, length, stroke)))
}
