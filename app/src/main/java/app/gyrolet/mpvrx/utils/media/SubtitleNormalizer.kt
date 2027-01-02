/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.utils.media

import android.content.Context
import android.net.Uri
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Repairs subtitle files that mpv rejects because FFmpeg fails to recognize them.
 *
 * The SubRip prober only accepts a file whose first non-empty line is a cue index followed by a
 * timestamp line. SRT files that start directly with a timestamp (a cue without an index) are
 * not detected at all, so `sub-add` fails even though the file is otherwise valid. Rewriting
 * every cue with a sequential index makes the file recognizable without touching its text.
 */
object SubtitleNormalizer {
  private const val TAG = "SubtitleNormalizer"
  private const val CACHE_DIR = "normalized_subtitles"
  private const val MAX_INPUT_BYTES = 8 * 1024 * 1024
  private const val CACHE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

  private val timestampLine =
    Regex("""^\s*\d{1,3}:\d{2}:\d{2}[,.]\d{1,3}\s*-->\s*\d{1,3}:\d{2}:\d{2}[,.]\d{1,3}""")
  private val indexLine = Regex("""^\s*\d+\s*$""")

  /**
   * Returns [content] with every cue numbered sequentially, or null when it is not cue-based
   * subtitle text, already well formed, or not safely decodable.
   */
  fun normalize(content: String): String? {
    if (content.startsWith("WEBVTT")) return null
    val hadBom = content.startsWith('\uFEFF')
    val body = if (hadBom) content.substring(1) else content
    val eol = if (body.contains("\r\n")) "\r\n" else "\n"
    val lines = body.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    if (lines.none { timestampLine.containsMatchIn(it) }) return null

    val out = ArrayList<String>(lines.size + 16)
    var cue = 0
    var lastNonBlank = -1
    var changed = hadBom
    for (line in lines) {
      if (!timestampLine.containsMatchIn(line)) {
        out.add(line)
        if (line.isNotBlank()) lastNonBlank = out.size - 1
        continue
      }
      cue++
      // Only a line that starts its block can be the cue index; a trailing "42" inside the
      // previous cue's text must stay text.
      val blockStart = lastNonBlank <= 0 || out[lastNonBlank - 1].isBlank()
      if (lastNonBlank >= 0 && blockStart && indexLine.matches(out[lastNonBlank])) {
        if (out[lastNonBlank].trim() != cue.toString()) {
          out[lastNonBlank] = cue.toString()
          changed = true
        }
      } else {
        out.add(cue.toString())
        changed = true
      }
      out.add(line)
      lastNonBlank = out.size - 1
    }
    return if (changed) out.joinToString(eol) else null
  }

  /**
   * Reads [uri], repairs its cue numbering when needed, and returns the cached copy. Null when
   * the file does not need (or cannot safely receive) a repair.
   */
  suspend fun normalizeToCache(
    context: Context,
    uri: Uri,
  ): File? =
    withContext(Dispatchers.IO) {
      normalizeToCache(context, uri.toString()) {
        when (uri.scheme) {
          "content" -> context.contentResolver.openInputStream(uri)
          "file" -> uri.path?.let(::FileInputStream)
          else -> null
        }
      }
    }

  /** [normalizeToCache] for a local subtitle file. */
  suspend fun normalizeToCache(
    context: Context,
    source: File,
  ): File? =
    withContext(Dispatchers.IO) {
      normalizeToCache(context, source.absolutePath) { FileInputStream(source) }
    }

  private fun normalizeToCache(
    context: Context,
    sourceKey: String,
    open: () -> InputStream?,
  ): File? {
    val text = runCatching { open()?.use(::readBounded) }.getOrNull()?.let(::decodeUtf8) ?: return null
    val normalized = normalize(text) ?: return null
    val directory = File(context.cacheDir, CACHE_DIR)
    if (!directory.isDirectory && !directory.mkdirs()) return null
    val bytes = normalized.toByteArray(StandardCharsets.UTF_8)
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val name = digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }.take(32) + ".srt"
    val file = File(directory, name)
    if (file.isFile) return file
    return runCatching {
      file.writeBytes(bytes)
      deleteStale(directory)
      Log.d(TAG, "Normalized subtitle from $sourceKey -> $name")
      file
    }.getOrNull()
  }

  private fun readBounded(input: InputStream): ByteArray? {
    val buffer = ByteArrayOutputStream()
    val chunk = ByteArray(64 * 1024)
    while (true) {
      val read = input.read(chunk)
      if (read < 0) break
      if (buffer.size() + read > MAX_INPUT_BYTES) return null
      buffer.write(chunk, 0, read)
    }
    return buffer.toByteArray()
  }

  private fun decodeUtf8(bytes: ByteArray): String? =
    runCatching {
      StandardCharsets.UTF_8
        .newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
    }.getOrNull()

  private fun deleteStale(directory: File) {
    val cutoff = System.currentTimeMillis() - CACHE_MAX_AGE_MS
    directory.listFiles()?.forEach { file -> if (file.lastModified() < cutoff) file.delete() }
  }
}
