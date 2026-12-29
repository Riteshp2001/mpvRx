/* SPDX-License-Identifier: AGPL-3.0-or-later */
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrDriverCompatibilityTest {
  @Test
  fun affectedGalaxyA56BlocksNonVulkanHdr() {
    for (api in listOf("opengl", "auto", "")) {
      assertTrue(blocksHdrScreenOutput("samsung", "SM-A566E", api))
      assertTrue(blocksHdrScreenOutput("Samsung", "SM-A566B", api))
    }
  }

  @Test
  fun vulkanAndUnrelatedDevicesRemainAvailable() {
    assertFalse(blocksHdrScreenOutput("samsung", "SM-A566E", "vulkan"))
    assertFalse(blocksHdrScreenOutput("samsung", "SM-A556E", "opengl"))
    assertFalse(blocksHdrScreenOutput("google", "Pixel 9", "opengl"))
    assertFalse(blocksHdrScreenOutput("other", "SM-A566E", "opengl"))
  }
}
