/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.domain.torrserver

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A user-configured remote TorrServer instance. */
@Serializable
data class TorrServerEndpoint(
  val id: String,
  val name: String,
  val url: String,
  val username: String = "",
  val password: String = "",
)

private val TORRSERVER_MEDIA_EXTENSIONS =
  setOf(
    "3g2",
    "3gp",
    "asf",
    "avi",
    "divx",
    "f4v",
    "flv",
    "iso",
    "m2ts",
    "m2v",
    "m4s",
    "m4v",
    "mkv",
    "mov",
    "mp4",
    "mpeg",
    "mpg",
    "mts",
    "ogm",
    "ogv",
    "rm",
    "rmvb",
    "ts",
    "vob",
    "webm",
    "wmv",
    "xvid",
    "aac",
    "ac3",
    "aif",
    "aiff",
    "alac",
    "ape",
    "dff",
    "dsf",
    "dts",
    "eac3",
    "flac",
    "m4a",
    "mka",
    "mp1",
    "mp2",
    "mp3",
    "oga",
    "ogg",
    "opus",
    "ra",
    "tak",
    "tta",
    "wav",
    "wave",
    "weba",
    "wma",
  )

@Serializable
data class TorrServerFileStat(
  val id: Int = 0,
  val path: String = "",
  val length: Long = 0,
) {
  val displayName: String
    get() = path.substringAfterLast('/').ifBlank { path }

  /** TorrServer lists every file in the torrent (subs, artwork, samples); only media is playable. */
  val isPlayableMedia: Boolean
    get() = path.substringAfterLast('.', "").lowercase() in TORRSERVER_MEDIA_EXTENSIONS
}

@Serializable
data class TorrServerTorrent(
  val title: String = "",
  val category: String = "",
  val poster: String = "",
  val data: String = "",
  val timestamp: Long = 0,
  val name: String = "",
  val hash: String = "",
  val stat: Int = 0,
  @SerialName("stat_string") val statString: String = "",
  @SerialName("loaded_size") val loadedSize: Long = 0,
  @SerialName("torrent_size") val torrentSize: Long = 0,
  @SerialName("download_speed") val downloadSpeed: Double = 0.0,
  @SerialName("upload_speed") val uploadSpeed: Double = 0.0,
  @SerialName("total_peers") val totalPeers: Int = 0,
  @SerialName("active_peers") val activePeers: Int = 0,
  @SerialName("connected_seeders") val connectedSeeders: Int = 0,
  @SerialName("preloaded_bytes") val preloadedBytes: Long = 0,
  @SerialName("file_stats") val fileStats: List<TorrServerFileStat> = emptyList(),
) {
  val displayTitle: String
    get() = title.trim().ifBlank { name.trim().ifBlank { hash } }

  /** True once TorrServer has fetched metadata and files can be listed/played. */
  val isMetadataReady: Boolean
    get() = fileStats.isNotEmpty() || stat == STAT_WORKING || stat == STAT_CLOSED

  /** Files worth showing in the player picker; falls back to every file when no extension matches. */
  val playableFiles: List<TorrServerFileStat>
    get() = fileStats.filter { it.isPlayableMedia }.ifEmpty { fileStats }

  companion object {
    const val STAT_ADDED = 0
    const val STAT_GETTING_INFO = 1
    const val STAT_PRELOAD = 2
    const val STAT_WORKING = 3
    const val STAT_CLOSED = 4
    const val STAT_IN_DB = 5
  }
}
