/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.preference.Preference
import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import app.gyrolet.mpvrx.preferences.preference.getEnum
import app.gyrolet.mpvrx.ui.background.BackgroundType
import app.gyrolet.mpvrx.ui.background.RandomInterval
import app.gyrolet.mpvrx.ui.player.controls.components.rememberTvInitialFocusRequester
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusGroup
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.controls.components.tvInitialFocus
import app.gyrolet.mpvrx.ui.theme.AppTheme
import app.gyrolet.mpvrx.ui.theme.CustomThemeDefinition
import app.gyrolet.mpvrx.ui.theme.DarkMode
import app.gyrolet.mpvrx.ui.theme.WALLPAPER_DERIVED_THEME_NAME
import app.gyrolet.mpvrx.ui.theme.WallpaperScaleMode
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.utils.device.DeviceFormFactor
import app.gyrolet.mpvrx.utils.device.DevicePerformance
import kotlinx.collections.immutable.ImmutableList

enum class LiquidGlassHighlightStyle { Component, Default, Ambient, Plain }

@Stable
class AppearancePreferences(
  preferenceStore: PreferenceStore,
  context: Context,
) {
  companion object {
    const val CUSTOM_WALLPAPER_URI_KEY = "custom_wallpaper_uri"
  }

  private val television = DeviceFormFactor.isTelevision(context)

  val darkMode = preferenceStore.getEnum("dark_mode", DarkMode.System)
  val appTheme = preferenceStore.getEnum("app_theme", AppTheme.Lavender)
  val customTheme = preferenceStore.getString("custom_theme", "")
  val selectedCustomThemeName = preferenceStore.getString("selected_custom_theme_name", "")
  val customWallpaperUri = preferenceStore.getString(CUSTOM_WALLPAPER_URI_KEY, "")
  val customWallpaperZoom = preferenceStore.getFloat("custom_wallpaper_zoom", 1f)
  val customWallpaperOffsetX = preferenceStore.getFloat("custom_wallpaper_offset_x", 0f)
  val customWallpaperOffsetY = preferenceStore.getFloat("custom_wallpaper_offset_y", 0f)
  val customWallpaperScaleMode = preferenceStore.getEnum("custom_wallpaper_scale_mode", WallpaperScaleMode.Fit)
  val customWallpaperBlur = preferenceStore.getFloat("custom_wallpaper_blur", 0f)
  val customWallpaperAlpha = preferenceStore.getFloat("custom_wallpaper_alpha", 1f)
  val customWallpaperUseColors = preferenceStore.getBoolean("custom_wallpaper_use_colors", false)
  val amoledMode = preferenceStore.getBoolean("amoled_mode", false)
  val enableBounceAnimation = preferenceStore.getBoolean("enable_bounce_animation", false)

  // Opt-in: glass records the screen behind it every frame and moves player video to a TextureView.
  val liquidGlassEnabled = preferenceStore.getBoolean("liquid_glass_enabled", false)
  val liquidGlassInHdr = preferenceStore.getBoolean("liquid_glass_in_hdr", false)
  val liquidGlassInVideoPlayer = preferenceStore.getBoolean("liquid_glass_in_video_player", true)
  val liquidGlassInAudioPlayer = preferenceStore.getBoolean("liquid_glass_in_audio_player", true)
  val liquidGlassOpacity = preferenceStore.getFloat("liquid_glass_opacity", 1f)
  val liquidGlassBlur = preferenceStore.getFloat("liquid_glass_blur", 1f)
  val liquidGlassRefractionHeight = preferenceStore.getFloat("liquid_glass_refraction_height", 1f)
  val liquidGlassRefractionAmount = preferenceStore.getFloat("liquid_glass_refraction_amount", 1f)
  val liquidGlassDepthEffect = preferenceStore.getBoolean("liquid_glass_depth_effect", false)
  val liquidGlassChromaticAberration = preferenceStore.getBoolean("liquid_glass_chromatic_aberration", true)
  val liquidGlassVibrancy = preferenceStore.getBoolean("liquid_glass_vibrancy", true)
  val liquidGlassSaturation = preferenceStore.getFloat("liquid_glass_saturation", 1f)
  val liquidGlassBrightness = preferenceStore.getFloat("liquid_glass_brightness", 0f)
  val liquidGlassContrast = preferenceStore.getFloat("liquid_glass_contrast", 1f)
  val liquidGlassHighlightStyle =
    preferenceStore.getEnum(
      "liquid_glass_highlight_style",
      LiquidGlassHighlightStyle.Component,
    )
  val liquidGlassHighlightStrength = preferenceStore.getFloat("liquid_glass_highlight_strength", 1f)
  val liquidGlassHighlightWidth = preferenceStore.getFloat("liquid_glass_highlight_width", 1f)
  val liquidGlassHighlightBlur = preferenceStore.getFloat("liquid_glass_highlight_blur", 1f)
  val navigationBarGlow = preferenceStore.getBoolean("navigation_bar_glow", true)
  val connectedMiniPlayerNavigation = preferenceStore.getBoolean("connected_mini_player_navigation", true)

  // Android 11 and older have no RenderEffect blur for the floating bar.
  val legacyNavigationBar =
    preferenceStore.getBoolean("legacy_navigation_bar", Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
  val progressiveNavigationBlur = preferenceStore.getBoolean("progressive_navigation_blur", !DevicePerformance.isLowEnd)
  val useSystemFont = preferenceStore.getBoolean("use_system_font", false)
  val googleFontFamily = preferenceStore.getString("google_font_family", "")
  val googleFontRevision = preferenceStore.getInt("google_font_revision", 0)
  val appUiScale = preferenceStore.getFloat("app_ui_scale", 0.95f)
  val unlimitedNameLines = preferenceStore.getBoolean("unlimited_name_lines", false)
  val forceDarkPlayerButtonsBackground = preferenceStore.getBoolean("force_dark_player_buttons_background", false)
  val showMediaFormatBadges = preferenceStore.getBoolean("show_media_format_badges", true)
  val colorizeMediaFormatBadges = preferenceStore.getBoolean("colorize_media_format_badges", true)
  val showUnplayedOldVideoLabel = preferenceStore.getBoolean("show_unplayed_old_video_label", true)
  val unplayedOldVideoDays = preferenceStore.getInt("unplayed_old_video_days", 7)
  val showNetworkThumbnails = preferenceStore.getBoolean("show_network_thumbnails", false)
  val seekbarStyle = preferenceStore.getEnum("seekbar_style", SeekbarStyle.Thick)
  val portraitSeekbarPlacement =
    preferenceStore.getEnum("portrait_seekbar_placement", SeekbarPlacement.AboveButtons)
  val landscapeSeekbarPlacement =
    preferenceStore.getEnum("landscape_seekbar_placement", SeekbarPlacement.AboveButtons)
  val portraitPlaybackControlsPlacement =
    preferenceStore.getEnum("portrait_playback_controls_placement", PlaybackControlsPlacement.Center)

  // Reuse the existing key so an explicitly saved Center choice is restored.
  // Both legacy seekbar-relative values use the combined landscape button row.
  val landscapePlaybackControlsPlacement =
    preferenceStore.getEnum("landscape_playback_controls_placement", PlaybackControlsPlacement.Center)

  // Absolute background level: 0.55 keeps each button's designed tint, 1 is opaque, 0 is clear.
  // A new key, because "player_buttons_opacity" stored a multiplier whose 100% kept buttons translucent.
  val playerButtonsBackgroundOpacity = preferenceStore.getFloat("player_buttons_background_opacity", 0.55f)
  val showMusicTab = preferenceStore.getBoolean("show_music_tab", true)
  val showProfileTab = preferenceStore.getBoolean("show_profile_tab", true)
  val profileName = preferenceStore.getString("profile_name", "")
  val profileImagePath = preferenceStore.getString("profile_image_path", "")
  val profileSectionOrder =
    preferenceStore.profileLayoutOrder(
      "profile_section_order",
      ProfileSection.entries.map {
        it.name
      },
    )
  val profileHiddenSections = preferenceStore.getStringSet("profile_hidden_sections")
  val jellyfinHomeRowOrder =
    preferenceStore.profileLayoutOrder(
      "jellyfin_home_row_order",
      JellyfinHomeRow.entries.map {
        it.name
      },
    )
  val jellyfinHomeHiddenRows = preferenceStore.getStringSet("jellyfin_home_hidden_rows")
  val showNetworkTab = preferenceStore.getBoolean("show_network_tab", false)
  val showJellyfinTab = preferenceStore.getBoolean("show_jellyfin_tab", false)

  /**
   * Persistent visual order of bottom navigation tabs. The first tab in the order is the
   * default (root) destination shown on a fresh start; every tab including HOME can be
   * reordered and moved to/from that position.
   */
  val bottomNavigationOrder =
    preferenceStore.getObject(
      key = "bottom_navigation_tab_order",
      defaultValue = listOf("HOME", "MUSIC", "NETWORK", "JELLYFIN", "PROFILE"),
      serializer = { order -> order.joinToString(",") },
      deserializer = { stored ->
        val defaults = listOf("HOME", "MUSIC", "NETWORK", "JELLYFIN", "PROFILE")
        val parsed =
          stored
            .split(",")
            .map(String::trim)
            .filter { it in defaults }
            .distinct()
        parsed + defaults.filterNot { it in parsed }
      },
    )
  val showQuickPlayFab = preferenceStore.getBoolean("show_quick_play_fab", true)
  val quickPlayFabDirect = preferenceStore.getBoolean("quick_play_fab_direct", false)

  // Background animation (see ui/background)
  val backgroundType = preferenceStore.getEnum("background_type", BackgroundType.NONE)
  val backgroundParallax = preferenceStore.getBoolean("background_parallax", true)
  val backgroundOverWallpaper = preferenceStore.getBoolean("background_over_wallpaper", true)

  // Seasonal backdrops animate behind every screen; TV boxes start without them.
  val seasonalThemes = preferenceStore.getBoolean("seasonal_themes", !television)
  val randomBackgroundInterval = preferenceStore.getEnum("random_background_interval", RandomInterval.EACH_LAUNCH)
  val lastRandomBackground = preferenceStore.getString("last_random_background", "")
  val lastRandomBackgroundDay = preferenceStore.getLong("last_random_background_day", 0L)

  fun resetLiquidGlassOptions() {
    listOf<Preference<*>>(
      liquidGlassOpacity,
      liquidGlassBlur,
      liquidGlassRefractionHeight,
      liquidGlassRefractionAmount,
      liquidGlassDepthEffect,
      liquidGlassChromaticAberration,
      liquidGlassVibrancy,
      liquidGlassSaturation,
      liquidGlassBrightness,
      liquidGlassContrast,
      liquidGlassHighlightStyle,
      liquidGlassHighlightStrength,
      liquidGlassHighlightWidth,
      liquidGlassHighlightBlur,
    ).forEach { it.delete() }
  }

  val topLeftControls =
    preferenceStore.getString(
      "top_left_controls",
      "BACK_ARROW,VIDEO_TITLE",
    )

  val topRightControls =
    preferenceStore.getString(
      "top_right_controls",
      "AUDIO_TRACK,SUBTITLES,MORE_OPTIONS",
    )

  val bottomRightControls =
    preferenceStore.getString(
      "bottom_right_controls",
      "PLAYLIST,ASPECT_RATIO,SWITCH_PLAYER_LAYOUT",
    )

  val bottomLeftControls =
    preferenceStore.getString(
      "bottom_left_controls",
      "LOCK_CONTROLS,PLAYBACK_SPEED",
    )

  val portraitBottomControls =
    preferenceStore.getString(
      "portrait_bottom_controls",
      "SCREEN_ROTATION,SWITCH_PLAYER_LAYOUT,AUDIO_TRACK,SUBTITLES,PLAYBACK_SPEED,BACKGROUND_PLAYBACK,LOCK_CONTROLS,MORE_OPTIONS",
    )

  private val castButtonMigrationComplete =
    preferenceStore.getBoolean("cast_button_migration_complete", false)
  private val clipButtonMigrationComplete =
    preferenceStore.getBoolean("clip_button_migration_complete", false)
  private val switchPlayerLayoutButtonMigrationComplete =
    preferenceStore.getBoolean("switch_player_layout_button_migration_complete", false)

  init {
    // The advanced Liquid Glass optics rely on modern Android rendering primitives. A restored
    // preference must not re-enable the expensive glass path on Android 11 or below.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && liquidGlassEnabled.get()) {
      liquidGlassEnabled.set(false)
    }

    // Retired manually created palettes remain archived in custom_theme. Never apply them.
    // Still migrate an old standalone wallpaper palette, if one was stored before collections.
    val selectedPalette = selectedCustomThemeName.get()
    if (selectedPalette.isNotBlank() && selectedPalette != WALLPAPER_DERIVED_THEME_NAME) {
      selectedCustomThemeName.set("")
    } else if (
      selectedPalette.isBlank() &&
      CustomThemeDefinition.parse(customTheme.get())?.name == WALLPAPER_DERIVED_THEME_NAME
    ) {
      selectedCustomThemeName.set(WALLPAPER_DERIVED_THEME_NAME)
    }

    // Only stored layouts predate the Cast and Clip buttons; the minimal defaults omit them on purpose.
    val landscapeLayoutStored =
      listOf(topLeftControls, topRightControls, bottomRightControls, bottomLeftControls).any { it.isSet() }
    val portraitLayoutStored = portraitBottomControls.isSet()

    if (!castButtonMigrationComplete.get()) {
      val landscapeButtons =
        listOf(
          topLeftControls.get(),
          topRightControls.get(),
          bottomRightControls.get(),
          bottomLeftControls.get(),
        ).flatMap { it.split(',') }
          .map { it.trim().uppercase() }
      if (landscapeLayoutStored && "CAST" !in landscapeButtons) {
        topRightControls.set("CAST,${topRightControls.get()}")
      }
      val portraitButtons = portraitBottomControls.get().split(',').map { it.trim().uppercase() }
      if (portraitLayoutStored && "CAST" !in portraitButtons) {
        portraitBottomControls.set("CAST,${portraitBottomControls.get()}")
      }
      castButtonMigrationComplete.set(true)
    }

    if (!clipButtonMigrationComplete.get()) {
      val landscapeButtons =
        listOf(
          topLeftControls.get(),
          topRightControls.get(),
          bottomRightControls.get(),
          bottomLeftControls.get(),
        ).flatMap { it.split(',') }
          .map { it.trim().uppercase() }
      if (landscapeLayoutStored && "CLIP" !in landscapeButtons) {
        bottomRightControls.set("${bottomRightControls.get()},CLIP")
      }
      val portraitButtons = portraitBottomControls.get().split(',').map { it.trim().uppercase() }
      if (portraitLayoutStored && "CLIP" !in portraitButtons) {
        portraitBottomControls.set("${portraitBottomControls.get()},CLIP")
      }
      clipButtonMigrationComplete.set(true)
    }

    if (!switchPlayerLayoutButtonMigrationComplete.get()) {
      val switchButton = PlayerButton.SWITCH_PLAYER_LAYOUT
      val usedButtons = mutableSetOf<PlayerButton>()
      listOf(topRightControls, bottomRightControls, bottomLeftControls).forEach {
        parseButtons(it.get(), usedButtons)
      }
      if (landscapeLayoutStored && switchButton !in usedButtons) {
        bottomRightControls.set(
          listOf(bottomRightControls.get(), switchButton.name).filter(String::isNotBlank).joinToString(","),
        )
      }
      if (portraitLayoutStored && switchButton !in parseButtons(portraitBottomControls.get(), mutableSetOf())) {
        portraitBottomControls.set(
          listOf(portraitBottomControls.get(), switchButton.name).filter(String::isNotBlank).joinToString(","),
        )
      }
      switchPlayerLayoutButtonMigrationComplete.set(true)
    }
  }

  fun parseButtons(
    csv: String,
    usedButtons: MutableSet<PlayerButton>,
  ): List<PlayerButton> =
    csv
      .splitToSequence(',')
      .map { it.trim().uppercase() }
      .mapNotNull { name ->
        try {
          PlayerButton.valueOf(name)
        } catch (_: IllegalArgumentException) {
          null
        }
      }.filter { it != PlayerButton.NONE }
      // A layout restored from the FongMi build must not show motion interpolation on another APK.
      .filter { it in allPlayerButtons || it == PlayerButton.BACK_ARROW || it == PlayerButton.VIDEO_TITLE }
      .filter { usedButtons.add(it) }
      .toList()
}

enum class SeekbarPlacement {
  AboveButtons,
  BelowButtons,
}

enum class PlaybackControlsPlacement(
  @StringRes val titleRes: Int,
) {
  Center(R.string.pref_layout_playback_center),
  AboveSeekbar(R.string.pref_layout_playback_above_seekbar),
  BelowSeekbar(R.string.pref_layout_playback_below_seekbar),
}

@Composable
fun MultiChoiceSegmentedButton(
  choices: ImmutableList<String>,
  selectedIndices: ImmutableList<Int>,
  onClick: (Int, Offset) -> Unit,
  modifier: Modifier = Modifier,
) {
  val initialFocusRequester =
    rememberTvInitialFocusRequester(
      enabled = choices.isNotEmpty(),
      requestKey = selectedIndices,
    )
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .tvFocusGroup()
        .padding(MaterialTheme.spacing.medium),
    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
  ) {
    choices.forEachIndexed { index, choice ->
      var buttonCenter by remember(choice) { mutableStateOf(Offset.Zero) }
      ToggleButton(
        checked = selectedIndices.contains(index),
        onCheckedChange = { onClick(index, buttonCenter) },
        modifier =
          Modifier
            .weight(1f)
            .then(
              if (index == selectedIndices.firstOrNull()) {
                Modifier.tvInitialFocus(initialFocusRequester)
              } else {
                Modifier
              },
            ).tvFocusHighlight(MaterialTheme.shapes.medium, focusedScale = 1.03f)
            .defaultMinSize(minHeight = MaterialTheme.spacing.extraLarge)
            .onGloballyPositioned { buttonCenter = it.boundsInWindow().center }
            .semantics { role = Role.RadioButton },
        colors =
          ToggleButtonDefaults.colors(
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
            contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
          ),
        shapes =
          when (index) {
            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
          },
      ) {
        Text(text = choice)
      }
    }
  }
}
