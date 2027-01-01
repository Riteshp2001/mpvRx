package app.gyrolet.mpvrx.ui.player

import app.gyrolet.mpvrx.domain.color.MpvShaderOptions
import app.gyrolet.mpvrx.domain.color.PerceptualSaturationManager
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.preferences.MpvConfigControlledFeatures
import app.gyrolet.mpvrx.preferences.MpvConfigOverridePolicy
import java.util.Locale

enum class PerceptualSaturationStatus {
  ACTIVE,
  BYPASSED_ZERO,
  FALLBACK_DISABLED,
  FALLBACK_MEDIACODEC,
  FALLBACK_MPV_CONF,
}

object PerceptualSaturationController {
  private val SHADER_BLOCKED_OPTIONS =
    setOf(
      "glsl-shaders",
      "glsl-shader-opts",
      "saturation",
    )

  fun statusFor(
    decoderPreferences: DecoderPreferences,
    saturationValue: Int,
    configOwnedOptions: Set<String> = emptySet(),
    isMediaCodecEmbed: Boolean = MediaCodecEmbed.isActive(),
  ): PerceptualSaturationStatus {
    if (!decoderPreferences.perceptualSaturation.get()) {
      return PerceptualSaturationStatus.FALLBACK_DISABLED
    }
    if (isMediaCodecEmbed) {
      return PerceptualSaturationStatus.FALLBACK_MEDIACODEC
    }
    val hasConfigOverride =
      if (configOwnedOptions.isNotEmpty()) {
        configOwnedOptions.any { it in SHADER_BLOCKED_OPTIONS }
      } else {
        MpvConfigOverridePolicy.ownsAny(SHADER_BLOCKED_OPTIONS)
      }
    if (hasConfigOverride) {
      return PerceptualSaturationStatus.FALLBACK_MPV_CONF
    }
    return if (saturationValue == 0) {
      PerceptualSaturationStatus.BYPASSED_ZERO
    } else {
      PerceptualSaturationStatus.ACTIVE
    }
  }

  fun canUseShaderPipeline(decoderPreferences: DecoderPreferences): Boolean =
    decoderPreferences.perceptualSaturation.get() &&
      !MediaCodecEmbed.isActive() &&
      !MpvConfigOverridePolicy.ownsAny(SHADER_BLOCKED_OPTIONS)

  fun applyInitOptions(
    decoderPreferences: DecoderPreferences,
    saturationValue: Int,
    hdrMode: HdrScreenMode,
    displayPeakNits: Int,
    boostSdrToHdr: Boolean,
  ) {
    if (!canUseShaderPipeline(decoderPreferences)) return

    // Keep native Y'CbCr saturation locked at 0 so vo=gpu / vo=gpu-next do not
    // apply pre-linearization gamma/gamut distortion before the Oklab pass.
    PlaybackSession.setOptionString("saturation", "0")

    val baseHdrOpts =
      if (MpvConfigOverridePolicy.ownsAny(MpvConfigControlledFeatures.HDR_OUTPUT)) {
        ""
      } else {
        hdrScreenOutputSettings(hdrMode, displayPeakNits, boostSdrToHdr)
          .firstOrNull { (property, _) -> property == "glsl-shader-opts" }
          ?.second
          .orEmpty()
      }

    val (trc, prim) = resolveColorParams(hdrMode = hdrMode, boostSdrToHdr = boostSdrToHdr, activeShaders = null)
    val merged =
      if (saturationValue == 0) {
        MpvShaderOptions.replacePerceptualOptions(baseHdrOpts, emptyMap())
      } else {
        MpvShaderOptions.replacePerceptualOptions(
          baseHdrOpts,
          buildOptionEntries(saturationValue, trc, prim),
        )
      }
    PlaybackSession.setOptionString("glsl-shader-opts", merged)
  }

  /**
   * Synchronizes native `saturation`, `glsl-shader-opts`, and `glsl-shaders`
   * against the current slider value and output transfer/primaries.
   *
   * Returns `true` when `perceptual_saturation.glsl` is loaded, `false` when
   * bypassed (`0`) or fallen back to native `mpv` saturation.
   */
  fun syncRuntime(
    decoderPreferences: DecoderPreferences,
    manager: PerceptualSaturationManager,
    saturationValue: Int = decoderPreferences.saturationFilter.get(),
    hdrMode: HdrScreenMode? = null,
    boostSdrToHdr: Boolean = false,
    forceReorder: Boolean = false,
    onShaderStructureChanged: (() -> Unit)? = null,
  ): Boolean {
    if (!canUseShaderPipeline(decoderPreferences)) {
      if (!MpvConfigOverridePolicy.isOwnedByMpvConf("glsl-shaders") && manager.isLoaded()) {
        manager.remove()
      }
      if (!MpvConfigOverridePolicy.isOwnedByMpvConf("glsl-shader-opts")) {
        clearShaderOptsIfPresent()
      }
      if (!MpvConfigOverridePolicy.isOwnedByMpvConf("saturation")) {
        if (PlaybackSession.getPropertyInt("saturation") != saturationValue) {
          PlaybackSession.setPropertyInt("saturation", saturationValue)
        }
      }
      return false
    }

    if (PlaybackSession.getPropertyInt("saturation") != 0) {
      PlaybackSession.setPropertyInt("saturation", 0)
    }

    if (saturationValue == 0) {
      if (manager.isLoaded()) {
        manager.remove()
      }
      clearShaderOptsIfPresent()
      return false
    }

    val activeShaders = PlaybackSession.getPropertyString("glsl-shaders")
    val (trc, prim) =
      resolveColorParams(
        hdrMode = hdrMode,
        boostSdrToHdr = boostSdrToHdr,
        activeShaders = activeShaders,
      )
    val currentOpts = PlaybackSession.getPropertyString("glsl-shader-opts")
    val nextOpts =
      MpvShaderOptions.replacePerceptualOptions(
        currentOpts,
        buildOptionEntries(saturationValue, trc, prim),
      )
    if (currentOpts != nextOpts) {
      PlaybackSession.setPropertyString("glsl-shader-opts", nextOpts)
    }

    val wasLoaded = manager.isLoaded()
    if (forceReorder && wasLoaded) {
      manager.remove()
    }
    if (!manager.isLoaded()) {
      val applied = manager.apply()
      if (!applied) {
        if (PlaybackSession.getPropertyInt("saturation") != saturationValue) {
          PlaybackSession.setPropertyInt("saturation", saturationValue)
        }
        return false
      }
      onShaderStructureChanged?.invoke()
    }
    return true
  }

  private fun clearShaderOptsIfPresent() {
    val currentOpts = PlaybackSession.getPropertyString("glsl-shader-opts")
    if (currentOpts.isNullOrBlank()) return
    val cleared = MpvShaderOptions.replacePerceptualOptions(currentOpts, emptyMap())
    if (currentOpts != cleared) {
      PlaybackSession.setPropertyString("glsl-shader-opts", cleared)
    }
  }

  private fun buildOptionEntries(
    saturationValue: Int,
    trc: Float,
    prim: Float,
  ): Map<String, String> =
    linkedMapOf(
      MpvShaderOptions.KEY_AMOUNT to formatParam(saturationValue.toFloat()),
      MpvShaderOptions.KEY_TRC to formatParam(trc),
      MpvShaderOptions.KEY_PRIM to formatParam(prim),
    )

  private fun formatParam(value: Float): String = String.format(Locale.US, "%.1f", value)

  internal fun resolveColorParams(
    hdrMode: HdrScreenMode? = null,
    boostSdrToHdr: Boolean = false,
    activeShaders: String? = PlaybackSession.getPropertyString("glsl-shaders"),
  ): Pair<Float, Float> {
    if (!activeShaders.isNullOrBlank() && activeShaders.contains("hdr-toys", ignoreCase = true)) {
      return if (activeShaders.contains("transfer-function/pq.glsl", ignoreCase = true)) {
        TRC_PQ to PRIM_BT2020
      } else {
        TRC_BT1886 to PRIM_BT709
      }
    }

    if (hdrMode != null) {
      when (hdrMode) {
        HdrScreenMode.LINEAR_PASSTHROUGH -> return TRC_PQ to PRIM_BT2020
        HdrScreenMode.BT_2100_PQ,
        HdrScreenMode.BT_2100_HLG,
        HdrScreenMode.BT_2020,
        -> return TRC_BT1886 to PRIM_BT709
        HdrScreenMode.OFF,
        HdrScreenMode.LINEAR,
        -> {
          if (boostSdrToHdr) {
            return TRC_BT1886 to PRIM_BT709
          }
        }
      }
    }

    val outGamma = PlaybackSession.getPropertyString("video-out-params/gamma")?.lowercase(Locale.US)
    val outPrimaries = PlaybackSession.getPropertyString("video-out-params/primaries")?.lowercase(Locale.US)

    val trc =
      when (outGamma) {
        "pq" -> TRC_PQ
        "hlg" -> TRC_HLG
        "bt.1886", "gamma2.4" -> TRC_BT1886
        "srgb" -> TRC_SRGB
        "linear", "scrgb" -> TRC_LINEAR
        else -> TRC_GAMMA22
      }
    val prim =
      when (outPrimaries) {
        "bt.2020" -> PRIM_BT2020
        "display-p3", "dci-p3", "apple" -> PRIM_DISPLAY_P3
        else -> PRIM_BT709
      }
    return trc to prim
  }

  private const val TRC_GAMMA22 = 0f
  private const val TRC_SRGB = 1f
  private const val TRC_BT1886 = 2f
  private const val TRC_PQ = 3f
  private const val TRC_HLG = 4f
  private const val TRC_LINEAR = 5f

  private const val PRIM_BT709 = 0f
  private const val PRIM_DISPLAY_P3 = 1f
  private const val PRIM_BT2020 = 2f
}
