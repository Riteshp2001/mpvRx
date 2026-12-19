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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class DiscoveredJellyfinServer(
  val id: String,
  val name: String,
  val address: String,
)

data class JellyfinDiscoveryState(
  val servers: List<DiscoveredJellyfinServer> = emptyList(),
  val isScanning: Boolean = false,
  val unavailable: Boolean = false,
)

/**
 * Foreground UDP broadcast discovery for Jellyfin servers on the local network (port 7359).
 */
class JellyfinServerDiscovery(
  context: Context,
) {
  private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)

  @Suppress("DEPRECATION") // allNetworks has no synchronous replacement for one-shot LAN scans.
  fun discover(): Flow<JellyfinDiscoveryState> =
    callbackFlow {
      trySend(JellyfinDiscoveryState(isScanning = true))
      val networks =
        runCatching {
          manager?.allNetworks.orEmpty().filter { network ->
            val caps = manager?.getNetworkCapabilities(network)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
              caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
          }
        }.getOrDefault(emptyList())
      val scanNetworks: List<Network?> = networks.ifEmpty { listOf(null) }
      val lock = Any()
      val discovered = LinkedHashMap<String, DiscoveredJellyfinServer>()
      val seenAddresses = HashSet<String>()
      val failedCount = AtomicInteger(0)

      val scanJob =
        launch(Dispatchers.IO) {
          coroutineScope {
            scanNetworks.forEach { network ->
              launch(Dispatchers.IO) {
                val ok =
                  scanNetwork(
                    network = network,
                    serverCount = { synchronized(lock) { discovered.size } },
                    onServer = { server ->
                      val snapshot =
                        synchronized(lock) {
                          val normalizedAddress = server.address.lowercase()
                          if (
                            server.id in discovered ||
                            normalizedAddress in seenAddresses ||
                            discovered.size >= MAX_SERVERS
                          ) {
                            return@synchronized null
                          }
                          discovered[server.id] = server
                          seenAddresses.add(normalizedAddress)
                          discovered.values.toList()
                        }
                      if (snapshot != null) {
                        trySend(JellyfinDiscoveryState(servers = snapshot, isScanning = true, unavailable = false))
                      }
                    },
                  )
                if (!ok) {
                  failedCount.incrementAndGet()
                }
              }
            }
          }
          val finalServers = synchronized(lock) { discovered.values.toList() }
          val allFailed = failedCount.get() >= scanNetworks.size
          trySend(
            JellyfinDiscoveryState(
              servers = finalServers,
              isScanning = false,
              unavailable = allFailed && finalServers.isEmpty(),
            ),
          )
          close()
        }

      awaitClose {
        scanJob.cancel()
      }
    }

  private suspend fun scanNetwork(
    network: Network?,
    serverCount: () -> Int,
    onServer: (DiscoveredJellyfinServer) -> Unit,
  ): Boolean =
    try {
      val targets = broadcastTargets(network)
      val message = DISCOVERY_MESSAGE.toByteArray(Charsets.UTF_8)
      DatagramSocket().use { socket ->
        network?.bindSocket(socket)
        socket.broadcast = true
        socket.soTimeout = RECEIVE_TIMEOUT_MS
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SCAN_DURATION_MS)
        var nextBroadcast = 0L
        val buffer = ByteArray(MAX_RESPONSE_BYTES)
        while (currentCoroutineContext().isActive && System.nanoTime() < end && serverCount() < MAX_SERVERS) {
          val now = System.nanoTime()
          if (now >= nextBroadcast) {
            targets.forEach { target ->
              val _ =
                runCatching {
                  socket.send(DatagramPacket(message, message.size, target, DISCOVERY_PORT))
                }
            }
            nextBroadcast = now + TimeUnit.MILLISECONDS.toNanos(BROADCAST_INTERVAL_MS)
          }
          val packet = DatagramPacket(buffer, buffer.size)
          try {
            socket.receive(packet)
          } catch (_: SocketTimeoutException) {
            continue
          }
          val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
          val server = parseDiscoveryResponse(payload, packet.address)
          if (server != null && currentCoroutineContext().isActive) {
            onServer(server)
          }
        }
      }
      true
    } catch (_: IOException) {
      false
    } catch (_: SecurityException) {
      false
    }

  private fun broadcastTargets(network: Network?): List<InetAddress> {
    val targets = LinkedHashMap<String, InetAddress>()
    val _ =
      runCatching {
        val global = InetAddress.getByName("255.255.255.255")
        global.hostAddress?.let { targets[it] = global }
      }
    if (network != null) {
      val _ =
        runCatching {
          manager?.getLinkProperties(network)?.linkAddresses.orEmpty().forEach { link ->
            val address = link.address
            val prefixLength = link.prefixLength
            if (
              address is Inet4Address &&
              !address.isLoopbackAddress &&
              !address.isLinkLocalAddress &&
              prefixLength in 1..30
            ) {
              val bytes = address.address
              val ip =
                ((bytes[0].toInt() and 0xFF) shl 24) or
                  ((bytes[1].toInt() and 0xFF) shl 16) or
                  ((bytes[2].toInt() and 0xFF) shl 8) or
                  (bytes[3].toInt() and 0xFF)
              val mask = (-1) shl (32 - prefixLength)
              val broadcast = ip or mask.inv()
              val broadcastBytes =
                byteArrayOf(
                  ((broadcast ushr 24) and 0xFF).toByte(),
                  ((broadcast ushr 16) and 0xFF).toByte(),
                  ((broadcast ushr 8) and 0xFF).toByte(),
                  (broadcast and 0xFF).toByte(),
                )
              val target = InetAddress.getByAddress(broadcastBytes)
              target.hostAddress?.let { targets[it] = target }
            }
          }
        }
    }
    return targets.values.toList()
  }

  companion object {
    const val DISCOVERY_PORT = 7359
    private const val DISCOVERY_MESSAGE = "Who is JellyfinServer?"
    private const val SCAN_DURATION_MS = 4_000L
    private const val BROADCAST_INTERVAL_MS = 1_500L
    private const val RECEIVE_TIMEOUT_MS = 400
    private const val MAX_RESPONSE_BYTES = 4_096
    private const val MAX_SERVERS = 50
    private val json = Json { ignoreUnknownKeys = true }

    internal fun parseDiscoveryResponse(
      payload: String,
      senderAddress: InetAddress?,
    ): DiscoveredJellyfinServer? {
      val obj = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
      val rawAddress = obj.stringIgnoreCase("Address")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
      val parsedUrl = rawAddress.toHttpUrlOrNull() ?: return null
      if (
        (parsedUrl.scheme != "http" && parsedUrl.scheme != "https") ||
        parsedUrl.username.isNotEmpty() ||
        parsedUrl.password.isNotEmpty() ||
        parsedUrl.query != null ||
        parsedUrl.fragment != null
      ) {
        return null
      }
      val normalizedUrl =
        if (
          parsedUrl.host == "0.0.0.0" &&
          senderAddress != null &&
          !senderAddress.isLoopbackAddress &&
          !senderAddress.isAnyLocalAddress
        ) {
          senderAddress.hostAddress?.let { senderHost ->
            parsedUrl.newBuilder().host(senderHost).build()
          } ?: parsedUrl
        } else {
          parsedUrl
        }
      val address = normalizedUrl.toString().trimEnd('/')
      val name = obj.stringIgnoreCase("Name")?.trim()?.takeIf { it.isNotEmpty() } ?: normalizedUrl.host
      val id = obj.stringIgnoreCase("Id")?.trim()?.takeIf { it.isNotEmpty() } ?: address.lowercase()
      return DiscoveredJellyfinServer(id = id, name = name, address = address)
    }

    private fun JsonObject.stringIgnoreCase(key: String): String? =
      entries
        .firstOrNull { it.key.equals(key, ignoreCase = true) }
        ?.value
        ?.runCatching { jsonPrimitive.contentOrNull }
        ?.getOrNull()
  }
}
