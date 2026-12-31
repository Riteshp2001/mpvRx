/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.Surface
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.data.network.proxy.IcyCompatibilityProxy
import app.gyrolet.mpvrx.data.network.proxy.NetworkStreamingProxy
import app.gyrolet.mpvrx.data.network.proxy.XtreamStreamingProxy
import app.gyrolet.mpvrx.domain.network.NetworkPlaybackUri
import app.gyrolet.mpvrx.domain.network.XtreamPlaybackUri
import app.gyrolet.mpvrx.network.AndroidCookieJar
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.preferences.DolbyVisionFel
import app.gyrolet.mpvrx.preferences.MpvConfigControlledFeatures
import app.gyrolet.mpvrx.preferences.MpvConfigOverridePolicy
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.presentation.crash.AppLogging
import app.gyrolet.mpvrx.ui.components.AppToast
import app.gyrolet.mpvrx.ui.player.ytdlp.YtdlpCookies
import app.gyrolet.mpvrx.utils.logging.Log
import app.gyrolet.mpvrx.utils.media.CueSheet
import app.gyrolet.mpvrx.utils.media.HttpUtils
import app.gyrolet.mpvrx.utils.media.VideoCodecSupportInspector
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class PlaybackSessionState(
  val phase: PlaybackPhase = PlaybackPhase.UNINITIALIZED,
  val generation: Long = 0L,
  val activeGeneration: Long = 0L,
  val surfaceAttached: Boolean = false,
  val paused: Boolean = true,
  val currentItem: PlaybackItem? = null,
  val error: String? = null,
  val youtubeAuthenticationRequired: Boolean = false,
  /** Why the current network media is waiting for data, or null while it plays (or is local). */
  val bufferingReason: BufferingReason? = null,
  /** Elapsed realtime of the first native PLAYBACK_RESTART for this load, not subsequent seeks. */
  val playbackStartedAtMs: Long? = null,
) {
  val isBuffering: Boolean
    get() = bufferingReason != null
}

/** What a playing network stream is waiting for. File opening is reported by the player screen. */
enum class BufferingReason {
  /** mpv paused playback until enough media is cached. */
  CACHE,

  /** A seek is waiting for the stream to deliver data at the new position. */
  SEEKING,
}

data class PlaybackPositionRestoreOverride(
  val positionSeconds: Double?,
  val paused: Boolean,
)

/**
 * The one process-wide owner of libmpv playback state.
 *
 * Android screens and the playback service may observe or control this object, but none of them
 * owns the native core. This makes rotation, PiP, background playback, and notification re-entry
 * attachment changes instead of competing create/destroy cycles.
 */
@Suppress("TooManyFunctions")
object PlaybackSession : MPVLib.EventObserver {
  private const val TAG = "PlaybackSession"
  // A healthy property read answers in well under a millisecond; 500ms is already
  // generous headroom. Blocking the main thread longer than this per read queues up
  // input events behind repeated reads during a stall and ends in an input ANR.
  private const val MAIN_THREAD_READ_TIMEOUT_MS = 500L

  // After a timed-out read, fail main-thread reads fast for this long instead of
  // re-blocking on every poll (e.g. once-per-second stats reads) while the core is
  // still stalled behind the audio thread.
  private const val MAIN_THREAD_READ_STALL_COOLDOWN_MS = 2_000L

  // Video decode failures in one burst before forcing software decoding (#1138), as many as mpv's
  // own hwdec-software-fallback needs. A decoder that rejects every frame fails at the frame rate;
  // failures further apart than the burst gap are isolated (a seek, a Surface change) and must not
  // keep the rest of a long file on software decoding.
  private const val VIDEO_DECODE_FAILURES_BEFORE_SOFTWARE_FALLBACK = 3
  private const val VIDEO_DECODE_FAILURE_BURST_GAP_MS = 1_000L
  private const val CROSSFADE_OPTION = "audio-crossfade"
  private const val CROSSFADE_NEXT_OPTION = "audio-crossfade-next"

  // How long before its duration eof-reached may come at the real end of a file.
  private const val END_OF_FILE_SLACK_SECONDS = 2.0
  private var autoEqObserverStarted = false
  internal val videoBrightness = VideoBrightnessSession()

  // Whether mpv holds the end of the playing song back to crossfade it into the song that load()
  // starts next (--audio-crossfade-next), and the crossfade's length.
  @Volatile private var crossfadeIntoNextLoad = false
  @Volatile private var crossfadeSeconds = 0.0
  private var selectedAutoEqProfile: AutoEqProfile? = null
  private var appliedAutoEqFilter: String? = null
  private var failedAutoEqGeneration: Long? = null
  private val autoEqUnavailableState = MutableStateFlow(false)
  internal val autoEqUnavailable: StateFlow<Boolean> = autoEqUnavailableState.asStateFlow()
  private val nativeEvents = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
  private var nativeObserver: NativeEventObserver? = null

  private class NativeEventObserver :
    MPVLib.EventObserver,
    MPVLib.LogObserver {
    @Volatile private var fileGeneration: Long? = null

    private fun enqueue(
      eventId: Int? = null,
      coreEvent: Boolean = false,
      action: () -> Unit,
    ) {
      val expectedGeneration = fileGeneration
      nativeEvents.launch {
        nativeLock.withLock {
          val completingStop =
            eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE &&
              (_state.value.phase == PlaybackPhase.STOPPING || supersededStopGeneration != 0L)
          if (nativeObserver === this@NativeEventObserver &&
            (
              coreEvent ||
                expectedGeneration == null ||
                expectedGeneration == _state.value.generation ||
                completingStop ||
                eventId == MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN
            )
          ) {
            action()
          }
        }
      }
    }

    override fun eventProperty(property: String) = enqueue { PlaybackSession.eventProperty(property) }

    override fun eventProperty(
      property: String,
      value: Long,
    ) = enqueue { PlaybackSession.eventProperty(property, value) }

    override fun eventProperty(
      property: String,
      value: Boolean,
    ) = enqueue {
      PlaybackSession.eventProperty(property, value)
    }

    override fun eventProperty(
      property: String,
      value: String,
    ) = enqueue(coreEvent = property == SCRIPT_QUEUE_REQUEST_PROPERTY) {
      PlaybackSession.eventProperty(property, value)
    }

    override fun eventProperty(
      property: String,
      value: Double,
    ) = enqueue { PlaybackSession.eventProperty(property, value) }

    override fun eventProperty(
      property: String,
      value: MPVNode,
    ) = enqueue(coreEvent = property == STATISTICS_STATE_PROPERTY) { PlaybackSession.eventProperty(property, value) }

    override fun logMessage(
      prefix: String,
      level: Int,
      text: String,
    ) {
      AppLogging.recordMpvMessage(prefix, level, text)
      if (RendererPictureRecoveryPolicy.audioVideoDesyncWarning(prefix, text)) {
        val generation = fileGeneration ?: return
        val surfaceToken = surfaceAttachmentToken
        val warningAtMs = SystemClock.elapsedRealtime()
        enqueue { recoverResumedEmbedVp9PictureLocked(generation, surfaceToken, warningAtMs) }
        return
      }
      val embedTerminal = DecoderAvailability.embedTerminalFailure(prefix, text)
      val mediaCodecStartupFailed = DecoderAvailability.isMediaCodecStartupFailure(prefix, text)
      val missingSurface = DecoderAvailability.isMissingSurface(prefix, text)
      if (embedTerminal || mediaCodecStartupFailed || missingSurface) {
        val generation = fileGeneration ?: return
        val surfaceToken = surfaceAttachmentToken
        val vp9ProfileWarning = RendererPictureRecoveryPolicy.vp9MediaCodecProfileWarning(prefix, text)
        val warningAtMs = SystemClock.elapsedRealtime()
        enqueue {
          if (vp9ProfileWarning && desiredVideoOutput == MediaCodecEmbed.VO &&
            requestedStartPositionSeconds > 0.0 && surfaceToken == surfaceAttachmentToken &&
            _state.value.generation == generation &&
            _state.value.playbackStartedAtMs.let { it == null || warningAtMs - it in 0L..5_000L }
          ) {
            vp9EmbedResumeEvidence = RendererPictureRecoveryPolicy.EmbedResumeEvidence(
              generation, surfaceToken, pictureRecoveryRevision, warningAtMs,
            )
          }
          noteEmbedDecoderFailureLocked(generation, surfaceToken, mediaCodecStartupFailed, missingSurface, embedTerminal)
        }
        if (embedTerminal || missingSurface) return
      }
      if (isVideoDecodeFailureLog(prefix, text)) {
        // A decoder that fails per-frame while audio advances is a black screen with sound:
        // count each burst of failures per generation and fall back to software decoding once,
        // instead of dropping every video frame for the rest of the file (#1138).
        val generation = fileGeneration ?: return
        val failedAtMs = SystemClock.elapsedRealtime()
        enqueue {
          if (decodeFailureGeneration != generation ||
            failedAtMs - lastDecodeFailureAtMs > VIDEO_DECODE_FAILURE_BURST_GAP_MS
          ) {
            decodeFailureGeneration = generation
            decodeFailureCount = 0
          }
          lastDecodeFailureAtMs = failedAtMs
          decodeFailureCount++
          if (decodeFailureCount >= VIDEO_DECODE_FAILURES_BEFORE_SOFTWARE_FALLBACK &&
            decodeFailureRecoveredGeneration != generation
          ) {
            recoverFromRepeatedVideoDecodeFailureLocked(generation)
          }
        }
        return
      }
      if (prefix != "ytdl_hook" ||
        level > MPVLib.MpvLogLevel.MPV_LOG_LEVEL_ERROR ||
        !YtdlpCookies.isAuthenticationError(text)
      ) {
        return
      }
      val generation = fileGeneration ?: return
      enqueue {
        val current = _state.value
        if (current.generation == generation &&
          current.phase in setOf(PlaybackPhase.LOADING, PlaybackPhase.ERROR) &&
          current.currentItem?.let { item ->
            sequenceOf(item.originalUri, item.playableUri).any(YtdlpCookies::isYouTubeSource)
          } == true
        ) {
          updateState { it.copy(youtubeAuthenticationRequired = true) }
        }
      }
    }

    override fun event(
      eventId: Int,
      data: MPVNode,
    ) {
      if (eventId == MPVLib.MpvEvent.MPV_EVENT_START_FILE) fileGeneration = _state.value.generation
      enqueue(eventId) { PlaybackSession.event(eventId, data) }
      if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) fileGeneration = null
    }
  }

  private fun unregisterNativeObserver() {
    val observer = nativeObserver ?: return
    nativeObserver = null
    MPVLib.removeObserver(observer)
    MPVLib.removeLogObserver(observer)
  }

  private val BUFFERING_STATUS_PROPERTIES =
    setOf("pause", "paused-for-cache", "seeking", "demuxer-via-network", "eof-reached")

  /** The current seek's target is already cached; see [seekTargetIsCachedLocked]. */
  @Volatile private var seekWaitsOnlyForDecoder = false
  private const val PLAYBACK_TRANSITION_AUDIO_RESTORE_DELAY_MS = 180L
  private const val PLAYBACK_TRANSITION_START_HOLD_FAILSAFE_MS = 1500L
  private const val AMBIENT_SHADER_PREFIX = "ambient_"
  private const val AMBIENT_SHADER_SUFFIX = ".glsl"
  private const val SCRIPT_QUEUE_REQUEST_PROPERTY = "user-data/mpvrx/queue_request"
  private const val SCRIPT_QUEUE_RESPONSE_PROPERTY = "user-data/mpvrx/queue_response"
  private const val SCRIPT_QUEUE_LOCK_TIMEOUT_MS = 1500L
  private const val STATISTICS_REQUEST_PROPERTY = "user-data/mpvrx/statistics-request"
  private const val STATISTICS_STATE_PROPERTY = "user-data/mpvrx/statistics-state"
  private const val STATISTICS_ANDROID_PROPERTY = "user-data/mpvrx/statistics-android"
  private const val STATISTICS_LANGUAGE_PROPERTY = "user-data/mpvrx/statistics-language"

  @Volatile private var statisticsLocalizedContext: Context? = null
  private val statisticsErrorHandler =
    CoroutineExceptionHandler { _, error ->
      Log.e(TAG, "Statistics update failed", error)
    }
  private val statisticsCommands =
    CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1) + statisticsErrorHandler)
  private val statisticsDiagnostics = CoroutineScope(SupervisorJob() + Dispatchers.IO + statisticsErrorHandler)
  private var statisticsDiagnosticsJob: Job? = null
  private var sessionBatteryGeneration = 0L
  private var sessionBatteryBaseline: SessionBatteryReading? = null
  private var sessionBatteryBaselineJob: Job? = null
  internal val scrollableStatisticsPages = setOf(2, 4, 5, 7, 8, 9)
  private val statisticsStateLock = Any()
  private var statisticsRevision = 0L
  private var statisticsSelectionRequested = false
  private val visibleStatisticsPageState = MutableStateFlow(0)
  internal val visibleStatisticsPage: StateFlow<Int> = visibleStatisticsPageState.asStateFlow()
  private val TIMELINE_PROPERTIES =
    setOf(
      "time-pos",
      "duration",
      "playback-time",
      "playtime-remaining",
      "time-remaining",
      "percent-pos",
    )
  private val AUDIO_SUBTITLE_TRACK_PROPERTIES = setOf("aid", "sid", "secondary-sid")

  /**
   * Stronger libavformat probing only for local audio/video items whose library duration is
   * missing. This check never reads files or metadata and is therefore safe on the load path.
   * Network streams, archive entries, torrents and audiobooks keep their normal startup settings.
   */
  private fun shouldProbeMissingDuration(
    item: PlaybackItem,
    playableUri: String,
  ): Boolean {
    if ((item.durationSeconds ?: 0) > 0 || item.audiobook != null || item.torrentFileIndex != null) return false
    if (item.networkSource != null || item.declaredMediaKind() == DeclaredPlaybackMediaKind.UNKNOWN) return false
    if (app.gyrolet.mpvrx.domain.archive.ZipArchiveMedia
        .isPlaybackUri(item.originalUri)
    ) {
      return false
    }
    return playableUri.startsWith("/") ||
      playableUri.startsWith("file://", ignoreCase = true) ||
      playableUri.startsWith("content://", ignoreCase = true) ||
      playableUri.startsWith("fd://", ignoreCase = true)
  }

  /** URI schemes whose playback goes through a network protocol in libmpv. */
  private val STREAMING_OPTION_SCHEMES =
    setOf(
      "http",
      "https",
      "smb",
      "nfs",
      "ftp",
      "ftps",
      "sftp",
      "rtmp",
      "rtmps",
      "rtsp",
      "rtsps",
      "mms",
      "mmsh",
      "sctp",
      "gopher",
    )

  private enum class EndFileReason {
    EOF,
    STOP,
    QUIT,
    ERROR,
    REDIRECT,
    UNKNOWN,
  }

  private data class NetworkStreamRegistration(
    val proxy: NetworkStreamingProxy? = null,
    val xtreamProxy: XtreamStreamingProxy? = null,
    val icyProxy: IcyCompatibilityProxy? = null,
    val streamId: String,
    val archiveDescriptor: android.os.ParcelFileDescriptor? = null,
  )

  private data class ResolvedPlayable(
    val uri: String,
    val registration: NetworkStreamRegistration? = null,
  )

  /** The detach-time hwdec and vd-lavc-skipframe values, restored with the next renderer. */
  private data class DetachedDecoderOptions(
    val hwdec: String,
    val skipFrame: String,
  )

  private val PAUSED_SURFACE_POSITION_PROPERTIES =
    setOf("time-pos", "percent-pos", "chapter", "edition", "vid", "playlist-pos", "playlist-pos-1")
  private val PLAYBACK_POSITION_PROPERTIES = setOf("time-pos", "percent-pos", "chapter")
  private val PAUSED_SURFACE_POSITION_COMMANDS = setOf("seek", "revert-seek", "frame-step", "frame-back-step")
  private val PAUSED_SURFACE_PROPERTY_COMMANDS = setOf("set", "add", "multiply", "cycle", "cycle-values")

  /** The paused picture belongs to one loaded generation and video track. */
  private data class PausedSurfacePosition(
    val generation: Long,
    val trackId: Int,
    val seconds: Double,
  )

  /** A video selection belongs to one file, not to the Activity or its replacement Surface. */
  private data class SuspendedVideoTrack(
    val id: Int,
    val generation: Long,
  )

  private val nativeLock = ReentrantLock()

  // mpv_get_property waits for the core thread, which can sit behind a stuck AudioTrack binder
  // call for seconds. Main-thread reads go through one worker with a bounded wait instead of
  // freezing input until Android reports an ANR.
  private val mainThreadReadExecutor =
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "mpv-main-read").apply { isDaemon = true }
    }
  private val stalledMainThreadRead = AtomicReference<Future<*>?>(null)
  private val mainThreadReadStalledUntilMs = AtomicLong(0L)
  private val advancedPreferences by lazy {
    org.koin.java.KoinJavaComponent
      .get<AdvancedPreferences>(AdvancedPreferences::class.java)
  }
  private val audioPreferences by lazy {
    org.koin.java.KoinJavaComponent
      .get<AudioPreferences>(AudioPreferences::class.java)
  }
  private val decoderPreferences by lazy {
    org.koin.java.KoinJavaComponent
      .get<DecoderPreferences>(DecoderPreferences::class.java)
  }
  private val playerPreferences by lazy {
    org.koin.java.KoinJavaComponent
      .get<PlayerPreferences>(PlayerPreferences::class.java)
  }
  private val observers = CopyOnWriteArraySet<MPVLib.EventObserver>()
  private val _state = MutableStateFlow(PlaybackSessionState())
  private val sleepTimerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  private val teardownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
  private val networkCueScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var networkCueJob: Job? = null
  @Volatile private var networkCueApplied = false

  @Volatile private var pendingAsyncStopJob: Job? = null
  private var sleepTimerJob: Job? = null
  private val _sleepTimerRemaining = MutableStateFlow(0)
  val sleepTimerRemaining = _sleepTimerRemaining.asStateFlow()
  private val _sleepAtSongEnd = MutableStateFlow(false)
  val sleepAtSongEnd = _sleepAtSongEnd.asStateFlow()
  private var sleepTimerEofGeneration: Long? = null
  private val _queue = MutableStateFlow(PlaybackQueueState())
  private val _videoZoom = MutableStateFlow(0f)
  private val _videoPanX = MutableStateFlow(0f)
  private val _videoPanY = MutableStateFlow(0f)
  private val streamSequence = AtomicLong()
  private val observedProperties = mutableSetOf<Pair<String, Int>>()
  private val playbackTransitionAudioGuardHandler = Handler(Looper.getMainLooper())

  val state: StateFlow<PlaybackSessionState> = _state.asStateFlow()
  val queue: StateFlow<PlaybackQueueState> = _queue.asStateFlow()
  val videoZoom: StateFlow<Float> = _videoZoom.asStateFlow()
  val videoPanX: StateFlow<Float> = _videoPanX.asStateFlow()
  val videoPanY: StateFlow<Float> = _videoPanY.asStateFlow()

  fun setVideoTransformZoom(zoom: Float) {
    _videoZoom.value = zoom
  }

  fun setVideoTransformPan(
    x: Float,
    y: Float,
  ) {
    _videoPanX.value = x
    _videoPanY.value = y
  }

  @Volatile
  private var initialized = false
  private var nativeCoreReady = false
  private val audioVolumeLimit = AudioVolumeLimit()

  private var pendingEofSeekGeneration: Long? = null
  // The accepted EOF can precede the final native time-pos update (or be a settled
  // scrub without an EOF edge). All saves of that generation must agree it finished.
  private var completedPlaybackGeneration: Long? = null
  // A natural END_FILE (keep-open off) moves the session to IDLE and clears the timeline
  // before either EOF owner saves, so the finished file's identity and last position are
  // stashed here for that save; otherwise its near-end bookmark survives completion.
  private var completedEndItem: PlaybackItem? = null
  private var completedEndPositionSeconds = 0.0
  private var completedEndDurationSeconds = 0.0
  private var applicationContext: Context? = null
  private var desiredVideoOutput = "gpu"
  private var activeCoreConfigurationKey: String? = null
  private var activeUserScriptsKey: String? = null

  // FongMi build: user scripts mpvRx loaded itself, by entry name, with their mpv client ids.
  private var managesUserScripts = false
  private val loadedUserScripts = linkedMapOf<String, Long>()
  private var loadedUserScriptsLocation: String? = null
  private var attachedSurfaceOwner: Any? = null
  private var attachedSurfaceWidth = 0
  private var attachedSurfaceHeight = 0
  @Volatile private var surfaceAttachmentToken = 0L
  private var rendererOutputReady = false
  private var pictureRecoveryRevision = 0L
  private var vp9EmbedResumeEvidence: RendererPictureRecoveryPolicy.EmbedResumeEvidence? = null
  private var vp9EmbedResumeRecoveredGeneration = 0L
  private val surfaceCallbackHandler = Handler(Looper.getMainLooper())
  private val scriptQueueHandler = Handler(Looper.getMainLooper())
  private var activeNetworkStream: NetworkStreamRegistration? = null
  private val auxiliaryNetworkStreams = linkedMapOf<String, NetworkStreamRegistration>()
  private var suspendedVideoTrack: SuspendedVideoTrack? = null

  /** Decoder options replaced while a kept video track has no renderer; restored with the next one. */
  private var detachedDecoderRestore: DetachedDecoderOptions? = null
  @Volatile private var pausedSurfacePosition: PausedSurfacePosition? = null
  private var deferredVideoSelectionGeneration: Long? = null
  private var deferredVideoSelectionAwaitingSeekGeneration = 0L
  private var pendingStopClearQueue = false
  private var supersededStopGeneration = 0L
  private var desiredPaused = true
  private var startWhenLoadedGeneration: Long? = null
  @Volatile private var loadedGeneration = 0L
  private var loadedPlaybackItem: PlaybackItem? = null

  @Volatile
  private var cachedTimelinePositionSeconds: Double? = null
  private var loadedAudiobookDurationMs = 0L
  private var loadedAudiobookEnded = false
  private var speedBeforeAudiobook: Float? = null
  private var attachedOsdOwner: Any? = null
  private val osdOverlayAttachedState = MutableStateFlow(false)

  /**
   * FongMi build: mpv draws subtitles, statistics and OSD on the player's own layer above YouTube
   * Ambient and the album art, instead of into the video Surface underneath them.
   */
  internal val osdOverlayAttached: StateFlow<Boolean> = osdOverlayAttachedState.asStateFlow()

  // The hwdec value in effect before the Profile 7 guard downgraded it, and the downgraded value
  // it applied, so a later file can restore the preferred decoder or adopt a user change (#1120).
  private var preferredHwdecForDolbyVisionGuard: String? = null
  private var downgradedHwdecForDolbyVisionGuard: String? = null

  // Same preferred/downgraded tracking for the VP9 profile guard and the decode-failure
  // watchdog below: both force software decoding ("no") for one file and restore the preferred
  // decoder for the next. The VP9 guard runs before the Dolby Vision guard at FILE_LOADED, so a
  // restore lands first and the DV guard simply re-adopts the restored value (#1138).
  private var preferredHwdecForVp9Guard: String? = null
  private var downgradedHwdecForVp9Guard: String? = null
  private var decodeFailureGeneration = 0L
  private var decodeFailureCount = 0
  private var lastDecodeFailureAtMs = 0L
  private var decodeFailureRecoveredGeneration = 0L
  private val decoderAvailabilityState = MutableStateFlow(DecoderAvailability())
  internal val decoderAvailability: StateFlow<DecoderAvailability> = decoderAvailabilityState.asStateFlow()
  private var pendingEmbedFailure: Pair<Long, Long>? = null
  private var embedFailureEvidenceKey: Pair<Long, Long>? = null
  private var embedStartupFailed = false
  private var embedMissingSurface = false
  private var attemptedEmbedFallbackGeneration = 0L
  private var explicitVideoDisabledGeneration = 0L
  private var explicitVideoTrackId: Int? = null
  // Native override only: preferences remain the user's choices, including the next file's.
  private var embedFallbackPreviousHwdec: String? = null
  private var embedFallbackPreviousVo: String? = null
  private var embedFallbackPreviousDolbyOutput: String? = null
  private var forcedGpuFailureHwdec: String? = null
  private var defaultUserAgent: String? = null
  private var configuredMediaTitle: String? = null
  private var appFileMediaTitle: String? = null
  private var pendingPositionRestoreGeneration = 0L
  private var pendingPositionRestoreOverride: Pair<Long, PlaybackPositionRestoreOverride>? = null
  private var shutdownPositionRestore: Pair<String, PlaybackPositionRestoreOverride>? = null
  private var initialPositionGeneration = 0L
  private var requestedStartPositionSeconds = 0.0
  private var playbackTransitionAudioGuardToken = 0L
  private var playbackTransitionAudioGuardPreviousMute: Boolean? = null
  private var playbackTransitionAudioGuardCanRestore = false
  private var playbackTransitionStartHold = false
  private val activeAmbientShaderPaths = linkedSetOf<String>()
  private var desiredAmbientScaleX = 1.0
  private var desiredAmbientScaleY = 1.0

  // Logical video transforms remain available to gestures while Ambient owns the OUTPUT canvas.
  private var ambientVideoTransform: MutableMap<String, Double>? = null

  @Volatile var isAmbientShaderActive: Boolean = false
    private set
  private var youTubeAmbientSubtitleMargins: Pair<Long, String>? = null
  private val ambientTransformProperties = setOf("video-zoom", "video-pan-x", "video-pan-y")
  private var streamingOptionsApplied = false
  private var appliedUserAgent: String? = null
  private var defaultHttpHeaderFields: String? = null
  private var appliedHttpHeaderFields: String? = null
  private var defaultRequestHeaders: Map<String, String> = emptyMap()

  val isInitialized: Boolean
    get() = initialized

  fun invalidateCoreConfiguration() {
    nativeLock.withLock { activeCoreConfigurationKey = null }
  }

/**
   * Whether a core built for [currentKey] must be recreated for a changed user-script selection.
   *
   * [AdvancedPreferences.USER_SCRIPTS_DISABLED] can never mismatch: [initialize] stores that exact
   * key for a core created with scripts off, so this answers `false` without taking [nativeLock].
   * The open path calls this on the main thread before the core exists, where acquiring the lock
   * would contend with the MPV event thread for a decision that is already known.
   */
  internal fun userScriptsNeedReload(currentKey: String): Boolean {
    if (currentKey == AdvancedPreferences.USER_SCRIPTS_DISABLED) return false
    return nativeLock.withLock { initialized && activeUserScriptsKey != currentKey }
  }

  /**
   * FongMi build, right after init with `load-scripts=no`: loads the user scripts mpv would have
   * auto-loaded, keeping their client ids so a selection change can unload them. mpv.conf can turn
   * auto-loading back on; mpv has then loaded them itself and changes keep restarting the core.
   */
  internal fun loadManagedUserScripts(
    entries: List<java.io.File>,
    location: String,
  ) {
    withReadyCore(Unit) {
      managesUserScripts = FongMiMpv.isBuildSupported && MPVLib.getPropertyString("load-scripts") == "no"
      if (managesUserScripts) syncManagedUserScriptsLocked(entries, location)
    }
  }

  /** Whether user-script changes can be applied to the running core. */
  internal val managesUserScriptsLive: Boolean
    get() = nativeLock.withLock { initialized && managesUserScripts }

  /** Unlike [userScriptsNeedReload], also reports switching scripts off. */
  internal fun userScriptsDiffer(currentKey: String): Boolean =
    nativeLock.withLock { initialized && activeUserScriptsKey != currentKey }

  /**
   * Unloads scripts that left [entries] and loads the new ones, then records [userScriptsKey] as
   * the running selection. A changed scripts [location] reloads every script, since equal names
   * may now hold different files.
   */
  internal fun syncManagedUserScripts(
    entries: List<java.io.File>,
    location: String,
    userScriptsKey: String,
  ): Boolean =
    withReadyCore(false) {
      if (!initialized || !managesUserScripts) return@withReadyCore false
      syncManagedUserScriptsLocked(entries, location)
      val previous = activeUserScriptsKey
      activeUserScriptsKey = userScriptsKey
      // The core key embeds the selection (MPVView.initializeCoreSession); keep its other parts.
      activeCoreConfigurationKey =
        activeCoreConfigurationKey?.let { key ->
          val segment = "|scripts=$previous|"
          if (previous != null && segment in key) key.replace(segment, "|scripts=$userScriptsKey|") else null
        }
      true
    }

  private fun syncManagedUserScriptsLocked(
    entries: List<java.io.File>,
    location: String,
  ) {
    val wanted = entries.associateBy { it.name }
    val reloadAll = loadedUserScriptsLocation != null && loadedUserScriptsLocation != location
    val iterator = loadedUserScripts.entries.iterator()
    while (iterator.hasNext()) {
      val (name, clientId) = iterator.next()
      if (reloadAll || name !in wanted) {
        // Shutdown is queued; mpv drops the script's bindings and overlays as its client ends.
        runCatching { MPVLib.command("unload-script", clientId.toString()) }
          .onFailure { Log.w(TAG, "Could not unload script $name", it) }
        iterator.remove()
      }
    }
    wanted.forEach { (name, file) ->
      if (name in loadedUserScripts) return@forEach
      val clientId =
        runCatching { MPVLib.commandNode("load-script", file.absolutePath)?.get("client_id")?.asInt() }.getOrNull()
      if (clientId != null && clientId > 0) {
        loadedUserScripts[name] = clientId
      } else {
        Log.w(TAG, "Could not load script $name")
      }
    }
    loadedUserScriptsLocation = location
  }

  fun reloadMpvConfig(configPath: String): Boolean =
    nativeLock.withLock {
      activeCoreConfigurationKey = null
      if (!initialized) return@withLock false
      runCatching {
        // A live core may still carry the previous item's credentials. Clear the header/referrer
        // options before reloading, so removed config values and per-item credentials cannot linger.
        MPVLib.setPropertyString("user-agent", defaultUserAgent.orEmpty())
        MPVLib.setPropertyString("http-header-fields", "")
        MPVLib.setPropertyString("referrer", "")
        MPVLib.command("load-config-file", configPath)
        captureHttpDefaultsLocked()
        if (appFileMediaTitle == null || MPVLib.getPropertyString("force-media-title") != appFileMediaTitle) {
          configuredMediaTitle = MPVLib.getPropertyString("force-media-title")?.takeIf { it.isNotBlank() }
        }
        true
      }.onFailure { error ->
        Log.e(TAG, "Failed to reload mpv.conf", error)
      }.getOrDefault(false)
    }

  /** Config defaults first, explicit per-media headers next, generated fallbacks last. */
  internal fun resolveHttpHeaders(
    playableUri: String,
    vararg sources: Map<String, String>,
  ): Map<String, String> =
    nativeLock.withLock {
      val uri = Uri.parse(playableUri)
      // Radio mounts bypass yt-dlp, so its browser UA (the sideload default) must not reach them.
      val userAgent = if (HttpUtils.isDirectRadioUrl(uri)) HttpUtils.DIRECT_RADIO_USER_AGENT else defaultUserAgent
      val headers =
        PlaybackHttpHeaders.withDefault(
          PlaybackHttpHeaders.merge(defaultRequestHeaders, *sources),
          "User-Agent",
          userAgent,
        )
      if (playableUri.startsWith("http://", ignoreCase = true) ||
        playableUri.startsWith("https://", ignoreCase = true)
      ) {
        PlaybackHttpHeaders.withDefault(headers, "Referer", HttpUtils.extractRefererDomain(uri))
      } else {
        headers
      }
    }

  private fun captureHttpDefaultsLocked() {
    defaultUserAgent = MPVLib.getPropertyString("user-agent")
    appliedUserAgent = defaultUserAgent
    defaultHttpHeaderFields = MPVLib.getPropertyString("http-header-fields").orEmpty()
    appliedHttpHeaderFields = defaultHttpHeaderFields
    // Read the native list rather than splitting its string representation: header values may
    // contain commas, and mpv has already handled config quoting, includes and list operations.
    val headers =
      PlaybackHttpHeaders.fromHeaderFields(
        MPVLib.getPropertyNode("http-header-fields")?.toObject<List<String>>(Json).orEmpty(),
      )
    defaultRequestHeaders = PlaybackHttpHeaders.withDefault(headers, "Referer", MPVLib.getPropertyString("referrer"))
  }

  val propInt = PlaybackProperty(MPVLib.MpvFormat.MPV_FORMAT_INT64, ::getPropertyInt, ::registerPropertyFlow)
  val propLong = PlaybackProperty(MPVLib.MpvFormat.MPV_FORMAT_INT64, ::getPropertyLong, ::registerPropertyFlow)
  val propBoolean = PlaybackProperty(MPVLib.MpvFormat.MPV_FORMAT_FLAG, ::getPropertyBoolean, ::registerPropertyFlow)
  val propDouble = PlaybackProperty(MPVLib.MpvFormat.MPV_FORMAT_DOUBLE, ::getPropertyDouble, ::registerPropertyFlow)
  val propFloat = PlaybackProperty(MPVLib.MpvFormat.MPV_FORMAT_DOUBLE, ::getPropertyFloat, ::registerPropertyFlow)
  val propString = PlaybackProperty(MPVLib.MpvFormat.MPV_FORMAT_STRING, ::getPropertyString, ::registerPropertyFlow)
  val propNode = PlaybackProperty(MPVLib.MpvFormat.MPV_FORMAT_NODE, ::getPropertyNode, ::registerPropertyFlow)

  private fun <T> cachedPropertyOnMain(
    cache: PlaybackProperty<T>,
    property: String,
  ): T? = if (Looper.myLooper() === Looper.getMainLooper()) cache.cachedValue(property) else null

  /** Returns true when this call created the core, false when it was already alive. */
  fun initialize(
    context: Context,
    configDir: String,
    cacheDir: String,
    coreConfigurationKey: String,
    initOptions: () -> Unit,
    postInitOptions: () -> Unit,
    observeProperties: () -> Unit,
    userScriptsKey: String? = null,
    ownerIsActive: () -> Boolean = { true },
  ): Result<Boolean> =
    runCatching {
      pendingAsyncStopJob?.let { job ->
        if (job.isActive) runBlocking { withTimeoutOrNull(3_000L) { job.join() } }
      }
      nativeLock.withLock {
        if (!ownerIsActive()) throw CancellationException("Playback owner changed before initialization")
        if (initialized && activeCoreConfigurationKey == coreConfigurationKey) {
          return@withLock false
        }
        if (initialized) {
          Log.i(TAG, "Playback core configuration changed; recreating the libmpv core")
          destroyLocked()
        }

        applicationContext = context.applicationContext
        appliedAutoEqFilter = null
        failedAutoEqGeneration = null
        autoEqUnavailableState.value = false
        nativeCoreReady = false
        hdrOutputOptions.reset()
        audioVolumeLimit.reset()
        resetStatisticsState()
        observedProperties.clear()
        suspendedVideoTrack = null
        detachedDecoderRestore = null
        resetDecoderAvailabilityLocked()
        pausedSurfacePosition = null
        rendererOutputReady = false
        deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
        pendingStopClearQueue = false
        supersededStopGeneration = 0L
        desiredPaused = true
        loadedGeneration = 0L
        defaultUserAgent = null
        defaultRequestHeaders = emptyMap()
        appliedUserAgent = null
        defaultHttpHeaderFields = null
        appliedHttpHeaderFields = null
        pendingPositionRestoreGeneration = 0L
        pendingPositionRestoreOverride = null
        initialPositionGeneration = 0L
        clearPlaybackTransitionAudioGuardLocked(restoreMute = false)
        resetAmbientShaderTrackingLocked()
        updateState { it.copy(phase = PlaybackPhase.INITIALIZING, error = null) }
        var coreCreated = false
        try {
          MPVLib.create(context.applicationContext)
          coreCreated = true
          // Logging first: mpv starts delivering messages inside init(), including mpv.conf and
          // script errors, and drops them when no log observer is attached yet.
          val observer = NativeEventObserver().also { nativeObserver = it }
          MPVLib.addLogObserver(observer)
          MPVLib.setOptionString("config", "yes")
          MPVLib.setOptionString("config-dir", configDir)
          MPVLib.setOptionString("gpu-shader-cache-dir", cacheDir)
          MPVLib.setOptionString("icc-cache-dir", cacheDir)
          // Keep app defaults before initialization. libmpv then parses the native mpv.conf once
          // during init, preserving its profiles, includes and quoting without runtime replay.
          initOptions()
          MPVLib.init()
          // Runtime properties do not exist between MPVLib.create() and MPVLib.init(). Keep option
          // writes available in that window, but permit property reads only from this point on.
          nativeCoreReady = true
          // Preserve the effective default after mpv.conf has been parsed. Per-media request
          // headers may temporarily override it, but must not leak into the next item.
          captureHttpDefaultsLocked()
          configuredMediaTitle = MPVLib.getPropertyString("force-media-title")?.takeIf { it.isNotBlank() }
          appFileMediaTitle = null
          postInitOptions()
          MPVLib
            .getPropertyString("vo")
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?.let { desiredVideoOutput = it }
          if (DolbyVisionDirect.isBuildSupported) applyDolbyVisionProfile7Locked()
          MPVLib.setPropertyString("vo", "null")
          MPVLib.setPropertyString("force-window", "no")
          MPVLib.setPropertyString("idle", "yes")
          MPVLib.addObserver(observer)
          reobserveTrackedProperties()
          observeProperties()
          initialized = true
          observeProperty(STATISTICS_STATE_PROPERTY, MPVLib.MpvFormat.MPV_FORMAT_NODE)
          observeProperty(SCRIPT_QUEUE_REQUEST_PROPERTY, MPVLib.MpvFormat.MPV_FORMAT_STRING)
          observeProperty("audio-params", MPVLib.MpvFormat.MPV_FORMAT_NODE)
          observeProperty("audio-out-params", MPVLib.MpvFormat.MPV_FORMAT_NODE)
          observeProperty("volume-max", MPVLib.MpvFormat.MPV_FORMAT_INT64)
          observeProperty("volume", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
          startAutoEqObserverLocked()
          activeCoreConfigurationKey = coreConfigurationKey
          activeUserScriptsKey = userScriptsKey
          updateState { it.copy(phase = PlaybackPhase.IDLE, paused = true, error = null) }
          true
        } catch (error: Throwable) {
          val _ = runCatching { unregisterNativeObserver() }
          if (coreCreated) {
            val _ = runCatching { MPVLib.destroy() }
          }
          initialized = false
          nativeCoreReady = false
          resetStatisticsState()
          activeCoreConfigurationKey = null
          activeUserScriptsKey = null
          suspendedVideoTrack = null
          deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
          pendingStopClearQueue = false
          supersededStopGeneration = 0L
          desiredPaused = true
          loadedGeneration = 0L
          defaultUserAgent = null
          defaultRequestHeaders = emptyMap()
          appliedUserAgent = null
          pendingPositionRestoreGeneration = 0L
          pendingPositionRestoreOverride = null
          initialPositionGeneration = 0L
          clearPlaybackTransitionAudioGuardLocked(restoreMute = false)
          resetAmbientShaderTrackingLocked()
          updateState {
            it.copy(
              phase = PlaybackPhase.ERROR,
              error = error.message ?: error.javaClass.simpleName,
            )
          }
          throw error
        }
      }
    }

  fun bindSurface(
    surface: Surface,
    width: Int? = null,
    height: Int? = null,
    owner: Any,
    ownerIsActive: () -> Boolean = { true },
    onRendererReady: (() -> Unit)? = null,
    onRendererFailed: (() -> Unit)? = null,
    hostsDirectOutput: Boolean = false,
  ): Boolean =
    withCore(default = false) {
      if (!ownerIsActive() || !surface.isValid) {
        Log.w(TAG, "Skipping stale/invalid Android Surface attachment: valid=${surface.isValid}")
        return@withCore false
      }

      val targetWidth = width?.takeIf { it > 0 } ?: return@withCore false
      val targetHeight = height?.takeIf { it > 0 } ?: return@withCore false
      // Only the full player lays out MediaCodec embed's Surface and, on FongMi, gives it the
      // subtitle overlay it waits for. Other Surfaces (mini player, external display) use gpu.
      val videoOutput =
        if (desiredVideoOutput == MediaCodecEmbed.VO && !hostsDirectOutput) "gpu" else desiredVideoOutput
      // Both vo and wid changes seek the whole file when a video track is selected. Finish
      // deselecting video before either changes, including direct fullscreen/mini-player handoffs.
      // AudioTrack and its clock stay running while the video decoder/output are replaced.
      // With no Surface attached there is no handoff: a track kept across the Surface loss stays
      // selected so its read-ahead cache is still there when this output comes up.
      if (!_state.value.surfaceAttached && detachedDecoderRestore != null) {
        // Surface loss already moved the selected track to vo=null. Detaching it a second time
        // is redundant and can destroy the cache if playback was paused while in the background.
        if ((MPVLib.getPropertyBoolean("pause") ?: desiredPaused) &&
          pausedSurfacePosition == null
        ) {
          pausedSurfacePosition = capturePausedSurfacePositionLocked()
          // Preserve the #1162 fallback for paused inputs without a safe cached seek target.
          if (pausedSurfacePosition == null) suspendVideoTrackLocked()
        }
      } else {
        detachRendererSurfaceLocked(surfaceLost = !_state.value.surfaceAttached)
      }
      val token = ++surfaceAttachmentToken
      MPVLib.attachSurface(surface)
      MPVLib.setPropertyString("android-surface-size", "${targetWidth}x$targetHeight")
      attachedSurfaceWidth = targetWidth
      attachedSurfaceHeight = targetHeight
      attachedSurfaceOwner = owner
      updateState { it.copy(surfaceAttached = true) }

      // The initial JNI attachSurface() queues wid through mpv_set_option. The
      // playback thread can run before mpv has consumed that option, producing
      // "Missing surface pointer", dropping the video track and a permanent black screen.
      // Never request gpu-next or select a video decoder until wid is observable.
      nativeEvents.launch {
        var activated = false
        try {
          // Waking a suspended process/driver can take longer than a second. Readiness has one
          // owner here; a separate View timer must not give up before this job finishes.
          repeat(300) { attempt ->
            // A ready native window should take the direct attach/load path. Yield only after
            // an unsuccessful check; retain bounded retries for slow drivers and handoffs.
            if (attempt > 0) delay(16)
            val ready =
              nativeLock.withLock {
                if (token != surfaceAttachmentToken ||
                  attachedSurfaceOwner !== owner ||
                  !_state.value.surfaceAttached ||
                  !surface.isValid ||
                  !initialized
                ) {
                  return@withLock null
                }
                if (_state.value.phase == PlaybackPhase.STOPPING) return@withLock false
                // The JNI Int accessor truncates int64 values. wid is a native reference,
                // so its low 32 bits must never decide whether the Surface is attached.
                val windowId = MPVLib.getPropertyString("wid")?.toLongOrNull() ?: 0L
                if (windowId == 0L || windowId == -1L) return@withLock false
                // FongMi's direct MediaCodec output fails to start without its OSD Surface. The OSD
                // layer is a TextureView, which gets its Surface in the same frame's draw pass, just
                // after a SurfaceView video Surface.
                if (videoOutput == MediaCodecEmbed.VO &&
                  DolbyVisionDirect.isBuildSupported &&
                  attachedOsdOwner == null
                ) {
                  return@withLock false
                }

                val activated =
                  runCatching {
                    // wid is observable: a kept track may use the hardware decoder and decode every
                    // frame again. Before vo, which mediacodec_embed cannot initialize without it.
                    val keptTrackRebuilt = detachedDecoderRestore != null && suspendedVideoTrack == null
                    restoreAttachedVideoDecoderLocked()
                    MPVLib.setPropertyString("vo", videoOutput)
                    MPVLib.setPropertyString("force-window", "yes")
                    // Readiness is "Surface bound and wid applied", not "a video output object
                    // exists". mpv creates the output itself once a load or a video-track
                    // selection gives it something to configure. When the previous output was
                    // destroyed (video_out == null), no idle event creates one, and re-setting
                    // the same vo / force-window values is a no-op in mpv's option layer, so a
                    // current-vo readback gate could only pass after a load — while the load
                    // path waits for this flag. That circular wait was the 5 s reopen stall.
                    // Video selection stays the final step, after JNI's window is observable
                    // and the output is requested; the selection is what makes mpv build the
                    // output. current-vo is logged only as a diagnostic for that distinction.
                    rendererOutputReady = true
                    val suspendedTrackRebuilt = suspendedVideoTrack != null
                    restoreSuspendedVideoTrackLocked()
                    applyDeferredVideoSelectionLocked()
                    // Rebuild the exact paused picture only after skipframe/hwdec, wid and vo
                    // have been restored. Otherwise a long GOP can show a later keyframe (#1162).
                    val restoredPausedPicture = restorePausedSurfacePositionLocked()
                    if (!restoredPausedPicture &&
                      (keptTrackRebuilt || (suspendedTrackRebuilt && isLocalVp9VideoLocked()))
                    ) {
                      resyncRebuiltVideoLocked("Surface reattachment")
                    }
                    Log.d(
                      TAG,
                      "Android renderer ready: generation=${_state.value.generation}, wid=$windowId, " +
                        "current-vo=${MPVLib.getPropertyString("current-vo")}",
                    )
                  }.onFailure {
                    rendererOutputReady = false
                    Log.e(TAG, "Could not activate video output after Surface attachment", it)
                  }
                activated.isSuccess
              }
            if (ready == null) return@launch
            if (ready) {
              activated = true
              onRendererReady?.let { callback ->
                surfaceCallbackHandler.post {
                  val stillCurrent =
                    nativeLock.withLock {
                      token == surfaceAttachmentToken && attachedSurfaceOwner === owner && rendererOutputReady
                    }
                  if (stillCurrent) callback()
                }
              }
              return@launch
            }
          }
        } finally {
          if (!activated) {
            val detached =
              nativeLock.withLock {
                if (token != surfaceAttachmentToken || attachedSurfaceOwner !== owner || !initialized) {
                  false
                } else {
                  // A failed bind must be retryable. Leaving surfaceAttached=true strands every
                  // later ensureSurfaceAttached() call behind an attachment that never became ready.
                  detachRendererSurfaceLocked(surfaceLost = true)
                  true
                }
              }
            if (detached) {
              Log.e(TAG, "Native Android renderer did not become ready; released failed attachment")
              onRendererFailed?.let { callback -> surfaceCallbackHandler.post { callback() } }
            }
          }
        }
      }
      Log.d(
        TAG,
        "Android Surface attached; waiting for native window: generation=${_state.value.generation}, " +
          "phase=${_state.value.phase}, size=${attachedSurfaceWidth}x$attachedSurfaceHeight",
      )
      true
    }

  fun resizeSurface(
    width: Int,
    height: Int,
    owner: Any,
  ): Boolean =
    withCore(default = false) {
      if (width <= 0 || height <= 0 || attachedSurfaceOwner !== owner || !_state.value.surfaceAttached) {
        return@withCore false
      }
      if (width == attachedSurfaceWidth && height == attachedSurfaceHeight) return@withCore true
      MPVLib.setPropertyString("android-surface-size", "${width}x$height")
      attachedSurfaceWidth = width
      attachedSurfaceHeight = height
      if (_state.value.paused) {
        val token = surfaceAttachmentToken
        // EGL can finish a resize after the first paused redraw has already been submitted.
        // Redraw once after the window settles so its old-sized buffer is not left scaled/cropped.
        // This also covers the mini player; a detached/replaced window cancels the work by token.
        surfaceCallbackHandler.postDelayed({
          nativeLock.withLock {
            if (nativeCoreReady &&
              rendererOutputReady &&
              surfaceAttachmentToken == token &&
              attachedSurfaceOwner === owner &&
              attachedSurfaceWidth == width &&
              attachedSurfaceHeight == height &&
              _state.value.paused
            ) {
              redrawVideoFrame()
            }
          }
        }, 150L)
      }
      true
    }

  fun isSurfaceAttachedTo(owner: Any): Boolean =
    nativeLock.withLock { _state.value.surfaceAttached && attachedSurfaceOwner === owner }

  /**
   * Attaches the transparent layer that carries subtitles, statistics and OSD (FongMi build). mpv
   * then stops drawing them into the video Surface. With [dolbyVisionDirect], Dolby Vision tracks
   * go straight to MediaCodec on the video Surface; mpv keeps other tracks on the GPU.
   */
  fun bindOsdSurface(
    surface: Surface,
    width: Int,
    height: Int,
    owner: Any,
    dolbyVisionDirect: Boolean,
  ): Boolean =
    withCore(default = false) {
      if (!DolbyVisionDirect.isBuildSupported || !surface.isValid || width <= 0 || height <= 0) {
        return@withCore false
      }
      if (attachedOsdOwner != null) detachOsdSurfaceLocked()
      runCatching {
        DolbyVisionDirect.attachOsdSurface(surface)
        MPVLib.setPropertyString("android-osd-surface-size", "${width}x$height")
        attachedOsdOwner = owner
        osdOverlayAttachedState.value = true
        setDolbyVisionDirectLocked(dolbyVisionDirect)
      }.onFailure { error ->
        Log.e(TAG, "Could not attach the OSD layer Surface", error)
        detachOsdSurfaceLocked()
      }.isSuccess
    }

  /** Dolby Vision direct output for the attached OSD layer's [owner]. */
  fun setOsdDolbyVisionDirect(
    owner: Any,
    direct: Boolean,
  ) = withCore(Unit) {
    if (attachedOsdOwner === owner) setDolbyVisionDirectLocked(direct)
  }

  private fun setDolbyVisionDirectLocked(direct: Boolean) {
    // Direct output makes FongMi's FFmpeg insist on a native Dolby Vision MediaCodec decoder
    // and fail the whole video track when the device has none (for example HDR10-only phones
    // playing profile 8.1 through MediaCodec embed end up with audio and no picture). Only
    // request it when a DV decoder actually exists; "configured" keeps the embed output and lets
    // the decoder fall back to the base layer. FongMi's TV policy "On" (AssumeSupported)
    // overrides the probe: mpv then retries a failing direct track through the configured
    // output instead of stranding it.
    val forceDirect = decoderPreferences.dolbyVisionOptions().forceDirect
    setDolbyVisionOutputLocked(
      if (direct && !embedFallbackSoftwareLocked() &&
        (forceDirect || DolbyVisionDirect.hasDolbyVisionDecoder)
      ) "direct" else "configured",
    )
  }

  fun resizeOsdSurface(
    width: Int,
    height: Int,
    owner: Any,
  ): Boolean =
    withCore(default = false) {
      if (attachedOsdOwner !== owner || width <= 0 || height <= 0) return@withCore false
      MPVLib.setPropertyString("android-osd-surface-size", "${width}x$height")
      true
    }

  fun isOsdSurfaceAttachedTo(owner: Any): Boolean = nativeLock.withLock { attachedOsdOwner === owner }

  /**
   * FongMi build: the cover picture mpv found in the playing file. Audio plays without a selected
   * video track, so every track is checked rather than current-tracks/video.
   */
  fun albumArtBytes(): ByteArray? =
    withReadyCore(null) {
      if (!FongMiMpv.isBuildSupported) return@withReadyCore null
      val count = MPVLib.getPropertyInt("track-list/count") ?: return@withReadyCore null
      (0 until count).firstNotNullOfOrNull { index ->
        FongMiMpv.getPropertyByteArray("track-list/$index/albumart-data")
      }
    }

  /** FongMi build: whether mpv reports the current media as a live broadcast. */
  fun isLiveMedia(): Boolean = FongMiMpv.isBuildSupported && getPropertyBoolean(FongMiMpv.MEDIA_LIVE) == true

  fun unbindOsdSurface(owner: Any): Boolean =
    withCore(default = false) {
      if (attachedOsdOwner !== owner) return@withCore false
      detachOsdSurfaceLocked()
      true
    }

  private fun detachOsdSurfaceLocked() {
    // Move a direct Dolby Vision track back to the GPU output before its overlay disappears.
    val _ = runCatching { setDolbyVisionOutputLocked("configured") }
    runCatching { DolbyVisionDirect.detachOsdSurface() }
      .onFailure { error -> Log.w(TAG, "Could not detach the OSD layer Surface", error) }
    attachedOsdOwner = null
    osdOverlayAttachedState.value = false
  }

  private fun setDolbyVisionOutputLocked(output: String) {
    if (!MpvConfigOverridePolicy.isOwnedByMpvConf("android-dolby-vision-output") &&
      MPVLib.getPropertyString("android-dolby-vision-output") != output
    ) {
      MPVLib.setPropertyString("android-dolby-vision-output", output)
    }
    applyDolbyVisionProfile7Locked()
  }

  /** Profile 7 handling follows the output; the demuxer reads it when the next file opens. */
  fun applyDolbyVisionProfile7() {
    withCore(Unit) { if (DolbyVisionDirect.isBuildSupported) applyDolbyVisionProfile7Locked() }
  }

  private fun dolbyVisionDirectOutputLocked(): Boolean =
    DolbyVisionDirect.isBuildSupported && MPVLib.getPropertyString("android-dolby-vision-output") == "direct"

  private fun canReconstructFelLocked(
    direct: Boolean,
    zeroCopy: Boolean,
  ): Boolean =
    !direct && zeroCopy && desiredVideoOutput == "gpu-next" && MPVLib.getPropertyString("gpu-api") == "vulkan"

  private fun dolbyVisionFelActiveLocked(direct: Boolean): Boolean =
    DolbyVisionDirect.isBuildSupported &&
      MPVLib.getPropertyString("android-dovi-fel").isFelModeEnabled() &&
      canReconstructFelLocked(direct, hwdecUsesZeroCopyMediaCodec(MPVLib.getPropertyString("hwdec")))

  private fun String?.isFelModeEnabled(): Boolean = this == "auto" || this == "require"

  private fun applyDolbyVisionProfile7Locked() {
    val profileOption = "demuxer-dovi-profile7"
    val felOption = "android-dovi-fel"
    val profileOwned = MpvConfigOverridePolicy.isOwnedByMpvConf(profileOption)
    val felOwned = MpvConfigOverridePolicy.isOwnedByMpvConf(felOption)
    val dolbyOptions = decoderPreferences.dolbyVisionOptions()
    val profile = dolbyOptions.profile7
    val fel = dolbyOptions.fel
    val explicitProfile = if (profileOwned) MPVLib.getPropertyString(profileOption) else profile.mpvValue
    val direct = dolbyVisionDirectOutputLocked()
    val zeroCopy = hwdecUsesZeroCopyMediaCodec(MPVLib.getPropertyString("hwdec"))
    val supportsFel = canReconstructFelLocked(direct, zeroCopy)
    val currentFel = MPVLib.getPropertyString(felOption)
    val resolvedFel =
      if (supportsFel && fel.supportsProfile7(explicitProfile)) {
        fel.mpvValue
      } else {
        DolbyVisionFel.Off.mpvValue
      }
    if (!profileOwned) {
      val effectiveFel = if (felOwned) currentFel else resolvedFel
      val felActive = supportsFel && effectiveFel.isFelModeEnabled()
      val resolvedProfile = profile.mpvValueFor(direct, zeroCopy, felActive)
      if (MPVLib.getPropertyString(profileOption) != resolvedProfile) {
        MPVLib.setPropertyString(profileOption, resolvedProfile)
      }
    }
    if (!felOwned && resolvedFel != currentFel) MPVLib.setPropertyString(felOption, resolvedFel)
  }

  /** Whether an `hwdec` list starts hardware decoding with zero-copy MediaCodec buffers. */
  private fun hwdecUsesZeroCopyMediaCodec(hwdec: String?): Boolean =
    hwdec?.split(',')?.any { it.trim() == "mediacodec" } == true

  /** This list without zero-copy MediaCodec, `mediacodec-copy` kept or added; null when absent. */
  private fun String.downgradeZeroCopyMediaCodec(): String? {
    val tokens = split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (!tokens.contains("mediacodec")) return null
    val withoutZeroCopy = tokens.filter { it != "mediacodec" }
    val copyTokens =
      if (withoutZeroCopy.contains("mediacodec-copy")) {
        withoutZeroCopy
      } else {
        listOf("mediacodec-copy") + withoutZeroCopy
      }
    return copyTokens.joinToString(",")
  }

  /**
   * Dolby Vision Profile 7 pairs fail on GPU output fed by zero-copy MediaCodec (#1120): the
   * decoder only produces base-layer buffers, so `gpu-next`/libplacebo reports the required
   * enhancement layer unavailable on every frame and the Vulkan output thread can fault. Copying
   * the decoded frames out (`mediacodec-copy`) lets mpv pair the layers and plays the same files
   * (mpv-player/mpv#18937), so a Profile 7 file loaded on the GPU is downgraded for its duration
   * and the preferred hardware decoder is restored for the next file. Dolby Vision direct output
   * and MediaCodec embed hand the track to MediaCodec itself and are left alone, as is an `hwdec`
   * owned by mpv.conf. FEL reconstruction ([dolbyVisionFelActiveLocked]) is left alone too: it
   * pairs the layers through zero-copy MediaCodec itself.
   */
  private fun applyDolbyVisionProfile7HwdecGuardLocked() {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf("hwdec") || embedFallbackSoftwareLocked()) return
    val currentHwdec =
      (detachedDecoderRestore?.hwdec ?: MPVLib.getPropertyString("hwdec"))?.takeIf { it.isNotBlank() } ?: return
    val trackedPreferred = preferredHwdecForDolbyVisionGuard
    if (
      trackedPreferred != null &&
      currentHwdec != trackedPreferred &&
      currentHwdec != downgradedHwdecForDolbyVisionGuard
    ) {
      // The decoder changed outside the guard since the last file (settings sheet, mpv.conf):
      // adopt it as the preferred value instead of fighting the change on this file.
      downgradedHwdecForDolbyVisionGuard = null
      preferredHwdecForDolbyVisionGuard = currentHwdec
    }
    val preferredHwdec =
      preferredHwdecForDolbyVisionGuard ?: currentHwdec.also { preferredHwdecForDolbyVisionGuard = it }
    val downgradedHwdec = preferredHwdec.downgradeZeroCopyMediaCodec()
    val direct = dolbyVisionDirectOutputLocked()
    // FEL reconstruction decodes both layers through zero-copy MediaCodec by design, and mpv
    // falls back to a compatible mode itself when a route fails, so copying frames out would
    // only disable it.
    val wantsCopy =
      !direct && !MediaCodecEmbed.isActive() &&
        !dolbyVisionFelActiveLocked(direct) &&
        downgradedHwdec != null &&
        selectedVideoTrackIsDolbyVisionProfile7Locked()
    if (wantsCopy) {
      if (currentHwdec != downgradedHwdec) {
        Log.i(
          TAG,
          "Dolby Vision Profile 7 on zero-copy MediaCodec: decoding through mediacodec-copy for this file",
        )
        setNativeOptionLocked("hwdec", downgradedHwdec)
        downgradedHwdecForDolbyVisionGuard = downgradedHwdec
      }
    } else if (
      downgradedHwdecForDolbyVisionGuard != null &&
      currentHwdec == downgradedHwdecForDolbyVisionGuard
    ) {
      setNativeOptionLocked("hwdec", preferredHwdec)
      downgradedHwdecForDolbyVisionGuard = null
    }
  }

  private fun selectedVideoTrackIsDolbyVisionProfile7Locked(): Boolean {
    val vid = MPVLib.getPropertyString("vid")?.toIntOrNull()?.takeIf { it > 0 } ?: return false
    val trackCount = MPVLib.getPropertyInt("track-list/count") ?: return false
    for (index in 0 until trackCount) {
      if (MPVLib.getPropertyInt("track-list/$index/id") != vid) continue
      if (MPVLib.getPropertyBoolean("track-list/$index/image") == true) return false
      val effective = MPVLib.getPropertyInt("track-list/$index/dolby-vision-profile")
      if (effective == 7) return true
      // FongMi reports the profile before demuxer conversion separately; trust it only when the
      // effective profile is not reported at all, so HDR10/Profile 8.1 conversions stay untouched.
      return effective == null &&
        MPVLib.getPropertyInt("track-list/$index/source-dolby-vision-profile") == 7
    }
    return false
  }

  /**
   * Some devices advertise a hardware VP9 MediaCodec that only implements Profile 0. mpv accepts
   * a Profile 2 (10-bit) file at decoder init, the HAL then rejects every frame ("Unsupported or
   * unknown profile" / "Error while decoding frame"), and playback continues black with audio
   * because mpv's hwdec fallback only runs at init (#1138). When the selected track is VP9 with a
   * profile no hardware decoder claims, decode that file in software and restore the preferred
   * decoder for the next file. Runs before the Dolby Vision guard so its restore lands first.
   */
  private fun applyVp9ProfileHwdecGuardLocked() {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf("hwdec") || MediaCodecEmbed.isActive() ||
      embedFallbackSoftwareLocked()
    ) return
    val currentHwdec =
      (detachedDecoderRestore?.hwdec ?: MPVLib.getPropertyString("hwdec"))?.takeIf { it.isNotBlank() } ?: return
    val trackedPreferred = preferredHwdecForVp9Guard
    if (
      trackedPreferred != null &&
      currentHwdec != trackedPreferred &&
      currentHwdec != downgradedHwdecForVp9Guard
    ) {
      // Decoder changed outside the guard since the last file (settings sheet, mpv.conf):
      // adopt it as the preferred value instead of fighting the change on this file.
      downgradedHwdecForVp9Guard = null
      preferredHwdecForVp9Guard = currentHwdec
    }
    val preferredHwdec =
      preferredHwdecForVp9Guard ?: currentHwdec.also { preferredHwdecForVp9Guard = it }
    if (selectedVp9TrackProfileUnsupportedLocked()) {
      selectedRealVideoIndexLocked()?.let { index ->
        MPVLib.getPropertyInt("track-list/$index/id")?.let { id ->
          decoderAvailabilityState.value = decoderAvailabilityState.value
            .forTrack(_state.value.generation, id).failedMode(Decoder.HW.value).failedMode(Decoder.HWPlus.value)
        }
      }
      if (currentHwdec != "no") {
        Log.i(
          TAG,
          "Hardware VP9 decoder does not support this file's profile: decoding in software for this file",
        )
        setNativeOptionLocked("hwdec", "no")
        downgradedHwdecForVp9Guard = "no"
      }
    } else if (
      downgradedHwdecForVp9Guard != null &&
      currentHwdec == downgradedHwdecForVp9Guard
    ) {
      setNativeOptionLocked("hwdec", preferredHwdec)
      downgradedHwdecForVp9Guard = null
    }
  }

  private fun selectedVp9TrackProfileUnsupportedLocked(): Boolean {
    val vid = MPVLib.getPropertyString("vid")?.toIntOrNull()?.takeIf { it > 0 } ?: return false
    val trackCount = MPVLib.getPropertyInt("track-list/count") ?: return false
    for (index in 0 until trackCount) {
      if (MPVLib.getPropertyInt("track-list/$index/id") != vid) continue
      if (MPVLib.getPropertyBoolean("track-list/$index/image") == true) return false
      val codec = MPVLib.getPropertyString("track-list/$index/codec")?.lowercase()
      if (codec != "vp9" && codec != "vp09") return false
      // codec-profile reads like "Profile 2"; keep the digit run, fall back to the hardware
      // pixel format (a 10-bit surface format means Profile 2) when mpv reports no profile.
      val profile =
        MPVLib.getPropertyString("track-list/$index/codec-profile")
          ?.filter { it.isDigit() }
          ?.toIntOrNull()
          ?: if ((MPVLib.getPropertyString("video-params/hw-pixelformat") ?: "").contains("10")) 2 else 0
      return !VideoCodecSupportInspector.hardwareSupportsVp9Profile(profile)
    }
    return false
  }

  /**
   * Reactive safety net for HALs that claim profile support they do not deliver (#1138): repeated
   * video decode failures in one generation force software decoding for the rest of the file.
   * Runs under [nativeLock] from the serialized native-event queue. Mirrors the VP9 guard's
   * preferred/downgraded tracking so the next file restores the preferred decoder.
   */
  private fun recoverFromRepeatedVideoDecodeFailureLocked(generation: Long) {
    val current = _state.value
    if (current.generation != generation ||
      current.phase !in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
    ) {
      return
    }
    if (MpvConfigOverridePolicy.isOwnedByMpvConf("hwdec") ||
      MediaCodecEmbed.isActive() ||
      detachedDecoderRestore != null
    ) return
    val hwdec = MPVLib.getPropertyString("hwdec")?.takeIf { it.isNotBlank() } ?: return
    if (hwdec == "no") return
    decodeFailureRecoveredGeneration = generation
    if (rendererOutputReady && current.surfaceAttached && MPVLib.getPropertyString("hwdec-current") == hwdec) {
      selectedRealVideoIndexLocked()?.let { index ->
        MPVLib.getPropertyInt("track-list/$index/id")?.let { id ->
          decoderAvailabilityState.value =
            decoderAvailabilityState.value.forTrack(generation, id).failedMode(hwdec)
        }
      }
    }
    forcedGpuFailureHwdec = hwdec
    if (hwdec != downgradedHwdecForVp9Guard) {
      preferredHwdecForVp9Guard = hwdec
    }
    downgradedHwdecForVp9Guard = "no"
    Log.i(TAG, "Video decoder failing repeatedly: decoding in software for the rest of this file")
    MPVLib.setPropertyString("hwdec", "no")
  }

  private fun embedFallbackSoftwareLocked(): Boolean =
    embedFallbackPreviousVo != null &&
      (detachedDecoderRestore?.hwdec ?: MPVLib.getPropertyString("hwdec")) == "no"

  private fun decoderModeFailedLocked(mode: String): Boolean {
    val availability = decoderAvailabilityState.value
    return availability.generation == _state.value.generation && mode in availability.failedModes
  }

  private fun resetDecoderAvailabilityLocked() {
    decoderAvailabilityState.value = DecoderAvailability()
    vp9EmbedResumeEvidence = null
    vp9EmbedResumeRecoveredGeneration = 0L
    pendingEmbedFailure = null
    embedFailureEvidenceKey = null
    embedStartupFailed = false
    embedMissingSurface = false
    attemptedEmbedFallbackGeneration = 0L
    explicitVideoDisabledGeneration = 0L
    explicitVideoTrackId = null
    embedFallbackPreviousHwdec = null
    embedFallbackPreviousVo = null
    embedFallbackPreviousDolbyOutput = null
    forcedGpuFailureHwdec = null
  }

  private fun restoreDecoderAvailabilityForNewFileLocked() {
    // The outgoing track is already deselected. Restoring now avoids reinitializing its decoder
    // and gives the next load the normal preference without persisting an emergency override.
    val previousOutput = embedFallbackPreviousVo
    val previousHwdec = embedFallbackPreviousHwdec
    if (previousOutput != null && decoderPreferences.mediaCodecEmbed.get() &&
      !MpvConfigOverridePolicy.isOwnedByMpvConf("vo")
    ) {
      desiredVideoOutput = previousOutput
      if (!MpvConfigOverridePolicy.isOwnedByMpvConf("hwdec")) {
        val saved = previousHwdec ?: Decoder.HWPlus.value
        if (!deferDetachedDecoderOptionLocked("hwdec", saved)) MPVLib.setPropertyString("hwdec", saved)
      }
      if (rendererOutputReady) MPVLib.setPropertyString("vo", previousOutput)
    } else if (previousHwdec != null && !MpvConfigOverridePolicy.isOwnedByMpvConf("hwdec") &&
      (detachedDecoderRestore?.hwdec ?: MPVLib.getPropertyString("hwdec")) == "no"
    ) {
      // If the user elected to keep GPU during recovery, keep it and restore a compatible decoder.
      val preferred = RendererBackendPolicy.preferredHwdecMode(
        hardwareDecodingEnabled = decoderPreferences.tryHWDecoding.get(),
        usesVulkan = MPVLib.getPropertyString("gpu-api") == "vulkan",
        buildSupportsMediaCodecVulkan = BuildConfig.MPV_SUPPORTS_MEDIACODEC_VULKAN,
      )
      if (!deferDetachedDecoderOptionLocked("hwdec", preferred)) MPVLib.setPropertyString("hwdec", preferred)
    } else if (!MpvConfigOverridePolicy.isOwnedByMpvConf("hwdec") &&
      (detachedDecoderRestore?.hwdec ?: MPVLib.getPropertyString("hwdec")) == "no"
    ) {
      forcedGpuFailureHwdec?.let { previous ->
        if (!deferDetachedDecoderOptionLocked("hwdec", previous)) MPVLib.setPropertyString("hwdec", previous)
      }
    }
    // Restore only the temporary app-managed DV output override. Without an overlay, the
    // normal bind path applies the direct policy when the next Surface becomes available.
    if (embedFallbackPreviousDolbyOutput == "direct" && attachedOsdOwner != null &&
      (decoderPreferences.mediaCodecEmbed.get() || decoderPreferences.dolbyVisionOptions().direct) &&
      !MpvConfigOverridePolicy.isOwnedByMpvConf("android-dolby-vision-output")
    ) {
      MPVLib.setPropertyString("android-dolby-vision-output", "direct")
    }
    resetDecoderAvailabilityLocked()
  }

  private fun onExplicitVideoSelectionLocked(selection: String) {
    val generation = _state.value.generation
    val selected = selection.toIntOrNull()?.takeIf { it > 0 }
    explicitVideoTrackId = selected
    val availability = decoderAvailabilityState.value
    explicitVideoDisabledGeneration = if (selection == "no" || selection == "0") generation else 0L
    if ((selected != null && selected != availability.trackId) || selection == "no") {
      pendingEmbedFailure = null
      embedFailureEvidenceKey = null
      attemptedEmbedFallbackGeneration = 0L
      // A different track may have a different codec/profile; do not grey out its modes.
      decoderAvailabilityState.value =
        DecoderAvailability(generation, selected, embedFallback = availability.embedFallback)
    }
  }

  private fun noteEmbedDecoderFailureLocked(
    generation: Long,
    surfaceToken: Long,
    startupFailed: Boolean,
    missingSurface: Boolean,
    terminal: Boolean,
  ) {
    val current = _state.value
    if (generation != current.generation || surfaceToken != surfaceAttachmentToken ||
      desiredVideoOutput != MediaCodecEmbed.VO || !rendererOutputReady || !current.surfaceAttached ||
      detachedDecoderRestore != null || attemptedEmbedFallbackGeneration == generation ||
      explicitVideoDisabledGeneration == generation ||
      listOf("vo", "hwdec", "vid").any(MpvConfigOverridePolicy::isOwnedByMpvConf)
    ) return
    val key = generation to surfaceToken
    if (embedFailureEvidenceKey != key) {
      embedFailureEvidenceKey = key
      embedStartupFailed = false
      embedMissingSurface = false
    }
    embedStartupFailed = embedStartupFailed || startupFailed
    embedMissingSurface = embedMissingSurface || missingSurface
    if (!terminal) return
    val shouldRecover = DecoderAvailability.mayRecoverEmbed(embedStartupFailed, embedMissingSurface, terminal)
    embedFailureEvidenceKey = null
    embedStartupFailed = false
    embedMissingSurface = false
    if (shouldRecover) {
      pendingEmbedFailure = key
      recoverPendingEmbedFailureLocked()
    }
  }

  private fun recoverPendingEmbedFailureLocked() {
    val (generation, surfaceToken) = pendingEmbedFailure ?: return
    val current = _state.value
    if (current.generation != generation || surfaceToken != surfaceAttachmentToken ||
      desiredVideoOutput != MediaCodecEmbed.VO || !rendererOutputReady || !current.surfaceAttached ||
      detachedDecoderRestore != null || attemptedEmbedFallbackGeneration == generation ||
      explicitVideoDisabledGeneration == generation ||
      listOf("vo", "hwdec", "vid").any(MpvConfigOverridePolicy::isOwnedByMpvConf)
    ) {
      pendingEmbedFailure = null
      return
    }
    if (loadedGeneration != generation) return // Native init failure can precede FILE_LOADED.
    pendingEmbedFailure = null
    if (current.phase !in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
      current.currentItem?.videoSelection() != PlaybackVideoSelection.IMMEDIATE ||
      (MPVLib.getPropertyBoolean("vo-configured") == true &&
        MPVLib.getPropertyString("hwdec-current") == Decoder.HWPlus.value &&
        selectedRealVideoIndexLocked() != null)
    ) return

    val realTracks = (0 until (MPVLib.getPropertyInt("track-list/count") ?: 0)).mapNotNull { index ->
      if (MPVLib.getPropertyString("track-list/$index/type") != "video" ||
        MPVLib.getPropertyBoolean("track-list/$index/image") == true ||
        MPVLib.getPropertyBoolean("track-list/$index/albumart") == true
      ) null else MPVLib.getPropertyInt("track-list/$index/id")?.takeIf { it > 0 }
    }
    val track = MPVLib.getPropertyString("vid")?.toIntOrNull()?.takeIf { it in realTracks }
      ?: explicitVideoTrackId?.takeIf { it in realTracks }
      ?: realTracks.singleOrNull()
      ?: return // Do not choose an arbitrary different stream after a multi-track failure.
    val previousHwdec = MPVLib.getPropertyString("hwdec") ?: Decoder.HWPlus.value
    val previousOutput = desiredVideoOutput
    val previousDolbyOutput = if (DolbyVisionDirect.isBuildSupported &&
      !MpvConfigOverridePolicy.isOwnedByMpvConf("android-dolby-vision-output")
    ) MPVLib.getPropertyString("android-dolby-vision-output") else null
    val target = DecoderAvailability.fallbackRenderer(
      decoderPreferences.gpuNext.get(),
      decoderPreferences.enableAnime4K.get() && decoderPreferences.anime4kMode.get() != "OFF",
    )
    attemptedEmbedFallbackGeneration = generation
    ++pictureRecoveryRevision
    val availability = decoderAvailabilityState.value.forTrack(generation, track).failedEmbed()
    // Deselect before changing VO: Embed cannot feed software frames. Keep the same core, audio,
    // media and position; then reselect the original track in the GPU renderer.
    val switched = runCatching {
      MPVLib.setPropertyString("vid", "no")
      check(MPVLib.getPropertyString("vid") == "no")
      MPVLib.setPropertyString("vo", target)
      MPVLib.setPropertyString("hwdec", "no")
      if (previousDolbyOutput == "direct") {
        MPVLib.setPropertyString("android-dolby-vision-output", "configured")
      }
      check(MPVLib.getPropertyString("vo") == target && MPVLib.getPropertyString("hwdec") == "no")
      MPVLib.setPropertyInt("vid", track)
      check(MPVLib.getPropertyString("vid")?.toIntOrNull() == track)
    }.onFailure { Log.w(TAG, "Could not recover failed MediaCodec Embed decoder", it) }.isSuccess
    if (switched) {
      desiredVideoOutput = target
      embedFallbackPreviousHwdec = previousHwdec
      embedFallbackPreviousVo = previousOutput
      embedFallbackPreviousDolbyOutput = previousDolbyOutput
      deferredVideoSelectionGeneration = null
      suspendedVideoTrack = null
      decoderAvailabilityState.value = availability.copy(embedFallback = true)
      // Other renderer-dependent state uses the active output, not a changed preference.
      propString.emit("current-vo", MPVLib.getPropertyString("current-vo"))
      propString.emit("hwdec", MPVLib.getPropertyString("hwdec"))
      Log.i(TAG, "MediaCodec Embed cannot decode this video; using $target with software decoding")
      resyncRebuiltVideoLocked("MediaCodec Embed decoder fallback")
    } else {
      // One attempt per generation. Restore prior settings if the GPU output is unsupported.
      val _ = runCatching {
        MPVLib.setPropertyString("vid", "no")
        MPVLib.setPropertyString("hwdec", previousHwdec)
        MPVLib.setPropertyString("vo", previousOutput)
        if (previousDolbyOutput == "direct") MPVLib.setPropertyString("android-dolby-vision-output", previousDolbyOutput)
        MPVLib.setPropertyInt("vid", track)
      }
      decoderAvailabilityState.value = availability
    }
  }

  private fun recordGpuDecoderFallbackLocked() {
    val current = _state.value
    if (loadedGeneration != current.generation || current.activeGeneration != current.generation ||
      current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND, PlaybackPhase.LOADING) ||
      !rendererOutputReady || !current.surfaceAttached || detachedDecoderRestore != null ||
      MpvConfigOverridePolicy.isOwnedByMpvConf("hwdec")
    ) return
    val index = selectedRealVideoIndexLocked() ?: return
    val id = MPVLib.getPropertyInt("track-list/$index/id") ?: return
    val requested = MPVLib.getPropertyString("hwdec") ?: return
    val actual = MPVLib.getPropertyString("hwdec-current")
    val failed = DecoderAvailability.failedGpuModes(
      requested, actual, MPVLib.getPropertyString("current-vo"), true,
      MPVLib.getPropertyBoolean("vo-configured") == true, true,
      MPVLib.getPropertyBoolean("seeking") == true,
    )
    if (failed.isNotEmpty()) {
      decoderAvailabilityState.value = failed.fold(
        decoderAvailabilityState.value.forTrack(current.generation, id),
      ) { availability, mode -> availability.failedMode(mode) }
    }
  }

  /**
   * Local VP9 resumed with MediaCodec Embed can display green reference blocks while audio
   * advances. Do not react to the profile warning alone: healthy loads log it too. When the
   * same file/surface reports A/V desync immediately afterwards, try a single exact keyframe
   * re-decode at the current position, without switching decoder, VO or user preferences.
   */
  private fun recoverResumedEmbedVp9PictureLocked(
    generation: Long,
    surfaceToken: Long,
    warningAtMs: Long,
  ) {
    val current = _state.value
    val evidence = vp9EmbedResumeEvidence ?: return
    if (vp9EmbedResumeRecoveredGeneration == generation ||
      !evidence.matches(generation, surfaceToken, pictureRecoveryRevision, warningAtMs) ||
      generation != current.generation || surfaceToken != surfaceAttachmentToken ||
      current.activeGeneration != generation || loadedGeneration != generation ||
      current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
      pendingPositionRestoreGeneration == generation ||
      !rendererOutputReady || !current.surfaceAttached || detachedDecoderRestore != null ||
      listOf("vo", "hwdec", "vid", "start").any(MpvConfigOverridePolicy::isOwnedByMpvConf)
    ) return
    if (!RendererPictureRecoveryPolicy.mayResyncResumedEmbedVp9(
        codec = selectedVideoCodecLocked(),
        local = isLocalLibrarySourceLocked(),
        seekable = MPVLib.getPropertyBoolean("seekable") == true,
        renderer = MPVLib.getPropertyString("current-vo"),
        hwdec = MPVLib.getPropertyString("hwdec-current"),
        resumedAt = requestedStartPositionSeconds,
        configured = MPVLib.getPropertyBoolean("vo-configured") == true,
      )
    ) {
      Log.d(TAG, "VP9 resume desync observed outside safe local MediaCodec Embed recovery conditions")
      return
    }
    vp9EmbedResumeRecoveredGeneration = generation
    vp9EmbedResumeEvidence = null
    Log.i(TAG, "VP9 MediaCodec Embed resume reported A/V desync; requesting one picture resync")
    resyncRebuiltVideoLocked("VP9 MediaCodec Embed resume desync")
  }

  /** Log signatures of a video decoder rejecting frames instead of decoding them (#1138). */
  private fun isVideoDecodeFailureLog(
    prefix: String,
    text: String,
  ): Boolean =
    (prefix == "vd" && text.contains("Error while decoding frame")) ||
      (
        prefix.startsWith("ffmpeg/video") &&
          text.contains("mediacodec") &&
          text.contains("Unsupported or unknown profile")
        )

  fun isRendererReadyFor(owner: Any): Boolean =
    nativeLock.withLock { rendererOutputReady && _state.value.surfaceAttached && attachedSurfaceOwner === owner }

  fun unbindSurface(
    owner: Any,
    teardown: Boolean = false,
  ): Boolean =
    withCore(default = false) {
      if (attachedSurfaceOwner !== owner || !_state.value.surfaceAttached) return@withCore false
      detachRendererSurfaceLocked(overlayOwner = owner, surfaceLost = true, teardown = teardown)
      true
    }

  /**
   * Stops video before changing vo/wid, unless [keepsVideoTrackAcrossDetachLocked] keeps the track
   * selected for its cache. These operations must stay under the same native lock;
   * restoring vid before the replacement output is ready would reintroduce a
   * whole-file seek. [overlayOwner]'s subtitle overlay leaves with the video Surface. [surfaceLost]
   * is true when no replacement Surface is taking over (Home, Recents, a destroyed SurfaceView).
   */
  private fun detachRendererSurfaceLocked(
    overlayOwner: Any? = null,
    surfaceLost: Boolean = false,
    teardown: Boolean = false,
  ) {
    ++surfaceAttachmentToken
    if (teardown) pausedSurfacePosition = null
    val keepVideoTrack = !teardown && keepsVideoTrackAcrossDetachLocked(surfaceLost)
    if (keepVideoTrack) {
      Log.d(
        TAG,
        "Video track kept across Surface loss to preserve the demuxer cache: " +
          "generation=${_state.value.generation}, phase=${_state.value.phase}",
      )
    } else if (!teardown || !BuildConfig.MPV_SUPPORTS_IN_PLACE_SURFACE) {
      suspendVideoTrackLocked()
    }
    rendererOutputReady = false
    // Release a GPU output's overlay while mpv is idle: once wid=0 lets mpv retire that output,
    // every synchronous call, including the overlay's own surfaceDestroyed, waits for the GPU
    // teardown. The direct Dolby Vision output (mediacodec_embed) keeps the old order: mpv drops
    // it within wid=0, while detaching its overlay first would rebuild the output right here.
    if (overlayOwner != null &&
      attachedOsdOwner === overlayOwner &&
      MPVLib.getPropertyString("current-vo") != "mediacodec_embed"
    ) {
      detachOsdSurfaceLocked()
    }
    // FongMi's mpv only drops the swapchain for wid=0, and detachSurface() returns once the
    // Surface is unused; its core thread then retires the idle output. vo=null or
    // force-window=no would instead destroy the whole Vulkan device on this (UI) thread, which
    // Mali drivers can stall on while the window is being hidden (ANR). A kept video track is not
    // idle, though: it must not decode into an output whose swapchain is gone, so it always moves
    // to the null output first.
    if (!BuildConfig.MPV_SUPPORTS_IN_PLACE_SURFACE || keepVideoTrack) {
      MPVLib.setPropertyString("vo", "null")
      MPVLib.setPropertyString("force-window", "no")
    }
    // After vo (mediacodec_embed fails without a hardware decoder, dropping the track) and before
    // the window goes, so the hardware decoder is torn down while its Surface is still valid.
    if (keepVideoTrack && !useDetachedVideoDecoderLocked()) {
      // Never release a Surface while a kept track still uses its hardware decoder.
      // Native setters can report failure via readback, not a Kotlin exception.
      suspendVideoTrackLocked()
    }
    MPVLib.detachSurface()
    attachedSurfaceOwner = null
    attachedSurfaceWidth = 0
    attachedSurfaceHeight = 0
    updateState { it.copy(surfaceAttached = false) }
  }

  /** A retained VO can redraw its current frame without seeking or touching audio buffers. */
  fun redrawVideoFrame() {
    withCore(Unit) {
      if (rendererOutputReady) MPVLib.command("osd-overlay", "2147483647", "ass-events", "")
    }
  }

  fun setVideoOutput(videoOutput: String) {
    desiredVideoOutput = videoOutput
    withCore(Unit, allowInitializing = true) {
      // Track selection does not require an Android Surface, but a GPU video output does.
      // bindSurface() performs the real null -> configured output transition later.
      setNativeOptionLocked("vo", if (rendererOutputReady) videoOutput else "null")
    }
  }

  /** The configured video output, even while background playback has swapped mpv to `null`. */
  val videoOutput: String
    get() = desiredVideoOutput

  /** Every core has its own native mpv profile/config. Never restore values from a prior core. */
  private val hdrOutputOptions = HdrOutputOptionState()

  internal fun applyHdrOutputOptions(requested: List<Pair<String, String>>) {
    withReadyCore(Unit) {
      if (MpvConfigOverridePolicy.ownsAny(MpvConfigControlledFeatures.HDR_OUTPUT)) return@withReadyCore
      hdrOutputOptions.apply(
        requested = requested,
        isOwned = MpvConfigOverridePolicy::isOwnedByMpvConf,
        read = { name -> MPVLib.getPropertyString("options/$name") ?: MPVLib.getPropertyString(name) },
        write = { changes ->
          // Keep a mode transition together: avoid rebuilding the renderer for each intermediate
          // transfer function or target option. User config values are length-quoted, and values
          // containing line breaks use a direct property write instead of becoming config syntax.
          val (direct, batch) =
            changes.partition { (_, value) -> value.any { it == '\n' || it == '\r' || it == '\u0000' } }
          if (batch.isNotEmpty()) {
            val config =
              batch.joinToString("\n") { (name, value) ->
                "$name=%${value.toByteArray(Charsets.UTF_8).size}%$value"
              }
            MPVLib.command("load-config-file", "memory://$config")
          }
          direct.forEach { (name, value) -> MPVLib.setPropertyString(name, value) }
        },
      )
    }
  }

  /** Keeps a renderer change from interleaving with its shader updates. */
  internal fun <T> withVideoOutput(
    default: T,
    block: (String) -> T,
  ): T = withReadyCore(default) { block(desiredVideoOutput) }

  /**
   * FongMi build: rebuilds only the playing video's output on another GPU renderer, keeping the
   * file, position and audio (`android-set-gpu-output`). mpv rolls back to the previous output on
   * failure. False when it cannot switch now, e.g. without a playing video track. Blocks while
   * the output is rebuilt, so callers stay off the main thread.
   */
  fun switchGpuOutput(
    gpuNext: Boolean,
    vulkan: Boolean,
    fromBackendKey: String,
    toBackendKey: String,
  ): Boolean =
    withReadyCore(false) {
      if (!FongMiMpv.isBuildSupported || !rendererOutputReady) return@withReadyCore false
      ++pictureRecoveryRevision
      val zeroCopyBefore = MPVLib.getPropertyString("hwdec-current") == "mediacodec"
      val switched =
        runCatching {
          MPVLib.commandNode("android-set-gpu-output", if (gpuNext) "yes" else "no", if (vulkan) "yes" else "no")
        }.getOrNull() != null
      if (switched) {
        desiredVideoOutput = if (gpuNext) "gpu-next" else "gpu"
        if (zeroCopyBefore || MPVLib.getPropertyString("hwdec-current") == "mediacodec") {
          resyncRebuiltVideoLocked("GPU renderer switch")
        }
        // The core now matches the new renderer selection; anything unexpected rebuilds it on reopen.
        activeCoreConfigurationKey =
          activeCoreConfigurationKey
            ?.takeIf { it.startsWith("$fromBackendKey|") }
            ?.let { toBackendKey + it.removePrefix(fromBackendKey) }
      }
      switched
    }

  // A forced mediacodec_embed VO cannot be changed by android-set-gpu-output.
  // FongMi handles live VO option updates by rebuilding the video chain at the current PTS.
  internal fun switchEmbeddedOutput(vo: String, api: String, gpuContext: String, hwdec: String): Boolean =
    withReadyCore(false) {
      if (!FongMiMpv.isBuildSupported || !rendererOutputReady || attachedOsdOwner == null ||
        MPVLib.getPropertyString("seekable") == "no"
      ) return@withReadyCore false
      ++pictureRecoveryRevision
      embedFailureEvidenceKey = null
      pendingEmbedFailure = null
      val previous = desiredVideoOutput
      val entering = vo == MediaCodecEmbed.VO
      if (entering && decoderAvailabilityState.value.let {
          it.generation == _state.value.generation && it.embedUnavailable
        }
      ) return@withReadyCore false
      val options = if (entering) listOf("hwdec") else listOf("gpu-api", "gpu-context", "hwdec")
      val original = options.associateWith { MPVLib.getPropertyString(it) ?: return@withReadyCore false }
      fun change(name: String, value: String) {
        if (MPVLib.getPropertyString(name) != value) MPVLib.setPropertyString(name, value)
      }
      val success = runCatching {
        if (entering) {
          change("hwdec", Decoder.HWPlus.value)
        } else {
          change("gpu-api", api)
          change("gpu-context", gpuContext)
        }
        MPVLib.setPropertyString("vo", vo)
        if (!entering) change("hwdec", hwdec)
        MPVLib.getPropertyString("current-vo") == vo
      }.getOrDefault(false)
      if (success) {
        desiredVideoOutput = vo
        activeCoreConfigurationKey = null
        resyncRebuiltVideoLocked("MediaCodec Embed renderer switch")
      } else {
        runCatching {
          original.forEach { (name, value) -> change(name, value) }
          MPVLib.setPropertyString("vo", previous)
        }
      }
      success
    }

  fun markBackground() {
    updateState { current ->
      if (current.phase == PlaybackPhase.READY) current.copy(phase = PlaybackPhase.BACKGROUND) else current
    }
  }

  fun markForeground() {
    withCore(Unit) {
      updateState { current ->
        if (current.phase == PlaybackPhase.BACKGROUND) current.copy(phase = PlaybackPhase.READY) else current
      }
      restoreSuspendedVideoTrackLocked()
      applyDeferredVideoSelectionLocked()
    }
  }

  /** Stop playback while keeping the app-scoped core ready for a later screen attachment. */
  internal fun stopIfDetached(
    expectedGeneration: Long,
    ownerIsActive: () -> Boolean,
    beforeStop: () -> Unit,
  ): Boolean =
    nativeLock.withLock {
      val current = _state.value
      if (!initialized || current.generation != expectedGeneration || current.surfaceAttached || !ownerIsActive()) {
        return@withLock false
      }
      beforeStop()
      stop(clearQueue = false)
      true
    }

  fun stopAsync(clearQueue: Boolean = true) {
    val expectedGeneration = _state.value.generation
    if (!initialized || _state.value.phase == PlaybackPhase.UNINITIALIZED) return
    pendingAsyncStopJob =
      teardownScope.launch {
        withCore(Unit) {
          if (_state.value.generation == expectedGeneration) {
            stopLocked(clearQueue)
          }
        }
      }
  }

  fun stop(clearQueue: Boolean = true) {
    withCore(Unit) {
      stopLocked(clearQueue)
    }
  }

  private fun stopLocked(clearQueue: Boolean) {
    videoBrightness.reset()
    clearSleepTimerLocked()
    clearSessionBatteryMeasurementLocked()
    AudiobookPlayback.capture()
    loadedPlaybackItem = null
    AudiobookPlayback.clearTimer()
    val previousPhase = _state.value.phase
    if (previousPhase == PlaybackPhase.STOPPING) {
      pendingStopClearQueue = pendingStopClearQueue || clearQueue
      return
    }

    val nextGeneration = _state.value.generation + 1L
    supersededStopGeneration = 0L
    suspendedVideoTrack = null
    pausedSurfacePosition = null
    deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
    desiredPaused = true
    loadedGeneration = 0L
    pendingPositionRestoreGeneration = 0L
    pendingPositionRestoreOverride = null
    initialPositionGeneration = 0L

    // Ambient shaders contain dimensions and scale baked for one video. Never leave them attached
    // to the process-wide core after playback ends, even if the Activity/ViewModel that created
    // them has already gone away.
    clearAmbientShadersLocked(resetDesired = true)

    // Stop/quit must silence the native audio output before its decoder/output queues are torn
    // down, so no buffered tail escapes after the Activity has already disappeared.
    beginPlaybackTransitionAudioGuardLocked(canRestore = false)
    val _ = runCatching { MPVLib.setPropertyBoolean("pause", true) }
    pendingStopClearQueue = clearQueue
    updateState {
      it.copy(
        phase = PlaybackPhase.STOPPING,
        generation = nextGeneration,
        activeGeneration = nextGeneration,
        paused = true,
        error = null,
        playbackStartedAtMs = null,
      )
    }
    propBoolean.emit("pause", true)
    clearFileScopedPropertiesLocked()
    PlaybackPerformanceTrace.mark("MPV_STOP_SENT", "generation=$nextGeneration")

    if (previousPhase !in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY, PlaybackPhase.BACKGROUND)) {
      finalizeStopLocked()
    } else {
      runCatching { MPVLib.command("stop") }
        .onFailure { error ->
          Log.e(TAG, "Failed to stop libmpv playback", error)
          finalizeStopLocked()
        }
    }
  }

  /**
   * Resolves the stop/load race for an incoming media request.
   *
   * A genuine session stop still enters [PlaybackPhase.STOPPING] and waits for libmpv to finish.
   * When a newer direct/local request arrives before that END_FILE, however, there is no app-owned
   * proxy lifetime that requires the Activity to wait for the event round-trip. In that case the
   * new generation may supersede the stop and enqueue `loadfile replace` immediately. App-owned
   * network/HLS/sidecar registrations deliberately retain the conservative wait until their
   * lifetime can be transferred with equivalent guarantees.
   */
  suspend fun awaitStopCompletion(timeoutMillis: Long = 3_000L): Boolean {
    pendingAsyncStopJob?.let { job ->
      if (job.isActive) withTimeoutOrNull(timeoutMillis) { job.join() }
    }
    if (_state.value.phase != PlaybackPhase.STOPPING) return true
    if (trySupersedeStopForReplacement()) return true

    val startedAt = android.os.SystemClock.elapsedRealtime()
    PlaybackPerformanceTrace.mark("WAIT_FOR_STOP_START")
    val completed =
      withTimeoutOrNull(timeoutMillis) {
        state.first { it.phase != PlaybackPhase.STOPPING }
      } != null
    PlaybackPerformanceTrace.mark(
      "WAIT_FOR_STOP_END",
      "durationMs=${android.os.SystemClock.elapsedRealtime() - startedAt},completed=$completed",
    )
    return completed
  }

  private fun trySupersedeStopForReplacement(): Boolean =
    nativeLock.withLock {
      val current = _state.value
      if (current.phase != PlaybackPhase.STOPPING) return@withLock true
      if (!initialized || activeNetworkStream != null || auxiliaryNetworkStreams.isNotEmpty()) {
        return@withLock false
      }

      pendingStopClearQueue = false
      supersededStopGeneration = current.generation
      updateState {
        it.copy(
          phase = PlaybackPhase.IDLE,
          activeGeneration = 0L,
          paused = true,
          error = null,
        )
      }
      PlaybackPerformanceTrace.mark("WAIT_FOR_STOP_SUPERSEDED", "generation=${current.generation}")
      true
    }

  private fun finalizeStopLocked() {
    if (pendingStopClearQueue) _queue.value = PlaybackQueueState()
    pendingStopClearQueue = false
    supersededStopGeneration = 0L
    releaseActiveNetworkStreamLocked()
    releaseAuxiliaryNetworkStreamsLocked()
    updateState {
      it.copy(
        phase = PlaybackPhase.IDLE,
        activeGeneration = 0L,
        paused = true,
        currentItem = _queue.value.currentItem,
        error = null,
      )
    }
    propBoolean.emit("pause", true)
    clearFileScopedPropertiesLocked()
  }

  /**
   * Destroys a core that must not be reused, including process shutdown and an unrecoverable
   * initialization reset. Normal Activity launches reuse the process-wide core.
   */
  fun destroy() {
    nativeLock.withLock {
      if (!initialized) return
      destroyLocked()
    }
  }

  fun destroyIfIdle(): Boolean =
    nativeLock.withLock {
      val current = _state.value
      if (!initialized ||
        current.phase != PlaybackPhase.IDLE ||
        current.currentItem != null ||
        _queue.value.currentItem != null ||
        current.surfaceAttached ||
        PlaybackActivityOwner.hasOwner.value
      ) {
        return@withLock false
      }
      destroyLocked()
      true
    }

  /**
   * Silence the audio output immediately without pausing/stopping playback or altering the
   * playback position.
   *
   * The deferred [onDestroy]/[cleanupMPV] teardown ([stop]) already mutes via the playback
   * transition audio guard, but it only runs after the Android Activity is actually destroyed —
   * leaving a window where the native audio buffer keeps playing after the user closes the player.
   * Calling this the instant the user initiates a close mutes the output synchronously so no
   * buffered tail escapes. It does not change `time-pos`, so the resume position captured in
   * `onDestroy` stays accurate. The guard armed here is never restored on this teardown path
   * ([stop] does not schedule a restore, and SHUTDOWN clears it with `restoreMute = false`),
   * so the output remains muted through destruction.
   */
  fun muteForTeardown() {
    PlaybackPerformanceTrace.mark("CLOSE_AUDIO_SILENCE")
    withCore(Unit) { beginPlaybackTransitionAudioGuardLocked(canRestore = false) }
  }

  private fun destroyLocked(nativeShutdown: Boolean = false) {
    videoBrightness.reset()
    clearSleepTimerLocked()
    clearSessionBatteryMeasurementLocked()
    resetStatisticsState()
    val nextGeneration = _state.value.generation + 1L
    if (!nativeShutdown) AudiobookPlayback.capture()
    loadedPlaybackItem = null
    speedBeforeAudiobook = null
    AudiobookPlayback.clearTimer()
    updateState {
      if (nativeShutdown) {
        it.copy(
          phase = PlaybackPhase.UNINITIALIZED,
          generation = nextGeneration,
          activeGeneration = 0L,
          surfaceAttached = false,
          paused = true,
          playbackStartedAtMs = null,
        )
      } else {
        it.copy(phase = PlaybackPhase.STOPPING)
      }
    }
    desiredPaused = true
    loadedGeneration = 0L
    defaultUserAgent = null
    defaultRequestHeaders = emptyMap()
    appliedUserAgent = null
    pendingPositionRestoreGeneration = 0L
    pendingPositionRestoreOverride = null
    initialPositionGeneration = 0L
    suspendedVideoTrack = null
    detachedDecoderRestore = null
    resetDecoderAvailabilityLocked()
    pausedSurfacePosition = null
    deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
    pendingStopClearQueue = false
    supersededStopGeneration = 0L
    clearPlaybackTransitionAudioGuardLocked(restoreMute = false)
    if (!nativeShutdown) {
      val _ = runCatching { MPVLib.setPropertyBoolean("mute", true) }
      val _ = runCatching { MPVLib.setPropertyBoolean("pause", true) }
      val _ = runCatching { MPVLib.setPropertyString("vo", "null") }
      val _ = runCatching { MPVLib.detachSurface() }
      if (attachedOsdOwner != null) {
        val _ = runCatching { DolbyVisionDirect.detachOsdSurface() }
      }
    }
    rendererOutputReady = false
    attachedSurfaceOwner = null
    attachedOsdOwner = null
    osdOverlayAttachedState.value = false
    preferredHwdecForDolbyVisionGuard = null
    downgradedHwdecForDolbyVisionGuard = null
    managesUserScripts = false
    loadedUserScripts.clear()
    loadedUserScriptsLocation = null
    attachedSurfaceWidth = 0
    attachedSurfaceHeight = 0
    val _ = runCatching { unregisterNativeObserver() }
    runCatching { MPVLib.destroy() }
      .onFailure { error -> Log.e(TAG, "Failed to destroy libmpv", error) }
    releaseActiveNetworkStreamLocked()
    releaseAuxiliaryNetworkStreamsLocked()
    observers.clear()
    observedProperties.clear()
    resetAmbientShaderTrackingLocked()
    _videoZoom.value = 0f
    _videoPanX.value = 0f
    _videoPanY.value = 0f
    initialized = false
    nativeCoreReady = false
    hdrOutputOptions.reset()
    audioVolumeLimit.reset()
    streamingOptionsApplied = false
    activeCoreConfigurationKey = null
    activeUserScriptsKey = null
    clearFileScopedPropertiesLocked()
    updateState {
      PlaybackSessionState(
        phase = PlaybackPhase.UNINITIALIZED,
        generation = nextGeneration,
        currentItem = _queue.value.currentItem,
      )
    }
  }

  internal fun consumeShutdownPositionRestore(stableId: String?): PlaybackPositionRestoreOverride? =
    nativeLock.withLock {
      shutdownPositionRestore?.takeIf { it.first == stableId }?.second.also { shutdownPositionRestore = null }
    }

  fun replaceQueue(
    items: List<PlaybackItem>,
    currentIndex: Int,
    isExplicitQueue: Boolean = false,
    isM3u: Boolean = false,
  ) {
    nativeLock.withLock {
      if (items.isNotEmpty() && _state.value.phase == PlaybackPhase.STOPPING) {
        // A newly accepted launch supersedes the old Activity's pending clear-queue request.
        pendingStopClearQueue = false
      }
      _queue.value = PlaybackQueueReducer.replace(_queue.value, items, currentIndex, isExplicitQueue, isM3u)
      if (_queue.value.currentItem?.audiobook != null) {
        _queue.value =
          PlaybackQueueReducer.setRepeatMode(
            PlaybackQueueReducer.setShuffleEnabled(_queue.value, false),
            RepeatMode.OFF,
          )
      }
      updateState { it.copy(currentItem = _queue.value.currentItem) }
    }
  }

  fun clearQueue() {
    videoBrightness.reset()
    replaceQueue(emptyList(), -1)
  }

  /**
   * Coordinate script mutations with foreground and detached UI transport actions on Main,
   * but never block that thread waiting for the native lock or write JNI properties on it.
   * A core observer token and the command's generation/revision prevent delayed mutations or
   * responses from crossing into another playback session.
   */
  private fun scheduleScriptQueueRequest(raw: String) {
    val observer = nativeObserver ?: return
    val deadline = SystemClock.elapsedRealtime() + SCRIPT_QUEUE_LOCK_TIMEOUT_MS
    fun publish(response: String) {
      nativeEvents.launch {
        nativeLock.withLock {
          if (!nativeCoreReady || nativeObserver !== observer) return@withLock
          // Clear only this request. A second script may have written a newer one already.
          if (ScriptQueueCommands.matchesRequest(MPVLib.getPropertyString(SCRIPT_QUEUE_REQUEST_PROPERTY), raw)) {
            MPVLib.setPropertyString(SCRIPT_QUEUE_REQUEST_PROPERTY, "")
          }
          MPVLib.setPropertyString(SCRIPT_QUEUE_RESPONSE_PROPERTY, response)
        }
      }
    }
    fun attempt() {
      if (!nativeLock.tryLock()) {
        if (SystemClock.elapsedRealtime() < deadline) {
          scriptQueueHandler.postDelayed({ attempt() }, 32L)
        } else {
          publish(ScriptQueueCommands.busyResponse(raw))
        }
        return
      }
      val outcome =
        try {
          if (!nativeCoreReady || nativeObserver !== observer) return
          val current = _state.value
          val restoringLoadedItem =
            current.phase == PlaybackPhase.LOADING && pendingPositionRestoreGeneration == current.generation
          val loadedEntryId = loadedPlaybackItem?.queueEntryId?.takeIf {
            loadedGeneration == current.generation &&
              current.activeGeneration == current.generation &&
              current.currentItem?.queueEntryId == it &&
              (current.phase in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) || restoringLoadedItem)
          }
          ScriptQueueCommands.execute(raw, _queue.value, current.generation, loadedEntryId).also { result ->
            // The selected/loaded file is unchanged. Do not replace the resolved playback item,
            // change its timeline or trigger a new native load; queue observers update the UI.
            result.updatedQueue?.let { _queue.value = it }
          }
        } finally {
          nativeLock.unlock()
        }
      publish(outcome.response)
    }
    scriptQueueHandler.post { attempt() }
  }

  /**
   * Upgrades queued items in place (matched by original URI) with backfilled metadata:
   * titles for every item, and the canonical local-path stable id for items that are not
   * current. Queue entry ids, current index, and shuffle order stay as they are, so the
   * backfill cannot reshuffle the queue; the current item's stable id is never touched,
   * so it cannot look like an item change to playback observers either. Returns true when
   * at least one item changed.
   */
  internal fun enrichQueueItemTitles(resolvedByUri: Map<String, ResolvedUriMetadata>): Boolean =
    nativeLock.withLock {
      val queue = _queue.value
      if (queue.items.isEmpty() || resolvedByUri.isEmpty()) return@withLock false
      var changed = false
      val items =
        queue.items.mapIndexed { index, item ->
          val metadata = resolvedByUri[item.originalUri]
          if (metadata == null) {
            item
          } else {
            val title =
              metadata.title?.takeIf { it.isNotBlank() }
                ?: metadata.localPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            val stableId =
              if (index != queue.currentIndex) {
                metadata.localPath?.let(PlaybackIdentity::forLocalPath) ?: item.stableId
              } else {
                item.stableId
              }
            if ((title != null && title != item.title) || stableId != item.stableId) {
              changed = true
              item.copy(title = title ?: item.title, stableId = stableId)
            } else {
              item
            }
          }
        }
      if (!changed) return@withLock false
      _queue.value = queue.copy(items = items)
      updateState { it.copy(currentItem = _queue.value.currentItem) }
      true
    }

  fun moveQueueItem(
    from: Int,
    to: Int,
  ): Boolean =
    nativeLock.withLock {
      if (_queue.value.items.any { it.audiobook != null }) return@withLock false
      val next = PlaybackQueueReducer.move(_queue.value, from, to) ?: return@withLock false
      _queue.value = next
      updateState { it.copy(currentItem = next.currentItem) }
      true
    }

  fun removeQueueItem(index: Int): Boolean =
    nativeLock.withLock {
      if (_queue.value.items.any { it.audiobook != null }) return@withLock false
      val next = PlaybackQueueReducer.remove(_queue.value, index) ?: return@withLock false
      _queue.value = next
      updateState { it.copy(currentItem = _queue.value.currentItem) }
      true
    }

  fun insertQueueItemsNext(items: List<PlaybackItem>): Boolean =
    nativeLock.withLock {
      if (_queue.value.items.any { it.audiobook != null } || items.any { it.audiobook != null }) return@withLock false
      val next = PlaybackQueueReducer.insertNext(_queue.value, items) ?: return@withLock false
      _queue.value = next
      updateState { it.copy(currentItem = next.currentItem) }
      true
    }

  fun appendQueueItems(items: List<PlaybackItem>): Boolean =
    nativeLock.withLock {
      if (_queue.value.items.any { it.audiobook != null } || items.any { it.audiobook != null }) return@withLock false
      val next = PlaybackQueueReducer.append(_queue.value, items) ?: return@withLock false
      _queue.value = next
      updateState { it.copy(currentItem = next.currentItem) }
      true
    }

  fun selectQueueItem(index: Int): PlaybackItem? =
    nativeLock.withLock {
      val next = PlaybackQueueReducer.select(_queue.value, index) ?: return@withLock null
      _queue.value = next
      updateState { it.copy(currentItem = next.currentItem) }
      next.currentItem
    }

  fun setRepeatMode(repeatMode: RepeatMode) {
    nativeLock.withLock {
      _queue.value =
        PlaybackQueueReducer.setRepeatMode(
          _queue.value,
          if (_queue.value.currentItem?.audiobook !=
            null
          ) {
            RepeatMode.OFF
          } else {
            repeatMode
          },
        )
    }
  }

  fun setShuffleEnabled(enabled: Boolean) {
    nativeLock.withLock {
      _queue.value =
        PlaybackQueueReducer.setShuffleEnabled(_queue.value, enabled && _queue.value.currentItem?.audiobook == null)
    }
  }

  internal fun cycleQueuePlaybackMode(): PlaybackQueueState? =
    nativeLock.withLock {
      val next = PlaybackQueueReducer.cyclePlaybackMode(_queue.value) ?: return@withLock null
      _queue.value = next
      next
    }

  // These are UI/MediaSession read-only queries. StateFlow publishes an immutable, coherent
  // snapshot of the queue; the reducer only examines that snapshot. Taking nativeLock here
  // can ANR the main thread during a slow network/disc open (see #928).
  // Mutations and queue selection remain serialized under nativeLock.
  fun hasNext(): Boolean = PlaybackQueueReducer.hasNext(_queue.value)

  fun hasPrevious(): Boolean = PlaybackQueueReducer.hasPrevious(_queue.value)

  fun selectNext(): PlaybackItem? =
    nativeLock.withLock {
      val next = PlaybackQueueReducer.next(_queue.value) ?: return@withLock null
      _queue.value = next
      updateState { it.copy(currentItem = next.currentItem) }
      next.currentItem
    }

  fun selectPrevious(): PlaybackItem? =
    nativeLock.withLock {
      val next = PlaybackQueueReducer.previous(_queue.value) ?: return@withLock null
      _queue.value = next
      updateState { it.copy(currentItem = next.currentItem) }
      next.currentItem
    }

  internal fun seekAudiobookTrack(
    bookId: Long,
    trackId: Long,
    positionMs: Long,
    expectedGeneration: Long,
    resumePlayback: Boolean = false,
  ): Boolean =
    nativeLock.withLock {
      val current = _state.value
      if (current.generation != expectedGeneration ||
        current.currentItem?.audiobook?.bookId != bookId ||
        current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
      ) {
        return@withLock false
      }
      val index = _queue.value.items.indexOfFirst { it.audiobook == AudiobookPlaybackInfo(bookId, trackId) }
      if (index < 0) return@withLock false
      val paused = !resumePlayback && (MPVLib.getPropertyBoolean("pause") ?: current.paused)
      val item = selectQueueItem(index) ?: return@withLock false
      if (load(item, initialPositionSeconds = positionMs.coerceAtLeast(0) / 1000.0) < 0) return@withLock false
      setPropertyBoolean("pause", paused)
      true
    }

  fun playQueueItem(index: Int): PlaybackItem? =
    nativeLock.withLock {
      // Unresolved torrent episodes need the player screen's streaming engine; loading the raw
      // magnet/torrent source into mpv would fail and desync the queue.
      if (_queue.value.items
          .getOrNull(index)
          ?.requiresTorrentResolution() == true
      ) {
        return@withLock null
      }
      val item = selectQueueItem(index) ?: return@withLock null
      load(item, resumeAudioPosition = true)
      item
    }

  fun playNext(): PlaybackItem? =
    nativeLock.withLock {
      if (PlaybackQueueReducer.peekNext(_queue.value)?.requiresTorrentResolution() == true) return@withLock null
      val item = selectNext() ?: return@withLock null
      item.takeIf { load(it) >= 0L }
    }

  fun playPrevious(): PlaybackItem? =
    nativeLock.withLock {
      if (PlaybackQueueReducer.peekPrevious(_queue.value)?.requiresTorrentResolution() == true) return@withLock null
      val item = selectPrevious() ?: return@withLock null
      item.takeIf { load(it) >= 0L }
    }

  internal fun playPopupVideo(
    next: Boolean,
    expectedGeneration: Long,
    expectedQueueEntryId: Long,
    startPositionSeconds: Double?,
  ): PlaybackItem? =
    nativeLock.withLock {
      if (!isCurrentGeneration(expectedGeneration)) return@withLock null
      val queue = _queue.value
      val selected = (if (next) PlaybackQueueReducer.next(queue) else PlaybackQueueReducer.previous(queue))
        ?: return@withLock null
      val item = selected.currentItem?.takeIf { it.queueEntryId == expectedQueueEntryId } ?: return@withLock null
      if (load(item, initialPositionSeconds = startPositionSeconds, startWhenLoaded = true) < 0L) return@withLock null
      _queue.value = selected
      item
    }

  fun load(
    item: PlaybackItem,
    restoreSavedPosition: Boolean = false,
    positionRestoreOverride: PlaybackPositionRestoreOverride? = null,
    initialPositionSeconds: Double? = null,
    resumeAudioPosition: Boolean = false,
    forceResumeAudioPosition: Boolean = false,
    flattenEditions: Boolean = false,
    startWhenLoaded: Boolean = false,
    commit: ((() -> Long) -> Long)? = null,
  ): Long {
    val preparationStartedAt = android.os.SystemClock.elapsedRealtime()
    PlaybackPerformanceTrace.mark("MEDIA_PREPARATION_START")
    // User-initiated audio opens pass resumeAudioPosition: the audio resume setting decides
    // whether to start from the saved position. Automatic advances leave it off and start at 0.
    // An explicit history/FAB resume also passes forceResumeAudioPosition, which overrides the
    // setting's kind gate for this one launched item (#1204).
    val effectiveInitialPosition =
      initialPositionSeconds
        ?: if (resumeAudioPosition) {
          runCatching {
            AudioResumePolicy.savedSongPositionSecondsBlocking(item, forceResumeAudioPosition)
          }.getOrNull()
        } else {
          null
        }
    val resolved =
      try {
        resolvePlayableUri(item)
      } finally {
        PlaybackPerformanceTrace.mark(
          "MEDIA_PREPARATION_END",
          "durationMs=${android.os.SystemClock.elapsedRealtime() - preparationStartedAt}",
        )
      }
    // Background queue advances can precede the asynchronous URI metadata warm-up too.
    // Only an unresolved descriptor-backed content item needs this single display-name query;
    // resolve it before taking the native lock and preserve the queue entry's identity.
    val loadItem =
      if (resolved.uri.startsWith("fd://", ignoreCase = true) &&
        playbackLoadTitle(item.title, null) == null &&
        item.originalUri.startsWith("content://", ignoreCase = true)
      ) {
        val displayName =
          MediaUriResolutionCache.get(item.originalUri)?.title?.takeIf { it.isNotBlank() }
            ?: runCatching {
              applicationContext?.contentResolver
                ?.query(Uri.parse(item.originalUri), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull()
        item.copy(title = playbackLoadTitle(item.title, displayName))
      } else {
        item
      }
    val cueSheet = cueSheetFor(item)
    return try {
      var previous: NetworkStreamRegistration? = null
      var previousAuxiliary = emptyList<NetworkStreamRegistration>()
      val performCommit = {
        nativeLock.withLock {
          val generation =
            load(
              playableUri = resolved.uri,
              item = loadItem,
              restoreSavedPosition = restoreSavedPosition,
              positionRestoreOverride = positionRestoreOverride,
              initialPositionSeconds = effectiveInitialPosition,
              flattenEditions = flattenEditions,
              startWhenLoaded = startWhenLoaded,
              cueSheet = cueSheet,
            )
          if (generation >= 0L) {
            previous = activeNetworkStream
            activeNetworkStream = resolved.registration
            previousAuxiliary = auxiliaryNetworkStreams.values.toList()
            auxiliaryNetworkStreams.clear()
          }
          generation
        }
      }
      val generation = commit?.invoke(performCommit) ?: performCommit()
      if (generation < 0L) {
        resolved.registration?.let(::releaseNetworkStream)
        generation
      } else {
        val previousRegistration = previous
        if (previousRegistration != null && previousRegistration != resolved.registration) {
          releaseNetworkStream(previousRegistration)
        }
        previousAuxiliary.forEach(::releaseNetworkStream)
        generation
      }
    } catch (error: Throwable) {
      resolved.registration?.let(::releaseNetworkStream)
      throw error
    }
  }

  // Apply the actual native limit rather than just limiting the music player's UI: the core
  // and its software volume survive transitions, including background queue advances.
  private fun applyAudioVolumeLimitLocked(audioOnly: Boolean) {
    if (!audioOnly) {
      audioVolumeLimit.leaveAudio()?.let { MPVLib.setPropertyDouble("volume-max", it) }
      return
    }
    val currentMax = MPVLib.getPropertyDouble("volume-max") ?: (100 + audioPreferences.volumeBoostCap.get()).toDouble()
    val limit = audioVolumeLimit.enterAudio(currentMax)
    if (currentMax != limit) MPVLib.setPropertyDouble("volume-max", limit)
    if ((MPVLib.getPropertyDouble("volume") ?: 0.0) > limit) MPVLib.setPropertyDouble("volume", limit)
  }

  private fun loadedItemIsAudioOnlyLocked(item: PlaybackItem?): Boolean {
    // Once loaded, actual tracks take precedence over extensions/MIME hints. A video played
    // with vid=no still has its video track; a music file's artwork is not a video track.
    val tracks = 0 until (MPVLib.getPropertyInt("track-list/count") ?: 0)
    if (tracks.any {
        MPVLib.getPropertyString("track-list/$it/type") == "video" &&
          MPVLib.getPropertyBoolean("track-list/$it/albumart") != true &&
          MPVLib.getPropertyBoolean("track-list/$it/image") != true
      }
    ) return false
    if (tracks.any { MPVLib.getPropertyString("track-list/$it/type") == "audio" }) return true
    return item?.declaredMediaKind() == DeclaredPlaybackMediaKind.AUDIO
  }

  private fun enforceAudioVolumeLimit(): Boolean =
    withCore(false) {
      if (!audioVolumeLimit.isAudio) return@withCore false
      applyAudioVolumeLimitLocked(true)
      true
    }

  private fun load(
    playableUri: String,
    item: PlaybackItem? = null,
    restoreSavedPosition: Boolean = false,
    positionRestoreOverride: PlaybackPositionRestoreOverride? = null,
    initialPositionSeconds: Double? = null,
    flattenEditions: Boolean = false,
    startWhenLoaded: Boolean = false,
    cueSheet: File? = null,
  ): Long {
    val smbPath =
      item?.networkSource?.let { source ->
        try {
          val conn =
            kotlinx.coroutines.runBlocking {
              org.koin.java.KoinJavaComponent
                .get<app.gyrolet.mpvrx.repository.NetworkRepository>(
                  app.gyrolet.mpvrx.repository.NetworkRepository::class.java,
                ).getConnectionById(source.connectionId)
            }
          if (conn != null && conn.protocol != app.gyrolet.mpvrx.domain.network.NetworkProtocol.DLNA) {
            val host = conn.host
            val filePath = source.relativePath.removePrefix("/")
            "smb://$host/${conn.path.trim('/')}/$filePath"
          } else {
            null
          }
        } catch (_: Exception) {
          null
        }
      }
    return withCore(default = -1L) {
      if (_state.value.phase == PlaybackPhase.STOPPING) return@withCore -1L
      applyStreamingOptionsLocked(playableUri)
      AudiobookPlayback.capture()
      val resolvedItem = item ?: PlaybackItem.fromUri(playableUri)
      loadedPlaybackItem = null
      if (resolvedItem.audiobook != null) AudiobookPlayback.ensureStarted()
      if (resolvedItem.audiobook == null && speedBeforeAudiobook != null) {
        if (!MpvConfigOverridePolicy.isOwnedByMpvConf(
            "speed",
          )
        ) {
          MPVLib.setPropertyDouble("speed", speedBeforeAudiobook!!.toDouble())
          propFloat.emit("speed", speedBeforeAudiobook!!)
        }
        speedBeforeAudiobook = null
      }
      val videoSelection = resolvedItem.videoSelection()
      // MediaCodec needs a valid native window when the video decoder is created. The optimized
      // startup path can issue loadfile before SurfaceView.surfaceCreated, so defer video-track
      // selection until bindSurface has activated the native window and video output.
      val selectVideoForNewFile = videoSelection == PlaybackVideoSelection.IMMEDIATE
      val deferVideoSelectionUntilSurface =
        selectVideoForNewFile && !rendererOutputReady
      // A hardware decoder that flushes during its CSD window (SPS/PPS still in flight) can
      // permanently wedge MediaTek Codec2 ("CSD work not found" → pipelineFull). The load-time
      // resume seek (start=) triggers exactly that flush. Defer the video track until after the
      // seek completes so the decoder initialises at the correct position with no flush race.
      val deferVideoSelectionUntilSeek =
        selectVideoForNewFile &&
          initialPositionSeconds != null &&
          !"no".equals(MPVLib.getPropertyString("hwdec")?.trim(), ignoreCase = true)
      val deferVideoSelection = deferVideoSelectionUntilSurface || deferVideoSelectionUntilSeek
      // MPV's ytdl_hook checks options/vid during extraction. Passing vid=no while the
      // Surface is pending makes yt-dlp request bestaudio only; restoring vid later cannot
      // recover the video formats that were never extracted. Preserve video selection for
      // yt-dlp URLs, but keep decoder/surface deferral for ordinary local and direct streams.
      val ytdlVideoRequiresSelection =
        selectVideoForNewFile &&
          app.gyrolet.mpvrx.ui.player.ytdlp.YtdlpManager
            .requiresYtdlp(playableUri)

      // An OUTPUT Ambient shader bakes the previous video's aspect ratio into its GLSL. Because the
      // libmpv core outlives PlayerActivity, a late/cancelled Ambient job can otherwise poison the
      // next file even when the UI preference is OFF. Start every replacement load from a clean,
      // identity-scaled shader state; an enabled Ambient mode will re-append after FILE_LOADED.
      clearAmbientShadersLocked(resetDesired = true)

      // A saved video-track id belongs to the outgoing file only. Never carry it into a new load.
      suspendedVideoTrack = null
      pausedSurfacePosition = null
      desiredPaused = positionRestoreOverride?.paused ?: false
      val initialPosition = initialPositionSeconds?.takeIf { it.isFinite() && it > 0.0 }

      // The end of the song that just ended still plays: mpv held it back for --audio-crossfade-next
      // and crossfades it into this song, so this transition is neither muted nor paused. (Once
      // that end has played out, keep-open pauses.)
      val continuesCrossfade =
        crossfadeIntoNextLoad &&
          resolvedItem.audiobook == null &&
          resolvedItem.isDefinitelyAudioOnly() &&
          positionRestoreOverride == null &&
          initialPosition == null &&
          MPVLib.getPropertyBoolean("eof-reached") == true &&
          MPVLib.getPropertyBoolean("pause") == false

      // Keep replacement/startup audio muted until mpv has restarted cleanly. FILE_LOADED can be
      // followed by saved-position and audio-track restoration; without this guard tiny fragments
      // from the pre-restore timeline can reach AudioTrack and sound like a glitch/warble.
      if (!continuesCrossfade) beginPlaybackTransitionAudioGuardLocked(canRestore = true)
      // Known audio is clamped before loadfile, while unresolved streams are checked before
      // unmuting FILE_LOADED. Do not infer audio from vid=no (which also occurs for PiP/surfaces).
      when (resolvedItem.declaredMediaKind()) {
        DeclaredPlaybackMediaKind.AUDIO -> applyAudioVolumeLimitLocked(true)
        DeclaredPlaybackMediaKind.VIDEO -> applyAudioVolumeLimitLocked(false)
        DeclaredPlaybackMediaKind.UNKNOWN -> Unit
      }

      val generation = _state.value.generation + 1L
      startWhenLoadedGeneration = generation.takeIf { startWhenLoaded }
      _sleepAtSongEnd.value = false
      sleepTimerEofGeneration = null
      pendingPositionRestoreGeneration =
        generation.takeIf {
          positionRestoreOverride != null || (restoreSavedPosition && !resolvedItem.isDefinitelyAudioOnly())
        } ?: 0L
      pendingPositionRestoreOverride = positionRestoreOverride?.let { generation to it }
      initialPositionGeneration = generation.takeIf { initialPosition != null } ?: 0L
      requestedStartPositionSeconds = initialPosition ?: 0.0
      val holdForPositionRestore = pendingPositionRestoreGeneration == generation
      deferredVideoSelectionGeneration =
        generation.takeIf { deferVideoSelection }
      deferredVideoSelectionAwaitingSeekGeneration =
        generation.takeIf { deferVideoSelectionUntilSeek } ?: 0L
      propString.clearMatching(::isFileMetadataProperty)
      updateState {
        it.copy(
          phase = PlaybackPhase.LOADING,
          generation = generation,
          paused = holdForPositionRestore || desiredPaused,
          currentItem = resolvedItem,
          error = null,
          youtubeAuthenticationRequired = false,
          playbackStartedAtMs = null,
        )
      }
      clearFileScopedPropertiesLocked()
      propString.emit("media-title", resolvedItem.title?.takeIf { it.isNotBlank() })
      // URL-specific headers are request metadata, not a global mpv preference. Always apply the
      // media UA, then restore the post-mpv.conf default for a headerless item. Both writes are
      // skipped when the value already matches what is applied, so a local file after another
      // local file costs nothing while a headerless item still gets the default back.
      val requestHeaders = resolveHttpHeaders(resolvedItem.playableUri, resolvedItem.headers)
      val userAgent = PlaybackHttpHeaders.userAgent(requestHeaders) ?: defaultUserAgent.orEmpty()
      if (userAgent != appliedUserAgent) {
        MPVLib.setPropertyString("user-agent", userAgent)
        appliedUserAgent = userAgent
      }
      // http-header-fields is a core-wide mpv property. Reset it to the mpv.conf default
      // when the incoming item has no headers; otherwise a previous stream's Referer,
      // Authorization, or Cookie can leak into an unrelated media request.
      val nextHttpHeaders =
        if (resolvedItem.headers.isEmpty() && !HttpUtils.isNetworkStream(Uri.parse(resolvedItem.playableUri))) {
          defaultHttpHeaderFields.orEmpty()
        } else {
          PlaybackHttpHeaders.toMpvHeaderFields(requestHeaders)
        }
      if (nextHttpHeaders != appliedHttpHeaderFields) {
        MPVLib.setPropertyString("http-header-fields", nextHttpHeaders)
        appliedHttpHeaderFields = nextHttpHeaders
      }
      // The next content descriptor no longer contains the filename; bind its title to the
      // same file-specific loadfile options, not a global option written by another generation.
      appFileMediaTitle =
        descriptorLoadTitle(
          playableUri,
          resolvedItem.title,
          configuredMediaTitle,
          MpvConfigOverridePolicy.isOwnedByMpvConf("force-media-title"),
        )
      MPVLib.setPropertyString("user-data/mpvrx/original-path", smbPath ?: resolvedItem.originalUri)

      if (!rendererOutputReady) {
        MPVLib.setPropertyString("vo", "null")
        MPVLib.setPropertyString("force-window", "no")
      }

      // The outgoing picture stays on the Surface until the next file's first frame. An audio or
      // unidentified item may never deliver one, so it gets the normal blank reset instead.
      if (FongMiMpv.isBuildSupported && !MpvConfigOverridePolicy.isOwnedByMpvConf("android-keep-video-frame")) {
        val keepFrame =
          playerPreferences.keepVideoFrameBetweenFiles.get() &&
            resolvedItem.declaredMediaKind() == DeclaredPlaybackMediaKind.VIDEO
        MPVLib.setPropertyString("android-keep-video-frame", if (keepFrame) "yes" else "no")
      }

      // Disable the outgoing track only once this replacement request owns the native lock. Doing
      // it during asynchronous URI preparation can blank playback even when that work is cancelled.
      MPVLib.setPropertyString("vid", "no")
      restoreDecoderAvailabilityForNewFileLocked()

      val loadOptions =
        buildList {
          appFileMediaTitle?.let { add("force-media-title=%${it.toByteArray(Charsets.UTF_8).size}%$it") }
          if (!continuesCrossfade) add("pause=yes")
          add(
            if (selectVideoForNewFile &&
              (!deferVideoSelection || ytdlVideoRequiresSelection)
            ) {
              "vid=auto"
            } else {
              "vid=no"
            },
          )
          initialPosition?.let { add("start=$it") }
          cueSheet?.path?.let { add("chapters-file=%${it.toByteArray().size}%$it") }
          // Keep ordinary files on mpv's fast path. Only files with no indexed duration need
          // bounded stream probing; loadfile scopes these options to the current file.
          if (shouldProbeMissingDuration(resolvedItem, playableUri)) {
            add("demuxer-lavf-probe-info=yes")
            add("demuxer-lavf-probesize=4MiB")
            add("demuxer-lavf-analyzeduration=5")
          }
          // Keep Matroska hardware decoding off demux_mkv's H264 probe flush, which wedges
          // MediaTek Codec2 into an ANR; see MatroskaDemuxerRouting.
          if (
            MatroskaDemuxerRouting.shouldForceLavf(
              item = resolvedItem,
              loadUri = playableUri,
              hwdecSetting = MPVLib.getPropertyString("hwdec"),
              mpvConfText = advancedPreferences.mpvConf.get(),
            )
          ) {
            add("demuxer=lavf")
          }
          if (flattenEditions && !MpvConfigOverridePolicy.isOwnedByMpvConf("flatten-editions")) {
            add("flatten-editions=yes")
          }
          // mpv only recognises disc images by a URI ending in .iso.
          if (FongMiMpv.isBuildSupported && resolvedItem.isIsoWithoutIsoUri(playableUri)) add("force-iso=yes")
        }.joinToString(",")
      PlaybackPerformanceTrace.mark("LOADFILE_SENT", "generation=$generation")
      MPVLib.command("loadfile", playableUri, "replace", "-1", loadOptions)
      propBoolean.emit("pause", holdForPositionRestore || desiredPaused)
      generation
    }
  }

  /** Publishes a terminal UI state when a load never produces a native completion event. */
  fun reportLoadTimeout(
    expectedGeneration: Long,
    message: String,
  ): Boolean =
    nativeLock.withLock {
      val current = _state.value
      if (!initialized ||
        current.generation != expectedGeneration ||
        current.phase !in setOf(PlaybackPhase.LOADING, PlaybackPhase.ERROR)
      ) {
        return@withLock false
      }
      desiredPaused = true
      updateState { it.copy(phase = PlaybackPhase.ERROR, paused = true, error = message) }
      propBoolean.emit("pause", true)
      clearFileScopedPropertiesLocked()
      true
    }

  fun isCurrentGeneration(generation: Long): Boolean = generation > 0L && _state.value.generation == generation

  fun isPositionRestorePending(generation: Long): Boolean =
    nativeLock.withLock {
      generation > 0L && pendingPositionRestoreGeneration == generation
    }

  fun positionRestoreOverride(generation: Long): PlaybackPositionRestoreOverride? =
    nativeLock.withLock {
      pendingPositionRestoreOverride?.takeIf { it.first == generation }?.second
    }

  fun wasInitialPositionApplied(generation: Long): Boolean =
    nativeLock.withLock {
      generation > 0L && initialPositionGeneration == generation
    }

  /** The `start=` position this load asked mpv for, or null when none was requested. */
  fun requestedStartSeconds(generation: Long): Double? =
    nativeLock.withLock {
      requestedStartPositionSeconds.takeIf { generation > 0L && initialPositionGeneration == generation && it > 0.0 }
    }

  fun completePositionRestore(generation: Long) {
    nativeLock.withLock {
      // The initial seek is done (or not needed); release the video-track deferral gate.
      if (deferredVideoSelectionAwaitingSeekGeneration == generation) {
        deferredVideoSelectionAwaitingSeekGeneration = 0L
      }
      if (pendingPositionRestoreGeneration != generation) {
        applyDeferredVideoSelectionLocked()
        return@withLock
      }
      pendingPositionRestoreGeneration = 0L
      if (pendingPositionRestoreOverride?.first == generation) pendingPositionRestoreOverride = null
      if (initialPositionGeneration == generation) initialPositionGeneration = 0L
      val current = _state.value
      if (current.generation != generation ||
        loadedGeneration != generation ||
        current.phase != PlaybackPhase.LOADING
      ) {
        return@withLock
      }

      // Select the video track before unpausing so the decoder starts at the seeked position
      // rather than racing the resume seek inside its CSD window.
      restoreSuspendedVideoTrackLocked(completingPositionRestore = true)
      applyDeferredVideoSelectionLocked()
      MPVLib.setPropertyBoolean("pause", desiredPaused)
      updateState {
        it.copy(
          phase = if (it.phase == PlaybackPhase.BACKGROUND) PlaybackPhase.BACKGROUND else PlaybackPhase.READY,
          paused = desiredPaused,
          error = null,
        )
      }
      applyAutoEqLocked()
      publishTimelinePropertiesLocked()
      propBoolean.emit("pause", desiredPaused)
      refreshBufferingState()
    }
  }

  fun addObserver(observer: MPVLib.EventObserver) {
    observers += observer
  }

  fun removeObserver(observer: MPVLib.EventObserver) {
    observers -= observer
  }

  fun command(vararg command: String) {
    if (MpvConfigOverridePolicy.shouldSuppress(command)) return
    withCore(Unit) {
      val preparedCommand = prepareSeekCommandLocked(command)
      if (handleAmbientShaderCommandLocked(preparedCommand)) return@withCore
      MPVLib.command(*preparedCommand)
    }
  }

  /** Executes a media-specific command only while its load generation is still current. */
  fun commandForGeneration(
    expectedGeneration: Long,
    vararg command: String,
  ): Boolean = commandForGenerationIf(expectedGeneration, { true }, *command)

  /**
   * [commandForGeneration] for a request that a newer one can replace. [isCurrent] runs under the
   * native lock, so a command another thread issues after replacing the request always lands last.
   */
  fun commandForGenerationIf(
    expectedGeneration: Long,
    isCurrent: () -> Boolean,
    vararg command: String,
  ): Boolean =
    nativeLock.withLock {
      if (!initialized || _state.value.generation != expectedGeneration || !isCurrent()) return@withLock false
      if (MpvConfigOverridePolicy.shouldSuppress(command)) return@withLock true
      val preparedCommand = prepareSeekCommandLocked(command)
      if (!handleAmbientShaderCommandLocked(preparedCommand)) MPVLib.command(*preparedCommand)
      true
    }

  /**
   * Adds an external subtitle and reports whether mpv actually created a track for it.
   *
   * [command] cannot report `sub-add` failures, but the command runs synchronously: a file mpv
   * rejects leaves the subtitle track list unchanged. Callers use this to retry with a repaired
   * copy instead of failing silently. With [expectedGeneration] the add is dropped when the
   * media changed in the meantime.
   */
  fun addSubtitleTrack(
    path: String,
    flag: String,
    title: String? = null,
    expectedGeneration: Long? = null,
  ): Boolean =
    nativeLock.withLock {
      if (!initialized || !nativeCoreReady) return@withLock false
      if (expectedGeneration != null && _state.value.generation != expectedGeneration) return@withLock false
      val command = if (title == null) arrayOf("sub-add", path, flag) else arrayOf("sub-add", path, flag, title)
      if (MpvConfigOverridePolicy.shouldSuppress(command)) return@withLock true
      val before = subtitleTrackCountLocked()
      val prepared = prepareSeekCommandLocked(command)
      if (!handleAmbientShaderCommandLocked(prepared)) MPVLib.command(*prepared)
      subtitleTrackCountLocked() > before
    }

  private fun subtitleTrackCountLocked(): Int =
    (0 until (MPVLib.getPropertyInt("track-list/count") ?: 0)).count {
      MPVLib.getPropertyString("track-list/$it/type") == "sub"
    }

  /** Restored/discovered audio is deduplicated and attached under the same native lock. */
  internal fun addExternalAudioForGeneration(
    expectedGeneration: Long,
    path: String,
    title: String?,
    matchesExisting: (String) -> Boolean,
  ): Boolean =
    withReadyCore(false) {
      val current = _state.value
      val loadedItem = loadedPlaybackItem ?: return@withReadyCore false
      // FILE_LOADED has run for this generation; a pending saved-position restore only keeps the
      // phase at LOADING while the Activity re-adds the file's saved external audio.
      val restoringLoadedFile =
        current.phase == PlaybackPhase.LOADING && pendingPositionRestoreGeneration == expectedGeneration
      if (expectedGeneration <= 0L ||
        loadedGeneration != expectedGeneration ||
        current.generation != expectedGeneration ||
        current.currentItem?.queueEntryId != loadedItem.queueEntryId ||
        (current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) && !restoringLoadedFile)
      ) {
        return@withReadyCore false
      }
      for (index in 0 until (MPVLib.getPropertyInt("track-list/count") ?: 0)) {
        if (MPVLib.getPropertyString("track-list/$index/type") != "audio") continue
        val existing = MPVLib.getPropertyString("track-list/$index/external-filename") ?: continue
        if (matchesExisting(existing)) return@withReadyCore true
      }
      if (title == null) {
        MPVLib.command("audio-add", path, "auto")
      } else {
        MPVLib.command("audio-add", path, "auto", title)
      }
      true
    }

  fun commandNode(vararg command: String): MPVNode? =
    withCore(null) {
      if (MpvConfigOverridePolicy.shouldSuppress(command)) return@withCore null
      val preparedCommand = prepareSeekCommandLocked(command)
      if (handleAmbientShaderCommandLocked(preparedCommand)) return@withCore null
      // Native call must stay under nativeLock: releasing it between prepare and execute let a
      // concurrent core destroy/recreate free the handle underneath mpv_command_node (#1134).
      MPVLib.commandNode(*preparedCommand)
    }

  /** 0 = Off, 1..7 = stats.lua pages, 8 = Console, 9 = mpv's keyboard-only page 0. */
  fun setStatisticsPage(page: Int) {
    require(page in 0..9) { "Invalid statistics page: $page" }
    val revision =
      synchronized(statisticsStateLock) {
        statisticsSelectionRequested = true
        statisticsRevision += 1
        advancedPreferences.enabledStatisticsPage.set(page)
        statisticsRevision
      }
    // Native property writes can wait for mpv, but the tap and Off feedback must not.
    statisticsCommands.launch {
      withReadyCore(Unit) {
        val current = synchronized(statisticsStateLock) { revision == statisticsRevision }
        if (current) MPVLib.setPropertyString(STATISTICS_REQUEST_PROPERTY, "$revision:$page")
      }
    }
  }

  /** Restore once per core; media changes and Activity re-entry must not reopen an overlay. */
  fun restoreStatisticsPage() =
    synchronized(statisticsStateLock) {
      if (!statisticsSelectionRequested) {
        val saved = advancedPreferences.enabledStatisticsPage.get()
        if (saved !in 0..9) Log.w(TAG, "Discarding invalid saved statistics page: $saved")
        setStatisticsPage(if (saved in 1..7 || saved == 9) saved else 0)
      }
    }

  private fun resetStatisticsState() =
    synchronized(statisticsStateLock) {
      statisticsLocalizedContext = null
      statisticsDiagnosticsJob?.cancel()
      statisticsDiagnosticsJob = null
      statisticsRevision += 1
      statisticsSelectionRequested = false
      visibleStatisticsPageState.value = 0
    }

  private fun beginSessionBatteryMeasurementLocked(generation: Long) {
    if (sessionBatteryGeneration == generation) return
    clearSessionBatteryMeasurementLocked()
    sessionBatteryGeneration = generation
    val context = checkNotNull(applicationContext) { "Battery measurement requires an initialized application context" }
    val core = nativeObserver
    sessionBatteryBaselineJob =
      statisticsDiagnostics.launch {
        val reading =
          try {
            readSessionBatteryReading(context)
          } catch (error: SecurityException) {
            Log.w(TAG, "Battery measurement access was denied", error)
            SessionBatteryReading(null, null, null)
          }
        nativeLock.withLock {
          if (isActive &&
            nativeObserver === core &&
            _state.value.generation == generation &&
            _state.value.phase != PlaybackPhase.STOPPING
          ) {
            sessionBatteryBaseline = reading
          }
        }
      }
  }

  private fun clearSessionBatteryMeasurementLocked() {
    sessionBatteryBaselineJob?.cancel()
    sessionBatteryBaselineJob = null
    sessionBatteryBaseline = null
    sessionBatteryGeneration = 0L
  }

  internal fun readSessionBatteryBaseline(generation: Long): SessionBatteryReading? =
    nativeLock.withLock {
      sessionBatteryBaseline.takeIf {
        generation == sessionBatteryGeneration && generation == _state.value.generation
      }
    }

  private fun onStatisticsState(value: String) {
    val parts = value.split(':', limit = 2)
    val revision = parts.getOrNull(0)?.toLongOrNull()
    val page = parts.getOrNull(1)?.toIntOrNull()
    if (revision == null || page == null || page !in 0..9) {
      Log.w(TAG, "Invalid statistics state from mpv: $value")
      return
    }
    synchronized(statisticsStateLock) {
      if (!statisticsSelectionRequested || revision != statisticsRevision) return
      visibleStatisticsPageState.value = page
      advancedPreferences.enabledStatisticsPage.set(page)
      updateStatisticsDiagnostics(page)
    }
  }

  fun scrollStatisticsPage(lines: Int) {
    if (lines == 0) return
    val revision = synchronized(statisticsStateLock) { statisticsRevision }
    statisticsCommands.launch {
      withReadyCore(Unit) {
        val current = synchronized(statisticsStateLock) { revision == statisticsRevision }
        val page = visibleStatisticsPageState.value
        if (current && page in scrollableStatisticsPages && advancedPreferences.enabledStatisticsPage.get() == page) {
          MPVLib.command("script-message", "mpvrx-stats-scroll", lines.coerceIn(-100, 100).toString())
        }
      }
    }
  }

  internal fun updateStatisticsLanguage(
    context: Context,
    locales: LocaleListCompat = AppCompatDelegate.getApplicationLocales(),
  ) = withReadyCore(Unit) {
    val localized = StatisticsTranslations.localizedContext(context, locales)
    if (localized.resources.configuration.locales == statisticsLocalizedContext?.resources?.configuration?.locales) {
      return@withReadyCore
    }
    MPVLib.setPropertyString(STATISTICS_LANGUAGE_PROPERTY, StatisticsTranslations.payload(localized))
    statisticsLocalizedContext = localized
  }

  private fun updateStatisticsDiagnostics(page: Int) {
    if (page != 7) {
      statisticsDiagnosticsJob?.cancel()
      statisticsDiagnosticsJob = null
    } else if (statisticsDiagnosticsJob?.isActive != true) {
      val context = checkNotNull(applicationContext) { "Statistics require an initialized application context" }
      val core = nativeObserver
      statisticsDiagnosticsJob =
        statisticsDiagnostics.launch {
          val diagnostics = StatisticsDiagnostics(playerPreferences, decoderPreferences)
          while (isActive &&
            visibleStatisticsPageState.value == 7 &&
            advancedPreferences.enabledStatisticsPage.get() == 7
          ) {
            val state = _state.value
            val sample = diagnostics.sample(state, statisticsLocalizedContext ?: context).toString()
            withReadyCore(Unit) {
              if (isActive &&
                nativeObserver === core &&
                _state.value.generation == state.generation &&
                visibleStatisticsPageState.value == 7 &&
                advancedPreferences.enabledStatisticsPage.get() == 7
              ) {
                MPVLib.setPropertyString(STATISTICS_ANDROID_PROPERTY, sample)
              }
            }
            delay(if (state.paused) 2_000L else 1_000L)
          }
        }
    }
  }

  internal fun removeVideoFilter(label: String) {
    val removal = arrayOf("vf", "remove", "@$label")
    if (MpvConfigOverridePolicy.shouldSuppress(removal)) return
    withCore(Unit) {
      val filters = MPVLib.getPropertyNode("vf")?.toObject<List<JsonObject>>(Json).orEmpty()
      if (filters.any { (it["label"] as? JsonPrimitive)?.content == label }) {
        MPVLib.command(*removal)
      }
    }
  }

  /** Shared runtime path for the real Decoder preferences page and the existing debanding controls. */
  internal fun applyDebanding(mode: Debanding) =
    withReadyCore(Unit) {
      setOptionString("deband", if (mode == Debanding.GPU) "yes" else "no")
      removeVideoFilter("deband")
      if (mode == Debanding.CPU) command("vf", "add", "@deband:gradfun=radius=12")
    }

  fun observeProperty(
    property: String,
    format: Int,
  ) = registerPropertyFlow(property, format) {}

  /** First-time Flow subscriptions may originate inside Compose during a native codec stall.
   * Never wait for nativeLock on Main just to register an observer or seed its cached value.
   * Core initialization and re-observation already own the lock and remain synchronous.
   */
  private fun registerPropertyFlow(
    property: String,
    format: Int,
    seed: () -> Unit,
  ) {
    fun register() = withCore(Unit, allowInitializing = true) {
      if (observedProperties.add(property to format)) MPVLib.observeProperty(property, format)
      if (nativeCoreReady) seed()
    }
    dispatchPropertyRegistration(
      onMain = Looper.myLooper() === Looper.getMainLooper(),
      ownsNativeLock = nativeLock.isHeldByCurrentThread,
      enqueue = { action -> nativeEvents.launch { action() } },
      register = ::register,
    )
  }

  fun setOptionString(
    name: String,
    value: String,
  ): Int {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf(name)) return 0
    return withCore(-1, allowInitializing = true) {
      val result = setNativeOptionLocked(name, value)
      if (nativeCoreReady && name == "user-agent" && result >= 0) {
        // A refreshed yt-dlp preference is the new default. Per-item headers in load()
        // must restore that value, not the preference captured at the first core startup.
        defaultUserAgent = value
        appliedUserAgent = value
      }
      result
    }
  }

  /**
   * Applies an app-owned integration prerequisite even when a broad mpv.conf ownership group is
   * selected. Use this only for infrastructure required to connect a bundled component to libmpv,
   * never for a user-facing playback preference.
   */
  fun setIntegrationOptionString(
    name: String,
    value: String,
  ): Int = withCore(-1, allowInitializing = true) { setNativeOptionLocked(name, value) }

  private fun setNativeOptionLocked(
    name: String,
    value: String,
  ): Int {
    if (!nativeCoreReady) return MPVLib.setOptionString(name, value)
    if (name == "hwdec" && decoderModeFailedLocked(value)) return 0
    if (deferDetachedDecoderOptionLocked(name, value)) return 0
    // List-operation suffixes are option syntax, not property names. In particular,
    // ytdl_hook must receive its bundled executable path when refreshing a live core.
    if (name == "script-opts-append" || name == "ytdl-raw-options-append") {
      MPVLib.command("change-list", name.removeSuffix("-append"), "append", value)
    } else {
      MPVLib.setPropertyString(name, value)
    }
    return 0
  }

  fun getPropertyInt(property: String): Int? {
    cachedPropertyOnMain(propInt, property)?.let { return it }
    return readProperty(property) { MPVLib.getPropertyInt(property) }
  }

  // mpvlib's getPropertyLong delegates through Int; string conversion preserves all 64 bits.
  fun getPropertyLong(property: String): Long? {
    cachedPropertyOnMain(propLong, property)?.let { return it }
    return readProperty(property) { MPVLib.getPropertyString(property)?.toLongOrNull() }
  }

  fun setPropertyInt(
    property: String,
    value: Int,
  ) {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf(property)) return
    withCore(Unit) {
      if (property in AUDIO_SUBTITLE_TRACK_PROPERTIES && MPVLib.getPropertyString(property)?.toIntOrNull() == value) {
        return@withCore
      }
      if (property in PAUSED_SURFACE_POSITION_PROPERTIES) {
        pausedSurfacePosition = null
        ++pictureRecoveryRevision
      }
      if (property in PLAYBACK_POSITION_PROPERTIES) completedPlaybackGeneration = null
      if (property == "vid") {
        onExplicitVideoSelectionLocked(value.toString())
        suspendedVideoTrack = null
        deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
        if (value > 0 && !rendererOutputReady && loadedGeneration == _state.value.generation) {
          suspendedVideoTrack = SuspendedVideoTrack(value, _state.value.generation)
          return@withCore
        }
      }
      MPVLib.setPropertyInt(property, if (property == "volume" && audioVolumeLimit.isAudio) value.coerceAtMost(100) else value)
    }
  }

  internal fun selectVideoTracks(
    expectedGeneration: Long,
    videoTrackId: Int,
    audioTrackId: Int?,
  ) {
    nativeLock.withLock {
      val current = _state.value
      if (!initialized ||
        current.generation != expectedGeneration ||
        loadedGeneration != expectedGeneration ||
        current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
        MpvConfigOverridePolicy.isOwnedByMpvConf("vid")
      ) {
        return@withLock
      }

      val audioEnabled = MPVLib.getPropertyString("aid") != "no"
      setPropertyInt("vid", videoTrackId)
      if (audioEnabled && audioTrackId != null) setPropertyInt("aid", audioTrackId)
    }
  }

  /**
   * Switches the active HLS variant / MPEG-TS program on mpv 0.42+, where variants are exposed as
   * editions instead of video tracks. mpv restarts the demuxer at the current playback position for
   * live inputs, so this is the supported way to change adaptive quality without reloading the URL.
   */
  internal fun selectEdition(
    expectedGeneration: Long,
    editionIndex: Int,
  ) {
    nativeLock.withLock {
      val current = _state.value
      if (!initialized ||
        current.generation != expectedGeneration ||
        loadedGeneration != expectedGeneration ||
        current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
        MpvConfigOverridePolicy.isOwnedByMpvConf("edition")
      ) {
        return@withLock
      }
      pausedSurfacePosition = null
      ++pictureRecoveryRevision
      MPVLib.setPropertyInt("edition", editionIndex)
    }
  }

  fun getPropertyDouble(property: String): Double? {
    if (property !in ambientTransformProperties) {
      cachedPropertyOnMain(propDouble, property)?.let { return it }
    }
    return readProperty(property) {
      ambientVideoTransform?.get(property) ?: MPVLib.getPropertyDouble(property)
    }
  }

  fun setPropertyDouble(
    property: String,
    value: Double,
  ) {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf(property)) return
    // Speed writes re-trim the audio queue in the native core; skip no-op
    // writes (e.g. slider drags re-emitting the current value).
    if (property == "speed" &&
      getCachedPropertyFloat(property)?.let { kotlin.math.abs(it - value.toFloat()) <= 0.001f } == true
    ) {
      return
    }
    withCore(Unit) {
      if (property in ambientTransformProperties && ambientVideoTransform != null) {
        ambientVideoTransform!![property] = value
        return@withCore
      }
      if (property in PAUSED_SURFACE_POSITION_PROPERTIES) {
        pausedSurfacePosition = null
        ++pictureRecoveryRevision
      }
      if (property in PLAYBACK_POSITION_PROPERTIES) completedPlaybackGeneration = null
      when (property) {
        "time-pos" -> {
          rememberEofSeekLocked(value, listOf("absolute"))
          MPVLib.setPropertyDouble(property, value)
        }
        "volume" -> MPVLib.setPropertyDouble(property, if (audioVolumeLimit.isAudio) value.coerceAtMost(100.0) else value)
        else -> MPVLib.setPropertyDouble(property, value)
      }
      // Seed the cache now so a repeated write before mpv's property-change
      // event lands is still recognised as a no-op above.
      if (property == "speed") propFloat.emit(property, value.toFloat())
    }
  }

  fun getPropertyFloat(property: String): Float? {
    if (property !in ambientTransformProperties) {
      cachedPropertyOnMain(propFloat, property)?.let { return it }
    }
    return readProperty(property) {
      ambientVideoTransform?.get(property)?.toFloat() ?: MPVLib.getPropertyFloat(property)
    }
  }

  fun setPropertyFloat(
    property: String,
    value: Float,
  ) {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf(property)) return
    if (property == "speed" &&
      getCachedPropertyFloat(property)?.let { kotlin.math.abs(it - value) <= 0.001f } == true
    ) {
      return
    }
    withCore(Unit) {
      if (property in PAUSED_SURFACE_POSITION_PROPERTIES) {
        pausedSurfacePosition = null
        ++pictureRecoveryRevision
      }
      if (property in ambientTransformProperties && ambientVideoTransform != null) {
        ambientVideoTransform!![property] = value.toDouble()
      } else {
        MPVLib.setPropertyFloat(property, value)
        if (property == "speed") propFloat.emit(property, value)
      }
    }
  }

  internal fun setPlaybackSpeedForGeneration(
    expectedGeneration: Long,
    speed: Float,
    canApply: () -> Boolean,
  ): Boolean =
    withReadyCore(false) {
      val current = _state.value
      if (!canApply() ||
        current.generation != expectedGeneration ||
        loadedGeneration != expectedGeneration ||
        current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
        MpvConfigOverridePolicy.isOwnedByMpvConf("speed")
      ) {
        return@withReadyCore false
      }
      if (getCachedPropertyFloat("speed")?.let { kotlin.math.abs(it - speed) <= 0.001f } == true) {
        return@withReadyCore true
      }
      MPVLib.setPropertyFloat("speed", speed)
      propFloat.emit("speed", speed)
      true
    }

  fun getPropertyBoolean(property: String): Boolean? {
    cachedPropertyOnMain(propBoolean, property)?.let { return it }
    return readProperty(property) { MPVLib.getPropertyBoolean(property) }
  }

  internal fun audiobookProgress(reachedEnd: Boolean = false): AudiobookProgress? =
    withCore(null) {
      val book = loadedPlaybackItem?.audiobook ?: return@withCore null
      val current = _state.value
      if (loadedGeneration != current.generation || current.phase == PlaybackPhase.STOPPING) return@withCore null
      if (!reachedEnd && current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND)) return@withCore null
      if (reachedEnd) loadedAudiobookEnded = true
      val position =
        if (reachedEnd) {
          loadedAudiobookDurationMs
        } else {
          val seconds = MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() } ?: return@withCore null
          (seconds * 1000).toLong().coerceAtLeast(0)
        }
      AudiobookProgress(
        book,
        position,
        loadedAudiobookEnded || MPVLib.getPropertyBoolean("eof-reached") == true,
        android.os.SystemClock.elapsedRealtimeNanos(),
      )
    }

  internal fun bookmarkSnapshot(): Pair<PlaybackItem, Long>? =
    withReadyCore(null) {
      val state = _state.value
      val item = loadedPlaybackItem ?: return@withReadyCore null
      if (state.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
        loadedGeneration != state.generation ||
        state.currentItem?.stableId != item.stableId ||
        state.currentItem.audiobook != item.audiobook ||
        MPVLib.getPropertyBoolean("seekable") == false
      ) {
        return@withReadyCore null
      }
      val position =
        MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() && it >= 0 } ?: return@withReadyCore null
      item to (position * 1000).toLong()
    }

  /** Position for UI and MediaSession updates. Native reads can wait on the mpv dispatch lock. */
  internal fun cachedLoadedPositionSeconds(mediaIdentifier: String): Double? {
    val snapshot = _state.value
    if (snapshot.currentItem?.stableId != mediaIdentifier ||
      snapshot.activeGeneration != snapshot.generation ||
      (snapshot.phase != PlaybackPhase.READY && snapshot.phase != PlaybackPhase.BACKGROUND)
    ) {
      return null
    }
    val position = cachedTimelinePositionSeconds?.takeIf { it.isFinite() && it >= 0.0 }
    val current = _state.value
    return position.takeIf {
      snapshot.generation == current.generation &&
        snapshot.activeGeneration == current.activeGeneration &&
        snapshot.phase == current.phase
    }
  }

  // Caller holds nativeLock (the END_FILE event path). Only a fully loaded non-audiobook
  // file that reached its natural end is stashed; seeks and replays clear
  // completedPlaybackGeneration, which also invalidates the stash.
  private fun recordCompletedEndLocked(generation: Long) {
    val item = loadedPlaybackItem ?: return
    if (item.audiobook != null || loadedGeneration != generation) return
    completedPlaybackGeneration = generation
    completedEndItem = item
    completedEndPositionSeconds =
      MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
    completedEndDurationSeconds =
      MPVLib.getPropertyDouble("duration")?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
  }

  internal fun isPlaybackCompleted(generation: Long): Boolean = withCore(false) {
    completedPlaybackGeneration == generation && _state.value.generation == generation
  }

  internal fun markPlaybackCompleted(generation: Long) = withCore(Unit) {
    val current = _state.value
    if (current.generation == generation &&
      loadedGeneration == generation &&
      loadedPlaybackItem != null &&
      loadedPlaybackItem?.audiobook == null &&
      current.phase in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
    ) {
      completedPlaybackGeneration = generation
    }
  }

  internal fun <T> readLoadedPlaybackState(
    mediaIdentifier: String,
    capture: (positionSeconds: Double, durationSeconds: Double, item: PlaybackItem, reachedEnd: Boolean) -> T,
  ): T? =
    withReadyCore(null) {
      val current = _state.value
      // Natural END_FILE already idled the session and cleared the timeline; serve the
      // finished file's stashed state so the EOF save can clear its bookmark.
      val completedItem = completedEndItem
      if (completedItem != null && completedItem.stableId == mediaIdentifier &&
        completedItem.audiobook == null && completedPlaybackGeneration == current.generation
      ) {
        return@withReadyCore capture(
          completedEndPositionSeconds, completedEndDurationSeconds, completedItem, true,
        )
      }
      val item = loadedPlaybackItem ?: return@withReadyCore null
      if (item.stableId != mediaIdentifier ||
        loadedGeneration != current.generation ||
        current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
      ) {
        return@withReadyCore null
      }
      val position =
        MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() && it >= 0.0 }
          ?: return@withReadyCore null
      val duration = MPVLib.getPropertyDouble("duration")?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
      val reachedEnd =
        item.audiobook == null &&
          (completedPlaybackGeneration == current.generation ||
            (pendingEofSeekGeneration != current.generation &&
              MPVLib.getPropertyBoolean("eof-reached") == true &&
              MPVLib.getPropertyBoolean("seeking") != true &&
              isAtFileEnd(duration, position)))
      capture(position, duration, item, reachedEnd)
    }

  internal fun applyAudiobookSpeed(
    generation: Long,
    speed: Float,
  ) = withCore(Unit) {
    if (_state.value.generation != generation ||
      _state.value.currentItem?.audiobook == null ||
      MpvConfigOverridePolicy.isOwnedByMpvConf("speed")
    ) {
      return@withCore
    }
    if (speedBeforeAudiobook == null) speedBeforeAudiobook = MPVLib.getPropertyDouble("speed")?.toFloat() ?: 1f
    val appliedSpeed = speed.coerceIn(0.1f, 4f)
    MPVLib.setPropertyDouble("speed", appliedSpeed.toDouble())
    propFloat.emit("speed", appliedSpeed)
  }

  fun startSleepTimer(seconds: Int, waitForCurrentEnd: Boolean = false) =
    withCore(Unit) {
      clearSleepTimerLocked()
      if (seconds <= 0 || _state.value.currentItem == null) return@withCore
      _sleepTimerRemaining.value = seconds
      val deadline = SystemClock.elapsedRealtime() + seconds * 1_000L
      sleepTimerJob =
        sleepTimerScope.launch {
          while (true) {
            val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            val expired =
              withCore(true) {
                if (sleepTimerJob !== coroutineContext[Job]) return@withCore true
                _sleepTimerRemaining.value = ((remaining + 999L) / 1_000L).toInt()
                if (remaining == 0L) {
                  sleepTimerJob = null
                  // With wait-for-end, expiry only arms the end-of-current-file pause; the EOF
                  // handlers then stop instead of advancing when this file finishes.
                  if (!waitForCurrentEnd || !deferSleepTimerToCurrentEndLocked()) {
                    finishSleepTimerLocked()
                  }
                }
                remaining == 0L
              }
            if (expired) break
            delay((remaining - 1L) % 1_000L + 1L)
          }
        }
    }

  /** True when mpv is already at (or past) the end of the current file, so no EOF will fire again. */
  private fun isAtCurrentFileEndLocked(): Boolean {
    val current = _state.value
    return current.phase != PlaybackPhase.LOADING &&
      MPVLib.getPropertyBoolean("eof-reached") == true &&
      MPVLib.getPropertyDouble("duration")?.let { duration ->
        duration > 0 && (completedPlaybackGeneration == current.generation ||
          isAtFileEnd(duration, MPVLib.getPropertyDouble("time-pos") ?: 0.0))
      } == true
  }

  /**
   * Arms the deferred pause used when a timed sleep timer expires with wait-for-end enabled.
   * Returns false when already at the file end (or nothing is loaded), where the caller must
   * finish immediately because the EOF handler will not run again for this file.
   */
  private fun deferSleepTimerToCurrentEndLocked(): Boolean {
    if (_state.value.currentItem == null || isAtCurrentFileEndLocked()) return false
    _sleepAtSongEnd.value = true
    return true
  }

  fun startSleepTimerAtSongEnd() =
    withCore(Unit) {
      val current = _state.value
      if (current.currentItem == null ||
        current.currentItem.audiobook != null ||
        current.phase !in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
      ) {
        return@withCore
      }
      clearSleepTimerLocked()
      if (isAtCurrentFileEndLocked()) {
        sleepTimerEofGeneration = current.generation
        finishSleepTimerLocked()
      } else {
        _sleepAtSongEnd.value = true
      }
    }

  /** Runs before repeat or queue advance, whichever playback owner receives EOF. */
  internal fun handleSleepTimerEndOfSong(generation: Long): Boolean =
    withCore(false) {
      if (!isCurrentGeneration(generation)) return@withCore false
      // keep-open and END_FILE can both report the same EOF, including across an owner handoff.
      if (sleepTimerEofGeneration == generation) return@withCore true
      if (!_sleepAtSongEnd.value) return@withCore false
      _sleepAtSongEnd.value = false
      sleepTimerEofGeneration = generation
      finishSleepTimerLocked()
      true
    }

  private fun clearSleepTimerLocked() {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    _sleepTimerRemaining.value = 0
    _sleepAtSongEnd.value = false
  }

  private fun finishSleepTimerLocked() {
    setPropertyBoolean("pause", true)
    applicationContext?.let { context ->
      AppToast.makeText(context, R.string.toast_sleep_timer_ended, AppToast.LENGTH_SHORT).show()
    }
  }

  fun setPropertyBoolean(
    property: String,
    value: Boolean,
  ) {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf(property)) return
    withCore(Unit) {
      when {
        property == "pause" -> applyPauseLocked(value, replayAtEof = true)
        property == "mute" && playbackTransitionAudioGuardPreviousMute != null -> {
          // A user mute/unmute action while the transition guard is active should update the value that
          // will be restored, but must not open the guard and leak transition audio immediately.
          playbackTransitionAudioGuardPreviousMute = value
          MPVLib.setPropertyBoolean("mute", true)
        }
        else -> MPVLib.setPropertyBoolean(property, value)
      }
    }
  }

  /**
   * Resumes a file that was paused for an automatic reason (scrub release, audio-focus gain,
   * screen unlock). A file already held at its end by keep-open stays paused: unpausing it
   * would replay it from the beginning, while the end-of-file handlers own what comes next.
   */
  fun resumePlaybackUnlessAtEof() {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf("pause")) return
    withCore(Unit) {
      if (MPVLib.getPropertyBoolean("eof-reached") == true) return@withCore
      applyPauseLocked(false, replayAtEof = false)
    }
  }

  private fun applyPauseLocked(
    value: Boolean,
    replayAtEof: Boolean,
  ) {
    AudiobookPlayback.onPauseRequested(value)
    if (!value) restorePausedSurfacePositionLocked()
    if (!value && replayAtEof && _state.value.phase != PlaybackPhase.LOADING) prepareResumeFromEofLocked()
    desiredPaused = value
    // Loading may include an asynchronous saved-position restore. Record user/service intent
    // now, then apply it once the load owner publishes READY.
    if (_state.value.phase != PlaybackPhase.LOADING) {
      MPVLib.setPropertyBoolean("pause", value)
      // A media-control pause after Surface loss establishes a new picture position.
      if (value && detachedDecoderRestore != null && pausedSurfacePosition == null) {
        pausedSurfacePosition = capturePausedSurfacePositionLocked()
      }
    }
    updateState { it.copy(paused = value) }
    propBoolean.emit("pause", value)
    refreshBufferingState()
  }

  private fun rememberEofSeekLocked(
    target: Double,
    flags: List<String>,
  ): Boolean {
    val current = _state.value
    if (!target.isFinite() ||
      current.currentItem == null ||
      current.currentItem.audiobook != null ||
      loadedGeneration != current.generation ||
      (current.phase != PlaybackPhase.READY && current.phase != PlaybackPhase.BACKGROUND) ||
      MPVLib.getPropertyBoolean("eof-reached") != true ||
      MPVLib.getPropertyBoolean("seekable") == false
    ) {
      return false
    }

    val seeksBackwards =
      when {
        "absolute-percent" in flags -> target < 100.0
        "absolute" in flags -> target < (MPVLib.getPropertyDouble("duration") ?: Double.POSITIVE_INFINITY)
        else -> target < 0.0
      }
    if (!seeksBackwards) return false
    if (pendingEofSeekGeneration != current.generation) {
      desiredPaused = MPVLib.getPropertyBoolean("pause") ?: current.paused
    }
    pendingEofSeekGeneration = current.generation
    return true
  }

  private fun prepareSeekCommandLocked(command: Array<out String>): Array<out String> {
    val action = command.firstOrNull()
    if (action == "set" && command.getOrNull(1) == "vid") {
      command.getOrNull(2)?.let(::onExplicitVideoSelectionLocked)
    }
    if (completedPlaybackGeneration != null && action != null &&
      (action in PAUSED_SURFACE_POSITION_COMMANDS ||
        (action in PAUSED_SURFACE_PROPERTY_COMMANDS &&
          command.getOrNull(1)?.let { it in PLAYBACK_POSITION_PROPERTIES } == true))
    ) {
      completedPlaybackGeneration = null
    }
    if (action != null &&
      (action in PAUSED_SURFACE_POSITION_COMMANDS ||
        (action in PAUSED_SURFACE_PROPERTY_COMMANDS &&
          command.getOrNull(1)?.let { it in PAUSED_SURFACE_POSITION_PROPERTIES } == true))
    ) {
      pausedSurfacePosition = null
      ++pictureRecoveryRevision
    }
    if (pausedSurfacePosition != null && command.getOrNull(1) == "pause" &&
      (action == "cycle" || (action == "set" && command.getOrNull(2) in listOf("no", "false")))
    ) {
      restorePausedSurfacePositionLocked()
    }
    if (action != "seek") return command
    loadedAudiobookEnded = false
    val target = command.getOrNull(1)?.toDoubleOrNull() ?: return command
    val flags = command.getOrNull(2)?.split('+') ?: listOf("relative")
    val fromEof = rememberEofSeekLocked(target, flags)
    if (!fromEof ||
      target != 0.0 ||
      "exact" in flags ||
      ("absolute" !in flags && "absolute-percent" !in flags)
    ) {
      return command
    }

    return command
      .toMutableList()
      .apply {
        this[2] = (flags.filterNot { it == "keyframes" } + "exact").joinToString("+")
      }.toTypedArray()
  }

  /**
   * Replays a file keep-open is holding on its last frame. This belongs to an explicit play
   * request; automatic resumes use [resumePlaybackUnlessAtEof] instead.
   */
  private fun prepareResumeFromEofLocked() {
    val current = _state.value
    if (current.currentItem == null ||
      current.currentItem.audiobook != null ||
      loadedGeneration != current.generation ||
      pendingEofSeekGeneration == current.generation ||
      (current.phase != PlaybackPhase.READY && current.phase != PlaybackPhase.BACKGROUND) ||
      MPVLib.getPropertyBoolean("eof-reached") != true ||
      MPVLib.getPropertyBoolean("seeking") == true ||
      MPVLib.getPropertyBoolean("seekable") == false
    ) {
      return
    }

    val duration = MPVLib.getPropertyDouble("duration")?.takeIf { it.isFinite() && it > 0.0 } ?: return
    val position = MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() } ?: return
    if (!isAtFileEnd(duration, position) && completedPlaybackGeneration != current.generation) return
    MPVLib.command(*prepareSeekCommandLocked(arrayOf("seek", "0", "absolute+exact")))
  }

  /** Atomically toggles pause so rapid UI/media-button taps cannot race separate reads and writes. */
  fun togglePause(): Boolean? =
    withCore(default = null) {
      val currentPaused =
        if (_state.value.phase == PlaybackPhase.LOADING) {
          desiredPaused
        } else {
          MPVLib.getPropertyBoolean("pause") ?: desiredPaused
        }
      val nextPaused = !currentPaused
      applyPauseLocked(nextPaused, replayAtEof = true)
      nextPaused
    }

  /** Set a discovered display title only for the current loaded file, preserving user config. */
  internal fun setFileMediaTitle(expectedGeneration: Long, title: String) {
    if (title.isBlank() || MpvConfigOverridePolicy.isOwnedByMpvConf("force-media-title")) return
    withCore(Unit) {
      if (_state.value.generation != expectedGeneration || loadedGeneration != expectedGeneration) return@withCore
      val currentTitle = MPVLib.getPropertyString("force-media-title")
      if (!configuredMediaTitle.isNullOrBlank() ||
        (!currentTitle.isNullOrBlank() && currentTitle != appFileMediaTitle)
      ) return@withCore
      if (currentTitle != title) MPVLib.setPropertyString("file-local-options/force-media-title", title)
      appFileMediaTitle = title
    }
  }

  fun getPropertyString(property: String): String? {
    if (property == "media-title" && !isFileMetadataReady()) {
      val current = _state.value
      return current.currentItem?.title?.takeIf { current.phase == PlaybackPhase.LOADING && it.isNotBlank() }
    }
    val fileMetadata = isFileMetadataProperty(property)
    if (fileMetadata && !isFileMetadataReady()) return null
    cachedPropertyOnMain(propString, property)?.let { return it }
    return readProperty(property) {
      if (fileMetadata && !isFileMetadataReady()) null else MPVLib.getPropertyString(property)
    }
  }

  /**
   * Cache-only property reads for main-thread gesture/touch paths. These never call native, never
   * block, and return null on a cache miss. Callers must register the property first (access
   * [propString]/[propInt]/etc. once) so mpv observer events keep the cache populated. A touch
   * handler must not make synchronous native reads: while the video output/surface is being
   * reconfigured (e.g. an HDR colorspace change on some Samsung/Exynos devices) a native read
   * racing the reconfiguration can fault inside libmpv (#1134).
   */
  fun getCachedPropertyString(property: String): String? = propString.cachedValue(property)

  fun getCachedPropertyBoolean(property: String): Boolean? = propBoolean.cachedValue(property)

  fun getCachedPropertyFloat(property: String): Float? = propFloat.cachedValue(property)

  fun getCachedPropertyDouble(property: String): Double? = propDouble.cachedValue(property)

  fun getCachedPropertyInt(property: String): Int? = propInt.cachedValue(property)

  /**
   * The current item's source in a form that still resolves after this session ends.
   *
   * For SMB/FTP/WebDAV media mpv reports the *loopback proxy URL* through `path` — a random port plus
   * a one-shot capability token — so anything persisted from it is dead by the next launch. The queue
   * item keeps the durable reference the proxy was built from, and is preferred whenever the live path
   * points back at our own proxy. Local and `content://` media are passed through untouched.
   */
  fun persistableSourceUri(): String {
    val livePath = getPropertyString("path").orEmpty()
    if (!isLoopbackProxyUrl(livePath)) return livePath
    return state.value.currentItem
      ?.originalUri
      ?.takeIf { it.isNotBlank() } ?: livePath
  }

  private fun isLoopbackProxyUrl(raw: String): Boolean {
    if (!raw.startsWith("http://", ignoreCase = true)) return false
    val authority = raw.substringAfter("://").substringBefore('/')
    val host = authority.substringBeforeLast(':', authority).removeSurrounding("[", "]").lowercase()
    return host == "127.0.0.1" || host == "localhost" || host == "0.0.0.0" || host == "::1"
  }

  fun getPropertyNode(property: String): MPVNode? = readProperty(property) { MPVLib.getPropertyNode(property) }

  /**
   * Runs [block] atomically against [generation]'s loaded file.
   *
   * The native lock serializes this with load/stop, so a geometry read can never combine the
   * previous file's properties with the next request. Returns null once [generation] is superseded.
   */
  internal fun <T> readLoadedMedia(
    generation: Long,
    block: (PropertyReader) -> T?,
  ): T? =
    withReadyCore(null) {
      if (generation <= 0L || loadedGeneration != generation || _state.value.generation != generation) {
        return@withReadyCore null
      }
      runCatching { block(LockedPropertyReader) }.getOrNull()
    }

  /** The queue item [generation] loaded, or null once that load is superseded. */
  internal fun loadedItem(generation: Long): PlaybackItem? =
    withReadyCore(null) {
      loadedPlaybackItem.takeIf {
        generation > 0L && loadedGeneration == generation && _state.value.generation == generation
      }
    }

  internal interface PropertyReader {
    fun int(property: String): Int?

    fun double(property: String): Double?

    fun string(property: String): String?

    fun node(property: String): MPVNode?
  }

  private object LockedPropertyReader : PropertyReader {
    override fun int(property: String): Int? = runCatching { MPVLib.getPropertyInt(property) }.getOrNull()

    override fun double(property: String): Double? = runCatching { MPVLib.getPropertyDouble(property) }.getOrNull()

    override fun string(property: String): String? = runCatching { MPVLib.getPropertyString(property) }.getOrNull()

    override fun node(property: String): MPVNode? = MPVLib.getPropertyNode(property)
  }

  /** The session owns this filter so toggles and track changes also work without a player screen. */
  private fun startAutoEqObserverLocked() {
    if (autoEqObserverStarted) return
    autoEqObserverStarted = true
    nativeEvents.launch {
      combine(
        combine(audioPreferences.autoEqProfile.changes(), audioPreferences.autoEqEnabled.changes()) { saved, active ->
          if (active) saved else ""
        },
        audioPreferences.equalizerEnabled.changes(),
      ) { savedAutoEq, _ -> savedAutoEq }
        .collect { savedAutoEq ->
          val profile = AutoEq.restore(savedAutoEq)
          nativeLock.withLock {
            selectedAutoEqProfile = profile
            failedAutoEqGeneration = null
            appliedAutoEqFilter = null
            autoEqUnavailableState.value = savedAutoEq.isNotBlank() && profile == null
            applyAutoEqLocked()
          }
        }
    }
    nativeEvents.launch {
      combine(
        audioPreferences.crossfadeSeconds.changes(),
        playerPreferences.autoplayNextAudio.changes(),
        _queue,
        _sleepAtSongEnd,
      ) { _, _, _, _ -> }
        .collect { nativeLock.withLock { applyCrossfadeLocked() } }
    }
  }

  /**
   * mpvlib crossfades into the file mpv plays next by itself, but this app replaces the playing file
   * instead (loadfile replace with keep-open). --audio-crossfade-next tells mpv that load() starts
   * another song once this one ends, so mpv holds the end of it back to play over that song.
   */
  private fun applyCrossfadeLocked() {
    if (!nativeCoreReady) return
    runCatching {
      // The queue moves on before load() replaces a song whose crossfade already started.
      if (crossfadeIntoNextLoad && MPVLib.getPropertyBoolean("eof-reached") == true) return
      val seconds =
        if (MpvConfigOverridePolicy.isOwnedByMpvConf(CROSSFADE_OPTION)) {
          MPVLib.getPropertyDouble(CROSSFADE_OPTION) ?: 0.0
        } else {
          audioPreferences.crossfadeSeconds
            .get()
            .coerceIn(0, AudioPreferences.MAX_CROSSFADE_SECONDS)
            .toDouble()
            .also { MPVLib.setPropertyDouble(CROSSFADE_OPTION, it) }
        }
      val intoNext = seconds > 0.0 && loadsNextSongAtEndLocked()
      MPVLib.setPropertyBoolean(CROSSFADE_NEXT_OPTION, intoNext)
      crossfadeSeconds = seconds
      crossfadeIntoNextLoad = intoNext
    }.onFailure { error ->
      Log.w(TAG, "Unable to update crossfade", error)
    }
  }

  /** Whether the end-of-file handlers load() a different song once the playing song ends. */
  private fun loadsNextSongAtEndLocked(): Boolean {
    val current = _state.value.currentItem ?: return false
    val queue = _queue.value
    if (_sleepAtSongEnd.value ||
      current.audiobook != null ||
      !current.isDefinitelyAudioOnly() ||
      queue.items.size < 2 ||
      queue.repeatMode == RepeatMode.ONE ||
      (!playerPreferences.autoplayNextAudio.get() && queue.repeatMode != RepeatMode.ALL)
    ) {
      return false
    }
    val next = PlaybackQueueReducer.peekNext(queue) ?: return false
    return next.audiobook == null && next.isDefinitelyAudioOnly() && !next.requiresTorrentResolution()
  }

  // A container can outlast both selected tracks (e.g. a longer alternate dub).
  // Only trust a persistent keep-open EOF after the owner's seek-settling retries.
  internal fun hasSettledTrackEnd(generation: Long): Boolean = withReadyCore(false) {
    val current = _state.value
    if (current.generation != generation || current.activeGeneration != generation ||
      loadedGeneration != generation || current.currentItem == null || current.currentItem.audiobook != null ||
      current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
      pendingEofSeekGeneration == generation
    ) return@withReadyCore false

    isShortTrackEnd(
      duration = MPVLib.getPropertyDouble("duration") ?: return@withReadyCore false,
      position = MPVLib.getPropertyDouble("time-pos") ?: return@withReadyCore false,
      eof = MPVLib.getPropertyBoolean("eof-reached") == true,
      paused = MPVLib.getPropertyBoolean("pause") == true,
      seeking = MPVLib.getPropertyBoolean("seeking") != false,
      network = activeFileUsesNetworkLocked(),
    )
  }

  internal fun isAtFileEnd(
    duration: Double,
    position: Double,
  ): Boolean {
    val crossfadeSlack = if (crossfadeIntoNextLoad) minOf(crossfadeSeconds, duration / 2) else 0.0
    val endThreshold = duration - END_OF_FILE_SLACK_SECONDS - crossfadeSlack
    return duration <= 0.0 || position >= endThreshold
  }

  private fun desiredAutoEqFilterLocked(): String? {
    if (!nativeCoreReady ||
      !audioPreferences.equalizerEnabled.get() ||
      !audioPreferences.autoEqEnabled.get() ||
      MpvConfigOverridePolicy.isOwnedByMpvConf("af") ||
      failedAutoEqGeneration == _state.value.generation
    ) {
      return null
    }
    val state = _state.value
    val item = state.currentItem ?: return null
    if (loadedGeneration != state.generation ||
      state.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
      item.audiobook != null ||
      MPVLib.getPropertyString("audio-params/format")?.startsWith("spdif") == true ||
      MPVLib.getPropertyString("audio-out-params/format")?.startsWith("spdif") == true
    ) {
      return null
    }
    return selectedAutoEqProfile?.mpvFilter()
  }

  private fun applyAutoEqLocked(moveToEnd: Boolean = false) {
    if (!nativeCoreReady || MpvConfigOverridePolicy.isOwnedByMpvConf("af")) return
    runCatching {
      val desired = desiredAutoEqFilterLocked()
      val filters = MPVLib.getPropertyNode("af")?.toObject<List<JsonObject>>(Json).orEmpty()
      var present = filters.any { (it["label"] as? JsonPrimitive)?.content == AutoEq.FILTER_LABEL }
      if (present && (desired == null || moveToEnd)) {
        MPVLib.command("af", "remove", "@${AutoEq.FILTER_LABEL}")
        present = false
      }
      if (desired != null && (!present || appliedAutoEqFilter != desired)) {
        MPVLib.command("af", "add", desired)
        val applied = MPVLib.getPropertyNode("af")?.toObject<List<JsonObject>>(Json).orEmpty()
        check(applied.any { (it["label"] as? JsonPrimitive)?.content == AutoEq.FILTER_LABEL })
      }
      appliedAutoEqFilter = desired
      autoEqUnavailableState.value = failedAutoEqGeneration == _state.value.generation ||
        (
          audioPreferences.autoEqEnabled.get() &&
            audioPreferences.autoEqProfile.get().isNotBlank() &&
            selectedAutoEqProfile == null
        )
    }.onFailure { error ->
      failedAutoEqGeneration = _state.value.generation
      autoEqUnavailableState.value = true
      appliedAutoEqFilter = null
      val _ =
        runCatching {
          val filters = MPVLib.getPropertyNode("af")?.toObject<List<JsonObject>>(Json).orEmpty()
          if (filters.any { (it["label"] as? JsonPrimitive)?.content == AutoEq.FILTER_LABEL }) {
            MPVLib.command("af", "remove", "@${AutoEq.FILTER_LABEL}")
          }
        }
      Log.w(TAG, "Unable to update AutoEq", error)
    }
  }

  fun setPropertyString(
    property: String,
    value: String,
  ) {
    if (MpvConfigOverridePolicy.isOwnedByMpvConf(property)) return
    withCore(Unit) {
      if (property == "volume-max" && audioVolumeLimit.isAudio) {
        value.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }?.let {
          val limit = audioVolumeLimit.updateRequestedMax(it)
          MPVLib.setPropertyDouble("volume-max", limit)
          if ((MPVLib.getPropertyDouble("volume") ?: 0.0) > limit) MPVLib.setPropertyDouble("volume", limit)
        }
        return@withCore
      }
      if (property in AUDIO_SUBTITLE_TRACK_PROPERTIES && MPVLib.getPropertyString(property) == value) {
        return@withCore
      }
      if (property == "hwdec" && decoderModeFailedLocked(value)) return@withCore
      if (deferDetachedDecoderOptionLocked(property, value)) return@withCore
      if (property == "pause" && (value == "no" || value == "false")) restorePausedSurfacePositionLocked()
      if (property in PAUSED_SURFACE_POSITION_PROPERTIES) {
        pausedSurfacePosition = null
        ++pictureRecoveryRevision
      }
      if (property in PLAYBACK_POSITION_PROPERTIES) completedPlaybackGeneration = null
      if (property == "vid") {
        onExplicitVideoSelectionLocked(value)
        // Explicit selections supersede a lifecycle suspension. In particular, a user choosing
        // no video must not have the previously suspended track silently restored on return.
        suspendedVideoTrack = null
        deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
        if (!rendererOutputReady) {
          val selected = value.toIntOrNull()
          if (selected != null && selected > 0 && loadedGeneration == _state.value.generation) {
            suspendedVideoTrack = SuspendedVideoTrack(selected, _state.value.generation)
            return@withCore
          }
          if (value == "auto") {
            deferredVideoSelectionGeneration = _state.value.generation
            return@withCore
          }
        }
      }

      // Some shader-stack managers replace the whole list instead of using change-list/remove.
      // If that replacement drops Ambient, restore the base video scale before the next frame.
      if (property == "glsl-shaders" &&
        activeAmbientShaderPaths.isNotEmpty() &&
        !value.contains(AMBIENT_SHADER_PREFIX)
      ) {
        applyAmbientRenderStateLocked(listOf("glsl-shaders" to value))
        activeAmbientShaderPaths.clear()
        return@withCore
      }
      // A preference update can race with a shader install. Enforce the composition boundary
      // under the same native lock, rather than trusting a blend value calculated before it.
      val autoEqFilter = if (property == "af") desiredAutoEqFilterLocked() else null
      val valueWithAmbient =
        when {
          property == "blend-subtitles" && isAmbientShaderActive -> "no"
          property == "sub-use-margins" && youTubeAmbientSubtitleMargins != null -> {
            youTubeAmbientSubtitleMargins = youTubeAmbientSubtitleMargins?.first?.let { it to value }
            "no"
          }
          else -> value
        }
      val withAutoEq =
        if (autoEqFilter != null && !valueWithAmbient.contains("@${AutoEq.FILTER_LABEL}:")) {
          listOf(valueWithAmbient, autoEqFilter).filter { it.isNotBlank() }.joinToString(",")
        } else {
          valueWithAmbient
        }
      MPVLib.setPropertyString(property, withAutoEq)
      if (property == "af") {
        appliedAutoEqFilter = autoEqFilter
        applyAutoEqLocked()
      }
      when (property) {
        "user-agent" -> appliedUserAgent = value
        "http-header-fields" -> appliedHttpHeaderFields = value
      }
    }
  }

  fun grabThumbnail(dimension: Int): Bitmap? = withCore(null) { MPVLib.grabThumbnail(dimension) }

  fun grabThumbnailFast(
    path: String,
    position: Double = 0.0,
    dimension: Int,
    useHwDec: Boolean = true,
  ): Bitmap? {
    // Fast thumbnails use their own native player. Holding nativeLock while they decode a
    // network/keyframe-heavy source blocks every command sent to the active player, including
    // seek, pause and surface updates. Only snapshot core availability under the lock.
    if (!nativeLock.withLock { initialized }) return null
    return MPVLib.grabThumbnailFast(path, position, dimension, useHwDec)
  }

  fun setThumbnailJavaVM(context: Context) {
    withCore(Unit) { MPVLib.setThumbnailJavaVM(context.applicationContext) }
  }

  /**
   * Registers a network sidecar (for example an external subtitle) under this media generation.
   * Sidecars are released automatically on the next load, stop, shutdown, or core destruction.
   */
  fun registerAuxiliaryNetworkStream(
    connectionId: Long,
    filePath: String,
    fileSize: Long = -1L,
    mimeType: String = "application/octet-stream",
    expectedGeneration: Long? = null,
  ): String? =
    nativeLock.withLock {
      if (!initialized || (expectedGeneration != null && _state.value.generation != expectedGeneration)) {
        return@withLock null
      }

      val proxy = NetworkStreamingProxy.getInstance()
      val streamId = "sidecar-${streamSequence.incrementAndGet()}"
      val uri =
        proxy.registerStream(
          streamId = streamId,
          connectionId = connectionId,
          filePath = filePath,
          fileSize = fileSize,
          mimeType = mimeType,
        )
      auxiliaryNetworkStreams[uri] = NetworkStreamRegistration(proxy = proxy, streamId = streamId)
      uri
    }

  fun unregisterAuxiliaryNetworkStream(uri: String) {
    val registration = nativeLock.withLock { auxiliaryNetworkStreams.remove(uri) }
    registration?.let(::releaseNetworkStream)
  }

  override fun eventProperty(property: String) {
    if (property == "media-title" && !isFileMetadataReady()) return
    propBoolean.emit(property, null)
    propString.emit(property, null)
    if (property == "time-pos") cachedTimelinePositionSeconds = null
    propDouble.emit(property, null)
    propFloat.emit(property, null)
    propLong.emit(property, null)
    propInt.emit(property, null)
    propNode.emit(property, null)
    if (property == "audio-params" || property == "audio-out-params") applyAutoEqLocked()
    if (property in BUFFERING_STATUS_PROPERTIES) refreshBufferingState()
    observerSnapshot().forEach { observer -> val _ = runCatching { observer.eventProperty(property) } }
  }

  override fun eventProperty(
    property: String,
    value: Long,
  ) {
    // The player observes time-pos in whole seconds; see the Double overload.
    if (property == "time-pos" && seekWaitsOnlyForDecoder) refreshBufferingState()
    if (shouldSuppressTimelineUpdate(property)) {
      propLong.emit(property, null)
      propInt.emit(property, null)
      return
    }
    if ((property == "volume-max" || property == "volume") && value > 100 && enforceAudioVolumeLimit()) return
    propLong.emit(property, value)
    propInt.emit(property, value.toInt())
    observerSnapshot().forEach { observer -> val _ = runCatching { observer.eventProperty(property, value) } }
  }

  override fun eventProperty(
    property: String,
    value: Boolean,
  ) {
    val effectiveValue =
      if (property == "pause" && _state.value.phase == PlaybackPhase.LOADING) _state.value.paused else value
    if (property == "pause") {
      if (!effectiveValue && pausedSurfacePosition != null) {
        nativeLock.withLock {
          if (pausedSurfacePosition != null && initialized && MPVLib.getPropertyBoolean("pause") == false) {
            pausedSurfacePosition = null
          }
        }
      }
      updateState { it.copy(paused = effectiveValue) }
    }
    if (property == "eof-reached" && !value) sleepTimerEofGeneration = null
    propBoolean.emit(property, effectiveValue)
    if (property in BUFFERING_STATUS_PROPERTIES) refreshBufferingState()
    observerSnapshot().forEach { observer -> val _ = runCatching { observer.eventProperty(property, effectiveValue) } }
  }

  override fun eventProperty(
    property: String,
    value: String,
  ) {
    if (property == SCRIPT_QUEUE_REQUEST_PROPERTY) {
      if (value.isNotBlank()) scheduleScriptQueueRequest(value)
      // Core-owned command: never forward to an Activity, which could handle/clear it twice.
      return
    }
    // libmpv can emit the descriptor's integer name, or the outgoing title, before FILE_LOADED.
    if (property == "media-title" && !isFileMetadataReady()) return
    // A load may deliver outgoing tags before FILE_LOADED. The current file's observed
    // tags are explicitly refreshed there, including null for unavailable tags.
    if (!isFileMetadataProperty(property) || isFileMetadataReady()) {
      propString.emit(property, value)
    }
    observerSnapshot().forEach { observer -> val _ = runCatching { observer.eventProperty(property, value) } }
  }

  override fun eventProperty(
    property: String,
    value: Double,
  ) {
    // mpv keeps `seeking` set while it works through queued seeks, so only the new target shows
    // when a seek that started inside the cache moves outside it.
    if (property == "time-pos" && seekWaitsOnlyForDecoder) refreshBufferingState()
    if (shouldSuppressTimelineUpdate(property)) {
      propDouble.emit(property, null)
      propFloat.emit(property, null)
      return
    }
    if (property == "volume" && value > 100 && enforceAudioVolumeLimit()) return
    if (property == "time-pos") cachedTimelinePositionSeconds = value
    propDouble.emit(property, value)
    propFloat.emit(property, value.toFloat())
    observerSnapshot().forEach { observer -> val _ = runCatching { observer.eventProperty(property, value) } }
  }

  override fun eventProperty(
    property: String,
    value: MPVNode,
  ) {
    if (property == STATISTICS_STATE_PROPERTY) {
      val state = value.asString()
      if (state != null) {
        onStatisticsState(state)
      } else if (value !== MPVNode.None) {
        Log.w(TAG, "Invalid statistics state node from mpv")
      }
    }
    propNode.emit(property, value)
    if (property == "audio-params" || property == "audio-out-params") applyAutoEqLocked()
    observerSnapshot().forEach { observer -> val _ = runCatching { observer.eventProperty(property, value) } }
  }

  override fun event(
    eventId: Int,
    data: MPVNode,
  ) {
    val shutdownObservers = if (eventId == MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN) observerSnapshot() else null
    val shouldForward =
      nativeLock.withLock {
        when (eventId) {
          MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
            pausedSurfacePosition = null
            // loadfile 'replace' commands can coalesce inside one mpv dispatch batch, in which case
            // mpv only ever starts the newest target and emits a single START_FILE for it. Any
            // per-load FIFO desyncs permanently on that skip, so the started file is always
            // attributed to the latest requested generation.
            if (_state.value.phase != PlaybackPhase.STOPPING) {
              updateState { it.copy(phase = PlaybackPhase.LOADING, activeGeneration = it.generation) }
              beginSessionBatteryMeasurementLocked(_state.value.generation)
              applyAutoEqLocked()
              applyCrossfadeLocked()
            }
            if (supersededStopGeneration != 0L && _state.value.generation > supersededStopGeneration) {
              // libmpv normally delivers the old STOP END_FILE before START_FILE for the replacement.
              // Once the new file has started, do not let this marker affect a later genuine stop.
              supersededStopGeneration = 0L
            }
            true
          }
          MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
            val current = _state.value
            if (current.phase == PlaybackPhase.STOPPING) {
              val _ = runCatching { MPVLib.command("stop") }
              return@withLock true
            }
            supersededStopGeneration = 0L
            loadedGeneration = current.generation
            // Even if mpv coalesced or skipped a property notification, every subscribed tag
            // now reflects this file (including absent fields). No extra metadata/file probe.
            propString.refreshMatching(::isFileMetadataProperty) { MPVLib.getPropertyString(it) }
            // Refresh explicitly because a suppressed during-load change may not notify again.
            val loadedTitle = MPVLib.getPropertyString("media-title")?.takeIf { it.isNotBlank() }
              ?: current.currentItem?.title
            propString.emit("media-title", loadedTitle)
            loadedTitle?.let { title ->
              observerSnapshot().forEach { observer ->
                val _ = runCatching { observer.eventProperty("media-title", title) }
              }
            }
            pendingEofSeekGeneration = null
            loadedPlaybackItem = current.currentItem
            applyAudioVolumeLimitLocked(loadedItemIsAudioOnlyLocked(current.currentItem))
            loadedAudiobookEnded = false
            loadedAudiobookDurationMs = ((MPVLib.getPropertyDouble("duration") ?: 0.0) * 1000).toLong().coerceAtLeast(0)
            current.currentItem?.let { AudiobookPlayback.onFileLoaded(it, current.generation) }
            loadNetworkCueSheetLocked(current.currentItem, current.generation)
            val restoringPosition = pendingPositionRestoreGeneration == current.generation
            val appliedPaused = restoringPosition || desiredPaused
            // Popup skips already have a presentation surface. Release the load mute before
            // starting instead of waiting for another renderer restart to lift the temporary pause.
            if (startWhenLoadedGeneration == current.generation && !restoringPosition) {
              startWhenLoadedGeneration = null
              clearPlaybackTransitionAudioGuardLocked(restoreMute = true)
            }
            // Track/decoder replacement is now complete. Apply the latest user/service intent
            // once instead of allowing pause writes to race the load operation. Saved-position
            // loads stay paused until PlayerActivity finishes the database lookup and seek.
            // A fresh, audible load stays paused inside mpv until PLAYBACK_RESTART. There the
            // transition mute is released first and playback starts after, so no audio is flowing
            // while the mute is lifted.
            val holdForTransitionMute =
              !restoringPosition &&
                !desiredPaused &&
                playbackTransitionAudioGuardCanRestore &&
                playbackTransitionAudioGuardPreviousMute != null
            playbackTransitionStartHold = holdForTransitionMute
            MPVLib.setPropertyBoolean("pause", appliedPaused || holdForTransitionMute)
            if (holdForTransitionMute) scheduleTransitionStartHoldFailsafeLocked()
            // A Surface can disappear while loadfile/yt-dlp is still selecting tracks. Keep the
            // new file audio-only until a renderer exists; never reuse the outgoing file's id.
            if (!rendererOutputReady || !current.surfaceAttached) suspendVideoTrackLocked()
            // FILE_LOADED and native renderer activation can arrive in either order. JNI surface
            // attachment alone is not readiness: selecting video before wid is applied and the
            // output is requested can make MediaCodec drop the track. Also cover a Surface lost
            // during an in-flight load.
            if (current.currentItem?.videoSelection() == PlaybackVideoSelection.IMMEDIATE &&
              suspendedVideoTrack == null
            ) {
              val selectedVideoTrack = MPVLib.getPropertyString("vid")?.toIntOrNull()
              if (selectedVideoTrack == null || selectedVideoTrack <= 0) {
                deferredVideoSelectionGeneration = current.generation
              }
            }
            updateState {
              it.copy(
                phase =
                  if (restoringPosition) {
                    PlaybackPhase.LOADING
                  } else if (it.phase == PlaybackPhase.BACKGROUND) {
                    PlaybackPhase.BACKGROUND
                  } else {
                    PlaybackPhase.READY
                  },
                activeGeneration = it.generation,
                paused = appliedPaused,
                error = null,
                youtubeAuthenticationRequired = false,
              )
            }
            propBoolean.emit("pause", appliedPaused)
            recoverPendingEmbedFailureLocked()
            applyVp9ProfileHwdecGuardLocked()
            applyDolbyVisionProfile7HwdecGuardLocked()
            restoreSuspendedVideoTrackLocked()
            applyDeferredVideoSelectionLocked()
            applyAutoEqLocked()
            refreshBufferingState()
            true
          }
          MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
            recoverPendingEmbedFailureLocked()
            recordGpuDecoderFallbackLocked()
            val current = _state.value
            if (completedPlaybackGeneration == current.generation &&
              MPVLib.getPropertyBoolean("eof-reached") != true
            ) {
              val duration = MPVLib.getPropertyDouble("duration")
              val position = MPVLib.getPropertyDouble("time-pos")
              if (duration != null && position != null && !isAtFileEnd(duration, position)) {
                completedPlaybackGeneration = null
              }
            }
            if (current.playbackStartedAtMs == null &&
              current.activeGeneration == current.generation &&
              loadedGeneration == current.generation &&
              current.phase in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
            ) {
              updateState { it.copy(playbackStartedAtMs = SystemClock.elapsedRealtime()) }
            }
            if (pendingEofSeekGeneration == current.generation &&
              loadedGeneration == current.generation &&
              (current.phase == PlaybackPhase.READY || current.phase == PlaybackPhase.BACKGROUND)
            ) {
              MPVLib.setPropertyBoolean("pause", desiredPaused)
              updateState { it.copy(paused = desiredPaused) }
              propBoolean.emit("pause", desiredPaused)
            }
            pendingEofSeekGeneration = null
            applyAutoEqLocked()
            if (_state.value.phase != PlaybackPhase.STOPPING) {
              val releaseHold = playbackTransitionStartHold
              if (releaseHold ||
                (playbackTransitionAudioGuardCanRestore && MPVLib.getPropertyBoolean("pause") == true)
              ) {
                // mpv is paused here, so no audio is flowing: safe to unmute now, then start.
                clearPlaybackTransitionAudioGuardLocked(restoreMute = true)
                if (releaseHold) {
                  val _ = runCatching { MPVLib.setPropertyBoolean("pause", desiredPaused) }
                }
              } else {
                schedulePlaybackTransitionAudioGuardRestoreLocked(PLAYBACK_TRANSITION_AUDIO_RESTORE_DELAY_MS)
              }
            }
            refreshBufferingState()
            true
          }
          MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
            pendingEofSeekGeneration = null
            val current = _state.value
            val reason = parseEndFileReason(data)
            if (
              supersededStopGeneration != 0L &&
              current.activeGeneration == 0L &&
              reason in setOf(EndFileReason.STOP, EndFileReason.QUIT)
            ) {
              PlaybackPerformanceTrace.mark(
                "SUPERSEDED_STOP_END_FILE",
                "generation=$supersededStopGeneration,reason=${reason.name}",
              )
              supersededStopGeneration = 0L
              return@withLock false
            }
            if (current.phase == PlaybackPhase.STOPPING) {
              if (reason == EndFileReason.REDIRECT) {
                val _ = runCatching { MPVLib.command("stop") }
              } else {
                finalizeStopLocked()
              }
              return@withLock true
            }
            if (current.activeGeneration == current.generation) {
              if (reason == EndFileReason.EOF) {
                AudiobookPlayback.capture(reachedEnd = true)
                recordCompletedEndLocked(current.generation)
              }
              if (reason == EndFileReason.REDIRECT && loadedGeneration != current.generation) {
                // Redirects emit END_FILE before mpv starts the resolved target. Preserve LOADING;
                // the following START_FILE belongs to the same app-level generation.
                updateState { it.copy(activeGeneration = 0L) }
              } else {
                val failedBeforeReady = loadedGeneration != current.generation
                val isFailure =
                  reason == EndFileReason.ERROR ||
                    (failedBeforeReady && reason !in setOf(EndFileReason.STOP, EndFileReason.QUIT))
                val error =
                  if (isFailure) {
                    parseEndFileError(data)
                      ?: "Playback ended before the media became ready (${reason.name.lowercase()})"
                  } else {
                    null
                  }
                if (isFailure) {
                  Log.w(
                    TAG,
                    "Load generation ${current.generation} failed before FILE_LOADED: $error; " +
                      "event=${runCatching { data.toJson() }.getOrDefault("unavailable")}",
                  )
                }
                updateState {
                  it.copy(
                    phase = if (isFailure) PlaybackPhase.ERROR else PlaybackPhase.IDLE,
                    activeGeneration = 0L,
                    paused = true,
                    error = error,
                    playbackStartedAtMs = null,
                  )
                }
                propBoolean.emit("pause", true)
                clearFileScopedPropertiesLocked()
              }
            }
            true
          }
          MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN -> {
            val current = _state.value
            shutdownPositionRestore =
              current.currentItem?.let { item ->
                val position =
                  propDouble.cachedValue("time-pos")?.takeIf {
                    it.isFinite() &&
                      it >= 0.0 &&
                      loadedGeneration == current.generation &&
                      loadedPlaybackItem?.stableId == item.stableId
                  }
                item.stableId to PlaybackPositionRestoreOverride(position, desiredPaused)
              }
            destroyLocked(nativeShutdown = true)
            true
          }
          else -> true
        }
      }

    if (shouldForward) {
      (shutdownObservers ?: observerSnapshot()).forEach { observer ->
        val _ = runCatching { observer.event(eventId, data) }
      }
    }
  }

  /**
   * Sample the active native file under the session lock instead of combining cached properties
   * from different loads in Compose. core-idle/seeking also cover decoder and renderer restarts;
   * only paused-for-cache establishes that playback is actually waiting for buffered media.
   */
  private fun refreshBufferingState() {
    nativeLock.withLock {
      val current = _state.value
      val loadedItem = loadedPlaybackItem
      val canBuffer =
        initialized &&
          current.phase in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) &&
          current.activeGeneration == current.generation &&
          loadedGeneration == current.generation &&
          loadedItem != null &&
          loadedItem.stableId == current.currentItem?.stableId &&
          loadedItem.playableUri == current.currentItem.playableUri &&
          !current.paused
      // Cheap flag reads first; the network check only runs while something is actually waiting.
      var seekInCache = false
      val waiting =
        when {
          !canBuffer -> null
          MPVLib.getPropertyBoolean("paused-for-cache") == true -> BufferingReason.CACHE
          MPVLib.getPropertyBoolean("seeking") == true ->
            if (seekTargetIsCachedLocked()) {
              seekInCache = true
              null
            } else {
              BufferingReason.SEEKING
            }
          else -> null
        }
      seekWaitsOnlyForDecoder = seekInCache
      val reason =
        waiting?.takeIf { MPVLib.getPropertyBoolean("eof-reached") != true && activeFileUsesNetworkLocked() }
      if (reason == BufferingReason.CACHE) {
        // Never label a new stall with a previous file's cached fill values.
        propInt.emit("cache-buffering-state", MPVLib.getPropertyInt("cache-buffering-state"))
        propDouble.emit("demuxer-cache-duration", MPVLib.getPropertyDouble("demuxer-cache-duration"))
      }
      updateState { it.copy(bufferingReason = reason) }
    }
  }

  /**
   * Whether mpv's current seek lands inside its demuxer cache, so it waits only for the decoder:
   * an absolute seek (a swipe or seekbar scrub) decodes from the previous keyframe, and a swipe
   * queues one after another. That is not buffering. While mpv seeks, time-pos is the seek target.
   */
  private fun seekTargetIsCachedLocked(): Boolean {
    val target = MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() } ?: return false
    return positionIsCachedLocked(target)
  }

  private fun positionIsCachedLocked(target: Double): Boolean {
    val ranges = MPVLib.getPropertyNode("demuxer-cache-state")?.get("seekable-ranges")?.asArray() ?: return false
    return ranges.any { range ->
      val start = range["start"]?.asDouble() ?: return@any false
      val end = range["end"]?.asDouble() ?: return@any false
      target in start..end
    }
  }

  private fun activeFileUsesNetworkLocked(): Boolean {
    // Inspect the source mpv is actually playing: a downloaded URL is local, while SMB, HLS and
    // torrent streams can arrive through an HTTP loopback proxy. Do not infer this from the
    // original URL, the torrent engine's global state, or an external network subtitle/audio track.
    val path = MPVLib.getPropertyString("path") ?: return false
    val scheme = path.substringBefore("://", missingDelimiterValue = "").lowercase()
    if (scheme.isEmpty() || scheme in setOf("file", "content", "fd", "archive", "memory", "hex")) return false
    return path.requiresStreamingOptions() || MPVLib.getPropertyBoolean("demuxer-via-network") == true
  }

  private fun shouldSuppressTimelineUpdate(property: String): Boolean =
    property in TIMELINE_PROPERTIES && _state.value.phase == PlaybackPhase.LOADING

  private fun isFileMetadataProperty(property: String): Boolean = property.startsWith("metadata/")

  private fun isFileMetadataReady(): Boolean {
    val current = _state.value
    return current.generation > 0L && loadedGeneration == current.generation &&
      (current.phase == PlaybackPhase.LOADING ||
        current.phase == PlaybackPhase.READY ||
        current.phase == PlaybackPhase.BACKGROUND)
  }

  private fun clearFileScopedPropertiesLocked() {
    // A tag which is absent in the next file may never send another available-value event.
    // Keep the subscribed flows, but never carry a song's metadata into a different file.
    propString.clearMatching(::isFileMetadataProperty)
    propString.emit("media-title", null)
    cachedTimelinePositionSeconds = null
    TIMELINE_PROPERTIES.forEach { property ->
      propInt.emit(property, null)
      propLong.emit(property, null)
      propDouble.emit(property, null)
      propFloat.emit(property, null)
    }
  }

  private fun publishTimelinePropertiesLocked() {
    TIMELINE_PROPERTIES.forEach { property ->
      val value = MPVLib.getPropertyDouble(property)
      if (property == "time-pos") cachedTimelinePositionSeconds = value
      propInt.emit(property, value?.toInt())
      propLong.emit(property, value?.toLong())
      propDouble.emit(property, value)
      propFloat.emit(property, value?.toFloat())
      observerSnapshot().forEach { observer ->
        val _ =
          runCatching {
            if (value == null) observer.eventProperty(property) else observer.eventProperty(property, value)
          }
      }
    }
  }

  private fun parseEndFileReason(data: MPVNode): EndFileReason {
    val reasonNode = data["reason"]
    return reasonNode?.asString()?.lowercase()?.let { reason ->
      when (reason) {
        "eof" -> EndFileReason.EOF
        "stop" -> EndFileReason.STOP
        "quit" -> EndFileReason.QUIT
        "error" -> EndFileReason.ERROR
        "redirect" -> EndFileReason.REDIRECT
        else -> EndFileReason.UNKNOWN
      }
    } ?: when (reasonNode?.asInt()?.toInt()) {
      0 -> EndFileReason.EOF
      2 -> EndFileReason.STOP
      3 -> EndFileReason.QUIT
      4 -> EndFileReason.ERROR
      5 -> EndFileReason.REDIRECT
      else -> EndFileReason.UNKNOWN
    }
  }

  /** Only a matching END_FILE reason=eof may drive repeat, queue advance, or close-after-end. */
  internal fun isNaturalEndFile(data: MPVNode): Boolean = parseEndFileReason(data) == EndFileReason.EOF

  private fun parseEndFileError(data: MPVNode): String? =
    sequenceOf(data["error"], data["file_error"])
      .mapNotNull { node -> node?.asString() ?: node?.asInt()?.toString() }
      .firstOrNull { value -> value.isNotBlank() && value != "0" }

  /**
   * Mutes only decoder/output transitions. This can span stop -> next load, which guarantees
   * that an Android AudioTrack cannot drain a stale tail after quit and that the
   * first audible samples of a new file are from its settled timeline/track state.
   */
  private fun beginPlaybackTransitionAudioGuardLocked(canRestore: Boolean) {
    if (playbackTransitionAudioGuardPreviousMute == null) {
      playbackTransitionAudioGuardPreviousMute = MPVLib.getPropertyBoolean("mute") ?: false
    }
    val _ = runCatching { MPVLib.setPropertyBoolean("mute", true) }
    playbackTransitionAudioGuardCanRestore = canRestore
    playbackTransitionStartHold = false
    playbackTransitionAudioGuardToken++
  }

  private fun schedulePlaybackTransitionAudioGuardRestoreLocked(delayMs: Long) {
    if (playbackTransitionAudioGuardPreviousMute == null || !playbackTransitionAudioGuardCanRestore) return
    val token = ++playbackTransitionAudioGuardToken
    playbackTransitionAudioGuardHandler.postDelayed(
      {
        nativeLock.withLock {
          if (!initialized || token != playbackTransitionAudioGuardToken) return@withLock
          clearPlaybackTransitionAudioGuardLocked(restoreMute = true)
        }
      },
      delayMs,
    )
  }

  private fun clearPlaybackTransitionAudioGuardLocked(restoreMute: Boolean) {
    val previousMute = playbackTransitionAudioGuardPreviousMute
    playbackTransitionAudioGuardPreviousMute = null
    playbackTransitionAudioGuardCanRestore = false
    playbackTransitionStartHold = false
    playbackTransitionAudioGuardToken++
    if (restoreMute && initialized && previousMute != null) {
      val _ = runCatching { MPVLib.setPropertyBoolean("mute", previousMute) }
    }
  }

  private fun scheduleTransitionStartHoldFailsafeLocked() {
    val token = ++playbackTransitionAudioGuardToken
    playbackTransitionAudioGuardHandler.postDelayed(
      {
        nativeLock.withLock {
          if (!initialized || !playbackTransitionStartHold || token != playbackTransitionAudioGuardToken) {
            return@withLock
          }
          clearPlaybackTransitionAudioGuardLocked(restoreMute = true)
          if (_state.value.phase != PlaybackPhase.STOPPING) {
            val _ = runCatching { MPVLib.setPropertyBoolean("pause", desiredPaused) }
          }
        }
      },
      PLAYBACK_TRANSITION_START_HOLD_FAILSAFE_MS,
    )
  }

  private val subtitleFitLayout = SubtitleFitLayout()

  /**
   * The saved ambient margin represents the non-ambient value. Compose the user's temporary
   * fit preference with that underlying value so either mode may enter or exit first.
   */
  internal fun applySubtitleFitLayout(
    matchSizeWithVideo: Boolean,
    insideVideo: Boolean,
  ) = withCore(Unit) {
    fun apply(prop: String, enabled: Boolean) {
      subtitleFitLayout.apply(
        property = prop,
        enabled = enabled,
        configOwned = MpvConfigOverridePolicy.isOwnedByMpvConf(prop),
        read = {
          if (prop == "sub-use-margins") {
            youTubeAmbientSubtitleMargins?.second ?: MPVLib.getPropertyString(prop)
          } else {
            MPVLib.getPropertyString(prop)
          }
        },
        write = { value ->
          val ambient = youTubeAmbientSubtitleMargins
          if (prop == "sub-use-margins" && ambient != null) {
            // Ambient still owns the live no value, but restore the user's desired underlying value.
            youTubeAmbientSubtitleMargins = ambient.first to value
          } else {
            MPVLib.setPropertyString(prop, value)
          }
        },
      )
    }
    apply("sub-scale-with-window", matchSizeWithVideo)
    apply("sub-use-margins", insideVideo)
  }

  internal fun keepYouTubeAmbientSubtitlesInsidePicture(
    owner: Long,
    active: Boolean,
  ) = withCore(Unit) {
    val saved = youTubeAmbientSubtitleMargins
    if (active) {
      val original = saved?.second ?: MPVLib.getPropertyString("sub-use-margins") ?: return@withCore
      youTubeAmbientSubtitleMargins = owner to original
      if (saved == null && original != "no") MPVLib.setPropertyString("sub-use-margins", "no")
    } else if (saved != null && saved.first == owner) {
      youTubeAmbientSubtitleMargins = null
      if (MPVLib.getPropertyString("sub-use-margins") == "no" && saved.second != "no") {
        MPVLib.setPropertyString("sub-use-margins", saved.second)
      }
    }
  }

  /** Read one coherent geometry snapshot; never guess a 16:9 frame during a file transition. */
  internal fun ambientGeometry(): AmbientGeometry? =
    withReadyCore(null) {
      if ((MPVLib.getPropertyInt("video-params/w") ?: 0) <= 0) return@withReadyCore null
      val aspect = VideoAspectGeometry.currentEffectiveDisplayAspect() ?: return@withReadyCore null
      AmbientGeometry.calculate(
        width = MPVLib.getPropertyInt("osd-width") ?: 0,
        height = MPVLib.getPropertyInt("osd-height") ?: 0,
        aspect = aspect,
        panscan = MPVLib.getPropertyDouble("panscan") ?: 0.0,
        zoom = getPropertyDouble("video-zoom") ?: 0.0,
        panX = getPropertyDouble("video-pan-x") ?: 0.0,
        panY = getPropertyDouble("video-pan-y") ?: 0.0,
        alignX = MPVLib.getPropertyDouble("video-align-x") ?: 0.0,
        alignY = MPVLib.getPropertyDouble("video-align-y") ?: 0.0,
        recenter = MPVLib.getPropertyBoolean("video-recenter") ?: false,
      )
    }

  /** Shader, canvas and subtitle policy change together, without an intermediate stretched frame. */
  internal fun installAmbientShader(
    path: String,
    geometry: AmbientGeometry,
    generation: Long,
  ): Boolean =
    withReadyCore(false) {
      if (_state.value.generation != generation ||
        !geometry.hasBars ||
        MpvConfigOverridePolicy.ownsAny(MpvConfigControlledFeatures.AMBIENT) ||
        ambientGeometry() != geometry
      ) {
        return@withReadyCore false
      }
      val shaderOptions =
        activeAmbientShaderPaths.map { "glsl-shaders-remove" to it } +
          ("glsl-shaders-append" to path)
      applyAmbientRenderStateLocked(shaderOptions, geometry.canvasScaleX, geometry.canvasScaleY, true)
      desiredAmbientScaleX = geometry.canvasScaleX
      desiredAmbientScaleY = geometry.canvasScaleY
      activeAmbientShaderPaths.clear()
      activeAmbientShaderPaths += path
      true
    }

  internal fun clearAmbientShader(): Boolean =
    withCore(true) {
      clearAmbientShadersLocked(resetDesired = true)
    }

  private fun handleAmbientShaderCommandLocked(command: Array<out String>): Boolean {
    if (command.size < 3 || command[0] != "change-list" || command[1] != "glsl-shaders") return false

    val action = command[2]
    if (action == "clr") {
      if (activeAmbientShaderPaths.isEmpty()) {
        MPVLib.command(*command)
      } else {
        applyAmbientRenderStateLocked(listOf("glsl-shaders-clr" to ""))
      }
      activeAmbientShaderPaths.clear()
      return true
    }

    val path = command.getOrNull(3) ?: return false
    val isAmbient = isAmbientShaderPath(path)

    if (action == "set" && !isAmbient && activeAmbientShaderPaths.isNotEmpty()) {
      applyAmbientRenderStateLocked(listOf("glsl-shaders" to path))
      activeAmbientShaderPaths.clear()
      return true
    }
    if (!isAmbient) return false

    when (action) {
      "remove" -> {
        if (path !in activeAmbientShaderPaths) {
          MPVLib.command(*command)
          return true
        }
        applyAmbientRenderStateLocked(listOf("glsl-shaders-remove" to path))
        activeAmbientShaderPaths.remove(path)
      }
      "append", "add", "pre", "set" -> {
        // New installs use installAmbientShader with a media generation and geometry snapshot.
        // Generic stack reordering may only move the currently installed program.
        if (path !in activeAmbientShaderPaths) return true

        val shaderOptions =
          buildList {
            activeAmbientShaderPaths.forEach { oldPath -> add("glsl-shaders-remove" to oldPath) }
            add((if (action == "set") "glsl-shaders" else "glsl-shaders-$action") to path)
          }
        applyAmbientRenderStateLocked(shaderOptions, desiredAmbientScaleX, desiredAmbientScaleY, true)
        activeAmbientShaderPaths.clear()
        activeAmbientShaderPaths += path
      }
      else -> return false
    }
    return true
  }

  private fun isAmbientShaderPath(path: String): Boolean {
    val fileName = path.substringAfterLast('/').substringAfterLast('\\')
    return fileName.startsWith(AMBIENT_SHADER_PREFIX) && fileName.endsWith(AMBIENT_SHADER_SUFFIX)
  }

  private fun clearAmbientShadersLocked(resetDesired: Boolean): Boolean {
    if (activeAmbientShaderPaths.isNotEmpty() || isAmbientShaderActive) {
      try {
        applyAmbientRenderStateLocked(activeAmbientShaderPaths.map { path -> "glsl-shaders-remove" to path })
      } catch (error: Exception) {
        Log.w(TAG, "Failed to clear Ambient render state", error)
        return false
      }
    }
    activeAmbientShaderPaths.clear()
    if (resetDesired) {
      desiredAmbientScaleX = 1.0
      desiredAmbientScaleY = 1.0
    }
    return true
  }

  private fun applyAmbientRenderStateLocked(
    shaderOptions: List<Pair<String, String>>,
    scaleX: Double = 1.0,
    scaleY: Double = 1.0,
    ambientActive: Boolean = false,
  ) {
    val transform =
      ambientVideoTransform ?: if (ambientActive) {
        ambientTransformProperties.associateWith { MPVLib.getPropertyDouble(it) ?: 0.0 }.toMutableMap()
      } else {
        null
      }
    val options =
      buildList {
        if (!MpvConfigOverridePolicy.isOwnedByMpvConf("glsl-shaders")) addAll(shaderOptions)
        if (!MpvConfigOverridePolicy.isOwnedByMpvConf("video-scale-x")) add("video-scale-x" to scaleX.toString())
        if (!MpvConfigOverridePolicy.isOwnedByMpvConf("video-scale-y")) add("video-scale-y" to scaleY.toString())
        transform?.forEach { (name, value) ->
          if (!MpvConfigOverridePolicy.isOwnedByMpvConf(name)) {
            add(name to if (ambientActive) "0" else value.toString())
          }
        }
        if (!MpvConfigOverridePolicy.isOwnedByMpvConf("blend-subtitles")) {
          add("blend-subtitles" to subtitleBlendMode(ambientActive))
        }
      }
    if (options.isEmpty()) return
    val config =
      options.joinToString("\n") { (name, value) ->
        require(value.none { it == '\n' || it == '\r' || it == '\u0000' })
        "$name=%${value.toByteArray(Charsets.UTF_8).size}%$value"
      }
    MPVLib.command("load-config-file", "memory://$config")
    ambientVideoTransform = transform.takeIf { ambientActive }
    isAmbientShaderActive = ambientActive
  }

  private fun resetAmbientShaderTrackingLocked() {
    subtitleFitLayout.reset()
    youTubeAmbientSubtitleMargins = null
    ambientVideoTransform = null
    isAmbientShaderActive = false
    activeAmbientShaderPaths.clear()
    desiredAmbientScaleX = 1.0
    desiredAmbientScaleY = 1.0
  }

  /**
   * Selects video for a load that started before its Surface existed, once the file has loaded and
   * the renderer is ready. These can arrive in either order, including while a saved-position
   * restore keeps the phase at LOADING; missing one leaves audio playing over a black screen.
   */
  private fun applyDeferredVideoSelectionLocked() {
    val current = _state.value
    if (deferredVideoSelectionGeneration != current.generation) return
    if (!rendererOutputReady || !current.surfaceAttached || loadedGeneration != current.generation) return
    // A resume seek must complete before the decoder initialises, or its flush lands inside
    // the CSD window and wedges MediaTek Codec2.
    if (deferredVideoSelectionAwaitingSeekGeneration == current.generation) return
    MPVLib.setPropertyString("vid", "auto")
    deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
  }

  /**
   * A playing file keeps its selected track on actual Surface loss to preserve the read-ahead
   * cache. A playing Surface-to-Surface handoff still suspends the track to protect its audio
   * clock. For a paused file only keep the track on loss when an exact position can be restored
   * from a known seekable cache range; otherwise retain the #1162 deselect/reselect fallback.
   */
  private fun keepsVideoTrackAcrossDetachLocked(surfaceLost: Boolean): Boolean {
    val current = _state.value
    if (loadedGeneration != current.generation ||
      current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
    ) {
      return false
    }
    val selected = MPVLib.getPropertyString("vid")?.toIntOrNull()
    if (selected == null || selected <= 0) return false
    val paused = MPVLib.getPropertyBoolean("pause") ?: desiredPaused
    if (!paused) {
      if (!surfaceLost) return false
      // Local VP9 with a Surface-backed hardware decoder has no remote cache to protect.
      // Rebuilding it as software/nonkey mid-GOP produces invalid packets/missing references
      // on affected devices. Suspend the video instead; audio continues on the existing core.
      if (RendererPictureRecoveryPolicy.suspendLocalVp9OnLoss(
          codec = selectedVideoCodecLocked(),
          local = isLocalLibrarySourceLocked(),
          seekable = MPVLib.getPropertyBoolean("seekable") == true,
          playing = true,
          surfaceLost = surfaceLost,
          directHardware = MPVLib.getPropertyString("current-vo") == MediaCodecEmbed.VO ||
            MPVLib.getPropertyString("hwdec-current") == "mediacodec",
        )
      ) {
        Log.d(TAG, "Suspending local VP9 rather than rebuilding its detached decoder")
        return false
      }
      return true
    }
    if (!surfaceLost) return true // Keep the existing paused Surface-to-Surface handoff behavior.

    // Preserve the first captured paused picture across a failed/retried Surface bind rather
    // than replacing it with the later keyframe that the temporary decoder may have produced.
    if (pausedSurfacePosition?.let { it.generation == current.generation && it.trackId == selected } != true) {
      pausedSurfacePosition = capturePausedSurfacePositionLocked()
    }
    return pausedSurfacePosition != null
  }

  private fun capturePausedSurfacePositionLocked(): PausedSurfacePosition? =
    runCatching {
      val current = _state.value
      if (loadedGeneration != current.generation ||
        current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
        MPVLib.getPropertyBoolean("pause") != true ||
        MPVLib.getPropertyBoolean("seekable") != true ||
        MPVLib.getPropertyBoolean("eof-reached") == true ||
        MPVLib.getPropertyBoolean("seeking") == true
      ) return@runCatching null
      val track = MPVLib.getPropertyString("vid")?.toIntOrNull()?.takeIf { it > 0 } ?: return@runCatching null
      val position = MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() && it >= 0.0 } ?: return@runCatching null
      if (!positionIsCachedLocked(position)) return@runCatching null
      PausedSurfacePosition(current.generation, track, position)
    }.onFailure { Log.w(TAG, "Could not capture a safe paused cache position", it) }.getOrNull()

  private fun restorePausedSurfacePositionLocked(): Boolean {
    val saved = pausedSurfacePosition ?: return false
    pausedSurfacePosition = null
    val current = _state.value
    if (saved.generation != current.generation ||
      loadedGeneration != saved.generation ||
      current.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
      MPVLib.getPropertyBoolean("pause") != true ||
      MPVLib.getPropertyBoolean("seekable") != true ||
      MPVLib.getPropertyString("vid")?.toIntOrNull() != saved.trackId
    ) return false

    // The in-cache exact seek decodes from the preceding keyframe without deselecting video.
    // If mpv evicted the range in the meantime, favor retaining the correct paused position over
    // a cache hit; normal seek behavior then applies. Do not change pause or the audio track.
    return runCatching {
      val cached = positionIsCachedLocked(saved.seconds)
      MPVLib.command("seek", saved.seconds.toString(), "absolute+exact")
      Log.d(TAG, "Requested exact paused Surface seek: generation=${saved.generation}, cached=$cached")
      true
    }.onFailure { Log.w(TAG, "Could not restore the exact paused Surface position", it) }.getOrDefault(false)
  }

  private fun selectedRealVideoIndexLocked(): Int? {
    val selected = MPVLib.getPropertyString("vid")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    val trackCount = MPVLib.getPropertyInt("track-list/count") ?: return null
    return (0 until trackCount).firstOrNull { index ->
      MPVLib.getPropertyString("track-list/$index/type") == "video" &&
        MPVLib.getPropertyInt("track-list/$index/id") == selected &&
        MPVLib.getPropertyBoolean("track-list/$index/image") != true
    }
  }

  private fun selectedVideoCodecLocked(): String? =
    selectedRealVideoIndexLocked()?.let { MPVLib.getPropertyString("track-list/$it/codec") }

  private fun isLocalLibrarySourceLocked(): Boolean {
    val item = _state.value.currentItem ?: return false
    return item.networkSource == null && item.torrentFileIndex == null &&
      MPVLib.getPropertyBoolean("demuxer-via-network") != true &&
      RendererPictureRecoveryPolicy.localLibrarySource(MPVLib.getPropertyString("path"), item.originalUri)
  }

  private fun isLocalVp9VideoLocked(): Boolean =
    isLocalLibrarySourceLocked() && selectedVideoCodecLocked()?.lowercase() in setOf("vp9", "vp09")

  /**
   * A new decoder may start on inter-frames whose reference pictures belonged to the previous
   * decoder (VP9 in particular). Re-decode at the current position after a real output/decoder
   * transition instead of letting broken frames linger. An exact seek starts at a preceding
   * keyframe internally, without requesting a different playback position.
   *
   * Do not seek across a network cache miss, change selected tracks, or override an ongoing user
   * seek/EOF hold. The native lock serializes recovery with file/track and Surface changes.
   */
  private fun resyncRebuiltVideoLocked(reason: String) {
    val current = _state.value
    val revision = ++pictureRecoveryRevision
    val surfaceToken = surfaceAttachmentToken
    val core = nativeObserver
    val track = MPVLib.getPropertyString("vid")?.toIntOrNull() ?: return

    fun attemptLocked(): RendererPictureRecoveryPolicy.Recovery {
      val state = _state.value
      if (!initialized || nativeObserver !== core || pictureRecoveryRevision != revision ||
        surfaceAttachmentToken != surfaceToken || state.generation != current.generation ||
        !rendererOutputReady || !state.surfaceAttached ||
        state.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
        loadedGeneration != state.generation || state.activeGeneration != state.generation ||
        state.currentItem == null || pendingPositionRestoreGeneration == state.generation ||
        MPVLib.getPropertyString("vid")?.toIntOrNull() != track
      ) return RendererPictureRecoveryPolicy.Recovery.SKIP

      return runCatching {
        val position = MPVLib.getPropertyDouble("time-pos")
        val result = RendererPictureRecoveryPolicy.recovery(
          position = position,
          seekable = MPVLib.getPropertyBoolean("seekable") == true,
          seeking = MPVLib.getPropertyBoolean("seeking") == true,
          waitingForCache = MPVLib.getPropertyBoolean("paused-for-cache") == true,
          eof = MPVLib.getPropertyBoolean("eof-reached") == true,
          realVideo = selectedRealVideoIndexLocked() != null,
          local = RendererPictureRecoveryPolicy.isLocalSource(MPVLib.getPropertyString("path")) &&
            MPVLib.getPropertyBoolean("demuxer-via-network") != true &&
            state.currentItem.networkSource == null,
          cached = position?.takeIf { it.isFinite() && it >= 0.0 }?.let(::positionIsCachedLocked) == true,
        )
        if (result == RendererPictureRecoveryPolicy.Recovery.SEEK && position != null) {
          MPVLib.command("seek", position.toString(), "absolute+exact")
          Log.d(TAG, "Requested decoder picture resync after $reason: generation=${state.generation}")
        }
        result
      }.onFailure { Log.w(TAG, "Could not resync video after $reason", it) }
        .getOrDefault(RendererPictureRecoveryPolicy.Recovery.SKIP)
    }

    // Re-selecting a track or changing a VO can start mpv's own seek. Do not lose the recovery
    // request just because that seek is still running. Retry briefly, at the *then-current*
    // timestamp, only for this core/surface/file/track and only while the target remains safe.
    when (attemptLocked()) {
      RendererPictureRecoveryPolicy.Recovery.WAIT -> {
        Log.d(TAG, "Deferring decoder picture resync after $reason until native seek completes")
        nativeEvents.launch {
          repeat(20) {
            delay(100)
            val result = nativeLock.withLock { attemptLocked() }
            if (result != RendererPictureRecoveryPolicy.Recovery.WAIT) return@launch
          }
          Log.d(TAG, "Decoder picture resync expired after $reason")
        }
      }
      else -> Unit
    }
  }

  private fun deferDetachedDecoderOptionLocked(
    name: String,
    value: String,
  ): Boolean {
    val saved = detachedDecoderRestore ?: return false
    detachedDecoderRestore =
      when (name) {
        "hwdec" -> saved.copy(hwdec = value)
        "vd-lavc-skipframe" -> saved.copy(skipFrame = value)
        else -> return false
      }
    return true
  }

  /**
   * A kept track with no renderer still has its packets decoded, so it moves to the software
   * decoder, which never touches the Android window (MediaCodec would be configured with a null
   * Surface), and decodes keyframes only: background audio of a 4K video then costs a picture every
   * few seconds. The previous values come back with the next renderer.
   */
  private fun useDetachedVideoDecoderLocked(): Boolean {
    val saved =
      detachedDecoderRestore ?: DetachedDecoderOptions(
        hwdec = MPVLib.getPropertyString("hwdec") ?: "no",
        skipFrame = MPVLib.getPropertyString("vd-lavc-skipframe") ?: "default",
      )
    detachedDecoderRestore = saved
    return runCatching {
      MPVLib.setPropertyString("hwdec", "no")
      MPVLib.setPropertyString("vd-lavc-skipframe", "nonkey")
      check(
        MPVLib.getPropertyString("hwdec") == "no" &&
          MPVLib.getPropertyString("vd-lavc-skipframe") == "nonkey",
      )
    }.onFailure { error ->
      Log.w(TAG, "Could not switch the detached video track to light decoding; suspending it instead", error)
    }.isSuccess
  }

  private fun restoreAttachedVideoDecoderLocked() {
    val saved = detachedDecoderRestore ?: return
    detachedDecoderRestore = null
    // The two options are independent. Try both even on a build where one property is not
    // supported; an option readback failure must not strand a valid replacement Surface.
    for ((name, value) in listOf("vd-lavc-skipframe" to saved.skipFrame, "hwdec" to saved.hwdec)) {
      runCatching {
        MPVLib.setPropertyString(name, value)
        val actual = MPVLib.getPropertyString(name)
        if (actual != null && actual != value) Log.w(TAG, "Detached decoder option $name did not restore")
      }.onFailure { error -> Log.w(TAG, "Could not restore decoder option $name after Surface reattachment", error) }
    }
  }

  /** Synchronous property writes plus readback confirm deselection before any vo/wid update. */
  private fun suspendVideoTrackLocked() {
    val current = _state.value
    val selected = MPVLib.getPropertyString("vid")?.toIntOrNull()
    if (selected != null && selected > 0) {
      if (loadedGeneration == current.generation) {
        suspendedVideoTrack = SuspendedVideoTrack(selected, current.generation)
      } else if (current.currentItem?.videoSelection() == PlaybackVideoSelection.IMMEDIATE) {
        deferredVideoSelectionGeneration = current.generation
      }
    }
    MPVLib.setPropertyString("vid", "no")
    check(MPVLib.getPropertyString("vid") == "no") {
      "Video must be disabled before changing the Android output"
    }
    Log.d(
      TAG,
      "Video suspended before Surface change: generation=${current.generation}, " +
        "savedVid=${suspendedVideoTrack?.id}, vid=no",
    )
  }

  private fun restoreSuspendedVideoTrackLocked(completingPositionRestore: Boolean = false) {
    val suspended = suspendedVideoTrack ?: return
    val current = _state.value
    if (suspended.generation != current.generation) {
      suspendedVideoTrack = null
      return
    }
    if (!rendererOutputReady ||
      !current.surfaceAttached ||
      loadedGeneration != current.generation ||
      !canRestoreSuspendedVideoTrack(current.phase, completingPositionRestore)
    ) {
      return
    }

    runCatching {
      MPVLib.setPropertyInt("vid", suspended.id)
      // The JNI setter logs native failures rather than throwing; do not discard the saved
      // selection until the core confirms it. A later renderer/foreground callback can retry.
      check(MPVLib.getPropertyString("vid")?.toIntOrNull() == suspended.id)
    }.onSuccess {
      suspendedVideoTrack = null
      deferredVideoSelectionGeneration = null
        deferredVideoSelectionAwaitingSeekGeneration = 0L
      Log.d(TAG, "Restored video track ${suspended.id} after Surface reattachment")
    }.onFailure { error ->
      Log.w(TAG, "Failed to restore video track ${suspended.id} after Surface reattachment", error)
    }
  }

  /**
   * Cookie, TLS, cache and reconnect settings. Only libmpv's network protocols read them, and they
   * are all runtime properties, so they are applied on the first item that actually opens over the
   * network instead of on every core init. A local file never pays for them.
   */
  private fun applyStreamingOptionsLocked(playableUri: String) {
    if (streamingOptionsApplied) return
    if (!playableUri.requiresStreamingOptions()) return
    val context = applicationContext ?: return
    streamingOptionsApplied = true

    // Prefer the highest-bitrate rendition of an HLS master playlist by default. This is mpv's own
    // default (`max`); `no` means "don't select by bitrate" and makes mpv pick the first variant,
    // which is almost always the lowest quality one. Users can still switch renditions from the
    // video quality sheet, and an explicit `hls-bitrate` in mpv.conf takes precedence.
    setPropertyString("hls-bitrate", "max")
    setPropertyString("cookies", "yes")
    setPropertyString("cookies-file", AndroidCookieJar.playbackCookieFile(context).absolutePath)
    setPropertyString("cache", "auto")
    setPropertyString("cache-pause", "yes")
    setPropertyString("demuxer-max-bytes", "64MiB")
    setPropertyString("tls-verify", "yes")
    setPropertyString("tls-ca-file", "${context.filesDir.path}/cacert.pem")
    // Recover boundedly from transient HTTP/TLS disconnects, including non-seekable live inputs.
    // Do not use reconnect_at_eof globally: a legitimate VOD EOF must still finish normally.
    setPropertyString(
      "demuxer-lavf-o",
      "http_persistent=0,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1," +
        "reconnect_delay_max=5,reconnect_max_retries=5,reconnect_delay_total_max=20",
    )
    // demuxer-lavf-o only reaches demuxer-internal opens (HLS/DASH segments). The primary http(s)
    // URL is opened by stream_lavf, which reads stream-lavf-o; without it a dropped connection or
    // one failed seek-reopen permanently stalls network playback (endless buffering). Persistent
    // connections are pointless against the loopback proxies, which close every response.
    val viaLoopbackProxy = playableUri.startsWith("http://127.0.0.1:")
    setPropertyString(
      "stream-lavf-o",
      (if (viaLoopbackProxy) "http_persistent=0," else "") +
        "reconnect=1,reconnect_on_network_error=1,reconnect_on_http_error=5xx," +
        "reconnect_streamed=1,reconnect_delay_max=5,reconnect_max_retries=5,reconnect_delay_total_max=20",
    )
    Log.d(TAG, "Applied streaming options for the first network item of this core")
  }

  private fun String.requiresStreamingOptions(): Boolean {
    val scheme = substringBefore("://", missingDelimiterValue = "").lowercase()
    if (scheme.isEmpty()) return false
    return scheme in STREAMING_OPTION_SCHEMES
  }

  private fun cueSheetFor(item: PlaybackItem): File? {
    if (item.audiobook != null || item.networkSource != null || !item.isDefinitelyAudioOnly()) return null
    val context = applicationContext ?: return null
    return runCatching {
      val path = item.originalUri.takeIf { it.startsWith('/') } ?: Uri.parse(item.originalUri).resolveLocalPath(context)
      path?.let(CueSheet::forAudioFile)
    }.getOrNull()
  }

  private fun loadNetworkCueSheetLocked(
    item: PlaybackItem?,
    generation: Long,
  ) {
    networkCueJob?.cancel()
    if (networkCueApplied) {
      networkCueApplied = false
      publishChapterCount(MPVLib.getPropertyInt("chapters") ?: 0, generation)
    }
    if (item == null || item.audiobook != null || !item.isDefinitelyAudioOnly()) return
    val source =
      item.networkSource
        ?: NetworkPlaybackUri.parse(item.originalUri)?.let { NetworkPlaybackSource(it.connectionId, it.path.value) }
        ?: return
    networkCueJob =
      networkCueScope.launch {
        val tracks =
          try {
            CueSheet.tracksForNetworkFile(
              org.koin.java.KoinJavaComponent
                .get(app.gyrolet.mpvrx.repository.NetworkRepository::class.java),
              source.connectionId,
              source.relativePath,
            )
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (error: Exception) {
            Log.w(TAG, "Could not read a cue sheet for the network song", error)
            emptyList()
          }
        if (tracks.isEmpty()) return@launch
        val chapters =
          tracks.map { track ->
            MPVNode.MapNode(
              mapOf(
                "title" to MPVNode.StringNode(track.title),
                "time" to MPVNode.DoubleNode(track.startSeconds),
              ),
            )
          }
        withCore(Unit) {
          if (_state.value.generation != generation || loadedGeneration != generation) return@withCore
          MPVLib.setPropertyNode("chapter-list", MPVNode.ArrayNode(chapters.toTypedArray()))
          networkCueApplied = true
          publishChapterCount(tracks.size, generation)
        }
      }
  }

  private fun publishChapterCount(
    count: Int,
    generation: Long,
  ) {
    nativeEvents.launch {
      if (_state.value.generation == generation) eventProperty("chapters", count.toLong())
    }
  }

  fun stepAudioChapter(next: Boolean): Boolean {
    val item = _state.value.currentItem ?: return false
    if (item.audiobook != null || !item.isDefinitelyAudioOnly()) return false
    val count = getPropertyInt("chapters") ?: return false
    val chapter = getPropertyInt("chapter") ?: return false
    if (count < 2) return false
    if (next && chapter >= count - 1) return false
    if (!next && chapter <= 0 && (getPropertyDouble("time-pos") ?: 0.0) <= 3.0) return false
    command("add", "chapter", if (next) "1" else "-1")
    return true
  }

  private fun resolvePlayableUri(item: PlaybackItem): ResolvedPlayable {
    if (app.gyrolet.mpvrx.domain.archive.ZipArchiveMedia
        .isPlaybackUri(item.originalUri)
    ) {
      val context = applicationContext ?: error("Application context is unavailable for ZIP playback")
      val archive =
        app.gyrolet.mpvrx.domain.archive.ZipArchiveMedia
          .openPlayback(context, item.originalUri)
      return ResolvedPlayable(
        archive.uri,
        archive.descriptor?.let { descriptor ->
          NetworkStreamRegistration(
            streamId = "archive-${streamSequence.incrementAndGet()}",
            archiveDescriptor = descriptor,
          )
        },
      )
    }
    val xtreamReference = XtreamPlaybackUri.parse(item.playableUri)
    if (xtreamReference != null) {
      val proxy = XtreamStreamingProxy.getInstance()
      val streamId = "xtream-${streamSequence.incrementAndGet()}"
      val uri =
        proxy.registerStream(
          streamId = streamId,
          reference = xtreamReference,
          headers = item.headers,
          mimeType = item.mimeType ?: "application/octet-stream",
        )
      return ResolvedPlayable(uri, NetworkStreamRegistration(xtreamProxy = proxy, streamId = streamId))
    }

    val reference =
      NetworkPlaybackUri.parse(item.playableUri)
        ?: item.networkSource?.let { source ->
          NetworkPlaybackUri.parse(NetworkPlaybackUri.create(source.connectionId, source.relativePath))
        }
    if (reference != null) {
      val proxy = NetworkStreamingProxy.getInstance()
      val streamId = "playback-${streamSequence.incrementAndGet()}"
      val listedSource =
        item.networkSource?.takeIf {
          it.connectionId == reference.connectionId && it.relativePath == reference.path.value
        }
      val uri =
        proxy.registerStream(
          streamId = streamId,
          connectionId = reference.connectionId,
          filePath = reference.path.value,
          fileSize = listedSource?.fileSize ?: -1L,
          mimeType = item.mimeType ?: "application/octet-stream",
        )
      return ResolvedPlayable(uri, NetworkStreamRegistration(proxy = proxy, streamId = streamId))
    }

    // FFmpeg 9 refuses SHOUTcast v1's "ICY 200 OK" status line, so such radio mounts are played
    // through a loopback relay that presents it as HTTP/1.0. mpv's headers still reach the origin.
    if (HttpUtils.requiresIcyRelay(Uri.parse(item.playableUri))) {
      val streamId = "icy-${streamSequence.incrementAndGet()}"
      IcyCompatibilityProxy.register(streamId, item.playableUri)?.let { uri ->
        return ResolvedPlayable(uri, NetworkStreamRegistration(icyProxy = IcyCompatibilityProxy, streamId = streamId))
      }
    }

    // fd:// descriptors are single-use: mpv consumes and closes them on their first load. Replays
    // of queue items or persisted sessions must re-open a fresh descriptor from the content URI.
    if (item.playableUri.startsWith("fd://") && item.originalUri.startsWith("content://")) {
      val context = applicationContext ?: error("Application context is unavailable for content URI playback")
      val refreshedUri =
        Uri.parse(item.originalUri).openContentFd(context)
          ?: error("Unable to reopen content URI for playback")
      return ResolvedPlayable(refreshedUri)
    }

    if (!item.playableUri.startsWith("content://")) return ResolvedPlayable(item.playableUri)
    val context = applicationContext ?: return ResolvedPlayable(item.playableUri)
    return ResolvedPlayable(Uri.parse(item.playableUri).openContentFd(context) ?: item.playableUri)
  }

  private fun releaseActiveNetworkStreamLocked() {
    val registration = activeNetworkStream
    activeNetworkStream = null
    registration?.let(::releaseNetworkStream)
  }

  private fun releaseAuxiliaryNetworkStreamsLocked() {
    val registrations = auxiliaryNetworkStreams.values.toList()
    auxiliaryNetworkStreams.clear()
    registrations.forEach(::releaseNetworkStream)
  }

  private fun releaseNetworkStream(registration: NetworkStreamRegistration) {
    runCatching {
      registration.archiveDescriptor?.close()
      registration.proxy?.unregisterStream(registration.streamId)
      registration.xtreamProxy?.unregisterStream(registration.streamId)
      registration.icyProxy?.unregister(registration.streamId)
    }.onFailure { error -> Log.w(TAG, "Failed to release network stream", error) }
  }

  private fun observerSnapshot(): List<MPVLib.EventObserver> = observers.toList()

  /** Re-register property flows when a previously destroyed native core is recreated. */
  private fun reobserveTrackedProperties() {
    propBoolean.reobserve()
    propString.reobserve()
    propDouble.reobserve()
    propFloat.reobserve()
    propLong.reobserve()
    propInt.reobserve()
    propNode.reobserve()
  }

  private inline fun <T> withCore(
    default: T,
    allowInitializing: Boolean = false,
    block: () -> T,
  ): T =
    nativeLock.withLock {
      if (!nativeCoreReady && !(allowInitializing && _state.value.phase == PlaybackPhase.INITIALIZING)) {
        return@withLock default
      }
      block()
    }

  private inline fun <T> withReadyCore(
    default: T,
    block: () -> T,
  ): T =
    nativeLock.withLock {
      if (!nativeCoreReady) return@withLock default
      block()
    }

  private fun <T> readProperty(
    property: String,
    read: () -> T?,
  ): T? {
    if (Looper.myLooper() != Looper.getMainLooper() || nativeLock.isHeldByCurrentThread) {
      return withReadyCore(null, read)
    }
    stalledMainThreadRead.get()?.let { stalled ->
      if (!stalled.isDone) return null
      stalledMainThreadRead.compareAndSet(stalled, null)
    }
    if (SystemClock.elapsedRealtime() < mainThreadReadStalledUntilMs.get()) return null
    val future = mainThreadReadExecutor.submit(Callable { withReadyCore(null, read) })
    return try {
      future.get(MAIN_THREAD_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    } catch (_: TimeoutException) {
      stalledMainThreadRead.set(future)
      mainThreadReadStalledUntilMs.set(
        SystemClock.elapsedRealtime() + MAIN_THREAD_READ_STALL_COOLDOWN_MS,
      )
      Log.w(TAG, "mpv did not answer '$property' within ${MAIN_THREAD_READ_TIMEOUT_MS}ms; skipping main-thread read")
      null
    } catch (_: InterruptedException) {
      Thread.currentThread().interrupt()
      stalledMainThreadRead.set(future)
      mainThreadReadStalledUntilMs.set(
        SystemClock.elapsedRealtime() + MAIN_THREAD_READ_STALL_COOLDOWN_MS,
      )
      null
    } catch (e: ExecutionException) {
      throw e.cause ?: e
    }
  }

  private inline fun updateState(transform: (PlaybackSessionState) -> PlaybackSessionState) {
    _state.update { previous ->
      val next = transform(previous)
      // Every pause, stop, error, shutdown and source/generation change invalidates the old stall
      // synchronously, including transitions that do not produce another cache-property event.
      if (next.isBuffering &&
        (
          next.paused ||
            next.phase !in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
            next.activeGeneration != next.generation ||
            next.generation != previous.generation ||
            next.currentItem?.stableId != previous.currentItem?.stableId ||
            next.currentItem?.playableUri != previous.currentItem?.playableUri
        )
      ) {
        next.copy(bufferingReason = null)
      } else {
        next
      }
    }
  }
}

// Keep the ordinary two-second rule for seeks, interrupted streams and incomplete files.
// Limit the alternate-track exception to the final minute and final 5% of a local file.
internal fun isShortTrackEnd(
  duration: Double,
  position: Double,
  eof: Boolean,
  paused: Boolean,
  seeking: Boolean,
  network: Boolean,
): Boolean =
  eof && paused && !seeking && !network && duration.isFinite() && duration > 0.0 &&
    position.isFinite() && position in (duration - minOf(60.0, duration * 0.05))..duration
