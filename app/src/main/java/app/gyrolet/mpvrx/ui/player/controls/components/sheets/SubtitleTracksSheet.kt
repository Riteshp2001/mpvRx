/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppPickerSheet
import app.gyrolet.mpvrx.presentation.components.PlayerSheetAction
import app.gyrolet.mpvrx.presentation.components.PlayerSheetSearchField
import app.gyrolet.mpvrx.presentation.components.TrackSheet
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.TrackNode
import app.gyrolet.mpvrx.ui.player.controls.components.panels.DelayType
import app.gyrolet.mpvrx.ui.player.controls.components.panels.TrackSyncRow
import app.gyrolet.mpvrx.ui.player.controls.components.rememberTvInitialFocusRequester
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.controls.components.tvInitialFocus
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.theme.themeProgressColor
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.util.Locale

sealed class SubtitleItem {
  data class Track(
    val node: TrackNode,
  ) : SubtitleItem()

  data class Header(
    val title: String,
  ) : SubtitleItem()

  object Divider : SubtitleItem()

  object Off : SubtitleItem()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SubtitlesSheet(
  tracks: ImmutableList<TrackNode>,
  onToggleSubtitle: (Int) -> Unit,
  isSubtitleSelected: (Int) -> Boolean,
  subtitleSelectionIndicator: (Int) -> String?,
  onAddSubtitle: () -> Unit,
  onOpenSubtitleSettings: () -> Unit,
  onRemoveSubtitle: (Int) -> Unit,
  onOpenOnlineSearch: () -> Unit,
  onDismissRequest: () -> Unit,
  onTranslateSubtitle: (TrackNode, String) -> Unit,
  transcript: List<app.gyrolet.mpvrx.repository.ai.SpeechSegment>,
  onAlign: () -> Unit,
  mediaUri: android.net.Uri?,
  mediaDuration: Float,
  voiceAction: (String) -> Unit,
  jump: (Long) -> Unit,
  position: () -> Float,
  onGenerateSubtitle: (String) -> Unit,
  onCancelGeneration: () -> Unit,
  onStartRealtimeSubtitle: (String) -> Unit,
  onStopRealtimeSubtitle: () -> Unit,
  onCancelTranslation: () -> Unit,
  isTranslating: Boolean,
  translationProgress: Float,
  translationStatus: String,
  realtimeSubsStatus: String,
  translationEnabled: Boolean,
  isGeneratingSubtitles: Boolean,
  isRealtimeSubsActive: Boolean,
  realtimeSubsProgress: Float,
  subtitleGenerationProgress: Float,
  subtitleGenerationStatus: String,
  translatingTrackId: Int? = null,
  translatingTrackName: String = "",
  autoTranslateLanguages: String = "",
  aiEnabled: Boolean = true,
  realtimeSubsEnabled: Boolean = true,
  subtitlesOff: Boolean = false,
  onDisableSubtitles: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val initialFocusRequester = rememberTvInitialFocusRequester()
  val languages = remember(tracks) {
    tracks.mapNotNull { it.effectiveLang?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotEmpty) }.distinct().sorted()
  }
  var filter by remember(languages) { mutableStateOf<String?>(null) }
  val items =
    remember(tracks, filter) {
      val list = mutableListOf<SubtitleItem>()
      list.add(SubtitleItem.Off)
      val visible = tracks.filter { filter == null || it.effectiveLang?.trim().equals(filter, ignoreCase = true) }
      val (external, internal) = visible.partition { it.external == true }

      if (internal.isNotEmpty() || external.isNotEmpty()) {
        list.add(SubtitleItem.Header(if (internal.isNotEmpty()) "Embedded Subtitles" else "Local Subtitles"))
        internal.forEach { track ->
          list.add(SubtitleItem.Track(track))
        }
        if (internal.isNotEmpty() && external.isNotEmpty()) {
          list.add(SubtitleItem.Header("External Subtitles"))
        }
        external.forEach { track ->
          list.add(SubtitleItem.Track(track))
        }
      }

      list.toImmutableList()
    }

  val rowShapes = remember(items) { playerConnectedEntryShapes(items) { it is SubtitleItem.Track } }

  val configuredLanguages =
    remember(autoTranslateLanguages) {
      autoTranslateLanguages.split(",").filter { it.isNotBlank() }
    }

  val allLanguages =
    remember {
      listOf(
        "Afrikaans",
        "Arabic",
        "Bengali",
        "Bulgarian",
        "Catalan",
        "Chinese (Simplified)",
        "Chinese (Traditional)",
        "Croatian",
        "Czech",
        "Danish",
        "Dutch",
        "English",
        "Estonian",
        "Finnish",
        "French",
        "German",
        "Greek",
        "Gujarati",
        "Hebrew",
        "Hindi",
        "Hungarian",
        "Indonesian",
        "Italian",
        "Japanese",
        "Kannada",
        "Korean",
        "Latvian",
        "Lithuanian",
        "Malay",
        "Malayalam",
        "Marathi",
        "Norwegian",
        "Persian",
        "Polish",
        "Portuguese",
        "Punjabi",
        "Romanian",
        "Russian",
        "Serbian",
        "Slovak",
        "Slovenian",
        "Spanish",
        "Swahili",
        "Swedish",
        "Tamil",
        "Telugu",
        "Thai",
        "Turkish",
        "Ukrainian",
        "Urdu",
        "Vietnamese",
      )
    }

  val codeToName =
    remember {
      mapOf(
        "en" to "English",
        "es" to "Spanish",
        "fr" to "French",
        "de" to "German",
        "it" to "Italian",
        "pt" to "Portuguese",
        "ru" to "Russian",
        "zh" to "Chinese (Simplified)",
        "ja" to "Japanese",
        "ko" to "Korean",
        "ar" to "Arabic",
        "hi" to "Hindi",
        "bn" to "Bengali",
        "vi" to "Vietnamese",
        "te" to "Telugu",
        "ta" to "Tamil",
        "ur" to "Urdu",
        "tr" to "Turkish",
        "pl" to "Polish",
        "uk" to "Ukrainian",
        "nl" to "Dutch",
        "el" to "Greek",
        "hu" to "Hungarian",
        "sv" to "Swedish",
        "cs" to "Czech",
        "ro" to "Romanian",
        "da" to "Danish",
        "fi" to "Finnish",
        "no" to "Norwegian",
        "he" to "Hebrew",
        "id" to "Indonesian",
        "th" to "Thai",
        "ms" to "Malay",
        "fa" to "Persian",
        "sk" to "Slovak",
        "bg" to "Bulgarian",
        "hr" to "Croatian",
        "sr" to "Serbian",
        "sl" to "Slovenian",
        "et" to "Estonian",
        "lv" to "Latvian",
        "lt" to "Lithuanian",
        "af" to "Afrikaans",
        "sw" to "Swahili",
      )
    }

  var langSearch by remember { mutableStateOf("") }
  var showLanguagePicker by remember { androidx.compose.runtime.mutableStateOf<TrackNode?>(null) }
  var toolsOpen by remember(mediaUri) { mutableStateOf(false) }
  val localMedia = mediaUri?.takeIf { it.scheme in listOf("file", "content") && mediaDuration.isFinite() && mediaDuration > 0f }
  if (toolsOpen && localMedia != null) LocalMediaTools(localMedia, mediaDuration, jump) { toolsOpen = false }
  var liveTiny by remember { mutableStateOf(false) }
  var showTranscript by remember { mutableStateOf(false) }
  if (showTranscript && transcript.isNotEmpty()) {
    TranscriptDialog(transcript, position, jump) { showTranscript = false }
  }
  var chooseTiny by remember { mutableStateOf(false) }
  if (chooseTiny) {
    val languages = remember {
      app.gyrolet.mpvrx.repository.ai.tinyPacks.flatMap { it.split('-') }.distinct().sorted()
    }
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { chooseTiny = false },
      title = { Text(if (liveTiny) "TinyASR · Live captions" else "TinyASR · Generate SRT") },
      text = {
        androidx.compose.foundation.lazy.LazyColumn {
          item { Text("Select the spoken language. First use downloads a language pack and voice detector (~32–42 MB). Audio stays on this device.") }
          items(languages.size) { index ->
            val code = languages[index]
            androidx.compose.material3.TextButton(onClick = {
              chooseTiny = false
              if (liveTiny) onStartRealtimeSubtitle("tiny:$code") else onGenerateSubtitle(code)
            }) { Text(java.util.Locale.forLanguageTag(code).displayLanguage + " ($code)") }
          }
        }
      },
      confirmButton = {
        androidx.compose.material3.TextButton(onClick = { chooseTiny = false }) { Text("Cancel") }
      },
    )
  }
  var showRealtimeLanguagePicker by remember { mutableStateOf(false) }

  if (showLanguagePicker != null || showRealtimeLanguagePicker) {
    val languagesToShow =
      remember(configuredLanguages, langSearch) {
        val source =
          if (configuredLanguages.size >= 2) {
            configuredLanguages.mapNotNull { codeToName[it] }
          } else {
            allLanguages
          }
        if (langSearch.isBlank()) {
          source
        } else {
          source.filter { it.contains(langSearch, ignoreCase = true) }
        }
      }
    AppPickerSheet(
      onDismissRequest = {
        showLanguagePicker = null
        showRealtimeLanguagePicker = false
        langSearch = ""
      },
      title =
        androidx.compose.ui.res
          .stringResource(app.gyrolet.mpvrx.R.string.ui_translate_to),
      scrollContent = false,
      actions = {
        androidx.compose.material3.TextButton(onClick = {
          showLanguagePicker = null
          showRealtimeLanguagePicker = false
          langSearch = ""
        }) {
          Text(
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.generic_cancel),
          )
        }
      },
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        PlayerSheetSearchField(
          query = langSearch,
          onQueryChange = { langSearch = it },
          placeholder =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.ui_search_language),
        )
        LazyColumn(modifier = Modifier.height(280.dp)) {
          items(languagesToShow, key = { it }) { lang ->
            Text(
              text = lang,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable {
                    if (showRealtimeLanguagePicker) {
                      onStartRealtimeSubtitle(lang)
                    } else {
                      showLanguagePicker?.let { track -> onTranslateSubtitle(track, lang) }
                    }
                    showLanguagePicker = null
                    showRealtimeLanguagePicker = false
                    langSearch = ""
                  }.padding(MaterialTheme.spacing.medium),
            )
          }
          if (languagesToShow.isEmpty()) {
            item {
              Text(
                androidx.compose.ui.res
                  .stringResource(app.gyrolet.mpvrx.R.string.ui_no_languages_found),
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(MaterialTheme.spacing.medium),
              )
            }
          }
        }
      }
    }
  }

  TrackSheet(
    onDismissRequest = onDismissRequest,
    title = stringResource(R.string.btn_label_subtitles),
    modifier = modifier,
    adjustmentsFirst = true,
    hasLanguages = languages.size > 1,
    languages = { layout ->
      item { TrackSectionTitle(stringResource(R.string.pref_subtitles_search_languages)) }
      itemsIndexed(listOf<String?>(null) + languages, key = { _, code -> "lang:" + code.orEmpty() }) { index, code ->
        val shape = connectedShape(index, languages.size + 1, layout)
        val active = code == filter
        val label = if (code == null) stringResource(R.string.track_all_languages) else {
          remember(code, Locale.getDefault()) {
            Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() } ?: code
          }
        }
        Text(
          text = label,
          color = trackInk(active),
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .tvFocusHighlight(shape).clip(shape)
            .background(trackSurface(active))
            .playerSheetOutline(shape, active)
            .selectable(selected = active, role = Role.RadioButton) { filter = code }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        )
      }
    },
    tracks = {
      itemsIndexed(
        items,
        key = { _, item ->
          when (item) {
            is SubtitleItem.Track -> item.node.id
            is SubtitleItem.Header -> item.title
            is SubtitleItem.Off -> "off"
            is SubtitleItem.Divider -> "divider"
          }
        },
        contentType = { _, item -> item.javaClass.simpleName },
      ) { index, item ->
        when (item) {
          is SubtitleItem.Track -> {
            val track = item.node
            // Only consecutive tracks within the same section connect; headers and Off break groups.
            SubtitleTrackRow(
              shape = checkNotNull(rowShapes[index]),
              track = track,
              isSelected = isSubtitleSelected(track.id),
              selectionIndicator = subtitleSelectionIndicator(track.id),
              isExternal = track.external == true,
              onToggle = { onToggleSubtitle(track.id) },
              onRemove = { onRemoveSubtitle(track.id) },
              onTranslate = {
                if (translationEnabled) {
                  if (configuredLanguages.size == 1) {
                    val langName = codeToName[configuredLanguages.first()] ?: configuredLanguages.first()
                    onTranslateSubtitle(track, langName)
                  } else {
                    showLanguagePicker = track
                  }
                }
              },
              translationEnabled = translationEnabled,
              isCurrentlyTranslating = track.id == translatingTrackId,
            )
          }
          is SubtitleItem.Header -> {
            TrackSectionTitle(item.title)
          }
          is SubtitleItem.Off -> {
            val haptics = rememberAppHaptics()
            val shape = connectedShape(0, 1, ConnectedLayout.Vertical)
            Surface(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 8.dp, vertical = 2.dp)
                  .tvInitialFocus(initialFocusRequester)
                  .tvFocusHighlight(shape)
                  .clip(shape)
                  .selectable(selected = subtitlesOff, role = Role.RadioButton) {
                    onDisableSubtitles()
                    if (!subtitlesOff) haptics.selection(false)
                  },
              shape = shape,
              color = trackSurface(subtitlesOff),
              border = playerSheetBorder(subtitlesOff),
            ) {
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .heightIn(
                      min = 56.dp,
                    ).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  stringResource(R.string.player_sheets_off),
                  style = MaterialTheme.typography.titleMedium,
                  color = trackInk(subtitlesOff),
                  modifier = Modifier.weight(1f),
                )
                TrackCheck(subtitlesOff)
              }
            }
          }
          SubtitleItem.Divider -> {
            HorizontalDivider(
              modifier =
                Modifier.padding(
                  horizontal = MaterialTheme.spacing.medium,
                  vertical = MaterialTheme.spacing.small,
                ),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
          }
        }
      }
    },
    adjustments = {
      item(key = "subtitle_actions") {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
          val actionCount = if (aiEnabled && realtimeSubsEnabled) 5 else 4
          PlaybackActionRow(
            Icons.RoundedFilled.Search,
            stringResource(R.string.pref_subtitle_search_title),
            onOpenOnlineSearch,
            shape = connectedShape(0, actionCount, ConnectedLayout.Vertical),
          )
          PlaybackActionRow(Icons.RoundedFilled.Add, stringResource(R.string.player_sheets_add_ext_sub), onAddSubtitle, shape = connectedShape(1, actionCount, ConnectedLayout.Vertical))
          PlaybackActionRow(
            Icons.RoundedFilled.Palette,
            stringResource(R.string.player_sheets_subtitles_settings_title),
            onOpenSubtitleSettings,
            shape = connectedShape(2, actionCount, ConnectedLayout.Vertical),
          )
          if (aiEnabled && realtimeSubsEnabled) {
            PlaybackActionRow(
              shape = connectedShape(3, actionCount, ConnectedLayout.Vertical),
              icon = if (isRealtimeSubsActive) Icons.RoundedFilled.Close else Icons.RoundedFilled.Translate,
              label = stringResource(R.string.pref_stt_title),
              onClick = {
                if (isRealtimeSubsActive) {
                  onStopRealtimeSubtitle()
                } else if (configuredLanguages.isEmpty()) {
                  onStartRealtimeSubtitle("")
                } else if (configuredLanguages.size == 1) {
                  onStartRealtimeSubtitle(codeToName[configuredLanguages.first()] ?: configuredLanguages.first())
                } else {
                  showRealtimeLanguagePicker = true
                }
              },
            )
          }
          PlaybackActionRow(
              shape = connectedShape(actionCount - 1, actionCount, ConnectedLayout.Vertical),
              icon = Icons.RoundedFilled.Subtitles,
              label = if (isGeneratingSubtitles) "Cancel generation" else "Generate SRT · TinyASR",
              onClick = { if (isGeneratingSubtitles) onCancelGeneration() else { liveTiny = false; chooseTiny = true } },
            )
        }
      }
      if (localMedia != null) item(key = "local_tools") {
        PlaybackActionRow(Icons.RoundedFilled.Add, "Clip, chapters and fingerprint", { toolsOpen = true })
      }
      item(key = "diagnostics") {
        val context = androidx.compose.ui.platform.LocalContext.current
        PlaybackActionRow(Icons.RoundedFilled.Search, "Playback diagnostics", {
          context.startActivity(android.content.Intent(context, app.gyrolet.mpvrx.presentation.crash.DebugLogsActivity::class.java))
        })
      }
      item(key = "tiny_voice") { VoiceButton(voiceAction) }
      item(key = "tiny_live") {
        PlaybackActionRow(
          Icons.RoundedFilled.Subtitles,
          if (isRealtimeSubsActive) "Stop captions" else "Live captions · TinyASR",
          { if (isRealtimeSubsActive) onStopRealtimeSubtitle() else { liveTiny = true; chooseTiny = true } },
        )
      }
      if (transcript.isNotEmpty()) {
        item(key = "tiny_align") {
          PlaybackActionRow(Icons.RoundedFilled.Subtitles, "Sync visible line to transcript", onAlign)
        }
        item(key = "tiny_transcript") {
          PlaybackActionRow(Icons.RoundedFilled.Subtitles, "Search and export transcript", { showTranscript = true })
        }
      }
      item(key = "track_sync") {
        TrackSyncRow(DelayType.Subtitle)
      }

      if (aiEnabled && isTranslating) {
        item(key = "translation_progress") {
          Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                "${translationStatus.ifBlank {
                  "Translating"
                }} $translatingTrackName... ${(translationProgress * 100).toInt()}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              PlayerSheetAction(
                icon = Icons.RoundedFilled.Close,
                label = stringResource(R.string.ui_cancel_translation),
                onClick = onCancelTranslation,
              )
            }
            LinearProgressIndicator(
              progress = { translationProgress.coerceIn(0f, 1f) },
              modifier = Modifier.themeTarget(ThemeColorRole.Progress).fillMaxWidth(),
              color = themeProgressColor(),
            )
          }
        }
      }

      if (isGeneratingSubtitles) {
        item(key = "subtitle_generation_progress") {
          androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              "${subtitleGenerationStatus.ifBlank {
                "Generating subtitles"
              }}... ${(subtitleGenerationProgress * 100).toInt()}%",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
            LinearProgressIndicator(
              progress = { subtitleGenerationProgress.coerceIn(0f, 1f) },
              modifier = Modifier.themeTarget(ThemeColorRole.Progress).fillMaxWidth(),
              color = themeProgressColor(),
            )
          }
        }
      }

      if (aiEnabled && isRealtimeSubsActive) {
        item(key = "realtime_subtitle_progress") {
          Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              realtimeSubsStatus.ifBlank { stringResource(R.string.pref_stt_title) },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
              progress = { realtimeSubsProgress.coerceIn(0f, 1f) },
              modifier = Modifier.themeTarget(ThemeColorRole.Progress).fillMaxWidth(),
              color = themeProgressColor(),
            )
          }
        }
      }
    },
  )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SubtitleTrackRow(
  track: TrackNode,
  isSelected: Boolean,
  selectionIndicator: String?,
  isExternal: Boolean,
  onToggle: () -> Unit,
  onRemove: () -> Unit,
  onTranslate: () -> Unit,
  translationEnabled: Boolean,
  isCurrentlyTranslating: Boolean = false,
  modifier: Modifier = Modifier,
  shape: Shape = connectedShape(0, 1, ConnectedLayout.Vertical),
) {
  val haptics = rememberAppHaptics()
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val containerColor = trackSurface(isSelected, pressed)
  val badges = subtitleTrackBadges(track, selectionIndicator, isExternal)
  val toggleModifier =
    Modifier
      .tvFocusHighlight(shape)
      .appPressFeedback(interactionSource, pressedScale = 0.985f)
      .clip(shape)
      .toggleable(
        value = isSelected,
        role = Role.Checkbox,
        interactionSource = interactionSource,
        indication = androidx.compose.material3.ripple(),
        onValueChange = { selected ->
          onToggle()
          haptics.selection(selected)
        },
      )
  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 2.dp)
        .then(if (isExternal) Modifier.clip(shape) else toggleModifier),
    shape = shape,
    color = containerColor,
    border = playerSheetBorder(isSelected),
    contentColor = trackInk(isSelected),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier =
          Modifier
            .weight(1f)
            .then(if (isExternal) toggleModifier else Modifier)
            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
          Text(
            text = getTrackTitle(track),
            style = MaterialTheme.typography.titleMedium,
            color = trackInk(isSelected),
          )
          TrackBadgeFlow(badges = badges, selected = isSelected)
        }
        TrackCheck(isSelected)
        if (isCurrentlyTranslating) {
          androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.size(MaterialTheme.spacing.large),
            strokeWidth = MaterialTheme.spacing.smaller,
          )
        }
      }
      if (isExternal) {
        Row(
          modifier = Modifier.padding(end = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (translationEnabled) {
            PlayerSheetAction(
              icon = Icons.RoundedFilled.Translate,
              label = stringResource(R.string.ui_translate),
              onClick = onTranslate,
              enabled = !isCurrentlyTranslating,
            )
          }
          PlayerSheetAction(Icons.RoundedFilled.Delete, stringResource(R.string.ui_remove), onRemove)
        }
      }
    }
  }
}

@Composable
private fun subtitleTrackBadges(
  track: TrackNode,
  selectionIndicator: String?,
  isExternal: Boolean,
): List<TrackBadge> {
  val primaryLabel = stringResource(R.string.track_badge_primary)
  val secondaryLabel = stringResource(R.string.track_badge_secondary)
  val defaultLabel = stringResource(R.string.theme_default)
  val forcedLabel = stringResource(R.string.track_badge_forced)
  val externalLabel = stringResource(R.string.track_badge_external)
  return remember(
    track,
    selectionIndicator,
    isExternal,
    primaryLabel,
    secondaryLabel,
    defaultLabel,
    forcedLabel,
    externalLabel,
  ) {
    buildList {
      selectionIndicator?.let { indicator ->
        val label =
          when (indicator) {
            "P" -> primaryLabel
            "S" -> secondaryLabel
            else -> indicator
          }
        add(TrackBadge(label, emphasized = true))
      }
      track.effectiveLang?.takeIf(String::isNotBlank)?.let { add(TrackBadge(it.uppercase(Locale.ROOT))) }
      (track.codec?.takeIf(String::isNotBlank) ?: track.codecDesc?.takeIf(String::isNotBlank))
        ?.let { add(TrackBadge(it.uppercase(Locale.ROOT))) }
      if (track.default == true) add(TrackBadge(defaultLabel))
      if (track.forced == true) add(TrackBadge(forcedLabel))
      if (track.hearingImpaired == true) add(TrackBadge("SDH"))
      if (isExternal) add(TrackBadge(externalLabel))
    }.distinctBy(TrackBadge::text)
  }
}
