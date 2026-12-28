// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

/** Confirmed failures belong to a media generation and video track, never the entire device. */
internal data class DecoderAvailability(
  val generation: Long = 0,
  val trackId: Int? = null,
  val failedModes: Set<String> = emptySet(),
  val embedUnavailable: Boolean = false,
  val embedFallback: Boolean = false,
) {
  fun forTrack(generation: Long, trackId: Int): DecoderAvailability =
    if (this.generation == generation && this.trackId == trackId) this
    else DecoderAvailability(generation, trackId)

  fun failedMode(mode: String): DecoderAvailability =
    if (mode in setOf("mediacodec", "mediacodec-copy")) copy(failedModes = failedModes + mode) else this

  fun failedEmbed(): DecoderAvailability =
    // Embed uses the direct decoder but may fail just because of its renderer; only disable
    // direct GPU HW+ if an actual attempt on that renderer independently fails.
    copy(embedUnavailable = true)

  companion object {
    fun embedTerminalFailure(prefix: String, text: String): Boolean =
      prefix == "vd" && text.contains("Failed to initialize a decoder for codec")

    fun failedGpuModes(
      requested: String?,
      actual: String?,
      renderer: String?,
      realVideo: Boolean,
      configured: Boolean,
      surfaceReady: Boolean,
      seeking: Boolean,
    ): Set<String> {
      if (renderer !in setOf("gpu", "gpu-next") || !realVideo || !configured || !surfaceReady || seeking) {
        return emptySet()
      }
      // mpv's default app-owned list is ordered: direct, copy, then software. After a
      // successful playback restart, only earlier requested modes can have been bypassed.
      // Auto/unknown modes are not proof that any particular hardware method failed.
      val modes = requested?.split(',')?.map(String::trim) ?: return emptySet()
      val hardware = setOf("mediacodec", "mediacodec-copy")
      if (modes.any { it !in hardware && it != "no" } || actual !in hardware + "no") return emptySet()
      val preceding = if (actual == "no") modes.takeWhile { it != "no" }
        else if (actual in modes) modes.takeWhile { it != actual } else emptyList()
      return preceding.filter { it in hardware }.toSet()
    }

    fun isMediaCodecStartupFailure(prefix: String, text: String): Boolean =
      prefix.startsWith("ffmpeg/video") && text.contains("mediacodec", ignoreCase = true) &&
        (text.contains("failed to start", ignoreCase = true) ||
          text.contains("Unsupported or unknown profile"))

    fun isMissingSurface(prefix: String, text: String): Boolean =
      prefix.startsWith("ffmpeg/video") && text.contains("Both surface and native_window are NULL")

    fun mayRecoverEmbed(startupFailed: Boolean, missingSurface: Boolean, terminal: Boolean): Boolean =
      startupFailed && !missingSurface && terminal

    fun fallbackRenderer(gpuNext: Boolean, anime4k: Boolean): String =
      if (gpuNext && !anime4k) "gpu-next" else "gpu"
  }
}
