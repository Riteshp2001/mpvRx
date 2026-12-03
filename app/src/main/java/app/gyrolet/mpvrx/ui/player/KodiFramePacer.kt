// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Choreographer
import org.xbmc.kodi.Main
import java.lang.reflect.Field
import java.lang.reflect.Method
import kotlin.concurrent.thread

/**
 * Keeps Kodi's main loop running in the `:kodi` engine process while its vsync is missing.
 *
 * Kodi's main thread carries out play, pause, seek and the player state queries between frames,
 * and after each frame it waits for the next Choreographer vsync of its process, for up to a second.
 * The engine process has no window: with the screen off, or a system that slows or stops vsync for
 * windowless processes, Kodi then took about a second for each command, so playing and pausing lagged
 * by seconds. While vsync is missing, this gives Kodi the frame signal at 60 Hz.
 */
internal object KodiFramePacer {
  private const val TAG = "KodiFramePacer"
  private const val FRAME_MS = 16L
  private const val CHECK_MS = 50L

  /** Vsync slower than this counts as missing; frame rates Android lowers to 20 Hz are left alone. */
  private const val STALE_NANOS = 60_000_000L

  @Volatile private var lastVsyncNanos = 0L
  private var started = false

  /** Engine process only: libkodi.so delivers frames through [Main]. */
  @Synchronized
  fun start() {
    if (started) return
    started = true
    val frame: Method
    val frameCallbacks: Field
    try {
      frame = Main::class.java.getDeclaredMethod("_doFrame", Long::class.javaPrimitiveType).apply { isAccessible = true }
      frameCallbacks = Main::class.java.getDeclaredField("mFrameCallbacks").apply { isAccessible = true }
    } catch (e: ReflectiveOperationException) {
      Log.w(TAG, "Kodi's frame callback is unavailable; Kodi follows vsync only", e)
      return
    }
    Handler(Looper.getMainLooper()).post(::watchVsync)
    thread(name = TAG, isDaemon = true) { pace(frame, frameCallbacks) }
  }

  /** Records this process's vsync, which Kodi's own frame callback receives on the same thread. */
  private fun watchVsync() {
    val choreographer = Choreographer.getInstance()
    choreographer.postFrameCallback(
      object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
          lastVsyncNanos = System.nanoTime()
          choreographer.postFrameCallback(this)
        }
      },
    )
  }

  private fun pace(frame: Method, frameCallbacks: Field) {
    Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
    var logged = false
    try {
      while (true) {
        val host = Main.MainActivity
        val now = System.nanoTime()
        // Kodi turns its frame callbacks on once it runs, and off when it quits; it asks for its
        // window once its application object exists.
        val missing =
          host != null && host.isGuiCreated && frameCallbacks.getBoolean(host) && now - lastVsyncNanos > STALE_NANOS
        if (missing) {
          if (!logged) Log.d(TAG, "Vsync missing; pacing Kodi's frames while it is")
          logged = true
          frame.invoke(host, now)
        }
        Thread.sleep(if (missing) FRAME_MS else CHECK_MS)
      }
    } catch (e: ReflectiveOperationException) {
      Log.e(TAG, "Cannot signal Kodi's frames; Kodi follows vsync only", e)
    } catch (_: InterruptedException) {
    }
  }
}
