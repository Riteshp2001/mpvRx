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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AudioChannels
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.TrackSheet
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
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.ui.theme.themeToggleSubtitleColor
import app.gyrolet.mpvrx.ui.theme.themeToggleTitleColor
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics
import kotlinx.collections.immutable.ImmutableList
import org.koin.compose.koinInject
import java.util.Locale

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
  val equalizerActive by audioPreferences.equalizerEnabled.collectAsState()
  val initialFocusRequester = rememberTvInitialFocusRequester(tracks.isNotEmpty())
  val initialTrackId = remember(tracks) { tracks.firstOrNull { it.isSelected }?.id ?: tracks.firstOrNull()?.id }
  val (embeddedTracks, externalTracks) =
    remember(tracks) {
      tracks.partition { track -> track.external != true }
    }

  TrackSheet(
    onDismissRequest = onDismissRequest,
    title = stringResource(R.string.ui_audio_tab),
    modifier = modifier,
    tracks = {
      item(key = "add_audio_track") {
        Box(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
          PlaybackActionRow(Icons.RoundedFilled.Add, stringResource(R.string.player_sheets_add_ext_audio), onAddAudioTrack)
        }
      }
      if (embeddedTracks.isNotEmpty()) {
        item(key = "embedded_audio_tracks_header") {
          TrackSectionTitle(stringResource(R.string.player_sheets_embedded_audio_tracks))
        }
      }
      itemsIndexed(embeddedTracks, key = { _, track -> track.id }) { index, track ->
        AudioTrackCard(
          shape = connectedShape(index, embeddedTracks.size, ConnectedLayout.Vertical),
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
      itemsIndexed(externalTracks, key = { _, track -> track.id }) { index, track ->
        AudioTrackCard(
          shape = connectedShape(index, externalTracks.size, ConnectedLayout.Vertical),
          track = track,
          isSelected = track.isSelected,
          onClick = { onSelect(track) },
          modifier = if (track.id == initialTrackId) Modifier.tvInitialFocus(initialFocusRequester) else Modifier,
        )
      }
    },
    adjustments = {
      if (onOpenEqualizerSheet != null) {
        item(key = "equalizer") {
          Box(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
            PlaybackActionRow(
              Icons.RoundedFilled.Equalizer,
              stringResource(R.string.btn_label_equalizer),
              onOpenEqualizerSheet,
              enabled = equalizerControlEnabled,
              highlighted = equalizerControlEnabled && equalizerActive,
            )
          }
        }
      }
      item(key = "track_sync") { TrackSyncRow(DelayType.Audio) }
      item {
        Column(modifier = Modifier.fillMaxWidth()) {
          TrackSectionTitle(stringResource(R.string.pref_audio_channels))
          PlayerConnectedGrid(
            count = AudioChannels.entries.size,
            modifier = Modifier.padding(horizontal = 8.dp),
          ) { index, shape ->
            val channel = AudioChannels.entries[index]
            PlayerConnectedOption(
              selected = audioChannels == channel,
              enabled = if (channel == AudioChannels.ReverseStereo) reverseStereoEnabled else audioChannelsEnabled,
              onClick = {
                audioPreferences.audioChannels.set(channel)
                if (channel == AudioChannels.ReverseStereo) {
                  PlaybackSession.setPropertyString(AudioChannels.AutoSafe.property, AudioChannels.AutoSafe.value)
                } else {
                  PlaybackSession.setPropertyString(channel.property, channel.value)
                }
              },
              label = { Text(text = stringResource(id = channel.title)) },
              shape = shape,
            )
          }

          val volumeNormalization by audioPreferences.volumeNormalization.collectAsState()
          val skipSilence by audioPreferences.skipSilence.collectAsState()
          val drcEnabled by audioPreferences.drcEnabled.collectAsState()

          TrackSectionTitle(stringResource(R.string.pref_audio_effects))
          val dialogue by audioPreferences.dialogueBoost.collectAsState()
          val noise by audioPreferences.reduceNoise.collectAsState()
          PlaybackSwitchRow("Dialogue clarity", dialogue, audioEffectsEnabled,
            audioPreferences.dialogueBoost::set, shape = connectedShape(0, 2, ConnectedLayout.Vertical))
          PlaybackSwitchRow("Noise reduction", noise, audioEffectsEnabled,
            audioPreferences.reduceNoise::set, shape = connectedShape(1, 2, ConnectedLayout.Vertical))
          PlaybackSwitchRow(
            stringResource(R.string.pref_audio_volume_normalization_title),
            volumeNormalization,
            audioEffectsEnabled,
            audioPreferences.volumeNormalization::set,
            shape = connectedShape(0, 3, ConnectedLayout.Vertical),
          )
          PlaybackSwitchRow(
            stringResource(R.string.player_audio_skip_silence),
            skipSilence,
            audioEffectsEnabled,
            audioPreferences.skipSilence::set,
            shape = connectedShape(1, 3, ConnectedLayout.Vertical),
          )
          PlaybackSwitchRow(
            stringResource(R.string.pref_audio_drc_title),
            drcEnabled,
            audioEffectsEnabled,
            audioPreferences.drcEnabled::set,
            shape = connectedShape(2, 3, ConnectedLayout.Vertical),
          )
        }
      }
    },
  )
}

@Composable
internal fun PlaybackSwitchRow(
  label: String,
  checked: Boolean,
  enabled: Boolean = true,
  onChange: (Boolean) -> Unit,
  summary: String? = null,
  modifier: Modifier = Modifier,
  horizontalInset: Dp = 8.dp,
  contentHorizontalPadding: Dp = 20.dp,
  shape: Shape = connectedShape(0, 1, ConnectedLayout.Vertical),
  verticalInset: Dp = 2.dp,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = horizontalInset, vertical = verticalInset)
      .heightIn(min = 56.dp)
      .tvFocusHighlight(shape, enabled = enabled, focusedScale = 1.01f)
      .animatedPlayerSheetBackground(checked, shape)
      .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
      .padding(horizontal = contentHorizontalPadding, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      val alpha = if (enabled) 1f else 0.38f
      val titleColor = themeToggleTitleColor(checked, MaterialTheme.colorScheme.onSurface)
      Text(
        label,
        modifier = Modifier.themeTarget(
          ThemeColorRole.ToggleTitle, ThemeColorRole.ToggleCheckedTitle, ThemeColorRole.ToggleUncheckedTitle,
        ),
        style = MaterialTheme.typography.bodyLarge,
        color = titleColor.copy(alpha = titleColor.alpha * alpha),
      )
      if (summary != null) {
        val summaryColor = themeToggleSubtitleColor(checked, MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
          summary,
          modifier = Modifier.themeTarget(
            ThemeColorRole.ToggleSubtitle, ThemeColorRole.ToggleCheckedSubtitle, ThemeColorRole.ToggleUncheckedSubtitle,
          ),
          style = MaterialTheme.typography.bodySmall,
          color = summaryColor.copy(alpha = summaryColor.alpha * alpha),
        )
      }
    }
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
  shape: Shape = connectedShape(0, 1, ConnectedLayout.Vertical),
) {
  val haptics = rememberAppHaptics()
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
    border = playerSheetBorder(isSelected && enabled),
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
  shape: Shape = connectedShape(0, 1, ConnectedLayout.Vertical),
) {
  val haptics = rememberAppHaptics()
  val reducedMotion = AppMotion.playerReducedMotion()
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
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
    border = playerSheetBorder(isSelected && enabled),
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
      track.channelLayoutLabel()?.let { add(TrackBadge(it)) }
        ?: track.effectiveChannelCount?.let { channels ->
          val label =
            when (channels) {
              1L -> monoLabel
              2L -> stereoLabel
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
