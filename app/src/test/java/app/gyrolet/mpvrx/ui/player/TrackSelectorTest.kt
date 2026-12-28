// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class TrackSelectorTest {
  private fun track(
    id: Int,
    title: String = "",
    lang: String = "",
    isDefault: Boolean = false,
    forced: Boolean = false,
    hearing: Boolean = false,
    image: Boolean = false,
  ) = TrackSelector.Track(
    id = id,
    type = "sub",
    // readTracks lowercases lang and title; the keyword matching relies on that invariant.
    lang = lang.lowercase(Locale.ROOT),
    title = title.lowercase(Locale.ROOT),
    isDefault = isDefault,
    forced = forced,
    hearing = hearing,
    external = false,
    image = image,
  )

  @Test
  fun cleanCurrentPickStands() {
    // mpv ranked the full tracks by the OS languages; the chain must not second-guess it.
    val tracks = listOf(track(1, lang = "fre"), track(2, lang = "ger"))
    assertEquals(2, pickSubtitleFallbackTrack(tracks, currentId = 2)?.id)
  }

  @Test
  fun defaultFlaggedCleanTextTrackWinsTaggedNonEnglish() {
    val tracks =
      listOf(
        track(1, lang = "fre"),
        track(2, lang = "ger", isDefault = true),
        track(3, lang = "spa"),
      )
    assertEquals(2, pickSubtitleFallbackTrack(tracks, currentId = 0)?.id)
    // A dirty current pick (mpv grabbed a signs track) steps aside for it too.
    val dirty = tracks + track(4, title = "Signs & Songs")
    assertEquals(2, pickSubtitleFallbackTrack(dirty, currentId = 4)?.id)
  }

  @Test
  fun defaultFlaggedImageTrackDoesNotHijackThePick() {
    val tracks =
      listOf(
        track(1, lang = "ger"),
        track(2, lang = "eng", isDefault = true, image = true),
      )
    assertEquals(1, pickSubtitleFallbackTrack(tracks, currentId = 0)?.id)
  }

  @Test
  fun untaggedMultiTrackFallsBackToFirstClean() {
    val tracks = listOf(track(1), track(2))
    assertEquals(1, pickSubtitleFallbackTrack(tracks, currentId = 0)?.id)
    assertEquals(1, pickSubtitleFallbackTrack(tracks, currentId = -1)?.id)
  }

  @Test
  fun singleCleanTrackIsTheFallback() {
    assertEquals(3, pickSubtitleFallbackTrack(listOf(track(3, lang = "jpn")), currentId = 0)?.id)
  }

  @Test
  fun auxiliaryOnlyFilesStillGetANonForcedTrack() {
    // No clean dialogue track survives; the first track that is not forced is the pick.
    val tracks =
      listOf(
        track(1, title = "Signs & Songs"),
        track(2, hearing = true, title = "SDH"),
        track(3, forced = true),
      )
    assertEquals(1, pickSubtitleFallbackTrack(tracks, currentId = 0)?.id)
  }

  @Test
  fun forcedOnlyFilesSelectNothing() {
    val tracks = listOf(track(1, forced = true), track(2, forced = true, title = "Forced"))
    assertNull(pickSubtitleFallbackTrack(tracks, currentId = 0))
    assertNull(pickSubtitleFallbackTrack(tracks, currentId = 1))
  }

  @Test
  fun emptyTrackListSelectsNothing() {
    assertNull(pickSubtitleFallbackTrack(emptyList(), currentId = 0))
  }
}
