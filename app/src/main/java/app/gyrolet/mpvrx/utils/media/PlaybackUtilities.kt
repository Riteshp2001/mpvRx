// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.utils.media

import android.os.Bundle
import android.os.Parcelable
import android.system.ErrnoException
import android.system.Os
import androidx.core.os.BundleCompat
import java.util.Locale
import kotlin.math.abs

internal object PlaybackUtilities {
  val STREAM_SCHEMES =
    setOf("http", "https", "rtsp", "rtmp", "rtmps", "rtp", "mms", "mmsh", "udp", "tcp", "ftp", "sftp", "smb", "nfs", "dav", "davs", "upnp")

  fun prettyTime(seconds: Int, inverted: Boolean = false): String {
    val elapsed = abs(seconds.toLong())
    val time =
      if (elapsed < 3600) {
        String.format(Locale.ROOT, "%02d:%02d", elapsed / 60, elapsed % 60)
      } else {
        String.format(Locale.ROOT, "%d:%02d:%02d", elapsed / 3600, (elapsed / 60) % 60, elapsed % 60)
      }
    return if (inverted || seconds < 0) "-$time" else time
  }

  fun findRealPath(fd: Int): String? =
    try {
      Os.readlink("/proc/self/fd/$fd").takeIf { it.startsWith('/') }
    } catch (_: ErrnoException) {
      null // The descriptor may not represent a filesystem path.
    }

  inline fun <reified T : Parcelable> getParcelableArray(bundle: Bundle, key: String): List<T> =
    BundleCompat.getParcelableArray(bundle, key, T::class.java)?.filterIsInstance<T>().orEmpty()
}
