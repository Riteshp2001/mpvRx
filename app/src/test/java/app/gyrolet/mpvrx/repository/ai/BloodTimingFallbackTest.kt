// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class BloodTimingFallbackTest {
  @Test
  fun largeTimingBatchRetainsTextClippingAndOffsetsWithoutNativeLibrary() {
    val segments =
      List(128) { SpeechSegment(startMs = -10, endMs = 1200, text = " cue ") } +
        listOf(
          SpeechSegment(startMs = 500, endMs = 100, text = "reversed"),
          SpeechSegment(startMs = 0, endMs = 100, text = " "),
        )
    val result = RealtimeSubtitleTimeline().absoluteCandidates(6000, 1000, segments)
    assertEquals(List(128) { RealtimeSubtitleCue(6000, 7000, "cue") }, result)
  }
}
