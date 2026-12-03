// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Structured values consumed by playback observers and metadata renderers. */
data class PlaybackNode(private val value: JsonElement) {
  operator fun get(name: String): PlaybackNode? = (value as? JsonObject)?.get(name)?.let(::PlaybackNode)

  fun asMap(): Map<String, PlaybackNode>? = (value as? JsonObject)?.mapValues { PlaybackNode(it.value) }

  fun asArray(): List<PlaybackNode>? = (value as? JsonArray)?.map(::PlaybackNode)

  fun asString(): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

  fun asInt(): Long? = (value as? JsonPrimitive)?.longOrNull

  fun asDouble(): Double? = (value as? JsonPrimitive)?.doubleOrNull

  fun asBoolean(): Boolean? = (value as? JsonPrimitive)?.booleanOrNull

  fun toJson(): String = value.toString()

  companion object {
    val None = PlaybackNode(JsonNull)

    internal fun fields(vararg values: Pair<String, Any?>): PlaybackNode = from(values.toMap())

    internal fun from(value: Any?): PlaybackNode = PlaybackNode(asJson(value))

    private fun asJson(value: Any?): JsonElement =
      when (value) {
        null -> JsonNull
        is PlaybackNode -> value.value
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        is Iterable<*> -> JsonArray(value.map(::asJson))
        is Map<*, *> -> JsonObject(value.entries.associate { (key, entry) -> (key as String) to asJson(entry) })
        else -> error("Unsupported playback metadata type: ${value.javaClass.simpleName}")
      }
  }
}
