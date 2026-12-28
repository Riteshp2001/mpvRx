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

/**
 * The primary/secondary pair (0 = that slot is off) resulting from a hand toggle of
 * [pickedId] on the current pair ([primaryId], [secondaryId]). Picking the current primary
 * promotes the secondary into its slot (or leaves it off), picking the current secondary
 * turns that slot off, and any other pick replaces the first free slot — the primary when
 * both slots are full. The toggle applies this pair and marks it as the manual pick, so the
 * applied pair and the marked pair always agree.
 */
internal fun toggledSubtitlePair(
  pickedId: Int,
  primaryId: Int,
  secondaryId: Int,
): Pair<Int, Int> =
  when {
    pickedId == primaryId -> (secondaryId.takeIf { it > 0 } ?: 0) to 0
    pickedId == secondaryId -> primaryId.coerceAtLeast(0) to 0
    primaryId <= 0 -> pickedId to secondaryId.coerceAtLeast(0)
    secondaryId <= 0 -> primaryId.coerceAtLeast(0) to pickedId
    else -> pickedId to secondaryId.coerceAtLeast(0)
  }
