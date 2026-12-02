/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.data.network.credentials

import android.util.AtomicFile
import app.gyrolet.mpvrx.domain.network.NetworkConnection
import app.gyrolet.mpvrx.domain.network.NetworkProtocol
import app.gyrolet.mpvrx.domain.network.normalizedAddress
import java.io.File
import java.io.IOException
import java.util.Base64

internal data class SftpEndpoint(
  val host: String,
  val port: Int,
)

internal fun NetworkConnection.sftpEndpoint(): SftpEndpoint? {
  val address = runCatching { normalizedAddress() }.getOrNull() ?: return null
  if (address.protocol != NetworkProtocol.SFTP || address.port !in 1..65535) return null
  return SftpEndpoint(address.host, address.port)
}

private const val SHA256_PREFIX = "SHA256:"
private val base64Encoder = Base64.getEncoder().withoutPadding()

internal fun decodeSftpHostKeyFingerprint(value: String): ByteArray? {
  val input = value.trim()
  if (!input.startsWith(SHA256_PREFIX)) return null
  val encoded = input.removePrefix(SHA256_PREFIX).removeSuffix("=")
  if (encoded.length != 43) return null
  val digest = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull() ?: return null
  return digest.takeIf { it.size == 32 && base64Encoder.encodeToString(it) == encoded }
}

internal fun canonicalSftpHostKeyFingerprint(value: String): String? =
  decodeSftpHostKeyFingerprint(value)?.let(::encodeSftpHostKeyFingerprint)

internal fun encodeSftpHostKeyFingerprint(digest: ByteArray): String = SHA256_PREFIX + base64Encoder.encodeToString(digest)

internal data class SftpHostKeyPin(
  val endpoint: SftpEndpoint,
  val fingerprint: String,
)

/** Pins live outside the connection database and settings backups, in noBackupFilesDir. */
internal class SftpHostKeyStore(
  private val directory: File,
) {
  fun read(id: Long): SftpHostKeyPin? {
    val lines =
      try {
        fileFor(id).openRead().bufferedReader().use { it.readLines() }
      } catch (_: IOException) {
        return null
      }
    if (lines.size != 3) return null
    val port = lines[1].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    val fingerprint = canonicalSftpHostKeyFingerprint(lines[2]) ?: return null
    return SftpHostKeyPin(SftpEndpoint(lines[0], port), fingerprint)
  }

  fun write(
    id: Long,
    pin: SftpHostKeyPin?,
  ) {
    val file = fileFor(id)
    val text = pin?.let { "${it.endpoint.host}\n${it.endpoint.port}\n${it.fingerprint}" }.orEmpty()
    val content = text.toByteArray(Charsets.UTF_8)
    try {
      val output = file.startWrite()
      try {
        output.write(content)
        file.finishWrite(output)
      } catch (error: IOException) {
        file.failWrite(output)
        throw error
      }
      // AtomicFile can log, rather than throw, on a failed rename.
      if (!file.readFully().contentEquals(content)) throw IOException("SFTP fingerprint write was incomplete")
      if (pin == null) file.delete()
    } catch (error: IOException) {
      throw SftpHostKeyStorageException(error)
    }
  }

  private fun fileFor(id: Long): AtomicFile = AtomicFile(directory.resolve("sftp-host-key-$id"))
}

internal class SftpHostKeyRequiredException :
  IOException("SFTP host key not trusted. Edit the connection, test the host key, and approve a verified fingerprint.")

internal class SftpHostKeyMismatchException(
  keyType: String? = null,
  cause: Throwable? = null,
) : IOException(
    "SFTP host key${keyType?.let { " ($it)" }.orEmpty()} did not match. Edit the connection and verify the host key.",
    cause,
  )

internal class SftpHostKeyCheckException(
  cause: Throwable? = null,
) : IOException("Could not check the SFTP host key.", cause)

internal class SftpHostKeyStorageException(
  cause: IOException,
) : IOException("The SFTP host key fingerprint could not be saved. Try again.", cause)
