package dev.penlab.app.demo

import dev.penlab.app.ink.PageFile
import dev.penlab.app.ink.PageStyle
import dev.penlab.app.ink.SavedItem
import dev.penlab.app.ink.SavedPage
import androidx.ink.strokes.StrokeInput
import dev.penlab.app.ink.SavedStroke
import dev.penlab.app.notes.LibraryLocation
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.notes.NotebookStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Writes the throwaway notebook "Demo clips" used when recording the plugin clips (see
 * tools/demos/README.md), through the app's own NotebookStore and PageFile, with the demo
 * alphabet's synthetic handwriting: no one's real notes. Runs with the debug unit tests and
 * leaves the folder in `app/build/outputs/demo-notebook/library/<id>/`, ready to push into
 * Documents/PenLab and delete afterwards.
 */
class DemoNotebookWriter {
  @Test fun writeDemoNotebook() {
    val out = File("build/outputs/demo-notebook").apply { deleteRecursively(); mkdirs() }
    val store = NotebookStore(LibraryLocation(File(out, "private"), File(out, "unused")) { false })
    val info = store.create(TITLE, "", NotebookKind.A4, PageStyle.LINED)
    val dir = store.notebookDir(info)

    // A synthetic photo (a ball on a table, tools/demos/make_photo.py) for the Remove background clip.
    val images = store.imagesDir(info).apply { mkdirs() }
    javaClass.getResourceAsStream("/demo/ball.jpg")!!.use { input -> File(images, PHOTO).outputStream().use { input.copyTo(it) } }
    val photo = SavedItem(kind = 0, id = "demo-photo", cx = 1050f, cy = 2050f, width = 1400f, height = 1050f,
      rotation = 0f, content = PHOTO, color = 0, textSize = 0f)
    val page = SavedPage(PageStyle.LINED.name, IDENTITY, strokes(), listOf(photo))
    File(dir, STROKES).outputStream().use { PageFile.write(page, it) }

    // Read back with the app's readers: details and strokes.
    val listed = store.list().single()
    assertEquals(TITLE, listed.title)
    assertEquals(NotebookKind.A4, listed.kind)
    val back = File(dir, STROKES).inputStream().use { PageFile.read(it) }
    assertEquals(page.strokes.size, back.strokes.size)
    assertEquals(PHOTO, back.items.single().content)
    assertTrue(back.strokes.all { s -> (0 until s.pointCount).all { i -> s.points[i * 5 + 4] in 0f..TWO_PI && s.points[i * 5 + 3] in 0f..1.5708f } })
    // Values Ink rejects make InkStroke skip the point (see InkStroke.inputBatch), so check them here.
    assertTrue(back.strokes.all { s -> s.strokeUnitLengthCm >= 0f && (0 until s.pointCount).all { i -> s.points[i * 5 + 2] in 0f..1f } })
    assertTrue(back.strokes.all { s -> (0 until s.pointCount).all { i -> s.points[i * 5] in 0f..2100f && s.points[i * 5 + 1] in 0f..2970f } })
    File(out, "NOTEBOOK_ID").writeText(info.id)
  }

  /** Lines of synthetic writing on an A4 page (page units: 10 per mm): a heading, notes and two formulas, above the photo. */
  private fun strokes(): List<SavedStroke> {
    val t = InkTimeline(Hand(seed = 91, topSpeed = 0.6f))
    val left = 250f
    t.write("notes", left, 420f, 55f)
    t.write("ideas", left, 640f, 40f)
    t.write("ideas on lines", left, 760f, 40f)
    // a² + b² = c², with raised small 2s, for the LaTeX clip's lasso.
    var x = left
    val base = 1050f
    val xh = 60f
    for ((letter, after) in listOf("a" to " + ", "b" to " = ", "c" to "")) {
      x = t.write(letter, x, base, xh)
      x = t.write("2", x - 0.05f * xh, base - 0.9f * xh, 0.5f * xh)
      if (after.isNotEmpty()) x = t.write(after, x + 0.2f * xh, base, xh)
    }
    t.write("y = 2x + 1", left, 1300f, xh)
    return t.strokes.map { stroke ->
      val n = stroke.samples.size
      val pts = FloatArray(n * SavedStroke.FLOATS_PER_POINT)
      stroke.samples.forEachIndexed { i, s ->
        val b = i * SavedStroke.FLOATS_PER_POINT
        pts[b] = s.x
        pts[b + 1] = s.y
        pts[b + 2] = s.pressure
        pts[b + 3] = s.tilt
        // Ink wants orientation in [0, 2π); MotionEvent (and the demo samples) use (-π, π].
        pts[b + 4] = ((s.orientation % TWO_PI) + TWO_PI) % TWO_PI
      }
      SavedStroke(
        brushFamily = "pressure",
        colorArgb = 0xFF111111.toInt(),
        size = 4.5f, // about 0.45 mm on paper
        epsilon = 0.1f,
        isHighlighter = false,
        toolType = 3, // stylus (androidx.ink InputToolType)
        // Ink's "no unit length" is 0, not -1: a negative value makes every point fail
        // StrokeInput.create and InkStroke drops them silently, leaving an empty stroke. This is the
        // likely reason the 8 Dec notebook showed no ink; not yet re-checked on a device.
        strokeUnitLengthCm = StrokeInput.NO_STROKE_UNIT_LENGTH,
        points = pts,
        times = LongArray(n) { (stroke.samples[it].t - stroke.start).toLong() },
      )
    }
  }

  companion object {
    const val TITLE = "Demo clips"
    private const val TWO_PI = (2 * Math.PI).toFloat()
    private const val PHOTO = "demo-ball.jpg"
    private const val STROKES = "notebook.graphite" // NotebookStore.STROKES (private there)
    private val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f) // no saved view: the page opens fitted
  }
}
