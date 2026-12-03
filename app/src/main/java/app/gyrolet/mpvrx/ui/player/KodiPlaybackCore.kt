// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import app.gyrolet.kodilib.EngineState
import app.gyrolet.kodilib.KodiCall
import app.gyrolet.kodilib.KodiConfig
import app.gyrolet.kodilib.KodiException
import app.gyrolet.kodilib.KodiLib
import app.gyrolet.kodilib.player.HdrType
import app.gyrolet.kodilib.player.MediaItem
import app.gyrolet.kodilib.player.PlaybackStatus
import app.gyrolet.kodilib.player.PlayerProperties
import app.gyrolet.kodilib.player.PlayerState
import app.gyrolet.kodilib.player.ViewMode
import app.gyrolet.kodilib.settings.KodiSettingIds
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Translates Kodi's player snapshots into the properties consumed by the existing controls.
 * The sources of truth are Kodi's state and the app's queue, not the presentation model.
 */
object KodiPlaybackCore {
  internal val speedRange = 0.76f..2f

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
  private const val STOP_TIMEOUT_MS = 2_000L
  private const val SEEK_CONFIRM_TIMEOUT_MS = 3_000L
  private const val END_TOLERANCE_MS = 500L
  /** How long a pause change is reported before Kodi shows it; Kodi's state is reported after. */
  private const val PAUSE_CONFIRM_TIMEOUT_MS = 5_000L
  /** How long Kodi gets to list an added subtitle, as KodiLib's self-test allows. */
  private const val SUBTITLE_ADD_TIMEOUT_MS = 5_000L
  private const val SUBTITLE_POLL_MS = 100L
  private const val SUBTITLE_SHOW_TIMEOUT_MS = 1_000L
  private const val CHOICE_EPSILON = 0.001
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val transportLock = Any()
  private val observers = CopyOnWriteArraySet<EventObserver>()
  private val properties = ConcurrentHashMap.newKeySet<ObservedProperty>()
  private val lastValues = ConcurrentHashMap<ObservedProperty, Any>()
  private data class ObservedProperty(val name: String, val format: Int)
  private val unsupportedOperations = ConcurrentHashMap.newKeySet<String>()
  private val requestSequence = AtomicLong()
  private var stateJob: Job? = null
  private var engineJob: Job? = null
  private var stopJob: Job? = null
  private var engineContext: Context? = null
  private var openStartedAtMs = 0L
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
  @Volatile private var seekInFlight = false
  /** Where the latest seek lands; shown as the position until Kodi reports one taken after it. */
  @Volatile private var pendingSeekTargetMs: Long? = null
  @Volatile private var pendingSeekSetAt = 0L
  @Volatile private var queuedSeekTargetMs: Long? = null
  @Volatile private var seekSettledAt = 0L
  private data class OpenedMedia(val uri: String, val headers: Map<String, String>)
  @Volatile private var openedMedia: OpenedMedia? = null
  /** The request whose media played to its end; it stays loaded, like mpv's keep-open. */
  @Volatile private var endedRequest = 0L
  @Volatile private var reopenTargetMs: Long? = null
  @Volatile private var reopenPosted = false
  @Volatile private var reopenAwaitingReady = false
  @Volatile private var reopenPaused = true
  @Volatile private var reopenOpenedPaused = true
  /**
   * The pause state last asked of Kodi, reported until Kodi has applied it and its player shows it.
   * mpv reported a pause change at once, and the app toggles pause from the reported state.
   */
  @Volatile private var requestedPause: Boolean? = null
  @Volatile private var pauseRequests = 0L
  @Volatile private var pauseRequestApplied = 0L
  @Volatile private var pauseRequestedAt = 0L
  /** When Kodi replied to the latest pause change; only player states taken after it confirm it. */
  @Volatile private var pauseAppliedAt = 0L
  /** Kodi shows each subtitle it adds, after the commands sent before; adds run one at a time. */
  private val subtitleAdds = Mutex()
  /** External subtitles added to the current media, in order; guarded by [transportLock]. */
  private val addedSubtitles = ArrayList<String>()
  /** The subtitle the app chose last: a stream index, -1 for none, or null before it chose. */
  @Volatile private var chosenSubtitle: Int? = null
  /** Counts the app's subtitle choices, so a restore can tell that the app chose meanwhile. */
  @Volatile private var subtitleChoices = 0
  /** A subtitle added to be shown while the media was kept at its end. */
  @Volatile private var heldSubtitleToShow: String? = null
  /** Reopened media is waiting for its external subtitles; adds wait for them, in order. */
  @Volatile private var restoringSubtitles = false
  /** Counts Kodi opens, reopens included: a subtitle command goes only to the player it was for. */
  @Volatile private var playerOpens = 0L
  @Volatile private var streamCacheMegabytes: Int? = null
  @Volatile private var customPixelRatio: Double? = null
  @Volatile private var pictureBrightness: Double? = null
  @Volatile private var pictureContrast: Double? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  @Volatile private var requestedZoom = 0.0
  @Volatile private var requestedVerticalShift = 0.0
  @Volatile private var panscanCrop = false
  private val kodiSettingsLock = Any()
  private val appliedKodiSettings = HashMap<String, Any>()
  @Volatile private var subtitleStyle = KodiSubtitleStyle()
  @Volatile private var pitchCorrection: Boolean? = null
  @Volatile private var volumeMax = 100
  @Volatile private var requestedVolume: Double? = null
  @Volatile private var appliedVolumeGain = 0.0

  fun create(context: Context, useHardwareDecoding: Boolean) = synchronized(transportLock) {
    hardwareDecoding = useHardwareDecoding
    val app = context.applicationContext
    engineContext = app
    createEngine(app)
    scope.launch(Dispatchers.IO) { KodiSubtitleFonts.sync(app) }
    if (stateJob?.isActive != true) {
      stateJob = scope.launch { KodiLib.player.state.collect { refreshPlayerState() } }
    }
    if (engineJob?.isActive != true) {
      engineJob =
        scope.launch {
          KodiLib.state.collect { state ->
            when (state) {
              EngineState.Ready -> {
                // A new engine process may start from KodiLib's settings; restore the app's.
                reapplyKodiSettings()
                KodiLib.application.properties().then(onError = { Log.w(TAG, "Kodi audio status is unavailable", it) }) {
                  muted = it.muted
                  volume = it.volume
                  publishProperties()
                  // Earlier KodiRx builds muted Kodi while closing the player. There is no
                  // in-app Kodi mute control; the Android media volume remains untouched.
                  if (it.muted) setPropertyBoolean("mute", false)
                }
              }
              is EngineState.Failed -> {
                synchronized(transportLock) {
                  if (activeRequest != 0L) finishRequest(activeRequest, "error", state.message)
                }
              }
              EngineState.Starting, EngineState.Stopped -> Unit
            }
          }
        }
    }
  }

  private fun createEngine(context: Context) {
    val config = KodiConfig.builder().setting(KodiSettingIds.VIDEO_USE_MEDIACODEC, hardwareDecoding).build()
    KodiLib.create(context, config)
  }

  fun destroy() = synchronized(transportLock) {
    stateJob?.cancel()
    engineJob?.cancel()
    stopJob?.cancel()
    stateJob = null
    engineJob = null
    stopJob = null
    engineContext = null
    activeRequest = 0L
    acceptedRequest = 0L
    loadedRequest = 0L
    resetRequestState()
    openedMedia = null
    sourceUri = null
    snapshot = PlayerState.IDLE
    surfaceAttached = false
    surfaceSize = 0 to 0
    resetPerFileState()
    requestedVolume = null
    synchronized(kodiSettingsLock) { appliedKodiSettings.clear() }
    lastValues.clear()
    properties.clear()
    muted = null
    volume = null
    KodiLib.destroy()
  }

  /** Seek and end-of-media state that belongs to one request. */
  private fun resetRequestState() {
    seekInFlight = false
    pendingSeekTargetMs = null
    queuedSeekTargetMs = null
    seekSettledAt = 0L
    endedRequest = 0L
    reopenTargetMs = null
    reopenAwaitingReady = false
    reopenPaused = true
    requestedPause = null
    addedSubtitles.clear()
    chosenSubtitle = null
    heldSubtitleToShow = null
    restoringSubtitles = false
  }

  /** Kodi starts each file with its default view, picture and audio amplification. */
  private fun resetPerFileState() {
    requestedZoom = 0.0
    requestedVerticalShift = 0.0
    panscanCrop = false
    customPixelRatio = null
    pictureBrightness = null
    pictureContrast = null
    appliedVolumeGain = 0.0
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
  ) = synchronized(transportLock) {
    require(uri.isNotBlank()) { "No media source" }
    stopJob?.cancel()
    val request = requestSequence.incrementAndGet()
    activeRequest = request
    playerOpens++
    acceptedRequest = 0L
    resetRequestState()
    openStartedAtMs = SystemClock.elapsedRealtime()
    snapshot = PlayerState.IDLE
    sourceUri = uri
    openedMedia = OpenedMedia(uri, headers)
    resetPerFileState()
    Log.d(TAG, "Opening Kodi media: paused=$startPaused, surface=$surfaceAttached")
    emit(Event.OPENING)
    publishProperties()
    val media = MediaItem.Builder(uri).headers(headers).startPaused(startPaused)
    startPositionSeconds?.let { media.startPosition((it * 1000).roundToLong()) }
    KodiLib.player.open(media.build()).then(
      onError = {
        synchronized(transportLock) {
          if (activeRequest == request) {
            acceptedRequest = request
            if (stopJob?.isActive != true) {
              val error = "Kodi could not open this media"
              // A rejected replacement leaves the old file playing until we explicitly stop it.
              if (KodiLib.player.currentState.isActive) requestStop(request, error) else finishRequest(request, "error", error)
            }
          }
        }
      },
      onResult = {
        synchronized(transportLock) {
          if (activeRequest == request) {
            acceptedRequest = request
            refreshPlayerState()
          }
        }
      },
    )
    Unit
  }

  private fun refreshPlayerState(): Unit = synchronized(transportLock) {
    val request = activeRequest
    if (request == 0L || acceptedRequest != request || stopJob?.isActive == true) return
    // Kodi has no player for media kept at its end; it shows as it ended until it reopens.
    if (endedRequest == request) return
    val value = KodiLib.player.currentState
    if (value.status != snapshot.status) {
      Log.d(TAG, "Kodi ${value.status} after ${SystemClock.elapsedRealtime() - openStartedAtMs} ms")
    }
    val usable =
      value.status.hasLoadedKodiMedia(
        hasStream = value.currentVideoStream != null || value.currentAudioStream != null,
        hasItem = value.item != null,
      )
    if (reopenAwaitingReady) {
      when {
        usable -> finishReopen(request, value)
        value.status == PlaybackStatus.ENDED -> endReopenedMedia(request)
        value.status == PlaybackStatus.ERROR -> {
          snapshot = value
          finishRequest(request, "error", value.error)
        }
        value.status == PlaybackStatus.IDLE -> {
          snapshot = value
          finishRequest(request, "stop")
        }
        // Kodi's opening state has no streams or duration yet; keep the ended media until it plays.
        else -> Unit
      }
      return
    }
    snapshot = value
    confirmPause()
    if (pendingSeekTargetMs != null && !seekInFlight && queuedSeekTargetMs == null && value.positionTimestamp >= seekSettledAt) {
      // Kodi has reported a position taken after the seek finished.
      pendingSeekTargetMs = null
    }
    if (loadedRequest != request && usable) {
      loadedRequest = request
      Log.d(TAG, "Kodi loaded: audio=${value.audioStreams.size}, video=${value.videoStreams.size}, muted=$muted")
      applyVolumeGain()
      emit(Event.LOADED)
      emit(Event.READY)
    }
    if (usable) applyQueuedSeek(request, value)
    when (value.status) {
      PlaybackStatus.ENDED ->
        if (loadedRequest == request) {
          // Kodi closes its player at the end; keep this media current, as mpv's keep-open does,
          // so the app can advance, repeat, or seek back into it.
          endedRequest = request
          seekInFlight = false
          queuedSeekTargetMs = null
          pendingSeekTargetMs = null
          reopenPaused = true
          requestedPause = null
        } else {
          finishRequest(request, "eof")
        }
      PlaybackStatus.ERROR -> finishRequest(request, "error", value.error)
      PlaybackStatus.IDLE -> if (loadedRequest == request) finishRequest(request, "stop")
      PlaybackStatus.OPENING, PlaybackStatus.BUFFERING, PlaybackStatus.PAUSED, PlaybackStatus.PLAYING -> Unit
    }
    publishProperties()
  }

  /** Reopened media plays again: restore what the app had chosen for it when it ended. */
  private fun finishReopen(request: Long, value: PlayerState) {
    val ended = snapshot
    snapshot = value
    reopenAwaitingReady = false
    // Show the seek target until Kodi reports a position taken from now on.
    seekSettledAt = SystemClock.elapsedRealtime()
    pendingSeekSetAt = seekSettledAt
    if (reopenPaused != reopenOpenedPaused) sendPause(reopenPaused)
    reapplyPerFileSettings()
    // Keep what the ended media showed, including choices made while it was ended.
    chosenSubtitle = ended.shownSubtitle()
    restoringSubtitles = true
    restoreChoices(request, ended, value)
    applyQueuedSeek(request, value)
    publishProperties()
    emit(Event.READY)
  }

  /** Sends a seek that waited for the media to play, or drops it if the media can't seek. */
  private fun applyQueuedSeek(request: Long, value: PlayerState) {
    val target = queuedSeekTargetMs ?: return
    when {
      !value.canSeek -> {
        queuedSeekTargetMs = null
        pendingSeekTargetMs = null
      }
      !seekInFlight -> sendSeek(request, target)
    }
  }

  /** Reopened at its very end, the media ended again before it played. */
  private fun endReopenedMedia(request: Long) {
    reopenAwaitingReady = false
    endedRequest = request
    seekInFlight = false
    queuedSeekTargetMs = null
    pendingSeekTargetMs = null
    reopenPaused = true
    requestedPause = null
    publishProperties()
    // Completes the seek the app sent from the end.
    emit(Event.READY)
  }

  private fun finishRequest(request: Long, reason: String, error: String? = null) {
    if (activeRequest != request) return
    activeRequest = 0L
    acceptedRequest = 0L
    resetRequestState()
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
      "pause" -> if (reopenPending()) reopenPaused else pendingPause() ?: (!snapshot.isActive || snapshot.isPaused)
      "mute" -> muted
      "seekable" -> snapshot.canSeek
      "paused-for-cache" -> snapshot.status == PlaybackStatus.BUFFERING
      "seeking" -> seekInFlight || queuedSeekTargetMs != null || pendingSeekPositionMs() != null
      "eof-reached" -> snapshot.status == PlaybackStatus.ENDED && reopenTargetMs == null && !reopenAwaitingReady
      "vo-configured" -> surfaceAttached && snapshot.currentVideoStream != null
      "demuxer-via-network" -> sourceUri?.startsWith("http", ignoreCase = true) == true
      "sub-visibility" -> snapshot.subtitlesEnabled
      "media-live" -> snapshot.isLive
      "sub-bold" -> subtitleStyle.bold
      "sub-italic" -> subtitleStyle.italic
      "audio-pitch-correction" -> pitchCorrection
      else -> indexedTrackField(property)?.asBoolean()
    }

  fun getPropertyInt(property: String): Int? =
    when (property) {
      "volume-max" -> volumeMax
      "sub-font-size" -> subtitleStyle.fontSize
      "sub-pos" -> subtitleStyle.position
      "sub-border-size", "sub-outline-size" -> subtitleStyle.borderSize.roundToInt()
      "sub-shadow-offset" -> subtitleStyle.shadowOffset.roundToInt()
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
      else -> indexedTrackField(property)?.asInt()?.toInt() ?: getPropertyDouble(property)?.toInt()
    }

  fun getPropertyDouble(property: String): Double? =
    when (property) {
      "time-pos", "playback-time" -> positionMs() / 1000.0
      "duration" -> snapshot.durationMs.takeIf { it > 0 }?.div(1000.0)
      "time-remaining", "playtime-remaining" -> (snapshot.durationMs - positionMs()).coerceAtLeast(0L) / 1000.0
      "percent-pos" -> snapshot.durationMs.takeIf { it > 0 }?.let { 100.0 * positionMs() / it }
      "cache-buffering-state" -> snapshot.cachePercentage
      "speed" -> snapshot.tempo
      "audio-delay" -> snapshot.audioDelay
      "sub-delay" -> snapshot.subtitleDelay
      "volume" -> requestedVolume ?: volume?.toDouble()
      "sub-scale" -> subtitleStyle.scale
      "sub-font-size" -> subtitleStyle.fontSize.toDouble()
      "sub-pos" -> subtitleStyle.position.toDouble()
      "sub-border-size", "sub-outline-size" -> subtitleStyle.borderSize
      "sub-shadow-offset" -> subtitleStyle.shadowOffset
      "estimated-vf-fps", "container-fps" -> snapshot.mediaInfo?.frameRate?.takeIf { it > 0 }
      "video-params/aspect", "video-out-params/aspect" ->
        snapshot.mediaInfo?.aspectRatio?.takeIf { it > 0 }
          ?: snapshot.currentVideoStream?.let { if (it.height > 0) it.width.toDouble() / it.height else null }
      "video-zoom" -> requestedZoom
      "video-pan-y" -> requestedVerticalShift
      else -> indexedTrackField(property)?.asDouble()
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
      "sub-font" -> subtitleStyle.font
      "sub-color" -> subtitleStyle.textColor
      "sub-border-color" -> subtitleStyle.borderColor
      "sub-back-color" -> subtitleStyle.backColor
      "sub-shadow-color" -> subtitleStyle.shadowColor
      "sub-border-style" -> subtitleStyle.borderStyle
      "sub-ass-override" -> if (subtitleStyle.forceAssOverride) "force" else "scale"
      "sub-shadow-offset" -> subtitleStyle.shadowOffset.toString()
      // Kodi has no horizontal justification; subtitles keep their own alignment.
      "sub-justify" -> "auto"
      "audio-pitch-correction" -> pitchCorrection?.let { if (it) "yes" else "no" }
      else ->
        indexedTrackField(property)?.let { field ->
          field.asString() ?: field.asBoolean()?.let { if (it) "yes" else "no" } ?: field.asInt()?.toString()
        }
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
      else -> indexedTrackField(property)
    }
  }

  private fun indexedTrackField(property: String): PlaybackNode? {
    if (!property.startsWith("track-list/")) return null
    val indexAndField = property.removePrefix("track-list/")
    var index = indexAndField.substringBefore('/').toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val field = indexAndField.substringAfter('/', "")
    val state = snapshot
    val track =
      if (index < state.videoStreams.size) {
        videoTrack(state.videoStreams[index].index, state)
      } else {
        index -= state.videoStreams.size
        if (index < state.audioStreams.size) {
          audioTrack(state.audioStreams[index].index, state)
        } else {
          state.subtitles.getOrNull(index - state.audioStreams.size)?.let { subtitleTrack(it.index, state) }
        }
      }
    return track?.get(field)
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
      "pause" -> setPaused(value)
      "mute" -> KodiLib.application.setMuted(value).then(onError = { logFailure("mute") }) {
        muted = it
        publishProperties()
      }
      "sub-visibility" -> {
        chosenSubtitle = if (value) snapshot.currentSubtitle?.index else -1
        subtitleChoices++
        heldSubtitleToShow = null
        if (!holdChoice { it.copy(subtitlesEnabled = value) } && snapshot.isActive) {
          observeResult("subtitle visibility", KodiLib.player.setSubtitlesEnabled(value))
        }
      }
      "sub-bold" -> updateSubtitleStyle { it.copy(bold = value) }
      "sub-italic" -> updateSubtitleStyle { it.copy(italic = value) }
      "audio-pitch-correction" -> {
        pitchCorrection = value
        applyKodiSettings(pitchSettings())
        publishProperties()
      }
      else -> unsupported(property)
    }
  }

  fun setPropertyDouble(property: String, value: Double) {
    if (!value.isFinite()) {
      Log.w(TAG, "Ignored a non-finite playback setting")
      return
    }
    when (property) {
      "time-pos" -> seek(value, SeekKind.ABSOLUTE)
      "volume" -> setVolume(value)
      "panscan" -> setPanscan(value)
      "speed" -> {
        val tempo = value.coerceIn(speedRange.start.toDouble(), speedRange.endInclusive.toDouble())
        if (!holdChoice { it.copy(tempo = tempo) }) observeResult("tempo", KodiLib.player.setTempo(tempo))
      }
      "audio-delay" -> if (!holdChoice { it.copy(audioDelay = value) }) observeResult("audio delay", KodiLib.player.setAudioDelay(value))
      "sub-delay" -> if (!holdChoice { it.copy(subtitleDelay = value) }) observeResult("subtitle delay", KodiLib.player.setSubtitleDelay(value))
      "video-zoom" -> {
        if (value == 0.0 && panscanCrop) {
          // Removing a manual zoom returns to the crop the aspect control selected.
          requestedZoom = 0.0
          observeResult("crop", KodiLib.player.setViewMode(ViewMode.ZOOM))
          publishProperties()
          return
        }
        if (value == requestedZoom) return
        val zoom = 2.0.pow(value).coerceIn(0.5, 2.0)
        KodiLib.player.setCustomViewMode(zoom, null, null, null).then(onError = { logFailure("zoom") }) {
          requestedZoom = value
          publishProperties()
        }
      }
      "video-pan-y" -> {
        if (value == requestedVerticalShift) return
        KodiLib.player.setCustomViewMode(null, null, value.coerceIn(-2.0, 2.0), null).then(onError = { logFailure("vertical shift") }) {
          requestedVerticalShift = value
          publishProperties()
        }
      }
      "video-aspect-override" -> {
        panscanCrop = false
        getPropertyDouble("video-params/aspect")?.let { aspect ->
          val ratio = (value / aspect).coerceIn(0.5, 2.0)
          customPixelRatio = ratio
          observeResult("aspect ratio", KodiLib.player.setCustomViewMode(null, ratio, null, null))
        }
      }
      "brightness" -> {
        pictureBrightness = 50 + value / 2
        observeResult("brightness", KodiLib.player.setVideoSettings { brightness = 50 + value / 2 })
      }
      "contrast" -> {
        pictureContrast = 50 + value / 2
        observeResult("contrast", KodiLib.player.setVideoSettings { contrast = 50 + value / 2 })
      }
      "chapter" -> snapshot.chapters.getOrNull(value.toInt())?.let { observeResult("chapter", KodiLib.player.seekToChapter(it.number)) }
      "sub-font-size" -> updateSubtitleStyle { it.copy(fontSize = value.roundToInt()) }
      "sub-scale" -> updateSubtitleStyle { it.copy(scale = value) }
      "sub-border-size", "sub-outline-size" -> updateSubtitleStyle { it.copy(borderSize = value) }
      "sub-shadow-offset" -> updateSubtitleStyle { it.copy(shadowOffset = value) }
      "sub-pos" -> updateSubtitleStyle { it.copy(position = value.roundToInt()) }
      else -> unsupported(property)
    }
  }

  fun setPropertyFloat(property: String, value: Float) = setPropertyDouble(property, value.toDouble())

  fun setPropertyInt(property: String, value: Int) {
    if (!applyTrackChange(property, value)) setPropertyDouble(property, value.toDouble())
  }

  fun setOptionString(property: String, value: String) = setPropertyString(property, value)

  fun setPropertyString(property: String, value: String) {
    val id = value.toIntOrNull()
    if ((value == "no" || id != null) && applyTrackChange(property, id)) return
    when (property) {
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
          panscanCrop = false
          customPixelRatio = null
          observeResult("aspect ratio", KodiLib.player.setViewMode(ViewMode.NORMAL))
        } else {
          value.toDoubleOrNull()?.let { setPropertyDouble(property, it) }
        }
      "sub-font" -> {
        updateSubtitleStyle { it.copy(font = value) }
        installSubtitleFonts()
      }
      "sub-color" -> updateSubtitleStyle { it.copy(textColor = value) }
      "sub-border-color" -> updateSubtitleStyle { it.copy(borderColor = value) }
      "sub-back-color" -> updateSubtitleStyle { it.copy(backColor = value) }
      "sub-shadow-color" -> updateSubtitleStyle { it.copy(shadowColor = value) }
      "sub-border-style" -> updateSubtitleStyle { it.copy(borderStyle = value) }
      "sub-ass-override" -> updateSubtitleStyle { it.copy(forceAssOverride = value == "force" || value == "strip") }
      "volume-max" -> value.toDoubleOrNull()?.let(::setVolumeMax)
      "demuxer-max-bytes" ->
        kodiCacheMegabytes(value)?.let {
          streamCacheMegabytes = it
          applyKodiSettings(cacheSettings())
        }
      "sub-bold", "sub-italic", "audio-pitch-correction" -> setPropertyBoolean(property, value == "yes")
      "volume", "panscan", "sub-font-size", "sub-scale", "sub-border-size", "sub-outline-size", "sub-shadow-offset", "sub-pos" ->
        value.toDoubleOrNull()?.let { setPropertyDouble(property, it) }
      else -> unsupported(property)
    }
  }

  private fun updateSubtitleStyle(update: (KodiSubtitleStyle) -> KodiSubtitleStyle) {
    val style = synchronized(kodiSettingsLock) { update(subtitleStyle).also { subtitleStyle = it } }
    applyKodiSettings(style.kodiSettings())
    publishProperties()
  }

  /** Kodi keeps pitch while changing tempo beyond this percentage, and resamples within it. */
  private fun pitchSettings(): Map<String, Any> =
    pitchCorrection?.let { mapOf(KodiSettingIds.AUDIO_ATEMPO_THRESHOLD to if (it) 2 else 100) }.orEmpty()

  private fun cacheSettings(): Map<String, Any> =
    streamCacheMegabytes?.let { mapOf(KodiSettingIds.CACHE_MEMORY_SIZE to it) }.orEmpty()

  private fun reapplyKodiSettings() {
    synchronized(kodiSettingsLock) { appliedKodiSettings.clear() }
    applyKodiSettings(subtitleStyle.kodiSettings() + pitchSettings() + cacheSettings())
  }

  /** Sends only settings whose value differs from what Kodi last accepted. */
  private fun applyKodiSettings(settings: Map<String, Any>) {
    val changed =
      synchronized(kodiSettingsLock) {
        settings.filter { (id, value) -> appliedKodiSettings[id] != value }.also(appliedKodiSettings::putAll)
      }
    changed.forEach { (id, value) ->
      KodiLib.settings.set(id, value).then(
        onError = {
          forgetKodiSetting(id, value)
          Log.w(TAG, "Kodi could not apply $id", it)
        },
      ) { accepted ->
        if (!accepted) {
          forgetKodiSetting(id, value)
          Log.w(TAG, "Kodi rejected $id")
        }
      }
    }
  }

  private fun forgetKodiSetting(id: String, value: Any) =
    synchronized(kodiSettingsLock) {
      if (appliedKodiSettings[id] == value) appliedKodiSettings.remove(id)
    }

  private fun installSubtitleFonts() {
    val context = engineContext ?: return
    scope.launch {
      val installed = withContext(Dispatchers.IO) { KodiSubtitleFonts.sync(context) }
      // Kodi loads fonts when it opens a subtitle; reopen the current one to use a new font.
      val current = snapshot.currentSubtitle?.takeIf { installed && snapshot.subtitlesEnabled } ?: return@launch
      observeResult("subtitle font", KodiLib.player.selectSubtitle(current.index))
    }
  }

  private fun setVolumeMax(value: Double) {
    volumeMax = value.roundToInt().coerceIn(100, 1000)
    requestedVolume?.takeIf { it > volumeMax }?.let { setVolume(it) }
    publishProperties()
  }

  private fun setVolume(value: Double) {
    val target = value.coerceIn(0.0, volumeMax.toDouble())
    requestedVolume = target
    KodiLib.application.setVolume(target.coerceAtMost(100.0).roundToInt()).then(onError = { logFailure("volume") }) {
      volume = it
      publishProperties()
    }
    applyVolumeGain()
    publishProperties()
  }

  /** Volume above 100 % uses Kodi's per-file volume amplification, in decibels. */
  private fun applyVolumeGain() {
    val target = requestedVolume ?: return
    val gain = if (target > 100.0) 20 * log10(target / 100.0) else 0.0
    if (gain == appliedVolumeGain || !snapshot.isActive) return
    appliedVolumeGain = gain
    KodiLib.player.setVideoSettings { volumeAmplification = gain }.then(onError = { logFailure("volume boost") }) {}
  }

  /** Crop fills the screen with Kodi's zoom view; Fit returns to the normal view. */
  private fun setPanscan(value: Double) {
    if (value >= 0.5) {
      panscanCrop = true
      observeResult("crop", KodiLib.player.setViewMode(ViewMode.ZOOM))
    } else if (panscanCrop) {
      panscanCrop = false
      observeResult("aspect ratio", KodiLib.player.setViewMode(ViewMode.NORMAL))
    }
  }

  internal fun applyTrackChange(property: String, id: Int?): Boolean {
    val change = kodiTrackChange(property, id) ?: return false
    val index = change.streamIndex
    if (change.type == KodiTrackType.SUBTITLE) {
      chosenSubtitle = index ?: -1
      subtitleChoices++
      heldSubtitleToShow = null
    }
    if (holdChoice { it.withTrack(change.type, index) }) return true
    when (change.type) {
      KodiTrackType.AUDIO -> index?.let { observeResult("audio track", KodiLib.player.selectAudioStream(it)) }
      KodiTrackType.VIDEO -> index?.let { observeResult("video track", KodiLib.player.selectVideoStream(it)) }
      KodiTrackType.SUBTITLE ->
        if (index != null) {
          observeResult("subtitle track", KodiLib.player.selectSubtitle(index))
        } else {
          setPropertyBoolean("sub-visibility", false)
        }
    }
    return true
  }

  /** Whether the current media is kept at its end or reopening, so Kodi has no player for it. */
  private fun heldAtEnd(): Boolean {
    val request = activeRequest
    return request != 0L && (endedRequest == request || reopenAwaitingReady)
  }

  /** Media kept at its end records a choice in its ended state; reopening applies it. */
  private fun holdChoice(update: (PlayerState) -> PlayerState): Boolean =
    synchronized(transportLock) {
      if (!heldAtEnd()) return false
      snapshot = update(snapshot)
      publishProperties()
      true
    }

  /**
   * Adds an external subtitle. Kodi shows each subtitle it adds, after the commands sent before it,
   * so once Kodi lists the new one the app's choice is shown again: the previous subtitle unless
   * [select], or whatever the app chose meanwhile. Completes when Kodi accepts the subtitle.
   */
  internal fun addSubtitle(uri: String, select: Boolean): Deferred<Boolean> {
    val request = activeRequest
    val accepted = CompletableDeferred<Boolean>()
    if (request == 0L) return accepted.apply { complete(false) }
    scope.launch {
      subtitleAdds.withLock {
        try {
          val opening =
            synchronized(transportLock) {
              if (activeRequest != request) return@withLock
              addedSubtitles += uri
              // Media kept at its end, or reopened and waiting for its subtitles, gets it with them.
              if (heldAtEnd() || restoringSubtitles) {
                if (select) heldSubtitleToShow = uri
                accepted.complete(true)
                return@withLock
              }
              playerOpens
            }
          // Until the app chooses a subtitle, the one Kodi shows now is the one to keep.
          if (chosenSubtitle == null) {
            chosenSubtitle = liveProperties()?.shownSubtitle() ?: KodiLib.player.currentState.shownSubtitle()
          }
          val choices = subtitleChoices
          val index = addSubtitleToKodi(request, opening, uri, onAccepted = accepted::complete) ?: return@withLock
          if (select && subtitleChoices == choices) {
            chosenSubtitle = index
            subtitleChoices++
            // Kodi shows it already; selecting it again refreshes a player state that missed it.
            if (KodiLib.player.currentState.subtitles.none { it.index == index }) showSubtitle(request, opening, index)
          } else {
            showSubtitle(request, opening, chosenSubtitle ?: -1)
          }
        } catch (e: Exception) {
          Log.w(TAG, "Could not add a subtitle", e)
        } finally {
          accepted.complete(false)
        }
      }
    }
    return accepted
  }

  /** Waits until Kodi lists the subtitles added so far, as mpv's synchronous sub-add did. */
  suspend fun awaitSubtitleAdds() = subtitleAdds.withLock {}

  /** Whether [request]'s media still plays in the player Kodi opened as [opening]. */
  private fun isCurrentPlayer(request: Long, opening: Long): Boolean =
    activeRequest == request && playerOpens == opening && !heldAtEnd()

  /**
   * Adds [uri] to the player opened as [opening] and waits until Kodi lists it. Returns its stream
   * index, or null when Kodi didn't add it or another file, or a reopen, replaced that player.
   */
  private suspend fun addSubtitleToKodi(
    request: Long,
    opening: Long,
    uri: String,
    onAccepted: (Boolean) -> Unit = {},
  ): Int? {
    val before = liveProperties()?.subtitles?.size ?: KodiLib.player.currentState.subtitles.size
    // Checked as it is sent: the call takes its place in Kodi's queue ahead of any later open.
    val call = synchronized(transportLock) { if (isCurrentPlayer(request, opening)) KodiLib.player.addSubtitle(uri) else null }
    if (call == null) {
      // The same media, kept at its end or reopened, gets it with its other subtitles.
      onAccepted(activeRequest == request)
      return null
    }
    try {
      call.await()
    } catch (e: KodiException) {
      Log.w(TAG, "Kodi could not add a subtitle", e)
      onAccepted(false)
      return null
    }
    onAccepted(true)
    // Kodi reads the file on its player thread, then lists the subtitle and shows it.
    val listed =
      withTimeoutOrNull(SUBTITLE_ADD_TIMEOUT_MS) {
        while (isCurrentPlayer(request, opening)) {
          val subtitles = liveProperties()?.subtitles
          if (subtitles != null && subtitles.size > before) return@withTimeoutOrNull subtitles
          delay(SUBTITLE_POLL_MS)
        }
        null
      }
    if (listed == null) Log.w(TAG, "Kodi did not list an added subtitle")
    return listed?.takeIf { isCurrentPlayer(request, opening) }?.lastOrNull()?.index
  }

  /** Kodi's player now; the player state follows only at its next full refresh. */
  private suspend fun liveProperties(): PlayerProperties? =
    try {
      KodiLib.player.properties().await()
    } catch (_: KodiException) {
      null
    }

  /** Shows subtitle stream [index], or no subtitle for -1, in the player opened as [opening]. */
  private suspend fun showSubtitle(request: Long, opening: Long, index: Int) {
    val call =
      synchronized(transportLock) {
        if (!isCurrentPlayer(request, opening)) return
        if (index < 0) KodiLib.player.setSubtitlesEnabled(false) else KodiLib.player.selectSubtitle(index)
      }
    try {
      call.await()
    } catch (_: KodiException) {
      logFailure("subtitle track")
      return
    }
    // Let the player state show the choice before the next subtitle command or a reader sees it.
    withTimeoutOrNull(SUBTITLE_SHOW_TIMEOUT_MS) { KodiLib.player.state.first { it.shownSubtitle() == index } }
  }

  /**
   * Kodi reopens media with its default streams, delays and tempo, and without the subtitles the
   * app added; restores those the media had when it [ended].
   */
  private fun restoreChoices(request: Long, ended: PlayerState, live: PlayerState) {
    ended.currentAudioStream?.index?.takeIf { it != live.currentAudioStream?.index }?.let {
      observeResult("audio track", KodiLib.player.selectAudioStream(it))
    }
    ended.currentVideoStream?.index?.takeIf { it != live.currentVideoStream?.index }?.let {
      observeResult("video track", KodiLib.player.selectVideoStream(it))
    }
    if (abs(ended.tempo - live.tempo) > CHOICE_EPSILON) observeResult("tempo", KodiLib.player.setTempo(ended.tempo))
    if (abs(ended.audioDelay - live.audioDelay) > CHOICE_EPSILON) {
      observeResult("audio delay", KodiLib.player.setAudioDelay(ended.audioDelay))
    }
    if (abs(ended.subtitleDelay - live.subtitleDelay) > CHOICE_EPSILON) {
      observeResult("subtitle delay", KodiLib.player.setSubtitleDelay(ended.subtitleDelay))
    }
    val liveSubtitle = live.shownSubtitle()
    scope.launch {
      subtitleAdds.withLock {
        try {
          var opening = 0L
          var choices = 0
          var showUri: String? = null
          val uris =
            synchronized(transportLock) {
              if (activeRequest != request || !restoringSubtitles) return@withLock
              restoringSubtitles = false
              opening = playerOpens
              choices = subtitleChoices
              showUri = heldSubtitleToShow
              heldSubtitleToShow = null
              addedSubtitles.toList()
            }
          var added: Int? = null
          for (uri in uris) {
            if (!isCurrentPlayer(request, opening)) {
              // Ended or reopened again: the next reopen restores the subtitles.
              if (heldSubtitleToShow == null) heldSubtitleToShow = showUri
              return@withLock
            }
            val index = addSubtitleToKodi(request, opening, uri) ?: continue
            if (uri == showUri) added = index
          }
          // A subtitle the app chose meanwhile wins over one added while the media was ended.
          if (added != null && subtitleChoices == choices) chosenSubtitle = added
          val show = chosenSubtitle ?: -1
          if (uris.isNotEmpty() || show != liveSubtitle) showSubtitle(request, opening, show)
        } catch (e: Exception) {
          Log.w(TAG, "Could not restore the subtitles of reopened media", e)
        }
      }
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
          mode.startsWith("absolute-percent") -> seek(seconds, SeekKind.PERCENT)
          mode.startsWith("absolute") -> seek(seconds, SeekKind.ABSOLUTE)
          else -> seek(seconds, SeekKind.RELATIVE)
        }
      }
      // mpv's `auto` flag adds a subtitle without selecting it; `select` and `cached` select it.
      "sub-add" -> args.getOrNull(1)?.let { addSubtitle(it, select = args.getOrNull(2) != "auto") }
      "no-osd" -> command(*args.drop(1).toTypedArray())
      null -> Log.w(TAG, "Ignored an empty playback command")
      else -> unsupported(operation)
    }
  }

  fun commandNode(vararg args: String): PlaybackNode? {
    unsupported(args.firstOrNull() ?: "empty command")
    return null
  }

  private enum class SeekKind { ABSOLUTE, RELATIVE, PERCENT }

  /** The displayed position: a requested seek target until Kodi reports where it landed. */
  private fun positionMs(): Long = pendingSeekPositionMs() ?: snapshot.currentPositionMs()

  private fun pendingSeekPositionMs(): Long? =
    pendingSeekTargetMs?.takeIf {
      seekInFlight || queuedSeekTargetMs != null || reopenAwaitingReady || reopenTargetMs != null ||
        SystemClock.elapsedRealtime() - pendingSeekSetAt < SEEK_CONFIRM_TIMEOUT_MS
    }

  /**
   * Seeks go to Kodi one at a time: while one runs, only the newest target waits, so scrubbing does
   * not queue stale positions. Relative seeks count from the last requested target.
   */
  private fun seek(value: Double, kind: SeekKind): Unit = synchronized(transportLock) {
    val request = activeRequest
    if (request == 0L) return
    val duration = snapshot.durationMs
    if (kind == SeekKind.PERCENT && duration <= 0L) {
      if (loadedRequest == request) observeResult("seek", KodiLib.player.seekToPercentage(value))
      return
    }
    val pending = pendingSeekPositionMs()
    if (kind == SeekKind.RELATIVE && pending == null && loadedRequest != request) {
      // Kodi has reported no position for this media yet to count from.
      Log.d(TAG, "Ignored a relative seek before the media loaded")
      return
    }
    val base = pending ?: if (endedRequest == request) duration else snapshot.currentPositionMs()
    val requested =
      when (kind) {
        SeekKind.ABSOLUTE -> (value * 1000).roundToLong()
        SeekKind.RELATIVE -> base + (value * 1000).roundToLong()
        SeekKind.PERCENT -> (duration * value.coerceIn(0.0, 100.0) / 100.0).roundToLong()
      }
    val target = requested.coerceAtLeast(0L).let { if (duration > 0L) it.coerceAtMost(duration) else it }
    if (endedRequest == request && reopenTargetMs == null && duration > 0L && target >= duration - END_TOLERANCE_MS) {
      // Already at the end: reopening there would only end the media again. READY completes the
      // app's seek from the end.
      emit(Event.READY)
      return
    }
    pendingSeekTargetMs = target
    pendingSeekSetAt = SystemClock.elapsedRealtime()
    when {
      endedRequest == request || reopenTargetMs != null -> reopenEnded(target)
      seekInFlight || acceptedRequest != request || !snapshot.isActive || reopenAwaitingReady -> queuedSeekTargetMs = target
      !snapshot.canSeek -> {
        pendingSeekTargetMs = null
        queuedSeekTargetMs = null
      }
      else -> sendSeek(request, target)
    }
    publishProperties()
  }

  private fun sendSeek(request: Long, target: Long) {
    queuedSeekTargetMs = null
    seekInFlight = true
    KodiLib.player.seekTo(target).then(
      onError = { onSeekDone(request, failed = true) },
      onResult = { onSeekDone(request, failed = false) },
    )
  }

  private fun onSeekDone(request: Long, failed: Boolean): Unit = synchronized(transportLock) {
    seekInFlight = false
    if (failed) logFailure("seek")
    if (activeRequest != request) return
    seekSettledAt = SystemClock.elapsedRealtime()
    pendingSeekSetAt = seekSettledAt
    val next = queuedSeekTargetMs
    if (next != null && acceptedRequest == request && snapshot.isActive) {
      sendSeek(request, next)
      return
    }
    if (failed && next == null) pendingSeekTargetMs = null
    publishProperties()
    emit(Event.READY)
  }

  private fun setPaused(value: Boolean): Unit = synchronized(transportLock) {
    reopenPaused = value
    if (heldAtEnd()) {
      // Media kept at its end, or reopening, takes this when Kodi plays it again.
      publishProperties()
      return
    }
    if (snapshot.isActive) sendPause(value)
  }

  /** Asks Kodi to pause or play; the state is reported at once, as mpv reported it. */
  private fun sendPause(value: Boolean) {
    val sequence = ++pauseRequests
    val requestedAt = SystemClock.elapsedRealtime()
    requestedPause = value
    pauseRequestedAt = requestedAt
    KodiLib.player.setPaused(value).then(
      onError = { onPauseApplied(sequence, value, requestedAt, failed = true) },
      onResult = { onPauseApplied(sequence, value, requestedAt, failed = false) },
    )
    publishProperties()
  }

  private fun onPauseApplied(sequence: Long, value: Boolean, requestedAt: Long, failed: Boolean): Unit =
    synchronized(transportLock) {
      if (failed) {
        logFailure("pause")
      } else {
        Log.d(TAG, "Kodi applied pause=$value in ${SystemClock.elapsedRealtime() - requestedAt} ms")
      }
      if (sequence != pauseRequests) return
      pauseRequestApplied = sequence
      pauseAppliedAt = SystemClock.elapsedRealtime()
      // Kodi kept its state when it refused the change.
      if (failed) requestedPause = null else confirmPause()
      publishProperties()
    }

  /** Kodi has applied the latest pause change and its player shows it: report Kodi's state again. */
  private fun confirmPause() {
    val requested = requestedPause ?: return
    // A state taken before Kodi's reply can show an earlier, superseded change.
    if (pauseRequestApplied == pauseRequests &&
      snapshot.positionTimestamp >= pauseAppliedAt &&
      snapshot.isActive &&
      snapshot.isPaused == requested
    ) {
      requestedPause = null
    }
  }

  private fun pendingPause(): Boolean? =
    requestedPause?.takeIf {
      snapshot.isActive && SystemClock.elapsedRealtime() - pauseRequestedAt < PAUSE_CONFIRM_TIMEOUT_MS
    }

  /** The app asked for media kept at its end to play again; Kodi is reopening it. */
  private fun reopenPending(): Boolean = activeRequest != 0L && (reopenTargetMs != null || reopenAwaitingReady)

  /** Reopens media that played to its end at [positionMs]; Kodi has no player to seek in. */
  private fun reopenEnded(positionMs: Long) {
    reopenTargetMs = positionMs
    if (reopenPosted) return
    reopenPosted = true
    // Deferred so that a pause change sent with this seek decides how playback resumes.
    mainHandler.post(::startReopen)
  }

  private fun startReopen(): Unit = synchronized(transportLock) {
    reopenPosted = false
    val request = activeRequest
    val target = reopenTargetMs ?: return
    val media = openedMedia
    reopenTargetMs = null
    if (request == 0L || endedRequest != request || media == null) return
    endedRequest = 0L
    acceptedRequest = 0L
    reopenAwaitingReady = true
    playerOpens++
    appliedVolumeGain = 0.0
    val paused = reopenPaused
    reopenOpenedPaused = paused
    Log.d(TAG, "Reopening ended media at $target ms, paused=$paused")
    val item = MediaItem.Builder(media.uri).headers(media.headers).startPaused(paused).startPosition(target).build()
    KodiLib.player.open(item).then(
      onError = {
        synchronized(transportLock) {
          if (activeRequest == request && acceptedRequest != request) {
            acceptedRequest = request
            finishRequest(request, "error", "Kodi could not reopen this media")
          }
        }
      },
      onResult = {
        synchronized(transportLock) {
          if (activeRequest == request) {
            acceptedRequest = request
            refreshPlayerState()
          }
        }
      },
    )
  }

  /** Restores the view, picture and amplification the app set before media was reopened. */
  private fun reapplyPerFileSettings() {
    val ratio = customPixelRatio
    when {
      requestedZoom != 0.0 || requestedVerticalShift != 0.0 || ratio != null ->
        observeResult(
          "view",
          KodiLib.player.setCustomViewMode(
            2.0.pow(requestedZoom).coerceIn(0.5, 2.0),
            ratio,
            requestedVerticalShift.coerceIn(-2.0, 2.0),
            null,
          ),
        )
      panscanCrop -> observeResult("crop", KodiLib.player.setViewMode(ViewMode.ZOOM))
    }
    val brightness = pictureBrightness
    val contrast = pictureContrast
    if (brightness != null || contrast != null) {
      observeResult(
        "picture",
        KodiLib.player.setVideoSettings {
          this.brightness = brightness
          this.contrast = contrast
        },
      )
    }
    applyVolumeGain()
  }

  private fun stop() = synchronized(transportLock) {
    val request = activeRequest
    if (request == 0L) {
      emit(Event.ENDED, PlaybackNode.fields("reason" to "stop"))
    } else {
      requestStop(request)
    }
  }

  private fun requestStop(request: Long, openError: String? = null) {
    if (stopJob?.isActive == true) return
    val job =
      scope.launch(start = CoroutineStart.LAZY) {
        val stopped = withTimeoutOrNull(STOP_TIMEOUT_MS) { stopKodiPlayer(request) } == true
        synchronized(transportLock) {
          if (activeRequest != request) return@synchronized
          if (!stopped) {
            Log.w(TAG, "Could not confirm Kodi stopped; restarting its engine process")
            KodiLib.destroy()
            engineContext?.let(::createEngine)
          }
          snapshot = PlayerState.IDLE
          finishRequest(request, if (openError == null) "stop" else "error", openError)
        }
      }
    stopJob = job
    job.start()
  }

  private suspend fun stopKodiPlayer(request: Long): Boolean {
    while (true) {
      val call =
        synchronized(transportLock) {
          if (activeRequest != request) return false
          // Media kept at its end has no Kodi player left to stop.
          if (endedRequest == request) return true
          if (acceptedRequest == request && !KodiLib.player.currentState.isActive) return true
          KodiLib.player.stop()
        }
      try {
        call.await()
      } catch (_: KodiException) {
        // Kodi can reject Stop between accepting Open and creating a playable item.
        delay(75)
        continue
      }
      // Player.Stop acknowledging the request doesn't mean the decoder has stopped yet.
      KodiLib.player.state.first { !it.isActive }
      return true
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

internal fun PlaybackStatus.hasLoadedKodiMedia(hasStream: Boolean, hasItem: Boolean): Boolean =
  (this == PlaybackStatus.PLAYING || this == PlaybackStatus.PAUSED || this == PlaybackStatus.BUFFERING) &&
    (hasStream || hasItem)

/** The subtitle stream shown, or -1 when subtitles are hidden. */
internal fun PlayerState.shownSubtitle(): Int = currentSubtitle?.index?.takeIf { subtitlesEnabled } ?: -1

private fun PlayerProperties.shownSubtitle(): Int = currentSubtitle?.index?.takeIf { subtitlesEnabled } ?: -1

/** This state with the stream [index] of [type] chosen; a null subtitle index hides subtitles. */
internal fun PlayerState.withTrack(type: KodiTrackType, index: Int?): PlayerState =
  when (type) {
    KodiTrackType.AUDIO -> audioStreams.firstOrNull { it.index == index }?.let { copy(currentAudioStream = it) } ?: this
    KodiTrackType.VIDEO -> videoStreams.firstOrNull { it.index == index }?.let { copy(currentVideoStream = it) } ?: this
    KodiTrackType.SUBTITLE ->
      if (index == null) {
        copy(subtitlesEnabled = false)
      } else {
        subtitles.firstOrNull { it.index == index }?.let { copy(currentSubtitle = it, subtitlesEnabled = true) } ?: this
      }
  }

/** Kodi's read cache sizes in MiB (its `filecache.memorysize` choices). */
private val KODI_CACHE_MEGABYTES = listOf(16, 20, 24, 32, 48, 64, 96, 128, 192, 256, 384, 512, 768, 1024)

/** The largest Kodi read cache within an mpv byte size such as `64MiB`, or null if unreadable. */
internal fun kodiCacheMegabytes(size: String): Int? {
  val match = Regex("""(\d+(?:\.\d+)?)\s*([KMG]?)i?B?""", RegexOption.IGNORE_CASE).matchEntire(size.trim()) ?: return null
  val unit =
    when (match.groupValues[2].uppercase()) {
      "K" -> 1.0 / 1024
      "M" -> 1.0
      "G" -> 1024.0
      else -> 1.0 / (1024 * 1024)
    }
  val megabytes = match.groupValues[1].toDouble() * unit
  return KODI_CACHE_MEGABYTES.lastOrNull { it <= megabytes } ?: KODI_CACHE_MEGABYTES.first()
}
