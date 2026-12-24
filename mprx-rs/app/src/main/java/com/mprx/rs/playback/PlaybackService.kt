package com.mprx.rs.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import com.mprx.rs.MainActivity
import com.mprx.rs.R
import com.mprx.rs.bridge.NativeBridge
import com.mprx.rs.bridge.PlayerEvent

/**
 * Media notification + background playback (FR-PL-16/17/18).
 *
 * The player engine lives in the Rust core (process-wide), so this service
 * only owns the MediaSession surface: system media controls, foreground
 * notification and playback position in the media session. Adaptive
 * background polling is core-side (NFR-PERF-05).
 */
class PlaybackService : Service() {

    companion object {
        const val ACTION_TOGGLE = "com.mprx.rs.action.TOGGLE"
        const val ACTION_REWIND = "com.mprx.rs.action.REWIND"
        const val ACTION_FORWARD = "com.mprx.rs.action.FORWARD"
        const val ACTION_CLOSE = "com.mprx.rs.action.CLOSE"
        const val EXTRA_TITLE = "title"
        private const val CHANNEL_ID = "mprx_playback"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context, title: String) {
            val intent = Intent(context, PlaybackService::class.java).putExtra(EXTRA_TITLE, title)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }

    private var session: MediaSessionCompat? = null
    private var title: String = ""

    private val eventListener: (PlayerEvent) -> Unit = { event ->
        when (event) {
            is PlayerEvent.Paused -> {
                session?.setPlaybackState(playbackState(event.value))
                refreshNotification()
            }
            is PlayerEvent.Time -> session?.setPlaybackState(playbackState(isPaused(), event.posMs))
            is PlayerEvent.FileLoaded -> {
                session?.setPlaybackState(playbackState(false))
                refreshNotification()
            }
            is PlayerEvent.Ended -> {
                session?.setPlaybackState(playbackState(true))
                refreshNotification()
            }
            else -> Unit
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        session = MediaSessionCompat(this, "mprx").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = NativeBridge.nativeSetPaused(false)
                override fun onPause() = NativeBridge.nativeSetPaused(true)
                override fun onSeekTo(pos: Long) = NativeBridge.nativeSeek(pos, false)
            })
            isActive = true
        }
        NativeBridge.addListener(eventListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_TITLE)?.let { title = it }
        when (intent?.action) {
            ACTION_TOGGLE -> NativeBridge.nativeSetPaused(isPaused().not())
            ACTION_REWIND -> NativeBridge.nativeSeek(-10_000L, true)
            ACTION_FORWARD -> NativeBridge.nativeSeek(10_000L, true)
            ACTION_CLOSE -> {
                NativeBridge.nativeStop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        startAsForeground()
        return START_STICKY
    }

    override fun onDestroy() {
        NativeBridge.removeListener(eventListener)
        session?.release()
        session = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun isPaused(): Boolean = NativeBridge.getDoubleOrNull("pause") == 1.0

    private fun playbackState(paused: Boolean, posMs: Long? = null): PlaybackStateCompat {
        val state =
            if (paused) PlaybackStateCompat.STATE_PAUSED else PlaybackStateCompat.STATE_PLAYING
        return PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                    PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_SEEK_TO,
            )
            .setState(state, posMs ?: 0L, if (paused) 0f else 1f)
            .build()
    }

    private fun refreshNotification() {
        startAsForeground()
    }

    private fun contentIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun servicePendingIntent(action: String): PendingIntent =
        PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun buildNotification(): Notification {
        val paused = isPaused()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title.ifEmpty { getString(R.string.app_name) })
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_rew,
                getString(R.string.rewind_10),
                servicePendingIntent(ACTION_REWIND),
            )
            .addAction(
                if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (paused) getString(R.string.play) else getString(R.string.pause),
                servicePendingIntent(ACTION_TOGGLE),
            )
            .addAction(
                android.R.drawable.ic_media_ff,
                getString(R.string.forward_10),
                servicePendingIntent(ACTION_FORWARD),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.close),
                servicePendingIntent(ACTION_CLOSE),
            )
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(session?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
            )
        }
    }
}
