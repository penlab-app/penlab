package dev.penlab.app.qa

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import dev.penlab.app.ink.LaserCurves
import dev.penlab.app.projector.ProjectorSink
import dev.penlab.app.projector.ProjectorSnapshot
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import java.io.Closeable
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Keeps the newest projector snapshot the canvas publishes (a second sink beside any real projector). */
class RecordingSink(override val targetWidth: Int = 1280, override val targetHeight: Int = 720) : ProjectorSink {
  @Volatile var latest: ProjectorSnapshot? = null
  @Volatile var count = 0

  override fun onSnapshot(s: ProjectorSnapshot) {
    latest = s
    count++
  }
}

/**
 * A pretend projector: a private presentation display whose pixels land in an ImageReader, so the suite sees exactly
 * what the class would see. Created by the test process itself (the app's own uid), visible only to the copy.
 */
class FakeProjector(val width: Int = 1280, val height: Int = 720) : Closeable {
  private val thread = HandlerThread("qa-projector").apply { start() }
  private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
  @Volatile var latest: Bitmap? = null
  @Volatile var frames = 0
  val display: VirtualDisplay

  init {
    reader.setOnImageAvailableListener({ r ->
      if (closed) return@setOnImageAvailableListener
      runCatching { r.acquireLatestImage() }.getOrNull()?.use { image ->
        val plane = image.planes[0]
        val rowPixels = plane.rowStride / plane.pixelStride
        val full = Bitmap.createBitmap(rowPixels, height, Bitmap.Config.ARGB_8888)
        full.copyPixelsFromBuffer(plane.buffer)
        latest = Bitmap.createBitmap(full, 0, 0, width, height)
        frames++
      }
    }, Handler(thread.looper))
    val dm = Qa.context.getSystemService(DisplayManager::class.java)
    display = dm.createVirtualDisplay("PenLab QA projector", width, height, 160, reader.surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)
  }

  /** Waits for the picture to settle (no new frame for [quietMs]) and returns it. */
  fun settled(quietMs: Long = 500, timeoutMs: Long = 5_000): Bitmap {
    val end = android.os.SystemClock.uptimeMillis() + timeoutMs * Qa.slowFactor
    var seen = frames
    var since = android.os.SystemClock.uptimeMillis()
    while (android.os.SystemClock.uptimeMillis() < end) {
      Qa.sleep(50)
      if (frames != seen) { seen = frames; since = android.os.SystemClock.uptimeMillis() }
      else if (latest != null && android.os.SystemClock.uptimeMillis() - since >= quietMs) break
    }
    return checkNotNull(latest) { "the projector never drew a frame" }
  }

  @Volatile private var closed = false

  override fun close() {
    closed = true
    display.release()
    // Close the reader on its own thread, after any frame callback already queued there (else "Image is already closed").
    Handler(thread.looper).post {
      reader.setOnImageAvailableListener(null, null)
      reader.close()
      thread.quitSafely()
    }
  }
}

/** Pixels that differ noticeably between two pictures of the same size. */
fun differingPixels(a: Bitmap, b: Bitmap, tolerance: Int = 24): Int {
  require(a.width == b.width && a.height == b.height)
  val pa = IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
  val pb = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
  var n = 0
  for (i in pa.indices) {
    val x = pa[i]
    val y = pb[i]
    if (abs(Color.red(x) - Color.red(y)) > tolerance || abs(Color.green(x) - Color.green(y)) > tolerance || abs(Color.blue(x) - Color.blue(y)) > tolerance) n++
  }
  return n
}

/** Strongly red pixels (the laser's core and glow). */
fun redPixels(b: Bitmap): Int {
  val p = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
  return p.count { Color.red(it) > 200 && Color.green(it) < 110 && Color.blue(it) < 110 }
}

fun QaApp.enterPresent() {
  click("File options")
  click("Present mode")
  waitUntil("Present mode") { canvas.presenting }
  Qa.sleep(400)
}

fun QaApp.leavePresent() {
  click("Exit present mode")
  waitUntil("leaving Present mode") { !canvas.presenting }
}

/**
 * Present mode: only the page shows (no top bar), writing works, the view before Present comes back on exit.
 * Laser: smooth (one continuous curve per pen-down, checked through the same LaserCurves the painter uses), fades within
 * a second, and is never ink: no stroke, no undo step, nothing saved.
 */
@Area("Present")
class PresentTest : QaTest() {
  @Test
  fun presentShowsOnlyThePageAndRestoresTheView() {
    app.newNotebook("QA present")
    app.selectPen()
    app.at(0.3f, 0.4f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(1)
    onMain { app.canvas.zoomBy(1.3f) }
    Qa.sleep(300)
    val viewBefore = onMain { app.canvas.currentView() }
    assertTrue(app.exists("Back to library"))
    app.enterPresent()
    assertFalse("no top bar in Present mode", app.exists("Back to library"))
    app.shot("present-01-page-only")
    app.at(0.3f, 0.6f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(2, "the pen writes in Present mode")
    app.leavePresent()
    assertTrue("the top bar is back", app.exists("Back to library"))
    val viewAfter = onMain { app.canvas.currentView() }
    viewBefore.zip(viewAfter).forEach { (a, b) -> assertEquals("the view from before Present comes back", a, b, 0.5f) }
  }
}

@Area("Laser")
class LaserTest : QaTest() {
  /** Counts what LaserCurves makes of a trail: runs (each one stroked path chain) and whether pieces join end to start. */
  private class Counter : LaserCurves.Pieces {
    var pieces = 0
    var runs = 0
    var gaps = 0
    private var lastX = Float.NaN
    private var lastY = Float.NaN

    override fun piece(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, alpha: Float) {
      if (pieces > 0 && !lastX.isNaN() && (abs(x0 - lastX) > 0.01f || abs(y0 - lastY) > 0.01f)) gaps++
      pieces++
      lastX = x1
      lastY = y1
    }

    override fun endRun() {
      runs++
      lastX = Float.NaN
      lastY = Float.NaN
    }

    override fun tip(x: Float, y: Float) {}
  }

  @Test
  fun laserIsOneSmoothCurveFadesAndIsNeverSaved() {
    val info = app.newNotebook("QA laser")
    app.selectPen()
    app.at(0.3f, 0.4f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, 300f, 40f)) }
    app.waitStrokes(1)
    app.enterPresent()
    app.click("Show pen tools")
    app.click("Laser pointer")
    waitUntil("the laser to switch on") { app.canvas.laserActive }
    val sink = RecordingSink()
    onMain { app.canvas.addProjectorSink(sink) }
    try {
      val canUndo = onMain { app.canvas.canUndo }
      val s = app.size
      app.pen.stroke(Pen.circle(s.x * 0.5f, s.y * 0.5f, s.y * 0.15f, steps = 40), lift = false)
      val strokeEnd = android.os.SystemClock.uptimeMillis()
      // The live trail, copied at once (samples older than the 800 ms fade are dropped, and a slow device is slow).
      val trail = onMain { app.canvas.laserTrailCopy() }
      waitUntil("the projector snapshot to carry the laser") { sink.latest?.laser != null }
      val shotWhileDown = app.shot("laser-01-trail")
      val counter = Counter()
      val curves = LaserCurves(counter)
      // Drawn as at the moment the pen stopped (the painter draws each frame at its own time; a slow device's wait
      // must not age the samples into the fade).
      trail.draw(strokeEnd, object : dev.penlab.app.ink.LaserTrail.Sink {
        override fun segment(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float) = curves.segment(x0, y0, x1, y1, alpha)
        override fun tip(x: Float, y: Float) = curves.tip(x, y)
      })
      curves.finish()
      app.pen.lift()
      // About 41 samples on a tablet; a slow emulator keeps fewer (samples older than the 800 ms fade are dropped while
      // it is still drawing). What matters: every sample is part of the curve.
      assertTrue("the trail has samples (${trail.size})", trail.size >= 5)
      assertTrue("every sample is part of the curve (${counter.pieces} pieces from ${trail.size} samples)", counter.pieces >= trail.size - 2)
      assertEquals("one pen-down is one continuous curve (runs)", 1, counter.runs)
      assertEquals("no gaps between pieces", 0, counter.gaps)
      if (shotWhileDown != null && redPixels(shotWhileDown) < 30) Qa.note("Laser", "the tablet screenshot showed little red while the laser was down (PixelCopy may miss the overlay)")
      assertEquals("the laser is not ink", 1, app.strokes().size)
      assertEquals("the laser is not an undo step", canUndo, onMain { app.canvas.canUndo })
      Qa.sleep(1_200)
      waitUntil("the trail to fade within about a second") { sink.latest?.laser == null }
    } finally {
      onMain { app.canvas.removeProjectorSink(sink) }
    }
    app.leavePresent()
    onMain { app.qa.save() }
    app.closeNotebook()
    assertEquals("nothing of the laser was saved", 1, onMain { app.qa.store.pageStore(info) }.readStrokesNow()?.size)
  }
}

/**
 * Projector view on a pretend second display: the page only (the selection box and handles never show there), ink
 * appears live, zoom follows, the laser shows and fades, and switching it off works. Skipped with a note if the device
 * does not list the pretend display as a presentation display.
 */
@Area("Projector")
class ProjectorTest : QaTest() {
  @Test
  fun projectorShowsThePageOnly() {
    FakeProjector().use { projector ->
      app.newNotebook("QA projector")
      val listed = runCatching { waitUntil("the pretend projector to be listed", 4_000) { app.qa.projector.available } }.isSuccess
      if (!listed) Qa.note("Projector", "the pretend presentation display was not listed on this device: projector pixels not checked")
      assumeTrue("presentation display available", listed)
      app.click("File options")
      app.click("Projector view")
      waitUntil("Projector view on") { app.qa.projector.active }
      val empty = projector.settled()
      Qa.save(empty, "projector-01-empty")

      app.selectPen()
      app.at(0.3f, 0.45f).let { app.pen.stroke(Pen.squiggle(it.x, it.y, app.size.x * 0.4f, 60f)) }
      app.waitStrokes(1)
      val withInk = projector.settled()
      Qa.save(withInk, "projector-02-ink")
      assertTrue("ink shows on the projector", differingPixels(empty, withInk) > 200)

      // Lasso on the tablet: the box and handles are for the tablet only.
      val box = app.screenBounds(app.strokes().single().bounds)
      app.selectLasso()
      app.pen.stroke(Pen.loopAround(box.left, box.top, box.right, box.bottom, pad = 60f))
      waitUntil("the lasso selection") { app.canvas.selectedStrokes().size == 1 }
      val withSelection = projector.settled()
      app.shot("projector-03-tablet-with-selection")
      Qa.save(withSelection, "projector-03-projector-with-selection")
      val selDiff = differingPixels(withInk, withSelection)
      assertTrue("no selection box or handles on the projector ($selDiff pixels changed)", selDiff < 40)
      onMain { app.canvas.clearSelection() }

      // Projector paper: the projector's own light or dark, while the tablet's page stays as it is.
      val tabletDark = onMain { app.canvas.darkPage }
      fun paperLuma(b: Bitmap) = b.getPixel(b.width / 2, b.height * 3 / 4).let { (Color.red(it) + Color.green(it) + Color.blue(it)) / 3 }
      app.click("File options")
      app.click("Projector paper", substring = true) // Same as tablet -> Light
      val light = projector.settled()
      Qa.save(light, "projector-05-light-paper")
      app.click("Projector paper", substring = true) // Light -> Dark
      val dark = projector.settled()
      Qa.save(dark, "projector-06-dark-paper")
      app.click("Projector paper", substring = true) // Dark -> Same as tablet
      val same = projector.settled()
      app.closePanels()
      assertTrue("light paper on the projector (${paperLuma(light)})", paperLuma(light) > 200)
      assertTrue("dark paper on the projector (${paperLuma(dark)})", paperLuma(dark) < 80)
      assertTrue("Same as tablet puts the first look back", differingPixels(withInk, same) < 40)
      assertEquals("the tablet's own page did not change", tabletDark, onMain { app.canvas.darkPage })

      // Zoom follows.
      onMain { app.canvas.zoomBy(1.5f) }
      val zoomed = projector.settled()
      assertTrue("the projector follows zoom", differingPixels(withInk, zoomed) > 200)
      onMain { app.canvas.zoomBy(1f / 1.5f) }
      val back = projector.settled()

      // The laser is offered while Projector view is on; it shows on the projector and fades.
      app.click("Laser pointer")
      waitUntil("the laser on") { app.canvas.laserActive }
      val s = app.size
      app.pen.stroke(Pen.circle(s.x * 0.5f, s.y * 0.55f, s.y * 0.12f, steps = 40), lift = false)
      // The reddest projector frame in the next second (the pen stays down; a slow device draws the trail late).
      var laserFrame = checkNotNull(projector.latest)
      val lookUntil = android.os.SystemClock.uptimeMillis() + 1_000 * Qa.slowFactor
      while (android.os.SystemClock.uptimeMillis() < lookUntil && redPixels(laserFrame) <= 30) {
        Qa.sleep(60)
        projector.latest?.let { if (redPixels(it) > redPixels(laserFrame)) laserFrame = it }
      }
      Qa.save(laserFrame, "projector-04-laser")
      app.pen.lift()
      assertTrue("the laser shows on the projector (${redPixels(laserFrame)} red pixels)", redPixels(laserFrame) > 30)
      Qa.sleep(1_000) // the fade takes 800 ms; on a slow emulator give the projector a few more frames
      var faded = projector.settled()
      val fadeEnd = android.os.SystemClock.uptimeMillis() + 1_500 * Qa.slowFactor
      while (redPixels(faded) >= 10 && android.os.SystemClock.uptimeMillis() < fadeEnd) faded = projector.settled()
      assertTrue("the laser fades from the projector", redPixels(faded) < 10)
      assertTrue("after the fade the projector shows the page as before", differingPixels(back, faded) < 40)
      assertEquals("the laser is not ink", 1, app.strokes().size)
      app.click("Laser pointer, on")

      app.click("File options")
      app.click("Projector view · on")
      waitUntil("Projector view off") { !app.qa.projector.active }
    }
    waitUntil("the pretend projector gone") { !app.qa.projector.available }
  }
}
