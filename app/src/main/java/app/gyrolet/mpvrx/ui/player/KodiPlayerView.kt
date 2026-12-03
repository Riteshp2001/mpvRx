// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.view.Surface
import app.gyrolet.kodilib.KodiLib
import app.gyrolet.kodilib.VideoRect
import app.gyrolet.kodilib.VideoRectListener
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.DecoderPreferences
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Reuses the existing player layout and hands its render surfaces to the Kodi process. */
class KodiPlayerView(
  context: Context,
  attributes: AttributeSet,
) : PlaybackSurfaceHost(context, attributes),
  KoinComponent {
  private val decoderPreferences: DecoderPreferences by inject()
  private val appearancePreferences: AppearancePreferences by inject()
  private var directVideo = decoderPreferences.mediaCodecEmbed.get()
  private var callbacksEnabled = false
  private var lastFrameRate = 0f
  private val ready = MutableStateFlow(false)
  private val videoRectListener = VideoRectListener(::updateVideoRect)
  internal val surfaceReady = ready.asStateFlow()
  val isSurfaceReady: Boolean get() = ready.value
  var isExiting = false
  var onSurfaceReady: (() -> Unit)? = null
  var surfaceBindingEnabled = true
    set(value) {
      if (field == value) return
      field = value
      if (value) {
        ensureSurfaceAttached()
      } else {
        detachOwnedSurfaces()
      }
    }

  val sid: Int get() = PlaybackSession.getPropertyInt("sid") ?: -1
  val secondarySid: Int get() = -1
  val aid: Int get() = PlaybackSession.getPropertyInt("aid") ?: -1
  val usesDirectVideo: Boolean get() = directVideo

  init {
    setTextureRendering(!directVideo && appearancePreferences.liquidGlassEnabled.get())
  }

  internal fun initializeCoreSession(ownerIsActive: () -> Boolean): Result<Boolean> =
    PlaybackSession.initialize(context.applicationContext, ownerIsActive)

  internal fun attachSessionSurface() {
    callbacksEnabled = true
    ensureSurfaceAttached()
  }

  internal suspend fun awaitSurfaceReady(): Boolean {
    withContext(Dispatchers.Main.immediate) { ensureSurfaceAttached() }
    return isSurfaceReady || withTimeoutOrNull(4500) { surfaceReady.first { it } } == true
  }

  internal fun ensureSurfaceAttached(): Boolean {
    if (isExiting || !callbacksEnabled || !surfaceBindingEnabled) return false
    val surface = renderSurface?.takeIf { it.isValid } ?: return false
    if (directVideo) {
      val overlay = osdSurface?.takeIf { it.isValid } ?: return false
      if (!PlaybackSession.isOsdSurfaceAttachedTo(this) &&
        !PlaybackSession.bindOsdSurface(overlay, osdSurfaceWidth, osdSurfaceHeight, this)
      ) {
        return false
      }
    }
    if (PlaybackSession.isSurfaceAttachedTo(this)) return isSurfaceReady
    return PlaybackSession.bindSurface(
      surface,
      width,
      height,
      owner = this,
      ownerIsActive = { !isExiting && surfaceBindingEnabled },
      onRendererReady = {
        if (!isExiting && surfaceBindingEnabled) {
          ready.value = true
          updateFrameRate()
          onSurfaceReady?.invoke()
        }
      },
      onRendererFailed = { ready.value = false },
      hostsDirectOutput = directVideo,
    )
  }

  fun releaseSurface() {
    callbacksEnabled = false
    detachOwnedSurfaces()
  }

  private fun detachOwnedSurfaces() {
    ready.value = false
    lastFrameRate = 0f
    PlaybackSession.unbindSurface(this)
    PlaybackSession.unbindOsdSurface(this)
  }

  fun rebindCurrentSurface() {
    detachOwnedSurfaces()
    ensureSurfaceAttached()
  }

  internal fun refreshPausedFrameAfterForegroundReturn() {
    if (isSurfaceReady) PlaybackSession.redrawVideoFrame()
  }

  fun getVideoOutAspect(): Double? = PlaybackSession.getPropertyDouble("video-out-params/aspect")

  internal fun updateDirectVideo(enabled: Boolean) {
    if (directVideo == enabled) return
    detachOwnedSurfaces()
    directVideo = enabled
    setTextureRendering(!enabled && appearancePreferences.liquidGlassEnabled.get())
    updateVideoRect(KodiLib.videoRect.value)
    ensureSurfaceAttached()
  }

  internal fun updateFrameRate(fps: Double? = null) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !isSurfaceReady) return
    val frameRate = (fps ?: PlaybackSession.getPropertyDouble("container-fps"))?.toFloat() ?: return
    if (!frameRate.isFinite() || frameRate <= 0f || frameRate == lastFrameRate) return
    val surface = renderSurface?.takeIf { it.isValid } ?: return
    try {
      surface.setFrameRate(frameRate, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
      lastFrameRate = frameRate
    } catch (error: IllegalStateException) {
      Log.w("KodiPlayerView", "The display surface changed before updating its frame rate", error)
    }
  }

  override fun onRenderSurfaceAvailable(surface: Surface, width: Int, height: Int) {
    ensureSurfaceAttached()
  }

  override fun onRenderSurfaceSizeChanged(width: Int, height: Int) {
    if (!PlaybackSession.resizeSurface(width, height, this)) ensureSurfaceAttached()
  }

  override fun onRenderSurfaceDestroyed() = detachOwnedSurfaces()

  override fun onOsdSurfaceAvailable(surface: Surface, width: Int, height: Int) {
    if (directVideo) ensureSurfaceAttached()
  }

  override fun onOsdSurfaceSizeChanged(width: Int, height: Int) {
    if (directVideo && !PlaybackSession.resizeOsdSurface(width, height, this)) ensureSurfaceAttached()
  }

  override fun onOsdSurfaceDestroyed() {
    if (directVideo) detachOwnedSurfaces()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    KodiLib.addVideoRectListener(videoRectListener)
    updateVideoRect(KodiLib.videoRect.value)
  }

  override fun onDetachedFromWindow() {
    KodiLib.removeVideoRectListener(videoRectListener)
    releaseSurface()
    super.onDetachedFromWindow()
  }

  private fun updateVideoRect(rect: VideoRect) {
    setVideoRect(
      if (directVideo && !rect.isEmpty) {
        "${rect.guiWidth}:${rect.guiHeight}:${rect.left}:${rect.top}:${rect.right}:${rect.bottom}"
      } else {
        null
      },
    )
  }
}
