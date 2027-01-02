/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository.ai

import android.content.Context
import app.gyrolet.mpvrx.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class RealtimeSubtitleRequest(
  val mediaInput: RealtimeMediaInput,
  val videoDurationMs: Long,
  val startPositionMs: Long,
  val sourceLanguage: String,
  val targetLanguage: String?,
  val audioStillSelected: () -> Boolean = { true },
  val localSession: Tiny.LiveSession? = null,
  val output: java.io.File? = null,
  val archive: LiveArchive? = null,
)

class RealtimeSubtitleService(
  private val context: Context,
  private val aiService: AiService,
) {
  companion object {
    private const val CHUNK_DURATION_MS = 5_000L
    private const val CHUNK_OVERLAP_MS = 1_000L
    private const val CHUNK_STEP_MS = CHUNK_DURATION_MS - CHUNK_OVERLAP_MS
    private const val LOOKAHEAD_MS = 20_000L
    private const val SEEK_PREROLL_MS = 1_000L
    private const val POSITION_WAIT_MS = 250L
    private const val SEEK_IN_PROGRESS = -1L
  }

  private val audioExtractor = RealtimeAudioChunkExtractor(context)
  private var job: Job? = null
  private var seekRequests: Channel<Long>? = null

  data class RealtimeProgress(
    val chunkIndex: Int,
    val totalChunks: Int,
    val stage: String,
  )

  internal fun start(
    request: RealtimeSubtitleRequest,
    scope: CoroutineScope,
    positionProvider: () -> Long,
    onProgress: (RealtimeProgress) -> Unit,
    onNewContent: (String) -> Unit,
    onComplete: () -> Unit,
    onError: (String) -> Unit,
  ) {
    stop()
    val requests = Channel<Long>(Channel.CONFLATED)
    seekRequests = requests
    job =
      scope.launch(Dispatchers.IO) {
        val timeline = RealtimeSubtitleTimeline()
        var local: Tiny.LiveSession? = null
        try {
          val mixed = context.getSharedPreferences("tinyasr", 0).getString("mixed", "Off") == "Installed languages"
          if (mixed) {
            try {
              installSpeechModel(context, request.sourceLanguage, true, { true }, {}, {})
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
              throw cancelled
            } catch (_: Exception) {
              // Detector download unavailable: live captions continue in the selected language.
            }
          }
          local = Tiny.LiveSession(context, request.sourceLanguage, mixed && request.targetLanguage.isNullOrBlank())
          val archive = request.output?.let { LiveArchive(it, request.videoDurationMs) }
          val active = request.copy(localSession = local, archive = archive)
          requests
            .receiveAsFlow()
            .onStart { emit(request.startPositionMs) }
            .collectLatest { positionMs ->
              if (positionMs == SEEK_IN_PROGRESS) awaitCancellation()
              if (
                processFromPosition(
                  request = active,
                  restartPositionMs = positionMs,
                  timeline = timeline,
                  positionProvider = positionProvider,
                  onProgress = onProgress,
                  onNewContent = onNewContent,
                )
              ) {
                throw SessionCompleted()
              }
            }
        } catch (_: SessionCompleted) {
          withContext(Dispatchers.Main) { onComplete() }
        } catch (cancellation: CancellationException) {
          throw cancellation
        } catch (error: Exception) {
          withContext(Dispatchers.Main) {
            onError(error.message ?: "Real-time subtitle processing failed")
          }
        } finally {
          local?.close()
          if (seekRequests === requests) seekRequests = null
        }
      }
  }

  internal fun seekTo(positionMs: Long) {
    seekRequests?.trySend(positionMs.coerceAtLeast(0L))
  }

  internal fun onSeekStarted() {
    seekRequests?.trySend(SEEK_IN_PROGRESS)
  }

  fun stop() {
    seekRequests?.close()
    seekRequests = null
    job?.cancel()
    job = null
  }

  private suspend fun processFromPosition(
    request: RealtimeSubtitleRequest,
    restartPositionMs: Long,
    timeline: RealtimeSubtitleTimeline,
    positionProvider: () -> Long,
    onProgress: (RealtimeProgress) -> Unit,
    onNewContent: (String) -> Unit,
  ): Boolean {
    val firstChunkStart =
      (restartPositionMs - SEEK_PREROLL_MS)
        .coerceIn(0L, (request.videoDurationMs - 1L).coerceAtLeast(0L)) / CHUNK_STEP_MS * CHUNK_STEP_MS
    val totalChunks =
      ((request.videoDurationMs - firstChunkStart + CHUNK_STEP_MS - 1L) / CHUNK_STEP_MS)
        .toInt()
        .coerceAtLeast(1)
    var nextChunkStart = firstChunkStart
    var completedChunks = 0
    val preference = context.getSharedPreferences("tinyasr", 0).getString("lookahead", "20")
    var lookAhead = preference?.toLongOrNull()?.coerceIn(10, 120)?.times(1000) ?: LOOKAHEAD_MS
    val power = context.getSystemService(android.os.PowerManager::class.java)

    while (currentCoroutineContext().isActive && nextChunkStart < request.videoDurationMs) {
      val playbackPosition = maxOf(restartPositionMs, positionProvider()).coerceIn(0L, request.videoDurationMs)
      val allowedStart = (playbackPosition + lookAhead).coerceAtMost(request.videoDurationMs)
      if (nextChunkStart > allowedStart) {
        delay(POSITION_WAIT_MS)
        continue
      }

      emitProgress(
        onProgress,
        completedChunks,
        totalChunks,
        context.getString(
          R.string.realtime_subtitles_processing,
          (completedChunks + 1).coerceAtMost(totalChunks),
          totalChunks,
        ),
      )
      val before = android.os.SystemClock.elapsedRealtime()
      val chunk = transcribeChunk(request, nextChunkStart)
      if (preference == "Adaptive") {
        val cost = android.os.SystemClock.elapsedRealtime() - before
        val hot =
          android.os.Build.VERSION.SDK_INT >= 29 &&
            (power?.currentThermalStatus ?: 0) >= android.os.PowerManager.THERMAL_STATUS_MODERATE
        lookAhead =
          when {
            hot || power?.isPowerSaveMode == true -> 10_000L
            cost < CHUNK_STEP_MS / 3 -> 60_000L
            else -> 30_000L
          }
      }
      currentCoroutineContext().ensureActive()
      var candidates =
        timeline.absoluteCandidates(
          chunkStartMs = chunk.startMs,
          chunkDurationMs = chunk.endMs - chunk.startMs,
          segments = chunk.transcript.segments,
        )
      check(request.audioStillSelected()) { "Audio track changed" }
      if (!request.targetLanguage.isNullOrBlank() && candidates.isNotEmpty()) {
        emitProgress(
          onProgress,
          completedChunks,
          totalChunks,
          context.getString(R.string.realtime_subtitles_translating),
        )
        val translation =
          aiService.translateRealtimeCues(
            candidates.map(RealtimeSubtitleCue::sourceText),
            request.targetLanguage,
          )
        translation
          .onSuccess { translated ->
            candidates = candidates.mapIndexed { index, cue -> cue.copy(displayText = translated[index]) }
          }.onFailure {
            emitProgress(
              onProgress,
              completedChunks,
              totalChunks,
              context.getString(R.string.realtime_subtitles_translation_fallback),
            )
          }
      }

      check(request.audioStillSelected()) { "Audio track changed" }
      if (candidates.isNotEmpty()) {
        val snapshot = timeline.merge(candidates).toSrt()
        withContext(Dispatchers.Main) { onNewContent(snapshot) }
      }
      completedChunks++
      emitProgress(
        onProgress,
        completedChunks,
        totalChunks,
        context.getString(
          R.string.realtime_subtitles_processing,
          completedChunks.coerceAtMost(totalChunks),
          totalChunks,
        ),
      )
      nextChunkStart += CHUNK_STEP_MS
    }

    return nextChunkStart >= request.videoDurationMs
  }

  private suspend fun transcribeChunk(
    request: RealtimeSubtitleRequest,
    startMs: Long,
  ): TranscribedChunk {
    val endMs = (startMs + CHUNK_DURATION_MS).coerceAtMost(request.videoDurationMs)
    check(request.audioStillSelected()) { "Audio track changed" }
    request.archive?.get(startMs)?.let { return TranscribedChunk(startMs, endMs, it) }
    val audioFile = audioExtractor.extract(request.mediaInput, startMs, endMs)
    try {
      val speech = checkNotNull(request.localSession).transcribe(audioFile)
      currentCoroutineContext().ensureActive()
      request.archive?.put(startMs, speech)
      return TranscribedChunk(startMs, endMs, speech)
    } finally {
      audioFile.delete()
    }
  }

  private suspend fun emitProgress(
    callback: (RealtimeProgress) -> Unit,
    chunkIndex: Int,
    totalChunks: Int,
    stage: String,
  ) {
    withContext(Dispatchers.Main) {
      callback(RealtimeProgress(chunkIndex.coerceAtMost(totalChunks), totalChunks, stage))
    }
  }

  private data class TranscribedChunk(
    val startMs: Long,
    val endMs: Long,
    val transcript: SpeechTranscript,
  )

  private class SessionCompleted : RuntimeException()
}
