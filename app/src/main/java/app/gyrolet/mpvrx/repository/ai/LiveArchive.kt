// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Append-only cache. Only a continuous run from zero is eligible for full-file resume. */
internal class LiveArchive(
  private val output: File,
  private val duration: Long,
) {
  private val file = output.companionFile("live")
  private val header = "v1 $duration"
  private val windows = sortedMapOf<Long, SpeechTranscript>()
  private var initialized = false

  init {
    if (file.isFile) {
      file.bufferedReader().use { reader ->
        if (reader.readLine() == header) {
          initialized = true
          reader.forEachLine { line ->
            val start = line.substringBefore('\t').toLongOrNull()
            if (start != null && start in 0 until duration) {
              val speech =
                runCatching {
                  Json.decodeFromString<SpeechTranscript>(
                    line.substringAfter('\t'),
                  )
                }.getOrNull()
              if (speech != null) windows[start] = speech
            }
          }
        }
      }
    }
  }

  fun get(start: Long) = windows[start]

  fun put(
    start: Long,
    speech: SpeechTranscript,
  ) {
    if (!initialized) {
      Tiny.store(file, header + "\n")
      initialized = true
    }
    file.appendText("\n$start\t" + Json.encodeToString(speech) + "\n")
    windows[start] = speech
    if (!output.exists() && windows.lastKey() + 5000 >= duration && contiguousEnd() >= duration) {
      val rows = prefix()
      if (rows.isNotEmpty()) {
        val text = TimedText(false)
        for (row in rows) text.append("${row.startMs / 10}\t${row.endMs / 10}\t${row.text}", 0, duration / 10)
        Tiny.store(output, text.toString())
        Tiny.store(output.companionFile("json"), Json.encodeToString(rows))
      }
    }
  }

  private fun contiguousEnd(): Long {
    var start = 0L
    while (windows.containsKey(start)) start += 4000
    return if (start == 0L) 0L else start + 1000
  }

  fun prefix(): List<Dialogue> {
    val limit = contiguousEnd()
    val rows = mutableListOf<Dialogue>()
    for ((offset, speech) in windows) {
      if (offset >= limit - 1000) break
      for (segment in speech.segments) {
        val start = offset + segment.startMs
        val end = minOf(duration, offset + segment.endMs)
        if (end <= start) continue
        val last = rows.lastOrNull()
        if (last != null && start < last.endMs) {
          if (last.text.equals(segment.text, true) || start <= last.startMs) continue
          rows[rows.lastIndex] =
            last.copy(
              endMs = start,
              words =
                last.words
                  .filter { it.startMs < start }
                  .map { it.copy(endMs = minOf(start, it.endMs)) },
            )
        }
        rows.add(
          Dialogue(
            start,
            end,
            segment.text,
            segment.words.map {
              it.copy(startMs = it.startMs + offset, endMs = it.endMs + offset)
            },
          ),
        )
      }
    }
    return rows
  }
}
