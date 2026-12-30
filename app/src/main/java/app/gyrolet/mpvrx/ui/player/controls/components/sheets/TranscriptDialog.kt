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

@Composable
internal fun VoiceButton(action: (String) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var status by remember { mutableStateOf("") }
  val start: () -> Unit = {
    if (status.isEmpty()) {
      status = "Preparing English TinyASR…"
      scope.launch {
        try {
          val result = withContext(Dispatchers.IO) {
            val engine = app.gyrolet.mpvrx.repository.ai.TinyTranscriber(
              java.io.File(context.filesDir, "tinyasr"), okhttp3.OkHttpClient())
            engine.run("en", 3000, { _, _ -> error("No media input") }, microphone = {
              withContext(Dispatchers.Main) { status = "Listening for 3 seconds…" }
              recordCommand()
            }) {}
          }
          action(result.joinToString(" ") { it.text })
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (error: Exception) {
          android.widget.Toast.makeText(context, error.message, android.widget.Toast.LENGTH_SHORT).show()
        } finally {
          status = ""
        }
      }
    }
  }
  val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    if (it) start()
  }
  TextButton(enabled = status.isEmpty(), onClick = {
    if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
      start()
    } else permission.launch(android.Manifest.permission.RECORD_AUDIO)
  }) { Text(status.ifEmpty { "Voice command · 3s mic · English pack (~34 MB)" }) }
}

@android.annotation.SuppressLint("MissingPermission")
private suspend fun recordCommand(): ByteArray {
  val mono = android.media.AudioFormat.CHANNEL_IN_MONO
  val encoding = android.media.AudioFormat.ENCODING_PCM_16BIT
  val min = android.media.AudioRecord.getMinBufferSize(16000, mono, encoding)
  check(min > 0) { "Microphone does not support 16 kHz" }
  val recorder = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION,
    16000, mono, encoding, maxOf(8192, min))
  try {
    recorder.startRecording()
    check(recorder.recordingState == android.media.AudioRecord.RECORDSTATE_RECORDING)
    // Match the extractor's 44-byte header offset without writing speech to disk.
    val data = ByteArray(44 + 96000)
    var cursor = 44
    while (cursor < data.size) {
      currentCoroutineContext().ensureActive()
      val count = recorder.read(data, cursor, minOf(4096, data.size - cursor))
      check(count > 0) { "Microphone unavailable" }
      cursor += count
    }
    return data
  } finally {
    recorder.release()
  }
}
