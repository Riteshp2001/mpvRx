// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.remote

import java.net.Socket

internal enum class HandshakeFailure {
  Unreachable,
  Denied,
  Busy,
  Verification,

  /** The other device does not accept this kind of connection, e.g. sync is switched off there. */
  Unsupported,

  /** The caller stopped waiting, e.g. a newer session replaced this one. */
  Cancelled,
}

internal sealed interface HandshakeResult {
  class Ready(
    val channel: RemoteChannel,
    val peerId: String,
    val peerName: String,
  ) : HandshakeResult

  class Failed(
    val failure: HandshakeFailure,
  ) : HandshakeResult
}

/**
 * Client side of the handshake for device sync, the same protocol the phone remote speaks to a TV.
 * A first connection is approved on the other device by comparing a six-digit code; later ones
 * prove the stored pairing secret. The pairing is stored as a [SyncPeer], apart from the phone
 * remote's TV pairings, so the two never share secrets.
 */
internal class RemoteClientHandshake(
  private val store: RemoteControlStore,
  private val deviceName: String,
) {
  /**
   * Blocks on [socket], which must already be connected. [onApproval] is called with the code the
   * other user must confirm; it returns false to give up, e.g. because the session was replaced.
   */
  fun run(
    socket: Socket,
    host: String,
    port: Int,
    label: String,
    onApproval: (peerName: String, code: String) -> Boolean,
  ): HandshakeResult {
    socket.soTimeout = HANDSHAKE_TIMEOUT_MS
    socket.tcpNoDelay = true
    val channel = RemoteChannel(socket)

    val keyPair = RemoteCrypto.generateKeyPair()
    val clientKey = keyPair.public.encoded
    channel.send(
      RemoteMessage(
        type = RemoteMessageType.HELLO,
        version = REMOTE_PROTOCOL_VERSION,
        publicKey = clientKey.toBase64(),
        device = deviceName,
        // Sync pairings are symmetric, so the other side needs to know which device this is.
        tvId = store.tvId,
        mode = RemoteMode.SYNC,
      ),
    )
    val hello = channel.receive()
    if (hello.type == RemoteMessageType.ERROR) {
      val unsupported = hello.reason == RemoteReason.UNSUPPORTED
      return failed(if (unsupported) HandshakeFailure.Unsupported else HandshakeFailure.Unreachable)
    }
    if (hello.type != RemoteMessageType.HELLO || hello.version != REMOTE_PROTOCOL_VERSION) {
      return failed(HandshakeFailure.Unreachable)
    }
    val serverKey = hello.publicKey.fromBase64()
    val commitment = hello.commitment.fromBase64()
    val peerId = hello.tvId?.takeIf { it.isNotBlank() } ?: return failed(HandshakeFailure.Unreachable)
    val peerName =
      hello.name
        ?.trim()
        ?.take(MAX_NAME_LENGTH)
        ?.takeIf { it.isNotBlank() } ?: label
    val saved = store.syncPeer(peerId)

    val clientNonce = RemoteCrypto.randomBytes(REMOTE_NONCE_BYTES)
    channel.send(RemoteMessage(type = RemoteMessageType.NONCE, nonce = clientNonce.toBase64(), pairId = saved?.pairId))
    val nonceReply = channel.receive()
    if (nonceReply.type != RemoteMessageType.NONCE) return failed(HandshakeFailure.Unreachable)
    val serverNonce = nonceReply.nonce.fromBase64(REMOTE_NONCE_BYTES)
    // The other device committed to its nonce before seeing ours, so the pairing code cannot be steered.
    if (!RemoteCrypto.matches(RemoteCrypto.commitment(serverKey, clientKey, serverNonce), commitment)) {
      return failed(HandshakeFailure.Verification)
    }
    val transcript = RemoteCrypto.transcript(clientKey, serverKey, clientNonce, serverNonce, peerId)
    val shared = RemoteCrypto.sharedSecret(keyPair, RemoteCrypto.decodePublicKey(serverKey))

    if (nonceReply.mode == RemoteMode.RESUME && saved != null) {
      val secret = saved.secret.fromBase64(REMOTE_SECRET_BYTES)
      channel.send(
        RemoteMessage(
          type = RemoteMessageType.AUTH,
          proof = RemoteCrypto.proof(secret, "client", transcript).toBase64(),
        ),
      )
      val auth = channel.receive()
      val expected = RemoteCrypto.proof(secret, "server", transcript)
      if (auth.type != RemoteMessageType.AUTH || !RemoteCrypto.matches(expected, auth.proof.fromBase64())) {
        return failed(HandshakeFailure.Verification)
      }
      channel.cipher = RemoteCrypto.sessionCipher(shared, secret, transcript, server = false)
      store.saveSyncPeer(saved.copy(name = peerName, host = host, port = port))
    } else {
      // A pairing is replaced only after the other device approves a new one, so a spoofed device cannot erase it.
      channel.cipher = RemoteCrypto.sessionCipher(shared, null, transcript, server = false)
      if (!onApproval(peerName, RemoteCrypto.pairingCode(transcript))) return failed(HandshakeFailure.Cancelled)
      socket.soTimeout = APPROVAL_TIMEOUT_MS
      val reply = channel.receive()
      if (reply.type == RemoteMessageType.ERROR) {
        return failed(
          when (reply.reason) {
            RemoteReason.BUSY -> HandshakeFailure.Busy
            RemoteReason.UNSUPPORTED -> HandshakeFailure.Unsupported
            else -> HandshakeFailure.Denied
          },
        )
      }
      val pairId = reply.pairId?.takeIf { it.isNotBlank() }
      if (reply.type != RemoteMessageType.PAIRED || pairId == null) return failed(HandshakeFailure.Verification)
      val secret = reply.secret.fromBase64(REMOTE_SECRET_BYTES).toBase64()
      store.saveSyncPeer(SyncPeer(peerId, peerName, pairId, secret, host, port))
    }

    socket.soTimeout = 0
    socket.keepAlive = true
    return HandshakeResult.Ready(channel, peerId, peerName)
  }

  private fun failed(failure: HandshakeFailure): HandshakeResult = HandshakeResult.Failed(failure)

  private companion object {
    const val HANDSHAKE_TIMEOUT_MS = 10_000

    // The other device waits 60 s for its user; allow for the network on top.
    const val APPROVAL_TIMEOUT_MS = 75_000
    const val MAX_NAME_LENGTH = 40
  }
}
