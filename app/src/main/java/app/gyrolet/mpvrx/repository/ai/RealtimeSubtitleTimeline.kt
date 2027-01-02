/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository.ai

import java.util.Locale

internal data class RealtimeSubtitleCue(
  val startMs: Long,
  val endMs: Long,
  val sourceText: String,
  val displayText: String = sourceText,
)

internal class RealtimeSubtitleTimeline {
  private val cues = mutableListOf<RealtimeSubtitleCue>()

  fun absoluteCandidates(
    chunkStartMs: Long,
    chunkDurationMs: Long,
    segments: List<SpeechSegment>,
  ): List<RealtimeSubtitleCue> {
    val clipped = ExperimentalBloodTiming.clip(segments, chunkDurationMs)
    return segments.mapIndexedNotNull { index, segment ->
      val sourceText = segment.text.trim()
      if (sourceText.isEmpty()) return@mapIndexedNotNull null

      val relativeStart = clipped?.get(index * 2) ?: segment.startMs.coerceIn(0L, chunkDurationMs)
      val relativeEnd = clipped?.get(index * 2 + 1) ?: segment.endMs.coerceIn(relativeStart, chunkDurationMs)
      if (relativeEnd <= relativeStart) return@mapIndexedNotNull null

      RealtimeSubtitleCue(
        startMs = chunkStartMs + relativeStart,
        endMs = chunkStartMs + relativeEnd,
        sourceText = sourceText,
      )
    }
  }

  fun merge(incoming: List<RealtimeSubtitleCue>): List<RealtimeSubtitleCue> {
    incoming.forEach { candidate ->
      val duplicateIndex =
        cues.indexOfFirst { existing ->
          overlaps(existing, candidate) && isEquivalentText(existing.sourceText, candidate.sourceText)
        }
      if (duplicateIndex < 0) {
        cues += candidate
      } else {
        val existing = cues[duplicateIndex]
        val preferred = if (candidate.sourceText.length > existing.sourceText.length) candidate else existing
        cues[duplicateIndex] =
          preferred.copy(
            startMs = minOf(existing.startMs, candidate.startMs),
            endMs = maxOf(existing.endMs, candidate.endMs),
          )
      }
    }
    cues.sortBy(RealtimeSubtitleCue::startMs)
    // Adjacent recognition windows can disagree on the words at the seam.
    // Keep the longer cue at equal starts and never display two windows at once.
    val visible = ArrayList<RealtimeSubtitleCue>(cues.size)
    for (cue in cues) {
      val previous = visible.lastOrNull()
      if (previous != null && previous.endMs > cue.startMs) {
        if (cue.endMs <= previous.endMs) continue
        if (previous.startMs == cue.startMs) {
          visible.removeAt(visible.lastIndex)
        } else {
          visible[visible.lastIndex] = previous.copy(endMs = cue.startMs)
        }
      }
      visible.add(cue)
    }
    // Leave short words readable until the next cue.
    return visible.mapIndexed { index, cue ->
      val next = visible.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
      cue.copy(endMs = minOf(next, maxOf(cue.endMs, cue.startMs + 700)))
    }
  }

  private fun overlaps(
    first: RealtimeSubtitleCue,
    second: RealtimeSubtitleCue,
  ): Boolean = minOf(first.endMs, second.endMs) > maxOf(first.startMs, second.startMs)

  private fun isEquivalentText(
    first: String,
    second: String,
  ): Boolean {
    val normalizedFirst = normalize(first)
    val normalizedSecond = normalize(second)
    if (normalizedFirst == normalizedSecond) return true
    if (normalizedFirst.isEmpty() || normalizedSecond.isEmpty()) return false

    val shorter = if (normalizedFirst.length <= normalizedSecond.length) normalizedFirst else normalizedSecond
    val longer = if (normalizedFirst.length > normalizedSecond.length) normalizedFirst else normalizedSecond
    return shorter.length >= longer.length * 3 / 4 && longer.contains(shorter)
  }

  private fun normalize(text: String): String =
    text
      .lowercase(Locale.ROOT)
      .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
      .trim()
      .replace(Regex("\\s+"), " ")
}

internal fun List<RealtimeSubtitleCue>.toSrt(): String =
  mapIndexed { index, cue ->
    "${index + 1}\n${formatSrtTime(cue.startMs)} --> ${formatSrtTime(cue.endMs)}\n${cue.displayText.trim()}"
  }.joinToString("\n\n")

private fun formatSrtTime(milliseconds: Long): String {
  val hours = milliseconds / 3_600_000
  val minutes = (milliseconds % 3_600_000) / 60_000
  val seconds = (milliseconds % 60_000) / 1000
  val millis = milliseconds % 1000
  return "%02d:%02d:%02d,%03d".format(Locale.ROOT, hours, minutes, seconds, millis)
}
