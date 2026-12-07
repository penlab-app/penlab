package dev.penlab.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.function.Consumer

/**
 * True while this app's window is being screen-recorded (Android 15+). It uses Android's own report
 * (`WindowManager.addScreenRecordingCallback`, normal permission `DETECT_SCREEN_RECORDING`), so it works for any screen
 * recorder, and it is true only for a recording that includes this window. Below Android 15 there is no such report and
 * this is always false (the laser pointer is then available in Present mode and Projector view only).
 *
 * The callback is registered while the screen is shown and removed when it leaves; between events nothing runs.
 */
@Composable
fun rememberScreenRecording(): Boolean {
  val context = LocalContext.current
  var recording by remember { mutableStateOf(false) }
  DisposableEffect(context) {
    val activity = context.findActivity()
    if (Build.VERSION.SDK_INT < 35 || activity == null) {
      onDispose {}
    } else {
      val watch = ScreenRecordingCallback(activity) { recording = it }
      watch.start()
      onDispose { watch.stop() }
    }
  }
  return recording
}

private fun Context.findActivity(): Activity? {
  var c: Context? = this
  while (c is ContextWrapper) {
    if (c is Activity) return c
    c = c.baseContext
  }
  return null
}

@RequiresApi(35)
private class ScreenRecordingCallback(private val activity: Activity, private val onChange: (Boolean) -> Unit) {
  private val callback = Consumer<Int> { onChange(isScreenRecordingState(it)) }

  fun start() {
    try {
      // The call returns the state right now, so a recording that was already running is noticed at once.
      val now = activity.windowManager.addScreenRecordingCallback(ContextCompat.getMainExecutor(activity), callback)
      onChange(isScreenRecordingState(now))
    } catch (e: SecurityException) {
      android.util.Log.w("ScreenRecording", "DETECT_SCREEN_RECORDING not granted: no laser during screen recording", e)
    }
  }

  fun stop() {
    try {
      activity.windowManager.removeScreenRecordingCallback(callback)
    } catch (_: Exception) {
      // Never registered (permission refused) or already removed.
    }
  }
}
