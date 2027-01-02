// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player.controls.components

/** The playback cursor drives lighting; the viewport may have an independently frozen anchor. */
internal fun lyricsViewportFocusIndex(
  following: Boolean,
  activeIndex: Int,
  manualIndex: Int,
  lastLayoutIndex: Int,
  lineCount: Int,
): Int {
  if (lineCount <= 0) return -1
  val index =
    when {
      following -> activeIndex
      manualIndex >= 0 -> manualIndex
      lastLayoutIndex >= 0 -> lastLayoutIndex
      else -> activeIndex
    }
  return index.coerceIn(0, lineCount - 1)
}
