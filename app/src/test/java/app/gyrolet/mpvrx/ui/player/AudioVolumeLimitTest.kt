// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioVolumeLimitTest {
  @Test
  fun audioCapsBoostAndVideoRestoresOnlyTheMaximum() {
    val limit = AudioVolumeLimit()
    assertEquals(100.0, limit.enterAudio(300.0), 0.0)
    assertTrue(limit.isAudio)
    assertEquals(100.0, limit.enterAudio(100.0), 0.0)
    assertEquals(300.0, limit.leaveAudio()!!, 0.0)
    assertFalse(limit.isAudio)
    assertNull(limit.leaveAudio())
    assertEquals(100.0, limit.enterAudio(300.0), 0.0)
  }

  @Test
  fun preferenceChangesDuringAudioAffectOnlyTheFutureVideoLimit() {
    val limit = AudioVolumeLimit()
    limit.enterAudio(300.0)
    assertEquals(100.0, limit.updateRequestedMax(200.0), 0.0)
    assertEquals(100.0, limit.enterAudio(100.0), 0.0)
    assertEquals(200.0, limit.leaveAudio()!!, 0.0)
  }

  @Test
  fun lowerConfiguredLimitIsNeverRaisedAndStateResetsWithCore() {
    val limit = AudioVolumeLimit()
    assertEquals(80.0, limit.enterAudio(80.0), 0.0)
    assertEquals(80.0, limit.leaveAudio()!!, 0.0)
    limit.enterAudio(300.0)
    limit.reset()
    assertNull(limit.leaveAudio())
    assertEquals(100.0, limit.enterAudio(150.0), 0.0)
    assertEquals(150.0, limit.leaveAudio()!!, 0.0)
  }
}
