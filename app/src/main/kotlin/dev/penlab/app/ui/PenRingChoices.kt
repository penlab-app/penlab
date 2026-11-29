package dev.penlab.app.ui

import dev.penlab.app.ink.InkTool
import dev.penlab.app.ink.InkTools
import dev.penlab.app.ink.LineType
import dev.penlab.app.ink.NamedColor
import dev.penlab.app.ink.PenStyle

/**
 * One entry of the pen ring. The three nibs are pen styles; the highlighter is its own tool in the
 * toolbar (see [InkTool.Kind]), so picking it switches tools rather than restyling one.
 */
internal enum class PenPick(val label: String, val style: PenStyle?) {
  BALLPOINT("Ballpoint", PenStyle.BALLPOINT),
  PRESSURE("Pressure", PenStyle.PRESSURE),
  FOUNTAIN("Fountain", PenStyle.FOUNTAIN),
  HIGHLIGHTER("Highlighter", null),
}

/** A value picked on one of the rings. */
internal sealed interface RingChoice {
  data class Size(val sizeDp: Float) : RingChoice

  data class Colour(val paperColor: Int) : RingChoice

  data class Pen(val pick: PenPick) : RingChoice

  data class Line(val type: LineType) : RingChoice
}

/** What to do to the toolbar for a [RingChoice]: replace the tool in slot [index] and make that slot the selected one. */
internal data class ToolEdit(val index: Int, val tool: InkTool)

/**
 * What the pen rings offer for a tool, and how a pick maps onto the toolbar's tools. Pure, so the
 * rules are unit-tested on the JVM (PenRingChoicesTest); the composable and `MainActivity` only
 * feed it facts and apply the result.
 *
 * The mapping, kept deliberately close to what the rectangular options panel does:
 *  - size, colour and line pattern edit the tool that is open (the highlighter has no line
 *    pattern, so that ring is dimmed for it and a pick is refused);
 *  - a nib (Ballpoint, Pressure, Fountain) on a pen restyles that pen;
 *  - the Highlighter entry selects the toolbar's highlighter tool as it is. The size and colour
 *    rings then show the highlighter's widths and translucent palette because the open tool is now
 *    the highlighter;
 *  - a nib picked while the highlighter is the open tool goes back to the pen tool used last
 *    ([penTarget]) and restyles that one. It does not hunt for some other pen that already has the
 *    nib, so the pen's own colour and size come back and the pick is predictable.
 */
internal object PenRingChoices {
  /** Pen stroke widths (dp) the size ring offers besides the user's favourites; inside [InkTools.sizeRange]. */
  private val penLadder = listOf(0.8f, 1.1f, 1.4f, 1.8f, 2.2f, 2.8f, 3.6f, 4.6f, 6f)

  /** Highlighter widths (dp), inside [InkTools.sizeRange] too. */
  private val highlighterLadder = listOf(6f, 8f, 10f, 14f, 20f, 28f, 36f)

  /** Two sizes closer than this (dp) count as the same item. */
  private const val SAME_SIZE = 0.05f

  /** Recent custom colours shown after the palette. */
  private const val MAX_RECENT = 6

  /** True for the tools the rings are for. The eraser, text and fill keep the rectangular panel. */
  fun supports(tool: InkTool?): Boolean = tool != null && (tool.kind == InkTool.Kind.PEN || tool.kind == InkTool.Kind.HIGHLIGHTER)

  /** The line pattern applies to pens only. */
  fun lineEnabled(tool: InkTool): Boolean = tool.kind == InkTool.Kind.PEN

  /**
   * Sizes (dp, smallest first): the user's [favourites], a fixed ladder spread across the kind's
   * range so the ring is never three items long, and the [current] size if it is none of those (a
   * slider value), so what is in use always has a place. Built once when the rings open and kept
   * fixed while they are open, so a pick never reorders the ring under the finger.
   */
  fun sizes(kind: InkTool.Kind, favourites: List<Float>, current: Float): List<Float> {
    val range = InkTools.sizeRange(kind)
    val ladder = if (kind == InkTool.Kind.HIGHLIGHTER) highlighterLadder else penLadder
    val all = (favourites + ladder + current).filter { it in range || it == current }.sorted()
    val out = ArrayList<Float>()
    for (s in all) if (out.isEmpty() || s - out.last() >= SAME_SIZE) out.add(s)
    // A favourite or the current size wins over the ladder step it merged with.
    for (keep in favourites + current) {
      val i = PenRingMath.nearestIndex(out, keep)
      if (kotlin.math.abs(out[i] - keep) < SAME_SIZE) out[i] = keep
    }
    return out
  }

  /**
   * Colours: the tool's palette, then recent custom colours from the colour wheel (pens only: the
   * highlighter's palette is translucent), then the current colour if it is none of those. The
   * "More colours" action is not a colour and is added by the menu after these.
   */
  fun colours(kind: InkTool.Kind, recents: List<Int>, current: Int): List<NamedColor> {
    val palette = InkTools.colorsFor(kind)
    val out = ArrayList(palette)
    if (kind == InkTool.Kind.PEN) {
      for (c in recents.take(MAX_RECENT)) if (out.none { it.paperColor == c }) out.add(NamedColor("Recent colour", c))
    }
    if (out.none { it.paperColor == current }) out.add(NamedColor("Custom colour", current))
    return out
  }

  /** The pen ring: the three nibs, then the highlighter when the toolbar has one. */
  fun pens(hasHighlighter: Boolean): List<PenPick> =
    if (hasHighlighter) PenPick.entries else PenPick.entries.filter { it != PenPick.HIGHLIGHTER }

  /** Which pen-ring entry is in use. */
  fun penPickOf(tool: InkTool): PenPick =
    if (tool.kind == InkTool.Kind.HIGHLIGHTER) PenPick.HIGHLIGHTER
    else PenPick.entries.first { it.style == tool.style }

  /** The line patterns offered, in the panel's order. */
  val lines: List<LineType> = LineType.entries

  /**
   * The pen tool a nib pick returns to: [lastPen] if it is still a pen slot, else the first pen
   * slot, or null when there are no pens at all.
   */
  fun penTarget(tools: List<InkTool>, lastPen: Int): Int? =
    lastPen.takeIf { tools.getOrNull(it)?.kind == InkTool.Kind.PEN } ?: tools.indexOfFirst { it.kind == InkTool.Kind.PEN }.takeIf { it >= 0 }

  /**
   * What to do for [choice] while slot [current] is the open tool; null when nothing changes (the
   * highlighter picked while it is open, a line pattern on the highlighter, no highlighter or pen
   * slot to go to). [lastPen] is the pen slot used before the highlighter.
   */
  fun resolve(tools: List<InkTool>, current: Int, lastPen: Int, choice: RingChoice): ToolEdit? {
    val tool = tools.getOrNull(current) ?: return null
    return when (choice) {
      is RingChoice.Size -> ToolEdit(current, tool.copy(sizeDp = Math.round(choice.sizeDp * 10f) / 10f))
      is RingChoice.Colour -> ToolEdit(current, tool.copy(paperColor = choice.paperColor))
      is RingChoice.Line -> if (lineEnabled(tool)) ToolEdit(current, tool.copy(line = choice.type)) else null
      is RingChoice.Pen -> {
        val style = choice.pick.style
        when {
          style == null -> {
            val h = tools.indexOfFirst { it.kind == InkTool.Kind.HIGHLIGHTER }
            if (h < 0 || h == current) null else ToolEdit(h, tools[h])
          }
          tool.kind == InkTool.Kind.PEN -> if (tool.style == style) null else ToolEdit(current, tool.copy(style = style))
          else -> penTarget(tools, lastPen)?.let { ToolEdit(it, tools[it].copy(style = style)) }
        }
      }
    }
  }

  // ---- Descriptions for screen readers ----

  fun describeSize(kind: InkTool.Kind, sizeDp: Float, mmPerDp: Float): String = "Size " + formatToolSizeMm(kind, sizeDp, mmPerDp)

  fun describeColour(color: NamedColor): String = if (color.name.endsWith("colour")) color.name else "Colour " + color.name

  fun describePen(pick: PenPick): String = "Pen " + pick.label

  fun describeLine(type: LineType): String = "Line " + type.label
}
