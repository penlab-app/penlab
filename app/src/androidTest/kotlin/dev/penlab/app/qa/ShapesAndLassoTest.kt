package dev.penlab.app.qa

import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.ui.test.performClick
import dev.penlab.app.ink.ImageItem
import dev.penlab.app.ink.InkStroke
import dev.penlab.app.qa.Qa.onMain
import dev.penlab.app.qa.Qa.waitUntil
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun InkStroke.xs() = FloatArray(pointCount) { points[it * 5] }

private fun InkStroke.ys() = FloatArray(pointCount) { points[it * 5 + 1] }

private fun InkStroke.box(): RectF = RectF(xs().min(), ys().min(), xs().max(), ys().max())

/** Shapes: draw roughly and hold the pen still; the stroke is replaced by a clean shape in one undo step. */
@Area("Shapes")
class ShapesTest : QaTest() {
  @Test
  fun heldRectangleBecomesARectangle() {
    app.newNotebook("QA shapes rect")
    app.selectPen()
    val s = app.size
    app.pen.stroke(Pen.wobblyRect(s.x * 0.3f, s.y * 0.35f, s.x * 0.65f, s.y * 0.6f, wave = 7f), holdEndMs = 750)
    app.waitStrokes(1)
    Qa.sleep(300)
    val stroke = app.strokes().single()
    val box = stroke.box()
    val size = max(box.width(), box.height())
    // Every point of a snapped rectangle lies on its edges; the hand-drawn one wandered by ~7 px.
    val worst = (0 until stroke.pointCount).maxOf { i ->
      val x = stroke.points[i * 5]
      val y = stroke.points[i * 5 + 1]
      min(min(abs(x - box.left), abs(x - box.right)), min(abs(y - box.top), abs(y - box.bottom)))
    }
    assertTrue("snapped rectangle edges are straight (worst ${worst / size * 100}% of its size)", worst / size < 0.006f)
    app.shot("shapes-01-rectangle")
    onMain { app.canvas.undo() }
    app.waitStrokes(0, "one undo to remove the shape")
  }

  @Test
  fun heldLineBecomesStraightAndLevel() {
    app.newNotebook("QA shapes line")
    app.selectPen()
    val s = app.size
    val pts = (0..30).map { i -> PointF(s.x * (0.3f + 0.4f * i / 30), s.y * 0.5f + 6f * kotlin.math.sin(i / 3.0).toFloat() + i * 0.3f) }
    app.pen.stroke(pts, holdEndMs = 750)
    app.waitStrokes(1)
    val stroke = app.strokes().single()
    val ys = stroke.ys()
    val box = stroke.box()
    assertTrue("a line within a few degrees of level snaps level (height ${box.height()} vs width ${box.width()})", box.height() < box.width() * 0.01f + stroke.brush.size)
    assertTrue(ys.isNotEmpty())
    app.shot("shapes-02-line")
  }

  @Test
  fun heldCircleBecomesACircle() {
    app.newNotebook("QA shapes circle")
    app.selectPen()
    val s = app.size
    app.pen.stroke(Pen.circle(s.x * 0.5f, s.y * 0.5f, s.y * 0.12f, wobble = 6f), holdEndMs = 750)
    app.waitStrokes(1)
    val stroke = app.strokes().single()
    val box = stroke.box()
    val cx = box.centerX()
    val cy = box.centerY()
    val radii = (0 until stroke.pointCount).map { hypot(stroke.points[it * 5] - cx, stroke.points[it * 5 + 1] - cy) }
    val spread = (radii.max() - radii.min()) / radii.average().toFloat()
    assertTrue("a near-round loop snaps to a circle (radius spread ${spread * 100}%)", spread < 0.03f)
    app.shot("shapes-03-circle")
  }

  /** Fill on a selected shape works in the background and lands as one undo step. */
  @Test
  fun selectedRectangleIsFilled() {
    app.newNotebook("QA shapes fill")
    app.selectPen()
    val s = app.size
    app.pen.stroke(Pen.wobblyRect(s.x * 0.35f, s.y * 0.4f, s.x * 0.6f, s.y * 0.6f, wave = 5f), holdEndMs = 750)
    app.waitStrokes(1)
    Qa.sleep(300)
    val box = app.screenBounds(app.strokes().single().bounds)
    app.selectLasso()
    app.pen.stroke(Pen.loopAround(box.left, box.top, box.right, box.bottom, pad = 60f))
    waitUntil("the lasso to select the rectangle") { app.canvas.selectedStrokes().size == 1 }
    onMain { app.canvas.fillSelection(0xFFE53935.toInt()) }
    waitUntil("the fill to land on the page") { fills().size == 1 }
    val fill = fills().single()
    val rect = app.strokes().single().bounds
    assertEquals("the fill is as wide as the rectangle", rect.width(), fill.width, rect.width() * 0.1f)
    assertEquals("the fill is as tall as the rectangle", rect.height(), fill.height, rect.height() * 0.1f)
    app.shot("shapes-04-fill")
    onMain { app.canvas.undo() }
    waitUntil("one undo to remove the fill") { fills().isEmpty() }
    assertEquals("undoing the fill keeps the rectangle", 1, app.strokes().size)
  }

  private fun fills(): List<ImageItem> = onMain { app.canvas.snapshot().items.filterIsInstance<ImageItem>().filter { it.isInk } }
}

/** Lasso: select, move, resize, copy, paste, cut, duplicate, delete, each one undo step; pen hold opens Paste. */
@Area("Lasso")
class LassoTest : QaTest() {
  private fun drawCluster(): List<InkStroke> {
    app.selectPen()
    val s = app.size
    for (i in 0 until 3) app.pen.stroke(Pen.squiggle(s.x * 0.25f, s.y * (0.38f + i * 0.05f), s.x * 0.2f, 30f))
    app.pen.stroke(Pen.squiggle(s.x * 0.7f, s.y * 0.6f, s.x * 0.1f, 30f)) // one stroke far away, never selected
    app.waitStrokes(4)
    return app.strokes()
  }

  private fun selectFirstThree(strokes: List<InkStroke>) {
    val box = RectF(app.screenBounds(strokes[0].bounds)).apply { union(app.screenBounds(strokes[1].bounds)); union(app.screenBounds(strokes[2].bounds)) }
    app.selectLasso()
    onMain { app.canvas.clearSelection() } // a new loop must not start on the old selection's handles
    app.pen.stroke(Pen.loopAround(box.left, box.top, box.right, box.bottom, pad = 60f))
    waitUntil("the lasso to select the three strokes") { app.canvas.selectedStrokes().size == 3 }
  }

  /** The selection's bounds on screen (InkCanvasView.selectionRect is in page units). */
  private fun selectionRect(): RectF = app.screenBounds(checkNotNull(onMain { app.canvas.selectionRect?.let(::RectF) }) { "nothing selected" })

  private fun centreOf(strokes: List<InkStroke>): PointF {
    val r = RectF(strokes[0].bounds)
    strokes.forEach { r.union(it.bounds) }
    return PointF(r.centerX(), r.centerY())
  }

  /** An inserted equation (vector ink) is picked up by its glyphs: a loop in the gap between them takes nothing. */
  @Test
  fun lassoPicksAnEquationByItsInk() {
    app.newNotebook("QA lasso equation")
    // Two "glyphs", 12 mm squares at the ends of a 72 x 12 mm box, nothing between them.
    val svg = "<svg viewBox=\"0 0 72 12\"><rect x=\"0\" y=\"0\" width=\"12\" height=\"12\"/><rect x=\"60\" y=\"0\" width=\"12\" height=\"12\"/></svg>"
    onMain {
      val item = dev.penlab.plugin.PluginItem(dev.penlab.app.plugins.PluginConvert.TYPE_INK_IMAGE, RectF(60f, 90f, 132f, 102f), svg.toByteArray())
      app.canvas.placePluginItems(dev.penlab.app.plugins.PluginItemMaterialiser.stage(listOf(item), app.canvas.picturesDir), emptyList(), wasEmpty = true)
      app.canvas.clearSelection()
    }
    fun equation() = onMain { app.canvas.snapshot().items.filterIsInstance<ImageItem>().single() }
    val box = app.screenBounds(equation().bounds())
    app.selectLasso()
    val gap = RectF(box.left + box.width() * 0.35f, box.top, box.left + box.width() * 0.65f, box.bottom)
    app.pen.stroke(Pen.loopAround(gap.left, gap.top, gap.right, gap.bottom, pad = 10f))
    Qa.sleep(500)
    assertEquals("a loop in the gap selects nothing", null, onMain { app.canvas.selectionRect?.let(::RectF) })
    app.pen.stroke(Pen.loopAround(box.left, box.top, box.right, box.bottom, pad = 60f))
    waitUntil("a loop round the glyphs to select the equation") { app.canvas.selectionRect != null }
    app.shot("lasso-07-equation")
  }

  @Test
  fun selectMoveResizeAndUndo() {
    app.newNotebook("QA lasso move")
    val strokes = drawCluster()
    selectFirstThree(strokes)
    assertTrue("the far stroke is not selected", strokes[3] !in onMain { app.canvas.selectedStrokes() })
    app.shot("lasso-01-selected")
    val before = centreOf(app.strokes().take(3))

    // Move: drag from the middle of the selection.
    val r = selectionRect()
    app.pen.stroke(Pen.line(r.centerX(), r.centerY(), r.centerX() + 200f, r.centerY() + 80f, 20))
    waitUntil("the selection to move") { centreOf(app.canvas.selectedStrokes()).x > before.x + 1f }
    assertEquals(4, app.strokes().size)
    app.shot("lasso-02-moved")
    onMain { app.canvas.undo() }
    waitUntil("one undo to put it back") { abs(centreOf(app.canvas.snapshot().strokes.take(3)).x - before.x) < 0.5f }

    // Resize: drag the bottom-right corner handle outwards.
    selectFirstThree(app.strokes())
    val r2 = selectionRect()
    val w0 = onMain { checkNotNull(app.canvas.selectionRect).width() } // page units, like the check below
    app.pen.stroke(Pen.line(r2.right, r2.bottom, r2.right + 150f, r2.bottom + 150f, 20))
    waitUntil("the corner handle to make the selection bigger") { (app.canvas.selectionRect?.width() ?: 0f) > w0 * 1.15f }
    app.shot("lasso-03-resized")
    assertEquals(4, app.strokes().size)
  }

  @Test
  fun copyPasteCutDuplicateDelete() {
    app.newNotebook("QA lasso clipboard")
    val strokes = drawCluster()
    selectFirstThree(strokes)
    onMain { app.canvas.copySelection() }
    assertTrue(onMain { app.canvas.hasClipboard })
    onMain { app.canvas.paste() }
    app.waitStrokes(7, "paste to add three copies")
    assertEquals("the copies are selected", 3, onMain { app.canvas.selectedStrokes().size })
    app.shot("lasso-04-pasted")
    onMain { app.canvas.undo() }
    app.waitStrokes(4)

    selectFirstThree(app.strokes())
    onMain { app.canvas.duplicateSelection() }
    app.waitStrokes(7, "duplicate to add three copies")
    onMain { app.canvas.undo() }
    app.waitStrokes(4)

    selectFirstThree(app.strokes())
    onMain { app.canvas.cutSelection() }
    app.waitStrokes(1, "cut to take the three away")
    assertTrue(onMain { app.canvas.hasClipboard })
    onMain { app.canvas.paste() }
    app.waitStrokes(4, "paste to bring them back")
    assertEquals("pasted strokes are selected", 3, onMain { app.canvas.selectedStrokes().size })
    onMain { app.canvas.deleteSelection() }
    app.waitStrokes(1, "delete to remove the selection")
    onMain { app.canvas.undo() }
    app.waitStrokes(4, "undo the delete")
  }

  @Test
  fun penHoldOpensPasteAtThatPoint() {
    app.newNotebook("QA lasso hold paste")
    val strokes = drawCluster()
    selectFirstThree(strokes)
    onMain { app.canvas.copySelection(); app.canvas.clearSelection() }
    app.selectPen()
    val s = app.size
    val held = PointF(s.x * 0.6f, s.y * 0.35f)
    // A still pen for ~1.4 s (the pen needs about 1.1 s; the lasso 0.5 s) opens the Paste menu there.
    app.pen.stroke(listOf(held, PointF(held.x + 0.5f, held.y)), holdEndMs = 1400)
    Qa.sleep(300)
    assertEquals("holding the pen still leaves no ink", 4, app.strokes().size)
    // Several "Paste" buttons can be on screen (the clipboard pill too): tap the one next to the held point.
    val canvasAt = onMain { IntArray(2).also(app.canvas::getLocationInWindow) }
    val target = androidx.compose.ui.geometry.Offset(canvasAt[0] + held.x, canvasAt[1] + held.y)
    app.waitUntilNode(QaApp.hasLabel("Paste"), "the Paste menu")
    val nodes = app.compose.onAllNodes(QaApp.hasLabel("Paste"))
    val list = nodes.fetchSemanticsNodes()
    val nearest = list.indices.minBy { (list[it].boundsInWindow.center - target).getDistance() }
    app.shot("lasso-05-hold-paste-menu")
    nodes[nearest].tap()
    app.waitStrokes(7, "Paste from the hold menu")
    val pasted = app.strokes().takeLast(3)
    val c = centreOf(pasted)
    val heldPage = onMain {
      val inv = android.graphics.Matrix().apply { setValues(app.canvas.currentView()); invert(this) }
      floatArrayOf(held.x, held.y).also(inv::mapPoints)
    }
    val distMm = hypot(c.x - heldPage[0], c.y - heldPage[1]) / onMain { app.canvas.unitsPerMm }
    assertNotNull(c)
    assertTrue("pasted where the pen was held (${distMm} mm away)", distMm < 40f)
  }
}
