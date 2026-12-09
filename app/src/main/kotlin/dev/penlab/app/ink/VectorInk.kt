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

  /**
   * The box the shapes' ink covers, in the picture's coordinates (`minX, minY, maxX, maxY`), or null when no shape has any.
   * Curves count by their control points, as Android's `Path.computeBounds` does: never smaller than the ink, and for
   * typeset glyphs within a hair of it.
   */
  fun inkBox(picture: Picture): FloatArray? {
    val box = floatArrayOf(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
    for (shape in picture.shapes) {
      val d = shape.d
      if (d != null) {
        pathPoints(d) { x, y -> addPoint(box, shape.matrix, x, y) }
      } else {
        val r = shape.rect ?: continue
        for ((x, y) in listOf(r[0] to r[1], r[0] + r[2] to r[1], r[0] to r[1] + r[3], r[0] + r[2] to r[1] + r[3])) addPoint(box, shape.matrix, x, y)
      }
    }
    return box.takeIf { it.all(Float::isFinite) && it[2] > it[0] && it[3] > it[1] }
  }

  /** The picture trimmed to its ink: the new SVG text and where the new box sits in the old one (fractions of it). */
  class Trimmed(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

  /**
   * [text] with its view box set to the ink's own box ([inkBox]), so a typeset equation's page item hugs its glyphs instead of
   * carrying the typesetter's line height and margins. Null when it is not a picture PenLab reads, or already fits (within
   * half a percent).
   */
  fun trimToInk(text: String): Trimmed? {
    val picture = parse(text) ?: return null
    val ink = inkBox(picture) ?: return null
    val left = (ink[0] - picture.minX) / picture.width
    val top = (ink[1] - picture.minY) / picture.height
    val right = (ink[2] - picture.minX) / picture.width
    val bottom = (ink[3] - picture.minY) / picture.height
    val slack = 0.005f
    if (left < slack && top < slack && right > 1f - slack && bottom > 1f - slack && left > -slack && top > -slack && right < 1f + slack && bottom < 1f + slack) return null
    return Trimmed(withViewBox(text, ink[0], ink[1], ink[2] - ink[0], ink[3] - ink[1]), left, top, right, bottom)
  }

  /** [text] whose root `<svg>` has the view box ([x], [y], [w], [h]) and no width or height of its own (the box rules). */
  internal fun withViewBox(text: String, x: Float, y: Float, w: Float, h: Float): String {
    val svg = SVG_TAG.find(text) ?: return text
    val kept = ATTRIBUTE.findAll(svg.groupValues[1])
      .filter { it.groupValues[1].lowercase() !in setOf("viewbox", "width", "height") }
      .joinToString("") { " " + it.value }
    val tag = "<svg viewBox=\"${fmt(x)} ${fmt(y)} ${fmt(w)} ${fmt(h)}\"$kept>"
    return text.replaceRange(svg.range, tag)
  }

  private fun fmt(v: Float): String = if (v == Math.round(v).toFloat() && kotlin.math.abs(v) < 1e7f) Math.round(v).toString() else v.toString()

  private fun addPoint(box: FloatArray, m: FloatArray?, x: Float, y: Float) {
    val px = if (m == null) x else m[0] * x + m[2] * y + m[4]
    val py = if (m == null) y else m[1] * x + m[3] * y + m[5]
    if (!px.isFinite() || !py.isFinite()) return
    if (px < box[0]) box[0] = px
    if (py < box[1]) box[1] = py
    if (px > box[2]) box[2] = px
    if (py > box[3]) box[3] = py
  }

  private val PATH_TOKEN = Regex("[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

  /**
   * Every point SVG path data [d] passes through or is pulled towards (end points and control points, absolute), for its
   * bounds. An arc adds its end point and a square of its larger radius around the middle of its chord.
   */
  internal fun pathPoints(d: String, point: (Float, Float) -> Unit) {
    val tokens = PATH_TOKEN.findAll(d).map { it.value }.toList()
    var i = 0
    var cmd = ' '
    var x = 0f
    var y = 0f
    var startX = 0f
    var startY = 0f
    var ctrlX = 0f // the last curve's second control point, for S and T
    var ctrlY = 0f
    var last = ' '
    fun num(): Float? = tokens.getOrNull(i)?.toFloatOrNull()?.also { i++ }
    while (i < tokens.size) {
      val t = tokens[i]
      if (t.length == 1 && t[0].isLetter()) {
        cmd = t[0]
        i++
        if (cmd == 'Z' || cmd == 'z') {
          x = startX
          y = startY
          last = cmd
          continue
        }
      } else if (cmd == ' ') {
        return
      }
      val rel = cmd.isLowerCase()
      val ox = if (rel) x else 0f
      val oy = if (rel) y else 0f
      when (cmd.uppercaseChar()) {
        'M', 'L' -> {
          val nx = num() ?: return
          val ny = num() ?: return
          x = nx + ox
          y = ny + oy
          point(x, y)
          if (cmd.uppercaseChar() == 'M') {
            startX = x
            startY = y
            cmd = if (rel) 'l' else 'L' // further pairs after a moveto are linetos
          }
        }
        'H' -> { x = (num() ?: return) + ox; point(x, y) }
        'V' -> { y = (num() ?: return) + oy; point(x, y) }
        'C' -> {
          val v = FloatArray(6) { num() ?: return }
          point(v[0] + ox, v[1] + oy)
          point(v[2] + ox, v[3] + oy)
          ctrlX = v[2] + ox
          ctrlY = v[3] + oy
          x = v[4] + ox
          y = v[5] + oy
          point(x, y)
        }
        'S' -> {
          val v = FloatArray(4) { num() ?: return }
          if (last.uppercaseChar() == 'C' || last.uppercaseChar() == 'S') point(2 * x - ctrlX, 2 * y - ctrlY)
          point(v[0] + ox, v[1] + oy)
          ctrlX = v[0] + ox
          ctrlY = v[1] + oy
          x = v[2] + ox
          y = v[3] + oy
          point(x, y)
        }
        'Q' -> {
          val v = FloatArray(4) { num() ?: return }
          ctrlX = v[0] + ox
          ctrlY = v[1] + oy
          point(ctrlX, ctrlY)
          x = v[2] + ox
          y = v[3] + oy
          point(x, y)
        }
        'T' -> {
          val v = FloatArray(2) { num() ?: return }
          if (last.uppercaseChar() == 'Q' || last.uppercaseChar() == 'T') {
            ctrlX = 2 * x - ctrlX
            ctrlY = 2 * y - ctrlY
          } else {
            ctrlX = x
            ctrlY = y
          }
          point(ctrlX, ctrlY)
          x = v[0] + ox
          y = v[1] + oy
          point(x, y)
        }
        'A' -> {
          val v = FloatArray(7) { num() ?: return }
          val nx = v[5] + ox
          val ny = v[6] + oy
          val r = maxOf(kotlin.math.abs(v[0]), kotlin.math.abs(v[1]))
          val mx = (x + nx) / 2
          val my = (y + ny) / 2
          point(mx - r, my - r)
          point(mx + r, my + r)
          x = nx
          y = ny
          point(x, y)
        }
        else -> return
      }
      last = cmd
    }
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
