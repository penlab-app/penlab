package dev.penlab.app.ink

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Memory rules for the sharp PDF page pictures in [PdfBackground], kept free of Android so they
 * can be unit-tested on the JVM.
 *
 * The bug they fix ("the page keeps going in and out of focus"): zoomed in, one sharp page could
 * be ~95 MB (4096 px wide, ARGB). The cache holds a third of the heap, so on many tablets the page
 * in view plus the neighbours made ahead of time did not fit: each prefetched neighbour pushed the
 * page in view out, it fell back to its blurry preview, was drawn sharp again (pushing a
 * neighbour out), the neighbour was made again... round and round. A page bigger than the whole
 * cache was dropped the moment it was stored and re-made forever.
 */

/** Widths come in steps of 512 px (up to 4096), so small zoom changes do not re-render. */
internal fun pdfBucketWidth(width: Int): Int = (((width + 511) / 512) * 512).coerceIn(512, 4096)

/** A4 portrait, used for the size guess when a page's shape is not known yet. */
internal const val PDF_DEFAULT_ASPECT = 1.4142f

/** How many sharp pages must fit in the cache at once (two in view plus one being scrolled to). */
internal const val PDF_PAGES_THAT_MUST_FIT = 3

/** Pages further than this from the ones in view are dropped before making neighbours ahead of time. */
internal const val PDF_KEEP_NEAR_PAGES = 3

/** Bytes of an ARGB_8888 picture [width] px wide of a page whose height/width is [aspect]. */
internal fun pdfBitmapBytes(width: Int, aspect: Float): Long {
  val a = if (aspect.isFinite() && aspect > 0f) aspect else PDF_DEFAULT_ASPECT
  val height = (width.toLong() * a).toLong().coerceAtLeast(1L)
  return width.toLong() * height * 4L
}

/**
 * The width to render a page at: the 512-px bucket of [wantedWidth], but never so wide that one
 * picture takes more than [perPageBudgetBytes] (so the pages in view always fit in the cache
 * together and none is thrown out the moment it is stored).
 */
internal fun pdfRenderWidth(wantedWidth: Int, aspect: Float, perPageBudgetBytes: Long): Int {
  val bucket = pdfBucketWidth(wantedWidth)
  val a = if (aspect.isFinite() && aspect > 0f) aspect else PDF_DEFAULT_ASPECT
  if (perPageBudgetBytes <= 0L) return 512
  val maxWidth = sqrt(perPageBudgetBytes / (4.0 * a)).toInt()
  val maxBucket = (maxWidth / 512) * 512
  return minOf(bucket, maxBucket.coerceAtLeast(512))
}

/**
 * Whether a page may be made ahead of time: only if it fits beside what is already cached and
 * already being made ([cachedBytes] + [reservedBytes]), so it never pushes out the page in view.
 */
internal fun pdfPrefetchFits(cachedBytes: Long, reservedBytes: Long, incomingBytes: Long, maxBytes: Long): Boolean =
  cachedBytes + reservedBytes + incomingBytes <= maxBytes

/** Cached pages too far from [around] to be worth keeping once neighbours are being made. */
internal fun pdfPagesToDrop(cachedPages: Collection<Int>, around: Int, keepNear: Int = PDF_KEEP_NEAR_PAGES): List<Int> =
  cachedPages.filter { abs(it - around) > keepNear }
