/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.motion.MotionInterpolation
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icons

/**
 * Represents a customizable button in the player controls.
 * Now includes an icon for the preference UI.
 */
enum class PlayerButton(
  val icon: AppIcon,
) {
  BACK_ARROW(Icons.RoundedFilled.ArrowBack),
  VIDEO_TITLE(Icons.RoundedFilled.Title),
  BOOKMARKS_CHAPTERS(Icons.RoundedFilled.Bookmarks),
  PLAYBACK_SPEED(Icons.RoundedFilled.Speed),
  DECODER(Icons.RoundedFilled.DeveloperBoard),
  HDR_MODE(Icons.RoundedFilled.HdrOff),
  SCREEN_ROTATION(Icons.RoundedFilled.ScreenRotation),
  FRAME_NAVIGATION(Icons.RoundedFilled.CameraAlt),
  VIDEO_ZOOM(Icons.RoundedFilled.ZoomIn),
  PICTURE_IN_PICTURE(Icons.RoundedFilled.PictureInPictureAlt),
  POPUP_PLAY(AppIcon(R.drawable.ic_popup_play, neutralTint = true)),
  CAST(Icons.RoundedFilled.Cast),
  ASPECT_RATIO(Icons.RoundedFilled.AspectRatio),
  LOCK_CONTROLS(Icons.RoundedFilled.LockOpen),
  VIDEO_QUALITY(Icons.RoundedFilled.Hd),
  AUDIO_TRACK(Icons.RoundedFilled.Audiotrack),
  SUBTITLES(Icons.RoundedFilled.Subtitles),
  CLIP(Icons.RoundedFilled.ContentCut),
  MORE_OPTIONS(Icons.RoundedFilled.MoreVert),
  CURRENT_CHAPTER(Icons.RoundedFilled.Bookmarks), // <-- CHANGED ICON
  REPEAT_MODE(Icons.RoundedFilled.Repeat),
  SHUFFLE(Icons.RoundedFilled.Shuffle),
  MIRROR(Icons.RoundedFilled.Flip),
  VERTICAL_FLIP(Icons.RoundedFilled.Flip),
  AB_LOOP(Icons.RoundedFilled.Repeat),
  CUSTOM_SKIP(Icons.RoundedFilled.FastForward),
  BACKGROUND_PLAYBACK(Icons.RoundedFilled.Headset),
  AMBIENT_MODE(Icons.RoundedFilled.BlurOff),
  POST_PROCESSING(Icons.RoundedFilled.PostProcessing), // lens aperture + sparkle
  TIME_NETWORK(Icons.RoundedFilled.AccessTime),
  EQUALIZER(Icons.RoundedFilled.Equalizer),
  SCOPES(Icons.RoundedFilled.Mystery),
  PLAYLIST(Icons.RoundedFilled.PlaylistPlay),
  MOTION_INTERPOLATION(Icons.RoundedFilled.MotionInterpolation),
  SWITCH_PLAYER_LAYOUT(Icons.RoundedFilled.ReplaceAudio),
  NONE(Icons.RoundedFilled.Bookmarks),
}

/**
 * A list of all buttons that the user can choose from in the customization menu.
 * Excludes NONE (placeholder) and constant buttons (BACK_ARROW, VIDEO_TITLE), and motion
 * interpolation on builds whose mpvlib variant does not include it.
 */
val allPlayerButtons =
  PlayerButton.values().filter {
    it != PlayerButton.NONE &&
      it != PlayerButton.BACK_ARROW &&
      it != PlayerButton.VIDEO_TITLE &&
      (it != PlayerButton.MOTION_INTERPOLATION || MotionInterpolation.isBuildSupported)
  }

/**
 * Gets the human-readable label for a player button.
 */
@Composable
fun getPlayerButtonLabel(button: PlayerButton): String =
  when (button) {
    PlayerButton.BACK_ARROW -> stringResource(R.string.btn_label_back)
    PlayerButton.VIDEO_TITLE -> stringResource(R.string.btn_label_title)
    PlayerButton.BOOKMARKS_CHAPTERS -> stringResource(R.string.btn_label_bookmarks)
    PlayerButton.PLAYBACK_SPEED -> stringResource(R.string.btn_label_speed)
    PlayerButton.DECODER -> stringResource(R.string.btn_label_decoder)
    PlayerButton.HDR_MODE -> stringResource(R.string.btn_label_hdr)
    PlayerButton.SCREEN_ROTATION -> stringResource(R.string.btn_label_rotation)
    PlayerButton.FRAME_NAVIGATION -> stringResource(R.string.btn_label_frame_nav)
    PlayerButton.VIDEO_ZOOM -> stringResource(R.string.btn_label_zoom)
    PlayerButton.PICTURE_IN_PICTURE -> stringResource(R.string.btn_label_pip)
    PlayerButton.POPUP_PLAY -> stringResource(R.string.popup_play_title)
    PlayerButton.CAST -> stringResource(R.string.btn_label_cast)
    PlayerButton.ASPECT_RATIO -> stringResource(R.string.btn_label_aspect)
    PlayerButton.LOCK_CONTROLS -> stringResource(R.string.btn_label_lock)
    PlayerButton.VIDEO_QUALITY -> stringResource(R.string.player_video_quality_button)
    PlayerButton.AUDIO_TRACK -> stringResource(R.string.btn_label_audio)
    PlayerButton.SUBTITLES -> stringResource(R.string.btn_label_subtitles)
    PlayerButton.CLIP -> stringResource(R.string.clip_action)
    PlayerButton.MORE_OPTIONS -> stringResource(R.string.btn_label_more)
    PlayerButton.CURRENT_CHAPTER -> stringResource(R.string.btn_label_chapter)
    PlayerButton.REPEAT_MODE -> stringResource(R.string.btn_label_repeat_mode)
    PlayerButton.SHUFFLE -> stringResource(R.string.btn_label_shuffle)
    PlayerButton.MIRROR -> stringResource(R.string.btn_label_mirror)
    PlayerButton.VERTICAL_FLIP -> stringResource(R.string.btn_label_vertical_flip)
    PlayerButton.AB_LOOP -> stringResource(R.string.btn_label_ab_loop)
    PlayerButton.CUSTOM_SKIP -> stringResource(R.string.btn_label_custom_skip)
    PlayerButton.BACKGROUND_PLAYBACK -> stringResource(R.string.btn_label_background_playback)
    PlayerButton.AMBIENT_MODE -> stringResource(R.string.btn_label_ambient)
    PlayerButton.POST_PROCESSING -> stringResource(R.string.btn_label_post_processing)
    PlayerButton.TIME_NETWORK -> stringResource(R.string.btn_label_time_network)
    PlayerButton.EQUALIZER -> stringResource(R.string.btn_label_equalizer)
    PlayerButton.SCOPES -> stringResource(R.string.btn_label_scopes)
    PlayerButton.PLAYLIST -> stringResource(R.string.ui_playlist)
    PlayerButton.MOTION_INTERPOLATION -> stringResource(R.string.btn_label_motion_interpolation)
    PlayerButton.SWITCH_PLAYER_LAYOUT -> stringResource(R.string.player_switch_to_audio)
    PlayerButton.NONE -> stringResource(R.string.btn_label_none)
  }
