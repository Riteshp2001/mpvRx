/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import app.gyrolet.mpvrx.preferences.preference.getEnum
import app.gyrolet.mpvrx.repository.subtitle.OnlineSubtitleSearchMode
import app.gyrolet.mpvrx.repository.subtitlehub.MpvRxSubtitleHubSources
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.panels.SubtitlesBorderStyle

const val DEFAULT_SUBTITLE_FONT_FAMILY = "sans-serif"
const val LEGACY_DEFAULT_SUBTITLE_FONT_FAMILY = "Google Sans Flex"

class SubtitlesPreferences(
  preferenceStore: PreferenceStore,
) {
  val preferredLanguages = preferenceStore.getString("sub_preferred_languages")
  val autoloadMatchingSubtitles = preferenceStore.getBoolean("sub_autoload_enabled", true)
  val autoEnableSubtitles = preferenceStore.getBoolean("sub_auto_enable", true)
  val saveBesideMedia = preferenceStore.getBoolean("sub_save_beside_media", true)

  val fontsFolder = preferenceStore.getString("sub_fonts_folder")
  val font = preferenceStore.getString("sub_font", "")
  val fontSize = preferenceStore.getInt("sub_font_size", 55)
  val subScale = preferenceStore.getFloat("sub_scale", 1f)
  val secondarySubScale = preferenceStore.getFloat("secondary_sub_scale", 1f)
  val borderSize = preferenceStore.getInt("sub_border_size", 3)
  val bold = preferenceStore.getBoolean("sub_bold", false)
  val italic = preferenceStore.getBoolean("sub_italic", false)

  val textColor = preferenceStore.getInt("sub_color_text", Color.White.toArgb())

  val borderColor = preferenceStore.getInt("sub_color_border", Color.Black.toArgb())
  val borderStyle = preferenceStore.getEnum("sub_border_style", SubtitlesBorderStyle.OutlineAndShadow)
  val shadowOffset = preferenceStore.getInt("sub_shadow_offset", 0)

  /** Corner radius of the background box, in the scaled pixels of [shadowOffset] (its padding). */
  val backgroundRadius = preferenceStore.getInt("sub_back_radius", 0)
  val backgroundColor = preferenceStore.getInt("sub_color_bg", Color.Transparent.toArgb())
  val shadowColor = preferenceStore.getInt("sub_color_shadow", Color.Black.toArgb())

  val justification = preferenceStore.getEnum("sub_justify", SubtitleJustification.Auto)
  val subPos = preferenceStore.getInt("sub_pos", 100)
  val secondarySubPos = preferenceStore.getInt("secondary_sub_pos", 10)

  /** FongMi build: moves whole rendered tracks, image subtitles included, by % of the frame height. */
  val subOffsetY = preferenceStore.getInt("sub_offset_y", 0)
  val secondarySubOffsetY = preferenceStore.getInt("secondary_sub_offset_y", 0)

  /** FongMi build: brightness and optional recolouring of image (PGS, VobSub, DVB) subtitles. */
  val imageSubsBrightness = preferenceStore.getFloat("image_subs_brightness", 1f)
  val imageSubsOverride = preferenceStore.getBoolean("image_subs_override", false)
  val imageSubsColor = preferenceStore.getInt("image_subs_color", Color.White.toArgb())
  val secondarySubPinchZoom = preferenceStore.getBoolean("secondary_sub_pinch_zoom", false)

  val matchSubtitleSizeInPortrait = preferenceStore.getBoolean("sub_match_size_portrait", false)
  val subtitlesInsideVideo = preferenceStore.getBoolean("sub_inside_video", false)
  val overrideAssSubs = preferenceStore.getBoolean("sub_override_ass")
  val forceRtlSubtitles = preferenceStore.getBoolean("sub_force_ltr", false)
  val blendSubtitlesWithVideo = preferenceStore.getBoolean("sub_blend_with_video", false)
  val removeHI = preferenceStore.getBoolean("sub_remove_hi", false)

  val defaultSubDelay = preferenceStore.getInt("sub_default_delay")
  val defaultSubSpeed = preferenceStore.getFloat("sub_default_speed", 1f)

  val pickerPath = preferenceStore.getString("sub_picker_path")

  val subtitleSaveFolder = preferenceStore.getString("sub_save_folder", "")
  val subdlLanguages = preferenceStore.getStringSet("subdl_languages", setOf("en"))
  val subtitleSearchLanguages = subdlLanguages
  val onlineSubtitleSearchMode = preferenceStore.getOnlineSubtitleSearchMode()
  val subtitleHubSources = preferenceStore.getStringSet("subtitle_hub_sources", MpvRxSubtitleHubSources.DEFAULT)
  val betaSeriesApiKey = preferenceStore.getString("betaseries_api_key", "")
  val jimakuApiKey = preferenceStore.getString("jimaku_api_key", "")
  val subDlApiKey = preferenceStore.getString("subdl_api_key", "")
  val subSourceApiKey = preferenceStore.getString("subsource_api_key", "")
  val subsRoApiKey = preferenceStore.getString("subs_ro_api_key", "")
  val subXApiKey = preferenceStore.getString("subx_api_key", "")

  val wyzieSources = preferenceStore.getStringSet("wyzie_sources", setOf("all"))
  val wyzieFormats = preferenceStore.getStringSet("wyzie_formats", setOf("srt", "ass"))
  val wyzieEncodings = preferenceStore.getStringSet("wyzie_encodings", setOf("utf-8"))
  val wyzieHearingImpaired = preferenceStore.getBoolean("wyzie_hi", false)
  val wyzieApiKey = preferenceStore.getString("wyzie_api_key", "")
  val wyzieCachedSourcesJson = preferenceStore.getString("wyzie_cached_sources_json", "")
  val wyzieRelease = preferenceStore.getString("wyzie_release", "")
  val wyzieFile = preferenceStore.getString("wyzie_file", "")
  val wyzieOrigin = preferenceStore.getString("wyzie_origin", "")
  val wyzieRefresh = preferenceStore.getBoolean("wyzie_refresh", false)
  val wyzieAiSubtitles = preferenceStore.getString("wyzie_ai_subtitles", "all")
}

private fun PreferenceStore.getOnlineSubtitleSearchMode() =
  getObject(
    key = "online_subtitle_search_mode",
    defaultValue = OnlineSubtitleSearchMode.HYBRID,
    serializer = { it.name },
    deserializer = { stored ->
      when (stored) {
        OnlineSubtitleSearchMode.WYZIE.name -> OnlineSubtitleSearchMode.WYZIE
        OnlineSubtitleSearchMode.SUBHUB.name,
        "MPVRX_SUBTITLE_HUB",
        -> OnlineSubtitleSearchMode.SUBHUB
        OnlineSubtitleSearchMode.HYBRID.name,
        "HYBRID_SEQUENTIAL",
        "HYBRID_PARALLEL",
        -> OnlineSubtitleSearchMode.HYBRID
        else -> OnlineSubtitleSearchMode.HYBRID
      }
    },
  )

enum class SubtitleJustification(
  val value: String,
  val icon: AppIcon,
) {
  Left("left", Icons.RoundedFilled.FormatAlignLeft),
  Center("center", Icons.RoundedFilled.FormatAlignCenter),
  Right("right", Icons.RoundedFilled.FormatAlignRight),
  Auto("auto", Icons.RoundedFilled.FormatAlignJustify),
  ;

  companion object {
    /** The first asynchronous observation can be null; unrecognized native values select no override. */
    fun fromMpvValue(value: String?): SubtitleJustification =
      entries.firstOrNull { it.value == value } ?: Auto
  }
}
