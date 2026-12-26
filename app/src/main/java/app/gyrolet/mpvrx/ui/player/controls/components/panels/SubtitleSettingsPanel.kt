/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.presentation.components.TrackShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.theme.spacing

@Composable
fun SubtitleSettingsPanel(
  viewModel: PlayerViewModel,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  PlaybackPanel(
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    header = {
      PlaybackPanelHeader(
        title = stringResource(R.string.player_sheets_subtitles_settings_title),
        onDismissRequest = onDismissRequest,
      )
    },
  ) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      if (maxWidth >= 500.dp) {
        // Wide rail: Typography gets its own column, Colors + Miscellaneous stack in
        // the second column, instead of three full-width cards scrolling one by one.
        Row(
          Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(Modifier.weight(1f)) {
            SubtitleSettingsTypographyCard(
              viewModel = viewModel,
              shape = TrackShape,
            )
          }
          Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SubtitleSettingsColorsCard(
              viewModel = viewModel,
              shape = TrackShape,
            )
            SubtitlesMiscellaneousCard(shape = TrackShape)
          }
        }
      } else {
        Column(
          Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SubtitleSettingsTypographyCard(
            viewModel = viewModel,
            shape = TrackShape,
          )
          SubtitleSettingsColorsCard(
            viewModel = viewModel,
            shape = TrackShape,
          )
          SubtitlesMiscellaneousCard(shape = TrackShape)
        }
      }
    }
  }
}
