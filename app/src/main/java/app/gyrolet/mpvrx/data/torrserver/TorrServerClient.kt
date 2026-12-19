/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.data.torrserver

import app.gyrolet.mpvrx.domain.torrserver.TorrServerEndpoint
import app.gyrolet.mpvrx.domain.torrserver.TorrServerTorrent
import app.gyrolet.mpvrx.network.awaitResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.URLEncoder

/**
 * Talks to a remote TorrServer instance (YouROK/TorrServer REST API).
 *
 * Streaming itself is plain HTTP: the player pulls `{base}/stream?link=<hash>&index=<fileId>&play`
 * directly, so no local torrent engine is involved.
 */
class TorrServerClient(
  private val httpClient: OkHttpClient,
) {
  companion object {
    const val DEFAULT_PORT = 8090
    private const val AWAIT_METADATA_TIMEOUT_MS = 30_000L
    private const val AWAIT_METADATA_INTERVAL_MS = 1_000L
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /**
     * Normalizes a user-typed server address: adds http:// when no scheme is given, strips a
     * trailing slash and applies TorrServer's default port when none was typed.
     */
    fun normalizeBaseUrl(raw: String): String {
      var value = raw.trim()
      if (value.isEmpty()) return ""
      if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
        value = "http://$value"
      }
      val uri = runCatching { URI(value) }.getOrNull() ?: return value.trimEnd('/')
      val scheme = (uri.scheme ?: "http").lowercase()
      val host = uri.host ?: return value.trimEnd('/')
      val hostPart = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
      val port =
        when {
          uri.port > 0 -> uri.port
          scheme == "http" -> DEFAULT_PORT
          else -> -1
        }
      val portPart = if (port > 0) ":$port" else ""
      val path = uri.rawPath.orEmpty().trimEnd('/')
      return "$scheme://$hostPart$portPart$path"
    }

    /** HTTP Basic credentials for TorrServer's accs.db auth, or empty when anonymous. */
    fun authHeaders(endpoint: TorrServerEndpoint): Map<String, String> {
      if (endpoint.username.isBlank()) return emptyMap()
      return mapOf("Authorization" to Credentials.basic(endpoint.username, endpoint.password))
    }

    fun streamUrl(
      endpoint: TorrServerEndpoint,
      hash: String,
      fileId: Int,
    ): String {
      val base = normalizeBaseUrl(endpoint.url)
      val encodedLink = URLEncoder.encode(hash, "UTF-8")
      return "$base/stream?link=$encodedLink&index=$fileId&play"
    }
  }

  private val json =
    Json {
      isLenient = true
      ignoreUnknownKeys = true
      coerceInputValues = true
    }

  suspend fun echo(endpoint: TorrServerEndpoint): Result<String> =
    io {
      val request =
        authorized(endpoint, Request.Builder().url("${baseUrl(endpoint)}/echo").get()).build()
      httpClient.newCall(request).awaitResponse().use { response ->
        if (!response.isSuccessful) error(errorMessage(response))
        response.body
          ?.string()
          .orEmpty()
          .trim()
      }
    }

  suspend fun listTorrents(endpoint: TorrServerEndpoint): Result<List<TorrServerTorrent>> =
    io {
      val body =
        postTorrents(endpoint, buildJsonObject { put("action", "list") })
          ?: error("Empty response")
      json.decodeFromString<List<TorrServerTorrent>>(body)
    }

  suspend fun getTorrent(
    endpoint: TorrServerEndpoint,
    hash: String,
  ): Result<TorrServerTorrent?> =
    io {
      val body =
        postTorrents(
          endpoint,
          buildJsonObject {
            put("action", "get")
            put("hash", hash)
          },
          allowNotFound = true,
        )
      if (body.isNullOrBlank()) null else json.decodeFromString<TorrServerTorrent>(body)
    }

  suspend fun addTorrent(
    endpoint: TorrServerEndpoint,
    link: String,
    saveToDb: Boolean = true,
  ): Result<TorrServerTorrent?> =
    io {
      val body =
        postTorrents(
          endpoint,
          buildJsonObject {
            put("action", "add")
            put("link", link)
            put("save_to_db", saveToDb)
          },
        ) ?: error("Empty response")
      json.decodeFromString<TorrServerTorrent>(body)
    }

  /** Polls `action: get` until metadata (file list) is ready or [timeoutMs] elapses. */
  suspend fun awaitTorrentMetadata(
    endpoint: TorrServerEndpoint,
    hash: String,
    timeoutMs: Long = AWAIT_METADATA_TIMEOUT_MS,
  ): TorrServerTorrent? {
    val deadline = System.currentTimeMillis() + timeoutMs
    var latest: TorrServerTorrent? = null
    while (System.currentTimeMillis() < deadline) {
      val current = getTorrent(endpoint, hash).getOrNull()
      if (current != null) {
        latest = current
        if (current.isMetadataReady) break
      }
      delay(AWAIT_METADATA_INTERVAL_MS)
    }
    return latest
  }

  suspend fun removeTorrent(
    endpoint: TorrServerEndpoint,
    hash: String,
  ): Result<Unit> =
    io {
      postTorrents(
        endpoint,
        buildJsonObject {
          put("action", "rem")
          put("hash", hash)
        },
      )
      Unit
    }

  suspend fun dropTorrent(
    endpoint: TorrServerEndpoint,
    hash: String,
  ): Result<Unit> =
    io {
      postTorrents(
        endpoint,
        buildJsonObject {
          put("action", "drop")
          put("hash", hash)
        },
      )
      Unit
    }

  private fun baseUrl(endpoint: TorrServerEndpoint): String = normalizeBaseUrl(endpoint.url)

  private fun authorized(
    endpoint: TorrServerEndpoint,
    builder: Request.Builder,
  ): Request.Builder {
    authHeaders(endpoint).forEach { (name, value) -> builder.header(name, value) }
    return builder
  }

  /** Returns the response body, or null on 404 when [allowNotFound] is set. */
  private suspend fun postTorrents(
    endpoint: TorrServerEndpoint,
    payload: JsonObject,
    allowNotFound: Boolean = false,
  ): String? {
    val request =
      authorized(
        endpoint,
        Request
          .Builder()
          .url("${baseUrl(endpoint)}/torrents")
          .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE)),
      ).build()
    httpClient.newCall(request).awaitResponse().use { response ->
      if (response.code == 404 && allowNotFound) return null
      if (!response.isSuccessful) error(errorMessage(response))
      return response.body?.string().orEmpty()
    }
  }

  private fun errorMessage(response: okhttp3.Response): String {
    val body = response.body?.string().orEmpty()
    val detail =
      runCatching {
        json
          .parseToJsonElement(body)
          .jsonObject["error"]
          ?.jsonPrimitive
          ?.content
      }.getOrNull()
    return detail?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}"
  }

  private suspend fun <T> io(block: suspend () -> T): Result<T> =
    withContext(Dispatchers.IO) {
      runCatching { block() }
    }
}
