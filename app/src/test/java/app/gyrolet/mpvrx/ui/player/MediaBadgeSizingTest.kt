// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import app.gyrolet.mpvrx.presentation.components.BadgeOpticalStyle
import app.gyrolet.mpvrx.presentation.components.badgeContrastRatio
import app.gyrolet.mpvrx.presentation.components.badgeOpticalStyle
import app.gyrolet.mpvrx.presentation.components.mediaBadgeOpticalSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaBadgeSizingTest {
  @Test
  fun compactMarksAndWordmarksHaveDifferentOpticalHeights() {
    val stacked = mediaBadgeOpticalSize(2f, 20f, BadgeOpticalStyle.Stacked)!!
    val boxed = mediaBadgeOpticalSize(2f, 20f, BadgeOpticalStyle.Framed)!!
    val wide = mediaBadgeOpticalSize(4f, 20f, BadgeOpticalStyle.Wordmark)!!
    assertTrue(stacked.height > boxed.height)
    assertTrue(boxed.height > wide.height)
    assertEquals(4f, wide.width / wide.height, 0.001f)
  }

  @Test
  fun allStylesStayWithinRailAtEverySupportedDensity() {
    for (height in listOf(14f, 16f, 18f, 20f, 24f)) {
      for (style in BadgeOpticalStyle.entries) {
        for (step in 1..180) {
          val aspect = step / 20f
          val size = mediaBadgeOpticalSize(aspect, height, style) ?: continue
          assertTrue(size.height <= height)
          assertTrue(size.width <= height * 4.1f + 0.001f)
          assertTrue(size.height >= height * 0.52f)
          assertEquals(aspect, size.width / size.height, 0.001f)
        }
      }
    }
    assertNotNull(mediaBadgeOpticalSize(4f, 14f, BadgeOpticalStyle.Wordmark))
    assertNull(mediaBadgeOpticalSize(15f, 20f, BadgeOpticalStyle.Wordmark))
    assertNull(mediaBadgeOpticalSize(Float.NaN, 20f, BadgeOpticalStyle.Wordmark))
    assertNull(mediaBadgeOpticalSize(2f, 0f, BadgeOpticalStyle.Wordmark))
  }

  @Test
  fun actualArtworkSelectsTheRightOpticalStyle() {
    assertEquals(BadgeOpticalStyle.Framed, badgeOpticalStyle("resolution/4k-dark.svg"))
    assertEquals(BadgeOpticalStyle.Framed, badgeOpticalStyle("channels/7.1.4.svg"))
    assertEquals(BadgeOpticalStyle.Framed, badgeOpticalStyle("video/10-bit.svg"))
    assertEquals(BadgeOpticalStyle.Stacked, badgeOpticalStyle("symbols/dolby-vision.svg"))
    assertEquals(BadgeOpticalStyle.Stacked, badgeOpticalStyle("symbols/av1-official-dark.svg"))
    assertEquals(BadgeOpticalStyle.Wordmark, badgeOpticalStyle("video/hevc.svg"))
  }

  @Test
  fun contrastCalculationWorksForBothThemes() {
    assertEquals(21f, badgeContrastRatio(0f, 1f), 0.001f)
    assertEquals(21f, badgeContrastRatio(1f, 0f), 0.001f)
    assertEquals(1f, badgeContrastRatio(0.2f, 0.2f), 0.001f)
    assertTrue(badgeContrastRatio(0.179f, 0f) >= 4.5f)
    assertTrue(badgeContrastRatio(0.179f, 1f) >= 4.5f)
  }

  @Test
  fun playbackUsesArtworkSelectivelyAndAvoidsRedundantAudioAndBitDepth() {
    val atmos = audioCodecBadge("Dolby Atmos")
    val trueHd = audioCodecBadge("Dolby TrueHD")
    val primary = primaryPlaybackAudioBadge(listOf(atmos, trueHd))!!
    assertEquals("Dolby Atmos", primary.label)
    assertTrue(primary.detail.contains("Dolby TrueHD"))
    assertNull(primaryPlaybackAudioBadge(emptyList()))
    assertFalse(shouldShowPlaybackBitDepth(8, emptyList()))
    assertTrue(shouldShowPlaybackBitDepth(10, emptyList()))
    assertFalse(shouldShowPlaybackBitDepth(10, listOf(PlaybackFormatBadge("HDR10"))))
    assertTrue(shouldShowPlaybackBitDepth(12, listOf(PlaybackFormatBadge("Dolby Vision"))))
    assertNull(compactPlaybackFormatBadge(bitDepthBadge(10)).asset)
    assertNull(compactPlaybackFormatBadge(audioChannelsBadge("7.1", 8)!!).asset)
    assertNull(compactPlaybackFormatBadge(videoCodecBadge("hevc")!!).asset)
    assertNotNull(compactPlaybackFormatBadge(videoCodecBadge("av1")!!).asset)
    assertNotNull(compactPlaybackFormatBadge(atmos).asset)
  }
}
