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
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.SubtitlesPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.preferences.preference.deleteAndGet
import app.gyrolet.mpvrx.presentation.components.ExpandableCard
import app.gyrolet.mpvrx.presentation.components.SliderItem
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.FongMiMpv
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.applySubtitleLayout
import app.gyrolet.mpvrx.ui.player.applySubtitleScales
import app.gyrolet.mpvrx.ui.player.applySubtitleSdhFilter
import app.gyrolet.mpvrx.ui.player.controls.CARDS_MAX_WIDTH
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.PlaybackSwitchRow
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.toFixed
import app.gyrolet.mpvrx.ui.player.controls.panelCardsColors
import app.gyrolet.mpvrx.ui.player.subtitleBlendMode
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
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
  val playerPreferences = koinInject<PlayerPreferences>()
  val configOwnedOptions = currentMpvConfigOverrideOptions()
  val layoutOptions = setOf("sub-ass-override", "secondary-sub-ass-override", "sub-pos", "secondary-sub-pos")
  val scaleOptions = setOf("sub-scale", "secondary-sub-scale")
  val blendOptions = setOf("blend-subtitles")
  val bidiOptions = setOf("sub-vsfilter-bidi-compat")
  val sdhFilterOptions = setOf("sub-filter-sdh", "sub-filter-sdh-harder")
  val fitOptions = setOf("sub-scale-with-window", "sub-use-margins")
  val showShift = FongMiMpv.isBuildSupported
  val shiftOptions = if (showShift) setOf("sub-offset-y", "secondary-sub-offset-y") else emptySet()
  val miscellaneousOptions =
    layoutOptions + scaleOptions + blendOptions + bidiOptions + sdhFilterOptions + fitOptions + shiftOptions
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
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var overrideAssSubs by remember {
          mutableStateOf(preferences.overrideAssSubs.get())
        }
        LaunchedEffect(preferences.overrideAssSubs.get()) {
          overrideAssSubs = preferences.overrideAssSubs.get()
        }
        val secondarySid by PlaybackSession.propInt["secondary-sid"].collectAsState()
        val isSecondaryActive =
          (secondarySid ?: PlaybackSession.getPropertyString("secondary-sid")?.toIntOrNull() ?: 0) > 0
        // Switches, then scale, position and (FongMi) vertical shift per track, followed by reset.
        PlaybackSwitchRow(
          shape = connectedShape(0, 7, ConnectedLayout.Vertical),
          horizontalInset = 0.dp,
          verticalInset = 0.dp,
          checked = overrideAssSubs,
          enabled = layoutOptions.none(configOwnedOptions::contains),
          onChange = {
            overrideAssSubs = it
            preferences.overrideAssSubs.set(it)
            applySubtitleLayout(PlaybackSession.getPropertyInt("sub-pos") ?: preferences.subPos.get(), it)
          },
          label = stringResource(R.string.player_sheets_sub_override_ass),
        )
        val matchSizeInPortrait by preferences.matchSubtitleSizeInPortrait.collectAsState()
        val subtitlesInsideVideo by preferences.subtitlesInsideVideo.collectAsState()
        PlaybackSwitchRow(
          shape = connectedShape(1, 7, ConnectedLayout.Vertical),
          horizontalInset = 0.dp,
          verticalInset = 0.dp,
          checked = matchSizeInPortrait,
          enabled = "sub-scale-with-window" !in configOwnedOptions,
          onChange = preferences.matchSubtitleSizeInPortrait::set,
          label = stringResource(R.string.pref_subtitles_match_size_portrait_title),
          summary = stringResource(R.string.pref_subtitles_match_size_portrait_summary),
        )
        PlaybackSwitchRow(
          shape = connectedShape(2, 7, ConnectedLayout.Vertical),
          horizontalInset = 0.dp,
          verticalInset = 0.dp,
          checked = subtitlesInsideVideo,
          enabled = "sub-use-margins" !in configOwnedOptions,
          onChange = preferences.subtitlesInsideVideo::set,
          label = stringResource(R.string.pref_subtitles_inside_video_title),
          summary = stringResource(R.string.pref_subtitles_inside_video_summary),
        )
        var secondaryPinchZoom by remember {
          mutableStateOf(preferences.secondarySubPinchZoom.get())
        }
        LaunchedEffect(preferences.secondarySubPinchZoom.get()) {
          secondaryPinchZoom = preferences.secondarySubPinchZoom.get()
        }
        PlaybackSwitchRow(
          shape = connectedShape(3, 7, ConnectedLayout.Vertical),
          horizontalInset = 0.dp,
          verticalInset = 0.dp,
          checked = secondaryPinchZoom,
          enabled = scaleOptions.none(configOwnedOptions::contains),
          onChange = {
            secondaryPinchZoom = it
            preferences.secondarySubPinchZoom.set(it)
          },
          label = stringResource(R.string.pref_subtitles_secondary_pinch_zoom),
          summary = stringResource(R.string.pref_subtitles_secondary_pinch_zoom_summary),
        )
        var blendSubtitlesWithVideo by remember {
          mutableStateOf(preferences.blendSubtitlesWithVideo.get())
        }
        PlaybackSwitchRow(
          shape = connectedShape(4, 7, ConnectedLayout.Vertical),
          horizontalInset = 0.dp,
          verticalInset = 0.dp,
          checked = blendSubtitlesWithVideo,
          enabled = blendOptions.none(configOwnedOptions::contains),
          onChange = {
            blendSubtitlesWithVideo = it
            preferences.blendSubtitlesWithVideo.set(it)
            val blendMode = subtitleBlendMode()
            PlaybackSession.setPropertyString("blend-subtitles", blendMode)
          },
          label = stringResource(R.string.player_sheets_sub_blend_with_video),
          summary = stringResource(R.string.player_sheets_sub_blend_with_video_summary),
        )
        var forceRtlSubtitles by remember {
          mutableStateOf(preferences.forceRtlSubtitles.get())
        }
        PlaybackSwitchRow(
          shape = connectedShape(5, 7, ConnectedLayout.Vertical),
          horizontalInset = 0.dp,
          verticalInset = 0.dp,
          checked = forceRtlSubtitles,
          enabled = bidiOptions.none(configOwnedOptions::contains),
          onChange = {
            forceRtlSubtitles = it
            preferences.forceRtlSubtitles.set(it)
            PlaybackSession.setPropertyString("sub-vsfilter-bidi-compat", if (it) "yes" else "no")
            PlaybackSession.command("sub-reload")
          },
          label = stringResource(R.string.player_sheets_sub_force_rtl),
          summary = stringResource(R.string.player_sheets_sub_force_rtl_summary),
        )
        var removeHI by remember {
          mutableStateOf(preferences.removeHI.get())
        }
        LaunchedEffect(preferences.removeHI.get()) {
          removeHI = preferences.removeHI.get()
        }
        PlaybackSwitchRow(
          shape = connectedShape(6, 7, ConnectedLayout.Vertical),
          horizontalInset = 0.dp,
          verticalInset = 0.dp,
          checked = removeHI,
          enabled = sdhFilterOptions.none(configOwnedOptions::contains),
          onChange = {
            removeHI = it
            preferences.removeHI.set(it)
            applySubtitleSdhFilter(it, reloadSubtitles = true)
          },
          label = stringResource(R.string.pref_subtitles_remove_hi_title),
          summary = stringResource(R.string.pref_subtitles_remove_hi_summary),
        )
        val subScale by preferences.subScale.collectAsState()
        val subPos by PlaybackSession.propInt["sub-pos"].collectAsState()
        val secondarySubScale by preferences.secondarySubScale.collectAsState()
        val secondarySubPos by PlaybackSession.propInt["secondary-sub-pos"].collectAsState()
        val subShift by preferences.subOffsetY.collectAsState()
        val secondarySubShift by preferences.secondarySubOffsetY.collectAsState()
        val positionCount = if (showShift) 3 else 2
        PanelControl(shape = connectedShape(0, positionCount, ConnectedLayout.Vertical)) {
          SliderItem(
            label =
              stringResource(
                if (isSecondaryActive) R.string.player_sheets_sub_primary_scale else R.string.player_sheets_sub_scale,
              ),
            value = subScale,
            valueText = subScale.toFixed(2).toString(),
            onChange = {
              preferences.subScale.set(it)
              applySubtitleScales()
            },
            max = 5f,
            enabled = scaleOptions.none(configOwnedOptions::contains),
            icon = {
              Icon(
                Icons.RoundedFilled.FormatSize,
                null,
              )
            },
          )
        }
        PanelControl(shape = connectedShape(1, positionCount, ConnectedLayout.Vertical)) {
          SliderItem(
            label =
              stringResource(
                if (isSecondaryActive) {
                  R.string.player_sheets_sub_primary_position
                } else {
                  R.string.player_sheets_sub_position
                },
              ),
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
        if (showShift) {
          PanelControl(shape = connectedShape(2, positionCount, ConnectedLayout.Vertical)) {
            SubtitleShiftSlider(
              label =
                stringResource(
                  if (isSecondaryActive) R.string.player_sheets_sub_primary_shift else R.string.player_sheets_sub_shift,
                ),
              value = subShift,
              enabled = "sub-offset-y" !in configOwnedOptions,
              onChange = {
                preferences.subOffsetY.set(it)
                PlaybackSession.setPropertyInt("sub-offset-y", it)
              },
            )
          }
        }
        if (isSecondaryActive) {
          PanelControl(shape = connectedShape(0, positionCount, ConnectedLayout.Vertical)) {
            SliderItem(
              label = stringResource(R.string.player_sheets_secondary_sub_scale),
              value = secondarySubScale,
              valueText = secondarySubScale.toFixed(2).toString(),
              onChange = {
                preferences.secondarySubScale.set(it)
                applySubtitleScales()
              },
              max = 5f,
              enabled = scaleOptions.none(configOwnedOptions::contains),
              icon = {
                Icon(Icons.RoundedFilled.FormatSize, null)
              },
            )
          }
          PanelControl(shape = connectedShape(1, positionCount, ConnectedLayout.Vertical)) {
            SliderItem(
              label = stringResource(R.string.player_sheets_secondary_sub_position),
              value = secondarySubPos ?: preferences.secondarySubPos.get(),
              valueText = (secondarySubPos ?: preferences.secondarySubPos.get()).toString(),
              onChange = {
                preferences.secondarySubPos.set(it)
                PlaybackSession.setPropertyInt("secondary-sub-pos", it)
              },
              max = 150,
              enabled = layoutOptions.none(configOwnedOptions::contains),
              icon = {
                Icon(Icons.RoundedFilled.AlignVerticalCenter, null)
              },
            )
          }
          if (showShift) {
            PanelControl(shape = connectedShape(2, positionCount, ConnectedLayout.Vertical)) {
              SubtitleShiftSlider(
                label = stringResource(R.string.player_sheets_secondary_sub_shift),
                value = secondarySubShift,
                enabled = "secondary-sub-offset-y" !in configOwnedOptions,
                onChange = {
                  preferences.secondarySubOffsetY.set(it)
                  PlaybackSession.setPropertyInt("secondary-sub-offset-y", it)
                },
              )
            }
          }
        }
        PanelControl {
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
                preferences.secondarySubScale.delete()
                applySubtitleScales()
                preferences.secondarySubPos.delete()
                val defaultOverride = preferences.overrideAssSubs.deleteAndGet()
                overrideAssSubs = defaultOverride
                applySubtitleLayout(defaultSubPos, defaultOverride)
                preferences.matchSubtitleSizeInPortrait.delete()
                preferences.subtitlesInsideVideo.delete()
                val defaultBlendSubtitles = preferences.blendSubtitlesWithVideo.deleteAndGet()
                blendSubtitlesWithVideo = defaultBlendSubtitles
                val blendMode = if (defaultBlendSubtitles && playerPreferences.isAmbientEnabled.get()) "video" else "no"
                PlaybackSession.setPropertyString("blend-subtitles", blendMode)
                val defaultForceRtl = preferences.forceRtlSubtitles.deleteAndGet()
                forceRtlSubtitles = defaultForceRtl
                PlaybackSession.setPropertyString("sub-vsfilter-bidi-compat", if (defaultForceRtl) "yes" else "no")
                val defaultRemoveHI = preferences.removeHI.deleteAndGet()
                removeHI = defaultRemoveHI
                applySubtitleSdhFilter(defaultRemoveHI)
                PlaybackSession.command("sub-reload")
                if (showShift) {
                  PlaybackSession.setPropertyInt("sub-offset-y", preferences.subOffsetY.deleteAndGet())
                  PlaybackSession.setPropertyInt(
                    "secondary-sub-offset-y",
                    preferences.secondarySubOffsetY.deleteAndGet(),
                  )
                }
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

/** FongMi's whole-track shift, in percent of the frame height; positive moves up. */
@Composable
private fun SubtitleShiftSlider(
  label: String,
  value: Int,
  enabled: Boolean,
  onChange: (Int) -> Unit,
) {
  SliderItem(
    label = label,
    value = value,
    valueText = if (value > 0) "+$value%" else "$value%",
    onChange = onChange,
    max = SUBTITLE_SHIFT_LIMIT,
    min = -SUBTITLE_SHIFT_LIMIT,
    enabled = enabled,
    hapticLandmarks = listOf(0),
    icon = { Icon(Icons.RoundedFilled.SwapVert, null) },
  )
}

private const val SUBTITLE_SHIFT_LIMIT = 50
