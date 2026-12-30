// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.utils.media

import java.io.File
import java.util.Locale

/**
 * Naming rules for subtitles saved beside the media file they belong to.
 */
object SidecarSubtitleNaming {
  private val ILLEGAL_FILE_CHARS = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
  private val OMITTED_LANGUAGE_TOKENS =
    setOf("und", "unknown", "subtitle", "subtitles")

  /** Sanitized stem of the media file at [mediaPath], without its extension. */
  fun baseName(mediaPath: String): String =
    File(mediaPath)
      .nameWithoutExtension
      .replace(ILLEGAL_FILE_CHARS, "_")
      .trim(' ', '.')
      .ifBlank { "subtitle" }

  /**
   * File name for a subtitle saved next to [mediaPath]: `<media-stem>.<language>.<extension>`.
   * The language part is omitted when it is missing or not meaningful.
   */
  fun fileName(
    mediaPath: String,
    language: String?,
    extension: String,
  ): String {
    val ext = extension.removePrefix(".").lowercase(Locale.ROOT).ifBlank { "srt" }
    val lang =
      language
        ?.replace(ILLEGAL_FILE_CHARS, "_")
        ?.trim(' ', '.')
        ?.takeIf { it.isNotBlank() && it.lowercase(Locale.ROOT) !in OMITTED_LANGUAGE_TOKENS }
    return if (lang == null) "${baseName(mediaPath)}.$ext" else "${baseName(mediaPath)}.$lang.$ext"
  }

  /**
   * First name that is free in [directory], starting from [desired]; collisions get a ` (n)`
   * suffix before the extension.
   */
  fun uniqueFileName(
    directory: File,
    desired: String,
  ): String {
    var candidate = desired
    var index = 2
    while (File(directory, candidate).exists()) {
      val dot = desired.lastIndexOf('.')
      candidate =
        if (dot <= 0) {
          "$desired ($index)"
        } else {
          "${desired.substring(0, dot)} ($index)${desired.substring(dot)}"
        }
      index++
    }
    return candidate
  }
}
