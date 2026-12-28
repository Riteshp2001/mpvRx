// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

/** Only rebuild the current picture when seeking cannot strand a live/uncached network stream. */
internal object RendererPictureRecoveryPolicy {
  fun isLocalSource(path: String?): Boolean {
    if (path.isNullOrBlank()) return false
    return path.startsWith('/') || path.startsWith("file://", ignoreCase = true) ||
      path.startsWith("fd://", ignoreCase = true)
  }

  fun target(
    position: Double?,
    seekable: Boolean,
    busy: Boolean,
    eof: Boolean,
    realVideo: Boolean,
    local: Boolean,
    cached: Boolean,
  ): Double? {
    if (!seekable || busy || eof || !realVideo || (!local && !cached)) return null
    return position?.takeIf { it.isFinite() && it >= 0.0 }
  }
}
