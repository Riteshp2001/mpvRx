/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import dev.vivvvek.seeker.Segment
import java.util.Locale

// Keep provider stops out of mpv's source chapters, which also feed skip detection.
internal fun buildProviderChapters(
  markers: List<SkipSegment>,
  duration: Double,
): List<Segment> {
  if (!duration.isFinite() || duration <= 0) return emptyList()
  val stops = sortedMapOf<Float, String>()
  var coveredUntil = 0f
  for (marker in markers.sortedBy { it.startSeconds }) {
    if (!marker.isValid || marker.startSeconds < 0 || marker.startSeconds >= duration ||
      !marker.endSeconds.isFinite()
    ) {
      continue
    }
    val start = marker.startSeconds.toFloat()
    val end = marker.endSeconds.toFloat()
    if (start >= end || start >= duration.toFloat()) continue
    if (stops.isEmpty() && start > 0f) stops[0f] = "Start"
    stops[start] =
      marker.type.name
        .lowercase(Locale.ROOT)
        .replaceFirstChar { it.uppercaseChar() }
    if (start < coveredUntil && end > coveredUntil) stops.remove(coveredUntil)
    if (end > coveredUntil) {
      coveredUntil = end
      if (end < duration.toFloat()) stops[end] = "Main content"
    }
  }
  return stops.map { (time, title) -> Segment(title, time) }
}
