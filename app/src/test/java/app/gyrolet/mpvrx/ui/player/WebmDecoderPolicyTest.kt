// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebmDecoderPolicyTest {
  private val automatic = "mediacodec,mediacodec-copy,no"

  @Test
  fun queueDescriptorsCanUseTitleOrMime() {
    assertTrue(WebmDecoderPolicy.useCopyBack("gpu-next", automatic, null, "fd://178", "episode.WEBM"))
    assertTrue(WebmDecoderPolicy.useCopyBack("gpu-next", "auto", "video/webm; codecs=vp9", "fd://89"))
    assertFalse(WebmDecoderPolicy.useCopyBack("gpu-next", automatic, "video/mp4", "file.mp4?next=a.webm"))
  }

  @Test
  fun preservesOtherOutputsAndManualDecoders() {
    for (vo in listOf("gpu", "mediacodec_embed")) {
      assertFalse(WebmDecoderPolicy.useCopyBack(vo, automatic, "video/webm"))
    }
    for (mode in listOf("no", "mediacodec-copy", "mediacodec", null)) {
      assertFalse(WebmDecoderPolicy.useCopyBack("gpu-next", mode, "video/webm"))
    }
  }
}
