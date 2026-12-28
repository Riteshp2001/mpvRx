/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

@file:Suppress("DEPRECATION")

package app.gyrolet.mpvrx.ui.player

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.SQLException
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import androidx.media.utils.MediaConstants.SESSION_EXTRAS_KEY_SLOT_RESERVATION_SKIP_TO_PREV
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.data.lyrics.LyricsTranslationService
import app.gyrolet.mpvrx.database.entities.PlaybackStateEntity
import app.gyrolet.mpvrx.database.repository.PlaylistRepository
import app.gyrolet.mpvrx.domain.playbackstate.repository.PlaybackStateRepository
import app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository
import app.gyrolet.mpvrx.domain.thumbnail.getArtwork
import app.gyrolet.mpvrx.domain.torrent.TorrentStreamingEngine
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.BrowserPreferences
import app.gyrolet.mpvrx.preferences.GesturePreferences
import app.gyrolet.mpvrx.preferences.MpvConfigControlledFeatures
import app.gyrolet.mpvrx.preferences.MpvConfigOverridePolicy
import app.gyrolet.mpvrx.preferences.NotificationButton
import app.gyrolet.mpvrx.preferences.NotificationButtonProfile
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.SubtitlesPreferences
import app.gyrolet.mpvrx.preferences.notificationSeekStep
import app.gyrolet.mpvrx.repository.lyrics.LyricsRepository
import app.gyrolet.mpvrx.ui.components.AppToast
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.floating.FloatingLyricsController
import app.gyrolet.mpvrx.ui.player.floating.PopupPlayerWindow
import app.gyrolet.mpvrx.ui.player.floating.popupVideo
import app.gyrolet.mpvrx.utils.history.RecentlyPlayedOps
import app.gyrolet.mpvrx.utils.logging.Log
import app.gyrolet.mpvrx.utils.media.PlaybackStateEvents
import app.gyrolet.mpvrx.utils.storage.FileTypeUtils
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Background playback service for mpv, modelled on mpv-android's BackgroundPlaybackService. While
 * playback continues off the player screen it is a mediaPlayback foreground service whose plain
 * MediaStyle notification points to this service's MediaSession. The player binds this same
 * session while it is on screen, so system
 * and Bluetooth controls keep working there without a notification, exactly as in mpv-android.
 */
class MediaPlaybackService :
  MediaBrowserServiceCompat(),
  MPVLib.EventObserver,
  KoinComponent {
  companion object {
    private const val TAG = "MediaPlaybackService"

    private const val NOTIFICATION_ID = 1

    // mpv-android's minimum-importance background playback channel.
    private const val NOTIFICATION_CHANNEL_ID = "mpvrx_background_playback"

    // The silent notification for media whose notification is off. Unlike a MediaStyle one tied to
    // a session, which Android shows even from a blocked channel, the user can turn it off.
    private const val QUIET_NOTIFICATION_CHANNEL_ID = "mpvrx_quiet_playback"
    private val LEGACY_NOTIFICATION_CHANNEL_IDS = listOf("mpvrx_media_playback", "mpvrx_playback_channel")
    private const val PLAYBACK_STATE_SAVE_INTERVAL_MS = 5000L
    private const val MEDIA_SESSION_UPDATE_INTERVAL_MS = 1000L

    // Scrubbing jumps the position on every step. Jumps republish at most this often, the last one late.
    private const val POSITION_JUMP_PUBLISH_INTERVAL_MS = 500L
    private const val MEDIA_SESSION_DRIFT_TOLERANCE_SECONDS = 2.0
    private const val MAX_MEDIA_SESSION_QUEUE_ITEMS = 200

    // MediaMetadata.Builder scales a DISPLAY_ICON over this size itself; keep owned artwork at
    // or under it so that framework scale (which aborts in HWUI on a bad bitmap) never runs.
    private const val NOTIFICATION_ARTWORK_MAX_PX = 512
    private const val VIDEO_CONTENT_INTENT_REQUEST_CODE = 1100
    private const val AUDIO_CONTENT_INTENT_REQUEST_CODE = 1101
    private const val CLOSE_ACTION_REQUEST_CODE = 1004
    private const val PLAYBACK_MODE_ACTION_REQUEST_CODE = 1005

    // Side buttons other than Close and the playback mode add their NotificationButton ordinal.
    private const val SIDE_BUTTON_REQUEST_CODE = 1010
    private const val ACTION_NOTIFICATION_PLAYBACK_MODE = "app.gyrolet.mpvrx.action.NOTIFICATION_PLAYBACK_MODE"
    private const val ACTION_NOTIFICATION_REWIND = "app.gyrolet.mpvrx.action.NOTIFICATION_REWIND"
    private const val ACTION_NOTIFICATION_FORWARD = "app.gyrolet.mpvrx.action.NOTIFICATION_FORWARD"
    private const val ACTION_NOTIFICATION_PREVIOUS_CHAPTER = "app.gyrolet.mpvrx.action.NOTIFICATION_PREVIOUS_CHAPTER"
    private const val ACTION_NOTIFICATION_NEXT_CHAPTER = "app.gyrolet.mpvrx.action.NOTIFICATION_NEXT_CHAPTER"
    private const val ACTION_NOTIFICATION_SPEED = "app.gyrolet.mpvrx.action.NOTIFICATION_SPEED"

    // Only the notification sends these; none of them may promote the service or take audio focus.
    private val NOTIFICATION_ONLY_ACTIONS =
      setOf(
        ACTION_NOTIFICATION_PLAYBACK_MODE,
        ACTION_NOTIFICATION_REWIND,
        ACTION_NOTIFICATION_FORWARD,
        ACTION_NOTIFICATION_PREVIOUS_CHAPTER,
        ACTION_NOTIFICATION_NEXT_CHAPTER,
        ACTION_NOTIFICATION_SPEED,
      )
    private val NO_SIDE_BUTTONS = NotificationSideButtons(left = null, right = null)
    const val ACTION_OPEN_PLAYER = "app.gyrolet.mpvrx.action.OPEN_PLAYER_FROM_NOTIFICATION"
    const val ACTION_NOTIFICATION_PREVIOUS = "app.gyrolet.mpvrx.action.NOTIFICATION_PREVIOUS"
    const val ACTION_NOTIFICATION_PLAY_PAUSE = "app.gyrolet.mpvrx.action.NOTIFICATION_PLAY_PAUSE"
    const val ACTION_NOTIFICATION_NEXT = "app.gyrolet.mpvrx.action.NOTIFICATION_NEXT"
    const val ACTION_NOTIFICATION_SHUFFLE = "app.gyrolet.mpvrx.action.NOTIFICATION_SHUFFLE"
    const val ACTION_NOTIFICATION_FAVORITE = "app.gyrolet.mpvrx.action.NOTIFICATION_FAVORITE"
    const val ACTION_NOTIFICATION_STOP = "app.gyrolet.mpvrx.action.NOTIFICATION_STOP"
    private const val ACTION_SHOW_POPUP = "app.gyrolet.mpvrx.action.SHOW_POPUP_PLAYER"
    private const val EXTRA_POPUP_OWNER = "popup_owner"
    private const val EXTRA_POPUP_GENERATION = "popup_generation"
    private const val EXTRA_POPUP_GO_HOME = "popup_go_home"
    const val EXTRA_EXTERNAL_DISPLAY_ACTIVE = "external_display_active"

    @Volatile
    internal var thumbnail: Bitmap? = null

    @Volatile
    private var activeInstance: MediaPlaybackService? = null

    /**
     * Set from the moment playback leaves the player screen until it is back on screen or ends. As
     * in mpv-android, where the started service is the notification, nothing else decides whether
     * the notification is shown.
     */
    @Volatile
    private var backgroundRequested = false

    // mpv-android's stopServiceHandler: the player's return to the screen stops the service late.
    private const val STOP_BACKGROUND_DELAY_MS = 1_000L

    // Bounded re-checks for an eof-reached edge whose position validation raced a settling seek.
    private const val EOF_VALIDATION_RETRY_DELAY_MS = 200L
    private const val EOF_VALIDATION_RETRY_ATTEMPTS = 25
    private val stopBackgroundHandler = Handler(Looper.getMainLooper())
    private val stopBackgroundRunnable = Runnable { if (activeInstance?.isPopupPlayerOpen != true) stopBackground() }

    internal fun requestPopupPlayer(
      context: Context,
      ownerToken: Long,
      generation: Long,
      goHome: Boolean,
    ): Boolean {
      val intent =
        Intent(context, MediaPlaybackService::class.java)
          .setAction(ACTION_SHOW_POPUP)
          .putExtra(EXTRA_POPUP_OWNER, ownerToken)
          .putExtra(EXTRA_POPUP_GENERATION, generation)
          .putExtra(EXTRA_POPUP_GO_HOME, goHome)
      try {
        ContextCompat.startForegroundService(context, intent)
        return true
      } catch (error: IllegalStateException) {
        Log.w(TAG, "Could not start the popup playback service", error)
      } catch (error: SecurityException) {
        Log.w(TAG, "Could not start the popup playback service", error)
      }
      return false
    }

    /**
     * mpv-android's onPause: playback goes on off the player screen, so the service starts and
     * always posts its notification. Call it while the app is still visible. Like mpv-android, a
     * start cancels the stop still pending from the player's last return to the screen.
     */
    internal fun startBackground(
      context: Context,
      intent: Intent,
    ): Boolean {
      stopBackgroundHandler.removeCallbacks(stopBackgroundRunnable)
      backgroundRequested = true
      return runCatching { ContextCompat.startForegroundService(context, intent) }
        .onFailure { error ->
          backgroundRequested = false
          Log.e(TAG, "Could not start the playback service", error)
        }.isSuccess
    }

    /**
     * mpv-android's onResume: the player is on screen again, so the notification goes after a short
     * delay. A quick trip away and back keeps it, and a start still on its way is answered first.
     */
    internal fun stopBackgroundDelayed() {
      stopBackgroundHandler.removeCallbacks(stopBackgroundRunnable)
      stopBackgroundHandler.postDelayed(stopBackgroundRunnable, STOP_BACKGROUND_DELAY_MS)
    }

    /**
     * The notification goes now: the delay after the player's return ran out, or the player closed.
     * A bound service stays alive for the MediaSession, and a start still on its way removes its own
     * card.
     */
    internal fun stopBackground() {
      stopBackgroundHandler.removeCallbacks(stopBackgroundRunnable)
      backgroundRequested = false
      activeInstance?.leaveForeground("background playback ended")
    }

    private val foregroundActiveState = MutableStateFlow(false)
    internal val foregroundActive = foregroundActiveState.asStateFlow()

    private fun publishForegroundActive() {
      foregroundActiveState.value = isForegroundActive()
    }

    fun isForegroundActive(): Boolean =
      activeInstance?.let { service ->
        service.foregroundReady && !activityForeground && !service.handingBackToActivity
      } == true

    /** True while the service shows the background notification for playback off the player screen. */
    internal fun isNotificationOwnerReady(): Boolean = activeInstance?.foregroundReady == true

    /**
     * True while a PlayerActivity is the active foreground owner of the shared playback session
     * (e.g. the full player is visible and playing, including audio-only media that has no
     * attached video surface). The service must not steal audio focus from it.
     *
     * Entering the foreground is an ownership handoff, not a service teardown: the service keeps
     * the MediaSession/notification alive but releases audio focus to PlayerActivity. Leaving the
     * foreground clears the handoff marker so detached playback can take ownership again.
     */
    @Volatile
    var activityForeground = false
      set(value) {
        field = value
        activeInstance?.let { service ->
          if (value) {
            service.handingBackToActivity = true
            service.abandonAudioOwnership()
            service.hidePopupPlayer()
          } else {
            service.handingBackToActivity = false
            // The foreground owner may have consumed the eof-reached edge with a failed
            // position validation (scrub-to-end race), after which no new property edge
            // will come; re-check once as detached ownership takes over. The handler's own
            // guards (generation, handled marker, eof property, position) make this a
            // no-op unless a real end-of-file is actually pending.
            service.serviceScope.launch {
              service.handleDetachedEndOfFile(PlaybackSession.state.value.generation)
            }
          }
          service.updatePlaybackWakeLock()
        }
        publishForegroundActive()
      }

    internal fun takeAudioOwnershipForDetachedPlayback(): Boolean = activeInstance?.takeAudioOwnership() == true

    /** Whether [item] currently plays as audio (music layout), even if the file has video. */
    internal fun playsAsAudio(item: PlaybackItem): Boolean =
      activeInstance?.let { service -> service.resolveNotificationIsAudio(item, service.notificationIsAudio) } == true

    /** Whether the favorite of [item] is a music one, as the notification's heart files it. */
    internal fun favoritePlaysAsAudio(item: PlaybackItem): Boolean = playsAsAudio(item)

    /** A play action by the user: takes focus back even from an app that only borrowed it. */
    internal fun reclaimAudioFocusForPlay(): Boolean = activeInstance?.takeAudioOwnership(reclaim = true) == true

    // In-app full player transport. It shares the detached owner's queue handling, notification
    // updates and forced state saves, exactly like the notification and media-session controls.
    internal fun skipToNextFromApp(): Boolean = activeInstance?.playNextFromSession() == true

    /**
     * A scrub in the in-app player settled at the end of the file; the detached owner
     * re-checks end-of-file deterministically instead of relying on the one-shot edge.
     */
    internal fun handleSeekSettledAtEndFromApp(): Boolean =
      activeInstance?.handleDetachedSeekSettledAtEnd() == true

    internal fun skipToPreviousFromApp() {
      activeInstance?.playPreviousFromSession()
    }

    internal fun playQueueItemFromApp(index: Int): Boolean = activeInstance?.playQueueItemFromSession(index) == true

    internal fun removeQueueItemFromApp(index: Int): Boolean = activeInstance?.removeQueueItemFromSession(index) == true

    internal fun setExternalDisplayActive(active: Boolean) {
      activeInstance?.updateExternalDisplayWakeLock(active)
    }

    /**
     * Marks that playback is being handed back to a foreground Activity (e.g. reopening the
     * player from the Mini Player / playback notification). Release the service-owned focus
     * immediately, but never mutate mpv's pause state: the foreground Activity will acquire
     * focus in its normal lifecycle. This makes the handoff lossless even when notification
     * re-entry and service teardown are delivered in different Android lifecycle turns.
     */
    internal fun prepareForActivityHandoff() {
      activeInstance?.let { service ->
        service.handingBackToActivity = true
        service.abandonAudioOwnership()
        service.updatePlaybackWakeLock()
      }
    }

    /**
     * Only the window between a handoff request and the Activity reaching the foreground. Once the
     * player is on screen it owns audio focus again, and a focus loss there (another app playing)
     * must pause it instead of being mistaken for the service's handoff.
     */
    internal fun isActivityHandoffInProgress(): Boolean =
      !activityForeground && activeInstance?.handingBackToActivity == true

    /** Releases every service-owned MPV access before an Activity destroys the global core. */
    internal fun prepareForMpvShutdown() {
      activeInstance?.let { service ->
        runCatching { service.releaseMpvAccessBeforeShutdown() }
          .onFailure { error -> Log.e(TAG, "Error preparing service for MPV shutdown", error) }
      }
    }

    internal fun stopForTerminalDismissal() {
      val service = activeInstance
      if (service != null && !service.mpvAccessReleased) {
        // The dismissed picture-in-picture player is already closing itself.
        service.stopPlaybackAndService(force = true, closeVisiblePlayer = false)
      } else {
        PlaybackSession.stop(clearQueue = true)
      }
    }

    private fun createNotificationChannels(context: Context) {
      val manager = context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
      LEGACY_NOTIFICATION_CHANNEL_IDS.forEach { id ->
        runCatching { manager.deleteNotificationChannel(id) }
          .onFailure { error -> Log.w(TAG, "Could not delete the old notification channel $id", error) }
      }
      val channel =
        NotificationChannel(
          NOTIFICATION_CHANNEL_ID,
          context.getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_MIN,
        ).apply {
          description = context.getString(R.string.notification_channel_description)
          setShowBadge(false)
          enableLights(false)
          enableVibration(false)
          setSound(null, null)
        }
      val quietChannel =
        NotificationChannel(
          QUIET_NOTIFICATION_CHANNEL_ID,
          context.getString(R.string.notification_quiet_channel_name),
          NotificationManager.IMPORTANCE_MIN,
        ).apply {
          description = context.getString(R.string.notification_quiet_channel_description)
          setShowBadge(false)
          enableLights(false)
          enableVibration(false)
          setSound(null, null)
          lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
      manager.createNotificationChannels(listOf(channel, quietChannel))
    }

    /** Android's settings for the silent notification, the only place it can be turned off. */
    internal fun openQuietNotificationSettings(context: Context) {
      createNotificationChannels(context)
      val channelSettings =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
          .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
          .putExtra(Settings.EXTRA_CHANNEL_ID, QUIET_NOTIFICATION_CHANNEL_ID)
      val appSettings =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      runCatching { context.startActivity(channelSettings) }
        .recoverCatching { context.startActivity(appSettings) }
        .onFailure { error -> Log.w(TAG, "Could not open the notification settings", error) }
    }
  }

  private val binder = MediaPlaybackBinder()
  private lateinit var mediaSession: MediaSessionCompat
  private val playerPreferences: PlayerPreferences by inject()
  private val audioPreferences: AudioPreferences by inject()
  private val browserPreferences: BrowserPreferences by inject()
  private val thumbnailRepository: ThumbnailRepository by inject()
  private val gesturePreferences: GesturePreferences by inject()
  private val playbackStateRepository: PlaybackStateRepository by inject()
  private val playlistRepository: PlaylistRepository by inject()
  private val torrentStreamingEngine: TorrentStreamingEngine by inject()
  private val subtitlesPreferences: SubtitlesPreferences by inject()
  private val lyricsRepository: LyricsRepository by inject()
  private val lyricsTranslationService: LyricsTranslationService by inject()
  private var floatingLyrics: FloatingLyricsController? = null
  private val notificationFallbackArtwork by lazy {
    Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).also { bitmap ->
      val canvas = Canvas(bitmap)
      // Some notification shades draw light controls but need artwork to pick a dark background.
      canvas.drawColor(Color.rgb(39, 31, 55))
      checkNotNull(ContextCompat.getDrawable(this, R.drawable.ic_launcher_monochrome)).apply {
        setBounds(24, 24, 104, 104)
        draw(canvas)
      }
    }
  }

  // Audio decision for loads this service drives on its own (detached playback), using the
  // same TrackSelector rules as the Activity path.
  private val detachedTrackSelector: TrackSelector by lazy {
    TrackSelector(audioPreferences, subtitlesPreferences)
  }

  @Volatile
  private var detachedRestoreGeneration: Long = 0L
  private var detachedRestoreJob: Job? = null

  private var mediaIdentifier = ""
  private var mediaTitle = ""
  private var mediaArtist = ""
  private var mediaAlbum = ""
  private var mediaUri: String? = null
  private var activeArtworkUri: String? = null
  private var notificationFormat: NotificationFormat? = null
  private var paused = false
  private var playbackSpeed = 1.0f
  private var activeQueueItemId: Long = MediaSessionCompat.QueueItem.UNKNOWN_ID.toLong()
  private var publishedQueueIndexes: Map<Long, Int> = emptyMap()

  // Playlist state — mirrored from PlayerActivity so the notification intent can restore it. Kept in
  // a flow so the notification's favorite follows a change of how the same item plays.
  private data class AudioPresentation(
    val isAudio: Boolean = false,
    val itemId: String? = null,
  )

  private val audioPresentation = MutableStateFlow(AudioPresentation())
  private var notificationIsAudio: Boolean
    get() = audioPresentation.value.isAudio
    set(value) = audioPresentation.update { it.copy(isAudio = value) }
  private var audioPresentationItemId: String?
    get() = audioPresentation.value.itemId
    set(value) = audioPresentation.update { it.copy(itemId = value) }

  @Volatile
  private var lastSessionUpdateTime = 0L

  @Volatile
  private var lastPublishedPositionSeconds = 0.0

  @Volatile
  private var lastPlaybackStateSaveTime = 0L

  // What the MediaSession last told the system, which extrapolates position from it.
  @Volatile
  private var sessionPositionSeconds = 0.0

  @Volatile
  private var sessionPositionUpdatedAt = 0L

  @Volatile
  private var sessionPositionSpeed = 0f

  // Transport actions never change; creating a PendingIntent is a binder call per notification.
  private val transportIntents = java.util.concurrent.ConcurrentHashMap<String, PendingIntent>()

  // What the side buttons need beyond the session: chapter counts and the current item's favorite
  // state keyed by its stable id.
  private var nativeChapterCount = 0
  private var audiobookChapterCount = 0
  private var favoriteMedia: Pair<String, Boolean>? = null
  private var publishedSideButtons: NotificationSideButtons? = null
  private var previousSlotReserved: Boolean? = null

  // Timeline state published through the MediaSession.
  @Volatile
  private var currentPositionSeconds: Double = 0.0
  private var mediaDurationSeconds: Double = 0.0
  private var lastThumbnailSource: WeakReference<Bitmap>? = null

  // Replaced when a released instance is re-armed for new playback (rearmAfterMpvRelease).
  private var serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var playbackStateSaveJob: Job? = null

  // Only touched from the libmpv event thread.
  private var positionJumpPublishJob: Job? = null
  private var favoriteActionJob: Job? = null

  @Volatile private var mpvAccessReleased = false

  // A core shutdown clears PlaybackSession's observers; the restarted core needs this one again.
  private var mpvObserverRegistered = false

  // The latest start, so leaving the foreground never stops a start that is still on its way.
  private var lastStartId = 0

  // Detached during an mpv shutdown; kept to attach again when the instance is re-armed.
  private var sessionCallback: MediaSessionCompat.Callback? = null
  private var usesAudioBackgroundPlayback = false
    set(value) {
      if (field != value) {
        field = value
        floatingLyrics?.onPlaybackKindChanged()
      }
    }
  private var externalDisplayWakeLock: PowerManager.WakeLock? = null
  private var playbackWakeLock: PowerManager.WakeLock? = null
  private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
  private val keyguardManager by lazy { getSystemService(KEYGUARD_SERVICE) as KeyguardManager }
  private val powerManager by lazy { getSystemService(POWER_SERVICE) as PowerManager }

  // Mutated from the framework's audio-focus callback thread as well as serviceScope and the
  // Activity's main thread; stale reads here strand focus and permanently duck other apps.
  @Volatile private var audioFocusRequest: AudioFocusRequest? = null

  @Volatile private var ownsAudioFocus = false

  @Volatile private var hasAudioFocus = false

  @Volatile
  private var handingBackToActivity = false
    set(value) {
      field = value
      publishForegroundActive()
    }

  private var popupWindow: PopupPlayerWindow? = null
  private var popupSkipJob: Job? = null
  internal val isPopupPlayerOpen: Boolean get() = popupWindow != null

  @Volatile private var resumeAfterFocusGain = false

  @Volatile private var volumeBeforeDuck: Double? = null
  private var noisyReceiverRegistered = false
  private var playbackObserversStarted = false
  private var handledEofGeneration: Long? = null
  private var eofValidationRetryJob: Job? = null

  @Volatile
  private var foregroundReady = false
    set(value) {
      field = value
      updatePlaybackWakeLock()
      publishForegroundActive()
    }

  // The foreground notification is the silent one. It never changes, so it is posted only once.
  private var quietNotificationPosted = false
  private val audioFocusChangeListener =
    AudioManager.OnAudioFocusChangeListener { change ->
      if (mpvAccessReleased || handingBackToActivity || audioPreferences.ignoreAudioFocus.get()) {
        return@OnAudioFocusChangeListener
      }
      when (change) {
        AudioManager.AUDIOFOCUS_LOSS -> {
          resumeAfterFocusGain = false
          PlaybackSession.setPropertyBoolean("pause", true)
          abandonAudioOwnership()
        }
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
          hasAudioFocus = false
          resumeAfterFocusGain =
            resumeAfterFocusGain ||
            PlaybackSession.getPropertyBoolean("pause") == false
          PlaybackSession.setPropertyBoolean("pause", true)
        }
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
          if (volumeBeforeDuck == null) {
            PlaybackSession.getPropertyDouble("volume")?.let { volume ->
              volumeBeforeDuck = volume
              PlaybackSession.setPropertyDouble("volume", volume * 0.5)
            }
          }
        }
        AudioManager.AUDIOFOCUS_GAIN -> {
          if (!ownsAudioFocus) return@OnAudioFocusChangeListener
          hasAudioFocus = true
          restoreDuckedVolume()
          if (resumeAfterFocusGain) PlaybackSession.resumePlaybackUnlessAtEof()
          resumeAfterFocusGain = false
        }
      }
    }
  private val noisyReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(
        context: Context?,
        intent: Intent?,
      ) {
        // Headphone disconnection still pauses detached playback when focus handling is disabled.
        if (canHandleDetachedTransport() &&
          intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY
        ) {
          PlaybackSession.setPropertyBoolean("pause", true)
        }
      }
    }

  private val popupScreenReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(
        context: Context,
        intent: Intent,
      ) {
        if (intent.action == Intent.ACTION_SCREEN_OFF &&
          isPopupPlayerOpen &&
          !playerPreferences.videoBackgroundPlayback.get()
        ) {
          pausePopupPlayback()
        }
      }
    }

  inner class MediaPlaybackBinder : Binder() {
    fun getService() = this@MediaPlaybackService
  }

  // The bound full player, told when a stop ends playback while it is on screen.
  private var playerActivity: WeakReference<PlayerActivity>? = null

  internal fun attachPlayerActivity(activity: PlayerActivity) {
    playerActivity = WeakReference(activity)
  }

  internal fun detachPlayerActivity(activity: PlayerActivity) {
    if (playerActivity?.get() === activity) playerActivity = null
  }

  private fun updateExternalDisplayWakeLock(active: Boolean) {
    if (active) {
      if (externalDisplayWakeLock?.isHeld != true) {
        externalDisplayWakeLock =
          powerManager
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$TAG:external-display")
            .apply { acquire() }
      }
    } else {
      externalDisplayWakeLock?.let { if (it.isHeld) it.release() }
      externalDisplayWakeLock = null
    }
  }

  /** The foreground notification alone does not keep the CPU running with the screen off. */
  @Synchronized
  private fun updatePlaybackWakeLock() {
    val state = PlaybackSession.state.value
    val shouldHold =
      foregroundReady &&
        !mpvAccessReleased &&
        !activityForeground &&
        !handingBackToActivity &&
        !state.paused &&
        state.currentItem != null &&
        state.phase in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
    runCatching {
      if (shouldHold) {
        val wakeLock =
          playbackWakeLock ?: powerManager
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$TAG:background-playback")
            .apply { setReferenceCounted(false) }
            .also { playbackWakeLock = it }
        // A movie can outlive any fixed timeout; pause/stop/handoff/shutdown release this lock.
        if (!wakeLock.isHeld) wakeLock.acquire()
      } else {
        playbackWakeLock?.let { if (it.isHeld) it.release() }
      }
    }.onFailure { error -> Log.e(TAG, "Could not update background playback wake lock", error) }
  }

  override fun onCreate() {
    super.onCreate()
    Log.d(TAG, "Service created")

    activeInstance = this
    mpvAccessReleased = false
    handingBackToActivity = false

    // The channel must exist before startForeground(). The session lives as long as this service,
    // bound by the player on screen and started when playback goes on off screen.
    createNotificationChannels(this)
    setupMediaSession()
    startPlaybackObservers()
    publishSession()
  }

  private fun startPlaybackObservers() {
    if (playbackObserversStarted) return
    playbackObserversStarted = true
    serviceScope.launch {
      audioPreferences.floatingLyricsEnabled.changes().distinctUntilChanged().collect { wanted ->
        if (!wanted ||
          app.gyrolet.mpvrx.utils.device.DeviceFormFactor
            .isTelevision(this@MediaPlaybackService)
        ) {
          stopFloatingLyrics()
          return@collect
        }
        if (floatingLyrics != null) return@collect
        val controller =
          FloatingLyricsController(
            context = this@MediaPlaybackService,
            preferences = audioPreferences,
            playerPreferences = playerPreferences,
            lyricsRepository = lyricsRepository,
            translations = lyricsTranslationService,
            thumbnails = thumbnailRepository,
            scope = serviceScope,
            isAudio = { resolveNotificationIsAudio(it, usesAudioBackgroundPlayback) },
            openPlayer = {
              if (!mpvAccessReleased) {
                try {
                  buildContentIntent().send()
                } catch (error: PendingIntent.CanceledException) {
                  Log.e(TAG, "Could not open the player from floating lyrics", error)
                  AppToast
                    .makeText(
                      this@MediaPlaybackService,
                      R.string.floating_lyrics_unavailable,
                      AppToast.LENGTH_LONG,
                    ).show()
                }
              }
            },
            togglePlay = {
              if (!mpvAccessReleased && ::mediaSession.isInitialized) {
                if (PlaybackSession.state.value.paused) {
                  mediaSession.controller.transportControls.play()
                } else {
                  mediaSession.controller.transportControls.pause()
                }
              }
            },
            previous = {
              if (!mpvAccessReleased &&
                ::mediaSession.isInitialized
              ) {
                mediaSession.controller.transportControls.skipToPrevious()
              }
            },
            next = {
              if (!mpvAccessReleased &&
                ::mediaSession.isInitialized
              ) {
                mediaSession.controller.transportControls.skipToNext()
              }
            },
            seek = {
              if (!mpvAccessReleased &&
                ::mediaSession.isInitialized
              ) {
                mediaSession.controller.transportControls.seekTo(it)
              }
            },
          )
        floatingLyrics = controller
        controller.start()
      }
    }

    ContextCompat.registerReceiver(
      this,
      noisyReceiver,
      IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
      ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    noisyReceiverRegistered = true

    serviceScope.launch {
      // Includes pause, EOF, error, stop and native shutdown; no periodic wake-up timer.
      PlaybackSession.state.collect { session ->
        if (isPopupPlayerOpen &&
          (session.currentItem == null ||
            session.currentItem.declaredMediaKind() == DeclaredPlaybackMediaKind.AUDIO ||
            session.phase == PlaybackPhase.ERROR)
        ) {
          dismissPopupPlayer()
        } else if (!session.paused && isPopupPlaybackBlockedByScreen()) {
          pausePopupPlayback()
        }
        updatePlaybackWakeLock()
      }
    }

    serviceScope.launch {
      // The session and notification mirror playback: a file that finishes loading, buffers, or
      // restores a paused position does not always emit a separate pause event. As on mpv-android,
      // only a core shutdown takes the notification down here; loading, a stop in progress or an
      // error keep it. Playback that ends (close, stop, end of queue) leaves through its own path.
      PlaybackSession.state
        .map { Triple(it.generation, it.phase, it.paused to it.bufferingReason) }
        .distinctUntilChanged()
        .collect { (_, phase, _) ->
          ensureMpvObserver(phase)
          val state = PlaybackSession.state.value
          val pauseChanged = paused != state.paused
          paused = state.paused
          updateMediaSessionPlaybackState()
          if (phase == PlaybackPhase.UNINITIALIZED) {
            // mpv-android stops its service when mpv shuts down.
            if (foregroundReady) {
              backgroundRequested = false
              leaveForeground("the player core shut down")
            }
            return@collect
          }
          if (pauseChanged) updateNotification()
        }
    }


    serviceScope.launch {
      audioPreferences.ignoreAudioFocus.changes().distinctUntilChanged().collect { ignore ->
        if (mpvAccessReleased) return@collect
        if (ignore) {
          abandonAudioOwnership()
        } else if (canHandleDetachedTransport() &&
          PlaybackSession.getPropertyBoolean("pause") == false &&
          !takeAudioOwnership()
        ) {
          PlaybackSession.setPropertyBoolean("pause", true)
        }
      }
    }

    serviceScope.launch {
      // Audio always keeps playing in the background. Turning the video switch off ends a video
      // that is already playing there.
      playerPreferences.videoBackgroundPlayback.changes().distinctUntilChanged().drop(1).collect { enabled ->
        if (!enabled && isPopupPlaybackBlockedByScreen()) pausePopupPlayback()
        val item = PlaybackSession.state.value.currentItem
        val isAudio =
          item != null && (item.audiobook != null || resolveNotificationIsAudio(item, usesAudioBackgroundPlayback))
        // Only a video that already plays detached; a player on screen or a projected video keeps it.
        if (!enabled && !isAudio && canHandleDetachedTransport() &&
          !isPopupPlayerOpen && externalDisplayWakeLock?.isHeld != true
        ) {
          Log.d(TAG, "Video background playback disabled; stopping service")
          stopDetachedPlaybackIfNeeded()
          backgroundRequested = false
          leaveForeground("video background playback was switched off")
        }
      }
    }

    serviceScope.launch {
      var previous: PlaybackQueueState? = null
      PlaybackSession.queue.collect { queue ->
        popupWindow?.updateNavigation(queue)
        syncQueueState(queue, previous)
        previous = queue
      }
    }

    serviceScope.launch {
      observeNotificationFormat().collect { format ->
        notificationFormat = format
        updateMediaSessionMetadata()
        updateNotification()
      }
    }

    serviceScope.launch {
      notificationButtonSettings().collect { updateMediaSessionPlaybackState() }
    }

    serviceScope.launch {
      playerPreferences.playbackNotificationMode
        .changes()
        .distinctUntilChanged()
        .collect { updateNotification() }
    }

    serviceScope.launch {
      AudiobookPlayback.chapters
        .map { it.size }
        .distinctUntilChanged()
        .collect { count ->
          audiobookChapterCount = count
          updateMediaSessionPlaybackState()
        }
    }

    serviceScope.launch {
      observeSideButtonFavorite().collect { favorite ->
        favoriteMedia = favorite
        updateMediaSessionPlaybackState()
      }
    }

    serviceScope.launch {
      // Detached loads (queue playback with no foreground Activity) have no Activity
      // restore path: without this collector nothing would re-add the file's external
      // audio, restore its saved manual selection, or correct mpv's automatic pick.
      // One restore runs per load generation, and only while this service — not an
      // Activity — owns playback, so the two paths never fight over the same load.
      PlaybackSession.state.collect { session ->
        if (session.phase != PlaybackPhase.READY && session.phase != PlaybackPhase.BACKGROUND) {
          return@collect
        }
        val generation = session.generation
        if (generation <= 0L || generation == detachedRestoreGeneration) return@collect
        if (!canHandleDetachedTransport()) return@collect
        val item = session.currentItem ?: return@collect
        detachedRestoreGeneration = generation
        detachedRestoreJob?.cancel()
        detachedRestoreJob =
          serviceScope.launch(Dispatchers.IO) {
            restoreDetachedTrackSelection(item.stableId, generation)
          }
        serviceScope.launch(Dispatchers.IO) { saveDetachedRecentlyPlayed(item) }
      }
    }

    serviceScope.launch {
      thumbnailRepository.cacheRevision.drop(1).collect {
        val artworkCleared = replaceOwnedThumbnail(null)
        updateMediaSessionMetadata()
        if (artworkCleared) updateNotification()
        MediaPlayerWidget.clearArtworkCache()
        MediaPlayerWidget.requestUpdate(this@MediaPlaybackService)
        PlaybackSession.queue.value.currentItem
          ?.let(::loadSessionArtwork)
      }
    }

    registerMpvObserver()
  }

  /** Like mpv-android's service, this one follows mpv itself; a restarted core needs it again. */
  private fun registerMpvObserver() {
    if (mpvObserverRegistered || mpvAccessReleased || !PlaybackSession.isInitialized) return
    try {
      PlaybackSession.addObserver(this)
      PlaybackSession.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
      PlaybackSession.observeProperty("media-title", MPVLib.MpvFormat.MPV_FORMAT_STRING)
      PlaybackSession.observeProperty("metadata/by-key/artist", MPVLib.MpvFormat.MPV_FORMAT_STRING)
      PlaybackSession.observeProperty("metadata/by-key/album", MPVLib.MpvFormat.MPV_FORMAT_STRING)
      PlaybackSession.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
      PlaybackSession.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
      PlaybackSession.observeProperty("speed", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
      PlaybackSession.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
      PlaybackSession.observeProperty("chapters", MPVLib.MpvFormat.MPV_FORMAT_INT64)
      mpvObserverRegistered = true
      Log.d(TAG, "MPV observer registered")
    } catch (e: Exception) {
      Log.e(TAG, "Error registering MPV observer", e)
    }
  }

  /** A core shutdown clears PlaybackSession's observers, so the next core gets this one again. */
  private fun ensureMpvObserver(phase: PlaybackPhase) {
    if (phase == PlaybackPhase.UNINITIALIZED || phase == PlaybackPhase.INITIALIZING) {
      mpvObserverRegistered = false
      return
    }
    registerMpvObserver()
  }

  override fun onBind(intent: Intent): IBinder? {
    setupMediaSession()
    if (intent.action == MediaBrowserServiceCompat.SERVICE_INTERFACE) return super.onBind(intent)
    // The player on screen binds this service for the app's only MediaSession (mpv-android keeps
    // its session in the player); a closing player may have released this instance just before.
    if (mpvAccessReleased && PlaybackSession.state.value.currentItem != null) rearmAfterMpvRelease()
    startPlaybackObservers()
    publishSession()
    return binder
  }

  @SuppressLint("ForegroundServiceType")
  override fun onStartCommand(
    intent: Intent?,
    flags: Int,
    startId: Int,
  ): Int {
    Log.d(TAG, "Service starting with startId: $startId action=${intent?.action}")
    lastStartId = startId
    setupMediaSession()
    // A new player can start this instance right after a closing player released it.
    if (mpvAccessReleased && PlaybackSession.state.value.currentItem != null) rearmAfterMpvRelease()
    // Notification-only controls never promote the service or reclaim audio focus.
    val action = intent?.action
    if (action == ACTION_NOTIFICATION_STOP) {
      closeFromMediaControls()
      return START_NOT_STICKY
    }
    if (action != null && isNotificationOnlyAction(action)) {
      if (foregroundReady) handleSideButton(action) else stopSelf(startId)
      return START_NOT_STICKY
    }
    startPlaybackObservers()
    intent?.let(::applyStartExtras)
    refreshPlaybackSnapshot()
    publishSession()
    val hasMedia = hasSessionMedia()
    // A widget, mini player or media button pressed while no player is on screen controls playback
    // off the player screen, which always keeps its notification.
    if (action != null && action != ACTION_SHOW_POPUP && !activityForeground && hasMedia) {
      backgroundRequested = true
    }

    // As in mpv-android, every start posts the notification and makes this a foreground service.
    if (!startForegroundNotification()) {
      if (action == ACTION_SHOW_POPUP) notifyPopupFailure()
      stopSelf(startId)
      return START_NOT_STICKY
    }
    foregroundReady = true
    if (intent?.action == ACTION_SHOW_POPUP) {
      showPopupPlayer(intent)
      return START_NOT_STICKY
    }
    if (backgroundRequested) {
      // Detached playback takes audio focus only now: Android 15 refuses it before the promotion.
      val session = PlaybackSession.state.value
      val detached =
        !session.paused && !session.surfaceAttached && !activityForeground && !handingBackToActivity
      if (detached && !takeAudioOwnership()) {
        paused = true
        PlaybackSession.setPropertyBoolean("pause", true)
      }
    } else {
      // The player was back on screen before this start arrived (mpv-android's delayed stop), or a
      // widget or media button started this service with no background playback to show.
      leaveForeground("no playback runs off the player screen", startId)
    }
    // A button with nothing loaded does nothing; above all it must not take audio focus.
    if (hasMedia) intent?.takeIf { it.action != null }?.let(::dispatchStartAction)
    return START_NOT_STICKY
  }

  /** Widget, notification and mini player buttons arrive as start intents with an action. */
  private fun dispatchStartAction(intent: Intent) {
    when (intent.action) {
      ACTION_NOTIFICATION_PREVIOUS -> handleMediaSkipAction(next = false)
      ACTION_NOTIFICATION_PLAY_PAUSE -> handleMediaPlayAction()
      ACTION_NOTIFICATION_NEXT -> handleMediaSkipAction(next = true)
      ACTION_NOTIFICATION_SHUFFLE -> {
        if (canHandleTransportAction()) {
          setShuffleFromControls(!PlaybackSession.queue.value.shuffleEnabled)
          refreshTransportControls()
        }
      }
      ACTION_NOTIFICATION_FAVORITE -> toggleCurrentItemFavorite()
      else -> MediaButtonReceiver.handleIntent(mediaSession, intent)
    }
  }

  /** Shows the floating popup player over other apps for the current video, if permitted. */
  private fun showPopupPlayer(intent: Intent) {
    if (isPopupPlayerOpen) return
    if (!Settings.canDrawOverlays(this)) {
      failPopupPlayer("Popup player needs the display-over-other-apps permission")
      return
    }
    val owner = playerActivity
    val activity = owner?.get()
    val ownerToken = intent.getLongExtra(EXTRA_POPUP_OWNER, 0)
    val generation = intent.getLongExtra(EXTRA_POPUP_GENERATION, 0)
    val goHome = intent.getBooleanExtra(EXTRA_POPUP_GO_HOME, false)
    if (!hasSessionMedia() || activity?.ownsPopupRequest(ownerToken, generation) != true) {
      failPopupPlayer("Popup play no longer has a visible player for the requested video")
      return
    }
    val window =
      try {
        PopupPlayerWindow(
          context = this,
          preferences = playerPreferences,
          onExpand = ::openPlayerFromPopup,
          onClose = ::closeFromMediaControls,
          onPlayPause = {
            setMediaPlayback(shouldPlay = PlaybackSession.state.value.paused)
          },
          onSkip = ::skipPopupVideo,
          onReady = {
            if (owner.get()?.leaveFullPlayerForPopup(ownerToken, generation, goHome) == true) {
              backgroundRequested = true
              stopBackgroundHandler.removeCallbacks(stopBackgroundRunnable)
            } else {
              failPopupPlayer("The full player could not hand off to the popup")
            }
          },
          onUnavailable = ::failPopupPlayer,
        )
      } catch (error: IllegalStateException) {
        Log.w(TAG, "Could not create the popup player window", error)
        failPopupPlayer("Popup display is unavailable")
        return
      }
    try {
      ContextCompat.registerReceiver(
        this,
        popupScreenReceiver,
        IntentFilter(Intent.ACTION_SCREEN_OFF),
        ContextCompat.RECEIVER_NOT_EXPORTED,
      )
    } catch (error: SecurityException) {
      Log.w(TAG, "Could not observe screen lock for the popup player", error)
      failPopupPlayer("Could not register the popup player's screen receiver")
      return
    }
    popupWindow = window
    window.updateNavigation(PlaybackSession.queue.value)
    serviceScope.launch {
      val prepared = activity.preparePopupPlayerSurface(ownerToken, generation)
      if (popupWindow !== window) return@launch
      if (!prepared || !window.show()) failPopupPlayer("Could not attach the popup player window")
    }
  }

  internal fun hidePopupPlayer() {
    val window = popupWindow ?: return
    popupWindow = null
    popupSkipJob?.cancel()
    unregisterReceiver(popupScreenReceiver)
    window.remove()
    playerActivity?.get()?.setPopupPlayerSurfaceActive(false)
  }

  private fun isPopupPlaybackBlockedByScreen(): Boolean =
    isPopupPlayerOpen && !playerPreferences.videoBackgroundPlayback.get() &&
      (!powerManager.isInteractive || keyguardManager.isDeviceLocked)

  private fun pausePopupPlayback() {
    PlaybackSession.setPropertyBoolean("pause", true)
    abandonAudioOwnership()
  }

  private fun skipPopupVideo(next: Boolean) {
    val window = popupWindow ?: return
    if (popupSkipJob?.isActive == true || !canHandleTransportAction() || isPopupPlaybackBlockedByScreen()) return
    val target = PlaybackSession.queue.value.popupVideo(next) ?: return
    val session = PlaybackSession.state.value
    val pendingSave = playbackStateSaveJob
    popupSkipJob =
      serviceScope.launch {
        val resumePosition =
          withContext(Dispatchers.IO) {
            pendingSave?.cancelAndJoin()
            // Write the outgoing bookmark before looking up the new one. An immediate reverse
            // skip then finds this position instead of the last periodic save.
            session.currentItem?.stableId?.let { identifier ->
              capturePlaybackStateSnapshot(identifier, oldState = null)?.let { persistPlaybackState(identifier, it) }
            }
            popupResumePosition(target)
          }
        if (popupWindow !== window || !canHandleTransportAction() || isPopupPlaybackBlockedByScreen() ||
          !PlaybackSession.isCurrentGeneration(session.generation)
        ) {
          return@launch
        }
        if (!takeAudioOwnership(reclaim = true)) {
          Log.d(TAG, "Could not take audio focus for the popup video skip")
          return@launch
        }
        val item = PlaybackSession.playPopupVideo(next, session.generation, target.queueEntryId, resumePosition)
        if (item != null) {
          applySessionItem(item)
        } else {
          Log.d(TAG, "The requested popup video is no longer available")
          refreshTransportControls()
        }
      }
  }

  private suspend fun popupResumePosition(item: PlaybackItem): Double? {
    val mode = playerPreferences.resumePlaybackMode.get()
    if (!playerPreferences.savePositionOnQuit.get() ||
      (mode != ResumePlaybackMode.Always && mode != ResumePlaybackMode.MinimumDuration)
    ) {
      return null
    }
    val saved =
      try {
        PlaybackStateWriteCoordinator.shared.awaitPending(item.stableId)
        playbackStateRepository.getVideoDataByTitle(item.stableId)
          ?: PlaybackIdentity.forUri(item.originalUri)
            .takeUnless { it == item.stableId }
            ?.let {
              PlaybackStateWriteCoordinator.shared.awaitPending(it)
              playbackStateRepository.getVideoDataByTitle(it)
            }
      } catch (error: SQLException) {
        Log.w(TAG, "Could not read the popup video's saved position", error)
        return null
      } ?: return null
    val position = saved.lastPosition.takeIf { it > 3 } ?: return null
    if (mode == ResumePlaybackMode.MinimumDuration) {
      val duration =
        item.durationSeconds?.takeIf { it > 0 }?.toLong()
          ?: saved.timeRemaining.takeIf { it > 0 }?.let { position.toLong() + it }
          ?: return null
      if (duration < playerPreferences.minimumResumeDurationSeconds.get().coerceAtLeast(0)) return null
    }
    return position.toDouble()
  }

  private fun dismissPopupPlayer() {
    hidePopupPlayer()
    if (!backgroundRequested || activityForeground) {
      backgroundRequested = false
      leaveForeground("the popup did not leave the full player")
    }
  }

  private fun failPopupPlayer(message: String) {
    Log.w(TAG, message)
    dismissPopupPlayer()
    notifyPopupFailure()
  }

  private fun notifyPopupFailure() {
    AppToast.error(this, getString(R.string.popup_play_failed))
  }

  private fun openPlayerFromPopup() {
    if (activityForeground && !backgroundRequested) {
      dismissPopupPlayer()
      return
    }
    try {
      // The visible overlay can launch the Activity. Keep rendering here until it takes over.
      startActivity(buildPlayerIntent())
    } catch (error: ActivityNotFoundException) {
      Log.w(TAG, "Could not open the full player from the popup", error)
      AppToast.error(this, getString(R.string.popup_play_expand_failed))
    } catch (error: SecurityException) {
      Log.w(TAG, "Could not open the full player from the popup", error)
      AppToast.error(this, getString(R.string.popup_play_expand_failed))
    }
  }

  /** Details the player sent with a start, used only while they describe the current item. */
  private fun applyStartExtras(intent: Intent) {
    if (intent.hasExtra(EXTRA_EXTERNAL_DISPLAY_ACTIVE)) {
      updateExternalDisplayWakeLock(intent.getBooleanExtra(EXTRA_EXTERNAL_DISPLAY_ACTIVE, false))
    }
    val identifier = intent.getStringExtra("media_identifier")?.takeIf { it.isNotBlank() } ?: return
    val current = PlaybackSession.state.value.currentItem ?: return
    if (identifier != current.stableId) return
    mediaIdentifier = identifier
    intent.getStringExtra("media_uri")?.takeIf { it.isNotBlank() }?.let { mediaUri = it }
    intent.getStringExtra("media_title")?.takeIf { it.isNotBlank() }?.let {
      mediaTitle = FileTypeUtils.stripExtension(it)
    }
    intent.getStringExtra("media_artist")?.takeIf { it.isNotBlank() }?.let { mediaArtist = it }
    if (intent.hasExtra("audio_background_playback")) {
      val isAudio = intent.getBooleanExtra("audio_background_playback", false)
      audioPresentationItemId =
        identifier.takeIf { isAudio && current.declaredMediaKind() == DeclaredPlaybackMediaKind.VIDEO }
      usesAudioBackgroundPlayback = isAudio
      notificationIsAudio = isAudio
    }
  }

  /** Reads the loaded file's state; main-thread reads use the session's cached properties. */
  private fun refreshPlaybackSnapshot() {
    val state = PlaybackSession.state.value
    paused = state.paused
    if (mediaTitle.isBlank()) {
      mediaTitle = FileTypeUtils.stripExtension(PlaybackSession.getPropertyString("media-title").orEmpty())
    }
    if (mediaArtist.isBlank()) {
      mediaArtist = PlaybackSession.getPropertyString("metadata/by-key/artist").orEmpty()
    }
    if (mediaAlbum.isBlank()) {
      mediaAlbum = PlaybackSession.getPropertyString("metadata/by-key/album").orEmpty()
    }
    if (state.phase == PlaybackPhase.READY || state.phase == PlaybackPhase.BACKGROUND) {
      playbackSpeed =
        PlaybackSession.getPropertyDouble("speed")?.toFloat()?.takeIf { it.isFinite() && it > 0f } ?: playbackSpeed
      PlaybackSession.getPropertyDouble("duration")?.takeIf { it.isFinite() && it > 0.0 }?.let {
        mediaDurationSeconds =
          it
      }
      PlaybackSession.getPropertyDouble("time-pos")?.takeIf { it.isFinite() && it >= 0.0 }?.let {
        currentPositionSeconds =
          it
      }
    }
  }

  /** Metadata, then state and activity: mpv-android's PlaybackStateCache.write order. */
  private fun publishSession() {
    updateMediaSessionMetadata()
    updateMediaSessionPlaybackState()
  }

  private fun hasSessionMedia(): Boolean {
    val session = PlaybackSession.state.value
    return PlaybackSession.isInitialized &&
      !mpvAccessReleased &&
      session.currentItem != null &&
      session.phase in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
  }

  @SuppressLint("ForegroundServiceType")
  private fun startForegroundNotification(): Boolean {
    val showsMedia = showsMediaNotification()
    // Already in the foreground under the silent notification. Posting it again would bring back
    // one the user swiped away.
    if (foregroundReady && quietNotificationPosted && !showsMedia) return true
    return try {
      val type =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
          0
        }
      val notification = if (showsMedia) buildMediaNotification() else buildQuietNotification()
      ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
      quietNotificationPosted = !showsMedia
      true
    } catch (error: Exception) {
      Log.e(TAG, "Error starting foreground service", error)
      false
    }
  }

  /**
   * mpv-android's stopService(): the notification goes and the start ends. A service the player
   * still binds stays alive for the MediaSession; stopSelf(startId) leaves a newer start alone.
   */
  private fun leaveForeground(
    reason: String,
    startId: Int = lastStartId,
  ) {
    hidePopupPlayer()
    if (foregroundReady) Log.d(TAG, "Media notification removed: $reason")
    foregroundReady = false
    quietNotificationPosted = false
    runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
      .onFailure { error -> Log.e(TAG, "Error stopping foreground notification", error) }
    runCatching { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID) }
      .onFailure { error -> Log.e(TAG, "Error canceling playback notification", error) }
    stopSelf(startId)
  }

  override fun onGetRoot(
    clientPackageName: String,
    clientUid: Int,
    rootHints: android.os.Bundle?,
  ) = BrowserRoot("root_id", null)

  override fun onLoadChildren(
    parentId: String,
    result: Result<MutableList<MediaBrowserCompat.MediaItem>>,
  ) {
    result.sendResult(mutableListOf())
  }

  fun setMediaInfo(
    title: String,
    artist: String,
    thumbnail: Bitmap? = null,
    uri: String? = null,
    identifier: String? = null,
  ) {
    serviceScope.launch {
      val resolvedTitle = FileTypeUtils.stripExtension(title)
      val resolvedIdentifier = identifier?.takeIf { it.isNotBlank() }
      // A late sync from the player (artwork decoding, a fetched stream title) must never label
      // the item that the queue has moved on to.
      val currentId =
        PlaybackSession.state.value.currentItem
          ?.stableId
      if (resolvedIdentifier != null && currentId != null && resolvedIdentifier != currentId) return@launch
      // A metadata-only Activity sync must not erase artwork already resolved for this queue item.
      // Item changes are cleared explicitly in applySessionItem before the next cover is loaded.
      val artworkChanged = thumbnail?.let(::replaceOwnedThumbnail) ?: false
      val metadataChanged =
        mediaTitle != resolvedTitle ||
          mediaArtist != artist ||
          (uri != null && mediaUri != uri) ||
          (resolvedIdentifier != null && mediaIdentifier != resolvedIdentifier) ||
          artworkChanged

      mediaTitle = resolvedTitle
      mediaArtist = artist
      uri?.let { mediaUri = it }
      resolvedIdentifier?.let { mediaIdentifier = it }
      if (metadataChanged) {
        updateMediaSessionMetadata()
        updateNotification()
      }
      updateMediaSessionPlaybackState()
    }
  }

  private fun replaceOwnedThumbnail(source: Bitmap?): Boolean {
    if (source == null && thumbnail == null) return false
    if (source != null && source === lastThumbnailSource?.get() && thumbnail?.isRecycled == false) return false
    val ownedCopy =
      source?.takeUnless { it.isRecycled }?.let { bitmap ->
        runCatching { ownedNotificationArtwork(bitmap) }.getOrNull()
      }
    val previous = thumbnail
    lastThumbnailSource = source?.let(::WeakReference)
    thumbnail = ownedCopy
    // Never recycle the previous artwork: the MediaSession keeps the last metadata bundle and may
    // be parcelling it on another thread (mpv END_FILE calls this off the main thread). Pixels live
    // on the Java heap since API 26, so dropping the reference is enough.
    return previous !== ownedCopy
  }

  /**
   * A private copy of shared artwork, bounded to what media notifications need. The copy detaches
   * it from thumbnail caches that own (and may recycle) their instances, and the size bound keeps
   * MediaMetadata.Builder from scaling the display icon itself: that framework scale draws the
   * bitmap through HWUI, where a recycled or hardware bitmap aborts the process (toBitmap)
   * instead of throwing a catchable exception.
   */
  private fun ownedNotificationArtwork(source: Bitmap): Bitmap? {
    val maxDimension = maxOf(source.width, source.height)
    if (maxDimension > NOTIFICATION_ARTWORK_MAX_PX) {
      val scale = NOTIFICATION_ARTWORK_MAX_PX.toFloat() / maxDimension
      val scaledWidth = (source.width * scale).roundToInt().coerceAtLeast(1)
      val scaledHeight = (source.height * scale).roundToInt().coerceAtLeast(1)
      return Bitmap.createScaledBitmap(source, scaledWidth, scaledHeight, true)
    }
    return source.copy(Bitmap.Config.ARGB_8888, false)
  }

  fun setPlaylistInfo(isAudio: Boolean) {
    val currentItem = PlaybackSession.state.value.currentItem ?: PlaybackSession.queue.value.currentItem
    audioPresentationItemId =
      currentItem
        ?.stableId
        ?.takeIf { isAudio && currentItem.declaredMediaKind() == DeclaredPlaybackMediaKind.VIDEO }
    notificationIsAudio = isAudio
    usesAudioBackgroundPlayback = isAudio
  }

  /**
   * Takes audio focus so other apps pause while mpvRx plays. [reclaim] is for a play action by the
   * user: it asks again even while another app has only borrowed focus (a short sound or the
   * assistant), so mpvRx wins. During a phone call the request fails and playback waits.
   */
  fun takeAudioOwnership(reclaim: Boolean = false): Boolean {
    if (audioPreferences.ignoreAudioFocus.get()) {
      abandonAudioOwnership()
      return true
    }
    // During a foreground handoff, returning true means "ownership is intentionally not needed".
    // Do not request focus and bounce it back to PlayerActivity; that focus ping-pong is exactly
    // what can turn a notification tap into an unexpected pause.
    if (activityForeground || handingBackToActivity) return true
    if (ownsAudioFocus && (hasAudioFocus || !reclaim)) {
      if (!hasAudioFocus) resumeAfterFocusGain = true
      return hasAudioFocus
    }
    val request =
      audioFocusRequest ?: AudioFocusRequest
        .Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
          AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build(),
        ).setOnAudioFocusChangeListener(audioFocusChangeListener)
        .build()
        .also { audioFocusRequest = it }
    hasAudioFocus = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    if (hasAudioFocus) {
      ownsAudioFocus = true
      resumeAfterFocusGain = false
    } else if (ownsAudioFocus) {
      // Still queued behind the borrower (a call); resume when it hands focus back.
      resumeAfterFocusGain = true
    }
    return hasAudioFocus
  }

  private fun abandonAudioOwnership() {
    restoreDuckedVolume()
    if (!ownsAudioFocus) {
      resumeAfterFocusGain = false
      return
    }
    val request = audioFocusRequest
    if (request != null) {
      audioManager.abandonAudioFocusRequest(request)
    } else {
      Log.w(TAG, "Owned audio focus without a request; focus may remain held")
    }
    audioFocusRequest = null
    ownsAudioFocus = false
    hasAudioFocus = false
    resumeAfterFocusGain = false
  }

  private fun restoreDuckedVolume() {
    volumeBeforeDuck?.let { volume -> PlaybackSession.setPropertyDouble("volume", volume) }
    volumeBeforeDuck = null
  }

  private fun playNextFromSession(): Boolean = playAdjacentFromSession(next = true)

  private fun playPreviousFromSession() {
    playAdjacentFromSession(next = false)
  }

  private fun playAdjacentFromSession(next: Boolean): Boolean {
    if (!canHandleTransportAction() || isPopupPlaybackBlockedByScreen()) return false
    schedulePlaybackStateSave(force = true)
    val item = if (next) PlaybackSession.playNext() else PlaybackSession.playPrevious()
    if (item == null) {
      refreshTransportControls()
      return false
    }
    applySessionItem(item)
    return true
  }

  private fun playQueueItemFromSession(index: Int): Boolean {
    if (!canHandleTransportAction()) return false
    schedulePlaybackStateSave(force = true)
    val item = PlaybackSession.playQueueItem(index)
    if (item == null) {
      refreshTransportControls()
      return false
    }
    applySessionItem(item)
    return true
  }

  /**
   * Removes a queue row for the in-app host and, when the playing row itself goes away, loads the
   * item the queue promotes so mpv does not keep playing a file that is no longer queued.
   */
  private fun removeQueueItemFromSession(index: Int): Boolean {
    if (!canHandleTransportAction()) return false
    val queue = PlaybackSession.queue.value
    if (index !in queue.items.indices) return false
    val removedPlaylistItemId = queue.items[index].playlistItemId
    val removingCurrent = index == queue.currentIndex
    schedulePlaybackStateSave(force = true)
    if (!PlaybackSession.removeQueueItem(index)) {
      refreshTransportControls()
      return false
    }
    // A queue opened from a saved playlist keeps that playlist in sync with the rows on screen.
    if (removedPlaylistItemId != null) {
      serviceScope.launch(Dispatchers.IO) {
        runCatching { playlistRepository.removeItemFromPlaylistById(removedPlaylistItemId) }
          .onFailure { error -> Log.e(TAG, "Failed to remove queue row from its playlist", error) }
      }
    }
    val updated = PlaybackSession.queue.value
    when {
      updated.items.isEmpty() -> stopPlaybackAndService()
      removingCurrent -> {
        val item = PlaybackSession.playQueueItem(updated.currentIndex)
        if (item == null) stopPlaybackAndService() else applySessionItem(item)
      }
      else -> refreshTransportControls()
    }
    return true
  }

  private fun hasAudioChapters(): Boolean =
    nativeChapterCount > 1 &&
      notificationIsAudio &&
      PlaybackSession.queue.value.currentItem
        ?.audiobook == null

  private fun handleMediaSkipAction(next: Boolean) {
    if (!canHandleTransportAction()) return
    val gesture = if (next) gesturePreferences.mediaNextGesture else gesturePreferences.mediaPreviousGesture
    when (gesture.get()) {
      SingleActionGesture.Seek ->
        if (!PlaybackSession.stepAudioChapter(next)) {
          if (next) playNextFromSession() else playPreviousFromSession()
        }
      SingleActionGesture.PlayPause -> setMediaPlayback()
      SingleActionGesture.Custom -> {
        val key = if (next) CustomKeyCodes.MediaNext else CustomKeyCodes.MediaPrevious
        PlaybackSession.command("keypress", key.keyCode)
      }
      SingleActionGesture.None -> Unit
    }
  }

  private fun handleMediaPlayAction(shouldPlay: Boolean? = null) {
    if (!canHandleTransportAction()) return
    when (gesturePreferences.mediaPlayGesture.get()) {
      SingleActionGesture.PlayPause -> setMediaPlayback(shouldPlay)
      SingleActionGesture.Custom -> PlaybackSession.command("keypress", CustomKeyCodes.MediaPlay.keyCode)
      SingleActionGesture.Seek,
      SingleActionGesture.None,
      -> Unit
    }
  }

  private fun applySessionItem(item: PlaybackItem) {
    val itemChanged = mediaIdentifier != item.stableId || mediaUri != item.originalUri
    val artworkChanged = activeArtworkUri != item.artworkUri
    if (audioPresentationItemId != item.stableId) audioPresentationItemId = null
    val isAudio = resolveNotificationIsAudio(item, notificationIsAudio)
    notificationIsAudio = isAudio
    usesAudioBackgroundPlayback = isAudio
    mediaIdentifier = item.stableId
    mediaTitle = FileTypeUtils.stripExtension(item.title.orEmpty()).ifBlank { getString(R.string.player_unknown_video) }
    mediaArtist = item.artist.orEmpty()
    if (itemChanged) mediaAlbum = ""
    mediaUri = item.originalUri
    activeArtworkUri = item.artworkUri
    currentPositionSeconds = 0.0
    lastPublishedPositionSeconds = 0.0
    mediaDurationSeconds = item.durationSeconds?.takeIf { it > 0 }?.toDouble() ?: 0.0
    paused = PlaybackSession.state.value.paused
    // Speed is core-wide and may remain unchanged across files, so no new property event is
    // guaranteed. Preserve the actual 2x/etc. rate used by Android's notification timeline.
    playbackSpeed =
      readMpvDouble("speed", playbackSpeed.toDouble())
        .toFloat()
        .takeIf { it.isFinite() && it > 0f } ?: 1.0f
    if (itemChanged || artworkChanged) {
      replaceOwnedThumbnail(null)
    }
    updateMediaSessionMetadata()
    updateMediaSessionPlaybackState()
    updateNotification()
    loadSessionArtwork(item)
  }

  /** The favorite toggle of the home-screen widget and the notification, the same as the music player's heart. */
  private fun toggleCurrentItemFavorite() {
    if (favoriteActionJob?.isActive == true) return
    val item = PlaybackSession.queue.value.currentItem ?: return
    val title = item.title?.takeIf { it.isNotBlank() } ?: mediaTitle
    val playsAsAudio = resolveNotificationIsAudio(item, notificationIsAudio)
    favoriteActionJob =
      serviceScope.launch {
        runCatching { PlaybackFavorites.toggle(this@MediaPlaybackService, item, title, playsAsAudio) }
          .onFailure { error -> Log.e(TAG, "Failed to toggle favorite from notification", error) }
      }
  }

  private fun loadSessionArtwork(item: PlaybackItem) {
    val revision = thumbnailRepository.cacheRevision.value
    val expectedIdentifier = item.stableId
    serviceScope.launch {
      val loaded =
        thumbnailRepository.getArtwork(
          source = item.originalUri,
          artworkUri = item.artworkUri,
          isAudio = resolveNotificationIsAudio(item, usesAudioBackgroundPlayback),
          widthPx = 480,
        ) ?: return@launch
      if (mediaIdentifier != expectedIdentifier || revision != thumbnailRepository.cacheRevision.value) {
        return@launch
      }
      val changed = replaceOwnedThumbnail(loaded)
      if (changed) {
        updateMediaSessionMetadata()
        updateNotification()
      }
    }
  }

  private fun resolveNotificationIsAudio(
    item: PlaybackItem,
    fallback: Boolean,
  ): Boolean =
    if (audioPresentationItemId != null && item.stableId == audioPresentationItemId) {
      true
    } else {
      when (item.declaredMediaKind()) {
        DeclaredPlaybackMediaKind.AUDIO -> true
        DeclaredPlaybackMediaKind.VIDEO -> false
        DeclaredPlaybackMediaKind.UNKNOWN -> fallback
      }
    }

  private fun syncQueueState(
    queueState: PlaybackQueueState,
    previous: PlaybackQueueState?,
  ) {
    if (!::mediaSession.isInitialized) return
    if (previous == null || queueState.items != previous.items || queueState.currentIndex != previous.currentIndex) {
      publishMediaSessionQueue(queueState)
    }
    if (queueState.shuffleEnabled != previous?.shuffleEnabled) publishShuffleMode(queueState.shuffleEnabled)
    if (queueState.repeatMode != previous?.repeatMode) publishRepeatMode(queueState.repeatMode)

    val currentItem = queueState.currentItem
    val currentTitle =
      currentItem?.title?.let { FileTypeUtils.stripExtension(it) }.orEmpty().ifBlank {
        getString(R.string.player_unknown_video)
      }
    if (currentItem != null &&
      currentItem != previous?.currentItem &&
      (
        currentItem.stableId != mediaIdentifier ||
          currentItem.originalUri != mediaUri ||
          currentTitle != mediaTitle ||
          currentItem.artist.orEmpty() != mediaArtist ||
          currentItem.artworkUri != activeArtworkUri
      )
    ) {
      applySessionItem(currentItem)
    } else {
      refreshTransportControls()
      updateNotification()
    }
  }

  private fun publishMediaSessionQueue(queueState: PlaybackQueueState) {
    if (queueState.items.isEmpty()) {
      publishedQueueIndexes = emptyMap()
      activeQueueItemId = MediaSessionCompat.QueueItem.UNKNOWN_ID.toLong()
      mediaSession.setQueue(emptyList<MediaSessionCompat.QueueItem>())
      return
    }

    val halfWindow = MAX_MEDIA_SESSION_QUEUE_ITEMS / 2
    val firstIndex =
      (queueState.currentIndex - halfWindow)
        .coerceAtLeast(0)
        .coerceAtMost((queueState.items.size - MAX_MEDIA_SESSION_QUEUE_ITEMS).coerceAtLeast(0))
    val lastExclusive = (firstIndex + MAX_MEDIA_SESSION_QUEUE_ITEMS).coerceAtMost(queueState.items.size)
    val usedIds = mutableSetOf<Long>()
    val indexesById = LinkedHashMap<Long, Int>(lastExclusive - firstIndex)
    val published =
      (firstIndex until lastExclusive).map { index ->
        val item = queueState.items[index]
        var queueId = stableQueueId(item)
        if (queueId == MediaSessionCompat.QueueItem.UNKNOWN_ID.toLong()) queueId = 0L
        while (!usedIds.add(queueId)) {
          queueId++
          if (queueId == MediaSessionCompat.QueueItem.UNKNOWN_ID.toLong()) queueId++
        }
        indexesById[queueId] = index
        MediaSessionCompat.QueueItem(
          MediaDescriptionCompat
            .Builder()
            .setMediaId(item.stableId)
            .setTitle(item.title?.takeIf { it.isNotBlank() } ?: getString(R.string.player_unknown_video))
            .setSubtitle(item.artist?.takeIf { it.isNotBlank() })
            .build(),
          queueId,
        )
      }

    publishedQueueIndexes = indexesById
    activeQueueItemId = indexesById.entries.firstOrNull { it.value == queueState.currentIndex }?.key
      ?: MediaSessionCompat.QueueItem.UNKNOWN_ID.toLong()
    mediaSession.setQueue(published)
  }

  private fun stableQueueId(item: PlaybackItem): Long =
    item.stableId
      .substringAfterLast(':')
      .take(16)
      .toULongOrNull(16)
      ?.toLong()
      ?: item.stableId.hashCode().toLong()

  private fun refreshTransportControls() {
    updateMediaSessionPlaybackState()
    MediaPlayerWidget.requestUpdate(this)
  }

  private fun setMediaPlayback(shouldPlay: Boolean? = null) {
    val play = shouldPlay ?: (PlaybackSession.getPropertyBoolean("pause") != false)
    if (play &&
      (isPopupPlaybackBlockedByScreen() ||
        ((isPopupPlayerOpen || !PlaybackSession.state.value.surfaceAttached) && !takeAudioOwnership(reclaim = true)))
    ) {
      return
    }
    paused = !play
    PlaybackSession.setPropertyBoolean("pause", paused)
    refreshTransportControls()
  }

  private fun closeFromMediaControls() {
    val session = PlaybackSession.state.value
    if (!mpvAccessReleased &&
      session.currentItem != null &&
      session.phase != PlaybackPhase.IDLE &&
      session.phase != PlaybackPhase.STOPPING &&
      session.phase != PlaybackPhase.UNINITIALIZED
    ) {
      stopPlaybackAndService(force = true)
    } else {
      leaveForeground("no playback to close")
    }
  }

  private fun cycleNotificationPlaybackMode() {
    val item = PlaybackSession.queue.value.currentItem
    if (!canHandleTransportAction() || !hasSessionMedia() || item == null || item.audiobook != null) return
    val next = PlaybackSession.cycleQueuePlaybackMode() ?: return
    playerPreferences.repeatMode.set(next.repeatMode)
    val kind = item.declaredMediaKind()
    when (kind) {
      DeclaredPlaybackMediaKind.AUDIO -> {
        playerPreferences.audioRepeatMode.set(next.repeatMode)
        playerPreferences.audioShuffleEnabled.set(next.shuffleEnabled)
      }
      DeclaredPlaybackMediaKind.VIDEO -> {
        playerPreferences.videoRepeatMode.set(next.repeatMode)
        playerPreferences.videoShuffleEnabled.set(next.shuffleEnabled)
      }
      else -> Unit
    }
    playerPreferences.shuffleEnabled.set(next.shuffleEnabled)
  }

  /** Saved like the player's shuffle button, which a player opened next applies again. Only a playlist shuffles. */
  private fun setShuffleFromControls(enabled: Boolean) {
    val queue = PlaybackSession.queue.value
    if (queue.currentItem?.audiobook != null || (enabled && !queue.isExplicitQueue)) {
      // Tell the controller that asked that nothing changed.
      publishShuffleMode(queue.shuffleEnabled)
      return
    }
    PlaybackSession.setShuffleEnabled(enabled)
    val kind = queue.currentItem?.declaredMediaKind() ?: DeclaredPlaybackMediaKind.UNKNOWN
    when (kind) {
      DeclaredPlaybackMediaKind.AUDIO -> playerPreferences.audioShuffleEnabled.set(enabled)
      DeclaredPlaybackMediaKind.VIDEO -> playerPreferences.videoShuffleEnabled.set(enabled)
      else -> Unit
    }
    // The legacy flag keeps the last effective choice for the next launch's initial queue state.
    playerPreferences.shuffleEnabled.set(enabled)
  }

  /** Repeat as the player's button offers it: repeat all needs a playlist, so one file repeats itself. */
  private fun setRepeatFromControls(requested: RepeatMode) {
    val queue = PlaybackSession.queue.value
    val audiobook = queue.currentItem?.audiobook != null
    val mode =
      when {
        audiobook -> RepeatMode.OFF
        requested == RepeatMode.ALL && !queue.isExplicitQueue -> RepeatMode.ONE
        else -> requested
      }
    PlaybackSession.setRepeatMode(mode)
    if (!audiobook) {
      playerPreferences.repeatMode.set(mode)
      val kind = queue.currentItem?.declaredMediaKind() ?: DeclaredPlaybackMediaKind.UNKNOWN
      when (kind) {
        DeclaredPlaybackMediaKind.AUDIO -> playerPreferences.audioRepeatMode.set(mode)
        DeclaredPlaybackMediaKind.VIDEO -> playerPreferences.videoRepeatMode.set(mode)
        else -> Unit
      }
    }
    publishRepeatMode(mode)
  }

  private fun publishShuffleMode(enabled: Boolean) {
    mediaSession.setShuffleMode(
      if (enabled) PlaybackStateCompat.SHUFFLE_MODE_ALL else PlaybackStateCompat.SHUFFLE_MODE_NONE,
    )
  }

  private fun publishRepeatMode(mode: RepeatMode) {
    mediaSession.setRepeatMode(
      when (mode) {
        RepeatMode.OFF -> PlaybackStateCompat.REPEAT_MODE_NONE
        RepeatMode.ONE -> PlaybackStateCompat.REPEAT_MODE_ONE
        RepeatMode.ALL -> PlaybackStateCompat.REPEAT_MODE_ALL
      },
    )
  }

  private fun isNotificationOnlyAction(action: String): Boolean = action in NOTIFICATION_ONLY_ACTIONS

  /** A tap on a side button, from the notification or the system media controls. */
  private fun handleSideButton(action: String) {
    when (action) {
      ACTION_NOTIFICATION_PLAYBACK_MODE -> cycleNotificationPlaybackMode()
      ACTION_NOTIFICATION_STOP -> closeFromMediaControls()
      ACTION_NOTIFICATION_FAVORITE -> if (canHandleTransportAction()) toggleCurrentItemFavorite()
      ACTION_NOTIFICATION_REWIND -> seekFromNotification(-notificationSeekSeconds())
      ACTION_NOTIFICATION_FORWARD -> seekFromNotification(notificationSeekSeconds())
      ACTION_NOTIFICATION_PREVIOUS_CHAPTER -> stepChapterFromNotification(-1)
      ACTION_NOTIFICATION_NEXT_CHAPTER -> stepChapterFromNotification(1)
      ACTION_NOTIFICATION_SPEED -> cycleNotificationSpeed()
    }
  }

  private fun seekFromNotification(offsetSeconds: Int) {
    val item = PlaybackSession.queue.value.currentItem
    if (!canHandleTransportAction() || !hasSessionMedia() || item == null) return
    if (item.audiobook != null) {
      AudiobookPlayback.seekBy(offsetSeconds)
    } else if (offsetSeconds > 0 &&
      mediaDurationSeconds > 0.0 &&
      currentPositionSeconds + offsetSeconds >= mediaDurationSeconds
    ) {
      // As in the player: a skip past the last frame still ends the file.
      PlaybackSession.command("seek", "100", "absolute-percent+exact")
    } else {
      PlaybackSession.command("seek", offsetSeconds.toString(), "relative")
    }
  }

  private fun stepChapterFromNotification(direction: Int) {
    val item = PlaybackSession.queue.value.currentItem
    if (!canHandleTransportAction() || !hasSessionMedia() || item == null) return
    if (item.audiobook != null) {
      AudiobookPlayback.stepChapter(direction)
    } else {
      // mpv returns to the start of the current chapter first, unless it has only just begun.
      PlaybackSession.command("add", "chapter", direction.toString())
    }
  }

  private fun cycleNotificationSpeed() {
    val item = PlaybackSession.queue.value.currentItem
    if (!canHandleTransportAction() ||
      !hasSessionMedia() ||
      item == null ||
      MpvConfigOverridePolicy.isOwnedByMpvConf("speed")
    ) {
      return
    }
    val speed = nextNotificationSpeed(playbackSpeed)
    // An audiobook keeps its own speed, exactly as when it is changed in the player.
    if (item.audiobook != null) AudiobookPlayback.setSpeed(speed) else PlaybackSession.setPropertyFloat("speed", speed)
  }

  private fun stopPlaybackAndService(
    force: Boolean = false,
    closeVisiblePlayer: Boolean = true,
  ) {
    if (!force && !canHandleTransportAction()) return
    handingBackToActivity = false
    schedulePlaybackStateSave(force = true)
    torrentStreamingEngine.stopStream()
    PlaybackSession.stop(clearQueue = true)
    paused = true
    mediaSession.setPlaybackState(
      PlaybackStateCompat
        .Builder()
        .setActions(0L)
        .setState(PlaybackStateCompat.STATE_STOPPED, sanitizedPositionMs(), 0f, SystemClock.elapsedRealtime())
        .build(),
    )
    abandonAudioOwnership()
    backgroundRequested = false
    mediaSession.isActive = false
    leaveForeground("playback was closed")
    if (closeVisiblePlayer) {
      playerActivity?.get()?.let { activity ->
        if (activityForeground || activity.isInPictureInPictureMode) activity.onPlaybackClosedFromMediaControls()
      }
    }
  }

  private fun stopDetachedPlaybackIfNeeded(expectedGeneration: Long? = null) {
    // Never kill the shared PlaybackSession media while an Activity is taking it back over.
    // A fresh launch may already have destroyed and recreated the shared session before this
    // service's asynchronous onDestroy() callback reaches here.
    if ((mpvAccessReleased && expectedGeneration == null) ||
      activityForeground ||
      handingBackToActivity ||
      activeInstance !== this
    ) {
      return
    }
    PlaybackSession.stopIfDetached(
      expectedGeneration = expectedGeneration ?: PlaybackSession.state.value.generation,
      ownerIsActive = { activeInstance === this && !activityForeground && !handingBackToActivity },
      beforeStop = { torrentStreamingEngine.stopStream() },
    )
  }

  private fun handleDetachedEndOfFile(
    expectedGeneration: Long,
    naturalEnd: Boolean = false,
    allowSettledTrackEnd: Boolean = false,
  ) {
    // A retained TextureView, mini player or external display is not an Activity playback owner.
    // Only the foreground handoff decides whether the Activity or service advances the queue.
    if (!canHandleDetachedTransport() || !foregroundReady || isPopupPlaybackBlockedByScreen()) return
    val state = PlaybackSession.state.value
    if (state.generation != expectedGeneration || handledEofGeneration == expectedGeneration) return
    // A queued END_FILE can belong to the outgoing video even if a new load is ready by now.
    if (naturalEnd) {
      if (state.phase != PlaybackPhase.IDLE) return
    } else {
      if (state.phase != PlaybackPhase.READY && state.phase != PlaybackPhase.BACKGROUND) return
      if (PlaybackSession.getPropertyBoolean("eof-reached") != true) return
      // Read the live timeline here; the notification's throttled/coroutine-updated fields can
      // still describe the previous position when the EOF property event arrives.
      val duration = PlaybackSession.getPropertyDouble("duration") ?: mediaDurationSeconds
      val position = PlaybackSession.getPropertyDouble("time-pos") ?: currentPositionSeconds
      if (!PlaybackSession.isAtFileEnd(duration, position) &&
        (!allowSettledTrackEnd || !PlaybackSession.hasSettledTrackEnd(expectedGeneration))
      ) {
        // Same one-shot-edge race as the foreground owner: a seek still settling can fail
        // validation here and eof-reached will not fire again once it lands. Re-check
        // boundedly instead of stranding detached playback paused on the last frame.
        scheduleEofValidationRetry(expectedGeneration)
        return
      }
    }
    handledEofGeneration = expectedGeneration
    // Capture while the completed generation is still loaded (or, after a natural
    // END_FILE, from the session's stashed end state). An async forced save after
    // advancing could miss it once load() replaces the native timeline.
    PlaybackSession.markPlaybackCompleted(expectedGeneration)
    savePlaybackStateNow()
    if (PlaybackSession.handleSleepTimerEndOfSong(expectedGeneration)) return
    if (AudiobookPlayback.handleEndOfFile()) return
    val queueState = PlaybackSession.queue.value
    val autoplay =
      queueState.currentItem?.audiobook != null ||
        if (notificationIsAudio) {
          playerPreferences.autoplayNextAudio.get()
        } else {
          playerPreferences.autoplayNextVideo
            .get()
        }
    when {
      queueState.repeatMode == RepeatMode.ONE -> {
        PlaybackSession.command("seek", "0", "absolute")
        PlaybackSession.setPropertyBoolean("pause", false)
      }
      autoplay || queueState.repeatMode == RepeatMode.ALL -> {
        if (!playNextFromSession()) stopPlaybackAndService()
      }
      else -> stopPlaybackAndService()
    }
  }

  /**
   * The in-app player's scrub settled at the end of the file. Like the foreground owner,
   * re-check deterministically: the eof-reached edge may have fired before the seek landed
   * and been cancelled by the seek's own eof clear, or never fired for a seek that landed
   * while paused for the scrub. The handler's generation and handled-marker guards (and its
   * validation retry when the position has not caught up yet) keep this to one outcome.
   */
  private fun handleDetachedSeekSettledAtEnd(): Boolean {
    if (!canHandleDetachedTransport() || !foregroundReady || isPopupPlaybackBlockedByScreen()) return false
    val generation = PlaybackSession.state.value.generation
    if (handledEofGeneration == generation) return true
    serviceScope.launch { handleDetachedEndOfFile(generation) }
    return true
  }

  /**
   * Re-runs [handleDetachedEndOfFile] after its position validation rejected an eof-reached
   * edge. Validation failures are side-effect free (the handled marker, sleep timer and
   * audiobook handling all run after it), so re-entry cannot double-apply them. The loop
   * stops on generation change, on the handled marker being set, or on eof-reached clearing
   * (a seek away, which also cancels it from the property handler), and is bounded so a
   * genuine mid-file eof flip cannot spin forever. Teardown cancels it via [serviceScope].
   */
  private fun scheduleEofValidationRetry(generation: Long) {
    if (eofValidationRetryJob?.isActive == true) return
    eofValidationRetryJob =
      serviceScope.launch {
        repeat(EOF_VALIDATION_RETRY_ATTEMPTS) {
          delay(EOF_VALIDATION_RETRY_DELAY_MS)
          if (PlaybackSession.state.value.generation != generation) return@launch
          if (handledEofGeneration == generation) return@launch
          if (PlaybackSession.getPropertyBoolean("eof-reached") != true) return@launch
          handleDetachedEndOfFile(generation, allowSettledTrackEnd = it >= 1)
          if (handledEofGeneration == generation) return@launch
        }
      }
  }

  private fun setupMediaSession() {
    if (::mediaSession.isInitialized) return
    mediaSession =
      MediaSessionCompat(this, TAG).apply {
        setCallback(
          object : MediaSessionCompat.Callback() {
            override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
              val event = IntentCompat.getParcelableExtra(mediaButtonEvent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
              when (event?.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                  if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    handleMediaSkipAction(next = event.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT)
                  }
                  return true
                }
                else -> return super.onMediaButtonEvent(mediaButtonEvent)
              }
            }

            override fun onPlay() {
              if (!canHandleTransportAction()) return
              Log.d(TAG, "onPlay called")
              handleMediaPlayAction(shouldPlay = true)
            }

            override fun onPause() {
              if (!canHandleTransportAction()) return
              Log.d(TAG, "onPause called")
              handleMediaPlayAction(shouldPlay = false)
            }

            override fun onStop() {
              if (!canHandleTransportAction()) return
              Log.d(TAG, "onStop called")
              // A controller's stop (car, watch, headset) pauses a player that is on screen; it
              // ends only playback that runs without one. The mini player's close always ends.
              if (activityForeground) {
                PlaybackSession.setPropertyBoolean("pause", true)
                refreshTransportControls()
              } else {
                stopPlaybackAndService()
              }
            }

            override fun onCustomAction(
              action: String?,
              extras: Bundle?,
            ) {
              action?.let(::handleSideButton)
            }

            override fun onSkipToNext() {
              if (!canHandleTransportAction()) return
              Log.d(TAG, "onSkipToNext called")
              handleMediaSkipAction(next = true)
            }

            override fun onSkipToPrevious() {
              if (!canHandleTransportAction()) return
              Log.d(TAG, "onSkipToPrevious called")
              handleMediaSkipAction(next = false)
            }

            override fun onSkipToQueueItem(id: Long) {
              if (!canHandleTransportAction()) return
              val index = publishedQueueIndexes[id] ?: return
              schedulePlaybackStateSave(force = true)
              PlaybackSession.playQueueItem(index)?.let(::applySessionItem)
            }

            override fun onSeekTo(pos: Long) {
              if (!canHandleTransportAction()) return
              Log.d(TAG, "onSeekTo called: $pos")
              val duration = sanitizedDurationMs()
              val resolvedPosition = pos.coerceIn(0L, duration.takeIf { it > 0L } ?: Long.MAX_VALUE)
              currentPositionSeconds = resolvedPosition / 1000.0
              PlaybackSession.setPropertyDouble("time-pos", currentPositionSeconds)
              refreshTransportControls()
            }

            override fun onSetShuffleMode(shuffleMode: Int) {
              if (!canHandleDetachedTransport()) return
              when (shuffleMode) {
                PlaybackStateCompat.SHUFFLE_MODE_NONE -> setShuffleFromControls(false)
                PlaybackStateCompat.SHUFFLE_MODE_ALL, PlaybackStateCompat.SHUFFLE_MODE_GROUP ->
                  setShuffleFromControls(true)
              }
            }

            // Watches, cars and Bluetooth players show and change repeat through the session.
            override fun onSetRepeatMode(repeatMode: Int) {
              if (!canHandleDetachedTransport()) return
              setRepeatFromControls(
                when (repeatMode) {
                  PlaybackStateCompat.REPEAT_MODE_ONE -> RepeatMode.ONE
                  PlaybackStateCompat.REPEAT_MODE_ALL, PlaybackStateCompat.REPEAT_MODE_GROUP -> RepeatMode.ALL
                  else -> RepeatMode.OFF
                },
              )
            }
          }.also { sessionCallback = it },
        )

        setPlaybackToLocal(AudioManager.STREAM_MUSIC)
        isActive = false
      }
    sessionToken = mediaSession.sessionToken
  }

  /**
   * Queue playback with no player screen (mini player, skips from the notification) never reaches
   * the Activity's history save, so each new item is recorded here. Local files only: streams and
   * audiobooks keep their own handling, and nothing inside the app's private storage (the secure
   * folder) is ever added.
   */
  private suspend fun saveDetachedRecentlyPlayed(item: PlaybackItem) {
    if (item.audiobook != null || item.networkSource != null) return
    val uri = Uri.parse(item.originalUri)
    val path =
      when (uri.scheme) {
        "file" -> uri.path ?: return
        "content" -> item.originalUri
        else -> return
      }
    if (uri.scheme == "file" && path.startsWith(filesDir.absolutePath)) return
    RecentlyPlayedOps.recordBackgroundPlayback(
      filePath = path,
      fileName = item.title?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment.orEmpty(),
      title = item.title,
      durationMs = (item.durationSeconds ?: 0) * 1000L,
    )
  }

  private fun canHandleDetachedTransport(): Boolean =
    foregroundReady && !mpvAccessReleased && !activityForeground && !handingBackToActivity

  // The app's only session: it serves the player on screen (bound, no notification) as well as
  // playback off screen, so it is not tied to the notification being up.
  private fun canHandleTransportAction(): Boolean = !mpvAccessReleased && (activityForeground || !handingBackToActivity)

  private fun updateMediaSessionMetadata() {
    if (!::mediaSession.isInitialized) return
    try {
      val title = mediaTitle.ifBlank { getString(R.string.player_unknown_video) }
      val duration = sanitizedDurationMs()
      val metadataBuilder =
        MediaMetadataCompat
          .Builder()
          .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, mediaIdentifier)
          .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
          .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, notificationTitle(title))
          .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, mediaArtist)
          .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, mediaAlbum)
          // -1 is the documented "unknown" length; 0 makes some shades draw an empty timeline.
          .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, duration.takeIf { it > 0L } ?: -1L)

      // System media controls read METADATA_KEY_ART first, as mpv-android publishes it.
      if (mediaIdentifier.isNotBlank()) {
        val artwork = mediaNotificationArtwork()
        metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ART, artwork)
        metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artwork)
        metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, artwork)
      }
      mediaSession.setMetadata(metadataBuilder.build())
      mediaSession.setSessionActivity(buildContentIntent())
    } catch (e: Exception) {
      Log.e(TAG, "Error updating MediaSession metadata", e)
    }
  }

  private fun updateMediaSessionPlaybackState() {
    if (!::mediaSession.isInitialized) return
    try {
      val duration = sanitizedDurationMs()
      val session = PlaybackSession.state.value
      val queueState = PlaybackSession.queue.value
      val state =
        if (session.currentItem == null && queueState.currentItem == null) {
          PlaybackStateCompat.STATE_NONE
        } else {
          when (session.phase) {
            PlaybackPhase.LOADING, PlaybackPhase.INITIALIZING -> PlaybackStateCompat.STATE_BUFFERING
            PlaybackPhase.UNINITIALIZED -> PlaybackStateCompat.STATE_NONE
            PlaybackPhase.IDLE, PlaybackPhase.STOPPING -> PlaybackStateCompat.STATE_STOPPED
            PlaybackPhase.ERROR -> PlaybackStateCompat.STATE_ERROR
            PlaybackPhase.READY, PlaybackPhase.BACKGROUND ->
              when {
                paused -> PlaybackStateCompat.STATE_PAUSED
                session.isBuffering -> PlaybackStateCompat.STATE_BUFFERING
                else -> PlaybackStateCompat.STATE_PLAYING
              }
          }
        }
      // mpv-android's actions: play, pause and play/pause always, seek with a known length, and
      // previous and next together once there is more than one item. Repeat and shuffle follow the
      // player's buttons: none for an audiobook, and shuffle only for a playlist.
      var actions =
        PlaybackStateCompat.ACTION_PLAY or
          PlaybackStateCompat.ACTION_PLAY_PAUSE or
          PlaybackStateCompat.ACTION_PAUSE
      if (duration > 0L) actions = actions or PlaybackStateCompat.ACTION_SEEK_TO
      if (queueState.items.size > 1 || hasAudioChapters()) {
        actions = actions or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_SKIP_TO_NEXT
      }
      if (queueState.currentItem != null && queueState.currentItem?.audiobook == null) {
        actions = actions or PlaybackStateCompat.ACTION_SET_REPEAT_MODE
        if (queueState.isExplicitQueue) actions = actions or PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE
      }
      val stateSpeed = if (state == PlaybackStateCompat.STATE_PLAYING) playbackSpeed else 0f
      val positionMs = sanitizedPositionMs()
      val updatedAt = SystemClock.elapsedRealtime()
      val playbackState =
        PlaybackStateCompat
          .Builder()
          .setActions(actions)
          .setActiveQueueItemId(activeQueueItemId)
          .setState(state, positionMs, stateSpeed, updatedAt)
      val showCustomActions =
        !mpvAccessReleased &&
          session.currentItem != null &&
          state != PlaybackStateCompat.STATE_NONE &&
          state != PlaybackStateCompat.STATE_STOPPED
      val sideButtons = notificationSideButtons(queueState.currentItem ?: session.currentItem)
      val shownButtons = if (showCustomActions) sideButtons else NO_SIDE_BUTTONS
      val reservePrevious = shownButtons.left == null
      if (previousSlotReserved != reservePrevious) {
        // Without skip actions the first custom action takes the Previous slot. A lone right
        // button, such as Close, must not end up there.
        mediaSession.setExtras(
          Bundle().apply { putBoolean(SESSION_EXTRAS_KEY_SLOT_RESERVATION_SKIP_TO_PREV, reservePrevious) },
        )
        previousSlotReserved = reservePrevious
      }
      shownButtons.left?.let { playbackState.addCustomAction(it.toCustomAction()) }
      shownButtons.right?.let { playbackState.addCustomAction(it.toCustomAction()) }
      mediaSession.setPlaybackState(playbackState.build())
      // mpv-android's PlaybackStateCache: the session is active whenever there is something to play.
      mediaSession.isActive = state != PlaybackStateCompat.STATE_NONE && !mpvAccessReleased
      sessionPositionSeconds = positionMs / 1000.0
      sessionPositionSpeed = stateSpeed
      sessionPositionUpdatedAt = updatedAt
      // The notification's own actions show the side buttons too (Android 12 and older, some skins).
      if (sideButtons != publishedSideButtons) {
        publishedSideButtons = sideButtons
        updateNotification()
      }
    } catch (e: Exception) {
      Log.e(TAG, "Error updating MediaSession playback state", e)
    }
  }

  /** Android 13+ media controls render and advance Media-style progress from the session. */
  private fun systemAdvancesMediaPosition(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

  /** True once the system's extrapolated position is off, e.g. after a stall or a speed change. */
  private fun sessionPositionDrifted(now: Long): Boolean {
    val elapsedSeconds = (now - sessionPositionUpdatedAt).coerceAtLeast(0L) / 1000.0
    val extrapolated = sessionPositionSeconds + elapsedSeconds * sessionPositionSpeed
    return abs(currentPositionSeconds - extrapolated) > MEDIA_SESSION_DRIFT_TOLERANCE_SECONDS
  }

  /**
   * mpv-android's refreshNotification(): only pause and metadata changes call this. MediaStyle with
   * a session token is exempt from POST_NOTIFICATIONS; without it Android hides the silent one.
   */
  @SuppressLint("MissingPermission")
  private fun updateNotification() {
    if (!foregroundReady) return
    val showsMedia = showsMediaNotification()
    if (!showsMedia && quietNotificationPosted) return

    try {
      val notification = if (showsMedia) buildMediaNotification() else buildQuietNotification()
      val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
      notificationManager.notify(NOTIFICATION_ID, notification)
      quietNotificationPosted = !showsMedia
    } catch (e: Exception) {
      Log.e(TAG, "Error updating notification", e)
    }
  }

  private fun sanitizedDurationMs(): Long {
    val seconds = mediaDurationSeconds.takeIf { it.isFinite() && it > 0.0 } ?: return 0L
    return (seconds * 1000.0).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong()
  }

  private fun sanitizedPositionMs(): Long {
    // Queue selection publishes the incoming title before native loadfile replaces the old file.
    // Only a position scoped to the loaded generation belongs in the incoming notification.
    currentPositionSeconds =
      PlaybackSession.cachedLoadedPositionSeconds(mediaIdentifier) ?: 0.0
    val seconds = currentPositionSeconds.takeIf { it.isFinite() && it > 0.0 } ?: return 0L
    return (seconds * 1000.0)
      .coerceAtMost(Long.MAX_VALUE.toDouble())
      .toLong()
      .coerceAtMost(sanitizedDurationMs().takeIf { it > 0L } ?: Long.MAX_VALUE)
  }

  // ==================== Notification Builders ====================

  private data class NotificationFormat(
    val generation: Long,
    val mediaId: String,
    val label: String,
  )

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observeNotificationFormat(): Flow<NotificationFormat?> =
    PlaybackSession.state
      .map { session ->
        session.currentItem
          ?.takeIf { session.phase == PlaybackPhase.READY || session.phase == PlaybackPhase.BACKGROUND }
          ?.let { session.generation to it.stableId }
      }.distinctUntilChanged()
      .flatMapLatest { media ->
        if (media == null) {
          flowOf(null)
        } else {
          val (generation, mediaId) = media
          combine(
            PlaybackSession.propNode["current-tracks/video"],
            PlaybackSession.propNode["current-tracks/audio"],
            PlaybackSession.propInt["audio-params/samplerate"],
            PlaybackSession.propString["current-tracks/audio/codec-profile"],
          ) { _, _, _, _ ->
            PlaybackSession
              .readLoadedMedia(generation) { reader -> reader.notificationFormatLabel { getString(it.labelRes) } }
              ?.let { NotificationFormat(generation, mediaId, it) }
          }
        }
      }.distinctUntilChanged()
      .flowOn(Dispatchers.IO)

  private fun notificationTitle(title: String): String {
    if (showsQueueMode(PlaybackSession.queue.value.currentItem)) return title
    val format = notificationFormat ?: return title
    val session = PlaybackSession.state.value
    return if (format.mediaId == mediaIdentifier &&
      format.generation == session.generation &&
      (session.phase == PlaybackPhase.READY || session.phase == PlaybackPhase.BACKGROUND)
    ) {
      "[${format.label}] $title"
    } else {
      title
    }
  }

  private fun showsQueueMode(item: PlaybackItem?): Boolean =
    item != null && item.audiobook == null && resolveNotificationIsAudio(item, notificationIsAudio)

  private fun buildPlayerIntent(): Intent {
    val currentItem = PlaybackSession.queue.value.currentItem
    val isAudio =
      notificationIsAudio || currentItem?.declaredMediaKind() == DeclaredPlaybackMediaKind.AUDIO
    val targetUri = currentItem?.originalUri?.takeIf { it.isNotBlank() } ?: mediaUri
    val targetTitle = currentItem?.title?.takeIf { it.isNotBlank() } ?: mediaTitle
    val targetIdentifier = currentItem?.stableId?.takeIf { it.isNotBlank() } ?: mediaIdentifier
    return Intent(this, PlayerActivity::class.java).apply {
      action = ACTION_OPEN_PLAYER
      type = currentItem?.mimeType ?: "audio/*".takeIf { isAudio }
      targetUri?.let { putExtra("uri", it) }
      putExtra("title", targetTitle)
      putExtra("media_identifier", targetIdentifier)
      putExtra(
        "position",
        (
          currentPositionSeconds
            .takeIf { it.isFinite() && it > 0.0 }
            ?.toLong()
            ?: 0L
        ).coerceIn(0L, Int.MAX_VALUE.toLong())
          .toInt(),
      )
      putExtra("launch_source", "notification")
      putExtra("internal_launch", true)
      putExtra("is_audio", isAudio)
      putExtra("media_library_audio", isAudio)
      currentItem?.audiobook?.let { book ->
        putExtra(AudiobookPlayback.EXTRA_BOOK_ID, book.bookId)
        putExtra(AudiobookPlayback.EXTRA_TRACK_ID, book.trackId)
      }
      flags =
        Intent.FLAG_ACTIVITY_SINGLE_TOP or
        Intent.FLAG_ACTIVITY_CLEAR_TOP or
        Intent.FLAG_ACTIVITY_NEW_TASK
    }
  }

  private fun buildContentIntent(): PendingIntent {
    val contentIntent = buildPlayerIntent()
    val isAudio = contentIntent.getBooleanExtra("is_audio", false)
    return PendingIntent.getActivity(
      this,
      if (isAudio) AUDIO_CONTENT_INTENT_REQUEST_CODE else VIDEO_CONTENT_INTENT_REQUEST_CODE,
      contentIntent,
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
  }

  private fun buildTransportIntent(
    action: String,
    requestCode: Int,
  ): PendingIntent =
    transportIntents.getOrPut("$action#$requestCode") {
      PendingIntent.getService(
        this,
        requestCode,
        Intent(this, MediaPlaybackService::class.java).apply {
          this.action = action
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    }

  /** mpv-android's buildNotificationAction(). */
  private fun notificationAction(
    icon: Int,
    title: String,
    action: String,
    requestCode: Int,
  ): NotificationCompat.Action =
    NotificationCompat.Action
      .Builder(icon, title, buildTransportIntent(action, requestCode))
      .setContextual(false)
      .setShowsUserInterface(false)
      .build()

  /** mpv-android's formatArtistAlbum(): "artist / album", either one alone, or nothing. */
  private fun formatArtistAlbum(): String? =
    when {
      mediaArtist.isNotBlank() && mediaAlbum.isNotBlank() -> "$mediaArtist / $mediaAlbum"
      mediaArtist.isNotBlank() -> mediaArtist
      mediaAlbum.isNotBlank() -> mediaAlbum
      else -> null
    }

  private fun mediaNotificationArtwork(): Bitmap =
    thumbnail?.takeUnless { it.isRecycled } ?: notificationFallbackArtwork

  /**
   * mpv-android's buildNotification(): a public, low-priority, ongoing MediaStyle card tied to the
   * session token. Android 13 and newer use the session's display title and actions instead.
   */
  private fun buildMediaNotification(): Notification {
    val builder =
      NotificationCompat
        .Builder(this, NOTIFICATION_CHANNEL_ID)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentTitle(notificationTitle(mediaTitle.ifBlank { getString(R.string.player_unknown_video) }))
        .setContentText(formatArtistAlbum())
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setLargeIcon(mediaNotificationArtwork())
        .setContentIntent(buildContentIntent())
        .setOngoing(true)

    val playPauseAction =
      if (paused) {
        notificationAction(Icons.Platform.Play, "Play", ACTION_NOTIFICATION_PLAY_PAUSE, 1002)
      } else {
        notificationAction(Icons.Platform.Pause, "Pause", ACTION_NOTIFICATION_PLAY_PAUSE, 1002)
      }
    val style = MediaStyle().setMediaSession(mediaSession.sessionToken)
    val queue = PlaybackSession.queue.value
    val sideButtons =
      queue.currentItem?.let(::notificationSideButtons) ?: NotificationSideButtons(left = null, right = closeButton())
    val hasSkipActions = queue.items.size > 1 || hasAudioChapters()
    val actions = mutableListOf<NotificationCompat.Action>()

    fun add(action: NotificationCompat.Action): Int = actions.size.also { actions += action }
    val leftIndex = sideButtons.left?.let { add(it.toNotificationAction()) }
    val previousIndex =
      if (hasSkipActions) {
        add(notificationAction(Icons.Platform.Previous, "Previous", ACTION_NOTIFICATION_PREVIOUS, 1001))
      } else {
        null
      }
    val playIndex = add(playPauseAction)
    val nextIndex =
      if (hasSkipActions) add(notificationAction(Icons.Platform.Next, "Next", ACTION_NOTIFICATION_NEXT, 1003)) else null
    val rightIndex = sideButtons.right?.let { add(it.toNotificationAction()) }
    actions.forEach(builder::addAction)
    // The compact card fits three: both side buttons around play, else the skip controls.
    val compactActions =
      when {
        leftIndex != null && rightIndex != null -> listOf(leftIndex, playIndex, rightIndex)
        hasSkipActions -> listOfNotNull(previousIndex, playIndex, nextIndex)
        else -> listOfNotNull(leftIndex, playIndex, rightIndex)
      }
    style.setShowActionsInCompactView(*compactActions.toIntArray())
    return builder.setStyle(style).build()
  }

  /**
   * Android keeps a notification on every foreground service, so media whose notification is off
   * plays under this one: silent, secret on the lock screen, without player controls or a media
   * card, and gone for good once the user turns its channel off.
   */
  private fun buildQuietNotification(): Notification =
    NotificationCompat
      .Builder(this, QUIET_NOTIFICATION_CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(getString(R.string.notification_quiet_title))
      .setContentIntent(buildContentIntent())
      .addAction(closeButton().toNotificationAction())
      .setPriority(NotificationCompat.PRIORITY_MIN)
      .setVisibility(NotificationCompat.VISIBILITY_SECRET)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setSilent(true)
      .setShowWhen(false)
      .setLocalOnly(true)
      .build()

  /** False while the notification is off for what plays. */
  private fun showsMediaNotification(): Boolean {
    val item = PlaybackSession.queue.value.currentItem
    val profile =
      when {
        item != null -> notificationProfile(item)
        notificationIsAudio -> NotificationButtonProfile.Music
        else -> NotificationButtonProfile.Video
      }
    return playerPreferences.playbackNotificationMode.get().shows(profile)
  }

  // ==================== Notification Side Buttons ====================

  private fun notificationProfile(item: PlaybackItem): NotificationButtonProfile =
    when {
      item.audiobook != null -> NotificationButtonProfile.Audiobook
      resolveNotificationIsAudio(item, notificationIsAudio) -> NotificationButtonProfile.Music
      else -> NotificationButtonProfile.Video
    }

  /** The current item's side buttons; one that cannot work for it (no chapters, live stream) stays empty. */
  private fun notificationSideButtons(item: PlaybackItem?): NotificationSideButtons {
    if (item == null) return NO_SIDE_BUTTONS
    val slots = playerPreferences.notificationButtons(notificationProfile(item))
    return NotificationSideButtons(
      left = notificationButton(slots.left.get(), item),
      right = notificationButton(slots.right.get(), item),
    )
  }

  private fun notificationButton(
    button: NotificationButton,
    item: PlaybackItem,
  ): MediaNotificationButton? {
    val requestCode = SIDE_BUTTON_REQUEST_CODE + button.ordinal
    return when (button) {
      NotificationButton.None -> null
      NotificationButton.Close -> closeButton()
      NotificationButton.RepeatShuffle ->
        if (item.audiobook == null) queueModeButton(PlaybackSession.queue.value.playbackMode) else null
      NotificationButton.Favorite -> {
        val favorite = favoriteMedia?.takeIf { it.first == item.stableId }?.second == true
        val label = if (favorite) R.string.generic_remove_from_favorites else R.string.notification_add_to_favorites
        MediaNotificationButton(
          action = ACTION_NOTIFICATION_FAVORITE,
          label = getString(label),
          icon = if (favorite) Icons.Platform.Favorite else Icons.Platform.FavoriteBorder,
          requestCode = requestCode,
        )
      }
      NotificationButton.Rewind, NotificationButton.Forward -> {
        val forward = button == NotificationButton.Forward
        val seconds = notificationSeekSeconds()
        val duration = resources.getQuantityString(R.plurals.seconds, seconds, seconds)
        // A live stream has no length to seek in.
        MediaNotificationButton(
          action = if (forward) ACTION_NOTIFICATION_FORWARD else ACTION_NOTIFICATION_REWIND,
          label = getString(if (forward) R.string.player_seek_forward else R.string.player_seek_backward, duration),
          icon = if (forward) forwardIcon(seconds) else rewindIcon(seconds),
          requestCode = requestCode,
        ).takeIf { mediaDurationSeconds > 0.0 }
      }
      NotificationButton.PreviousChapter, NotificationButton.NextChapter -> {
        val next = button == NotificationButton.NextChapter
        val chapters = if (item.audiobook != null) audiobookChapterCount else nativeChapterCount
        MediaNotificationButton(
          action = if (next) ACTION_NOTIFICATION_NEXT_CHAPTER else ACTION_NOTIFICATION_PREVIOUS_CHAPTER,
          label = getString(if (next) R.string.audiobook_next_chapter else R.string.audiobook_previous_chapter),
          icon = if (next) Icons.Platform.NextChapter else Icons.Platform.PreviousChapter,
          requestCode = requestCode,
        ).takeIf { chapters > 1 }
      }
      NotificationButton.Speed ->
        MediaNotificationButton(
          action = ACTION_NOTIFICATION_SPEED,
          label = getString(R.string.notification_button_speed_value, formatNotificationSpeed(playbackSpeed)),
          icon = speedIcon(playbackSpeed),
          requestCode = requestCode,
        ).takeUnless { MpvConfigOverridePolicy.isOwnedByMpvConf("speed") }
    }
  }

  private fun closeButton() =
    MediaNotificationButton(
      action = ACTION_NOTIFICATION_STOP,
      label = getString(R.string.notification_close),
      icon = Icons.Platform.Close,
      requestCode = CLOSE_ACTION_REQUEST_CODE,
    )

  private fun notificationSeekSeconds(): Int = notificationSeekStep(playerPreferences.notificationSeekSeconds.get())

  private fun queueModeButton(mode: QueuePlaybackMode): MediaNotificationButton {
    val (icon, label) =
      when (mode) {
        QueuePlaybackMode.OFF -> Icons.Platform.Repeat to R.string.notification_repeat_off
        QueuePlaybackMode.REPEAT_ALL -> Icons.Platform.RepeatOn to R.string.notification_repeat_all
        QueuePlaybackMode.REPEAT_ONE -> Icons.Platform.RepeatOne to R.string.notification_repeat_one
        QueuePlaybackMode.SHUFFLE -> Icons.Platform.ShuffleOn to R.string.btn_label_shuffle
      }
    return MediaNotificationButton(
      action = ACTION_NOTIFICATION_PLAYBACK_MODE,
      label = getString(label),
      icon = icon,
      requestCode = PLAYBACK_MODE_ACTION_REQUEST_CODE,
    )
  }

  private fun MediaNotificationButton.toCustomAction(): PlaybackStateCompat.CustomAction =
    PlaybackStateCompat.CustomAction
      .Builder(action, label, icon)
      .build()

  private fun MediaNotificationButton.toNotificationAction(): NotificationCompat.Action =
    notificationAction(icon, label, action, requestCode)

  private fun showsFavoriteButton(item: PlaybackItem): Boolean {
    val slots = playerPreferences.notificationButtons(notificationProfile(item))
    return slots.left.get() == NotificationButton.Favorite ||
      slots.right.get() == NotificationButton.Favorite
  }

  /** Emits at once, then whenever a side button choice or the seek step changes. */
  private fun notificationButtonSettings(): Flow<Unit> =
    combine<Any, Unit>(
      NotificationButtonProfile.entries.flatMap { profile ->
        val slots = playerPreferences.notificationButtons(profile)
        listOf(slots.left.changes(), slots.right.changes())
      } + playerPreferences.notificationSeekSeconds.changes(),
    ) { }

  /**
   * The current item's favorite, shared with the music player's heart and watched only while one of
   * its side buttons shows it.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observeSideButtonFavorite(): Flow<Pair<String, Boolean>?> =
    combine(
      PlaybackSession.queue.map { it.currentItem }.distinctUntilChanged(),
      notificationButtonSettings(),
      audioPresentation,
    ) { item, _, _ ->
      item?.takeIf(::showsFavoriteButton)?.let { current ->
        current to resolveNotificationIsAudio(current, notificationIsAudio)
      }
    }.distinctUntilChanged()
      .flatMapLatest { target ->
        if (target == null) {
          flowOf(null)
        } else {
          val (item, playsAsAudio) = target
          PlaybackFavorites
            .observe(this, item, playsAsAudio)
            .map { favorite -> item.stableId to favorite }
        }
      }.distinctUntilChanged()

  // ==================== MPV Event Observers ====================

  // A property mpv reports without a value (a tag the next file lacks) clears that field.
  override fun eventProperty(property: String) {
    when (property) {
      "metadata/by-key/artist", "metadata/by-key/album" -> eventProperty(property, "")
      "chapters" -> eventProperty(property, 0L)
    }
  }

  override fun eventProperty(
    property: String,
    value: Long,
  ) {
    if (property == "chapters") {
      serviceScope.launch {
        val count = value.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        if (nativeChapterCount == count) return@launch
        nativeChapterCount = count
        updateMediaSessionPlaybackState()
        updateNotification()
      }
    }
  }

  override fun eventProperty(
    property: String,
    value: Boolean,
  ) {
    when (property) {
      "pause" -> {
        serviceScope.launch {
          paused = value
          // Any start of detached playback, including a new song that starts on its own, takes
          // audio focus so other apps pause. Without it (a call) playback waits instead.
          if (!value && canHandleDetachedTransport()) {
            if (isPopupPlaybackBlockedByScreen()) {
              paused = true
              pausePopupPlayback()
            } else if (!hasAudioFocus && !takeAudioOwnership()) {
              paused = true
              PlaybackSession.setPropertyBoolean("pause", true)
            }
          }
          updateMediaSessionPlaybackState()
          updateNotification()
          schedulePlaybackStateSave(force = true)
        }
      }
      "eof-reached" -> {
        // keep-open never emits a natural END_FILE, so detached advance must key off this flag.
        val generation = PlaybackSession.state.value.generation
        serviceScope.launch {
          if (value) {
            handleDetachedEndOfFile(generation)
          } else {
            // Eof cleared (seeked away or repeat-one restarted): any pending validation
            // retry is obsolete, and a later EOF in this generation must be handled afresh.
            eofValidationRetryJob?.cancel()
            eofValidationRetryJob = null
            if (handledEofGeneration == generation) {
              handledEofGeneration = null
            }
          }
        }
      }
    }
  }

  override fun eventProperty(
    property: String,
    value: String,
  ) {
    when (property) {
      "media-title" -> {
        if (value.isNotBlank()) {
          serviceScope.launch {
            if (mediaTitle == value) return@launch
            mediaTitle = value
            updateMediaSessionMetadata()
            updateNotification()
          }
        }
      }
      "metadata/by-key/artist" -> {
        serviceScope.launch {
          // The queue item's artist (music library) stays when the file carries no tag.
          val artist =
            value.ifBlank {
              PlaybackSession.state.value.currentItem
                ?.artist
                .orEmpty()
            }
          if (mediaArtist == artist) return@launch
          mediaArtist = artist
          updateMediaSessionMetadata()
          updateNotification()
        }
      }
      "metadata/by-key/album" -> {
        serviceScope.launch {
          if (mediaAlbum == value) return@launch
          mediaAlbum = value
          updateMediaSessionMetadata()
          updateNotification()
        }
      }
    }
  }

  override fun eventProperty(
    property: String,
    value: Double,
  ) {
    when (property) {
      "time-pos" -> {
        // The position lives in the session only; mpv-android's notification shows no progress.
        currentPositionSeconds = value.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val currentTime = SystemClock.elapsedRealtime()
        val updateInterval = MEDIA_SESSION_UPDATE_INTERVAL_MS
        val elapsedSinceUpdate = (currentTime - lastSessionUpdateTime).coerceAtLeast(0L)
        val expectedAdvance = elapsedSinceUpdate / 1000.0 * playbackSpeed.coerceAtLeast(0f)
        val positionJump = abs(currentPositionSeconds - lastPublishedPositionSeconds) > expectedAdvance + 3.0
        if (positionJump && elapsedSinceUpdate < POSITION_JUMP_PUBLISH_INTERVAL_MS) {
          // A scrub jumps on every step. Republishing each jump rebuilt the MediaSession state on
          // the main thread many times a second, right while the finger moved.
          schedulePositionJumpPublish(POSITION_JUMP_PUBLISH_INTERVAL_MS - elapsedSinceUpdate)
          return
        }
        if (elapsedSinceUpdate >= updateInterval || positionJump) {
          positionJumpPublishJob?.cancel()
          positionJumpPublishJob = null
          lastSessionUpdateTime = currentTime
          lastPublishedPositionSeconds = currentPositionSeconds
          // Android 13+ draws Media-style progress from the MediaSession and advances it itself.
          // Republishing every second repeated binder calls on the main thread during playback,
          // so there it only happens when the system's estimate has drifted.
          val republish = positionJump || !systemAdvancesMediaPosition() || sessionPositionDrifted(currentTime)
          serviceScope.launch {
            schedulePlaybackStateSave()
            if (republish) updateMediaSessionPlaybackState()
          }
        }
      }
      "duration" -> {
        serviceScope.launch {
          val resolvedDuration = value.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
          if (mediaDurationSeconds == resolvedDuration) return@launch
          mediaDurationSeconds = resolvedDuration
          updateMediaSessionMetadata()
          updateMediaSessionPlaybackState()
        }
      }
      "speed" -> {
        serviceScope.launch {
          val resolvedSpeed = value.toFloat().takeIf { it.isFinite() && it > 0f } ?: 1.0f
          if (playbackSpeed == resolvedSpeed) return@launch
          playbackSpeed = resolvedSpeed
          updateMediaSessionPlaybackState()
        }
      }
    }
  }

  override fun eventProperty(
    property: String,
    value: MPVNode,
  ) {}

  override fun event(
    eventId: Int,
    data: MPVNode,
  ) {
    if (eventId == MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN) {
      // mpv-android: stopSelf() on shutdown. Observers are re-added for a restarted core.
      Log.d(TAG, "MPV shutdown event received, stopping service")
      savePlaybackStateNow()
      serviceScope.launch {
        mpvObserverRegistered = false
        backgroundRequested = false
        leaveForeground("mpv shut down")
      }
      return
    }

    if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) {
      if (PlaybackSession.isNaturalEndFile(data)) {
        val generation = PlaybackSession.state.value.generation
        serviceScope.launch { handleDetachedEndOfFile(generation, naturalEnd = true) }
      }

      // The current file has finished (or been quit). Release the static
      // thumbnail Bitmap reference now so it does not linger in the
      // companion object for the entire process lifetime — which can be
      // long if the service is killed by the system without onDestroy
      // being called. The next file loaded will set a fresh thumbnail
      // via setMediaInfo(). See issue 2.4 in the leak audit.
      // We null the companion field (not the local instance field) so
      // the next setMediaInfo call starts from a clean state.
      if (PlaybackSession.queue.value.currentItem == null) replaceOwnedThumbnail(null)
    }
  }

  /**
   * The detached counterpart of PlayerActivity's restore: re-add the file's stored external
   * audio tracks, apply its saved manual selections, and — only when no manual selection
   * applied — run the automatic correction, in the same order and under the same mpv.conf
   * ownership rules as the foreground path. External subtitle tracks are not re-added here
   * (the detached restore stores only external audio), so a saved manual subtitle pick that
   * pointed at one is not applicable for this load and the automatic rules decide it.
   */
  private suspend fun restoreDetachedTrackSelection(
    identifier: String,
    generation: Long,
  ) {
    if (identifier.isBlank()) return
    if (!PlaybackSession.isCurrentGeneration(generation) || !canHandleDetachedTransport()) return
    ExternalAudioDiscovery.autoload(this@MediaPlaybackService, generation)
    if (!PlaybackSession.isCurrentGeneration(generation) || !canHandleDetachedTransport()) return

    val state = runCatching { playbackStateRepository.getVideoDataByTitle(identifier) }.getOrNull()
    if (!PlaybackSession.isCurrentGeneration(generation) || !canHandleDetachedTransport()) return

    if (!MpvConfigOverridePolicy.ownsAny(MpvConfigControlledFeatures.AUDIO_TRACK_SELECTION)) {
      if (state != null && state.externalAudio.isNotBlank()) {
        for (audioUri in state.externalAudio.split("|").filter { it.isNotBlank() }) {
          if (!PlaybackSession.isCurrentGeneration(generation)) return
          val uri = Uri.parse(audioUri)
          val path = runCatching { uri.resolveUri(this@MediaPlaybackService) }.getOrNull() ?: audioUri
          // "auto": present but not force-selected; the manual restore below decides.
          ExternalAudioDiscovery.addIfAbsent(path, generation)
        }
      }
      if (!PlaybackSession.isCurrentGeneration(generation)) return

      if (state == null || !detachedTrackSelector.applySavedAudioSelection(state, generation)) {
        detachedTrackSelector.applyAutomaticAudioSelection(generation)
      }
    }

    // The subtitle side runs under its own mpv.conf ownership rule and is not gated on the
    // audio one: a user who owns neither option gets both restores.
    if (!PlaybackSession.isCurrentGeneration(generation)) return
    if (state == null || !detachedTrackSelector.applySavedSubtitleSelection(state, generation)) {
      detachedTrackSelector.applyAutomaticSubtitleSelection(
        hasState = state != null,
        savedSubtitlesOff = PlaybackStatePersistence.savedSubtitlesOff(state),
        expectedGeneration = generation,
      )
    }
  }

  /** Publishes the newest position once the jump window closes, so a scrub's final spot still lands. */
  private fun schedulePositionJumpPublish(delayMillis: Long) {
    if (positionJumpPublishJob?.isActive == true) return
    positionJumpPublishJob =
      serviceScope.launch {
        delay(delayMillis)
        lastSessionUpdateTime = SystemClock.elapsedRealtime()
        lastPublishedPositionSeconds = currentPositionSeconds
        schedulePlaybackStateSave()
        updateMediaSessionPlaybackState()
      }
  }

  private fun schedulePlaybackStateSave(force: Boolean = false) {
    val identifier = mediaIdentifier
    if (identifier.isBlank()) return

    val now = SystemClock.elapsedRealtime()
    if (!force && now - lastPlaybackStateSaveTime < PLAYBACK_STATE_SAVE_INTERVAL_MS) return
    lastPlaybackStateSaveTime = now

    playbackStateSaveJob?.cancel()
    playbackStateSaveJob =
      serviceScope.launch(Dispatchers.IO) {
        // The capture is several synchronous libmpv reads; doing them here keeps this periodic
        // save from stalling the main thread every few seconds while media plays.
        val snapshot = capturePlaybackStateSnapshot(identifier, oldState = null) ?: return@launch
        persistPlaybackState(identifier, snapshot)
      }
  }

  private fun savePlaybackStateNow() {
    val identifier = mediaIdentifier
    if (identifier.isBlank()) return
    // Every libmpv read happens here, so the database write can safely outlive the service.
    val snapshot = capturePlaybackStateSnapshot(identifier, oldState = null) ?: return

    playbackStateSaveJob?.cancel()
    enqueuePlaybackState(identifier, snapshot)
  }

  private fun savePlaybackStateBeforeTaskRemoval() {
    val identifier = mediaIdentifier
    if (identifier.isBlank()) return
    val snapshot = capturePlaybackStateSnapshot(identifier, oldState = null) ?: return

    val pendingSave = playbackStateSaveJob
    runBlocking(Dispatchers.IO) {
      pendingSave?.cancelAndJoin()
      persistPlaybackState(identifier, snapshot)
    }
  }

  private suspend fun persistPlaybackState(
    identifier: String,
    capturedSnapshot: PlaybackStateSnapshot,
  ) {
    enqueuePlaybackState(identifier, capturedSnapshot)?.join()
  }

  private fun enqueuePlaybackState(
    identifier: String,
    capturedSnapshot: PlaybackStateSnapshot,
  ): Job? {
    if (identifier.isBlank() || capturedSnapshot.mediaIdentifier != identifier) return null

    return PlaybackStateWriteCoordinator.shared.enqueue(capturedSnapshot) {
      runCatching {
        val oldState = playbackStateRepository.getVideoDataByTitle(identifier)
        val snapshot =
          if (capturedSnapshot.externalSubtitles.isBlank() && !oldState?.externalSubtitles.isNullOrBlank()) {
            capturedSnapshot.copy(externalSubtitles = oldState.externalSubtitles.orEmpty())
          } else {
            capturedSnapshot
          }
        val playbackState =
          PlaybackStatePersistence.buildEntity(
            oldState = oldState,
            snapshot = snapshot,
            savePositionOnQuit = playerPreferences.savePositionOnQuit.get(),
            watchedThreshold = browserPreferences.watchedThreshold.get(),
          )
        playbackStateRepository.upsert(playbackState)
        PlaybackStateEvents.notifyChanged(identifier)
      }.onFailure { error ->
        Log.e(TAG, "Error saving playback state from service", error)
      }
    }
  }

  /*
   * Capture every native value before the first database suspension. This prevents a delayed save
   * for item A from reading item B's libmpv properties and writing them under A's identifier.
   */
  private fun capturePlaybackStateSnapshot(
    identifier: String,
    oldState: PlaybackStateEntity?,
  ): PlaybackStateSnapshot? {
    if (identifier.isBlank()) return null

    return PlaybackSession.readLoadedPlaybackState(identifier) { position, duration, item, reachedEnd ->
      val sessionManualSubtitles = captureSessionManualSubtitleSelection(identifier, reachedEnd)
      PlaybackStateSnapshot(
        mediaIdentifier = identifier,
        mediaTitle = mediaTitle.ifBlank { identifier },
        currentPosition = position.toInt(),
        duration = duration.toInt(),
        reachedEnd = reachedEnd,
        isPositionRestorePending =
          PlaybackSession.isPositionRestorePending(PlaybackSession.state.value.activeGeneration),
        isLive = PlaybackSession.isLiveMedia(),
        isAudio = item.audiobook != null || resolveNotificationIsAudio(item, usesAudioBackgroundPlayback),
        playbackSpeed = readMpvDouble("speed", oldState?.playbackSpeed ?: DEFAULT_PLAYBACK_STATE_SPEED),
        videoZoom = PlaybackSession.videoZoom.value,
        sid = readMpvTrackId("sid", oldState?.sid ?: -1),
        secondarySid = readMpvTrackId("secondary-sid", oldState?.secondarySid ?: -1),
        subDelayMs =
          (
            readMpvDouble(
              "sub-delay",
              (oldState?.subDelay ?: 0) / PLAYBACK_STATE_MILLISECONDS_TO_SECONDS.toDouble(),
            ) * PLAYBACK_STATE_MILLISECONDS_TO_SECONDS
          ).toInt(),
        subSpeed = readMpvDouble("sub-speed", oldState?.subSpeed ?: DEFAULT_PLAYBACK_STATE_SUB_SPEED),
        aid = readMpvTrackId("aid", oldState?.aid ?: -1),
        sessionManualAudioId = captureSessionManualAudioId(identifier),
        sessionManualSid = sessionManualSubtitles?.first,
        sessionManualSecondarySid = sessionManualSubtitles?.second,
        audioDelayMs =
          (
            readMpvDouble(
              "audio-delay",
              (oldState?.audioDelay ?: 0) / PLAYBACK_STATE_MILLISECONDS_TO_SECONDS.toDouble(),
            ) * PLAYBACK_STATE_MILLISECONDS_TO_SECONDS
          ).toInt(),
        externalSubtitles = oldState?.externalSubtitles.orEmpty(),
      )
    }
  }

  /**
   * Same rule as PlayerActivity's capture: a manual decision is persisted only when the
   * user picked a track by hand for this file and the current track is still that pick
   * (readMpvTrackId reports "no" as -1; the manual convention uses 0 for audio off).
   * External audio needs no field here: the snapshot leaves it blank and buildEntity
   * keeps the stored list, exactly like externalSubtitles on this path.
   */
  private fun captureSessionManualAudioId(identifier: String): Int? {
    if (MpvConfigOverridePolicy.ownsAny(MpvConfigControlledFeatures.AUDIO_TRACK_SELECTION)) return null
    val marked = ManualAudioSelectionTracker.markedTrackId(identifier) ?: return null
    val current = readMpvTrackId("aid", -1)
    val currentSelectionId = if (current < 0) 0 else current
    return marked.takeIf { it == currentSelectionId }
  }

  /**
   * Subtitle counterpart of [captureSessionManualAudioId]: same rule for the primary and
   * secondary pair the user picked by hand (readMpvTrackId reports "no" as -1; the manual
   * convention uses 0 for an off slot). For a completed end the "current" pair is the one
   * the file ended with: the core may already answer `sid`/`secondary-sid` for the next
   * file.
   */
  private fun captureSessionManualSubtitleSelection(
    identifier: String,
    reachedEnd: Boolean,
  ): Pair<Int, Int>? {
    if (MpvConfigOverridePolicy.ownsAny(MpvConfigControlledFeatures.SUBTITLE_TRACK_SELECTION)) return null
    val marked = ManualSubtitleSelectionTracker.markedPair(identifier) ?: return null
    val completedSelection =
      if (reachedEnd) PlaybackSession.completedEndSubtitleSelection(identifier) else null
    if (completedSelection != null) return marked.takeIf { it == completedSelection }
    val primary = readMpvTrackId("sid", -1).coerceAtLeast(0)
    val secondary = readMpvTrackId("secondary-sid", -1).coerceAtLeast(0)
    return marked.takeIf { it == (primary to secondary) }
  }

  private fun readMpvDouble(
    property: String,
    fallback: Double,
  ): Double =
    runCatching {
      PlaybackSession.getPropertyDouble(property) ?: fallback
    }.getOrDefault(fallback)

  private fun readMpvTrackId(
    property: String,
    fallback: Int,
  ): Int =
    runCatching {
      when (val value = PlaybackSession.getPropertyString(property)) {
        null -> fallback
        "no" -> -1
        else -> value.toIntOrNull() ?: fallback
      }
    }.getOrDefault(fallback)

  /**
   * Snapshots playback and unregisters callbacks while libmpv is still alive. This method is
   * idempotent because Activity teardown can prepare the service before stopService() later
   * delivers Service.onDestroy().
   */
  private fun releaseMpvAccessBeforeShutdown() {
    if (mpvAccessReleased) return
    stopFloatingLyrics()
    hidePopupPlayer()
    mpvAccessReleased = true
    updatePlaybackWakeLock()

    runCatching { savePlaybackStateNow() }
      .onFailure { error -> Log.e(TAG, "Error saving playback state before MPV shutdown", error) }
    runCatching { PlaybackSession.removeObserver(this) }
      .onFailure { error -> Log.e(TAG, "Error removing MPV observer", error) }
    mpvObserverRegistered = false
    runCatching { serviceScope.cancel() }
      .onFailure { error -> Log.e(TAG, "Error canceling playback service work", error) }
    if (::mediaSession.isInitialized) {
      runCatching {
        mediaSession.setCallback(null)
        mediaSession.isActive = false
      }.onFailure { error ->
        Log.e(TAG, "Error disabling MediaSession callbacks", error)
      }
    }
  }

  private fun stopFloatingLyrics() {
    floatingLyrics?.stop()
    floatingLyrics = null
  }

  /**
   * Undoes [releaseMpvAccessBeforeShutdown] for new playback. A closing player releases this
   * instance before it stops the core, and a player that binds or starts right after (a new file,
   * a restarted script runtime) can keep that same instance alive. It used to refuse every start
   * from then on, so that player's media played without any notification.
   */
  private fun rearmAfterMpvRelease() {
    Log.d(TAG, "Re-arming the playback service for new playback")
    mpvAccessReleased = false
    serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // startPlaybackObservers() adds the mpv observer, receivers and collectors again.
    playbackObserversStarted = false
    if (noisyReceiverRegistered) {
      val _ = runCatching { unregisterReceiver(noisyReceiver) }
      noisyReceiverRegistered = false
    }
    detachedRestoreGeneration = 0L
    if (::mediaSession.isInitialized) sessionCallback?.let { mediaSession.setCallback(it) }
    updatePlaybackWakeLock()
  }

  override fun onDestroy() {
    val detachedGeneration =
      if (mpvAccessReleased || activityForeground || handingBackToActivity || activeInstance !== this) {
        null
      } else {
        PlaybackSession.state.value
          .takeUnless { it.surfaceAttached && !isPopupPlayerOpen }
          ?.generation
      }
    try {
      Log.d(TAG, "Service destroyed")

      hidePopupPlayer()
      updateExternalDisplayWakeLock(false)
      releaseMpvAccessBeforeShutdown()
      foregroundReady = false
      playerActivity = null
      abandonAudioOwnership()
      if (noisyReceiverRegistered) {
        val _ = runCatching { unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
      }

      try {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
      } catch (e: Exception) {
        Log.e(TAG, "Error stopping foreground", e)
      }

      try {
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
      } catch (e: Exception) {
        Log.e(TAG, "Error canceling notification", e)
      }

      if (::mediaSession.isInitialized) {
        try {
          mediaSession.isActive = false
          mediaSession.release()
        } catch (e: Exception) {
          Log.e(TAG, "Error releasing media session", e)
        }
      }

      thumbnail = null

      Log.d(TAG, "Service cleanup completed")
    } catch (e: Exception) {
      Log.e(TAG, "Error in onDestroy", e)
    } finally {
      if (detachedGeneration != null) {
        runCatching { stopDetachedPlaybackIfNeeded(detachedGeneration) }
          .onFailure { Log.e(TAG, "Error stopping detached playback after service destruction", it) }
      }
      if (activeInstance === this) {
        activeInstance = null
      }
      handingBackToActivity = false
      super.onDestroy()
    }
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    // The popup is independent of the task that launched it. Finishing a task-root player
    // can remove its Recents card even though the service still has a visible video.
    if (activityForeground || isPopupPlayerOpen) {
      super.onTaskRemoved(rootIntent)
      return
    }
    // Clearing mpvRx from Recents ends background video, but music keeps playing like in other
    // music players unless the user turned that off in Audio settings. The service is
    // stopWithTask=false, so this callback owns that decision;
    // audiobooks and anything presented as audio count as music here, matching the isAudio
    // checks used for the notification and playback-state snapshot.
    val item = PlaybackSession.state.value.currentItem
    val isAudio =
      item != null &&
        (item.audiobook != null || resolveNotificationIsAudio(item, usesAudioBackgroundPlayback))
    if (isAudio &&
      audioPreferences.keepAudioOnTaskRemoved.get() &&
      ::mediaSession.isInitialized &&
      !mpvAccessReleased
    ) {
      Log.d(TAG, "Task removed - audio playback continues in background")
      startForegroundNotification()
      super.onTaskRemoved(rootIntent)
      return
    }
    Log.d(TAG, "Task removed - ending playback")
    savePlaybackStateBeforeTaskRemoval()
    if (::mediaSession.isInitialized && !mpvAccessReleased) {
      stopPlaybackAndService(force = true)
    } else {
      torrentStreamingEngine.stopStream()
      PlaybackSession.stop(clearQueue = true)
      backgroundRequested = false
      leaveForeground("the task was removed from Recents")
    }
    super.onTaskRemoved(rootIntent)
  }
}
