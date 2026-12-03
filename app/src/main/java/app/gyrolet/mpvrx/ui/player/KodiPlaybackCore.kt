// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.view.Surface
import app.gyrolet.kodilib.EngineState
import app.gyrolet.kodilib.KodiCall
import app.gyrolet.kodilib.KodiConfig
import app.gyrolet.kodilib.KodiLib
import app.gyrolet.kodilib.player.HdrType
import app.gyrolet.kodilib.player.MediaItem
import app.gyrolet.kodilib.player.PlaybackStatus
import app.gyrolet.kodilib.player.PlayerState
import app.gyrolet.kodilib.player.ViewMode
import app.gyrolet.kodilib.settings.KodiSettingIds
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Translates Kodi's player snapshots into the properties consumed by the existing controls.
 * The sources of truth are Kodi's state and the app's queue, not the presentation model.
 */
object KodiPlaybackCore {
  object Event {
    const val OPENING = 1
    const val LOADED = 2
    const val READY = 3
    const val ENDED = 4
    const val SHUTDOWN = 5
  }

  object PropertyFormat {
    const val BOOLEAN = 1
    const val LONG = 2
    const val DOUBLE = 3
    const val STRING = 4
    const val NODE = 5
  }

  interface EventObserver {
    fun eventProperty(property: String) {}

    fun eventProperty(property: String, value: Long) {}

    fun eventProperty(property: String, value: Boolean) {}

    fun eventProperty(property: String, value: String) {}

    fun eventProperty(property: String, value: Double) {}

    fun eventProperty(property: String, value: PlaybackNode) {}

    fun event(eventId: Int, data: PlaybackNode) {}
  }

  private const val TAG = "KodiPlayback"
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val observers = CopyOnWriteArraySet<EventObserver>()
  private val properties = ConcurrentHashMap.newKeySet<ObservedProperty>()
  private val lastValues = ConcurrentHashMap<ObservedProperty, Any>()
  private data class ObservedProperty(val name: String, val format: Int)
  private val unsupportedOperations = ConcurrentHashMap.newKeySet<String>()
  private val requestSequence = AtomicLong()
  private var stateJob: Job? = null
  private var engineJob: Job? = null
  @Volatile private var snapshot = PlayerState.IDLE
  @Volatile private var sourceUri: String? = null
  @Volatile private var activeRequest = 0L
  @Volatile private var acceptedRequest = 0L
  @Volatile private var loadedRequest = 0L
  @Volatile private var surfaceAttached = false
  @Volatile private var surfaceSize = 0 to 0
  @Volatile private var directSurface = false
  @Volatile private var hardwareDecoding = true
  @Volatile private var muted: Boolean? = null
  @Volatile private var volume: Int? = null
  @Volatile private var seekingRequest = 0L
  @Volatile private var requestedZoom = 0.0
  @Volatile private var requestedVerticalShift = 0.0

  fun create(context: Context, useHardwareDecoding: Boolean) {
    hardwareDecoding = useHardwareDecoding
    KodiLib.create(
      context.applicationContext,
      KodiConfig.builder().setting(KodiSettingIds.VIDEO_USE_MEDIACODEC, useHardwareDecoding).build(),
    )
    if (stateJob?.isActive != true) {
      stateJob = scope.launch { KodiLib.player.state.collect(::consumeState) }
    }
    if (engineJob?.isActive != true) {
      engineJob =
        scope.launch {
          KodiLib.state.collect { state ->
            when (state) {
              EngineState.Ready ->
                KodiLib.application.properties().then(onError = { Log.w(TAG, "Kodi audio status is unavailable", it) }) {
                  muted = it.muted
                  volume = it.volume
                  publishProperties()
                }
              is EngineState.Failed -> {
                if (activeRequest != 0L) finishRequest(activeRequest, "error", state.message)
              }
              EngineState.Starting, EngineState.Stopped -> Unit
            }
          }
        }
    }
  }

  fun destroy() {
    stateJob?.cancel()
    engineJob?.cancel()
    stateJob = null
    engineJob = null
    activeRequest = 0L
    acceptedRequest = 0L
    loadedRequest = 0L
    seekingRequest = 0L
    sourceUri = null
    snapshot = PlayerState.IDLE
    surfaceAttached = false
    lastValues.clear()
    properties.clear()
    muted = null
    volume = null
    KodiLib.destroy()
  }

  fun addObserver(observer: EventObserver) {
    observers.add(observer)
  }

  fun removeObserver(observer: EventObserver) {
    observers.remove(observer)
  }

  fun observeProperty(property: String, format: Int) {
    properties.add(ObservedProperty(property, format))
  }

  /** After the request is accepted, an active Kodi player supplies the first usable snapshot. */
  fun open(
    uri: String,
    headers: Map<String, String>,
    startPositionSeconds: Double?,
    startPaused: Boolean,
  ) {
    require(uri.isNotBlank()) { "No media source" }
    val request = requestSequence.incrementAndGet()
    activeRequest = request
    acceptedRequest = 0L
    seekingRequest = 0L
    snapshot = PlayerState.IDLE
    sourceUri = uri
    emit(Event.OPENING)
    val media = MediaItem.Builder(uri).headers(headers).startPaused(startPaused)
    startPositionSeconds?.let { media.startPosition((it * 1000).roundToLong()) }
    KodiLib.player.open(media.build()).then(
      onError = { finishRequest(request, "error", "Kodi could not open this media") },
      onResult = {
        if (activeRequest == request) {
          acceptedRequest = request
          consumeState(KodiLib.player.currentState)
        }
      },
    )
  }

  private fun consumeState(value: PlayerState) {
    val request = activeRequest
    if (request == 0L || acceptedRequest != request) return
    snapshot = value
    when (value.status) {
      PlaybackStatus.PLAYING, PlaybackStatus.PAUSED -> {
        if (value.playerId >= 0 && value.item != null && loadedRequest != request) {
          loadedRequest = request
          emit(Event.LOADED)
          emit(Event.READY)
        }
      }
      PlaybackStatus.ENDED -> finishRequest(request, "eof")
      PlaybackStatus.ERROR -> finishRequest(request, "error", value.error)
      PlaybackStatus.IDLE -> if (loadedRequest == request) finishRequest(request, "stop")
      PlaybackStatus.OPENING, PlaybackStatus.BUFFERING -> Unit
    }
    publishProperties()
  }

  private fun finishRequest(request: Long, reason: String, error: String? = null) {
    if (activeRequest != request) return
    activeRequest = 0L
    seekingRequest = 0L
    publishProperties()
    emit(Event.ENDED, PlaybackNode.fields("reason" to reason, "error" to error))
  }

  private fun emit(eventId: Int, data: PlaybackNode = PlaybackNode.None) {
    observers.forEach { it.event(eventId, data) }
  }

  private fun publishProperties() {
    properties.forEach { observed ->
      val (property, format) = observed
      val value =
        when (format) {
          PropertyFormat.BOOLEAN -> getPropertyBoolean(property)
          PropertyFormat.LONG -> getPropertyInt(property)?.toLong()
          PropertyFormat.DOUBLE -> getPropertyDouble(property)
          PropertyFormat.STRING -> getPropertyString(property)
          PropertyFormat.NODE -> getPropertyNode(property)
          else -> null
        }
      val old = if (value == null) lastValues.remove(observed) else lastValues.put(observed, value)
      if (value != old) {
        observers.forEach { observer ->
          when (value) {
            is Boolean -> observer.eventProperty(property, value)
            is Long -> observer.eventProperty(property, value)
            is Double -> observer.eventProperty(property, value)
            is String -> observer.eventProperty(property, value)
            is PlaybackNode -> observer.eventProperty(property, value)
            null -> observer.eventProperty(property)
          }
        }
      }
    }
  }

  fun attachSurface(surface: Surface, width: Int, height: Int, direct: Boolean = false) {
    directSurface = direct
    if (direct) KodiLib.attachVideoSurface(surface, width, height) else KodiLib.attachSurface(surface, width, height)
    surfaceSize = width to height
    surfaceAttached = true
    publishProperties()
  }

  fun resizeSurface(width: Int, height: Int) {
    if (directSurface) KodiLib.setVideoSurfaceSize(width, height) else KodiLib.setSurfaceSize(width, height)
    surfaceSize = width to height
    publishProperties()
  }

  fun detachSurface() {
    if (directSurface) KodiLib.detachVideoSurface() else KodiLib.detachSurface()
    surfaceAttached = false
    surfaceSize = 0 to 0
    publishProperties()
  }

  fun getPropertyBoolean(property: String): Boolean? =
    when (property) {
      "pause" -> !snapshot.isActive || snapshot.isPaused
      "mute" -> muted
      "seekable" -> snapshot.canSeek
      "paused-for-cache" -> snapshot.status == PlaybackStatus.BUFFERING
      "seeking" -> seekingRequest != 0L
      "eof-reached" -> snapshot.status == PlaybackStatus.ENDED
      "vo-configured" -> surfaceAttached && snapshot.currentVideoStream != null
      "demuxer-via-network" -> sourceUri?.startsWith("http", ignoreCase = true) == true
      "sub-visibility" -> snapshot.subtitlesEnabled
      "media-live" -> snapshot.isLive
      else -> null
    }

  fun getPropertyInt(property: String): Int? =
    when (property) {
      "volume-max" -> 100
      "width", "video-params/w", "video-out-params/dw" ->
        snapshot.currentVideoStream?.width?.takeIf { it > 0 } ?: snapshot.mediaInfo?.videoWidth?.takeIf { it > 0 }
      "height", "video-params/h", "video-out-params/dh" ->
        snapshot.currentVideoStream?.height?.takeIf { it > 0 } ?: snapshot.mediaInfo?.videoHeight?.takeIf { it > 0 }
      "osd-width" -> surfaceSize.first.takeIf { it > 0 }
      "osd-height" -> surfaceSize.second.takeIf { it > 0 }
      "chapter" -> currentChapter()
      "track-list/count" -> snapshot.audioStreams.size + snapshot.videoStreams.size + snapshot.subtitles.size
      "audio-params/samplerate" -> snapshot.currentAudioStream?.sampleRate?.takeIf { it > 0 }
      "audio-params/channel-count" -> snapshot.currentAudioStream?.channels?.takeIf { it > 0 }
      "current-tracks/video/id", "vid" -> snapshot.currentVideoStream?.index?.plus(1)
      "current-tracks/audio/id", "aid" -> snapshot.currentAudioStream?.index?.plus(1)
      "sid" -> snapshot.currentSubtitle?.index?.plus(1)?.takeIf { snapshot.subtitlesEnabled }
      else -> getPropertyDouble(property)?.toInt()
    }

  fun getPropertyDouble(property: String): Double? =
    when (property) {
      "time-pos", "playback-time" -> snapshot.currentPositionMs() / 1000.0
      "duration" -> snapshot.durationMs.takeIf { it > 0 }?.div(1000.0)
      "time-remaining", "playtime-remaining" -> (snapshot.durationMs - snapshot.currentPositionMs()).coerceAtLeast(0L) / 1000.0
      "percent-pos" -> snapshot.durationMs.takeIf { it > 0 }?.let { 100.0 * snapshot.currentPositionMs() / it }
      "cache-buffering-state" -> snapshot.cachePercentage
      "speed" -> snapshot.tempo
      "audio-delay" -> snapshot.audioDelay
      "sub-delay" -> snapshot.subtitleDelay
      "volume" -> volume?.toDouble()
      "estimated-vf-fps", "container-fps" -> snapshot.mediaInfo?.frameRate?.takeIf { it > 0 }
      "video-params/aspect", "video-out-params/aspect" ->
        snapshot.mediaInfo?.aspectRatio?.takeIf { it > 0 }
          ?: snapshot.currentVideoStream?.let { if (it.height > 0) it.width.toDouble() / it.height else null }
      "video-zoom" -> requestedZoom
      "video-pan-y" -> requestedVerticalShift
      else -> null
    }

  fun getPropertyFloat(property: String): Float? = getPropertyDouble(property)?.toFloat()

  fun getPropertyString(property: String): String? =
    when (property) {
      "path", "stream-open-filename" -> sourceUri
      "filename" -> sourceUri?.substringBefore('?')?.substringAfterLast('/')
      "filename/no-ext" -> getPropertyString("filename")?.substringBeforeLast('.')
      "file-format" -> sourceUri?.substringBefore('?')?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() }
      "media-title" -> snapshot.item?.label?.takeIf(String::isNotBlank)
      "aid", "vid", "sid" -> getPropertyInt(property)?.toString() ?: "no"
      "audio-codec-name", "current-tracks/audio/codec" -> snapshot.currentAudioStream?.codec
      "video-codec", "current-tracks/video/codec" -> snapshot.currentVideoStream?.codec
      "hwdec" -> if (hardwareDecoding) "mediacodec" else "no"
      "hwdec-current" -> snapshot.mediaInfo?.let { if (it.isHardwareDecoded) "mediacodec" else "no" }
      "current-vo", "vo" -> if (directSurface) "mediacodec_embed" else "gpu"
      "wid" -> if (surfaceAttached) "1" else null
      "audio-params/channels" -> snapshot.mediaInfo?.audioChannels
      "video-params/pixelformat" -> snapshot.mediaInfo?.pixelFormat
      "video-params/gamma" ->
        when (snapshot.mediaInfo?.hdrType) {
          HdrType.DOLBY_VISION, HdrType.HDR10 -> "pq"
          HdrType.HLG -> "hlg"
          else -> null
        }
      else -> null
    }

  fun getPropertyNode(property: String): PlaybackNode? {
    val state = snapshot
    return when (property) {
      "track-list" ->
        PlaybackNode.from(
          state.videoStreams.map { videoTrack(it.index, state) } +
            state.audioStreams.map { audioTrack(it.index, state) } +
            state.subtitles.map { subtitleTrack(it.index, state) },
        )
      "current-tracks/video" -> state.currentVideoStream?.let { videoTrack(it.index, state) }
      "current-tracks/audio" -> state.currentAudioStream?.let { audioTrack(it.index, state) }
      "chapter-list" -> PlaybackNode.from(state.chapters.map { mapOf("title" to it.title, "time" to it.startMs / 1000.0) })
      "video-params", "video-dec-params" ->
        PlaybackNode.fields(
          "w" to getPropertyInt("video-params/w"),
          "h" to getPropertyInt("video-params/h"),
          "aspect" to getPropertyDouble("video-params/aspect"),
          "gamma" to getPropertyString("video-params/gamma"),
          "pixelformat" to state.mediaInfo?.pixelFormat,
        )
      "audio-params", "audio-out-params" ->
        PlaybackNode.fields(
          "samplerate" to getPropertyInt("audio-params/samplerate"),
          "channel-count" to getPropertyInt("audio-params/channel-count"),
          "channels" to state.mediaInfo?.audioChannels,
        )
      else -> null
    }
  }

  private fun videoTrack(index: Int, state: PlayerState): PlaybackNode? =
    state.videoStreams.find { it.index == index }?.let {
      PlaybackNode.fields(
        "id" to index + 1, "type" to "video", "title" to it.name, "lang" to it.language,
        "codec" to it.codec, "demux-w" to it.width, "demux-h" to it.height,
        "selected" to (state.currentVideoStream?.index == index),
      )
    }

  private fun audioTrack(index: Int, state: PlayerState): PlaybackNode? =
    state.audioStreams.find { it.index == index }?.let {
      PlaybackNode.fields(
        "id" to index + 1, "type" to "audio", "title" to it.name, "lang" to it.language,
        "codec" to it.codec, "demux-channel-count" to it.channels, "demux-samplerate" to it.sampleRate,
        "default" to it.isDefault, "hearing-impaired" to it.isImpaired,
        "selected" to (state.currentAudioStream?.index == index),
      )
    }

  private fun subtitleTrack(index: Int, state: PlayerState): PlaybackNode? =
    state.subtitles.find { it.index == index }?.let {
      PlaybackNode.fields(
        "id" to index + 1, "type" to "sub", "title" to it.name, "lang" to it.language,
        "default" to it.isDefault, "forced" to it.isForced, "hearing-impaired" to it.isImpaired,
        "selected" to (state.subtitlesEnabled && state.currentSubtitle?.index == index),
      )
    }

  private fun currentChapter(): Int? =
    snapshot.chapters.indexOfLast { it.startMs <= snapshot.currentPositionMs() }.takeIf { it >= 0 }

  fun setPropertyBoolean(property: String, value: Boolean) {
    when (property) {
      "pause" -> if (snapshot.playerId >= 0) observeResult("pause", KodiLib.player.setPaused(value))
      "mute" -> KodiLib.application.setMuted(value).then(onError = { logFailure("mute") }) {
        muted = it
        publishProperties()
      }
      "sub-visibility" -> if (snapshot.playerId >= 0) observeResult("subtitle visibility", KodiLib.player.setSubtitlesEnabled(value))
      else -> unsupported(property)
    }
  }

  fun setPropertyDouble(property: String, value: Double) {
    if (!value.isFinite()) {
      Log.w(TAG, "Ignored a non-finite playback setting")
      return
    }
    when (property) {
      "time-pos" -> seek(value, absolute = true)
      "volume" -> KodiLib.application.setVolume(value.roundToInt()).then(onError = { logFailure("volume") }) {
        volume = it
        publishProperties()
      }
      "speed" -> observeResult("tempo", KodiLib.player.setTempo(value.coerceIn(0.76, 2.0)))
      "audio-delay" -> observeResult("audio delay", KodiLib.player.setAudioDelay(value))
      "sub-delay" -> observeResult("subtitle delay", KodiLib.player.setSubtitleDelay(value))
      "video-zoom" -> {
        val zoom = 2.0.pow(value).coerceIn(0.5, 2.0)
        KodiLib.player.setCustomViewMode(zoom, null, null, null).then(onError = { logFailure("zoom") }) {
          requestedZoom = value
          publishProperties()
        }
      }
      "video-pan-y" ->
        KodiLib.player.setCustomViewMode(null, null, value.coerceIn(-2.0, 2.0), null).then(onError = { logFailure("vertical shift") }) {
          requestedVerticalShift = value
          publishProperties()
        }
      "video-aspect-override" ->
        getPropertyDouble("video-params/aspect")?.let { aspect ->
          observeResult("aspect ratio", KodiLib.player.setCustomViewMode(null, (value / aspect).coerceIn(0.5, 2.0), null, null))
        }
      "brightness" -> observeResult("brightness", KodiLib.player.setVideoSettings { brightness = 50 + value / 2 })
      "contrast" -> observeResult("contrast", KodiLib.player.setVideoSettings { contrast = 50 + value / 2 })
      "gamma" -> observeResult("gamma", KodiLib.player.setVideoSettings { gamma = 20 + value / 2 })
      "chapter" -> snapshot.chapters.getOrNull(value.toInt())?.let { observeResult("chapter", KodiLib.player.seekToChapter(it.number)) }
      else -> unsupported(property)
    }
  }

  fun setPropertyFloat(property: String, value: Float) = setPropertyDouble(property, value.toDouble())

  fun setPropertyInt(property: String, value: Int) = setPropertyDouble(property, value.toDouble())

  fun setOptionString(property: String, value: String) = setPropertyString(property, value)

  fun setPropertyString(property: String, value: String) {
    val index = value.toIntOrNull()?.minus(1)?.takeIf { it >= 0 }
    when (property) {
      "aid" -> index?.let { observeResult("audio track", KodiLib.player.selectAudioStream(it)) }
      "vid" -> index?.let { observeResult("video track", KodiLib.player.selectVideoStream(it)) }
      "sid" ->
        if (index == null && value == "no") {
          setPropertyBoolean("sub-visibility", false)
        } else {
          index?.let { observeResult("subtitle track", KodiLib.player.selectSubtitle(it)) }
        }
      "hwdec" -> {
        val enabled = value != "no"
        KodiLib.settings.set(KodiSettingIds.VIDEO_USE_MEDIACODEC, enabled).then(onError = { logFailure("hardware decoding") }) { accepted ->
          if (accepted) {
            hardwareDecoding = enabled
            publishProperties()
          } else {
            logFailure("hardware decoding")
          }
        }
      }
      "video-aspect-override" ->
        if (value == "no") {
          observeResult("aspect ratio", KodiLib.player.setViewMode(ViewMode.NORMAL))
        } else {
          value.toDoubleOrNull()?.let { setPropertyDouble(property, it) }
        }
      else -> unsupported(property)
    }
  }

  /** The app owns the queue. Calls here are limited to operations on its current Kodi item. */
  fun command(vararg args: String) {
    when (val operation = args.firstOrNull()) {
      "stop" -> stop()
      "seek" -> {
        val seconds = args.getOrNull(1)?.toDoubleOrNull()
        if (seconds == null || !seconds.isFinite()) {
          Log.w(TAG, "Ignored invalid seek position")
          return
        }
        val mode = args.getOrNull(2).orEmpty()
        when {
          mode.startsWith("absolute-percent") -> observeResult("seek", KodiLib.player.seekToPercentage(seconds))
          else -> seek(seconds, mode.startsWith("absolute"))
        }
      }
      "sub-add" -> args.getOrNull(1)?.let { observeResult("add subtitle", KodiLib.player.addSubtitle(it)) }
      "no-osd" -> command(*args.drop(1).toTypedArray())
      null -> Log.w(TAG, "Ignored an empty playback command")
      else -> unsupported(operation)
    }
  }

  fun commandNode(vararg args: String): PlaybackNode? {
    unsupported(args.firstOrNull() ?: "empty command")
    return null
  }

  private fun seek(seconds: Double, absolute: Boolean) {
    if (!snapshot.canSeek) return
    val request = requestSequence.incrementAndGet()
    val media = activeRequest
    seekingRequest = request
    publishProperties()
    val position = if (absolute) seconds * 1000 else snapshot.currentPositionMs() + seconds * 1000
    KodiLib.player.seekTo(position.roundToLong().coerceAtLeast(0L)).then(
      onError = {
        logFailure("seek")
        completeSeek(media, request)
      },
      onResult = { completeSeek(media, request) },
    )
  }

  private fun completeSeek(media: Long, request: Long) {
    if (media == activeRequest && seekingRequest == request) {
      seekingRequest = 0L
      publishProperties()
      emit(Event.READY)
    }
  }

  private fun stop() {
    val request = activeRequest
    if (request == 0L) {
      emit(Event.ENDED, PlaybackNode.fields("reason" to "stop"))
    } else {
      KodiLib.player.stop().then(
        onError = {
          logFailure("stop")
          finishRequest(request, "stop")
        },
        onResult = { finishRequest(request, "stop") },
      )
    }
  }

  private fun observeResult(operation: String, call: KodiCall<*>) {
    call.then(onError = { logFailure(operation) }) {}
  }

  private fun logFailure(operation: String) = Log.w(TAG, "Kodi could not complete $operation")

  internal fun unsupported(operation: String) {
    if (unsupportedOperations.add(operation)) Log.d(TAG, "Playback option not available in KodiRx: $operation")
  }
}
