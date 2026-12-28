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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStatePersistenceTest {

  private fun scriptQueue(): PlaybackQueueState {
    val first = PlaybackItem("same", "file:///movie.mkv", title = "First", playlistItemId = 11)
    val current = PlaybackItem("same", "file:///movie.mkv", title = "Playing", playlistItemId = 12)
    val last =
      PlaybackItem(
        "third",
        "https://example.invalid/stream?token=secret",
        title = "https://example.invalid/stream?token=secret",
        headers = mapOf("Authorization" to "secret"),
        playlistItemId = 13,
      )
    return PlaybackQueueState(
      items = listOf(first, current, last),
      currentIndex = 1,
      isExplicitQueue = true,
      shuffleEnabled = true,
      shuffleOrder = listOf(1, 0, 2),
      shufflePosition = 0,
    )
  }

  private fun queueSnapshot(queue: PlaybackQueueState, generation: Long = 4L): JsonObject =
    Json.parseToJsonElement(
      ScriptQueueCommands.execute(
        """{"id":"list","action":"list"}""",
        queue,
        generation,
        queue.currentItem?.queueEntryId,
      ).response,
    ).jsonObject.getValue("queue").jsonObject

  private fun scriptMutation(
    action: String,
    snapshot: JsonObject,
    index: Int? = null,
    entryId: Long? = null,
  ): String =
    buildJsonObject {
      put("id", "mutation")
      put("action", action)
      put("generation", snapshot.getValue("generation").jsonPrimitive.content)
      put("revision", snapshot.getValue("revision").jsonPrimitive.content)
      index?.let { put("index", it) }
      entryId?.let { put("entryId", it.toString()) }
    }.toString()

  @Test
  fun scriptsClearOtherRowsWithoutStoppingCurrentOrChangingSavedPlaylist() {
    val queue = scriptQueue()
    val outcome =
      ScriptQueueCommands.execute(scriptMutation("clear", queueSnapshot(queue)), queue, 4, queue.currentItem!!.queueEntryId)
    val updated = outcome.updatedQueue!!
    assertEquals("true", Json.parseToJsonElement(outcome.response).jsonObject.getValue("ok").jsonPrimitive.content)
    assertEquals(listOf(queue.currentItem!!.queueEntryId), updated.items.map { it.queueEntryId })
    assertEquals(0, updated.currentIndex)
    assertEquals(null, updated.currentItem!!.playlistItemId)
    assertEquals(listOf(0), updated.shuffleOrder)
    assertEquals(12, queue.currentItem!!.playlistItemId)
  }

  @Test
  fun scriptsRemoveOneDuplicateMediaOccurrenceByQueueIdAndKeepShuffleOrder() {
    val queue = scriptQueue()
    val outcome =
      ScriptQueueCommands.execute(
        scriptMutation("remove", queueSnapshot(queue), entryId = queue.items[0].queueEntryId),
        queue,
        4,
        queue.currentItem!!.queueEntryId,
      )
    val updated = outcome.updatedQueue!!
    assertEquals(queue.currentItem!!.queueEntryId, updated.currentItem!!.queueEntryId)
    assertEquals(listOf(queue.items[1].queueEntryId, queue.items[2].queueEntryId), updated.items.map { it.queueEntryId })
    assertEquals(listOf(0, 1), updated.shuffleOrder)
    assertEquals(0, updated.shufflePosition)
  }

  @Test
  fun scriptQueueMutationRejectsStaleGenerationOrOrderButNotMetadataRefresh() {
    val queue = scriptQueue()
    val request = scriptMutation("remove", queueSnapshot(queue), index = 0)
    val loaded = queue.currentItem!!.queueEntryId
    val wrongGeneration = ScriptQueueCommands.execute(request, queue, 5, loaded)
    val reordered = PlaybackQueueReducer.move(queue, 0, 2)!!
    val wrongOrder = ScriptQueueCommands.execute(request, reordered, 4, loaded)
    for (outcome in listOf(wrongGeneration, wrongOrder)) {
      assertNull(outcome.updatedQueue)
      assertTrue(outcome.response.contains("stale_queue"))
      assertTrue(outcome.response.contains("mutation"))
    }
    val refreshed = queue.copy(items = queue.items.map { it.copy(title = "Updated title") })
    assertNotNull(ScriptQueueCommands.execute(request, refreshed, 4, loaded).updatedQueue)
  }

  @Test
  fun scriptQueueMutationRejectsPlayingRowProtectedQueueAndUnloadedTrack() {
    val queue = scriptQueue()
    val loaded = queue.currentItem!!.queueEntryId
    val removeCurrent = ScriptQueueCommands.execute(
      scriptMutation("remove", queueSnapshot(queue), index = queue.currentIndex),
      queue, 4, loaded,
    )
    assertNull(removeCurrent.updatedQueue)
    assertTrue(removeCurrent.response.contains("current_item"))
    for (protected in listOf(queue.copy(isM3u = true), queue.copy(items = queue.items.map {
      it.copy(audiobook = AudiobookPlaybackInfo(7L, 1L))
    }))) {
      val outcome = ScriptQueueCommands.execute(
        scriptMutation("clear", queueSnapshot(protected)),
        protected, 4, loaded,
      )
      assertNull(outcome.updatedQueue)
      assertTrue(outcome.response.contains("protected_queue"))
    }
    val unready = ScriptQueueCommands.execute(
      scriptMutation("clear", queueSnapshot(queue)),
      queue, 4, null,
    )
    assertNull(unready.updatedQueue)
    assertTrue(unready.response.contains("not_ready"))
  }

  @Test
  fun scriptQueueSnapshotIsPagedAndOmitsRawUrisAndHeaders() {
    val queue = scriptQueue()
    val outcome = ScriptQueueCommands.execute(
      """{"id":"page","action":"list","offset":1,"limit":2}""",
      queue, 4, queue.currentItem!!.queueEntryId,
    )
    val snapshot = Json.parseToJsonElement(outcome.response).jsonObject.getValue("queue").jsonObject
    assertEquals("3", snapshot.getValue("count").jsonPrimitive.content)
    assertEquals("1", snapshot.getValue("currentIndex").jsonPrimitive.content)
    assertEquals(2, snapshot.getValue("entries").jsonArray.size)
    assertFalse(outcome.response.contains("secret"))
    assertFalse(outcome.response.contains("Authorization"))
    assertFalse(outcome.response.contains("https://"))
    assertFalse(outcome.response.contains("file:///"))
  }

  @Test
  fun scriptQueueHandlesNativeEncodedStringsAndDoesNotClearANewerRequest() {
    val queue = scriptQueue()
    val request = """{"id":"first","action":"list"}"""
    val wrapped = JsonPrimitive(request).toString()
    val stripped = wrapped.removeSurrounding("\"")
    assertTrue(ScriptQueueCommands.matchesRequest(request, wrapped))
    assertTrue(ScriptQueueCommands.matchesRequest(request, stripped))
    assertFalse(ScriptQueueCommands.matchesRequest(request, """{"id":"next","action":"list"}"""))
    val outcome =
      ScriptQueueCommands.execute(stripped, queue, 4, queue.currentItem!!.queueEntryId)
    assertEquals("true", Json.parseToJsonElement(outcome.response).jsonObject.getValue("ok").jsonPrimitive.content)
  }

  @Test
  fun scriptQueueRejectsMalformedCommandsAndAmbiguousOrInvalidTargets() {
    val queue = scriptQueue()
    val loaded = queue.currentItem!!.queueEntryId
    val snapshot = queueSnapshot(queue)
    val requests = listOf(
      "not JSON",
      """{"id":"bad-page","action":"list","limit":501}""",
      scriptMutation("remove", snapshot, index = 0, entryId = queue.items[0].queueEntryId),
      scriptMutation("remove", snapshot, index = 999),
      scriptMutation("remove", snapshot, index = -1),
      scriptMutation("remove", snapshot),
      scriptMutation("clear", snapshot, index = 0),
    )
    for (request in requests) {
      val outcome = ScriptQueueCommands.execute(request, queue, 4, loaded)
      assertNull(outcome.updatedQueue)
      assertEquals("false", Json.parseToJsonElement(outcome.response).jsonObject.getValue("ok").jsonPrimitive.content)
    }
  }
  @Test
  fun inactiveAudioShowsAValidatedLayoutOrChannelCount() {
    val track = TrackNode(1, "audio", title = "Hindi DDP 5.1 640Kbps", demuxChannels = "unknown6")
    assertEquals(6L, track.effectiveChannelCount)
    assertEquals("5.1", track.channelLayoutLabel())
    assertEquals("5.1(side)", track.channelLayoutLabel("5.1(side)"))
    assertEquals(null, track.copy(title = "DDP 7.1").channelLayoutLabel())
    assertEquals("stereo", track.copy(demuxChannels = "stereo").channelLayoutLabel())
    assertEquals(null, track.copy(demuxChannels = "unknown", title = null).channelLayoutLabel())
  }

  @Test
  fun alternateDubCanOutlastSelectedStreamsWithoutAdvancingOnPauseOrSeek() {
    fun ended(position: Double = 2717.111, eof: Boolean = true, paused: Boolean = true,
      seeking: Boolean = false, network: Boolean = false) =
      isShortTrackEnd(2739.96, position, eof, paused, seeking, network)
    assertTrue(ended())
    assertFalse(ended(eof = false))
    assertFalse(ended(paused = false))
    assertFalse(ended(seeking = true))
    assertFalse(ended(network = true))
    assertFalse(ended(position = 2600.0))
    assertFalse(ended(position = Double.NaN))
    assertFalse(isShortTrackEnd(30.0, 8.0, true, true, false, false))
  }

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
  fun savedSubtitlesOffPinsOnlyAHandMadeOffChoice() {
    val base = PlaybackStatePersistence.buildEntity(null, snapshot(), true, 100)
    val manualOff = base.copy(hasManualSubtitleSelection = true, manualSid = 0)
    assertTrue(PlaybackStatePersistence.savedSubtitlesOff(manualOff))
  }

  @Test
  fun tracklessSnapshotsDoNotPinSubtitlesOff() {
    // sid <= 0 without a manual record is an automatic result (or a save that raced the
    // automatic pick): the next open decides again instead of staying pinned off.
    val base = PlaybackStatePersistence.buildEntity(null, snapshot(), true, 100)
    assertFalse(PlaybackStatePersistence.savedSubtitlesOff(base))
    assertFalse(PlaybackStatePersistence.savedSubtitlesOff(base.copy(sid = 0)))
    val flaggedWithoutRecord = base.copy(hasManualSubtitleSelection = true, manualSid = -1)
    assertFalse(PlaybackStatePersistence.savedSubtitlesOff(flaggedWithoutRecord))
  }

  @Test
  fun manualTrackPickIsNotSubtitlesOff() {
    val base = PlaybackStatePersistence.buildEntity(null, snapshot(), true, 100)
    val manualPick = base.copy(hasManualSubtitleSelection = true, manualSid = 3)
    assertFalse(PlaybackStatePersistence.savedSubtitlesOff(manualPick))
    assertFalse(PlaybackStatePersistence.savedSubtitlesOff(null))
  }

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

// Dynamic crop regression tests by Nikitendo, Mpv-infinity PR #238, adapted for mpvRx.
class NativeDynamicCropTest {
  private val detector = LetterboxDetector()
  private fun frame(isLit: (Int, Int) -> Boolean) = IntArray(80 * 256) { i ->
    if (isLit(i % 80, i / 80)) 0xff807050.toInt() else 0xff000000.toInt()
  }

  private val tracker = LetterboxTracker()
  private fun observe(frame: IntArray): Float {
    tracker.observe(detector.measure(frame))
    return tracker.scale(2400, 1440)
  }
  private val wide = frame { _, y -> y in 55..200 }
  private val mid = frame { _, y -> y in 32..223 }
  private val full = frame { _, _ -> true }
  private val wideScale = 2400f / 1440

  @Test fun mpvFitUsesDisplayAspectAndOnlySamplesThePicture() {
    assertEquals(576, fittedVideoWidth(960, 432, 4.0 / 3))
    // PAL 720x576 stored at 5:4, displayed with SAR 16:15.
    assertEquals(576, fittedVideoWidth(960, 432, (720.0 / 576) * (16.0 / 15)))
    assertEquals(768, fittedVideoWidth(960, 432, 16.0 / 9))
    assertEquals(960, fittedVideoWidth(960, 432, 2.4))
    assertEquals(432, fittedVideoWidth(432, 960, 4.0 / 3))
    assertEquals(0, fittedVideoWidth(960, 432, Double.NaN))
    assertEquals(0, fittedVideoWidth(0, 0, 1.0))
    val width = fittedVideoWidth(960, 432, 4.0 / 3)
    repeat(4) { observe(mid) }
    assertEquals(768f, width * tracker.scale(960, width), 0.01f)
    repeat(4) { observe(wide) }
    assertEquals(960f, width * tracker.scale(960, width), 0.01f)
    assertEquals(1f, tracker.scale(432, 432), 0f)
  }

  @Test fun lowerCaptionCanBePresentFromTheVeryFirstFrame() {
    val caption = frame { x, y -> y in 55..200 || (y in 218..226 && x in 24..55) }
    assertEquals(detector.measure(wide), detector.measure(caption))
    repeat(3) { observe(caption) }
    assertEquals(wideScale, tracker.scale(2400, 1440), 0f)
    assertNull(detector.measure(frame { _, y -> y in 55..231 }))
    assertNull(detector.measure(frame { _, y -> y in 55..200 || y in 218..226 }))
    assertNull(detector.measure(frame { x, y -> y in 218..226 && x in 24..55 }))
  }

  @Test fun coalescedClockUpdatesAtHighSpeedDoNotInterruptConfirmation() {
    assertFalse(cropClockJump(0.8, 200, 4.0, paused = false))
    assertFalse(cropClockJump(1.0, 1000, null, paused = false))
    assertTrue(cropClockJump(4.0, 200, 4.0, paused = false))
    assertTrue(cropClockJump(1.0, 5000, 4.0, paused = true))
    assertTrue(cropClockJump(-2.0, 20, 1.0, paused = false))
  }

  @Test fun aLongPauseCannotMaskASeekOnTheFirstResumedFrame() {
    val clock = CropPlaybackClock()
    assertFalse(clock.advanced(10.0, 100, 1.0))
    clock.onPauseChanged(true, 200)
    clock.onPauseChanged(false, 60_000)
    assertTrue(clock.advanced(15.0, 60_020, 1.0))
    clock.onPauseChanged(true, 60_030)
    assertTrue(clock.advanced(20.0, 90_000, 1.0))
    clock.onPauseChanged(false, 120_000)
    assertFalse(clock.advanced(20.8, 120_200, 4.0))
  }

  @Test fun pausedReadsStopAfterConfirmationOrABoundedNumberOfMisses() {
    val confirmation = CropConfirmation()
    confirmation.reset()
    // The first copy belongs to the previous frame. Two new copies cannot lock 32 yet.
    for (inset in listOf(0, 32, 32)) assertTrue(confirmation.needsAnother(inset))
    assertFalse(confirmation.needsAnother(32))
    assertFalse(confirmation.needsAnother(null))
    confirmation.reset()
    for (inset in listOf(32, 32, null, 32, 32)) assertTrue(confirmation.needsAnother(inset))
    assertFalse(confirmation.needsAnother(32))
    confirmation.reset()
    repeat(8) { assertTrue(confirmation.needsAnother(it % 2 * 32)) }
    assertFalse(confirmation.needsAnother(null))
  }

  @Test fun cropDoesNotRunBeforeTheActiveLoadIsReady() {
    val video = PlaybackSessionState(
      phase = PlaybackPhase.READY, generation = 7L, activeGeneration = 7L,
      currentItem = PlaybackItem("video", "content://movie"),
    )
    assertTrue(video.readyForCrop)
    assertTrue(video.copy(phase = PlaybackPhase.BACKGROUND).readyForCrop)
    assertFalse(video.copy(phase = PlaybackPhase.LOADING).readyForCrop)
    assertFalse(video.copy(phase = PlaybackPhase.ERROR).readyForCrop)
    assertFalse(video.copy(activeGeneration = 6L).readyForCrop)
    assertFalse(video.copy(currentItem = null).readyForCrop)
  }

  @Test fun failedReadRetriesOnceUnlessZoomOrAnotherReadIntervenes() {
    var now = 100L
    var zoom = 0f
    var retries = 0
    var queued: Pair<Long, () -> Unit>? = null
    lateinit var reads: CropReadSchedule
    reads = CropReadSchedule(
      eligible = { zoom == 0f },
      postAt = { deadline, action -> queued = deadline to action },
      retry = {
        assertTrue(reads.ready(now))
        retries++
        reads.started(now)
        reads.failed(now, allowRetry = false)
      },
    )
    fun failAndAdvance(beforeRetry: () -> Unit) {
      reads.reset()
      reads.started(now)
      reads.failed(now, allowRetry = true)
      val (deadline, action) = checkNotNull(queued)
      queued = null
      assertEquals(now + 64L, deadline)
      assertFalse(reads.ready(deadline - 1))
      now = deadline
      beforeRetry()
      action()
      assertNull(queued)
    }
    failAndAdvance {}
    assertEquals(1, retries)
    failAndAdvance { reads.reset() } // seek or detach
    failAndAdvance { reads.started(now) }
    failAndAdvance { zoom = 1f }
    assertFalse(reads.ready(now))
    assertEquals(1, retries)
    zoom = 0f
    assertTrue(reads.ready(now))
  }

  @Test fun firstLockNeedsEvidenceThenKeepsTheWholeWidth() {
    val original = wide.clone()
    assertEquals(1f, observe(full), 0f)
    repeat(2) { assertEquals(1f, observe(wide), 0f) }
    assertEquals(wideScale, observe(wide), 0f)
    assertEquals(256f / 146, tracker.scale(3000, 1440), 0f)
    assertEquals(1f, tracker.scale(1080, 1080), 0f)
    assertEquals(wideScale, tracker.scale(2400, 1440), 0f)
    assertArrayEquals(original, wide)
  }

  @Test fun knownFormatsSwitchOnFirstDecisiveFrameWithoutIntermediateZoom() {
    repeat(4) { observe(mid) }
    assertEquals(4f / 3, tracker.scale(2400, 1440), 0f)
    repeat(4) { observe(wide) }
    assertEquals(1f, observe(full), 0f)
    observe(full)
    assertEquals(4f / 3, observe(mid), 0f)
    observe(mid)
    assertEquals(wideScale, observe(wide), 0f)
    observe(wide)
    assertEquals(1f, observe(full), 0f)
  }

  // The upper edge is lit mainly on the right, the lower one has only
  // scattered dim objects. Equally spaced probes can miss the highlights.
  private fun dimScene(inset: Int) = IntArray(80 * 256) { i ->
    val x = i % 80
    val y = i / 80
    val level = when {
      y < inset || y >= 256 - inset -> 0
      y < inset + 12 -> if (x in 43..69) 50 else 2
      y >= 244 - inset -> if (x in 2..4 || x in 37..40 || x in 67..68) 13 else 0
      x < 16 || x >= 66 -> if (y % 3 == 0) 48 else 15
      else -> 1
    }
    0xff000000.toInt() or (0x10101 * level)
  }

  @Test fun directNativeFindsDimBoundariesWithoutChangingMpvMeasurement() {
    for (inset in listOf(8, 10, 13, 14, 26, 32, 54, 66)) {
      val pixels = dimScene(inset)
      assertNull(detector.measure(pixels))
      assertEquals(inset, detector.measureDirect(pixels)?.inset)
      assertNull(detector.measure(pixels))
    }
    assertEquals(detector.measure(wide), detector.measureDirect(wide))
    assertNull(detector.measureDirect(dimScene(6)))
  }

  private fun dimSideLights(inset: Int) = IntArray(80 * 256) { i ->
    val x = i % 80
    val y = i / 80
    val lit = y in inset until 256 - inset && (x < 12 || x >= 68)
    val level = if (!lit) 0 else if (y % 3 == 0) 48 else 15
    0xff000000.toInt() or (0x10101 * level)
  }

  @Test fun directNativeDoesNotLearnDimSideLightsAsBars() {
    for (inset in listOf(8, 13, 26)) {
      val sideLights = dimSideLights(inset)
      val direct = LetterboxTracker(directNative = true)
      val ambiguous = detector.measureDirect(sideLights)
      repeat(6) { direct.observe(ambiguous) }
      assertEquals("inset=$inset", 1f, direct.scale(2400, 1440), 0f)
      val bars = detector.measureDirect(dimScene(inset))
      repeat(3) { direct.observe(bars) }
      assertEquals(256f / (256 - 2 * inset), direct.scale(2400, 1440), 0f)
      repeat(6) { direct.observe(ambiguous) }
      assertEquals(256f / (256 - 2 * inset), direct.scale(2400, 1440), 0f)
    }
  }

  @Test fun directNativeRejectsBrightSideLightsEvenWhenStandardEvidenceIsStrong() {
    val sideLights = frame { x, y -> y in 26..229 && (x < 20 || x >= 60) }
    val standard = LetterboxDetector.Evidence(26, strong = true)
    assertEquals(standard, detector.measure(sideLights))
    val direct = LetterboxTracker(directNative = true)
    repeat(3) { direct.observe(detector.measureDirect(sideLights)) }
    assertEquals(1f, direct.scale(2400, 1440), 0f)
    assertNull(detector.measureDirect(sideLights))
    assertEquals(standard, detector.measure(sideLights))
  }

  @Test fun directNativeAcceptsMiddleDetailAtEitherBoundaryAlone() {
    for (boundary in listOf(26..35, 220..229)) {
      val bright = frame { x, y ->
        y in 26..229 && (x < 20 || x >= 60 || (y in boundary && x in 35..39))
      }
      assertEquals(LetterboxDetector.Evidence(26, strong = true), detector.measureDirect(bright))

      val dim = dimSideLights(26)
      for (y in boundary) dim.fill(0xff0f0f0f.toInt(), y * 80 + 35, y * 80 + 40)
      assertNull(detector.measure(dim))
      assertEquals(LetterboxDetector.Evidence(26, strong = false), detector.measureDirect(dim))
    }
  }

  @Test fun directNativeReopensOnFirstDimFullFrameAndRecallsDimBars() {
    val direct = LetterboxTracker(directNative = true)
    val bars = checkNotNull(detector.measureDirect(dimScene(26)))
    fun zoom() = direct.scale(2400, 1440)
    repeat(2) {
      direct.observe(bars)
      assertEquals(1f, zoom(), 0f)
    }
    direct.observe(bars)
    val cropped = zoom()
    assertEquals(256f / 204, cropped, 0f)
    val open = detector.measureDirect(dimFullFrame())
    assertEquals(LetterboxDetector.Evidence(0, strong = false, clearEdges = true), open)
    direct.observe(open)
    assertEquals(1f, zoom(), 0f)
    direct.observe(open) // Settle the one-frame reversal guard.
    direct.observe(bars)
    assertEquals(cropped, zoom(), 0f)
    direct.reset()
    direct.observe(bars)
    assertEquals(1f, zoom(), 0f)
  }

  @Test fun clearEdgesCanRevealAnUnfamiliarRatioWithoutAnImmediateReversal() {
    val direct = LetterboxTracker(directNative = true)
    val scope = detector.measureDirect(wide)
    repeat(3) { direct.observe(scope) }
    val reveal = LetterboxDetector.Evidence(32, strong = false, clearEdges = true)
    direct.observe(reveal)
    repeat(20) {
      assertEquals(4f / 3, direct.scale(2400, 1440), 0f)
      direct.observe(scope)
      assertEquals(4f / 3, direct.scale(2400, 1440), 0f)
      direct.observe(reveal)
    }
  }

  @Test fun failedCopiesDoNotAgeTheDirectReversalGuard() {
    val direct = LetterboxTracker(directNative = true)
    val bars = detector.measureDirect(dimScene(26))
    repeat(3) { direct.observe(bars) }
    direct.observe(detector.measureDirect(full))
    repeat(5) { direct.observe(null, failed = true) }
    direct.observe(bars)
    assertEquals(1f, direct.scale(2400, 1440), 0f)
    repeat(3) { direct.observe(null) }
    assertEquals(1f, direct.scale(2400, 1440), 0f)
    direct.observe(bars)
    assertEquals(256f / 204, direct.scale(2400, 1440), 0f)
  }

  private fun dimFullFrame() = IntArray(80 * 256) { i ->
    val x = i % 80
    val y = i / 80
    val level = if (y < 13 || y >= 243) {
      if (x < 12 || x in 47..68) 15 else 2
    } else if (x < 15 || x > 63) 48 else 1
    0xff000000.toInt() or (0x10101 * level)
  }

  @Test fun directNativeRequiresDetailAtBothEdgesToOpenADimScene() {
    val dim = dimFullFrame()
    assertNull(detector.measure(dim))
    assertEquals(0, detector.measureDirect(dim)?.inset)
    dim.fill(0xff000000.toInt(), 243 * 80)
    assertNull(detector.measureDirect(dim))
  }

  @Test fun missingDataCancelsOnlyPendingChanges() {
    repeat(2) { observe(wide) }
    tracker.observe(null)
    assertEquals(1f, observe(wide), 0f)
    repeat(3) { observe(wide) }
    repeat(60) { tracker.observe(null) }
    assertEquals(wideScale, tracker.scale(2400, 1440), 0f)
    tracker.reset()
    assertEquals(1f, observe(wide), 0f)
  }

  @Test fun alternatingEvidenceAndEdgeNoiseCannotKeepToggling() {
    repeat(4) { observe(mid) }
    for (edge in listOf(31, 32, 34, 30, 33)) {
      assertEquals(4f / 3, observe(frame { _, y -> y in edge until 256 - edge }), 0f)
    }
    val scales = List(60) { observe(if (it % 2 == 0) full else mid) }
    assertEquals(1, scales.distinct().size)
    repeat(3) { observe(mid) }
    assertEquals(4f / 3, tracker.scale(2400, 1440), 0f)
  }

  @Test fun weakEvidenceRequiresConfirmationAndCannotSpanSeek() {
    repeat(4) { observe(wide) }
    val weak = LetterboxDetector.Evidence(0, false)
    tracker.observe(weak)
    tracker.interrupt()
    tracker.observe(weak)
    assertEquals(wideScale, tracker.scale(2400, 1440), 0f)
    tracker.observe(weak)
    assertEquals(1f, tracker.scale(2400, 1440), 0f)
  }

  @Test fun errorProneWideSceneNeverPumps() {
    val black = frame { _, _ -> false }
    val liftedBlack = IntArray(80 * 256) { 0xff101010.toInt() }
    val subtitles = frame { x, y -> y in 55..200 || (y in 212..217 && x in 12..64) }
    val logo = frame { x, y -> y in 55..200 || (y in 7..14 && x in 3..16) }
    val title = frame { x, y -> y in 104..152 && x in 20..60 }
    val stars = frame { x, y -> (x * 7129 + y * 173) % 97 == 1 }
    repeat(4) { observe(wide) }
    repeat(20) {
      for (f in listOf(wide, black, wide, liftedBlack, title, logo, stars, subtitles)) {
        assertEquals(wideScale, observe(f), 0f)
      }
    }
    assertEquals(1f, observe(full), 0f)
  }

  @Test fun ambiguousBordersNeverZoom() {
    val cases = listOf(
      frame { _, _ -> false },
      frame { x, y -> x in 20..60 && y in 55..200 },
      frame { x, y -> x in 25..55 && y in 50..205 && y % 15 < 5 },
      frame { x, y -> (x * 7129 + y * 173) % 97 == 1 },
      frame { _, y -> y in 10..215 },
      frame { _, y -> y in 55..59 || y in 196..200 },
    )
    for (sample in cases) {
      assertNull(detector.measure(sample))
      assertNull(detector.measureDirect(sample))
    }
  }

}
