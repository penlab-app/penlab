package dev.penlab.app.qa

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.PixelCopy
import androidx.test.platform.app.InstrumentationRegistry
import dev.penlab.app.notes.LibraryLocation
import dev.penlab.app.plugins.external.PluginScanner
import dev.penlab.app.ui.FIRST_LAUNCH_DONE_KEY
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.fail

/**
 * The QA suite's shared ground: where evidence goes, the isolation guard, preferences seeded before the app starts,
 * and small helpers to run code on the main thread and wait for asynchronous work (saves, imports, Ink's hand-off).
 *
 * Everything here acts only on the app under test, `dev.penlab.app.qa`, and only on its private storage.
 */
object Qa {
  val instrumentation get() = InstrumentationRegistry.getInstrumentation()
  val context: Context get() = instrumentation.targetContext
  val args get() = InstrumentationRegistry.getArguments()

  /**
   * Evidence (screenshots, results.tsv, perf.json): the copy's own external files folder, which `tools/qa.sh` pulls with
   * `adb pull` and which Android deletes with the copy.
   */
  val outDir: File by lazy { File(context.getExternalFilesDir(null), "qa").apply { mkdirs() } }

  private var prepared = false

  /**
   * Timeouts are multiplied by this (instrument argument qaSlow, default 1). tools/qa.sh passes 4 on an emulator, which
   * draws in software and is several times slower; it only stretches how long a wait may take, never a timer under test.
   */
  val slowFactor: Long by lazy { args.getString("qaSlow", "1").toLongOrNull()?.coerceIn(1, 20) ?: 1 }

  /**
   * Once per process, before the first activity starts: prove the library is the copy's private folder (abort the whole
   * run otherwise), empty it for a known start, and seed the preferences that would otherwise show first-run sheets or
   * switch on the real plugin apps.
   */
  @Synchronized
  fun prepare() {
    if (prepared) return
    val problems = isolationProblems()
    if (problems.isNotEmpty()) {
      // Not a test failure: nothing may run. The runner already refuses a wrong package; this catches a granted
      // "All files access" (the library would then be Documents/PenLab.qa, shared storage) or a changed LibraryLocation.
      throw IllegalStateException("QA isolation check failed, nothing was run:\n" + problems.joinToString("\n"))
    }
    writeIsolationEvidence()
    if (args.getString("qaWipe", "1") != "0") wipeOwnLibrary()
    seedPreferences()
    prepared = true
  }

  /** Everything that would make this run touch anything but the copy's private data. Empty = isolated. */
  fun isolationProblems(): List<String> {
    val problems = ArrayList<String>()
    if (context.packageName != QaRunner.QA_PACKAGE) problems += "package is ${context.packageName}, not ${QaRunner.QA_PACKAGE}"
    if (Environment.isExternalStorageManager()) problems += "the copy has All files access: its library would be on shared storage"
    val location = LibraryLocation.forApp(context)
    val root = location.root.canonicalFile
    val privateDir = context.filesDir.canonicalFile
    if (location.isShared) problems += "LibraryLocation says shared storage"
    if (!root.path.startsWith(privateDir.path + File.separator)) problems += "library root $root is outside the private folder $privateDir"
    if (LibraryLocation.sharedFolderName(context.packageName) == "PenLab") problems += "the shared folder name would be the real app's"
    return problems
  }

  private fun writeIsolationEvidence() {
    if (File(outDir, "isolation.txt").exists()) return // the force-stop runs start new processes: keep the first record
    val location = LibraryLocation.forApp(context)
    File(outDir, "isolation.txt").writeText(
      buildString {
        appendLine("package=${context.packageName}")
        appendLine("libraryRoot=${location.root.canonicalPath}")
        appendLine("privateFilesDir=${context.filesDir.canonicalPath}")
        appendLine("isShared=${location.isShared}")
        appendLine("allFilesAccess=${Environment.isExternalStorageManager()}")
        appendLine("sharedFolderNameIfGranted=Documents/${LibraryLocation.sharedFolderName(context.packageName)}")
      },
    )
  }

  /** Empties the copy's own library. Only ever called after [isolationProblems] came back empty. */
  private fun wipeOwnLibrary() {
    val root = LibraryLocation.forApp(context).root.canonicalFile
    check(root.path.startsWith(context.filesDir.canonicalPath + File.separator)) { "refusing to wipe $root" }
    root.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun seedPreferences() {
    context.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putBoolean(FIRST_LAUNCH_DONE_KEY, true).commit()
    // A pen has been seen and fingers do not draw: the suite's finger gestures pan, zoom and tap, as on a real tablet.
    context.getSharedPreferences("view", Context.MODE_PRIVATE).edit()
      .putBoolean("stylus_seen", true) // keys as in docs/develop/storage.md (ViewSettings keeps them private)
      .putBoolean("finger_draw", false)
      .commit()
    // The copy can see the real plugin apps. Switch every one of them off before the app first scans, so the copy
    // never binds to or calls them. (A build signed with the PenLab key would otherwise trust and enable them.)
    val plugins = context.getSharedPreferences("plugins", Context.MODE_PRIVATE).edit()
    scannedPluginPackages().forEach { plugins.putBoolean("enabled.$it", false) }
    plugins.commit()
  }

  /** The plugin apps installed on the device, read-only from the package manager (what the app's own scan sees). */
  fun scannedPluginPackages(): List<String> = PluginScanner(context).scan().map { it.packageName }.distinct()

  // ---- Main thread and waiting -----------------------------------------------------------

  fun <T> onMain(block: () -> T): T {
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return block() // already there (nested use)
    var result: Result<T>? = null
    instrumentation.runOnMainSync { result = runCatching(block) }
    return result!!.getOrThrow()
  }

  /**
   * The Compose test rule of the running test. Under a Compose test rule the app's composition does not recompose on
   * its own: the test's frame clock moves only when the test synchronises. Every wait and sleep here pumps it, so the
   * screens keep up with state changed from outside Compose (opening a notebook, a canvas callback).
   */
  @Volatile var compose: androidx.compose.ui.test.junit4.ComposeTestRule? = null

  /** Lets Compose catch up: one frame of the test clock (recompose, layout, draw). Call from the test thread. */
  fun pump() {
    val rule = compose ?: return
    runCatching { rule.mainClock.advanceTimeByFrame() }
  }

  /** Polls [condition] on the main thread until it holds, or fails the test after [timeoutMs] saying what it waited for. */
  fun waitUntil(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
    val end = SystemClock.uptimeMillis() + timeoutMs * slowFactor
    while (true) {
      pump()
      if (onMain(condition)) return
      if (SystemClock.uptimeMillis() > end) fail("Timed out after ${timeoutMs * slowFactor} ms waiting for: $what")
      SystemClock.sleep(16)
    }
  }

  /** Waits [ms] of real time while Compose keeps drawing frames. */
  fun sleep(ms: Long) {
    val end = SystemClock.uptimeMillis() + ms
    while (SystemClock.uptimeMillis() < end) {
      pump()
      SystemClock.sleep(minOf(16L, maxOf(1L, end - SystemClock.uptimeMillis())))
    }
  }

  // ---- Screenshots -------------------------------------------------------------------------

  private val copyThread by lazy { HandlerThread("qa-pixelcopy").apply { start() } }

  /**
   * Saves what the activity's own window shows (PixelCopy of that window only: no other app, no status bar content)
   * as `<outDir>/shots/<name>.png`, scaled to at most 1280 px wide. Returns the full-size bitmap, or null.
   */
  fun shot(activity: Activity, name: String): Bitmap? {
    pump(); pump()
    val bitmap = windowBitmap(activity) ?: return null
    save(bitmap, name)
    return bitmap
  }

  fun windowBitmap(activity: Activity): Bitmap? {
    val view = activity.window.decorView
    val (w, h) = onMain { view.width to view.height }
    if (w <= 0 || h <= 0) return null
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val latch = CountDownLatch(1)
    var ok = false
    PixelCopy.request(activity.window, bitmap, { result -> ok = result == PixelCopy.SUCCESS; latch.countDown() }, Handler(copyThread.looper))
    latch.await(3, TimeUnit.SECONDS)
    return if (ok) bitmap else null
  }

  fun save(bitmap: Bitmap, name: String) {
    val dir = File(outDir, "shots").apply { mkdirs() }
    val scale = (1280f / bitmap.width).coerceAtMost(1f)
    val out = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
    File(dir, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Appends a line to `<outDir>/notes.txt`: observations a human should read (not failures). */
  @Synchronized
  fun note(area: String, text: String) {
    File(outDir, "notes.txt").appendText("[$area] $text\n")
  }
}
