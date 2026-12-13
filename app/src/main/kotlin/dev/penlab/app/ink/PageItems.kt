package dev.penlab.app.ink

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import java.io.File
import java.util.Base64
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Something on a page that is not ink: a photo or a typed text box. Items never change; a move
 * or edit makes a new item with the same [id] (like strokes), which keeps undo simple.
 *
 * Position is the centre ([cx], [cy]) in page units, [width] x [height] in page units, turned
 * by [rotation] degrees about the centre.
 */
sealed class PageItem {
  abstract val id: String
  abstract val cx: Float
  abstract val cy: Float
  abstract val width: Float
  abstract val height: Float
  abstract val rotation: Float

  /** The same item moved, scaled and turned by [matrix] (page units). */
  abstract fun mapped(matrix: Matrix): PageItem

  /** The area it covers on the page (its turned rectangle's bounding box). */
  fun bounds(out: RectF = RectF()): RectF {
    val r = Math.toRadians(rotation.toDouble())
    val c = abs(cos(r)).toFloat()
    val s = abs(sin(r)).toFloat()
    val halfW = (width * c + height * s) / 2
    val halfH = (width * s + height * c) / 2
    return out.apply { set(cx - halfW, cy - halfH, cx + halfW, cy + halfH) }
  }

  protected fun mapGeometry(matrix: Matrix): FloatArray {
    // Centre through the matrix; size by how much the matrix stretches each of the item's own
    // axes; angle by where the item's x-axis ends up.
    val r = Math.toRadians(rotation.toDouble())
    val pts = floatArrayOf(cx, cy, cx + cos(r).toFloat(), cy + sin(r).toFloat(), cx - sin(r).toFloat(), cy + cos(r).toFloat())
    matrix.mapPoints(pts)
    val ax = pts[2] - pts[0]
    val ay = pts[3] - pts[1]
    val bx = pts[4] - pts[0]
    val by = pts[5] - pts[1]
    val scaleX = sqrt(ax * ax + ay * ay)
    val scaleY = sqrt(bx * bx + by * by)
    val angle = Math.toDegrees(atan2(ay.toDouble(), ax.toDouble())).toFloat()
    return floatArrayOf(pts[0], pts[1], width * scaleX, height * scaleY, angle)
  }

  companion object {
    fun newId(): String = UUID.randomUUID().toString()
  }
}

/**
 * A photo; the picture is a file in the notebook's `images/` folder. With [isInk] it is ink, not
 * a photo (a typeset equation from handwriting → LaTeX): dark on transparent, shown light on the
 * dark page like handwriting.
 */
data class ImageItem(
  override val id: String,
  val fileName: String,
  override val cx: Float,
  override val cy: Float,
  override val width: Float,
  override val height: Float,
  override val rotation: Float = 0f,
  val isInk: Boolean = false,
) : PageItem() {
  override fun mapped(matrix: Matrix): ImageItem {
    val g = mapGeometry(matrix)
    return copy(cx = g[0], cy = g[1], width = g[2], height = g[3], rotation = g[4])
  }
}

/**
 * A typed text box: [text] in [paperColor] at [textSize] (page units), wrapped to [width].
 * [height] follows the text.
 */
data class TextItem(
  override val id: String,
  val text: String,
  val paperColor: Int,
  val textSize: Float,
  override val cx: Float,
  override val cy: Float,
  override val width: Float,
  override val height: Float,
  override val rotation: Float = 0f,
) : PageItem() {
  override fun mapped(matrix: Matrix): TextItem {
    val g = mapGeometry(matrix)
    // Text grows with the box's width change, so resizing makes the writing bigger or smaller.
    val grow = if (width > 0f) g[2] / width else 1f
    val resized = copy(cx = g[0], cy = g[1], width = g[2], textSize = textSize * grow, rotation = g[4])
    return resized.copy(height = TextItems.measureHeight(resized))
  }
}

/**
 * A page object PenLab itself does not understand: made by a plugin (stored kind [KIND_PLUGIN],
 * [content] = type id, a newline, the payload as Base64), or any kind a newer version wrote. It is
 * kept exactly as read ([kind], [content], [color], [textSize] are the saved fields untouched), so
 * a notebook opens in any build and saving it loses nothing. It is drawn as a grey box with the
 * plugin's id.
 */
data class PluginPageItem(
  override val id: String,
  val kind: Int,
  val content: String,
  val color: Int,
  val textSize: Float,
  override val cx: Float,
  override val cy: Float,
  override val width: Float,
  override val height: Float,
  override val rotation: Float = 0f,
) : PageItem() {
  /** The plugin's id for the item, or "kind N" for a kind from a newer version. */
  val typeId: String
    get() = if (kind == KIND_PLUGIN) content.substringBefore('\n') else "kind $kind"

  /** The plugin's bytes (empty for a kind from a newer version, which has none of its own). */
  val payload: ByteArray
    get() = if (kind == KIND_PLUGIN && '\n' in content) Base64.getDecoder().decode(content.substringAfter('\n')) else ByteArray(0)

  override fun mapped(matrix: Matrix): PluginPageItem {
    val g = mapGeometry(matrix)
    return copy(cx = g[0], cy = g[1], width = g[2], height = g[3], rotation = g[4])
  }

  companion object {
    /** The stored kind for plugin items (0, 1, 2 are photo, text, ink picture). */
    const val KIND_PLUGIN = 3

    /** A new plugin item; [typeId] must be a single non-empty line. */
    fun of(typeId: String, payload: ByteArray, cx: Float, cy: Float, width: Float, height: Float): PluginPageItem {
      require(typeId.isNotEmpty() && '\n' !in typeId) { "typeId must be a non-empty single line" }
      val content = typeId + "\n" + Base64.getEncoder().encodeToString(payload)
      return PluginPageItem(newId(), KIND_PLUGIN, content, 0, 0f, cx, cy, width, height)
    }
  }
}

/** Laying out and drawing text boxes. */
object TextItems {
  private val paint = ThreadLocal.withInitial { TextPaint(Paint.ANTI_ALIAS_FLAG) }

  fun layout(item: TextItem, color: Int): StaticLayout {
    val p = paint.get()!!
    p.textSize = item.textSize
    p.color = color
    return StaticLayout.Builder.obtain(item.text, 0, item.text.length, p, item.width.toInt().coerceAtLeast(1))
      .setAlignment(Layout.Alignment.ALIGN_NORMAL)
      .setIncludePad(false)
      .build()
  }

  fun measureHeight(item: TextItem): Float = layout(item, 0).height.toFloat().coerceAtLeast(item.textSize)
}

/**
 * Draws page items and keeps decoded photos in a memory-limited cache. [imagesDir] is the
 * notebook's `images/` folder.
 */
class ItemPainter(
  private val imagesDir: File?,
  private val crypto: dev.penlab.app.security.NotebookCrypto? = null,
) {
  private companion object {
    /** Cache key prefix for a picture's dark-page copy (file names never contain a slash). */
    const val DARK_PREFIX = "dark/"
  }

  private val bitmaps =
    object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
      override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
  private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
  private val placeholder = Paint().apply { color = 0x33808080 }
  private val rect = RectF()
  private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A8A8A.toInt() }
  private val boxText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER }

  /** Draws [item] on [canvas] (page units). [textColor] turns a text box's paper colour into its screen colour. */
  fun draw(canvas: Canvas, item: PageItem, textColor: (Int) -> Int) {
    canvas.save()
    canvas.translate(item.cx, item.cy)
    canvas.rotate(item.rotation)
    rect.set(-item.width / 2, -item.height / 2, item.width / 2, item.height / 2)
    when (item) {
      is ImageItem -> {
        // Ink pictures follow the ink: on a page shown dark they get the strokes' own colour flip (black ink shows light).
        val showsDark = textColor(0xFF000000.toInt()) != 0xFF000000.toInt()
        if (item.fileName.endsWith(VectorInk.EXTENSION)) {
          // Vector ink (a typeset equation): filled paths in black ink's colour, sharp at any zoom and in a PDF.
          val v = vector(item.fileName)
          if (v == null) {
            canvas.drawRect(rect, placeholder)
          } else {
            vectorPaint.color = textColor(0xFF000000.toInt())
            canvas.translate(rect.left, rect.top)
            canvas.scale(item.width / v.width, item.height / v.height)
            canvas.translate(-v.minX, -v.minY)
            for (path in v.paths) canvas.drawPath(path, vectorPaint)
          }
          canvas.restore()
          return
        }
        val bitmap = if (item.isInk && showsDark) darkInk(item.fileName) else bitmap(item.fileName)
        if (bitmap != null) canvas.drawBitmap(bitmap, null, rect, bitmapPaint) else canvas.drawRect(rect, placeholder)
      }
      is TextItem -> {
        canvas.translate(rect.left, rect.top)
        TextItems.layout(item, textColor(item.paperColor)).draw(canvas)
      }
      is PluginPageItem -> {
        // Plugin drawing hooks are not called in this version: a grey box with the plugin's id.
        val corner = minOf(item.width, item.height) * 0.08f
        canvas.drawRoundRect(rect, corner, corner, boxPaint)
        canvas.clipRect(rect)
        boxText.textSize = (minOf(item.height * 0.2f, item.width / (item.typeId.length.coerceAtLeast(4) * 0.6f))).coerceAtLeast(1f)
        canvas.drawText(item.typeId, 0f, boxText.textSize * 0.35f, boxText)
      }
    }
    canvas.restore()
  }

  /** A vector picture ready to draw: its view box and its shapes as paths (see [VectorInk]), with each path's bounds. */
  private class Vector(val minX: Float, val minY: Float, val width: Float, val height: Float, val paths: List<android.graphics.Path>) {
    val bounds: List<RectF> = paths.map { RectF().apply { it.computeBounds(this, true) } }

    /**
     * Points spread along the glyph outlines in the picture's own coordinates, for the lasso (LassoInk.kt). Flattened from
     * the paths already parsed for drawing, once per picture, the first time a lasso reaches it.
     */
    val samples: InkSamples by lazy {
      val tolerance = maxOf(width, height) / 2000f
      sampleContours(paths.flatMap { splitContours(it.approximate(tolerance), minPoints = 2) })
    }
  }

  /** Page units from the picture's own coordinates for [item] showing [v]: what [draw] applies to its paths. */
  private fun vectorToPage(item: PageItem, v: Vector, out: android.graphics.Matrix): android.graphics.Matrix {
    out.setTranslate(-v.minX, -v.minY)
    out.postScale(item.width / v.width, item.height / v.height)
    out.postTranslate(-item.width / 2, -item.height / 2)
    out.postRotate(item.rotation)
    out.postTranslate(item.cx, item.cy)
    return out
  }

  private val hitMatrix = android.graphics.Matrix()
  private val hitPoint = FloatArray(2)

  /**
   * Whether ([pageX], [pageY]) is within [tolerance] page units of the ink of [item], for vector ink (a typeset equation): it is
   * picked up by its glyphs, like strokes, not anywhere in its box. Null for any other item (its box is what counts).
   */
  fun touchesInk(item: PageItem, pageX: Float, pageY: Float, tolerance: Float): Boolean? {
    if (item !is ImageItem || !item.fileName.endsWith(VectorInk.EXTENSION)) return null
    val v = vector(item.fileName) ?: return null
    val inverse = android.graphics.Matrix()
    if (!vectorToPage(item, v, hitMatrix).invert(inverse)) return null
    hitPoint[0] = pageX
    hitPoint[1] = pageY
    inverse.mapPoints(hitPoint)
    val x = hitPoint[0]
    val y = hitPoint[1]
    val r = tolerance / maxOf(1e-6f, minOf(item.width / v.width, item.height / v.height))
    var probe: android.graphics.Path? = null
    val overlap = android.graphics.Path()
    for (i in v.paths.indices) {
      val b = v.bounds[i]
      if (x < b.left - r || x > b.right + r || y < b.top - r || y > b.bottom + r) continue
      val circle = probe ?: android.graphics.Path().apply { addCircle(x, y, r, android.graphics.Path.Direction.CW) }.also { probe = it }
      if (overlap.op(v.paths[i], circle, android.graphics.Path.Op.INTERSECT) && !overlap.isEmpty) return true
    }
    return false
  }

  private val pageSamples = object : LruCache<String, InkSamples>(64) {}

  /**
   * Points along [item]'s glyph ink in page units, for the lasso: a loop or a line picks up vector ink (a typeset equation) by
   * its glyphs, as it does strokes. Null for anything else, and for a picture that cannot be read: then its box counts.
   * Cached per item and placement, so a page of equations is not flattened again on every lasso.
   */
  internal fun inkSamples(item: PageItem): InkSamples? {
    if (item !is ImageItem || !item.fileName.endsWith(VectorInk.EXTENSION)) return null
    val key = "${item.id}|${item.fileName}|${item.cx}|${item.cy}|${item.width}|${item.height}|${item.rotation}"
    pageSamples.get(key)?.let { return it }
    val v = vector(item.fileName) ?: return null
    val local = v.samples
    if (local.size == 0) return null
    return local.toPage(v.minX, v.minY, v.width, v.height, item.cx, item.cy, item.width, item.height, item.rotation)
      .also { pageSamples.put(key, it) }
  }

  private val wraps = object : LruCache<String, android.graphics.Path>(16) {}

  /**
   * [path] with its holes filled: film stretched over a glyph's counter or a narrow gap does not dip into it. Its contours are
   * flattened to within [tolerance]; one that lies inside a larger one is a hole and is left out.
   */
  private fun outerOnly(path: android.graphics.Path, tolerance: Float): android.graphics.Path {
    val contours = splitContours(path.approximate(maxOf(tolerance, 1e-4f)), minPoints = 3)
    if (contours.isEmpty()) return path
    val areas = contours.map { c ->
      var a = 0f
      for (k in 0 until c.size / 2) {
        val j = (k + 1) % (c.size / 2)
        a += c[k * 2] * c[j * 2 + 1] - c[j * 2] * c[k * 2 + 1]
      }
      a / 2f
    }
    fun inside(c: FloatArray, x: Float, y: Float): Boolean {
      var odd = false
      val n = c.size / 2
      var j = n - 1
      for (k in 0 until n) {
        val yi = c[k * 2 + 1]
        val yj = c[j * 2 + 1]
        if ((yi > y) != (yj > y) && x < (c[j * 2] - c[k * 2]) * (y - yi) / (yj - yi) + c[k * 2]) odd = !odd
        j = k
      }
      return odd
    }
    val out = android.graphics.Path()
    for ((i, c) in contours.withIndex()) {
      // A hole: inside a larger contour (the film covers it).
      val hole = contours.indices.any { o -> o != i && abs(areas[o]) > abs(areas[i]) && inside(contours[o], c[0], c[1]) }
      if (hole) continue
      out.moveTo(c[0], c[1])
      for (k in 1 until c.size / 2) out.lineTo(c[k * 2], c[k * 2 + 1])
      out.close()
    }
    return out
  }

  /**
   * The outline of [item]'s glyphs wrapped together, as if in cling film: every shape grown by [padding] page units with round
   * corners and merged, in page units. Null for anything but vector ink. Used to show a selected equation hugging its ink
   * instead of a box. Made once per picture, size and padding.
   */
  fun inkWrap(item: PageItem, padding: Float): android.graphics.Path? {
    if (item !is ImageItem || !item.fileName.endsWith(VectorInk.EXTENSION)) return null
    val v = vector(item.fileName) ?: return null
    val scale = maxOf(1e-6f, minOf(item.width / v.width, item.height / v.height))
    val pad = padding / scale
    val key = item.fileName + "@" + Math.round(pad * 100f / maxOf(v.width, v.height))
    val local = wraps.get(key) ?: run {
      val all = android.graphics.Path()
      for (path in v.paths) all.addPath(path)
      val grown = android.graphics.Path()
      android.graphics.Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = pad * 2
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
      }.getFillPath(all, grown)
      val merged = android.graphics.Path()
      if (!merged.op(grown, all, android.graphics.Path.Op.UNION)) merged.set(grown)
      outerOnly(merged, pad / 6f).also { wraps.put(key, it) }
    }
    return android.graphics.Path(local).apply { transform(vectorToPage(item, v, android.graphics.Matrix())) }
  }

  private val vectors =
    object : LruCache<String, Vector>(64) {}
  private val vectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

  private fun vector(name: String): Vector? {
    vectors.get(name)?.let { return it }
    val bytes = readFile(name) ?: return null
    val picture = VectorInk.parse(String(bytes, Charsets.UTF_8)) ?: return null
    return Vector(picture.minX, picture.minY, picture.width, picture.height, picture.shapes.mapNotNull { it.toPath() })
      .also { vectors.put(name, it) }
  }

  /** The bytes of the notebook's file [name] (decrypted if the notebook is locked), or null. */
  private fun readFile(name: String): ByteArray? {
    val file = imagesDir?.let { File(it, name) } ?: return null
    if (!file.exists() || file.length() > VectorInk.MAX_BYTES) return null
    return try {
      val c = crypto
      if (c != null && c.isEncryptedFile(file)) c.readBytes(file, "images/$name") else file.readBytes()
    } catch (_: Exception) {
      null
    }
  }

  private fun bitmap(name: String): Bitmap? {
    bitmaps.get(name)?.let { return it }
    val file = imagesDir?.let { File(it, name) } ?: return null
    if (!file.exists()) return null
    val decoded = try {
      val c = crypto
      if (c != null && c.isEncryptedFile(file)) {
        val bytes = c.readBytes(file, "images/$name")
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
      } else {
        BitmapFactory.decodeFile(file.path)
      }
    } catch (_: Exception) {
      null
    } ?: return null
    bitmaps.put(name, decoded)
    return decoded
  }

  /**
   * An ink picture as it shows on a dark page: every pixel through [InkColors.invertLightness], the rule strokes use, so a result
   * drawn in the student's pen colour sits beside their writing in the same colour. (A colour-matrix approximation did this before;
   * it matched black and greys but turned a mid red #D02C2C into pink #FF8A8A.) Made once per picture and cached with the others.
   */
  private fun darkInk(name: String): Bitmap? {
    val key = DARK_PREFIX + name
    bitmaps.get(key)?.let { return it }
    val source = bitmap(name) ?: return null
    val flipped = InkPictures.invertedCopy(source)
    bitmaps.put(key, flipped)
    return flipped
  }

  /** The picture's width / height, for placing a new photo, or null if it cannot be read. */
  fun aspect(name: String): Float? =
    if (name.endsWith(VectorInk.EXTENSION)) vector(name)?.let { it.width / it.height } else bitmap(name)?.let { it.width.toFloat() / it.height }
}
