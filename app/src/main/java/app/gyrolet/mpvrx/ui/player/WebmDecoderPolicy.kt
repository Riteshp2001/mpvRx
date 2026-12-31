// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

/** Avoid importing direct MediaCodec buffers into gpu-next on the affected POCO firmware. */
internal object WebmDecoderPolicy {
  fun useCopyBack(
    output: String,
    hwdec: String?,
    mime: String?,
    vararg names: String?,
  ): Boolean {
    if (output != "gpu-next") return false
    // Only override automatic selection. Explicit HW+, HW and SW choices stay in effect.
    if (hwdec != "mediacodec,mediacodec-copy,no" && hwdec != "auto") return false
    return mime?.substringBefore(';')?.trim().equals("video/webm", ignoreCase = true) ||
      names.any { it?.substringBefore('?')?.substringBefore('#')?.endsWith(".webm", ignoreCase = true) == true }
  }
}
