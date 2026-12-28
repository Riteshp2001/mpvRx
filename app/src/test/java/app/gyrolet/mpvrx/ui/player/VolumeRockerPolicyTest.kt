// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeRockerPolicyTest {
  @Test
  fun defaultRemainsPreciseAndFastModeScalesWithDeviceRange() {
    assertEquals(1, VolumeRockerPolicy.systemStep(30, false))
    assertEquals(2, VolumeRockerPolicy.systemStep(30, true))
    assertEquals(1, VolumeRockerPolicy.systemStep(7, true))
    assertEquals(4, VolumeRockerPolicy.systemStep(60, true))
  }

  @Test
  fun boostClampsAndReturnsToSystemAt100Percent() {
    assertEquals(101, VolumeRockerPolicy.boostTarget(100, 1, 130, false))
    assertEquals(103, VolumeRockerPolicy.boostTarget(100, 1, 130, true))
    assertEquals(130, VolumeRockerPolicy.boostTarget(129, 1, 130, true))
    assertEquals(100, VolumeRockerPolicy.boostTarget(101, -1, 130, true))
    assertNull(VolumeRockerPolicy.boostTarget(100, -1, 130, true))
  }

  @Test
  fun audioCapNeverEnablesBoost() {
    assertNull(VolumeRockerPolicy.boostTarget(100, 1, 100, false))
    assertNull(VolumeRockerPolicy.boostTarget(200, 1, 100, true))
    assertNull(VolumeRockerPolicy.boostTarget(200, -1, 100, true))
  }
}
