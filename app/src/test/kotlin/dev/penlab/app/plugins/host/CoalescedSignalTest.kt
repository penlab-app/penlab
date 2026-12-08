package dev.penlab.app.plugins.host

import org.junit.Assert.assertEquals
import org.junit.Test

class CoalescedSignalTest {
  private val queue = ArrayList<Runnable>()
  private var runs = 0
  private val signal = CoalescedSignal({ queue += it }) { runs++ }

  private fun drain() {
    while (queue.isNotEmpty()) queue.removeAt(0).run()
  }

  @Test
  fun aBurstOfSignalsPostsOnce() {
    repeat(50) { signal.signal() }
    assertEquals(1, queue.size)
    drain()
    assertEquals(1, runs)
  }

  @Test
  fun aSignalAfterTheRunPostsAgain() {
    signal.signal()
    drain()
    signal.signal()
    assertEquals(1, queue.size)
    drain()
    assertEquals(2, runs)
  }

  @Test
  fun aSignalDuringTheRunIsNotLost() {
    val inner = CoalescedSignal({ queue += it }) { if (runs++ == 0) signalAgain() }
    signalTarget = inner
    inner.signal()
    drain()
    assertEquals(2, runs)
  }

  private var signalTarget: CoalescedSignal? = null

  private fun signalAgain() {
    signalTarget?.signal()
  }
}
