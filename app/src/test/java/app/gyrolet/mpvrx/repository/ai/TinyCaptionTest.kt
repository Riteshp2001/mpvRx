// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class TinyCaptionTest {
  @Test
  fun punctuationAndSilencePreserveBothFormats() {
    val srt = TimedText(false)
    val lrc = TimedText(true)
    val pieces = """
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
}
