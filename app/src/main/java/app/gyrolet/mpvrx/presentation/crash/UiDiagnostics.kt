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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * UI/animation diagnostics (#1230), kept in this one file so it can be removed whole: the only
 * hooks are [init] from App, the screen enter/exit calls from the navigation host, the sheet
 * enter/exit calls from the two sheet hosts, the activity calls from App's lifecycle callbacks,
 * the Advanced-settings toggle, and the export append in the debug-log text builder. Every hook
 * is a no-op unless the feature runs.
 *
 * It runs in every build, but only while the Advanced-settings toggle is on AND verbose logging
 * is on — the combination is re-evaluated whenever either preference changes. While running it
 * records screen/activity/sheet open and close, per-screen visible time and frame counts, stalls,
 * and periodic summaries to its own log file (`ui-diagnostics.log` in filesDir, size-capped) and
 * mirrors the same lines through [Log] under the `UiDiag` tag, so they also appear in the in-app
 * log viewer and crash reports. The debug-log export appends the diagnostic file's tail alongside
 * the app log.
 */
object UiDiagnostics {
  private const val TAG = "UiDiag"
  private const val FILE_NAME = "ui-diagnostics.log"
  private const val MAX_FILE_BYTES = 1024 * 1024L
  private const val KEEP_BYTES = 512 * 1024L
  private const val SUMMARY_INTERVAL_MS = 10_000L
  private const val STALL_LOG_INTERVAL_MS = 250L
  private const val DRAIN_INTERVAL_MS = 2_000L

  private lateinit var applicationScope: CoroutineScope
  private val pending = ConcurrentLinkedQueue<String>()
  private val timeFormat =
    ThreadLocal.withInitial { SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT) }

  @Volatile private var enabled = false
  private var appContext: Context? = null
  private var drainJob: Job? = null
  private var refreshRateHz = 60f

  // Frame/screen counters are only touched on the main thread (frame callback and the hooks).
  private var startedActivities = 0
  private var lastFrameNanos = 0L
  private val window = FrameStats()
  private val screen = FrameStats()
  private var lastSummaryElapsedMs = 0L
  private var lastStallLogElapsedMs = 0L
  private var currentScreen: String? = null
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
    applicationScope = scope
    appContext = context.applicationContext
    refreshRateHz =
      runCatching {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.refreshRate
      }.getOrNull()?.takeIf { it > 0f } ?: 60f
    scope.launch(Dispatchers.Main.immediate) {
      combine(
        preferences.uiDiagnosticsEnabled.changes(),
        preferences.verboseLogging.changes(),
      ) { diagnosticsOn, verboseOn -> diagnosticsOn && verboseOn }
        .distinctUntilChanged()
        .collect { setEnabled(it, scope) }
    }
  }

  fun onActivityStarted(name: String) {
    startedActivities++
    if (!enabled) return
    if (startedActivities == 1) startFrames()
    currentActivity = name
    logEvent("ACTIVITY_START name=$name")
  }

  fun onActivityStopped(name: String) {
    startedActivities = (startedActivities - 1).coerceAtLeast(0)
    if (!enabled) return
    if (startedActivities == 0) Choreographer.getInstance().removeFrameCallback(frameCallback)
    if (currentActivity == name) currentActivity = null
    logEvent("ACTIVITY_STOP name=$name")
  }

  fun onActivityResumed(name: String) {
    if (!enabled) return
    currentActivity = name
    logEvent("ACTIVITY_RESUME name=$name")
  }

  fun onActivityPaused(name: String) {
    if (!enabled) return
    logEvent("ACTIVITY_PAUSE name=$name")
  }

  fun onScreenEntered(name: String) {
    if (!enabled) return
    currentScreen = name
    screenEnteredElapsedMs = SystemClock.elapsedRealtime()
    screen.reset()
    logEvent("SCREEN_ENTER name=$name")
  }

  fun onScreenExited(name: String) {
    if (!enabled || currentScreen != name) return
    val visibleMs = SystemClock.elapsedRealtime() - screenEnteredElapsedMs
    logEvent("SCREEN_EXIT name=$name visibleMs=$visibleMs $screen")
    currentScreen = null
  }

  fun onSheetEntered(name: String) {
    if (!enabled) return
    currentSheet = name
    sheetEnteredElapsedMs = SystemClock.elapsedRealtime()
    logEvent("SHEET_ENTER name=$name")
  }

  fun onSheetExited(name: String) {
    if (!enabled || currentSheet != name) return
    val visibleMs = SystemClock.elapsedRealtime() - sheetEnteredElapsedMs
    logEvent("SHEET_EXIT name=$name visibleMs=$visibleMs")
    currentSheet = null
  }

  /** The diagnostic log's tail, for the debug-log export. Call from an IO thread. */
  @Synchronized
  fun diagnosticsText(maxBytes: Int): String {
    drain()
    val context = appContext ?: return ""
    val file = File(context.filesDir, FILE_NAME)
    if (!file.isFile) return ""
    return runCatching { file.readBytes().logTail(maxBytes).decodeToString() }.getOrDefault("")
  }

  fun clear() {
    if (appContext == null) return
    // Empty strings mark a clear in the same queue as writes, including during export.
    pending.add("")
    applicationScope.launch(Dispatchers.IO) { drain() }
  }

  private fun setEnabled(
    on: Boolean,
    scope: CoroutineScope,
  ) {
    if (on == enabled) return
    enabled = on
    if (on) {
      window.reset()
      if (startedActivities > 0) startFrames()
      drainJob =
        scope.launch(Dispatchers.IO) {
          while (isActive) {
            delay(DRAIN_INTERVAL_MS)
            drain()
          }
        }
      logEvent(
        "DIAG_START version=${BuildConfig.VERSION_NAME}(${BuildConfig.GIT_SHA}) " +
          "refreshHz=$refreshRateHz verbose=on",
      )
    } else {
      Choreographer.getInstance().removeFrameCallback(frameCallback)
      logEvent("DIAG_STOP ${summaryLine("summary")}")
      currentScreen = null
      currentSheet = null
      currentActivity = null
      drainJob?.cancel()
      drainJob = null
      scope.launch(Dispatchers.IO) { drain() }
    }
  }

  private fun startFrames() {
    lastFrameNanos = 0L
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
    window.record(frameMs, jank, stall)
    if (currentScreen != null) screen.record(frameMs, jank, stall)
    val now = SystemClock.elapsedRealtime()
    if (stall) {
      if (now - lastStallLogElapsedMs >= STALL_LOG_INTERVAL_MS) {
        lastStallLogElapsedMs = now
        logEvent("STALL where=${where()} frameMs=${formatMs(frameMs)}")
      }
    }
    if (now - lastSummaryElapsedMs >= SUMMARY_INTERVAL_MS) {
      lastSummaryElapsedMs = now
      logEvent(summaryLine("summary"))
      window.reset()
    }
  }

  private fun where(): String = currentSheet ?: currentScreen ?: currentActivity ?: "unknown"

  private fun summaryLine(kind: String): String =
    "$kind where=${where()} $window refreshHz=$refreshRateHz"

  private class FrameStats {
    private var frames = 0L
    private var jank = 0L
    private var stalls = 0L
    private var maxMs = 0.0

    fun record(frameMs: Double, isJank: Boolean, isStall: Boolean) {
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

    override fun toString(): String =
      "frames=$frames jank=$jank stalls=$stalls maxFrameMs=${formatMs(maxMs)}"
  }

  private fun formatMs(value: Double): String = String.format(Locale.US, "%.1f", value)

  private fun logEvent(event: String) {
    val line = "${timeFormat.get()!!.format(Date())} $TAG: $event"
    pending.add(line)
    Log.i(TAG, event)
  }

  @Synchronized
  private fun drain() {
    val context = appContext ?: return
    if (pending.isEmpty()) return
    val file = File(context.filesDir, FILE_NAME)
    val lines = StringBuilder()
    var clear = false
    while (true) {
      val line = pending.poll() ?: break
      if (line.isEmpty()) {
        clear = true
        lines.clear()
      } else {
        lines.appendLine(line)
      }
    }
    runCatching {
      if (clear) file.writeText(lines.toString()) else file.appendText(lines.toString())
      if (file.length() > MAX_FILE_BYTES) {
        file.writeBytes(file.readBytes().logTail(KEEP_BYTES.toInt()))
      }
    }
  }
}

// Keep complete UTF-8 lines within the byte budget, even for non-ASCII titles.
internal fun ByteArray.logTail(maxBytes: Int): ByteArray {
  if (size <= maxBytes) return this
  var start = size - maxBytes.coerceAtLeast(0)
  while (start < size && this[start - 1] != '\n'.code.toByte()) start++
  return copyOfRange(start, size)
}
