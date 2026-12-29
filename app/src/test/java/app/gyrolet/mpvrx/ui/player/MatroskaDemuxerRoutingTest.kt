// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatroskaDemuxerRoutingTest {
  private fun item(
    uri: String = "file:///storage/emulated/0/Movies/episode.mkv",
    playable: String = uri,
    title: String? = null,
    mime: String? = null,
  ) = PlaybackItem(stableId = "id", originalUri = uri, playableUri = playable, title = title, mimeType = mime)

  private fun forcesLavf(
    item: PlaybackItem,
    loadUri: String = item.playableUri,
    hwdec: String? = "auto-safe",
    mpvConf: String? = "",
  ) = MatroskaDemuxerRouting.shouldForceLavf(item, loadUri, hwdec, mpvConf)

  @Test
  fun matroskaVideoMimeForcesLavf() {
    assertTrue(forcesLavf(item(mime = "video/x-matroska")))
    assertTrue(forcesLavf(item(mime = "video/webm")))
  }

  @Test
  fun matroskaExtensionOnLoadUriForcesLavf() {
    assertTrue(forcesLavf(item(uri = "file:///tmp/movie.mkv", mime = null)))
    assertTrue(forcesLavf(item(uri = "file:///tmp/MOVIE.MKV", mime = null)))
    assertTrue(forcesLavf(item(uri = "file:///tmp/movie.mk3d", mime = null)))
    assertTrue(forcesLavf(item(uri = "file:///tmp/movie.webm", mime = null)))
  }

  @Test
  fun originalUriNameResolvesNamelessLoadUris() {
    // content:// files are handed to mpv as fd:// descriptors that lost the name.
    val item = item(uri = "content://media/42", playable = "fd://27", title = "episode.mkv", mime = null)
    assertTrue(forcesLavf(item, loadUri = "fd://27"))
  }

  @Test
  fun snifferMatroskaMimeResolvesNamelessLoadUris() {
    // MediaStore resolves content:// types from the file magic, not the name.
    val item = item(uri = "content://media/42", playable = "fd://27", mime = "video/x-matroska")
    assertTrue(forcesLavf(item, loadUri = "fd://27"))
  }

  @Test
  fun nonMatroskaSourcesKeepTheDemuxerChoice() {
    assertFalse(forcesLavf(item(uri = "file:///tmp/movie.mp4")))
    assertFalse(forcesLavf(item(uri = "file:///tmp/movie.avi")))
    assertFalse(forcesLavf(item(uri = "https://example.com/stream.m3u8")))
  }

  @Test
  fun audioAndSubtitleMatroskaNamesStayOnDemuxMkv() {
    // No video track exists to wedge a decoder.
    assertFalse(forcesLavf(item(uri = "file:///tmp/album.mka")))
    assertFalse(forcesLavf(item(uri = "file:///tmp/subs.mks")))
  }

  @Test
  fun softwareDecodingKeepsDemuxMkv() {
    assertFalse(forcesLavf(item(mime = "video/x-matroska"), hwdec = "no"))
    assertFalse(forcesLavf(item(mime = "video/x-matroska"), hwdec = "No"))
  }

  @Test
  fun unreadableHwdecStillGetsTheProbeFlushOut() {
    assertTrue(forcesLavf(item(mime = "video/x-matroska"), hwdec = null))
    assertTrue(forcesLavf(item(mime = "video/x-matroska"), hwdec = "mediacodec"))
    assertTrue(forcesLavf(item(mime = "video/x-matroska"), hwdec = "auto"))
  }

  @Test
  fun explicitDemuxerInMpvConfIsRespected() {
    assertFalse(forcesLavf(item(mime = "video/x-matroska"), mpvConf = "demuxer=mkv"))
    assertFalse(forcesLavf(item(mime = "video/x-matroska"), mpvConf = "hwdec=no\ndemuxer = lavf\n"))
    assertFalse(
      forcesLavf(
        item(mime = "video/x-matroska"),
        mpvConf = "[my-profile]\ndemuxer=mkv",
      ),
    )
  }

  @Test
  fun commentedDemuxerLinesDoNotCount() {
    assertTrue(forcesLavf(item(mime = "video/x-matroska"), mpvConf = "# demuxer=mkv"))
  }

  @Test
  fun otherDemuxerPrefixedOptionsDoNotCount() {
    assertTrue(
      forcesLavf(
        item(mime = "video/x-matroska"),
        mpvConf = "demuxer-lavf-probesize=4MiB\ndemuxer-lavf-analyzeduration=5",
      ),
    )
    assertTrue(forcesLavf(item(mime = "video/x-matroska"), mpvConf = "demuxerfoo=1"))
  }

  @Test
  fun optionScanMatchesWholeNamesOnly() {
    assertTrue(MatroskaDemuxerRouting.mpvConfSetsOption("demuxer=lavf", "demuxer"))
    assertTrue(MatroskaDemuxerRouting.mpvConfSetsOption("\tdemuxer = mkv", "demuxer"))
    assertFalse(MatroskaDemuxerRouting.mpvConfSetsOption("demuxer-lavf-probe-info=yes", "demuxer"))
  }
}
