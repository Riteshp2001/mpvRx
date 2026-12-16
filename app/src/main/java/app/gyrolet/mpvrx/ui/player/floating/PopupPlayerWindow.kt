/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.floating

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.content.res.ColorStateList
import android.os.SystemClock
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.utils.logging.Log
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Floating popup video player over other apps (needs the display-over-other-apps permission).
 * The mpv surface binds to its SurfaceView exactly like the external-display presentation, so
 * playback hands off between the full player and the popup without reloading. Drag the video to
 * move the window, drag the bottom-right grip to resize (aspect locked), tap the video to
 * show or hide the minimal controls.
 */
internal class PopupPlayerWindow(
  context: Context,
  private val onExpand: () -> Unit,
  private val onClose: () -> Unit,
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

  @Volatile private var surfaceAvailable = false
  private var surfaceReady = false
  private var removed = false
  private var added = false
  private var controlsVisible = true
  private var controlsHideAt = 0L
  private var scrubbingSeekBar = false
  private var screenWidth = 0
  private var screenHeight = 0

  private fun dp(value: Float): Int = (value * density).roundToInt()

  private val surfaceView =
    SurfaceView(windowContext).apply { setBackgroundColor(Color.BLACK) }
  private val titleView =
    TextView(windowContext).apply {
      setTextColor(Color.WHITE)
      textSize = 13f
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      setPadding(dp(10f), dp(8f), dp(8f), dp(8f))
    }
  private val expandButton = barButton("↗", R.string.popup_play_expand) { onExpand() }
  private val closeButton = barButton("✕", R.string.popup_play_close) { onClose() }
  private val topBar =
    LinearLayout(windowContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setBackgroundColor(Color.argb(140, 0, 0, 0))
      addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
      addView(expandButton)
      addView(closeButton)
    }
  private val playPauseButton =
    TextView(windowContext).apply {
      setTextColor(Color.WHITE)
      textSize = 22f
      gravity = Gravity.CENTER
      setBackgroundColor(Color.argb(110, 0, 0, 0))
      setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
      contentDescription = windowContext.getString(R.string.popup_play_pause)
      setOnClickListener {
        PlaybackSession.setPropertyBoolean("pause", !PlaybackSession.state.value.paused)
        poke()
        refreshTitleAndPlayState()
      }
    }
  private val seekTimeView =
    TextView(windowContext).apply {
      setTextColor(Color.WHITE)
      textSize = 11f
      maxLines = 1
      setPadding(0, 0, dp(8f), 0)
    }
  private val seekBar =
    SeekBar(windowContext).apply {
      max = SEEK_MAX
      progress = 0
      progressTintList = ColorStateList.valueOf(Color.WHITE)
      thumbTintList = ColorStateList.valueOf(Color.WHITE)
    }
  private val bottomBar =
    LinearLayout(windowContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setBackgroundColor(Color.argb(140, 0, 0, 0))
      // End padding leaves room for the always-visible resize grip in the corner.
      setPadding(dp(10f), dp(2f), dp(40f), dp(2f))
      addView(seekTimeView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
      addView(seekBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
  private val resizeGrip =
    TextView(windowContext).apply {
      text = "◢"
      setTextColor(Color.argb(190, 255, 255, 255))
      textSize = 14f
      setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
      contentDescription = windowContext.getString(R.string.popup_play_resize)
    }
  private val root =
    FrameLayout(windowContext).apply {
      setBackgroundColor(Color.BLACK)
      addView(
        surfaceView,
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
        playPauseButton,
        FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
          Gravity.CENTER,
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
        FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
          Gravity.BOTTOM or Gravity.END,
        ),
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
        if (!removed) refreshBounds()
      }

      @Suppress("OVERRIDE_DEPRECATION")
      override fun onLowMemory() = Unit
    }
  private val refreshRunnable =
    object : Runnable {
      override fun run() {
        if (removed) return
        refreshTitleAndPlayState()
        handler.postDelayed(this, REFRESH_MS)
      }
    }

  private var downRawX = 0f
  private var downRawY = 0f
  private var startX = 0
  private var startY = 0
  private var draggingWindow = false
  private var resizeStartWidth = 0
  private var resizeStartHeight = 0
  private var resizeAspect = 16f / 9f

  init {
    surfaceView.holder.addCallback(
      object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
          surfaceAvailable = true
          surfaceReady =
            PlaybackSession.bindSurface(
              surface = holder.surface,
              width = surfaceView.width.takeIf { it > 0 } ?: params.width,
              height = surfaceView.height.takeIf { it > 0 } ?: params.height,
              owner = surfaceOwner,
              ownerIsActive = { surfaceAvailable },
            )
        }

        override fun surfaceChanged(
          holder: SurfaceHolder,
          format: Int,
          width: Int,
          height: Int,
        ) {
          if (surfaceReady) {
            PlaybackSession.resizeSurface(width, height, surfaceOwner)
          } else {
            surfaceReady =
              PlaybackSession.bindSurface(
                surface = holder.surface,
                width = width,
                height = height,
                owner = surfaceOwner,
                ownerIsActive = { surfaceAvailable },
              )
          }
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
          surfaceAvailable = false
          surfaceReady = false
          PlaybackSession.unbindSurface(surfaceOwner)
        }
      },
    )
    surfaceView.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downRawX = event.rawX
          downRawY = event.rawY
          startX = params.x
          startY = params.y
          draggingWindow = false
          poke()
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
            params.x = (startX + dx).toInt().coerceIn(0, (screenWidth - params.width).coerceAtLeast(0))
            params.y = (startY + dy).toInt().coerceIn(0, (screenHeight - params.height).coerceAtLeast(0))
            updateLayout()
          }
          true
        }
        MotionEvent.ACTION_UP,
        MotionEvent.ACTION_CANCEL,
        -> {
          if (!draggingWindow && event.actionMasked == MotionEvent.ACTION_UP) {
            setControlsVisible(!controlsVisible)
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
          if (duration > 0) {
            seekTimeView.text =
              "${formatTime(progress / SEEK_MAX.toDouble() * duration)} / ${formatTime(duration)}"
          }
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) {
          scrubbingSeekBar = true
          poke()
        }

        override fun onStopTrackingTouch(seekBar: SeekBar) {
          val duration = durationSeconds()
          if (duration > 0) {
            val target = seekBar.progress / SEEK_MAX.toDouble() * duration
            PlaybackSession.command("seek", target.toInt().toString(), "absolute")
          }
          scrubbingSeekBar = false
          poke()
          refreshSeekBar()
        }
      },
    )
    resizeGrip.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downRawX = event.rawX
          downRawY = event.rawY
          resizeStartWidth = params.width
          resizeStartHeight = params.height
          resizeAspect = (params.width.toFloat() / params.height.coerceAtLeast(1)).coerceAtLeast(0.5f)
          poke()
          true
        }
        MotionEvent.ACTION_MOVE -> {
          var newWidth =
            (resizeStartWidth + (event.rawX - downRawX)).toInt().coerceIn(dp(160f), screenWidth)
          var newHeight = (newWidth / resizeAspect).roundToInt()
          if (newHeight > screenHeight) {
            newHeight = screenHeight
            newWidth = (newHeight * resizeAspect).roundToInt()
          }
          params.width = newWidth.coerceAtLeast(dp(160f))
          params.height = newHeight.coerceAtLeast(dp(90f))
          clampToScreen()
          updateLayout()
          true
        }
        MotionEvent.ACTION_UP,
        MotionEvent.ACTION_CANCEL,
        -> {
          clampToScreen()
          updateLayout()
          true
        }
        else -> true
      }
    }
  }

  fun show(): Boolean {
    if (removed) return false
    if (added) return true
    refreshBounds(initial = true)
    return try {
      windows.addView(root, params)
      added = true
      windowContext.registerComponentCallbacks(configuration)
      poke()
      refreshTitleAndPlayState()
      handler.postDelayed(refreshRunnable, REFRESH_MS)
      true
    } catch (error: RuntimeException) {
      Log.w(TAG, "Could not show the popup player", error)
      false
    }
  }

  fun remove() {
    if (removed) return
    removed = true
    surfaceAvailable = false
    handler.removeCallbacksAndMessages(null)
    runCatching { windowContext.unregisterComponentCallbacks(configuration) }
    if (added) {
      added = false
      try {
        windows.removeViewImmediate(root)
      } catch (error: RuntimeException) {
        Log.w(TAG, "Could not remove the popup player", error)
      }
    }
  }

  private fun barButton(
    glyph: String,
    descriptionRes: Int,
    onClick: () -> Unit,
  ): TextView =
    TextView(windowContext).apply {
      text = glyph
      setTextColor(Color.WHITE)
      textSize = 17f
      gravity = Gravity.CENTER
      minWidth = dp(48f)
      minHeight = dp(48f)
      contentDescription = windowContext.getString(descriptionRes)
      setOnClickListener {
        poke()
        onClick()
      }
    }

  private fun poke() {
    controlsHideAt = SystemClock.uptimeMillis() + CONTROLS_HIDE_DELAY_MS
    if (!PlaybackSession.state.value.paused) setControlsVisible(true)
  }

  private fun setControlsVisible(visible: Boolean) {
    controlsVisible = visible
    val visibility = if (visible) View.VISIBLE else View.GONE
    topBar.visibility = visibility
    playPauseButton.visibility = visibility
    refreshSeekBar()
  }

  private fun durationSeconds(): Double {
    val duration = runCatching { PlaybackSession.getPropertyDouble("duration") }.getOrNull()
    if (duration != null && duration.isFinite() && duration > 0) return duration
    return PlaybackSession.state.value.currentItem?.durationSeconds?.toDouble() ?: 0.0
  }

  private fun formatTime(seconds: Double): String = DateUtils.formatElapsedTime(seconds.toLong())

  private fun refreshSeekBar() {
    val duration = durationSeconds()
    val sessionPaused = PlaybackSession.state.value.paused
    bottomBar.visibility =
      if ((controlsVisible || sessionPaused) && duration > 0) View.VISIBLE else View.GONE
    if (duration <= 0 || scrubbingSeekBar) return
    val position = runCatching { PlaybackSession.getPropertyDouble("time-pos") }.getOrNull() ?: 0.0
    seekBar.progress = (position / duration * SEEK_MAX).toInt().coerceIn(0, SEEK_MAX)
    seekTimeView.text = "${formatTime(position)} / ${formatTime(duration)}"
  }

  private fun refreshTitleAndPlayState() {
    if (removed) return
    val session = PlaybackSession.state.value
    titleView.text =
      session.currentItem?.title?.takeIf { it.isNotBlank() }
        ?: windowContext.getString(R.string.popup_play_title)
    playPauseButton.text = if (session.paused) "▶" else "❚❚"
    playPauseButton.contentDescription =
      windowContext.getString(if (session.paused) R.string.popup_play_play else R.string.popup_play_pause)
    if (session.paused) {
      if (!controlsVisible) setControlsVisible(true)
    } else if (controlsVisible && SystemClock.uptimeMillis() >= controlsHideAt) {
      setControlsVisible(false)
    }
    refreshSeekBar()
  }

  private fun refreshBounds(initial: Boolean = false) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bounds = windows.maximumWindowMetrics.bounds
      screenWidth = bounds.width()
      screenHeight = bounds.height()
    } else {
      val metrics = windowContext.resources.displayMetrics
      screenWidth = metrics.widthPixels
      screenHeight = metrics.heightPixels
    }
    if (initial) {
      val videoWidth = runCatching { PlaybackSession.getPropertyDouble("width") }.getOrNull() ?: 0.0
      val videoHeight = runCatching { PlaybackSession.getPropertyDouble("height") }.getOrNull() ?: 0.0
      val aspect =
        if (videoWidth > 0 && videoHeight > 0) (videoWidth / videoHeight).toFloat() else 16f / 9f
      val width =
        minOf((screenWidth * 0.72f).toInt(), dp(520f))
          .coerceIn(dp(200f), (screenWidth - dp(16f)).coerceAtLeast(dp(200f)))
      val height =
        (width / aspect).roundToInt().coerceIn(dp(90f), (screenHeight - dp(48f)).coerceAtLeast(dp(90f)))
      params.width = width
      params.height = height
      params.x = (screenWidth - width - dp(12f)).coerceAtLeast(0)
      params.y = dp(28f)
    }
    clampToScreen()
    updateLayout()
  }

  private fun clampToScreen() {
    if (screenWidth > 0) {
      params.width = params.width.coerceIn(dp(160f), screenWidth)
      params.x = params.x.coerceIn(0, (screenWidth - params.width).coerceAtLeast(0))
    }
    if (screenHeight > 0) {
      params.height = params.height.coerceIn(dp(90f), screenHeight)
      params.y = params.y.coerceIn(0, (screenHeight - params.height).coerceAtLeast(0))
    }
  }

  private fun updateLayout() {
    if (removed || !added) return
    try {
      windows.updateViewLayout(root, params)
    } catch (error: RuntimeException) {
      Log.w(TAG, "Could not move the popup player", error)
    }
  }

  private companion object {
    const val TAG = "PopupPlayerWindow"
    const val REFRESH_MS = 1_000L
    const val CONTROLS_HIDE_DELAY_MS = 3_000L
    const val SEEK_MAX = 1_000
  }
}
