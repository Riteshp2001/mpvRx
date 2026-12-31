/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import androidx.compose.runtime.Stable
import app.gyrolet.mpvrx.domain.anime4k.Anime4KManager
import app.gyrolet.mpvrx.domain.motion.MotionEnginePreference
import app.gyrolet.mpvrx.domain.motion.MotionInterpolation
import app.gyrolet.mpvrx.domain.motion.MotionTargetMode
import app.gyrolet.mpvrx.domain.motion.MotionUpstreamAlgo
import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import app.gyrolet.mpvrx.preferences.preference.getEnum
import app.gyrolet.mpvrx.ui.player.Debanding
import app.gyrolet.mpvrx.ui.player.HdrScreenMode
import app.gyrolet.mpvrx.ui.player.LinearToneMap

@Stable
class DecoderPreferences(
  preferenceStore: PreferenceStore,
) {
  val profile = preferenceStore.getString("mpv_profile", "fast")
  val tryHWDecoding = preferenceStore.getBoolean("try_hw_dec", true)

  /** vo=mediacodec_embed: MediaCodec draws every video straight to the screen, without mpv's renderer. */
  val mediaCodecEmbed = preferenceStore.getBoolean("mediacodec_embed", false)
  val gpuNext = preferenceStore.getBoolean("gpu_next", false)
  val useVulkan = preferenceStore.getBoolean("use_vulkan", false)
  val hdrScreenOutput = preferenceStore.getBoolean("hdr_screen_output", false)
  internal val linearToneMap = preferenceStore.getEnum("linear_hdr_tone_map", LinearToneMap.Clip)
  val hdrScreenMode = preferenceStore.getEnum("hdr_screen_mode", HdrScreenMode.defaultMode)
  val lastHdrMode = preferenceStore.getEnum("hdr_last_selected_mode", HdrScreenMode.defaultMode)

  // Older builds stored the per-option settings, a mode preset, or a single
  // Dolby Vision toggle. Seed FongMi's output policy from whichever choice a
  // device already made; the policy is the source of truth after this.
  private val previousDolbyVisionOptions =
    when (preferenceStore.getString("dolby_vision_mode", "").get()) {
      "Direct" -> DolbyVisionOptions(direct = true)
      "Hdr10" -> DolbyVisionOptions(profile7 = DolbyVisionProfile7.Hdr10)
      "Automatic" -> DolbyVisionOptions()
      else ->
        DolbyVisionOptions(
          direct = preferenceStore.getBoolean("dolby_vision_direct", false).get(),
          profile7 = preferenceStore.getEnum("dovi_profile7", DolbyVisionProfile7.Automatic).get(),
          fel = preferenceStore.getEnum("dovi_fel", DolbyVisionFel.Off).get(),
        )
    }

  private val initialDolbyVisionPolicy =
    if (preferenceStore.getAll().containsKey("dolby_vision")) {
      // The single toggle's "on" asked for the best supported path (Automatic) and
      // "off" kept every track on the configured output (AssumeUnsupported).
      if (preferenceStore.getBoolean("dolby_vision", false).get()) {
        DolbyVisionOutputPolicy.Automatic
      } else {
        DolbyVisionOutputPolicy.AssumeUnsupported
      }
    } else if (previousDolbyVisionOptions.direct) {
      DolbyVisionOutputPolicy.AssumeSupported
    } else if (previousDolbyVisionOptions.profile7 == DolbyVisionProfile7.Hdr10) {
      DolbyVisionOutputPolicy.AssumeUnsupported
    } else {
      DolbyVisionOutputPolicy.Automatic
    }

  /** FongMi TV output policy: Auto / On / Off for Dolby Vision direct output. */
  internal val dolbyVisionPolicy =
    preferenceStore.getEnum("dolby_vision_policy", initialDolbyVisionPolicy)

  internal fun dolbyVisionOptions(
    policy: DolbyVisionOutputPolicy = dolbyVisionPolicy.get(),
  ): DolbyVisionOptions = policy.options

  /** Boost SDR content into the HDR range when using the Linear HDR pipeline. */
  val boostSdrToHdr = preferenceStore.getBoolean("boost_sdr_to_hdr", true)
  val useYUV420P = preferenceStore.getBoolean("use_yuv420p", false)

  val debanding = preferenceStore.getEnum("debanding", Debanding.None)
  val debandIterations = preferenceStore.getInt("deband_iterations", 1)
  val debandThreshold = preferenceStore.getInt("deband_threshold", 48)
  val debandRange = preferenceStore.getInt("deband_range", 16)
  val debandGrain = preferenceStore.getInt("deband_grain", 32)

  val brightnessFilter = preferenceStore.getInt("filter_brightness")
  val saturationFilter = preferenceStore.getInt("filter_saturation")
  val perceptualSaturation = preferenceStore.getBoolean("filter_perceptual_saturation", true)
  val gammaFilter = preferenceStore.getInt("filter_gamma")
  val contrastFilter = preferenceStore.getInt("filter_contrast")
  val hueFilter = preferenceStore.getInt("filter_hue")
  val sharpnessFilter = preferenceStore.getInt("filter_sharpness")

  /** User saved filter presets, offered next to the built in `FilterPreset` entries. */
  val customFilterPresets =
    preferenceStore.getObject(
      key = "filter_custom_presets",
      defaultValue = emptyList<CustomFilterPreset>(),
      serializer = { presets -> CustomFilterPreset.encodeAll(presets) },
      deserializer = { stored -> CustomFilterPreset.decodeAll(stored) },
    )

  // Anime4K Preferences
  val enableAnime4K = preferenceStore.getBoolean("enable_anime4k", false)
  val anime4kMode = preferenceStore.getString("anime4k_mode", "OFF")
  val anime4kQuality = preferenceStore.getEnum("anime4k_quality", Anime4KManager.DEFAULT_QUALITY)
  val anime4kIn4k = preferenceStore.getBoolean("anime4k_in_4k", false)
  val anime4kDarken = preferenceStore.getBoolean("anime4k_darken", false)
  val anime4kThin = preferenceStore.getBoolean("anime4k_thin", false)
  val anime4kDeblur = preferenceStore.getBoolean("anime4k_deblur", false)

  // GPU motion frame generation (backend chosen per build in MotionInterpolation.activeBackend)
  val motionInterpolationEnabled = preferenceStore.getBoolean("motion_interpolation_enabled", false)
  val motionInterpolationMode = preferenceStore.getEnum("motion_interpolation_mode", MotionTargetMode.AUTO)
  val motionInterpolationTargetFps =
    preferenceStore.getInt("motion_interpolation_target_fps", MotionInterpolation.DEFAULT_TARGET_FPS)

  /** Which motion backend drives interpolation where a build ships both (FongMi). */
  val motionEngine = preferenceStore.getEnum("motion_interpolation_engine", MotionEnginePreference.FONGMI)

  /** Upstream libplacebo tuning (`--motion-algo`), upstream backend only. */
  val motionUpstreamAlgo = preferenceStore.getEnum("motion_upstream_algo", MotionUpstreamAlgo.GATHER)
}
