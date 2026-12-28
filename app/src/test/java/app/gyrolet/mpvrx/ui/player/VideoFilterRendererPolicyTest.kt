// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFilterRendererPolicyTest {
  @Test
  fun liveOutputTakesPriorityDuringRendererSwitches() {
    assertEquals("mediacodec_embed", RendererBackendPolicy.effectiveVideoOutput("mediacodec_embed", "gpu-next"))
    assertEquals("gpu-next", RendererBackendPolicy.effectiveVideoOutput("gpu-next", "mediacodec_embed"))
  }

  @Test
  fun missingOrDetachedOutputFallsBackToConfiguredRenderer() {
    listOf(null, "", " ", "null").forEach { current ->
      assertEquals("mediacodec_embed", RendererBackendPolicy.effectiveVideoOutput(current, "mediacodec_embed"))
      assertEquals("gpu", RendererBackendPolicy.effectiveVideoOutput(current, "gpu"))
    }
  }
}
