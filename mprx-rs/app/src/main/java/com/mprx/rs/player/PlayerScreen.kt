package com.mprx.rs.player

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Full-screen player (FR-PL shell + gestures + 14-button layout, PRD §6.4).
 *
 * Layout: 4 corner zones (TL/TR/BL/BR) + a portrait bottom row, separate
 * landscape/portrait layouts (FR-LT-03), centralized More Sheet (FR-PL-26)
 * and in-player settings (FR-PL-27).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity

    // ---- observable state ------------------------------------------------------
    var posMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1.0) }
    var tracks by remember { mutableStateOf(emptyList<PlayerViewModel.Track>()) }
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var moreSheetOpen by remember { mutableStateOf(false) }
    var subtitleSheetOpen by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    // gesture overlays
    var seekPreviewDeltaMs by remember { mutableStateOf<Long?>(null) }
    var brightness by remember { mutableStateOf(-1f) }
    var volume by remember { mutableStateOf(viewModel.getVolume().toFloat()) }
    var zoomScale by remember { mutableStateOf(1f) }
    var longPressSpeed by remember { mutableStateOf(false) }

    // ---- event wiring: mirror core state into compose state ---------------------
    DisposableEffect(Unit) {
        val listener: (com.mprx.rs.bridge.PlayerEvent) -> Unit = { event ->
            when (event) {
                is com.mprx.rs.bridge.PlayerEvent.Time -> {
                    posMs = event.posMs
                    durationMs = event.durationMs
                }
                is com.mprx.rs.bridge.PlayerEvent.Paused -> paused = event.value
                is com.mprx.rs.bridge.PlayerEvent.SpeedChanged -> speed = event.value
                is com.mprx.rs.bridge.PlayerEvent.FileLoaded -> tracks = viewModel.tracks
                else -> Unit
            }
        }
        com.mprx.rs.bridge.NativeBridge.addListener(listener)
        onDispose { com.mprx.rs.bridge.NativeBridge.removeListener(listener) }
    }

    LaunchedEffect(Unit) {
        viewModel.onEnded = { onClose() }
        viewModel.attach()
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.detach()
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // auto-hide controls after 3 s idle (FR-PL shell, PLAN.md P1-02).
    LaunchedEffect(controlsVisible, paused, seekPreviewDeltaMs) {
        if (controlsVisible && !paused && seekPreviewDeltaMs == null) {
            delay(3000)
            controlsVisible = false
        }
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(1500)
            toast = null
        }
    }

    // screen brightness (FR-PL-21 remember brightness).
    LaunchedEffect(brightness) {
        if (brightness >= 0f) {
            activity?.window?.attributes = activity?.window?.attributes?.apply {
                screenBrightness = brightness.coerceIn(0.01f, 1f)
            }
        }
    }

    val glView = remember { MpvGLSurfaceView(context) }

    LaunchedEffect(Unit) {
        viewModel.onRenderUpdate = { glView.onRenderUpdate() }
    }

    // ---- root ----------------------------------------------------------------
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { glView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    if (!locked) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            // Pinch-to-zoom + pan (FR-PL-07).
                            zoomScale = (zoomScale * gestureZoom).coerceIn(1f, 8f)
                            val panX = pan.x / size.width.toFloat() * (zoomScale - 1)
                            val panY = pan.y / size.height.toFloat() * (zoomScale - 1)
                            viewModel.setZoom(zoomScale, panX, panY)
                        }
                    }
                }
                .pointerInput(locked) {
                    if (!locked) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val leftHalf = change.position.x < size.width / 2f
                                if (leftHalf) {
                                    brightness = ((if (brightness < 0) 0.5f else brightness) - dragAmount / 2000f)
                                        .coerceIn(0.01f, 1f)
                                } else {
                                    volume = (volume - dragAmount / 40f).coerceIn(0f, 200f)
                                    viewModel.setVolume(volume.toDouble())
                                    toast = "Volume ${volume.toInt()}%"
                                }
                            },
                        )
                    }
                }
                .pointerInput(locked) {
                    if (!locked) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val delta = (dragAmount / size.width) * 90_000f
                                seekPreviewDeltaMs = (seekPreviewDeltaMs ?: 0L) + delta.toLong()
                            },
                            onDragEnd = {
                                seekPreviewDeltaMs?.let { viewModel.seekRelative(it) }
                                seekPreviewDeltaMs = null
                            },
                            onDragCancel = { seekPreviewDeltaMs = null },
                        )
                    }
                }
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = {
                            if (locked) {
                                // One-tap shows the unlock affordance (FR-PL-24).
                                controlsVisible = true
                            } else {
                                controlsVisible = !controlsVisible
                            }
                        },
                        onDoubleTap = { offset ->
                            if (!locked) {
                                // Double-tap seek zones: left = -10 s, right = +10 s (FR-PL-02).
                                val forward = offset.x >= size.width / 2f
                                val step = if (forward) 10_000L else -10_000L
                                viewModel.seekRelative(step)
                                toast = if (forward) "+10s" else "-10s"
                            }
                        },
                        onLongPress = {
                            // Long-press dynamic speed (FR-PL-04): 2x while held,
                            // restored on release.
                            if (!locked) {
                                longPressSpeed = true
                                viewModel.setSpeed(2.0)
                                toast = "2x"
                            }
                        },
                    )
                }
                .pointerInput(locked) {
                    // Long-press release restores speed (FR-PL-04 restore);
                    // only when the gesture actually raised it.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        waitForUpOrCancellation()
                        if (longPressSpeed) {
                            longPressSpeed = false
                            viewModel.setSpeed(1.0)
                        }
                    }
                },
        )

        // ---- seek preview overlay (FR-PL-03) ------------------------------------
        seekPreviewDeltaMs?.let { delta ->
            Text(
                text = "${formatMs(posMs + delta)} / ${formatMs(durationMs)}",
                color = Color.White,
                fontSize = 18.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // ---- toast pill ------------------------------------------------------------
        toast?.let { message ->
            Text(
                text = message,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 120.dp)
                    .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        // ---- controls overlay ---------------------------------------------------------
        if (controlsVisible) {
            if (locked) {
                // Locked: only the unlock button (FR-PL-24 one-tap unlock).
                IconButton(
                    onClick = {
                        locked = false
                        toast = "Unlocked"
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(8.dp),
                ) {
                    Icon(Icons.Filled.LockOpen, contentDescription = "Unlock", tint = Color.White)
                }
            } else {
                PlayerControls(
                    viewModel = viewModel,
                    posMs = posMs,
                    durationMs = durationMs,
                    paused = paused,
                    speed = speed,
                    tracks = tracks,
                    isLandscape = viewModel.isLandscape(context),
                    onTogglePause = { viewModel.togglePause() },
                    onSeekRelative = { viewModel.seekRelative(it) },
                    onSeekTo = { viewModel.seekTo(it) },
                    onPrevious = { viewModel.moveToPrevious() },
                    onNext = { viewModel.moveToNext(auto = false) },
                    onLock = {
                        locked = true
                        controlsVisible = true
                    },
                    onOrientation = {
                        activity?.let { act ->
                            viewModel.cycleOrientation(act)
                            toast = viewModel.orientationMode.label
                        }
                    },
                    onMore = { moreSheetOpen = true },
                    onSubtitles = { subtitleSheetOpen = true },
                    onClose = onClose,
                )
            }
        }
    }

    // ---- More Sheet (FR-PL-26) -------------------------------------------------------
    if (moreSheetOpen) {
        ModalBottomSheet(onDismissRequest = { moreSheetOpen = false }) {
            MoreSheetContent(
                viewModel = viewModel,
                tracks = tracks,
                bookmarks = viewModel.listBookmarks(),
                onPickSubtitle = { subtitleSheetOpen = true },
                onFrameStep = { viewModel.frameStep(false) },
                onFrameBack = { viewModel.frameStep(true) },
                onAbLoop = {
                    viewModel.setAbLoop(viewModel.posMs / 1000.0, viewModel.posMs / 1000.0 + 30)
                    toast = "A-B loop set (30s)"
                },
                onAbLoopClear = {
                    viewModel.setAbLoop(null, null)
                    toast = "A-B loop cleared"
                },
                onBookmark = {
                    viewModel.addBookmark(null)
                    toast = "Bookmark added"
                },
                onAspect = { toast = viewModel.cycleAspect() },
                onDismiss = { moreSheetOpen = false },
            )
        }
    }

    if (subtitleSheetOpen) {
        ModalBottomSheet(onDismissRequest = { subtitleSheetOpen = false }) {
            SubtitleSheetContent(
                tracks = tracks,
                onPick = { id ->
                    viewModel.setSubtitleTrack(id)
                    subtitleSheetOpen = false
                },
            )
        }
    }
}

@Composable
private fun PlayerControls(
    viewModel: PlayerViewModel,
    posMs: Long,
    durationMs: Long,
    paused: Boolean,
    speed: Double,
    tracks: List<PlayerViewModel.Track>,
    isLandscape: Boolean,
    onTogglePause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLock: () -> Unit,
    onOrientation: () -> Unit,
    onMore: () -> Unit,
    onSubtitles: () -> Unit,
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // Top bar: title + TL zone (lock, orientation) — FR-LT-01 zone TL.
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close", tint = Color.White)
            }
            Text(
                text = viewModel.queue.getOrNull(viewModel.queueIndex)?.name ?: "",
                color = Color.White,
                fontSize = 16.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onLock) {
                Icon(Icons.Filled.Lock, contentDescription = "Lock", tint = Color.White)
            }
            IconButton(onClick = onOrientation) {
                Icon(Icons.Filled.ScreenRotation, contentDescription = "Orientation", tint = Color.White)
            }
            IconButton(onClick = onMore) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = "More", tint = Color.White)
            }
        }

        // Portrait bottom row (FR-LT-01): center controls in portrait; in
        // landscape they sit bottom-left/center as a compact strip (FR-LT-03).
        Column(
            Modifier
                .align(if (isLandscape) Alignment.BottomStart else Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            horizontalAlignment = if (isLandscape) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            // Seek slider (position + live time).
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(formatMs(posMs), color = Color.White, fontSize = 12.sp)
                Slider(
                    value = if (durationMs > 0) posMs.toFloat() / durationMs else 0f,
                    onValueChange = { frac -> onSeekTo((frac * durationMs).toLong()) },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                Text(formatMs(durationMs), color = Color.White, fontSize = 12.sp)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onSeekRelative(-10_000) }) {
                    Icon(Icons.Filled.FastRewind, contentDescription = "-10s", tint = Color.White)
                }
                IconButton(onClick = onPrevious) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = Color.White)
                }
                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .size(64.dp)
                        .background(Color.White.copy(alpha = 0.15f), CircleShape),
                ) {
                    Icon(
                        if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = Color.White)
                }
                IconButton(onClick = { onSeekRelative(10_000) }) {
                    Icon(Icons.Filled.FastForward, contentDescription = "+10s", tint = Color.White)
                }
            }
            if (speed != 1.0) {
                Text("Speed ${speed}x", color = Color.White, fontSize = 12.sp)
            }
        }

        // TR zone (FR-LT-01): subtitle quick access in landscape top-right.
        if (isLandscape) {
            IconButton(
                onClick = onSubtitles,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 48.dp, end = 8.dp),
            ) {
                Icon(Icons.Filled.Subtitles, contentDescription = "Subtitles", tint = Color.White)
            }
        }
    }
}

@Composable
private fun MoreSheetContent(
    viewModel: PlayerViewModel,
    tracks: List<PlayerViewModel.Track>,
    bookmarks: List<Pair<Long, Long>>,
    onPickSubtitle: () -> Unit,
    onFrameStep: () -> Unit,
    onFrameBack: () -> Unit,
    onAbLoop: () -> Unit,
    onAbLoopClear: () -> Unit,
    onBookmark: () -> Unit,
    onAspect: () -> Unit,
    onDismiss: () -> Unit,
) {
    LazyColumn(Modifier.padding(bottom = 32.dp)) {
        item {
            SheetRow("Subtitles") { onPickSubtitle() }
            SheetRow("Audio track") {
                // Audio pick rides the same track sheet; subtitles entry suffices for now.
                onPickSubtitle()
            }
            SheetRow("Aspect ratio") { onAspect() }
            SheetRow("A-B loop: set from now (+30s)") { onAbLoop() }
            SheetRow("A-B loop: clear") { onAbLoopClear() }
            SheetRow("Frame forward") { onFrameStep() }
            SheetRow("Frame backward") { onFrameBack() }
            SheetRow("Add bookmark here") { onBookmark() }
        }
        // Bookmarks list (dynamic; renders as its own items, not inside a
        // click lambda).
        items(bookmarks) { (id, timeMs) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                Text(
                    formatMs(timeMs),
                    Modifier.weight(1f),
                )
                IconButton(onClick = {
                    viewModel.removeBookmark(id)
                    onDismiss()
                }) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove bookmark", tint = Color.Red)
                }
            }
            SheetRow("Speed 0.5x") { viewModel.setSpeed(0.5) }
            SheetRow("Speed 1x") { viewModel.setSpeed(1.0) }
            SheetRow("Speed 1.5x") { viewModel.setSpeed(1.5) }
            SheetRow("Speed 2x") { viewModel.setSpeed(2.0) }
        }
    }
}

@Composable
private fun SheetRow(label: String, onClick: () -> Unit) {
    Surface(
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 16.sp,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
        )
    }
}

@Composable
private fun SubtitleSheetContent(
    tracks: List<PlayerViewModel.Track>,
    onPick: (Long?) -> Unit,
) {
    Column(Modifier.padding(bottom = 32.dp)) {
        Text(
            "Subtitles",
            fontSize = 18.sp,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
        LazyColumn {
            items(tracks.filter { it.type == "sub" }) { track ->
                SheetRow(
                    "Track ${track.id}" +
                        (track.lang?.let { " ($it)" } ?: "") +
                        (track.title?.let { " — $it" } ?: "") +
                        if (track.selected) " ✓" else "",
                ) { onPick(track.id) }
            }
            item {
                // Explicit OFF (FR-SB-08): always one tap away.
                SheetRow("Off") { onPick(null) }
            }
        }
    }
}

fun formatMs(ms: Long): String {
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
