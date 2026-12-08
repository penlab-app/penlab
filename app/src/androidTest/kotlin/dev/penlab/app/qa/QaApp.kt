package dev.penlab.app.qa

import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import dev.penlab.app.MainActivity
import dev.penlab.app.ink.InkCanvasView
import dev.penlab.app.ink.InkStroke
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import java.io.Closeable
import org.junit.Assert.assertTrue

/**
 * One running copy of the app for a test: launches MainActivity, and gives the test the open notebook's canvas, a [Pen]
 * that writes on it, and short ways to make, open and close notebooks through the same functions the screens use.
 */
/**
 * Clicks a node through its semantics click action. `performClick()` injects a touch at the node's centre instead, and a
 * matching node that is laid out somewhere else (the toolbar's other shapes keep cells off screen) can then hit whatever
 * is really under that point: on the tablet a "Lasso select" click landed on Redo.
 */
fun androidx.compose.ui.test.SemanticsNodeInteraction.tap() {
  val hasAction = fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick)
  if (hasAction) performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) else performClick()
}

class QaApp private constructor(val scenario: ActivityScenario<MainActivity>, val compose: ComposeTestRule) : Closeable {
  lateinit var activity: MainActivity
    private set

  init {
    scenario.onActivity { activity = it }
  }

  internal val qa get() = activity.qa
  val canvas: InkCanvasView get() = onMain { checkNotNull(qa.openCanvas) { "no notebook is open" } }
  val pen = Pen({ onMain { checkNotNull(qa.openCanvas) { "no notebook is open" } } }, { activity })

  // ---- Library and notebooks -------------------------------------------------------------

  fun waitLibrary() = waitUntil("the library to load", 10_000) { qa.libraryLoaded }

  /** Makes a notebook in the copy's library (the same NotebookStore call New notebook uses) and opens it. */
  fun newNotebook(title: String, kind: NotebookKind = NotebookKind.A4, style: PageStyle = PageStyle.BLANK, folder: String = "", landscape: Boolean = false): NotebookInfo {
    waitLibrary()
    val store = onMain { qa.store }
    var info = store.create(title, folder, kind, style)
    if (landscape) info = info.copy(pageWidthMm = 297f, pageHeightMm = 210f).also(store::write)
    onMain { qa.refreshLibrary() }
    waitUntil("“$title” in the library") { qa.library.any { it.id == info.id } }
    open(info)
    return info
  }

  /** Opens [info] (switching from any open notebook) and waits until its saved page is loaded and laid out. */
  fun open(info: NotebookInfo) {
    onMain { qa.open(info) }
    waitOpen(info.id)
  }

  fun waitOpen(id: String? = null) {
    // (Qa.waitUntil pumps the Compose clock: the notebook screen appears only after a recomposition.)
    waitUntil("the notebook to open and load", 10_000) {
      qa.openLoaded && (id == null || qa.openInfo?.id == id) && (qa.openCanvas?.let { it.width > 0 && it.isAttachedToWindow } == true)
    }
    // The first fit happens on the next frames; settle before writing.
    Qa.sleep(350)
  }

  fun closeNotebook() {
    onMain { qa.close() }
    waitUntil("back in the library") { qa.openInfo == null }
  }

  fun info(id: String): NotebookInfo = onMain { qa.store.list().first { it.id == id } }

  // ---- Canvas state ----------------------------------------------------------------------

  fun strokes(): List<InkStroke> = onMain { canvas.snapshot().strokes }

  fun waitStrokes(count: Int, what: String = "$count strokes on the page") {
    try {
      waitUntil(what) { qa.openCanvas?.snapshot()?.strokes?.size == count }
    } catch (e: AssertionError) {
      throw AssertionError("${e.message} (wanted $count strokes, the page has ${onMain { qa.openCanvas?.snapshot()?.strokes?.size }})")
    }
  }

  /** The canvas size in pixels. */
  val size: PointF get() = onMain { PointF(canvas.width.toFloat(), canvas.height.toFloat()) }

  /** A point at fractions of the canvas width and height. */
  fun at(fx: Float, fy: Float): PointF = size.let { PointF(it.x * fx, it.y * fy) }

  /** Page units to canvas pixels with the view as it is now. */
  fun toScreen(x: Float, y: Float): PointF = onMain {
    val m = android.graphics.Matrix().apply { setValues(canvas.currentView()) }
    val p = floatArrayOf(x, y)
    m.mapPoints(p)
    PointF(p[0], p[1])
  }

  /** A stroke's bounds in canvas pixels. */
  fun screenBounds(rect: RectF): RectF = onMain {
    val m = android.graphics.Matrix().apply { setValues(canvas.currentView()) }
    RectF(rect).also { m.mapRect(it) }
  }

  /** Lets the palm rule pass (fingers are ignored for 250 ms after the pen lifts) before a finger gesture or a tap. */
  fun afterPen() = Qa.sleep(400)

  // ---- The screens (Compose) ---------------------------------------------------------------

  /** Taps the control labelled [label] (text or content description), the first if there are several. */
  /**
   * The toolbar ignores finger taps while the pen is down or lifted less than 250 ms ago (palm rule, `isPalm`). A test
   * tap that soon after a stroke would be dropped, as a real palm's would: wait it out first.
   */
  fun waitPenAway() {
    waitUntil("the pen to be away from the page (palm rule)") { qa.openCanvas?.isPenWriting != true }
  }

  /**
   * Closes any open tool panel the way a person does: one finger tap on the page (onPageTouched closes overlays).
   * Without it the next pen stroke would only close the panel and draw nothing (pressOnlyClosed).
   */
  fun closePanels() {
    val s = size
    pen.tap(1, s.x * 0.04f, s.y * 0.96f)
    Qa.sleep(450) // past the double-tap window, so the next finger tap is not a "fit" double tap
  }

  fun click(label: String, substring: Boolean = false) {
    waitPenAway()
    val matcher = hasLabel(label, substring)
    waitUntilNode(matcher, label)
    compose.onAllNodes(matcher, useUnmergedTree = false).onFirst().tap()
    compose.waitForIdle()
  }

  /** Taps [label] inside the open dialog only (the library behind it can show the same words). */
  fun clickInDialog(label: String) {
    waitPenAway()
    val matcher = hasLabel(label) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())
    waitUntilNode(matcher, "$label in the dialog")
    compose.onAllNodes(matcher).onFirst().tap()
    compose.waitForIdle()
  }

  fun exists(label: String, substring: Boolean = false): Boolean =
    compose.onAllNodes(hasLabel(label, substring)).fetchSemanticsNodes().isNotEmpty()

  fun waitUntilNode(matcher: SemanticsMatcher, what: String, timeoutMs: Long = 5_000) {
    val end = SystemClock.uptimeMillis() + timeoutMs * Qa.slowFactor
    while (compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
      assertTrue("Timed out waiting for “$what” on screen", SystemClock.uptimeMillis() < end)
      Qa.sleep(50)
    }
  }

  fun shot(name: String) = Qa.shot(activity, name)

  override fun close() = scenario.close()

  companion object {
    fun hasLabel(label: String, substring: Boolean = false): SemanticsMatcher =
      hasText(label, substring = substring) or hasContentDescription(label, substring = substring)

    fun launch(compose: ComposeTestRule): QaApp {
      Qa.prepare()
      Qa.compose = compose
      return QaApp(ActivityScenario.launch(MainActivity::class.java), compose)
    }
  }
}
