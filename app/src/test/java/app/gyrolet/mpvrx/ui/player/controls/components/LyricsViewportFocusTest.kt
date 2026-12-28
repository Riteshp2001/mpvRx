// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player.controls.components

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsViewportFocusTest {
  @Test
  fun ordinaryPlaybackFollowsEachActiveLine() {
    for (line in 0..8) {
      assertEquals(line, lyricsViewportFocusIndex(true, line, -1, line - 1, 12))
    }
  }

  @Test
  fun tapOrSwipeFreezesTheLastLayoutRatherThanTheNewPlaybackCursor() {
    val frozen = lyricsViewportFocusIndex(false, 8, -1, 3, 12)
    assertEquals(3, frozen)
    // Includes an ordinary next line, a large forward seek, and a backward seek.
    for (active in listOf(9, 11, 1, 3, 4)) {
      assertEquals(3, lyricsViewportFocusIndex(false, active, frozen, 3, 12))
    }
  }

  @Test
  fun explicitJumpResumesFollowingAndIgnoresTheFrozenAnchor() {
    assertEquals(10, lyricsViewportFocusIndex(true, 10, 3, 3, 12))
    assertEquals(11, lyricsViewportFocusIndex(true, 11, -1, 10, 12))
    assertEquals(11, lyricsViewportFocusIndex(false, 11, -1, 11, 12))
  }

  @Test
  fun emptyAndChangedTimelinesHaveValidAnchors() {
    assertEquals(-1, lyricsViewportFocusIndex(false, 8, 3, 3, 0))
    assertEquals(0, lyricsViewportFocusIndex(true, -1, -1, -1, 2))
    assertEquals(1, lyricsViewportFocusIndex(false, 8, 3, 3, 2))
    assertEquals(1, lyricsViewportFocusIndex(false, 1, -1, -1, 2))
  }
}
