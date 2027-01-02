// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.repository.ai.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun DialoguePanel(
  player: PlayerViewModel,
  file: File?,
  close: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val prefs = remember { context.getSharedPreferences("tinyasr", 0) }
  val key =
    remember(file) {
      "quotes." + (
        file?.name ?: (
          player.transcriptFile(false)?.name.orEmpty() + ".sub." +
            player.subtitleTracks.value
              .firstOrNull { it.isSelected }
              ?.id
        )
      )
    }
  var stars by remember(file) { mutableStateOf(prefs.getStringSet(key, emptySet()).orEmpty()) }
  var rows by remember(file) { mutableStateOf(emptyList<Dialogue>()) }
  var imported by remember { mutableStateOf<List<Dialogue>?>(null) }
  var compareRows by remember { mutableStateOf<List<Dialogue>?>(null) }
  var query by remember { mutableStateOf("") }
  var repetitions by remember { mutableStateOf(3) }
  var onlyStars by remember { mutableStateOf(false) }
  var follow by remember { mutableStateOf(true) }
  var practice by remember { mutableStateOf("Play") }
  var highlight by remember { mutableStateOf(true) }
  var reveal by remember { mutableStateOf(true) }
  var format by remember { mutableStateOf("txt") }
  var menu by remember { mutableStateOf(false) }
  val position by player.precisePosition.collectAsState()
  val now = (position * 1000).toLong()
  val list = rememberLazyListState()

  fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
  LaunchedEffect(file) {
    rows =
      try {
        if (file != null) withContext(Dispatchers.IO) { file.dialogues() } else player.selectedDialogue()
      } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
      } catch (_: Exception) {
        emptyList()
      }
    if (rows.isEmpty()) message("No readable dialogue")
  }
  val source = imported ?: rows
  val filtered =
    remember(source, query, stars, onlyStars) {
      source.filter { (!onlyStars || it.startMs.toString() in stars) && it.text.contains(query.trim(), true) }
    }

  fun indexAt(time: Long): Int = source.binarySearchBy(time) { it.startMs }.let { if (it < 0) -it - 2 else it }
  val index = indexAt(now)
  val active = source.getOrNull(index)
  val searching = query.isNotBlank() || onlyStars
  val previous =
    if (searching) {
      filtered.lastOrNull { it.startMs < (active?.startMs ?: now) } ?: filtered.lastOrNull()
    } else {
      source.getOrNull(index - 1)
    }
  val following =
    if (searching) {
      filtered.firstOrNull { it.startMs > now } ?: filtered.firstOrNull()
    } else {
      source.getOrNull(index + 1)
    }

  fun jump(row: Dialogue) {
    player.seekToExact(row.startMs / 1000.0)
    if (searching) filtered.indexOf(row).takeIf { it >= 0 }?.let { scope.launch { list.scrollToItem(it) } }
  }
  LaunchedEffect(index, follow, filtered) {
    if (follow && active != null) filtered.indexOf(active).takeIf { it >= 0 }?.let { list.scrollToItem(it) }
  }
  DisposableEffect(practice, source) {
    val generation = PlaybackSession.state.value.generation
    val initial = PlaybackSession.getPropertyDouble("speed")?.toFloat() ?: 1f
    onDispose {
      if (practice == "Fast gaps" || practice == "Slow speech") player.setGesturePlaybackSpeed(initial, generation)
    }
  }
  LaunchedEffect(practice, source, repetitions) {
    if (practice == "Play") return@LaunchedEffect
    val generation = PlaybackSession.state.value.generation
    val initial = PlaybackSession.getPropertyDouble("speed")?.toFloat() ?: 1f
    var inSpeech: Boolean? = null
    var lastRepeated = -1L
    var times = 0
    var previous = (player.precisePosition.value * 1000).toLong()
    player.precisePosition.collect { value ->
      val next = (value * 1000).toLong()
      val cue = source.getOrNull(indexAt(previous))
      if (cue != null && previous < cue.endMs && next >= cue.endMs && next - previous in 1..1000) {
        when (practice) {
          "Repeat" -> jump(cue)
          "Repeat N" -> {
            if (lastRepeated != cue.startMs) times = 0
            lastRepeated = cue.startMs
            if (++times < repetitions) jump(cue) else times = 0
          }
          "Pause" -> player.pause()
          "Skip gaps" -> source.getOrNull(indexAt(previous) + 1)?.takeIf { it.startMs > next + 500 }?.let(::jump)
        }
      }
      if (practice == "Fast gaps" || practice == "Slow speech") {
        val spoken = source.getOrNull(indexAt(next))?.let { next < it.endMs } == true
        if (spoken != inSpeech) {
          inSpeech = spoken
          val speed =
            when {
              !spoken && practice == "Fast gaps" -> (initial * 2).coerceAtMost(4f)
              spoken && practice == "Slow speech" -> initial * 0.75f
              else -> initial
            }
          player.setGesturePlaybackSpeed(speed, generation)
        }
      }
      previous = next
    }
  }
  val save =
    rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
      if (uri != null) {
        scope.launch {
          val data = filtered
          val type = format
          val ok =
            withContext(Dispatchers.IO) {
              runCatching {
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                  it.write(data.export(type))
                }
              }.isSuccess
            }
          message(if (ok) "Saved" else "Export failed")
        }
      }
    }
  var correction by remember { mutableStateOf<Long?>(null) }
  var undo by remember { mutableStateOf<Double?>(null) }
  var importOnly by remember { mutableStateOf(false) }
  val compare =
    rememberLauncherForActivityResult(OpenDocument()) { uri ->
      if (uri != null) {
        scope.launch {
          val external =
            withContext(Dispatchers.IO) {
              runCatching {
                val bytes =
                  requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                      val n = input.read(buf)
                      if (n < 0) break
                      require(out.size() + n <= 8_000_000)
                      out.write(buf, 0, n)
                    }
                    out.toByteArray()
                  }
                parseDialogue(bytes.decodeToString())
              }.getOrNull()
            }
          if (external.isNullOrEmpty()) {
            message("Choose a readable UTF-8 SRT under 8 MB")
          } else if (importOnly) {
            imported = external
            query = ""
            onlyStars = false
            practice = "Play"
          } else {
            compareRows = external
            correction = withContext(Dispatchers.Default) { estimateDelay(rows, external) }
            if (correction == null) message("No reliable match. Choose a same-language SRT.")
          }
        }
      }
    }
  Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(8.dp)) {
    Row {
      TextButton(onClick = close) { Text("Back") }
      TextButton(onClick = { onlyStars = !onlyStars }) { Text(if (onlyStars) "Show all" else "★ Saved") }
      Box {
        TextButton(onClick = { menu = true }) { Text("Options") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
          for (mode in listOf("Play", "Repeat", "Pause", "Skip gaps", "Fast gaps", "Slow speech")) {
            DropdownMenuItem(text = { Text("$mode · sentence") }, onClick = {
              practice = mode
              menu = false
            })
          }
          for (count in listOf(2, 3, 5)) {
            DropdownMenuItem(text = { Text("Play each sentence $count times") }, onClick = {
              repetitions = count
              practice = "Repeat N"
              menu = false
            })
          }
          DropdownMenuItem(text = { Text("Share current dialogue") }, enabled = active != null, onClick = {
            menu = false
            active?.let {
              val send =
                android.content
                  .Intent(android.content.Intent.ACTION_SEND)
                  .setType("text/plain")
                  .putExtra(android.content.Intent.EXTRA_TEXT, stamp(it.startMs) + " " + it.text)
              context.startActivity(android.content.Intent.createChooser(send, "Share dialogue"))
            }
          })
          DropdownMenuItem(
            text = { Text(if (highlight) "Disable word highlighting" else "Highlight words") },
            onClick = {
              highlight = !highlight
              menu = false
            },
          )
          DropdownMenuItem(text = { Text(if (reveal) "Hide dialogue" else "Reveal dialogue") }, onClick = {
            reveal =
              !reveal
            ; menu = false
          })
          DropdownMenuItem(text = {
            Text(
              if (imported ==
                null
              ) {
                "Open external SRT"
              } else {
                "Return to generated transcript"
              },
            )
          }, onClick = {
            menu = false
            if (imported == null) {
              importOnly = true
              compare.launch(arrayOf("*/*"))
            } else {
              imported = null
            }
          })
          DropdownMenuItem(text = { Text("Compare with SRT") }, onClick = {
            menu = false
            importOnly = false
            correction = null
            compare.launch(arrayOf("*/*"))
          })
          for (type in listOf("srt", "txt", "vtt", "json", "csv", "ass", "lrc")) {
            DropdownMenuItem(text = { Text("Export results · " + type.uppercase()) }, onClick = {
              format = type
              menu = false
              save.launch("dialogue.$type")
            })
          }
        }
      }
    }
    correction?.let { value ->
      TextButton(onClick = {
        imported =
          compareRows?.mapNotNull {
            val end = it.endMs + value
            if (end <= 0) null else it.copy(startMs = (it.startMs + value).coerceAtLeast(0), endMs = end)
          }
        onlyStars = false
        query = ""
        correction = null
      }) { Text("Preview SRT shifted by $value ms") }
      TextButton(onClick = {
        undo = PlaybackSession.getPropertyDouble("sub-delay") ?: 0.0
        PlaybackSession.setPropertyDouble("sub-delay", value / 1000.0)
        correction = null
      }) { Text("Set active subtitle delay to $value ms") }
    }
    undo?.let { old ->
      TextButton(onClick = {
        PlaybackSession.setPropertyDouble("sub-delay", old)
        undo = null
      }) { Text("Undo delay") }
    }
    OutlinedTextField(
      query,
      {
        query = it
        follow = it.isBlank()
      },
      singleLine = true,
      label = { Text("Search dialogue · " + filtered.size) },
      modifier = Modifier.fillMaxWidth(),
    )
    Row {
      TextButton(onClick = { previous?.let(::jump) }) { Text("Prev") }
      TextButton(onClick = { active?.let(::jump) }) { Text("Replay") }
      TextButton(onClick = { following?.let(::jump) }) { Text("Next") }
      TextButton(onClick = { follow = !follow }) { Text(if (follow) "Following" else "Follow") }
    }
    if (practice != "Play") Text("$practice · active while this panel is open")
    LazyColumn(state = list, modifier = Modifier.weight(1f)) {
      items(filtered) { cue ->
        val id = cue.startMs.toString()
        val current = cue == active && now < cue.endMs
        val accent = MaterialTheme.colorScheme.primary
        Row(Modifier.fillMaxWidth()) {
          Column(Modifier.weight(1f).clickable { jump(cue) }.padding(6.dp)) {
            Text(stamp(cue.startMs).take(8), color = accent, style = MaterialTheme.typography.labelSmall)
            if (reveal) {
              Text(
                buildAnnotatedString {
                  if (query.isNotBlank()) {
                    append(cue.text)
                    val match = query.trim()
                    var from = cue.text.indexOf(match, ignoreCase = true)
                    while (from >= 0) {
                      addStyle(SpanStyle(background = accent.copy(alpha = .25f)), from, from + match.length)
                      from = cue.text.indexOf(match, from + match.length, ignoreCase = true)
                    }
                  } else if (!highlight || !current || cue.words.isEmpty()) {
                    append(cue.text)
                  } else {
                    cue.words.forEachIndexed { i, word ->
                      if (i > 0 && !word.join) append(" ")
                      if (now in
                        word.startMs until word.endMs
                      ) {
                        withStyle(SpanStyle(background = accent.copy(alpha = .3f))) { append(word.text) }
                      } else {
                        append(word.text)
                      }
                    }
                  }
                },
                color = if (current) accent else MaterialTheme.colorScheme.onSurface,
              )
            }
          }
          TextButton(onClick = {
            stars = if (id in stars) stars - id else stars + id
            prefs.edit().putStringSet(key, stars).apply()
          }) { Text(if (id in stars) "★" else "☆") }
          TextButton(onClick = {
            context
              .getSystemService(
                android.content.ClipboardManager::class.java,
              )?.setPrimaryClip(android.content.ClipData.newPlainText("Dialogue", cue.text))
          }) { Text("Copy") }
        }
      }
    }
  }
}
