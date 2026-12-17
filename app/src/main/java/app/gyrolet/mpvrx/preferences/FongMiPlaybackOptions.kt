/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

/** FongMi build: Dolby Vision Profile 7 handling (`--demuxer-dovi-profile7`). */
enum class DolbyVisionProfile7(
  /** Null follows the output: matched to the phone's decoders for direct output, kept for the GPU renderer. */
  val mpvValue: String?,
) {
  Automatic(null),
  Preserve("preserve"),
  Hdr10("hdr10"),
  Profile81("p81"),
  AutoHdr10("auto-hdr10"),
  ;

  /**
   * Automatic lets mpv match direct output to the phone's decoders and keeps the layer on the GPU.
   *
   * The exception is GPU rendering fed by zero-copy MediaCodec: a Profile 7 enhancement layer
   * never arrives in those buffers, so `gpu-next`/libplacebo fails every frame ("Required Dolby
   * Vision enhancement layer is unavailable") and the output thread can crash (#1120). Automatic
   * then strips the track to its HDR10 base layer, which plays everywhere. Explicit choices are
   * kept as picked; the session guard copies Profile 7 frames instead (see PlaybackSession).
   *
   * With FEL reconstruction active ([felActive]) the enhancement layer arrives through a second
   * MediaCodec decoder instead, so Automatic keeps it (`preserve`) and lets mpv reopen the file
   * in a compatible mode itself when the FEL route is unavailable.
   */
  fun mpvValueFor(
    directOutput: Boolean,
    zeroCopyMediaCodec: Boolean = false,
    felActive: Boolean = false,
  ): String =
    mpvValue
      ?: when {
        directOutput -> "auto"
        felActive -> "preserve"
        zeroCopyMediaCodec -> "hdr10"
        else -> "preserve"
      }
}

/**
 * FongMi build: dual MediaCodec Dolby Vision Profile 7 FEL reconstruction (`--android-dovi-fel`).
 *
 * Needs `gpu-next` with Vulkan, zero-copy MediaCodec decoding and configured (non-direct) Dolby
 * Vision output; anywhere else mpvRx forces this off. `auto` tries native Profile 7, then Vulkan
 * FEL, then reopens the file as Profile 8.1/HDR10; `require` fails playback when FEL is
 * unavailable.
 */
enum class DolbyVisionFel(
  val mpvValue: String,
) {
  Off("no"),
  Auto("auto"),
  Require("require"),
  ;

  fun supportsProfile7(option: String?): Boolean =
    when (this) {
      Off -> true
      Auto -> option != "hdr10" && option != "p81"
      Require -> option == null || option == "preserve"
    }
}

internal data class DolbyVisionOptions(
  val direct: Boolean = false,
  val profile7: DolbyVisionProfile7 = DolbyVisionProfile7.Automatic,
  val fel: DolbyVisionFel = DolbyVisionFel.Off,
)

/**
 * The single Dolby Vision toggle. On asks for the best path this device and renderer support:
 * direct MediaCodec output when a Dolby Vision decoder exists, otherwise dual-MediaCodec FEL
 * reconstruction, otherwise the layer kept on the GPU (or stripped to HDR10 on zero-copy
 * MediaCodec, see [DolbyVisionProfile7.mpvValueFor]). PlaybackSession resolves each step against
 * the running output, so an unavailable step falls through to the next instead of failing. Off
 * is plain configured GPU handling.
 */
internal fun resolveDolbyVisionOptions(enabled: Boolean): DolbyVisionOptions =
  if (enabled) {
    DolbyVisionOptions(direct = true, fel = DolbyVisionFel.Auto)
  } else {
    DolbyVisionOptions()
  }

/** Whether a migrated legacy combination counts as opting into Dolby Vision handling. */
internal fun dolbyVisionToggleDefault(previous: DolbyVisionOptions): Boolean =
  previous.direct ||
    previous.fel != DolbyVisionFel.Off ||
    previous.profile7 != DolbyVisionProfile7.Automatic
