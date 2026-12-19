/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import androidx.annotation.StringRes
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import app.gyrolet.mpvrx.preferences.preference.getEnum

class AudioPreferences(
  preferenceStore: PreferenceStore,
) {
  val preferredLanguages = preferenceStore.getString("audio_preferred_languages")
  val defaultAudioDelay = preferenceStore.getInt("audio_delay_default")
  val pickerPath = preferenceStore.getString("audio_picker_path")
  val audioPitchCorrection = preferenceStore.getBoolean("audio_pitch_correction", true)
  val audioChannels = preferenceStore.getEnum("audio_channels", AudioChannels.AutoSafe)
  val volumeBoostCap = preferenceStore.getInt("audio_volume_boost_cap", 30)
  val ignoreAudioFocus = preferenceStore.getBoolean("ignore_audio_focus", false)
  /** Music and audiobooks keep playing when mpvRx is removed from Recents; video always ends. */
  val keepAudioOnTaskRemoved = preferenceStore.getBoolean("audio_keep_on_task_removed", true)
  val volumeNormalization = preferenceStore.getBoolean("audio_volume_normalization", false)
  // On by default: supported tracks render spatially (passthrough still wins
  // when the output accepts it, and engine failures fall back to native decoding).
  val omniphonyEnabled = preferenceStore.getBoolean("audio_omniphony_enabled", true)
  val omniphonyOutput = preferenceStore.getEnum("audio_omniphony_output", OmniphonyOutput.Headphones)
  val omniphonyVirtualRoomLayout = preferenceStore.getEnum("audio_omniphony_virtual_room_layout", OmniphonyOutput.Surround714)
  val omniphonyObjectsOnly = preferenceStore.getBoolean("audio_omniphony_objects_only", false)
  val omniphonyKeepConfig = preferenceStore.getBoolean("audio_omniphony_keep_config", false)
  val omniphonyHrtf = preferenceStore.getEnum("audio_omniphony_hrtf", OmniphonyHrtf.Kemar)
  val omniphonyPlacement = preferenceStore.getEnum("audio_omniphony_placement", OmniphonyPlacement.Default)
  val omniphonyHeightGen = preferenceStore.getEnum("audio_omniphony_height_gen", OmniphonyHeightGen.Off)
  val omniphonyHeadTracking = preferenceStore.getBoolean("audio_omniphony_head_tracking", false)
  val omniphonyCustomLayoutName = preferenceStore.getString("audio_omniphony_custom_layout_name")
  val omniphonyHrtfFileName = preferenceStore.getString("audio_omniphony_hrtf_file_name")
  val omniphonyBrirFileName = preferenceStore.getString("audio_omniphony_brir_file_name")
  /** Lifts dialogue and quiet sounds so playback stays intelligible at a low volume. */
  val nightMode = preferenceStore.getEnum("audio_night_mode", AudioNightMode.OFF)
  /** Extra gain in dB applied after the EQ, on top of mpv's own volume. */
  val amplificationDb = preferenceStore.getInt("audio_amplification_db", 0)
  /** Center (dialogue/vocal) trim in dB when a multichannel track is folded to stereo. */
  val centerMixDb = preferenceStore.getInt("audio_center_mix_db", 0)
  val skipSilence = preferenceStore.getBoolean("audio_skip_silence", false)

  /** mpvlib's --audio-crossfade between songs that play one after another; 0 is off. */
  val crossfadeSeconds = preferenceStore.getInt("audio_crossfade_seconds", 0)
  val drcEnabled = preferenceStore.getBoolean("audio_drc_enabled", false)
  val audioOutput = preferenceStore.getEnum("audio_output", AudioOutput.Auto)
  val audioPassthrough = preferenceStore.getEnum("audio_passthrough", AudioPassthrough.Off)
  val equalizerEnabled = preferenceStore.getBoolean("audio_equalizer_enabled", false)
  val equalizerMode = preferenceStore.getString("audio_equalizer_mode", "DYNAMIC")
  val autoEqProfile = preferenceStore.getString("audio_autoeq_profile", "")
  val autoEqEnabled = preferenceStore.getBoolean("audio_autoeq_enabled", true)
  val eqTargetInEar = preferenceStore.getBoolean("audio_eq_target_in_ear", false)
  val equalizerBands =
    preferenceStore.getObject(
      key = "audio_equalizer_bands",
      defaultValue = List(7) { 0f },
      serializer = { gains -> gains.joinToString(",") },
      deserializer = { stored ->
        val values = stored.split(',')
        List(7) { index ->
          values
            .getOrNull(index)
            ?.trim()
            ?.toFloatOrNull()
            ?.coerceIn(-12f, 12f) ?: 0f
        }
      },
    )
  val equalizerToneX = preferenceStore.getInt("audio_equalizer_tone_x", 0)
  val equalizerToneY = preferenceStore.getInt("audio_equalizer_tone_y", 0)
  val equalizerFocused = preferenceStore.getBoolean("audio_equalizer_focused", false)
  val equalizerVolumeBoost = preferenceStore.getInt("audio_equalizer_volume_boost", 0)
  val showAudioVisualizer = preferenceStore.getBoolean("show_audio_visualizer", true)
  val audioVisualizerStyle = preferenceStore.getEnum("audio_visualizer_style", AudioVisualizerStyle.Blob)
  val audioOrientation = preferenceStore.getEnum("audio_player_orientation", AudioPlayerOrientation.Auto)
  val dualPaneForTablet = preferenceStore.getBoolean("audio_dual_pane_for_tablet", true)
  val audioAmbientMode = preferenceStore.getBoolean("audio_ambient_mode", true)
  val immersiveArtwork = preferenceStore.getBoolean("audio_immersive_artwork", false)
  val swipeArtworkToSeek = preferenceStore.getBoolean("audio_swipe_artwork_to_seek", false)
  val tapArtworkSideToSeek = preferenceStore.getBoolean("audio_tap_artwork_side_to_seek", true)

  // Pinching the cover in the non-immersive music player sets this; it has no settings entry.
  val fullArtwork = preferenceStore.getBoolean("audio_full_artwork", false)

  val animatedAlbumArtwork = preferenceStore.getBoolean("audio_animated_album_artwork", false)
  val animatedArtworkAppleMusic = preferenceStore.getBoolean("audio_animated_artwork_apple_music", true)
  val animatedArtworkTidal = preferenceStore.getBoolean("audio_animated_artwork_tidal", true)
  val animatedArtworkSpotify = preferenceStore.getBoolean("audio_animated_artwork_spotify", true)
  val spotifySpDcCookie = preferenceStore.getString("spotify_sp_dc_cookie", "")
  val highQualityArtwork = preferenceStore.getBoolean("audio_high_quality_artwork", true)
  val audioWavySeekbar = preferenceStore.getBoolean("audio_wavy_seekbar", true)
  val showVolumeSlider = preferenceStore.getBoolean("audio_show_volume_slider", false)
  val enabledMusicTabs =
    preferenceStore.getStringSet(
      "enabled_music_tabs",
      setOf("SONGS", "ALBUMS", "ARTISTS", "PLAYLISTS", "FOLDERS"),
    )
  val musicTabOrder =
    preferenceStore.getObject(
      key = "music_tab_order",
      defaultValue = listOf("SONGS", "ALBUMS", "ARTISTS", "PLAYLISTS", "FOLDERS"),
      serializer = { list -> list.joinToString(",") },
      deserializer = { str ->
        val parsed = str.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val missing = listOf("SONGS", "ALBUMS", "ARTISTS", "PLAYLISTS", "FOLDERS") - parsed.toSet()
        parsed + missing
      },
    )

  /** Fetch from external lyric providers automatically only when local lyrics are absent. */
  val lyricsAutoFetchOnline = preferenceStore.getBoolean("lyrics_auto_fetch_online", true)
  val lyricsAutoTranslate = preferenceStore.getBoolean("lyrics_auto_translate", false)
  val lyricsTargetLanguage = preferenceStore.getString("lyrics_target_language", "en")
  val lyricsTranslationDisplayMode =
    preferenceStore.getEnum(
      "lyrics_translation_display_mode",
      LyricsTranslationDisplayMode.DualLine,
    )
  val floatingLyricsEnabled = preferenceStore.getBoolean("floating_lyrics_enabled", false)
  val floatingLyricsDockEnd = preferenceStore.getBoolean("floating_lyrics_dock_end", true)
  val floatingLyricsY = preferenceStore.getInt("floating_lyrics_y", 350)

  /** mpv's ao list: AudioTrack while this app's passthrough setting is in effect. */
  fun mpvAudioOutput(): String {
    val passthrough =
      if (MpvConfigOverridePolicy.isOwnedByMpvConf("audio-spdif")) AudioPassthrough.Off else audioPassthrough.get()
    return passthrough.audioOutput(audioOutput.get())
  }

  init {
    // Audio always plays in the background and video has one switch, so the per-video choice and
    // the old audio-only switches are gone.
    listOf(
      preferenceStore.getString("background_playback_behavior"),
      preferenceStore.getStringSet("background_playback_video_ids"),
      preferenceStore.getBoolean("audio_player_background_playback"),
      preferenceStore.getBoolean("play_audio_after_screen_lock"),
      preferenceStore.getBoolean("audio_spatial_audio"),
      preferenceStore.getBoolean("audio_omniphony_osc"),
      preferenceStore.getInt("audio_omniphony_osc_port"),
    ).filter { it.isSet() }.forEach { it.delete() }
  }

  companion object {
    const val MAX_CROSSFADE_SECONDS = 12
  }
}

enum class OmniphonyOutput(
  @StringRes val title: Int,
  /** Bundled layout asset stem under assets/orender/layouts/, null for plain binaural. */
  val layout: String? = null,
) {
  Headphones(R.string.pref_audio_omniphony_headphones),
  VirtualRoom(R.string.pref_audio_omniphony_virtual_room),
  Surround512(R.string.pref_audio_omniphony_512, "5.1.2"),
  Surround712(R.string.pref_audio_omniphony_712, "7.1.2"),
  Surround714(R.string.pref_audio_omniphony_714, "7.1.4"),
  Surround916(R.string.pref_audio_omniphony_916, "9.1.6"),
  Custom(R.string.pref_audio_omniphony_custom),
  ;

  val isBinaural: Boolean get() = this == Headphones || this == VirtualRoom
}

/** HRTF source for the binaural stage; [configValue] is `render.binaural.hrir_source`. */
enum class OmniphonyHrtf(
  @StringRes val title: Int,
  val configValue: String,
) {
  Kemar(R.string.pref_audio_omniphony_hrtf_kemar, "saf"),
  Synthetic(R.string.pref_audio_omniphony_hrtf_synthetic, "synthetic"),
  Pinna(R.string.pref_audio_omniphony_hrtf_pinna, "pinna"),
  Prtf(R.string.pref_audio_omniphony_hrtf_prtf, "prtf"),
  SofaFile(R.string.pref_audio_omniphony_hrtf_sofa, "sofa"),
  BrirRoom(R.string.pref_audio_omniphony_hrtf_brir, "brir"),
}

/** Where channel-bed sources sit; null keeps the engine defaults per family. */
enum class OmniphonyPlacement(
  @StringRes val title: Int,
  val configValue: String?,
) {
  Default(R.string.pref_audio_omniphony_placement_default, null),
  Sphere(R.string.pref_audio_omniphony_placement_sphere, "sphere"),
  Room(R.string.pref_audio_omniphony_placement_room, "room"),
}

/** Bed→height object generator for height-capable layouts; empty id disables it. */
enum class OmniphonyHeightGen(
  @StringRes val title: Int,
  val configValue: String,
) {
  Off(R.string.pref_audio_omniphony_height_off, ""),
  CopyUp(R.string.pref_audio_omniphony_height_copy, "copy_up"),
  Pad(R.string.pref_audio_omniphony_height_pad, "pad"),
  Dirac(R.string.pref_audio_omniphony_height_dirac, "dirac"),
}

enum class LyricsTranslationDisplayMode(
  @StringRes val title: Int,
) {
  DualLine(R.string.pref_lyrics_display_dual_line),
  Replace(R.string.pref_lyrics_display_replace),
}

enum class AudioPlayerOrientation(
  @StringRes val titleRes: Int,
) {
  Auto(R.string.pref_audio_channels_auto),
  Portrait(R.string.pref_player_orientation_portrait),
  Landscape(R.string.pref_player_orientation_landscape),
  Free(R.string.pref_player_orientation_free),
}

enum class AudioVisualizerStyle(
  @StringRes val title: Int,
) {
  Blob(R.string.pref_audio_visualizer_style_blob),
  Galaxy(R.string.pref_audio_visualizer_style_galaxy),
  Cuboid(R.string.pref_audio_visualizer_style_cuboid),
  Particle(R.string.pref_audio_visualizer_style_particle),
}

enum class AudioOutput(
  @StringRes val titleRes: Int,
  private val driver: String?,
) {
  Auto(R.string.pref_audio_output_auto, null),
  AudioTrack(R.string.pref_audio_output_audiotrack, "audiotrack"),
  AAudio(R.string.pref_audio_output_aaudio, "aaudio"),
  OpenSles(R.string.pref_audio_output_opensles, "opensles"),
  ;

  /** mpv's ao list. The trailing comma keeps the other drivers as fallbacks, e.g. AAudio before Android 8. */
  val mpvValue: String get() = driver?.let { "$it," }.orEmpty()
}

enum class AudioPassthrough(
  @StringRes val titleRes: Int,
  /** mpv's audio-spdif codec list. */
  val codecs: String,
) {
  Off(R.string.pref_audio_passthrough_off, ""),
  DolbyDigital(R.string.pref_audio_passthrough_dolby, "ac3,eac3"),
  DolbyDigitalAndDts(R.string.pref_audio_passthrough_dolby_dts, "ac3,eac3,dts"),
  All(R.string.pref_audio_passthrough_all, "ac3,eac3,dts,dts-hd,truehd"),
  ;

  /**
   * mpv's ao list while this passthrough mode is set. Only AudioTrack bitstreams: AAudio before
   * Android 14 and OpenSL ES open a passthrough format as PCM, so mpv would decode instead of
   * trying AudioTrack.
   */
  fun audioOutput(output: AudioOutput): String = if (this == Off) output.mpvValue else AudioOutput.AudioTrack.mpvValue
}

enum class AudioChannels(
  @StringRes val title: Int,
  val property: String,
  val value: String,
) {
  /** Let mpv prefer the source layout when the output device reports that it is supported. */
  Auto(R.string.pref_audio_channels_auto, "audio-channels", "auto"),

  /** Use the system-preferred layout and safely fall back to stereo. This is mpv's default. */
  AutoSafe(R.string.pref_audio_channels_auto_safe, "audio-channels", "auto-safe"),
  Mono(R.string.pref_audio_channels_mono, "audio-channels", "mono"),
  Stereo(R.string.pref_audio_channels_stereo, "audio-channels", "stereo"),

  /** Keep a 5.1 layout instead of letting the device fold a surround track to stereo. */
  Surround51(R.string.pref_audio_channels_surround, "audio-channels", "5.1"),
  ReverseStereo(R.string.pref_audio_channels_stereo_reversed, "af", "pan=[stereo|c0=c1|c1=c0]"),
}

/**
 * Night mode as upward compression: quiet sounds get the full makeup gain, loud ones less, and
 * full scale stays at full scale. The threshold is derived from the makeup so the compressor is
 * transparent at 0 dBFS.
 */
enum class AudioNightMode(
  @StringRes val title: Int,
  val makeupDb: Int,
  val ratio: Float,
) {
  OFF(R.string.pref_audio_night_mode_off, 0, 4f),
  LIGHT(R.string.pref_audio_night_mode_light, 6, 4f),
  MEDIUM(R.string.pref_audio_night_mode_medium, 10, 4f),
  STRONG(R.string.pref_audio_night_mode_strong, 15, 4f),
  ;

  /** Negative dB threshold; 4:1 compression with the makeup gain cancels out at 0 dBFS. */
  val thresholdDb: Float
    get() = if (makeupDb == 0) 0f else -(makeupDb * ratio / (ratio - 1f))
}
