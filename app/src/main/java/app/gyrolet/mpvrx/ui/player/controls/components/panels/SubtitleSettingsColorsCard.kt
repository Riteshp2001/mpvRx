/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.SubtitlesPreferences
import app.gyrolet.mpvrx.preferences.preference.Preference
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.preferences.preference.deleteAndGet
import app.gyrolet.mpvrx.presentation.components.ExpandableCard
import app.gyrolet.mpvrx.presentation.components.SliderItem
import app.gyrolet.mpvrx.ui.components.ExpressiveColorPicker
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.FongMiMpv
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.applySubtitleLayout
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
fun SubtitleSettingsColorsCard(
  viewModel: PlayerViewModel,
  modifier: Modifier = Modifier,
  shape: Shape = MaterialTheme.shapes.large,
) {
  val preferences = koinInject<SubtitlesPreferences>()
  val configOwnedOptions = currentMpvConfigOverrideOptions()
  var isExpanded by remember { mutableStateOf(true) }
  ExpandableCard(
    isExpanded = isExpanded,
    onExpand = { isExpanded = !isExpanded },
    title = {
      Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
      ) {
        Icon(Icons.RoundedFilled.Palette, null)
        Text(stringResource(R.string.player_sheets_sub_colors_card_title))
      }
    },
    modifier = modifier.widthIn(max = CARDS_MAX_WIDTH),
    colors = panelCardsColors(),
    shape = shape,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
      AssOverrideWarningBanner(viewModel = viewModel, preferences = preferences)

      val colorTypes =
        remember { SubColorType.entries.filter { it != SubColorType.Image || FongMiMpv.isBuildSupported } }
      var currentColorType by remember { mutableStateOf(SubColorType.Text) }
      var currentColor by remember { mutableIntStateOf(getCurrentMPVColor(currentColorType)) }
      LaunchedEffect(currentColorType) {
        currentColor = getCurrentMPVColor(currentColorType)
      }
      val currentColorOptions =
        setOf(
          currentColorType.property,
        )
      val colorEditingEnabled = currentColorOptions.none(configOwnedOptions::contains)
      PanelConnectedTile(index = 0, itemCount = 5) {
        Row(
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(start = MaterialTheme.spacing.extraSmall, end = MaterialTheme.spacing.medium),
        ) {
          colorTypes.forEach { type ->
            IconToggleButton(
              checked = currentColorType == type,
              onCheckedChange = { currentColorType = type },
            ) {
              Icon(
                when (type) {
                  SubColorType.Text -> Icons.RoundedFilled.FormatColorText
                  SubColorType.Border -> Icons.RoundedFilled.BorderColor
                  SubColorType.Shadow -> Icons.RoundedFilled.Shadow
                  SubColorType.Background -> Icons.RoundedFilled.FormatColorFill
                  SubColorType.Image -> Icons.RoundedFilled.Image
                },
                null,
              )
            }
          }
          Text(stringResource(currentColorType.titleRes))
          Spacer(Modifier.weight(1f))
          TextButton(
            enabled = colorEditingEnabled,
            onClick = {
              resetColors(preferences, currentColorType)
              currentColor = getCurrentMPVColor(currentColorType)
            },
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.RoundedFilled.FormatColorReset, null)
              Text(stringResource(R.string.generic_reset))
            }
          }
        }
      }
      ExpressiveColorPicker(
        currentColor,
        attachedToHeader = true,
        enabled = colorEditingEnabled,
        wheelMaxSize = 200.dp,
        onColorChange = {
          currentColor = it
          currentColorType.preference(preferences).set(it)
          val hexColor = it.toColorHexString()
          PlaybackSession.setPropertyString(currentColorType.property, hexColor)
          // An image subtitle colour only shows while recolouring is on.
          if (currentColorType == SubColorType.Image && !preferences.imageSubsOverride.get()) {
            preferences.imageSubsOverride.set(true)
            PlaybackSession.setPropertyString("image-subs-override", "yes")
          }
        },
      )
      if (currentColorType == SubColorType.Image) {
        ImageSubtitleControls(preferences, configOwnedOptions)
      }
    }
  }
}

/** PGS, VobSub and DVB subtitles are pictures, so they get a recolour switch and brightness instead of styles. */
@Composable
private fun ImageSubtitleControls(
  preferences: SubtitlesPreferences,
  configOwnedOptions: Set<String>,
) {
  val recolor by preferences.imageSubsOverride.collectAsState()
  val brightness by preferences.imageSubsBrightness.collectAsState()
  ProvidePreferenceLocals {
    SwitchPreference(
      recolor,
      groupIndex = 0,
      groupSize = 2,
      enabled = "image-subs-override" !in configOwnedOptions,
      onValueChange = {
        preferences.imageSubsOverride.set(it)
        PlaybackSession.setPropertyString("image-subs-override", if (it) "yes" else "no")
      },
      title = { Text(stringResource(R.string.player_sheets_sub_image_recolor)) },
    )
  }
  PanelConnectedTile(index = 1, itemCount = 2) {
    SliderItem(
      label = stringResource(R.string.player_sheets_sub_image_brightness),
      value = brightness,
      valueText = brightness.toFixed(2).toString(),
      onChange = {
        preferences.imageSubsBrightness.set(it)
        PlaybackSession.setPropertyDouble("image-subs-brightness", it.toDouble())
      },
      max = 2f,
      min = 0.5f,
      // 0.05 steps between 0.5 and 2.0.
      steps = 29,
      enabled = "image-subs-brightness" !in configOwnedOptions,
      hapticLandmarks = listOf(1f),
      icon = { Icon(Icons.RoundedFilled.BrightnessMedium, null) },
    )
  }
}

fun Int.toColorHexString(): String {
  val a = (this shr 24 and 0xFF).toString(16).padStart(2, '0')
  val r = (this shr 16 and 0xFF).toString(16).padStart(2, '0')
  val g = (this shr 8 and 0xFF).toString(16).padStart(2, '0')
  val b = (this and 0xFF).toString(16).padStart(2, '0')
  return "#$a$r$g$b".uppercase()
}

enum class SubColorType(
  @StringRes val titleRes: Int,
  val property: String,
  val preference: (SubtitlesPreferences) -> Preference<Int>,
) {
  Text(
    R.string.player_sheets_subtitles_color_text,
    "sub-color",
    preference = SubtitlesPreferences::textColor,
  ),
  Border(
    R.string.player_sheets_subtitles_color_border,
    "sub-border-color",
    preference = SubtitlesPreferences::borderColor,
  ),
  Shadow(
    R.string.player_sheets_subtitles_color_shadow,
    "sub-shadow-color",
    preference = SubtitlesPreferences::shadowColor,
  ),

  /** Fills the box border styles. */
  Background(
    R.string.player_sheets_subtitles_color_background,
    "sub-back-color",
    preference = SubtitlesPreferences::backgroundColor,
  ),

  /** FongMi build only. */
  Image(
    R.string.player_sheets_subtitles_color_image,
    "image-subs-color",
    preference = SubtitlesPreferences::imageSubsColor,
  ),
}

fun resetColors(
  preferences: SubtitlesPreferences,
  type: SubColorType,
) {
  val hexColor =
    when (type) {
      SubColorType.Text -> preferences.textColor.deleteAndGet().toColorHexString()
      SubColorType.Border -> preferences.borderColor.deleteAndGet().toColorHexString()
      SubColorType.Shadow -> preferences.shadowColor.deleteAndGet().toColorHexString()
      SubColorType.Background -> preferences.backgroundColor.deleteAndGet().toColorHexString()
      SubColorType.Image -> {
        val recolor = preferences.imageSubsOverride.deleteAndGet()
        PlaybackSession.setPropertyString("image-subs-override", if (recolor) "yes" else "no")
        PlaybackSession.setPropertyDouble(
          "image-subs-brightness",
          preferences.imageSubsBrightness.deleteAndGet().toDouble(),
        )
        preferences.imageSubsColor.deleteAndGet().toColorHexString()
      }
    }
  PlaybackSession.setPropertyString(type.property, hexColor)
}

val getCurrentMPVColor: (SubColorType) -> Int = {
  PlaybackSession.getPropertyString(it.property)?.uppercase()?.toColorInt() ?: 0xFFFFFFFF.toInt()
}

@Composable
fun AssOverrideWarningBanner(
  viewModel: PlayerViewModel,
  preferences: SubtitlesPreferences,
  modifier: Modifier = Modifier,
) {
  val configOwnedOptions = currentMpvConfigOverrideOptions()
  val layoutOptions = setOf("sub-ass-override", "secondary-sub-ass-override", "sub-pos", "secondary-sub-pos")
  val overrideEnabled = layoutOptions.none(configOwnedOptions::contains)
  val subtitleTracks by viewModel.subtitleTracks.collectAsState()
  val activeSubTrack = subtitleTracks.find { it.isSelected }
  val isActiveSubAss =
    activeSubTrack?.codec?.contains("ass", ignoreCase = true) == true ||
      activeSubTrack?.codec?.contains("ssa", ignoreCase = true) == true

  var overrideAssSubs by remember {
    mutableStateOf(preferences.overrideAssSubs.get())
  }

  LaunchedEffect(preferences.overrideAssSubs.get()) {
    overrideAssSubs = preferences.overrideAssSubs.get()
  }

  if (isActiveSubAss && !overrideAssSubs) {
    androidx.compose.material3.Card(
      colors =
        androidx.compose.material3.CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.15f),
          contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
      border =
        androidx.compose.foundation.BorderStroke(
          width = 1.dp,
          color = MaterialTheme.colorScheme.error.copy(alpha = 0.3f),
        ),
      modifier =
        modifier
          .fillMaxWidth()
          .padding(horizontal = MaterialTheme.spacing.medium)
          .padding(bottom = MaterialTheme.spacing.medium),
    ) {
      Row(
        modifier = Modifier.padding(MaterialTheme.spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
      ) {
        Icon(
          Icons.RoundedFilled.Warning,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.player_sheets_sub_ass_override_warning),
            style = MaterialTheme.typography.bodySmall,
          )
          Spacer(Modifier.height(MaterialTheme.spacing.extraSmall))
          TextButton(
            enabled = overrideEnabled,
            onClick = {
              preferences.overrideAssSubs.set(true)
              overrideAssSubs = true
              applySubtitleLayout(PlaybackSession.getPropertyInt("sub-pos") ?: preferences.subPos.get(), true)
            },
            contentPadding =
              androidx.compose.foundation.layout
                .PaddingValues(horizontal = 0.dp, vertical = 0.dp),
          ) {
            Text(
              text =
                androidx.compose.ui.res
                  .stringResource(app.gyrolet.mpvrx.R.string.ui_enable_ass_override),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
  }
}
