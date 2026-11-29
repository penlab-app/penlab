package dev.penlab.app.ui

import dev.penlab.app.ink.InkTool

/**
 * What letting go does at the end of a press-and-slide on the corner wheel, and how long a pause
 * on a tool counts as "open its options too". Pure, so the rules are unit-tested on the JVM
 * (WheelGestureTest) and the gesture handler in ToolDock only has to feed it facts.
 *
 * Why it exists: a tool is picked by sliding from the hub to it. Reaching that tool's options
 * (size, colour...) used to need a second full slide, hub to tool again, because options open on
 * the second pick of an already-selected tool. A pause on the tool at the end of the slide now
 * does both in one gesture. Tapping works the same way without any slide: tap the hub (the ring
 * stays open), tap a tool to select it, tap the selected tool again for its options.
 */
internal object WheelGesture {
  /**
   * How long the finger rests on one tool, during a slide, before letting go also opens that tool's
   * options. Long enough that steering onto a tool (which slows down but rarely stops) never
   * reaches it, short enough to feel like a deliberate pause.
   */
  const val DWELL_MS = 400L

  /** What a release does to the toolbar's callback (`onItem`). */
  enum class Release {
    /** Nothing was pointed at. */
    NONE,

    /** The tool or action is passed to `onItem` once (an already-selected tool then opens its options). */
    PICK,

    /** A tool that was not selected: `onItem` runs twice, first to select it, then to open its options. */
    PICK_THEN_OPTIONS,
  }

  /** True for a tool that has an options panel (the lasso has none). */
  fun hasOptions(tool: InkTool?): Boolean = tool != null && !tool.isLasso

  /**
   * The outcome of letting go over [target] (null: nothing pointed at). [selectedIndex] is the tool
   * in use now, [dwelled] whether the finger rested on [target] for [DWELL_MS], [targetHasOptions]
   * whether [target] is a tool with an options panel ([hasOptions]).
   */
  fun release(target: DockItem?, selectedIndex: Int, targetHasOptions: Boolean, dwelled: Boolean): Release = when {
    target == null -> Release.NONE
    dwelled && target is DockItem.Tool && target.index != selectedIndex && targetHasOptions -> Release.PICK_THEN_OPTIONS
    else -> Release.PICK
  }

  /**
   * True if letting go over [target] right now would end with its options open: a dwell on a tool
   * (see [release]), or the tool that is already selected. The wheel draws a cue on that cell so the
   * outcome is known before the finger lifts.
   */
  fun opensOptions(target: DockItem?, selectedIndex: Int, targetHasOptions: Boolean, dwelled: Boolean): Boolean {
    if (target !is DockItem.Tool || !targetHasOptions) return false
    return target.index == selectedIndex || release(target, selectedIndex, targetHasOptions, dwelled) == Release.PICK_THEN_OPTIONS
  }

  /** Undo and redo keep the wheel open for another go; every other pick closes it. */
  fun closesWheel(picked: DockItem): Boolean = picked != DockItem.Undo && picked != DockItem.Redo

  /**
   * Times how long the pointed-at cell stays the same. Feed it the cell (by key) on every frame
   * of the slide; [dwelled] turns true once one cell has been pointed at for [DWELL_MS] and drops
   * as soon as the finger points at another cell or at nothing.
   */
  class Dwell(private val dwellMs: Long = DWELL_MS) {
    private var key: Int? = null
    private var since = 0L

    /** Updates with what is pointed at ([target] key or null) at [nowMs]; returns [dwelled]. */
    fun update(target: Int?, nowMs: Long): Boolean {
      if (target != key) {
        key = target
        since = nowMs
      }
      return dwelled(nowMs)
    }

    /** True if a cell has been pointed at without a break for [dwellMs] by [nowMs]. */
    fun dwelled(nowMs: Long): Boolean = key != null && nowMs - since >= dwellMs
  }
}
