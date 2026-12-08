package dev.penlab.app.demo

import android.content.Intent
import androidx.activity.ComponentActivity
import dev.penlab.app.ink.InkCanvasView

/**
 * Release builds: no demo player. The debug twin in src/debug replays scripted stylus strokes for
 * recording the tool demo clips; nothing of it (scripts, player, broadcast receiver) exists here.
 */
object DemoHooks {
  const val AVAILABLE = false

  @Suppress("UNUSED_PARAMETER")
  fun opensDemoCanvas(intent: Intent): Boolean = false

  @Suppress("UNUSED_PARAMETER")
  fun attach(activity: ComponentActivity, canvas: () -> InkCanvasView?) = Unit
}
