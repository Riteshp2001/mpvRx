// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import app.gyrolet.mpvrx.preferences.SubtitleJustification
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class PlaybackPropertyTest {
  @Test
  fun firstUiSubscriptionDoesNotWaitForStalledNativeLock() {
    val lock = ReentrantLock()
    val worker = Executors.newSingleThreadExecutor()
    val caller = Executors.newSingleThreadExecutor()
    val completed = CountDownLatch(1)
    val queued = CountDownLatch(1)
    val property =
      PlaybackProperty(
        format = 5,
        reader = { 42 },
        subscribe = { _, _, seed ->
          dispatchPropertyRegistration(
            onMain = true,
            ownsNativeLock = false,
            enqueue = { register ->
              worker.execute { register() }
              queued.countDown()
            },
            register = {
              lock.withLock {
                seed()
                completed.countDown()
              }
            },
          )
        },
      )
    try {
      lock.lock()
      try {
        val flow =
          caller
            .submit<kotlinx.coroutines.flow.StateFlow<Int?>> { property["playtime-remaining"] }
            .get(2, TimeUnit.SECONDS)
        assertTrue(queued.await(1, TimeUnit.SECONDS))
        assertNull(flow.value)
        assertSame(flow, property["playtime-remaining"])
        assertEquals(1L, completed.count)
      } finally {
        lock.unlock()
      }
      assertTrue(completed.await(2, TimeUnit.SECONDS))
      assertEquals(42, property["playtime-remaining"].value)
    } finally {
      worker.shutdownNow()
      caller.shutdownNow()
    }
  }

  @Test
  fun subtitleJustificationIsSafeBeforeFirstNativeValueAndTracksUpdates() {
    var registration: (() -> Unit)? = null
    val property = PlaybackProperty(1, { "left" }) { _, _, seed -> registration = seed }
    val flow = property["sub-justify"]

    assertNull(flow.value)
    assertEquals(SubtitleJustification.Auto, SubtitleJustification.fromMpvValue(flow.value))
    registration!!()
    assertEquals(SubtitleJustification.Left, SubtitleJustification.fromMpvValue(flow.value))

    for (justification in SubtitleJustification.entries) {
      property.emit("sub-justify", justification.value)
      assertEquals(justification, SubtitleJustification.fromMpvValue(flow.value))
    }
    for (unavailable in listOf(null, "", "unknown", "future-mode")) {
      property.emit("sub-justify", unavailable)
      assertEquals(SubtitleJustification.Auto, SubtitleJustification.fromMpvValue(flow.value))
    }
    property.emit("sub-justify", "right")
    assertEquals(SubtitleJustification.Right, SubtitleJustification.fromMpvValue(flow.value))
    assertSame(flow, property["sub-justify"])
  }

  @Test
  fun descriptorLoadUsesFileTitleWithoutOverridingNativeConfiguration() {
    assertEquals("first, café.mp4", descriptorLoadTitle("fd://152", "first, café.mp4", null, false))
    assertEquals("second.mp3", descriptorLoadTitle("fd://153", "second.mp3", null, false))
    assertEquals("1917", descriptorLoadTitle("fd://154", "1917", null, false))
    assertNull(descriptorLoadTitle("fd://152", "first.mp4", "Custom title", false))
    assertNull(descriptorLoadTitle("fd://152", "first.mp4", null, true))
    assertNull(descriptorLoadTitle("fd://152", null, null, false))
    assertNull(descriptorLoadTitle("fd://152", "fd://152", null, false))
    assertNull(descriptorLoadTitle("https://example.com/live", "Station", null, false))
    assertNull(descriptorLoadTitle("/sdcard/first.mp4", "first.mp4", null, false))
  }

  @Test
  fun lazyDescriptorQueueUsesResolvedFilenameBeforeMetadataWarmup() {
    assertEquals("next.mp4", playbackLoadTitle(null, "next.mp4"))
    assertEquals("next.mp4", playbackLoadTitle(" ", "next.mp4"))
    assertEquals("next.mp4", playbackLoadTitle("fd://122", "next.mp4"))
    assertEquals("Queue title", playbackLoadTitle("Queue title", "next.mp4"))
    assertEquals("1917", playbackLoadTitle("1917", "next.mp4"))
    assertNull(playbackLoadTitle(null, null))
    assertNull(playbackLoadTitle(null, "fd://122"))
    val title = playbackLoadTitle(null, "next.mp4")
    assertEquals("next.mp4", descriptorLoadTitle("fd://122", title, null, false))
    assertNull(descriptorLoadTitle("fd://122", title, "Configured", false))
  }

  @Test
  fun defaultMpvTitleDoesNotOverrideFilenameDuringOptionSubscription() {
    val stock = "\${media-title}"
    assertNull(customMediaTitleFormat(stock, null))
    assertNull(customMediaTitleFormat(null, stock))
    assertNull(customMediaTitleFormat(stock, stock))
    assertNull(customMediaTitleFormat("", stock))
    assertEquals("My custom title", customMediaTitleFormat("My custom title", stock))
    val custom = "Episode: \${media-title}"
    assertEquals(custom, customMediaTitleFormat(custom, stock))
  }

  @Test
  fun workerAndCoreInitializationRegisterSynchronously() {
    for ((onMain, ownsLock) in listOf(false to false, false to true, true to true)) {
      var called = false
      dispatchPropertyRegistration(onMain, ownsLock, { fail("Unexpected queued registration") }) { called = true }
      assertTrue(called)
    }
  }

  @Test
  fun reobserveSeedsSameFlowAfterCoreRecreation() {
    var value = 5
    val property = PlaybackProperty(5, { value }) { _, _, seed -> seed() }
    val flow = property["duration"]
    assertEquals(5, flow.value)
    property.emit("duration", 7)
    assertEquals(7, flow.value)
    value = 12
    property.reobserve()
    assertSame(flow, property["duration"])
    assertEquals(12, flow.value)
  }

  @Test
  fun onlyCompletedRestoreMayRestoreSuspendedVideoWhileLoading() {
    for (phase in PlaybackPhase.entries) {
      val expected = phase == PlaybackPhase.READY || phase == PlaybackPhase.BACKGROUND
      assertEquals(expected, canRestoreSuspendedVideoTrack(phase, false))
      assertEquals(expected || phase == PlaybackPhase.LOADING, canRestoreSuspendedVideoTrack(phase, true))
    }
  }

  @Test
  fun launchTitleOnlyAppliesToItsOwnPlaylistEntry() {
    val first = "content://media/external/video/media/1"
    val next = "content://media/external/video/media/2"
    assertEquals("Opening clip", intentTitleForPlaybackSource(first, first, "Opening clip", "first.mp4"))
    assertEquals("first.mp4", intentTitleForPlaybackSource(first, first, "fd://122", "first.mp4"))
    assertNull(intentTitleForPlaybackSource(first, next, "Opening clip", "first.mp4"))
  }
}
