/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenu
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenuItem
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.HdrScreenMode
import app.gyrolet.mpvrx.ui.player.LinearToneMap
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetBorder
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetSelectionColor
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.trackInk
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HdrScreenOutputPanel(
  viewModel: PlayerViewModel,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val mode by viewModel.hdrScreenMode.collectAsState()
  val preview by viewModel.hdrPreview.collectAsState()
  val supportedModes by viewModel.supportedHdrScreenModes.collectAsState()

  PlaybackPanel(
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    header = {
      PlaybackPanelHeader(
        title = stringResource(app.gyrolet.mpvrx.R.string.ui_hdr_output),
        onDismissRequest = onDismissRequest,
      )
    },
  ) {
    Column(
      modifier = Modifier.padding(MaterialTheme.spacing.medium),
      verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
      if (supportedModes.isEmpty()) {
        HdrPipelineUnavailableStatus()
      }
      if (supportedModes.isNotEmpty()) {
        val peak = preview.peakNits
        val peakLabel =
          if (peak ==
            null
          ) {
            stringResource(R.string.hdr_preview_default)
          } else {
            stringResource(R.string.hdr_preview_nits, peak)
          }
        Column {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              stringResource(R.string.hdr_preview_peak, peakLabel),
              modifier = Modifier.weight(1f),
              style = MaterialTheme.typography.titleSmall,
            )
            TextButton(onClick = { viewModel.previewHdr(preview.copy(peakNits = null)) }, enabled = peak != null) {
              Text(stringResource(R.string.hdr_preview_reset))
            }
          }
          val peakSliderState = remember { SliderState((peak ?: 250).toFloat(), 0, 100f..1000f) }
          peakSliderState.value = (peak ?: 250).toFloat()
          Slider(
            state = peakSliderState,
            onValueChange = { viewModel.previewHdr(preview.copy(peakNits = it.roundToInt())) },
          )
        }
      }
      // OFF is the default state controlled by the HDR toggle button, not shown here.
      Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
        HdrScreenMode.selectableModes.forEachIndexed { index, option ->
          HdrModeOption(
            shape = connectedShape(index, HdrScreenMode.selectableModes.size, ConnectedLayout.Vertical),
            viewModel = viewModel,
            mode = option,
            selected = mode == option,
            enabled = option in supportedModes,
            onClick = { viewModel.setHdrScreenMode(option) },
          )
        }
      }
    }
  }
}

@Composable
private fun HdrPipelineUnavailableStatus(modifier: Modifier = Modifier) {
  val colors = MaterialTheme.colorScheme
  val containerColor = colors.errorContainer.copy(alpha = 0.72f)
  val contentColor = colors.onErrorContainer

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = TrackShape,
    color = containerColor,
    contentColor = contentColor,
    border = BorderStroke(1.dp, contentColor.copy(alpha = 0.16f)),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(contentColor.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.RoundedFilled.HdrOff,
          contentDescription = null,
          modifier = Modifier.size(22.dp),
          tint = contentColor,
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.ui_hdr_cannot_be_enabled),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text =
            androidx.compose.ui.res.stringResource(
              app.gyrolet.mpvrx.R.string.ui_enable_gpu_next_and_vulkan_before_using_hdr_modes,
            ),
          style = MaterialTheme.typography.bodySmall,
          color = contentColor.copy(alpha = 0.78f),
        )
      }
    }
  }
}

@Composable
private fun HdrModeOption(
  viewModel: PlayerViewModel,
  mode: HdrScreenMode,
  selected: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  shape: Shape,
) {
  val colors = MaterialTheme.colorScheme
  val containerColor = playerSheetSelectionColor(selected && enabled)
  val contentColor =
    when {
      !enabled -> colors.onSurface.copy(alpha = 0.38f)
      selected -> trackInk(true)
      else -> colors.onSurface
    }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    shape = shape,
    color = containerColor,
    border = playerSheetBorder(selected && enabled),
    contentColor = contentColor,
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = stringResource(mode.titleRes),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = stringResource(mode.descriptionRes),
          style = MaterialTheme.typography.bodySmall,
          color = contentColor.copy(alpha = 0.72f),
        )
      }

      if (mode == HdrScreenMode.LINEAR && selected) {
        val preview by viewModel.hdrPreview.collectAsState()
        var expanded by remember { mutableStateOf(false) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Box {
            TextButton(
              enabled = enabled,
              colors =
                ButtonDefaults.textButtonColors(
                  contentColor = contentColor,
                  containerColor = contentColor.copy(alpha = 0.09f),
                ),
              onClick = { expanded = true },
            ) {
              Text(preview.algorithm.option + " ▾")
            }
            AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
              LinearToneMap.entries.forEachIndexed { index, algorithm ->
                AppDropdownMenuItem(
                  index = index,
                  itemCount = LinearToneMap.entries.size,
                  text = { Text(algorithm.option) },
                  onClick = {
                    expanded = false
                    viewModel.previewHdr(preview.copy(algorithm = algorithm))
                  },
                )
              }
            }
          }
        }
      }
      if (selected) {
        Icon(Icons.RoundedFilled.Check, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
      }
    }
  }
}
