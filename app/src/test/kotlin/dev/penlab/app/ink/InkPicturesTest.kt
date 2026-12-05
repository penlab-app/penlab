package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Test

class InkPicturesTest {
  @Test fun picturePixelsGetTheStrokesColourFlip() {
    val red = 0xFFD3302F.toInt()
    val halfRed = 0x80D3302F.toInt()
    val pixels = intArrayOf(red, halfRed, 0, 0xFF000000.toInt())
    InkPictures.invertPixels(pixels)
    // The same colour a stroke of that pen shows on the dark page; coverage (alpha) untouched; clear stays clear; black turns white.
    assertEquals(InkColors.onScreen(red, darkPage = true), pixels[0])
    assertEquals(0x80000000.toInt() or (InkColors.invertLightness(red) and 0xFFFFFF), pixels[1])
    assertEquals(0, pixels[2])
    assertEquals(0xFFFFFFFF.toInt(), pixels[3])
  }
}
