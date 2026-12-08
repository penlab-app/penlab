package dev.penlab.app.notes

import dev.penlab.app.ink.GhostPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The turn maths in PageTurn.kt, on plain boxes (the strokes' and items' own mapping needs Android
 * classes that are stubs in local tests). [turn] mirrors turnContent: page by middle, plan, then
 * page-local placement plus the move from the old page top to the new one.
 */
class PageTurnTest {
  private val w = 2100f // A4 in page units (10 per mm)
  private val h = 2970f
  private val gap = 120f

  /** One notebook state: its page shape, page count, content (global boxes) and turn record. */
  private data class Book(val width: Float, val height: Float, val count: Int, val boxes: List<TurnBox>, val record: TurnRecord?) {
    fun pitch(gap: Float) = height + gap
  }

  private fun turn(book: Book): Book {
    val oldPitch = book.pitch(gap)
    val newWidth = book.height
    val newHeight = book.width
    val newPitch = newHeight + gap
    val pageOf = book.boxes.map { turnPageOf(it.centerY, oldPitch, book.count) }
    val perPage = List(book.count) { page ->
      book.boxes.indices.filter { pageOf[it] == page }.map { local(book.boxes[it], page * oldPitch) }
    }
    val plan = planTurn(perPage, book.width, book.height, newWidth, newHeight, gap, book.record)
    val moved = book.boxes.mapIndexed { i, b ->
      val page = pageOf[i]
      val p = plan.placements[page]
      fun y(v: Float) = (p.scale.toDouble() * (v - page * oldPitch.toDouble()) + p.dy + page * newPitch.toDouble()).toFloat()
      fun x(v: Float) = (p.scale.toDouble() * v + p.dx).toFloat()
      TurnBox(x(b.left), y(b.top), x(b.right), y(b.bottom))
    }
    return Book(newWidth, newHeight, book.count, moved, plan.record)
  }

  private fun local(b: TurnBox, top: Float) = TurnBox(b.left, b.top - top, b.right, b.bottom - top)

  private fun box(page: Int, pitch: Float, left: Float, top: Float, right: Float, bottom: Float) =
    TurnBox(left, page * pitch + top, right, page * pitch + bottom)

  /** Every box on the paper of the page its middle was on before, and the ghost rule adds nothing. */
  private fun assertOnPages(before: Book, after: Book) {
    val newPitch = after.pitch(gap)
    val centres = after.boxes.map { it.centerY }
    assertEquals(after.count, GhostPage.repairedCount(after.count, newPitch, centres.asSequence()))
    after.boxes.forEachIndexed { i, b ->
      val page = turnPageOf(before.boxes[i].centerY, before.pitch(gap), before.count)
      assertEquals("box $i stays on page $page", page, turnPageOf(b.centerY, newPitch, after.count))
      val paper = TurnBox(0f, page * newPitch, after.width, page * newPitch + after.height)
      assertTrue("box $i $b is on its page $paper", b.isInside(paper, TURN_FIT_SLACK))
    }
  }

  private fun assertSameBoxes(expected: List<TurnBox>, actual: List<TurnBox>, tolerance: Float) {
    assertEquals(expected.size, actual.size)
    expected.zip(actual).forEach { (e, a) ->
      assertEquals(e.left, a.left, tolerance)
      assertEquals(e.top, a.top, tolerance)
      assertEquals(e.right, a.right, tolerance)
      assertEquals(e.bottom, a.bottom, tolerance)
    }
  }

  @Test
  fun qaRepro_inkNearTheBottomOfPortraitPagesStaysOnItsPagesAndComesBackExactly() {
    val pitch = h + gap
    // Three portrait pages, each with writing from the top down to near the bottom edge.
    val boxes = (0 until 3).flatMap { page ->
      listOf(box(page, pitch, 150f, 200f, 1900f, 600f), box(page, pitch, 150f, 2600f, 1950f, 2900f))
    }
    val portrait = Book(w, h, 3, boxes, null)
    val landscape = turn(portrait)
    assertEquals(3, landscape.count)
    assertOnPages(portrait, landscape)

    val back = turn(landscape)
    assertEquals(3, back.count)
    assertOnPages(landscape, back)
    assertSameBoxes(boxes, back.boxes, 0.01f)
  }

  @Test
  fun aPageWhoseContentFitsTheTurnedPageIsNotMoved() {
    val portrait = Book(w, h, 2, listOf(TurnBox(100f, 100f, 1800f, 1500f)), null)
    val plan = planTurn(listOf(listOf(TurnBox(100f, 100f, 1800f, 1500f)), emptyList()), w, h, h, w, gap, null)
    assertTrue(plan.placements.all { it.isIdentity })
    assertSameBoxes(portrait.boxes, turn(portrait).boxes, 0f)
  }

  @Test
  fun aFullPortraitPageShrinksAboutTheTopLeftCornerToFitTheLandscapePage() {
    val content = TurnBox(150f, 200f, 1950f, 2900f)
    val p = fitPlacement(content, h, w)
    assertEquals(w / 2900f, p.scale, 1e-6f)
    assertEquals(0f, p.dx, 0f)
    assertEquals(0f, p.dy, 0f)
    assertEquals(w, p.mapY(content.bottom), 0.01f)
  }

  @Test
  fun contentHangingOffTheLeftEdgeIsMovedOntoTheTurnedPage() {
    val p = fitPlacement(TurnBox(-50f, 100f, 2000f, 2900f), h, w)
    val placed = p.map(TurnBox(-50f, 100f, 2000f, 2900f))
    assertTrue(placed.isInside(TurnBox(0f, 0f, h, w), 0.01f))
  }

  @Test
  fun aNotebookMadeLandscapeTurnsToPortraitWithInkAcrossTheWholeWidthOnThePaper() {
    val pitch = w + gap
    val boxes = listOf(box(0, pitch, 100f, 100f, 2900f, 600f), box(1, pitch, 2400f, 1500f, 2950f, 2000f))
    val landscape = Book(h, w, 2, boxes, null)
    val portrait = turn(landscape)
    assertOnPages(landscape, portrait)
    assertSameBoxes(boxes, turn(portrait).boxes, 0.01f)
  }

  @Test
  fun inkAddedWhileTurnedWhereTheOldShapeHasNoRoomIsFittedInsteadOfLeftOffThePaper() {
    val pitch = h + gap
    val portrait = Book(w, h, 2, listOf(box(0, pitch, 150f, 200f, 1950f, 2900f), box(1, pitch, 150f, 200f, 1950f, 600f)), null)
    val landscape = turn(portrait)
    // Write in the right part of landscape page 0, which the shrunk portrait page left empty.
    val lPitch = landscape.pitch(gap)
    val written = landscape.copy(boxes = landscape.boxes + box(0, lPitch, 2400f, 300f, 2900f, 800f))
    val back = turn(written)
    assertEquals(2, back.count)
    assertOnPages(written, back)
    // Page 1 was not touched while turned, so it comes back exactly.
    assertSameBoxes(listOf(portrait.boxes[1]), listOf(back.boxes[1]), 0.01f)
  }

  @Test
  fun inkInTheGapUnderTheLastPageIsBroughtOntoThePageAndRestoredOnTheWayBack() {
    val pitch = h + gap
    // Middle in the gap under page 1 (the last page): it belongs to page 1.
    val boxes = listOf(box(0, pitch, 100f, 100f, 900f, 400f), box(1, pitch, 300f, 2950f, 900f, 3060f))
    val portrait = Book(w, h, 2, boxes, null)
    val landscape = turn(portrait)
    assertOnPages(portrait, landscape)
    val back = turn(landscape)
    assertEquals(2, GhostPage.repairedCount(2, pitch, back.boxes.map { it.centerY }.asSequence()))
    assertSameBoxes(boxes, back.boxes, 0.01f)
  }

  @Test
  fun twentyRoundTripsDoNotDrift() {
    val pitch = h + gap
    val boxes = (0 until 12).map { page -> box(page, pitch, 120f + page, 150f, 1980f, 2930f - page) }
    var book = Book(w, h, 12, boxes, null)
    repeat(40) { book = turn(book) }
    assertEquals(w, book.width, 0f)
    assertSameBoxes(boxes, book.boxes, 0.05f)
  }

  @Test
  fun aRecordFromADifferentPageCountIsIgnoredAndThePageIsFittedAgain() {
    val record = TurnRecord(h, w, listOf(TurnedPage(PagePlacement(0.5f, 0f, 0f), PagePlacement(2f, 0f, 0f), TurnBox(0f, 0f, 2900f, 2000f))))
    val plan = planTurn(listOf(listOf(TurnBox(100f, 100f, 1400f, 1000f)), emptyList()), w, h, h, w, gap, record)
    assertTrue(plan.placements[0].isIdentity)
  }

  @Test
  fun recordSurvivesEncodeAndDecodeExactly() {
    val record = TurnRecord(
      2100f,
      2970f,
      listOf(
        TurnedPage(PagePlacement(0.7241379f, 12.5f, -3f), PagePlacement(1.3809524f, -17.261906f, 4.142857f), TurnBox(150f, 200f, 1950f, 2900f)),
        TurnedPage.UNTOUCHED,
        TurnedPage(PagePlacement.IDENTITY, PagePlacement.IDENTITY, TurnBox(1f, 2f, 3f, 4f)),
      ),
    )
    assertEquals(record, TurnRecord.decode(record.encode()))
  }

  @Test
  fun damagedRecordsReadAsNone() {
    assertNull(TurnRecord.decode(null))
    assertNull(TurnRecord.decode(""))
    assertNull(TurnRecord.decode("v2;1;2;"))
    assertNull(TurnRecord.decode("v1;2100;2970;1,2"))
    assertNull(TurnRecord.decode("v1;2100;2970;0,0,0,1,0,0"))
    assertNotNull(TurnRecord.decode("v1;2100.0;2970.0;"))
  }
}
