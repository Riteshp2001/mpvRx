// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.preferences

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.repository.ai.companionFile
import app.gyrolet.mpvrx.ui.preferences.components.AppPreference
import app.gyrolet.mpvrx.ui.preferences.components.PreferenceAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog as AlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton

private data class SavedSpeech(
  val file: File,
  val label: String,
  val bytes: Long,
  val parts: List<File>,
)

@Composable
internal fun TranscriptHistory() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var show by remember { mutableStateOf(false) }
  var revision by remember { mutableStateOf(0) }
  var deleting by remember { mutableStateOf<SavedSpeech?>(null) }
  var saving by remember { mutableStateOf<File?>(null) }
  var entries by remember { mutableStateOf(emptyList<SavedSpeech>()) }
  var error by remember { mutableStateOf("") }
  val export =
    rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
      val file = saving
      if (file != null && uri != null) {
        scope.launch {
          val success =
            withContext(Dispatchers.IO) {
              runCatching {
                file.inputStream().use { input ->
                  requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { input.copyTo(it) }
                }
              }.isSuccess
            }
          if (!success) error = context.getString(R.string.tiny_save_error)
        }
      }
    }
  AppPreference(
    title = { Text(stringResource(R.string.speech_history_title)) },
    summary = { Text(stringResource(R.string.speech_history_summary)) },
    onClick = { show = true },
    action = PreferenceAction.Navigate,
  )
  if (!show) return
  LaunchedEffect(revision) {
    entries =
      withContext(Dispatchers.IO) {
        val dir = File(context.noBackupFilesDir, "transcripts")
        dir
          .listFiles()
          .orEmpty()
          .filter {
            it.isFile &&
              it.name.matches(Regex("[0-9a-f]{64}\\.(srt|lrc)(\\.(title|json|live|partial))?"))
          }.groupBy { it.name.take(68) }
          .map { (name, parts) ->
            val file = File(dir, name)
            val label =
              runCatching { file.companionFile("title").readText() }.getOrNull()
                ?: java.text.DateFormat
                  .getDateTimeInstance()
                  .format(java.util.Date(parts.maxOf { it.lastModified() }))
            SavedSpeech(file, label, parts.sumOf { it.length() }, parts)
          }.sortedByDescending { it.parts.maxOf { part -> part.lastModified() } }
      }
  }
  AlertDialog(onDismissRequest = {
    show = false
  }, title = { Text(stringResource(R.string.speech_history_title)) }, text = {
    Column {
      if (entries.isEmpty()) {
        Text(stringResource(R.string.speech_history_empty))
      } else {
        Text(
          android.text.format.Formatter
            .formatFileSize(context, entries.sumOf { it.bytes }),
        )
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.heightIn(max = 400.dp)) {
          items(entries) { entry ->
            Text(entry.label, maxLines = 2)
            Row {
              if (entry.file.isFile) {
                TextButton(onClick = {
                  saving = entry.file
                  export.launch("transcript." + entry.file.extension)
                }) {
                  Text(stringResource(R.string.speech_history_export, entry.file.extension.uppercase()))
                }
              } else {
                Text(stringResource(R.string.speech_history_in_progress), Modifier.padding(12.dp))
              }
              TextButton(onClick = { deleting = entry }) { Text(stringResource(R.string.speech_history_delete)) }
            }
          }
        }
      }
    }
  }, confirmButton = { TextButton(onClick = { show = false }) { Text(stringResource(R.string.ui_close)) } })
  deleting?.let { entry ->
    AlertDialog(
      onDismissRequest = { deleting = null },
      title = { Text(stringResource(R.string.speech_history_delete_title)) },
      text = { Text(entry.label) },
      confirmButton = {
        TextButton(onClick = {
          deleting = null
          scope.launch {
            val success = withContext(Dispatchers.IO) { entry.parts.map { !it.exists() || it.delete() }.all { it } }
            if (success) {
              context
                .getSharedPreferences("tinyasr", 0)
                .edit()
                .remove("quotes." + entry.file.name)
                .apply()
            } else {
              error = context.getString(R.string.speech_history_delete_error)
            }
            revision++
          }
        }) { Text(stringResource(R.string.speech_history_delete)) }
      },
      dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.tiny_cancel)) } },
    )
  }
}
