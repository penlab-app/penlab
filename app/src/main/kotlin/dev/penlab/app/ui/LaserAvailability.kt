package dev.penlab.app.ui

/**
 * When the laser pointer may be used, kept free of Android so the rules can be unit-tested.
 *
 * The laser is a tool for showing something to other people, so it exists only while someone else can see the page
 * live: in Present mode, in Projector view, or while this app's window is being screen-recorded (Android 15+ tells the
 * app, see ScreenRecordingWatch). The rest of the time its toolbar button is hidden.
 */
fun laserAvailable(present: Boolean, projectorActive: Boolean, screenRecording: Boolean): Boolean =
  present || projectorActive || screenRecording

/**
 * Whether the laser is switched on after availability changed: when it stops being available it is off, and it does
 * not come back by itself when it becomes available again. Nothing else changes: the tool underneath (the pen, the
 * eraser...) was never replaced while the laser was on, so "the previous tool comes back" by itself.
 */
fun nextLaserOn(on: Boolean, available: Boolean): Boolean = on && available

/** The result of tapping the laser's button: it switches on only while available, and off whenever it is on. */
fun laserAfterTap(on: Boolean, available: Boolean): Boolean = available && !on

/**
 * [items] with the laser's button added right after the last tool (pens, eraser, select ... ) so it sits next to them,
 * or at the end if there is no tool cell. Unchanged when the laser is not [available].
 */
fun withLaserCell(items: List<DockItem>, available: Boolean): List<DockItem> {
  if (!available || items.any { it is DockItem.Laser }) return items
  val at = items.indexOfLast { it is DockItem.Tool } + 1
  return items.toMutableList().apply { add(if (at > 0) at else size, DockItem.Laser) }
}

/** What Android's `SCREEN_RECORDING_STATE_*` value means (1 = visible in a recording, 0 = not). Pure for the tests. */
fun isScreenRecordingState(state: Int): Boolean = state == 1
