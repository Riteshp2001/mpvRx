/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.domain.motion

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.annotation.StringRes
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.utils.device.VulkanCapabilities
import java.util.Locale
import kotlin.math.roundToInt

/** How the motion interpolation target rate is chosen. */
enum class MotionTargetMode(
  @StringRes val summaryRes: Int,
) {
  /** Interpolate up to the display's highest refresh rate. */
  AUTO(R.string.motion_target_auto_summary),

  /** Interpolate up to one of [MotionInterpolation.FIXED_TARGET_FPS]. */
  FIXED(R.string.motion_target_fixed_summary),
}

data class MotionConfig(
  val enabled: Boolean,
  val mode: MotionTargetMode,
  val targetFps: Int,
)

/** Which mpv motion frame generation backend this build drives. */
enum class MotionBackend {
  /** FongMi fork's custom core: `--motion-interpolation=<fps>` on gpu-next + Vulkan. */
  FONGMI_CUSTOM,

  /** Upstream libplacebo frame interpolation: `--interpolation=motion`. */
  UPSTREAM_LIBPLACEBO,
}

/** Which motion backend the user picked where a build ships both (FongMi). */
enum class MotionEnginePreference(
  @StringRes val titleRes: Int,
) {
  FONGMI(R.string.motion_engine_fongmi),
  UPSTREAM(R.string.motion_engine_upstream),
}

/** Upstream libplacebo frame interpolation algorithm (`--motion-algo`). */
enum class MotionUpstreamAlgo(
  val mpvValue: String,
  @StringRes val titleRes: Int,
) {
  GATHER("gather", R.string.motion_upstream_algo_gather),
  VISUALIZE("visualize", R.string.motion_upstream_algo_visualize),
}

/**
 * Whether motion interpolation can run, checked in this order. The hard requirements
 * ([blocksEnabling]) keep it switched off; the rest are checked against the running player.
 */
enum class MotionAvailability(
  @StringRes val messageRes: Int?,
  val blocksEnabling: Boolean,
) {
  READY(null, false),

  /** This build's mpvlib has no motion frame generation backend. */
  UNSUPPORTED_BUILD(R.string.motion_status_unsupported_build, true),

  /** The motion core runs on mpvRx's Vulkan renderer, which needs Vulkan 1.2 (Android 10+). */
  UNSUPPORTED_DEVICE(R.string.motion_status_unsupported_device, true),

  /** GPU Next and Vulkan must both be selected in the Decoder settings. */
  NEEDS_RENDERER(R.string.motion_status_needs_renderer, true),

  /** The bundled mpvlib predates the motion core. */
  UNSUPPORTED_LIBMPV(R.string.motion_status_unsupported_libmpv, false),

  /** mpv.conf sets motion-interpolation itself. */
  CONFIG_OWNED(R.string.motion_status_config_owned, false),

  /** GPU Next + Vulkan is selected, but this player started on another renderer or fell back to OpenGL. */
  RENDERER_RESTART(R.string.motion_status_renderer_restart, false),

  /** mpv.conf sets video-sync to a mode that is not display-synced. */
  NEEDS_DISPLAY_SYNC(R.string.motion_status_needs_display_sync, false),

  /** mpv reports that this GPU lacks the compute features the motion core needs. */
  UNSUPPORTED_GPU(R.string.motion_status_unsupported_gpu, false),
}

/** `motion-interpolation-info/state`, as reported by FongMi's vo_gpu_next. */
enum class MotionState(
  val key: String,
  @StringRes val labelRes: Int,
) {
  DISABLED("disabled", R.string.motion_state_disabled),
  READY("ready", R.string.motion_state_ready),
  ACTIVE("active", R.string.motion_state_active),
  SOURCE("source", R.string.motion_state_source),
  IDLE("idle", R.string.motion_state_idle),
  PAUSED("paused", R.string.motion_state_paused),
  UNSUPPORTED("unsupported", R.string.motion_state_unsupported),
  ERROR("error", R.string.motion_state_error),
  ;

  companion object {
    /** States in which the core generates nothing, worth naming instead of showing rates. */
    val NOT_GENERATING = setOf(SOURCE, IDLE, PAUSED, UNSUPPORTED, ERROR)

    fun fromKey(key: String?): MotionState? = entries.firstOrNull { it.key == key }
  }
}

/**
 * GPU motion frame generation. The FongMi build drives FongMi mpv's custom core
 * (`vo=gpu-next` on Vulkan, `--motion-interpolation=<fps>`); Standard/No-Vulkan builds track
 * latest upstream mpv and drive libplacebo's frame interpolation (`--interpolation=motion`,
 * needs libplacebo PL_API_VER >= 418).
 *
 * Both estimate motion between two real frames and synthesize the frames in between, up to the
 * target rate, replacing mpv's `interpolation` frame mixing. They work with HW+ decoding and
 * need display-synced playback. The FongMi core checks every source frame itself: SDR, HDR10 and
 * Dolby Vision video is interpolated whatever the HDR output setting, while formats it cannot
 * capture, such as HLG, play through unchanged.
 */
object MotionInterpolation {
  const val OPTION = "motion-interpolation"
  const val INFO_PROPERTY = "motion-interpolation-info"
  const val UPSTREAM_OPTION = "interpolation"
  const val UPSTREAM_ENABLED_VALUE = "motion"
  const val UPSTREAM_DISABLED_VALUE = "no"
  const val MIN_TARGET_FPS = 15
  const val MAX_TARGET_FPS = 240
  const val DEFAULT_TARGET_FPS = 60

  /** The rates a fixed target can use; each has its own Material symbol in the player sheet. */
  val FIXED_TARGET_FPS = listOf(60, 30, 24)

  /** Whether this build's mpvlib ships FongMi's custom motion core. */
  val supportsCustom: Boolean
    get() = BuildConfig.MPV_SUPPORTS_MOTION_INTERPOLATION

  /** Whether this build's mpvlib ships upstream libplacebo motion frame generation. */
  val supportsUpstream: Boolean
    get() = BuildConfig.MPV_SUPPORTS_UPSTREAM_MOTION_INTERPOLATION

  /** Whether both motion backends are available to pick from (FongMi builds). */
  val supportsBothEngines: Boolean
    get() = supportsCustom && supportsUpstream

  /** The default motion backend when no preference is available. */
  val backend: MotionBackend?
    get() =
      when {
        supportsCustom -> MotionBackend.FONGMI_CUSTOM
        supportsUpstream -> MotionBackend.UPSTREAM_LIBPLACEBO
        else -> null
      }

  /** The backend the user's engine preference selects on this build. */
  fun activeBackend(preferences: DecoderPreferences): MotionBackend? =
    when {
      supportsBothEngines ->
        if (preferences.motionEngine.get() == MotionEnginePreference.UPSTREAM) {
          MotionBackend.UPSTREAM_LIBPLACEBO
        } else {
          MotionBackend.FONGMI_CUSTOM
        }
      else -> backend
    }

  val isBuildSupported: Boolean
    get() = backend != null

  /** The mpv option that switches [backend] on and off. */
  val optionName: String
    get() = if (backend == MotionBackend.UPSTREAM_LIBPLACEBO) UPSTREAM_OPTION else OPTION

  /** The mpv option that switches [activeBackend] on and off. */
  fun optionName(preferences: DecoderPreferences): String =
    if (activeBackend(preferences) == MotionBackend.UPSTREAM_LIBPLACEBO) UPSTREAM_OPTION else OPTION

  /** Whether mpvRx switched the motion core on in the current mpv core, as opposed to mpv.conf. */
  @Volatile var appApplied: Boolean = false

  @Volatile private var deviceSupported: Boolean? = null

  /** Device support cannot change while the app runs, so it is checked once. */
  fun isDeviceSupported(context: Context): Boolean =
    deviceSupported ?: computeDeviceSupported(context).also { deviceSupported = it }

  private fun computeDeviceSupported(context: Context): Boolean =
    if (backend == MotionBackend.UPSTREAM_LIBPLACEBO && !BuildConfig.MPV_SUPPORTS_VULKAN) {
      // No-Vulkan builds render through OpenGL ES; libplacebo frame interpolation
      // only needs its shaders there.
      VulkanCapabilities.isOpenGlEsSupported(context)
    } else {
      VulkanCapabilities.isDeviceSupported(context)
    }

  /**
   * The renderer selection motion interpolation needs: GPU Next on Vulkan where the build has
   * Vulkan (the FongMi core only runs there, like FongMi's own player); GPU Next on OpenGL for
   * No-Vulkan upstream builds.
   */
  fun isRendererSelected(preferences: DecoderPreferences): Boolean =
    when (activeBackend(preferences)) {
      MotionBackend.UPSTREAM_LIBPLACEBO ->
        if (BuildConfig.MPV_SUPPORTS_VULKAN) {
          !preferences.mediaCodecEmbed.get() && preferences.gpuNext.get() && preferences.useVulkan.get()
        } else {
          !preferences.mediaCodecEmbed.get() && preferences.gpuNext.get()
        }
      else ->
        !preferences.mediaCodecEmbed.get() && preferences.gpuNext.get() && preferences.useVulkan.get()
    }

  /** The first unmet hard requirement, or [MotionAvailability.READY]. */
  fun barrier(
    context: Context,
    preferences: DecoderPreferences,
  ): MotionAvailability =
    when {
      !isBuildSupported -> MotionAvailability.UNSUPPORTED_BUILD
      !isDeviceSupported(context) -> MotionAvailability.UNSUPPORTED_DEVICE
      !isRendererSelected(preferences) -> MotionAvailability.NEEDS_RENDERER
      else -> MotionAvailability.READY
    }

  fun config(preferences: DecoderPreferences): MotionConfig =
    config(
      enabled = preferences.motionInterpolationEnabled.get(),
      mode = preferences.motionInterpolationMode.get(),
      targetFps = preferences.motionInterpolationTargetFps.get(),
    )

  /** Earlier versions stored any rate; one that [FIXED_TARGET_FPS] no longer offers reads as Auto. */
  fun config(
    enabled: Boolean,
    mode: MotionTargetMode,
    targetFps: Int,
  ): MotionConfig =
    if (targetFps in FIXED_TARGET_FPS) {
      MotionConfig(enabled, mode, targetFps)
    } else {
      MotionConfig(enabled, MotionTargetMode.AUTO, DEFAULT_TARGET_FPS)
    }

  private fun display(context: Context): Display? =
    context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

  /** The refresh rate the display is running at right now. */
  fun currentDisplayRefreshRate(context: Context): Float? =
    display(context)?.refreshRate?.takeIf { it.isFinite() && it > 0f }

  /** The highest refresh rate the display offers at its current resolution. */
  fun maxDisplayRefreshRate(context: Context): Float? {
    val display = display(context) ?: return null
    val current = display.mode
    return display.supportedModes
      .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
      .maxOfOrNull { it.refreshRate }
      ?.takeIf { it.isFinite() && it > 0f }
      ?: currentDisplayRefreshRate(context)
  }

  /** The requested generation rate: Auto follows the display, Fixed uses the picked rate. */
  fun mpvTargetFps(
    config: MotionConfig,
    context: Context,
  ): Int =
    when (config.mode) {
      MotionTargetMode.AUTO -> maxDisplayRefreshRate(context)?.roundToInt() ?: DEFAULT_TARGET_FPS
      MotionTargetMode.FIXED -> config.targetFps
    }.coerceIn(MIN_TARGET_FPS, MAX_TARGET_FPS)

  /**
   * The rate frames reach the screen: mpv synthesizes at most one frame per display refresh, so
   * a target above the refresh rate is capped to it.
   */
  fun effectiveOutputFps(
    targetFps: Int,
    displayFps: Double?,
  ): Double {
    val display = displayFps?.takeIf { it.isFinite() && it > 0.0 } ?: return targetFps.toDouble()
    return minOf(targetFps.toDouble(), display)
  }

  /**
   * The rate to request for the playback Surface while motion interpolation runs, so the display
   * can show every synthesized frame. Null when the display's rates are unknown.
   */
  fun surfaceFrameRate(
    config: MotionConfig,
    context: Context,
  ): Float? =
    when (config.mode) {
      MotionTargetMode.AUTO -> maxDisplayRefreshRate(context)
      MotionTargetMode.FIXED -> config.targetFps.toFloat()
    }

  /** Android's mpv contexts cannot report the refresh rate, which display sync needs. */
  fun displayFpsOverride(context: Context): String? =
    currentDisplayRefreshRate(context)?.let { String.format(Locale.US, "%.3f", it) }

  /**
   * The vsync clock to feed display sync while motion runs for [config]. The upstream
   * libplacebo path generates frames up to the vsync rate it is given, so a Fixed target
   * becomes the clock itself; Auto and the FongMi core (which takes its target as an
   * option) use the display's current refresh rate.
   */
  fun displayFpsOverride(
    config: MotionConfig,
    context: Context,
  ): String? =
    if (backend == MotionBackend.UPSTREAM_LIBPLACEBO && config.mode == MotionTargetMode.FIXED) {
      String.format(Locale.US, "%.3f", config.targetFps.toFloat())
    } else {
      displayFpsOverride(context)
    }
}
