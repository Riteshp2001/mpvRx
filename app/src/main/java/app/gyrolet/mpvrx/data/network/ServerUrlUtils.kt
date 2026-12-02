/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.data.network

import java.net.URI
import java.net.URISyntaxException

object ServerUrlUtils {
  private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

  /**
   * Determines if a host is a local network address, private IP range, Tailscale/CGNAT,
   * loopback, or single-label LAN hostname.
   */
  fun isLocalOrPrivateHost(host: String): Boolean {
    val cleanHost =
      host
        .trim()
        .removePrefix("[")
        .removeSuffix("]")
        .lowercase()
    if (cleanHost.isBlank()) return false

    if (cleanHost == "localhost" || cleanHost == "127.0.0.1" || cleanHost == "::1") {
      return true
    }

    if (cleanHost.endsWith(".local") ||
      cleanHost.endsWith(".lan") ||
      cleanHost.endsWith(".home") ||
      cleanHost.endsWith(".internal")
    ) {
      return true
    }

    // Single-label hostnames without a dot (e.g. "homeserver", "truenas", "raspberrypi")
    if (!cleanHost.contains(".")) {
      return true
    }

    // Check IPv4
    val match = IPV4_REGEX.matchEntire(cleanHost)
    if (match != null) {
      val (p1Str, p2Str, p3Str, p4Str) = match.destructured
      val p1 = p1Str.toIntOrNull() ?: return false
      val p2 = p2Str.toIntOrNull() ?: return false
      val p3 = p3Str.toIntOrNull() ?: return false
      val p4 = p4Str.toIntOrNull() ?: return false

      if (p1 !in 0..255 || p2 !in 0..255 || p3 !in 0..255 || p4 !in 0..255) {
        return false
      }

      // 10.0.0.0/8
      if (p1 == 10) return true
      // 172.16.0.0/12 (172.16.x.x - 172.31.x.x)
      if (p1 == 172 && p2 in 16..31) return true
      // 192.168.0.0/16
      if (p1 == 192 && p2 == 168) return true
      // 127.0.0.0/8
      if (p1 == 127) return true
      // 169.254.0.0/16 (Link-local)
      if (p1 == 169 && p2 == 254) return true
      // 100.64.0.0/10 (CGNAT / Tailscale)
      if (p1 == 100 && p2 in 64..127) return true

      // Any other raw IPv4 address (e.g. direct public IP without domain)
      return true
    }

    // IPv6 link-local or unique-local
    if (cleanHost.startsWith("fe80:") || cleanHost.startsWith("fc00:") || cleanHost.startsWith("fd00:")) {
      return true
    }

    return false
  }

  /**
   * Candidates for authenticated connections. A bare address uses HTTPS only; HTTP requires an
   * explicit scheme, even for a LAN server. A service may still be tried on its conventional port.
   */
  fun generateCandidateUrls(
    rawUrl: String,
    defaultPort: Int? = null,
  ): List<String> {
    val trimmed = rawUrl.trim().removeSuffix("/")
    if (trimmed.isBlank()) return emptyList()

    val explicit = trimmed.contains("://")
    val uri =
      try {
        URI(if (explicit) trimmed else "https://${trimmed.removePrefix("//")}")
      } catch (_: URISyntaxException) {
        return emptyList()
      }
    val scheme = uri.scheme?.lowercase()
    val host = uri.host ?: return emptyList()
    if (scheme !in setOf("http", "https") || uri.rawUserInfo != null || uri.rawQuery != null ||
      uri.rawFragment != null || (uri.port != -1 && uri.port !in 1..65535)
    ) {
      return emptyList()
    }

    val standard = "$scheme://${uri.rawAuthority}${uri.rawPath}"
    val standardPort = if (scheme == "https") 443 else 80
    if (uri.port != -1 || defaultPort == null || defaultPort !in 1..65535 ||
      defaultPort == standardPort
    ) {
      return listOf(standard)
    }

    val servicePort = "$scheme://$host:$defaultPort${uri.rawPath}"
    return if (!explicit && isLocalOrPrivateHost(host)) {
      listOf(servicePort, standard)
    } else {
      listOf(standard, servicePort)
    }
  }

  fun normalizeUrl(
    rawUrl: String,
    defaultPort: Int? = null,
  ): String = generateCandidateUrls(rawUrl, defaultPort).firstOrNull() ?: rawUrl.trim()

  /**
   * Returns a dynamic hint for the UI describing how the connection will be attempted.
   */
  fun getConnectionHint(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.startsWith("http://", ignoreCase = true)) {
      return "Using unencrypted HTTP. Use only on a trusted network."
    }
    if (trimmed.startsWith("https://", ignoreCase = true)) {
      return "Using secure HTTPS connection"
    }
    return "Using HTTPS by default. Enter http:// explicitly for an HTTP-only server."
  }
}
