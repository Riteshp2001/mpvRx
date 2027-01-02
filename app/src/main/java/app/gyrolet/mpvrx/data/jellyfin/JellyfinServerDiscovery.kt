/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.data.jellyfin

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class DiscoveredJellyfinServer(
  val id: String,
  val name: String,
  val address: String,
)

@Immutable
data class JellyfinDiscoveryState(
  val servers: List<DiscoveredJellyfinServer> = emptyList(),
  val isScanning: Boolean = false,
)

/**
 * Foreground-only Jellyfin UDP local network discovery (port 7359).
 * Sends "Who is JellyfinServer?" to broadcast addresses across active Wi-Fi/Ethernet networks
 * and emits parsed server announcements as they arrive.
 */
class JellyfinServerDiscovery(
  context: Context,
) {
  private val appContext = context.applicationContext
  private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)
  private val json = Json { ignoreUnknownKeys = true }

  private companion object {
    const val DISCOVERY_PORT = 7359
    const val DISCOVERY_MESSAGE = "Who is JellyfinServer?"
    const val SCAN_DURATION_SECONDS = 5L
    const val REBROADCAST_INTERVAL_SECONDS = 2L
    const val RECEIVE_TIMEOUT_MS = 500
    const val MAX_SERVERS = 32
    const val BUFFER_SIZE = 4096
  }

  @Suppress("DEPRECATION")
  fun discover(): Flow<JellyfinDiscoveryState> =
    channelFlow {
      send(JellyfinDiscoveryState(isScanning = true))

      val discovered = ConcurrentHashMap<String, DiscoveredJellyfinServer>()
      val multicastLock =
        runCatching {
          appContext
            .getSystemService(WifiManager::class.java)
            ?.createMulticastLock("mpvrx-jellyfin-discovery")
            ?.apply {
              setReferenceCounted(false)
              acquire()
            }
        }.getOrNull()

      try {
        val networks =
          runCatching {
            connectivityManager?.allNetworks.orEmpty().filter { network ->
              val caps = connectivityManager?.getNetworkCapabilities(network)
              caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            }
          }.getOrDefault(emptyList())

        val scanNetworks: List<Network?> = networks.ifEmpty { listOf(null) }
        val broadcastTargets = resolveBroadcastAddresses()
        val messageBytes = DISCOVERY_MESSAGE.toByteArray(Charsets.UTF_8)

        coroutineScope {
          scanNetworks.forEach { network ->
            launch(Dispatchers.IO) {
              scanNetwork(network, broadcastTargets, messageBytes) { server ->
                val key = server.id.ifBlank { server.address.lowercase() }
                if (discovered.size < MAX_SERVERS && discovered.putIfAbsent(key, server) == null) {
                  val snapshot = discovered.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                  trySend(JellyfinDiscoveryState(servers = snapshot, isScanning = true))
                }
              }
            }
          }
        }
      } finally {
        runCatching {
          if (multicastLock?.isHeld == true) {
            multicastLock.release()
          }
        }
      }

      val finalSnapshot = discovered.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
      send(JellyfinDiscoveryState(servers = finalSnapshot, isScanning = false))
    }

  private suspend fun scanNetwork(
    network: Network?,
    targets: List<InetAddress>,
    messageBytes: ByteArray,
    onServer: (DiscoveredJellyfinServer) -> Unit,
  ) {
    try {
      DatagramSocket().use { socket ->
        network?.bindSocket(socket)
        socket.broadcast = true
        socket.soTimeout = RECEIVE_TIMEOUT_MS

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(SCAN_DURATION_SECONDS)
        var nextSendNanos = 0L
        val buffer = ByteArray(BUFFER_SIZE)

        while (currentCoroutineContext().isActive && System.nanoTime() < deadlineNanos) {
          val now = System.nanoTime()
          if (now >= nextSendNanos) {
            targets.forEach { target ->
              runCatching {
                socket.send(DatagramPacket(messageBytes, messageBytes.size, target, DISCOVERY_PORT))
              }
            }
            nextSendNanos = now + TimeUnit.SECONDS.toNanos(REBROADCAST_INTERVAL_SECONDS)
          }

          val packet = DatagramPacket(buffer, buffer.size)
          try {
            socket.receive(packet)
          } catch (_: SocketTimeoutException) {
            continue
          }

          val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
          parseDiscoveryResponse(payload, packet.address)?.let(onServer)
        }
      }
    } catch (_: Exception) {
      // Discovery may be unavailable on restricted devices or networks; manual entry stays available.
    }
  }

  private fun parseDiscoveryResponse(
    payload: String,
    senderAddress: InetAddress?,
  ): DiscoveredJellyfinServer? =
    runCatching {
      val obj = json.parseToJsonElement(payload).jsonObject
      val rawAddress =
        obj["Address"]
          ?.jsonPrimitive
          ?.contentOrNull
          ?.trim()
          .orEmpty()
      val endpointAddress =
        obj["EndpointAddress"]
          ?.jsonPrimitive
          ?.contentOrNull
          ?.trim()
          .orEmpty()
      val candidate =
        when {
          rawAddress.isNotBlank() -> rawAddress.trimEnd('/')
          endpointAddress.isNotBlank() -> endpointAddress.trimEnd('/')
          senderAddress?.hostAddress != null -> "http://${senderAddress.hostAddress}:8096"
          else -> return@runCatching null
        }
      val address = normalizeDiscoveredAddress(candidate, senderAddress) ?: return@runCatching null
      val name =
        obj["Name"]
          ?.jsonPrimitive
          ?.contentOrNull
          ?.trim()
          .orEmpty()
          .ifBlank { "Jellyfin Server" }
      val id =
        obj["Id"]
          ?.jsonPrimitive
          ?.contentOrNull
          ?.trim()
          .orEmpty()
      DiscoveredJellyfinServer(
        id = id,
        name = name,
        address = address,
      )
    }.getOrNull()

  private fun normalizeDiscoveredAddress(
    raw: String,
    senderAddress: InetAddress?,
  ): String? {
    val withScheme =
      if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
        raw
      } else {
        "http://$raw"
      }
    val uri = runCatching { URI(withScheme) }.getOrNull()
    val host = uri?.host ?: senderAddress?.hostAddress ?: return null
    val scheme = uri?.scheme?.lowercase() ?: "http"
    val explicitPort = uri?.port ?: -1
    val port =
      when {
        explicitPort > 0 -> explicitPort
        scheme == "http" -> 8096
        else -> null
      }
    val path = uri?.rawPath?.trimEnd('/').orEmpty()
    val formattedHost = if (':' in host && !host.startsWith('[')) "[$host]" else host
    val portSuffix = if (port != null) ":$port" else ""
    return "$scheme://$formattedHost$portSuffix$path"
  }

  private fun resolveBroadcastAddresses(): List<InetAddress> {
    val addresses = LinkedHashSet<InetAddress>()
    runCatching { addresses += InetAddress.getByName("255.255.255.255") }
    runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
      while (interfaces.hasMoreElements()) {
        val networkInterface = interfaces.nextElement()
        if (!networkInterface.isUp || networkInterface.isLoopback) continue
        networkInterface.interfaceAddresses.forEach { interfaceAddress ->
          val broadcast = interfaceAddress.broadcast
          if (broadcast is Inet4Address) {
            addresses += broadcast
          }
        }
      }
    }
    return addresses.toList()
  }
}
