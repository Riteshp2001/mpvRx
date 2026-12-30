package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.repository.ai.SpeechSegment
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

private fun stamp(ms: Long) = String.format(Locale.ROOT, "%02d:%02d:%02d.%03d",
  ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000)

internal fun renderTranscript(cues: List<SpeechSegment>, format: String): String = when (format) {
  "json" -> Json.encodeToString(cues)
  "txt" -> cues.joinToString("\n") { it.text }
  "vtt" -> "WEBVTT\n\n" + cues.joinToString("\n\n") { "${stamp(it.startMs)} --> ${stamp(it.endMs)}\n${it.text}" }
  else -> cues.mapIndexed { i, c ->
    "${i + 1}\n${stamp(c.startMs).replace('.', ',')} --> ${stamp(c.endMs).replace('.', ',')}\n${c.text}"
  }.joinToString("\n\n")
}

@Composable
internal fun TranscriptDialog(
  cues: List<SpeechSegment>,
  position: () -> Float,
  jump: (Long) -> Unit,
  dismiss: () -> Unit,
) {
  var query by remember { mutableStateOf("") }
  var format by remember { mutableStateOf("txt") }
  var status by remember { mutableStateOf("") }
  var now by remember { mutableStateOf(0L) }
  val resolver = LocalContext.current.contentResolver
  val scope = rememberCoroutineScope()
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
    if (uri != null) scope.launch {
      status = try {
        withContext(Dispatchers.IO) {
          checkNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(renderTranscript(cues, format)) }
        }
        "Saved"
      } catch (e: Exception) { e.message ?: "Export failed" }
    }
  }
  LaunchedEffect(Unit) {
    while (isActive) {
      now = (position() * 1000).toLong()
      delay(250)
    }
  }
  val filtered = remember(query, cues) { cues.filter { it.text.contains(query, ignoreCase = true) } }
  val accent = MaterialTheme.colorScheme.primary
  AlertDialog(
    onDismissRequest = dismiss,
    text = {
      Column {
        OutlinedTextField(query, { query = it }, label = { Text("Search dialogue") }, singleLine = true)
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
          val scale = size.width / cues.last().endMs.toFloat()
          cues.forEach { drawLine(accent, Offset(it.startMs * scale, center.y), Offset(it.endMs * scale, center.y), 8f) }
          drawCircle(accent, 7f, Offset(now * scale, center.y))
        }
        LazyColumn(Modifier.weight(1f, fill = false)) {
          items(filtered) { cue ->
            TextButton(onClick = { jump(cue.startMs) }) {
              Text(stamp(cue.startMs).take(8) + "  " + cue.text,
                color = if (now in cue.startMs until cue.endMs) accent else MaterialTheme.colorScheme.onSurface)
            }
          }
        }
        Text("Export all · $status")
        Row {
          for (ext in listOf("txt", "json", "srt", "vtt")) {
            TextButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp), onClick = {
              format = ext
              save.launch("transcript.$ext")
            }) { Text(ext.uppercase()) }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
  )
}
