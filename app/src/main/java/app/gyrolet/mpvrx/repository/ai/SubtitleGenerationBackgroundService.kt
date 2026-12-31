/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.repository.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.gyrolet.mpvrx.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/** Keeps the process alive and shows progress while [SubtitleGenerationManager] works. */
class SubtitleGenerationBackgroundService : Service() {
  private val manager: SubtitleGenerationManager by inject()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var watcher: Job? = null
  private var wakeLock: PowerManager.WakeLock? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(
    intent: Intent?,
    flags: Int,
    startId: Int,
  ): Int {
    if (intent?.action == ACTION_CANCEL) {
      manager.cancel()
      stopSelf()
      return START_NOT_STICKY
    }
    createChannel()
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(manager.state.value), type)
    acquireWakeLock()

    watcher?.cancel()
    watcher =
      scope.launch {
        val notifications = getSystemService(NotificationManager::class.java)
        // Polling once a second also keeps within Android's notification rate limit.
        while (manager.state.value.running) {
          notifications.notify(NOTIFICATION_ID, notification(manager.state.value))
          delay(1_000L)
        }
        ServiceCompat.stopForeground(this@SubtitleGenerationBackgroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
      }
    return START_NOT_STICKY
  }

  /** Android 15 limits how long a dataSync service may run. */
  override fun onTimeout(
    startId: Int,
    fgsType: Int,
  ) {
    manager.cancel()
    stopSelf()
  }

  override fun onDestroy() {
    scope.cancel()
    wakeLock?.takeIf { it.isHeld }?.release()
    super.onDestroy()
  }

  private fun acquireWakeLock() {
    if (wakeLock?.isHeld == true) return
    wakeLock =
      getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mpvrx:subtitle-generation")
        .apply { acquire(MAX_WAKE_LOCK_MS) }
  }

  private fun notification(state: SubtitleGenerationState) =
    NotificationCompat
      .Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentTitle(getString(R.string.subtitle_generation_notification_title, state.title))
      .setContentText(state.stage)
      .setProgress(100, (state.progress * 100).toInt(), false)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        getString(android.R.string.cancel),
        PendingIntent.getService(
          this,
          0,
          Intent(this, SubtitleGenerationBackgroundService::class.java).setAction(ACTION_CANCEL),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ),
      ).build()

  private fun createChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    getSystemService(NotificationManager::class.java).createNotificationChannel(
      NotificationChannel(
        CHANNEL_ID,
        getString(R.string.subtitle_generation_channel),
        NotificationManager.IMPORTANCE_LOW,
      ),
    )
  }

  companion object {
    private const val CHANNEL_ID = "ai_subtitle_generation"
    private const val NOTIFICATION_ID = 7_420
    private const val ACTION_CANCEL = "app.gyrolet.mpvrx.action.CANCEL_SUBTITLE_GENERATION"
    private const val MAX_WAKE_LOCK_MS = 6L * 60 * 60 * 1000

    /** Returns false if Android refused to start the service. */
    fun start(
      context: Context,
      mediaSource: String,
    ): Boolean {
      val intent = Intent(context, SubtitleGenerationBackgroundService::class.java)
      val uri = Uri.parse(mediaSource)
      if (uri.scheme == "content") {
        // Holds the read permission for as long as the service runs, even after the player closes.
        val granted =
          Intent(intent)
            .apply {
              clipData = ClipData.newRawUri("media", uri)
              addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        if (runCatching { ContextCompat.startForegroundService(context, granted) }.isSuccess) return true
      }
      return runCatching { ContextCompat.startForegroundService(context, intent) }.isSuccess
    }
  }
}
