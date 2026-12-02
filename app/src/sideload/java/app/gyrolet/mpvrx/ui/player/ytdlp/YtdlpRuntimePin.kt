/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.ytdlp

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties
import javax.net.ssl.HttpsURLConnection

internal class YtdlpRuntimePin private constructor(
  val version: String,
  private val size: Long,
  private val sha256: ByteArray,
) {
  fun matches(file: File): Boolean =
    try {
      Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) &&
        file.length() == size &&
        Files.newInputStream(file.toPath(), LinkOption.NOFOLLOW_LINKS).use { matches(it) }
    } catch (_: IOException) {
      false
    }

  fun downloadTo(destination: File) {
    val url = URI("https://github.com/yt-dlp/yt-dlp/releases/download/$version/yt-dlp").toURL()
    val connection = url.openConnection() as HttpsURLConnection
    try {
      connection.connectTimeout = 15_000
      connection.readTimeout = 30_000
      connection.useCaches = false
      val status = connection.responseCode
      if (status != HttpURLConnection.HTTP_OK) throw IOException("yt-dlp download failed (HTTP $status)")
      connection.inputStream.use { install(it, destination) }
    } finally {
      connection.disconnect()
    }
  }

  fun install(input: InputStream, destination: File) {
    val staged = Files.createTempFile(destination.toPath().parent, "yt-dlp-", ".download")
    try {
      FileOutputStream(staged.toFile()).use { output ->
        if (!matches(input, output)) throw IOException("yt-dlp $version failed SHA-256 or size verification")
        output.fd.sync()
      }
      Files.move(staged, destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
      staged.toFile().delete()
    }
  }

  private fun matches(input: InputStream, output: OutputStream? = null): Boolean {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var remaining = size
    while (remaining > 0) {
      val count = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
      if (count <= 0) return false
      digest.update(buffer, 0, count)
      output?.write(buffer, 0, count)
      remaining -= count
    }
    return input.read() == -1 && MessageDigest.isEqual(sha256, digest.digest())
  }

  companion object {
    fun read(input: InputStream): YtdlpRuntimePin {
      val properties = Properties().apply { load(input) }
      val version = properties.getProperty("version").orEmpty()
      val size = properties.getProperty("size")?.toLongOrNull() ?: 0L
      val digest = properties.getProperty("sha256").orEmpty()
      require(version.matches(Regex("""\d{4}\.\d{2}\.\d{2}""")) && size > 0 && digest.matches(Regex("[0-9a-f]{64}"))) {
        "Invalid bundled yt-dlp pin"
      }
      return YtdlpRuntimePin(version, size, digest.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
    }
  }
}
