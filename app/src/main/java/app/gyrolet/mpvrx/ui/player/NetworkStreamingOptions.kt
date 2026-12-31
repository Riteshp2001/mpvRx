/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

/**
 * Builds libmpv/FFmpeg network streaming options for remote and loopback-proxied playback.
 *
 * Plain HTTP streams (including loopback proxies and LAN/VPN media servers such as Jellyfin)
 * disable FFmpeg keep-alive pooling (`http_persistent=0`) and enforce bounded `rw_timeout` /
 * `network-timeout` limits so idle Wi-Fi power saving or dropped sockets fail quickly and let
 * `reconnect=1` recover instead of stalling indefinitely.
 */
internal object NetworkStreamingOptions {
  const val NETWORK_TIMEOUT_SECONDS = "15"
  private const val RW_TIMEOUT_MICROSECONDS = 10_000_000L

  private const val COMMON_RECONNECT_OPTIONS =
    "rw_timeout=$RW_TIMEOUT_MICROSECONDS," +
      "reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1," +
      "reconnect_delay_max=5,reconnect_max_retries=5,reconnect_delay_total_max=20"

  const val DEMUXER_LAVF_OPTIONS = "http_persistent=0,$COMMON_RECONNECT_OPTIONS"

  /**
   * Returns FFmpeg `stream-lavf-o` options for [playableUri], disabling persistent HTTP
   * keep-alive pooling on plain `http://` URLs where stale sockets stall range seeks.
   */
  fun streamLavfOptions(playableUri: String): String {
    val disableKeepAlive = playableUri.startsWith("http://", ignoreCase = true)
    val prefix = if (disableKeepAlive) "http_persistent=0," else ""
    return prefix +
      "rw_timeout=$RW_TIMEOUT_MICROSECONDS," +
      "reconnect=1,reconnect_on_network_error=1,reconnect_on_http_error=5xx," +
      "reconnect_streamed=1,reconnect_delay_max=5,reconnect_max_retries=5,reconnect_delay_total_max=20"
  }
}
