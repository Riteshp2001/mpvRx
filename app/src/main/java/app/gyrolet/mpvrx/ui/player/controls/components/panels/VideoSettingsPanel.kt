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
import app.gyrolet.mpvrx.ui.theme.spacing

@Composable
fun VideoSettingsPanel(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  PlaybackPanel(
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    header = {
      PlaybackPanelHeader(
        title = stringResource(R.string.player_sheets_video_settings_title),
        onDismissRequest = onDismissRequest,
      )
    },
  ) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      val wide = maxWidth >= 500.dp
      Column(
        Modifier.padding(MaterialTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Presets span the full width (their chips reflow to one row); below them
        // Filters and Deband sit side by side in the wide rail.
        VideoSettingsFilterPresetsCard(shape = TrackShape)
        if (wide) {
          Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(Modifier.weight(1f)) { VideoSettingsFiltersCard(shape = TrackShape) }
            Box(Modifier.weight(1f)) { VideoSettingsDebandCard(shape = TrackShape) }
          }
        } else {
          VideoSettingsFiltersCard(shape = TrackShape)
          VideoSettingsDebandCard(shape = TrackShape)
        }
      }
    }
  }
}
