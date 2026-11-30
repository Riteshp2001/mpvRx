/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.media

import android.net.Uri

object SharedUrlExtractor {
  private val webUrlPattern = Regex("""(?i)\bhttps?://[^\s<>\"'‘’“”]+""")

  /** Hosts accepted by the sideload extractor-site VIEW filters. */
  private val EXTRACTOR_HOSTS =
    setOf(
      "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "studio.youtube.com", "youtu.be",
      "vimeo.com", "www.vimeo.com", "twitch.tv", "www.twitch.tv", "m.twitch.tv", "clips.twitch.tv",
      "odysee.com", "www.odysee.com", "bilibili.com", "www.bilibili.com", "m.bilibili.com", "b23.tv",
    )

  /**
   * The SEND text/plain filter on the sideload alias has no host policy of its own. Apply the
   * same host restriction the VIEW filters enforce before a URL can reach yt-dlp.
   */
  fun isAllowedExtractorUrl(url: String): Boolean {
    val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    if (!parsed.scheme.equals("http", ignoreCase = true) &&
      !parsed.scheme.equals("https", ignoreCase = true)
    ) {
      return false
    }
    val host = parsed.host?.lowercase() ?: return false
    return host in EXTRACTOR_HOSTS || host.endsWith(".bilibili.com")
  }
  private val simpleTrailingPunctuation =
    charArrayOf('.', ',', ';', ':', '!', '?', '…', '。', '，', '；', '：', '！', '？', '、')

  fun normalizeInput(text: String): String = firstWebUrl(text) ?: text.trim()

  fun firstWebUrl(text: String): String? =
    webUrlPattern
      .findAll(text)
      .map { match -> trimSharePunctuation(match.value) }
      .firstOrNull { url -> url.length > "https://".length }

  private fun trimSharePunctuation(rawUrl: String): String {
    var url = rawUrl.trimEnd(*simpleTrailingPunctuation)
    url = trimUnmatchedClosingDelimiter(url, '(', ')')
    url = trimUnmatchedClosingDelimiter(url, '[', ']')
    return trimUnmatchedClosingDelimiter(url, '{', '}')
  }

  private fun trimUnmatchedClosingDelimiter(
    value: String,
    opening: Char,
    closing: Char,
  ): String {
    var result = value
    while (result.endsWith(closing) && result.count { it == closing } > result.count { it == opening }) {
      result = result.dropLast(1)
    }
    return result
  }
}
