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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.anime4k.Anime4KManager
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton
import app.gyrolet.mpvrx.presentation.components.LocalPlaybackSheets
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.PlayerSheetAction
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.ui.components.IconSwitch
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.anime4k.Anime4KUiState
import app.gyrolet.mpvrx.ui.theme.spacing
import org.koin.compose.koinInject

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

  // Video overlay: tools live in their own column (like the audio sheet's adjustments
  // column) instead of a cramped, horizontally scrolling header row. Other hosts keep
  // the original header actions and chip rows.
  val useOverlayLayout = LocalPlaybackSheets.current
  val timerLabel =
    if (remainingTime == 0) {
      stringResource(R.string.timer_title)
    } else {
      stringResource(R.string.timer_remaining, DateUtils.formatElapsedTime(remainingTime.toLong()))
    }

  PlayerSheet(
    onDismissRequest,
    modifier,
    title = stringResource(R.string.player_sheets_more_title),
    scrollHeaderActions = true,
    customMaxWidth = if (useOverlayLayout) 760.dp else null,
    actions = {
      if (!useOverlayLayout) {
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
      }
    },
  ) {
    if (useOverlayLayout) {
      MoreOverlayBody(
        timerLabel = timerLabel,
        remainingTime = remainingTime,
        showStatistics = showStatistics,
        statisticsPage = statisticsPage,
        onOpenSleepTimerSheet = onOpenSleepTimerSheet,
        onEnterEqualizerSheet = onEnterEqualizerSheet,
        equalizerEnabled = equalizerEnabled,
        onEnterFiltersPanel = onEnterFiltersPanel,
        filtersEnabled = filtersEnabled,
        onEnterLuaScriptsPanel = onEnterLuaScriptsPanel,
        scriptsEnabled = mpvConfStorageLocation.isNotBlank(),
        scriptsHighlighted = enableLuaScripts && selectedLuaScripts.isNotEmpty(),
        scriptsLabel = if (selectedLuaScripts.isEmpty()) "Scripts" else "Scripts (${selectedLuaScripts.size})",
        onEnterSettingsPanel = onEnterSettingsPanel,
        anime4KUiState = anime4KUiState,
        anime4KEnabled = anime4KEnabled,
        onAnime4KModeSelected = onAnime4KModeSelected,
        onStatisticsPageSelected = { page ->
          PlaybackSession.setStatisticsPage(page)
          if (page != 0) onDismissRequest()
        },
      )
    } else {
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
              shape = TrackShape,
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
              shape = TrackShape,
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

@Composable
private fun MoreOverlayBody(
  timerLabel: String,
  remainingTime: Int,
  showStatistics: Boolean,
  statisticsPage: Int,
  onOpenSleepTimerSheet: () -> Unit,
  onEnterEqualizerSheet: (() -> Unit)?,
  equalizerEnabled: Boolean,
  onEnterFiltersPanel: () -> Unit,
  filtersEnabled: Boolean,
  onEnterLuaScriptsPanel: () -> Unit,
  scriptsEnabled: Boolean,
  scriptsHighlighted: Boolean,
  scriptsLabel: String,
  onEnterSettingsPanel: (() -> Unit)?,
  anime4KUiState: Anime4KUiState,
  anime4KEnabled: Boolean,
  onAnime4KModeSelected: (Anime4KManager.Mode) -> Unit,
  onStatisticsPageSelected: (Int) -> Unit,
) {
  val statsLabels =
    (0..8).map { page ->
      when (page) {
        0 -> stringResource(R.string.player_sheets_tracks_off)
        8 -> stringResource(R.string.player_sheets_stats_page_console)
        else -> stringResource(R.string.player_sheets_stats_page_chip, page)
      }
    }
  val animeModes = Anime4KManager.Mode.entries
  val animeLabels = animeModes.map { stringResource(it.titleRes) }
  val animeSelectedIndex = animeModes.indexOfFirst { it.name == anime4KUiState.selectedMode }.coerceAtLeast(0)

  @Composable
  fun toolsColumn(scrollable: Boolean) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      MoreToolRow(
        icon = Icons.RoundedFilled.Timer,
        label = timerLabel,
        onClick = onOpenSleepTimerSheet,
        highlighted = remainingTime > 0,
      )
      if (onEnterEqualizerSheet != null) {
        MoreToolRow(
          icon = Icons.RoundedFilled.Equalizer,
          label = stringResource(R.string.btn_label_equalizer),
          onClick = onEnterEqualizerSheet,
          enabled = equalizerEnabled,
        )
      }
      MoreToolRow(
        icon = Icons.RoundedFilled.Tune,
        label = stringResource(R.string.player_sheets_filters_title),
        onClick = onEnterFiltersPanel,
        enabled = filtersEnabled,
      )
      MoreToolRow(
        icon = Icons.RoundedFilled.Code,
        label = scriptsLabel,
        onClick = onEnterLuaScriptsPanel,
        enabled = scriptsEnabled,
        highlighted = scriptsHighlighted,
      )
      if (onEnterSettingsPanel != null) {
        MoreToolRow(
          icon = Icons.RoundedFilled.Settings,
          label = stringResource(R.string.ui_settings),
          onClick = onEnterSettingsPanel,
        )
      }
    }
  }

  @Composable
  fun optionsColumn(scrollable: Boolean, optionColumns: Int) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (showStatistics) {
        Text(
          text = stringResource(R.string.player_sheets_stats_page_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        MoreOptionGrid(
          labels = statsLabels,
          selectedIndex = statisticsPage.coerceIn(statsLabels.indices),
          columns = optionColumns,
          onSelect = onStatisticsPageSelected,
        )
      }
      if (anime4KUiState.isAvailable) {
        Text(
          text = stringResource(R.string.anime4k_mode_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        if (anime4KUiState.isHighResolution && !anime4KUiState.enableIn4k) {
          Text(
            text = stringResource(R.string.ui_not_available_for_4k_8k_video),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        MoreOptionGrid(
          labels = animeLabels,
          selectedIndex = animeSelectedIndex,
          columns = 2,
          enabledFor = { index ->
            anime4KEnabled && (anime4KUiState.allowHighRes || animeModes[index] == Anime4KManager.Mode.OFF)
          },
          onSelect = { index -> onAnime4KModeSelected(animeModes[index]) },
        )
      }
    }
  }

  BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (maxWidth >= 540.dp) {
      // Audio-sheet style: tools in their own column, options in a second column;
      // each column scrolls independently inside a fixed height, so nothing jumps.
      Row(
        modifier = Modifier.fillMaxWidth().height(440.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Box(Modifier.weight(1f)) { toolsColumn(scrollable = true) }
        Box(Modifier.weight(1f)) { optionsColumn(scrollable = true, optionColumns = 3) }
      }
    } else {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        toolsColumn(scrollable = false)
        optionsColumn(scrollable = false, optionColumns = 3)
      }
    }
  }
}

@Composable
private fun MoreToolRow(
  icon: AppIcon,
  label: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  highlighted: Boolean = false,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = TrackShape,
    color =
      if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
      },
    contentColor =
      if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      val tint =
        if (highlighted) {
          MaterialTheme.colorScheme.onPrimaryContainer
        } else {
          MaterialTheme.colorScheme.primary
        }
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
      Text(
        label,
        Modifier.weight(1f),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Icon(
        Icons.RoundedFilled.ChevronRight,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
        tint = LocalContentColor.current.copy(alpha = 0.6f),
      )
    }
  }
}

@Composable
private fun MoreOptionGrid(
  labels: List<String>,
  selectedIndex: Int,
  columns: Int,
  enabledFor: (Int) -> Boolean = { true },
  onSelect: (Int) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    labels.chunked(columns).forEachIndexed { rowIndex, rowLabels ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        rowLabels.forEachIndexed { columnIndex, label ->
          val index = rowIndex * columns + columnIndex
          val selected = index == selectedIndex
          val enabled = enabledFor(index)
          Surface(
            shape = TrackShape,
            color =
              if (selected) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
              },
            contentColor =
              if (selected) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current,
            modifier =
              Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(TrackShape)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) { onSelect(index) },
          ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
              Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.48f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        repeat(columns - rowLabels.size) { Spacer(Modifier.weight(1f)) }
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
      // Height reserved while no timer runs, so starting one does not jump the sheet.
      Text(
        text =
          if (remainingTime > 0) {
            stringResource(R.string.timer_remaining, DateUtils.formatElapsedTime(remainingTime.toLong()))
          } else {
            ""
          },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().heightIn(min = 20.dp),
      )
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
              shape = TrackShape,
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
            shape = TrackShape,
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
