/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.content.res.Configuration
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.anime4k.Anime4KManager
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.PlayerSheetAction
import app.gyrolet.mpvrx.ui.components.IconSwitch
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.anime4k.Anime4KUiState
import app.gyrolet.mpvrx.ui.theme.spacing
import org.koin.compose.koinInject
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MoreSheet(
  remainingTime: Int,
  onOpenSleepTimerSheet: () -> Unit,
  onDismissRequest: () -> Unit,
  onEnterFiltersPanel: () -> Unit,
  onEnterLuaScriptsPanel: () -> Unit,
  onEnterEqualizerSheet: (() -> Unit)? = null,
  onEnterSettingsPanel: (() -> Unit)? = null,
  anime4KUiState: Anime4KUiState,
  onAnime4KModeSelected: (Anime4KManager.Mode) -> Unit,
  filtersEnabled: Boolean = true,
  equalizerEnabled: Boolean = true,
  anime4KEnabled: Boolean = true,
  showStatistics: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val advancedPreferences = koinInject<AdvancedPreferences>()
  val statisticsPage by advancedPreferences.enabledStatisticsPage.collectAsState()
  val enableLuaScripts by advancedPreferences.enableLuaScripts.collectAsState()
  val selectedLuaScripts by advancedPreferences.selectedLuaScripts.collectAsState()
  val mpvConfStorageLocation by advancedPreferences.mpvConfStorageUri.collectAsState()
  val showActionLabels = LocalConfiguration.current.orientation != Configuration.ORIENTATION_PORTRAIT

  PlayerSheet(
    onDismissRequest,
    modifier,
    title = stringResource(R.string.player_sheets_more_title),
    scrollHeaderActions = true,
    actions = {
      val timerLabel =
        if (remainingTime == 0) {
          stringResource(R.string.timer_title)
        } else {
          stringResource(R.string.timer_remaining, DateUtils.formatElapsedTime(remainingTime.toLong()))
        }
      MoreHeaderAction(
        Icons.RoundedFilled.Timer,
        timerLabel,
        showActionLabels,
        onOpenSleepTimerSheet,
        highlighted = remainingTime > 0,
      )
      if (onEnterEqualizerSheet != null) {
        MoreHeaderAction(
          Icons.RoundedFilled.Equalizer,
          stringResource(R.string.btn_label_equalizer),
          showActionLabels,
          onEnterEqualizerSheet,
          enabled = equalizerEnabled,
        )
      }
      MoreHeaderAction(
        Icons.RoundedFilled.Tune,
        stringResource(R.string.player_sheets_filters_title),
        showActionLabels,
        onEnterFiltersPanel,
        enabled = filtersEnabled,
      )
      MoreHeaderAction(
        Icons.RoundedFilled.Code,
        if (selectedLuaScripts.isEmpty()) "Scripts" else "Scripts (${selectedLuaScripts.size})",
        showActionLabels,
        onEnterLuaScriptsPanel,
        enabled = mpvConfStorageLocation.isNotBlank(),
        highlighted = enableLuaScripts && selectedLuaScripts.isNotEmpty(),
      )
      if (onEnterSettingsPanel != null) {
        MoreHeaderAction(
          Icons.RoundedFilled.Settings,
          stringResource(R.string.ui_settings),
          showActionLabels,
          onEnterSettingsPanel,
        )
      }
    },
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (showStatistics) {
        Text(
          text = stringResource(R.string.player_sheets_stats_page_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
        ) {
          items(9, key = { it }) { page ->
            FilterChip(
              label = {
                Text(
                  when (page) {
                    0 -> stringResource(R.string.player_sheets_tracks_off)
                    8 -> stringResource(R.string.player_sheets_stats_page_console)
                    else -> stringResource(R.string.player_sheets_stats_page_chip, page)
                  },
                )
              },
              selected = statisticsPage == page,
              onClick = {
                // One coordinator owns the chips, the preference and mpv's stats.lua state; it
                // closes the console itself and keeps the overlay from being blind-toggled.
                PlaybackSession.setStatisticsPage(page)
                if (page != 0) onDismissRequest()
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  containerColor = playerSheetSelectionColor(false),
                  selectedContainerColor = playerSheetSelectionColor(true),
                  selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            )
          }
        }
      }

      // Standard Anime4K needs legacy gpu or gpu-next with Vulkan.
      if (anime4KUiState.isAvailable) {
        Text(
          text = stringResource(R.string.anime4k_mode_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )

        if (anime4KUiState.isHighResolution && !anime4KUiState.enableIn4k) {
          Text(
            text =
              androidx.compose.ui.res.stringResource(
                app.gyrolet.mpvrx.R.string.ui_not_available_for_4k_8k_video,
              ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(bottom = 4.dp),
          )
        }

        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
        ) {
          items(Anime4KManager.Mode.entries, key = { it.name }) { mode ->
            FilterChip(
              label = { Text(stringResource(mode.titleRes)) },
              selected = anime4KUiState.selectedMode == mode.name,
              enabled = anime4KEnabled && (anime4KUiState.allowHighRes || mode == Anime4KManager.Mode.OFF),
              colors =
                FilterChipDefaults.filterChipColors(
                  containerColor = playerSheetSelectionColor(false),
                  selectedContainerColor = playerSheetSelectionColor(true),
                  selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
              onClick = { onAnime4KModeSelected(mode) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MoreHeaderAction(
  icon: AppIcon,
  label: String,
  showLabel: Boolean,
  onClick: () -> Unit,
  enabled: Boolean = true,
  highlighted: Boolean = false,
) {
  if (!showLabel) {
    PlayerSheetAction(icon, label, onClick, enabled = enabled, highlighted = highlighted)
  } else {
    TextButton(onClick = onClick, enabled = enabled) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
      ) {
        val color = if (enabled && highlighted) MaterialTheme.colorScheme.primary else LocalContentColor.current
        Icon(icon, contentDescription = null, tint = color)
        Text(label, color = color, maxLines = 1)
      }
    }
  }
}

private val sleepTimerPresets = listOf(15, 30, 45, 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
  onDismissRequest: () -> Unit,
  onStartTimer: (Int, Boolean) -> Unit,
  onEndOfCurrentVideo: () -> Unit,
  remainingTime: Int,
) {
  val endOfCurrentVideo by PlaybackSession.sleepAtSongEnd.collectAsStateWithLifecycle()
  var minutes by remember { mutableIntStateOf(initialSleepTimerMinutes(remainingTime)) }
  var waitForCurrentVideo by rememberSaveable { mutableStateOf(false) }

  // Applying a timer keeps the sheet open so the remaining time and selections stay visible;
  // Cancel, swipe or back dismisses it.
  fun startTimer(minutesValue: Int) {
    onStartTimer(minutesValue * 60, waitForCurrentVideo)
  }

  PlayerSheet(
    onDismissRequest = onDismissRequest,
    title = stringResource(R.string.timer_title),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      if (remainingTime > 0) {
        Text(
          text = stringResource(R.string.timer_remaining, DateUtils.formatElapsedTime(remainingTime.toLong())),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      SleepTimerMinutesSlider(
        valueMinutes = minutes,
        onValueChange = { minutes = it },
      )
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .toggleable(
              value = waitForCurrentVideo,
              role = Role.Switch,
              onValueChange = { waitForCurrentVideo = it },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
          text = stringResource(R.string.timer_wait_for_current_video),
          modifier = Modifier.weight(1f),
          style = MaterialTheme.typography.bodyLarge,
        )
        IconSwitch(checked = waitForCurrentVideo, onCheckedChange = null)
      }
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.ui_quick_presets),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          sleepTimerPresets.forEach { presetMinutes ->
            FilterChip(
              selected = false,
              onClick = {
                minutes = presetMinutes
                startTimer(presetMinutes)
              },
              label = { Text(stringResource(R.string.generic_minutes_short, presetMinutes)) },
              leadingIcon = null,
              colors =
                FilterChipDefaults.filterChipColors(
                  containerColor = playerSheetSelectionColor(false),
                  selectedContainerColor = playerSheetSelectionColor(true),
                  selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            )
          }
          FilterChip(
            selected = endOfCurrentVideo,
            onClick = { onEndOfCurrentVideo() },
            label = { Text(stringResource(R.string.timer_end_of_video)) },
            leadingIcon = null,
            colors =
              FilterChipDefaults.filterChipColors(
                containerColor = playerSheetSelectionColor(false),
                selectedContainerColor = playerSheetSelectionColor(true),
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
              ),
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        TextButton(onClick = { onStartTimer(0, false) }) {
          Text(stringResource(R.string.generic_reset))
        }
        TextButton(onClick = onDismissRequest) {
          Text(stringResource(R.string.generic_cancel))
        }
        TextButton(onClick = { startTimer(minutes) }) {
          Text(stringResource(R.string.generic_ok))
        }
      }
    }
  }
}
