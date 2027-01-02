/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository

import androidx.compose.runtime.Stable
import app.gyrolet.mpvrx.data.jellyfin.JellyfinClient
import app.gyrolet.mpvrx.data.jellyfin.applyIdentifyResult
import app.gyrolet.mpvrx.data.jellyfin.deleteItemImage
import app.gyrolet.mpvrx.data.jellyfin.downloadRemoteImage
import app.gyrolet.mpvrx.data.jellyfin.getEditableItem
import app.gyrolet.mpvrx.data.jellyfin.getExternalIdProviders
import app.gyrolet.mpvrx.data.jellyfin.getIdentifyTarget
import app.gyrolet.mpvrx.data.jellyfin.getItemImages
import app.gyrolet.mpvrx.data.jellyfin.getRemoteImages
import app.gyrolet.mpvrx.data.jellyfin.getSupportedImageTypes
import app.gyrolet.mpvrx.data.jellyfin.moveItemImage
import app.gyrolet.mpvrx.data.jellyfin.searchRemoteIdentify
import app.gyrolet.mpvrx.data.jellyfin.updateItemMetadata
import app.gyrolet.mpvrx.data.jellyfin.uploadItemImage
import app.gyrolet.mpvrx.database.dao.JellyfinServerDao
import app.gyrolet.mpvrx.database.entities.JellyfinServerEntity
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinAuthResult
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinEditableItem
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinExternalIdProvider
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinIdentifyResult
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinIdentifyTarget
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinItem
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinItemImage
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinSortOrder
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinUser
import app.gyrolet.mpvrx.utils.media.PlaybackSubtitleTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Stable
class JellyfinRepository(
  private val dao: JellyfinServerDao,
  private val client: JellyfinClient,
) {
  val allServers: Flow<List<JellyfinServer>> =
    dao.getAllServers().map { list -> list.map { it.toDomain() } }

  suspend fun getServerById(id: Long): JellyfinServer? = dao.getServerById(id)?.toDomain()

  suspend fun saveServer(server: JellyfinServer): Long = dao.insert(JellyfinServerEntity.fromDomain(server))

  suspend fun updateServer(server: JellyfinServer) = dao.update(JellyfinServerEntity.fromDomain(server))

  suspend fun deleteServer(server: JellyfinServer) = dao.delete(JellyfinServerEntity.fromDomain(server))

  suspend fun authenticate(
    serverUrl: String,
    username: String,
    password: String,
  ): Result<JellyfinAuthResult> = client.authenticate(serverUrl, username, password)

  suspend fun validateToken(
    serverUrl: String,
    token: String,
  ): Result<JellyfinUser> = client.validateToken(serverUrl, token)

  suspend fun getLibraries(server: JellyfinServer): Result<List<JellyfinItem>> =
    client.getUserLibraries(server.serverUrl, server.userId, server.accessToken)

  suspend fun getResumeItems(
    server: JellyfinServer,
    limit: Int = 16,
  ): Result<List<JellyfinItem>> = client.getResumeItems(server.serverUrl, server.userId, server.accessToken, limit)

  suspend fun getNextUpItems(
    server: JellyfinServer,
    limit: Int = 16,
  ): Result<List<JellyfinItem>> = client.getNextUpItems(server.serverUrl, server.userId, server.accessToken, limit)

  suspend fun getLatestMedia(
    server: JellyfinServer,
    parentId: String? = null,
    limit: Int = 16,
    groupItems: Boolean = true,
  ): Result<List<JellyfinItem>> =
    client.getLatestMedia(server.serverUrl, server.userId, parentId, limit, server.accessToken, groupItems)

  suspend fun getSuggestions(
    server: JellyfinServer,
    limit: Int = 16,
  ): Result<List<JellyfinItem>> = client.getSuggestions(server.serverUrl, server.userId, limit, server.accessToken)

  suspend fun getSimilarItems(
    server: JellyfinServer,
    itemId: String,
    limit: Int = 12,
  ): Result<List<JellyfinItem>> =
    client.getSimilarItems(server.serverUrl, server.userId, itemId, limit, server.accessToken)

  suspend fun getItem(
    server: JellyfinServer,
    itemId: String,
  ): Result<JellyfinItem> = client.getItem(server.serverUrl, server.userId, itemId, server.accessToken)

  suspend fun deleteItem(
    server: JellyfinServer,
    itemId: String,
  ): Result<Unit> = client.deleteItem(server.serverUrl, itemId, server.accessToken)

  suspend fun getPerson(
    server: JellyfinServer,
    personName: String,
  ): Result<JellyfinItem> = client.getPerson(server.serverUrl, server.userId, personName, server.accessToken)

  suspend fun getPersonMedia(
    server: JellyfinServer,
    personId: String? = null,
    personName: String? = null,
    limit: Int = 100,
    personTypes: String? = null,
  ): Result<List<JellyfinItem>> =
    client.getPersonMedia(server.serverUrl, server.userId, personId, personName, server.accessToken, limit, personTypes)

  suspend fun getStudios(
    server: JellyfinServer,
    limit: Int = 100,
  ): Result<List<JellyfinItem>> = client.getStudios(server.serverUrl, server.userId, server.accessToken, limit)

  suspend fun getItems(
    server: JellyfinServer,
    parentId: String? = null,
    artistIds: String? = null,
    searchTerm: String? = null,
    sortBy: app.gyrolet.mpvrx.domain.jellyfin.JellyfinSortBy = app.gyrolet.mpvrx.domain.jellyfin.JellyfinSortBy.NAME,
    sortOrder: JellyfinSortOrder = JellyfinSortOrder.ASCENDING,
    isPlayed: Boolean? = null,
    isFavorite: Boolean? = null,
    genres: String? = null,
    includeItemTypes: String? = null,
    startIndex: Int = 0,
    limit: Int = 100,
    studioIds: String? = null,
  ): Result<app.gyrolet.mpvrx.domain.jellyfin.JellyfinQueryResult> =
    client.getItems(
      serverUrl = server.serverUrl,
      userId = server.userId,
      parentId = parentId,
      artistIds = artistIds,
      searchTerm = searchTerm,
      sortBy = sortBy,
      sortOrder = sortOrder,
      isPlayed = isPlayed,
      isFavorite = isFavorite,
      genres = genres,
      includeItemTypes = includeItemTypes,
      startIndex = startIndex,
      limit = limit,
      token = server.accessToken,
      studioIds = studioIds,
    )

  suspend fun getArtists(
    server: JellyfinServer,
    parentId: String? = null,
    sortBy: app.gyrolet.mpvrx.domain.jellyfin.JellyfinSortBy = app.gyrolet.mpvrx.domain.jellyfin.JellyfinSortBy.NAME,
    sortOrder: JellyfinSortOrder = JellyfinSortOrder.ASCENDING,
    startIndex: Int = 0,
    limit: Int = 500,
    albumArtistsOnly: Boolean = false,
  ): Result<app.gyrolet.mpvrx.domain.jellyfin.JellyfinQueryResult> =
    client.getArtists(
      serverUrl = server.serverUrl,
      userId = server.userId,
      parentId = parentId,
      sortBy = sortBy,
      sortOrder = sortOrder,
      startIndex = startIndex,
      limit = limit,
      token = server.accessToken,
      albumArtistsOnly = albumArtistsOnly,
    )

  suspend fun getGenres(
    server: JellyfinServer,
    parentId: String,
  ): Result<List<String>> =
    client.getGenres(
      serverUrl = server.serverUrl,
      userId = server.userId,
      parentId = parentId,
      token = server.accessToken,
    )

  suspend fun getSeasons(
    server: JellyfinServer,
    seriesId: String,
  ): Result<List<JellyfinItem>> =
    client.getSeasons(
      serverUrl = server.serverUrl,
      userId = server.userId,
      seriesId = seriesId,
      token = server.accessToken,
    )

  suspend fun getEpisodes(
    server: JellyfinServer,
    seriesId: String,
    seasonId: String,
  ): Result<List<JellyfinItem>> =
    client.getEpisodes(
      serverUrl = server.serverUrl,
      userId = server.userId,
      seriesId = seriesId,
      seasonId = seasonId,
      token = server.accessToken,
    )

  suspend fun getSubtitleTracks(
    server: JellyfinServer,
    itemId: String,
  ): Result<List<PlaybackSubtitleTrack>> =
    client.getSubtitleTracks(
      serverUrl = server.serverUrl,
      token = server.accessToken,
      userId = server.userId,
      itemId = itemId,
    )

  fun getStreamUrl(
    server: JellyfinServer,
    item: JellyfinItem,
  ): String =
    client.getStreamUrl(
      serverUrl = server.serverUrl,
      itemId = item.id,
      token = server.accessToken,
      isAudio = item.isAudio,
    )

  fun getImageUrl(
    server: JellyfinServer,
    item: JellyfinItem,
    maxWidth: Int = 400,
  ): String {
    val targetItemId =
      if (item.primaryImageTag.isNullOrBlank() &&
        !item.albumId.isNullOrBlank() &&
        !item.albumPrimaryImageTag.isNullOrBlank()
      ) {
        item.albumId
      } else {
        item.id
      }
    val targetTag = item.primaryImageTag ?: item.albumPrimaryImageTag
    return client.getImageUrl(
      serverUrl = server.serverUrl,
      itemId = targetItemId,
      imageTag = targetTag,
      maxWidth = maxWidth,
      token = server.accessToken,
    )
  }

  fun getBackdropUrl(
    server: JellyfinServer,
    item: JellyfinItem,
    maxWidth: Int = 1280,
  ): String =
    client.getBackdropUrl(
      serverUrl = server.serverUrl,
      itemId = item.id,
      imageTag = item.backdropImageTag,
      maxWidth = maxWidth,
      token = server.accessToken,
    )

  suspend fun reportPlaybackStart(
    serverUrl: String,
    token: String,
    itemId: String,
    positionTicks: Long,
  ) = client.reportPlaybackStart(serverUrl, token, itemId, positionTicks)

  suspend fun reportPlaybackProgress(
    serverUrl: String,
    token: String,
    itemId: String,
    positionTicks: Long,
    isPaused: Boolean = false,
  ) = client.reportPlaybackProgress(serverUrl, token, itemId, positionTicks, isPaused)

  suspend fun reportPlaybackStopped(
    serverUrl: String,
    token: String,
    itemId: String,
    positionTicks: Long,
  ) = client.reportPlaybackStopped(serverUrl, token, itemId, positionTicks)

  suspend fun markPlayed(
    server: JellyfinServer,
    item: JellyfinItem,
  ): Result<Unit> = markPlayedById(server, item.id)

  suspend fun markPlayedById(
    server: JellyfinServer,
    itemId: String,
  ): Result<Unit> =
    client.markPlayed(
      serverUrl = server.serverUrl,
      userId = server.userId,
      itemId = itemId,
      token = server.accessToken,
    )

  suspend fun syncPlaybackPosition(
    server: JellyfinServer,
    itemId: String,
    positionTicks: Long,
  ): Result<Unit> =
    client.syncPlaybackPosition(
      serverUrl = server.serverUrl,
      token = server.accessToken,
      itemId = itemId,
      positionTicks = positionTicks,
    )

  suspend fun markUnplayed(
    server: JellyfinServer,
    item: JellyfinItem,
  ): Result<Unit> =
    client.markUnplayed(
      serverUrl = server.serverUrl,
      userId = server.userId,
      itemId = item.id,
      token = server.accessToken,
    )

  suspend fun toggleFavorite(
    server: JellyfinServer,
    item: JellyfinItem,
    isFavorite: Boolean,
  ): Result<Unit> =
    client.toggleFavorite(
      serverUrl = server.serverUrl,
      userId = server.userId,
      itemId = item.id,
      isFavorite = isFavorite,
      token = server.accessToken,
    )

  suspend fun toggleFavorite(
    server: JellyfinServer,
    itemId: String,
    isFavorite: Boolean,
  ): Result<Unit> =
    client.toggleFavorite(
      serverUrl = server.serverUrl,
      userId = server.userId,
      itemId = itemId,
      isFavorite = isFavorite,
      token = server.accessToken,
    )

  suspend fun createPlaylist(
    server: JellyfinServer,
    name: String,
    itemIds: List<String> = emptyList(),
  ): Result<String> =
    client.createPlaylist(
      serverUrl = server.serverUrl,
      userId = server.userId,
      token = server.accessToken,
      name = name,
      itemIds = itemIds,
    )

  suspend fun addToPlaylist(
    server: JellyfinServer,
    playlistId: String,
    itemIds: List<String>,
  ): Result<Unit> =
    client.addToPlaylist(
      serverUrl = server.serverUrl,
      userId = server.userId,
      token = server.accessToken,
      playlistId = playlistId,
      itemIds = itemIds,
    )

  suspend fun getEditableItem(
    server: JellyfinServer,
    itemId: String,
  ): Result<JellyfinEditableItem> =
    client.getEditableItem(
      serverUrl = server.serverUrl,
      userId = server.userId,
      itemId = itemId,
      token = server.accessToken,
    )

  suspend fun updateItemMetadata(
    server: JellyfinServer,
    itemId: String,
    item: JellyfinEditableItem,
  ): Result<Unit> =
    client.updateItemMetadata(
      serverUrl = server.serverUrl,
      itemId = itemId,
      item = item,
      token = server.accessToken,
    )

  suspend fun getIdentifyTarget(
    server: JellyfinServer,
    itemId: String,
  ): Result<JellyfinIdentifyTarget> =
    client.getIdentifyTarget(
      serverUrl = server.serverUrl,
      userId = server.userId,
      itemId = itemId,
      token = server.accessToken,
    )

  suspend fun getExternalIdProviders(
    server: JellyfinServer,
    itemId: String,
  ): Result<List<JellyfinExternalIdProvider>> =
    client.getExternalIdProviders(
      serverUrl = server.serverUrl,
      itemId = itemId,
      token = server.accessToken,
    )

  suspend fun searchRemoteIdentify(
    server: JellyfinServer,
    itemId: String,
    itemType: String,
    name: String,
    year: Int?,
    providerIds: Map<String, String>,
    albumArtist: String? = null,
  ): Result<List<JellyfinIdentifyResult>> =
    client.searchRemoteIdentify(
      serverUrl = server.serverUrl,
      itemId = itemId,
      itemType = itemType,
      name = name,
      year = year,
      providerIds = providerIds,
      albumArtist = albumArtist,
      token = server.accessToken,
    )

  suspend fun applyIdentifyResult(
    server: JellyfinServer,
    itemId: String,
    result: JellyfinIdentifyResult,
    replaceAllImages: Boolean,
  ): Result<Unit> =
    client.applyIdentifyResult(
      serverUrl = server.serverUrl,
      itemId = itemId,
      result = result,
      replaceAllImages = replaceAllImages,
      token = server.accessToken,
    )

  suspend fun getItemImages(
    server: JellyfinServer,
    itemId: String,
  ): Result<List<JellyfinItemImage>> =
    client.getItemImages(
      serverUrl = server.serverUrl,
      itemId = itemId,
      token = server.accessToken,
    )

  suspend fun getSupportedImageTypes(
    server: JellyfinServer,
    itemId: String,
  ): Result<List<String>> =
    client.getSupportedImageTypes(
      serverUrl = server.serverUrl,
      itemId = itemId,
      token = server.accessToken,
    )

  suspend fun getRemoteImages(
    server: JellyfinServer,
    itemId: String,
    includeAllLanguages: Boolean,
  ): Result<List<JellyfinItemImage>> =
    client.getRemoteImages(
      serverUrl = server.serverUrl,
      itemId = itemId,
      includeAllLanguages = includeAllLanguages,
      token = server.accessToken,
    )

  suspend fun downloadRemoteImage(
    server: JellyfinServer,
    itemId: String,
    imageType: String,
    imageUrl: String,
  ): Result<Unit> =
    client.downloadRemoteImage(
      serverUrl = server.serverUrl,
      itemId = itemId,
      imageType = imageType,
      imageUrl = imageUrl,
      token = server.accessToken,
    )

  suspend fun uploadItemImage(
    server: JellyfinServer,
    itemId: String,
    imageType: String,
    imageData: ByteArray,
    mimeType: String,
  ): Result<Unit> =
    client.uploadItemImage(
      serverUrl = server.serverUrl,
      itemId = itemId,
      imageType = imageType,
      imageData = imageData,
      mimeType = mimeType,
      token = server.accessToken,
    )

  suspend fun deleteItemImage(
    server: JellyfinServer,
    itemId: String,
    imageType: String,
    imageIndex: Int?,
  ): Result<Unit> =
    client.deleteItemImage(
      serverUrl = server.serverUrl,
      itemId = itemId,
      imageType = imageType,
      imageIndex = imageIndex,
      token = server.accessToken,
    )

  suspend fun moveItemImage(
    server: JellyfinServer,
    itemId: String,
    imageType: String,
    fromIndex: Int,
    toIndex: Int,
  ): Result<Unit> =
    client.moveItemImage(
      serverUrl = server.serverUrl,
      itemId = itemId,
      imageType = imageType,
      fromIndex = fromIndex,
      toIndex = toIndex,
      token = server.accessToken,
    )
}
