/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.data.jellyfin

import android.net.Uri
import android.util.Base64
import app.gyrolet.mpvrx.data.jellyfin.JellyfinClient.Companion.addJellyfinHeaders
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinEditableItem
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinEditablePerson
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinExternalIdProvider
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinIdentifyResult
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinIdentifyTarget
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinItemImage
import app.gyrolet.mpvrx.network.awaitResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val STRIPPED_UPDATE_KEYS =
  setOf(
    "MediaSources",
    "MediaStreams",
    "Chapters",
    "UserData",
    "ImageBlurHashes",
    "Trickplay",
    "DateLastMediaAdded",
    "StartDate",
  )

private fun JsonObject.str(key: String): String? =
  (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.strList(key: String): List<String> =
  (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

private fun JsonObject.namePairList(key: String): List<String> =
  (this[key] as? JsonArray)?.mapNotNull { el ->
    (el as? JsonObject)?.str("Name")
  } ?: emptyList()

private fun JsonObject.strMap(key: String): Map<String, String> =
  (this[key] as? JsonObject)
    ?.entries
    ?.mapNotNull { (k, v) ->
      val value = (v as? JsonPrimitive)?.contentOrNull
      if (value != null) k to value else null
    }?.toMap()
    ?: emptyMap()

private fun String.toIsoDatePrefix(): String? {
  val trimmed = trim()
  if (trimmed.isEmpty()) return null
  return if (trimmed.length >= 10) trimmed.substring(0, 10) else trimmed
}

private fun String.toJellyfinUtcTimestamp(): String? {
  val trimmed = trim()
  if (trimmed.isEmpty()) return null
  return if (trimmed.contains('T')) trimmed else "${trimmed}T00:00:00.0000000Z"
}

suspend fun JellyfinClient.getEditableItem(
  serverUrl: String,
  userId: String,
  itemId: String,
  token: String,
): Result<JellyfinEditableItem> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val (itemObj, editorObj) =
        coroutineScope {
          val itemDeferred =
            async {
              val req =
                Request
                  .Builder()
                  .url("$base/Users/$userId/Items/$itemId")
                  .addJellyfinHeaders(token)
                  .get()
                  .build()
              httpClient.newCall(req).awaitResponse().use { resp ->
                if (!resp.isSuccessful) {
                  throw IOException("Failed to load item: HTTP ${resp.code}")
                }
                json.parseToJsonElement(resp.body.string()).jsonObject
              }
            }
          val editorDeferred =
            async {
              val req =
                Request
                  .Builder()
                  .url("$base/Items/$itemId/MetadataEditor")
                  .addJellyfinHeaders(token)
                  .get()
                  .build()
              httpClient.newCall(req).awaitResponse().use { resp ->
                if (!resp.isSuccessful) {
                  null
                } else {
                  json.parseToJsonElement(resp.body.string()).jsonObject
                }
              }
            }
          itemDeferred.await() to editorDeferred.await()
        }

      val availableRatings =
        (editorObj?.get("ParentalRatingOptions") as? JsonArray)
          ?.mapNotNull { (it as? JsonObject)?.str("Name") }
          .orEmpty()

      val providers =
        (editorObj?.get("ExternalIdInfos") as? JsonArray)
          ?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj.str("Name") ?: return@mapNotNull null
            val key = obj.str("Key") ?: return@mapNotNull null
            JellyfinExternalIdProvider(name = name, key = key, type = obj.str("Type"))
          }?.distinctBy { it.key }
          .orEmpty()

      val people =
        (itemObj["People"] as? JsonArray)
          ?.mapNotNull { el ->
            val pObj = el as? JsonObject ?: return@mapNotNull null
            val pName = pObj.str("Name") ?: return@mapNotNull null
            val pId = pObj.str("Id")
            val pTag = pObj.str("PrimaryImageTag")
            val imgUrl =
              if (pId != null && pTag != null) {
                JellyfinClient.getImageUrl(
                  serverUrl = base,
                  itemId = pId,
                  imageTag = pTag,
                  maxWidth = 120,
                  token = token,
                )
              } else {
                null
              }
            JellyfinEditablePerson(
              id = pId,
              name = pName,
              type = pObj.str("Type") ?: "Actor",
              role = pObj.str("Role"),
              imageUrl = imgUrl,
            )
          }.orEmpty()

      val albumArtists =
        itemObj.namePairList("AlbumArtists").ifEmpty {
          itemObj.strList("AlbumArtist").ifEmpty { listOfNotNull(itemObj.str("AlbumArtist")) }
        }
      val artists = itemObj.strList("Artists").ifEmpty { itemObj.namePairList("ArtistItems") }
      val primaryTag = (itemObj["ImageTags"] as? JsonObject)?.str("Primary")
      val primaryImageUrl =
        if (primaryTag != null) {
          JellyfinClient.getImageUrl(
            serverUrl = base,
            itemId = itemId,
            imageTag = primaryTag,
            maxWidth = 600,
            token = token,
          )
        } else {
          null
        }

      Result.success(
        JellyfinEditableItem(
          id = itemObj.str("Id") ?: itemId,
          name = itemObj.str("Name") ?: "",
          originalTitle = itemObj.str("OriginalTitle"),
          forcedSortName = itemObj.str("ForcedSortName"),
          album = itemObj.str("Album"),
          albumArtists = albumArtists,
          artists = artists,
          overview = itemObj.str("Overview"),
          productionYear = (itemObj["ProductionYear"] as? JsonPrimitive)?.intOrNull,
          premiereDate = itemObj.str("PremiereDate")?.toIsoDatePrefix(),
          endDate = itemObj.str("EndDate")?.toIsoDatePrefix(),
          dateCreated = itemObj.str("DateCreated")?.toIsoDatePrefix(),
          productionLocations = itemObj.strList("ProductionLocations"),
          providerIds = itemObj.strMap("ProviderIds"),
          officialRating = itemObj.str("OfficialRating"),
          customRating = itemObj.str("CustomRating"),
          communityRating = (itemObj["CommunityRating"] as? JsonPrimitive)?.doubleOrNull,
          genres = itemObj.strList("Genres"),
          tags = itemObj.strList("Tags"),
          studios = itemObj.namePairList("Studios"),
          people = people,
          indexNumber = (itemObj["IndexNumber"] as? JsonPrimitive)?.intOrNull,
          parentIndexNumber = (itemObj["ParentIndexNumber"] as? JsonPrimitive)?.intOrNull,
          status = itemObj.str("Status"),
          displayOrder = itemObj.str("DisplayOrder"),
          lockData = (itemObj["LockData"] as? JsonPrimitive)?.booleanOrNull ?: false,
          lockedFields = itemObj.strList("LockedFields"),
          type = itemObj.str("Type") ?: "Movie",
          path = itemObj.str("Path"),
          primaryImageUrl = primaryImageUrl,
          availableParentalRatings = availableRatings,
          externalIdProviders = providers,
          rawJson = itemObj.toString(),
        ),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.updateItemMetadata(
  serverUrl: String,
  itemId: String,
  item: JellyfinEditableItem,
  token: String,
): Result<Unit> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val existingObj =
        item.rawJson?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
          ?: JsonObject(emptyMap())

      val updatedObj =
        buildJsonObject {
          existingObj.forEach { (k, v) ->
            if (k !in STRIPPED_UPDATE_KEYS) put(k, v)
          }
          put("Id", JsonPrimitive(itemId))
          put("Name", JsonPrimitive(item.name))
          put("OriginalTitle", item.originalTitle?.let { JsonPrimitive(it) } ?: JsonNull)
          put("ForcedSortName", item.forcedSortName?.let { JsonPrimitive(it) } ?: JsonNull)
          put("Album", item.album?.let { JsonPrimitive(it) } ?: JsonNull)
          put("Overview", item.overview?.let { JsonPrimitive(it) } ?: JsonNull)
          put("ProductionYear", item.productionYear?.let { JsonPrimitive(it) } ?: JsonNull)
          put("PremiereDate", item.premiereDate?.toJellyfinUtcTimestamp()?.let { JsonPrimitive(it) } ?: JsonNull)
          put("EndDate", item.endDate?.toJellyfinUtcTimestamp()?.let { JsonPrimitive(it) } ?: JsonNull)
          item.dateCreated?.toJellyfinUtcTimestamp()?.let { put("DateCreated", JsonPrimitive(it)) }
          put("ProductionLocations", buildJsonArray { item.productionLocations.forEach { add(JsonPrimitive(it)) } })
          put(
            "ProviderIds",
            buildJsonObject {
              item.providerIds
                .mapValues { it.value.trim() }
                .filterValues { it.isNotEmpty() }
                .forEach { (k, v) -> put(k, JsonPrimitive(v)) }
            },
          )
          put("OfficialRating", item.officialRating?.let { JsonPrimitive(it) } ?: JsonNull)
          put("CustomRating", item.customRating?.let { JsonPrimitive(it) } ?: JsonNull)
          put("CommunityRating", item.communityRating?.let { JsonPrimitive(it) } ?: JsonNull)
          put("Genres", buildJsonArray { item.genres.forEach { add(JsonPrimitive(it)) } })
          put("Tags", buildJsonArray { item.tags.forEach { add(JsonPrimitive(it)) } })
          put(
            "Studios",
            buildJsonArray {
              item.studios.forEach { studio ->
                add(
                  buildJsonObject {
                    put("Name", JsonPrimitive(studio))
                    put("Id", JsonPrimitive(UUID.randomUUID().toString()))
                  },
                )
              }
            },
          )
          put(
            "People",
            buildJsonArray {
              item.people.forEach { person ->
                add(
                  buildJsonObject {
                    person.id?.let { put("Id", JsonPrimitive(it)) }
                    put("Name", JsonPrimitive(person.name))
                    put("Type", JsonPrimitive(person.type))
                    person.role?.let { put("Role", JsonPrimitive(it)) }
                  },
                )
              }
            },
          )
          put("IndexNumber", item.indexNumber?.let { JsonPrimitive(it) } ?: JsonNull)
          put("ParentIndexNumber", item.parentIndexNumber?.let { JsonPrimitive(it) } ?: JsonNull)
          put("Status", item.status?.let { JsonPrimitive(it) } ?: JsonNull)
          put("DisplayOrder", item.displayOrder?.let { JsonPrimitive(it) } ?: JsonNull)
          put("LockData", JsonPrimitive(item.lockData))
          put("LockedFields", buildJsonArray { item.lockedFields.forEach { add(JsonPrimitive(it)) } })
          if (item.albumArtists.isNotEmpty() || existingObj.containsKey("AlbumArtists")) {
            put(
              "AlbumArtists",
              buildJsonArray {
                item.albumArtists.forEach { artist ->
                  add(buildJsonObject { put("Name", JsonPrimitive(artist)) })
                }
              },
            )
          }
          if (item.artists.isNotEmpty() || existingObj.containsKey("Artists")) {
            put("Artists", buildJsonArray { item.artists.forEach { add(JsonPrimitive(it)) } })
          }
        }

      val req =
        Request
          .Builder()
          .url("$base/Items/$itemId")
          .addJellyfinHeaders(token)
          .post(updatedObj.toString().toRequestBody(JSON_MEDIA_TYPE))
          .build()

      httpClient.newCall(req).awaitResponse().use { resp ->
        if (!resp.isSuccessful && resp.code != 204) {
          throw IOException("Failed to update metadata: HTTP ${resp.code} ${resp.message}")
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.getIdentifyTarget(
  serverUrl: String,
  userId: String,
  itemId: String,
  token: String,
): Result<JellyfinIdentifyTarget> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val req =
        Request
          .Builder()
          .url("$base/Users/$userId/Items/$itemId")
          .addJellyfinHeaders(token)
          .get()
          .build()
      val obj =
        httpClient.newCall(req).awaitResponse().use { resp ->
          if (!resp.isSuccessful) throw IOException("Failed to load item: HTTP ${resp.code}")
          json.parseToJsonElement(resp.body.string()).jsonObject
        }
      val primaryTag = (obj["ImageTags"] as? JsonObject)?.str("Primary")
      val imageUrl =
        if (primaryTag != null) {
          JellyfinClient.getImageUrl(
            serverUrl = base,
            itemId = itemId,
            imageTag = primaryTag,
            maxWidth = 600,
            token = token,
          )
        } else {
          null
        }
      Result.success(
        JellyfinIdentifyTarget(
          name = obj.str("Name") ?: "",
          year = (obj["ProductionYear"] as? JsonPrimitive)?.intOrNull,
          type = obj.str("Type") ?: "Movie",
          path = obj.str("Path"),
          imageUrl = imageUrl,
          albumArtist = obj.namePairList("AlbumArtists").firstOrNull(),
        ),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.getExternalIdProviders(
  serverUrl: String,
  itemId: String,
  token: String,
): Result<List<JellyfinExternalIdProvider>> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val req =
        Request
          .Builder()
          .url("$base/Items/$itemId/ExternalIdInfos")
          .addJellyfinHeaders(token)
          .get()
          .build()
      val list =
        httpClient.newCall(req).awaitResponse().use { resp ->
          if (!resp.isSuccessful) throw IOException("Failed to load external IDs: HTTP ${resp.code}")
          json
            .parseToJsonElement(resp.body.string())
            .jsonArray
            .mapNotNull { el ->
              val obj = el as? JsonObject ?: return@mapNotNull null
              val name = obj.str("Name") ?: return@mapNotNull null
              val key = obj.str("Key") ?: return@mapNotNull null
              JellyfinExternalIdProvider(name = name, key = key, type = obj.str("Type"))
            }.distinctBy { it.key }
        }
      Result.success(list)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.searchRemoteIdentify(
  serverUrl: String,
  itemId: String,
  itemType: String,
  name: String,
  year: Int?,
  providerIds: Map<String, String>,
  albumArtist: String? = null,
  token: String,
): Result<List<JellyfinIdentifyResult>> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val endpointType =
        when (itemType) {
          "Movie" -> "Movie"
          "Series" -> "Series"
          "BoxSet" -> "BoxSet"
          "MusicAlbum" -> "MusicAlbum"
          "Person" -> "Person"
          else -> throw IllegalArgumentException("Identify not supported for $itemType")
        }
      val body =
        buildJsonObject {
          put("ItemId", JsonPrimitive(itemId))
          put("IncludeDisabledProviders", JsonPrimitive(false))
          put(
            "SearchInfo",
            buildJsonObject {
              if (name.isNotBlank()) put("Name", JsonPrimitive(name))
              if (year != null && itemType in setOf("Movie", "Series")) {
                put("Year", JsonPrimitive(year))
              }
              put("IsAutomated", JsonPrimitive(false))
              put(
                "ProviderIds",
                buildJsonObject {
                  providerIds
                    .mapValues { it.value.trim() }
                    .filterValues { it.isNotEmpty() }
                    .forEach { (k, v) -> put(k, JsonPrimitive(v)) }
                },
              )
              if (itemType == "MusicAlbum" && !albumArtist.isNullOrBlank()) {
                put("AlbumArtists", buildJsonArray { add(JsonPrimitive(albumArtist)) })
              }
            },
          )
        }

      val req =
        Request
          .Builder()
          .url("$base/Items/RemoteSearch/$endpointType")
          .addJellyfinHeaders(token)
          .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
          .build()

      val results =
        httpClient.newCall(req).awaitResponse().use { resp ->
          if (!resp.isSuccessful) {
            throw IOException("Remote search failed: HTTP ${resp.code} ${resp.message}")
          }
          json.parseToJsonElement(resp.body.string()).jsonArray.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            JellyfinIdentifyResult(
              name = obj.str("Name") ?: return@mapNotNull null,
              year = (obj["ProductionYear"] as? JsonPrimitive)?.intOrNull,
              imageUrl = obj.str("ImageUrl"),
              searchProviderName = obj.str("SearchProviderName"),
              providerIds = obj.strMap("ProviderIds"),
              overview = obj.str("Overview"),
              premiereDate = obj.str("PremiereDate")?.toIsoDatePrefix(),
              albumArtist = obj.str("AlbumArtist") ?: obj.namePairList("AlbumArtists").firstOrNull(),
              rawJson = obj.toString(),
            )
          }
        }
      Result.success(results)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.applyIdentifyResult(
  serverUrl: String,
  itemId: String,
  result: JellyfinIdentifyResult,
  replaceAllImages: Boolean,
  token: String,
): Result<Unit> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val payload =
        result.rawJson ?: buildJsonObject {
          put("Name", JsonPrimitive(result.name))
          result.year?.let { put("ProductionYear", JsonPrimitive(it)) }
          result.imageUrl?.let { put("ImageUrl", JsonPrimitive(it)) }
          result.searchProviderName?.let { put("SearchProviderName", JsonPrimitive(it)) }
          result.overview?.let { put("Overview", JsonPrimitive(it)) }
          put(
            "ProviderIds",
            buildJsonObject {
              result.providerIds.forEach { (k, v) -> put(k, JsonPrimitive(v)) }
            },
          )
        }.toString()

      val req =
        Request
          .Builder()
          .url("$base/Items/RemoteSearch/Apply/$itemId?replaceAllImages=$replaceAllImages")
          .addJellyfinHeaders(token)
          .post(payload.toRequestBody(JSON_MEDIA_TYPE))
          .build()

      httpClient.newCall(req).awaitResponse().use { resp ->
        if (!resp.isSuccessful && resp.code != 204) {
          throw IOException("Failed to apply match: HTTP ${resp.code} ${resp.message}")
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.getItemImages(
  serverUrl: String,
  itemId: String,
  token: String,
): Result<List<JellyfinItemImage>> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val req =
        Request
          .Builder()
          .url("$base/Items/$itemId/Images")
          .addJellyfinHeaders(token)
          .get()
          .build()
      val images =
        httpClient.newCall(req).awaitResponse().use { resp ->
          if (!resp.isSuccessful) throw IOException("Failed to load images: HTTP ${resp.code}")
          json.parseToJsonElement(resp.body.string()).jsonArray.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val imageType = obj.str("ImageType") ?: return@mapNotNull null
            val imageIndex = (obj["ImageIndex"] as? JsonPrimitive)?.intOrNull
            val tag = obj.str("ImageTag")
            val indexSegment = if (imageIndex != null) "/$imageIndex" else ""
            val tagParam = if (!tag.isNullOrBlank()) "&tag=$tag" else ""
            val thumbUrl =
              "$base/Items/$itemId/Images/$imageType$indexSegment?maxWidth=600&quality=90&format=webp$tagParam&api_key=$token"
            val previewUrl =
              "$base/Items/$itemId/Images/$imageType$indexSegment?maxWidth=1600&quality=90&format=webp$tagParam&api_key=$token"
            JellyfinItemImage(
              imageType = imageType,
              imageIndex = imageIndex,
              url = thumbUrl,
              previewUrl = previewUrl,
              width = (obj["Width"] as? JsonPrimitive)?.intOrNull ?: 0,
              height = (obj["Height"] as? JsonPrimitive)?.intOrNull ?: 0,
              fileSize = (obj["Size"] as? JsonPrimitive)?.longOrNull ?: 0L,
              isServerImage = true,
              isLocalFile = obj.str("Path")?.startsWith("http", ignoreCase = true) != true,
            )
          }
        }
      Result.success(images)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.getSupportedImageTypes(
  serverUrl: String,
  itemId: String,
  token: String,
): Result<List<String>> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val req =
        Request
          .Builder()
          .url("$base/Items/$itemId/RemoteImages/Providers")
          .addJellyfinHeaders(token)
          .get()
          .build()
      val types =
        httpClient.newCall(req).awaitResponse().use { resp ->
          if (!resp.isSuccessful) throw IOException("Failed to load image providers: HTTP ${resp.code}")
          json
            .parseToJsonElement(resp.body.string())
            .jsonArray
            .flatMap { el ->
              val obj = el as? JsonObject ?: return@flatMap emptyList()
              obj.strList("SupportedImages")
            }.distinct()
        }
      Result.success(types)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.getRemoteImages(
  serverUrl: String,
  itemId: String,
  includeAllLanguages: Boolean,
  token: String,
): Result<List<JellyfinItemImage>> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val req =
        Request
          .Builder()
          .url("$base/Items/$itemId/RemoteImages?includeAllLanguages=$includeAllLanguages")
          .addJellyfinHeaders(token)
          .get()
          .build()
      val images =
        httpClient.newCall(req).awaitResponse().use { resp ->
          if (!resp.isSuccessful) throw IOException("Failed to load remote images: HTTP ${resp.code}")
          val root = json.parseToJsonElement(resp.body.string()).jsonObject
          (root["Images"] as? JsonArray)
            ?.mapNotNull { el ->
              val obj = el as? JsonObject ?: return@mapNotNull null
              val imageType = obj.str("Type") ?: return@mapNotNull null
              val remoteUrl = obj.str("Url")
              val thumbUrl = obj.str("ThumbnailUrl") ?: remoteUrl
              JellyfinItemImage(
                imageType = imageType,
                imageIndex = null,
                url = thumbUrl,
                providerName = obj.str("ProviderName"),
                width = (obj["Width"] as? JsonPrimitive)?.intOrNull ?: 0,
                height = (obj["Height"] as? JsonPrimitive)?.intOrNull ?: 0,
                communityRating = (obj["CommunityRating"] as? JsonPrimitive)?.doubleOrNull,
                voteCount = (obj["VoteCount"] as? JsonPrimitive)?.intOrNull,
                language = obj.str("Language"),
                isServerImage = false,
                remoteUrl = remoteUrl,
                previewUrl = remoteUrl,
                ratingIsLikes = obj.str("RatingType").equals("Likes", ignoreCase = true),
              )
            }.orEmpty()
        }
      Result.success(images)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.downloadRemoteImage(
  serverUrl: String,
  itemId: String,
  imageType: String,
  imageUrl: String,
  token: String,
): Result<Unit> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val url =
        "$base/Items/$itemId/RemoteImages/Download?type=${Uri.encode(imageType)}&imageUrl=${Uri.encode(imageUrl)}"
      val req =
        Request
          .Builder()
          .url(url)
          .addJellyfinHeaders(token)
          .post("".toRequestBody(JSON_MEDIA_TYPE))
          .build()
      httpClient.newCall(req).awaitResponse().use { resp ->
        if (!resp.isSuccessful && resp.code != 204) {
          throw IOException("Failed to download remote image: HTTP ${resp.code} ${resp.message}")
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.uploadItemImage(
  serverUrl: String,
  itemId: String,
  imageType: String,
  imageData: ByteArray,
  mimeType: String,
  token: String,
): Result<Unit> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val normalizedMime =
        when (val cleaned = mimeType.substringBefore(';').trim().lowercase()) {
          "image/jpg" -> "image/jpeg"
          else -> cleaned.ifBlank { "image/jpeg" }
        }
      val base64Bytes = Base64.encodeToString(imageData, Base64.NO_WRAP).toByteArray(Charsets.US_ASCII)
      val req =
        Request
          .Builder()
          .url("$base/Items/$itemId/Images/${Uri.encode(imageType)}")
          .addJellyfinHeaders(token)
          .post(base64Bytes.toRequestBody(normalizedMime.toMediaType()))
          .build()
      httpClient.newCall(req).awaitResponse().use { resp ->
        if (!resp.isSuccessful && resp.code != 204) {
          throw IOException("Failed to upload image: HTTP ${resp.code} ${resp.message}")
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.deleteItemImage(
  serverUrl: String,
  itemId: String,
  imageType: String,
  imageIndex: Int?,
  token: String,
): Result<Unit> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val indexPath = if (imageIndex != null) "/$imageIndex" else ""
      val req =
        Request
          .Builder()
          .url("$base/Items/$itemId/Images/${Uri.encode(imageType)}$indexPath")
          .addJellyfinHeaders(token)
          .delete()
          .build()
      httpClient.newCall(req).awaitResponse().use { resp ->
        if (!resp.isSuccessful && resp.code != 204) {
          throw IOException("Failed to delete image: HTTP ${resp.code} ${resp.message}")
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

suspend fun JellyfinClient.moveItemImage(
  serverUrl: String,
  itemId: String,
  imageType: String,
  fromIndex: Int,
  toIndex: Int,
  token: String,
): Result<Unit> =
  withContext(Dispatchers.IO) {
    try {
      val base = JellyfinClient.normalizeUrl(serverUrl)
      val step = if (toIndex > fromIndex) 1 else -1
      var index = fromIndex
      while (index != toIndex) {
        val nextIndex = index + step
        val req =
          Request
            .Builder()
            .url("$base/Items/$itemId/Images/${Uri.encode(imageType)}/$index/Index?newIndex=$nextIndex")
            .addJellyfinHeaders(token)
            .post("".toRequestBody(JSON_MEDIA_TYPE))
            .build()
        httpClient.newCall(req).awaitResponse().use { resp ->
          if (!resp.isSuccessful && resp.code != 204) {
            throw IOException("Failed to move image: HTTP ${resp.code} ${resp.message}")
          }
        }
        index = nextIndex
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }
