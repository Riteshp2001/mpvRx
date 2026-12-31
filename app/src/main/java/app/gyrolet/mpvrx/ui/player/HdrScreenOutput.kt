/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.annotation.StringRes
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.color.MpvShaderOptions
import app.gyrolet.mpvrx.domain.hdr.HdrToysProfile

/**
 * Available HDR screen output modes.
 *
 * Every mode below owns the mpv HDR/color-output state needed by its pipeline. Linear HDR requires
 * inverse tone mapping with the saved algorithm. Other modes use their own tone mapping.
 *
 * - [OFF]                — leave native profile/config options alone.
 * - [LINEAR_PASSTHROUGH] — hdr-toys pipeline that sends PQ HDR to an HDR display.
 * - [BT_2100_PQ]         — HDR10 hdr-toys pipeline.
 * - [BT_2100_HLG]        — HLG hdr-toys pipeline.
 * - [BT_2020]            — BT.2020 hdr-toys gamut pipeline.
 * - [LINEAR]             — mpv-native gpu-next HDR path, without hdr-toys shaders.
 */
enum class HdrScreenMode(
  @StringRes val titleRes: Int,
  @StringRes val shortTitleRes: Int,
  @StringRes val descriptionRes: Int,
  val hdrToysProfile: HdrToysProfile? = null,
) {
  OFF(
    titleRes = R.string.hdr_mode_off,
    shortTitleRes = R.string.hdr_mode_off,
    descriptionRes = R.string.hdr_mode_off_description,
  ),
  LINEAR_PASSTHROUGH(
    titleRes = R.string.hdr_mode_linear_passthrough,
    shortTitleRes = R.string.hdr_mode_linear_passthrough_short,
    descriptionRes = R.string.hdr_mode_linear_passthrough_description,
    hdrToysProfile = HdrToysProfile.LINEAR_PASSTHROUGH,
  ),
  BT_2100_PQ(
    titleRes = R.string.hdr_mode_bt2100_pq,
    shortTitleRes = R.string.hdr_mode_pq_short,
    descriptionRes = R.string.hdr_mode_bt2100_pq_description,
    hdrToysProfile = HdrToysProfile.BT_2100_PQ,
  ),
  BT_2100_HLG(
    titleRes = R.string.hdr_mode_bt2100_hlg,
    shortTitleRes = R.string.hdr_mode_hlg_short,
    descriptionRes = R.string.hdr_mode_bt2100_hlg_description,
    hdrToysProfile = HdrToysProfile.BT_2100_HLG,
  ),
  BT_2020(
    titleRes = R.string.hdr_mode_bt2020,
    shortTitleRes = R.string.hdr_mode_bt2020,
    descriptionRes = R.string.hdr_mode_bt2020_description,
    hdrToysProfile = HdrToysProfile.BT_2020,
  ),
  LINEAR(
    titleRes = R.string.hdr_mode_linear,
    shortTitleRes = R.string.hdr_mode_linear_short,
    descriptionRes = R.string.hdr_mode_linear_description,
  ),
  ;

  companion object {
    val selectableModes = listOf(LINEAR_PASSTHROUGH, BT_2100_PQ, BT_2100_HLG, BT_2020, LINEAR)

    /** Preferred mode when HDR output is enabled for the first time. */
    val defaultMode = LINEAR_PASSTHROUGH
  }
}

internal fun HdrScreenMode.isSupportedBy(
  videoOutput: String,
  gpuApi: String,
): Boolean =
  when {
    this == HdrScreenMode.OFF -> true
    blocksHdrScreenOutput(Build.MANUFACTURER, Build.MODEL, gpuApi) -> false
    else -> isSupportedByRenderer(videoOutput, gpuApi)
  }

private fun HdrScreenMode.isSupportedByRenderer(
  videoOutput: String,
  gpuApi: String,
): Boolean =
  when (this) {
    HdrScreenMode.OFF -> true
    HdrScreenMode.LINEAR, HdrScreenMode.LINEAR_PASSTHROUGH -> videoOutput == "gpu-next" && gpuApi == "vulkan"
    // Astra exceeds the legacy GPU renderer's 16-parameter limit.
    HdrScreenMode.BT_2100_PQ, HdrScreenMode.BT_2100_HLG -> videoOutput == "gpu-next"
    HdrScreenMode.BT_2020 -> videoOutput == "gpu" || videoOutput == "gpu-next"
  }

internal fun HdrScreenMode.resolveForRenderer(
  videoOutput: String,
  gpuApi: String,
): HdrScreenMode =
  when {
    isSupportedBy(videoOutput, gpuApi) -> this
    HdrScreenMode.BT_2100_PQ.isSupportedBy(videoOutput, gpuApi) -> HdrScreenMode.BT_2100_PQ
    else -> HdrScreenMode.OFF
  }

/**
 * All mpv options owned by the HDR mode controller.
 *
 * Keep this list synchronized with every mode builder below.
 */
private val HDR_OWNED_PROPERTIES =
  listOf(
    "target-colorspace-hint",
    "target-colorspace-hint-mode",
    "target-prim",
    "target-trc",
    "target-peak",
    "inverse-tone-mapping",
    "tone-mapping",
    "hdr-compute-peak",
    "hdr-reference-white",
    "tone-mapping-visualize",
    "glsl-shader-opts",
  )

/**
 * The brightness hdr-toys maps HDR output to: the display's desired peak, limited to the 1000 nits
 * reference_white allows. A display that reports no HDR peak gets 1000, as hdr-toys' README uses.
 */
internal fun hdrToysDisplayPeakNits(context: Context): Int {
  val peak =
    runCatching {
      context
        .getSystemService(DisplayManager::class.java)
        ?.getDisplay(Display.DEFAULT_DISPLAY)
        ?.hdrCapabilities
        ?.desiredMaxLuminance
    }.getOrNull()
  return if (peak != null && peak.isFinite() && peak > HDR_REFERENCE_WHITE_NITS) {
    peak.toInt().coerceAtMost(HDR_TOYS_MAX_REFERENCE_WHITE_NITS)
  } else {
    HDR_TOYS_MAX_REFERENCE_WHITE_NITS
  }
}

private const val HDR_REFERENCE_WHITE_NITS = 203
private const val HDR_TOYS_MAX_REFERENCE_WHITE_NITS = 1000

@Suppress("UNUSED_PARAMETER")
internal fun hdrScreenOutputSettings(
  mode: HdrScreenMode,
  displayPeakNits: Int = HDR_TOYS_MAX_REFERENCE_WHITE_NITS,
  boostSdrToHdr: Boolean = false,
  algorithm: LinearToneMap = LinearToneMap.Clip,
): List<Pair<String, String>> {
  val settings =
    when (mode) {
      HdrScreenMode.OFF -> emptyList()
      HdrScreenMode.LINEAR -> linearHdrSettings(algorithm)
      else -> hdrToysSettings(checkNotNull(mode.hdrToysProfile), displayPeakNits)
    }

  if (mode != HdrScreenMode.OFF) {
    check(settings.map { it.first }.toSet() == HDR_OWNED_PROPERTIES.toSet()) {
      "Incomplete HDR output settings for $mode"
    }
  }
  return settings
}

private fun commonSettings(
  targetColorspaceHint: String,
  targetColorspaceHintMode: String,
  targetPrim: String,
  targetTrc: String,
  targetPeak: String,
  inverseToneMapping: String,
  hdrComputePeak: String,
  shaderOptions: String,
  toneMapping: String = "auto",
): List<Pair<String, String>> =
  listOf(
    "target-colorspace-hint" to targetColorspaceHint,
    "target-colorspace-hint-mode" to targetColorspaceHintMode,
    "target-prim" to targetPrim,
    "target-trc" to targetTrc,
    "target-peak" to targetPeak,
    "inverse-tone-mapping" to inverseToneMapping,
    "tone-mapping" to toneMapping,
    "hdr-compute-peak" to hdrComputePeak,
    "hdr-reference-white" to "203",
    "tone-mapping-visualize" to "no",
    "glsl-shader-opts" to shaderOptions,
  )

private fun hdrToysSettings(
  profile: HdrToysProfile,
  displayPeakNits: Int,
): List<Pair<String, String>> =
  commonSettings(
    // hdr-toys owns transfer/gamut/tone processing in GLSL, and target-prim/target-trc match its
    // input so mpv converts nothing. Only an HDR output profile hints its PQ result to the
    // display; the others must not get a second HDR output transform from gpu-next.
    targetColorspaceHint = if (profile.outputsHdr) "yes" else "no",
    targetColorspaceHintMode = "target",
    targetPrim = profile.targetPrim,
    targetTrc = profile.targetTrc,
    targetPeak = "auto",
    inverseToneMapping = "no",
    hdrComputePeak = "no",
    shaderOptions = profile.shaderOptionsValue(displayPeakNits),
  )

private fun linearHdrSettings(algorithm: LinearToneMap): List<Pair<String, String>> =
  commonSettings(
    // Preserve the existing mpv-native HDR rendering policy, but reset every target value that a
    // previous hdr-toys mode may have overridden. Without these resets Linear HDR depends on
    // mode history and can keep rendering with stale primaries/TRC after the UI says Linear.
    targetColorspaceHint = "yes",
    targetColorspaceHintMode = "target",
    targetPrim = "auto",
    targetTrc = "auto",
    targetPeak = "auto",
    inverseToneMapping = "yes",
    hdrComputePeak = "yes",
    shaderOptions = "",
    toneMapping = algorithm.option,
  )

internal enum class LinearToneMap(val option: String) {
  Clip("clip"),
  Auto("auto"),
  Spline("spline"),
  Bt2390("bt.2390"),
  Bt2446a("bt.2446a"),
  Reinhard("reinhard"),
  Mobius("mobius"),
  Hable("hable"),
  Gamma("gamma"),
  Linear("linear"),
}

internal data class HdrPreview(
  val peakNits: Int? = null,
  val algorithm: LinearToneMap = LinearToneMap.Clip,
)

/**
 * Apply HDR settings after mpv has loaded its native profile and config. The shared core
 * remembers only options actually changed by the HDR controller, restoring them when released.
 * This keeps OFF a no-op during ordinary playback and keeps explicit mode transitions reversible.
 */
internal fun applyHdrScreenOutputProperties(
  mode: HdrScreenMode,
  displayPeakNits: Int,
  boostSdrToHdr: Boolean = false,
  preview: HdrPreview = HdrPreview(),
) {
  val currentShaderOpts = PlaybackSession.getPropertyString("glsl-shader-opts")
  val requestedOptions =
    hdrScreenOutputSettings(mode, displayPeakNits, boostSdrToHdr, preview.algorithm)
      .map { (property, value) ->
        property to when {
          property == "target-peak" && preview.peakNits != null ->
            preview.peakNits.coerceIn(100, 1000).toString()
          property == "glsl-shader-opts" ->
            MpvShaderOptions.replaceHdrOptions(currentShaderOpts, value)
          else -> value
        }
      }
  PlaybackSession.applyHdrOutputOptions(requestedOptions)
}

/**
 * Tracks temporary HDR option changes for one native core. Capture each option before its first
 * actual change, after the selected profile, mpv.conf and any user settings have taken effect.
 * Release only options this controller changed; OFF with nothing to release performs no reads
 * or writes. Call under the playback native lock.
 */
internal class HdrOutputOptionState {
  private val originals = linkedMapOf<String, String>()

  fun reset() {
    originals.clear()
  }

  fun apply(
    requested: List<Pair<String, String>>,
    isOwned: (String) -> Boolean,
    read: (String) -> String?,
    write: (List<Pair<String, String>>) -> Unit,
  ) {
    val wanted = requested.toMap().filterKeys { !isOwned(it) }
    // A config-owned option is never restored or overwritten by the app.
    originals.keys.removeAll { isOwned(it) }
    if (wanted.isEmpty() && originals.isEmpty()) return

    val releasing = originals.keys.filter { it !in wanted }
    val changes = linkedMapOf<String, String>()

    for (name in releasing) {
      val previous = originals.getValue(name)
      val current = read(name) ?: continue
      if (current != previous) changes[name] = previous
    }
    for ((name, value) in wanted) {
      val current = read(name) ?: continue
      if (current != value) {
        // Retain the original even if the write throws or the renderer rejects it.
        originals.putIfAbsent(name, current)
        changes[name] = value
      }
    }
    if (changes.isNotEmpty()) write(changes.toList())

    // A native option may be temporarily unavailable or a write may be rejected. Do not lose
    // the saved value until we can verify it has actually been restored.
    for (name in releasing) {
      if (read(name) == originals[name]) originals.remove(name)
    }
  }
}
