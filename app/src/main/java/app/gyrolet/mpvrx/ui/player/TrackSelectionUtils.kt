/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

internal enum class KodiTrackType(val property: String) {
  AUDIO("aid"),
  VIDEO("vid"),
  SUBTITLE("sid"),
}

internal data class KodiTrackChange(val type: KodiTrackType, val streamIndex: Int?)

internal fun kodiTrackChange(property: String, id: Int?): KodiTrackChange? {
  val type = KodiTrackType.entries.firstOrNull { it.property == property } ?: return null
  val index = id?.takeIf { it > 0 }?.minus(1)
  return if (index != null || (id == null && type == KodiTrackType.SUBTITLE)) {
    KodiTrackChange(type, index)
  } else {
    null
  }
}

/** Kodi has one subtitle slot: tapping another track replaces it, not adds a second one. */
internal fun nextKodiSubtitleId(selectedId: Int, tappedId: Int): Int? =
  tappedId.takeIf { it > 0 && it != selectedId }

internal fun getTrackSelectionId(property: String): Int =
  runCatching { PlaybackSession.getPropertyString(property)?.toIntOrNull() ?: 0 }
    .getOrDefault(0)

internal fun setTrackSelectionId(
  property: String,
  id: Int?,
) {
  val value = id?.takeIf { it > 0 }?.toString() ?: "no"
  PlaybackSession.setPropertyString(property, value)
}
