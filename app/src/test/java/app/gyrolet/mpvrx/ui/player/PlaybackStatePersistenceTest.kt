/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStatePersistenceTest {
  private fun snapshot(reachedEnd: Boolean = false) =
    PlaybackStateSnapshot(
      mediaIdentifier = "episode",
      mediaTitle = "Episode",
      currentPosition = 3025,
      duration = 3027,
      playbackSpeed = 2.0,
      videoZoom = 0f,
      sid = -1,
      secondarySid = -1,
      subDelayMs = 0,
      subSpeed = 1.0,
      aid = 1,
      audioDelayMs = 0,
      externalSubtitles = "",
      reachedEnd = reachedEnd,
    )

  @Test
  fun completedVideoClearsBookmarkEvenWhenLastFramePrecedesDuration() {
    val old = PlaybackStatePersistence.buildEntity(null, snapshot(), true, 100)
    val completed = PlaybackStatePersistence.buildEntity(old, snapshot(true), true, 100)
    assertEquals(0, completed.lastPosition)
    assertTrue(completed.hasBeenWatched)
    assertEquals(2.0, completed.playbackSpeed, 0.0)
  }

  @Test
  fun unfinishedVideoAtSamePositionStillResumes() {
    val saved = PlaybackStatePersistence.buildEntity(null, snapshot(), true, 100)
    assertEquals(3025, saved.lastPosition)
    assertFalse(saved.hasBeenWatched)
  }

  @Test
  fun completionWithUnknownDurationClearsBookmark() {
    val completed = PlaybackStatePersistence.buildEntity(null, snapshot(true).copy(duration = 0), true, 100)
    assertEquals(0, completed.lastPosition)
  }

  @Test
  fun pendingRestoreAndDisabledSavingPreservePreviousBookmark() {
    val old = PlaybackStatePersistence.buildEntity(null, snapshot().copy(currentPosition = 500), true, 100)
    val pending = snapshot(true).copy(isPositionRestorePending = true)
    assertEquals(500, PlaybackStatePersistence.buildEntity(old, pending, true, 100).lastPosition)
    assertEquals(500, PlaybackStatePersistence.buildEntity(old, snapshot(true), false, 100).lastPosition)
  }

  @Test
  fun explicitWatchedThresholdDisabledIsPreserved() {
    val completed = PlaybackStatePersistence.buildEntity(null, snapshot(true), true, 0)
    assertEquals(0, completed.lastPosition)
    assertFalse(completed.hasBeenWatched)
  }

  @Test
  fun newPartialPlaybackAfterCompletionStoresNewPosition() {
    val completed = PlaybackStatePersistence.buildEntity(null, snapshot(true), true, 100)
    val partial = PlaybackStatePersistence.buildEntity(completed, snapshot().copy(currentPosition = 100), true, 100)
    assertEquals(100, partial.lastPosition)
  }
}
