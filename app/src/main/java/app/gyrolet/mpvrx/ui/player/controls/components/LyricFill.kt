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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.domain.lyrics.SyncedWord
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.fontFamilyForText
import java.util.Locale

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
  if (containsDevanagari(text)) {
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
      val fontSizePx = layout.layoutInput.style.fontSize.toPx()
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
  val graphemes = remember(text, isDevanagari) { if (isDevanagari) graphemeBoundaries(text) else null }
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
        lineHeight = fontSize * 1.32f,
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

/**
 * The glow shadow for one word span at [positionMs], as a pure function of the
 * playback position: it grows continuously from nothing while the word is
 * sung, then settles to the halo ([haloAlpha]/[haloBlurRadius]) over
 * [settleMs] once the word passes — the value at the end of the word equals
 * the peak, so there is no pop at either boundary. Returns null before the
 * word starts.
 */
internal fun lyricSpanGlow(
  span: LyricWordSpan,
  positionMs: Long,
  glowColor: Color,
  peakAlpha: Float,
  peakBlurRadius: Float,
  haloAlpha: Float,
  haloBlurRadius: Float,
  settleMs: Long = 450L,
): Shadow? {
  if (positionMs < span.start) return null
  val duration = (span.end - span.start).coerceAtLeast(1L)
  val alpha: Float
  val blur: Float
  if (positionMs < span.end) {
    val fill = ((positionMs - span.start).toFloat() / duration).coerceIn(0f, 1f)
    alpha = peakAlpha * fill
    blur = peakBlurRadius * fill
  } else {
    val decay =
      ((positionMs - span.end).toFloat() / settleMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val eased = 1f - (1f - decay) * (1f - decay)
    alpha = peakAlpha + (haloAlpha - peakAlpha) * eased
    blur = peakBlurRadius + (haloBlurRadius - peakBlurRadius) * eased
  }
  if (alpha <= 0.01f || blur <= 0.5f) return null
  return Shadow(color = glowColor.copy(alpha = alpha), offset = Offset.Zero, blurRadius = blur)
}

/**
 * Indic virama/link code points (major scripts): a cluster ending in one of
 * these must stay in the same shaping run as the following consonant or the
 * conjunct (e.g. क्ष क्+ष) breaks apart.
 */
private val indicViramaCodePoints =
  intArrayOf(
    0x094D,
    0x09CD,
    0x0A4D,
    0x0ACD,
    0x0BCD,
    0x0C4D,
    0x0CCD,
    0x0D4D,
    0x0DCA,
    0x17D1,
    0x1B45,
    0xA986,
    0x110B9,
    0x111C2,
    0x11241,
    0x11722,
  )

private fun Int.isIndicVirama(): Boolean = indicViramaCodePoints.contains(this)

private fun Int.isCombiningMarkStart(): Boolean =
  when (Character.getType(this)) {
    Character.NON_SPACING_MARK.toInt(),
    Character.COMBINING_SPACING_MARK.toInt(),
    Character.ENCLOSING_MARK.toInt(),
    -> true
    // Variation selectors and emoji skin-tone modifiers (category Sk).
    else -> this in 0xFE00..0xFE0F || this in 0x1F3FB..0x1F3FF
  }

/**
 * Splits [text] into grapheme-cluster ranges (UTF-16 indices) that are safe
 * to use as separate text-style runs. Splitting inside a cluster — per code
 * unit or per code point — breaks shaping: Devanagari combining marks (matras,
 * virama, nukta, anusvara) separated from their base consonant render as a
 * dotted circle (◌) and conjuncts fall apart; surrogate pairs split into
 * replacement glyphs. ICU grapheme segmentation keeps each cluster together,
 * and a safety merge re-joins pieces an older ICU may split after a virama or
 * before a combining mark, at the cost of coarser fill granularity there. If
 * segmentation does not tile the text exactly, falls back to a single range.
 */
internal fun graphemeClusterRanges(text: String): List<IntRange> {
  if (text.isEmpty()) return emptyList()
  val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
  iterator.setText(text)
  val raw = mutableListOf<IntRange>()
  var start = iterator.first()
  var next = iterator.next()
  while (start >= 0 && next != BreakIterator.DONE) {
    raw += start until next
    start = next
    next = iterator.next()
  }
  if (raw.isEmpty() || raw.first().first != 0 || raw.last().last != text.length - 1) {
    return listOf(0 until text.length)
  }
  val merged = mutableListOf<IntRange>()
  for (range in raw) {
    val previous = merged.lastOrNull()
    val merge =
      previous != null &&
        (
          text.codePointAt(range.first).isCombiningMarkStart() ||
            text.codePointAt(range.first) == 0x200D ||
            text.codePointBefore(range.first).isIndicVirama() ||
            text.codePointBefore(range.first) == 0x200D
        )
    if (merge && previous != null) {
      merged[merged.lastIndex] = previous.first until range.last + 1
    } else {
      merged += range
    }
  }
  return merged
}

/**
 * Builds the glowing text: one span per grapheme cluster (see
 * [graphemeClusterRanges] — never split a cluster, or combining marks render
 * as dotted circles) so colour fills continuously as the sweep head passes
 * ([lyricCharacterPosition] interpolated), each cluster carrying its word's
 * [lyricSpanGlow] shadow.
 *
 * Span shadows are painted by the text layout itself, following the glyph
 * shapes with no clipping — the blur spills smoothly in every direction
 * instead of being cut into rectangles. Colour and shadow do not affect
 * measurement, and callers keep one constant weight/size, so rebuilding this
 * per frame as the position advances never shifts glyphs sideways.
 */
private fun String.containsComplexIndicScript(): Boolean = any { it in '\u0900'..'\u0DFF' }

internal fun buildLyricGlowText(
  text: String,
  spans: List<LyricWordSpan>,
  positionMs: Long,
  baseColor: Color,
  activeAlpha: Float,
  inactiveAlpha: Float,
  glowColor: Color,
  peakAlpha: Float,
  peakBlurRadius: Float,
  haloAlpha: Float,
  haloBlurRadius: Float,
  settleMs: Long = 450L,
): AnnotatedString {
  if (text.isEmpty()) return AnnotatedString("")
  if (spans.isEmpty()) {
    return buildAnnotatedString {
      withStyle(SpanStyle(color = baseColor.copy(alpha = activeAlpha))) { append(text) }
    }
  }
  val head = lyricCharacterPosition(text.length, spans, positionMs)
  // On complex Indic scripts (Tamil, Devanagari, Malayalam, Telugu, etc.),
  // attaching separate Shadow SpanStyles to individual grapheme clusters
  // breaks ligature/two-part-vowel shaping and causes boxy per-cluster shadow
  // edges. Use word-level spans instead so HarfBuzz shapes whole words cleanly.
  if (text.containsComplexIndicScript()) {
    return buildAnnotatedString {
      var cursor = 0
      for (span in spans) {
        val from = span.from.coerceIn(cursor, text.length)
        val to = span.to.coerceIn(from, text.length)
        if (from > cursor) {
          val gapAlpha = if (head >= from) activeAlpha else inactiveAlpha
          withStyle(SpanStyle(color = baseColor.copy(alpha = gapAlpha))) {
            append(text.substring(cursor, from))
          }
        }
        if (to > from) {
          val spanLength = (to - from).toFloat()
          val fill = (head - from).coerceIn(0f, spanLength) / spanLength
          val alpha = inactiveAlpha + (activeAlpha - inactiveAlpha) * fill
          val shadow =
            lyricSpanGlow(
              span,
              positionMs,
              glowColor,
              peakAlpha,
              peakBlurRadius,
              haloAlpha,
              haloBlurRadius,
              settleMs,
            )
          withStyle(SpanStyle(color = baseColor.copy(alpha = alpha), shadow = shadow)) {
            append(text.substring(from, to))
          }
        }
        cursor = to
      }
      if (cursor < text.length) {
        val tailAlpha = if (head >= text.length) activeAlpha else inactiveAlpha
        withStyle(SpanStyle(color = baseColor.copy(alpha = tailAlpha))) {
          append(text.substring(cursor))
        }
      }
    }
  }
  val charShadows = arrayOfNulls<Shadow>(text.length)
  for (span in spans) {
    val shadow =
      lyricSpanGlow(
        span,
        positionMs,
        glowColor,
        peakAlpha,
        peakBlurRadius,
        haloAlpha,
        haloBlurRadius,
        settleMs,
      ) ?: continue
    for (index in span.from until span.to.coerceAtMost(text.length)) charShadows[index] = shadow
  }
  return buildAnnotatedString {
    for (cluster in graphemeClusterRanges(text)) {
      val clusterLength = cluster.last - cluster.first + 1
      val fill = (head - cluster.first).coerceIn(0f, clusterLength.toFloat()) / clusterLength
      val alpha = inactiveAlpha + (activeAlpha - inactiveAlpha) * fill
      val shadow = charShadows[cluster.first]
      withStyle(SpanStyle(color = baseColor.copy(alpha = alpha), shadow = shadow)) {
        append(text.substring(cluster.first, cluster.last + 1))
      }
    }
  }
}

/**
 * Redraws the glyphs at the sweep head with a gradient feather fading to
 * transparent, so the fill wipes intra-glyph (left-to-right through the
 * boundary letter) instead of stepping per character. Only the head's visual
 * line up to the feather end is repainted; the gradient reaches full
 * transparency exactly at the clip edge, so no seam is visible. Skipped for
 * RTL, where the per-cluster spans already fill correctly.
 */
internal fun DrawScope.drawLyricHeadFeather(
  layout: TextLayoutResult,
  head: Float,
  rtl: Boolean,
  activeColor: Color,
) {
  val length = layout.layoutInput.text.length
  if (rtl || head <= 0f || head >= length || length == 0) return
  val x = lyricSweepX(layout, head, rtl)
  val feather =
    layout.layoutInput.style.fontSize
      .toPx() * 0.55f
  val endX = x + 2.dp.toPx()
  val brush =
    Brush.horizontalGradient(
      0f to activeColor,
      1f to activeColor.copy(alpha = 0f),
      startX = x - feather,
      endX = endX,
    )
  val line = layout.getLineForOffset(head.toInt().coerceIn(0, length - 1))
  clipRect(left = 0f, top = layout.getLineTop(line), right = endX, bottom = layout.getLineBottom(line)) {
    drawText(layout, brush = brush, alpha = 1f)
  }
}

/**
 * Glowing word rendering: [buildLyricGlowText] per-character fill with a
 * glyph-shaped shadow glow that grows behind the sung word and settles to a
 * faint halo on passed words, plus a gradient feather at the sweep head
 * ([drawLyricHeadFeather]) for a pixel-smooth fill edge. One constant weight
 * and size throughout — only colour/shadow repaint as the position advances.
 * With a romanization line shown the glow runs hotter.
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
  fontWeight: FontWeight = FontWeight.Black,
  useProportionalSpans: Boolean = false,
  explicitSpans: List<LyricWordSpan>? = null,
  activeAlpha: Float = 1f,
  peakAlpha: Float = if (hasRomanization) 0.55f else 0.45f,
  peakBlurRadius: Float = if (hasRomanization) 26f else 20f,
  haloAlpha: Float = if (hasRomanization) 0.30f else 0.22f,
  haloBlurRadius: Float = if (hasRomanization) 12f else 9f,
  lineHeightMultiplier: Float = 1.32f,
  softWrap: Boolean = true,
  maxLines: Int = Int.MAX_VALUE,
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
  if (spans.isEmpty()) {
    Text(
      text = text,
      color = activeColor.copy(alpha = activeAlpha),
      fontSize = fontSize,
      fontWeight = fontWeight,
      fontFamily = fontFamilyForText(text),
      textAlign = textAlign,
      softWrap = softWrap,
      maxLines = maxLines,
      style =
        MaterialTheme.typography.headlineSmall.copy(
          lineHeight = fontSize * lineHeightMultiplier,
          lineBreak = LineBreak.Paragraph.copy(strategy = LineBreak.Strategy.Balanced),
          platformStyle = PlatformTextStyle(includeFontPadding = true),
        ),
      modifier = modifier,
    )
    return
  }
  var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
  val rtl = remember(text) { text.hasRtlDirection() }
  // Read in composition: the span shadows are part of the text style. Weight
  // and size stay constant, so remeasuring cannot move glyphs — only their
  // colour and shadow repaint.
  val position = positionMs.value
  val styledText =
    buildLyricGlowText(
      text = text,
      spans = spans,
      positionMs = position,
      baseColor = activeColor,
      activeAlpha = activeAlpha,
      inactiveAlpha = inactiveColor.alpha,
      glowColor = glowColor,
      peakAlpha = peakAlpha,
      peakBlurRadius = peakBlurRadius,
      haloAlpha = haloAlpha,
      haloBlurRadius = haloBlurRadius,
    )
  Text(
    text = styledText,
    softWrap = softWrap,
    maxLines = maxLines,
    style =
      MaterialTheme.typography.headlineSmall.copy(
        fontWeight = fontWeight,
        fontSize = fontSize,
        lineHeight = fontSize * lineHeightMultiplier,
        lineBreak = LineBreak.Paragraph.copy(strategy = LineBreak.Strategy.Balanced),
        platformStyle = PlatformTextStyle(includeFontPadding = true),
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
          drawContent()
          drawLyricHeadFeather(
            measured,
            lyricCharacterPosition(text.length, spans, position),
            rtl,
            activeColor.copy(alpha = activeAlpha),
          )
        }
      },
  )
}

/**
 * The romanization (romaji/pinyin/…) line shown on top of the lyric line:
 * small (16sp) text whose tokens are mapped onto the slices of the original
 * line they belong to (see [romanizationWordIntervals]) and lit in step with
 * those slices — per-character fill with a growing glyph-shaped shadow on the
 * token being sung, settling away as it passes. Without word timings, off
 * the active line, or under reduced motion it rests as one dim line (and the
 * position is not subscribed at all in that state, so nothing recomposes).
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
  val spans =
    remember(romanization, words, endTimeMs) {
      mappedLyricWordSpans(romanization, words, endTimeMs)
    }
  var layout by remember(romanization) { mutableStateOf<TextLayoutResult?>(null) }
  val rtl = remember(romanization) { romanization.hasRtlDirection() }
  val restingColor = baseColor.copy(alpha = if (isActiveLine) 0.6f else 0.5f)
  val animated = isActiveLine && !reducedMotion && spans.isNotEmpty()
  var animatedPosition = 0L
  val styledText =
    if (animated) {
      animatedPosition = positionMs.value
      buildLyricGlowText(
        text = romanization,
        spans = spans,
        positionMs = animatedPosition,
        baseColor = baseColor,
        activeAlpha = 0.85f,
        inactiveAlpha = 0.4f,
        glowColor = glowColor,
        peakAlpha = 0.5f,
        peakBlurRadius = 10f,
        haloAlpha = 0f,
        haloBlurRadius = 0f,
        settleMs = 300L,
      )
    } else {
      buildAnnotatedString {
        withStyle(SpanStyle(color = restingColor)) { append(romanization) }
      }
    }
  val headPosition = animatedPosition
  val showFeather = animated
  Text(
    text = styledText,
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
        } else {
          drawContent()
          if (showFeather) {
            drawLyricHeadFeather(
              measured,
              lyricCharacterPosition(romanization.length, spans, headPosition),
              rtl,
              baseColor.copy(alpha = 0.85f),
            )
          }
        }
      },
  )
}
