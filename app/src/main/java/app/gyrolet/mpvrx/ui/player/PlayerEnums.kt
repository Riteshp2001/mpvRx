/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import androidx.annotation.StringRes
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.preferences.preference.Preference

enum class PlayerOrientation(
  @StringRes val titleRes: Int,
) {
  Free(R.string.pref_player_orientation_free),
  Video(R.string.pref_player_orientation_video),
  Portrait(R.string.pref_player_orientation_portrait),
  ReversePortrait(R.string.pref_player_orientation_reverse_portrait),
  SensorPortrait(R.string.pref_player_orientation_sensor_portrait),
  Landscape(R.string.pref_player_orientation_landscape),
  ReverseLandscape(R.string.pref_player_orientation_reverse_landscape),
  SensorLandscape(R.string.pref_player_orientation_sensor_landscape),
}

enum class ResumePlaybackMode(
  @StringRes val titleRes: Int,
  @StringRes val summaryRes: Int,
) {
  Always(
    R.string.pref_player_resume_mode_always,
    R.string.pref_player_resume_mode_always_summary,
  ),
  MinimumDuration(
    R.string.pref_player_resume_mode_min_duration,
    R.string.pref_player_resume_mode_min_duration_summary,
  ),
  Ask(
    R.string.pref_player_resume_mode_ask,
    R.string.pref_player_resume_mode_ask_summary,
  ),
  Never(
    R.string.pref_player_resume_mode_never,
    R.string.pref_player_resume_mode_never_summary,
  ),
}

/**
 * Governs resuming audio files from their saved position. Songs and audiobooks can each be
 * included or excluded, and this setting is independent of the video resume mode.
 */
enum class AudioResumeMode(
  @StringRes val titleRes: Int,
  @StringRes val summaryRes: Int,
) {
  PlayFromStart(
    R.string.pref_audio_resume_play_from_start,
    R.string.pref_audio_resume_play_from_start_summary,
  ),
  Always(
    R.string.pref_audio_resume_always,
    R.string.pref_audio_resume_always_summary,
  ),
  Audiobooks(
    R.string.pref_audio_resume_audiobooks,
    R.string.pref_audio_resume_audiobooks_summary,
  ),
  Songs(
    R.string.pref_audio_resume_songs,
    R.string.pref_audio_resume_songs_summary,
  ),
}

enum class VideoAspect(
  @StringRes val titleRes: Int,
) {
  Fit(R.string.player_aspect_fit),
  Stretch(R.string.player_aspect_stretch),
  Crop(R.string.player_aspect_crop),
}

enum class SingleActionGesture(
  @StringRes val titleRes: Int,
) {
  None(R.string.pref_gesture_double_tap_none),
  Seek(R.string.pref_gesture_double_tap_seek),
  PlayPause(R.string.pref_gesture_double_tap_play),
  Custom(R.string.pref_gesture_double_tap_custom),
}

enum class CustomKeyCodes(
  val keyCode: String,
) {
  DoubleTapLeft("MBTN_LEFT_DBL"),
  DoubleTapCenter("MBTN_MID_DBL"),
  DoubleTapRight("MBTN_RIGHT_DBL"),
  MediaPrevious("PREV"),
  MediaPlay("PLAYPAUSE"),
  MediaNext("NEXT"),
}

enum class Decoder(
  val title: String,
  val value: String,
) {
  AutoCopy("Auto", "auto-copy"),
  Auto("Auto", "auto"),
  SW("SW", "no"),
  HW("HW", "mediacodec-copy"),
  HWPlus("HW+", "mediacodec"),
  ;

  companion object {
    fun getDecoderFromValue(value: String): Decoder = Decoder.entries.firstOrNull { it.value == value } ?: Auto
  }
}

enum class Debanding(
  @StringRes val titleRes: Int,
) {
  None(R.string.player_sheets_deband_none),
  CPU(R.string.player_sheets_deband_cpu),
  GPU(R.string.player_sheets_deband_gpu),
}

/** Visual style of the ambient area around the video. */
enum class AmbientStyle(
  @StringRes val titleRes: Int,
) {
  /** Edge-sampled glow bleeding outward from the video borders. */
  Glow(R.string.ambient_glow),

  /** Soft blurred projection of the whole frame, like YouTube's Ambient Mode. */
  YouTube(R.string.ambient_style_youtube),

  /** GPU shader-based YouTube ambient mode imported from mpvEx. */
  YouTube2(R.string.ambient_style_youtube_2),

  // ── Fx ambient modes (ported from fx_ambient GLSL package) ──────────────────
  // These modes run as mpv OUTPUT hook shaders with user-adjustable parameters.

  /** Whole-frame soft projection extending into bars, blur grows with bar depth.
   *  Adapted from fx_ambient cinema(). */
  Cinema(R.string.ambient_cinema),

  /** Edge-parallel spatial smear that simulates light propagating outward.
   *  Inspired by fx_ambient echo(). */
  Echo(R.string.ambient_echo),

  /** Reflected / folded UV mirror of the video edge, blur grows with depth.
   *  Adapted from fx_ambient mirror() — top bar is dimmer than bottom. */
  Mirror(R.string.ambient_mirror),

  /** Authentic fx_ambient Glow (Ambilight) mode: each edge lights the dark beside it with
   *  physical dual-phase emitter curves, vibrance, and bicubic B-spline diffusion. */
  Ambilight(R.string.ambient_ambilight),
}

enum class MPVProfile(
  val displayName: String,
  val value: String,
) {
  Fast("Fast", "fast"),
  Default("Default", "default"),
  HighQuality("High Quality", "high-quality"),
  GpuHQ("GPU HQ", "gpu-hq"),
  LowLatency("Low Latency", "low-latency"),
  SwFast("SW Fast", "sw-fast"),
  ;

  override fun toString(): String = displayName

  companion object {
    fun fromValue(value: String): MPVProfile = entries.firstOrNull { it.value == value } ?: Fast
  }
}

enum class Sheets {
  None,
  PlaybackSpeed,
  SubtitleTracks,
  OnlineSubtitleSearch,
  AudioTracks,
  VideoQuality,
  Chapters,
  Decoders,
  More,
  SleepTimer,
  MusicSleepTimer,
  VideoZoom,
  AspectRatios,
  Playlist,
  AmbientConfig,
  FrameNavigation,
  Equalizer,
  AudioProperties,
  VisualizerStyle,
  Lyrics,
  LyricsProvider,
  LyricsEditor,
  LyricsTranslate,
  Scopes,
  PostProcessingConfig,
  MotionInterpolation,
  BookmarkEditor,
  AudiobookRewind,
  AudiobookSleepTimer,
  MediaInfo,
  AudioOutput,
}

enum class Panels {
  None,
  Clip,
  SubtitleSettings,
  SubtitleDelay,
  AudioDelay,
  VideoFilters,
  LuaScripts,
  HdrScreenOutput,
  PlayerSettings,
}

sealed class PlayerUpdates {
  data object None : PlayerUpdates()

  data object MultipleSpeed : PlayerUpdates()

  data class DynamicSpeedControl(
    val speed: Float,
  ) : PlayerUpdates()

  data object AspectRatio : PlayerUpdates()

  data object VideoZoom : PlayerUpdates()

  data class SubtitleZoom(
    val scale: Float,
    val secondary: Boolean = false,
  ) : PlayerUpdates()

  /**
   * A horizontal swipe seek, published once when the swipe starts. The chip reads the live target
   * from [PlayerViewModel.precisePosition], so finger moves never replace the player update.
   */
  data class HorizontalSeek(
    val startPosition: Float,
  ) : PlayerUpdates()

  data class ShowText(
    val value: String,
  ) : PlayerUpdates()

  data class ProviderStatusText(
    val value: String,
  ) : PlayerUpdates()

  data class ResumedFrom(
    val position: Int,
  ) : PlayerUpdates()

  data class ResumeAvailable(
    val position: Int,
  ) : PlayerUpdates()

  data object StartedAfresh : PlayerUpdates()

  data class RepeatMode(
    val mode: app.gyrolet.mpvrx.ui.player.RepeatMode,
  ) : PlayerUpdates()

  data class Shuffle(
    val enabled: Boolean,
  ) : PlayerUpdates()

  data class FrameInfo(
    val currentFrame: Int,
    val totalFrames: Int,
  ) : PlayerUpdates()
}

/**
 * Filter presets for quick video color adjustments.
 * Each preset defines specific values for brightness, saturation, contrast, gamma, hue, and sharpness.
 * Sharpness uses MPV's 'sharpen' property which ranges from -10 (blur) to 10 (sharp).
 */
enum class FilterPreset(
  @StringRes val displayNameRes: Int,
  @StringRes val descriptionRes: Int,
  val brightness: Int,
  val saturation: Int,
  val contrast: Int,
  val gamma: Int,
  val hue: Int,
  val sharpness: Int,
) {
  NONE(
    displayNameRes = R.string.filter_preset_none,
    descriptionRes = R.string.filter_preset_default_settings_with_no_adjustments,
    brightness = 0,
    saturation = 0,
    contrast = 0,
    gamma = 0,
    hue = 0,
    sharpness = 0,
  ),
  VIVID(
    displayNameRes = R.string.filter_preset_vivid,
    descriptionRes = R.string.filter_preset_enhanced_colors_with_crisp_details,
    brightness = 5,
    saturation = 25,
    contrast = 15,
    gamma = 0,
    hue = 0,
    sharpness = 0,
  ),
  WARM_TONE(
    displayNameRes = R.string.filter_preset_warm_tone,
    descriptionRes = R.string.filter_preset_warmer_colors_with_golden_tint,
    brightness = 5,
    saturation = 10,
    contrast = 5,
    gamma = 5,
    hue = 15,
    sharpness = 0,
  ),
  COOL_TONE(
    displayNameRes = R.string.filter_preset_cool_tone,
    descriptionRes = R.string.filter_preset_cooler_colors_with_blue_tint,
    brightness = 0,
    saturation = 5,
    contrast = 10,
    gamma = 0,
    hue = -15,
    sharpness = 0,
  ),
  SOFT_PASTEL(
    displayNameRes = R.string.filter_preset_soft_pastel,
    descriptionRes = R.string.filter_preset_soft_muted_colors_with_gentle_look,
    brightness = 10,
    saturation = -15,
    contrast = -10,
    gamma = 5,
    hue = 0,
    sharpness = 0,
  ),
  CINEMATIC(
    displayNameRes = R.string.filter_preset_cinematic,
    descriptionRes = R.string.filter_preset_film_like_color_grading_with_depth,
    brightness = -5,
    saturation = -10,
    contrast = 20,
    gamma = -5,
    hue = 5,
    sharpness = 0,
  ),
  DRAMATIC(
    displayNameRes = R.string.filter_preset_dramatic,
    descriptionRes = R.string.filter_preset_high_contrast_dramatic_look,
    brightness = -10,
    saturation = 15,
    contrast = 30,
    gamma = -10,
    hue = 0,
    sharpness = 0,
  ),
  NIGHT_MODE(
    displayNameRes = R.string.filter_preset_night_mode,
    descriptionRes = R.string.filter_preset_reduced_brightness_for_dark_environments,
    brightness = -20,
    saturation = -5,
    contrast = 5,
    gamma = -10,
    hue = 0,
    sharpness = 0,
  ),
  NOSTALGIC(
    displayNameRes = R.string.filter_preset_nostalgic,
    descriptionRes = R.string.filter_preset_vintage_film_look_with_soft_focus,
    brightness = 5,
    saturation = -20,
    contrast = 10,
    gamma = 0,
    hue = 20,
    sharpness = 0,
  ),
  GHIBLI_STYLE(
    displayNameRes = R.string.filter_preset_ghibli_style,
    descriptionRes = R.string.filter_preset_soft_dreamy_anime_colors,
    brightness = 8,
    saturation = 15,
    contrast = -5,
    gamma = 5,
    hue = 5,
    sharpness = 0,
  ),
  NEON_POP(
    displayNameRes = R.string.filter_preset_neon_pop,
    descriptionRes = R.string.filter_preset_vibrant_neon_like_colors_with_edge,
    brightness = 5,
    saturation = 40,
    contrast = 20,
    gamma = 0,
    hue = 0,
    sharpness = 0,
  ),
  DEEP_BLACK(
    displayNameRes = R.string.filter_preset_deep_black,
    descriptionRes = R.string.filter_preset_enhanced_blacks_for_oled_displays,
    brightness = -15,
    saturation = 5,
    contrast = 25,
    gamma = -15,
    hue = 0,
    sharpness = 0,
  ),
}

enum class VideoFilters(
  @StringRes val titleRes: Int,
  val preference: (DecoderPreferences) -> Preference<Int>,
  val mpvProperty: String,
  val min: Int = -100,
  val max: Int = 100,
) {
  BRIGHTNESS(
    R.string.player_sheets_filters_brightness,
    { it.brightnessFilter },
    "brightness",
  ),
  SATURATION(
    R.string.player_sheets_filters_Saturation,
    { it.saturationFilter },
    "saturation",
  ),
  CONTRAST(
    R.string.player_sheets_filters_contrast,
    { it.contrastFilter },
    "contrast",
  ),
  GAMMA(
    R.string.player_sheets_filters_gamma,
    { it.gammaFilter },
    "gamma",
  ),
  HUE(
    R.string.player_sheets_filters_hue,
    { it.hueFilter },
    "hue",
  ),
  SHARPNESS(
    titleRes = R.string.player_sheets_filters_sharpness,
    preference = { it.sharpnessFilter },
    mpvProperty = "sharpen",
    min = -10,
    max = 10,
  ),
}

enum class DebandSettings(
  @StringRes val titleRes: Int,
  val preference: (DecoderPreferences) -> Preference<Int>,
  val mpvProperty: String,
  val start: Int,
  val end: Int,
) {
  Iterations(
    R.string.player_sheets_deband_iterations,
    { it.debandIterations },
    "deband-iterations",
    0,
    16,
  ),
  Threshold(
    R.string.player_sheets_deband_threshold,
    { it.debandThreshold },
    "deband-threshold",
    0,
    200,
  ),
  Range(
    R.string.player_sheets_deband_range,
    { it.debandRange },
    "deband-range",
    1,
    64,
  ),
  Grain(
    R.string.player_sheets_deband_grain,
    { it.debandGrain },
    "deband-grain",
    0,
    200,
  ),
}
