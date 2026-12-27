/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import app.gyrolet.mpvrx.ui.player.controls.components.buildSeekbarSkipSpans
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderChaptersTest {
  private val credits = SkipSegment(SkipSegmentType.CREDITS, 90.0, 100.0, "provider")

  @Test
  fun adjacentMarkersShareOneStopAndCreditsDoNotAddAnEofStop() {
    val recap = SkipSegment(SkipSegmentType.RECAP, 0.0, 5.0, "provider")
    val intro = SkipSegment(SkipSegmentType.INTRO, 5.0, 20.5, "provider")
    val chapters = buildProviderChapters(listOf(credits, intro, recap), 100.0)
    assertEquals(listOf(0f, 5f, 20.5f, 90f), chapters.map { it.start })
    assertEquals(listOf("Recap", "Intro", "Main content", "Credits"), chapters.map { it.name })
  }

  @Test
  fun creditsAloneLeaveAChapterToReturnTo() {
    assertEquals(listOf(0f, 90f), buildProviderChapters(listOf(credits), 100.0).map { it.start })
    assertTrue(buildProviderChapters(listOf(credits), 80.0).isEmpty())
    assertTrue(buildProviderChapters(emptyList(), 100.0).isEmpty())
  }

  @Test
  fun cacheEndpointDoesNotSplitCreditsColor() {
    val span = buildSeekbarSkipSpans(listOf(credits), 100f).single()
    assertEquals(span.unplayedColor, span.bufferedColor)
    assertEquals(1f, span.bufferedColor.alpha, 0f)
  }
}
