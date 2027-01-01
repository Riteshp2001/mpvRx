package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.runtime.Stable
import app.gyrolet.mpvrx.repository.ai.Tiny
import app.gyrolet.mpvrx.repository.ai.packs
import app.gyrolet.mpvrx.repository.ai.asrLanguage
import app.gyrolet.mpvrx.repository.ai.asrModel
import app.gyrolet.mpvrx.R
import androidx.compose.ui.res.stringResource
import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import app.gyrolet.mpvrx.repository.ai.installSpeechModel
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.preferences.components.AppPreference
import app.gyrolet.mpvrx.ui.preferences.components.PreferenceAction
import app.gyrolet.mpvrx.ui.preferences.components.AppListPreference as ListPreference
import androidx.compose.ui.text.AnnotatedString
import app.gyrolet.mpvrx.presentation.components.AppComboBoxAnchor
import app.gyrolet.mpvrx.presentation.components.AppComboBoxMenu
import app.gyrolet.mpvrx.presentation.components.AppComboBoxOption
import app.gyrolet.mpvrx.presentation.components.AppTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.runtime.remember
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
internal class OfflineTinyASRViewModel(private val app: Application) : AndroidViewModel(app) {
  var language by mutableStateOf(asrLanguage(app))
    private set
  private val catalog = org.json.JSONObject(app.assets.open("tinyasr-models.json").bufferedReader().use { it.readText() })
  var fraction by mutableStateOf<Float?>(null)
    private set
  var storage by mutableStateOf(0L)
    private set
  val downloadBytes get() = bytesFor(language)
  fun bytesFor(code: String) = listOf(vad, asrModel(app, code)).filterNot { it.isFile }.sumOf { catalog.getJSONObject(it.name).getLong("size") }
  val detectorBytes
    get() = listOf(vad, File(model.parentFile, "tinylid.bin")).filterNot { it.isFile }
      .sumOf { catalog.getJSONObject(it.name).getLong("size") }
  private fun refresh() {
    installed = model.isFile && vad.isFile
    storage = model.parentFile?.listFiles()?.filter { catalog.has(it.name) }?.sumOf { it.length() } ?: 0L
    fraction = null
  }
  private val model get() = asrModel(app, language)
  private val vad get() = File(model.parentFile, "silero_vad.onnx")
  fun select(code: String) {
    if (busy) return
    language = code
    app.getSharedPreferences("tinyasr", 0).edit().putString("language", code).apply()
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

  private fun runTask(label: String, action: suspend () -> Unit) {
    if (busy) return
    busy = true
    status = label
    job = viewModelScope.launch {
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

  init { refresh() }

  fun cancel() {
    status = app.getString(R.string.speech_cancelling)
    job?.cancel()
  }

  fun remove(detector: Boolean = false) = runTask(app.getString(R.string.tiny_removing)) {
    val target = if (detector) File(model.parentFile, "tinylid.bin") else model
    check(target.delete()) { app.getString(R.string.tiny_could_not_remove_model) }
    if (model.parentFile?.listFiles()?.none { it.extension == "tzf" || it.name == "tinylid.bin" } == true) vad.delete()
    status = app.getString(R.string.tiny_model_removed)
  }

  fun download() = runTask(app.getString(R.string.tiny_downloading_tinyasr)) {
    installSpeechModel(app, language, false, { true }, { fraction = it }, { status = it })
  }

  fun downloadDetector() = runTask(app.getString(R.string.speech_packs_downloading)) {
    installSpeechModel(app, language, true, { true }, { fraction = it }, { status = it })
  }

  fun generate(uri: Uri, song: Boolean) = runTask(app.getString(R.string.tiny_transcribing_on_device)) {
    val text = Tiny.generate(app, uri, model, song, language) { status = app.getString(R.string.tiny_processed, it) }
    currentCoroutineContext().ensureActive()
    lyrics = song
    result = text
    status = app.getString(R.string.tiny_ready_to_save)
  }

  fun downloadPacks(codes: List<String>) = runTask(app.getString(R.string.speech_packs_downloading)) {
    val unique = codes.distinctBy { packs[it] }
    for ((index, code) in unique.withIndex()) {
      currentCoroutineContext().ensureActive()
      status = "${index + 1}/${unique.size} · ${speechLanguageLabel(code)}"
      installSpeechModel(app, code, false, { true }, { fraction = (index + it) / unique.size }, {})
    }
    status = app.getString(R.string.speech_packs_downloaded, unique.size)
  }

  fun paragraph(remove: Boolean) = runTask("TinyPar") {
    if (remove) {
      check(File(model.parentFile, "tinypar.tpar").delete())
      status = app.getString(R.string.speech_tinypar_removed)
    } else installSpeechModel(app, language, false, { true }, { fraction = it }, { status = it }, paragraph = true)
  }

  fun batch(files: List<Uri>, folder: Uri) = runTask(app.getString(R.string.speech_batch_preparing)) {
    val directory = requireNotNull(androidx.documentfile.provider.DocumentFile.fromTreeUri(app, folder))
    var failed = 0
    for ((index, source) in files.withIndex()) {
      try {
        currentCoroutineContext().ensureActive()
        val name = androidx.documentfile.provider.DocumentFile.fromSingleUri(app, source)
          ?.name?.substringBeforeLast('.') ?: "video-" + (index + 1)
        val text = Tiny.generate(app, source, model, false, language) { seconds ->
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

  fun save(uri: Uri) = runTask(app.getString(R.string.tiny_saving)) {
    requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(result) }
    result = ""
    status = app.getString(R.string.tiny_saved)
  }
}

internal fun speechLanguageLabel(code: String): String =
  java.util.Locale.forLanguageTag(code.substringBefore('-').substringBefore('_')).displayLanguage + " ($code)"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflineTinyASRCard(vm: OfflineTinyASRViewModel = viewModel()) {
  var batchFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }
  val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
    if (tree != null && batchFiles.isNotEmpty()) vm.batch(batchFiles, tree)
    batchFiles = emptyList()
  }
  val batch = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
    if (files.isNotEmpty()) {
      batchFiles = files
      folder.launch(null)
    }
  }
  val video = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
    it?.let { uri -> vm.generate(uri, false) }
  }
  val song = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
    it?.let { uri -> vm.generate(uri, true) }
  }
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
    it?.let(vm::save)
  }
  PreferenceSectionHeader(position = PreferenceSectionPosition.First, title = stringResource(R.string.tiny_offline_subtitles_lyrics), modifier = Modifier.settingsSearchTarget(R.string.search_stt_title))
  if (!Tiny.available) {
    PreferenceCard { Text(stringResource(R.string.tiny_unavailable_in_this_build), modifier = Modifier.padding(16.dp)) }
    return
  }
  PreferenceCard {
    var manage by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var advanced by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun size(bytes: Long) = android.text.format.Formatter.formatFileSize(context, bytes)
    val prefs = remember(context) { context.getSharedPreferences("tinyasr", 0) }
    val languages = remember(java.util.Locale.getDefault()) { packs.keys.sortedBy(::speechLanguageLabel) }

    @Composable
    fun sectionTitle(title: String) {
      Text(
        title,
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    // Stored values stay as the raw keys other code compares against; only the
    // labels shown in the row and picker are localized.
    @Composable
    fun storedOption(key: String, title: String, values: List<String>, label: @Composable (String) -> String) {
      var selected by remember(key) { mutableStateOf(prefs.getString(key, values.first()) ?: values.first()) }
      val current = selected.takeIf { it in values } ?: values.first()
      ListPreference(
        value = current,
        onValueChange = { selected = it; prefs.edit().putString(key, it).apply() },
        values = values,
        title = { Text(title) },
        summary = { Text(label(current)) },
        valueToText = { AnnotatedString(label(it)) },
      )
    }

    Text(stringResource(R.string.tiny_privacy_note), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant)

    sectionTitle(stringResource(R.string.speech_section_language_pack))
    ListPreference(
      value = vm.language,
      onValueChange = vm::select,
      values = languages,
      enabled = !vm.busy,
      title = { Text(stringResource(R.string.tiny_language)) },
      summary = {
        Text(
          speechLanguageLabel(vm.language) + " · " + if (vm.installed) {
            stringResource(R.string.speech_pack_installed)
          } else {
            stringResource(R.string.speech_pack_not_downloaded, size(vm.downloadBytes))
          },
        )
      },
      valueToText = {
        AnnotatedString(
          speechLanguageLabel(it) + if (asrModel(context, it).isFile) {
            " · " + stringResource(R.string.speech_pack_installed)
          } else {
            ""
          },
        )
      },
    )
    var liveFirst by remember { mutableStateOf(prefs.getBoolean("liveFirst", false)) }
    ListPreference(
      value = liveFirst,
      onValueChange = { liveFirst = it; prefs.edit().putBoolean("liveFirst", it).apply() },
      values = listOf(false, true),
      title = { Text(stringResource(R.string.tiny_default)) },
      summary = { Text(stringResource(if (liveFirst) R.string.tiny_live else R.string.tiny_full)) },
      valueToText = { AnnotatedString(stringResource(if (it) R.string.tiny_live else R.string.tiny_full)) },
    )

    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (vm.status.isNotEmpty()) Text(vm.status)
      if (vm.busy) {
        val progress = vm.fraction
        if (progress == null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = vm::cancel) { Text(stringResource(R.string.tiny_cancel)) }
      } else {
        if (vm.result.isNotEmpty()) {
          Text(vm.result.take(240), maxLines = 5)
          Button(onClick = { save.launch(if (vm.lyrics) "lyrics.lrc" else "subtitles.srt") }) {
            Text(if (vm.lyrics) stringResource(R.string.tiny_save_synced_lyrics) else stringResource(R.string.tiny_save_subtitles))
          }
        }
        if (vm.installed) {
          var pick by remember { mutableStateOf(false) }
          androidx.compose.foundation.layout.Box {
            Button(modifier = Modifier.fillMaxWidth(), onClick = { pick = true }) { Text(stringResource(R.string.tiny_choose_file)) }
            androidx.compose.material3.DropdownMenu(expanded = pick, onDismissRequest = { pick = false }) {
              androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.tiny_generate_subtitles_srt)) },
                onClick = { pick = false; video.launch(arrayOf("video/*", "audio/*")) })
              androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.speech_batch_srt)) },
                onClick = { pick = false; batch.launch(arrayOf("video/*", "audio/*")) })
              androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.tiny_generate_lyrics_lrc)) },
                onClick = { pick = false; song.launch(arrayOf("audio/*", "video/*")) })
            }
          }
        } else {
          Button(modifier = Modifier.fillMaxWidth(), onClick = { vm.download() }) {
            Text(stringResource(R.string.tiny_download_size, size(vm.downloadBytes)))
          }
        }
      }
    }

    PreferenceDivider()
    sectionTitle(stringResource(R.string.speech_section_automatic))
    var automatic by remember { mutableStateOf(prefs.getString("automatic", "Off") ?: "Off") }
    val automaticValues = listOf("Off", "Live captions", "Full subtitles")
    val automaticCurrent = automatic.takeIf { it in automaticValues } ?: "Off"
    @Composable
    fun automaticLabel(value: String) = when (value) {
      "Live captions" -> stringResource(R.string.speech_automatic_live)
      "Full subtitles" -> stringResource(R.string.tiny_full)
      else -> stringResource(R.string.speech_automatic_off)
    }
    ListPreference(
      value = automaticCurrent,
      onValueChange = { automatic = it; prefs.edit().putString("automatic", it).apply() },
      values = automaticValues,
      title = { Text(stringResource(R.string.speech_automatic_title)) },
      summary = { Text(automaticLabel(automaticCurrent)) },
      valueToText = { AnnotatedString(automaticLabel(it)) },
    )
    if (automaticCurrent != "Off") {
      storedOption(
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

    PreferenceDivider()
    AppPreference(
      title = { Text(stringResource(R.string.speech_section_recognition)) },
      summary = { Text(stringResource(R.string.speech_recognition_summary)) },
      onClick = { advanced = !advanced },
      action = PreferenceAction.Dialog,
    )
    if (advanced) {
      storedOption(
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
      storedOption(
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
      var saveLive by remember { mutableStateOf(prefs.getBoolean("saveLive", true)) }
      SwitchPreference(
        value = saveLive,
        onValueChange = { saveLive = it; prefs.edit().putBoolean("saveLive", it).apply() },
        title = { Text(stringResource(R.string.speech_save_live_title)) },
        summary = {
          Text(stringResource(if (saveLive) R.string.speech_save_live_on else R.string.speech_save_live_off))
        },
      )
      storedOption(
        "mixed",
        stringResource(R.string.speech_mixed_title),
        listOf("Off", "Installed languages"),
      ) { value ->
        if (value == "Installed languages") {
          stringResource(R.string.speech_mixed_installed)
        } else {
          stringResource(R.string.speech_automatic_off)
        }
      }
    }

    PreferenceDivider()
    if (!vm.busy) {
      TranscriptHistory()
      AppPreference(
        title = { Text(stringResource(if (manage) R.string.tiny_hide else R.string.tiny_manage, size(vm.storage))) },
        summary = { Text(stringResource(R.string.speech_manage_summary)) },
        onClick = { manage = !manage },
        action = PreferenceAction.Dialog,
      )
      if (manage) {
        val dir = asrModel(context, vm.language).parentFile
        val groups = languages.groupBy { packs.getValue(it) }
        val installedGroups = groups.filterKeys { File(dir, it).isFile }
        for ((name, codes) in installedGroups) {
          Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(codes.joinToString(", "), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
              size(File(dir, name).length()),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
        val missingGroups = groups.filterKeys { it !in installedGroups }.values.toList()
        if (missingGroups.isNotEmpty()) {
          var selection by remember { mutableStateOf(emptySet<String>()) }
          var expanded by remember { mutableStateOf(false) }
          AppComboBoxAnchor(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
          ) {
            AppTextField(
              value = if (selection.isEmpty()) {
                ""
              } else {
                stringResource(R.string.speech_packs_selected, selection.size)
              },
              onValueChange = {},
              readOnly = true,
              enabled = !vm.busy,
              singleLine = true,
              label = { Text(stringResource(R.string.speech_download_multiple)) },
              trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
              modifier = Modifier.fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = !vm.busy),
            )
            AppComboBoxMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
              missingGroups.forEachIndexed { index, codes ->
                val code = codes.first()
                AppComboBoxOption(
                  text = codes.joinToString(", "),
                  selected = code in selection,
                  supportingText = size(vm.bytesFor(code)),
                  index = index,
                  itemCount = missingGroups.size + 1,
                  onClick = { selection = if (code in selection) selection - code else selection + code },
                )
              }
              androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 6.dp))
              TextButton(
                enabled = selection.isNotEmpty() && !vm.busy,
                onClick = { expanded = false; vm.downloadPacks(selection.toList()) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
              ) { Text(stringResource(R.string.speech_download_count, selection.size)) }
            }
          }
        }
        var confirm by remember { mutableStateOf<Boolean?>(null) }
        confirm?.let { detector ->
          androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.tiny_remove_title)) },
            text = { Text(stringResource(R.string.tiny_remove_body)) },
            confirmButton = {
              TextButton(onClick = { confirm = null; vm.remove(detector) }) { Text(stringResource(R.string.ui_remove)) }
            },
            dismissButton = {
              TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.tiny_cancel)) }
            },
          )
        }
        val hasPara = File(dir, "tinypar.tpar").isFile
        SwitchPreference(
          value = hasPara,
          onValueChange = { install -> vm.paragraph(remove = !install) },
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
        )
        val hasDetector = File(dir, "tinylid.bin").isFile && File(dir, "silero_vad.onnx").isFile
        SwitchPreference(
          value = hasDetector,
          onValueChange = { install ->
            if (install) vm.downloadDetector() else confirm = true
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
        )
        if (vm.installed) {
          AppPreference(
            title = {
              Text(
                stringResource(R.string.tiny_remove_pack, packs.filterValues { it == packs[vm.language] }.keys.joinToString(", ")),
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
