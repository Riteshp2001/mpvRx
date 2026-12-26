/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.presentation.components.playbackChipColors
import app.gyrolet.mpvrx.ui.player.PlaybackSession

private val musicSleepTimerPresets = listOf(5, 15, 30, 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MusicSleepTimerSheet(onDismissRequest: () -> Unit) {
  val remainingTime by PlaybackSession.sleepTimerRemaining.collectAsStateWithLifecycle()
  val endOfSong by PlaybackSession.sleepAtSongEnd.collectAsStateWithLifecycle()
  var showCustom by rememberSaveable { mutableStateOf(false) }

  // Applying a timer keeps the sheet open so the remaining time stays visible.
  fun selectDuration(seconds: Int) {
    PlaybackSession.startSleepTimer(seconds)
  }

  PlayerSheet(onDismissRequest = onDismissRequest, title = stringResource(R.string.timer_title)) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(
            rememberScrollState(),
          ).padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (remainingTime > 0) {
        Text(
          text = stringResource(R.string.timer_remaining, DateUtils.formatElapsedTime(remainingTime.toLong())),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        musicSleepTimerPresets.forEach { minutes ->
          FilterChip(
            colors = playbackChipColors(),
            shape = TrackShape,
            selected = false,
            onClick = { selectDuration(minutes * 60) },
            label = {
              Text(
                if (minutes == 60) {
                  stringResource(R.string.timer_one_hour_short)
                } else {
                  stringResource(R.string.generic_minutes_short, minutes)
                },
              )
            },
          )
        }
        FilterChip(
          colors = playbackChipColors(),
          shape = TrackShape,
          selected = false,
          onClick = { showCustom = true },
          label = { Text(stringResource(R.string.timer_custom)) },
        )
        FilterChip(
          colors = playbackChipColors(),
          shape = TrackShape,
          selected = endOfSong,
          onClick = { PlaybackSession.startSleepTimerAtSongEnd() },
          label = { Text(stringResource(R.string.timer_end_of_song)) },
        )
      }
      if (remainingTime > 0 || endOfSong) {
        AppDialogTextButton(onClick = { selectDuration(0) }) { Text(stringResource(R.string.timer_turn_off)) }
      }
    }
  }

  if (showCustom) {
    MusicSleepTimerTimeDialog(
      remainingTime = remainingTime,
      onDismissRequest = { showCustom = false },
      onConfirm = {
        selectDuration(it)
        showCustom = false
      },
    )
  }
}

@Composable
private fun MusicSleepTimerTimeDialog(
  remainingTime: Int,
  onDismissRequest: () -> Unit,
  onConfirm: (Int) -> Unit,
) {
  var minutes by remember { mutableIntStateOf(initialSleepTimerMinutes(remainingTime)) }
  AppAlertDialog(
    onDismissRequest = onDismissRequest,
    title = { Text(stringResource(R.string.timer_custom)) },
    text = {
      SleepTimerMinutesSlider(
        valueMinutes = minutes,
        onValueChange = { minutes = it },
      )
    },
    dismissButton = {
      AppDialogTextButton(onClick = onDismissRequest) { Text(stringResource(R.string.generic_cancel)) }
    },
    confirmButton = {
      AppDialogTextButton(onClick = { onConfirm(minutes * 60) }) { Text(stringResource(R.string.generic_ok)) }
    },
  )
}
