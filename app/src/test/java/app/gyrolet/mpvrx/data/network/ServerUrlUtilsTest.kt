// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.data.network

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerUrlUtilsTest {
  @Test
  fun bareAddressesNeverOfferCleartextAuthentication() {
    assertEquals(
      listOf("https://media.local:8096/jellyfin", "https://media.local/jellyfin"),
      ServerUrlUtils.generateCandidateUrls("media.local/jellyfin", defaultPort = 8096),
    )
    assertEquals(
      listOf("https://media.example.test", "https://media.example.test:8096"),
      ServerUrlUtils.generateCandidateUrls("media.example.test", defaultPort = 8096),
    )
  }

  @Test
  fun explicitHttpKeepsTheProxyPathWhenTryingTheServicePort() {
    assertEquals(
      listOf("http://[::1]/media", "http://[::1]:8096/media"),
      ServerUrlUtils.generateCandidateUrls("http://[::1]/media", defaultPort = 8096),
    )
  }
}
