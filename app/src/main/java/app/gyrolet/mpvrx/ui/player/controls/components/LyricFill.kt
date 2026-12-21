/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Shared sweep from FloatingLyricsPill, based on Mochy Music (GPL-3.0):
 * https://github.com/realidkroo/Mochy-Music/tree/bde01cb4321895c406ca93679462447236c2b2c3
 * See app/src/main/kotlin/com/mochyy/mochymusic/floating in that revision.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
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
internal fun romanizationTokenSpans(romanization: String): List<Pair<Int, Int>> = buildList {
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

internal fun lyricSweepX(
  layout: TextLayoutResult,
  head: Float,
  rtl: Boolean,
): Float {
  val length = layout.layoutInput.text.length
  if (length == 0) return 0f
  if (head >= length) return if (rtl) 0f else layout.size.width.toFloat()
  val index = head.toInt().coerceIn(0, length - 1)
  val box = layout.getBoundingBox(index)
  val fraction = (head - index).coerceIn(0f, 1f)
  return if (rtl) box.right - box.width * fraction else box.left + box.width * fraction
}

/** The floating pill's soft glyph sweep, clipped per visual line when fullscreen text wraps. */
internal fun DrawScope.drawLyricFill(
  layout: TextLayoutResult,
  head: Float,
  rtl: Boolean,
  activeColor: Color,
  inactiveColor: Color,
) {
  when {
    head <= 0f -> drawText(layout, color = inactiveColor)
    head >= layout.layoutInput.text.length -> drawText(layout, color = activeColor)
    else -> {
      val x = lyricSweepX(layout, head, rtl)
      val direction = if (rtl) -1f else 1f
      val brush =
        Brush.horizontalGradient(
          0f to activeColor,
          1f to inactiveColor,
          startX =
            x - layout.layoutInput.style.fontSize
              .toPx() * 0.55f * direction,
          endX = x + 2.dp.toPx() * direction,
        )
      if (layout.lineCount == 1) {
        drawText(layout, brush = brush, alpha = 1f)
      } else {
        val line = layout.getLineForOffset(head.toInt())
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
  maxLines: Int = Int.MAX_VALUE,
  softWrap: Boolean = true,
  onTextLayout: (TextLayoutResult) -> Unit = {},
) {
  val spans = remember(text, words, endTimeMs) { lyricWordSpans(text, words, endTimeMs) }
  var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
  val reducedMotion = AppMotion.playerReducedMotion()
  val rtl = remember(text) { text.hasRtlDirection() }
  Text(
    text = text,
    color = if (spans.isEmpty() || reducedMotion) activeColor else inactiveColor,
    style =
      style.copy(
        fontSize = fontSize,
        fontFamily = fontFamilyForText(text),
        textAlign = textAlign,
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
            measured,
            lyricCharacterPosition(text.length, spans, positionMs.value),
            rtl,
            activeColor,
            inactiveColor,
          )
        }
      },
  )
}

/**
 * Draws a soft shadow glow behind each span, clipped to that span's glyphs.
 *
 * The glow is a pure function of the playback position, evaluated in the draw
 * phase: it grows continuously from nothing while its span is sung, then
 * settles to the halo ([haloAlpha]/[haloBlurRadius]) over [settleMs] once the
 * span passes — the value at the end of the span equals the peak, so there is
 * no pop at either boundary. The glyphs themselves are drawn transparent so
 * only the blurred shadow shows; the caller draws the real fill underneath.
 */
internal fun DrawScope.drawLyricWordGlow(
  layout: TextLayoutResult,
  spans: List<LyricWordSpan>,
  positionMs: Long,
  glowColor: Color,
  peakAlpha: Float,
  peakBlurRadius: Float,
  haloAlpha: Float,
  haloBlurRadius: Float,
  settleMs: Long = 450L,
) {
  val settle = settleMs.coerceAtLeast(1L)
  for (span in spans) {
    val duration = (span.end - span.start).coerceAtLeast(1L)
    val glowAlpha: Float
    val glowBlur: Float
    when {
      positionMs in span.start until span.end -> {
        val fill = ((positionMs - span.start).toFloat() / duration).coerceIn(0f, 1f)
        glowAlpha = peakAlpha * fill
        glowBlur = peakBlurRadius * fill
      }
      positionMs >= span.end -> {
        val decay = ((positionMs - span.end).toFloat() / settle).coerceIn(0f, 1f)
        val eased = 1f - (1f - decay) * (1f - decay)
        glowAlpha = peakAlpha + (haloAlpha - peakAlpha) * eased
        glowBlur = peakBlurRadius + (haloBlurRadius - peakBlurRadius) * eased
      }
      else -> continue
    }
    if (glowAlpha <= 0.01f || glowBlur <= 0.5f) continue

    // Clip per visual-line segment of the span (a span can wrap onto the next
    // line); the pad only lets this span's own shadow spill out of the clip,
    // the transparent glyphs paint nothing over neighbouring words.
    val shadow = Shadow(color = glowColor.copy(alpha = glowAlpha), offset = Offset.Zero, blurRadius = glowBlur)
    var charIndex = span.from
    while (charIndex < span.to) {
      val lineIndex = layout.getLineForOffset(charIndex)
      var lineEnd = charIndex + 1
      while (lineEnd < span.to && layout.getLineForOffset(lineEnd) == lineIndex) lineEnd++
      var left = Float.MAX_VALUE
      var right = Float.MIN_VALUE
      for (index in charIndex until lineEnd) {
        val box = layout.getBoundingBox(index)
        left = minOf(left, box.left)
        right = maxOf(right, box.right)
      }
      clipRect(
        left = left - glowBlur,
        top = layout.getLineTop(lineIndex) - glowBlur,
        right = right + glowBlur,
        bottom = layout.getLineBottom(lineIndex) + glowBlur,
      ) {
        drawText(layout, color = Color.Transparent, shadow = shadow)
      }
      charIndex = lineEnd
    }
  }
}

/**
 * Glowing word rendering on top of the proven per-character sweep: the sung
 * portion fills left-to-right exactly like [SweepingLyricText] (the head is
 * interpolated per character in the draw phase, so nothing recomposes per
 * frame and the glyphs never change weight/size mid-word), while a shadow
 * glow grows behind the word being sung and settles to a faint halo on the
 * words already passed. With a romanization line shown the glow runs hotter.
 */
@Composable
internal fun GlowingLyricText(
  text: String,
  words: List<SyncedWord>,
  endTimeMs: Long,
  positionMs: State<Long>,
  activeColor: Color,
  inactiveColor: Color,
  glowColor: Color,
  fontSize: TextUnit,
  textAlign: TextAlign,
  hasRomanization: Boolean,
  modifier: Modifier = Modifier,
) {
  val spans = remember(text, words, endTimeMs) { lyricWordSpans(text, words, endTimeMs) }
  if (spans.isEmpty()) {
    Text(
      text = text,
      color = activeColor,
      fontSize = fontSize,
      fontWeight = FontWeight.Black,
      fontFamily = fontFamilyForText(text),
      textAlign = textAlign,
      modifier = modifier,
    )
    return
  }
  var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
  val rtl = remember(text) { text.hasRtlDirection() }
  Text(
    text = text,
    color = inactiveColor,
    style =
      MaterialTheme.typography.headlineSmall.copy(
        fontWeight = FontWeight.Black,
        fontSize = fontSize,
        fontFamily = fontFamilyForText(text),
        textAlign = textAlign,
      ),
    onTextLayout = { layout = it },
    modifier =
      modifier.drawWithContent {
        val measured = layout
        if (measured == null) {
          drawContent()
        } else {
          val position = positionMs.value
          drawLyricFill(
            measured,
            lyricCharacterPosition(text.length, spans, position),
            rtl,
            activeColor,
            inactiveColor,
          )
          drawLyricWordGlow(
            measured,
            spans,
            position,
            glowColor,
            peakAlpha = if (hasRomanization) 0.55f else 0.45f,
            peakBlurRadius = if (hasRomanization) 26f else 20f,
            haloAlpha = if (hasRomanization) 0.30f else 0.22f,
            haloBlurRadius = if (hasRomanization) 12f else 9f,
          )
        }
      },
  )
}

/**
 * The romanization (romaji/pinyin/…) line shown on top of the lyric line:
 * small (16sp) text whose tokens are mapped onto the slices of the original
 * line they belong to (see [romanizationWordIntervals]) and lit in step with
 * those slices — the sweep head moves per character through the token, and a
 * soft shadow grows on the token being sung. Everything is evaluated in the
 * draw phase from the shared smoothed position, so the line neither
 * recomposes per frame nor changes glyph metrics while it lights up. Without
 * word timings, off the active line, or under reduced motion it rests as one
 * dim line.
 */
@Composable
internal fun AnimatedRomanizationText(
  romanization: String,
  words: List<SyncedWord>,
  endTimeMs: Long,
  positionMs: State<Long>,
  baseColor: Color,
  glowColor: Color,
  isActiveLine: Boolean,
  textAlign: TextAlign,
  modifier: Modifier = Modifier,
) {
  val reducedMotion = AppMotion.playerReducedMotion()
  val tokens = remember(romanization) { romanizationTokenSpans(romanization) }
  val spans =
    remember(romanization, words, endTimeMs, tokens) {
      val intervals = romanizationWordIntervals(words, tokens.size, endTimeMs)
      tokens.mapIndexedNotNull { index, (from, to) ->
        intervals.getOrNull(index)?.let { (start, end) -> LyricWordSpan(from, to, start, end) }
      }
    }
  var layout by remember(romanization) { mutableStateOf<TextLayoutResult?>(null) }
  val rtl = remember(romanization) { romanization.hasRtlDirection() }
  val restingColor = baseColor.copy(alpha = if (isActiveLine) 0.6f else 0.5f)
  Text(
    text = romanization,
    color = restingColor,
    fontSize = 16.sp,
    fontWeight = FontWeight.Normal,
    fontFamily = fontFamilyForText(romanization),
    textAlign = textAlign,
    onTextLayout = { layout = it },
    modifier =
      modifier.drawWithContent {
        val measured = layout
        if (measured == null) {
          drawContent()
        } else if (spans.isEmpty() || reducedMotion || !isActiveLine) {
          drawText(measured, color = restingColor)
        } else {
          val position = positionMs.value
          drawLyricFill(
            measured,
            lyricCharacterPosition(romanization.length, spans, position),
            rtl,
            activeColor = baseColor.copy(alpha = 0.85f),
            inactiveColor = baseColor.copy(alpha = 0.4f),
          )
          drawLyricWordGlow(
            measured,
            spans,
            position,
            glowColor,
            peakAlpha = 0.5f,
            peakBlurRadius = 10f,
            haloAlpha = 0f,
            haloBlurRadius = 0f,
            settleMs = 300L,
          )
        }
      },
  )
}

