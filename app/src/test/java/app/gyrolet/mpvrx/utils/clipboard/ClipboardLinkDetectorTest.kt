/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardLinkDetectorTest {
  @Test
  fun acceptsDirectStreamLinks() {
    assertEquals(
      "https://example.com/video.m3u8?token=abc",
      ClipboardLinkDetector.detect("  https://example.com/video.m3u8?token=abc\n"),
    )
    assertEquals(
      "rtsp://camera.local/stream",
      ClipboardLinkDetector.detect("rtsp://camera.local/stream"),
    )
  }

  @Test
  fun rejectsMagnetLinksWhichNeedTheTorrentPicker() {
    assertNull(
      ClipboardLinkDetector.detect(
        "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567",
      ),
    )
  }

  @Test
  fun rejectsProseAndMultiLineText() {
    assertNull(ClipboardLinkDetector.detect("Watch this: https://example.com/video.mp4"))
    assertNull(ClipboardLinkDetector.detect("https://example.com/a\nhttps://example.com/b"))
    assertNull(ClipboardLinkDetector.detect(""))
    assertNull(ClipboardLinkDetector.detect(null))
  }

  @Test
  fun rejectsNonStreamSchemesAndMalformedUrls() {
    assertNull(ClipboardLinkDetector.detect("content://media/external/video/media/42"))
    assertNull(ClipboardLinkDetector.detect("file:///sdcard/movie.mp4"))
    assertNull(ClipboardLinkDetector.detect("https://"))
    assertNull(ClipboardLinkDetector.detect("not a link"))
  }

  @Test
  fun skipsTheLinkAlreadyOffered() {
    val url = "https://example.com/video.mp4"
    assertNull(ClipboardLinkDetector.detect(url, lastOfferedUrl = url))
    assertEquals(url, ClipboardLinkDetector.detect(url, lastOfferedUrl = "https://example.com/other.mp4"))
  }
}
