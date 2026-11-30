/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.content.Intent
import java.util.UUID

/**
 * Process-local proof that a playback intent was created by mpvRx itself.
 *
 * `PlayerActivity` is exported so other apps can open media, but a caller-supplied
 * `local_media_path` must never be able to select a file inside the app's private
 * storage (notably the PIN-protected Secure Folder). The proof is generated at process
 * start, is never persisted and is never exposed to another app, so an external
 * caller cannot forge it.
 */
internal object PlaybackIntentAuth {
  private const val EXTRA_ORIGIN_PROOF = "mpvrx_playback_origin_proof"
  private val proof: String = UUID.randomUUID().toString()

  fun tag(intent: Intent): Intent = intent.putExtra(EXTRA_ORIGIN_PROOF, proof)

  fun isInternal(intent: Intent): Boolean = proof == intent.getStringExtra(EXTRA_ORIGIN_PROOF)
}
