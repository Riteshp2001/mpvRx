/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.ui.components.AppSlider as Slider
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.utils.isMpvOptionOwnedByConfig

private val ALIGNMENT_PRESETS = listOf(-1f, -0.5f, 0f, 0.5f, 1f)

@Composable
fun VideoAlignmentSheet(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val alignment by PlaybackSession.propDouble["video-align-x"].collectAsState()
  val value = (alignment ?: 0.0).toFloat().coerceIn(-1f, 1f)
  val configOwned = isMpvOptionOwnedByConfig("video-align-x")

  PlayerSheet(
    modifier = modifier,
    onDismissRequest = onDismissRequest,
    title = stringResource(R.string.video_alignment_title),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.video_alignment_position, value),
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
      )

      Slider(
        value = value,
        onValueChange = { PlaybackSession.setPropertyDouble("video-align-x", it.toDouble()) },
        valueRange = -1f..1f,
        enabled = !configOwned,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.medium),
      )

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ALIGNMENT_PRESETS.forEach { preset ->
          val label = if (preset > 0f) "+%.1f".format(preset) else "%.1f".format(preset)
          FilterChip(
            selected = kotlin.math.abs(value - preset) < 0.01f,
            onClick = { PlaybackSession.setPropertyDouble("video-align-x", preset.toDouble()) },
            enabled = !configOwned,
            modifier = Modifier.weight(1f),
            label = { Text(label, maxLines = 1) },
          )
        }
      }

      Button(
        onClick = { PlaybackSession.setPropertyDouble("video-align-x", 0.0) },
        enabled = !configOwned && kotlin.math.abs(value) > 0.001f,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.medium),
      ) {
        Text(stringResource(R.string.generic_reset))
      }

      if (configOwned) {
        Text(
          text = stringResource(R.string.video_alignment_config_owned),
          modifier = Modifier.padding(horizontal = MaterialTheme.spacing.medium),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
