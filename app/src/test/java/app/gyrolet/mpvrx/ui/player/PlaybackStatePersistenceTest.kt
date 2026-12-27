/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

import app.gyrolet.mpvrx.database.entities.PlaybackStateEntity
import app.gyrolet.mpvrx.domain.hdr.MpvShaderRuntime
import app.gyrolet.mpvrx.domain.hdr.clearActiveHdrToysShaders
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStatePersistenceTest {
  private fun snapshot(reachedEnd: Boolean = false) =
    PlaybackStateSnapshot(
      mediaIdentifier = "episode",
      mediaTitle = "Episode",
      currentPosition = 3025,
      duration = 3027,
      playbackSpeed = 2.0,
      videoZoom = 0f,
      sid = -1,
      secondarySid = -1,
      subDelayMs = 0,
      subSpeed = 1.0,
      aid = 1,
      audioDelayMs = 0,
      externalSubtitles = "",
      reachedEnd = reachedEnd,
    )

  @Test
  fun completedVideoClearsBookmarkEvenWhenLastFramePrecedesDuration() {
    val old = PlaybackStatePersistence.buildEntity(null, snapshot(), true, 100)
    val completed = PlaybackStatePersistence.buildEntity(old, snapshot(true), true, 100)
    assertEquals(0, completed.lastPosition)
    assertTrue(completed.hasBeenWatched)
    assertEquals(2.0, completed.playbackSpeed, 0.0)
  }

  @Test
  fun unfinishedVideoAtSamePositionStillResumes() {
    val saved = PlaybackStatePersistence.buildEntity(null, snapshot(), true, 100)
    assertEquals(3025, saved.lastPosition)
    assertFalse(saved.hasBeenWatched)
  }

  @Test
  fun completionWithUnknownDurationClearsBookmark() {
    val completed = PlaybackStatePersistence.buildEntity(null, snapshot(true).copy(duration = 0), true, 100)
    assertEquals(0, completed.lastPosition)
  }

  @Test
  fun pendingRestoreAndDisabledSavingPreservePreviousBookmark() {
    val old = PlaybackStatePersistence.buildEntity(null, snapshot().copy(currentPosition = 500), true, 100)
    val pending = snapshot(true).copy(isPositionRestorePending = true)
    assertEquals(500, PlaybackStatePersistence.buildEntity(old, pending, true, 100).lastPosition)
    assertEquals(500, PlaybackStatePersistence.buildEntity(old, snapshot(true), false, 100).lastPosition)
  }

  @Test
  fun explicitWatchedThresholdDisabledIsPreserved() {
    val completed = PlaybackStatePersistence.buildEntity(null, snapshot(true), true, 0)
    assertEquals(0, completed.lastPosition)
    assertFalse(completed.hasBeenWatched)
  }

  @Test
  fun newPartialPlaybackAfterCompletionStoresNewPosition() {
    val completed = PlaybackStatePersistence.buildEntity(null, snapshot(true), true, 100)
    val partial = PlaybackStatePersistence.buildEntity(completed, snapshot().copy(currentPosition = 100), true, 100)
    assertEquals(100, partial.lastPosition)
  }

  @Test
  fun reopeningCompletedVideoWaitsForOlderSaveAndCompletion() = runBlocking {
    withTimeout(5_000) {
      val coordinator = PlaybackStateWriteCoordinator(this)
      val partial = snapshot()
      val completed = snapshot(true)
      val olderWriteStarted = CompletableDeferred<Unit>()
      val releaseOlderWrite = CompletableDeferred<Unit>()
      var stored: PlaybackStateEntity? = null

      coordinator.enqueue(partial) {
        olderWriteStarted.complete(Unit)
        releaseOlderWrite.await()
        stored = PlaybackStatePersistence.buildEntity(stored, partial, true, 100)
      }
      olderWriteStarted.await()
      coordinator.enqueue(completed) {
        stored = PlaybackStatePersistence.buildEntity(stored, completed, true, 100)
      }

      // Start video B, then immediately reopen video A before its EOF save has committed.
      val reopenedPosition = async(start = CoroutineStart.UNDISPATCHED) {
        coordinator.awaitPending(completed.mediaIdentifier)
        stored?.lastPosition
      }
      assertFalse(reopenedPosition.isCompleted)
      releaseOlderWrite.complete(Unit)
      assertEquals(0, reopenedPosition.await())
    }
  }

  @Test
  fun delayedOlderCaptureCannotOverwriteCompletedVideoButFreshPlaybackCan() = runBlocking {
    withTimeout(5_000) {
      val coordinator = PlaybackStateWriteCoordinator(this)
      val staleServiceCapture = snapshot()
      val completed = snapshot(true)
      var stored: PlaybackStateEntity? = null

      coordinator.enqueue(completed) {
        stored = PlaybackStatePersistence.buildEntity(stored, completed, true, 100)
      }?.join()
      coordinator.enqueue(staleServiceCapture) {
        stored = PlaybackStatePersistence.buildEntity(stored, staleServiceCapture, true, 100)
      }?.join()
      assertEquals(0, stored?.lastPosition)

      val newPlayback = snapshot().copy(currentPosition = 100)
      coordinator.enqueue(newPlayback) {
        stored = PlaybackStatePersistence.buildEntity(stored, newPlayback, true, 100)
      }?.join()
      assertEquals(100, stored?.lastPosition)
    }
  }
}

class HdrOutputOptionStateTest {
  private class NativeOptions(initial: Map<String, String>) {
    val values = initial.toMutableMap()
    val owned = mutableSetOf<String>()
    val writes = mutableListOf<List<Pair<String, String>>>()
    var reads = 0
    var rejectWrites = false

    fun apply(state: HdrOutputOptionState, desired: List<Pair<String, String>>) {
      state.apply(
        requested = desired,
        isOwned = owned::contains,
        read = { name ->
          reads++
          values[name]
        },
        write = { changes ->
          writes += changes
          if (!rejectWrites) values.putAll(changes)
        },
      )
    }
  }

  private fun NativeOptions.applyMode(
    state: HdrOutputOptionState,
    mode: HdrScreenMode,
  ) = apply(state, hdrScreenOutputSettings(mode))

  @Test
  fun untouchedOffLeavesNativeFastProfileAndUserConfigAlone() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "no", "glsl-shader-opts" to "custom=1"))
    repeat(10) { native.applyMode(state, HdrScreenMode.OFF) }
    assertEquals(0, native.reads)
    assertTrue(native.writes.isEmpty())
    assertEquals("no", native.values["hdr-compute-peak"])
    assertEquals("custom=1", native.values["glsl-shader-opts"])
  }

  @Test
  fun offLeavesNativeColorTargetsUntouched() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(
      mapOf(
        "hdr-compute-peak" to "no",
        "hdr-reference-white" to "auto",
        "target-peak" to "auto",
        "target-colorspace-hint-mode" to "source",
        "tone-mapping" to "auto",
      ),
    )
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals("no", native.values["hdr-compute-peak"])
    assertEquals("auto", native.values["hdr-reference-white"])
    assertEquals(0, native.reads)
    assertTrue(native.writes.isEmpty())
    assertEquals("auto", native.values["target-peak"])
    assertEquals("auto", native.values["tone-mapping"])
    assertEquals("source", native.values["target-colorspace-hint-mode"])
  }

  @Test
  fun explicitLinearThenOffRestoresProfileAndCustomShaderOptions() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "no", "glsl-shader-opts" to "custom=1", "target-trc" to "auto"))
    val original = native.values.toMap()
    native.applyMode(state, HdrScreenMode.LINEAR)
    assertEquals("yes", native.values["hdr-compute-peak"])
    assertEquals("", native.values["glsl-shader-opts"])
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals(original, native.values)
    val reads = native.reads
    val writes = native.writes.size
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals(reads, native.reads)
    assertEquals(writes, native.writes.size)
  }

  @Test
  fun explicitToysAndLinearSwitchesRestoreOriginalHighQualityProfile() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "auto", "target-trc" to "auto", "target-peak" to "auto"))
    val original = native.values.toMap()
    native.applyMode(state, HdrScreenMode.LINEAR)
    assertEquals("yes", native.values["hdr-compute-peak"])
    native.applyMode(state, HdrScreenMode.BT_2100_PQ)
    assertEquals("no", native.values["hdr-compute-peak"])
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals(original, native.values)
  }

  @Test
  fun turningOffRestoresPeakAndTransferTogether() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "no", "target-peak" to "auto", "target-trc" to "auto"))
    native.applyMode(state, HdrScreenMode.LINEAR)
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals("no", native.values["hdr-compute-peak"])
    assertEquals("auto", native.values["target-peak"])
    assertEquals("auto", native.values["target-trc"])
  }

  @Test
  fun sameModeDoesNotRewriteUnchangedOptions() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "no"))
    native.applyMode(state, HdrScreenMode.LINEAR)
    native.applyMode(state, HdrScreenMode.LINEAR)
    assertEquals(1, native.writes.size)
  }

  @Test
  fun ownershipIsNeverOverwrittenAndMissingOptionsRemainUntouched() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "no"))
    native.owned += "hdr-compute-peak"
    native.applyMode(state, HdrScreenMode.LINEAR)
    assertTrue(native.writes.isEmpty())
    assertEquals("no", native.values["hdr-compute-peak"])
    native.applyMode(state, HdrScreenMode.OFF)
    assertTrue(native.writes.isEmpty())
  }

  @Test
  fun newlyOwnedOptionIsNotRestoredOverUserControl() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "no"))
    native.applyMode(state, HdrScreenMode.LINEAR)
    native.owned += "hdr-compute-peak"
    native.values["hdr-compute-peak"] = "auto"
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals("auto", native.values["hdr-compute-peak"])
    assertEquals(1, native.writes.size)
  }

  @Test
  fun failedRestoreIsRetriedRatherThanForgettingTheOriginal() {
    val state = HdrOutputOptionState()
    val native = NativeOptions(mapOf("hdr-compute-peak" to "no"))
    native.applyMode(state, HdrScreenMode.LINEAR)
    native.rejectWrites = true
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals("yes", native.values["hdr-compute-peak"])
    native.rejectWrites = false
    native.applyMode(state, HdrScreenMode.OFF)
    assertEquals("no", native.values["hdr-compute-peak"])
  }

  @Test
  fun newCoreNeverRestoresPriorCoreOptions() {
    val state = HdrOutputOptionState()
    val old = NativeOptions(mapOf("hdr-compute-peak" to "no"))
    old.applyMode(state, HdrScreenMode.LINEAR)
    state.reset()
    val next = NativeOptions(mapOf("hdr-compute-peak" to "auto"))
    next.applyMode(state, HdrScreenMode.OFF)
    assertTrue(next.writes.isEmpty())
    assertEquals("auto", next.values["hdr-compute-peak"])
  }
}

class HdrToysShaderStackTest {
  private class Runtime(private val shaderList: String?) : MpvShaderRuntime {
    val commands = mutableListOf<List<String>>()
    val propertyWrites = mutableListOf<Pair<String, String>>()
    override fun command(vararg args: String) {
      commands += args.toList()
    }
    override fun getPropertyString(property: String): String? = shaderList
    override fun setPropertyString(property: String, value: String) {
      propertyWrites += property to value
    }
  }

  @Test
  fun normalPlaybackNeverRewritesOrClearsAnUnrelatedShaderList() {
    for (list in listOf(null, "", "anime4k.glsl:/custom/hdr-toys-experiment.glsl:ambient.glsl")) {
      val runtime = Runtime(list)
      clearActiveHdrToysShaders(runtime, "/data/files/shaders")
      assertTrue(runtime.commands.isEmpty())
      assertTrue(runtime.propertyWrites.isEmpty())
    }
  }

  @Test
  fun onlyActualBundledHdrPathsAreRemovedAndOtherShadersStayInPlace() {
    val relative = "~~/shaders/hdr-toys/utils/clip_both.glsl"
    val absolute = "/data/files/shaders/hdr-toys/old_shader.glsl"
    val runtime = Runtime("anime4k.glsl:$relative:$absolute:ambient.glsl")
    clearActiveHdrToysShaders(runtime, "/data/files/shaders")
    assertEquals(
      listOf(
        listOf("change-list", "glsl-shaders", "remove", absolute),
        listOf("change-list", "glsl-shaders", "remove", relative),
      ),
      runtime.commands,
    )
    assertTrue(runtime.propertyWrites.isEmpty())
  }
}
