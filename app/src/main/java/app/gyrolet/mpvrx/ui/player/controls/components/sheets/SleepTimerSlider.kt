/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.SliderItem

internal const val SLEEP_TIMER_MIN_MINUTES = 1
internal const val SLEEP_TIMER_MAX_MINUTES = 180
internal const val SLEEP_TIMER_DEFAULT_MINUTES = 30

/** Slider start value: the active timer rounded up to minutes, or the default when none is running. */
internal fun initialSleepTimerMinutes(remainingSeconds: Int): Int =
  if (remainingSeconds > 0) {
    ((remainingSeconds + 59) / 60).coerceIn(SLEEP_TIMER_MIN_MINUTES, SLEEP_TIMER_MAX_MINUTES)
  } else {
    SLEEP_TIMER_DEFAULT_MINUTES
  }

@Composable
internal fun SleepTimerMinutesSlider(
  valueMinutes: Int,
  onValueChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  SliderItem(
    label = stringResource(R.string.ui_duration),
    value = valueMinutes,
    valueText = DateUtils.formatElapsedTime(valueMinutes * 60L),
    onChange = onValueChange,
    min = SLEEP_TIMER_MIN_MINUTES,
    max = SLEEP_TIMER_MAX_MINUTES,
    hapticLandmarks = listOf(15, 30, 60, 120),
    modifier = modifier,
  )
}
