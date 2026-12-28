// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderAvailabilityTest {
  @Test
  fun embedFailureDoesNotBlacklistOtherRendererOrMedia() {
    val failed = DecoderAvailability(7, 2).failedEmbed().copy(embedFallback = true)
    assertTrue(failed.embedUnavailable)
    assertTrue(failed.failedModes.isEmpty())
    assertEquals(failed, failed.forTrack(7, 2))
    assertEquals(DecoderAvailability(7, 3), failed.forTrack(7, 3))
    assertEquals(DecoderAvailability(8, 2), failed.forTrack(8, 2))
  }

  @Test
  fun onlyTerminalMediaCodecFailureWithNoMissingWindowTriggersEmbedRecovery() {
    assertTrue(DecoderAvailability.isMediaCodecStartupFailure("ffmpeg/video", "h264_mediacodec: MediaCodec 0x0 failed to start"))
    assertTrue(DecoderAvailability.embedTerminalFailure("vd", "Failed to initialize a decoder for codec 'h264'."))
    assertTrue(DecoderAvailability.isMissingSurface("ffmpeg/video", "h264_mediacodec: Both surface and native_window are NULL"))
    assertTrue(DecoderAvailability.mayRecoverEmbed(true, false, true))
    assertFalse(DecoderAvailability.mayRecoverEmbed(true, true, true))
    assertFalse(DecoderAvailability.mayRecoverEmbed(false, false, true))
    assertFalse(DecoderAvailability.mayRecoverEmbed(true, false, false))
    assertFalse(DecoderAvailability.isMediaCodecStartupFailure("ffmpeg/video", "vp9: Not all references are available"))
  }

  @Test
  fun onlyProvenGpuFallbackModesAreDisabled() {
    fun modes(requested: String, actual: String) =
      DecoderAvailability.failedGpuModes(requested, actual, "gpu-next", true, true, true, false)
    assertEquals(setOf("mediacodec"), modes("mediacodec", "no"))
    assertEquals(setOf("mediacodec-copy"), modes("mediacodec-copy", "no"))
    assertEquals(setOf("mediacodec", "mediacodec-copy"), modes("mediacodec,mediacodec-copy,no", "no"))
    assertEquals(setOf("mediacodec"), modes("mediacodec,mediacodec-copy,no", "mediacodec-copy"))
    assertEquals(emptySet<String>(), modes("no", "no"))
    assertEquals(emptySet<String>(), modes("auto", "no"))
    assertEquals(emptySet<String>(), modes("mediacodec-copy,no", "mediacodec-copy"))
  }

  @Test
  fun unconfiguredAudioDetachedAndSeekingStatesAreNotEvidence() {
    fun modes(renderer: String, realVideo: Boolean, configured: Boolean, ready: Boolean, seeking: Boolean) =
      DecoderAvailability.failedGpuModes("mediacodec", "no", renderer, realVideo, configured, ready, seeking)
    assertTrue(modes("gpu", false, true, true, false).isEmpty())
    assertTrue(modes("gpu", true, false, true, false).isEmpty())
    assertTrue(modes("gpu", true, true, false, false).isEmpty())
    assertTrue(modes("gpu", true, true, true, true).isEmpty())
    assertTrue(modes("mediacodec_embed", true, true, true, false).isEmpty())
  }

  @Test
  fun fallbackUsesGpuNextPreferenceUnlessAnime4kRequiresLegacyGpu() {
    assertEquals("gpu-next", DecoderAvailability.fallbackRenderer(true, false))
    assertEquals("gpu", DecoderAvailability.fallbackRenderer(false, false))
    assertEquals("gpu", DecoderAvailability.fallbackRenderer(true, true))
  }
}
