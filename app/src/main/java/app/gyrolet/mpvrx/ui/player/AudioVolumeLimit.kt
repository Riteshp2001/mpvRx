// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

/**
 * A temporary per-media software-volume ceiling. Preserve the effective video limit (including
 * mpv.conf) without changing preferences, and never restore a previously boosted volume.
 */
internal class AudioVolumeLimit {
  private var requestedMax: Double? = null

  val isAudio: Boolean get() = requestedMax != null

  fun enterAudio(currentMax: Double): Double {
    if (!isAudio) requestedMax = currentMax
    // Respect a lower current cap (for example, a file-specific profile).
    return minOf(currentMax, requestedMax ?: currentMax, 100.0)
  }

  fun updateRequestedMax(max: Double): Double {
    requestedMax = max
    return minOf(max, 100.0)
  }

  fun leaveAudio(): Double? = requestedMax.also { reset() }

  fun reset() {
    requestedMax = null
  }
}
