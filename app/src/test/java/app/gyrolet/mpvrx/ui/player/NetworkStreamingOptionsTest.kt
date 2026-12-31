// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkStreamingOptionsTest {
  @Test
  fun plainHttpDisablesKeepAliveAndBoundsReadTimeout() {
    val lanJellyfin =
      NetworkStreamingOptions.streamLavfOptions(
        "http://192.168.1.50:8096/Videos/123/stream?static=true",
      )
    val loopbackProxy = NetworkStreamingOptions.streamLavfOptions("http://127.0.0.1:45678/stream")

    assertTrue(lanJellyfin.contains("http_persistent=0"))
    assertTrue(lanJellyfin.contains("rw_timeout=10000000"))
    assertTrue(lanJellyfin.contains("reconnect=1"))
    assertTrue(loopbackProxy.contains("http_persistent=0"))
    assertTrue(loopbackProxy.contains("rw_timeout=10000000"))
  }

  @Test
  fun httpsRetainsKeepAliveWhileBoundingReadTimeout() {
    val httpsStream =
      NetworkStreamingOptions.streamLavfOptions(
        "https://jellyfin.example.com/Videos/123/stream?static=true",
      )

    assertFalse(httpsStream.contains("http_persistent=0"))
    assertTrue(httpsStream.contains("rw_timeout=10000000"))
    assertTrue(httpsStream.contains("reconnect=1"))
    assertTrue(httpsStream.contains("reconnect_on_http_error=5xx"))
  }

  @Test
  fun demuxerLavfOptionsIncludeTimeoutAndReconnects() {
    assertTrue(NetworkStreamingOptions.DEMUXER_LAVF_OPTIONS.contains("http_persistent=0"))
    assertTrue(NetworkStreamingOptions.DEMUXER_LAVF_OPTIONS.contains("rw_timeout=10000000"))
    assertTrue(NetworkStreamingOptions.DEMUXER_LAVF_OPTIONS.contains("reconnect_on_network_error=1"))
  }
}
