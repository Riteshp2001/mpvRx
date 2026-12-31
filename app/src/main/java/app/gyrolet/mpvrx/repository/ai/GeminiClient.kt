/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository.ai

import android.util.Base64
import app.gyrolet.mpvrx.network.awaitResponse
import app.gyrolet.mpvrx.preferences.AiPreferences
import app.gyrolet.mpvrx.preferences.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/** What Auto mode last learned about one API key. */
data class GeminiAutoStatus(
  val model: String,
  val isBilled: Boolean?,
)

private class GeminiHttpException(
  val code: Int,
  message: String,
) : Exception(message)

class GeminiClient(
  client: OkHttpClient,
  private val json: Json,
  private val preferences: AiPreferences,
) : AiClient {
  companion object {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    private const val TIER_TTL_MS = 24L * 60 * 60 * 1000
    private const val UNKNOWN_TIER_TTL_MS = 60L * 60 * 1000

    /** Thinking tokens count against the output limit, so leave room for them. */
    private const val THINKING_HEADROOM_TOKENS = 4096
    private val JSON_MEDIA_TYPE = "application/json".toMediaType()

    /** Reads the stored Auto state without exposing its format; null if it belongs to another key. */
    fun autoStatus(
      stored: String,
      apiKey: String,
    ): GeminiAutoStatus? {
      val state = AutoState.decode(stored)?.takeIf { it.keyHash == hash(apiKey) } ?: return null
      if (state.model.isBlank()) return null
      val billed =
        when (state.tier) {
          GeminiModels.Tier.PAID -> true
          GeminiModels.Tier.FREE -> false
          GeminiModels.Tier.UNKNOWN -> null
        }
      return GeminiAutoStatus(state.model, billed)
    }

    private fun hash(apiKey: String): String =
      MessageDigest
        .getInstance("SHA-256")
        .digest(apiKey.toByteArray())
        .take(8)
        .joinToString("") { "%02x".format(it) }
  }

  /** Cached per key (by hash, never the key itself). */
  private data class AutoState(
    val keyHash: String,
    val tier: GeminiModels.Tier,
    val checkedAtMs: Long,
    val model: String,
  ) {
    fun encode(): String = "$keyHash|${tier.name}|$checkedAtMs|$model"

    companion object {
      fun decode(value: String): AutoState? {
        val fields = value.split('|')
        if (fields.size != 4) return null
        val tier = GeminiModels.Tier.entries.firstOrNull { it.name == fields[1] } ?: return null
        return AutoState(fields[0], tier, fields[2].toLongOrNull() ?: return null, fields[3])
      }
    }
  }

  private val chatClient = client.withAiChatTimeouts()
  private val uploadClient = client.withAiUploadTimeouts()

  @Volatile
  private var listedModels: Pair<String, Set<String>>? = null

  override suspend fun fetchModels(apiKey: String): Result<List<AiModelInfo>> =
    withContext(Dispatchers.IO) {
      runCatchingCancellable {
        listModels(apiKey).filter { GeminiModels.isTextModel(it.id) }
      }
    }

  override suspend fun verifyKey(apiKey: String): Result<String> =
    fetchModels(apiKey).map { "API key verified successfully (${it.size} models available)" }

  override suspend fun generateContent(
    apiKey: String,
    model: String,
    instruction: String,
    userInput: String,
    options: AiGenerationOptions,
  ): Result<AiGeneratedContent> =
    withContext(Dispatchers.IO) {
      runCatchingCancellable {
        // Temperature is left at the model default, as Google advises for Gemini 3 and newer.
        val payload =
          buildJsonObject {
            if (instruction.isNotBlank()) {
              putJsonObject("systemInstruction") {
                putJsonArray("parts") { addJsonObject { put("text", instruction) } }
              }
            }
            putJsonArray("contents") {
              addJsonObject {
                put("role", "user")
                putJsonArray("parts") { addJsonObject { put("text", userInput) } }
              }
            }
            putJsonObject("generationConfig") {
              put("maxOutputTokens", options.maxTokens + THINKING_HEADROOM_TOKENS)
            }
          }.toString()

        if (model != GeminiModels.AUTO) return@runCatchingCancellable generate(apiKey, model, payload)

        val state = autoState(apiKey)
        firstSuccessful(GeminiModels.autoCandidates(availableModels(apiKey), state.tier)) { candidate ->
          generate(apiKey, candidate, payload).also { save(state.copy(model = candidate)) }
        }
      }
    }

  /** Resolves what Auto would use now, so settings can show it before the first rename. */
  suspend fun resolveAutoModel(apiKey: String): Result<String> =
    withContext(Dispatchers.IO) {
      runCatchingCancellable {
        val state = autoState(apiKey)
        val model =
          GeminiModels.autoCandidates(availableModels(apiKey), state.tier).firstOrNull()
            ?: error("Gemini returned no usable text model")
        save(state.copy(model = model))
        model
      }
    }

  suspend fun transcribe(
    apiKey: String,
    audioFile: File,
    language: String?,
    model: String?,
  ): Result<SpeechTranscript> =
    withContext(Dispatchers.IO) {
      runCatchingCancellable {
        val audio = Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
        val mimeType =
          when (audioFile.extension.lowercase(Locale.ROOT)) {
            "wav" -> "audio/wav"
            "mp3" -> "audio/mp3"
            "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            "webm" -> "audio/webm"
            else -> "audio/m4a"
          }

        fun payload(languageHint: String?): String =
          buildJsonObject {
            putJsonArray("contents") {
              addJsonObject {
                putJsonArray("parts") {
                  addJsonObject {
                    putJsonObject("inlineData") {
                      put("mimeType", mimeType)
                      put("data", audio)
                    }
                  }
                }
              }
            }
            putJsonObject("generationConfig") {
              putJsonObject("audioTranscriptionConfig") {
                put("wordTimestamp", true)
                if (!languageHint.isNullOrBlank()) putJsonArray("languageCodes") { add(languageHint) }
              }
            }
          }.toString()

        val candidates =
          if (model.isNullOrBlank() || model == GeminiModels.AUTO) GeminiModels.SPEECH_MODELS else listOf(model)
        firstSuccessful(candidates) { candidate ->
          val body =
            try {
              post(uploadClient, apiKey, candidate, payload(language))
            } catch (error: GeminiHttpException) {
              // A language hint the model rejects should not stop transcription.
              if (error.code != 400 || language.isNullOrBlank()) throw error
              post(uploadClient, apiKey, candidate, payload(null))
            }
          GeminiTranscriptParser.parse(json.parseToJsonElement(body).jsonObject)
        }
      }
    }

  private suspend fun <T> firstSuccessful(
    models: List<String>,
    block: suspend (String) -> T,
  ): T {
    var lastError: GeminiHttpException? = null
    for (model in models) {
      try {
        return block(model)
      } catch (error: GeminiHttpException) {
        if (!GeminiModels.isFallbackStatus(error.code)) throw error
        lastError = error
      }
    }
    throw lastError ?: IllegalStateException("Gemini returned no usable model")
  }

  private suspend fun generate(
    apiKey: String,
    model: String,
    payload: String,
  ): AiGeneratedContent = AiResponseParser.google(json, post(chatClient, apiKey, model, payload), "Gemini")

  private suspend fun autoState(apiKey: String): AutoState {
    val keyHash = hash(apiKey)
    val cached = AutoState.decode(preferences.geminiAutoState.get())?.takeIf { it.keyHash == keyHash }
    val now = System.currentTimeMillis()
    if (cached != null) {
      val ttl = if (cached.tier == GeminiModels.Tier.UNKNOWN) UNKNOWN_TIER_TTL_MS else TIER_TTL_MS
      if (now - cached.checkedAtMs < ttl) return cached
    }
    val available = availableModels(apiKey)
    var tier = GeminiModels.Tier.UNKNOWN
    for (model in GeminiModels.PAID_PRIORITY.filter { available.isEmpty() || it in available }) {
      val (code, body) = send(chatClient, probeRequest(apiKey, model))
      tier = GeminiModels.tierFromProbe(code, body) ?: continue
      break
    }
    return AutoState(keyHash, tier, now, cached?.model.orEmpty()).also(::save)
  }

  private fun save(state: AutoState) {
    val encoded = state.encode()
    if (preferences.geminiAutoState.get() != encoded) preferences.geminiAutoState.set(encoded)
  }

  private fun probeRequest(
    apiKey: String,
    model: String,
  ): Request {
    val payload =
      buildJsonObject {
        putJsonArray("contents") {
          addJsonObject { putJsonArray("parts") { addJsonObject { put("text", "OK") } } }
        }
        putJsonObject("generationConfig") { put("maxOutputTokens", 1) }
      }.toString()
    return request(apiKey, "$BASE_URL/models/$model:generateContent")
      .post(payload.toRequestBody(JSON_MEDIA_TYPE))
      .build()
  }

  private suspend fun availableModels(apiKey: String): Set<String> {
    listedModels?.takeIf { it.first == hash(apiKey) }?.let { return it.second }
    // A failed listing is not fatal: Auto then walks the built-in priority lists.
    return runCatchingCancellable { listModels(apiKey).map { it.id }.toSet() }.getOrDefault(emptySet())
  }

  private suspend fun listModels(apiKey: String): List<AiModelInfo> {
    val models = mutableListOf<AiModelInfo>()
    var pageToken: String? = null
    do {
      val url =
        "$BASE_URL/models"
          .toHttpUrl()
          .newBuilder()
          .addQueryParameter("pageSize", "1000")
          .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
          .build()
      val (code, body) = send(chatClient, request(apiKey, url.toString()).get().build())
      if (code !in 200..299) throw httpError(code, body, apiKey)
      val root = json.parseToJsonElement(body).jsonObject
      (root["models"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().forEach { item ->
        val id = item.string("name")?.removePrefix("models/") ?: return@forEach
        val methods =
          (item["supportedGenerationMethods"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonPrimitive)?.contentOrNull
          }
        if ("generateContent" !in methods) return@forEach
        models += AiModelInfo(id, item.string("displayName") ?: id, isFree = GeminiModels.hasFreeTier(id))
      }
      pageToken = root.string("nextPageToken")
    } while (!pageToken.isNullOrBlank())
    listedModels = hash(apiKey) to models.map { it.id }.toSet()
    return models
  }

  private suspend fun post(
    client: OkHttpClient,
    apiKey: String,
    model: String,
    payload: String,
  ): String {
    val request =
      request(apiKey, "$BASE_URL/models/$model:generateContent")
        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        .build()
    val (code, body) = send(client, request)
    if (code !in 200..299) throw httpError(code, body, apiKey)
    return body
  }

  private suspend fun send(
    client: OkHttpClient,
    request: Request,
  ): Pair<Int, String> = client.newCall(request).awaitResponse().use { it.code to it.body.string() }

  private fun request(
    apiKey: String,
    url: String,
  ): Request.Builder {
    require(apiKey.all { it.code in 0x21..0x7e }) { "API key must be a single printable token without spaces" }
    return Request.Builder().url(url).header("x-goog-api-key", apiKey)
  }

  private fun httpError(
    code: Int,
    body: String,
    apiKey: String,
  ) = GeminiHttpException(
    code,
    "${AiProvider.GEMINI.displayName} returned HTTP $code: ${AiResponseParser.error(json, body, apiKey, 200)}",
  )

  private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
}
