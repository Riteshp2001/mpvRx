/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.device

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import app.gyrolet.mpvrx.preferences.DisplayFrameRateMode
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.utils.logging.Log
import kotlin.math.abs
import kotlin.math.roundToInt

/** One `Surface.setFrameRate()` request: a rate plus Android's compatibility/strategy hints. */
data class SurfaceFrameRateRequest(
  val frameRate: Float,
  val compatibility: Int,
  val strategy: Int,
)

/**
 * Applies [SurfaceFrameRateRequest]s (or a clear, rate 0) to one playback Surface, submitting
 * each distinct request once. Android's guidance is to call `setFrameRate()` with the final rate
 * ahead of time rather than every frame, because a call can itself drop a frame while the
 * display renegotiates its mode. A null request clears the surface's vote, which matters while
 * the surface stays visible but stops submitting frames (paused or ended); clearing is not
 * needed once the surface itself is destroyed, so owners just [reset] then.
 */
class SurfaceFrameRateRequester(
  private val tag: String,
) {
  private var lastRequest: SurfaceFrameRateRequest? = null
  private var cleared = true

  // Some Android 11 OEM builds (e.g. OPPO CPH1969) ship a framework without
  // Surface.setFrameRate even though the SDK level promises it. The resulting
  // NoSuchMethodError is an Error, not an Exception, so it escapes a plain
  // catch(Exception) and crashes playback (#1142). Once the method is missing,
  // stop submitting entirely instead of failing on every request.
  private var unsupported = false

  /** True when the last submitted state was a clear (or nothing was ever submitted). */
  val isCleared: Boolean
    get() = cleared

  fun apply(
    surface: Surface,
    request: SurfaceFrameRateRequest?,
  ) {
    if (unsupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !surface.isValid) return
    if (request == null) {
      if (cleared) return
      cleared = true
      lastRequest = null
      submit(surface, 0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS)
      return
    }
    if (!cleared && lastRequest == request) return
    cleared = false
    lastRequest = request
    submit(surface, request.frameRate, request.compatibility, request.strategy)
  }

  /** Forgets the submitted state without touching the surface; call when the surface is gone. */
  fun reset() {
    lastRequest = null
    cleared = true
  }

  private fun submit(
    surface: Surface,
    frameRate: Float,
    compatibility: Int,
    strategy: Int,
  ) {
    try {
      surface.setFrameRate(frameRate, compatibility, strategy)
      Log.d(tag, "Requested surface frame rate ${"%.3f".format(frameRate)} Hz")
    } catch (error: Throwable) {
      // NoSuchMethodError/LinkageError on frameworks missing setFrameRate (#1142): disable
      // this requester for good rather than crashing or retrying on every frame-rate change.
      unsupported = true
      Log.e(tag, "Surface.setFrameRate unavailable; disabling surface frame-rate requests", error)
    }
  }
}

/**
 * Decides which refresh rate a playback surface should ask for, following Android's frame-rate
 * API guidance (https://developer.android.com/media/optimize/performance/frame-rate):
 *
 * - Video surfaces pass the video's exact rate (29.97, not 30) with
 *   [Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE], because a fixed-source video may need
 *   pulldown on a display that cannot match it.
 * - Seamless switches happen freely; a non-seamless switch (brief black screen, common on TV
 *   panels) is only requested when the app mode allows it and the user opted in system-wide via
 *   the "Match content frame rate" preference, exactly as the platform guidance prescribes.
 * - Motion interpolation outranks the content rate: synthesized frames are shown at the motion
 *   target, so the display must run at that rate to present every one of them.
 * - The [DisplayFrameRateMode.Highest] mode is the app-wide high-frame-rate option: surfaces ask
 *   for the display's highest supported rate (or the motion target when that is lower), and
 *   windows get the same vote through `preferredRefreshRate`.
 * - A paused or ended surface submits no frames but stays visible, so its vote is withdrawn.
 *
 * When the user has never picked a mode, [defaultMode] adapts to the device: a capable device
 * whose user already enabled the system match-content preference defaults to matching always,
 * everything else defaults to seamless matching (the previous behaviour).
 */
object FrameRatePolicy {
  private const val TAG = "FrameRatePolicy"

  /** The exact stored preference when the user chose one, otherwise the device-aware default. */
  fun resolvedMode(
    context: Context,
    preferences: PlayerPreferences,
  ): DisplayFrameRateMode {
    val stored = preferences.displayFrameRateMode
    if (stored.isSet()) return stored.get()
    return defaultMode(context)
  }

  /**
   * Device-aware default for users who never chose: honour the system-wide match-content
   * preference on devices that are not low-end (a non-seamless switch blanks the screen and
   * costs a mode change, so low-end devices stay smooth-only), otherwise seamless matching.
   */
  fun defaultMode(context: Context): DisplayFrameRateMode {
    val userOptedIntoAlways = systemMatchContentPreference(context) == DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS
    return if (userOptedIntoAlways && !DevicePerformance.isLowEnd) {
      DisplayFrameRateMode.MatchContentAlways
    } else {
      DisplayFrameRateMode.MatchContentSeamless
    }
  }

  /** The system's "Match content frame rate" user preference, or UNKNOWN below Android 11. */
  fun systemMatchContentPreference(context: Context): Int {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return DisplayManager.MATCH_CONTENT_FRAMERATE_UNKNOWN
    val manager =
      context.getSystemService(DisplayManager::class.java)
        ?: return DisplayManager.MATCH_CONTENT_FRAMERATE_UNKNOWN
    return runCatching { manager.getMatchContentFrameRateUserPreference() }
      .getOrDefault(DisplayManager.MATCH_CONTENT_FRAMERATE_UNKNOWN)
  }

  fun defaultDisplay(context: Context): Display? =
    context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

  /** The refresh rate [display] is running at right now, at its current resolution. */
  fun currentRefreshRate(display: Display?): Float? = display?.refreshRate?.takeIf { it.isFinite() && it > 0f }

  /** The highest refresh rate [display] offers at its current resolution. */
  fun maxRefreshRate(display: Display?): Float? {
    val current = display?.mode ?: return null
    return display.supportedModes
      .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
      .maxOfOrNull { it.refreshRate }
      ?.takeIf { it.isFinite() && it > 0f }
      ?: currentRefreshRate(display)
  }

  /** Rates [display] can switch to seamlessly from its current mode (Android 11+). */
  fun seamlessAlternativeRates(display: Display?): List<Float> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
    val mode = display?.mode ?: return emptyList()
    return runCatching { mode.alternativeRefreshRates.toList() }.getOrDefault(emptyList())
  }

  fun isRateMultiple(
    candidate: Float,
    base: Float,
  ): Boolean {
    if (!candidate.isFinite() || !base.isFinite() || candidate <= 0f || base <= 0f) return false
    val ratio = candidate / base
    return ratio >= 0.99f && abs(ratio - ratio.roundToInt()) < 0.02f
  }

  fun ratesEqual(
    first: Float,
    second: Float,
  ): Boolean = abs(first - second) < 0.5f

  /**
   * Whether switching [display] to a multiple of [targetRate] needs no visible interruption:
   * either it already runs at a multiple of the target, or one of its seamless alternative
   * rates is one. This is the platform's own test for a seamless switch.
   */
  fun isSeamlessSwitch(
    display: Display?,
    targetRate: Float,
  ): Boolean {
    val current = currentRefreshRate(display) ?: return false
    if (ratesEqual(current, targetRate) || isRateMultiple(current, targetRate)) return true
    return seamlessAlternativeRates(display).any { isRateMultiple(it, targetRate) }
  }

  /**
   * The strategy half of a request. Non-seamless switches are requested only when the mode
   * allows them (always-match or highest) and the switch is seamless or the user opted in
   * system-wide; otherwise the platform may still switch seamlessly on its own.
   */
  fun changeStrategy(
    mode: DisplayFrameRateMode,
    display: Display?,
    targetRate: Float,
    systemPrefersAlways: Boolean,
  ): Int {
    val maySwitchNonSeamlessly = mode == DisplayFrameRateMode.MatchContentAlways || mode == DisplayFrameRateMode.Highest
    val seamless = isSeamlessSwitch(display, targetRate)
    return if (maySwitchNonSeamlessly && (seamless || systemPrefersAlways)) {
      Surface.CHANGE_FRAME_RATE_ALWAYS
    } else {
      Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
    }
  }

  /**
   * Computes the request for one surface, or null to withdraw the surface's vote.
   *
   * [preferredRate] is a generated-frame target (motion interpolation) that outranks the content
   * rate while it exceeds it. [pausedOrEnded] withdraws the vote: the surface remains visible
   * showing its last frame, so holding a high-rate vote would keep the display awake for nothing.
   */
  fun surfaceRequest(
    mode: DisplayFrameRateMode,
    contentRate: Float?,
    preferredRate: Float?,
    display: Display?,
    systemPrefersAlways: Boolean,
    pausedOrEnded: Boolean,
  ): SurfaceFrameRateRequest? {
    if (pausedOrEnded || mode == DisplayFrameRateMode.Off) return null
    val content = contentRate?.takeIf { it.isFinite() && it > 0f && it <= 1000f }
    val preferred = preferredRate?.takeIf { it.isFinite() && it > 0f && it <= 1000f }
    // Synthesized frames only exist at the preferred rate while it beats the source rate.
    if (preferred != null && (content == null || preferred > content * 1.01f)) {
      return SurfaceFrameRateRequest(
        frameRate = preferred,
        compatibility = Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
        strategy = changeStrategy(mode, display, preferred, systemPrefersAlways),
      )
    }
    return when (mode) {
      DisplayFrameRateMode.Off -> null
      DisplayFrameRateMode.Highest -> {
        val highest = maxRefreshRate(display)
        val target = listOfNotNull(highest, content).maxOrNull()?.takeIf { it > 0f } ?: return null
        SurfaceFrameRateRequest(
          frameRate = target,
          compatibility = Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
          strategy = changeStrategy(mode, display, target, systemPrefersAlways),
        )
      }
      DisplayFrameRateMode.MatchContentAlways,
      DisplayFrameRateMode.MatchContentSeamless,
      -> {
        val target = content ?: return null
        SurfaceFrameRateRequest(
          frameRate = target,
          compatibility = Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
          strategy = changeStrategy(mode, display, target, systemPrefersAlways),
        )
      }
    }
  }

  /**
   * The window-level vote for [mode]. Browsing and scrolling (video lists, folders, grids) are
   * vsync-driven rather than surface-driven, so they run at whatever rate the window asks for:
   * the display's ceiling in Highest mode, and also on HIGH-tier devices (Media Performance
   * Class 33+, not low-end) in the match modes, so lists scroll at 90/120 Hz+ there by default.
   * Low-end devices and Off keep the system rate (no vote). Playback surfaces ignore this vote
   * and negotiate their own rate instead.
   */
  fun windowRefreshRate(
    mode: DisplayFrameRateMode,
    display: Display?,
  ): Float {
    val maxRate = maxRefreshRate(display) ?: return 0f
    return when (mode) {
      DisplayFrameRateMode.Off -> 0f
      DisplayFrameRateMode.Highest -> maxRate
      DisplayFrameRateMode.MatchContentAlways,
      DisplayFrameRateMode.MatchContentSeamless,
      ->
        if (DevicePerformance.tier == DeviceTier.HIGH && maxRate > 60f) maxRate else 0f
    }
  }

  /**
   * Applies the window vote for [mode] to [activity]. `preferredRefreshRate` is ignored for
   * surfaces that set their own frame rate, so this only governs browsing and non-surface
   * rendering (visualizers, motion artwork) — exactly the surfaces without a vote of their own.
   */
  fun applyWindowFrameRateHint(
    activity: Activity,
    mode: DisplayFrameRateMode,
  ) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val display =
      activity.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        ?: runCatching { activity.display }.getOrNull()
    val rate = windowRefreshRate(mode, display)
    runCatching {
      val attributes = activity.window.attributes
      if (attributes.preferredRefreshRate != rate) {
        attributes.preferredRefreshRate = rate
        activity.window.attributes = attributes
      }
    }.onFailure { Log.e(TAG, "Failed to apply window frame-rate hint", it) }
  }

  /** Sets an explicit window vote (used by surfaces that have a rate but no Surface of their own). */
  fun applyWindowRefreshRate(
    activity: Activity?,
    rate: Float,
  ) {
    if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val safeRate = if (rate.isFinite() && rate > 0f) rate else 0f
    runCatching {
      val attributes = activity.window.attributes
      if (attributes.preferredRefreshRate != safeRate) {
        attributes.preferredRefreshRate = safeRate
        activity.window.attributes = attributes
      }
    }.onFailure { Log.e(TAG, "Failed to apply window refresh rate", it) }
  }

  /** The window vote for a surface playing at [contentRate] under [mode] (0 withdraws it). */
  fun windowRateForContent(
    mode: DisplayFrameRateMode,
    contentRate: Float?,
    display: Display?,
  ): Float =
    when (mode) {
      DisplayFrameRateMode.Off -> 0f
      DisplayFrameRateMode.Highest -> maxRefreshRate(display) ?: contentRate ?: 0f
      else -> contentRate?.takeIf { it.isFinite() && it > 0f } ?: 0f
    }

  /** Unwraps a Compose/wrapper context chain to the hosting activity, when there is one. */
  fun findActivity(context: Context?): Activity? {
    var current = context
    while (current is ContextWrapper) {
      if (current is Activity) return current
      current = current.baseContext
    }
    return current as? Activity
  }
}
