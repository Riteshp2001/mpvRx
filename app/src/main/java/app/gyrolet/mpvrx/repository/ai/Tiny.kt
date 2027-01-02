/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository.ai

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.Keep
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteOrder

internal val packs =
  mapOf(
    "en" to "en-ru-uk.tzf",
    "ru" to "en-ru-uk.tzf",
    "uk" to "en-ru-uk.tzf",
    "es" to "en-es-it-pt.tzf",
    "it" to "en-es-it-pt.tzf",
    "pt" to "en-es-it-pt.tzf",
    "uz-Latn" to "uz.tzf",
    "uz-Latin-Russian" to "uz.tzf",
    "uz-Cyrl" to "uz.tzf",
    "fa" to "fa.tzf",
    "km" to "en-km.tzf",
    "ar" to "ar.tzf",
    "ar-EG" to "ar.tzf",
    "ar-Levantine" to "ar.tzf",
    "ar-Gulf" to "ar.tzf",
    "ar-IQ" to "ar.tzf",
    "ar-MA" to "ar.tzf",
    "ar-DZ" to "ar.tzf",
    "ar-TN" to "ar.tzf",
    "ar-LY" to "ar.tzf",
    "ar-SD" to "ar.tzf",
    "ar-YE" to "ar.tzf",
    "ar-MR" to "ar.tzf",
    "id" to "id-ms.tzf",
    "ms" to "id-ms.tzf",
    "fr" to "fr-de.tzf",
    "de" to "fr-de.tzf",
    "zh-Hans" to "zh.tzf",
    "zh-Hant" to "zh.tzf",
    "tr" to "tr-az.tzf",
    "az" to "tr-az.tzf",
    "hi" to "hi-mr-ur.tzf",
    "hi-Deva" to "hi-mr-ur.tzf",
    "mr" to "hi-mr-ur.tzf",
    "mr-Deva" to "hi-mr-ur.tzf",
    "ur" to "hi-mr-ur.tzf",
    "pl" to "pl-cs-sk.tzf",
    "cs" to "pl-cs-sk.tzf",
    "sk" to "pl-cs-sk.tzf",
    "bg" to "bg-sr-hr-bs-sl-mk.tzf",
    "sr" to "bg-sr-hr-bs-sl-mk.tzf",
    "sr_latn" to "bg-sr-hr-bs-sl-mk.tzf",
    "hr" to "bg-sr-hr-bs-sl-mk.tzf",
    "bs" to "bg-sr-hr-bs-sl-mk.tzf",
    "sl" to "bg-sr-hr-bs-sl-mk.tzf",
    "mk" to "bg-sr-hr-bs-sl-mk.tzf",
    "ko" to "ko.tzf",
    "vi" to "vi.tzf",
    "nl" to "nl-sv-no-da-is-af.tzf",
    "sv" to "nl-sv-no-da-is-af.tzf",
    "no-Bokmål" to "nl-sv-no-da-is-af.tzf",
    "no-Nynorsk" to "nl-sv-no-da-is-af.tzf",
    "da" to "nl-sv-no-da-is-af.tzf",
    "is" to "nl-sv-no-da-is-af.tzf",
    "af" to "nl-sv-no-da-is-af.tzf",
    "ja" to "ja.tzf",
    "ja-Hira" to "ja.tzf",
    "ja-Kana" to "ja.tzf",
    "he" to "he.tzf",
    "kk" to "kk-ky.tzf",
    "ky" to "kk-ky.tzf",
    "th" to "th-lo.tzf",
    "lo" to "th-lo.tzf",
    "my" to "my.tzf",
    "gu" to "gu-bn-pa-si-or-as.tzf",
    "bn" to "gu-bn-pa-si-or-as.tzf",
    "pa" to "gu-bn-pa-si-or-as.tzf",
    "si" to "gu-bn-pa-si-or-as.tzf",
    "or" to "gu-bn-pa-si-or-as.tzf",
    "as" to "gu-bn-pa-si-or-as.tzf",
    "ta" to "ta-te-kn-ml.tzf",
    "te" to "ta-te-kn-ml.tzf",
    "kn" to "ta-te-kn-ml.tzf",
    "ml" to "ta-te-kn-ml.tzf",
    "hu" to "hu-fi-et.tzf",
    "fi" to "hu-fi-et.tzf",
    "et" to "hu-fi-et.tzf",
    "ro" to "ro-sq.tzf",
    "sq" to "ro-sq.tzf",
    "el" to "el.tzf",
    "ka" to "ka-hy.tzf",
    "hy" to "ka-hy.tzf",
    "yue" to "yue.tzf",
    "lt" to "lt-lv.tzf",
    "lv" to "lt-lv.tzf",
    "ku-Kurmanji" to "ku.tzf",
    "ku-Sorani" to "ku.tzf",
    "tt" to "tt-ba.tzf",
    "ba" to "tt-ba.tzf",
    "mn" to "mn.tzf",
    "tg" to "tg.tzf",
    "tk" to "tk.tzf",
    "am" to "am.tzf",
    "be" to "be.tzf",
  )

internal fun asrLanguage(c: android.content.Context) =
  c.getSharedPreferences("tinyasr", 0).getString("language", "en")?.takeIf { it in packs } ?: "en"

internal fun asrModel(
  c: android.content.Context,
  lang: String,
) = File(c.noBackupFilesDir, "tinyasr-c2e03f26/${packs.getValue(lang)}")

// Try the current scene first, then non-overlapping samples away from the opening.
internal fun detectionWindows(
  positionMs: Long,
  durationMs: Long,
): List<LongRange> {
  val window = 20_000L
  if (durationMs <= 0) return listOf(positionMs until positionMs + window)
  val last = (durationMs - window).coerceAtLeast(0)
  val starts = mutableListOf<Long>()
  for (candidate in listOf(positionMs, 90_000L, durationMs / 2, 0L, last)) {
    val start = candidate.coerceIn(0L, last)
    if (starts.none { kotlin.math.abs(it - start) < window }) starts.add(start)
    if (starts.size == 3) break
  }
  return starts.map { it until minOf(durationMs, it + window) }
}

@Keep
internal object Tiny {
  /** [engine] keeps another engine's transcript apart; null is TinyASR, keyed by its language. */
  fun output(
    context: Context,
    media: String,
    track: TrackKey,
    song: Boolean,
    english: Boolean,
    engine: String? = null,
  ): File {
    val key = listOf(media, track.path, track.ordinal, engine ?: asrLanguage(context), english).joinToString("\u0000")
    val id =
      java.security.MessageDigest
        .getInstance("SHA-256")
        .digest(key.toByteArray())
        .joinToString("") { "%02x".format(it) }
    return File(context.noBackupFilesDir, "transcripts/$id." + if (song) "lrc" else "srt")
  }

  data class TrackKey(
    val path: String,
    val ordinal: Int,
  )

  fun store(
    file: File,
    text: String,
  ) {
    file.parentFile?.mkdirs()
    val temp = File.createTempFile("pending", ".tmp", file.parentFile)
    try {
      temp.writeText(text)
      check(temp.renameTo(file))
    } finally {
      temp.delete()
    }
  }

  val available =
    try {
      System.loadLibrary("mpvrx_asr")
      true
    } catch (_: UnsatisfiedLinkError) {
      false
    }

  private external fun identify(
    model: ByteArray,
    vad: ByteArray,
    pcm: FloatArray,
    candidates: String,
  ): String?

  suspend fun detect(
    context: Context,
    input: RealtimeMediaInput,
    start: Long,
    durationMs: Long,
  ): String? {
    for (window in detectionWindows(start, durationMs)) {
      kotlinx.coroutines.currentCoroutineContext().ensureActive()
      detectSample(context, input, window)?.let { return it }
    }
    return null
  }

  private suspend fun detectSample(
    context: Context,
    input: RealtimeMediaInput,
    window: LongRange,
  ): String? {
    val dir = asrModel(context, "en").parentFile
    val sample = RealtimeAudioChunkExtractor(context).extract(input, window.first, window.last + 1)
    try {
      val data =
        java.nio.ByteBuffer
          .wrap(sample.readBytes())
          .order(ByteOrder.LITTLE_ENDIAN)
      data.position(44)
      val pcm = FloatArray(data.remaining() / 2) { data.short / 32768f }
      currentCoroutineContext().ensureActive()
      return identify(
        File(dir, "tinylid.bin").readBytes(),
        File(dir, "silero_vad.onnx").readBytes(),
        pcm,
        packs.keys.joinToString(","),
      )
    } finally {
      sample.delete()
    }
  }

  private external fun open(
    path: String,
    vad: String,
    language: String,
    beam: Int,
    threads: Int,
    paragraph: String?,
  ): Long

  private fun openModel(
    context: Context,
    model: File,
    language: String,
  ): Long {
    val prefs = context.getSharedPreferences("tinyasr", 0)
    val quality = prefs.getString("quality", "Balanced")
    val power = context.getSystemService(android.os.PowerManager::class.java)
    val saving = quality == "Battery saver" || power?.isPowerSaveMode == true
    val beam =
      if (saving) {
        1
      } else if (quality == "Wide beam") {
        8
      } else {
        4
      }
    val threads = if (saving) 1 else minOf(3, Runtime.getRuntime().availableProcessors())
    val paragraph = File(model.parentFile, "tinypar.tpar").takeIf { it.isFile }?.absolutePath
    return open(
      model.absolutePath,
      File(model.parentFile, "silero_vad.onnx").absolutePath,
      language,
      beam,
      threads,
      paragraph,
    )
  }

  private external fun close(handle: Long)

  private external fun reset(handle: Long): Boolean

  class LiveSession(
    private val context: Context,
    private var language: String,
    private val mixed: Boolean = false,
  ) : java.io.Closeable {
    private val model = asrModel(context, language)
    private var candidate: String? = null
    private var handle = openModel(context, model, language)

    init {
      check(handle != 0L) { "Could not load TinyASR" }
    }

    // Only accepts the fixed 44-byte header, mono PCM16 WAV produced by RealtimeAudioChunkExtractor.
    fun transcribe(file: File): SpeechTranscript {
      val data =
        java.nio.ByteBuffer
          .wrap(file.readBytes())
          .order(ByteOrder.LITTLE_ENDIAN)
      require(data.limit() >= 44 && data.getInt(24) == 16000 && data.getShort(34).toInt() == 16)
      data.position(44)
      val pcm = FloatArray(data.remaining() / 2) { data.short / 32768f }
      if (pcm.isEmpty()) return SpeechTranscript("", emptyList())
      if (mixed) {
        val detector = File(model.parentFile, "tinylid.bin")
        val vad = File(model.parentFile, "silero_vad.onnx")
        val detected =
          if (detector.isFile && vad.isFile) {
            identify(detector.readBytes(), vad.readBytes(), pcm, packs.keys.joinToString(","))
          } else {
            null
          }
        // Two consecutive windows must agree before allocating a replacement session.
        if (detected != null && detected != language && detected == candidate && detected in packs) {
          val pack = asrModel(context, detected)
          if (pack.isFile) {
            val next = openModel(context, pack, detected)
            if (next != 0L) {
              Tiny.close(handle)
              handle = next
              language = detected
            }
          }
        }
        candidate = detected
      }
      val pieces =
        requireNotNull(decode(handle, pcm, pcm.size)).decodeToString() +
          requireNotNull(decode(handle, pcm, 0)).decodeToString()
      check(reset(handle))
      val segments = mutableListOf<SpeechSegment>()
      val words = mutableListOf<TimedWord>()
      parseTinyCaptions(pieces, { words.add(it) }) { start, end, caption ->
        segments.add(SpeechSegment(startMs = start * 10, endMs = end * 10, text = caption, words = words.toList()))
        words.clear()
      }
      return SpeechTranscript(segments.joinToString(" ") { it.text }, segments)
    }

    override fun close() = Tiny.close(handle)
  }

  private external fun decode(
    handle: Long,
    pcm: FloatArray,
    count: Int,
  ): ByteArray?

  private val hasDecoder by lazy { runCatching { System.loadLibrary("media_info_export") }.isSuccess }

  private external fun decodeWindow(
    fd: Int,
    ordinal: Int,
    expected: Int,
    start: Long,
    duration: Int,
  ): ByteArray?

  suspend fun window(
    context: Context,
    uri: Uri,
    ordinal: Int,
    expected: Int?,
    start: Long,
    duration: Int,
  ): ByteArray? {
    if (!hasDecoder || uri.scheme !in listOf(null, "file", "content")) return null
    return kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) {
      val local = if (uri.scheme == null) Uri.fromFile(File(uri.toString())) else uri
      try {
        context.contentResolver.openFileDescriptor(local, "r")?.use {
          decodeWindow(it.fd, ordinal, expected ?: -1, start, duration)
        }
      } catch (_: java.io.IOException) {
        null
      }
    }
  }

  suspend fun generate(
    context: Context,
    uri: Uri,
    model: File,
    lyrics: Boolean,
    language: String,
    ordinal: Int = 0,
    expectedTracks: Int? = null,
    journal: TranscriptJournal? = null,
    progress: (Long) -> Unit,
  ): String {
    val windowMs = 20000
    val resumeMs = journal?.resumeMs ?: 0L
    val initial = window(context, uri, ordinal, expectedTracks, resumeMs, windowMs)
    if (initial != null && initial.isNotEmpty()) {
      val handle = openModel(context, model, language)
      check(handle != 0L) { "Could not load TinyASR" }
      try {
        val result = TimedText(lyrics)
        journal?.restore(result)
        var elapsed = 0L
        var bytes: ByteArray = initial
        val pcm = FloatArray(80000)

        suspend fun feed(count: Int) {
          currentCoroutineContext().ensureActive()
          val output = decode(handle, pcm, count) ?: error("TinyASR transcription failed")
          elapsed += count
          parseTinyCaptions(output.decodeToString(), journal?.let { it::word }) { start, end, caption ->
            journal?.cue(start, end, caption, resumeMs)
            result.append("$start\t$end\t$caption", resumeMs / 10, elapsed / 160)
          }
          progress(resumeMs / 1000 + elapsed / 16000)
        }
        while (bytes.isNotEmpty()) {
          val data =
            java.nio.ByteBuffer
              .wrap(bytes)
              .order(ByteOrder.LITTLE_ENDIAN)
          while (data.hasRemaining()) {
            val count = minOf(pcm.size, data.remaining() / 2)
            repeat(count) { pcm[it] = data.short / 32768f }
            feed(count)
          }
          if (bytes.size < windowMs * 32) break
          bytes = window(context, uri, ordinal, expectedTracks, resumeMs + elapsed / 16, windowMs)
            ?: error("Could not read audio at $elapsed samples")
        }
        feed(0)
        return result.toString().also { check(it.isNotBlank()) { "No speech detected" } }
      } finally {
        close(handle)
      }
    }
    val extractor = MediaExtractor()
    try {
      extractor.setDataSource(context, uri, null)
      val tracks =
        (0 until extractor.trackCount).filter {
          extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
      check(expectedTracks == null || tracks.size == expectedTracks) {
        "Android could not match the audio tracks in this file"
      }
      val track = tracks.getOrNull(ordinal) ?: error("No supported audio track")
      extractor.selectTrack(track)
      val format = extractor.getTrackFormat(track)
      val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
      try {
        codec.configure(format, null, null, 0)
        codec.start()
        val handle = openModel(context, model, language)
        check(handle != 0L) { "Could not load TinyASR" }
        try {
          journal?.restart()
          return process(extractor, codec, handle, lyrics, journal, progress)
        } finally {
          close(handle)
        }
      } finally {
        codec.release()
      }
    } finally {
      extractor.release()
    }
  }

  private suspend fun process(
    source: MediaExtractor,
    codec: MediaCodec,
    handle: Long,
    lyrics: Boolean,
    journal: TranscriptJournal?,
    progress: (Long) -> Unit,
  ): String {
    val result = TimedText(lyrics)
    val pcm = FloatArray(5 * 16000)
    var count = 0
    var offset = 0L
    var phase = 0
    var sum = 0f
    var frames = 0
    var elapsed = 0L

    suspend fun flush() {
      currentCoroutineContext().ensureActive()
      val bytes = decode(handle, pcm, count) ?: error("TinyASR transcription failed")
      elapsed += count
      parseTinyCaptions(bytes.decodeToString(), journal?.let { it::word }) { start, end, caption ->
        journal?.cue(start, end, caption, offset * 10)
        result.append("$start\t$end\t$caption", offset, elapsed / 160)
      }
      progress(elapsed / 16000)
      count = 0
    }

    val info = MediaCodec.BufferInfo()
    val eos = MediaCodec.BUFFER_FLAG_END_OF_STREAM
    var finished = false
    var idleSince = android.os.SystemClock.elapsedRealtime()
    while (true) {
      currentCoroutineContext().ensureActive()
      check(android.os.SystemClock.elapsedRealtime() - idleSince < 30000) { "Audio decoder timed out" }
      if (!finished) {
        val input = codec.dequeueInputBuffer(1000)
        if (input >= 0) {
          val size = source.readSampleData(requireNotNull(codec.getInputBuffer(input)), 0)
          finished = size < 0
          codec.queueInputBuffer(input, 0, maxOf(0, size), maxOf(0L, source.sampleTime), if (finished) eos else 0)
          if (!finished) source.advance()
        }
      }
      val output = codec.dequeueOutputBuffer(info, 10000)
      if (output < 0) continue
      idleSince = android.os.SystemClock.elapsedRealtime()
      try {
        if (info.size > 0) {
          val fmt = codec.outputFormat
          val channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
          val rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
          check(channels > 0 && rate > 0)
          val encoding =
            if (fmt.containsKey(
                "pcm-encoding",
              )
            ) {
              fmt.getInteger("pcm-encoding")
            } else {
              AudioFormat.ENCODING_PCM_16BIT
            }
          val floating = encoding == AudioFormat.ENCODING_PCM_FLOAT
          check(floating || encoding == AudioFormat.ENCODING_PCM_16BIT) { "Unsupported PCM format" }
          val buffer = requireNotNull(codec.getOutputBuffer(output)).order(ByteOrder.nativeOrder())
          var frame = 0L
          while (buffer.remaining() >= channels * (if (floating) 4 else 2)) {
            if (count == 0 && elapsed == 0L) offset = maxOf(0L, info.presentationTimeUs / 10000 + frame * 100 / rate)
            repeat(channels) { sum += if (floating) buffer.float else buffer.short / 32768f }
            frames++
            phase += 16000
            while (phase >= rate) {
              pcm[count++] = sum / channels / frames
              phase -= rate
              if (count == pcm.size) flush()
            }
            if (phase < 16000) {
              sum = 0f
              frames = 0
            }
            frame++
          }
        }
      } finally {
        codec.releaseOutputBuffer(output, false)
      }
      if (info.flags and eos != 0) break
    }
    if (count > 0) flush()
    flush()
    return result.toString().also { check(it.isNotBlank()) { "No speech detected" } }
  }
}
