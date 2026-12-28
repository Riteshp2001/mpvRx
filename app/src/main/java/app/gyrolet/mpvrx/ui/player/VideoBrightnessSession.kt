// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

/** Manual display brightness belongs to a live playback session, not to the system or a window. */
internal class VideoBrightnessSession {
  @Volatile private var manualOverride: Float? = null

  fun adjusted(value: Float) {
    manualOverride = value.coerceIn(-0.75f, 1f)
  }

  /** Null means follow the Android system brightness, including automatic brightness. */
  fun resolve(
    videoVisible: Boolean,
    rememberBrightness: Boolean,
    savedBrightness: Float,
  ): Float? =
    if (videoVisible) {
      manualOverride ?: savedBrightness.takeIf { rememberBrightness && it != -1f }
    } else {
      null
    }

  fun reset() {
    manualOverride = null
  }
}
