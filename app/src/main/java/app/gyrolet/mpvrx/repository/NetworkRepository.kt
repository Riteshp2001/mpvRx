/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository

import android.content.Context
import app.gyrolet.mpvrx.data.network.client.NetworkAuthenticationException
import app.gyrolet.mpvrx.data.network.client.NetworkClient
import app.gyrolet.mpvrx.data.network.client.NetworkClientFactory
import app.gyrolet.mpvrx.data.network.client.inspectSftpHostKey
import app.gyrolet.mpvrx.data.network.credentials.NetworkCredentialCipher
import app.gyrolet.mpvrx.data.network.credentials.NetworkCredentialStorageException
import app.gyrolet.mpvrx.data.network.credentials.NetworkCredentialUnavailableException
import app.gyrolet.mpvrx.data.network.credentials.SftpEndpoint
import app.gyrolet.mpvrx.data.network.credentials.SftpHostKeyMismatchException
import app.gyrolet.mpvrx.data.network.credentials.SftpHostKeyPin
import app.gyrolet.mpvrx.data.network.credentials.SftpHostKeyRequiredException
import app.gyrolet.mpvrx.data.network.credentials.SftpHostKeyStorageException
import app.gyrolet.mpvrx.data.network.credentials.SftpHostKeyStore
import app.gyrolet.mpvrx.data.network.credentials.canonicalSftpHostKeyFingerprint
import app.gyrolet.mpvrx.data.network.credentials.sftpEndpoint
import app.gyrolet.mpvrx.database.dao.NetworkConnectionDao
import app.gyrolet.mpvrx.domain.network.ConnectionStatus
import app.gyrolet.mpvrx.domain.network.NetworkConnection
import app.gyrolet.mpvrx.domain.network.NetworkFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/** Manages saved network connections and the clients currently using them. */
class NetworkRepository internal constructor(
  private val dao: NetworkConnectionDao,
  private val credentialCipher: NetworkCredentialCipher,
  private val readSftpHostKey: suspend (SftpEndpoint) -> String = ::inspectSftpHostKey,
  private val clientFactory: (NetworkConnection, suspend () -> String?) -> NetworkClient =
    NetworkClientFactory::createClient,
) : KoinComponent {
  private val context: Context by inject()
  private val sftpHostKeys by lazy { SftpHostKeyStore(context.noBackupFilesDir) }
  private val activeClients = ConcurrentHashMap<Long, NetworkClient>()

  // ponytail: network connections are uncommon, so one lifecycle lock is simpler and safer.
  // Replace it with per-connection locks only if parallel connection setup becomes measurable.
  private val clientLifecycleMutex = Mutex()
  private val credentialMutex = Mutex()

  private val _connectionStatuses = MutableStateFlow<Map<Long, ConnectionStatus>>(emptyMap())
  val connectionStatuses: StateFlow<Map<Long, ConnectionStatus>> = _connectionStatuses.asStateFlow()

  /**
   * Includes tombstones, for callers that must keep naming a share whose connection was deleted.
   * Availability checks should use [getAllConnections] instead — a tombstone is not usable.
   */
  fun observeAllConnectionsIncludingDeleted(): Flow<List<NetworkConnection>> =
    dao
      .observeAllConnectionsIncludingDeleted()
      .map { connections -> connections.map { redactAndMigrate(it) } }
      .flowOn(Dispatchers.IO)

  suspend fun getAllConnectionsIncludingDeleted(): List<NetworkConnection> =
    withContext(Dispatchers.IO) {
      dao.getAllConnectionsIncludingDeleted().map { redactAndMigrate(it) }
    }

  /** UI-facing connection models are always password-redacted. */
  fun getAllConnections(): Flow<List<NetworkConnection>> =
    dao
      .getAllConnections()
      .map { connections -> connections.map { redactAndMigrate(it) } }
      .flowOn(Dispatchers.IO)

  suspend fun getAutoConnectConnections(): List<NetworkConnection> =
    withContext(Dispatchers.IO) {
      dao.getAutoConnectConnections().map { redactAndMigrate(it) }
    }

  suspend fun getConnectionById(id: Long): NetworkConnection? =
    withContext(Dispatchers.IO) {
      dao.getConnectionById(id)?.let { redactAndMigrate(it) }
    }

  /**
   * Returns the row even when it is a tombstone. For callers that need only the connection's
   * identity — a cached thumbnail's key, for instance — which outlives its deletion.
   */
  suspend fun getConnectionIncludingDeleted(id: Long): NetworkConnection? =
    withContext(Dispatchers.IO) {
      dao.getConnectionByIdIncludingDeleted(id)?.let { redactAndMigrate(it) }
    }

  internal suspend fun getSftpHostKeyFingerprint(connection: NetworkConnection): String? =
    withContext(Dispatchers.IO) {
      val endpoint = connection.sftpEndpoint() ?: return@withContext null
      credentialMutex.withLock {
        val saved = dao.getConnectionById(connection.id)
        if (saved?.sftpEndpoint() != endpoint) return@withLock null
        sftpHostKeys.read(connection.id)?.takeIf { it.endpoint == endpoint }?.fingerprint
      }
    }

  internal suspend fun testSftpHostKey(endpoint: SftpEndpoint): String = readSftpHostKey(endpoint)

  suspend fun addConnection(
    connection: NetworkConnection,
    approvedSftpFingerprint: String? = null,
  ): Long =
    withContext(Dispatchers.IO) {
      val pin = connection.verifySftpHostKey(approvedSftpFingerprint)
      if (connection.sftpEndpoint() != null && pin == null) throw SftpHostKeyRequiredException()
      credentialMutex.withLock {
        val password =
          if (connection.isAnonymous || connection.password.isEmpty()) {
            ""
          } else {
            encryptForStorage(connection.password)
          }
        val candidate = connection.copy(password = password)

        // Reviving a tombstone keeps its row id. Playlist entries identify a connection by that id,
        // so re-creating the same share has to land on the same id — inserting a fresh row would
        // leave every entry pointing at the old one permanently unreachable.
        val tombstone = dao.getDeletedConnections().firstOrNull { it.hasSameConnectionSettings(candidate) }
        val id =
          if (tombstone != null) {
            dao.update(candidate.copy(id = tombstone.id, isDeleted = false))
            tombstone.id
          } else {
            dao.insert(candidate)
          }
        if (pin != null) {
          try {
            sftpHostKeys.write(id, pin)
          } catch (error: SftpHostKeyStorageException) {
            runCatching { dao.markDeleted(id) }.getOrElse { error.addSuppressed(it) }
            throw error
          }
        }
        id
      }
    }

  /**
   * A blank password keeps the stored password. Set [clearPassword] for an intentional removal.
   */
  suspend fun updateConnection(
    connection: NetworkConnection,
    clearPassword: Boolean = false,
    approvedSftpFingerprint: String? = null,
  ) = withContext(Dispatchers.IO) {
    val pin = connection.verifySftpHostKey(approvedSftpFingerprint)
    clientLifecycleMutex.withLock {
      var reconnectRequired = false
      try {
        credentialMutex.withLock {
          val existing = dao.getConnectionById(connection.id)
          val credentialChanged =
            when {
              connection.isAnonymous || clearPassword -> existing?.password?.isNotEmpty() == true
              connection.password.isNotEmpty() -> true
              else -> false
            }
          val storedPassword =
            when {
              connection.isAnonymous || clearPassword -> ""
              connection.password.isNotEmpty() -> encryptForStorage(connection.password)
              existing == null -> ""
              existing.password.isEmpty() -> ""
              credentialCipher.isEncrypted(existing.password) -> existing.password
              else -> migratePlaintextPasswordLocked(existing)
            }

          val updated = connection.copy(password = storedPassword)
          val resetTrust = existing != null && (pin != null || existing.sftpEndpoint() != updated.sftpEndpoint())
          if (resetTrust) {
            // Revoke before changing the row, so a failed save can leave it unpinned but not
            // combine credentials or an endpoint from one edit with the pin from another.
            sftpHostKeys.write(connection.id, null)
            reconnectRequired = true
          }
          dao.update(updated)
          reconnectRequired =
            reconnectRequired ||
            existing?.hasSameConnectionSettings(updated) != true ||
            credentialChanged
          if (pin != null && existing != null) sftpHostKeys.write(connection.id, pin)
        }
      } finally {
        if (reconnectRequired) {
          val oldClient = activeClients.remove(connection.id)
          val closeError = oldClient?.let { closeClient(it) }
          updateConnectionStatus(
            connection.id,
            ConnectionStatus(
              connectionId = connection.id,
              error = closeError?.message,
            ),
          )
        }
      }
      coroutineContext.ensureActive()
    }
  }

  suspend fun deleteConnection(connection: NetworkConnection) =
    withContext(Dispatchers.IO) {
      clientLifecycleMutex.withLock {
        // Tombstoned rather than removed; see addConnection for why the row id must survive.
        credentialMutex.withLock {
          if (dao.getConnectionById(connection.id)?.sftpEndpoint() != null) sftpHostKeys.write(connection.id, null)
          dao.markDeleted(connection.id)
        }
        val oldClient = activeClients.remove(connection.id)
        _connectionStatuses.update { it - connection.id }
        oldClient?.let { closeClient(it) }
        coroutineContext.ensureActive()
      }
    }

  /** Returns a new, unconnected client whose credentials are resolved only in memory. */
  suspend fun createClient(connectionId: Long): Result<NetworkClient> =
    withContext(Dispatchers.IO) {
      try {
        val stored =
          dao.getConnectionById(connectionId)
            ?: throw IllegalArgumentException("Network connection not found")
        Result.success(makeClient(resolveCredential(stored)))
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  suspend fun connect(connection: NetworkConnection): Result<Unit> =
    withContext(Dispatchers.IO) {
      clientLifecycleMutex.withLock {
        updateConnectionStatus(
          connection.id,
          ConnectionStatus(connectionId = connection.id, isConnecting = true),
        )

        var candidate: NetworkClient? = null
        try {
          val stored = dao.getConnectionById(connection.id) ?: connection
          val newClient = makeClient(resolveCredential(stored))
          candidate = newClient

          activeClients.remove(connection.id)?.let { closeClient(it) }
          newClient.connect().getOrThrow()

          try {
            dao.updateLastConnected(connection.id, System.currentTimeMillis())
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
            // A bookkeeping failure must not discard a successfully opened connection.
          }

          activeClients[connection.id] = newClient
          candidate = null
          updateConnectionStatus(
            connection.id,
            ConnectionStatus(connectionId = connection.id, isConnected = true),
          )
          Result.success(Unit)
        } catch (e: CancellationException) {
          candidate?.let { closeClient(it) }
          restoreIdleStatus(connection.id)
          throw e
        } catch (e: Exception) {
          candidate?.let { closeClient(it) }
          updateConnectionStatus(
            connection.id,
            ConnectionStatus(
              connectionId = connection.id,
              isConnected = hasConnectedClient(connection.id),
              error = e.safeMessage(),
            ),
          )
          Result.failure(e)
        }
      }
    }

  suspend fun disconnect(connection: NetworkConnection): Result<Unit> =
    withContext(Dispatchers.IO) {
      clientLifecycleMutex.withLock {
        val client = activeClients.remove(connection.id)
        val closeError = client?.let { closeClient(it) }
        updateConnectionStatus(
          connection.id,
          ConnectionStatus(connectionId = connection.id, error = closeError?.message),
        )
        coroutineContext.ensureActive()
        closeError?.let { Result.failure(it) } ?: Result.success(Unit)
      }
    }

  suspend fun listFiles(
    connection: NetworkConnection,
    path: String,
  ): Result<List<NetworkFile>> =
    withContext(Dispatchers.IO) {
      clientLifecycleMutex.withLock {
        try {
          val stored = dao.getConnectionById(connection.id) ?: connection
          val resolved = resolveCredential(stored)
          var client = activeClients[connection.id]

          if (client == null || !client.isConnected()) {
            activeClients.remove(connection.id)?.let { closeClient(it) }
            val candidate = makeClient(resolved)
            try {
              candidate.connect().getOrThrow()
              activeClients[connection.id] = candidate
              client = candidate
              updateConnectionStatus(
                connection.id,
                ConnectionStatus(connectionId = connection.id, isConnected = true),
              )
            } catch (e: CancellationException) {
              closeClient(candidate)
              throw e
            } catch (e: Exception) {
              closeClient(candidate)
              throw e
            }
          }

          val readyClient = checkNotNull(client)
          readyClient.listFiles(path).also { result ->
            result.exceptionOrNull()?.let { error ->
              if (error is CancellationException) throw error
              val stillConnected = readyClient.isConnected()
              if (!stillConnected) {
                activeClients.remove(connection.id, readyClient)
                closeClient(readyClient)
              }
              updateConnectionStatus(
                connection.id,
                ConnectionStatus(
                  connectionId = connection.id,
                  isConnected = stillConnected,
                  error = error.safeMessage(),
                ),
              )
            }
          }
        } catch (e: CancellationException) {
          restoreIdleStatus(connection.id)
          throw e
        } catch (e: Exception) {
          updateConnectionStatus(
            connection.id,
            ConnectionStatus(
              connectionId = connection.id,
              isConnected = hasConnectedClient(connection.id),
              error = e.safeMessage(),
            ),
          )
          Result.failure(e)
        }
      }
    }

  fun isConnected(connectionId: Long): Boolean = hasConnectedClient(connectionId)

  /**
   * Classifies whether [connection] is usable right now, without touching any particular file.
   *
   * An open session is *read through* rather than torn down and re-handshaken: [connect] closes the
   * existing client before dialling, so a blip during the re-handshake would destroy a connection
   * that was working. `hasConnectedClient` only selects the path — it is a local flag and is never
   * trusted as the answer; the read that follows either succeeds or it does not.
   *
   * Credential rejections are only typed on the cold path, where the client's own connect()
   * produces them; a failure against an already-open session reads as unreachable.
   */
  suspend fun probe(connection: NetworkConnection): NetworkProbeResult {
    if (hasConnectedClient(connection.id)) {
      return listFiles(connection, ROOT_PATH).fold(
        onSuccess = { NetworkProbeResult.REACHABLE },
        onFailure = { NetworkProbeResult.UNREACHABLE },
      )
    }
    return connect(connection).fold(
      onSuccess = { NetworkProbeResult.REACHABLE },
      onFailure = { error ->
        if (error.isAuthenticationFailure()) {
          NetworkProbeResult.AUTHENTICATION_FAILED
        } else {
          NetworkProbeResult.UNREACHABLE
        }
      },
    )
  }

  suspend fun disconnectAll() =
    withContext(Dispatchers.IO) {
      clientLifecycleMutex.withLock {
        val clients = activeClients.values.toList()
        activeClients.clear()
        _connectionStatuses.value = emptyMap()
        clients.forEach { closeClient(it) }
        coroutineContext.ensureActive()
      }
    }

  private suspend fun redactAndMigrate(connection: NetworkConnection): NetworkConnection =
    credentialMutex.withLock {
      val latest = dao.getConnectionById(connection.id) ?: connection
      if (latest.password.isNotEmpty() && !credentialCipher.isEncrypted(latest.password)) {
        try {
          migratePlaintextPasswordLocked(latest)
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          // Keep the original row intact and retry on the next read/use.
        }
      }
      latest.copy(password = "")
    }

  private class ResolvedConnection(
    val connection: NetworkConnection,
    val fingerprint: String?,
  )

  private suspend fun resolveCredential(connection: NetworkConnection): ResolvedConnection =
    credentialMutex.withLock {
      val latest = dao.getConnectionById(connection.id) ?: connection
      val fingerprint =
        latest.sftpEndpoint()?.let { endpoint ->
          sftpHostKeys
            .read(latest.id)
            ?.takeIf { it.endpoint == endpoint }
            ?.fingerprint ?: throw SftpHostKeyRequiredException()
        }
      val password =
        when {
          latest.password.isEmpty() -> ""
          !credentialCipher.isEncrypted(latest.password) -> {
            migratePlaintextPasswordLocked(latest)
            latest.password
          }
          else ->
            try {
              credentialCipher.decrypt(latest.password)
            } catch (e: Exception) {
              throw NetworkCredentialUnavailableException(e)
            }
        }
      ResolvedConnection(latest.copy(password = password), fingerprint)
    }

  private fun makeClient(resolved: ResolvedConnection): NetworkClient =
    clientFactory(resolved.connection) {
      // Reconnecting proxy clients can outlive an edit. Do not retry with a revoked pin.
      val fingerprint = resolved.fingerprint
      if (fingerprint != null && getSftpHostKeyFingerprint(resolved.connection) == fingerprint) fingerprint else null
    }

  private suspend fun NetworkConnection.verifySftpHostKey(fingerprint: String?): SftpHostKeyPin? {
    if (fingerprint == null) return null
    val endpoint = sftpEndpoint() ?: return null
    val canonical = canonicalSftpHostKeyFingerprint(fingerprint) ?: throw SftpHostKeyRequiredException()
    // The test result is only a preview. Recheck the approved endpoint before modifying local trust.
    if (readSftpHostKey(endpoint) != canonical) throw SftpHostKeyMismatchException()
    return SftpHostKeyPin(endpoint, canonical)
  }

  private suspend fun migratePlaintextPasswordLocked(connection: NetworkConnection): String {
    val encrypted = encryptForStorage(connection.password)
    dao.updateEncryptedPassword(connection.id, encrypted)
    return encrypted
  }

  private fun encryptForStorage(password: String): String =
    try {
      credentialCipher.encrypt(password)
    } catch (e: Exception) {
      throw NetworkCredentialStorageException(e)
    }

  private suspend fun closeClient(client: NetworkClient): Exception? =
    withContext(NonCancellable) {
      try {
        client.disconnect()
        null
      } catch (e: Exception) {
        e
      }
    }

  private fun restoreIdleStatus(connectionId: Long) {
    updateConnectionStatus(
      connectionId,
      ConnectionStatus(
        connectionId = connectionId,
        isConnected = hasConnectedClient(connectionId),
      ),
    )
  }

  private fun updateConnectionStatus(
    connectionId: Long,
    status: ConnectionStatus,
  ) {
    _connectionStatuses.update { it + (connectionId to status) }
  }

  private fun hasConnectedClient(connectionId: Long): Boolean = activeClients[connectionId]?.isConnected() == true

  private fun NetworkConnection.hasSameConnectionSettings(other: NetworkConnection): Boolean =
    protocol == other.protocol &&
      host == other.host &&
      port == other.port &&
      username == other.username &&
      path == other.path &&
      isAnonymous == other.isAnonymous &&
      useHttps == other.useHttps

  /**
   * SMB and WebDAV classify credential rejections; the other clients surface them as
   * generic failures, which read as "unreachable" — the safer of the two to be wrong about.
   */
  private companion object {
    const val ROOT_PATH = "/"
  }

  private fun Throwable.isAuthenticationFailure(): Boolean =
    generateSequence(this) { it.cause }.any { it is NetworkAuthenticationException }

  private fun Throwable.safeMessage(): String =
    if (
      this is NetworkCredentialUnavailableException ||
      this is NetworkCredentialStorageException
    ) {
      message.orEmpty()
    } else {
      message ?: "Connection failed"
    }
}

/** Outcome of [NetworkRepository.probe]. */
enum class NetworkProbeResult { REACHABLE, AUTHENTICATION_FAILED, UNREACHABLE }
