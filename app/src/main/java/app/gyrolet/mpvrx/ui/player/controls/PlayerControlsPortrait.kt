/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.PlayerButton
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.player.Panels
import app.gyrolet.mpvrx.ui.player.PlayerActivity
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.Sheets
import app.gyrolet.mpvrx.ui.player.VideoAspect
import app.gyrolet.mpvrx.ui.player.controls.components.ControlsButton
import app.gyrolet.mpvrx.ui.player.controls.components.ControlsGroup
import app.gyrolet.mpvrx.ui.player.controls.components.PlayerTitlePill
import app.gyrolet.mpvrx.ui.player.controls.components.ScrollInProgressTracker
import app.gyrolet.mpvrx.ui.player.controls.components.TrackScrollInProgress
import app.gyrolet.mpvrx.ui.player.controls.components.fadingHorizontalScroll
import app.gyrolet.mpvrx.ui.player.controls.components.playerButtonContentColor
import app.gyrolet.mpvrx.ui.theme.spacing
import dev.vivvvek.seeker.Segment
import org.koin.compose.koinInject

@Composable
fun TopPlayerControlsPortrait(
  mediaTitle: String?,
  onBackPress: () -> Unit,
  onOpenSheet: (Sheets) -> Unit,
  viewModel: PlayerViewModel,
  isTranslatingSub: Boolean = false,
  isRealtimeSubsActive: Boolean = false,
  realtimeSubsLanguage: String = "",
  realtimeSubsStatus: String = "",
  offlineStatus: String? = null,
  translationStatus: String = "",
  translatingTrackName: String = "",
) {
  PlayerButtonTheme {
    val playlistModeEnabled = viewModel.hasPlaylistSupport()

    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(top = MaterialTheme.spacing.medium),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ControlsGroup {
          ControlsButton(
            icon = Icons.RoundedFilled.ArrowBack,
            onClick = onBackPress,
            color = playerButtonContentColor(),
            modifier = Modifier.size(48.dp),
          )

          PlayerTitlePill(
            title = mediaTitle,
            playlistInfo = viewModel.getPlaylistInfo(),
            onOpenInfo = { onOpenSheet(Sheets.MediaInfo) },
            onOpenPlaylist = if (playlistModeEnabled) ({ onOpenSheet(Sheets.Playlist) }) else null,
            modifier = Modifier.padding(start = 4.dp),
          )
        }
      }

      androidx.compose.animation.AnimatedVisibility(
        visible = isTranslatingSub || isRealtimeSubsActive || offlineStatus != null,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it },
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(start = 14.dp, top = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Translate,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.tertiary,
          )
          Text(
            text =
              if (offlineStatus != null) {
                offlineStatus
              } else if (isRealtimeSubsActive) {
                "${stringResource(
                  R.string.realtime_subtitles_label,
                )}: ${realtimeSubsLanguage.ifBlank { "?" }} ${realtimeSubsStatus.ifBlank { "" }}"
              } else {
                "Translating ${translatingTrackName.ifBlank { "subs" }} ${translationStatus.ifBlank { "" }}"
              },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.tertiary,
          )
        }
      }

      val syncplayManager = org.koin.compose.koinInject<app.gyrolet.mpvrx.domain.syncplay.SyncplayManager>()
      val syncplayState by syncplayManager.state.collectAsState()

      androidx.compose.animation.AnimatedVisibility(
        visible = syncplayState.isConnected,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it },
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(start = 14.dp, top = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.CloudDownload,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.tertiary,
          )
          Text(
            text =
              stringResource(
                R.string.syncplay_player_status,
                syncplayState.room.orEmpty(),
                syncplayState.users.size,
              ),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.tertiary,
          )
        }
      }
    }
  }
}

@Composable
internal fun BottomPlayerControlsPortrait(
  buttons: List<PlayerButton>,
  showVideoQualitySelector: Boolean,
  chapters: List<Segment>,
  currentChapter: Int?,
  isSpeedNonOne: Boolean,
  currentZoom: Float,
  aspect: VideoAspect,
  mediaTitle: String?,
  decoder: app.gyrolet.mpvrx.ui.player.Decoder,
  playbackSpeed: Float,
  onBackPress: () -> Unit,
  onOpenSheet: (Sheets) -> Unit,
  onOpenPanel: (Panels) -> Unit,
  onOpenPopupPlayer: (Boolean) -> Unit,
  viewModel: PlayerViewModel,
  activity: PlayerActivity,
  alignToEnd: Boolean = false,
  horizontalArrangement: Arrangement.Horizontal =
    Arrangement.spacedBy(
      MaterialTheme.spacing.small,
      Alignment.CenterHorizontally,
    ),
  modifier: Modifier = Modifier,
  scrollTracker: ScrollInProgressTracker? = null,
) {
  PlayerButtonTheme {
    val enableLiquidGlass = liquidGlassActive()
    val scrollState = rememberScrollState()
    if (scrollTracker != null) {
      TrackScrollInProgress(scrollState, scrollTracker)
    }
    // fillMaxWidth hands the scroll content a minimum width, so a short row still centers.
    Row(
      modifier =
        modifier
          .fillMaxWidth()
          .fadingHorizontalScroll(
            scrollState,
            shadowRoom = if (enableLiquidGlass) PortraitActionShadowRoom else 0.dp,
          ).padding(horizontal = if (enableLiquidGlass) 8.dp else 0.dp),
      horizontalArrangement =
        if (alignToEnd) {
          Arrangement.spacedBy(MaterialTheme.spacing.small, Alignment.End)
        } else {
          horizontalArrangement
        },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      buttons.forEach { button ->
        val renderButton: @Composable () -> Unit = {
          RenderPlayerButton(
            button = button,
            chapters = chapters,
            currentChapter = currentChapter,
            isPortrait = true,
            isSpeedNonOne = isSpeedNonOne,
            currentZoom = currentZoom,
            aspect = aspect,
            mediaTitle = mediaTitle,
            onBackPress = onBackPress,
            onOpenSheet = onOpenSheet,
            onOpenPanel = onOpenPanel,
            onOpenPopupPlayer = onOpenPopupPlayer,
            viewModel = viewModel,
            activity = activity,
            decoder = decoder,
            playbackSpeed = playbackSpeed,
            buttonSize = 48.dp,
          )
        }
        // Unbounded scroll width would stretch a long title pill across the whole row.
        if (button ==
          PlayerButton.VIDEO_TITLE
        ) {
          Box(Modifier.widthIn(max = 220.dp)) { renderButton() }
        } else {
          renderButton()
        }
      }
      if (showVideoQualitySelector) {
        ControlsButton(
          icon = Icons.RoundedFilled.Hd,
          onClick = { onOpenSheet(Sheets.VideoQuality) },
          title = stringResource(R.string.player_video_quality_button),
          modifier = Modifier.size(48.dp),
        )
      }
    }
  }
}
