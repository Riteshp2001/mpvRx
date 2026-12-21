// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.SystemClock
import app.gyrolet.mpvrx.sync.DeviceSyncManager
import app.gyrolet.mpvrx.sync.DeviceSyncStore
import app.gyrolet.mpvrx.utils.device.DeviceFormFactor
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.koin.core.context.GlobalContext
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Listens while MPVRX is in the foreground, on Android TV for remote control and on any device that
 * accepts sync. Every new device is approved on screen by comparing a code.
 */
object TvRemoteServer {
  data class PairingRequest(
    val id: Long,
    val deviceName: String,
    val code: String,
    /** True when the device wants to sync rather than control this one. */
    val sync: Boolean = false,
  )

  private const val TAG = "TvRemoteServer"
  private const val HANDSHAKE_TIMEOUT_MS = 10_000
  private const val APPROVAL_TIMEOUT_SECONDS = 60L
  private const val MAX_CONNECTIONS = 4
  private const val MAX_NAME_LENGTH = 40
  private const val DENIAL_COOLDOWN_MS = 20_000L

  private val _pairingRequest = MutableStateFlow<PairingRequest?>(null)
  val pairingRequest: StateFlow<PairingRequest?> = _pairingRequest.asStateFlow()

  private val _address = MutableStateFlow<String?>(null)

  /** "ip:port" phones can type when discovery is blocked on the network; null while stopped. */
  val address: StateFlow<String?> = _address.asStateFlow()

  private val _revision = MutableStateFlow(0)

  /** Changes whenever the paired-phone list changes. */
  val revision: StateFlow<Int> = _revision.asStateFlow()

  private val lock = Any()
  private val requestIds = AtomicLong()

  // Socket to pairing id; empty while the phone is still pairing.
  private val sessions = ConcurrentHashMap<Socket, String>()

  // A denied address cannot reopen the prompt at once, so a LAN device cannot spam the TV.
  private val deniedAt = ConcurrentHashMap<String, Long>()
  private var serverSocket: ServerSocket? = null
  private var registrations: List<NsdManager.RegistrationListener> = emptyList()
  private var pendingDecision: CompletableFuture<Boolean>? = null
  private var wantRunning = false

  fun onAppForeground(context: Context) {
    val appContext = context.applicationContext
    if (!remoteControlEnabled(appContext) && !DeviceSyncStore(appContext).acceptIncoming) return
    synchronized(lock) { wantRunning = true }
    thread(name = "mpvrx-remote-start", isDaemon = true) { start(appContext) }
  }

  fun onAppBackground(context: Context) {
    synchronized(lock) { wantRunning = false }
    stop(context.applicationContext)
  }

  fun setEnabled(
    context: Context,
    enabled: Boolean,
  ) {
    val appContext = context.applicationContext
    RemoteControlStore(appContext).serverEnabled = enabled
    refresh(appContext)
  }

  /**
   * Applies a change to what this device accepts: starts, stops or re-announces the server. Call it
   * while the app is in the foreground.
   */
  fun refresh(context: Context) {
    val appContext = context.applicationContext
    synchronized(lock) { wantRunning = false }
    stop(appContext)
    onAppForeground(appContext)
  }

  fun respondToPairing(
    id: Long,
    allow: Boolean,
  ) {
    synchronized(lock) {
      if (_pairingRequest.value?.id == id) pendingDecision?.complete(allow)
    }
  }

  fun removePairedPhone(
    context: Context,
    id: String,
  ) {
    RemoteControlStore(context).removePairedPhone(id)
    sessions.entries.filter { it.value == id }.forEach { val _ = runCatching { it.key.close() } }
    _revision.update { it + 1 }
  }

  fun removeSyncPeer(
    context: Context,
    deviceId: String,
  ) {
    val store = RemoteControlStore(context)
    val pairId = store.syncPeer(deviceId)?.pairId
    store.removeSyncPeer(deviceId)
    if (pairId != null) {
      sessions.entries.filter { it.value == pairId }.forEach { val _ = runCatching { it.key.close() } }
    }
    _revision.update { it + 1 }
  }

  private fun remoteControlEnabled(context: Context): Boolean =
    DeviceFormFactor.isTelevision(context) && RemoteControlStore(context).serverEnabled

  private fun start(context: Context) {
    synchronized(lock) {
      if (!wantRunning || serverSocket != null) return
      val server = bind() ?: return
      serverSocket = server
      // Sync is announced as its own service, so phones never list a sync-only device as a TV to control.
      val syncAccepted = DeviceSyncStore(context).acceptIncoming
      registrations =
        listOfNotNull(
          if (remoteControlEnabled(context)) register(context, REMOTE_SERVICE_TYPE, server.localPort) else null,
          if (syncAccepted) register(context, REMOTE_SYNC_SERVICE_TYPE, server.localPort) else null,
        )
      _address.value = localAddress(context)?.let { "$it:${server.localPort}" }
      thread(name = "mpvrx-remote-accept", isDaemon = true) { acceptLoop(context, server) }
    }
  }

  private fun stop(context: Context) {
    val server: ServerSocket?
    val listeners: List<NsdManager.RegistrationListener>
    synchronized(lock) {
      server = serverSocket
      listeners = registrations
      serverSocket = null
      registrations = emptyList()
      _address.value = null
      pendingDecision?.complete(false)
    }
    val _ = runCatching { server?.close() }
    sessions.keys.forEach { val _ = runCatching { it.close() } }
    context.getSystemService(NsdManager::class.java)?.let { manager ->
      listeners.forEach { listener -> val _ = runCatching { manager.unregisterService(listener) } }
    }
  }

  private fun bind(): ServerSocket? {
    for (port in listOf(REMOTE_DEFAULT_PORT, 0)) {
      val server = ServerSocket()
      try {
        server.reuseAddress = true
        server.bind(InetSocketAddress(port), MAX_CONNECTIONS)
        return server
      } catch (error: IOException) {
        val _ = runCatching { server.close() }
        Log.w(TAG, "Remote control port $port unavailable", error)
      }
    }
    return null
  }

  private fun acceptLoop(
    context: Context,
    server: ServerSocket,
  ) {
    while (!server.isClosed) {
      val client =
        try {
          server.accept()
        } catch (_: IOException) {
          break
        }
      if (sessions.size >= MAX_CONNECTIONS) {
        val _ = runCatching { client.close() }
        continue
      }
      sessions[client] = ""
      thread(name = "mpvrx-remote-session", isDaemon = true) {
        try {
          serve(context, client)
        } catch (error: Exception) {
          Log.d(TAG, "Remote session ended: ${error.javaClass.simpleName}")
        } finally {
          sessions.remove(client)
          val _ = runCatching { client.close() }
        }
      }
    }
  }

  private fun serve(
    context: Context,
    socket: Socket,
  ) {
    socket.soTimeout = HANDSHAKE_TIMEOUT_MS
    socket.tcpNoDelay = true
    val channel = RemoteChannel(socket)
    val store = RemoteControlStore(context)

    val hello = channel.receive()
    require(hello.type == RemoteMessageType.HELLO && hello.version == REMOTE_PROTOCOL_VERSION) {
      "Unsupported remote protocol"
    }
    val syncIntent = hello.mode == RemoteMode.SYNC
    // A sync device only gets to sync, and a phone only gets to control a TV that accepts it.
    val accepted = if (syncIntent) DeviceSyncStore(context).acceptIncoming else remoteControlEnabled(context)
    if (!accepted) {
      channel.send(RemoteMessage(type = RemoteMessageType.ERROR, reason = RemoteReason.UNSUPPORTED))
      return
    }
    val clientKey = hello.publicKey.fromBase64()
    val keyPair = RemoteCrypto.generateKeyPair()
    val serverKey = keyPair.public.encoded
    val shared = RemoteCrypto.sharedSecret(keyPair, RemoteCrypto.decodePublicKey(clientKey))
    val serverNonce = RemoteCrypto.randomBytes(REMOTE_NONCE_BYTES)
    val tvId = store.tvId
    val tvName = deviceName(context)
    channel.send(
      RemoteMessage(
        type = RemoteMessageType.HELLO,
        version = REMOTE_PROTOCOL_VERSION,
        publicKey = serverKey.toBase64(),
        commitment = RemoteCrypto.commitment(serverKey, clientKey, serverNonce).toBase64(),
        tvId = tvId,
        name = tvName,
      ),
    )

    val nonceMessage = channel.receive()
    require(nonceMessage.type == RemoteMessageType.NONCE) { "Expected remote nonce" }
    val clientNonce = nonceMessage.nonce.fromBase64(REMOTE_NONCE_BYTES)
    val paired =
      nonceMessage.pairId?.let { id ->
        if (syncIntent) {
          store.syncPeerByPairId(id)?.let { PairedPhone(it.pairId, it.name, it.secret) }
        } else {
          store.pairedPhone(id)
        }
      }
    var syncPeerId: String? = null
    channel.send(
      RemoteMessage(
        type = RemoteMessageType.NONCE,
        nonce = serverNonce.toBase64(),
        mode = if (paired != null) RemoteMode.RESUME else RemoteMode.PAIR,
      ),
    )
    val transcript = RemoteCrypto.transcript(clientKey, serverKey, clientNonce, serverNonce, tvId)

    if (paired != null) {
      val secret = paired.secret.fromBase64(REMOTE_SECRET_BYTES)
      val auth = channel.receive()
      val expected = RemoteCrypto.proof(secret, "client", transcript)
      if (auth.type != RemoteMessageType.AUTH || !RemoteCrypto.matches(expected, auth.proof.fromBase64())) {
        channel.send(RemoteMessage(type = RemoteMessageType.ERROR, reason = RemoteReason.UNPAIRED))
        return
      }
      channel.send(
        RemoteMessage(
          type = RemoteMessageType.AUTH,
          proof = RemoteCrypto.proof(secret, "server", transcript).toBase64(),
        ),
      )
      channel.cipher = RemoteCrypto.sessionCipher(shared, secret, transcript, server = true)
      sessions[socket] = paired.id
      if (syncIntent) syncPeerId = store.syncPeerByPairId(paired.id)?.deviceId
    } else {
      channel.cipher = RemoteCrypto.sessionCipher(shared, null, transcript, server = true)
      val device =
        hello.device
          .orEmpty()
          .trim()
          .take(MAX_NAME_LENGTH)
          .ifBlank { "Phone" }
      val peerDeviceId = hello.tvId?.takeIf { it.isNotBlank() }
      if (syncIntent && peerDeviceId == null) {
        channel.send(RemoteMessage(type = RemoteMessageType.ERROR, reason = RemoteReason.UNSUPPORTED))
        return
      }
      val remoteAddress = socket.inetAddress?.hostAddress.orEmpty()
      val lastDenied = deniedAt[remoteAddress]
      val approved =
        if (lastDenied != null && SystemClock.elapsedRealtime() - lastDenied < DENIAL_COOLDOWN_MS) {
          false
        } else {
          requestApproval(device, RemoteCrypto.pairingCode(transcript), syncIntent)
        }
      if (approved == false) deniedAt[remoteAddress] = SystemClock.elapsedRealtime()
      if (approved != true) {
        val reason = if (approved == null) RemoteReason.BUSY else RemoteReason.DENIED
        channel.send(RemoteMessage(type = RemoteMessageType.ERROR, reason = reason))
        return
      }
      val phone =
        PairedPhone(UUID.randomUUID().toString(), device, RemoteCrypto.randomBytes(REMOTE_SECRET_BYTES).toBase64())
      channel.send(
        RemoteMessage(
          type = RemoteMessageType.PAIRED,
          pairId = phone.id,
          secret = phone.secret,
          tvId = tvId,
          name = tvName,
        ),
      )
      if (syncIntent) {
        // Sync pairings go both ways, so this side keeps the secret as a peer it can also call.
        store.saveSyncPeer(SyncPeer(requireNotNull(peerDeviceId), device, phone.id, phone.secret, remoteAddress))
        syncPeerId = peerDeviceId
      } else {
        store.addPairedPhone(phone)
      }
      sessions[socket] = phone.id
      _revision.update { it + 1 }
    }

    socket.soTimeout = 0
    socket.keepAlive = true
    if (syncIntent) {
      GlobalContext.get().get<DeviceSyncManager>().serve(channel, syncPeerId)
      return
    }
    while (true) {
      val failure = TvInputDispatcher.perform(context, channel.receive())
      channel.send(RemoteMessage(type = RemoteMessageType.ACK, ok = failure == null, reason = failure))
    }
  }

  /** Blocks until the TV user answers; null when another request is already on screen. */
  private fun requestApproval(
    device: String,
    code: String,
    sync: Boolean,
  ): Boolean? {
    val decision = CompletableFuture<Boolean>()
    synchronized(lock) {
      if (pendingDecision != null || serverSocket == null) return null
      pendingDecision = decision
      _pairingRequest.value = PairingRequest(requestIds.incrementAndGet(), device, code, sync)
    }
    return try {
      decision.get(APPROVAL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    } catch (_: Exception) {
      false
    } finally {
      synchronized(lock) {
        if (pendingDecision === decision) {
          pendingDecision = null
          _pairingRequest.value = null
        }
      }
    }
  }

  private fun register(
    context: Context,
    type: String,
    servicePort: Int,
  ): NsdManager.RegistrationListener? {
    val manager = context.getSystemService(NsdManager::class.java) ?: return null
    val info =
      NsdServiceInfo().apply {
        serviceName = deviceName(context)
        serviceType = type
        port = servicePort
        setAttribute("id", RemoteControlStore(context).tvId)
      }
    val listener =
      object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit

        override fun onRegistrationFailed(
          serviceInfo: NsdServiceInfo,
          errorCode: Int,
        ) {
          Log.w(TAG, "Remote control discovery unavailable: $errorCode")
        }

        override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit

        override fun onUnregistrationFailed(
          serviceInfo: NsdServiceInfo,
          errorCode: Int,
        ) = Unit
      }
    return runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
      .map { listener }
      .getOrNull()
  }

  private fun localAddress(context: Context): String? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val network = manager.activeNetwork ?: return null
    return manager
      .getLinkProperties(network)
      ?.linkAddresses
      .orEmpty()
      .map { it.address }
      .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
      ?.hostAddress
  }

  private fun deviceName(context: Context): String = remoteDeviceName(context, "Android TV")
}
