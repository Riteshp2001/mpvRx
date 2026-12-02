/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.net.Uri
import app.gyrolet.mpvrx.domain.network.NetworkPlaybackUri
import app.gyrolet.mpvrx.domain.network.XtreamPlaybackUri
import app.gyrolet.mpvrx.ui.player.PlayerActivity.Companion.TAG
import app.gyrolet.mpvrx.utils.logging.Log
import `is`.xyz.mpv.MPVNode
import `is`.xyz.mpv.Utils
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** Use the opened document, not provider-controlled metadata, to resolve a local path. */
internal fun Uri.openContentFd(
  context: Context,
  allowFdFallback: Boolean = true,
): String? =
  try {
    context.contentResolver.openFileDescriptor(this, "r")?.use { descriptor ->
      Utils.findRealPath(descriptor.fd)?.takeIf { File(it).canRead() }
        ?: if (allowFdFallback) "fd://${descriptor.detachFd()}" else null
    }
  } catch (_: SecurityException) {
    Log.d(TAG, "Permission to read the content URI was denied")
    null
  } catch (e: IOException) {
    Log.d(TAG, "Could not read the content URI (${e.javaClass.simpleName})")
    null
  }

/** Resolves identity only; unlike [openContentFd], this never detaches a file descriptor. */
internal fun Uri.resolveLocalPath(context: Context): String? =
  when (scheme?.lowercase()) {
    "file" -> path
    "content" -> openContentFd(context, allowFdFallback = false)
    else -> null
  }

/**
 * Resolves any URI to a format MPV can play.
 *
 * Returns null if URI scheme is null or unsupported.
 */
internal fun Uri.resolveUri(
  context: Context,
  allowFdFallback: Boolean = true,
): String? {
  if (scheme == null) {
    Log.e(TAG, "URI has null scheme: $this")
    return null
  }

  return when (scheme) {
    "file" -> path
    "content" ->
      openContentFd(context, allowFdFallback = allowFdFallback)
        ?: if (allowFdFallback) null else toString()
    "data" -> "data://$schemeSpecificPart"
    "archive", "magnet", "torrent" -> toString()
    NetworkPlaybackUri.SCHEME, XtreamPlaybackUri.SCHEME -> toString()
    in Utils.PROTOCOLS -> toString()
    else -> {
      Log.e(TAG, "Unsupported URI scheme: $scheme")
      null
    }
  }
}

/**
 * Sanitizes JSON strings from MPV by fixing invalid escape sequences.
 *
 * MPV's C library may generate JSON with unescaped backslashes (e.g., in file paths
 * like "Signs\Songs"). This function fixes invalid escape sequences by properly
 * escaping backslashes that aren't part of valid JSON escape sequences.
 *
 * Valid JSON escape sequences: \" \\ \/ \b \f \n \r \t \uXXXX
 */
fun sanitizeJsonString(jsonString: String): String {
  val result = StringBuilder(jsonString.length)
  var i = 0
  var inString = false

  while (i < jsonString.length) {
    val char = jsonString[i]

    when {
      // Track if we're inside a string literal
      char == '"' && (i == 0 || jsonString[i - 1] != '\\') -> {
        inString = !inString
        result.append(char)
        i++
      }
      // Handle backslashes inside string literals
      char == '\\' && inString && i + 1 < jsonString.length -> {
        val nextChar = jsonString[i + 1]

        // Check if this is a valid escape sequence
        val isValidEscape =
          when (nextChar) {
            '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> true
            'u' -> i + 5 < jsonString.length // \uXXXX format
            else -> false
          }

        if (isValidEscape) {
          // Valid escape sequence, keep as-is
          result.append(char)
          i++
        } else {
          // Invalid escape sequence, escape the backslash
          result.append("\\\\")
          i++
        }
      }
      else -> {
        result.append(char)
        i++
      }
    }
  }

  return result.toString()
}

/**
 * Deserializes MPV's native node structure to Kotlin data classes.
 * MPV uses C-style tree structures (MPVNode) which we convert to typed objects.
 *
 * Sanitizes the JSON before parsing to handle invalid escape sequences from MPV.
 */
inline fun <reified T> MPVNode.toObject(json: Json): T {
  val jsonString = toJson()
  val sanitizedJson = sanitizeJsonString(jsonString)
  return json.decodeFromString<T>(sanitizedJson)
}
