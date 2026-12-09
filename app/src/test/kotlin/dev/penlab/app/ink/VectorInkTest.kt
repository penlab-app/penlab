package dev.penlab.app.ink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorInkTest {
  private val equation =
    "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 120.5 40\" width=\"120.5\" height=\"40\" data-penlab=\"vector-ink\">" +
      "<metadata id=\"penlab-source\" data-type=\"latex\">\\frac{a&lt;b}{c} &amp; \\mathcal{L}</metadata>" +
      "<path d=\"M10 10L20 10L20 20Z\" transform=\"matrix(0.04,0,0,-0.04,5.5,30)\"/>" +
      "<rect x=\"1\" y=\"2\" width=\"30\" height=\"0.8\" transform=\"matrix(1,0,0,1,0,0)\"/>" +
      "<path d='M0 0H5V5Z'/>" +
      "</svg>"

  @Test
  fun readsTheViewBoxShapesAndSource() {
    val p = VectorInk.parse(equation)!!
    assertEquals(120.5f, p.width, 0f)
    assertEquals(40f, p.height, 0f)
    assertEquals(3, p.shapes.size)
    assertEquals("M10 10L20 10L20 20Z", p.shapes[0].d)
    assertArrayEquals(floatArrayOf(0.04f, 0f, 0f, -0.04f, 5.5f, 30f), p.shapes[0].matrix, 0f)
    assertArrayEquals(floatArrayOf(1f, 2f, 30f, 0.8f), p.shapes[1].rect, 0f)
    assertNull(p.shapes[2].matrix)
    assertEquals("latex", p.sourceType)
    assertEquals("\\frac{a<b}{c} & \\mathcal{L}", p.source)
  }

  @Test
  fun transformsBeyondMatrix() {
    assertArrayEquals(floatArrayOf(1f, 0f, 0f, 1f, 3f, 0f), VectorInk.transform("translate(3)"), 0f)
    assertArrayEquals(floatArrayOf(2f, 0f, 0f, 2f, 0f, 0f), VectorInk.transform("scale(2)"), 0f)
    assertNull(VectorInk.transform("rotate(30)"))
    assertNull(VectorInk.transform("matrix(1,2,3)"))
  }

  @Test
  fun refusesWhatItCannotDraw() {
    assertNull(VectorInk.parse("<svg viewBox=\"0 0 0 10\"><path d=\"M0 0L1 1Z\"/></svg>")) // no area
    assertNull(VectorInk.parse("<svg viewBox=\"0 0 10 10\"></svg>")) // no shapes
    assertNull(VectorInk.parse("not svg at all"))
    // A shape with a transform PenLab does not read is left out rather than drawn in the wrong place.
    assertEquals(1, VectorInk.parse("<svg viewBox=\"0 0 10 10\"><path d=\"M0 0L1 1Z\" transform=\"rotate(4)\"/><rect width=\"1\" height=\"1\"/></svg>")!!.shapes.size)
    // Without a view box, width and height make one.
    assertEquals(2f, VectorInk.parse("<svg width=\"4\" height=\"2\"><rect width=\"1\" height=\"1\"/></svg>")!!.aspect, 0f)
  }

  @Test
  fun tellsSvgFromBitmaps() {
    assertTrue(VectorInk.looksLikeSvg(equation.toByteArray()))
    assertTrue(VectorInk.looksLikeSvg("<?xml version=\"1.0\"?>\n<svg viewBox=\"0 0 1 1\"/>".toByteArray()))
    assertFalse(VectorInk.looksLikeSvg(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())))
    assertEquals(VectorInk.MIME, dev.penlab.app.plugins.external.ItemPictures.sniffMime(equation.toByteArray().copyOf(64)))
  }
}
