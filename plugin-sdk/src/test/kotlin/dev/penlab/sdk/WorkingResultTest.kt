package dev.penlab.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkingResultTest {
  @Test
  fun aWorkingResultRoundTrips() {
    val back = WorkingResult.parse(WorkingResult("task-1", "Drawing the diagram").toJson())!!
    assertEquals("task-1", back.task)
    assertEquals("Drawing the diagram", back.label)
  }

  @Test
  fun otherResultsAndBrokenOnesAreNotWorking() {
    assertNull(WorkingResult.parse(null))
    assertNull(WorkingResult.parse("not json"))
    assertNull(WorkingResult.parse("""{"type":"items","items":[]}"""))
    assertNull(WorkingResult.parse("""{"type":"working","task":"","label":"x"}"""))
    assertNull(WorkingResult.parse("""{"type":"working","task":"t","label":"   "}"""))
    assertNull(WorkingResult.parse("""{"type":"working","task":"${"t".repeat(65)}","label":"x"}"""))
    assertNull(WorkingResult.parse("""{"type":"working","task":"t","label":"${"x".repeat(61)}"}"""))
    assertNull(WorkingResult.parse("""{"type":"working","task":"t","label":"a\u0007b"}"""))
  }

  @Test
  fun theWorkResultRequestCarriesTheTask() {
    val request = PluginRequest.fromJson(PluginRequest.workResult("task-9"))
    assertEquals(PenLabBridge.CAP_WORK_RESULT, request.capabilityId)
    assertEquals("task-9", request.task)
    // Any other request has no task.
    assertNull(PluginRequest.fromJson(PluginRequest.mediaCommand(PenLabBridge.MEDIA_START)).task)
  }
}
