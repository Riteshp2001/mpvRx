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
import app.gyrolet.mpvrx.preferences.AiPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Full-file SRT subtitles through Gemini speech-to-text. On-device generation lives in [Tiny]. */
class SubtitleGenerationService(
  context: Context,
  private val preferences: AiPreferences,
  private val geminiClient: GeminiClient,
) {
  companion object {
    // Gemini has word timestamps and tight request quotas, so it gets long chunks, a few at a time.
    private const val CHUNK_DURATION_MS = 120_000L
    private const val CHUNK_STEP_MS = CHUNK_DURATION_MS - 2_000L
    private const val PARALLEL_CHUNKS = 2
    private val RATE_LIMIT_WAITS_MS = longArrayOf(5_000L, 20_000L, 40_000L)
  }

  private val audioExtractor = RealtimeAudioChunkExtractor(context)

  /** [onProgress] receives the finished fraction, 0..1. */
  internal suspend fun generateSubtitles(
    mediaInput: RealtimeMediaInput,
    videoDurationMs: Long,
    onProgress: (Float) -> Unit,
  ): String =
    withContext(Dispatchers.IO) {
      require(videoDurationMs > 0L) { "Video duration is unavailable" }
      val totalChunks = ((videoDurationMs + CHUNK_STEP_MS - 1) / CHUNK_STEP_MS).toInt()
      val segments = mutableListOf<SpeechSegment>()
      // One decoder at a time: some devices have very few.
      val extraction = Mutex()
      var completed = 0

      (0 until totalChunks).chunked(PARALLEL_CHUNKS).forEach { batch ->
        val transcripts =
          coroutineScope {
            batch
              .map { index ->
                async {
                  val startMs = index * CHUNK_STEP_MS
                  val endMs = (startMs + CHUNK_DURATION_MS).coerceAtMost(videoDurationMs)
                  val audio = extraction.withLock { audioExtractor.extract(mediaInput, startMs, endMs) }
                  try {
                    transcribeWithRetry(audio).getOrElse { error ->
                      throw IllegalStateException(
                        "Transcription failed for chunk ${index + 1}/$totalChunks: ${error.message}",
                        error,
                      )
                    }
                  } finally {
                    audio.delete()
                  }
                }
              }.awaitAll()
          }

        batch.zip(transcripts).forEach { (index, transcript) ->
          val startMs = index * CHUNK_STEP_MS
          val endMs = (startMs + CHUNK_DURATION_MS).coerceAtMost(videoDurationMs)
          val relative =
            transcript.segments.ifEmpty {
              if (transcript.text.isBlank()) {
                emptyList()
              } else {
                listOf(SpeechSegment(0L, endMs - startMs, transcript.text.trim()))
              }
            }
          val previousEndMs = segments.lastOrNull()?.endMs ?: 0L
          // With word timestamps, a cue mostly covered by the last chunk is a repeat.
          segments +=
            relative
              .map { SpeechSegment(startMs + it.startMs, startMs + it.endMs, it.text) }
              .filter { (it.startMs + it.endMs) / 2 > previousEndMs }
          segments.sortBy { it.startMs }
          deduplicateSegments(segments)
        }
        completed += batch.size
        onProgress(completed.toFloat() / totalChunks)
      }

      check(segments.isNotEmpty()) { "No speech detected" }
      toSrt(segments)
    }

  /** Parallel requests hit per-minute limits sooner, so a rate-limited chunk waits and tries again. */
  private suspend fun transcribeWithRetry(audioFile: File): Result<SpeechTranscript> {
    var result = transcribe(audioFile)
    for (waitMs in RATE_LIMIT_WAITS_MS) {
      val message = result.exceptionOrNull()?.message ?: break
      if ("429" !in message) break
      delay(waitMs)
      result = transcribe(audioFile)
    }
    return result
  }

  private suspend fun transcribe(audioFile: File): Result<SpeechTranscript> {
    check(preferences.enabled.get()) { "Online AI is turned off" }
    val key = preferences.geminiApiKey.get()
    check(key.isNotBlank()) { "Gemini API key is not configured" }
    // No language hint: Gemini detects the spoken language itself.
    return geminiClient.transcribe(key, audioFile, null, preferences.geminiSttModel.get())
  }

  private fun deduplicateSegments(segments: MutableList<SpeechSegment>) {
    var i = 0
    while (i < segments.size - 1) {
      val current = segments[i]
      val next = segments[i + 1]
      if (current.endMs >= next.startMs && current.text == next.text) {
        segments.removeAt(i + 1)
      } else {
        i++
      }
    }
  }

  private fun toSrt(segments: List<SpeechSegment>): String =
    segments
      .mapIndexed { index, segment ->
        "${index + 1}\n${formatSrtTime(segment.startMs)} --> ${formatSrtTime(segment.endMs)}\n${segment.text.trim()}"
      }.joinToString("\n\n")

  private fun formatSrtTime(ms: Long): String {
    val hours = ms / 3_600_000
    val minutes = (ms % 3_600_000) / 60_000
    val seconds = (ms % 60_000) / 1000
    val millis = ms % 1000
    return "%02d:%02d:%02d,%03d".format(hours, minutes, seconds, millis)
  }

}
