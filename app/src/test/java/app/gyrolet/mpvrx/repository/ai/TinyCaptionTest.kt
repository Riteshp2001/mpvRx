// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class TinyCaptionTest {
  @Test
  fun detectionTriesCurrentSceneThenDistinctLaterSamples() {
    assertEquals(listOf(0L, 90_000L, 300_000L), detectionWindows(0, 600_000).map { it.first })
    assertEquals(listOf(85_000L, 300_000L, 0L), detectionWindows(85_000, 600_000).map { it.first })
  }

  @Test
  fun detectionRespectsClipBoundaries() {
    assertEquals(listOf(0L until 8_000L), detectionWindows(7_999, 8_000))
    assertEquals(listOf(25_000L until 45_000L, 0L until 20_000L), detectionWindows(44_000, 45_000))
    assertEquals(listOf(5_000L until 25_000L), detectionWindows(5_000, 0))
  }

  @Test
  fun punctuationAndSilencePreserveBothFormats() {
    val srt = TimedText(false)
    val lrc = TimedText(true)
    val pieces =
      """
      []
      [{"text":"Good","start":0.12,"end":0.3},{"text":"morning","start":0.31,"end":0.82},
      {"text":"!","join":true,"start":0.82,"end":0.84},{"text":"Later","start":2.13,"end":2.6}]
      """.trimIndent().replace(",\n", ",")
    parseTinyCaptions(pieces) { start, end, text ->
      for (out in listOf(srt, lrc)) out.append("$start\t$end\t$text", 360000L, 250L)
    }
    assertEquals("[60:00.12]Good morning!\n[60:02.13]Later\n", lrc.toString())
    assertEquals(
      "1\n01:00:00,120 --> 01:00:00,840\nGood morning!\n\n2\n01:00:02,130 --> 01:00:02,500\nLater\n\n",
      srt.toString(),
    )
  }

  @Test
  fun afterSeekWindowsUseMediaTimeAndDoNotStack() {
    val timeline = RealtimeSubtitleTimeline()
    val first =
      timeline.absoluteCandidates(
        600000,
        5000,
        listOf(SpeechSegment(startMs = 3900, endMs = 5400, text = "first")),
      )
    assertEquals(605000L, first.single().endMs)
    timeline.merge(first)
    val second =
      timeline.absoluteCandidates(
        604000,
        5000,
        listOf(SpeechSegment(startMs = 600, endMs = 2200, text = "second")),
      )
    val merged = timeline.merge(second)
    assertEquals(listOf(603900L, 604600L), merged.map { it.startMs })
    assertEquals(listOf(604600L, 606200L), merged.map { it.endMs })
    assertEquals(merged, timeline.merge(second))
  }
}
