/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.media.MediaCodecList
import android.media.MediaFormat

internal object DolbyVisionDirect {
  const val isBuildSupported = true

  /**
   * Whether the device has a MediaCodec decoder for Dolby Vision streams. Probed once per
   * process: enumerating MediaCodecList is comparatively expensive, and the answer cannot
   * change while the app runs. False when the probe itself fails.
   */
  val hasDolbyVisionDecoder: Boolean by lazy {
    runCatching {
      MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
        !info.isEncoder &&
          info.supportedTypes.any { type ->
            type.equals(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION, ignoreCase = true)
          }
      }
    }.getOrDefault(false)
  }

  /** Whether Dolby Vision tracks go straight to MediaCodec, which MediaCodec embed also asks for. */
  fun wantsDirectOutput(
    dolbyVisionDirect: Boolean,
    mediaCodecEmbed: Boolean,
  ): Boolean = isBuildSupported && (dolbyVisionDirect || mediaCodecEmbed)


}
