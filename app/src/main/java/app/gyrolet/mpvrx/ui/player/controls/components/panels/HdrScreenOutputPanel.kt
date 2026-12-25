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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenu
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenuItem
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.HdrScreenMode
import app.gyrolet.mpvrx.ui.player.LinearToneMap
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import kotlin.math.roundToInt

@Composable
fun HdrScreenOutputPanel(
  viewModel: PlayerViewModel,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val mode by viewModel.hdrScreenMode.collectAsState()
  val preview by viewModel.hdrPreview.collectAsState()
  val supportedModes by viewModel.supportedHdrScreenModes.collectAsState()

  DraggablePanel(
    modifier = modifier,
    header = {
      DraggablePanelHeader(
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
        val peakLabel = if (peak == null) stringResource(R.string.hdr_preview_default) else stringResource(R.string.hdr_preview_nits, peak)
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
          Slider(
            value = (peak ?: 250).toFloat(),
            onValueChange = { viewModel.previewHdr(preview.copy(peakNits = it.roundToInt())) },
            valueRange = 100f..1000f,
          )
        }
      }
      // OFF is the default state controlled by the HDR toggle button, not shown here.
      Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
        HdrScreenMode.selectableModes.forEachIndexed { index, option ->
          HdrModeOption(
            viewModel = viewModel,
            mode = option,
            selected = mode == option,
            enabled = option in supportedModes,
            onClick = { viewModel.setHdrScreenMode(option) },
            shape = rememberConnectedShape(index, HdrScreenMode.selectableModes.size, ConnectedLayout.Vertical),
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
    shape = AppShapeScale.largeIncreased,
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
  shape: Shape,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val containerColor =
    when {
      selected -> colors.primaryContainer.copy(alpha = 0.78f)
      else -> colors.surfaceContainerHigh.copy(alpha = 0.9f)
    }
  val contentColor =
    when {
      !enabled -> colors.onSurface.copy(alpha = 0.38f)
      selected -> colors.onPrimaryContainer
      else -> colors.onSurface
    }
  val borderColor =
    when {
      selected -> colors.primary.copy(alpha = 0.45f)
      else -> colors.outlineVariant.copy(alpha = 0.28f)
    }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .clickable(enabled = enabled, onClick = onClick),
    shape = shape,
    color = containerColor,
    contentColor = contentColor,
    border = BorderStroke(1.dp, borderColor),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (mode != HdrScreenMode.LINEAR || !selected) {
        Box(
          modifier =
            Modifier
              .size(42.dp)
              .clip(CircleShape)
              .background(
                if (selected) {
                  colors.primary.copy(alpha = 0.14f)
                } else {
                  colors.surfaceVariant.copy(alpha = 0.86f)
                },
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (mode == HdrScreenMode.OFF) Icons.RoundedFilled.HdrOff else Icons.RoundedFilled.HdrOn,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint =
              if (selected) {
                colors.primary
              } else {
                contentColor.copy(alpha = 0.78f)
              },
          )
        }

      }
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
            TextButton(enabled = enabled, onClick = { expanded = true }) {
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
          Text(stringResource(R.string.hdr_preview_visualize), style = MaterialTheme.typography.labelSmall)
          Switch(
            checked = preview.visualize,
            onCheckedChange = { viewModel.previewHdr(preview.copy(visualize = it)) },
            enabled = enabled,
          )
        }
      }
      RadioButton(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
      )
    }
  }
}
