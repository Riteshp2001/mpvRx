/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import java.util.Locale

/**
 * Routes Matroska video loads off mpv's demux_mkv whenever a hardware decoder is in play.
 *
 * demux_mkv hands every H264 decoder init a timestamp-less x264-SEI probe packet and then
 * unconditionally flushes the codec (mpv `init_avctx`). On MediaTek Codec2 the flush races the
 * in-band SPS/PPS CSD works: the decoder logs `CSD work not found`, never returns an output
 * buffer again, and the wedged pipeline starves mpv's property queue into an ANR
 * (upstream mpv-android#1208). demux_lavf never creates the probe packet, so the flush never
 * runs; it keeps hardware decoding and preserves Matroska font attachments and the default and
 * forced track flags the subtitle selection relies on. Software decoding keeps demux_mkv, where
 * the probe's flush is harmless. An explicit `demuxer` anywhere in mpv.conf stays the documented
 * escape hatch: the per-file option would silently override it, so the load backs off instead.
 */
internal object MatroskaDemuxerRouting {
  /** Video-carrying Matroska extensions. `mka` and `mks` have no video track to wedge. */
  private val MATROSKA_VIDEO_EXTENSIONS = setOf("mkv", "mk3d", "webm")

  /**
   * Whether this load must be forced onto demux_lavf to keep mpv's demux_mkv H264 probe flush
   * away from a hardware decoder. Conservative by design: a positive answer only picks
   * demux_lavf, which is what mpv's probing resolves non-Matroska files to anyway, while a
   * negative answer leaves the pre-existing demuxer choice untouched.
   */
  fun shouldForceLavf(
    item: PlaybackItem,
    loadUri: String,
    hwdecSetting: String?,
    mpvConfText: String?,
  ): Boolean {
    if (!isLikelyMatroskaVideo(item, loadUri)) return false
    // Software decoding keeps demux_mkv: the probe's flush is harmless without MediaCodec.
    if ("no".equals(hwdecSetting?.trim(), ignoreCase = true)) return false
    return !mpvConfSetsOption(mpvConfText, "demuxer")
  }

  /**
   * Whether [loadUri] or the item's own names make this a Matroska video load. An explicit
   * Matroska video mime is decisive; otherwise any known name is enough, because a false positive
   * merely resolves the demuxer to lavf early.
   */
  fun isLikelyMatroskaVideo(
    item: PlaybackItem,
    loadUri: String,
  ): Boolean {
    val mime = item.mimeType?.lowercase(Locale.ROOT).orEmpty()
    if (mime.startsWith("video/x-matroska") || mime.startsWith("video/webm")) return true
    return sequenceOf(loadUri, item.originalUri, item.playableUri, item.title)
      .filterNotNull()
      .any { it.hasMatroskaVideoExtension() }
  }

  /**
   * Whether [mpvConfText] contains an uncommented `optionName=...` line. A `demuxer` inside a
   * profile section counts too: backing off there only restores the previous demuxer choice.
   */
  fun mpvConfSetsOption(
    mpvConfText: String?,
    optionName: String,
  ): Boolean =
    mpvConfText?.lineSequence().orEmpty().any { line ->
      val code = line.trimStart()
      !code.startsWith("#") &&
        code.startsWith(optionName) &&
        code.drop(optionName.length).trimStart().startsWith("=")
    }

  private fun String.hasMatroskaVideoExtension(): Boolean =
    substringBefore("?").substringAfterLast('.', "").lowercase(Locale.ROOT) in MATROSKA_VIDEO_EXTENSIONS
}
