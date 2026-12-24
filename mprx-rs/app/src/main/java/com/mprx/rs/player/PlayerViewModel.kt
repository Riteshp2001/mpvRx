package com.mprx.rs.player

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.mprx.rs.bridge.NativeBridge
import com.mprx.rs.bridge.PlayerEvent
import com.mprx.rs.media.MediaNode
import com.mprx.rs.orientation.OrientationMode
import org.json.JSONArray
import org.json.JSONObject

/**
 * Player UI state holder. All engine state flows in from Rust events;
 * this class only renders decisions (pause state, overlays) and marshals
 * control calls back into the core.
 */
class PlayerViewModel(private val context: Context) {

    data class Track(
        val id: Long,
        val type: String,
        val title: String?,
        val lang: String?,
        val selected: Boolean,
    )

    /** Current play queue (folder listing order). */
    var queue: List<MediaNode> = emptyList()
        private set
    var queueIndex: Int = -1
        private set

    val currentUri: String? get() = queue.getOrNull(queueIndex)?.uri

    // ---- observable state (read by the composable, written from events) ----
    @Volatile var posMs: Long = 0
        private set
    @Volatile var durationMs: Long = 0
        private set
    @Volatile var paused: Boolean = false
        private set
    @Volatile var speed: Double = 1.0
        private set
    @Volatile var fileLoaded: Boolean = false
        private set
    @Volatile var tracks: List<Track> = emptyList()
        private set
    @Volatile var orientationMode: OrientationMode = OrientationMode.FREE
        private set

    /** Holder keeping the content fd open while mpv reads `fd://N`. */
    private var openPfd: ParcelFileDescriptor? = null

    private val listener: (PlayerEvent) -> Unit = { event -> onEvent(event) }

    // -- callbacks the screen registers -------------------------------------

    /** Notifies the GL surface when a new frame is ready. */
    var onRenderUpdate: (() -> Unit)? = null

    /** Notifies the screen when playback of the current file ended. */
    var onEnded: ((reason: String) -> Unit)? = null

    /** Notifies the screen when file finished loading (e.g. to seek-resume). */
    var onFileLoaded: (() -> Unit)? = null

    var stateChanged: (() -> Unit)? = null

    fun attach() {
        NativeBridge.addListener(listener)
    }

    fun detach() {
        NativeBridge.removeListener(listener)
    }

    private fun onEvent(event: PlayerEvent) {
        when (event) {
            is PlayerEvent.Time -> {
                posMs = event.posMs
                durationMs = event.durationMs
            }
            is PlayerEvent.Paused -> paused = event.value
            is PlayerEvent.SpeedChanged -> speed = event.value
            is PlayerEvent.FileLoaded -> {
                fileLoaded = true
                refreshTracks()
                resumeIfSaved()
                onFileLoaded?.invoke()
            }
            is PlayerEvent.Ended -> {
                if (event.reason == "eof") {
                    moveToNext()
                } else {
                    onEnded?.invoke(event.reason)
                }
            }
            is PlayerEvent.RenderUpdate -> onRenderUpdate?.invoke()
            is PlayerEvent.SeekStarted,
            is PlayerEvent.PlaybackRestart,
            is PlayerEvent.Error,
            -> Unit
        }
        stateChanged?.invoke()
    }

    // ---- open / close --------------------------------------------------------

    /** Opens a queue at [index] and starts playback. */
    fun open(queue: List<MediaNode>, index: Int, activity: Activity? = null) {
        this.queue = queue
        this.queueIndex = index
        NativeBridge.nativeCreatePlayer()
        playCurrent(activity)
    }

    private fun playCurrent(activity: Activity? = null) {
        val node = queue.getOrNull(queueIndex) ?: return
        openPfd?.close()
        openPfd = null

        val (path, pfd) = resolvePlayPath(node.uri)
        openPfd = pfd

        // Per-video orientation (FR-OR-02).
        orientationMode = OrientationMode.fromName(
            NativeBridge.nativeGetSetting("orientation:${node.uri}"),
        )
        activity?.let { orientationMode.apply(it) }

        NativeBridge.nativePlay(path, node.name)
        com.mprx.rs.playback.PlaybackService.start(context, node.name)
    }

    /** content:// URIs are unopenable by ffmpeg; play through a kept-open fd. */
    private fun resolvePlayPath(uri: String): Pair<String, ParcelFileDescriptor?> {
        return runCatching {
            val parsed = Uri.parse(uri)
            if (parsed.scheme == "content") {
                val pfd = context.contentResolver.openFileDescriptor(parsed, "r")
                    ?: return "file:///dev/null" to null
                "fd://${pfd.fd}" to pfd
            } else {
                uri to null
            }
        }.getOrElse { e ->
            Log.e("mprx_ui", "resolvePlayPath failed for $uri: $e")
            "file:///dev/null" to null
        }
    }

    /** Resumes the saved position, if any (NFR-REL-01). */
    private fun resumeIfSaved() {
        val uri = currentUri ?: return
        val json = NativeBridge.nativeGetPosition(uri) ?: return
        val o = JSONObject(json)
        if (o.isNull("posMs")) return
        val pos = o.getLong("posMs")
        val dur = o.optLong("durationMs", 0)
        if (pos > 5_000 && (dur <= 0 || pos < dur - 10_000)) {
            NativeBridge.nativeSeek(pos, false)
        }
    }

    /** Saves the current position (called on pause/close; Rust autosaves 5s). */
    fun savePositionNow() {
        val uri = currentUri ?: return
        if (posMs > 0) {
            NativeBridge.nativeSavePosition(uri, posMs, durationMs)
        }
    }

    fun close(activity: Activity? = null) {
        savePositionNow()
        NativeBridge.nativeStop()
        com.mprx.rs.playback.PlaybackService.stop(context)
        openPfd?.close()
        openPfd = null
        activity?.let {
            it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // ---- queue navigation -------------------------------------------------------

    fun moveToNext(auto: Boolean = true) {
        if (queueIndex + 1 < queue.size) {
            queueIndex++
            playCurrent()
        } else if (auto) {
            onEnded?.invoke("eof")
        }
    }

    fun moveToPrevious() {
        if (queueIndex - 1 >= 0) {
            queueIndex--
            playCurrent()
        }
    }

    fun playIndex(index: Int) {
        if (index in queue.indices) {
            queueIndex = index
            playCurrent()
        }
    }

    // ---- controls -------------------------------------------------------------

    fun togglePause() = NativeBridge.nativeSetPaused(!paused)

    fun seekRelative(ms: Long) = NativeBridge.nativeSeek(ms, true)

    fun seekTo(ms: Long) = NativeBridge.nativeSeek(ms, false)

    fun setSpeed(v: Double) = NativeBridge.nativeSetSpeed(v)

    fun setVolume(v: Double) = NativeBridge.nativeSetVolume(v)

    fun getVolume(): Double = NativeBridge.getDoubleOrNull("volume") ?: 100.0

    fun setSubtitleTrack(id: Long?) {
        // id null == explicit OFF (FR-SB-08, always reachable in one step).
        NativeBridge.nativeSetFlag("sub-visibility", id != null)
        if (id != null) NativeBridge.nativeSetString("sid", id.toString())
    }

    fun setAudioTrack(id: Long) = NativeBridge.nativeSetString("aid", id.toString())

    fun cycleAspect(): String {
        // Fit → Stretch → Crop (FR-PL-08).
        val keepAspect = NativeBridge.getDoubleOrNull("keepaspect")
        val panscan = NativeBridge.getDoubleOrNull("panscan") ?: 0.0
        return if (keepAspect == 1.0 && panscan == 0.0) {
            NativeBridge.nativeSetFlag("keepaspect", false)
            NativeBridge.nativeSetDouble("panscan", 0.0)
            "Stretch"
        } else if (keepAspect == 1.0) {
            NativeBridge.nativeSetFlag("keepaspect", true)
            NativeBridge.nativeSetDouble("panscan", 1.0)
            "Crop"
        } else {
            NativeBridge.nativeSetFlag("keepaspect", true)
            NativeBridge.nativeSetDouble("panscan", 0.0)
            "Fit"
        }
    }

    fun setZoom(scale: Float, panX: Float, panY: Float) {
        // video-zoom is log2 of the scale factor; pan in normalized units.
        val z = (Math.log(Math.max(scale.toDouble(), 1e-3).toDouble()) / Math.log(2.0)).coerceIn(-1.0, 3.0)
        NativeBridge.nativeSetDouble("video-zoom", z)
        NativeBridge.nativeSetDouble("video-pan-x", panX.toDouble())
        NativeBridge.nativeSetDouble("video-pan-y", panY.toDouble())
    }

    fun frameStep(backward: Boolean) = NativeBridge.command(if (backward) "frame-backstep" else "frame-step")

    fun setAbLoop(a: Double?, b: Double?) {
        a?.let { NativeBridge.nativeSetDouble("ab-loop-a", it) }
            ?: NativeBridge.nativeSetString("ab-loop-a", "no")
        b?.let { NativeBridge.nativeSetDouble("ab-loop-b", it) }
            ?: NativeBridge.nativeSetString("ab-loop-b", "no")
    }

    fun addBookmark(label: String?): Boolean {
        val uri = currentUri ?: return false
        return NativeBridge.nativeAddBookmark(uri, posMs, label) >= 0
    }

    fun listBookmarks(): List<Pair<Long, Long>> {
        val uri = currentUri ?: return emptyList()
        val json = NativeBridge.nativeListBookmarks(uri) ?: return emptyList()
        val arr = JSONArray(json)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(Pair(o.getLong("id"), o.getLong("timeMs")))
            }
        }
    }

    fun removeBookmark(id: Long) = NativeBridge.nativeRemoveBookmark(id)

    fun cycleOrientation(activity: Activity) {
        val next = OrientationMode.entries[
            (orientationMode.ordinal + 1) % OrientationMode.entries.size,
        ]
        setOrientation(activity, next)
    }

    fun setOrientation(activity: Activity, mode: OrientationMode) {
        orientationMode = mode
        currentUri?.let { NativeBridge.nativeSetSetting("orientation:$it", mode.name) }
        mode.apply(activity)
        stateChanged?.invoke()
    }

    private fun refreshTracks() {
        tracks = runCatching {
            val arr = JSONArray(NativeBridge.nativeTracksJson())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        Track(
                            id = o.getLong("id"),
                            type = o.getString("type"),
                            title = o.optString("title").ifEmpty { null },
                            lang = o.optString("lang").ifEmpty { null },
                            selected = o.optBoolean("selected"),
                        ),
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    /** Portrait/landscape per PRD §6.4 (drives layout density decisions). */
    fun isLandscape(context: Context): Boolean =
        context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
}
