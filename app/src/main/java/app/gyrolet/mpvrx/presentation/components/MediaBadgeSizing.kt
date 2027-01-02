// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.presentation.components

import kotlin.math.min

internal enum class BadgeOpticalStyle { Wordmark, Framed, Stacked }

internal data class BadgeOpticalSize(
  val width: Float,
  val height: Float,
)

/**
 * Size the visible ink, not the SVG's original canvas. A tall emblem can use most of the
 * row, whereas a long wordmark needs the visual weight of a line of text. Preserve aspect
 * ratio and fall back to the label when a logo would be illegible at this density.
 */
internal fun mediaBadgeOpticalSize(
  aspect: Float,
  rowHeight: Float,
  style: BadgeOpticalStyle,
): BadgeOpticalSize? {
  if (!aspect.isFinite() || aspect <= 0f || !rowHeight.isFinite() || rowHeight <= 0f) return null
  val scale =
    when (style) {
      BadgeOpticalStyle.Framed -> 0.83f
      BadgeOpticalStyle.Stacked -> 0.91f
      BadgeOpticalStyle.Wordmark ->
        when {
          aspect < 1.5f -> 0.86f
          aspect < 2.5f -> 0.86f - (aspect - 1.5f) * 0.07f
          aspect < 3.5f -> 0.79f - (aspect - 2.5f) * 0.09f
          aspect < 4.5f -> 0.70f - (aspect - 3.5f) * 0.08f
          else -> 0.62f
        }
    }
  val height = min(rowHeight * scale, rowHeight * 4.1f / aspect)
  // Avoid a tiny, unreadable logo just to squeeze a particularly long asset into the rail.
  if (height < rowHeight * 0.52f || height * aspect < rowHeight * 0.6f) return null
  return BadgeOpticalSize(width = height * aspect, height = height)
}

internal fun badgeOpticalStyle(path: String): BadgeOpticalStyle =
  when {
    path.startsWith("resolution/") || path.startsWith("channels/") ||
      (path.startsWith("video/") && path.endsWith("-bit.svg")) -> BadgeOpticalStyle.Framed
    path in
      setOf(
        "symbols/dolby-vision.svg",
        "symbols/dolby-atmos.svg",
        "audio/dolby-digital.svg",
        "audio/dolby-digital-wordmark.svg",
        "audio/dolby-digital-plus.svg",
        "audio/dolby-truehd.svg",
        "audio/dts-hd-master-audio.svg",
        "audio/dts-hd-master-audio-dark.svg",
        "symbols/av1-official.svg",
        "symbols/av1-official-dark.svg",
      )
    -> BadgeOpticalStyle.Stacked
    else -> BadgeOpticalStyle.Wordmark
  }

internal fun badgeContrastRatio(
  firstLuminance: Float,
  secondLuminance: Float,
): Float =
  (maxOf(firstLuminance, secondLuminance) + 0.05f) /
    (minOf(firstLuminance, secondLuminance) + 0.05f)
