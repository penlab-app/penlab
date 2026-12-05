package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfDetailTest {
  // An A4 page is 2100 x 2970 units (10 per mm); a 2560 x 1600 view, buffers 5% bigger each side.
  private val pageW = 2100f
  private val pageH = 2970f
  private val capW = PdfDetail.bufferSize(2560)
  private val capH = PdfDetail.bufferSize(1600)

  /** The plan for a view showing a [viewW] x [viewH] px window with its top-left at ([x], [y]) units. */
  private fun plan(x: Float, y: Float, zoom: Float, viewW: Float = 2560f, viewH: Float = 1600f): PdfDetail.Plan? =
    PdfDetail.Plan().takeIf { it.compute(x, y, x + viewW / zoom, y + viewH / zoom, pageW, pageH, zoom, capW, capH) }

  @Test
  fun bufferIsTheViewPlusTheMarginOnBothSides() {
    assertEquals(2816, PdfDetail.bufferSize(2560))
    assertEquals(1, PdfDetail.bufferSize(0))
  }

  @Test
  fun detailIsNeededWhenTheBackdropIsTooSoftAndWillStay() {
    assertFalse(PdfDetail.needed(wantedWidth = 3000, backdropWidth = 4096)) // backdrop still sharp
    assertFalse(PdfDetail.needed(wantedWidth = 4700, backdropWidth = 4096)) // within 15%
    assertTrue(PdfDetail.needed(wantedWidth = 4800, backdropWidth = 4096))
    // Settled at ~130% (3584 px picture kept, since it is 0.875 of the 4096 bucket), then zoomed far in.
    assertTrue(PdfDetail.needed(wantedWidth = 8000, backdropWidth = 3584))
  }

  @Test
  fun noDetailWhileTheBackdropIsStillGoingToBeReRendered() {
    // 3072 is below 0.8 of the 4096 bucket, so PdfBackground renders a new 4096 one: wait for it.
    assertFalse(PdfDetail.needed(wantedWidth = 8000, backdropWidth = 3072))
    assertFalse(PdfDetail.needed(wantedWidth = 4800, backdropWidth = 2048))
    assertFalse(PdfDetail.needed(wantedWidth = 8000, backdropWidth = 0)) // nothing cached yet
  }

  @Test
  fun bucketsStepBy512UpToTheCap() {
    assertEquals(512, PdfDetail.bucket(1))
    assertEquals(1024, PdfDetail.bucket(513))
    assertEquals(4096, PdfDetail.bucket(4096))
    assertEquals(4096, PdfDetail.bucket(20000))
  }

  @Test
  fun aSofterScaleThanTheBackdropIsNotWorthDrawing() {
    val p = plan(x = 500f, y = 1000f, zoom = 2.5f)!! // 2.5 px/unit x 2100 units = 5250 px wide equivalent
    assertTrue(p.isSharperThan(backdropWidth = 4096, pageWidth = pageW))
    // A turned view forced the scale down to 1.66: 3486 px equivalent, softer than 4096.
    val turned = PdfDetail.Plan()
    turned.compute(200f, 200f, 1210f, 1210f, pageW, pageH, 2.5f, capW, capH)
    assertFalse(turned.isSharperThan(backdropWidth = 4096, pageWidth = pageW))
  }

  @Test
  fun regionIsTheVisiblePartPlusAMarginInsideThePage() {
    val p = plan(x = 500f, y = 1000f, zoom = 2.5f)!!
    assertEquals(500f, p.neededLeft, 1e-3f)
    assertEquals(1000f, p.neededTop, 1e-3f)
    val visibleW = 2560f / 2.5f
    assertEquals(500f - 0.05f * visibleW, p.regionLeft, 1e-2f)
    assertEquals(500f + visibleW * 1.05f, p.regionRight, 1e-2f)
    assertEquals(2.5f, p.scale, 1e-6f)
    assertTrue(p.widthPx <= capW && p.heightPx <= capH)
    assertEquals((p.regionRight - p.regionLeft) * p.scale, p.widthPx.toFloat(), 1f)
  }

  @Test
  fun regionIsClampedToThePage() {
    // The view hangs off the top-left corner of the page.
    val p = plan(x = -300f, y = -200f, zoom = 2.5f)!!
    assertEquals(0f, p.neededLeft, 0f)
    assertEquals(0f, p.neededTop, 0f)
    assertEquals(0f, p.regionLeft, 0f)
    assertEquals(0f, p.regionTop, 0f)
    // And past the bottom-right corner.
    val q = plan(x = 1800f, y = 2800f, zoom = 2.5f)!!
    assertEquals(pageW, q.regionRight, 0f)
    assertEquals(pageH, q.regionBottom, 0f)
  }

  @Test
  fun noPlanWhenThePageIsNotInView() {
    assertEquals(null, plan(x = 5000f, y = 0f, zoom = 2.5f))
    assertEquals(null, plan(x = 0f, y = 4000f, zoom = 2.5f))
  }

  @Test
  fun aSmallPanStaysInsideTheRenderedMarginAndNeedsNoNewRender() {
    val made = plan(x = 500f, y = 1000f, zoom = 2.5f)!!
    val margin = 0.05f * 2560f / 2.5f // 51 units
    assertTrue(made.isGoodEnoughFor(plan(x = 500f + margin * 0.9f, y = 1000f, zoom = 2.5f)!!))
    assertTrue(made.isGoodEnoughFor(plan(x = 500f - margin * 0.9f, y = 1000f - 30f, zoom = 2.5f)!!))
    assertFalse(made.isGoodEnoughFor(plan(x = 500f + margin * 1.5f, y = 1000f, zoom = 2.5f)!!))
    assertFalse(made.isGoodEnoughFor(plan(x = 500f, y = 1000f + 100f, zoom = 2.5f)!!))
  }

  @Test
  fun anUnchangedViewIsAlwaysGoodEnough() {
    val made = plan(x = 500f, y = 1000f, zoom = 2.5f)!!
    assertTrue(made.isGoodEnoughFor(plan(x = 500f, y = 1000f, zoom = 2.5f)!!))
    // Also at a page corner, where the margin is clamped away.
    val corner = plan(x = -300f, y = -200f, zoom = 2.5f)!!
    assertTrue(corner.isGoodEnoughFor(plan(x = -300f, y = -200f, zoom = 2.5f)!!))
  }

  @Test
  fun zoomChangesOfMoreThanTenPercentNeedANewRender() {
    val made = plan(x = 500f, y = 1000f, zoom = 2.5f)!!
    assertTrue(made.isGoodEnoughFor(plan(x = 500f, y = 1000f, zoom = 2.5f * 1.05f)!!))
    assertFalse(made.isGoodEnoughFor(plan(x = 500f, y = 1000f, zoom = 2.5f * 1.2f)!!))
    assertFalse(made.isGoodEnoughFor(plan(x = 500f, y = 1000f, zoom = 2.5f * 0.8f)!!))
  }

  @Test
  fun aTurnedViewStillGetsAFullCoverageRegionJustSofter() {
    // Turned 45 degrees, the upright box around the screen is ~1.41x wider and taller: the
    // buffer cannot hold it at full zoom, so the scale drops rather than the region shrinking.
    val side = 2560f / 2.5f * 1.41f
    val p = PdfDetail.Plan()
    assertTrue(p.compute(200f, 200f, 200f + side, 200f + side, pageW, pageH, 2.5f, capW, capH))
    assertTrue(p.scale < 2.5f)
    assertTrue(p.widthPx <= capW && p.heightPx <= capH)
    // The tight direction (height) has no room for a margin but still covers the whole view.
    assertEquals(200f, p.regionTop, 1e-3f)
    assertEquals(200f + side, p.regionBottom, 1e-2f)
    // And asking again for the same view does not ask for a new render forever.
    val again = PdfDetail.Plan().also { it.compute(200f, 200f, 200f + side, 200f + side, pageW, pageH, 2.5f, capW, capH) }
    assertTrue(p.isGoodEnoughFor(again))
  }

  @Test
  fun transformPutsTheRegionsCornerAtPixelZero() {
    val p = plan(x = 500f, y = 1000f, zoom = 2.5f)!!
    // A4 in points, as PdfRenderer reports it.
    val t = p.transform(pageW, pageH, pointsWidth = 595, pointsHeight = 842)
    fun toPixelX(point: Float) = point * t.scaleX + t.translateX
    fun toPixelY(point: Float) = point * t.scaleY + t.translateY
    val unitsPerPointX = pageW / 595f
    val unitsPerPointY = pageH / 842f
    // The point under the region's top-left is pixel 0, 0 ...
    assertEquals(0f, toPixelX(p.regionLeft / unitsPerPointX), 1e-2f)
    assertEquals(0f, toPixelY(p.regionTop / unitsPerPointY), 1e-2f)
    // ... and the bottom-right lands on the last pixel the picture uses.
    assertEquals(p.widthPx.toFloat(), toPixelX(p.regionRight / unitsPerPointX), 1e-2f)
    assertEquals(p.heightPx.toFloat(), toPixelY(p.regionBottom / unitsPerPointY), 1e-2f)
    // One page unit is `scale` px, so a point is `unitsPerPoint * scale` px.
    assertEquals(unitsPerPointX * p.scale, t.scaleX, 1e-2f)
  }

  @Test
  fun transformMapsTheWholePageToItselfWhenTheRegionIsTheWholePage() {
    val p = PdfDetail.Plan()
    assertTrue(p.compute(0f, 0f, pageW, pageH, pageW, pageH, zoom = 0.5f, capWidth = 1050, capHeight = 1485))
    val t = p.transform(pageW, pageH, 595, 842)
    assertEquals(0f, t.translateX, 1e-3f)
    assertEquals(0f, t.translateY, 1e-3f)
    assertEquals(1050f / 595f, t.scaleX, 1e-3f)
    assertEquals(1485f / 842f, t.scaleY, 1e-3f)
  }

  @Test fun budgetCappedBackdropStillGetsADetail() {
    // The cache budget caps the backdrop at 2560 px though the bucket would be 4096: the backdrop
    // will not be re-rendered sharper, so the detail must cover for it.
    assertTrue(PdfDetail.needed(wantedWidth = 6000, backdropWidth = 2560, targetWidth = 2560))
    // Without the cap known, the same backdrop looks like it is about to be replaced.
    assertFalse(PdfDetail.needed(wantedWidth = 6000, backdropWidth = 2560))
  }
}
