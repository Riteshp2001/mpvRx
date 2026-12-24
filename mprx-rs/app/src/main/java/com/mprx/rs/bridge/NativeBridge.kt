package com.mprx.rs.bridge

import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Player events emitted by the Rust core (mirrors core/src/events.rs).
 * Kotlin never polls mpv (PLAN.md §5.2).
 */
sealed class PlayerEvent {
    data class Time(val posMs: Long, val durationMs: Long) : PlayerEvent()
    data class Paused(val value: Boolean) : PlayerEvent()
    data class SpeedChanged(val value: Double) : PlayerEvent()
    data object FileLoaded : PlayerEvent()
    data class Ended(val reason: String) : PlayerEvent()
    data object SeekStarted : PlayerEvent()
    data object PlaybackRestart : PlayerEvent()
    data object RenderUpdate : PlayerEvent()
    data class Error(val message: String) : PlayerEvent()

    companion object {
        fun fromJson(json: String): PlayerEvent? = runCatching {
            val o = JSONObject(json)
            when (o.getString("type")) {
                "time" -> Time(o.getLong("pos_ms"), o.getLong("duration_ms"))
                "paused" -> Paused(o.getBoolean("value"))
                "speedChanged" -> SpeedChanged(o.getDouble("value"))
                "fileLoaded" -> FileLoaded
                "ended" -> Ended(o.getString("reason"))
                "seekStarted" -> SeekStarted
                "playbackRestart" -> PlaybackRestart
                "renderUpdate" -> RenderUpdate
                "error" -> Error(o.getString("message"))
                else -> null
            }
        }.getOrNull()
    }
}

/**
 * Thin bridge to the Rust core (raw JNI — see core/src/jni.rs and the
 * decision log). This layer holds NO logic: it loads the library, forwards
 * native calls and fans events out to listeners on the main thread
 * (NFR-MAINT-03).
 */
object NativeBridge {

    @Volatile
    private var libraryLoaded = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<(PlayerEvent) -> Unit>()

    @JvmStatic
    fun ensureLoaded() {
        if (!libraryLoaded) {
            System.loadLibrary("mprx_core")
            libraryLoaded = true
        }
    }

    fun addListener(listener: (PlayerEvent) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (PlayerEvent) -> Unit) {
        listeners.remove(listener)
    }

    /**
     * Called from the Rust event dispatcher thread. Entry point referenced
     * by the core; must stay public with signature (String)V.
     */
    fun onEvent(json: String) {
        val event = PlayerEvent.fromJson(json) ?: return
        mainHandler.post {
            listeners.forEach { it(event) }
        }
    }

    // ---- lifecycle ---------------------------------------------------------

    fun init(filesDir: String): Boolean {
        ensureLoaded()
        return nativeInit(filesDir, this)
    }

    // ---- native surface (implemented in core/src/jni.rs) --------------------

    external fun nativeInit(filesDir: String, callback: Any): Boolean
    external fun nativePing(): String
    external fun nativeCreatePlayer(): Boolean
    external fun nativeInitRender(): Boolean
    external fun nativeDestroyPlayer()
    external fun nativePlay(uri: String, title: String)
    external fun nativeStop()
    external fun nativeSetPaused(paused: Boolean)
    external fun nativeSeek(ms: Long, relative: Boolean)
    external fun nativeSetSpeed(speed: Double)
    external fun nativeSetVolume(volume: Double)
    external fun nativeCommand(argsJson: String)
    external fun nativeGetString(key: String): String?
    external fun nativeSetString(key: String, value: String)
    external fun nativeSetFlag(key: String, value: Boolean)
    external fun nativeSetDouble(key: String, value: Double)
    external fun nativeGetDouble(key: String): Double
    external fun nativeTracksJson(): String
    external fun nativeRender(width: Int, height: Int, fbo: Int, flipY: Boolean)
    external fun nativeSetSetting(key: String, value: String)
    external fun nativeGetSetting(key: String): String?
    external fun nativeRemoveSetting(key: String)
    external fun nativeSavePosition(uri: String, posMs: Long, durationMs: Long)
    external fun nativeGetPosition(uri: String): String?
    external fun nativeListPositions(limit: Long): String?
    external fun nativeAddBookmark(uri: String, timeMs: Long, label: String?): Long
    external fun nativeListBookmarks(uri: String): String?
    external fun nativeRemoveBookmark(id: Long)
    external fun nativeRenameBookmark(id: Long, label: String)
    external fun nativeSetPin(uri: String, label: String?, on: Boolean)
    external fun nativeListPins(): String?
    external fun nativeSetWatched(uri: String, on: Boolean)
    external fun nativeIsWatched(uri: String): Boolean
    external fun nativeBrowserBuild(nodesJson: String, pinnedJson: String, sortMode: String): String?

    // ---- convenience helpers (still logic-free marshalling) ------------------

    fun command(vararg args: String) = nativeCommand(org.json.JSONArray(args).toString())

    /** Gets a double property, or null when unavailable. */
    fun getDoubleOrNull(key: String): Double? {
        val v = nativeGetDouble(key)
        return if (v.isNaN()) null else v
    }

    init {
        // Loading happens lazily in init(); keep constructor empty.
        Log.d("mprx_ui", "NativeBridge object created")
    }
}
