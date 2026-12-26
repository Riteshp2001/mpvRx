/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AudioChannels
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.presentation.components.TrackSheet
import app.gyrolet.mpvrx.presentation.components.playbackChipColors
import app.gyrolet.mpvrx.ui.components.IconSwitch
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.TrackNode
import app.gyrolet.mpvrx.ui.player.controls.components.panels.DelayType
import app.gyrolet.mpvrx.ui.player.controls.components.panels.TrackSyncRow
import app.gyrolet.mpvrx.ui.player.controls.components.rememberTvInitialFocusRequester
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.controls.components.tvInitialFocus
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics
import java.util.Locale
import kotlinx.collections.immutable.ImmutableList
import org.koin.compose.koinInject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioTracksSheet(
  tracks: ImmutableList<TrackNode>,
  onSelect: (TrackNode) -> Unit,
  onAddAudioTrack: () -> Unit,
  onOpenEqualizerSheet: (() -> Unit)? = null,
  onDismissRequest: () -> Unit,
  equalizerControlEnabled: Boolean = true,
  audioChannelsEnabled: Boolean = true,
  reverseStereoEnabled: Boolean = true,
  audioEffectsEnabled: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val audioPreferences = koinInject<AudioPreferences>()
  val audioChannels by audioPreferences.audioChannels.collectAsState()
  val initialFocusRequester = rememberTvInitialFocusRequester(tracks.isNotEmpty())
  val initialTrackId = remember(tracks) { tracks.firstOrNull { it.isSelected }?.id ?: tracks.firstOrNull()?.id }
  val languages = remember(tracks) {
    tracks.mapNotNull { it.effectiveLang?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotEmpty) }.distinct().sorted()
  }
  var filter by remember(languages) { mutableStateOf<String?>(null) }
  var advancedExpanded by rememberSaveable { mutableStateOf(false) }
  val selectedTracks = remember(tracks) { tracks.filter { it.isSelected } }
  val (embeddedTracks, externalTracks) =
    remember(tracks, filter) {
      tracks.filter { !it.isSelected && (filter == null || it.effectiveLang?.trim().equals(filter, ignoreCase = true)) }
        .partition { track -> track.external != true }
    }

  TrackSheet(
    onDismissRequest = onDismissRequest,
    title = stringResource(R.string.ui_audio_tab),
    modifier = modifier,
    tracks = {
      items(selectedTracks, key = { track -> track.id }) { track ->
        AudioTrackCard(
          track = track,
          isSelected = true,
          onClick = { onSelect(track) },
          modifier = if (track.id == initialTrackId) Modifier.tvInitialFocus(initialFocusRequester) else Modifier,
        )
      }
      item(key = "track_sync") { TrackSyncRow(DelayType.Audio) }
      if (languages.size > 1) {
        item(key = "track_languages") { TrackLanguageFilter(languages, filter) { filter = it } }
      }
      item(key = "add_audio_track") {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
          PlaybackActionRow(Icons.RoundedFilled.Add, stringResource(R.string.player_sheets_add_ext_audio), onAddAudioTrack)
        }
      }
      if (embeddedTracks.isNotEmpty()) {
        item(key = "embedded_audio_tracks_header") {
          TrackSectionTitle(stringResource(R.string.player_sheets_embedded_audio_tracks))
        }
      }
      items(embeddedTracks, key = { track -> track.id }) { track ->
        AudioTrackCard(
          track = track,
          isSelected = track.isSelected,
          onClick = { onSelect(track) },
          modifier = if (track.id == initialTrackId) Modifier.tvInitialFocus(initialFocusRequester) else Modifier,
        )
      }
      if (externalTracks.isNotEmpty()) {
        item(key = "external_audio_tracks_header") {
          TrackSectionTitle(stringResource(R.string.player_sheets_external_audio_tracks))
        }
      }
      items(externalTracks, key = { track -> track.id }) { track ->
        AudioTrackCard(
          track = track,
          isSelected = track.isSelected,
          onClick = { onSelect(track) },
          modifier = if (track.id == initialTrackId) Modifier.tvInitialFocus(initialFocusRequester) else Modifier,
        )
      }
    },
    adjustments = {
      item(key = "audio_actions") {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          TrackDisclosure(stringResource(R.string.ui_advanced_options), advancedExpanded) {
            advancedExpanded = !advancedExpanded
          }
          if (advancedExpanded && onOpenEqualizerSheet != null) {
            PlaybackActionRow(
              Icons.RoundedFilled.Equalizer,
              stringResource(R.string.btn_label_equalizer),
              onOpenEqualizerSheet,
              enabled = equalizerControlEnabled,
            )
          }
        }
      }
      if (advancedExpanded) item(key = "audio_advanced_options") {
        Column(modifier = Modifier.fillMaxWidth()) {
          TrackSectionTitle(stringResource(R.string.pref_audio_channels))
          FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AudioChannels.entries.forEach {
              FilterChip(
                selected = audioChannels == it,
                enabled = if (it == AudioChannels.ReverseStereo) reverseStereoEnabled else audioChannelsEnabled,
                onClick = {
                  audioPreferences.audioChannels.set(it)
                  if (it == AudioChannels.ReverseStereo) {
                    PlaybackSession.setPropertyString(AudioChannels.AutoSafe.property, AudioChannels.AutoSafe.value)
                  } else {
                    PlaybackSession.setPropertyString(it.property, it.value)
                  }
                },
                label = { Text(text = stringResource(id = it.title)) },
                shape = TrackShape,
                leadingIcon = null,
                colors = playbackChipColors(),
              )
            }
          }

          val volumeNormalization by audioPreferences.volumeNormalization.collectAsState()
          val skipSilence by audioPreferences.skipSilence.collectAsState()
          val drcEnabled by audioPreferences.drcEnabled.collectAsState()

          TrackSectionTitle(stringResource(R.string.pref_audio_effects))
          AudioEffectSwitch(
            stringResource(R.string.pref_audio_volume_normalization_title),
            volumeNormalization,
            audioEffectsEnabled,
            audioPreferences.volumeNormalization::set,
          )
          AudioEffectSwitch(
            stringResource(R.string.player_audio_skip_silence),
            skipSilence,
            audioEffectsEnabled,
            audioPreferences.skipSilence::set,
          )
          AudioEffectSwitch(
            stringResource(R.string.pref_audio_drc_title),
            drcEnabled,
            audioEffectsEnabled,
            audioPreferences.drcEnabled::set,
          )
        }
      }
    },
  )
}

@Composable
private fun AudioEffectSwitch(
  label: String,
  checked: Boolean,
  enabled: Boolean,
  onChange: (Boolean) -> Unit,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 2.dp)
        .heightIn(min = 56.dp)
        .animatedPlayerSheetBackground(checked, MaterialTheme.shapes.medium)
        .toggleable(
          value = checked,
          enabled = enabled,
          role = Role.Switch,
          onValueChange = onChange,
        ).padding(horizontal = 20.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      label,
      modifier = Modifier.weight(1f),
      style = MaterialTheme.typography.bodyLarge,
    )
    IconSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
  }
}

@Composable
fun AudioTrackCard(
  track: TrackNode,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val haptics = rememberAppHaptics()
  val shape = TrackShape
  val containerColor = trackSurface(isSelected)
  val badges = audioTrackBadges(track)
  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 2.dp)
        .tvFocusHighlight(shape, enabled = enabled)
        .clip(shape)
        .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton) {
          onClick()
          if (!isSelected) haptics.selection(true)
        },
    shape = shape,
    color = containerColor,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
          text = getTrackTitle(track),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
          color = trackInk(isSelected),
        )
        TrackBadgeFlow(badges = badges, selected = isSelected)
      }
      TrackCheck(isSelected)
    }
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AudioTrackRow(
  title: String,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  details: String? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  val haptics = rememberAppHaptics()
  val reducedMotion = AppMotion.playerReducedMotion()
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val shape = TrackShape
  val containerColor = trackSurface(isSelected, pressed && enabled)
  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .tvFocusHighlight(shape, enabled = enabled)
        .appPressFeedback(interactionSource, enabled = enabled, pressedScale = 0.985f, reduceMotion = reducedMotion)
        .clip(shape)
        .selectable(
          selected = isSelected,
          enabled = enabled,
          role = Role.RadioButton,
          interactionSource = interactionSource,
          indication = androidx.compose.material3.ripple(),
          onClick = {
            onClick()
            if (!isSelected) haptics.selection(true)
          },
        ),
    shape = shape,
    color = containerColor,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = trackInk(isSelected).copy(alpha = if (enabled) 1f else 0.48f),
        )
        details?.let { value ->
          Text(value, style = MaterialTheme.typography.bodySmall,
            color = trackInk(isSelected).copy(alpha = if (enabled) 0.76f else 0.38f))
        }
      }
      TrackCheck(isSelected)
      trailing?.invoke()
    }
  }
}

@Composable
private fun audioTrackBadges(track: TrackNode): List<TrackBadge> {
  val defaultLabel = stringResource(R.string.theme_default)
  val forcedLabel = stringResource(R.string.track_badge_forced)
  val externalLabel = stringResource(R.string.track_badge_external)
  val descriptiveLabel = stringResource(R.string.track_badge_descriptive)
  val monoLabel = stringResource(R.string.pref_audio_channels_mono)
  val stereoLabel = stringResource(R.string.pref_audio_channels_stereo)
  return remember(track, defaultLabel, forcedLabel, externalLabel, descriptiveLabel, monoLabel, stereoLabel) {
    buildList {
      track.ytdlFormatId?.let { add(TrackBadge("#$it")) }
      track.effectiveLang?.takeIf(String::isNotBlank)?.let { add(TrackBadge(it.uppercase(Locale.ROOT))) }
      (track.codec?.takeIf(String::isNotBlank) ?: track.codecDesc?.takeIf(String::isNotBlank))
        ?.let { add(TrackBadge(it.uppercase(Locale.ROOT))) }
      track.demuxChannels?.takeIf(String::isNotBlank)?.let { add(TrackBadge(it)) }
        ?: track.audioChannels?.takeIf { it > 0 }?.let { channels ->
          val label =
            when (channels) {
              1L -> monoLabel
              2L -> stereoLabel
              6L -> "5.1"
              8L -> "7.1"
              else -> "${channels}ch"
            }
          add(TrackBadge(label))
        }
      track.effectiveBitrate
        ?.takeIf { it > 0L }
        ?.let { bitsPerSecond -> add(TrackBadge("${bitsPerSecond / 1_000L} kbps")) }
      if (track.default == true) add(TrackBadge(defaultLabel))
      if (track.forced == true) add(TrackBadge(forcedLabel))
      if (track.external == true) add(TrackBadge(externalLabel))
      if (track.visualImpaired == true) add(TrackBadge(descriptiveLabel))
    }.distinctBy(TrackBadge::text)
  }
}
