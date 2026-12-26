// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.sync

import app.gyrolet.mpvrx.remote.REMOTE_SYNC_CHUNK_CHARS
import app.gyrolet.mpvrx.remote.RemoteChannel
import app.gyrolet.mpvrx.remote.RemoteMessage
import app.gyrolet.mpvrx.remote.RemoteMessageType
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Snapshot <-> bytes, and bytes <-> frames on a sealed [RemoteChannel]. */
internal object SyncTransfer {
  // A snapshot is a few megabytes at most; anything far beyond that is a broken or hostile peer.
  private const val MAX_ENCODED_CHARS = 64 * 1024 * 1024
  private const val MAX_DECODED_BYTES = 128 * 1024 * 1024

  private val json =
    Json {
      ignoreUnknownKeys = true
      encodeDefaults = true
    }

  fun encode(snapshot: SyncSnapshot): ByteArray {
    val text = json.encodeToString(SyncSnapshot.serializer(), snapshot).encodeToByteArray()
    return ByteArrayOutputStream().use { out ->
      GZIPOutputStream(out).use { it.write(text) }
      out.toByteArray()
    }
  }

  fun decode(bytes: ByteArray): SyncSnapshot {
    val text =
      GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          require(out.size() + read <= MAX_DECODED_BYTES) { "Sync payload is too large" }
          out.write(buffer, 0, read)
        }
        out.toByteArray()
      }
    val snapshot = json.decodeFromString(SyncSnapshot.serializer(), text.decodeToString())
    require(snapshot.formatVersion <= SYNC_FORMAT_VERSION) { "Unsupported sync format ${snapshot.formatVersion}" }
    return snapshot
  }

  fun send(
    channel: RemoteChannel,
    payload: ByteArray,
  ) {
    val text = Base64.getEncoder().encodeToString(payload)
    var offset = 0
    do {
      val end = minOf(offset + REMOTE_SYNC_CHUNK_CHARS, text.length)
      channel.send(
        RemoteMessage(
          type = RemoteMessageType.SYNC_DATA,
          text = text.substring(offset, end),
          last = end >= text.length,
        ),
      )
      offset = end
    } while (offset < text.length)
  }

  fun receive(channel: RemoteChannel): ByteArray {
    val text = StringBuilder()
    while (true) {
      val message = channel.receive()
      require(message.type == RemoteMessageType.SYNC_DATA) { "Unexpected sync message" }
      text.append(message.text.orEmpty())
      require(text.length <= MAX_ENCODED_CHARS) { "Sync payload is too large" }
      if (message.last == true) break
    }
    return Base64.getDecoder().decode(text.toString())
  }
}
