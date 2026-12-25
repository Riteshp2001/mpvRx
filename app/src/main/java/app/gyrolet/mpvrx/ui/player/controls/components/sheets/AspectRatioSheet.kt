/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.components.AppSlider
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.PlayerSheetSectionHeader
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.VideoAspect
import app.gyrolet.mpvrx.ui.player.controls.icon
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.presentation.components.AppTextField as OutlinedTextField

data class AspectRatio(
  val label: String,
  val ratio: Double,
  val isCustom: Boolean = false,
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AspectRatioSheet(
  currentMode: VideoAspect,
  currentRatio: Double?,
  customRatios: List<AspectRatio>,
  onSelectMode: (VideoAspect) -> Unit,
  onSelectRatio: (Double) -> Unit,
  onAddCustomRatio: (String, Double) -> Unit,
  onDeleteCustomRatio: (AspectRatio) -> Unit,
  advancedZoomEnabled: Boolean = false,
  videoScaleX: Float = 1f,
  videoScaleY: Float = 1f,
  onAdvancedZoomToggle: (Boolean) -> Unit = {},
  onScaleXChange: (Float) -> Unit = {},
  onScaleYChange: (Float) -> Unit = {},
  onResetAdvancedZoom: () -> Unit = {},
  videoPanX: Float = 0f,
  videoPanY: Float = 0f,
  onPanXChange: (Float) -> Unit = {},
  onPanYChange: (Float) -> Unit = {},
  panControlEnabled: Boolean = true,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val presetRatios =
    listOf(
      AspectRatio("4:3", 4.0 / 3.0),
      AspectRatio("16:9", 16.0 / 9.0),
      AspectRatio("16:10", 16.0 / 10.0),
      AspectRatio("21:9", 21.0 / 9.0),
      AspectRatio("32:9", 32.0 / 9.0),
      AspectRatio("1:1", 1.0),
      AspectRatio("2.35:1", 2.35),
      AspectRatio("2.39:1", 2.39),
    )

  PlayerSheet(
    onDismissRequest,
    title =
      androidx.compose.ui.res
        .stringResource(app.gyrolet.mpvrx.R.string.ui_aspect_ratio),
  ) {
    Column(
      modifier =
        modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(bottom = 8.dp),
    ) {
      PlayerSheetSectionHeader(stringResource(R.string.player_aspect_display_mode))
      androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        VideoAspect.entries.forEach { mode ->
          InputChip(
            selected = (currentRatio ?: -1.0) <= 0 && currentMode == mode,
            onClick = { onSelectMode(mode) },
            label = { Text(stringResource(mode.titleRes)) },
            leadingIcon = { Icon(mode.icon(), contentDescription = null) },
            colors =
              androidx.compose.material3.InputChipDefaults.inputChipColors(
                containerColor = playerSheetSelectionColor(false),
                selectedContainerColor = playerSheetSelectionColor(true),
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
              ),
          )
        }
      }

      // Preset ratios
      PlayerSheetSectionHeader(
        androidx.compose.ui.res
          .stringResource(app.gyrolet.mpvrx.R.string.ui_presets),
      )

      androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        presetRatios.forEach { ratio ->
          InputChip(
            selected = currentRatio?.let { abs(it - ratio.ratio) < 0.01 } ?: false,
            onClick = { onSelectRatio(ratio.ratio) },
            label = { Text(ratio.label) },
            leadingIcon = null,
            colors =
              androidx.compose.material3.InputChipDefaults.inputChipColors(
                containerColor = playerSheetSelectionColor(false),
                selectedContainerColor = playerSheetSelectionColor(true),
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
              ),
          )
        }
      }

      // Custom ratios
      if (customRatios.isNotEmpty()) {
        PlayerSheetSectionHeader(
          androidx.compose.ui.res
            .stringResource(app.gyrolet.mpvrx.R.string.pref_gesture_double_tap_custom),
        )

        androidx.compose.foundation.layout.FlowRow(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          customRatios.forEach { ratio ->
            InputChip(
              selected = currentRatio?.let { abs(it - ratio.ratio) < 0.01 } ?: false,
              onClick = { onSelectRatio(ratio.ratio) },
              label = { Text(ratio.label) },
              leadingIcon = null,
              colors =
                androidx.compose.material3.InputChipDefaults.inputChipColors(
                  containerColor = playerSheetSelectionColor(false),
                  selectedContainerColor = playerSheetSelectionColor(true),
                  selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
              trailingIcon = {
                Icon(
                  Icons.RoundedFilled.Close,
                  null,
                  modifier = Modifier.clickable { onDeleteCustomRatio(ratio) },
                )
              },
            )
          }
        }
      }

      // Add custom ratio
      AddCustomRatioRow(
        onAdd = onAddCustomRatio,
        modifier = Modifier.padding(top = MaterialTheme.spacing.medium),
      )

      // Advanced zoom (Rex): stretch or crop the horizontal and vertical axes
      // independently, like MX Player's custom stretch.
      PlayerSheetSectionHeader(
        stringResource(R.string.player_sheets_aspect_ratio_advanced_zoom_toggle),
      )

      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
          Modifier
            .fillMaxWidth()
            .toggleable(value = advancedZoomEnabled, role = Role.Switch, onValueChange = onAdvancedZoomToggle)
            .padding(horizontal = 20.dp),
      ) {
        Switch(checked = advancedZoomEnabled, onCheckedChange = null)
        Spacer(modifier = Modifier.width(MaterialTheme.spacing.small))
        Column {
          Text(
            text = stringResource(R.string.player_sheets_aspect_ratio_advanced_zoom_toggle),
            style = MaterialTheme.typography.bodyMedium,
            color =
              if (advancedZoomEnabled) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
          )
          Text(
            text = stringResource(R.string.player_sheets_aspect_ratio_advanced_zoom_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (advancedZoomEnabled) {
        Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

        StretchAxisControl(
          label = stringResource(R.string.player_sheets_aspect_ratio_horizontal_zoom_value, videoScaleX),
          value = videoScaleX,
          onValueChange = onScaleXChange,
          decreaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_decrease_horizontal_zoom),
          increaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_increase_horizontal_zoom),
          resetDescription =
            stringResource(R.string.player_sheets_aspect_ratio_reset_horizontal_zoom),
        )

        Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

        StretchAxisControl(
          label = stringResource(R.string.player_sheets_aspect_ratio_vertical_zoom_value, videoScaleY),
          value = videoScaleY,
          onValueChange = onScaleYChange,
          decreaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_decrease_vertical_zoom),
          increaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_increase_vertical_zoom),
          resetDescription =
            stringResource(R.string.player_sheets_aspect_ratio_reset_vertical_zoom),
        )

        Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

        StretchAxisControl(
          label = stringResource(R.string.player_sheets_aspect_ratio_horizontal_position_value, videoPanX),
          value = videoPanX,
          onValueChange = onPanXChange,
          decreaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_decrease_horizontal_position),
          increaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_increase_horizontal_position),
          resetDescription =
            stringResource(R.string.player_sheets_aspect_ratio_reset_horizontal_position),
          minValue = -ADVANCED_PAN_MAX,
          maxValue = ADVANCED_PAN_MAX,
          step = ADVANCED_PAN_STEP,
          resetValue = 0f,
          enabled = panControlEnabled,
        )

        Spacer(modifier = Modifier.height(MaterialTheme.spacing.small))

        StretchAxisControl(
          label = stringResource(R.string.player_sheets_aspect_ratio_vertical_position_value, videoPanY),
          value = videoPanY,
          onValueChange = onPanYChange,
          decreaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_decrease_vertical_position),
          increaseDescription =
            stringResource(R.string.player_sheets_aspect_ratio_increase_vertical_position),
          resetDescription =
            stringResource(R.string.player_sheets_aspect_ratio_reset_vertical_position),
          minValue = -ADVANCED_PAN_MAX,
          maxValue = ADVANCED_PAN_MAX,
          step = ADVANCED_PAN_STEP,
          resetValue = 0f,
          enabled = panControlEnabled,
        )

        if (videoScaleX != 1f || videoScaleY != 1f || videoPanX != 0f || videoPanY != 0f) {
          Button(
            onClick = onResetAdvancedZoom,
            modifier =
              Modifier
                .padding(horizontal = 20.dp)
                .padding(top = MaterialTheme.spacing.small),
          ) {
            Text(
              text = stringResource(R.string.player_sheets_aspect_ratio_reset_advanced_zoom),
              style = MaterialTheme.typography.labelMedium,
            )
          }
        }
      }
    }
  }
}

private const val ADVANCED_ZOOM_MIN = 0.5f
private const val ADVANCED_ZOOM_MAX = 2.0f
private const val ADVANCED_ZOOM_STEP = 0.05f
private const val ADVANCED_PAN_MAX = 600f
private const val ADVANCED_PAN_STEP = 10f

/** One axis (Rex AdvancedZoomAxisControl): label, reset, − slider +). */
@Composable
private fun StretchAxisControl(
  label: String,
  value: Float,
  onValueChange: (Float) -> Unit,
  decreaseDescription: String,
  increaseDescription: String,
  resetDescription: String,
  modifier: Modifier = Modifier,
  minValue: Float = ADVANCED_ZOOM_MIN,
  maxValue: Float = ADVANCED_ZOOM_MAX,
  step: Float = ADVANCED_ZOOM_STEP,
  resetValue: Float = 1f,
  enabled: Boolean = true,
) {
  Column(
    modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(text = label, style = MaterialTheme.typography.bodyMedium)

      if (value != resetValue) {
        IconButton(
          onClick = { onValueChange(resetValue) },
          enabled = enabled,
          modifier = Modifier.size(24.dp),
        ) {
          Icon(
            Icons.RoundedFilled.Refresh,
            contentDescription = resetDescription,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
      modifier = Modifier.fillMaxWidth(),
    ) {
      FilledTonalIconButton(
        onClick = { onValueChange((value - step).coerceAtLeast(minValue)) },
        enabled = enabled,
        modifier = Modifier.size(36.dp),
      ) {
        Icon(
          Icons.RoundedFilled.Remove,
          contentDescription = decreaseDescription,
          modifier = Modifier.size(18.dp),
        )
      }

      AppSlider(
        value = value.coerceIn(minValue, maxValue),
        onValueChange = onValueChange,
        valueRange = minValue..maxValue,
        enabled = enabled,
        modifier = Modifier.weight(1f),
      )

      FilledTonalIconButton(
        onClick = { onValueChange((value + step).coerceAtMost(maxValue)) },
        enabled = enabled,
        modifier = Modifier.size(36.dp),
      ) {
        Icon(
          Icons.RoundedFilled.Add,
          contentDescription = increaseDescription,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun AddCustomRatioRow(
  onAdd: (String, Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  var widthText by remember { mutableStateOf("") }
  var heightText by remember { mutableStateOf("") }
  var errorMessage by remember { mutableStateOf<String?>(null) }
  val keyboardController = LocalSoftwareKeyboardController.current

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = MaterialTheme.spacing.medium),
  ) {
    Text(
      text =
        androidx.compose.ui.res
          .stringResource(app.gyrolet.mpvrx.R.string.ui_add_custom_ratio_e_g_16_9),
      style = MaterialTheme.typography.titleSmall,
      modifier = Modifier.padding(bottom = MaterialTheme.spacing.small),
    )

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
      modifier = Modifier.fillMaxWidth(),
    ) {
      // Width input
      OutlinedTextField(
        value = widthText,
        onValueChange = {
          widthText = it.filter { char -> char.isDigit() || char == '.' }
          errorMessage = null
        },
        label = {
          Text(
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.ui_width),
          )
        },
        isError = errorMessage != null,
        keyboardOptions =
          KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Next,
          ),
        modifier = Modifier.weight(1f),
        singleLine = true,
      )

      // Colon separator
      Text(
        text = ":",
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.extraSmall),
      )

      // Height input
      OutlinedTextField(
        value = heightText,
        onValueChange = {
          heightText = it.filter { char -> char.isDigit() || char == '.' }
          errorMessage = null
        },
        label = {
          Text(
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.ui_height),
          )
        },
        isError = errorMessage != null,
        keyboardOptions =
          KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
          ),
        keyboardActions =
          KeyboardActions(
            onDone = {
              val result = calculateRatio(widthText, heightText)
              if (result != null) {
                onAdd("$widthText:$heightText", result)
                widthText = ""
                heightText = ""
                keyboardController?.hide()
              } else {
                errorMessage = "Invalid"
              }
            },
          ),
        modifier = Modifier.weight(1f),
        singleLine = true,
      )

      // Add button
      FilledTonalIconButton(
        onClick = {
          val result = calculateRatio(widthText, heightText)
          if (result != null) {
            onAdd("$widthText:$heightText", result)
            widthText = ""
            heightText = ""
            keyboardController?.hide()
          } else {
            errorMessage = "Invalid"
          }
        },
      ) {
        Icon(
          Icons.RoundedFilled.Add,
          contentDescription =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.ui_add),
        )
      }
    }

    errorMessage?.let { msg ->
      Text(
        text = msg,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(start = MaterialTheme.spacing.small, top = 4.dp),
      )
    }
  }
}

private fun calculateRatio(
  widthStr: String,
  heightStr: String,
): Double? {
  if (widthStr.isEmpty() || heightStr.isEmpty()) return null

  return try {
    val width = widthStr.toDouble()
    val height = heightStr.toDouble()
    if (width > 0 && height > 0) width / height else null
  } catch (_: NumberFormatException) {
    null
  }
}

private fun abs(value: Double): Double = if (value < 0) -value else value
