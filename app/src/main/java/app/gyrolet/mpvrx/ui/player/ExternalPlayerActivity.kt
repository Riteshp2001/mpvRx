// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.BadParcelableException
import android.os.Bundle
import androidx.core.net.toUri
import app.gyrolet.mpvrx.domain.torrent.normalizeTorrentSource
import app.gyrolet.mpvrx.utils.media.SharedUrlExtractor
import app.gyrolet.mpvrx.utils.storage.hasExternalDocumentGrant
import app.gyrolet.mpvrx.utils.storage.rejectExternalDocument
import app.gyrolet.mpvrx.utils.storage.sharedDocumentUri

internal const val EXTRA_EXTERNAL_MEDIA_OPEN = "external_media_open"

private val externalNetworkSchemes =
  setOf("http", "https", "rtmp", "rtmps", "rtp", "rtsp", "mms", "mmst", "mmsh", "tcp", "udp", "gopher", "sctp")

internal fun Uri.isExternalPlaybackStream(): Boolean =
  when (scheme) {
    "magnet", "torrent" -> normalizeTorrentSource(toString()) != null
    in externalNetworkSchemes -> isHierarchical && !host.isNullOrBlank()
    else -> false
  }

class ExternalPlayerActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val launch =
      try {
        playbackIntent(intent)
      } catch (_: BadParcelableException) {
        null
      }
    if (launch == null) {
      rejectExternalDocument()
      return
    }

    startActivity(launch)
    finish()
  }

  private fun playbackIntent(source: Intent): Intent? {
    val uri =
      when (source.action) {
        Intent.ACTION_VIEW -> source.data
        Intent.ACTION_SEND ->
          source.sharedDocumentUri() ?: source
            .getStringExtra(Intent.EXTRA_TEXT)
            ?.let(SharedUrlExtractor::normalizeInput)
            ?.toUri()
        else -> null
      }?.normalizeScheme() ?: return null
    val isGrantedDocument = hasExternalDocumentGrant(source, uri)
    if (!isGrantedDocument && !uri.isExternalPlaybackStream()) return null

    // Build a new intent: internal paths, queues and subtitle URIs are not part of this boundary.
    return Intent(this, PlayerActivity::class.java).apply {
      action = Intent.ACTION_VIEW
      setDataAndType(uri, source.type)
      putExtra(EXTRA_EXTERNAL_MEDIA_OPEN, true)
      if (isGrantedDocument) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      if (callingActivity != null) addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
      if (source.action == Intent.ACTION_SEND) putExtra("launch_source", "share")
      source.getStringExtra("title")?.let { putExtra("title", it) }
      source.getStringExtra("filename")?.let { putExtra("filename", it) }
      source.getIntExtra("position", -1).takeIf { it >= 0 }?.let { putExtra("position", it) }
      putExtra("return_result", source.getBooleanExtra("return_result", false))
      if (!isGrantedDocument) source.getStringArrayExtra("headers")?.let { putExtra("headers", it) }
    }
  }

}
