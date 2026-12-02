// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.data.audiobookshelf

import app.gyrolet.mpvrx.domain.audiobookshelf.AudiobookshelfServer
import app.gyrolet.mpvrx.domain.audiobookshelf.AudiobookshelfTrack
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudiobookshelfStreamUrlTest {
  private val client = AudiobookshelfClient(OkHttpClient(), Json)
  private val server =
    AudiobookshelfServer(
      name = "Test Books",
      serverUrl = "https://books.example.test/library",
      username = "reader",
      token = "test+token",
    )

  @Test
  fun sameOriginTracksReceiveAnEncodedTokenWithoutLosingTheirQuery() {
    for (reference in listOf("/api/audio?quality=original", "https://books.example.test:443/library/api/audio?quality=original")) {
      val url = streamUrl(reference).toHttpUrl()
      assertEquals("/library/api/audio", url.encodedPath)
      assertEquals("original", url.queryParameter("quality"))
      assertEquals(server.token, url.queryParameter("token"))
    }
  }

  @Test
  fun tracksWithADifferentHostSchemeOrPortDoNotReceiveTheToken() {
    val references =
      listOf(
        "https://cdn.example.test/audio",
        "//cdn.example.test/audio",
        "http://books.example.test/audio",
        "https://books.example.test:8443/audio",
      )
    references.forEach { reference ->
      assertNull(streamUrl(reference).toHttpUrl().queryParameter("token"))
    }
  }

  private fun streamUrl(contentUrl: String): String =
    client.getTrackStreamUrl(server, AudiobookshelfTrack(id = "track", contentUrl = contentUrl), "book")
}
