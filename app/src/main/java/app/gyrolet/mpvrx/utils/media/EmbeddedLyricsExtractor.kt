/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.utils.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import app.gyrolet.mpvrx.data.lyrics.providers.TtmlLyrics
import app.gyrolet.mpvrx.data.lyrics.providers.lyricsFromSynced
import app.gyrolet.mpvrx.domain.lyrics.Lyrics
import app.gyrolet.mpvrx.domain.lyrics.LyricsSourceType
import app.gyrolet.mpvrx.domain.lyrics.LyricsTiming
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

object EmbeddedLyricsExtractor {
  private const val TAG = "EmbeddedLyricsExtractor"

  suspend fun extractEmbeddedLyrics(
    context: Context,
    mediaPath: String?,
  ): Lyrics? =
    withContext(Dispatchers.IO) {
      if (mediaPath.isNullOrBlank()) return@withContext null
      currentCoroutineContext().ensureActive()
      val sourceUri = Uri.parse(mediaPath)
      val scheme = sourceUri.scheme
      val isLocalSource =
        scheme.isNullOrBlank() ||
          scheme.equals("file", ignoreCase = true) ||
          scheme.equals("content", ignoreCase = true) ||
          scheme.equals("android.resource", ignoreCase = true)

      // 1. Try reading a local sidecar (.ttml/.dfxp/.xml/.lrc) next to the audio file first
      val localLyrics = if (isLocalSource) findLocalLyricsFile(mediaPath) else null
      if (localLyrics != null && localLyrics.isValid()) {
        Log.d(TAG, "Found local lyrics file for: $mediaPath")
        return@withContext localLyrics
      }

      // 2. Try MPV tag properties for embedded lyrics
      val mpvLyrics = findLyricsInMpvMetadata()
      if (mpvLyrics != null) {
        val parsed = parseLyricsText(mpvLyrics, LyricsSourceType.EMBEDDED)
        if (parsed != null) {
          Log.d(TAG, "Extracted embedded lyrics via MPV metadata tags")
          return@withContext parsed
        }
      }

      if (!isLocalSource) return@withContext null
      currentCoroutineContext().ensureActive()

      // 3. Fallback: Direct ID3v2 parser from media file / content stream
      val id3Lyrics = findLyricsDirectlyFromMedia(context, mediaPath)
      if (id3Lyrics != null) {
        val parsed = parseLyricsText(id3Lyrics, LyricsSourceType.EMBEDDED)
        if (parsed != null) {
          Log.d(TAG, "Extracted embedded lyrics via direct ID3 stream parser")
          return@withContext parsed
        }
      }

      // 4. Fallback to MediaMetadataRetriever (for supported platforms)
      currentCoroutineContext().ensureActive()
      runCatching {
        val retriever = MediaMetadataRetriever()
        val rawLyrics =
          try {
            when {
              scheme.isNullOrBlank() -> retriever.setDataSource(mediaPath)
              scheme.equals("file", ignoreCase = true) -> retriever.setDataSource(sourceUri.path)
              else -> retriever.setDataSource(context, sourceUri)
            }
            // Key 1000 represents METADATA_KEY_LYRICS in vendor MediaMetadataRetriever extensions
            retriever.extractMetadata(1000)
          } finally {
            retriever.release()
          }

        if (!rawLyrics.isNullOrBlank()) {
          val parsed = parseLyricsText(rawLyrics, LyricsSourceType.EMBEDDED)
          if (parsed != null) {
            Log.d(TAG, "Extracted embedded lyrics via MediaMetadataRetriever")
            return@withContext parsed
          }
        }
      }.onFailure {
        Log.d(TAG, "MediaMetadataRetriever lyrics extraction failed: ${it.message}")
      }

      null
    }

  private fun findLyricsInMpvMetadata(): String? {
    // 1. Dynamic scan through all MPV metadata entries
    val count = PlaybackSession.getPropertyInt("metadata/list/count") ?: 0
    for (i in 0 until count) {
      val key = PlaybackSession.getPropertyString("metadata/list/$i/key") ?: continue
      val keyLower = key.lowercase()
      if (
        keyLower.startsWith("lyrics") ||
        keyLower.contains("unsynced") ||
        keyLower.contains("synced") ||
        keyLower in setOf("uslt", "sylt", "ult", "©lyr", "clyr")
      ) {
        val value = PlaybackSession.getPropertyString("metadata/list/$i/value")?.takeIf { it.isNotBlank() }
        if (value != null) return value
      }
    }

    // 2. Direct lookup for common FFmpeg ID3/Vorbis/MP4 metadata tags
    val candidateKeys =
      listOf(
        "lyrics-eng",
        "lyrics-und",
        "lyrics-xxx",
        "lyrics-",
        "LYRICS",
        "lyrics",
        "Lyrics",
        "LYRICS_TEXT",
        "UNSYNCED LYRICS",
        "UNSYNCEDLYRICS",
        "unsyncedlyrics",
        "unsynced_lyrics",
        "SYNCED LYRICS",
        "SYNCEDLYRICS",
        "syncedlyrics",
        "synced_lyrics",
        "USLT",
        "SYLT",
        "ULT",
        "©lyr",
        "clyr",
        "TIT3",
      )
    return candidateKeys.firstNotNullOfOrNull { key ->
      PlaybackSession.getPropertyString("metadata/by-key/$key")?.takeIf { it.isNotBlank() }
    }
  }

  private fun findLyricsDirectlyFromMedia(
    context: Context,
    mediaPath: String,
  ): String? {
    return runCatching {
      val cleanPath =
        when {
          mediaPath.startsWith("file://") -> mediaPath.removePrefix("file://")
          mediaPath.startsWith("content://") -> null
          else -> mediaPath
        }
      val inputStream =
        if (cleanPath != null) {
          val file = File(cleanPath)
          if (!file.exists() || !file.canRead()) return null
          file.inputStream()
        } else {
          context.contentResolver.openInputStream(Uri.parse(mediaPath))
        }
      inputStream?.use { extractLyricsFromStream(it) }
    }.getOrNull()
  }

  private fun extractLyricsFromStream(inputStream: java.io.InputStream): String? {
    try {
      val header = ByteArray(10)
      if (inputStream.read(header) < 10) return null
      if (header[0] != 'I'.code.toByte() ||
        header[1] != 'D'.code.toByte() ||
        header[2] != '3'.code.toByte()
      ) {
        return null
      }

      val majorVersion = header[3].toInt() and 0xFF
      val tagFlags = header[5].toInt() and 0xFF
      val tagSize =
        ((header[6].toInt() and 0x7F) shl 21) or
          ((header[7].toInt() and 0x7F) shl 14) or
          ((header[8].toInt() and 0x7F) shl 7) or
          (header[9].toInt() and 0x7F)

      if (tagSize <= 0 || tagSize > 10 * 1024 * 1024) return null

      val tagData = ByteArray(tagSize)
      var bytesRead = 0
      while (bytesRead < tagSize) {
        val count = inputStream.read(tagData, bytesRead, tagSize - bytesRead)
        if (count == -1) break
        bytesRead += count
      }
      if (bytesRead < tagSize) return null

      var offset = 0
      // Check for extended header in ID3v2.3/2.4
      if ((tagFlags and 0x40) != 0) {
        if (majorVersion == 4 && offset + 4 <= tagSize) {
          val extSize =
            ((tagData[offset].toInt() and 0x7F) shl 21) or
              ((tagData[offset + 1].toInt() and 0x7F) shl 14) or
              ((tagData[offset + 2].toInt() and 0x7F) shl 7) or
              (tagData[offset + 3].toInt() and 0x7F)
          offset += extSize
        } else if (majorVersion == 3 && offset + 4 <= tagSize) {
          val extSize =
            ((tagData[offset].toInt() and 0xFF) shl 24) or
              ((tagData[offset + 1].toInt() and 0xFF) shl 16) or
              ((tagData[offset + 2].toInt() and 0xFF) shl 8) or
              (tagData[offset + 3].toInt() and 0xFF)
          offset += extSize + 4
        }
      }

      while (offset + 10 <= tagSize) {
        val frameId = String(tagData, offset, if (majorVersion == 2) 3 else 4, Charsets.ISO_8859_1)
        if (frameId.all { it == '\u0000' }) break

        val (headerLen, frameSize) =
          if (majorVersion == 2) {
            val size =
              ((tagData[offset + 3].toInt() and 0xFF) shl 16) or
                ((tagData[offset + 4].toInt() and 0xFF) shl 8) or
                (tagData[offset + 5].toInt() and 0xFF)
            Pair(6, size)
          } else if (majorVersion == 4) {
            val size =
              ((tagData[offset + 4].toInt() and 0x7F) shl 21) or
                ((tagData[offset + 5].toInt() and 0x7F) shl 14) or
                ((tagData[offset + 6].toInt() and 0x7F) shl 7) or
                (tagData[offset + 7].toInt() and 0x7F)
            Pair(10, size)
          } else {
            // ID3v2.3
            val size =
              ((tagData[offset + 4].toInt() and 0xFF) shl 24) or
                ((tagData[offset + 5].toInt() and 0xFF) shl 16) or
                ((tagData[offset + 6].toInt() and 0xFF) shl 8) or
                (tagData[offset + 7].toInt() and 0xFF)
            Pair(10, size)
          }

        val frameStart = offset + headerLen
        val frameEnd = frameStart + frameSize
        if (frameEnd > tagSize || frameSize <= 0) break

        if (frameId == "USLT" || frameId == "ULT") {
          val encodingByte = tagData[frameStart].toInt() and 0xFF
          val (charset, nullTermSize) =
            when (encodingByte) {
              1 -> Pair(Charsets.UTF_16, 2)
              2 -> Pair(Charsets.UTF_16BE, 2)
              3 -> Pair(Charsets.UTF_8, 1)
              else -> Pair(Charsets.ISO_8859_1, 1)
            }

          // Skip 1 byte encoding + 3 bytes language
          var contentOffset = frameStart + 4
          // Skip descriptor (null-terminated string)
          while (contentOffset < frameEnd) {
            if (nullTermSize == 2) {
              if (contentOffset + 1 < frameEnd &&
                tagData[contentOffset] == 0.toByte() &&
                tagData[contentOffset + 1] == 0.toByte()
              ) {
                contentOffset += 2
                break
              }
              contentOffset += 2
            } else {
              if (tagData[contentOffset] == 0.toByte()) {
                contentOffset += 1
                break
              }
              contentOffset += 1
            }
          }

          if (contentOffset < frameEnd) {
            val text = String(tagData, contentOffset, frameEnd - contentOffset, charset).trim().trim('\u0000')
            if (text.isNotBlank()) return text
          }
        }

        offset = frameEnd
      }
    } catch (e: Exception) {
      Log.d(TAG, "Error parsing ID3 tag: ${e.message}")
    }
    return null
  }

  /**
   * Reads lyrics text in whichever shape it arrives: TTML (word-timed spans, as downloaded
   * from Apple Music by other players) goes through the TTML parser the online providers
   * use, everything else through the LRC/plain reader. A TTML blob in an `USLT` tag used
   * to render as raw XML lines; now it renders as synced lyrics like any sidecar.
   */
  private fun parseLyricsText(
    content: String,
    sourceType: LyricsSourceType,
  ): Lyrics? {
    if (TtmlLyrics.looksLike(content)) {
      val lines = TtmlLyrics.parse(content) ?: return null
      val songwriters = TtmlLyrics.parseSongwriters(content).takeIf { it.isNotEmpty() }
      return lyricsFromSynced(lines, sourceType = sourceType, areFromRemote = false)
        ?.copy(songwriters = songwriters)
    }
    return LyricsUtils.parseLyrics(content, sourceType = sourceType).takeIf { it.isValid() }
  }

  /**
   * Finds a lyrics sidecar next to the audio file: `<name>.ttml` (word-synced, the format
   * other music players download), `.dfxp`/`.xml` TTML, or `<name>.lrc`, including
   * language-suffixed variants (`<name>.en.ttml`). When several sidecars exist the one
   * with the best timing grade wins, so a word-timed TTML beats a line-only LRC (#1129).
   */
  private fun findLocalLyricsFile(mediaPath: String): Lyrics? {
    return try {
      val cleanPath = mediaPath.removePrefix("file://")
      val audioFile = File(cleanPath)
      if (!audioFile.exists()) return null

      val parentDir = audioFile.parentFile ?: return null
      val nameWithoutExt = audioFile.nameWithoutExtension

      val candidates =
        parentDir
          .listFiles()
          .orEmpty()
          .filter { file ->
            file.isFile &&
              file.canRead() &&
              file.length() in 1..MAX_LOCAL_LYRICS_BYTES &&
              file.extension.lowercase() in LOCAL_LYRICS_EXTENSION_PRIORITY &&
              file.nameWithoutExtension.matchesLyricsBase(nameWithoutExt)
          }.sortedWith(
            compareBy<File>(
              { !it.nameWithoutExtension.equals(nameWithoutExt, ignoreCase = true) },
              { LOCAL_LYRICS_EXTENSION_PRIORITY.indexOf(it.extension.lowercase()) },
              { it.name.lowercase() },
            ),
          )
      if (candidates.isEmpty()) return null

      var best: Lyrics? = null
      var bestFile: File? = null
      for (file in candidates) {
        val content = file.readText()
        if (content.isBlank()) continue
        // A .ttml/.dfxp/.xml sidecar only counts as lyrics when it really holds TTML;
        // anything else in those containers is some other program's data file.
        if (file.extension.lowercase() != "lrc" && !TtmlLyrics.looksLike(content)) continue
        val parsed = parseLyricsText(content, LyricsSourceType.LOCAL) ?: continue
        if (best == null || parsed.timing() > best.timing()) {
          best = parsed
          bestFile = file
          // Candidates are priority-ordered; the first word-timed hit is the best available.
          if (parsed.timing() == LyricsTiming.WORD) break
        }
      }
      if (best != null) {
        Log.d(TAG, "Local lyrics sidecar ${bestFile?.name} for: $mediaPath")
      }
      best
    } catch (e: Exception) {
      Log.d(TAG, "Error checking local lyrics file: ${e.message}")
      null
    }
  }

  /**
   * Whether a sidecar's base name belongs to this media file: the exact base name, a
   * single-token language suffix (`Song.en`, `Song.en-US`), or a space-separated label
   * (`Song English`). A dotted suffix with more dots is not claimed, so `my.song.ttml`
   * is never taken for the lyrics of `my.mp3`.
   */
  private fun String.matchesLyricsBase(base: String): Boolean {
    if (equals(base, ignoreCase = true)) return true
    if (!startsWith(base, ignoreCase = true)) return false
    val suffix = substring(base.length)
    return when (suffix.firstOrNull()) {
      '.' -> suffix.substring(1).none { it == '.' }
      ' ' -> suffix.length > 1
      else -> false
    }
  }

  /** Sidecar extensions in preference order; TTML first because it carries word timings. */
  private val LOCAL_LYRICS_EXTENSION_PRIORITY = listOf("ttml", "dfxp", "xml", "lrc")

  private const val MAX_LOCAL_LYRICS_BYTES = 5L * 1024 * 1024
}
