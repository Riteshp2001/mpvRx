/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.presentation.crash

import android.content.Context
import android.os.SystemClock
import android.view.Choreographer
import android.view.WindowManager
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** Optional frame and navigation events use the normal app log and its retention limit. */
object UiDiagnostics {
  private const val TAG = "UiDiag"
  private const val SUMMARY_INTERVAL_MS = 10_000L
  private const val STALL_LOG_INTERVAL_MS = 250L
  private var enabled = false
  private var refreshRateHz = 60f

  // Frame/screen counters are only touched on the main thread (frame callback and the hooks).
  private var startedActivities = 0
  private var lastBackgroundElapsedMs: Long? = null
  private var lastFrameNanos = 0L
  private val windows = linkedMapOf<String, FrameStats>()
  private val screen = FrameStats()
  private var lastSummaryElapsedMs = 0L
  private var lastStallLogElapsedMs = 0L
  private var currentScreen: String? = null
  private var screenActivity: String? = null
  private var sheetActivity: String? = null
  private var currentSheet: String? = null
  private var currentActivity: String? = null
  private var screenEnteredElapsedMs = 0L
  private var sheetEnteredElapsedMs = 0L

  private val frameCallback =
    object : Choreographer.FrameCallback {
      override fun doFrame(frameTimeNanos: Long) {
        if (!enabled || startedActivities == 0) return
        onFrame(frameTimeNanos)
        if (enabled) Choreographer.getInstance().postFrameCallback(this)
      }
    }

  fun init(
    context: Context,
    scope: CoroutineScope,
    preferences: AdvancedPreferences,
  ) {
    // Remove the obsolete duplicate log left by previous versions.
    scope.launch(Dispatchers.IO) {
      try {
        File(context.filesDir, "ui-diagnostics.log").delete()
      } catch (_: SecurityException) {
        // Cleanup is best effort; diagnostics must still initialize.
      }
    }
    refreshRateHz =
      runCatching {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.refreshRate
      }.getOrNull()?.takeIf { it > 0f } ?: 60f
    scope.launch(Dispatchers.Main.immediate) {
      preferences.uiDiagnosticsEnabled
        .changes()
        .distinctUntilChanged()
        .collect { setEnabled(it) }
    }
  }

  fun onActivityStarted(name: String) {
    currentActivity = name
    startedActivities++
    if (!enabled) return
    if (startedActivities == 1) {
      startFrames()
      val idleMs = lastBackgroundElapsedMs?.let { SystemClock.elapsedRealtime() - it }
      logEvent("ACTIVITY_START name=$name idleMs=${idleMs ?: "cold"}")
    } else {
      logEvent("ACTIVITY_START name=$name")
    }
  }

  fun onActivityStopped(name: String) {
    if (currentActivity == name) currentActivity = null
    startedActivities = (startedActivities - 1).coerceAtLeast(0)
    if (startedActivities == 0) lastBackgroundElapsedMs = SystemClock.elapsedRealtime()
    if (!enabled) return
    if (startedActivities == 0) {
      Choreographer.getInstance().removeFrameCallback(frameCallback)
      flushSummaries()
    }
    logEvent("ACTIVITY_STOP name=$name")
  }

  fun onActivityResumed(name: String) {
    currentActivity = name
    if (!enabled) return
    logEvent("ACTIVITY_RESUME name=$name")
  }

  fun onActivityPaused(name: String) {
    if (!enabled) return
    logEvent("ACTIVITY_PAUSE name=$name")
  }

  fun onScreenEntered(name: String) {
    currentScreen = name
    screenActivity = currentActivity
    if (!enabled) return
    screenEnteredElapsedMs = SystemClock.elapsedRealtime()
    screen.reset()
    logEvent("SCREEN_ENTER name=$name")
  }

  fun onScreenExited(name: String) {
    if (currentScreen != name) return
    currentScreen = null
    screenActivity = null
    if (!enabled) return
    val visibleMs = SystemClock.elapsedRealtime() - screenEnteredElapsedMs
    logEvent("SCREEN_EXIT name=$name visibleMs=$visibleMs $screen")
  }

  fun onSheetEntered(name: String) {
    sheetActivity = currentActivity
    currentSheet = name
    if (!enabled) return
    sheetEnteredElapsedMs = SystemClock.elapsedRealtime()
    logEvent("SHEET_ENTER name=$name")
  }

  fun onSheetExited(name: String) {
    if (currentSheet != name) return
    currentSheet = null
    if (!enabled) return
    val visibleMs = SystemClock.elapsedRealtime() - sheetEnteredElapsedMs
    logEvent("SHEET_EXIT name=$name visibleMs=$visibleMs")
  }

  private fun setEnabled(on: Boolean) {
    if (on == enabled) return
    enabled = on
    if (on) {
      windows.clear()
      screen.reset()
      screenEnteredElapsedMs = SystemClock.elapsedRealtime()
      sheetEnteredElapsedMs = screenEnteredElapsedMs
      if (startedActivities > 0) startFrames()
      logEvent(
        "DIAG_START version=${BuildConfig.VERSION_NAME}(${BuildConfig.GIT_SHA}) " +
          "refreshHz=$refreshRateHz",
      )
    } else {
      Choreographer.getInstance().removeFrameCallback(frameCallback)
      flushSummaries()
      logEvent("DIAG_STOP")
    }
  }

  private fun startFrames() {
    windows.clear()
    screen.reset()
    lastFrameNanos = 0L
    lastStallLogElapsedMs = 0L
    lastSummaryElapsedMs = SystemClock.elapsedRealtime()
    Choreographer.getInstance().postFrameCallback(frameCallback)
  }

  private fun onFrame(frameTimeNanos: Long) {
    val previous = lastFrameNanos
    lastFrameNanos = frameTimeNanos
    if (previous == 0L) return
    val frameMs = (frameTimeNanos - previous) / 1_000_000.0
    if (frameMs <= 0.0 || frameMs > 10_000.0) return
    val vsyncMs = 1000.0 / refreshRateHz
    val jank = frameMs > vsyncMs * 2
    val stall = frameMs > maxOf(50.0, vsyncMs * 4)
    windows.getOrPut(where()) { FrameStats() }.record(frameMs, jank, stall)
    if (currentScreen != null && screenActivity == currentActivity && where() == currentScreen) {
      screen.record(frameMs, jank, stall)
    }
    val now = SystemClock.elapsedRealtime()
    if (stall) {
      if (now - lastStallLogElapsedMs >= STALL_LOG_INTERVAL_MS) {
        lastStallLogElapsedMs = now
        logEvent("STALL where=${where()} frameMs=${formatMs(frameMs)}")
      }
    }
    if (now - lastSummaryElapsedMs >= SUMMARY_INTERVAL_MS) {
      lastSummaryElapsedMs = now
      flushSummaries()
    }
  }

  private fun where(): String =
    currentSheet.takeIf { sheetActivity == currentActivity }
      ?: (currentScreen.takeIf { screenActivity == currentActivity })
      ?: currentActivity
      ?: "unknown"

  private fun flushSummaries() {
    for ((name, stats) in windows) {
      logEvent("summary where=$name $stats refreshHz=$refreshRateHz")
    }
    windows.clear()
  }

  private class FrameStats {
    private var frames = 0L
    private var jank = 0L
    private var stalls = 0L
    private var maxMs = 0.0

    fun record(
      frameMs: Double,
      isJank: Boolean,
      isStall: Boolean,
    ) {
      frames++
      if (isJank) jank++
      if (isStall) stalls++
      maxMs = maxOf(maxMs, frameMs)
    }

    fun reset() {
      frames = 0
      jank = 0
      stalls = 0
      maxMs = 0.0
    }

    override fun toString(): String = "frames=$frames jank=$jank stalls=$stalls maxFrameMs=${formatMs(maxMs)}"
  }

  private fun formatMs(value: Double): String = String.format(Locale.US, "%.1f", value)

  private fun logEvent(event: String) {
    Log.i(TAG, event)
  }
}
