// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.net.Inet4Address

private const val MAX_DEVICE_NAME_LENGTH = 40

/** The name this device shows to others: the user-set device name, else the model. */
internal fun remoteDeviceName(
  context: Context,
  fallback: String,
): String =
  (
    Settings.Global
      .getString(context.contentResolver, Settings.Global.DEVICE_NAME)
      ?.takeIf { it.isNotBlank() }
      ?: Build.MODEL.orEmpty().ifBlank { fallback }
  ).take(MAX_DEVICE_NAME_LENGTH)

/** One MPVRX device found on the network. */
internal data class RemoteService(
  val name: String,
  val host: String,
  val port: Int,
  val deviceId: String?,
)

/** MPVRX devices advertised under [serviceType]; resolution is serialized for the API 26 resolver. */
@Suppress("DEPRECATION")
internal fun discoverRemoteServices(
  context: Context,
  serviceType: String,
): Flow<List<RemoteService>> =
  callbackFlow {
    val manager = context.getSystemService(NsdManager::class.java)
    if (manager == null) {
      trySend(emptyList())
      awaitClose()
      return@callbackFlow
    }
    val handler = Handler(Looper.getMainLooper())
    val results = linkedMapOf<String, RemoteService>()
    val pending = ArrayDeque<NsdServiceInfo>()
    var resolving = false
    var closed = false
    val multicastLock =
      if (Build.VERSION.SDK_INT < 34) {
        context.getSystemService(WifiManager::class.java)?.createMulticastLock("mpvrx-remote-discovery")?.apply {
          setReferenceCounted(false)
          acquire()
        }
      } else {
        null
      }

    fun resolveNext() {
      if (closed || resolving) return
      val info = pending.removeFirstOrNull() ?: return
      resolving = true
      val listener =
        object : NsdManager.ResolveListener {
          override fun onResolveFailed(
            serviceInfo: NsdServiceInfo,
            errorCode: Int,
          ) {
            handler.post {
              resolving = false
              resolveNext()
            }
          }

          override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
            handler.post {
              resolving = false
              val address =
                if (Build.VERSION.SDK_INT >= 34) {
                  serviceInfo.hostAddresses.firstOrNull { it is Inet4Address }
                    ?: serviceInfo.hostAddresses.firstOrNull()
                } else {
                  serviceInfo.host
                }
              val host = address?.hostAddress
              if (!closed && host != null && serviceInfo.port in 1..65535) {
                val attributes = serviceInfo.attributes
                results[serviceInfo.serviceName] =
                  RemoteService(
                    name = serviceInfo.serviceName,
                    host = host,
                    port = serviceInfo.port,
                    deviceId = attributes["id"]?.toString(Charsets.UTF_8),
                  )
                trySend(results.values.distinctBy { it.host to it.port })
              }
              resolveNext()
            }
          }
        }
      try {
        manager.resolveService(info, listener)
      } catch (_: RuntimeException) {
        resolving = false
        handler.post { resolveNext() }
      }
    }

    val discoveryListener =
      object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit

        override fun onDiscoveryStopped(serviceType: String) = Unit

        override fun onStartDiscoveryFailed(
          serviceType: String,
          errorCode: Int,
        ) = Unit

        override fun onStopDiscoveryFailed(
          serviceType: String,
          errorCode: Int,
        ) = Unit

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
          handler.post {
            if (!closed && pending.size < MAX_PENDING_RESOLVES) {
              pending.addLast(serviceInfo)
              resolveNext()
            }
          }
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
          handler.post {
            if (results.remove(serviceInfo.serviceName) !=
              null
            ) {
              trySend(results.values.distinctBy { it.host to it.port })
            }
          }
        }
      }

    trySend(emptyList())
    handler.post {
      val _ =
        runCatching { manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discoveryListener) }
    }
    awaitClose {
      handler.post {
        closed = true
        pending.clear()
        val _ = runCatching { manager.stopServiceDiscovery(discoveryListener) }
        val _ = runCatching { multicastLock?.takeIf { it.isHeld }?.release() }
      }
    }
  }

private const val MAX_PENDING_RESOLVES = 16
