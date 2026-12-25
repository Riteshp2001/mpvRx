/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import app.gyrolet.mpvrx.preferences.preference.getEnum
import app.gyrolet.mpvrx.ui.player.SingleActionGesture

class GesturePreferences(
  preferenceStore: PreferenceStore,
) {
  val hapticFeedbackEnabled = preferenceStore.getBoolean("haptic_feedback_enabled", true)
  val mainPageSwipesEnabled = preferenceStore.getBoolean("main_page_swipes_enabled", true)
  val nestedTabSwipesEnabled = preferenceStore.getBoolean("nested_tab_swipes_enabled", true)
  val confirmBackToExit = preferenceStore.getBoolean("confirm_back_to_exit", false)
  val showSeekbarDuringHorizontalSeeking = preferenceStore.getBoolean("show_seekbar_during_horizontal_seeking", false)
  val preventSeekbarTap = preferenceStore.getBoolean("prevent_seekbar_tap", false)
  val useRelativeSeeking = preferenceStore.getBoolean("use_relative_seeking", true)
  val doubleTapToSeekDuration = preferenceStore.getInt("double_tap_to_seek_duration", 10)

  /** Base step of a D-pad seek on TV; holding the key scales it up. */
  val tvSeekDuration = preferenceStore.getInt("tv_seek_duration", 10)
  val requireDoubleTapForEverySeek = preferenceStore.getBoolean("require_double_tap_for_every_seek", false)
  val doubleTapSeekAreaWidth = preferenceStore.getInt("double_tap_seek_area_width", 35)
  val leftSingleActionGesture = preferenceStore.getEnum("left_double_tap_gesture", SingleActionGesture.Seek)
  val centerSingleActionGesture = preferenceStore.getEnum("center_drag_gesture", SingleActionGesture.PlayPause)
  val rightSingleActionGesture = preferenceStore.getEnum("right_drag_gesture", SingleActionGesture.Seek)
  val useSingleTapForLeft = preferenceStore.getBoolean("use_single_tap_for_left", false)
  val useSingleTapForCenter = preferenceStore.getBoolean("use_single_tap_for_center", false)
  val useSingleTapForRight = preferenceStore.getBoolean("use_single_tap_for_right", false)
  val mediaPreviousGesture = preferenceStore.getEnum("media_previous_gesture", SingleActionGesture.Seek)
  val mediaPlayGesture = preferenceStore.getEnum("media_play_gesture", SingleActionGesture.PlayPause)
  val mediaNextGesture = preferenceStore.getEnum("media_next_gesture", SingleActionGesture.Seek)
  val tapThumbnailToSelect = preferenceStore.getBoolean("tap_thumbnail_to_select", false)
  val centerVerticalSubtitlePositionGesture =
    preferenceStore.getBoolean("center_vertical_subtitle_position_gesture", true)
  val enableCenterSwipeUpGesture =
    preferenceStore.getBoolean("enable_center_swipe_up_gesture", true)
  val pinchToZoomSubtitles =
    preferenceStore.getBoolean("pinch_to_zoom_subtitles", true)
  val swipeSubtitlesToSeekDialog =
    preferenceStore.getBoolean("swipe_subtitles_to_seek_dialog", true)
  val swipeSubtitlesInvertDirection =
    preferenceStore.getBoolean("swipe_subtitles_invert_direction", false)

  init {
    val legacyMediaPreviousGesture =
      preferenceStore.getEnum("meda_previous_gesture", SingleActionGesture.Seek)
    if (!mediaPreviousGesture.isSet() && legacyMediaPreviousGesture.isSet()) {
      mediaPreviousGesture.set(legacyMediaPreviousGesture.get())
    }
    if (legacyMediaPreviousGesture.isSet()) {
      legacyMediaPreviousGesture.delete()
    }
  }
}
