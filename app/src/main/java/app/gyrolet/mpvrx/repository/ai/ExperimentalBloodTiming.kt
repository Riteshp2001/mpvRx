// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import android.os.Build
import android.os.Process
import androidx.annotation.Keep
import app.gyrolet.mpvrx.BuildConfig

/** Debug-only, manually provisioned native timing backend. Release builds always use Kotlin. */
internal object ExperimentalBloodTiming {
  private val supported by lazy {
    BuildConfig.DEBUG &&
      Build.VERSION.SDK_INT >= 28 &&
      Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" &&
      Process.is64Bit() &&
      try {
        System.loadLibrary("mpvrx_blood")
        System.loadLibrary("mpvrx_blood_bridge")
        true
      } catch (_: LinkageError) {
        false
      } catch (_: SecurityException) {
        false
      }
  }

  @Volatile private var disabled = false

  fun clip(
    segments: List<SpeechSegment>,
    duration: Long,
  ): LongArray? {
    // Small batches do not amortize the JNI boundary. Avoid allocation without a loaded backend.
    if (duration < 0 || segments.size !in 128..524288 || disabled || !supported) return null
    val timings = LongArray(segments.size * 2)
    segments.forEachIndexed { index, segment ->
      timings[index * 2] = segment.startMs
      timings[index * 2 + 1] = segment.endMs
    }
    val ok =
      try {
        BloodTimingNative.clip(timings, duration)
      } catch (_: LinkageError) {
        false
      }
    if (ok) return timings
    disabled = true
    return null
  }
}

@Keep
internal object BloodTimingNative {
  external fun clip(times: LongArray, duration: Long): Boolean
}
