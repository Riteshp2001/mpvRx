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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import app.gyrolet.mpvrx.presentation.components.AppComboBox
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import app.gyrolet.mpvrx.repository.ai.installSpeechModel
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
  fun bytesFor(code: String) = listOf(asrModel(app, code)).filterNot { it.isFile }.sumOf { catalog.getJSONObject(it.name).getLong("size") }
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
    status = "Cancelling…"
    job?.cancel()
  }

  fun remove(detector: Boolean = false) = runTask("Removing…") {
    val target = if (detector) File(model.parentFile, "tinylid.bin") else model
    check(target.delete()) { app.getString(R.string.tiny_could_not_remove_model) }
    if (model.parentFile?.listFiles()?.none { it.extension == "tzf" || it.name == "tinylid.bin" } == true) vad.delete()
    status = app.getString(R.string.tiny_model_removed)
  }

  fun download() = runTask(app.getString(R.string.tiny_downloading_tinyasr)) {
    installSpeechModel(app, language, false, { true }, { fraction = it }, { status = it })
  }

  fun generate(uri: Uri, song: Boolean) = runTask(app.getString(R.string.tiny_transcribing_on_device)) {
    val text = Tiny.generate(app, uri, model, song, language) { status = app.getString(R.string.tiny_processed, it) }
    currentCoroutineContext().ensureActive()
    lyrics = song
    result = text
    status = app.getString(R.string.tiny_ready_to_save)
  }

  fun downloadPacks(codes: List<String>) = runTask("Downloading speech packs") {
    val unique = codes.distinctBy { packs[it] }
    for ((index, code) in unique.withIndex()) {
      currentCoroutineContext().ensureActive()
      status = "${index + 1}/${unique.size} · ${speechLanguageLabel(code)}"
      installSpeechModel(app, code, false, { true }, { fraction = (index + it) / unique.size }, {})
    }
    status = "Installed ${unique.size} packs"
  }

  fun paragraph(remove: Boolean) = runTask("TinyPar") {
    if (remove) {
      check(File(model.parentFile, "tinypar.tpar").delete())
      status = "TinyPar removed"
    } else installSpeechModel(app, language, false, { true }, { fraction = it }, { status = it }, paragraph = true)
  }

  fun batch(files: List<Uri>, folder: Uri) = runTask("Preparing batch") {
    val directory = requireNotNull(androidx.documentfile.provider.DocumentFile.fromTreeUri(app, folder))
    var failed = 0
    for ((index, source) in files.withIndex()) {
      currentCoroutineContext().ensureActive()
      try {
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
    status = "Saved ${files.size - failed} subtitles · $failed failed"
  }

  fun save(uri: Uri) = runTask("Saving…") {
    requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(result) }
    result = ""
    status = app.getString(R.string.tiny_saved)
  }
}

internal fun speechLanguageLabel(code: String): String =
  java.util.Locale.forLanguageTag(code.substringBefore('-').substringBefore('_')).displayLanguage + " ($code)"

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
    val context = androidx.compose.ui.platform.LocalContext.current
    fun size(bytes: Long) = android.text.format.Formatter.formatFileSize(context, bytes)
    val prefs = remember(context) { context.getSharedPreferences("tinyasr", 0) }
    var liveFirst by remember { mutableStateOf(prefs.getBoolean("liveFirst", false)) }
    Text(stringResource(R.string.tiny_privacy_note), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant)
    @Composable
    fun option(key: String, title: String, values: List<String>) {
      var selected by remember(key) { mutableStateOf(prefs.getString(key, values.first()) ?: values.first()) }
      AppComboBox(
        options = values, selected = selected, onSelect = { selected = it; prefs.edit().putString(key, it).apply() },
        optionLabel = { it }, label = title, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      )
    }
    option("automatic", "On local video without subtitles", listOf("Off", "Live captions", "Full subtitles"))
    option("downloads", "Automatic speech model downloads", listOf("Ask", "Wi-Fi only", "Any network"))
    option("lookahead", "Live look-ahead (seconds)", listOf("20", "10", "30", "60", "120", "Adaptive"))
    var saveLive by remember { mutableStateOf(prefs.getBoolean("saveLive", true)) }
    AppComboBox(
      options = listOf(true, false), selected = saveLive,
      onSelect = { saveLive = it; prefs.edit().putBoolean("saveLive", it).apply() },
      optionLabel = { if (it) "Save and reuse" else "Session only" },
      label = "Live captions", modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    )
    option("quality", "Recognition quality", listOf("Balanced", "Battery saver", "Wide beam"))
    option("mixed", "Live language switching", listOf("Off", "Installed languages"))
    val languages = remember(java.util.Locale.getDefault()) { packs.keys.sortedBy(::speechLanguageLabel) }
    AppComboBox(
      options = languages, selected = vm.language, onSelect = vm::select,
      optionLabel = { speechLanguageLabel(it) }, enabled = !vm.busy,
      label = stringResource(R.string.tiny_language), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
      optionSupportingText = { if (asrModel(context, it).isFile) stringResource(R.string.tiny_installed) else null },
    )
    AppComboBox(
      options = listOf(false, true), selected = liveFirst,
      onSelect = { liveFirst = it; prefs.edit().putBoolean("liveFirst", it).apply() },
      optionLabel = { stringResource(if (it) R.string.tiny_live else R.string.tiny_full) },
      label = stringResource(R.string.tiny_default), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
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
              androidx.compose.material3.DropdownMenuItem(text = { Text("Batch SRT · select files, then output folder") },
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
    if (!vm.busy) {
      TranscriptHistory()
      val hasPara = File(asrModel(context, vm.language).parentFile, "tinypar.tpar").isFile
      TextButton(onClick = { vm.paragraph(hasPara) }) {
        Text(if (hasPara) "Remove TinyPar" else "Download TinyPar · paragraph breaks · 698 KiB")
      }
      TextButton(modifier = Modifier.fillMaxWidth(), onClick = { manage = !manage }) {
        Text(stringResource(if (manage) R.string.tiny_hide else R.string.tiny_manage, size(vm.storage)))
      }
      if (manage) {
        val dir = asrModel(context, vm.language).parentFile
        val groups = languages.groupBy { packs.getValue(it) }
        val installedGroups = groups.filterKeys { File(dir, it).isFile }
        for ((name, codes) in installedGroups) {
          Text(codes.joinToString(", ") + " · " + size(File(dir, name).length()), Modifier.padding(horizontal = 16.dp))
        }
        var multiple by remember { mutableStateOf(false) }
        TextButton(onClick = { multiple = true }) { Text("Download multiple packs") }
        if (multiple) {
          var selection by remember { mutableStateOf(emptySet<String>()) }
          val missing = groups.filterKeys { it !in installedGroups }.values.toList()
          androidx.compose.material3.AlertDialog(
            onDismissRequest = { multiple = false },
            title = { Text("Speech packs") },
            text = {
              androidx.compose.foundation.lazy.LazyColumn {
                items(missing.size) { index ->
                  val codes = missing[index]
                  val code = codes.first()
                  TextButton(onClick = { selection = if (code in selection) selection - code else selection + code }) {
                    Text((if (code in selection) "✓ " else "") + codes.joinToString(", ") + " · " + size(vm.bytesFor(code)))
                  }
                }
              }
            },
            confirmButton = {
              TextButton(enabled = selection.isNotEmpty(), onClick = { multiple = false; vm.downloadPacks(selection.toList()) }) {
                Text("Download ${selection.size}")
              }
            },
            dismissButton = { TextButton(onClick = { multiple = false }) { Text("Cancel") } },
          )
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
        Text("TinyLID and Silero VAD · included", Modifier.padding(horizontal = 16.dp))
        if (File(dir, "tinylid.bin").isFile) {
          TextButton(onClick = { confirm = true }) { Text("Clear extracted detector files") }
        }
        if (vm.installed) {
          TextButton(onClick = { confirm = false }) {
            Text(stringResource(R.string.tiny_remove_pack, packs.filterValues { it == packs[vm.language] }.keys.joinToString(", ")),
              color = MaterialTheme.colorScheme.error)
          }
        }
      }
    }
  }
}
