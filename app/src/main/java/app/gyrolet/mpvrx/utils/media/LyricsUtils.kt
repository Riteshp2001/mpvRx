/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.utils.media

import app.gyrolet.mpvrx.domain.lyrics.Lyrics
import app.gyrolet.mpvrx.domain.lyrics.LyricsSourceType
import app.gyrolet.mpvrx.domain.lyrics.SyncedLine
import app.gyrolet.mpvrx.domain.lyrics.SyncedWord
import app.gyrolet.mpvrx.data.lyrics.providers.TtmlLyrics
import app.gyrolet.mpvrx.data.lyrics.providers.withBackgroundVocals
import java.util.regex.Pattern

object LyricsUtils {
  // The fractional component is optional in standard LRC. In particular, many embedded USLT
  // tags contain whole-second timestamps such as `[00:54]`; treating those as plain text leaks
  // the timestamp into the UI and disables the synced-line animations.
  private val LRC_LINE_REGEX =
    Pattern.compile("^\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?](.*)$")
  private val LRC_WORD_REGEX =
    Pattern.compile("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>([^<]*)")
  private val LRC_WORD_TAG_REGEX = Regex("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>")
  private val LRC_WORD_SPLIT_REGEX = Regex("(?=<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>)")
  private val LRC_METADATA_PATTERN = Pattern.compile("^\\[[a-zA-Z]+:.*]$")
  private val LYRIC_WORD_REGEX = Regex("\\S+")

  // A sung line is followed by at least this much silence before the next vocal
  // earns an instrumental-dots line; shorter pauses are pacing between phrases.
  private const val GAP_MIN_MS = 7_000L
  private const val LEADING_GAP_MIN_MS = 7_000

  fun parseLyrics(
    lyricsText: String?,
    sourceType: LyricsSourceType = LyricsSourceType.ONLINE,
  ): Lyrics {
    if (lyricsText.isNullOrBlank()) {
      return Lyrics(plain = emptyList(), synced = emptyList(), sourceType = sourceType)
    }

    // Keep TTML handling in the shared parser so every caller (providers, imports,
    // embedded metadata and future sources) gets the same millisecond-accurate line
    // and word timeline instead of accidentally displaying XML as plain lyrics.
    if (TtmlLyrics.looksLike(lyricsText)) {
      val timedLines = TtmlLyrics.parse(lyricsText).orEmpty()
      val songwriters = TtmlLyrics.parseSongwriters(lyricsText).takeIf { it.isNotEmpty() }
      if (timedLines.isNotEmpty()) {
        return Lyrics(
          plain = timedLines.map { it.line },
          synced = timedLines,
          areFromRemote = sourceType == LyricsSourceType.ONLINE,
          sourceType = sourceType,
          songwriters = songwriters,
        ).withBackgroundVocals()
      }
      val plainLines = TtmlLyrics.parsePlain(lyricsText).orEmpty()
      return Lyrics(
        plain = plainLines,
        synced = null,
        areFromRemote = sourceType == LyricsSourceType.ONLINE,
        sourceType = sourceType,
        songwriters = songwriters,
      )
    }

    val syncedLines = mutableListOf<SyncedLine>()
    val plainLines = mutableListOf<String>()
    var isSynced = false

    lyricsText.lines().forEach { rawLine ->
      // Embedded tags sometimes prefix each lyric with a vocalist channel (for example "v1:").
      // Treat that as metadata, and leave online/user-edited lyrics untouched.
      val line =
        if (sourceType == LyricsSourceType.EMBEDDED) {
          stripEmbeddedVocalistPrefix(rawLine.trim())
        } else {
          rawLine.trim()
        }
      if (line.isEmpty() || LRC_METADATA_PATTERN.matcher(line).matches()) return@forEach

      val lineMatcher = LRC_LINE_REGEX.matcher(line)
      if (lineMatcher.matches()) {
        isSynced = true
        val minutes = lineMatcher.group(1)?.toLong() ?: 0
        val seconds = lineMatcher.group(2)?.toLong() ?: 0
        val fraction = fractionToMillis(lineMatcher.group(3))
        val rawText =
          (lineMatcher.group(4) ?: "").let { text ->
            if (sourceType == LyricsSourceType.EMBEDDED) stripEmbeddedVocalistPrefix(text) else text.trim()
          }

        val lineTimestamp = (minutes * 60 * 1000 + seconds * 1000 + fraction).toInt()

        val displayText = LRC_WORD_TAG_REGEX.replace(rawText, "").trim()

        val words = mutableListOf<SyncedWord>()
        var explicitEndTimeMs: Int? = null
        if (rawText.contains(LRC_WORD_TAG_REGEX)) {
          val parts = rawText.split(LRC_WORD_SPLIT_REGEX)
          for (part in parts) {
            if (part.isEmpty()) continue
            val wordMatcher = LRC_WORD_REGEX.matcher(part)
            if (wordMatcher.find()) {
              val wMin = wordMatcher.group(1)?.toLong() ?: 0
              val wSec = wordMatcher.group(2)?.toLong() ?: 0
              val wMillis = fractionToMillis(wordMatcher.group(3))
              val wText = (wordMatcher.group(4) ?: "").trim()
              val wTime = (wMin * 60 * 1000 + wSec * 1000 + wMillis).toInt()

              if (wText.isNotEmpty()) {
                words.add(SyncedWord(time = wTime, word = wText, startsNewWord = words.isEmpty()))
              } else if (words.isNotEmpty() && wTime > lineTimestamp) {
                explicitEndTimeMs = wTime
              }
            } else {
              val leadingText = part.trim()
              if (leadingText.isNotEmpty() && words.isEmpty()) {
                words.add(SyncedWord(time = lineTimestamp, word = leadingText, startsNewWord = true))
              }
            }
          }
        }

        val (finalLine, inlineTranslation) =
          when {
            displayText.contains("\n") -> {
              val p = displayText.split("\n", limit = 2)
              Pair(p[0].trim(), p.getOrNull(1)?.trim())
            }
            displayText.contains(" / ") -> {
              val p = displayText.split(" / ", limit = 2)
              Pair(p[0].trim(), p.getOrNull(1)?.trim())
            }
            displayText.contains(" | ") -> {
              val p = displayText.split(" | ", limit = 2)
              Pair(p[0].trim(), p.getOrNull(1)?.trim())
            }
            else -> Pair(displayText, null)
          }

        val lineWords =
          if (words.isEmpty() || finalLine == displayText) {
            words
          } else {
            var cursor = 0
            words.filter { w ->
              val idx = finalLine.indexOf(w.word, cursor)
              if (idx >= 0) {
                cursor = idx + w.word.length
                true
              } else {
                false
              }
            }
          }

        val lastLine = syncedLines.lastOrNull()
        if (lastLine != null && lastLine.time == lineTimestamp && lastLine.translation == null) {
          syncedLines[syncedLines.lastIndex] = lastLine.copy(translation = finalLine)
        } else {
          syncedLines.add(
            SyncedLine(
              time = lineTimestamp,
              line = finalLine,
              translation = inlineTranslation,
              words = if (lineWords.isNotEmpty()) lineWords else null,
              endTime = explicitEndTimeMs,
            ),
          )
        }
      } else {
        if (!isSynced) {
          plainLines.add(line)
        } else if (syncedLines.isNotEmpty()) {
          val last = syncedLines[syncedLines.lastIndex]
          if (last.translation.isNullOrBlank()) {
            syncedLines[syncedLines.lastIndex] = last.copy(translation = line)
          } else {
            syncedLines[syncedLines.lastIndex] = last.copy(line = "${last.line}\n$line")
          }
        }
      }
    }

    return if (isSynced && syncedLines.isNotEmpty()) {
      val sorted = syncedLines.sortedBy { it.time }
      val wordSynced =
        sorted.mapIndexed { index, line ->
          if (!line.words.isNullOrEmpty() || line.line.isBlank()) {
            line
          } else {
            val estimated = estimateWordTimings(line, sorted.getOrNull(index + 1)?.time)
            if (estimated == null) {
              line
            } else {
              line.copy(words = estimated.first, endTime = estimated.second)
            }
          }
        }
      val syncedWithGaps = withInstrumentalGaps(wordSynced)
      val plainVersion = syncedWithGaps.map { it.line }
      Lyrics(
        synced = syncedWithGaps,
        plain = plainVersion,
        areFromRemote = (sourceType == LyricsSourceType.ONLINE),
        sourceType = sourceType,
      )
    } else {
      Lyrics(
        plain = plainLines,
        synced = null,
        areFromRemote = (sourceType == LyricsSourceType.ONLINE),
        sourceType = sourceType,
      )
    }
  }

  /**
   * Removes leading embedded vocal-track labels such as "v1:", "V2 :" or
   * repeated channel labels. Only a numeric v-channel token at line start is
   * accepted, so ordinary lyric text and mid-line occurrences are preserved.
   */
  private fun stripEmbeddedVocalistPrefix(text: String): String =
    text.replace(Regex("^(?:v\\d+\\s*:\\s*)+", RegexOption.IGNORE_CASE), "").trim()

  /** Converts LRC tenths, centiseconds, or milliseconds to milliseconds. */
  private fun fractionToMillis(fraction: String?): Long =
    when (fraction?.length) {
      null, 0 -> 0L
      1 -> fraction.toLong() * 100L
      2 -> fraction.toLong() * 10L
      else -> fraction.toLong()
    }

  /**
   * Guesses word timings for a line that only carries a line stamp, and the
   * moment the guessing says the singing stops.
   *
   * The guess must not stretch over the whole road to the next line: when a
   * background or instrumental stretch sits between vocals, spreading the
   * words across it makes the highlight crawl long after the words were sung.
   * So the sweep is capped at how long singing this text plausibly takes —
   * a short gap to the next line still wins, because then the lines really
   * are back to back — and the caller stamps the capped end on the line so
   * the leftover stretch can become an instrumental-dots line.
   */
  private fun estimateWordTimings(
    line: SyncedLine,
    nextLineTimeMs: Int?,
  ): Pair<List<SyncedWord>, Int>? {
    val words = LYRIC_WORD_REGEX.findAll(line.line).map { it.value }.toList()
    if (words.isEmpty()) return null

    val weights = words.map { word -> word.count(Char::isLetterOrDigit).coerceAtLeast(1) }
    val totalWeight = weights.sum().coerceAtLeast(1)
    // Letters take time to sing and so do the breaths between words.
    val naturalDurationMs = (totalWeight * 90L + words.size * 120L).coerceIn(1_200L, 6_000L)
    val gapDurationMs =
      nextLineTimeMs
        ?.takeIf { it > line.time }
        ?.let { (it - line.time).toLong() }
    val durationMs = minOf(gapDurationMs ?: naturalDurationMs, naturalDurationMs)

    var elapsedWeight = 0
    val estimated =
      words.mapIndexed { index, word ->
        val wordTimeMs = line.time.toLong() + durationMs * elapsedWeight / totalWeight
        elapsedWeight += weights[index]
        SyncedWord(
          time = wordTimeMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
          word = word,
          startsNewWord = true,
          estimated = true,
        )
      }
    val endMs = (line.time.toLong() + durationMs).coerceAtMost(Int.MAX_VALUE.toLong())
    return estimated to endMs.toInt()
  }

  /**
   * Marks the stretches after a line has stopped being sung — the intro and
   * the gaps where only the backing track plays — with blank lines at the
   * moment the singing ends, the way the providers' reader already does for
   * word-timed sources. The panel draws those as instrumental dots.
   */
  private fun withInstrumentalGaps(lines: List<SyncedLine>): List<SyncedLine> {
    if (lines.isEmpty()) return lines
    val out = ArrayList<SyncedLine>(lines.size + 4)
    if (lines.first().time >= LEADING_GAP_MIN_MS) out += SyncedLine(time = 0, line = "")
    lines.forEachIndexed { index, line ->
      out += line
      val next = lines.getOrNull(index + 1) ?: return@forEachIndexed
      if (line.line.isBlank() || next.line.isBlank()) return@forEachIndexed
      val endMs =
        line.endTime
          ?.toLong()
          ?.takeIf { it > line.time }
          ?: line.words
            ?.lastOrNull()
            ?.time
            ?.toLong()
            ?.plus(600L)
            ?.takeIf { it > line.time }
          ?: return@forEachIndexed
      if (next.time - endMs >= GAP_MIN_MS) {
        out +=
          SyncedLine(
            time = endMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            line = "",
            endTime = next.time,
          )
      }
    }
    return out
  }

  fun getActiveLineIndex(
    syncedLines: List<SyncedLine>?,
    positionMs: Long,
    offsetMs: Int = 0,
  ): Int {
    if (syncedLines.isNullOrEmpty()) return -1
    val targetTime = positionMs + offsetMs
    var activeIndex = -1
    for (i in syncedLines.indices) {
      if (syncedLines[i].time <= targetTime) {
        activeIndex = i
      } else {
        break
      }
    }
    return activeIndex
  }
}
