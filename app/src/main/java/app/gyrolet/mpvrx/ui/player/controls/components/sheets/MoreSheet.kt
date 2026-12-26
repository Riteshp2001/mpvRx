/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.anime4k.Anime4KManager
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton
import app.gyrolet.mpvrx.presentation.components.LocalPlaybackSheets
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.presentation.components.playbackChipColors
import app.gyrolet.mpvrx.ui.components.IconSwitch
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.HdrScreenMode
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.TrackNode
import app.gyrolet.mpvrx.ui.player.VideoAspect
import app.gyrolet.mpvrx.ui.player.anime4k.Anime4KUiState
import app.gyrolet.mpvrx.ui.player.controls.components.formatSpeed
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.videoZoomMultiplier
import org.koin.compose.koinInject
import java.util.Locale

private enum class MoreSection(val title: Int) {
  Picture(R.string.pref_player_orientation_video),
  Sound(R.string.pref_audio),
  Playback(R.string.pref_section_playback),
  Advanced(R.string.pref_section_advanced),
}

private data class MoreAction(
  val id: String,
  val section: MoreSection,
  val icon: AppIcon,
  val label: String,
  val onClick: () -> Unit,
  val value: String? = null,
  val enabled: Boolean = true,
  val highlighted: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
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
  onEnterHdrPanel: (() -> Unit)? = null,
  hdrMode: HdrScreenMode = HdrScreenMode.OFF,
  hdrEnabled: Boolean = true,
  onEnterZoomSheet: (() -> Unit)? = null,
  zoomValue: Float = 0f,
  zoomEnabled: Boolean = true,
  onEnterAspectSheet: (() -> Unit)? = null,
  aspect: VideoAspect = VideoAspect.Fit,
  customAspect: Double = -1.0,
  aspectEnabled: Boolean = true,
  onEnterAudioTracks: (() -> Unit)? = null,
  audioTrack: TrackNode? = null,
  onEnterSpeedSheet: (() -> Unit)? = null,
  speed: Float = 1f,
  speedEnabled: Boolean = true,
  loopA: String? = null,
  loopB: String? = null,
  onSetLoopA: (() -> Unit)? = null,
  onSetLoopB: (() -> Unit)? = null,
  onClearLoop: (() -> Unit)? = null,
  loopEnabled: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val advancedPreferences = koinInject<AdvancedPreferences>()
  val audioPreferences = koinInject<AudioPreferences>()
  val store = koinInject<PreferenceStore>()
  val favoritesPreference = remember(store) { store.getStringSet("player_more_favorites") }
  val favorites by favoritesPreference.collectAsState()
  val statisticsPage by advancedPreferences.enabledStatisticsPage.collectAsState()
  val enableLuaScripts by advancedPreferences.enableLuaScripts.collectAsState()
  val selectedLuaScripts by advancedPreferences.selectedLuaScripts.collectAsState()
  val mpvConfStorageLocation by advancedPreferences.mpvConfStorageUri.collectAsState()
  val equalizerActive by audioPreferences.equalizerEnabled.collectAsState()
  val sleepAtEnd by PlaybackSession.sleepAtSongEnd.collectAsStateWithLifecycle()
  val off = stringResource(R.string.player_sheets_tracks_off)
  val on = stringResource(R.string.audio_info_on)
  val scriptsHighlighted = enableLuaScripts && selectedLuaScripts.isNotEmpty()
  val useOverlayLayout = LocalPlaybackSheets.current
  val timerValue =
    when {
      remainingTime > 0 -> stringResource(R.string.timer_remaining, DateUtils.formatElapsedTime(remainingTime.toLong()))
      sleepAtEnd -> stringResource(R.string.timer_end_of_video)
      else -> off
    }
  val scriptsValue =
    when {
      mpvConfStorageLocation.isBlank() || !enableLuaScripts -> off
      selectedLuaScripts.isEmpty() -> stringResource(R.string.pref_manage_scripts_summary_none)
      selectedLuaScripts.size == 1 -> stringResource(R.string.pref_manage_scripts_summary_singular)
      else -> stringResource(R.string.pref_manage_scripts_summary_plural, selectedLuaScripts.size)
    }
  val audioValue = audioTrack?.let { getTrackTitle(it) }
  val actions = buildList<MoreAction> {
    onEnterHdrPanel?.let { open ->
      add(MoreAction("hdr", MoreSection.Picture, Icons.RoundedFilled.HdrOn, stringResource(R.string.btn_label_hdr), open,
        stringResource(hdrMode.shortTitleRes), hdrEnabled, hdrMode != HdrScreenMode.OFF))
    }
    add(MoreAction("filters", MoreSection.Picture, Icons.RoundedFilled.Tune, stringResource(R.string.player_sheets_filters_title),
      onEnterFiltersPanel, enabled = filtersEnabled))
    onEnterZoomSheet?.let { open ->
      add(MoreAction("zoom", MoreSection.Picture, Icons.RoundedFilled.ZoomIn, stringResource(R.string.btn_label_zoom), open,
        "${videoZoomMultiplier(zoomValue).formatSpeed()}×", zoomEnabled, zoomValue != 0f))
    }
    onEnterAspectSheet?.let { open ->
      add(MoreAction("aspect", MoreSection.Picture, Icons.RoundedFilled.AspectRatio, stringResource(R.string.btn_label_aspect), open,
        if (customAspect.isFinite() && customAspect > 0.0) String.format(Locale.getDefault(), "%.2f:1", customAspect) else stringResource(aspect.titleRes),
        aspectEnabled, (customAspect.isFinite() && customAspect > 0.0) || aspect != VideoAspect.Fit))
    }
    onEnterAudioTracks?.let { open ->
      add(MoreAction("audio", MoreSection.Sound, Icons.RoundedFilled.Audiotrack, stringResource(R.string.btn_label_audio), open, audioValue))
    }
    onEnterEqualizerSheet?.let { open ->
      add(MoreAction("equalizer", MoreSection.Sound, Icons.RoundedFilled.Equalizer, stringResource(R.string.btn_label_equalizer), open,
        if (equalizerActive) on else off, equalizerEnabled, equalizerActive))
    }
    onEnterSpeedSheet?.let { open ->
      add(MoreAction("speed", MoreSection.Playback, Icons.RoundedFilled.Speed, stringResource(R.string.btn_label_speed), open,
        "${speed.formatSpeed()}×", speedEnabled, speed != 1f))
    }
    add(MoreAction("timer", MoreSection.Playback, Icons.RoundedFilled.Timer, stringResource(R.string.timer_title),
      onOpenSleepTimerSheet, timerValue, highlighted = remainingTime > 0 || sleepAtEnd))
    add(MoreAction("scripts", MoreSection.Advanced, Icons.RoundedFilled.Code, stringResource(R.string.pref_section_scripts),
      onEnterLuaScriptsPanel, scriptsValue, enabled = mpvConfStorageLocation.isNotBlank(), highlighted = scriptsHighlighted))
    onEnterSettingsPanel?.let { open ->
      add(MoreAction("settings", MoreSection.Advanced, Icons.RoundedFilled.Settings, stringResource(R.string.ui_settings), open))
    }
  }

  PlayerSheet(
    onDismissRequest,
    modifier,
    title = stringResource(R.string.player_sheets_more_title),
    customMaxWidth = if (useOverlayLayout) 560.dp else null,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // A pinned action appears only here, so it is reachable quickly without duplicates.
      val pinned = actions.filter { it.id in favorites }
      if (pinned.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          MoreSectionHeader(stringResource(R.string.player_settings_favorites))
          pinned.forEach { action ->
            key(action.id) {
              MoreActionRow(action = action, pinned = true, onToggleFavorite = {
                favoritesPreference.set(favoritesPreference.get() - action.id)
              })
            }
          }
        }
      }

      MoreSection.entries.forEach { section ->
        key(section) {
          val rows = actions.filter { it.section == section && it.id !in favorites }
          val hasAnime4K = section == MoreSection.Picture && anime4KUiState.isAvailable
          val hasLoop = section == MoreSection.Playback && onSetLoopA != null && onSetLoopB != null && onClearLoop != null
          val hasStats = section == MoreSection.Advanced && showStatistics
          if (rows.isNotEmpty() || hasAnime4K || hasLoop || hasStats) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              MoreSectionHeader(stringResource(section.title))
              rows.forEach { action ->
                key(action.id) {
                  MoreActionRow(action, pinned = false, onToggleFavorite = {
                    favoritesPreference.set(favoritesPreference.get() + action.id)
                  })
                }
              }
              if (hasAnime4K) {
                val modes = Anime4KManager.Mode.entries
                val selected = modes.firstOrNull { it.name == anime4KUiState.selectedMode } ?: Anime4KManager.Mode.OFF
                MoreDisclosure(
                  title = stringResource(R.string.anime4k_mode_title),
                  status = stringResource(selected.titleRes),
                ) {
                  if (anime4KUiState.isHighResolution && !anime4KUiState.enableIn4k) {
                    Text(
                      stringResource(R.string.ui_not_available_for_4k_8k_video),
                      color = MaterialTheme.colorScheme.error,
                      style = MaterialTheme.typography.bodySmall,
                    )
                  }
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    modes.forEach { mode ->
                      FilterChip(
                        selected = mode == selected,
                        enabled = anime4KEnabled && (anime4KUiState.allowHighRes || mode == Anime4KManager.Mode.OFF),
                        onClick = { onAnime4KModeSelected(mode) },
                        label = { Text(stringResource(mode.titleRes)) },
                        shape = TrackShape,
                        colors = playbackChipColors(),
                      )
                    }
                  }
                }
              }
              if (hasLoop) {
                MoreDisclosure(
                  title = stringResource(R.string.btn_label_ab_loop),
                  status = if (loopA != null || loopB != null) "A ${loopA ?: "—"} · B ${loopB ?: "—"}" else off,
                ) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    FilterChip(
                      selected = loopA != null,
                      enabled = loopEnabled,
                      onClick = { onSetLoopA?.invoke() },
                      label = { Text("A ${loopA ?: "—"}") },
                      shape = TrackShape,
                      colors = playbackChipColors(),
                    )
                    FilterChip(
                      selected = loopB != null,
                      enabled = loopEnabled,
                      onClick = { onSetLoopB?.invoke() },
                      label = { Text("B ${loopB ?: "—"}") },
                      shape = TrackShape,
                      colors = playbackChipColors(),
                    )
                    TextButton(onClick = { onClearLoop?.invoke() }, enabled = loopEnabled && (loopA != null || loopB != null)) {
                      Text(stringResource(R.string.generic_reset))
                    }
                  }
                }
              }
              if (hasStats) {
                MoreDisclosure(
                  title = stringResource(R.string.player_sheets_stats_page_title),
                  status = statisticsPageLabel(statisticsPage.coerceIn(0, 8)),
                ) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    (0..8).forEach { page ->
                      FilterChip(
                        selected = statisticsPage == page,
                        onClick = { PlaybackSession.setStatisticsPage(page) },
                        label = { Text(statisticsPageLabel(page)) },
                        shape = TrackShape,
                        colors = playbackChipColors(),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MoreSectionHeader(title: String) {
  Text(
    title,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.labelLarge,
    modifier = Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
  )
}

@Composable
private fun MoreActionRow(action: MoreAction, pinned: Boolean, onToggleFavorite: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Surface(
      onClick = action.onClick,
      enabled = action.enabled,
      shape = TrackShape,
      color = playbackRowColor(),
      contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (action.enabled) 1f else 0.46f),
      modifier = Modifier.weight(1f).tvFocusHighlight(TrackShape, enabled = action.enabled),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        val accent = if (action.enabled && action.highlighted) MaterialTheme.colorScheme.primary else LocalContentColor.current
        Icon(action.icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(action.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
          action.value?.let { value ->
            Text(value, style = MaterialTheme.typography.bodySmall, color = accent.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
        }
        Icon(Icons.RoundedFilled.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
      }
    }
    IconButton(
      onClick = onToggleFavorite,
      modifier = Modifier.tvFocusHighlight(TrackShape),
    ) {
      Icon(
        if (pinned) Icons.RoundedFilled.Favorite else Icons.RoundedFilled.FavoriteBorder,
        contentDescription = stringResource(if (pinned) R.string.player_settings_unpin else R.string.player_settings_pin) + ": " + action.label,
        tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun MoreDisclosure(title: String, status: String, content: @Composable () -> Unit) {
  var expanded by rememberSaveable(title) { mutableStateOf(false) }
  Surface(
    shape = TrackShape,
    color = playbackRowColor(),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Surface(
        onClick = { expanded = !expanded },
        color = Color.Transparent,
        shape = TrackShape,
        modifier = Modifier.fillMaxWidth().tvFocusHighlight(TrackShape),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Icon(
            if (expanded) Icons.RoundedFilled.ExpandLess else Icons.RoundedFilled.ExpandMore,
            contentDescription = stringResource(if (expanded) R.string.generic_collapse else R.string.generic_expand),
          )
        }
      }
      if (expanded) {
        Column(
          Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          content()
        }
      }
    }
  }
}

@Composable
private fun statisticsPageLabel(page: Int): String =
  when (page) {
    0 -> stringResource(R.string.player_sheets_tracks_off)
    8 -> stringResource(R.string.player_sheets_stats_page_console)
    else -> stringResource(R.string.player_sheets_stats_page_chip, page)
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
              colors = playbackChipColors(),
            )
          }
          FilterChip(
            shape = TrackShape,
            selected = endOfCurrentVideo,
            onClick = { onEndOfCurrentVideo() },
            label = { Text(stringResource(R.string.timer_end_of_video)) },
            leadingIcon = null,
            colors = playbackChipColors(),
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
