/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.domain.jellyfin

import androidx.compose.runtime.Immutable

@Immutable
data class JellyfinExternalIdProvider(
  val name: String,
  val key: String,
  val type: String? = null,
)

@Immutable
data class JellyfinEditablePerson(
  val id: String? = null,
  val name: String,
  val type: String = "Actor",
  val role: String? = null,
  val imageUrl: String? = null,
)

@Immutable
data class JellyfinEditableItem(
  val id: String,
  val name: String,
  val originalTitle: String? = null,
  val forcedSortName: String? = null,
  val album: String? = null,
  val albumArtists: List<String> = emptyList(),
  val artists: List<String> = emptyList(),
  val overview: String? = null,
  val productionYear: Int? = null,
  val premiereDate: String? = null,
  val endDate: String? = null,
  val dateCreated: String? = null,
  val productionLocations: List<String> = emptyList(),
  val providerIds: Map<String, String> = emptyMap(),
  val officialRating: String? = null,
  val customRating: String? = null,
  val communityRating: Double? = null,
  val genres: List<String> = emptyList(),
  val tags: List<String> = emptyList(),
  val studios: List<String> = emptyList(),
  val people: List<JellyfinEditablePerson> = emptyList(),
  val indexNumber: Int? = null,
  val parentIndexNumber: Int? = null,
  val status: String? = null,
  val displayOrder: String? = null,
  val lockData: Boolean = false,
  val lockedFields: List<String> = emptyList(),
  val type: String,
  val path: String? = null,
  val primaryImageUrl: String? = null,
  val availableParentalRatings: List<String> = emptyList(),
  val externalIdProviders: List<JellyfinExternalIdProvider> = emptyList(),
  val rawJson: String? = null,
)

@Immutable
data class JellyfinIdentifyTarget(
  val name: String,
  val year: Int? = null,
  val type: String,
  val path: String? = null,
  val imageUrl: String? = null,
  val albumArtist: String? = null,
)

@Immutable
data class JellyfinIdentifyResult(
  val name: String,
  val year: Int? = null,
  val imageUrl: String? = null,
  val searchProviderName: String? = null,
  val providerIds: Map<String, String> = emptyMap(),
  val overview: String? = null,
  val premiereDate: String? = null,
  val albumArtist: String? = null,
  val rawJson: String? = null,
)

@Immutable
data class JellyfinItemImage(
  val imageType: String,
  val imageIndex: Int? = null,
  val url: String? = null,
  val providerName: String? = null,
  val width: Int = 0,
  val height: Int = 0,
  val communityRating: Double? = null,
  val voteCount: Int? = null,
  val language: String? = null,
  val isServerImage: Boolean = false,
  val remoteUrl: String? = null,
  val previewUrl: String? = null,
  val fileSize: Long = 0,
  val isLocalFile: Boolean = true,
  val ratingIsLikes: Boolean = false,
)
