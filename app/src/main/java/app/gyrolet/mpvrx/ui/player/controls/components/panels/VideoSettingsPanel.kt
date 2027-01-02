/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.player.MediaCodecEmbed
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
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
    Column(
      Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
      verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
    ) {
      // Also protect the long-press shortcut and script-triggered panel, not just the More row.
      if (MediaCodecEmbed.isActiveForControls()) {
        Text(
          text =
            stringResource(
              R.string.player_mediacodec_embed_unsupported,
              stringResource(R.string.player_sheets_filters_title),
            ),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        VideoSettingsFilterPresetsCard(
          modifier = Modifier.fillMaxWidth(),
          shape = connectedShape(0, 3, ConnectedLayout.Vertical),
        )
        VideoSettingsFiltersCard(
          modifier = Modifier.fillMaxWidth(),
          shape = connectedShape(1, 3, ConnectedLayout.Vertical),
        )
        VideoSettingsDebandCard(
          modifier = Modifier.fillMaxWidth(),
          shape = connectedShape(2, 3, ConnectedLayout.Vertical),
        )
      }
    }
  }
}
