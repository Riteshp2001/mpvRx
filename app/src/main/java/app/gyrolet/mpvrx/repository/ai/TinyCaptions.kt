// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToLong

/** TinyASR emits one JSON array per completed piece. Times are relative to the input stream. */
internal fun parseTinyCaptions(
  pieces: String,
  onWord: ((TimedWord) -> Unit)? = null,
  send: (Long, Long, String) -> Unit,
) {
  val caption = StringBuilder()
  var start = 0L
  var end = 0L

  fun emit() {
    if (caption.isEmpty()) return
    send(start, maxOf(start + 1, end), caption.toString())
    caption.clear()
  }
  for (line in pieces.lineSequence().filter(String::isNotBlank)) {
    for (element in Json.parseToJsonElement(line).jsonArray) {
      val word = element.jsonObject
      val token =
        word
          .getValue("text")
          .jsonPrimitive.content
          .trim()
      if (token.isEmpty()) {
        emit()
        continue
      }
      val time = (word.getValue("start").jsonPrimitive.double * 100).roundToLong().coerceAtLeast(0)
      val join = word["join"]?.jsonPrimitive?.booleanOrNull == true
      if (time - end > 65 || time - start >= 450 || caption.length + token.length > 64) emit()
      if (caption.isEmpty()) {
        start = time
      } else if (!join) {
        caption.append(' ')
      }
      caption.append(token)
      end = (word.getValue("end").jsonPrimitive.double * 100).roundToLong()
      onWord?.invoke(TimedWord(time * 10, maxOf(time + 1, end) * 10, token, join))
    }
    emit()
  }
}

@Serializable
data class SpeechSegment(
  val startMs: Long,
  val endMs: Long,
  val text: String,
  internal val words: List<TimedWord> = emptyList(),
)

@Serializable
data class SpeechTranscript(
  val text: String,
  val segments: List<SpeechSegment> = emptyList(),
)
