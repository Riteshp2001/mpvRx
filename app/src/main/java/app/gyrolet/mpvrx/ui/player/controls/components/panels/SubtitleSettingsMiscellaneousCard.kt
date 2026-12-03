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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.SubtitlesPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.preferences.preference.deleteAndGet
import app.gyrolet.mpvrx.presentation.components.ExpandableCard
import app.gyrolet.mpvrx.presentation.components.SliderItem
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.applySubtitleLayout
import app.gyrolet.mpvrx.ui.player.applySubtitleScales
import app.gyrolet.mpvrx.ui.player.controls.CARDS_MAX_WIDTH
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.toFixed
import app.gyrolet.mpvrx.ui.player.controls.panelCardsColors
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.utils.currentMpvConfigOverrideOptions
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import org.koin.compose.koinInject

@Composable
fun SubtitlesMiscellaneousCard(
  modifier: Modifier = Modifier,
  shape: Shape = MaterialTheme.shapes.large,
) {
  val preferences = koinInject<SubtitlesPreferences>()
  val configOwnedOptions = currentMpvConfigOverrideOptions()
  val layoutOptions = setOf("sub-ass-override", "sub-pos")
  val scaleOptions = setOf("sub-scale")
  val miscellaneousOptions = layoutOptions + scaleOptions
  var isExpanded by remember { mutableStateOf(true) }
  ExpandableCard(
    isExpanded,
    title = {
      Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium)) {
        Icon(Icons.RoundedFilled.Tune, null)
        Text(stringResource(R.string.player_sheets_sub_misc_card_title))
      }
    },
    onExpand = { isExpanded = !isExpanded },
    modifier.widthIn(max = CARDS_MAX_WIDTH),
    colors = panelCardsColors(),
    shape = shape,
  ) {
    ProvidePreferenceLocals {
      Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
        var overrideAssSubs by remember {
          mutableStateOf(preferences.overrideAssSubs.get())
        }
        LaunchedEffect(preferences.overrideAssSubs.get()) {
          overrideAssSubs = preferences.overrideAssSubs.get()
        }
        // Kodi shows one subtitle at a time and draws it above the video, so the second-track,
        // blending and right-to-left controls do not apply.
        val connectedItemCount = 4
        SwitchPreference(
          overrideAssSubs,
          groupIndex = 0,
          groupSize = connectedItemCount,
          enabled = layoutOptions.none(configOwnedOptions::contains),
          onValueChange = {
            overrideAssSubs = it
            preferences.overrideAssSubs.set(it)
            applySubtitleLayout(PlaybackSession.getPropertyInt("sub-pos") ?: preferences.subPos.get(), it)
          },
          title = { Text(stringResource(R.string.player_sheets_sub_override_ass)) },
        )
        val subScale by preferences.subScale.collectAsState()
        val subPos by PlaybackSession.propInt["sub-pos"].collectAsState()
        PanelConnectedTile(index = 1, itemCount = connectedItemCount) {
          SliderItem(
            label = stringResource(R.string.player_sheets_sub_scale),
            value = subScale.coerceIn(0f, MAX_SUBTITLE_SCALE),
            valueText = subScale.toFixed(2).toString(),
            onChange = {
              preferences.subScale.set(it)
              applySubtitleScales()
            },
            max = MAX_SUBTITLE_SCALE,
            enabled = scaleOptions.none(configOwnedOptions::contains),
            icon = {
              Icon(
                Icons.RoundedFilled.FormatSize,
                null,
              )
            },
          )
        }
        PanelConnectedTile(index = 2, itemCount = connectedItemCount) {
          SliderItem(
            label = stringResource(R.string.player_sheets_sub_position),
            value = subPos ?: preferences.subPos.get(),
            valueText = (subPos ?: preferences.subPos.get()).toString(),
            onChange = {
              preferences.subPos.set(it)
              applySubtitleLayout(it, preferences.overrideAssSubs.get())
            },
            max = 150,
            enabled = layoutOptions.none(configOwnedOptions::contains),
            icon = {
              Icon(
                Icons.RoundedFilled.AlignVerticalCenter,
                null,
              )
            },
          )
        }
        PanelConnectedTile(index = connectedItemCount - 1, itemCount = connectedItemCount) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.smaller),
            horizontalArrangement = Arrangement.End,
          ) {
            TextButton(
              enabled = miscellaneousOptions.none(configOwnedOptions::contains),
              onClick = {
                val defaultSubPos = preferences.subPos.deleteAndGet()
                preferences.subScale.delete()
                applySubtitleScales()
                val defaultOverride = preferences.overrideAssSubs.deleteAndGet()
                overrideAssSubs = defaultOverride
                applySubtitleLayout(defaultSubPos, defaultOverride)
              },
            ) {
              Row {
                Icon(Icons.RoundedFilled.EditOff, null)
                Text(stringResource(R.string.generic_reset))
              }
            }
          }
        }
      }
    }
  }
}

/** Kodi's largest subtitle font is reached well before this, at the default size. */
private const val MAX_SUBTITLE_SCALE = 2f
