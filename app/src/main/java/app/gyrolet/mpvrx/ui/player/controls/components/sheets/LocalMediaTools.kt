package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.content.Context
import android.media.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import java.security.MessageDigest

private suspend fun copyClip(context: Context, input: Uri, output: Uri, from: Long, to: Long) {
  val reader = MediaExtractor()
  try {
    reader.setDataSource(context, input, null)
    val tracks = (0 until reader.trackCount).filter {
      reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.substringBefore('/') in listOf("audio", "video")
    }
    check(tracks.isNotEmpty()) { "No supported tracks" }
    val video = tracks.firstOrNull { reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
    reader.selectTrack(video ?: tracks.first())
    reader.seekTo(from, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    val origin = reader.sampleTime
    check(origin >= 0 && origin < to)
    tracks.filter { it != (video ?: tracks.first()) }.forEach(reader::selectTrack)
    reader.seekTo(origin, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
    checkNotNull(context.contentResolver.openFileDescriptor(output, "rw")).use { fd ->
      val writer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      try {
        val mapping = tracks.associateWith { writer.addTrack(reader.getTrackFormat(it)) }
        video?.let {
          val fmt = reader.getTrackFormat(it)
          if (fmt.containsKey(MediaFormat.KEY_ROTATION)) writer.setOrientationHint(fmt.getInteger(MediaFormat.KEY_ROTATION))
        }
        writer.start()
        val buf = ByteBuffer.allocateDirect(16 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (reader.sampleTrackIndex >= 0 && reader.sampleTime < to) {
          currentCoroutineContext().ensureActive()
          if (reader.sampleTime >= origin) {
            buf.clear()
            val n = reader.readSampleData(buf, 0)
            if (n < 0) break
            info.set(0, n, reader.sampleTime - origin, reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC)
            writer.writeSampleData(mapping.getValue(reader.sampleTrackIndex), buf, info)
          }
          if (!reader.advance()) break
        }
        writer.stop()
      } finally { writer.release() }
    }
  } finally { reader.release() }
}

private suspend fun detectScenes(context: Context, uri: Uri, duration: Float): List<Int> {
  val decoder = MediaMetadataRetriever()
  try {
    decoder.setDataSource(context, uri)
    val markers = mutableListOf(0)
    var last: IntArray? = null
    for (sec in 0 until duration.toInt() step maxOf(4, duration.toInt() / 600)) {
      currentCoroutineContext().ensureActive()
      val frame = decoder.getScaledFrameAtTime(sec * 1000000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 32, 18) ?: continue
      val pixels = IntArray(frame.width * frame.height)
      frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
      frame.recycle()
      val prev = last
      if (prev != null && prev.size == pixels.size && sec - markers.last() >= 60) {
        val delta = pixels.indices.sumOf { kotlin.math.abs((pixels[it] shr 8 and 255) - (prev[it] shr 8 and 255)) }
        if (delta > 60 * pixels.size) markers.add(sec)
      }
      last = pixels
    }
    return markers
  } finally { decoder.release() }
}

@Composable
internal fun LocalMediaTools(uri: Uri, duration: Float, jump: (Long) -> Unit, close: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var range by remember(uri) { mutableStateOf(0f..duration) }
  var status by remember(uri) { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var scenes by remember(uri) { mutableStateOf(emptyList<Int>()) }
  var preview by remember(uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
  LaunchedEffect(uri, range.start) {
    delay(350)
    preview = withContext(Dispatchers.IO) {
      runCatching {
        val decoder = MediaMetadataRetriever()
        try {
          decoder.setDataSource(context, uri)
          decoder.getScaledFrameAtTime((range.start * 1000000).toLong(), MediaMetadataRetriever.OPTION_PREVIOUS_SYNC, 320, 180)
        } finally { decoder.release() }
      }.getOrNull()
    }
  }
  fun launchTool(task: suspend () -> String) {
    busy = true
    status = "Working…"
    scope.launch {
      try { status = withContext(Dispatchers.IO) { task() } }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { status = e.message ?: "Unsupported media" }
      finally { busy = false }
    }
  }
  val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { dest ->
    if (dest != null && dest != uri) launchTool {
      copyClip(context, uri, dest, (range.start * 1000000).toLong(), (range.endInclusive * 1000000).toLong())
      "Clip saved"
    }
  }
  AlertDialog(onDismissRequest = close, confirmButton = { TextButton(onClick = close) { Text("Close") } },
    text = {
      LazyColumn {
        item {
          preview?.let { Image(it.asImageBitmap(), "Start frame", Modifier.height(100.dp)) }
          Text("Clip · ${range.start.toInt()}–${range.endInclusive.toInt()} s")
          RangeSlider(value = range, onValueChange = { range = it }, valueRange = 0f..duration, enabled = !busy)
          Text("MP4 audio/video only. Starts at the preceding keyframe.")
          TextButton(enabled = !busy && range.endInclusive > range.start, onClick = { export.launch("clip.mp4") }) { Text("Export without re-encoding") }
          TextButton(enabled = !busy, onClick = { launchTool {
            val digest = MessageDigest.getInstance("SHA-256")
            checkNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
              val bytes = ByteArray(131072)
              while (true) {
                currentCoroutineContext().ensureActive()
                val n = stream.read(bytes)
                if (n < 0) break
                digest.update(bytes, 0, n)
              }
            }
            "SHA-256 " + digest.digest().joinToString("") { "%02x".format(it) }
          } }) { Text("Fingerprint file") }
          TextButton(enabled = !busy, onClick = { launchTool {
            val markers = detectScenes(context, uri, duration)
            withContext(Dispatchers.Main) { scenes = markers }
            "Detected ${markers.size} chapter starts"
          } }) { Text("Find scene chapters") }
          Text(status)
        }
        items(scenes) { sec ->
          TextButton(onClick = { jump(sec * 1000L) }) { Text("Chapter · ${sec / 60}m ${sec % 60}s") }
        }
      }
    })
}

@Composable
internal fun ScrubThumbnail(seconds: Float) {
  val raw = app.gyrolet.mpvrx.ui.player.PlaybackSession.state.value.currentItem?.originalUri ?: return
  val uri = remember(raw) { if (raw.startsWith("/")) Uri.fromFile(java.io.File(raw)) else Uri.parse(raw) }
  if (uri.scheme !in listOf("file", "content") || !seconds.isFinite()) return
  val context = androidx.compose.ui.platform.LocalContext.current
  var bitmap by remember(uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
  LaunchedEffect(uri, seconds.toInt()) {
    delay(200)
    bitmap = withContext(Dispatchers.IO) {
      runCatching {
        val decoder = MediaMetadataRetriever()
        try {
          decoder.setDataSource(context, uri)
          decoder.getScaledFrameAtTime((seconds * 1000000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 135)
        } finally { decoder.release() }
      }.getOrNull()
    }
  }
  bitmap?.let {
    androidx.compose.ui.window.Popup(alignment = androidx.compose.ui.Alignment.TopCenter,
      offset = androidx.compose.ui.unit.IntOffset(0, -300)) {
      Image(it.asImageBitmap(), "Seek preview", Modifier.size(144.dp, 81.dp))
    }
  }
}
