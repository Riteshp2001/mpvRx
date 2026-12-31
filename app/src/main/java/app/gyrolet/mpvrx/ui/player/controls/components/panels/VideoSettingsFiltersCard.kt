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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.color.PerceptualSaturationManager
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.preferences.preference.deleteAndGet
import app.gyrolet.mpvrx.presentation.components.ExpandableCard
import app.gyrolet.mpvrx.presentation.components.SliderItem
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PerceptualSaturationController
import app.gyrolet.mpvrx.ui.player.PerceptualSaturationStatus
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.VideoFilters
import app.gyrolet.mpvrx.ui.player.controls.CARDS_MAX_WIDTH
import app.gyrolet.mpvrx.ui.player.controls.panelCardsColors
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.utils.currentMpvConfigOverrideOptions
import me.zhanghai.compose.preference.FooterPreference
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import org.koin.compose.koinInject

@Composable
fun VideoSettingsFiltersCard(
  modifier: Modifier = Modifier,
  shape: Shape = MaterialTheme.shapes.large,
) {
  val decoderPreferences = koinInject<DecoderPreferences>()
  val perceptualSaturationManager = koinInject<PerceptualSaturationManager>()
  val configOwnedOptions = currentMpvConfigOverrideOptions()
  val hasOwnedFilter = VideoFilters.entries.any { it.mpvProperty in configOwnedOptions }
  val perceptualEnabled by decoderPreferences.perceptualSaturation.collectAsState()
  val saturationValue by decoderPreferences.saturationFilter.collectAsState()
  val perceptualStatus =
    remember(perceptualEnabled, saturationValue == 0, configOwnedOptions) {
      PerceptualSaturationController.statusFor(
        decoderPreferences = decoderPreferences,
        saturationValue = saturationValue,
        configOwnedOptions = configOwnedOptions,
      )
    }
  val connectedItemCount = VideoFilters.entries.size + 1
  var isExpanded by remember { mutableStateOf(true) }

  ExpandableCard(
    isExpanded = isExpanded,
    onExpand = { isExpanded = !isExpanded },
    title = {
      Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
      ) {
        Icon(Icons.RoundedFilled.Tune, null)
        Text(stringResource(R.string.player_sheets_filters_title))
      }
    },
    colors = panelCardsColors(),
    modifier = modifier.widthIn(max = CARDS_MAX_WIDTH),
    shape = shape,
  ) {
    ProvidePreferenceLocals {
      Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
        TextButton(
          enabled = !hasOwnedFilter,
          onClick = {
            VideoFilters.entries.forEach { filter ->
              val resetValue = filter.preference(decoderPreferences).deleteAndGet()
              if (filter == VideoFilters.SATURATION) {
                PerceptualSaturationController.syncRuntime(
                  decoderPreferences = decoderPreferences,
                  manager = perceptualSaturationManager,
                  saturationValue = resetValue,
                )
              } else {
                PlaybackSession.setPropertyInt(filter.mpvProperty, resetValue)
              }
            }
          },
        ) {
          Text(text = stringResource(id = R.string.generic_reset))
        }

        VideoFilters.entries.forEachIndexed { index, filter ->
          val value by filter.preference(decoderPreferences).collectAsState()
          PanelControl(shape = connectedShape(index, connectedItemCount, ConnectedLayout.Vertical)) {
            SliderItem(
              label = stringResource(filter.titleRes),
              value = value,
              valueText = value.toString(),
              onChange = {
                filter.preference(decoderPreferences).set(it)
                if (filter == VideoFilters.SATURATION) {
                  PerceptualSaturationController.syncRuntime(
                    decoderPreferences = decoderPreferences,
                    manager = perceptualSaturationManager,
                    saturationValue = it,
                  )
                } else {
                  PlaybackSession.setPropertyInt(filter.mpvProperty, it)
                }
              },
              max = filter.max,
              min = filter.min,
              enabled = filter.mpvProperty !in configOwnedOptions,
            )
          }
        }
        val statusSummaryRes =
          when (perceptualStatus) {
            PerceptualSaturationStatus.ACTIVE -> R.string.player_sheets_filters_perceptual_saturation_summary_active
            PerceptualSaturationStatus.BYPASSED_ZERO ->
              R.string.player_sheets_filters_perceptual_saturation_summary_bypassed
            PerceptualSaturationStatus.FALLBACK_DISABLED ->
              R.string.player_sheets_filters_perceptual_saturation_summary_disabled
            PerceptualSaturationStatus.FALLBACK_MEDIACODEC ->
              R.string.player_sheets_filters_perceptual_saturation_summary_mediacodec
            PerceptualSaturationStatus.FALLBACK_MPV_CONF ->
              R.string.player_sheets_filters_perceptual_saturation_summary_mpv_conf
          }
        SwitchPreference(
          value = perceptualEnabled,
          groupIndex = VideoFilters.entries.size,
          groupSize = connectedItemCount,
          enabled =
            perceptualStatus != PerceptualSaturationStatus.FALLBACK_MEDIACODEC &&
              perceptualStatus != PerceptualSaturationStatus.FALLBACK_MPV_CONF,
          onValueChange = { enabled ->
            decoderPreferences.perceptualSaturation.set(enabled)
            PerceptualSaturationController.syncRuntime(
              decoderPreferences = decoderPreferences,
              manager = perceptualSaturationManager,
            )
          },
          title = { Text(stringResource(R.string.player_sheets_filters_perceptual_saturation)) },
          summary = { Text(stringResource(statusSummaryRes)) },
        )

        if (!decoderPreferences.gpuNext.get()) {
          FooterPreference(
            summary = {
              Text(text = stringResource(id = R.string.player_sheets_filters_warning))
            },
          )
        }
      }
    }
  }
}
