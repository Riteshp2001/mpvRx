/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Shared sweep from FloatingLyricsPill, based on Mochy Music (GPL-3.0):
 * https://github.com/realidkroo/Mochy-Music/tree/bde01cb4321895c406ca93679462447236c2b2c3
 * See app/src/main/kotlin/com/mochyy/mochymusic/floating in that revision.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import android.icu.text.BreakIterator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.domain.lyrics.SyncedWord
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.fontFamilyForText

internal data class LyricWordSpan(
  val from: Int,
  val to: Int,
  val start: Long,
  val end: Long,
)

internal fun lyricWordEndTime(
  words: List<SyncedWord>,
  index: Int,
  lineEndTimeMs: Long?,
  nextLineTimeMs: Long? = null,
): Long {
  val start = words[index].time.toLong()
  val explicitEnd = words[index].endTime?.toLong()?.takeIf { it > start }
  if (explicitEnd != null) return explicitEnd
  return words
    .getOrNull(index + 1)
    ?.time
    ?.toLong()
    ?.takeIf { it > start }
    ?: lineEndTimeMs?.takeIf { it > start }
    ?: nextLineTimeMs?.takeIf { it > start }
    ?: (start + 600L)
}

internal fun lyricWordSpans(
  text: String,
  words: List<SyncedWord>,
  endTimeMs: Long,
): List<LyricWordSpan> =
  buildList {
    var cursor = 0
    for ((index, word) in words.withIndex()) {
      if (word.word.isEmpty()) continue
      val start = text.indexOf(word.word, cursor)
      if (start < 0) continue
      val end = start + word.word.length
      val endTime = lyricWordEndTime(words, index, endTimeMs)
      add(LyricWordSpan(start, end, word.time.toLong(), endTime))
      cursor = end
    }
  }

/**
 * Splits [romanization] into whitespace-separated token ranges, keeping the
 * original spacing/punctuation intact for drawing.
 */
internal fun romanizationTokenSpans(romanization: String): List<Pair<Int, Int>> =
  buildList {
    var index = 0
    while (index < romanization.length) {
      while (index < romanization.length && romanization[index].isWhitespace()) index++
      if (index >= romanization.length) break
      val start = index
      while (index < romanization.length && !romanization[index].isWhitespace()) index++
      add(start to index)
    }
  }

/**
 * Maps every romanization token onto the slice of the original line it belongs
 * to. The line is divided into [tokenCount] equal slices in *original-word
 * space* and each slice boundary is mapped through the real word timings, so a
 * token lights for exactly the span of the original word(s) it covers: tokens
 * spanning several original words stay lit across all of them, and tokens
 * outnumbering the original words subdivide a single word's duration instead
 * of bunching onto the same words. Boundaries are shared between neighbours,
 * so the intervals tile the line with no gaps or overlaps.
 */
internal fun romanizationWordIntervals(
  words: List<SyncedWord>,
  tokenCount: Int,
  endTimeMs: Long,
): List<Pair<Long, Long>> {
  if (tokenCount <= 0 || words.isEmpty()) return emptyList()
  val boundaries = ArrayList<Long>(words.size + 1)
  var previous = Long.MIN_VALUE
  for (word in words) {
    val start = word.time.toLong().coerceAtLeast(previous)
    boundaries += start
    previous = start
  }
  boundaries += lyricWordEndTime(words, words.lastIndex, endTimeMs).coerceAtLeast(previous)

  fun timeAt(fraction: Float): Long {
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped >= 1f) return boundaries.last()
    val position = clamped * words.size
    val index = position.toInt().coerceIn(0, words.size - 1)
    val local = (position - index).coerceIn(0f, 1f)
    val start = boundaries[index].toFloat()
    val end = boundaries[index + 1].toFloat()
    return (start + (end - start) * local).toLong()
  }

  return List(tokenCount) { index ->
    timeAt(index.toFloat() / tokenCount) to timeAt((index + 1).toFloat() / tokenCount)
  }
}

internal fun mappedLyricWordSpans(
  text: String,
  words: List<SyncedWord>,
  endTimeMs: Long,
): List<LyricWordSpan> {
  val tokens = romanizationTokenSpans(text)
  if (tokens.isEmpty() || words.isEmpty()) return emptyList()
  val intervals = romanizationWordIntervals(words, tokens.size, endTimeMs)
  return tokens.mapIndexedNotNull { index, (from, to) ->
    intervals.getOrNull(index)?.let { (start, end) -> LyricWordSpan(from, to, start, end) }
  }
}

internal fun lyricCharacterPosition(
  textLength: Int,
  spans: List<LyricWordSpan>,
  position: Long,
): Float {
  for (span in spans) {
    if (position < span.start) return span.from.toFloat()
    if (position < span.end) {
      val progress = ((position - span.start).toFloat() / (span.end - span.start).coerceAtLeast(1)).coerceIn(0f, 1f)
      return span.from + (span.to - span.from) * progress
    }
  }
  return if (spans.isEmpty()) 0f else textLength.toFloat()
}

private fun String.hasIndicScript(): Boolean = any { it in '\u0900'..'\u0DFF' }

private fun graphemeBoundaries(text: String): IntArray {
  val iterator = BreakIterator.getCharacterInstance()
  iterator.setText(text)
  val points = ArrayList<Int>(text.length + 1)
  var boundary = iterator.first()
  while (boundary != BreakIterator.DONE) {
    points.add(boundary)
    boundary = iterator.next()
  }
  return points.toIntArray()
}

internal fun containsDevanagari(text: String): Boolean =
  text.any { it in '\u0900'..'\u097F' || it in '\uA8E0'..'\uA8FF' }

private fun snapToGraphemeCluster(
  head: Float,
  boundaries: IntArray,
): Triple<Int, Int, Float> {
  if (boundaries.size < 2) return Triple(0, 0, 0f)
  val maxOffset = boundaries.last()
  if (head <= 0f) return Triple(boundaries[0], boundaries[1], 0f)
  if (head >= maxOffset) {
    return Triple(boundaries[boundaries.lastIndex - 1], maxOffset, 1f)
  }
  val raw = head.toInt()
  var clusterIdx = 0
  for (i in 0 until boundaries.lastIndex) {
    if (raw < boundaries[i + 1]) {
      clusterIdx = i
      break
    }
  }
  val cStart = boundaries[clusterIdx]
  val cEnd = boundaries[clusterIdx + 1]
  val fraction = ((head - cStart) / (cEnd - cStart).coerceAtLeast(1)).coerceIn(0f, 1f)
  return Triple(cStart, cEnd, fraction)
}

internal fun lyricSweepX(
  layout: TextLayoutResult,
  head: Float,
  rtl: Boolean,
  graphemes: IntArray? = null,
): Float {
  val length = layout.layoutInput.text.length
  if (length == 0) return 0f
  if (head >= length) return if (rtl) 0f else layout.size.width.toFloat()
  val text = layout.layoutInput.text.text
  if (graphemes != null || text.hasIndicScript()) {
    val bounds = graphemes ?: graphemeBoundaries(text)
    val (cStart, cEnd, fraction) = snapToGraphemeCluster(head, bounds)
    val startBox = layout.getBoundingBox(cStart.coerceIn(0, length - 1))
    val endBox = layout.getBoundingBox((cEnd - 1).coerceIn(0, length - 1))
    val left = minOf(startBox.left, endBox.left)
    val right = maxOf(startBox.right, endBox.right)
    val width = (right - left).coerceAtLeast(0f)
    return if (rtl) right - width * fraction else left + width * fraction
  }
  val index = head.toInt().coerceIn(0, length - 1)
  val box = layout.getBoundingBox(index)
  val fraction = (head - index).coerceIn(0f, 1f)
  return if (rtl) box.right - box.width * fraction else box.left + box.width * fraction
}

/** Clean soft left-to-right karaoke wipe without blur or glow, clipped per visual line when wrapped. */
internal fun DrawScope.drawLyricFill(
  layout: TextLayoutResult,
  head: Float,
  rtl: Boolean,
  activeColor: Color,
  inactiveColor: Color,
  graphemes: IntArray? = null,
) {
  when {
    head <= 0f -> drawText(layout, color = inactiveColor)
    head >= layout.layoutInput.text.length -> drawText(layout, color = activeColor)
    else -> {
      val text = layout.layoutInput.text.text
      val isDevanagari = containsDevanagari(text)
      val x = lyricSweepX(layout, head, rtl, graphemes)
      val direction = if (rtl) -1f else 1f
      val fontSizePx =
        layout.layoutInput.style.fontSize
          .toPx()
      // Slightly tighter gradient edge on Devanagari prevents double-bright conjunct bleed.
      val feather = if (isDevanagari) 0.25f else 0.55f
      val brush =
        Brush.horizontalGradient(
          0f to activeColor,
          1f to inactiveColor,
          startX = x - fontSizePx * feather * direction,
          endX = x + 2.dp.toPx() * direction,
        )
      if (layout.lineCount == 1) {
        drawText(layout, brush = brush, alpha = 1f)
      } else {
        val line = layout.getLineForOffset(head.toInt().coerceIn(0, layout.layoutInput.text.length - 1))
        val top = layout.getLineTop(line)
        val bottom = layout.getLineBottom(line)
        val right = layout.size.width.toFloat()
        clipRect(right = right, bottom = top) { drawText(layout, color = activeColor) }
        clipRect(right = right, top = top, bottom = bottom) { drawText(layout, brush = brush, alpha = 1f) }
        clipRect(right = right, top = bottom, bottom = layout.size.height.toFloat()) {
          drawText(layout, color = inactiveColor)
        }
      }
    }
  }
}

@Composable
internal fun SweepingLyricText(
  text: String,
  words: List<SyncedWord>,
  endTimeMs: Long,
  positionMs: State<Long>,
  activeColor: Color,
  inactiveColor: Color,
  fontSize: TextUnit,
  textAlign: TextAlign,
  modifier: Modifier = Modifier,
  style: TextStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
  lineHeightMultiplier: Float = 1.32f,
  maxLines: Int = Int.MAX_VALUE,
  softWrap: Boolean = true,
  useProportionalSpans: Boolean = false,
  explicitSpans: List<LyricWordSpan>? = null,
  onTextLayout: (TextLayoutResult) -> Unit = {},
) {
  val spans =
    remember(text, words, endTimeMs, useProportionalSpans, explicitSpans) {
      explicitSpans
        ?: if (useProportionalSpans) {
          mappedLyricWordSpans(text, words, endTimeMs)
        } else {
          lyricWordSpans(text, words, endTimeMs)
        }
    }
  val isDevanagari = remember(text) { containsDevanagari(text) }
  val graphemes = remember(text) { if (text.hasIndicScript()) graphemeBoundaries(text) else null }
  var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
  val reducedMotion = AppMotion.playerReducedMotion()
  val rtl = remember(text) { text.hasRtlDirection() }
  val resolvedWeight = if (isDevanagari && style.fontWeight == FontWeight.Black) FontWeight.Bold else style.fontWeight
  Text(
    text = text,
    color = if (spans.isEmpty() || reducedMotion) activeColor else inactiveColor,
    style =
      style.copy(
        fontSize = fontSize,
        lineHeight = fontSize * lineHeightMultiplier,
        fontWeight = resolvedWeight,
        fontFamily = fontFamilyForText(text),
        textAlign = textAlign,
        lineBreak = LineBreak.Paragraph.copy(strategy = LineBreak.Strategy.Balanced),
        platformStyle = PlatformTextStyle(includeFontPadding = true),
      ),
    maxLines = maxLines,
    softWrap = softWrap,
    onTextLayout = {
      layout = it
      onTextLayout(it)
    },
    modifier =
      modifier.drawWithContent {
        val measured = layout
        if (measured == null || spans.isEmpty() || reducedMotion) {
          drawContent()
        } else {
          drawLyricFill(
            layout = measured,
            head = lyricCharacterPosition(text.length, spans, positionMs.value),
            rtl = rtl,
            activeColor = activeColor,
            inactiveColor = inactiveColor,
            graphemes = graphemes,
          )
        }
      },
  )
}

/** The companion line shares the same draw-phase wipe and keeps its text layout intact. */
@Composable
internal fun AnimatedRomanizationText(
  romanization: String,
  words: List<SyncedWord>,
  endTimeMs: Long,
  positionMs: State<Long>,
  baseColor: Color,
  isActiveLine: Boolean,
  textAlign: TextAlign,
  modifier: Modifier = Modifier,
) {
  val animate = isActiveLine && !AppMotion.playerReducedMotion() && words.isNotEmpty()
  SweepingLyricText(
    text = romanization,
    words = if (animate) words else emptyList(),
    endTimeMs = endTimeMs,
    positionMs = positionMs,
    activeColor =
      baseColor.copy(
        alpha =
          if (animate) {
            0.85f
          } else if (isActiveLine) {
            0.60f
          } else {
            0.50f
          },
      ),
    inactiveColor = baseColor.copy(alpha = 0.40f),
    fontSize = 16.sp,
    textAlign = textAlign,
    modifier = modifier,
    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal),
    useProportionalSpans = true,
  )
}
