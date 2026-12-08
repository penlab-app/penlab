package dev.penlab.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import dev.penlab.app.ink.InkTool
import dev.penlab.app.ink.InkTools
import dev.penlab.app.ink.PenStyle
import kotlin.math.roundToInt

/**
 * Tool demos on hover: hold the S Pen over a toolbar tool for a moment (or press a tool with a
 * finger and hold) and a small card beside it shows a looping clip of the tool at work, its name
 * and one line on what it does. Like the tool tips with videos in desktop editors.
 *
 * This file is the logic (what each tool shows, which cell the pen is over, when the card opens
 * and closes); `ToolDemoCard.kt` draws the card and `ClipPlayer.kt` plays the clip. None of it
 * runs while the pen writes: it only reacts to hover and finger events over toolbar cells, and
 * with the setting off it costs one boolean check per event.
 */
data class ToolDemo(
  val title: String,
  val line: String,
  /** Clip names under `assets/demos/` (`<name>.mp4`, poster `<name>.webp`), played in turn; empty = text only. */
  val clips: List<String> = emptyList(),
)

object ToolDemos {
  /** The card for a toolbar cell, or null for cells that need none (undo, redo, More, paper, layers...). */
  fun forItem(item: DockItem, tools: List<InkTool>): ToolDemo? =
    when (item) {
      is DockItem.Tool -> tools.getOrNull(item.index)?.let(::forTool)
      DockItem.Instruments -> ToolDemo("Ruler and shapes", "Lines along the ruler come out straight. Hold the pen still at the end of a stroke to snap it to a shape.", listOf("ruler", "shapes"))
      DockItem.Laser -> ToolDemo("Laser pointer", "Points without writing. The trail fades behind the tip and is never saved.", listOf("laser"))
      else -> null
    }

  fun forTool(tool: InkTool): ToolDemo =
    when (tool.kind) {
      InkTool.Kind.PEN -> {
        val name = InkTools.describe(tool).substringBefore(',')
        val line = when (tool.style) {
          PenStyle.BALLPOINT -> "An even line, however hard you press. Tap again for size and colour."
          PenStyle.PRESSURE -> "Press harder for a thicker line. Tap again for size and colour."
          PenStyle.FOUNTAIN -> "A slanted nib: thick and thin with the direction. Tap again for size and colour."
        }
        ToolDemo(name, line, listOf("pens"))
      }
      InkTool.Kind.HIGHLIGHTER -> ToolDemo("Highlighter", "Marks behind your ink, so the writing stays sharp.", listOf("highlighter"))
      InkTool.Kind.ERASER ->
        if (tool.partialErase) ToolDemo("Eraser", "Erases only the part of a stroke under the tip.", listOf("partial-eraser"))
        else ToolDemo("Eraser", "Removes every stroke it touches. The S Pen button erases too.", listOf("eraser"))
      InkTool.Kind.LASSO -> ToolDemo("Lasso select", "Draw a loop round ink to select it, then drag to move it or pull a corner to resize.", listOf("lasso"))
      InkTool.Kind.FILL -> ToolDemo("Fill", "Tap inside a closed shape to fill it.")
      InkTool.Kind.TEXT -> ToolDemo("Text box", "Tap the page to place a box, then type.")
    }

  /** How long the pen must hover over a tool before its card opens. */
  const val HOVER_DELAY_MS = 600L

  /** How long a finger must hold a tool. */
  const val LONG_PRESS_MS = 500L

  /** The pen may cross a gap between cells (a divider) this fast without the card closing. */
  const val HIDE_GRACE_MS = 150L
}

/**
 * The toolbar cell under ([x], [y]) (root coordinates), nearest centre within [reachPx], or null.
 * Pure, so the hit test is unit-tested; called per hover event, so it stays a plain loop.
 */
internal fun hoveredCell(x: Float, y: Float, centres: Map<Int, Offset>, reachPx: Float): Int? {
  var best: Int? = null
  var bestD = reachPx * reachPx
  for ((key, c) in centres) {
    val dx = c.x - x
    val dy = c.y - y
    val d = dx * dx + dy * dy
    if (d <= bestD) {
      bestD = d
      best = key
    }
  }
  return best
}

/** Runs [block] after [delayMs] on the UI thread; returns a cancel. A fake in tests. */
fun interface DemoClock {
  fun schedule(delayMs: Long, block: () -> Unit): () -> Unit
}

/**
 * When the card shows. Fed by the activity's event hooks (hover and touch, in window
 * coordinates), read by the card only ([shownKey]). Writes Compose state only when the card
 * opens, moves to another tool or closes, never per hover sample.
 *
 * - Pen: hover a tool for [ToolDemos.HOVER_DELAY_MS] and its card opens; while it is open,
 *   hovering another tool switches at once; leaving the tools or lifting the pen away closes it;
 *   any touch closes it.
 * - Finger: hold a tool for [ToolDemos.LONG_PRESS_MS]; while still holding, sliding along the
 *   toolbar shows each tool's card; lifting closes it and does not pick the tool ([fingerUp]).
 * - Never while the pen writes, the toolbar is dragged or a panel is open ([blocked]).
 */
@Stable
class ToolDemoState(private val clock: DemoClock) {
  /** The "Tool demos on hover" setting. */
  var enabled = true
    set(value) {
      field = value
      if (!value) dismiss()
    }

  /** The cell whose card is showing, or null. */
  var shownKey by mutableStateOf<Int?>(null)
    private set

  /** True while the card must not open (pen writing, toolbar dragged, a panel open). */
  var blocked: () -> Boolean = { false }

  /** The card for a cell key, or null when that cell has none. Set by the notebook screen. */
  var demoFor: (Int) -> ToolDemo? = { null }

  private var hoverKey: Int? = null
  private var pressKey: Int? = null
  private var pressShown = false
  private var cancelOpen: (() -> Unit)? = null
  private var cancelHide: (() -> Unit)? = null

  private fun usable(key: Int?): Int? = key?.takeIf { enabled && demoFor(it) != null && !blocked() }

  /** The pen hovers over cell [key] (null: over no cell). Cheap when nothing changes. */
  fun hover(key: Int?) {
    if (key == hoverKey) return
    hoverKey = key
    if (pressKey != null) return // a finger is holding a tool: the finger leads
    val k = usable(key)
    if (k == null) {
      stopOpening()
      if (shownKey != null && cancelHide == null) cancelHide = clock.schedule(ToolDemos.HIDE_GRACE_MS) { cancelHide = null; shownKey = null }
      return
    }
    stopHiding()
    if (shownKey != null) {
      shownKey = k // the card is up: it follows the pen from tool to tool
      return
    }
    stopOpening()
    cancelOpen = clock.schedule(ToolDemos.HOVER_DELAY_MS) {
      cancelOpen = null
      if (hoverKey == k && usable(k) != null) shownKey = k
    }
  }

  /** The pen left hover range (or is about to touch down). */
  fun penLeft() {
    hoverKey = null
    if (pressKey == null) dismiss()
  }

  /** A finger landed on cell [key] (or elsewhere: null). */
  fun fingerDown(key: Int?) {
    dismiss()
    val k = usable(key) ?: return
    pressKey = k
    cancelOpen = clock.schedule(ToolDemos.LONG_PRESS_MS) {
      cancelOpen = null
      if (pressKey == k && usable(k) != null) {
        pressShown = true
        shownKey = k
      }
    }
  }

  /** The holding finger is now over cell [key]; [beyondSlop] once it moved further than a tap allows. */
  fun fingerMoved(key: Int?, beyondSlop: Boolean) {
    if (pressKey == null) return
    if (pressShown) {
      usable(key)?.let { shownKey = it } // slide to browse
    } else if (beyondSlop) {
      stopOpening() // a drag, not a long press
      pressKey = null
    }
  }

  /** The finger lifted. True when it ended a long press that showed a card: the caller turns the lift into a cancel, so the tool is not picked. */
  fun fingerUp(): Boolean {
    val swallow = pressShown
    dismiss()
    return swallow
  }

  /** Closes the card and forgets any pending open (pen down, a second finger, the setting turned off). */
  fun dismiss() {
    stopOpening()
    stopHiding()
    pressKey = null
    pressShown = false
    hoverKey = null
    if (shownKey != null) shownKey = null
  }

  /** True while a finger holds a tool (a long press is being timed or its card shows). */
  val fingerHolding: Boolean get() = pressKey != null

  private fun stopOpening() {
    cancelOpen?.invoke()
    cancelOpen = null
  }

  private fun stopHiding() {
    cancelHide?.invoke()
    cancelHide = null
  }
}

/**
 * Where the card goes: where the tool's options panel would open for rails and bars; from a
 * corner wheel (which stays open while the pen browses it) diagonally towards the middle of the
 * screen from the hovered cell. Always inside the screen. Pure, unit-tested.
 */
internal fun toolDemoCardPosition(
  cardW: Int,
  cardH: Int,
  side: DockSide,
  cell: Offset,
  bar: androidx.compose.ui.geometry.Rect,
  screenWidth: Int,
  screenHeight: Int,
  marginPx: Int,
  gapPx: Int,
  reachPx: Float,
): Pair<Int, Int> {
  if (side.isCorner) {
    val right = cell.x < screenWidth / 2f
    val down = cell.y < screenHeight / 2f
    val x = if (right) cell.x + reachPx + gapPx else cell.x - reachPx - gapPx - cardW
    val y = if (down) cell.y + reachPx + gapPx else cell.y - reachPx - gapPx - cardH
    return x.roundToInt().coerceIn(marginPx, maxOf(marginPx, screenWidth - cardW - marginPx)) to
      y.roundToInt().coerceIn(marginPx, maxOf(marginPx, screenHeight - cardH - marginPx))
  }
  val plan = computePanelBesidePlan(
    side = side, fromTopBar = false, anchorY = cell.y,
    barLeft = bar.left, barTop = bar.top, barRight = bar.right, barBottom = bar.bottom, barEmpty = bar.isEmpty,
    screenWidth = screenWidth, screenHeight = screenHeight, marginPx = marginPx, gapPx = gapPx, topBarGapPx = 0,
  )
  return computePanelBesidePosition(
    panelW = cardW, panelH = cardH, side = side, fromTopBar = false, anchorX = cell.x, anchorY = cell.y,
    gripCenterX = cell.x, gripCenterY = cell.y,
    barLeft = bar.left, barTop = bar.top, barRight = bar.right, barBottom = bar.bottom, barEmpty = bar.isEmpty,
    screenWidth = screenWidth, screenHeight = screenHeight, marginPx = marginPx, gapPx = gapPx, reachPx = reachPx,
    topBarGapPx = 0f, openBelow = plan.openBelow,
  )
}
