/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.viewinterop.AndroidView
import app.gyrolet.mpvrx.preferences.MpvConfigControlledFeatures
import app.gyrolet.mpvrx.preferences.MpvConfigOverridePolicy
import app.gyrolet.mpvrx.ui.player.screenshot.compositeScreenshotOverlay
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * HDR stays on a native SurfaceView: Android tone-maps TextureView content into the app window's
 * SDR buffer. [liquidGlassInHdr] is the user's explicit opt-in to that trade for live glass.
 * [mediaCodecEmbed] always does too: MediaCodec draws its frames straight into the SurfaceView.
 */
internal fun shouldUseTextureRendering(
  liquidGlass: Boolean,
  hdrOutput: Boolean,
  liquidGlassInHdr: Boolean,
  mediaCodecEmbed: Boolean,
): Boolean {
  if (!liquidGlass || mediaCodecEmbed) return false
  if (liquidGlassInHdr) return true
  return !hdrOutput && !MpvConfigOverridePolicy.ownsAny(MpvConfigControlledFeatures.HDR_OUTPUT)
}

/** mpvlib 1.1.8.4+: where direct MediaCodec output (vo=mediacodec_embed) needs the video view. */
internal const val ANDROID_VIDEO_RECT = "android-video-rect"

/** `android-video-rect` ("w:h:left:top:right:bottom"): the video bounds within a w*h viewport. */
internal data class MpvVideoRect(
  val viewportWidth: Int,
  val viewportHeight: Int,
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
) {
  fun scaledTo(
    width: Int,
    height: Int,
  ): Rect {
    val sx = width.toDouble() / viewportWidth
    val sy = height.toDouble() / viewportHeight

    fun coord(
      value: Int,
      scale: Double,
    ) = Math.round(value * scale).coerceIn(-MAX_COORD, MAX_COORD).toInt()
    return Rect(coord(left, sx), coord(top, sy), coord(right, sx), coord(bottom, sy))
  }

  companion object {
    // Far beyond any usable zoom, but inside View's measurable size.
    private const val MAX_COORD = 1L shl 22

    fun fromOsdDimensions(node: MPVNode?): MpvVideoRect? {
      val dimensions = node?.asMap() ?: return null

      fun dimension(name: String) = dimensions[name]?.asInt()?.coerceIn(-MAX_COORD, MAX_COORD)?.toInt()
      val width = dimension("w")?.takeIf { it > 0 } ?: return null
      val height = dimension("h")?.takeIf { it > 0 } ?: return null
      val left = dimension("ml") ?: return null
      val top = dimension("mt") ?: return null
      val right = width - (dimension("mr") ?: return null)
      val bottom = height - (dimension("mb") ?: return null)
      return MpvVideoRect(width, height, left, top, right, bottom).takeIf { right > left && bottom > top }
    }

    fun parse(value: String?): MpvVideoRect? {
      val parts = value?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
      if (parts.size != 6) return null
      val rect = MpvVideoRect(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5])
      return rect.takeIf {
        it.viewportWidth > 0 && it.viewportHeight > 0 && it.right > it.left && it.bottom > it.top
      }
    }
  }
}

/** Keeps one MPV surface owner while choosing a native or Compose-recordable renderer. */
abstract class MpvSurfaceHost(
  context: Context,
  attributes: AttributeSet,
) : FrameLayout(context, attributes) {
  internal var renderSurface: Surface? = null
    private set
  internal var videoBackdrop: LayerBackdrop? by mutableStateOf(null)
    private set
  private var ownsSurface = false
  private var rendererEpoch = 0
  private var textureRendering: Boolean? = null
  private var osdLayer: TextureView? = null
  internal var osdSurface: Surface? = null
    private set
  internal var osdSurfaceWidth = 0
    private set
  internal var osdSurfaceHeight = 0
    private set
  private var videoView: View? = null
  private var videoRect: MpvVideoRect? = null
  internal val directVideoSurface: Boolean get() = videoRect != null
  internal val cropBufferFrame: Rect? get() = (videoView as? SurfaceView)?.holder?.surfaceFrame

  // The new TextureView can be attached to mpv before it receives a drawable video frame.
  // Expose its first real buffer update so the controls never sample a blank HDR/SDR layer.
  private val textureFrameReady = MutableStateFlow(false)
  internal val textureFrameReadyState: StateFlow<Boolean> = textureFrameReady

  internal val isTextureSurface: Boolean
    get() = textureRendering == true

  /**
   * HDR color-space/shader changes can replace the pixels behind an existing TextureView
   * without replacing its Android Surface. Hide the old glass sample until that view posts
   * another frame; changing the renderer itself resets this flag in setTextureRendering().
   */
  internal fun invalidateTextureFrameReadiness() {
    if (textureRendering == true) textureFrameReady.value = false
  }

  protected abstract fun onRenderSurfaceAvailable(
    surface: Surface,
    width: Int,
    height: Int,
  )

  protected abstract fun onRenderSurfaceSizeChanged(
    width: Int,
    height: Int,
  )

  protected abstract fun onRenderSurfaceDestroyed()

  protected open fun onOsdSurfaceAvailable(
    surface: Surface,
    width: Int,
    height: Int,
  ) {}

  protected open fun onOsdSurfaceSizeChanged(
    width: Int,
    height: Int,
  ) {}

  protected open fun onOsdSurfaceDestroyed() {}

  /**
   * MediaCodec stretches every frame over its whole Surface, so direct output (mediacodec_embed)
   * only shows mpv's aspect, crop, zoom and pan once the video view covers [ANDROID_VIDEO_RECT].
   * The subtitle overlay stays full size. null, as with every GPU output, restores the full view.
   */
  internal fun setVideoRect(value: String?) {
    val rect = MpvVideoRect.parse(value)
    if (rect == videoRect) return
    videoRect = rect
    requestLayout()
  }

  // mpv's viewport stays the whole player while the video view itself is moved and resized.
  private fun reportedSize(
    surfaceWidth: Int,
    surfaceHeight: Int,
  ): Pair<Int, Int> =
    if (videoRect != null && width > 0 && height > 0) width to height else surfaceWidth to surfaceHeight

  private fun videoBounds(): Rect? {
    val rect = videoRect ?: return null
    if (measuredWidth <= 0 || measuredHeight <= 0) return null
    return rect.scaledTo(measuredWidth, measuredHeight).takeIf { it.width() > 0 && it.height() > 0 }
  }

  /**
   * mpv cannot take screenshots on vo=mediacodec_embed, so copy the frame MediaCodec last queued to
   * the video Surface at [width]x[height] (the video's native size, so no black bars). With
   * [includeOverlay] the subtitle/OSD layer over the picture is drawn on top.
   */
  internal suspend fun captureDirectVideoFrame(
    width: Int,
    height: Int,
    includeOverlay: Boolean,
    isHdr: Boolean = false,
  ): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || width <= 0 || height <= 0) return null
    val surface = renderSurface?.takeIf { it.isValid } ?: return null
    val frame =
      suspendCancellableCoroutine<Bitmap?> { continuation ->
        val bitmap =
          if (!isHdr && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Bitmap.createBitmap(
              width,
              height,
              Bitmap.Config.ARGB_8888,
              true,
              ColorSpace.get(ColorSpace.Named.BT709),
            )
          } else {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
          }
        try {
          PixelCopy.request(
            surface,
            bitmap,
            { result ->
              if (result == PixelCopy.SUCCESS) {
                if (!isHdr && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                  bitmap.setColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                }
                continuation.resume(bitmap) { _, undelivered, _ -> undelivered.recycle() }
              } else {
                bitmap.recycle()
                continuation.resume(null)
              }
            },
            Handler(Looper.getMainLooper()),
          )
        } catch (_: IllegalArgumentException) {
          bitmap.recycle()
          continuation.resume(null)
        }
      } ?: return null
    var completed = false
    try {
      if (includeOverlay) drawOsdOverlay(frame)
      completed = true
      return frame
    } finally {
      if (!completed) frame.recycle()
    }
  }

  private suspend fun drawOsdOverlay(frame: Bitmap) =
    withContext(Dispatchers.Main) {
      val layer = osdLayer?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 } ?: return@withContext
      if (width <= 0 || height <= 0) return@withContext
      val hostLocation = IntArray(2).also(::getLocationInWindow)
      val layerLocation = IntArray(2).also(layer::getLocationInWindow)
      val picture = videoBounds() ?: Rect(0, 0, width, height)
      picture.offset(hostLocation[0] - layerLocation[0], hostLocation[1] - layerLocation[1])
      // TextureView readback must stay on the main thread; use its view-sized copy off-thread.
      val overlay = layer.bitmap ?: return@withContext
      try {
        withContext(Dispatchers.Default) { compositeScreenshotOverlay(frame, overlay, picture) }
      } finally {
        overlay.recycle()
      }
    }

  internal fun ambientCaptureBounds(picture: MpvVideoRect): Rect? {
    if (width <= 0 || height <= 0) return null
    val directPicture = videoBounds()
    val region = directPicture?.let { Rect(it) } ?: picture.scaledTo(width, height)
    if (!region.intersect(0, 0, width, height)) return null
    // Direct MediaCodec has a separate surface fitted to the picture, not the viewport.
    if (directPicture != null) region.offset(-directPicture.left, -directPicture.top)
    return region
  }

  override fun onMeasure(
    widthMeasureSpec: Int,
    heightMeasureSpec: Int,
  ) {
    super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    val bounds = videoBounds() ?: return
    videoView?.measure(
      MeasureSpec.makeMeasureSpec(bounds.width(), MeasureSpec.EXACTLY),
      MeasureSpec.makeMeasureSpec(bounds.height(), MeasureSpec.EXACTLY),
    )
  }

  override fun onLayout(
    changed: Boolean,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
  ) {
    super.onLayout(changed, left, top, right, bottom)
    val bounds = videoBounds() ?: return
    videoView?.layout(bounds.left, bounds.top, bounds.right, bounds.bottom)
  }

  override fun onSizeChanged(
    w: Int,
    h: Int,
    oldw: Int,
    oldh: Int,
  ) {
    super.onSizeChanged(w, h, oldw, oldh)
    // A moved video view may keep its size, so report the new player size from here.
    if (videoRect != null && renderSurface != null && w > 0 && h > 0) onRenderSurfaceSizeChanged(w, h)
  }

  /**
   * FongMi build: mpv draws subtitles, statistics and its OSD on [layer] instead of the video
   * Surface. The layer is a transparent window View above YouTube Ambient and the album art but
   * below the player controls, so it is composited in that order with either video renderer and
   * stays visible in Picture-in-Picture. null hands the OSD back to the video Surface.
   */
  internal fun setOsdLayer(layer: TextureView?) {
    if (osdLayer === layer) return
    osdLayer?.surfaceTextureListener = null
    releaseOsdSurface()
    osdLayer = layer
    if (layer == null) return
    layer.isOpaque = false
    layer.surfaceTextureListener =
      object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(
          texture: SurfaceTexture,
          width: Int,
          height: Int,
        ) {
          if (layer === osdLayer) provideOsdSurface(Surface(texture), width, height)
        }

        override fun onSurfaceTextureSizeChanged(
          texture: SurfaceTexture,
          width: Int,
          height: Int,
        ) {
          if (layer !== osdLayer || osdSurface == null) return
          osdSurfaceWidth = width
          osdSurfaceHeight = height
          onOsdSurfaceSizeChanged(width, height)
        }

        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
          // mpv detaches synchronously first; only then may TextureView release the texture.
          if (layer === osdLayer) releaseOsdSurface()
          return true
        }

        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
      }
    val texture = layer.surfaceTexture
    if (layer.isAvailable && texture != null) provideOsdSurface(Surface(texture), layer.width, layer.height)
  }

  private fun provideOsdSurface(
    surface: Surface,
    width: Int,
    height: Int,
  ) {
    releaseOsdSurface()
    osdSurface = surface
    osdSurfaceWidth = width
    osdSurfaceHeight = height
    onOsdSurfaceAvailable(surface, width, height)
  }

  private fun releaseOsdSurface() {
    val surface = osdSurface ?: return
    onOsdSurfaceDestroyed()
    osdSurface = null
    osdSurfaceWidth = 0
    osdSurfaceHeight = 0
    surface.release()
  }

  /** Only changes for an appearance/HDR preference, never when controls appear or disappear. */
  internal fun setTextureRendering(enabled: Boolean) {
    if (textureRendering == enabled) return
    val wasConfigured = textureRendering != null
    textureRendering = enabled
    textureFrameReady.value = false
    val epoch = ++rendererEpoch
    // A TextureView may clear its Surface before the preference collector switches renderers.
    // Explicitly detach the old native VO on every real mode change, even when renderSurface
    // is already null, so the replacement SurfaceView can bind without inheriting a stale wid.
    if (wasConfigured) onRenderSurfaceDestroyed()
    if (ownsSurface) renderSurface?.release()
    renderSurface = null
    ownsSurface = false
    videoBackdrop = null
    (getChildAt(0) as? ComposeView)?.disposeComposition()
    removeAllViews()
    videoView = null
    descendantFocusability = FOCUS_BLOCK_DESCENDANTS

    fun available(
      surface: Surface,
      width: Int,
      height: Int,
      owned: Boolean,
    ) {
      if (epoch != rendererEpoch) {
        if (owned) surface.release()
        return
      }
      renderSurface = surface
      ownsSurface = owned
      val (reportedWidth, reportedHeight) = reportedSize(width, height)
      onRenderSurfaceAvailable(surface, reportedWidth, reportedHeight)
    }

    fun sizeChanged(
      width: Int,
      height: Int,
    ) {
      if (epoch != rendererEpoch) return
      val (reportedWidth, reportedHeight) = reportedSize(width, height)
      onRenderSurfaceSizeChanged(reportedWidth, reportedHeight)
    }

    fun destroyed() {
      if (epoch != rendererEpoch) return
      textureFrameReady.value = false
      onRenderSurfaceDestroyed()
      if (ownsSurface) renderSurface?.release()
      renderSurface = null
      ownsSurface = false
    }

    val child =
      if (enabled) {
        ComposeView(context).apply {
          setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
          consumeWindowInsets = false
          setContent {
            val scene = rememberLayerBackdrop()
            DisposableEffect(scene) {
              if (epoch == rendererEpoch) videoBackdrop = scene
              onDispose { if (videoBackdrop === scene) videoBackdrop = null }
            }
            Box(Modifier.fillMaxSize().background(Color.Black).layerBackdrop(scene)) {
              AndroidView(
                modifier =
                  Modifier.fillMaxSize().graphicsLayer {
                    // Issue #82's stable compositing path: record the actual TextureView GPU layer.
                    // No getBitmap, PixelCopy, timer, or second video decoder is involved.
                    alpha = 0.999f
                  },
                factory = { viewContext ->
                  TextureView(viewContext).apply {
                    isOpaque = true
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    surfaceTextureListener =
                      object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                          texture: SurfaceTexture,
                          width: Int,
                          height: Int,
                        ) {
                          available(Surface(texture), width, height, owned = true)
                        }

                        override fun onSurfaceTextureSizeChanged(
                          texture: SurfaceTexture,
                          width: Int,
                          height: Int,
                        ) {
                          sizeChanged(width, height)
                        }

                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                          destroyed()
                          return true // TextureView owns and releases the SurfaceTexture after MPV detaches.
                        }

                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                          if (epoch == rendererEpoch && !textureFrameReady.value) {
                            textureFrameReady.value = true
                          }
                        }
                      }
                  }
                },
              )
            }
          }
        }
      } else {
        SurfaceView(context).apply {
          holder.addCallback(
            object : SurfaceHolder.Callback {
              override fun surfaceCreated(holder: SurfaceHolder) {
                available(holder.surface, this@apply.width, this@apply.height, owned = false)
              }

              override fun surfaceChanged(
                holder: SurfaceHolder,
                format: Int,
                width: Int,
                height: Int,
              ) {
                sizeChanged(width, height)
              }

              override fun surfaceDestroyed(holder: SurfaceHolder) = destroyed()
            },
          )
        }
      }
    addView(child, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    videoView = child
  }
}

// Dynamic crop by Nikitendo, Mpv-infinity PR #238 (ea76c343), adapted for mpvRx with permission.
// https://github.com/ZHINFINITY/Mpv-infinity/pull/238
internal val PlaybackSessionState.readyForCrop: Boolean
  get() =
    generation > 0L && generation == activeGeneration && currentItem != null &&
      (phase == PlaybackPhase.READY || phase == PlaybackPhase.BACKGROUND)

// time-pos notifications can coalesce while the main thread is busy, especially at 4x.
internal fun cropClockJump(
  deltaSeconds: Double,
  elapsedMs: Long,
  speed: Double?,
  paused: Boolean,
): Boolean {
  val rate = speed?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
  val expected = if (paused) 0.0 else elapsedMs.coerceAtLeast(0L) * rate / 1000.0
  return deltaSeconds < -0.1 || deltaSeconds > expected + 0.5
}

/** Keep the media baseline across a pause, but exclude paused time from expected playback. */
internal class CropPlaybackClock {
  private var lastTime: Double? = null
  private var lastUpdate = 0L
  private var paused = false

  fun onPauseChanged(
    value: Boolean,
    now: Long,
  ) {
    if (paused && !value) lastUpdate = now
    paused = value
  }

  fun advanced(
    seconds: Double,
    now: Long,
    speed: Double?,
  ): Boolean {
    val delta = seconds - (lastTime ?: seconds)
    val jump = cropClockJump(delta, now - lastUpdate, speed, paused)
    lastUpdate = now
    lastTime = seconds
    return jump
  }
}

// Even on a paused image a new format needs up to three agreeing samples.
// Drive confirmations from copy completion, never a polling loop.
internal class CropConfirmation {
  private var remaining = 0
  private var streak = 0
  private var lastInset: Int? = null

  fun reset() {
    remaining = 9
    streak = 0
    lastInset = null
  }

  fun needsAnother(inset: Int?): Boolean {
    if (remaining <= 0 || streak >= 3) return false
    // A paused seek can still return the old buffer on the first read.
    streak =
      when {
        inset == null -> 0
        inset == lastInset -> streak + 1
        else -> 1
      }
    lastInset = inset
    remaining--
    return remaining > 0 && streak < 3
  }
}

/** Main-thread timing of surface reads. A retry never schedules a second retry. */
internal class CropReadSchedule(
  private val eligible: () -> Boolean,
  private val postAt: (Long, () -> Unit) -> Unit,
  private val retry: () -> Unit,
) {
  private var deadline = 0L
  private var failures = 0
  private var revision = 0L

  fun reset() {
    revision++
    deadline = 0L
    failures = 0
  }

  fun ready(now: Long) = now >= deadline && eligible()

  fun started(now: Long) {
    revision++
    deadline = now + 25L
  }

  fun succeeded() {
    failures = 0
  }

  fun failed(
    now: Long,
    allowRetry: Boolean,
  ) {
    deadline = now + (64L shl failures).coerceAtMost(1000L)
    failures = (failures + 1).coerceAtMost(4)
    if (!allowRetry) return
    val token = revision
    postAt(deadline) {
      // Both a seek and a detach reset this schedule. A normal read can also win the race.
      if (revision == token && eligible()) retry()
    }
  }
}

/**
 * No frame goes through this object on the way to the display. PixelCopy reads a
 * downscaled sample of the most recently queued buffer. Only the Android surface's
 * geometry can change. Direct output therefore trades exact cut timing for HDR fidelity.
 */
internal class SurfaceCropController(
  private val eligible: () -> Boolean = { true },
  private val paused: () -> Boolean = { false },
  private val applyScale: (Float) -> Unit,
) {
  private val main = Handler(Looper.getMainLooper())
  private val thread = HandlerThread("dynamic-crop")
  private val worker by lazy {
    thread.start()
    Handler(thread.looper)
  }
  private val detector = LetterboxDetector()
  private var tracker = LetterboxTracker()

  @Volatile private var sampleEpoch = 0L
  private val confirmation = CropConfirmation()
  private val reads =
    CropReadSchedule(
      eligible,
      postAt = { deadline, retry -> main.postAtTime({ retry() }, deadline) },
      retry = { requestSample(allowRetry = false) },
    )
  private val pixels by lazy { IntArray(LetterboxDetector.WIDTH * LetterboxDetector.HEIGHT) }
  private val bitmap by lazy {
    Bitmap.createBitmap(LetterboxDetector.WIDTH, LetterboxDetector.HEIGHT, Bitmap.Config.ARGB_8888)
  }
  private var view: View? = null

  // mpv renders its own side bars into the output buffer. The direct decoder
  // already has the source aspect, and is centered by its parent.
  private var fittedAspect: Double? = null
  private var surface: MpvSurfaceHost? = null
  private var generation = 0L
  private var pending = false
  private var scale = 1f
  private var released = false
  private val layout =
    View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
      if (r - l != oldR - oldL || b - t != oldB - oldT) {
        // Layout is not evidence that the video switched aspect ratio.
        resize()
        onSeek()
        sample()
      }
    }

  private fun pictureWidth(output: MpvSurfaceHost): Int =
    fittedAspect?.let { fittedVideoWidth(output.width, output.height, it) } ?: output.width

  private fun resize() {
    val width = view?.width ?: return
    val output = surface ?: return
    if (width > 0 && output.width > 0 && output.height > 0) {
      updateScale(tracker.scale(width, pictureWidth(output)))
    }
  }

  fun attachMpv(
    output: MpvSurfaceHost,
    displayAspect: Double,
  ) {
    if (released) return
    detach()
    tracker = LetterboxTracker(directNative = output.directVideoSurface)
    fittedAspect = displayAspect
    view = output
    surface = output
    output.addOnLayoutChangeListener(layout)
    sample()
  }

  fun onSeek() {
    sampleEpoch++
    confirmation.reset()
    reads.reset()
    tracker.interrupt()
  }

  fun detach() {
    generation++
    surface?.removeOnLayoutChangeListener(layout)
    view?.removeOnLayoutChangeListener(layout)
    fittedAspect = null
    view = null
    surface = null
    onSeek()
    tracker.reset()
    updateScale(1f)
  }

  fun release() {
    detach()
    released = true
    if (thread.isAlive) thread.quitSafely()
  }

  private fun updateScale(value: Float) {
    if (scale == value) return
    scale = value
    applyScale(value)
  }

  // True only when a read was accepted. At most one readback can be in flight.
  fun sample(): Boolean = requestSample(allowRetry = true)

  private fun requestSample(allowRetry: Boolean): Boolean {
    val target = view ?: return false
    val output = surface ?: return false
    val now = SystemClock.uptimeMillis()
    if (pending || !reads.ready(now) || !output.isShown) return false
    val w = pictureWidth(output)
    val h = output.height
    val maxWidth = target.width
    val source = output.renderSurface ?: return false
    val direct = output.directVideoSurface
    if (w <= 0 || h <= 0 || maxWidth <= w || !source.isValid) return false
    // PixelCopy reads the original buffer, independently of the applied View scale.
    // Avoid feeding either the pillarboxes or the previous zoom back to detection.
    val rect =
      if (!direct) {
        val frame = output.cropBufferFrame
        val bufferWidth = frame?.width() ?: output.width
        val bufferHeight = frame?.height() ?: output.height
        if (bufferWidth <= 0 || bufferHeight <= 0) return false
        val side = ((output.width - w).toLong() * bufferWidth / (2L * output.width)).toInt()
        Rect(side, 0, bufferWidth - side, bufferHeight)
      } else {
        null
      }
    val token = generation
    val epoch = sampleEpoch
    pending = true
    reads.started(now)
    worker.post {
      fun finish(
        result: LetterboxDetector.Evidence?,
        failed: Boolean = false,
      ) {
        main.post {
          pending = false
          if (token != generation || epoch != sampleEpoch || source !== output.renderSurface ||
            w != pictureWidth(output) || h != output.height || maxWidth != target.width
          ) {
            // A paused seek may have delivered its only frame while this copy was pending.
            reads.reset()
            sample()
          } else if (eligible()) {
            // A pinch may also have started while PixelCopy was in flight.
            val pausedRead = paused()
            val confirm = pausedRead && confirmation.needsAnother(result?.inset)
            if (failed) {
              reads.failed(SystemClock.uptimeMillis(), allowRetry && (!pausedRead || confirm))
            } else {
              reads.succeeded()
            }
            tracker.observe(result, failed = failed)
            resize()
            if (confirm && !failed) {
              main.postDelayed({
                if (epoch == sampleEpoch && paused()) sample()
              }, 128L)
            }
          }
        }
      }
      try {
        PixelCopy.request(source, rect, bitmap, { status ->
          if (status == PixelCopy.SUCCESS) {
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            finish(if (direct) detector.measureDirect(pixels) else detector.measure(pixels))
          } else {
            finish(null, failed = true)
          }
        }, worker)
      } catch (_: RuntimeException) {
        // Surface destroyed between checking isValid and requesting the copy.
        finish(null, failed = true)
      }
    }
    return true
  }
}
