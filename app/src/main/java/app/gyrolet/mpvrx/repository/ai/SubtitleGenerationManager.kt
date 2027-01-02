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
import android.net.Uri
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AiPreferences
import app.gyrolet.mpvrx.preferences.FullSubtitleEngine
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import app.gyrolet.mpvrx.ui.components.AppToast as Toast

internal data class SubtitleGenerationRequest(
  val media: String,
  val audioTrackId: Int,
  val title: String,
  val mediaInput: RealtimeMediaInput,
  val videoDurationMs: Long,
  val engine: FullSubtitleEngine,
  /** TinyASR's spoken language and model; Gemini detects the language itself. */
  val language: String,
  val model: File,
  val english: Boolean,
  val output: File,
  val automatic: Boolean = false,
)

data class SubtitleGenerationState(
  val running: Boolean = false,
  val progress: Float = 0f,
  val stage: String = "",
  val title: String = "",
)

internal data class FinishedSubtitle(
  val request: SubtitleGenerationRequest,
) {
  val label: String
    get() {
      val engine = if (request.engine == FullSubtitleEngine.GEMINI) "Gemini" else "TinyASR"
      val language = if (request.engine == FullSubtitleEngine.GEMINI) "" else request.language
      val detail = listOf(language, if (request.english) "English" else "").filter { it.isNotBlank() }
      return if (detail.isEmpty()) engine else "$engine (${detail.joinToString(" → ")})"
    }
}

/** Runs one full-file subtitle job at a time, independently of the player screen. */
class SubtitleGenerationManager(
  private val context: Context,
  private val preferences: AiPreferences,
  private val gemini: SubtitleGenerationService,
  private val aiService: AiService,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var job: Job? = null
  private var automaticTrack: Pair<String, Int>? = null

  @Synchronized
  internal fun stopStaleAutomatic(
    media: String?,
    track: Int,
  ) {
    val current = automaticTrack ?: return
    if (current.first != media || current.second != track) job?.cancel()
  }

  /** Whether the running job was started with the background service. */
  private var inBackground = false

  private val _state = MutableStateFlow(SubtitleGenerationState())
  val state = _state.asStateFlow()

  private val _finished = MutableSharedFlow<FinishedSubtitle>(extraBufferCapacity = 1)
  internal val finished = _finished.asSharedFlow()

  init {
    scope.launch {
      preferences.globalEnabled.changes().collect { enabled -> if (!enabled) cancel() }
    }
  }

  /** Returns false if another video is still being processed. */
  @Synchronized
  internal fun start(request: SubtitleGenerationRequest): Boolean {
    if (job?.isCompleted == false) return false
    val stage =
      context.getString(
        if (request.engine == FullSubtitleEngine.GEMINI) {
          R.string.subtitle_generation_transcribing_gemini
        } else {
          R.string.tiny_transcribing_on_device
        },
      )
    _state.value = SubtitleGenerationState(running = true, stage = stage, title = request.title)
    val newJob = scope.launch(start = CoroutineStart.LAZY) { run(request) }
    newJob.invokeOnCompletion { _state.value = SubtitleGenerationState() }
    automaticTrack = if (request.automatic) request.media to request.audioTrackId else null
    job = newJob
    inBackground =
      preferences.backgroundSubtitleGeneration.get() &&
      SubtitleGenerationBackgroundService.start(context, request.mediaInput.source)
    newJob.start()
    return true
  }

  @Synchronized
  fun cancel() {
    job?.cancel()
  }

  /** Without the background service, leaving the video ends the job. */
  @Synchronized
  fun onPlayerClosed() {
    if (!inBackground) cancel()
  }

  private suspend fun run(request: SubtitleGenerationRequest) {
    try {
      val journal =
        if (!request.english && request.engine == FullSubtitleEngine.TINY_ASR) {
          TranscriptJournal(request.output, request.videoDurationMs)
        } else {
          null
        }
      val transcript = transcribe(request, journal)
      val text =
        if (request.english) {
          _state.update {
            it.copy(
              progress = 0.95f,
              stage = context.getString(R.string.subtitle_generation_translating),
            )
          }
          aiService.translateSubtitle(transcript, "English", "srt").getOrThrow()
        } else {
          transcript
        }
      Tiny.store(request.output, text)
      journal?.finish()
      Tiny.store(request.output.companionFile("title"), request.title + " · " + request.language)
      _finished.emit(FinishedSubtitle(request))
      toast(context.getString(R.string.subtitle_generation_done, request.title))
    } catch (cancellation: CancellationException) {
      throw cancellation
    } catch (error: Exception) {
      Log.e("SubtitleGeneration", "Generation failed", error)
      toast(context.getString(R.string.subtitle_generation_failed, error.message.orEmpty()))
    } catch (error: LinkageError) {
      toast(context.getString(R.string.tiny_unavailable_on_this_device))
    }
  }

  private suspend fun transcribe(
    request: SubtitleGenerationRequest,
    journal: TranscriptJournal?,
  ): String {
    if (request.engine == FullSubtitleEngine.GEMINI) {
      return gemini.generateSubtitles(request.mediaInput, request.videoDurationMs) { fraction ->
        _state.update { it.copy(progress = fraction * 0.9f) }
      }
    }
    val context = currentCoroutineContext()
    val startedAt = android.os.SystemClock.elapsedRealtime()
    val initialSeconds = (journal?.resumeMs ?: 0L) / 1000
    return Tiny.generate(
      this.context,
      Uri.parse(request.mediaInput.source),
      request.model,
      false,
      request.language,
      request.mediaInput.audioTrackOrdinal,
      request.mediaInput.expectedTracks,
      journal,
    ) { seconds ->
      context.ensureActive()
      val fraction = (seconds * 1000f / request.videoDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
      _state.update {
        val elapsedMs = android.os.SystemClock.elapsedRealtime() - startedAt
        val rate = (seconds - initialSeconds) * 1000.0 / elapsedMs.coerceAtLeast(1)
        val estimate =
          if (rate > 0 && elapsedMs >= 2000) {
            val remaining = ((request.videoDurationMs / 1000 - seconds).coerceAtLeast(0) / rate).toLong()
            java.lang.String.format(
              java.util.Locale.getDefault(),
              " · %.1f× · ~%d:%02d",
              rate,
              remaining / 60,
              remaining % 60,
            )
          } else {
            ""
          }
        it.copy(
          progress = fraction * (if (request.english) 0.9f else 1f),
          stage = this.context.getString(R.string.tiny_processed, seconds) + estimate,
        )
      }
    }
  }

  private suspend fun toast(message: String) =
    withContext(Dispatchers.Main) { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
}
