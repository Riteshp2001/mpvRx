/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.floating

import android.animation.ValueAnimator
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackItem
import app.gyrolet.mpvrx.ui.player.PlaybackPhase
import app.gyrolet.mpvrx.ui.player.PlaybackQueueReducer
import app.gyrolet.mpvrx.ui.player.PlaybackQueueState
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.isDefinitelyAudioOnly
import app.gyrolet.mpvrx.utils.logging.Log
import kotlin.math.hypot
import kotlin.math.roundToInt

internal fun PlaybackQueueState.popupVideo(next: Boolean): PlaybackItem? {
  if (items.size < 2 || currentItem == null) return null
  val adjacent = if (next) PlaybackQueueReducer.peekNext(this) else PlaybackQueueReducer.peekPrevious(this)
  return adjacent?.takeUnless { it.isDefinitelyAudioOnly() || it.requiresTorrentResolution() }
}

/**
 * A service-owned overlay that presents the shared mpv session without loading another file.
 */
internal class PopupPlayerWindow(
  context: Context,
  private val preferences: PlayerPreferences,
  private val onExpand: () -> Unit,
  private val onClose: () -> Unit,
  private val onPlayPause: () -> Unit,
  private val onSkip: (Boolean) -> Unit,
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
  private var rendererReady = false
  private var framePresented = false
  private var presented = false
  private var removed = false
  private var added = false
  private var callbacksRegistered = false
  private var controlsVisible = false
  private var controlsHideAt = 0L
  private var wasPaused: Boolean? = null
  private var scrubGeneration: Long? = null
  private var aspectRatio = DEFAULT_ASPECT
  private var preferredWidthDp = preferences.popupPlayerWidthDp.get()
  private var cornerTouchSize = dp(30f)
  private var chromeSize: Triple<Int, Int, Float>? = null

  private fun dp(value: Float): Int = (value * density).roundToInt()

  private fun animateMotion(): Boolean = !preferences.reduceMotion.get() && ValueAnimator.areAnimatorsEnabled()

  // Keep the video in the same clipped layer as the controls.
  private val videoView =
    TextureView(windowContext).apply {
      contentDescription = windowContext.getString(R.string.popup_play_toggle_controls)
      setOnClickListener { setControlsVisible(!controlsVisible) }
    }
  private val titleView =
    TextView(windowContext).apply {
      setTextColor(Color.WHITE)
      typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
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
  private val previousButton =
    iconButton(Icons.Platform.Previous, R.string.popup_play_previous).apply {
      isEnabled = false
      setOnClickListener {
        postponeControlsHide()
        onSkip(false)
      }
    }
  private val nextButton =
    iconButton(Icons.Platform.Next, R.string.popup_play_next).apply {
      isEnabled = false
      setOnClickListener {
        postponeControlsHide()
        onSkip(true)
      }
    }
  private val controlsShade =
    View(windowContext).apply {
      visibility = View.INVISIBLE
      setBackgroundColor(0x39000000)
    }
  private val topBar =
    LinearLayout(windowContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      visibility = View.INVISIBLE
      background = controlScrim(GradientDrawable.Orientation.TOP_BOTTOM)
      addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
      addView(expandButton)
      addView(closeButton)
    }
  private val transport =
    LinearLayout(windowContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER
      layoutDirection = View.LAYOUT_DIRECTION_LTR
      visibility = View.INVISIBLE
      addView(previousButton)
      addView(playPauseButton)
      addView(nextButton)
    }
  private val seekTimeView =
    TextView(windowContext).apply {
      setTextColor(Color.WHITE)
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      fontFeatureSettings = "tnum"
    }
  private val seekBar =
    SeekBar(windowContext).apply {
      max = SEEK_MAX
      progress = 0
      progressTintList = ColorStateList.valueOf(Color.WHITE)
      progressBackgroundTintList = ColorStateList.valueOf(0x55FFFFFF)
      thumbTintList = ColorStateList.valueOf(Color.WHITE)
      contentDescription = windowContext.getString(R.string.popup_play_seek)
    }
  private val bottomBar =
    LinearLayout(windowContext).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      visibility = View.INVISIBLE
      background = controlScrim(GradientDrawable.Orientation.BOTTOM_TOP)
      addView(seekBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
      addView(seekTimeView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
  private val resizeHint =
    ImageView(windowContext).apply {
      setImageResource(R.drawable.ic_popup_resize_corner)
      importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
      visibility = View.INVISIBLE
    }
  private val outline =
    GradientDrawable().apply {
      setColor(Color.BLACK)
      cornerRadius = dp(16f).toFloat()
    }
  private val root =
    object : FrameLayout(windowContext) {
      override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            interceptingResize = false
            startCornerTouch(event, width, height)
          }
          MotionEvent.ACTION_MOVE -> {
            val touch = cornerTouch
            if (touch != null) {
              val dx = event.rawX - touch.rawX
              val dy = event.rawY - touch.rawY
              if (!interceptingResize && hypot(dx, dy) > slop) {
                interceptingResize = true
                scrubGeneration = null
                val cancel = MotionEvent.obtain(event)
                try {
                  cancel.action = MotionEvent.ACTION_CANCEL
                  super.dispatchTouchEvent(cancel)
                } finally {
                  cancel.recycle()
                }
                setControlsVisible(false)
              }
              if (interceptingResize) resizeFromCorner(touch, dx, dy)
            }
          }
          MotionEvent.ACTION_POINTER_DOWN -> finishCornerTouch()
          MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            finishCornerTouch(saveSize = event.actionMasked == MotionEvent.ACTION_UP)
            if (interceptingResize) {
              interceptingResize = false
              return true
            }
          }
        }
        return interceptingResize || super.dispatchTouchEvent(event)
      }
    }.apply {
      background = outline
      // The texture must draw to get buffers before the window is revealed.
      alpha = 0.01f
      clipToOutline = true
      isMotionEventSplittingEnabled = false
      addView(
        videoView,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
      )
      addView(
        controlsShade,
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
        transport,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
      )
      addView(
        bottomBar,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM),
      )
      addView(
        resizeHint,
        FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.TOP or Gravity.LEFT).apply {
          setMargins(dp(5f), dp(5f), dp(5f), dp(5f))
        },
      )
    }
  private val params =
    WindowManager.LayoutParams(
      0,
      0,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.LEFT
      alpha = 0.1f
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
  private val revealFrame = Runnable { reveal() }

  private var downRawX = 0f
  private var downRawY = 0f
  private var startX = 0
  private var startY = 0
  private var draggingWindow = false
  private var cornerTouch: CornerTouch? = null
  private var interceptingResize = false
  private val overlayEase = PathInterpolator(0.2f, 0f, 0f, 1f)
  private var layoutPending = false
  private val layoutFrame = Runnable {
    layoutPending = false
    if (removed || !added) return@Runnable
    try {
      updateChromeSize()
      windows.updateViewLayout(root, params)
    } catch (error: IllegalArgumentException) {
      Log.w(TAG, "Could not move the popup player", error)
      onUnavailable("The popup player window is no longer attached")
    }
  }

  private data class CornerTouch(
    val corner: PopupCorner,
    val rawX: Float,
    val rawY: Float,
    val start: PopupWindowBounds,
    val screen: PopupWindowBounds,
    val restoreControls: Boolean,
  )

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

        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
          if (presented || framePresented) return
          framePresented = true
          if (rendererReady) scheduleReveal()
        }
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
          postponeControlsHide()
        }
      },
    )
  }

  private fun startCornerTouch(
    event: MotionEvent,
    width: Int,
    height: Int,
  ) {
    finishCornerTouch()
    val corner = PopupCorner.at(event.x, event.y, width, height, cornerTouchSize) ?: return
    cornerTouch =
      CornerTouch(
        corner,
        event.rawX,
        event.rawY,
        PopupWindowBounds(params.x, params.y, params.width, params.height),
        PopupWindowBounds(safeBounds.left, safeBounds.top, safeBounds.width(), safeBounds.height()),
        restoreControls = controlsVisible,
      )
    val placement = resizeHint.layoutParams as FrameLayout.LayoutParams
    placement.gravity =
      (if (corner.left) Gravity.LEFT else Gravity.RIGHT) or (if (corner.top) Gravity.TOP else Gravity.BOTTOM)
    resizeHint.layoutParams = placement
    resizeHint.rotation = corner.ordinal * 90f
    animateResizeHint(visible = true)
  }

  private fun resizeFromCorner(
    touch: CornerTouch,
    dx: Float,
    dy: Float,
  ) {
    val bounds = touch.start.resizeFrom(touch.corner, dx, dy, aspectRatio, touch.screen, dp(200f), dp(100f))
    if (bounds.x == params.x && bounds.y == params.y && bounds.width == params.width && bounds.height == params.height) return
    params.x = bounds.x
    params.y = bounds.y
    params.width = bounds.width
    params.height = bounds.height
    placeWindow()
  }

  private fun finishCornerTouch(saveSize: Boolean = false) {
    val touch = cornerTouch ?: return
    cornerTouch = null
    if (saveSize && interceptingResize && params.width != touch.start.width) {
      preferredWidthDp = params.width / density
      preferences.popupPlayerWidthDp.set(preferredWidthDp)
    }
    animateResizeHint(visible = false)
    if (interceptingResize && (touch.restoreControls || PlaybackSession.state.value.paused)) {
      setControlsVisible(true)
    } else if (controlsVisible) {
      postponeControlsHide()
    }
  }

  private fun animateResizeHint(visible: Boolean) {
    val hint = resizeHint
    hint.animate().cancel()
    if (!animateMotion()) {
      hint.alpha = if (visible) 1f else 0f
      hint.scaleX = 1f
      hint.scaleY = 1f
      hint.visibility = if (visible) View.VISIBLE else View.INVISIBLE
      return
    }
    if (visible) {
      hint.alpha = 0f
      hint.scaleX = 0.72f
      hint.scaleY = 0.72f
      hint.visibility = View.VISIBLE
    }
    val scale = if (visible) 1f else 0.82f
    hint.animate()
      .alpha(if (visible) 1f else 0f)
      .scaleX(scale)
      .scaleY(scale)
      .setDuration(if (visible) 170L else 120L)
      .setInterpolator(overlayEase)
      .withEndAction { if (!visible && cornerTouch == null) hint.visibility = View.INVISIBLE }
      .start()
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
            if (PlaybackSession.state.value.paused) PlaybackSession.redrawVideoFrame()
            rendererReady = true
            if (!presented) scheduleReveal(if (framePresented) 0L else FRAME_GRACE_MS)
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
    rendererReady = false
    framePresented = false
    handler.removeCallbacks(revealFrame)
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
    updateChromeSize()
    handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
    return try {
      windows.addView(root, params)
      added = true
      windowContext.registerComponentCallbacks(configuration)
      callbacksRegistered = true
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

  private fun scheduleReveal(delayMs: Long = 0L) {
    handler.removeCallbacks(revealFrame)
    handler.postDelayed(revealFrame, delayMs)
  }

  private fun reveal() {
    if (removed || presented || !rendererReady) return
    handler.removeCallbacks(startupTimeout)
    presented = true
    val ready = onInitialReady
    onInitialReady = null
    ready?.invoke()
    if (removed) return
    params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
    params.alpha = 1f
    placeWindow()
    if (animateMotion()) {
      root.scaleX = 0.9f
      root.scaleY = 0.9f
      root.translationY = dp(10f).toFloat()
      root.animate()
        .alpha(1f)
        .scaleX(1f)
        .scaleY(1f)
        .translationY(0f)
        .setDuration(240L)
        .setInterpolator(overlayEase)
        .start()
    } else {
      root.alpha = 1f
    }
    setControlsVisible(true)
    refreshControls()
    handler.postDelayed(refreshRunnable, REFRESH_MS)
  }

  fun remove() {
    if (removed) return
    removed = true
    onInitialReady = null
    handler.removeCallbacksAndMessages(null)
    root.removeCallbacks(layoutFrame)
    root.animate().cancel()
    controlsShade.animate().cancel()
    topBar.animate().cancel()
    transport.animate().cancel()
    bottomBar.animate().cancel()
    resizeHint.animate().cancel()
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
  ): ImageButton =
    ImageButton(windowContext).apply {
      background = null
      stateListAnimator = null
      setImageResource(iconRes)
      imageTintList =
        ColorStateList(
          arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_pressed), intArrayOf()),
          intArrayOf(0x66FFFFFF, 0xBBFFFFFF.toInt(), Color.WHITE),
        )
      scaleType = ImageView.ScaleType.FIT_CENTER
      setPadding(0, 0, 0, 0)
      contentDescription = windowContext.getString(descriptionRes)
    }

  fun updateNavigation(queue: PlaybackQueueState) {
    previousButton.isEnabled = queue.popupVideo(next = false) != null
    nextButton.isEnabled = queue.popupVideo(next = true) != null
  }

  private fun updateChromeSize() {
    val width = params.width
    val height = params.height
    val metrics = Triple(width, height, density)
    if (chromeSize == metrics) return
    chromeSize = metrics
    val scale = minOf(width / (280f * density), height / (165f * density)).coerceIn(0.55f, 1.4f)
    val rowHeight = dp(48f * scale).coerceIn(1, (height / 3).coerceAtLeast(1))
    val sideButton = rowHeight.coerceAtMost((width / 3).coerceAtLeast(1))
    val mainButton = dp(60f * scale).coerceIn(1, (width - 2 * sideButton).coerceAtLeast(1))

    fun resize(view: View, w: Int, h: Int) {
      val layout = view.layoutParams
      if (layout.width == w && layout.height == h) return
      layout.width = w
      layout.height = h
      view.layoutParams = layout
    }

    fun resizeIcon(view: ImageButton, widthPx: Int, iconSize: Float) {
      resize(view, widthPx, rowHeight)
      val icon = dp(iconSize * scale)
      val x = ((widthPx - icon) / 2).coerceAtLeast(0)
      val y = ((rowHeight - icon) / 2).coerceAtLeast(0)
      view.setPadding(x, y, x, y)
    }

    resize(topBar, ViewGroup.LayoutParams.MATCH_PARENT, rowHeight)
    resize(bottomBar, ViewGroup.LayoutParams.MATCH_PARENT, rowHeight)
    resizeIcon(expandButton, sideButton, 21f)
    resizeIcon(closeButton, sideButton, 21f)
    resizeIcon(previousButton, sideButton, 25f)
    resizeIcon(nextButton, sideButton, 25f)
    resizeIcon(playPauseButton, mainButton, 34f)
    titleView.textSize = 14f * scale
    titleView.setPaddingRelative(dp(8f * scale), 0, dp(4f * scale), 0)
    seekTimeView.textSize = 11f * scale
    seekTimeView.maxWidth = minOf(dp(113f * scale), (width * 0.45f).roundToInt())
    topBar.setPaddingRelative(dp(8f * scale), 0, dp(4f * scale), 0)
    bottomBar.setPaddingRelative(dp(8f * scale), 0, dp(12f * scale), 0)
    val seekInset = dp(8f * scale)
    seekBar.setPaddingRelative(seekInset, 0, seekInset, 0)
    val thumbSize = dp(10f * scale).coerceAtLeast(1)
    if (seekBar.thumb?.intrinsicWidth != thumbSize) {
      seekBar.thumb =
        GradientDrawable().apply {
          shape = GradientDrawable.OVAL
          setColor(Color.WHITE)
          setSize(thumbSize, thumbSize)
        }
    }
    cornerTouchSize = dp(30f * scale)
    val hintSize = dp(24f * scale)
    val hintInset = dp(5f * scale)
    (resizeHint.layoutParams as FrameLayout.LayoutParams).let { layout ->
      if (layout.width != hintSize || layout.leftMargin != hintInset) {
        layout.width = hintSize
        layout.height = hintSize
        layout.setMargins(hintInset, hintInset, hintInset, hintInset)
        resizeHint.layoutParams = layout
      }
    }
    val radius = 16f * scale * density
    if (outline.cornerRadius != radius) {
      outline.cornerRadius = radius
      root.invalidateOutline()
    }
  }

  private fun controlScrim(orientation: GradientDrawable.Orientation): GradientDrawable =
    GradientDrawable(orientation, intArrayOf(0xE0000000.toInt(), 0x8C000000.toInt(), Color.TRANSPARENT))

  private fun postponeControlsHide() {
    controlsHideAt = SystemClock.uptimeMillis() + CONTROLS_HIDE_DELAY_MS
  }

  private fun setControlsVisible(visible: Boolean) {
    if (visible) postponeControlsHide()
    if (controlsVisible == visible) return
    controlsVisible = visible
    if (visible) refreshSeekBar()
    animateControlBar(controlsShade, visible, 0f)
    animateControlBar(topBar, visible, -dp(6f).toFloat())
    animateControlBar(transport, visible, dp(4f).toFloat())
    animateControlBar(bottomBar, visible, dp(6f).toFloat())
  }

  private fun animateControlBar(
    bar: View,
    visible: Boolean,
    hideOffset: Float,
  ) {
    bar.animate().cancel()
    val animateIcons = bar === transport
    val targetAlpha = if (visible) 1f else 0f
    val targetOffset = if (visible) 0f else hideOffset
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && animateIcons) bar.setRenderEffect(null)
    if (!animateMotion()) {
      bar.visibility = if (visible) View.VISIBLE else View.INVISIBLE
      bar.alpha = targetAlpha
      bar.translationY = targetOffset
      bar.scaleX = 1f
      bar.scaleY = 1f
      return
    }
    if (visible && bar.visibility != View.VISIBLE) {
      bar.alpha = 0f
      bar.translationY = hideOffset
      bar.visibility = View.VISIBLE
      if (animateIcons) {
        bar.scaleX = 0.92f
        bar.scaleY = 0.92f
      }
    }
    val targetScale = if (!visible && animateIcons) 0.92f else 1f
    val animator = bar.animate()
      .alpha(targetAlpha)
      .translationY(targetOffset)
      .scaleX(targetScale)
      .scaleY(targetScale)
      .setDuration(if (visible) 210L else 140L)
      .setInterpolator(overlayEase)
      .withEndAction {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && animateIcons) bar.setRenderEffect(null)
        if (!controlsVisible) bar.visibility = View.INVISIBLE
      }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && animateIcons) {
      // Only the moving glyphs are blurred, not the live decoder surface or the app behind it.
      val shallow = RenderEffect.createBlurEffect(1.5f * density, 1.5f * density, Shader.TileMode.DECAL)
      val deep = RenderEffect.createBlurEffect(3.5f * density, 3.5f * density, Shader.TileMode.DECAL)
      var blurLevel = -1
      animator.setUpdateListener { frame ->
        val fraction = if (visible) 1f - frame.animatedFraction else frame.animatedFraction
        val level = (fraction * 2f).roundToInt()
        if (level != blurLevel) {
          blurLevel = level
          bar.setRenderEffect(
            when (level) {
              2 -> deep
              1 -> shallow
              else -> null
            },
          )
        }
      }
    }
    animator.start()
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
    postponeControlsHide()
  }

  private fun refreshSeekBar() {
    if (!controlsVisible) return
    val duration = durationSeconds()
    val seekVisibility = if (duration > 0) View.VISIBLE else View.INVISIBLE
    seekBar.visibility = seekVisibility
    seekTimeView.visibility = seekVisibility
    if (duration <= 0 || scrubGeneration != null) return
    val position = PlaybackSession.getPropertyDouble("time-pos")?.takeIf { it.isFinite() }?.coerceIn(0.0, duration) ?: 0.0
    seekBar.progress = (position / duration * SEEK_MAX).toInt().coerceIn(0, SEEK_MAX)
    showSeekTime(position, duration)
  }

  private fun refreshControls() {
    if (removed) return
    val session = PlaybackSession.state.value
    val title =
      session.currentItem?.title?.takeIf { it.isNotBlank() }
        ?: windowContext.getString(R.string.popup_play_title)
    if (titleView.text != title) titleView.text = title
    if (session.paused != wasPaused) {
      wasPaused = session.paused
      playPauseButton.setImageResource(if (session.paused) Icons.Platform.Play else Icons.Platform.Pause)
      playPauseButton.contentDescription =
        windowContext.getString(if (session.paused) R.string.popup_play_play else R.string.popup_play_pause)
      if (!interceptingResize) setControlsVisible(true)
    } else if (!session.paused && controlsVisible && cornerTouch == null &&
      scrubGeneration == null && SystemClock.uptimeMillis() >= controlsHideAt
    ) {
      setControlsVisible(false)
    }
    if (session.phase == PlaybackPhase.READY || session.phase == PlaybackPhase.BACKGROUND) {
      val videoAspect = videoAspect()
      if (videoAspect != null && videoAspect != aspectRatio && !draggingWindow && cornerTouch == null) {
        aspectRatio = videoAspect
        sizeWindow(preferredWidth(params.width))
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
    cornerTouch?.screen?.let { screen ->
      if (screen.x != safeBounds.left || screen.y != safeBounds.top ||
        screen.width != safeBounds.width() || screen.height != safeBounds.height()
      ) {
        finishCornerTouch()
      }
    }
    if (initial) {
      aspectRatio = videoAspect() ?: DEFAULT_ASPECT
      sizeWindow(preferredWidth(minOf((safeBounds.width() * 0.72f).roundToInt(), dp(520f))))
      params.x = safeBounds.right - params.width - dp(12f)
      params.y = safeBounds.top + dp(12f)
    } else {
      sizeWindow(preferredWidth(params.width))
    }
    placeWindow()
    return true
  }

  private fun preferredWidth(fallback: Int): Int =
    if (preferredWidthDp.isFinite() && preferredWidthDp > 0f) dp(preferredWidthDp) else fallback

  private fun sizeWindow(width: Int) {
    params.width = fittedPopupWidth(width, aspectRatio, safeBounds.width(), safeBounds.height(), dp(200f), dp(100f))
    params.height = (params.width / aspectRatio).roundToInt().coerceIn(1, safeBounds.height())
  }

  private fun placeWindow() {
    params.x = params.x.coerceIn(safeBounds.left, safeBounds.right - params.width)
    params.y = params.y.coerceIn(safeBounds.top, safeBounds.bottom - params.height)
    if (removed || !added || layoutPending) return
    layoutPending = true
    root.postOnAnimation(layoutFrame)
  }

  private companion object {
    const val TAG = "PopupPlayerWindow"
    const val DEFAULT_ASPECT = 16f / 9f
    const val FRAME_GRACE_MS = 200L
    const val STARTUP_TIMEOUT_MS = 8_000L
    const val REFRESH_MS = 1_000L
    const val CONTROLS_HIDE_DELAY_MS = 3_000L
    const val SEEK_MAX = 1_000
  }
}
