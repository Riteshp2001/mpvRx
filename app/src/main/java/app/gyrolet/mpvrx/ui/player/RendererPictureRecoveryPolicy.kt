// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

/** Only rebuild the current picture when seeking cannot strand a live/uncached network stream. */
internal object RendererPictureRecoveryPolicy {
  fun isLocalSource(path: String?): Boolean {
    if (path.isNullOrBlank()) return false
    return path.startsWith('/') || path.startsWith("file://", ignoreCase = true) ||
      path.startsWith("fd://", ignoreCase = true)
  }

  // A local media-store file does not need a kept video decoder to preserve a remote cache.
  // Arbitrary content providers may be backed by the network, even when mpv reads an fd.
  fun localLibrarySource(path: String?, originalUri: String?): Boolean =
    isLocalSource(path) && (isLocalSource(originalUri) || originalUri?.startsWith("content://media/") == true)

  fun suspendLocalVp9OnLoss(
    codec: String?,
    local: Boolean,
    seekable: Boolean,
    playing: Boolean,
    surfaceLost: Boolean,
    directHardware: Boolean,
  ): Boolean =
    (codec.equals("vp9", ignoreCase = true) || codec.equals("vp09", ignoreCase = true)) &&
      local && seekable && playing && surfaceLost && directHardware

  // The profile warning is common even on successful VP9 MediaCodec loads. It is not a
  // terminal failure. A desync warning shortly after a resumed local Embed load is stronger
  // evidence of a broken reference chain, but still warrants only one safe picture resync.
  fun vp9MediaCodecProfileWarning(prefix: String, text: String): Boolean =
    prefix.startsWith("ffmpeg/video") &&
      text.contains("vp9_mediacodec: Unsupported or unknown profile")

  fun audioVideoDesyncWarning(prefix: String, text: String): Boolean =
    prefix == "cplayer" && text.contains("Audio/Video desynchronisation detected!")

  data class EmbedResumeEvidence(
    val generation: Long,
    val surfaceToken: Long,
    val revision: Long,
    val warningAtMs: Long,
  ) {
    fun matches(generation: Long, surfaceToken: Long, revision: Long, nowMs: Long): Boolean =
      this.generation == generation && this.surfaceToken == surfaceToken && this.revision == revision &&
        nowMs - warningAtMs in 0L..5_000L
  }

  fun mayResyncResumedEmbedVp9(
    codec: String?,
    local: Boolean,
    seekable: Boolean,
    renderer: String?,
    hwdec: String?,
    resumedAt: Double,
    configured: Boolean,
  ): Boolean =
    (codec.equals("vp9", ignoreCase = true) || codec.equals("vp09", ignoreCase = true)) &&
      local && seekable && renderer == "mediacodec_embed" && hwdec == "mediacodec" &&
      resumedAt.isFinite() && resumedAt > 0.0 && configured

  enum class Recovery { SKIP, WAIT, SEEK }

  fun recovery(
    position: Double?,
    seekable: Boolean,
    seeking: Boolean,
    waitingForCache: Boolean,
    eof: Boolean,
    realVideo: Boolean,
    local: Boolean,
    cached: Boolean,
  ): Recovery {
    if (waitingForCache || target(position, seekable, false, eof, realVideo, local, cached) == null) {
      return Recovery.SKIP
    }
    return if (seeking) Recovery.WAIT else Recovery.SEEK
  }

  fun target(
    position: Double?,
    seekable: Boolean,
    busy: Boolean,
    eof: Boolean,
    realVideo: Boolean,
    local: Boolean,
    cached: Boolean,
  ): Double? {
    if (!seekable || busy || eof || !realVideo || (!local && !cached)) return null
    return position?.takeIf { it.isFinite() && it >= 0.0 }
  }
}
