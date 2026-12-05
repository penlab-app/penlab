package dev.penlab.app.ink

import android.graphics.Bitmap

/** Colour work on ink pictures (plugin results that behave like ink). */
object InkPictures {
  /**
   * A copy of [source] with every pixel's lightness flipped by [InkColors.invertLightness], alpha kept: how the picture shows on a
   * dark page. Pixels are passed through [invertPixels], which skips clear pixels and remembers the last colour, since an ink
   * picture is mostly empty and the rest is runs of one or a few pen colours.
   */
  fun invertedCopy(source: Bitmap): Bitmap {
    val w = source.width
    val h = source.height
    val pixels = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)
    invertPixels(pixels)
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
  }

  /** Flips the lightness of each (unpremultiplied ARGB) pixel in place, alpha kept; fully clear pixels are left alone. */
  fun invertPixels(pixels: IntArray) {
    var lastIn = 0
    var lastOut = 0
    var haveLast = false
    for (i in pixels.indices) {
      val p = pixels[i]
      if (p ushr 24 == 0) continue
      val rgb = p and 0xFFFFFF
      if (!haveLast || rgb != lastIn) {
        lastIn = rgb
        lastOut = InkColors.invertLightness(0xFF000000.toInt() or rgb) and 0xFFFFFF
        haveLast = true
      }
      pixels[i] = (p and 0xFF000000.toInt()) or lastOut
    }
  }
}
