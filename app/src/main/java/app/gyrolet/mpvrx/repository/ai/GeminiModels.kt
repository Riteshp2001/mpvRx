/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Pure model-selection and response rules for the Gemini API, kept free of Android types. */
internal object GeminiModels {
  const val AUTO = "auto"
  const val MAX_AUTO_ATTEMPTS = 3

  /** Paid-only models, best first. */
  val PAID_PRIORITY = listOf("gemini-4-carbon", "gemini-3.1-pro-preview")

  /** Models with a free tier, best first. */
  val FREE_PRIORITY =
    listOf(
      "gemini-3.8-flash",
      "gemini-3.6-flash",
      "gemini-3.5-flash-lite",
      "gemini-3.1-flash-lite",
      "gemini-flash-latest",
    )

  val SPEECH_MODELS = listOf("gemini-transcribe-1", "gemini-3.5-transcribe")

  enum class Tier { FREE, PAID, UNKNOWN }

  private val NON_TEXT_MARKERS =
    listOf(
      "image",
      "tts",
      "transcribe",
      "embed",
      "live",
      "audio",
      "omni",
      "veo",
      "robotics",
      "computer-use",
      "decision",
    )

  fun isTextModel(id: String): Boolean = NON_TEXT_MARKERS.none { it in id }

  fun hasFreeTier(id: String): Boolean = "flash" in id || id.startsWith("gemma")

  /** Models to try in Auto mode, in order. [available] may be empty when listing failed. */
  fun autoCandidates(
    available: Set<String>,
    tier: Tier,
  ): List<String> {
    fun pick(
      priority: List<String>,
      fallback: (String) -> Boolean,
    ): List<String> =
      if (available.isEmpty()) {
        priority
      } else {
        priority.filter { it in available }.ifEmpty {
          available.filter { isTextModel(it) && fallback(it) }.sortedDescending()
        }
      }

    val free = pick(FREE_PRIORITY) { "flash" in it }
    val paid = if (tier == Tier.PAID) pick(PAID_PRIORITY) { "-pro" in it }.take(1) else emptyList()
    return (paid + free).distinct().take(MAX_AUTO_ATTEMPTS)
  }

  /**
   * The API has no "which plan is this key on" endpoint, so the tier is read from the result of
   * a one-token request to a paid-only model. Null means the result proves nothing.
   */
  fun tierFromProbe(
    code: Int,
    body: String,
  ): Tier? {
    val text = body.lowercase()
    val freeQuota = "free_tier" in text || "freetier" in text || Regex("limit: 0\\b").containsMatchIn(text)
    return when {
      code in 200..299 -> Tier.PAID
      code == 429 && freeQuota -> Tier.FREE
      (code == 400 || code == 403) && ("billing" in text || "free tier" in text) -> Tier.FREE
      else -> null
    }
  }

  /** Errors where a different model has a chance of succeeding. */
  fun isFallbackStatus(code: Int): Boolean = code in setOf(403, 404, 429, 500, 503)
}

/** Turns a generateContent transcription response into subtitle-sized segments. */
internal object GeminiTranscriptParser {
  private const val MAX_CUE_CHARS = 84
  private const val MAX_CUE_MS = 6_000L
  private const val MAX_GAP_MS = 700L

  private data class Word(
    val text: String,
    val startMs: Long,
    val endMs: Long,
  )

  fun parse(root: JsonObject): SpeechTranscript {
    val candidates = root["candidates"] as? JsonArray
    if (candidates.isNullOrEmpty()) {
      val blocked = (root["promptFeedback"] as? JsonObject)?.string("blockReason")
      check(blocked == null) { "Gemini blocked the audio: $blocked" }
      return SpeechTranscript("")
    }

    val parts =
      (((candidates.first() as? JsonObject)?.get("content") as? JsonObject)?.get("parts") as? JsonArray)
        .orEmpty()
        .filterIsInstance<JsonObject>()
    val words =
      parts.flatMap { part ->
        ((part["audioTranscription"] as? JsonObject)?.get("words") as? JsonArray)
          .orEmpty()
          .filterIsInstance<JsonObject>()
          .mapNotNull { word ->
            val text = word.string("word")?.trim().orEmpty()
            if (text.isEmpty()) return@mapNotNull null
            // Zero offsets are omitted from the JSON.
            val start = offsetMs(word.string("startOffset")) ?: 0L
            Word(text, start, offsetMs(word.string("endOffset")) ?: start)
          }
      }
    val segments = group(words)
    val text =
      parts
        .mapNotNull { it.string("text") }
        .joinToString(" ")
        .trim()
        .ifEmpty { segments.joinToString(" ") { it.text } }
    return SpeechTranscript(text, segments)
  }

  fun offsetMs(value: String?): Long? = value?.removeSuffix("s")?.toDoubleOrNull()?.let { (it * 1000).toLong() }

  private fun group(words: List<Word>): List<SpeechSegment> {
    val segments = mutableListOf<SpeechSegment>()
    val line = StringBuilder()
    var startMs = 0L
    var endMs = 0L

    fun flush() {
      if (line.isEmpty()) return
      segments += SpeechSegment(startMs, maxOf(endMs, startMs + 1), line.toString())
      line.clear()
    }

    words.forEach { word ->
      if (line.isNotEmpty() &&
        (
          word.startMs - endMs > MAX_GAP_MS ||
            word.endMs - startMs > MAX_CUE_MS ||
            line.length + word.text.length + 1 > MAX_CUE_CHARS
        )
      ) {
        flush()
      }
      if (line.isEmpty()) {
        startMs = word.startMs
      } else if (!(isUnspaced(line.last()) && isUnspaced(word.text.first()))) {
        line.append(' ')
      }
      line.append(word.text)
      endMs = word.endMs
      if (word.text.last() in ".?!。？！") flush()
    }
    flush()
    return segments
  }

  /** Japanese and Chinese are written without spaces between words. */
  private fun isUnspaced(char: Char): Boolean =
    char in '\u3000'..'\u30ff' || char in '\u3400'..'\u9fff' || char in '\uff00'..'\uff65'

  private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
}
