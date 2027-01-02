/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.clipboard

import app.gyrolet.mpvrx.preferences.BrowserPreferences
import app.gyrolet.mpvrx.preferences.preference.LEGACY_CLIPBOARD_LINK_KEY
import app.gyrolet.mpvrx.preferences.preference.isRetiredPreference
import app.gyrolet.mpvrx.sync.SyncSettingsFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
  fun cancelOnlyDeduplicatesInTheCurrentProcess() {
    val url = "https://example.com/video.mp4?token=synthetic-only"
    val session = ClipboardLinkDetector.PromptSession()
    assertEquals(url, session.offer(enabled = true) { url })
    // Cancel discards the offered URL; the session keeps only an in-memory fingerprint.
    assertNull(session.offer(enabled = true) { url })
    val newProcess = ClipboardLinkDetector.PromptSession()
    assertEquals(url, newProcess.offer(enabled = true) { url })
    assertEquals("https://example.com/other.mp4", session.offer(enabled = true) { "https://example.com/other.mp4" })
  }

  @Test
  fun disabledSuggestionDoesNotReadClipboard() {
    val session = ClipboardLinkDetector.PromptSession()
    var reads = 0
    assertNull(
      session.offer(enabled = false) {
        reads++
        "https://example.com/video.mp4"
      },
    )
    assertEquals(0, reads)
  }

  @Test
  fun originLabelNeverShowsCredentialsOrTokenizedPath() {
    val candidate = "https://user:pass@example.com:8443/private-token/video.m3u8?token=abc#secret"
    assertEquals(candidate, ClipboardLinkDetector.detect(candidate))
    assertEquals("https://example.com:8443", ClipboardLinkDetector.displayOrigin(candidate))
    assertEquals("http://[::1]:8080", ClipboardLinkDetector.displayOrigin("http://[::1]:8080/path"))
  }

  @Test
  fun legacyClipboardUrlNeverTravelsInBackupOrSyncRegardlessOfCredentialConsent() {
    assertTrue(isRetiredPreference(LEGACY_CLIPBOARD_LINK_KEY))
    assertFalse(SyncSettingsFilter.isSyncable(LEGACY_CLIPBOARD_LINK_KEY, includeSecrets = false))
    assertFalse(SyncSettingsFilter.isSyncable(LEGACY_CLIPBOARD_LINK_KEY, includeSecrets = true))
    assertFalse(isRetiredPreference("show_folder_path"))
    assertTrue(SyncSettingsFilter.isSyncable("show_folder_path", includeSecrets = false))
  }

  @Test
  fun clipboardOptInIsLocalToTheDevice() {
    assertFalse(SyncSettingsFilter.isSyncable(BrowserPreferences.SUGGEST_CLIPBOARD_LINKS_KEY, includeSecrets = false))
    assertFalse(SyncSettingsFilter.isSyncable(BrowserPreferences.SUGGEST_CLIPBOARD_LINKS_KEY, includeSecrets = true))
  }
}
