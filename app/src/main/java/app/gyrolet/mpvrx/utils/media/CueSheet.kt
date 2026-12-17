/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.media

import app.gyrolet.mpvrx.domain.network.NetworkPath
import app.gyrolet.mpvrx.repository.NetworkRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

object CueSheet {
  private const val MAX_BYTES = 1024L * 1024
  private const val MAX_SHEETS_TO_READ = 32
  private const val FRAMES_PER_SECOND = 75.0
  private val fileLine =
    Regex("""^\s*FILE\s+(?:"([^"]+)"|(\S+))""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

  private val trackLine = Regex("""^TRACK\s+(\d+)\b.*""", RegexOption.IGNORE_CASE)
  private val titleLine = Regex("""^TITLE\s+(.+)$""", RegexOption.IGNORE_CASE)
  private val startLine = Regex("""^INDEX\s+0?1\s+(\d+):(\d+):(\d+)""", RegexOption.IGNORE_CASE)

  data class Track(
    val title: String,
    val startSeconds: Double,
  )

  fun forAudioFile(audioPath: String): File? {
    if (!audioPath.startsWith('/')) return null
    val audio = File(audioPath)
    return audio.parentFile
      ?.listFiles { file -> file.extension.equals("cue", ignoreCase = true) && file.length() in 1..MAX_BYTES }
      ?.sortedBy(File::getName)
      // Bound the scan: this runs on every local load, and a folder can hold many sheets.
      ?.take(MAX_SHEETS_TO_READ)
      ?.firstOrNull { cue ->
        runCatching { referencedFile(cue.readText()) }
          .getOrNull()
          ?.equals(audio.name, ignoreCase = true) == true
      }
  }

  suspend fun tracksForNetworkFile(
    repository: NetworkRepository,
    connectionId: Long,
    audioPath: String,
  ): List<Track> {
    val segments = NetworkPath.from(audioPath).segments
    val audioName = segments.lastOrNull() ?: return emptyList()
    val client = repository.createClient(connectionId).getOrThrow()
    try {
      client.connect().getOrThrow()
      val sheets =
        client
          .listFiles(segments.dropLast(1).joinToString("/"))
          .getOrThrow()
          .filter { !it.isDirectory && it.name.endsWith(".cue", ignoreCase = true) && it.size <= MAX_BYTES }
          .sortedByDescending { it.name.substringBeforeLast('.') == audioName.substringBeforeLast('.') }
          .take(MAX_SHEETS_TO_READ)
      for (sheet in sheets) {
        // Read with a hard cap instead of trusting the server-reported size above.
        val bytes =
          client.getFileStream(sheet.path).getOrThrow().use { input ->
            val buffer = ByteArray(8 * 1024)
            val out = java.io.ByteArrayOutputStream()
            var total = 0L
            while (true) {
              val read = input.read(buffer)
              if (read < 0) break
              total += read
              if (total > MAX_BYTES) return@use null
              out.write(buffer, 0, read)
            }
            out.toByteArray()
          } ?: continue
        val text = bytes.decodeToString()
        if (referencedFile(text)?.equals(audioName, ignoreCase = true) == true) return parseTracks(text)
      }
      return emptyList()
    } finally {
      withContext(NonCancellable) { client.disconnect() }
    }
  }

  internal fun parseTracks(sheet: String): List<Track> {
    val tracks = mutableListOf<Track>()
    var number: String? = null
    var title: String? = null
    sheet.removePrefix("\uFEFF").lineSequence().map(String::trim).forEach { line ->
      trackLine.find(line)?.let { match ->
        number = match.groupValues[1]
        title = null
      }
      if (number == null) return@forEach
      titleLine.find(line)?.let { match -> title = match.groupValues[1].trim().removeSurrounding("\"") }
      startLine.find(line)?.let { match ->
        val (minutes, seconds, frames) = match.destructured
        tracks +=
          Track(title ?: "Track $number", minutes.toInt() * 60 + seconds.toInt() + frames.toInt() / FRAMES_PER_SECOND)
      }
    }
    return tracks
  }

  internal fun referencedFile(sheet: String): String? =
    fileLine
      .findAll(sheet.removePrefix("\uFEFF"))
      .map { match -> match.groupValues[1].ifEmpty { match.groupValues[2] } }
      .toList()
      .singleOrNull()
}
