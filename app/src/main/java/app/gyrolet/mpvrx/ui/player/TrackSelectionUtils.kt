/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

internal fun getTrackSelectionId(property: String): Int =
  runCatching { PlaybackSession.getPropertyString(property)?.toIntOrNull() ?: 0 }
    .getOrDefault(0)

/**
 * Cache-only track id for touch/gesture paths: never calls native. Returns 0 when the int cache
 * has no value yet (register `propInt[property]` during composition to populate it). See
 * [PlaybackSession.getCachedPropertyInt] (#1134).
 */
internal fun getCachedTrackSelectionId(property: String): Int =
  PlaybackSession.getCachedPropertyInt(property) ?: 0

internal fun setTrackSelectionId(
  property: String,
  id: Int?,
) {
  val value = id?.takeIf { it > 0 }?.toString() ?: "no"
  PlaybackSession.setPropertyString(property, value)
}
