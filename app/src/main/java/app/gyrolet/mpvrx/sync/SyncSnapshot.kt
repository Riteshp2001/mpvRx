// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.sync

import app.gyrolet.mpvrx.database.entities.NetworkStreamEntryEntity
import app.gyrolet.mpvrx.database.entities.PlaybackBookmarkEntity
import app.gyrolet.mpvrx.database.entities.PlaybackStateEntity
import app.gyrolet.mpvrx.database.entities.PlaylistEntity
import app.gyrolet.mpvrx.database.entities.PlaylistItemEntity
import app.gyrolet.mpvrx.database.entities.RecentlyPlayedEntity
import app.gyrolet.mpvrx.domain.network.NetworkConnection
import kotlinx.serialization.Serializable

internal const val SYNC_FORMAT_VERSION = 1

/** A playlist with its items, in playlist order. */
@Serializable
internal data class SyncPlaylist(
  val playlist: PlaylistEntity,
  val items: List<PlaylistItemEntity>,
)

/**
 * Everything one device offers another. A null section was not offered: its toggle is off on the
 * sending device. Passwords inside [connections] are plain text, so a snapshot only ever travels
 * inside the sealed channel and is never written to disk.
 */
@Serializable
internal data class SyncSnapshot(
  val formatVersion: Int = SYNC_FORMAT_VERSION,
  val deviceId: String,
  val settingsModifiedAt: Long = 0L,
  val settingsXml: String? = null,
  val playbackStates: List<PlaybackStateEntity>? = null,
  val recentlyPlayed: List<RecentlyPlayedEntity>? = null,
  val playlists: List<SyncPlaylist>? = null,
  val bookmarks: List<PlaybackBookmarkEntity>? = null,
  val connections: List<NetworkConnection>? = null,
  val streams: List<NetworkStreamEntryEntity>? = null,
)

/** What a sync changed on this device. */
internal data class SyncSummary(
  val settingsApplied: Boolean = false,
  val history: Int = 0,
  val library: Int = 0,
  val servers: Int = 0,
) {
  val total: Int get() = history + library + servers + if (settingsApplied) 1 else 0

  operator fun plus(other: SyncSummary): SyncSummary =
    SyncSummary(
      settingsApplied = settingsApplied || other.settingsApplied,
      history = history + other.history,
      library = library + other.library,
      servers = servers + other.servers,
    )
}

/** How a sync session treats data that exists on both devices. */
internal object SyncMode {
  /** Both devices end with the union; the newer item or settings snapshot wins a conflict. */
  const val MERGE = "merge"

  /** The sender's version replaces the receiver's on a conflict. Nothing is deleted. */
  const val PUSH = "push"

  /** The receiver asks for the other device's version and takes it on a conflict. */
  const val PULL = "pull"
}
