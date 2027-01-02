/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton
import app.gyrolet.mpvrx.presentation.components.AppPickerSheet
import app.gyrolet.mpvrx.presentation.components.AppSingleChoiceDialog
import app.gyrolet.mpvrx.presentation.components.PlayerSheetSearchField
import app.gyrolet.mpvrx.repository.ai.Tiny
import app.gyrolet.mpvrx.repository.ai.asrLanguage
import app.gyrolet.mpvrx.repository.ai.asrModel
import app.gyrolet.mpvrx.repository.ai.installSpeechModel
import app.gyrolet.mpvrx.repository.ai.packs
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.preferences.components.AppPreference
import app.gyrolet.mpvrx.ui.preferences.components.PreferenceAction
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.animatedConnectedContainerColor
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Stable
internal class OfflineTinyASRViewModel(
  private val app: Application,
) : AndroidViewModel(app) {
  var language by mutableStateOf(asrLanguage(app))
    private set
  private val catalog =
    org.json.JSONObject(
      app.assets
        .open("tinyasr-models.json")
        .bufferedReader()
        .use { it.readText() },
    )
  var fraction by mutableStateOf<Float?>(null)
    private set
  var storage by mutableStateOf(0L)
    private set
  val downloadBytes get() = bytesFor(language)

  fun bytesFor(code: String) =
    listOf(vad, asrModel(app, code))
      .filterNot {
        it.isFile
      }.sumOf { catalog.getJSONObject(it.name).getLong("size") }

  val detectorBytes
    get() =
      listOf(vad, File(model.parentFile, "tinylid.bin"))
        .filterNot { it.isFile }
        .sumOf { catalog.getJSONObject(it.name).getLong("size") }

  private fun refresh() {
    installed = model.isFile && vad.isFile
    storage = model.parentFile
      ?.listFiles()
      ?.filter { catalog.has(it.name) }
      ?.sumOf { it.length() } ?: 0L
    fraction = null
  }

  private val model get() = asrModel(app, language)
  private val vad get() = File(model.parentFile, "silero_vad.onnx")

  fun select(code: String) {
    if (busy) return
    language = code
    app
      .getSharedPreferences("tinyasr", 0)
      .edit()
      .putString("language", code)
      .apply()
    refresh()
    status = ""
  }

  private var job: Job? = null
  var installed by mutableStateOf(model.isFile && vad.isFile)
    private set
  var busy by mutableStateOf(false)
    private set
  var status by mutableStateOf("")
    private set
  var result by mutableStateOf("")
    private set
  var lyrics by mutableStateOf(false)
    private set

  private fun runTask(
    label: String,
    action: suspend () -> Unit,
  ) {
    if (busy) return
    busy = true
    status = label
    job =
      viewModelScope.launch {
        try {
          withContext(Dispatchers.IO) { action() }
        } catch (e: CancellationException) {
          status = app.getString(R.string.tiny_cancelled)
          throw e
        } catch (e: Exception) {
          status = e.message ?: app.getString(R.string.tiny_operation_failed)
        } catch (e: LinkageError) {
          status = app.getString(R.string.tiny_unavailable_on_this_device)
        } finally {
          refresh()
          busy = false
        }
      }
  }

  init {
    refresh()
  }

  fun cancel() {
    status = app.getString(R.string.speech_cancelling)
    job?.cancel()
  }

  fun remove(detector: Boolean = false) =
    runTask(app.getString(R.string.tiny_removing)) {
      val target = if (detector) File(model.parentFile, "tinylid.bin") else model
      check(target.delete()) { app.getString(R.string.tiny_could_not_remove_model) }
      if (model.parentFile?.listFiles()?.none { it.extension == "tzf" || it.name == "tinylid.bin" } ==
        true
      ) {
        vad.delete()
      }
      status = app.getString(R.string.tiny_model_removed)
    }

  fun download() =
    runTask(app.getString(R.string.tiny_downloading_tinyasr)) {
      installSpeechModel(app, language, false, { true }, { fraction = it }, { status = it })
    }

  fun downloadDetector() =
    runTask(app.getString(R.string.speech_packs_downloading)) {
      installSpeechModel(app, language, true, { true }, { fraction = it }, { status = it })
    }

  fun generate(
    uri: Uri,
    song: Boolean,
  ) = runTask(app.getString(R.string.tiny_transcribing_on_device)) {
    val text = Tiny.generate(app, uri, model, song, language) { status = app.getString(R.string.tiny_processed, it) }
    currentCoroutineContext().ensureActive()
    lyrics = song
    result = text
    status = app.getString(R.string.tiny_ready_to_save)
  }

  fun downloadPacks(codes: List<String>) =
    runTask(app.getString(R.string.speech_packs_downloading)) {
      val unique = codes.distinctBy { packs[it] }
      for ((index, code) in unique.withIndex()) {
        currentCoroutineContext().ensureActive()
        status = "${index + 1}/${unique.size} · ${speechLanguageLabel(code)}"
        installSpeechModel(app, code, false, { true }, { fraction = (index + it) / unique.size }, {})
      }
      status = app.getString(R.string.speech_packs_downloaded, unique.size)
    }

  fun paragraph(remove: Boolean) =
    runTask("TinyPar") {
      if (remove) {
        check(File(model.parentFile, "tinypar.tpar").delete())
        status = app.getString(R.string.speech_tinypar_removed)
      } else {
        installSpeechModel(app, language, false, { true }, { fraction = it }, { status = it }, paragraph = true)
      }
    }

  fun batch(
    files: List<Uri>,
    folder: Uri,
  ) = runTask(app.getString(R.string.speech_batch_preparing)) {
    val directory =
      requireNotNull(
        androidx.documentfile.provider.DocumentFile
          .fromTreeUri(app, folder),
      )
    var failed = 0
    for ((index, source) in files.withIndex()) {
      try {
        currentCoroutineContext().ensureActive()
        val name =
          androidx.documentfile.provider.DocumentFile
            .fromSingleUri(app, source)
            ?.name
            ?.substringBeforeLast('.') ?: "video-" + (index + 1)
        val text =
          Tiny.generate(app, source, model, false, language) { seconds ->
            status = "${index + 1}/${files.size} · $name · ${seconds}s"
            fraction = index.toFloat() / files.size
          }
        currentCoroutineContext().ensureActive()
        val target = requireNotNull(directory.createFile("application/x-subrip", "$name.srt"))
        try {
          requireNotNull(app.contentResolver.openOutputStream(target.uri)).bufferedWriter().use { it.write(text) }
        } catch (error: Exception) {
          target.delete()
          throw error
        }
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (_: Exception) {
        failed++
      }
    }
    status = app.getString(R.string.speech_batch_done, files.size - failed, failed)
  }

  fun save(uri: Uri) =
    runTask(app.getString(R.string.tiny_saving)) {
      requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(result) }
      result = ""
      status = app.getString(R.string.tiny_saved)
    }
}

internal fun speechLanguageLabel(code: String): String =
  java.util.Locale
    .forLanguageTag(code.substringBefore('-').substringBefore('_'))
    .displayLanguage + " ($code)"

private fun speechPackNames(codes: List<String>): String =
  codes
    .map {
      java.util.Locale
        .forLanguageTag(it.substringBefore('-').substringBefore('_'))
        .displayLanguage
    }.distinct()
    .joinToString(", ")

@Composable
internal fun OfflineTinyASRCard(vm: OfflineTinyASRViewModel = viewModel()) {
  var batchFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }
  val folder =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
      if (tree != null && batchFiles.isNotEmpty()) vm.batch(batchFiles, tree)
      batchFiles = emptyList()
    }
  val batch =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
      if (files.isNotEmpty()) {
        batchFiles = files
        folder.launch(null)
      }
    }
  val video =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
      it?.let { uri -> vm.generate(uri, false) }
    }
  val song =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
      it?.let { uri -> vm.generate(uri, true) }
    }
  val save =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
      it?.let(vm::save)
    }
  PreferenceSectionHeader(
    position = PreferenceSectionPosition.First,
    title = stringResource(R.string.tiny_offline_subtitles_lyrics),
    modifier = Modifier.settingsSearchTarget(R.string.search_stt_title),
  )
  if (!Tiny.available) {
    PreferenceCard { Text(stringResource(R.string.tiny_unavailable_in_this_build), modifier = Modifier.padding(16.dp)) }
    return
  }
  val context = androidx.compose.ui.platform.LocalContext.current
  val prefs = remember(context) { context.getSharedPreferences("tinyasr", 0) }
  val languages = remember(java.util.Locale.getDefault()) { packs.keys.sortedBy(::speechLanguageLabel) }

  fun size(bytes: Long) =
    android.text.format.Formatter
      .formatFileSize(context, bytes)
  var recognition by rememberSaveable { mutableStateOf(false) }
  var manage by rememberSaveable { mutableStateOf(false) }
  var downloadPicker by rememberSaveable { mutableStateOf(false) }
  var pickFile by rememberSaveable { mutableStateOf(false) }
  var liveFirst by remember { mutableStateOf(prefs.getBoolean("liveFirst", false)) }
  var automatic by remember { mutableStateOf(prefs.getString("automatic", "Off") ?: "Off") }
  val automaticValues = listOf("Off", "Live captions", "Full subtitles")
  val automaticCurrent = automatic.takeIf { it in automaticValues } ?: "Off"

  @Composable
  fun automaticLabel(value: String) =
    when (value) {
      "Live captions" -> stringResource(R.string.speech_automatic_live)
      "Full subtitles" -> stringResource(R.string.tiny_full)
      else -> stringResource(R.string.speech_automatic_off)
    }

  Text(
    stringResource(R.string.tiny_privacy_note),
    modifier = Modifier.padding(horizontal = SettingsLayout.horizontalMargin, vertical = 6.dp),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  PreferenceCard {
    SpeechChoicePreference(
      value = vm.language,
      onValueChange = vm::select,
      values = languages,
      enabled = !vm.busy,
      title = { Text(stringResource(R.string.tiny_language)) },
      summary = {
        Text(
          speechLanguageLabel(vm.language) + " · " +
            if (vm.installed) {
              stringResource(R.string.speech_pack_installed)
            } else {
              stringResource(R.string.speech_pack_not_downloaded, size(vm.downloadBytes))
            },
        )
      },
      valueToText = {
        AnnotatedString(
          speechLanguageLabel(it) +
            if (asrModel(context, it).isFile) {
              " · " + stringResource(R.string.speech_pack_installed)
            } else {
              ""
            },
        )
      },
    )
    AppPreference(
      title = { Text(stringResource(R.string.tiny_manage, size(vm.storage))) },
      onClick = { manage = true },
      enabled = !vm.busy,
    )
  }

  Column(
    Modifier.fillMaxWidth().padding(horizontal = SettingsLayout.horizontalMargin, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (vm.status.isNotEmpty()) {
      Text(vm.status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (vm.busy) {
      val progress = vm.fraction
      if (progress == null) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      } else {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
      }
      TextButton(onClick = vm::cancel) { Text(stringResource(R.string.tiny_cancel)) }
    } else {
      if (vm.result.isNotEmpty()) {
        Text(vm.result.take(240), maxLines = 5)
        Button(
          modifier = Modifier.fillMaxWidth(),
          onClick = { save.launch(if (vm.lyrics) "lyrics.lrc" else "subtitles.srt") },
        ) {
          Text(stringResource(if (vm.lyrics) R.string.tiny_save_synced_lyrics else R.string.tiny_save_subtitles))
        }
      }
      Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = { if (vm.installed) pickFile = true else vm.download() },
      ) {
        Text(
          if (vm.installed) {
            stringResource(R.string.tiny_choose_file)
          } else {
            stringResource(R.string.tiny_download_size, size(vm.downloadBytes))
          },
        )
      }
    }
  }

  PreferenceSectionHeader(title = stringResource(R.string.speech_section_automatic))
  PreferenceCard {
    SpeechChoicePreference(
      value = automaticCurrent,
      onValueChange = {
        automatic = it
        prefs.edit().putString("automatic", it).apply()
      },
      values = automaticValues,
      title = { Text(stringResource(R.string.speech_automatic_title)) },
      summary = { Text(automaticLabel(automaticCurrent)) },
      valueToText = { AnnotatedString(automaticLabel(it)) },
    )
    if (automaticCurrent != "Off") {
      StoredSpeechOption(
        prefs,
        "downloads",
        stringResource(R.string.speech_downloads_title),
        listOf("Ask", "Wi-Fi only", "Any network"),
      ) { value ->
        when (value) {
          "Wi-Fi only" -> stringResource(R.string.speech_downloads_wifi)
          "Any network" -> stringResource(R.string.speech_downloads_any)
          else -> stringResource(R.string.speech_downloads_ask)
        }
      }
    }
    AppPreference(
      title = { Text(stringResource(R.string.speech_section_recognition)) },
      summary = { Text(stringResource(R.string.speech_recognition_summary)) },
      onClick = { recognition = true },
    )
  }
  if (!vm.busy) {
    PreferenceCard { TranscriptHistory() }
  }

  if (pickFile && !vm.busy && vm.installed) {
    AppPickerSheet(
      onDismissRequest = { pickFile = false },
      title = stringResource(R.string.tiny_choose_file),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
        listOf(
          R.string.tiny_generate_subtitles_srt to { video.launch(arrayOf("video/*", "audio/*")) },
          R.string.speech_batch_srt to { batch.launch(arrayOf("video/*", "audio/*")) },
          R.string.tiny_generate_lyrics_lrc to { song.launch(arrayOf("audio/*", "video/*")) },
        ).forEachIndexed { index, (label, launch) ->
          ExpressivePreferenceTile(index, 3) {
            AppPreference(
              title = { Text(stringResource(label)) },
              onClick = {
                pickFile = false
                launch()
              },
            )
          }
        }
      }
    }
  }

  if (recognition) {
    AppPickerSheet(
      onDismissRequest = { recognition = false },
      title = stringResource(R.string.speech_section_recognition),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
        ExpressivePreferenceTile(0, 5) {
          SpeechChoicePreference(
            value = liveFirst,
            onValueChange = {
              liveFirst = it
              prefs.edit().putBoolean("liveFirst", it).apply()
            },
            values = listOf(false, true),
            title = { Text(stringResource(R.string.tiny_default)) },
            summary = { Text(stringResource(if (liveFirst) R.string.tiny_live else R.string.tiny_full)) },
            valueToText = { AnnotatedString(stringResource(if (it) R.string.tiny_live else R.string.tiny_full)) },
          )
        }
        ExpressivePreferenceTile(1, 5) {
          StoredSpeechOption(
            prefs,
            "quality",
            stringResource(R.string.speech_quality_title),
            listOf("Balanced", "Battery saver", "Wide beam"),
          ) { value ->
            when (value) {
              "Battery saver" -> stringResource(R.string.speech_quality_battery)
              "Wide beam" -> stringResource(R.string.speech_quality_wide)
              else -> stringResource(R.string.speech_quality_balanced)
            }
          }
        }
        ExpressivePreferenceTile(2, 5) {
          StoredSpeechOption(
            prefs,
            "lookahead",
            stringResource(R.string.speech_lookahead_title),
            listOf("20", "10", "30", "60", "120", "Adaptive"),
          ) { value ->
            if (value == "Adaptive") {
              stringResource(R.string.speech_lookahead_adaptive)
            } else {
              stringResource(R.string.speech_lookahead_seconds, value)
            }
          }
        }
        var saveLive by remember { mutableStateOf(prefs.getBoolean("saveLive", true)) }
        SwitchPreference(
          value = saveLive,
          onValueChange = {
            saveLive = it
            prefs.edit().putBoolean("saveLive", it).apply()
          },
          title = { Text(stringResource(R.string.speech_save_live_title)) },
          summary = {
            Text(
              stringResource(if (saveLive) R.string.speech_save_live_on else R.string.speech_save_live_off),
            )
          },
          groupIndex = 3,
          groupSize = 5,
        )
        var mixed by remember { mutableStateOf(prefs.getString("mixed", "Off") == "Installed languages") }
        SwitchPreference(
          value = mixed,
          onValueChange = {
            mixed = it
            prefs.edit().putString("mixed", if (it) "Installed languages" else "Off").apply()
          },
          title = { Text(stringResource(R.string.speech_mixed_title)) },
          summary = {
            Text(
              stringResource(if (mixed) R.string.speech_mixed_installed else R.string.speech_automatic_off),
            )
          },
          groupIndex = 4,
          groupSize = 5,
        )
      }
    }
  }

  if ((manage || downloadPicker) && !vm.busy) {
    val dir = asrModel(context, vm.language).parentFile
    val groups = remember(languages) { languages.groupBy { packs.getValue(it) } }
    val installedGroups = groups.filterKeys { File(dir, it).isFile }
    val missingGroups = groups.filterKeys { it !in installedGroups }.values.toList()
    if (manage) {
      var confirm by remember { mutableStateOf<Boolean?>(null) }
      val hasPara = File(dir, "tinypar.tpar").isFile
      val hasDetector = File(dir, "tinylid.bin").isFile && File(dir, "silero_vad.onnx").isFile
      AppPickerSheet(
        onDismissRequest = { manage = false },
        title = stringResource(R.string.speech_packs_title),
        subtitle = size(vm.storage),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          if (missingGroups.isNotEmpty()) {
            Button(
              modifier = Modifier.fillMaxWidth(),
              onClick = {
                manage = false
                downloadPicker = true
              },
            ) { Text(stringResource(R.string.speech_download_multiple)) }
          }
          if (installedGroups.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
              installedGroups.entries.forEachIndexed { index, (name, codes) ->
                ExpressivePreferenceTile(index, installedGroups.size) {
                  Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(Modifier.weight(1f)) {
                      Text(speechPackNames(codes), style = MaterialTheme.typography.bodyMedium)
                      Text(
                        codes.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Text(size(File(dir, name).length()), style = MaterialTheme.typography.labelMedium)
                  }
                }
              }
            }
          }
          Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
            val count = if (vm.installed) 3 else 2
            SwitchPreference(
              value = hasPara,
              onValueChange = {
                manage = false
                vm.paragraph(remove = !it)
              },
              title = { Text(stringResource(R.string.speech_tinypar_title)) },
              summary = {
                Text(
                  if (hasPara) {
                    stringResource(R.string.speech_pack_installed)
                  } else {
                    stringResource(R.string.speech_pack_not_downloaded, size(714848))
                  },
                )
              },
              groupIndex = 0,
              groupSize = count,
            )
            SwitchPreference(
              value = hasDetector,
              onValueChange = { install ->
                if (install) {
                  manage = false
                  vm.downloadDetector()
                } else {
                  confirm = true
                }
              },
              title = { Text(stringResource(R.string.speech_detector_title)) },
              summary = {
                Text(
                  if (hasDetector) {
                    stringResource(R.string.speech_detector_included)
                  } else {
                    stringResource(R.string.speech_detector_download, size(vm.detectorBytes))
                  },
                )
              },
              groupIndex = 1,
              groupSize = count,
            )
            if (vm.installed) {
              ExpressivePreferenceTile(2, count) {
                AppPreference(
                  title = {
                    Text(
                      stringResource(
                        R.string.tiny_remove_pack,
                        packs.filterValues { it == packs[vm.language] }.keys.joinToString(", "),
                      ),
                      color = MaterialTheme.colorScheme.error,
                    )
                  },
                  onClick = { confirm = false },
                  action = PreferenceAction.None,
                )
              }
            }
          }
        }
      }
      confirm?.let { detector ->
        AppAlertDialog(
          onDismissRequest = { confirm = null },
          title = { Text(stringResource(R.string.tiny_remove_title)) },
          text = { Text(stringResource(R.string.tiny_remove_body)) },
          confirmButton = {
            AppDialogTextButton(onClick = {
              confirm = null
              manage = false
              vm.remove(detector)
            }) {
              Text(stringResource(R.string.ui_remove))
            }
          },
          dismissButton = {
            AppDialogTextButton(onClick = { confirm = null }) { Text(stringResource(R.string.tiny_cancel)) }
          },
        )
      }
    } else if (downloadPicker) {
      SpeechPackPicker(
        groups = missingGroups,
        size = { size(vm.bytesFor(it)) },
        onDismiss = {
          downloadPicker = false
          manage = true
        },
        onDownload = {
          downloadPicker = false
          vm.downloadPacks(it)
        },
      )
    }
  }
}

/** A preference row opens the shared connected radio-list dialog, rather than a combo box. */
@Composable
internal fun <T> SpeechChoicePreference(
  value: T,
  onValueChange: (T) -> Unit,
  values: List<T>,
  title: @Composable () -> Unit,
  summary: @Composable () -> Unit,
  valueToText: @Composable (T) -> AnnotatedString,
  enabled: Boolean = true,
) {
  var show by rememberSaveable { mutableStateOf(false) }
  AppPreference(title = title, summary = summary, enabled = enabled, onClick = { show = true })
  if (show && enabled) {
    AppSingleChoiceDialog(
      value = value,
      values = values,
      onValueChange = onValueChange,
      onDismissRequest = { show = false },
      title = title,
      valueToText = valueToText,
    )
  }
}

@Composable
private fun StoredSpeechOption(
  prefs: android.content.SharedPreferences,
  key: String,
  title: String,
  values: List<String>,
  label: @Composable (String) -> String,
) {
  var selected by remember(key) { mutableStateOf(prefs.getString(key, values.first()) ?: values.first()) }
  val current = selected.takeIf { it in values } ?: values.first()
  SpeechChoicePreference(
    value = current,
    onValueChange = {
      selected = it
      prefs.edit().putString(key, it).apply()
    },
    values = values,
    title = { Text(title) },
    summary = { Text(label(current)) },
    valueToText = { AnnotatedString(label(it)) },
  )
}

/** Multi-select shared packs once by model, with search and one explicit download action. */
@Composable
private fun SpeechPackPicker(
  groups: List<List<String>>,
  size: (String) -> String,
  onDismiss: () -> Unit,
  onDownload: (List<String>) -> Unit,
) {
  var query by rememberSaveable { mutableStateOf("") }
  var selection by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
  val visible =
    groups.filter { codes ->
      codes.any {
        it.contains(query.trim(), ignoreCase = true) ||
          speechLanguageLabel(it).contains(query.trim(), ignoreCase = true)
      }
    }
  AppPickerSheet(
    onDismissRequest = onDismiss,
    title = stringResource(R.string.speech_download_multiple),
    scrollContent = false,
    fixedHeight = true,
    actions = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.tiny_cancel)) }
      Button(
        enabled = selection.isNotEmpty(),
        onClick = { onDownload(selection.toList()) },
      ) { Text(stringResource(R.string.speech_download_count, selection.size)) }
    },
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      PlayerSheetSearchField(
        query = query,
        onQueryChange = { query = it },
        placeholder = stringResource(R.string.ui_search_languages),
      )
      if (visible.isEmpty()) {
        Text(
          stringResource(R.string.generic_no_matching_options),
          modifier = Modifier.padding(vertical = 16.dp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      LazyColumn(
        modifier = Modifier.fillMaxWidth().weight(1f),
        verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
      ) {
        itemsIndexed(visible, key = { _, codes -> codes.first() }) { index, codes ->
          val code = codes.first()
          val selected = code in selection
          val shape = rememberConnectedShape(index, visible.size, ConnectedLayout.Vertical, selected = selected)
          Surface(
            shape = shape,
            color =
              animatedConnectedContainerColor(
                selected = selected,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              ),
            contentColor =
              if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
          ) {
            Row(
              Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .tvFocusHighlight(shape, clipToShape = false)
                .toggleable(value = selected, role = Role.Checkbox) { checked ->
                  selection = ArrayList(if (checked) selection + code else selection - code)
                }.padding(horizontal = 12.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(checked = selected, onCheckedChange = null)
              Column(Modifier.weight(1f)) {
                Text(speechPackNames(codes), style = MaterialTheme.typography.bodyMedium)
                Text(codes.joinToString(", ") + " · " + size(code), style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }
      }
    }
  }
}
