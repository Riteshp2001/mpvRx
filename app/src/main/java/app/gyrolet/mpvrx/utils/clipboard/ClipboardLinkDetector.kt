/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.clipboard

import java.net.URI
import java.security.MessageDigest

/**
 * Decides whether a clipboard payload is a single link the player can open directly, so the launch
 * prompt never offers to play a paragraph, a torrent magnet (which needs the file picker) or a
 * non-stream URI.
 */
object ClipboardLinkDetector {
  private val DIRECT_STREAM_SCHEMES =
    setOf(
      "http",
      "https",
      "rtsp",
      "rtsps",
      "rtmp",
      "rtmps",
      "udp",
      "tcp",
      "smb",
      "ftp",
      "ftps",
      "sftp",
      "mms",
      "mmsh",
      "mmst",
    )

  private const val MAX_URL_LENGTH = 4_096

  fun detect(rawText: String?): String? {
    val candidate = rawText?.trim().orEmpty()
    if (candidate.isEmpty() || candidate.length > MAX_URL_LENGTH) return null
    // A pasted sentence or list is not a link; only a single whitespace-free token qualifies.
    if (candidate.any { it.isWhitespace() }) return null

    val scheme = candidate.substringBefore(':', missingDelimiterValue = "").lowercase()
    if (scheme !in DIRECT_STREAM_SCHEMES) return null

    val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
    if (uri.host.isNullOrBlank()) return null

    return candidate
  }

  /** The offer shows the origin, not credentials or tokens in URL paths, queries or fragments. */
  fun displayOrigin(url: String): String {
    val uri = runCatching { URI(url) }.getOrNull() ?: return ""
    val host = uri.host ?: return ""
    val port = if (uri.port >= 0) ":${uri.port}" else ""
    return "${uri.scheme}://$host$port"
  }

  // Survives navigation/recomposition in the current process only. Never save a URL (or its
  // fingerprint) to preferences, saved instance state, history, a backup or a paired device.
  internal val promptSession = PromptSession()

  internal class PromptSession {
    private var lastFingerprint: ByteArray? = null

    fun offer(
      enabled: Boolean,
      readClipboard: () -> String?,
    ): String? {
      if (!enabled) return null // Do not touch the clipboard without opt-in.
      val candidate = detect(readClipboard()) ?: return null
      val fingerprint = MessageDigest.getInstance("SHA-256").digest(candidate.toByteArray(Charsets.UTF_8))
      if (lastFingerprint?.contentEquals(fingerprint) == true) return null
      lastFingerprint = fingerprint
      return candidate
    }
  }
}
