package dev.penlab.app.plugins.host

import dev.penlab.app.ink.MediaMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The host's session state: what a plugin's calls do, and what the pen-up stamp then reads. */
class MediaSessionsTest {
  private var now = 100_000L
  private var changes = 0
  private val sessions = MediaSessions(clock = { now }, onChange = { changes++ })
  private val persisted = ArrayList<List<String>>()

  private fun open(id: String = "nb", recordings: List<String> = emptyList()) = sessions.bindNotebook(MediaSessions.NotebookBinding(id, recordings) { persisted += it })

  @Test
  fun startingReturnsTheIndexAndStoresTheRefOnceInOrder() {
    open(recordings = listOf("old1", "old2"))
    assertEquals(2, sessions.started("p", "content://rec/1", now))
    sessions.level("p", 0.3f) // a recording that really ran (a start that reports nothing and stops at once is dropped: see below)
    assertEquals(listOf(listOf("old1", "old2", "content://rec/1")), persisted)
    sessions.stopped("p")
    assertEquals(3, sessions.started("p", "content://rec/2", now))
    assertEquals(listOf("old1", "old2", "content://rec/1", "content://rec/2"), persisted.last())
  }

  @Test
  fun startingTheSameRefAgainReusesTheIndexAndWritesNothingNew() {
    open(recordings = listOf("a"))
    assertEquals(0, sessions.started("p", "a", now))
    assertTrue(persisted.isEmpty()) // nothing changed in the list: nothing to persist
  }

  @Test
  fun noNotebookOpenMeansMinusOneAndNoSession() {
    assertEquals(-1, sessions.started("p", "ref", now))
    assertNull(sessions.session)
  }

  @Test
  fun anUnstorableRefIsRefusedWithoutTouchingTheList() {
    open(recordings = listOf("a"))
    assertEquals(-1, sessions.started("p", "bad\u001Fref", now))
    assertEquals(-1, sessions.started("p", "", now))
    assertNull(sessions.session)
    assertTrue(persisted.isEmpty())
  }

  /** Steps the watch [seconds] times with [levelsPerSecond] levels in between; the recording it ended, if any. */
  private fun run(seconds: Int, levelsPerSecond: Int): MediaSession? {
    repeat(seconds) {
      repeat(levelsPerSecond) { now += 100; sessions.level("p", 0.2f) }
      sessions.tick()?.let { return it }
    }
    return null
  }

  @Test
  fun aRecordingWhosePluginDiedEndsWithinTenSeconds() {
    open()
    sessions.started("p", "r1", now)
    assertNull(run(3600, 10))
    assertEquals("r1", run(10, 0)?.ref)
    assertNull(sessions.session)
    assertEquals(MediaMark.NONE, sessions.markFor("nb") { 0L }) // no ink is stamped with a time that does not exist
    assertEquals(1, sessions.started("p", "r2", now)) // and recording works again
  }

  @Test
  fun aPauseOrAPluginWithoutLevelsIsNotADeadOne() {
    open()
    sessions.started("p", "r1", now)
    assertNull(run(60, 0)) // never sent a level
    run(2, 10)
    sessions.paused("p", now)
    assertNull(run(600, 0))
    sessions.resumed("p", now)
    assertNull(run(3, 0)) // the microphone takes a moment
    assertNull(run(60, 10))
  }

  @Test
  fun aRecordingGivenUpTooEarlyComesBackWithItsTime() {
    open()
    sessions.started("p", "r1", now)
    run(5, 10)
    val before = sessions.elapsedMs()
    assertNotNull(run(10, 0))
    now += 1_000
    sessions.level("p", 0.2f)
    assertEquals("r1", sessions.session!!.ref)
    assertEquals(before + 1_000, sessions.elapsedMs())
    assertNull(run(60, 10))
  }

  @Test
  fun anAnsweredStopEndsOnlyTheRecordingItWasFor() {
    open()
    sessions.started("p", "r1", now)
    val first = sessions.session!!
    sessions.paused("p", now) // the same recording, a new snapshot
    sessions.endLocally(first)
    assertNull(sessions.session)
    sessions.started("p", "r2", now)
    sessions.endLocally(first)
    assertEquals("r2", sessions.session!!.ref)
  }

  @Test
  fun onlyOnePluginRecordsAtATime() {
    open()
    assertEquals(0, sessions.started("p1", "r1", now))
    assertEquals(-1, sessions.started("p2", "r2", now))
    assertEquals("p1", sessions.session!!.pluginId)
    assertEquals(listOf("r1"), persisted.single()) // the refused one was not stored
    assertEquals(1, sessions.started("p1", "r1b", now)) // the same plugin may start over
  }

  @Test
  fun aStartInTheFutureOrLongAgoIsClampedToNow() {
    open()
    sessions.started("p", "a", now + 60_000)
    assertEquals(now, sessions.session!!.timeline.startMs)
    sessions.stopped("p")
    sessions.started("p", "b", now - 10 * 60_000)
    assertEquals(now, sessions.session!!.timeline.startMs)
    sessions.stopped("p")
    sessions.started("p", "c", now - 5_000)
    assertEquals(now - 5_000, sessions.session!!.timeline.startMs)
  }

  @Test
  fun pauseResumeStopOnlyAffectTheOwnersSession() {
    open()
    sessions.started("p", "r", now)
    sessions.paused("someone-else", now)
    assertFalse(sessions.session!!.paused)
    now += 3_000
    sessions.paused("p", now)
    assertTrue(sessions.session!!.paused)
    now += 7_000
    assertEquals(3_000L, sessions.elapsedMs()) // frozen while paused
    sessions.resumed("p", now)
    now += 1_000
    assertEquals(4_000L, sessions.elapsedMs())
    sessions.stopped("someone-else")
    assertNotNull(sessions.session)
    sessions.stopped("p")
    assertNull(sessions.session)
    assertEquals(0L, sessions.elapsedMs())
  }

  @Test
  fun aPluginsClockCannotRunAheadOfTheDevice() {
    open()
    sessions.started("p", "r", now)
    sessions.paused("p", now + 1_000_000) // clamped to now
    now += 2_000
    sessions.resumed("p", now)
    assertEquals(0L, sessions.elapsedMs()) // paused at start, resumed 2 s later
  }

  @Test
  fun strokesAreStampedFromTheLiveSessionOfTheirNotebook() {
    open("nb", listOf("older"))
    sessions.started("p", "r", now) // index 1
    now += 20_000
    var asked = 0
    val mark = sessions.markFor("nb") { asked++; 2_000L }
    assertEquals(1, asked)
    assertEquals(1, MediaMark.recording(mark))
    assertEquals(18_000L, MediaMark.positionMs(mark))
    assertEquals(MediaMark.NONE, sessions.markFor("other-notebook") { 0L })
  }

  @Test
  fun theStrokeDurationIsNotAskedWhenNothingRecords() {
    open()
    var asked = 0
    assertEquals(MediaMark.NONE, sessions.markFor("nb") { asked++; 1L })
    assertEquals(0, asked) // nothing to stamp: not even the stroke's duration is computed
    sessions.started("p", "r", now)
    assertEquals(MediaMark.NONE, sessions.markFor("other") { asked++; 1L })
    assertEquals(0, asked)
  }

  @Test
  fun aPausedRecordingStampsNothingForNewStrokes() {
    open()
    sessions.started("p", "r", now)
    now += 5_000
    sessions.paused("p", now)
    now += 1_000
    assertEquals(MediaMark.NONE, sessions.markFor("nb") { 100L })
    now += 4_000
    sessions.resumed("p", now)
    assertEquals(MediaMark.NONE, sessions.markFor("nb") { 100L }) // 100 ms of drawing reaches back into the pause
    now += 200
    assertTrue(sessions.markFor("nb") { 100L } != MediaMark.NONE)
  }

  @Test
  fun closingTheNotebookStopsStampingButTheRecordingGoesOn() {
    open("nb")
    sessions.started("p", "r", now)
    sessions.unbindNotebook("nb")
    assertNotNull(sessions.session)
    sessions.started("p", "r2", now) // no notebook is open any more: refused
    assertEquals("r", sessions.session!!.ref)
    open("other")
    assertEquals(MediaMark.NONE, sessions.markFor("other") { 0L }) // the live session belongs to "nb"
  }

  @Test
  fun levelIsClampedAndThrottled() {
    open()
    sessions.started("p", "r", now)
    now += 100
    sessions.level("p", 0.4f)
    assertEquals(0.4f, sessions.level, 0f)
    now += 10
    sessions.level("p", 0.9f) // too soon: dropped
    assertEquals(0.4f, sessions.level, 0f)
    now += 100
    sessions.level("p", 7f)
    assertEquals(1f, sessions.level, 0f)
    now += 100
    sessions.level("p", Float.NaN)
    assertEquals(0f, sessions.level, 0f)
    now += 100
    sessions.level("not-the-owner", 0.5f)
    assertEquals(0f, sessions.level, 0f)
    sessions.stopped("p")
    assertEquals(0f, sessions.level, 0f)
  }

  @Test
  fun playbackIsKeptAndGarbageIsDropped() {
    open(recordings = listOf("a", "b", "c"))
    sessions.playbackPosition("p", 2, 12_000, true)
    val p = sessions.playback!!
    assertEquals(2, p.recordingIndex)
    assertEquals(12_000L, p.positionMs)
    assertTrue(p.playing)
    sessions.playbackPosition("p", -1, 5, true)
    sessions.playbackPosition("p", 1, -5, true)
    assertEquals(2, sessions.playback!!.recordingIndex)
    sessions.clearPlayback()
    assertNull(sessions.playback)
  }

  @Test
  fun listenersHearAboutEveryVisibleChange() {
    open()
    val before = changes
    sessions.started("p", "r", now)
    sessions.paused("p", now)
    sessions.paused("p", now) // already paused: nothing changed
    sessions.resumed("p", now)
    sessions.stopped("p")
    assertEquals(before + 4, changes)
  }

  @Test
  fun endLocallyClearsAHungSession() {
    open()
    sessions.started("p", "r", now)
    sessions.endLocally()
    assertNull(sessions.session)
    sessions.endLocally() // idempotent
  }

  @Test
  fun theSeekStartsALittleBeforeTheInk() {
    assertEquals(8_000L, MediaSessions.seekPosition(10_000))
    assertEquals(0L, MediaSessions.seekPosition(500))
  }

  @Test
  fun playbackForAnIndexTheNotebookDoesNotListIsDroppedUntilASeekAsksForIt() {
    // A notebook migrated from the older format: the plugin cannot match the ref, so it reports the index the seek carried.
    open(recordings = listOf("Recordings/Notes/a.m4a", "Recordings/Notes/b.m4a"))
    sessions.playbackPosition("p", 5, 1_000, true)
    assertNull(sessions.playback) // 5 is not in a 2-entry list
    sessions.noteSeek(5)
    sessions.playbackPosition("p", 5, 1_000, true)
    assertEquals(5, sessions.playback!!.recordingIndex)
    sessions.playbackPosition("p", 1, 2_000, true) // listed indices always count
    assertEquals(1, sessions.playback!!.recordingIndex)
    sessions.playbackPosition("p", -1, 2_000, true) // the old "unknown" report is no use for the glow
    assertEquals(1, sessions.playback!!.recordingIndex)
  }

  @Test
  fun aSeekWithoutAnIndexChangesNothing() {
    sessions.noteSeek(-1)
    sessions.playbackPosition("p", 0, 1, true)
    assertNull(sessions.playback)
  }

  @Test
  fun theLiveRecordingsIndexAlwaysCounts() {
    open(recordings = listOf("x"))
    sessions.started("p", "y", now) // index 1
    sessions.playbackPosition("p", 1, 500, false)
    assertEquals(1, sessions.playback!!.recordingIndex)
  }

  // ---- A start that never really happened (the plugin failed after saying "started") ---------------------

  @Test
  fun aFailedStartIsTakenOffTheListWhenItEndsQuicklyWithNoReports() {
    open(recordings = listOf("old"))
    sessions.started("p", "ghost", now)
    now += 3_000
    sessions.stopped("p")
    assertEquals(listOf(listOf("old", "ghost"), listOf("old")), persisted) // appended, then taken off again
    assertNull(sessions.session)
  }

  @Test
  fun aLevelReportMakesTheRecordingReal() {
    open()
    sessions.started("p", "real", now)
    sessions.level("p", 0.4f)
    now += 3_000
    sessions.stopped("p")
    assertEquals(listOf(listOf("real")), persisted)
  }

  @Test
  fun aPlaybackReportMakesTheRecordingReal() {
    open()
    sessions.started("p", "real", now)
    sessions.playbackPosition("p", 0, 100, true)
    sessions.stopped("p")
    assertEquals(listOf(listOf("real")), persisted)
  }

  @Test
  fun aMarkedStrokeKeepsTheRecording() {
    open()
    sessions.started("p", "real", now)
    now += 2_000
    assertTrue(sessions.markFor("nb") { 100L } != MediaMark.NONE)
    sessions.stopped("p")
    assertEquals(listOf(listOf("real")), persisted)
  }

  @Test
  fun aStrokeThatGotNoMarkDoesNotKeepIt() {
    open()
    sessions.started("p", "ghost", now)
    sessions.paused("p", now)
    now += 1_000
    assertEquals(MediaMark.NONE, sessions.markFor("nb") { 100L }) // began during a pause: no mark
    sessions.stopped("p")
    assertEquals(listOf("ghost"), persisted.first())
    assertEquals(emptyList<String>(), persisted.last())
  }

  @Test
  fun aRecordingThatEndsAfterTheWindowIsKept() {
    open()
    sessions.started("p", "quiet-plugin", now) // a plugin that sends no levels at all
    now += MediaSessions.GHOST_WINDOW_MS + 1
    sessions.stopped("p")
    assertEquals(listOf(listOf("quiet-plugin")), persisted)
  }

  @Test
  fun aReusedEntryIsNeverRemoved() {
    open(recordings = listOf("a", "b"))
    assertEquals(0, sessions.started("p", "a", now)) // not appended: an older recording's entry
    sessions.stopped("p")
    assertTrue(persisted.isEmpty())
  }

  @Test
  fun anEntryThatIsNoLongerLastIsNeverRemoved() {
    // Binding.removeLast only takes the final entry, so an entry other starts built on top of stays where it is.
    val binding = MediaSessions.NotebookBinding("nb", listOf("a", "b")) { persisted += it }
    assertEquals(false, binding.removeLast("a"))
    assertEquals(listOf("a", "b"), binding.recordings())
    assertEquals(true, binding.removeLast("b"))
    assertEquals(listOf("a"), binding.recordings())
  }

  @Test
  fun anEndLocallyDoesNotTouchTheList() {
    open()
    sessions.started("p", "x", now)
    sessions.endLocally() // PenLab's own doing (plugin off, unreachable): says nothing about the recording
    assertEquals(listOf(listOf("x")), persisted)
  }
}
