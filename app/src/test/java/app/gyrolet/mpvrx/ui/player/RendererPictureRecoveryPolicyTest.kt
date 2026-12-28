// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererPictureRecoveryPolicyTest {
  @Test
  fun localAndCachedSeekableVideoUseTheCurrentPosition() {
    assertEquals(13.245, RendererPictureRecoveryPolicy.target(13.245, true, false, false, true, true, false)!!, 0.0)
    assertEquals(13.245, RendererPictureRecoveryPolicy.target(13.245, true, false, false, true, false, true)!!, 0.0)
    assertEquals(0.0, RendererPictureRecoveryPolicy.target(0.0, true, false, false, true, true, false)!!, 0.0)
  }

  @Test
  fun uncachedNetworkAndLiveSourcesNeverSeekAutomatically() {
    assertNull(RendererPictureRecoveryPolicy.target(20.0, true, false, false, true, false, false))
    assertNull(RendererPictureRecoveryPolicy.target(20.0, false, false, false, true, false, true))
  }

  @Test
  fun seekOrCacheWaitEofAndAudioOnlyAreNotInterrupted() {
    assertNull(RendererPictureRecoveryPolicy.target(20.0, true, true, false, true, true, false))
    assertNull(RendererPictureRecoveryPolicy.target(20.0, true, false, true, true, true, false))
    assertNull(RendererPictureRecoveryPolicy.target(20.0, true, false, false, false, true, false))
  }

  @Test
  fun unknownOrInvalidPositionsNeverSeek() {
    for (position in listOf(null, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
      assertNull(RendererPictureRecoveryPolicy.target(position, true, false, false, true, true, false))
    }
  }

  @Test
  fun onlyExplicitLocalPathsBypassCacheCheck() {
    for (path in listOf("/storage/emulated/0/test.mkv", "file:///storage/test.webm", "fd://42")) {
      assertTrue(RendererPictureRecoveryPolicy.isLocalSource(path))
    }
    for (path in listOf(null, "", "https://example.com/video", "http://127.0.0.1:8080/video", "content://provider/video")) {
      assertFalse(RendererPictureRecoveryPolicy.isLocalSource(path))
    }
  }

  @Test
  fun knownLocalVp9SuspendsInsteadOfRebuildingHardwareDecoderOnActualLoss() {
    assertTrue(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("vp9", true, true, true, true, true))
    assertTrue(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("vp09", true, true, true, true, true))
    assertFalse(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("h264", true, true, true, true, true))
    assertFalse(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("vp9", false, true, true, true, true))
    assertFalse(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("vp9", true, false, true, true, true))
    assertFalse(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("vp9", true, true, false, true, true))
    assertFalse(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("vp9", true, true, true, false, true))
    assertFalse(RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss("vp9", true, true, true, true, false))
  }

  @Test
  fun onlyKnownLocalLibrarySourcesBypassDetachedCachePreservation() {
    assertTrue(RendererPictureRecoveryPolicy.localLibrarySource("fd://42", "content://media/external/video/media/123"))
    assertTrue(RendererPictureRecoveryPolicy.localLibrarySource("/storage/test.webm", "/storage/test.webm"))
    assertFalse(RendererPictureRecoveryPolicy.localLibrarySource("fd://42", "content://cloud.provider/video"))
    assertFalse(RendererPictureRecoveryPolicy.localLibrarySource("http://127.0.0.1/test", "content://media/external/video/media/123"))
  }

  @Test
  fun nativeTransitionSeekDefersRatherThanLosesSafeRecovery() {
    val wait = RendererPictureRecoveryPolicy.Recovery.WAIT
    val seek = RendererPictureRecoveryPolicy.Recovery.SEEK
    val skip = RendererPictureRecoveryPolicy.Recovery.SKIP
    assertEquals(wait, RendererPictureRecoveryPolicy.recovery(20.0, true, true, false, false, true, true, false))
    assertEquals(wait, RendererPictureRecoveryPolicy.recovery(20.0, true, true, false, false, true, false, true))
    assertEquals(seek, RendererPictureRecoveryPolicy.recovery(20.5, true, false, false, false, true, true, false))
    assertEquals(skip, RendererPictureRecoveryPolicy.recovery(20.5, true, true, true, false, true, true, false))
    assertEquals(skip, RendererPictureRecoveryPolicy.recovery(20.5, true, true, false, false, true, false, false))
    assertEquals(skip, RendererPictureRecoveryPolicy.recovery(20.5, false, true, false, false, true, false, true))
    assertEquals(skip, RendererPictureRecoveryPolicy.recovery(20.5, true, false, false, true, true, true, false))
    assertEquals(skip, RendererPictureRecoveryPolicy.recovery(20.5, true, false, false, false, false, true, false))
  }
}
