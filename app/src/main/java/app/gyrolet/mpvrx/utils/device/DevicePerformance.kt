// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.utils.device

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.core.performance.play.services.PlayServicesDevicePerformance
import java.io.File

/** Coarse device capability tier used only for defaults; an explicit user choice always wins. */
enum class DeviceTier {
  LOW,
  MEDIUM,
  HIGH,
}

/**
 * Coarse device tier for defaults whose cost is paid on every frame: GPU backdrop effects behind
 * scrolling lists, rendering video through a TextureView so it can be sampled for glass, display
 * refresh-rate requests and motion-interpolation targets. Only defaults depend on it; an explicit
 * user choice always wins.
 *
 * The tier combines the existing RAM-based low-end detection with the device's Media Performance
 * Class (Android 12+, see https://developer.android.com/topic/performance/performance-class):
 * MPC 33+ guarantees hardware AV1 decoding and low decoder frame drops, MPC 34+ adds HDR codec,
 * film-grain and hardware-overlay requirements, so those devices are HIGH tier. Class 31/30
 * devices with enough RAM are MEDIUM. The class is forward-compatible: a device keeps reporting
 * the class it was certified for even after upgrading Android, unlike [Build.VERSION.SDK_INT].
 */
object DevicePerformance {
  // Reported totals sit below the nominal size: 3 GB devices report about 2.8 GiB, 4 GB about 3.6.
  private const val LOW_END_TOTAL_MEMORY_BYTES = 3_200L * 1024L * 1024L

  /** First Media Performance Class that guarantees hardware AV1 decoding and secure decoders. */
  const val MEDIA_PERFORMANCE_CLASS_HIGH = 33

  /** First Media Performance Class with HDR-codec, film-grain and hardware-overlay requirements. */
  const val MEDIA_PERFORMANCE_CLASS_PREMIUM = 34

  @Volatile private var appContext: Context? = null

  @Volatile private var lowEnd: Boolean? = null

  @Volatile private var playServicesPerformance: PlayServicesDevicePerformance? = null

  @Volatile private var cachedMediaPerformanceClass: Int = 0

  fun init(context: Context) {
    appContext = context.applicationContext
    if (playServicesPerformance == null) {
      playServicesPerformance =
        runCatching { PlayServicesDevicePerformance(context.applicationContext) }.getOrNull()
    }
  }

  /** False until [init] has run, so the defaults never change mid-process for lack of a context. */
  val isLowEnd: Boolean
    get() {
      lowEnd?.let { return it }
      val context = appContext ?: return false
      return synchronized(this) {
        lowEnd ?: detect(context).also { lowEnd = it }
      }
    }

  /**
   * The device's Media Performance Class level (30, 31, 33, 34, 35, …), or 0 when undefined.
   * Play services data wins where present because it also covers devices that shipped before
   * Android 12 and were later upgraded; the framework-reported build value is the fallback, and
   * devices without either source (pre-Android 12, no Google Play services) report 0.
   */
  val mediaPerformanceClass: Int
    get() {
      if (cachedMediaPerformanceClass > 0) return cachedMediaPerformanceClass
      val fromPlayServices =
        runCatching { playServicesPerformance?.mediaPerformanceClass ?: 0 }
          .getOrDefault(0)
      val resolved = fromPlayServices.takeIf { it > 0 } ?: frameworkMediaPerformanceClass
      if (resolved > 0) cachedMediaPerformanceClass = resolved
      return resolved
    }

  private val frameworkMediaPerformanceClass: Int
    get() =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching { Build.VERSION.MEDIA_PERFORMANCE_CLASS }.getOrDefault(0)
      } else {
        0
      }

  /** HIGH for MPC 33+ devices that are not RAM-constrained, LOW for low-end ones, else MEDIUM. */
  val tier: DeviceTier
    get() =
      when {
        isLowEnd -> DeviceTier.LOW
        mediaPerformanceClass >= MEDIA_PERFORMANCE_CLASS_HIGH -> DeviceTier.HIGH
        else -> DeviceTier.MEDIUM
      }

  /** Whether this device's performance class guarantees premium media behaviour (MPC 34+). */
  val isPremiumMediaDevice: Boolean
    get() = !isLowEnd && mediaPerformanceClass >= MEDIA_PERFORMANCE_CLASS_PREMIUM

  private fun detect(context: Context): Boolean =
    runCatching {
      val activityManager = context.getSystemService(ActivityManager::class.java)
      when {
        activityManager?.isLowRamDevice == true -> true
        // Android 10 and older: budget hardware in practice, and no RenderEffect for glass anyway.
        Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q -> true
        (activityManager?.memoryClass ?: 0) in 1..192 -> true
        else -> {
          val totalMemory =
            readTotalMemoryBytes()
              ?: activityManager?.let { manager ->
                ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem
              }
              ?: 0L
          totalMemory in 1 until LOW_END_TOTAL_MEMORY_BYTES
        }
      }
    }.getOrDefault(false)

  /** Local file read instead of ActivityManager's binder call; this runs during startup. */
  private fun readTotalMemoryBytes(): Long? =
    runCatching {
      File("/proc/meminfo").bufferedReader().use { reader ->
        reader
          .lineSequence()
          .firstOrNull { it.startsWith("MemTotal:") }
          ?.substringAfter(':')
          ?.trim()
          ?.substringBefore(' ')
          ?.toLongOrNull()
          ?.times(1024L)
      }
    }.getOrNull()
}
