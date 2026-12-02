// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.utils.storage

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BadParcelableException
import android.os.Process
import androidx.core.content.IntentCompat
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.utils.logging.Log
import app.gyrolet.mpvrx.ui.components.AppToast as Toast

internal fun Intent.sharedDocumentUri(): Uri? =
  try {
    IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
  } catch (_: BadParcelableException) {
    Log.w("ExternalDocumentAccess", "Invalid shared document URI")
    null
  }

internal fun Context.hasExternalDocumentGrant(
  source: Intent,
  uri: Uri,
  mode: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION,
): Boolean {
  if (uri.scheme != ContentResolver.SCHEME_CONTENT || source.flags and mode != mode) return false
  val authority = uri.authority?.substringAfterLast('@')?.takeIf(String::isNotBlank) ?: return false
  if (authority == packageName || authority.startsWith("$packageName.")) return false
  if (packageManager.resolveContentProvider(authority, 0)?.applicationInfo?.uid == applicationInfo.uid) return false

  // Unlike checkContentUriPermissionFull, this checks explicit URI grants rather than the
  // app's own standing permissions to the provider.
  return try {
    checkUriPermission(uri, Process.myPid(), Process.myUid(), mode) == PackageManager.PERMISSION_GRANTED
  } catch (_: SecurityException) {
    Log.w("ExternalDocumentAccess", "Unable to verify external document grant")
    false
  }
}

internal fun Activity.rejectExternalDocument() {
  Log.w("ExternalDocumentAccess", "Rejected external open without an allowed URI and grant")
  Toast.error(this, getString(R.string.external_document_access_required))
  finish()
}
