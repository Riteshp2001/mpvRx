// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoBrightnessSessionTest {
  @Test
  fun manualBrightnessSurvivesReentryWithRememberDisabled() {
    val session = VideoBrightnessSession()
    assertNull(session.resolve(true, false, 0.8f))
    session.adjusted(0.35f)
    assertEquals(0.35f, session.resolve(true, false, 0.8f)!!, 0f)
    // The new Activity/window can ask again without a preference write.
    assertEquals(0.35f, session.resolve(true, false, -1f)!!, 0f)
  }

  @Test
  fun audioPresentationFollowsSystemWithoutDiscardingVideoOverride() {
    val session = VideoBrightnessSession()
    session.adjusted(-0.4f)
    assertNull(session.resolve(false, true, 0.8f))
    assertEquals(-0.4f, session.resolve(true, false, -1f)!!, 0f)
  }

  @Test
  fun resetDropsSessionOverrideButKeepsExistingRememberPreference() {
    val session = VideoBrightnessSession()
    session.adjusted(0f)
    assertEquals(0f, session.resolve(true, true, 0.8f)!!, 0f)
    session.reset()
    assertNull(session.resolve(true, false, 0.8f))
    assertEquals(0.8f, session.resolve(true, true, 0.8f)!!, 0f)
    assertNull(session.resolve(true, true, -1f))
  }

  @Test
  fun manualValuesClampToValidDisplayAndDimRange() {
    val session = VideoBrightnessSession()
    session.adjusted(-2f)
    assertEquals(-0.75f, session.resolve(true, false, -1f)!!, 0f)
    session.adjusted(2f)
    assertEquals(1f, session.resolve(true, false, -1f)!!, 0f)
  }
}
