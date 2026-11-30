package dev.penlab.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfCacheBudgetTest {
  private val mb = 1024L * 1024L

  @Test
  fun bucketsRoundUpIn512StepsWithinLimits() {
    assertEquals(512, pdfBucketWidth(10))
    assertEquals(1024, pdfBucketWidth(513))
    assertEquals(4096, pdfBucketWidth(9000))
  }

  @Test
  fun renderWidthIsCappedSoThreePagesFitTheCache() {
    // A 170 MB cache (third of a 512 MB heap): ~56 MB a page. A 4096-wide A4 page is ~95 MB: too big.
    val perPage = 170 * mb / PDF_PAGES_THAT_MUST_FIT
    val w = pdfRenderWidth(8000, PDF_DEFAULT_ASPECT, perPage)
    assertTrue("width $w", w < 4096)
    assertTrue(pdfBitmapBytes(w, PDF_DEFAULT_ASPECT) <= perPage)
    assertEquals(0, w % 512)
    // Plenty of room: the full bucket.
    assertEquals(2048, pdfRenderWidth(1800, PDF_DEFAULT_ASPECT, 1000 * mb))
    // Never below the smallest bucket, even with a tiny budget.
    assertEquals(512, pdfRenderWidth(4000, PDF_DEFAULT_ASPECT, 1 * mb))
  }

  @Test
  fun aPageNeverExceedsTheWholeCache() {
    // The old loop: a picture bigger than the cache was dropped on storing and re-made forever.
    for (cacheMb in listOf(64L, 85L, 128L, 170L, 256L)) {
      val max = cacheMb * mb
      val w = pdfRenderWidth(4096, PDF_DEFAULT_ASPECT, max / PDF_PAGES_THAT_MUST_FIT)
      assertTrue(PDF_PAGES_THAT_MUST_FIT * pdfBitmapBytes(w, PDF_DEFAULT_ASPECT) <= max)
    }
  }

  @Test
  fun prefetchOnlyWhenItFitsBesideWhatIsCachedAndPending() {
    assertTrue(pdfPrefetchFits(cachedBytes = 50 * mb, reservedBytes = 20 * mb, incomingBytes = 30 * mb, maxBytes = 100 * mb))
    assertFalse(pdfPrefetchFits(cachedBytes = 50 * mb, reservedBytes = 20 * mb, incomingBytes = 31 * mb, maxBytes = 100 * mb))
  }

  @Test
  fun farPagesAreDroppedNearOnesKept() {
    assertEquals(listOf(1, 20), pdfPagesToDrop(listOf(1, 7, 10, 13, 20), around = 10).sorted())
  }
}
