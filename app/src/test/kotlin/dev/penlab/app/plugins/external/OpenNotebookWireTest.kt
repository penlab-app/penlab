package dev.penlab.app.plugins.external

import dev.penlab.app.ink.PageStyle
import dev.penlab.app.notes.NotebookInfo
import dev.penlab.app.notes.NotebookKind
import dev.penlab.plugin.Result as HostResult
import dev.penlab.sdk.OpenNotebookTarget
import dev.penlab.sdk.PenLabBridge
import dev.penlab.sdk.PluginResult as WireResult
import dev.penlab.sdk.ResultCodec
import dev.penlab.sdk.ResultFile
import dev.penlab.sdk.ResultItem
import dev.penlab.sdk.SdkStroke
import dev.penlab.sdk.StrokeFamily
import dev.penlab.sdk.WireFormatException
import java.io.File
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenNotebookWireTest {

  private fun memoryFiles(encoded: Map<String, ResultFile>): ResultFiles =
    object : ResultFiles {
      override fun readBytes(name: String, maxBytes: Long): ByteArray? =
        (encoded[name] as? ResultFile.Bytes)?.bytes
      override fun copyTo(name: String, target: File): Boolean = false
      override fun close() {}
    }

  @Test
  fun openNotebookResultRoundTripsThroughCodecAndResultMapper() {
    val stroke = SdkStroke(
      xs = floatArrayOf(16f, 194f),
      ys = floatArrayOf(28f, 28f),
      pressures = floatArrayOf(),
      times = longArrayOf(),
      tool = "PEN",
      argb = 0xFF1E2229.toInt(),
      widthMm = 0.4f,
      family = StrokeFamily.BALLPOINT,
    )
    val wire = WireResult.OpenNotebook(
      OpenNotebookTarget(
        notebookId = null,
        folder = "  Private / 2026 / 12 ",
        title = "2026-12-05\n",
        createIfMissing = true,
        pageIndex = 0,
        pageStyle = "DOTTED",
        landscape = false,
        items = listOf(ResultItem.text("Saturday, 5 December 2026", 16f, 16f, 194f, 24f)),
        strokes = listOf(stroke),
      )
    )

    val encoded = ResultCodec.encode(wire)
    val decoded = ResultCodec.decode(encoded.json) as WireResult.OpenNotebook
    assertEquals(0, decoded.target.pageIndex)
    assertEquals(PenLabBridge.FILE_RESULT_STROKES, decoded.target.strokesName)

    val mapped = ResultMapper.toResult(decoded, memoryFiles(encoded.files), "Demo") as HostResult.OpenNotebook
    assertEquals("Private/2026/12", mapped.folder)
    assertEquals("2026-12-05", mapped.title)
    assertEquals("DOTTED", mapped.pageStyle)
    assertTrue(mapped.createIfMissing)
    assertEquals(1, mapped.items.size)
    assertEquals(1, mapped.strokes.size)
  }

  @Test(expected = WireFormatException::class)
  fun openNotebookWithoutIdOrTitleIsRejectedAsMalformed() {
    val wire = WireResult.OpenNotebook(OpenNotebookTarget(notebookId = null, folder = "Private", title = "   "))
    ResultMapper.toResult(wire, memoryFiles(emptyMap()), "Demo")
  }

  @Test
  fun folderNotebooksJsonIncludesOnlyMetadataWithinFolderRoot() {
    val books = listOf(
      NotebookInfo("a", "2026-12-05", "Private/2026/12", NotebookKind.A4, PageStyle.DOTTED, 2, emptyList(), 10L, 200L),
      NotebookInfo("b", "Root note", "Private", NotebookKind.A4, PageStyle.BLANK, 1, emptyList(), 10L, 100L),
      NotebookInfo("c", "Other", "PrivateExtra", NotebookKind.A4, PageStyle.BLANK, 1, emptyList(), 10L, 300L),
      NotebookInfo("d", "Math", "Courses/Math", NotebookKind.A4, PageStyle.GRID, 5, emptyList(), 10L, 400L),
    )

    val arr = JSONArray(ScreenLaunch.buildFolderNotebooksJson(books, "Private"))
    assertEquals(2, arr.length())
    val ids = (0 until arr.length()).map { arr.getJSONObject(it).getString("id") }.toSet()
    assertEquals(setOf("a", "b"), ids)

    val first = arr.getJSONObject(0)
    assertEquals(setOf("id", "title", "folder", "pageCount", "modified"), first.keys().asSequence().toSet())
  }

  @Test
  fun pluginRowFlagsReadsFolderNotebooksForSettingsAndConsent() {
    val m = (ManifestParser.parse(
      """{"id":"org.example.planner","name":"Planner","apiVersion":2,"capabilities":[
        {"kind":"screen","id":"home","label":"Planner","activity":".HomeActivity","placement":"folderMenu","inputs":["folderNotebooks"]}
      ]}"""
    ) as ManifestParse.Ok).manifest
    val row = PluginRows.row(DiscoveredPlugin("org.example.planner", ".Svc", m, null, trusted = false), enabled = false, switchedOff = false)
    assertTrue(row.readsFolderNotebooks)

    val plainManifest = (ManifestParser.parse(
      """{"id":"org.example.plain","name":"Plain","apiVersion":2,"capabilities":[
        {"kind":"screen","id":"home","label":"Plain","activity":".HomeActivity","placement":"moreMenu"}
      ]}"""
    ) as ManifestParse.Ok).manifest
    val plainRow = PluginRows.row(DiscoveredPlugin("org.example.plain", ".Svc", plainManifest, null, trusted = false), enabled = false, switchedOff = false)
    assertFalse(plainRow.readsFolderNotebooks)
  }
}
