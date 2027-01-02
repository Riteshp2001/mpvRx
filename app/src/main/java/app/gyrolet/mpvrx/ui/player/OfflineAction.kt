/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppComboBoxChip
import app.gyrolet.mpvrx.repository.ai.asrLanguage
import app.gyrolet.mpvrx.repository.ai.asrModel
import app.gyrolet.mpvrx.repository.ai.companionFile
import app.gyrolet.mpvrx.repository.ai.packs
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.PlaybackActionRow
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.PlaybackSwitchRow
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.PlayerConnectedGrid
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.PlayerConnectedOption
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.getTrackTitle
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playbackRowColor
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetBorder
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.trackInk
import app.gyrolet.mpvrx.ui.preferences.speechLanguageLabel
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LyricsGenerationSheet(
  player: PlayerViewModel,
  close: () -> Unit,
) {
  app.gyrolet.mpvrx.presentation.components.PlayerSheet(
    onDismissRequest = close,
    title = stringResource(R.string.tiny_lyrics),
    customMaxWidth = 420.dp,
  ) { OfflinePanel(player, true, close) }
}

@Composable
internal fun OfflinePanel(
  player: PlayerViewModel,
  lyrics: Boolean,
  close: () -> Unit,
) {
  val progress by player.offlineProgress.collectAsState()
  val active by player.isRealtimeSubsActive.collectAsState()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var export by remember { mutableStateOf<java.io.File?>(null) }
  val save =
    rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
      val file = export ?: return@rememberLauncherForActivityResult
      if (uri != null) {
        scope.launch {
          try {
            withContext(Dispatchers.IO) {
              file.inputStream().use { input ->
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { input.copyTo(it) }
              }
            }
          } catch (_: java.io.IOException) {
            android.widget.Toast
              .makeText(context, R.string.tiny_save_error, android.widget.Toast.LENGTH_SHORT)
              .show()
          }
        }
      }
    }
  val prefs = remember { context.getSharedPreferences("tinyasr", 0) }
  var live by remember(lyrics) { mutableStateOf(!lyrics && prefs.getBoolean("liveFirst", false)) }
  var english by remember(lyrics) { mutableStateOf(false) }
  if (progress != null || (!lyrics && active)) {
    val liveStatus by player.realtimeSubsStatus.collectAsState()
    val liveFraction by player.realtimeSubsProgress.collectAsState()
    val seconds by player.offlineSeconds.collectAsState()
    val duration by player.preciseDuration.collectAsState()
    val full by player.subtitleGenerationState.collectAsState()
    val fraction =
      when {
        progress == null -> liveFraction
        full.running -> full.progress
        duration > 0 -> seconds / duration
        else -> 0f
      }
    SpeechProgress(
      progress ?: liveStatus.ifBlank { stringResource(R.string.realtime_subtitles_label) },
      fraction,
      close,
      stringResource(if (progress != null) R.string.tiny_cancel else R.string.tiny_stop),
    ) {
      if (progress != null) player.toggleOfflineGeneration(lyrics) else player.stopRealtimeSubtitles()
    }
    return
  }
  val downloads =
    androidx.lifecycle.viewmodel.compose
      .viewModel<app.gyrolet.mpvrx.ui.preferences.OfflineTinyASRViewModel>(
        key = "playerPacks",
      )
  val installed =
    remember(downloads.busy) {
      val dir = asrModel(context, "en").parentFile
      val files = dir?.list().orEmpty().toSet()
      packs.keys.filter { packs[it] in files && "silero_vad.onnx" in files }.sortedBy(::speechLanguageLabel)
    }
  var language by remember { mutableStateOf(asrLanguage(context)) }
  val aiPreferences = org.koin.compose.koinInject<app.gyrolet.mpvrx.preferences.AiPreferences>()
  val geminiEngine =
    !lyrics && !app.gyrolet.mpvrx.BuildConfig.IS_PLAY_STORE_BUILD &&
      aiPreferences.fullSubtitleEngine.get() == app.gyrolet.mpvrx.preferences.FullSubtitleEngine.GEMINI
  // Live captions are always on device; only full generation can use Gemini.
  val geminiFull = geminiEngine && !live
  val tracks by player.audioTracks.collectAsState()
  val selected = tracks.firstOrNull { it.isSelected }
  var revision by remember { mutableStateOf(0) }
  val cached =
    remember(selected, language, english, revision) { player.transcriptFile(lyrics, english)?.takeIf { it.isFile } }
  val subtitles by player.subtitleTracks.collectAsState()
  val primary = subtitles.firstOrNull { it.isSelected }
  var readSelected by remember(primary, selected) { mutableStateOf(false) }
  if (readSelected && primary != null) {
    DialoguePanel(player, null) { readSelected = false }
    return
  }
  var transcript by remember(cached) { mutableStateOf(false) }
  if (transcript && cached != null) {
    DialoguePanel(player, cached) { transcript = false }
    return
  }
  var removing by remember { mutableStateOf(false) }
  if (removing && cached != null) {
    AlertDialog(
      onDismissRequest = { removing = false },
      title = { Text(stringResource(R.string.tiny_remove_saved)) },
      confirmButton = {
        TextButton(onClick = {
          removing = false
          scope.launch {
            if (!withContext(Dispatchers.IO) {
                cached.delete().also { deleted ->
                  if (deleted) {
                    cached.companionFile("json").delete()
                    cached.companionFile("partial").delete()
                    cached.companionFile("live").delete()
                    cached.companionFile("title").delete()
                    prefs.edit().remove("quotes." + cached.name).apply()
                  }
                }
              }
            ) {
              android.widget.Toast
                .makeText(
                  context,
                  R.string.tiny_delete_error,
                  android.widget.Toast.LENGTH_SHORT,
                ).show()
            } else {
              revision++
            }
          }
        }) { Text(stringResource(R.string.ui_remove), color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.tiny_cancel)) } },
    )
    return
  }
  if (downloads.busy) {
    SpeechProgress(
      downloads.status,
      downloads.fraction ?: 0f,
      close,
      stringResource(R.string.tiny_cancel),
      downloads::cancel,
    )
    return
  }
  val gap = AppConnectedShapeTokens.spacing
  val canStart = selected != null && (geminiFull || language in installed)
  val hasTrackPicker = tracks.size > 1 || selected == null
  Column(
    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (!lyrics) {
      PlayerConnectedGrid(2, minCellWidth = 145.dp, maxColumns = 2) { index, shape ->
        val streaming = index == 1
        PlayerConnectedOption(
          shape = shape,
          selected = streaming == live,
          onClick = { live = streaming },
          leadingIcon = {
            Icon(
              if (streaming) Icons.RoundedFilled.Equalizer else Icons.RoundedFilled.Subtitles,
              null,
              Modifier.size(20.dp),
            )
          },
        ) { Text(stringResource(if (streaming) R.string.tiny_live else R.string.tiny_full)) }
      }
    }
    val count = (if (hasTrackPicker) 1 else 0) + (if (geminiFull) 0 else 2)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
      if (hasTrackPicker) {
        SpeechSetting(Icons.RoundedFilled.Audiotrack, stringResource(R.string.tiny_track), 0, count) {
          AppComboBoxChip(
            options = tracks,
            selected = selected,
            optionLabel = { getTrackTitle(it) },
            contentDescription = stringResource(R.string.tiny_track),
            onSelect = { if (it.id != selected?.id) player.selectAudioTrack(it) },
          )
        }
      }
      if (!geminiFull) {
        SpeechSetting(Icons.RoundedFilled.Translate, stringResource(R.string.tiny_language), count - 2, count) {
          AppComboBoxChip(
            options = installed,
            selected = language.takeIf { it in installed },
            valueText = speechLanguageLabel(language),
            enabled = installed.isNotEmpty(),
            contentDescription = stringResource(R.string.tiny_language),
            optionLabel = { speechLanguageLabel(it) },
            onSelect = {
              language = it
              prefs.edit().putString("language", it).apply()
            },
          )
        }
        PlaybackActionRow(
          Icons.RoundedFilled.AutoAwesome,
          stringResource(R.string.tiny_detect),
          { player.toggleOfflineGeneration(lyrics, detect = true) },
          enabled = selected != null,
          shape = connectedShape(count - 1, count, ConnectedLayout.Vertical),
        )
      }
    }
    if (!geminiFull && downloads.status.isNotBlank()) SpeechNote(downloads.status)
    if (!geminiFull && language !in installed) {
      val size =
        android.text.format.Formatter
          .formatFileSize(context, downloads.bytesFor(language))
      PlaybackActionRow(
        Icons.RoundedFilled.CloudDownload,
        stringResource(R.string.tiny_download_language, speechLanguageLabel(language), size),
        {
          downloads.select(language)
          downloads.download()
        },
        highlighted = true,
      )
    }
    if (!lyrics && player.canTranslateTranscript() && (installed.isNotEmpty() || geminiFull)) {
      PlaybackSwitchRow(stringResource(R.string.tiny_translate), english, true, { english = it })
    }
    if (!lyrics && !geminiFull && !live &&
      player.transcriptFile(false, english)?.companionFile("partial")?.isFile == true
    ) {
      SpeechNote(stringResource(R.string.speech_checkpoint))
    }
    PlayerConnectedGrid(if (geminiFull) 1 else 2, minCellWidth = 142.dp, maxColumns = 2) { index, shape ->
      val detect = !geminiFull && index == 0
      Button(
        enabled = if (detect) selected != null else canStart,
        onClick = {
          player.toggleOfflineGeneration(
            lyrics,
            live,
            english,
            detect = detect,
            startAfterDetection = detect,
          )
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = shape,
        colors = if (detect) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
        contentPadding =
          androidx.compose.foundation.layout
            .PaddingValues(horizontal = 12.dp, vertical = 10.dp),
      ) {
        Icon(if (detect) Icons.RoundedFilled.AutoAwesome else Icons.RoundedFilled.PlayArrow, null, Modifier.size(20.dp))
        Text(
          stringResource(
            when {
              detect -> R.string.speech_detect_start
              live -> R.string.tiny_live_start
              else -> R.string.tiny_start
            },
          ),
          Modifier.padding(start = 6.dp),
        )
      }
    }
    SpeechNote(
      stringResource(
        when {
          english -> R.string.tiny_translation_note
          geminiFull -> R.string.subtitle_generation_gemini_note
          else -> R.string.tiny_local_note
        },
      ),
    )
    if (cached != null) {
      Text(
        stringResource(R.string.tiny_saved_label),
        Modifier.padding(start = 12.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
      )
      Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        val actions = if (lyrics) 3 else 4
        if (!lyrics) {
          PlaybackActionRow(
            Icons.RoundedFilled.Search,
            stringResource(R.string.speech_practice),
            { transcript = true },
            highlighted = true,
            shape = connectedShape(0, actions, ConnectedLayout.Vertical),
          )
        }
        PlaybackActionRow(
          Icons.RoundedFilled.PlaylistPlay,
          stringResource(R.string.tiny_reopen),
          { player.toggleOfflineGeneration(lyrics, english = english, reuse = true) },
          shape = connectedShape(actions - 3, actions, ConnectedLayout.Vertical),
        )
        PlaybackActionRow(Icons.RoundedFilled.Download, stringResource(R.string.tiny_export), {
          export = cached
          save.launch(if (lyrics) "lyrics.lrc" else "subtitles.srt")
        }, shape = connectedShape(actions - 2, actions, ConnectedLayout.Vertical))
        PlaybackActionRow(
          Icons.RoundedFilled.Delete,
          stringResource(R.string.tiny_forget),
          { removing = true },
          shape = connectedShape(actions - 1, actions, ConnectedLayout.Vertical),
        )
      }
    }
    if (!lyrics && primary != null && (cached == null || primary.externalFilename != cached.absolutePath)) {
      PlaybackActionRow(Icons.RoundedFilled.Search, stringResource(R.string.speech_search_selected), {
        readSelected =
          true
      })
    }
    PlaybackActionRow(
      Icons.RoundedFilled.ArrowBack,
      stringResource(if (lyrics) R.string.tiny_close else R.string.tiny_back),
      close,
    )
  }
}

@Composable
private fun SpeechNote(text: String) {
  Text(
    text,
    Modifier.padding(horizontal = 12.dp),
    style = MaterialTheme.typography.bodySmall,
    color = trackInk(false).copy(alpha = 0.82f),
  )
}

@Composable
private fun SpeechSetting(
  icon: AppIcon,
  label: String,
  index: Int,
  count: Int,
  control: @Composable () -> Unit,
) {
  Surface(
    shape = connectedShape(index, count, ConnectedLayout.Vertical),
    color = playbackRowColor(),
    border = playerSheetBorder(false),
    contentColor = trackInk(false),
  ) {
    Row(
      Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
      Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
      androidx.compose.foundation.layout.Box(
        Modifier.weight(1.15f),
        contentAlignment = Alignment.CenterEnd,
      ) { control() }
    }
  }
}

@Composable
private fun SpeechProgress(
  status: String,
  fraction: Float,
  close: () -> Unit,
  stopLabel: String,
  stop: () -> Unit,
) {
  Column(
    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
  ) {
    Surface(
      shape = connectedShape(0, 2, ConnectedLayout.Vertical),
      color = playbackRowColor(),
      border = playerSheetBorder(false),
      contentColor = trackInk(false),
    ) {
      Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Icon(Icons.RoundedFilled.Equalizer, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
          Text(stringResource(R.string.tiny_status), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
          if (fraction > 0f) Text((fraction.coerceIn(0f, 1f) * 100).toInt().toString() + "%")
        }
        Text(status, style = MaterialTheme.typography.bodyMedium)
        if (fraction > 0f) {
          androidx.compose.material3.LinearProgressIndicator(progress = {
            fraction.coerceIn(0f, 1f)
          }, modifier = Modifier.fillMaxWidth())
        } else {
          androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
      }
    }
    PlaybackActionRow(
      Icons.RoundedFilled.Close,
      stopLabel,
      stop,
      shape = connectedShape(1, 2, ConnectedLayout.Vertical),
    )
    TextButton(onClick = close) { Text(stringResource(R.string.tiny_close)) }
  }
}
