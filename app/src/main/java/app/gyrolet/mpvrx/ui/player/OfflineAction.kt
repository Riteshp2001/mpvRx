package app.gyrolet.mpvrx.ui.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.presentation.components.AppComboBox
import app.gyrolet.mpvrx.presentation.components.AppComboBoxChip
import app.gyrolet.mpvrx.repository.ai.asrLanguage
import app.gyrolet.mpvrx.repository.ai.asrModel
import app.gyrolet.mpvrx.repository.ai.packs
import app.gyrolet.mpvrx.ui.preferences.speechLanguageLabel
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.getTrackTitle
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.PlaybackSwitchRow
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf

@Composable
internal fun LyricsGenerationSheet(player: PlayerViewModel, close: () -> Unit) {
  app.gyrolet.mpvrx.presentation.components.PlayerSheet(
    onDismissRequest = close,
    title = stringResource(R.string.tiny_lyrics),
    customMaxWidth = 420.dp,
  ) { OfflinePanel(player, true, close) }
}

@Composable
internal fun OfflinePanel(player: PlayerViewModel, lyrics: Boolean, close: () -> Unit) {
  val progress by player.offlineProgress.collectAsState()
  val active by player.isRealtimeSubsActive.collectAsState()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var export by remember { mutableStateOf<java.io.File?>(null) }
  val save = rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
    val file = export ?: return@rememberLauncherForActivityResult
    if (uri != null) scope.launch {
      try {
        withContext(Dispatchers.IO) {
          file.inputStream().use { input ->
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { input.copyTo(it) }
          }
        }
      } catch (_: java.io.IOException) {
        android.widget.Toast.makeText(context, R.string.tiny_save_error, android.widget.Toast.LENGTH_SHORT).show()
      }
    }
  }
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
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(stringResource(R.string.tiny_status), style = MaterialTheme.typography.titleMedium)
      Text(progress ?: liveStatus.ifBlank { stringResource(R.string.realtime_subtitles_label) })
      if (fraction > 0f) {
        androidx.compose.material3.LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
      } else {
        androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      }
      if (!full.running) Text(speechLanguageLabel(asrLanguage(context)), style = MaterialTheme.typography.bodyMedium)
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = close) { Text(stringResource(if (lyrics) R.string.tiny_close else R.string.tiny_back)) }
        Button(onClick = {
          if (progress != null) player.toggleOfflineGeneration(lyrics) else player.stopRealtimeSubtitles()
        }) { Text(stringResource(if (progress != null) R.string.tiny_cancel else R.string.tiny_stop)) }
      }
    }
    return
  }
  val prefs = remember { context.getSharedPreferences("tinyasr", 0) }
  val installed = remember {
    val dir = asrModel(context, "en").parentFile
    val files = dir?.list().orEmpty().toSet()
    packs.keys.filter { packs[it] in files && "silero_vad.onnx" in files }.sortedBy(::speechLanguageLabel)
  }
  var language by remember { mutableStateOf(asrLanguage(context)) }
  var live by remember { mutableStateOf(!lyrics && prefs.getBoolean("liveFirst", false)) }
  var english by remember { mutableStateOf(false) }
  val aiPreferences = org.koin.compose.koinInject<app.gyrolet.mpvrx.preferences.AiPreferences>()
  val geminiEngine =
    !lyrics && !app.gyrolet.mpvrx.BuildConfig.IS_PLAY_STORE_BUILD &&
      aiPreferences.fullSubtitleEngine.get() == app.gyrolet.mpvrx.preferences.FullSubtitleEngine.GEMINI
  // Live captions are always on device; only full generation can use Gemini.
  val geminiFull = geminiEngine && !live
  val tracks by player.audioTracks.collectAsState()
  val selected = tracks.firstOrNull { it.isSelected }
  val cached = remember(selected, language, english) { player.transcriptFile(lyrics, english)?.takeIf { it.isFile } }
  var removing by remember { mutableStateOf(false) }
  if (removing && cached != null) {
    AlertDialog(
      onDismissRequest = { removing = false },
      title = { Text(stringResource(R.string.tiny_remove_saved)) },
      confirmButton = {
        TextButton(onClick = {
          removing = false
          scope.launch {
            if (!withContext(Dispatchers.IO) { cached.delete() }) {
              android.widget.Toast.makeText(context, R.string.tiny_delete_error, android.widget.Toast.LENGTH_SHORT).show()
            }
          }
        }) { Text(stringResource(R.string.ui_remove), color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.tiny_cancel)) } },
    )
    return
  }
  val inputs: @Composable () -> Unit = {
    if (tracks.size > 1 || selected == null) {
      AppComboBox(
        options = tracks, selected = selected, label = stringResource(R.string.tiny_track),
        optionLabel = { getTrackTitle(it) }, modifier = Modifier.fillMaxWidth(),
        onSelect = { if (it.id != selected?.id) player.selectAudioTrack(it) },
      )
    }
    if (!geminiFull) {
      if (installed.isEmpty()) {
        Text(stringResource(R.string.tiny_missing))
      } else {
        AppComboBox(
          options = installed, selected = language.takeIf { it in installed },
          label = stringResource(R.string.tiny_language), optionLabel = { speechLanguageLabel(it) },
          modifier = Modifier.fillMaxWidth(),
          onSelect = { language = it; prefs.edit().putString("language", it).apply() },
        )
      }
    }
    if (installed.isNotEmpty() || geminiEngine) {
      if (!lyrics) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
          Text(stringResource(R.string.tiny_mode), Modifier.weight(1f))
          AppComboBoxChip(
            options = listOf(false, true), selected = live, onSelect = { live = it },
            optionLabel = { stringResource(if (it) R.string.tiny_live else R.string.tiny_full) },
          )
        }
      }
    }
    if (!geminiFull && java.io.File(asrModel(context, "en").parentFile, "tinylid.bin").isFile) {
      TextButton(onClick = { player.toggleOfflineGeneration(lyrics, detect = true) }) {
        Text(stringResource(R.string.tiny_detect))
      }
    }
  }
  val actions: @Composable () -> Unit = {
    if (installed.isNotEmpty() || geminiFull) {
      if (!lyrics && player.canTranslateTranscript()) {
        PlaybackSwitchRow(stringResource(R.string.tiny_translate), english, true, { english = it })
      }
      Text(
        stringResource(
          when {
            english -> R.string.tiny_translation_note
            geminiFull -> R.string.subtitle_generation_gemini_note
            else -> R.string.tiny_local_note
          },
        ),
        style = MaterialTheme.typography.bodySmall)
    }
    if (cached != null) {
      Text(stringResource(R.string.tiny_saved_label), style = MaterialTheme.typography.labelLarge)
      TextButton(onClick = { player.toggleOfflineGeneration(lyrics, english = english, reuse = true) }) {
        Text(stringResource(R.string.tiny_reopen))
      }
      TextButton(onClick = {
        export = cached
        save.launch(if (lyrics) "lyrics.lrc" else "subtitles.srt")
      }) { Text(stringResource(R.string.tiny_export)) }
      TextButton(onClick = { removing = true }) {
        Text(stringResource(R.string.tiny_forget), color = MaterialTheme.colorScheme.error)
      }
    }
  }

  Column(
    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    inputs()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      TextButton(onClick = close) { Text(stringResource(if (lyrics) R.string.tiny_close else R.string.tiny_back)) }
      Button(enabled = (geminiFull || language in installed) && selected != null, onClick = {
        player.toggleOfflineGeneration(lyrics, live, english)
      }) { Text(stringResource(if (live) R.string.tiny_live_start else R.string.tiny_start)) }
    }
    actions()
  }
}
