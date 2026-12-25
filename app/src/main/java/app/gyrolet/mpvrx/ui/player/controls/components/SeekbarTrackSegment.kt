/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.ui.graphics.Color
import app.gyrolet.mpvrx.ui.player.SkipSegment
import kotlin.math.round

internal data class SeekbarTrackSegment(
  val start: Float,
  val end: Float,
)

internal data class SeekbarSkipSpan(
  val startFraction: Float,
  val endFraction: Float,
  val playedColor: Color,
  val bufferedColor: Color,
  val unplayedColor: Color,
)

internal data class ResolvedSeekbarSkipSpan(
  val startPx: Float,
  val endPx: Float,
  val playedColor: Color,
  val bufferedColor: Color,
  val unplayedColor: Color,
)

private const val SKIP_UNPLAYED_ALPHA = 0.36f
private const val SKIP_BUFFERED_ALPHA = 0.42f

internal fun buildSeekbarSkipSpans(
  skipSegments: List<SkipSegment>,
  duration: Float,
): List<SeekbarSkipSpan> {
  if (duration <= 0f || skipSegments.isEmpty()) return emptyList()
  val durationDouble = duration.toDouble()
  return skipSegments
    .asSequence()
    .filter { it.isValid && it.startSeconds.isFinite() && it.endSeconds.isFinite() }
    .mapNotNull { segment ->
      val start = (segment.startSeconds / durationDouble).toFloat().coerceIn(0f, 1f)
      val end = (segment.endSeconds / durationDouble).toFloat().coerceIn(start, 1f)
      if (end <= start) return@mapNotNull null
      val accent = segment.type.accentColor
      SeekbarSkipSpan(
        startFraction = start,
        endFraction = end,
        playedColor = accent,
        // Composited over unplayedColor (~0.36 alpha), yielding ~0.63 effective alpha.
        bufferedColor = accent.copy(alpha = SKIP_BUFFERED_ALPHA),
        unplayedColor = accent.copy(alpha = SKIP_UNPLAYED_ALPHA),
      )
    }.sortedBy(SeekbarSkipSpan::startFraction)
    .toList()
}

internal fun resolveSeekbarSkipSpans(
  skipSpans: List<SeekbarSkipSpan>,
  trackWidth: Float,
  minWidthPx: Float,
): List<ResolvedSeekbarSkipSpan> {
  if (trackWidth <= 0f || skipSpans.isEmpty()) return emptyList()
  val clampedMinWidth = minWidthPx.coerceIn(0f, trackWidth)
  val resolved = ArrayList<ResolvedSeekbarSkipSpan>(skipSpans.size)
  var cursorPx = 0f
  for (i in skipSpans.indices) {
    val span = skipSpans[i]
    val rawStart = span.startFraction * trackWidth
    val rawEnd = span.endFraction * trackWidth
    val width = maxOf(rawEnd - rawStart, clampedMinWidth)
    val startPx = rawStart.coerceIn(0f, (trackWidth - width).coerceAtLeast(0f))
    val endPx = (startPx + width).coerceAtMost(trackWidth)
    val clampedStart = maxOf(startPx, cursorPx)
    if (endPx - clampedStart > 0.5f) {
      resolved +=
        ResolvedSeekbarSkipSpan(
          startPx = clampedStart,
          endPx = endPx,
          playedColor = span.playedColor,
          bufferedColor = span.bufferedColor,
          unplayedColor = span.unplayedColor,
        )
      cursorPx = endPx
    }
  }
  return resolved
}

internal fun hasSkipSpanOverlap(
  rangeStart: Float,
  rangeEnd: Float,
  skipSpans: List<ResolvedSeekbarSkipSpan>,
): Boolean {
  for (i in skipSpans.indices) {
    val span = skipSpans[i]
    if (span.endPx <= rangeStart) continue
    if (span.startPx >= rangeEnd) break
    return true
  }
  return false
}

private fun snapInternalBoundary(
  x: Float,
  rangeStart: Float,
  rangeEnd: Float,
): Float {
  val snapped = round(x).coerceIn(rangeStart, rangeEnd)
  return when {
    snapped - rangeStart < 0.5f -> rangeStart
    rangeEnd - snapped < 0.5f -> rangeEnd
    else -> snapped
  }
}

/**
 * Splits `[rangeStart, rangeEnd]` into contiguous normal and skip-colored sub-ranges.
 * Internal color transitions are snapped to integer pixel boundaries so adjacent
 * rectangles or clipped wave strokes meet without sub-pixel alpha seams.
 */
internal inline fun forEachColoredSubRange(
  rangeStart: Float,
  rangeEnd: Float,
  skipSpans: List<ResolvedSeekbarSkipSpan>,
  normalColor: Color,
  pickSkipColor: (ResolvedSeekbarSkipSpan) -> Color,
  block: (startX: Float, endX: Float, color: Color) -> Unit,
) {
  if (rangeEnd <= rangeStart) return
  if (skipSpans.isEmpty()) {
    block(rangeStart, rangeEnd, normalColor)
    return
  }

  var cursor = rangeStart
  for (i in skipSpans.indices) {
    val span = skipSpans[i]
    if (span.endPx <= cursor) continue
    if (span.startPx >= rangeEnd) break

    val spanStart = snapInternalBoundary(maxOf(span.startPx, cursor), rangeStart, rangeEnd)
    val spanEnd = snapInternalBoundary(minOf(span.endPx, rangeEnd), rangeStart, rangeEnd)
    if (spanStart > cursor) {
      block(cursor, spanStart, normalColor)
    }
    if (spanEnd > spanStart) {
      block(spanStart, spanEnd, pickSkipColor(span))
      cursor = spanEnd
    }
  }
  if (cursor < rangeEnd) {
    block(cursor, rangeEnd, normalColor)
  }
}

/**
 * Splits a track around chapter boundaries and any extra visual gaps, merging
 * overlapping gaps so every seekbar style gets identical chapter geometry.
 */
internal fun seekbarTrackSegments(
  chapterStarts: List<Float>,
  duration: Float,
  trackWidth: Float,
  chapterGapHalf: Float,
  extraGaps: List<Pair<Float, Float>> = emptyList(),
): List<SeekbarTrackSegment> {
  if (trackWidth <= 0f) return emptyList()

  val gaps =
    buildList {
      if (duration > 0f) {
        chapterStarts.forEach { chapterStart ->
          if (!chapterStart.isFinite()) return@forEach
          val center = (chapterStart / duration).coerceIn(0f, 1f) * trackWidth
          if (center > chapterGapHalf && center < trackWidth - chapterGapHalf) {
            add(center - chapterGapHalf to center + chapterGapHalf)
          }
        }
      }
      extraGaps.forEach { (start, end) ->
        val safeStart = start.coerceIn(0f, trackWidth)
        val safeEnd = end.coerceIn(0f, trackWidth)
        if (safeEnd > safeStart) add(safeStart to safeEnd)
      }
    }.sortedBy(Pair<Float, Float>::first)

  val segments = mutableListOf<SeekbarTrackSegment>()
  var cursor = 0f
  gaps.forEach { (gapStart, gapEnd) ->
    if (gapStart > cursor) {
      segments += SeekbarTrackSegment(cursor, gapStart)
    }
    cursor = maxOf(cursor, gapEnd)
  }
  if (cursor < trackWidth) {
    segments += SeekbarTrackSegment(cursor, trackWidth)
  }

  return segments
}
