/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton

@Composable
fun MoreSheet(
  remainingTime: Int,
  onOpenSleepTimerSheet: () -> Unit,
  onDismissRequest: () -> Unit,
  onEnterSettingsPanel: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val timerLabel =
    if (remainingTime == 0) {
      stringResource(R.string.timer_title)
    } else {
      stringResource(R.string.timer_remaining, DateUtils.formatElapsedTime(remainingTime.toLong()))
    }
  PlayerSheet(onDismissRequest, modifier, title = stringResource(R.string.player_sheets_more_title)) {
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
      TextButton(onClick = onOpenSleepTimerSheet) { Text(timerLabel) }
      if (onEnterSettingsPanel != null) {
        TextButton(onClick = onEnterSettingsPanel) { Text(stringResource(R.string.ui_settings)) }
      }
    }
  }
}

private val sleepTimerPresets = listOf(15, 30, 45, 60)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
  onDismissRequest: () -> Unit,
  onStartTimer: (Int) -> Unit,
  remainingTime: Int,
) {
  val state =
    rememberTimePickerState(
      remainingTime / 3600,
      (remainingTime % 3600) / 60,
      is24Hour = true,
    )

  PlayerSheet(
    onDismissRequest = onDismissRequest,
    title = stringResource(R.string.timer_title),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = stringResource(R.string.timer_picker_enter_timer),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      TimeInput(state = state)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.ui_quick_presets),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          sleepTimerPresets.forEach { minutes ->
            FilterChip(
              selected = false,
              onClick = {
                onStartTimer(minutes * 60)
                onDismissRequest()
              },
              label = { Text(stringResource(R.string.generic_minutes_short, minutes)) },
              leadingIcon = null,
              colors =
                FilterChipDefaults.filterChipColors(
                  containerColor = playerSheetSelectionColor(false),
                  selectedContainerColor = playerSheetSelectionColor(true),
                  selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            )
          }
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        TextButton(onClick = {
          onStartTimer(0)
          onDismissRequest()
        }) {
          Text(stringResource(R.string.generic_reset))
        }
        TextButton(onClick = onDismissRequest) {
          Text(stringResource(R.string.generic_cancel))
        }
        TextButton(
          onClick = {
            onStartTimer(state.hour * 3600 + state.minute * 60)
            onDismissRequest()
          },
        ) {
          Text(stringResource(R.string.generic_ok))
        }
      }
    }
  }
}
