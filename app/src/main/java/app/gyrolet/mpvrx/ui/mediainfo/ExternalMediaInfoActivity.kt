// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.mediainfo

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import app.gyrolet.mpvrx.utils.storage.hasExternalDocumentGrant
import app.gyrolet.mpvrx.utils.storage.rejectExternalDocument
import app.gyrolet.mpvrx.utils.storage.sharedDocumentUri

class ExternalMediaInfoActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val source = intent
    val uri =
      when (source.action) {
        Intent.ACTION_VIEW -> source.data
        Intent.ACTION_SEND -> source.sharedDocumentUri()
        else -> null
      }
    if (uri == null || !hasExternalDocumentGrant(source, uri)) {
      rejectExternalDocument()
      return
    }

    startActivity(
      Intent(this, MediaInfoActivity::class.java)
        .setAction(Intent.ACTION_VIEW)
        .setDataAndType(uri, source.type)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )
    finish()
  }
}
