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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.domain.lyrics.SyncedWord
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.fontFamilyForText
import kotlin.math.PI
import kotlin.math.sin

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
 * ArchiveTune GLOW word rendering (ditto): each word fills with a smoothstep
 * progress, brightens from 45% to full alpha as it is sung, and carries a
 * coloured shadow glow that builds while the word is active
 * (blur 16 + 12 * fill^2, alpha 0.5 + 0.3 * fill^2) then settles to a faint
 * halo (blur 8, alpha 0.25) once passed. Words not yet sung sit at 35% alpha.
 * With a romanization line shown the glow runs hotter (alpha 0.6 + 0.3 * fill^2,
 * blur 20 + 12 * fill^2; passed blur 12, alpha 0.35) and every word is Bold.
 */
@Composable
internal fun GlowingLyricText(
  text: String,
  words: List<SyncedWord>,
  endTimeMs: Long,
  positionMs: State<Long>,
  activeColor: Color,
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
  val position = positionMs.value
  val styledText =
    buildAnnotatedString {
      var cursor = 0
      for (span in spans) {
        if (span.from > cursor) {
          // Gaps the word timings do not cover (spaces, punctuation between
          // syllables): dim like a word that has not been sung yet.
          withStyle(SpanStyle(color = activeColor.copy(alpha = 0.35f), fontWeight = FontWeight.Medium)) {
            append(text.substring(cursor, span.from))
          }
        }
        val duration = span.end - span.start
        val isWordActive = position in span.start..span.end
        val hasWordPassed = position > span.end
        val fillProgress =
          if (isWordActive && duration > 0) {
            val linear = ((position - span.start).toFloat() / duration).coerceIn(0f, 1f)
            linear * linear * (3f - 2f * linear)
          } else if (hasWordPassed) {
            1f
          } else {
            0f
          }
        val glowIntensity = fillProgress * fillProgress
        val brightness = 0.45f + (0.55f * fillProgress)
        val wordColor =
          when {
            isWordActive || hasWordPassed -> activeColor.copy(alpha = brightness)
            else -> activeColor.copy(alpha = 0.35f)
          }
        val wordWeight =
          if (hasRomanization) {
            FontWeight.Bold
          } else {
            when {
              isWordActive -> FontWeight.ExtraBold
              hasWordPassed -> FontWeight.Bold
              else -> FontWeight.Medium
            }
          }
        val floatOffset =
          if (isWordActive && fillProgress > 0.1f) {
            Offset(0f, -sin(fillProgress * PI).toFloat() * 0.5f)
          } else {
            Offset.Zero
          }
        val wordShadow =
          if (isWordActive && glowIntensity > 0.05f) {
            Shadow(
              color =
                glowColor.copy(
                  alpha = if (hasRomanization) 0.6f + (0.3f * glowIntensity) else 0.5f + (0.3f * glowIntensity)
                ),
              offset = floatOffset,
              blurRadius = if (hasRomanization) 20f + (12f * glowIntensity) else 16f + (12f * glowIntensity),
            )
          } else if (hasWordPassed) {
            Shadow(
              color = glowColor.copy(alpha = if (hasRomanization) 0.35f else 0.25f),
              offset = Offset.Zero,
              blurRadius = if (hasRomanization) 12f else 8f,
            )
          } else {
            null
          }
        withStyle(SpanStyle(color = wordColor, fontWeight = wordWeight, shadow = wordShadow)) {
          append(text.substring(span.from, span.to))
        }
        cursor = span.to
      }
      if (cursor < text.length) {
        withStyle(SpanStyle(color = activeColor.copy(alpha = 0.35f), fontWeight = FontWeight.Medium)) {
          append(text.substring(cursor))
        }
      }
    }
  Text(
    text = styledText,
    fontSize = fontSize,
    fontWeight = FontWeight.Black,
    fontFamily = fontFamilyForText(text),
    textAlign = textAlign,
    modifier = modifier,
  )
}

/**
 * The romanization (romaji/pinyin/…) line shown on top of the lyric line,
 * ditto ArchiveTune: small (16sp) text whose words are mapped proportionally
 * onto the original line's word timings and lit up in step with them — in
 * GLOW style, alpha 0.4 + 0.4 * fill with a growing shadow
 * (alpha 0.5 * fill, blur 10 * fill) on the word being sung. Without word
 * timings, or off the active line, it rests as one dim line.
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
  if (words.isEmpty() || !isActiveLine || reducedMotion) {
    Text(
      text = romanization,
      color = baseColor.copy(alpha = if (isActiveLine) 0.6f else 0.5f),
      fontSize = 16.sp,
      fontWeight = FontWeight.Normal,
      fontFamily = fontFamilyForText(romanization),
      textAlign = textAlign,
      modifier = modifier,
    )
    return
  }
  val position = positionMs.value
  val romanizedWords = remember(romanization) { romanization.split(" ").filter(String::isNotEmpty) }
  val styledText =
    buildAnnotatedString {
      romanizedWords.forEachIndexed { romIndex, romWord ->
        val wordIndex =
          (romIndex.toFloat() / romanizedWords.size * words.size).toInt().coerceIn(0, words.size - 1)
        val wordStartMs = words[wordIndex].time.toLong()
        val wordEndMs = lyricWordEndTime(words, wordIndex, endTimeMs)
        val wordDuration = wordEndMs - wordStartMs
        val isWordActive = position in wordStartMs..wordEndMs
        val hasWordPassed = position > wordEndMs
        val fillProgress =
          if (isWordActive && wordDuration > 0) {
            ((position - wordStartMs).toFloat() / wordDuration).coerceIn(0f, 1f)
          } else if (hasWordPassed) {
            1f
          } else {
            0f
          }
        val romAlpha = 0.4f + (0.4f * fillProgress)
        val romShadow =
          if (isWordActive && fillProgress > 0.05f) {
            Shadow(
              color = glowColor.copy(alpha = 0.5f * fillProgress),
              offset = Offset.Zero,
              blurRadius = 10f * fillProgress,
            )
          } else {
            null
          }
        withStyle(
          SpanStyle(
            color = baseColor.copy(alpha = romAlpha),
            fontWeight = if (isWordActive) FontWeight.Medium else FontWeight.Normal,
            shadow = romShadow,
          )
        ) {
          append(romWord)
        }
        if (romIndex < romanizedWords.size - 1) append(" ")
      }
    }
  Text(
    text = styledText,
    fontSize = 16.sp,
    fontFamily = fontFamilyForText(romanization),
    textAlign = textAlign,
    modifier = modifier,
  )
}
