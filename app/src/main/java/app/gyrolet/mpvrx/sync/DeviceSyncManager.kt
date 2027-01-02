// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.sync

import android.content.Context
import androidx.compose.runtime.Immutable
import app.gyrolet.mpvrx.remote.HandshakeFailure
import app.gyrolet.mpvrx.remote.HandshakeResult
import app.gyrolet.mpvrx.remote.REMOTE_SYNC_SERVICE_TYPE
import app.gyrolet.mpvrx.remote.RemoteChannel
import app.gyrolet.mpvrx.remote.RemoteClientHandshake
import app.gyrolet.mpvrx.remote.RemoteControlStore
import app.gyrolet.mpvrx.remote.RemoteMessage
import app.gyrolet.mpvrx.remote.RemoteMessageType
import app.gyrolet.mpvrx.remote.RemoteReason
import app.gyrolet.mpvrx.remote.RemoteService
import app.gyrolet.mpvrx.remote.TvRemoteServer
import app.gyrolet.mpvrx.remote.discoverRemoteServices
import app.gyrolet.mpvrx.remote.remoteDeviceName
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/** A device the sync screen lists: a paired peer, online or not, or an unpaired one found on the network. */
internal data class SyncDevice(
  val deviceId: String,
  val name: String,
  val host: String?,
  val port: Int,
  val online: Boolean,
  val paired: Boolean,
  val lastSyncAt: Long,
) {
  /** An offline peer can still be tried at the address it last had. */
  val reachable: Boolean get() = !host.isNullOrBlank() && port > 0
}

internal enum class SyncFailure {
  Unreachable,
  Denied,
  Busy,
  Verification,
  Unsupported,
  Failed,
}

internal sealed interface SyncProgress {
  data object Connecting : SyncProgress

  /** First pairing: the other device must show the same [code] and approve it. */
  data class AwaitingApproval(
    val code: String,
  ) : SyncProgress

  data class Done(
    val summary: SyncSummary?,
  ) : SyncProgress

  data class Failed(
    val failure: SyncFailure,
  ) : SyncProgress
}

/** What the sync screen shows for the one device being worked on, or the last result for it. */
@Immutable
internal data class SyncActivity(
  val deviceId: String,
  val deviceName: String,
  val progress: SyncProgress,
)

private data class SyncTarget(
  val deviceId: String,
  val name: String,
  val host: String,
  val port: Int,
)

/**
 * Finds other MPVRX devices, pairs with them and runs sync sessions, either on request or on a
 * schedule while the app is open. It only ever talks to paired devices after the first approval,
 * and the server half answers over the same sealed channel remote control uses.
 */
internal class DeviceSyncManager(
  private val context: Context,
  private val engine: DeviceSyncEngine,
  private val store: DeviceSyncStore,
  private val tracker: SyncSettingsTracker,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val remoteStore = RemoteControlStore(context)
  private val operation = Mutex()
  private val ownId: String get() = remoteStore.tvId

  private val _config = MutableStateFlow(store.load())
  val config: StateFlow<SyncConfig> = _config.asStateFlow()

  private val _activity = MutableStateFlow<SyncActivity?>(null)
  val activity: StateFlow<SyncActivity?> = _activity.asStateFlow()

  private val _services = MutableStateFlow<List<RemoteService>>(emptyList())
  private val _revision = MutableStateFlow(0)

  val devices: StateFlow<List<SyncDevice>> =
    combine(_services, _revision) { services, _ -> buildDevices(services) }
      .stateIn(scope, SharingStarted.Eagerly, emptyList())

  val ownName: String get() = remoteDeviceName(context, "Android device")

  private var discoveryJob: Job? = null
  private var discoveryUsers = 0
  private var autoJob: Job? = null
  private var foreground = false
  private var trackerStarted = false

  // When auto-sync last tried each peer, so a device that is switched off is not searched for every minute.
  private val autoAttempts = ConcurrentHashMap<String, Long>()

  /** The sync screen is open: keep looking for devices until the matching [stopDiscovery]. */
  @Synchronized
  fun startDiscovery() {
    discoveryUsers++
    if (discoveryJob?.isActive == true) return
    discoveryJob =
      scope.launch {
        discoverRemoteServices(context, REMOTE_SYNC_SERVICE_TYPE).collect { _services.value = it }
      }
  }

  @Synchronized
  fun stopDiscovery() {
    discoveryUsers = (discoveryUsers - 1).coerceAtLeast(0)
    if (discoveryUsers == 0) {
      discoveryJob?.cancel()
      discoveryJob = null
      _services.value = emptyList()
    }
  }

  fun updateConfig(transform: (SyncConfig) -> SyncConfig) {
    val previous = _config.value
    val next = transform(previous)
    if (next == previous) return
    store.save(next)
    _config.value = next
    if (next.acceptIncoming != previous.acceptIncoming) TvRemoteServer.refresh(context)
    restartAutoSync()
  }

  fun pair(device: SyncDevice) {
    val target = device.toTarget() ?: return
    scope.launch { perform(target, mode = null) }
  }

  fun sync(
    device: SyncDevice,
    mode: String,
  ) {
    val target = device.toTarget() ?: return
    scope.launch { perform(target, mode) }
  }

  fun unpair(device: SyncDevice) {
    TvRemoteServer.removeSyncPeer(context, device.deviceId)
    store.forget(device.deviceId)
    if (_activity.value?.deviceId == device.deviceId) _activity.value = null
    _revision.update { it + 1 }
    restartAutoSync()
  }

  fun dismissActivity() {
    val current = _activity.value ?: return
    if (current.progress is SyncProgress.Done || current.progress is SyncProgress.Failed) _activity.value = null
  }

  fun onAppForeground() {
    if (!trackerStarted) {
      trackerStarted = true
      tracker.start()
    }
    foreground = true
    autoAttempts.clear()
    restartAutoSync()
  }

  fun onAppBackground() {
    foreground = false
    autoJob?.cancel()
    autoJob = null
  }

  /**
   * Serves one paired device's sync session on the calling thread until it disconnects. Each request
   * is a merge, a push or a pull, answered from this device's own toggles.
   */
  fun serve(
    channel: RemoteChannel,
    peerDeviceId: String?,
  ) {
    runBlocking(Dispatchers.IO) {
      while (true) {
        val request = channel.receive()
        if (request.type != RemoteMessageType.SYNC_START) {
          channel.send(RemoteMessage(type = RemoteMessageType.SYNC_DONE, ok = false, reason = RemoteReason.UNSUPPORTED))
          continue
        }
        val reply =
          try {
            serveRequest(channel, request.syncMode)
            RemoteMessage(type = RemoteMessageType.SYNC_DONE, ok = true)
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (io: IOException) {
            throw io
          } catch (error: Exception) {
            Log.w(TAG, "Incoming sync failed", error)
            RemoteMessage(type = RemoteMessageType.SYNC_DONE, ok = false, reason = RemoteReason.FAILED)
          }
        channel.send(reply)
        if (reply.ok == true && peerDeviceId != null) {
          store.setLastSyncAt(peerDeviceId, System.currentTimeMillis())
          _revision.update { it + 1 }
        }
      }
    }
  }

  private suspend fun serveRequest(
    channel: RemoteChannel,
    mode: String?,
  ) {
    when (mode) {
      SyncMode.MERGE -> {
        engine.apply(SyncTransfer.decode(SyncTransfer.receive(channel)), overwrite = false)
        SyncTransfer.send(channel, SyncTransfer.encode(engine.buildSnapshot()))
      }
      SyncMode.PUSH -> engine.apply(SyncTransfer.decode(SyncTransfer.receive(channel)), overwrite = true)
      SyncMode.PULL -> SyncTransfer.send(channel, SyncTransfer.encode(engine.buildSnapshot()))
      else -> throw IllegalArgumentException("Unknown sync mode")
    }
  }

  private fun buildDevices(services: List<RemoteService>): List<SyncDevice> {
    val peers = remoteStore.syncPeers()
    val online =
      services
        .filter { it.deviceId != null && it.deviceId != ownId }
        .associateBy { it.deviceId.orEmpty() }
    val paired =
      peers.map { peer ->
        val seen = online[peer.deviceId]
        SyncDevice(
          deviceId = peer.deviceId,
          name = seen?.name ?: peer.name,
          host = seen?.host ?: peer.host.ifBlank { null },
          port = seen?.port ?: peer.port,
          online = seen != null,
          paired = true,
          lastSyncAt = store.lastSyncAt(peer.deviceId),
        )
      }
    val unpaired =
      online.values
        .filter { seen -> peers.none { it.deviceId == seen.deviceId } }
        .map { seen ->
          SyncDevice(
            deviceId = seen.deviceId.orEmpty(),
            name = seen.name,
            host = seen.host,
            port = seen.port,
            online = true,
            paired = false,
            lastSyncAt = 0L,
          )
        }
    return (paired + unpaired).sortedWith(
      compareByDescending<SyncDevice> { it.paired }.thenByDescending { it.online }.thenBy { it.name },
    )
  }

  private fun SyncDevice.toTarget(): SyncTarget? =
    if (reachable) SyncTarget(deviceId, name, host.orEmpty(), port) else null

  /** One session with [target]: pairing when [mode] is null, otherwise a sync in that mode. */
  private suspend fun perform(
    target: SyncTarget,
    mode: String?,
  ) {
    if (!operation.tryLock()) return
    try {
      setActivity(target, SyncProgress.Connecting)
      val outcome = session(target, mode)
      setActivity(target, outcome)
      _revision.update { it + 1 }
    } finally {
      operation.unlock()
    }
  }

  private fun setActivity(
    target: SyncTarget,
    progress: SyncProgress,
  ) {
    _activity.value = SyncActivity(target.deviceId, target.name, progress)
  }

  private suspend fun session(
    target: SyncTarget,
    mode: String?,
  ): SyncProgress =
    withContext(Dispatchers.IO) {
      try {
        Socket().use { socket ->
          socket.connect(InetSocketAddress(target.host, target.port), CONNECT_TIMEOUT_MS)
          val handshake = RemoteClientHandshake(remoteStore, ownName)
          val result =
            handshake.run(socket, target.host, target.port, target.name) { _, code ->
              setActivity(target, SyncProgress.AwaitingApproval(code))
              true
            }
          val ready =
            when (result) {
              is HandshakeResult.Failed -> return@withContext SyncProgress.Failed(result.failure.toSyncFailure())
              is HandshakeResult.Ready -> result
            }
          if (mode == null) return@withContext SyncProgress.Done(null)
          socket.soTimeout = TRANSFER_TIMEOUT_MS
          val summary = runClient(ready.channel, mode)
          store.setLastSyncAt(ready.peerId, System.currentTimeMillis())
          SyncProgress.Done(summary)
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (io: IOException) {
        Log.w(TAG, "Sync connection failed", io)
        SyncProgress.Failed(SyncFailure.Unreachable)
      } catch (error: Exception) {
        Log.w(TAG, "Sync failed", error)
        SyncProgress.Failed(SyncFailure.Failed)
      }
    }

  private suspend fun runClient(
    channel: RemoteChannel,
    mode: String,
  ): SyncSummary {
    channel.send(RemoteMessage(type = RemoteMessageType.SYNC_START, syncMode = mode))
    val summary =
      when (mode) {
        SyncMode.MERGE -> {
          SyncTransfer.send(channel, SyncTransfer.encode(engine.buildSnapshot()))
          engine.apply(SyncTransfer.decode(SyncTransfer.receive(channel)), overwrite = false)
        }
        SyncMode.PUSH -> {
          SyncTransfer.send(channel, SyncTransfer.encode(engine.buildSnapshot()))
          SyncSummary()
        }
        SyncMode.PULL -> engine.apply(SyncTransfer.decode(SyncTransfer.receive(channel)), overwrite = true)
        else -> throw IllegalArgumentException("Unknown sync mode")
      }
    val done = channel.receive()
    if (done.type != RemoteMessageType.SYNC_DONE || done.ok != true) {
      throw IOException("Sync was not completed by the other device (${done.reason})")
    }
    return summary
  }

  private fun restartAutoSync() {
    autoJob?.cancel()
    autoJob = null
    val config = _config.value
    if (!foreground || !config.autoSync || remoteStore.syncPeers().isEmpty()) return
    autoJob =
      scope.launch {
        delay(AUTO_START_DELAY_MS)
        runAutoCycle(config.frequency)
        // "On open" syncs once per time the app comes to the front.
        if (config.frequency == AutoSyncFrequency.OnOpen) return@launch
        while (isActive) {
          delay(AUTO_CHECK_INTERVAL_MS)
          runAutoCycle(config.frequency)
        }
      }
  }

  private suspend fun runAutoCycle(frequency: AutoSyncFrequency) {
    val now = System.currentTimeMillis()
    val minimumGap = if (frequency == AutoSyncFrequency.OnOpen) ON_OPEN_MIN_GAP_MS else frequency.intervalMs
    val due =
      remoteStore.syncPeers().filter {
        now - store.lastSyncAt(it.deviceId) >= minimumGap &&
          now - (autoAttempts[it.deviceId] ?: 0L) >= AUTO_RETRY_GAP_MS
      }
    if (due.isEmpty()) return
    due.forEach { autoAttempts[it.deviceId] = now }
    val services = if (discoveryUsers > 0) _services.value else discoverOnce()
    val online = services.filter { it.deviceId != null }.associateBy { it.deviceId.orEmpty() }
    for (peer in due) {
      val seen = online[peer.deviceId] ?: continue
      perform(SyncTarget(peer.deviceId, seen.name, seen.host, seen.port), SyncMode.MERGE)
    }
  }

  private suspend fun discoverOnce(): List<RemoteService> {
    var latest = emptyList<RemoteService>()
    withTimeoutOrNull(DISCOVERY_WINDOW_MS) {
      discoverRemoteServices(context, REMOTE_SYNC_SERVICE_TYPE).collect { latest = it }
    }
    return latest
  }

  private fun HandshakeFailure.toSyncFailure(): SyncFailure =
    when (this) {
      HandshakeFailure.Unreachable, HandshakeFailure.Cancelled -> SyncFailure.Unreachable
      HandshakeFailure.Denied -> SyncFailure.Denied
      HandshakeFailure.Busy -> SyncFailure.Busy
      HandshakeFailure.Verification -> SyncFailure.Verification
      HandshakeFailure.Unsupported -> SyncFailure.Unsupported
    }

  private companion object {
    const val TAG = "DeviceSync"
    const val CONNECT_TIMEOUT_MS = 5_000
    const val TRANSFER_TIMEOUT_MS = 60_000
    const val DISCOVERY_WINDOW_MS = 6_000L
    const val AUTO_START_DELAY_MS = 3_000L
    const val AUTO_CHECK_INTERVAL_MS = 60_000L
    const val ON_OPEN_MIN_GAP_MS = 60_000L
    const val AUTO_RETRY_GAP_MS = 5 * 60_000L
  }
}
