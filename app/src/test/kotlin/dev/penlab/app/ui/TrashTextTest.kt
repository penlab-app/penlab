package dev.penlab.app.ui

import dev.penlab.app.ink.PageStyle
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.app.notes.TrashedNotebook
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashTextTest {
  private val zone = ZoneId.of("UTC")
  private val now = ZonedDateTime.of(2026, 11, 28, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
  private fun daysAgo(days: Long) = now - days * 24L * 60 * 60 * 1000

  private fun item(
    kind: NotebookKind = NotebookKind.A4,
    pdf: Boolean = false,
    pages: Int = 12,
    folder: String = "",
    trashedAt: Long? = null,
  ) = TrashedNotebook(
    NotebookInfo("id", "T", folder, kind, PageStyle.BLANK, pages, emptyList(), 0L, 0L, pdfPages = if (pdf) listOf(0) else emptyList()),
    trashedAt,
  )

  @Test
  fun countReadsNaturally() {
    assertEquals("1 notebook in the trash", trashCountLabel(1))
    assertEquals("3 notebooks in the trash", trashCountLabel(3))
  }

  @Test
  fun deletedLabelUsesDaysThenADate() {
    assertEquals("Deleted today", deletedLabel(now, daysAgo(0), zone, Locale.ENGLISH))
    assertEquals("Deleted yesterday", deletedLabel(now, daysAgo(1), zone, Locale.ENGLISH))
    assertEquals("Deleted 3 days ago", deletedLabel(now, daysAgo(3), zone, Locale.ENGLISH))
    assertEquals("Deleted 18 Nov", deletedLabel(now, daysAgo(10), zone, Locale.ENGLISH))
    assertEquals("", deletedLabel(now, null, zone, Locale.ENGLISH))
  }

  @Test
  fun metaNamesKindPagesFolderAndWhen() {
    assertEquals("Notebook · 12 pages · from Mechanics › Lectures · Deleted 3 days ago", trashMeta(item(folder = "Mechanics/Lectures", trashedAt = daysAgo(3)), now, zone, Locale.ENGLISH))
    assertEquals("PDF · 1 page", trashMeta(item(pdf = true, pages = 1), now, zone, Locale.ENGLISH))
    assertEquals("Canvas", trashMeta(item(kind = NotebookKind.INFINITE), now, zone, Locale.ENGLISH))
  }

  @Test
  fun restoredMessageSaysWhereItWent() {
    assertEquals("Restored “T” to Notebooks.", restoredMessage("T", "", false))
    assertEquals("Restored “T” to Lectures.", restoredMessage("T", "Mechanics/Lectures", false))
    assertTrue(restoredMessage("T", "", true).contains("folder is no longer there"))
  }

  @Test
  fun confirmationsAgreeWithTheCount() {
    assertTrue(emptyTrashBody(1).startsWith("The notebook"))
    assertTrue(emptyTrashBody(4).startsWith("All 4 notebooks"))
    assertEquals("Delete “Lecture 1” for good?", deleteForeverTitle("Lecture 1"))
  }
}
