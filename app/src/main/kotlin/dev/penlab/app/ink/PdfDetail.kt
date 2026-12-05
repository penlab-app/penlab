package dev.penlab.app.ink

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The maths for the PDF "detail" layer, kept apart from Android so it can be unit-tested.
 *
 * A whole-page picture is capped at 4096 px wide (a full page at that size is already ~95 MB), so
 * zoomed far in, the canvas would only enlarge it and small print goes blocky. PDF viewers fix
 * this by also drawing just the part of the page that is on screen, at screen resolution. This
 * object decides when that is needed, which part to draw, and how the PDF renderer must scale and
 * shift the page to put exactly that part into a view-sized bitmap.
 *
 * Everything here is in "page units" (the canvas's own units) measured from the page's top-left
 * corner, so it stays right when pages are inserted above it.
 */
object PdfDetail {
  /** The widest whole-page picture [PdfBackground] makes. Past this it cannot get sharper. */
  const val MAX_BACKDROP_WIDTH = 4096

  /** Extra page drawn beyond each screen edge, so a small pan needs no new render. */
  const val MARGIN = 0.05f

  /** The detail buffers are the view size plus the margin on both sides. */
  fun bufferSize(viewPx: Int): Int = ceil(viewPx * (1f + 2f * MARGIN)).toInt().coerceAtLeast(1)

  /** Re-render when the zoom is off by more than this much either way. */
  private const val SCALE_TOLERANCE = 1.1f

  /** The backdrop counts as too soft once the page is shown this much wider than it is. */
  private const val SOFT_BY = 1.15f

  /**
   * The width a whole-page picture is rendered at for a page shown [width] px wide: steps of
   * 512 px up to the cap, so small zoom changes do not re-render.
   */
  fun bucket(width: Int): Int = (((width + 511) / 512) * 512).coerceIn(512, MAX_BACKDROP_WIDTH)

  /** A cached whole-page picture is kept while it is at least this fraction of the wanted bucket. */
  const val KEEP_BACKDROP = 0.8f

  /**
   * Whether a detail layer is worth making for a page shown [wantedWidth] px wide over a
   * whole-page picture [backdropWidth] px wide (0 = none yet). Only when the backdrop is too
   * soft AND will not be replaced by a sharper one: [PdfBackground] keeps a picture that is at
   * least [KEEP_BACKDROP] of the wanted bucket, so a 3584 px one stays at a 4096 cap and the
   * detail has to cover for it, while a 2048 px one is about to be re-rendered and a second
   * render of the same page would be wasted work. [targetWidth] is the width the backdrop is
   * rendered at for this view: [bucket] normally, less when the cache budget caps it (several
   * pages must fit in memory together), and then the detail has to cover for the cap too.
   */
  fun needed(wantedWidth: Int, backdropWidth: Int, targetWidth: Int = bucket(wantedWidth)): Boolean =
    backdropWidth > 0 &&
      wantedWidth > backdropWidth * SOFT_BY &&
      backdropWidth >= targetWidth * KEEP_BACKDROP

  /** How a PDF page's points map to the pixels of a detail bitmap: pixel = point * scale + translate. */
  class Transform(val scaleX: Float, val scaleY: Float, val translateX: Float, val translateY: Float)

  /**
   * What to draw for one view: the part of the page that must be sharp ([needed]) and the
   * slightly larger part actually rendered ([region]), at [scale] pixels per page unit.
   * Mutable so the canvas can reuse one instance every frame instead of allocating.
   */
  class Plan {
    var neededLeft = 0f; var neededTop = 0f; var neededRight = 0f; var neededBottom = 0f
    var regionLeft = 0f; var regionTop = 0f; var regionRight = 0f; var regionBottom = 0f
    var scale = 0f
    var widthPx = 0; var heightPx = 0

    /**
     * Fills the plan for a view showing the page area [visLeft..visRight] x [visTop..visBottom]
     * (page units from the page's corner) at [zoom] screen px per unit, for buffers of
     * [capWidth] x [capHeight] px. False if none of the page is visible.
     */
    fun compute(
      visLeft: Float, visTop: Float, visRight: Float, visBottom: Float,
      pageWidth: Float, pageHeight: Float, zoom: Float, capWidth: Int, capHeight: Int,
    ): Boolean {
      neededLeft = max(visLeft, 0f); neededTop = max(visTop, 0f)
      neededRight = min(visRight, pageWidth); neededBottom = min(visBottom, pageHeight)
      val w = neededRight - neededLeft
      val h = neededBottom - neededTop
      if (w <= 0f || h <= 0f || zoom <= 0f || capWidth <= 0 || capHeight <= 0) return false
      // Full screen sharpness, unless the buffer is too small for it (a turned view shows a
      // bigger upright rectangle of page): then a little softer beats not covering the screen.
      scale = min(zoom, min(capWidth / w, capHeight / h))
      // The margin shrinks first if the buffer has no room for it.
      val marginX = min(MARGIN * w, max(0f, capWidth / scale - w) / 2f)
      val marginY = min(MARGIN * h, max(0f, capHeight / scale - h) / 2f)
      regionLeft = max(neededLeft - marginX, 0f); regionTop = max(neededTop - marginY, 0f)
      regionRight = min(neededRight + marginX, pageWidth); regionBottom = min(neededBottom + marginY, pageHeight)
      widthPx = ceil((regionRight - regionLeft) * scale).toInt().coerceIn(1, capWidth)
      heightPx = ceil((regionBottom - regionTop) * scale).toInt().coerceIn(1, capHeight)
      return true
    }

    /**
     * Is this plan sharper than a whole-page picture [backdropWidth] px wide for a page that is
     * [pageWidth] units wide? A turned view can force a softer scale than the screen has; then
     * the backdrop is better and the detail should not be drawn over it.
     */
    fun isSharperThan(backdropWidth: Int, pageWidth: Float): Boolean = scale * pageWidth > backdropWidth

    fun copyFrom(o: Plan) {
      neededLeft = o.neededLeft; neededTop = o.neededTop; neededRight = o.neededRight; neededBottom = o.neededBottom
      regionLeft = o.regionLeft; regionTop = o.regionTop; regionRight = o.regionRight; regionBottom = o.regionBottom
      scale = o.scale; widthPx = o.widthPx; heightPx = o.heightPx
    }

    /** Does this plan's rendered region contain everything [other] needs sharp? */
    fun covers(other: Plan): Boolean =
      regionLeft <= other.neededLeft + EPS && regionTop <= other.neededTop + EPS &&
        regionRight >= other.neededRight - EPS && regionBottom >= other.neededBottom - EPS

    /**
     * Whether a detail made for this plan can still stand in for [wanted]: it covers the visible
     * part and was rendered at about the right zoom. If so, nothing needs to be done.
     */
    fun isGoodEnoughFor(wanted: Plan): Boolean {
      val ratio = scale / wanted.scale
      return covers(wanted) && ratio <= SCALE_TOLERANCE && ratio >= 1f / SCALE_TOLERANCE
    }

    /**
     * The transform for PdfRenderer.Page.render. The page is [pageWidth] x [pageHeight] units on
     * the canvas and [pointsWidth] x [pointsHeight] points in the file; the bitmap holds exactly
     * [region], [widthPx] x [heightPx] px. A point becomes units (x units-per-point), then
     * pixels relative to the region's corner (x px-per-unit).
     */
    fun transform(pageWidth: Float, pageHeight: Float, pointsWidth: Int, pointsHeight: Int): Transform {
      val pxPerUnitX = widthPx / (regionRight - regionLeft)
      val pxPerUnitY = heightPx / (regionBottom - regionTop)
      return Transform(
        scaleX = pxPerUnitX * pageWidth / pointsWidth,
        scaleY = pxPerUnitY * pageHeight / pointsHeight,
        translateX = -regionLeft * pxPerUnitX,
        translateY = -regionTop * pxPerUnitY,
      )
    }

    private companion object {
      /** A tiny slack so float noise in an unchanged view never counts as "not covered". */
      const val EPS = 1e-3f
    }
  }
}
