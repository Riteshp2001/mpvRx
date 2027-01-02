// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

@Serializable
data class TimedWord(
  val startMs: Long,
  val endMs: Long,
  val text: String,
  val join: Boolean,
)

@Serializable
internal data class Dialogue(
  val startMs: Long,
  val endMs: Long,
  val text: String,
  val words: List<TimedWord> = emptyList(),
)

internal fun File.companionFile(extension: String) = File(parentFile, "$name.$extension")

// Checkpoint completed cues only. The decoder may still be buffering several seconds of speech.
internal class TranscriptJournal(
  private val output: File,
  durationMs: Long,
) {
  private val checkpoint = output.companionFile("partial")
  private val header = "v1 $durationMs"
  private val cues = mutableListOf<Dialogue>()
  private val pending = mutableListOf<TimedWord>()
  private var lastSave = 0L
  val resumeMs get() = cues.lastOrNull()?.endMs ?: 0L

  init {
    if (checkpoint.isFile) {
      runCatching {
        checkpoint.bufferedReader().use {
          if (it.readLine() == header) {
            val saved = Json.decodeFromString<List<Dialogue>>(it.readText())
            if (saved.all { cue -> cue.startMs >= 0 && cue.endMs in (cue.startMs + 1)..durationMs }) cues.addAll(saved)
          }
        }
      }.onFailure { cues.clear() }
    }
    if (cues.isEmpty()) {
      val live = output.companionFile("live")
      if (live.isFile) cues.addAll(LiveArchive(output, durationMs).prefix())
    }
    lastSave = resumeMs
  }

  fun restart() {
    cues.clear()
    pending.clear()
    lastSave = 0
    checkpoint.delete()
  }

  fun restore(result: TimedText) {
    for (cue in cues) result.append("${cue.startMs / 10}\t${cue.endMs / 10}\t${cue.text}", 0, cue.endMs / 10)
  }

  fun word(value: TimedWord) {
    pending.add(value)
  }

  fun cue(
    start: Long,
    end: Long,
    text: String,
    offset: Long,
  ) {
    cues.add(
      Dialogue(
        start * 10 + offset,
        end * 10 + offset,
        text,
        pending.map { it.copy(startMs = it.startMs + offset, endMs = it.endMs + offset) },
      ),
    )
    pending.clear()
    if (resumeMs - lastSave >= 60_000) {
      Tiny.store(checkpoint, "$header\n" + Json.encodeToString(cues))
      lastSave = resumeMs
    }
  }

  fun finish() {
    Tiny.store(output.companionFile("json"), Json.encodeToString(cues))
    checkpoint.delete()
    output.companionFile("live").delete()
  }
}

private val timing = Regex("""(\d+):(\d\d):(\d\d)[,.](\d{3})\s+-->\s+(\d+):(\d\d):(\d\d)[,.](\d{3})""")

internal fun parseDialogue(srt: String): List<Dialogue> =
  srt
    .replace("\r", "")
    .split(Regex("\n[ \t]*\n"))
    .mapNotNull { block ->
      val match = timing.find(block) ?: return@mapNotNull null
      val values = match.groupValues.drop(1).map { it.toLongOrNull() ?: return@mapNotNull null }

      fun ms(i: Int) = ((values[i] * 60 + values[i + 1]) * 60 + values[i + 2]) * 1000 + values[i + 3]
      val text = block.substring(match.range.last + 1).trim()
      if (text.isBlank() || ms(4) <= ms(0)) null else Dialogue(ms(0), ms(4), text)
    }.sortedBy { it.startMs }

internal fun File.dialogues(): List<Dialogue> {
  val json = companionFile("json")
  if (json.isFile && json.lastModified() >= lastModified()) {
    runCatching { Json.decodeFromString<List<Dialogue>>(json.readText()) }.getOrNull()?.let { return it }
  }
  return parseDialogue(readText())
}

internal fun stamp(ms: Long) =
  String.format(
    Locale.ROOT,
    "%02d:%02d:%02d.%03d",
    ms / 3600000,
    ms / 60000 % 60,
    ms / 1000 % 60,
    ms % 1000,
  )

internal fun List<Dialogue>.export(format: String): String =
  when (format) {
    "srt" ->
      mapIndexed { i, cue ->
        "${i + 1}\n${stamp(cue.startMs).replace('.', ',')} --> ${stamp(cue.endMs).replace('.', ',')}\n${cue.text}"
      }.joinToString("\n\n", postfix = "\n")
    "json" -> Json.encodeToString(this)
    "txt" -> joinToString("\n") { it.text }
    "csv" ->
      "start_ms,end_ms,text\r\n" +
        joinToString("\r\n") {
          val safe = if (it.text.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'" + it.text else it.text
          "${it.startMs},${it.endMs},\"${safe.replace("\"", "\"\"")}\""
        }
    "vtt" -> "WEBVTT\n\n" + joinToString("\n\n") { "${stamp(it.startMs)} --> ${stamp(it.endMs)}\n${it.text}" }
    "lrc" ->
      joinToString("\n") {
        fun tag(ms: Long) = String.format(Locale.ROOT, "%02d:%02d.%02d", ms / 60000, ms / 1000 % 60, ms / 10 % 100)
        "[${tag(it.startMs)}]" +
          if (it.words.isEmpty()) {
            it.text
          } else {
            it.words.joinToString("") { w ->
              "<${tag(w.startMs)}>" + (if (w.join || w.startMs == it.startMs) "" else " ") + w.text
            }
          }
      }
    "ass" ->
      buildString {
        appendLine("[Script Info]\nScriptType: v4.00+\nPlayResX: 1280\nPlayResY: 720\n[V4+ Styles]")
        appendLine(
          "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding",
        )
        appendLine(
          "Style: Default,Arial,42,&H0000FFFF,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,0,2,20,20,40,1",
        )
        appendLine("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")

        fun clean(s: String) =
          s
            .replace("{", "(")
            .replace("}", ")")
            .replace("\\", "＼")
            .replace("\n", "\\N")
        for (cue in this@export) {
          fun time(ms: Long) = stamp(ms).dropLast(1).removePrefix("0")
          append("Dialogue: 0,${time(cue.startMs)},${time(cue.endMs)},Default,,0,0,0,,")
          if (cue.words.isEmpty()) append(clean(cue.text))
          cue.words.forEachIndexed { i, word ->
            val next = cue.words.getOrNull(i + 1)?.startMs ?: cue.endMs
            if (i > 0 && !word.join) append(' ')
            append("{\\kf${((next - word.startMs) / 10).coerceAtLeast(1)}}${clean(word.text)}")
          }
          appendLine()
        }
      }
    else -> error("Unknown transcript format")
  }

// Only unique sentences vote, and a majority must agree within half a second.
internal fun estimateDelay(
  reference: List<Dialogue>,
  subtitles: List<Dialogue>,
): Long? {
  fun index(rows: List<Dialogue>) =
    rows
      .groupBy { it.text.lowercase().filter(Char::isLetterOrDigit) }
      .filter { it.key.length >= 6 && it.value.size == 1 }
      .mapValues { it.value.first().startMs }
  val original = index(reference)
  val offsets = index(subtitles).mapNotNull { (k, t) -> original[k]?.minus(t) }.sorted()
  if (offsets.size < 3) return null
  val median = offsets[offsets.size / 2]
  return median.takeIf { offsets.count { kotlin.math.abs(it - median) <= 500 } > offsets.size / 2 }
}
