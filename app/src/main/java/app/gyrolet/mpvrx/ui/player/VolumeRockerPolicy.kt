// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import kotlin.math.roundToInt

internal object VolumeRockerPolicy {
  fun systemStep(
    maxVolume: Int,
    faster: Boolean,
  ): Int = if (faster) (maxVolume / 15f).roundToInt().coerceAtLeast(1) else 1

  /** Called at maximum system volume; null means adjust system volume instead of gain. */
  fun boostTarget(
    currentGain: Int,
    change: Int,
    cap: Int,
    faster: Boolean,
  ): Int? {
    if (cap <= 100 || (currentGain <= 100 && change < 0)) return null
    return (currentGain + change * if (faster) 3 else 1).coerceIn(100, cap)
  }
}
