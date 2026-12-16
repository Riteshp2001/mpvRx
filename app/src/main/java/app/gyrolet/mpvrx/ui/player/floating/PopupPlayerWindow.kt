/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.floating

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.text.format.DateUtils
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackPhase
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.utils.logging.Log
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A service-owned overlay that presents the shared mpv session without loading another file.
 */
internal class PopupPlayerWindow(
  context: Context,
  private val onExpand: () -> Unit,
  private val onClose: () -> Unit,
  private val onPlayPause: () -> Unit,
  onReady: () -> Unit,
  private val onUnavailable: (String) -> Unit,
) {
  private val display =
    checkNotNull(
      context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY),
    ) { "No display is available for the popup player" }
  private val displayContext = context.createDisplayContext(display)
  private val windowContext =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      displayContext.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    } else {
      displayContext
    }
  private val windows = checkNotNull(windowContext.getSystemService(WindowManager::class.java))
  private val density: Float get() = windowContext.resources.displayMetrics.density
  private val handler = Handler(Looper.getMainLooper())
  private val surfaceOwner = Any()
  private val slop = ViewConfiguration.get(windowContext).scaledTouchSlop
  private val safeBounds = Rect()

  private var videoSurface: Surface? = null
  private var surfaceVersion = 0L
  private var onInitialReady: (() -> Unit)? = onReady
  private var removed = false
  private var added = false
  private var callbacksRegistered = false
  private var controlsVisible = true
  private var controlsHideAt = 0L
  private var wasPaused: Boolean? = null
  private var scrubGeneration: Long? = null
  private var aspectRatio = DEFAULT_ASPECT

  private fun dp(value: Float): Int = (value * density).roundToInt()

  // Keep the video in the same clipped layer as the controls.
  private val videoView =
    TextureView(windowContext).apply {
      contentDescription = windowContext.getString(R.string.popup_play_toggle_controls)
      setOnClickListener { setControlsVisible(!controlsVisible) }
    }
  private val titleView =
    TextView(windowContext).apply {
      setTextColor(Color.WHITE)
      textSize = 13f
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      setPadding(dp(10f), dp(8f), dp(8f), dp(8f))
    }
  private val expandButton =
    iconButton(Icons.Platform.Fullscreen, R.string.popup_play_expand).apply { setOnClickListener { onExpand() } }
  private val closeButton =
    iconButton(Icons.Platform.Close, R.string.popup_play_close).apply { setOnClickListener { onClose() } }
  private val playPauseButton =
    iconButton(Icons.Platform.Pause, R.string.popup_play_pause).apply {
      setOnClickListener {
        onPlayPause()
        setControlsVisible(true)
        refreshControls()
      }
    }
  private val topBar =
    LinearLayout(windowContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setBackgroundColor(CHROME_COLOR)
      addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
      addView(playPauseButton, LinearLayout.LayoutParams(dp(48f), dp(48f)))
      addView(expandButton, LinearLayout.LayoutParams(dp(48f), dp(48f)))
      addView(closeButton, LinearLayout.LayoutParams(dp(48f), dp(48f)))
    }
  private val seekTimeView =
    TextView(windowContext).apply {
      setTextColor(Color.WHITE)
      textSize = 11f
      maxLines = 1
    }
  private val seekBar =
    SeekBar(windowContext).apply {
      max = SEEK_MAX
      progress = 0
      progressTintList = ColorStateList.valueOf(Color.WHITE)
      thumbTintList = ColorStateList.valueOf(Color.WHITE)
      setPadding(dp(8f), 0, dp(8f), 0)
    }
  private val bottomBar =
    LinearLayout(windowContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setBackgroundColor(CHROME_COLOR)
      setPadding(dp(10f), 0, dp(48f), 0)
      addView(seekTimeView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
      addView(seekBar, LinearLayout.LayoutParams(0, dp(48f), 1f))
    }
  private val resizeGrip = iconButton(Icons.Platform.OpenInFull, R.string.popup_play_resize, CHROME_COLOR)
  private val root =
    FrameLayout(windowContext).apply {
      background =
        GradientDrawable().apply {
          setColor(Color.BLACK)
          cornerRadius = dp(16f).toFloat()
        }
      clipToOutline = true
      isMotionEventSplittingEnabled = false
      addView(
        videoView,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
      )
      addView(
        topBar,
        FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
          Gravity.TOP,
        ),
      )
      addView(
        bottomBar,
        FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
          Gravity.BOTTOM,
        ),
      )
      addView(
        resizeGrip,
        FrameLayout.LayoutParams(dp(48f), dp(48f), Gravity.BOTTOM or Gravity.RIGHT),
      )
    }
  private val params =
    WindowManager.LayoutParams(
      0,
      0,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.LEFT
      title = windowContext.getString(R.string.popup_play_title)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
    }
  private val configuration =
    object : ComponentCallbacks {
      override fun onConfigurationChanged(newConfig: Configuration) {
        if (!removed && !refreshBounds()) onUnavailable("No usable display area for the popup player")
      }

      @Suppress("OVERRIDE_DEPRECATION")
      override fun onLowMemory() = Unit
    }
  private val refreshRunnable =
    object : Runnable {
      override fun run() {
        if (removed) return
        refreshControls()
        if (!removed) handler.postDelayed(this, REFRESH_MS)
      }
    }
  private val startupTimeout = Runnable { onUnavailable("Timed out opening the popup player's video surface") }

  private var downRawX = 0f
  private var downRawY = 0f
  private var startX = 0
  private var startY = 0
  private var draggingWindow = false
  private var resizeStartWidth = 0
  private var resizingWindow = false

  init {
    videoView.surfaceTextureListener =
      object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(
          texture: SurfaceTexture,
          width: Int,
          height: Int,
        ) {
          if (removed) return
          videoSurface = Surface(texture)
          bindOrResizeVideoSurface(width, height)
        }

        override fun onSurfaceTextureSizeChanged(
          texture: SurfaceTexture,
          width: Int,
          height: Int,
        ) {
          bindOrResizeVideoSurface(width, height)
        }

        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
          releaseVideoSurface()
          return true
        }

        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
      }
    videoView.setOnTouchListener { view, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downRawX = event.rawX
          downRawY = event.rawY
          startX = params.x
          startY = params.y
          draggingWindow = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = event.rawX - downRawX
          val dy = event.rawY - downRawY
          if (!draggingWindow && hypot(dx, dy) > slop) {
            draggingWindow = true
            setControlsVisible(false)
          }
          if (draggingWindow) {
            params.x = (startX + dx).roundToInt()
            params.y = (startY + dy).roundToInt()
            placeWindow()
          }
          true
        }
        MotionEvent.ACTION_UP,
        MotionEvent.ACTION_CANCEL,
        -> {
          if (!draggingWindow && event.actionMasked == MotionEvent.ACTION_UP) {
            view.performClick()
          }
          draggingWindow = false
          true
        }
        else -> true
      }
    }
    seekBar.setOnSeekBarChangeListener(
      object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(
          seekBar: SeekBar,
          progress: Int,
          fromUser: Boolean,
        ) {
          if (!fromUser) return
          val duration = durationSeconds()
          if (duration <= 0) return
          val position = progress / SEEK_MAX.toDouble() * duration
          showSeekTime(position, duration)
          if (scrubGeneration == null) seekTo(position)
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) {
          scrubGeneration = PlaybackSession.state.value.generation
          setControlsVisible(true)
        }

        override fun onStopTrackingTouch(seekBar: SeekBar) {
          val duration = durationSeconds()
          if (duration > 0 && scrubGeneration == PlaybackSession.state.value.generation) {
            seekTo(seekBar.progress / SEEK_MAX.toDouble() * duration)
          }
          scrubGeneration = null
          controlsHideAt = SystemClock.uptimeMillis() + CONTROLS_HIDE_DELAY_MS
        }
      },
    )
    resizeGrip.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downRawX = event.rawX
          downRawY = event.rawY
          resizeStartWidth = params.width
          resizingWindow = true
          if (controlsVisible) setControlsVisible(true)
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = event.rawX - downRawX
          val dy = event.rawY - downRawY
          // Project motion onto the resize diagonal so moving either axis grows the same aspect.
          val widthChange = (dx * aspectRatio + dy) * aspectRatio / (aspectRatio * aspectRatio + 1)
          sizeWindow((resizeStartWidth + widthChange).roundToInt())
          placeWindow()
          true
        }
        MotionEvent.ACTION_UP,
        MotionEvent.ACTION_CANCEL,
        -> {
          resizingWindow = false
          if (controlsVisible) setControlsVisible(true)
          true
        }
        else -> true
      }
    }
  }

  private fun bindOrResizeVideoSurface(
    width: Int,
    height: Int,
  ) {
    val surface = videoSurface ?: return
    if (width <= 0 || height <= 0) return
    if (PlaybackSession.resizeSurface(width, height, surfaceOwner)) return
    val version = ++surfaceVersion
    fun isCurrentSurface(): Boolean = videoSurface === surface && surfaceVersion == version
    val bound =
      PlaybackSession.bindSurface(
        surface = surface,
        width = width,
        height = height,
        owner = surfaceOwner,
        ownerIsActive = ::isCurrentSurface,
        onRendererReady = {
          if (isCurrentSurface()) {
            handler.removeCallbacks(startupTimeout)
            val ready = onInitialReady
            onInitialReady = null
            ready?.invoke()
            if (isCurrentSurface() && PlaybackSession.state.value.paused) PlaybackSession.redrawVideoFrame()
          }
        },
        onRendererFailed = { if (isCurrentSurface()) onUnavailable("The popup video renderer failed to start") },
      )
    if (!bound) {
      handler.post {
        if (isCurrentSurface()) onUnavailable("Could not bind the popup video surface")
      }
    }
  }

  private fun releaseVideoSurface() {
    val surface = videoSurface ?: return
    videoSurface = null
    try {
      PlaybackSession.unbindSurface(surfaceOwner)
    } finally {
      surface.release()
    }
  }

  fun show(): Boolean {
    if (removed) return false
    if (added) return true
    if (!refreshBounds(initial = true)) return false
    handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
    return try {
      windows.addView(root, params)
      added = true
      windowContext.registerComponentCallbacks(configuration)
      callbacksRegistered = true
      setControlsVisible(true)
      refreshControls()
      handler.postDelayed(refreshRunnable, REFRESH_MS)
      true
    } catch (error: WindowManager.BadTokenException) {
      Log.w(TAG, "Could not show the popup player", error)
      false
    } catch (error: WindowManager.InvalidDisplayException) {
      Log.w(TAG, "The popup player display is unavailable", error)
      false
    } catch (error: SecurityException) {
      Log.w(TAG, "Overlay permission denied for the popup player", error)
      false
    }
  }

  fun remove() {
    if (removed) return
    removed = true
    onInitialReady = null
    handler.removeCallbacksAndMessages(null)
    releaseVideoSurface()
    if (callbacksRegistered) windowContext.unregisterComponentCallbacks(configuration)
    if (added) {
      added = false
      try {
        windows.removeViewImmediate(root)
      } catch (error: IllegalArgumentException) {
        Log.w(TAG, "Could not remove the popup player", error)
      }
    }
  }

  private fun iconButton(
    @DrawableRes iconRes: Int,
    @StringRes descriptionRes: Int,
    fill: Int = Color.TRANSPARENT,
  ): ImageButton =
    ImageButton(windowContext).apply {
      fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
      }
      background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), circle(fill), circle(Color.WHITE))
      setImageResource(iconRes)
      imageTintList = ColorStateList.valueOf(Color.WHITE)
      scaleType = ImageView.ScaleType.CENTER
      setPadding(0, 0, 0, 0)
      contentDescription = windowContext.getString(descriptionRes)
    }

  private fun setControlsVisible(visible: Boolean) {
    if (visible) controlsHideAt = SystemClock.uptimeMillis() + CONTROLS_HIDE_DELAY_MS
    controlsVisible = visible
    topBar.visibility = if (visible) View.VISIBLE else View.GONE
    refreshSeekBar()
  }

  private fun durationSeconds(): Double {
    val session = PlaybackSession.state.value
    if (session.phase != PlaybackPhase.READY && session.phase != PlaybackPhase.BACKGROUND) return 0.0
    val duration = PlaybackSession.getPropertyDouble("duration")
    if (duration != null && duration.isFinite() && duration > 0) return duration
    return session.currentItem?.durationSeconds?.toDouble() ?: 0.0
  }

  private fun formatTime(seconds: Double): String = DateUtils.formatElapsedTime(seconds.toLong())

  private fun showSeekTime(
    position: Double,
    duration: Double,
  ) {
    seekTimeView.text = "${formatTime(position)} / ${formatTime(duration)}"
  }

  private fun seekTo(position: Double) {
    PlaybackSession.command("seek", position.toString(), "absolute")
    controlsHideAt = SystemClock.uptimeMillis() + CONTROLS_HIDE_DELAY_MS
  }

  private fun refreshSeekBar() {
    val duration = durationSeconds()
    bottomBar.visibility = if (controlsVisible && duration > 0) View.VISIBLE else View.GONE
    if (bottomBar.visibility != View.VISIBLE || scrubGeneration != null) return
    val position = PlaybackSession.getPropertyDouble("time-pos")?.takeIf { it.isFinite() }?.coerceIn(0.0, duration) ?: 0.0
    seekBar.progress = (position / duration * SEEK_MAX).toInt().coerceIn(0, SEEK_MAX)
    showSeekTime(position, duration)
  }

  private fun refreshControls() {
    if (removed) return
    val session = PlaybackSession.state.value
    titleView.text =
      session.currentItem?.title?.takeIf { it.isNotBlank() }
        ?: windowContext.getString(R.string.popup_play_title)
    if (session.paused != wasPaused) {
      wasPaused = session.paused
      playPauseButton.setImageResource(if (session.paused) Icons.Platform.Play else Icons.Platform.Pause)
      playPauseButton.contentDescription =
        windowContext.getString(if (session.paused) R.string.popup_play_play else R.string.popup_play_pause)
      setControlsVisible(true)
    } else if (!session.paused && controlsVisible && !resizingWindow &&
      scrubGeneration == null && SystemClock.uptimeMillis() >= controlsHideAt
    ) {
      setControlsVisible(false)
    }
    if (session.phase == PlaybackPhase.READY || session.phase == PlaybackPhase.BACKGROUND) {
      val videoAspect = videoAspect()
      if (videoAspect != null && videoAspect != aspectRatio && !draggingWindow && !resizingWindow) {
        aspectRatio = videoAspect
        sizeWindow(params.width)
        placeWindow()
      }
    }
    refreshSeekBar()
  }

  private fun videoAspect(): Float? {
    val width = PlaybackSession.getPropertyInt("video-params/w") ?: return null
    val height = PlaybackSession.getPropertyInt("video-params/h") ?: return null
    if (width <= 0 || height <= 0) return null
    val aspect =
      PlaybackSession.getPropertyDouble("video-params/aspect")?.takeIf { it.isFinite() && it > 0.0 }
        ?: width.toDouble() / height
    val rotation = (PlaybackSession.getPropertyInt("video-params/rotate") ?: 0).mod(180)
    return (if (rotation == 90) 1.0 / aspect else aspect).coerceIn(0.5, 2.4).toFloat()
  }

  @Suppress("DEPRECATION")
  private fun refreshBounds(initial: Boolean = false): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val metrics = windows.maximumWindowMetrics
      val insets =
        metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
      safeBounds.set(insets.left, insets.top, metrics.bounds.width() - insets.right, metrics.bounds.height() - insets.bottom)
    } else {
      val metrics = DisplayMetrics().also(display::getRealMetrics)
      // Older overlays only receive insets for their own window, not the whole display.
      safeBounds.set(0, dp(24f), metrics.widthPixels, metrics.heightPixels - dp(48f))
    }
    if (safeBounds.isEmpty) return false
    if (initial) {
      aspectRatio = videoAspect() ?: DEFAULT_ASPECT
      sizeWindow(minOf((safeBounds.width() * 0.72f).roundToInt(), dp(520f)))
      params.x = safeBounds.right - params.width - dp(12f)
      params.y = safeBounds.top + dp(12f)
    } else {
      sizeWindow(params.width)
    }
    placeWindow()
    return true
  }

  private fun sizeWindow(width: Int) {
    val maximumWidth = minOf(safeBounds.width(), (safeBounds.height() * aspectRatio).toInt()).coerceAtLeast(1)
    val minimumWidth = maxOf(dp(200f), (dp(100f) * aspectRatio).roundToInt()).coerceAtMost(maximumWidth)
    params.width = width.coerceIn(minimumWidth, maximumWidth)
    params.height = (params.width / aspectRatio).roundToInt().coerceIn(1, safeBounds.height())
  }

  private fun placeWindow() {
    params.x = params.x.coerceIn(safeBounds.left, safeBounds.right - params.width)
    params.y = params.y.coerceIn(safeBounds.top, safeBounds.bottom - params.height)
    if (removed || !added) return
    try {
      windows.updateViewLayout(root, params)
    } catch (error: IllegalArgumentException) {
      Log.w(TAG, "Could not move the popup player", error)
      onUnavailable("The popup player window is no longer attached")
    }
  }

  private companion object {
    const val TAG = "PopupPlayerWindow"
    const val DEFAULT_ASPECT = 16f / 9f
    const val CHROME_COLOR = 0xA8000000.toInt()
    const val STARTUP_TIMEOUT_MS = 8_000L
    const val REFRESH_MS = 1_000L
    const val CONTROLS_HIDE_DELAY_MS = 3_000L
    const val SEEK_MAX = 1_000
  }
}
