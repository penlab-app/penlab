package dev.penlab.app.ink

import android.graphics.Matrix
import android.graphics.Path
import androidx.core.graphics.PathParser

/**
 * Vector ink: a picture made of filled shapes (a typeset equation from a plugin), kept as a small SVG file in the
 * notebook's `images/` folder and drawn as paths in the ink colour, so it stays sharp at any zoom and in a PDF export.
 * The page item is an ordinary ink [ImageItem] whose file ends in [EXTENSION].
 *
 * PenLab reads only a flat subset of SVG, the one plugins are told to write (see the plugin docs, "Vector ink"):
 *  - `<svg viewBox="minX minY width height">` sets the picture's own coordinates;
 *  - `<path d="...">` and `<rect x y width height>` are filled; each may carry one `transform` (`matrix(a,b,c,d,e,f)`,
 *    `translate(x[,y])` or `scale(sx[,sy])`) in the svg's coordinates. Groups, `<use>`, styles and strokes are ignored;
 *  - `<metadata id="penlab-source" data-type="latex">...</metadata>` is what the picture was made from (escaped text).
 *    PenLab keeps it with the file and hands the file back to the plugin, which can then edit the equation.
 *
 * [parse] is pure (no Android) and unit tested; [Shape.toPath] builds the Android path.
 */
object VectorInk {
  const val EXTENSION = ".svg"
  const val MIME = "image/svg+xml"

  /** The largest vector picture PenLab accepts from a plugin (bytes), and the most shapes it draws from one. */
  const val MAX_BYTES = 4 * 1024 * 1024
  const val MAX_SHAPES = 20_000

  /** One filled shape: SVG path data, or a rectangle when [d] is null; [matrix] is `a, b, c, d, e, f` (SVG order). */
  class Shape(val d: String?, val rect: FloatArray?, val matrix: FloatArray?) {
    /** The shape as an Android path in the picture's coordinates, or null if its path data does not parse. */
    fun toPath(): Path? {
      val data = d
      val path = if (data != null) {
        runCatching { PathParser.createPathFromPathData(data) }.getOrNull() ?: return null
      } else {
        val r = rect ?: return null
        Path().apply { addRect(r[0], r[1], r[0] + r[2], r[1] + r[3], Path.Direction.CW) }
      }
      matrix?.let { m -> path.transform(Matrix().apply { setValues(floatArrayOf(m[0], m[2], m[4], m[1], m[3], m[5], 0f, 0f, 1f)) }) }
      return path
    }
  }

  /** A parsed picture: its view box, its shapes, and the source it was made from ("" when it names none). */
  class Picture(val minX: Float, val minY: Float, val width: Float, val height: Float, val shapes: List<Shape>, val sourceType: String, val source: String) {
    val aspect: Float get() = width / height
  }

  /** Whether [bytes] look like an SVG document (an `<svg` element near the start), not a bitmap. */
  fun looksLikeSvg(bytes: ByteArray): Boolean {
    val head = String(bytes, 0, minOf(bytes.size, 512), Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
    return head.startsWith("<svg") || (head.startsWith("<?xml") && "<svg" in head)
  }

  private val SVG_TAG = Regex("<svg\\b([^>]*)>", RegexOption.IGNORE_CASE)
  private val ELEMENT = Regex("<(path|rect)\\b([^>]*?)/?>", RegexOption.IGNORE_CASE)
  private val ATTRIBUTE = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')")
  private val METADATA = Regex("<metadata\\b([^>]*)>(.*?)</metadata>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val NUMBER = Regex("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
  private val TRANSFORM = Regex("^\\s*(matrix|translate|scale)\\s*\\(([^)]*)\\)\\s*$", RegexOption.IGNORE_CASE)

  /** The picture in [text], or null when it is not a vector picture PenLab can draw (no usable view box, no shapes). */
  fun parse(text: String): Picture? {
    val svg = SVG_TAG.find(text) ?: return null
    val svgAttrs = attributes(svg.groupValues[1])
    val box = svgAttrs["viewBox"]?.let(::numbers)?.takeIf { it.size == 4 }
      ?: floatArrayOf(0f, 0f, svgAttrs["width"]?.let(::numbers)?.firstOrNull() ?: 0f, svgAttrs["height"]?.let(::numbers)?.firstOrNull() ?: 0f)
    if (!(box[2] > 0f && box[3] > 0f && box[2].isFinite() && box[3].isFinite())) return null
    val shapes = ArrayList<Shape>()
    for (m in ELEMENT.findAll(text, svg.range.last)) {
      if (shapes.size >= MAX_SHAPES) break
      val a = attributes(m.groupValues[2])
      val matrix = a["transform"]?.let { transform(it) ?: continue }
      if (m.groupValues[1].equals("path", ignoreCase = true)) {
        val d = a["d"]?.trim().orEmpty()
        if (d.isNotEmpty()) shapes += Shape(d, null, matrix)
      } else {
        val r = floatArrayOf(num(a["x"]), num(a["y"]), num(a["width"]), num(a["height"]))
        if (r[2] > 0f && r[3] > 0f && r.all { it.isFinite() }) shapes += Shape(null, r, matrix)
      }
    }
    if (shapes.isEmpty()) return null
    val meta = METADATA.findAll(text).firstOrNull { attributes(it.groupValues[1])["id"] == SOURCE_ID }
    val type = meta?.let { attributes(it.groupValues[1])["data-type"] }.orEmpty()
    val source = meta?.let { unescape(it.groupValues[2]) }.orEmpty()
    return Picture(box[0], box[1], box[2], box[3], shapes, type, source)
  }

  /** The `<metadata>` id PenLab looks for. */
  const val SOURCE_ID = "penlab-source"

  private fun attributes(s: String): Map<String, String> =
    ATTRIBUTE.findAll(s).associate { it.groupValues[1] to unescape(it.groups[3]?.value ?: it.groups[4]?.value ?: "") }

  private fun numbers(s: String): FloatArray = NUMBER.findAll(s).map { it.value.toFloat() }.toList().toFloatArray()

  private fun num(s: String?): Float = s?.let { NUMBER.find(it)?.value?.toFloat() } ?: 0f

  /** `matrix(a,b,c,d,e,f)`, `translate(x[,y])` or `scale(sx[,sy])` as SVG matrix values; null for anything else. */
  internal fun transform(s: String): FloatArray? {
    val m = TRANSFORM.find(s) ?: return null
    val v = numbers(m.groupValues[2])
    val out = when (m.groupValues[1].lowercase()) {
      "matrix" -> v.takeIf { it.size == 6 }
      "translate" -> if (v.isEmpty()) null else floatArrayOf(1f, 0f, 0f, 1f, v[0], v.getOrElse(1) { 0f })
      else -> if (v.isEmpty()) null else floatArrayOf(v[0], 0f, 0f, v.getOrElse(1) { v[0] }, 0f, 0f)
    }
    return out?.takeIf { a -> a.all { it.isFinite() } }
  }

  private fun unescape(s: String): String =
    if ('&' !in s) s
    else s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&")
}
