package app.gyrolet.mpvrx.ui.player

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import app.gyrolet.mpvrx.preferences.DisplayFrameRateMode
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.utils.device.FrameRatePolicy
import app.gyrolet.mpvrx.utils.device.SurfaceFrameRateRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

/**
 * Video on a secondary display (TV/HDMI). The phone's MPVView is unbound while this owns the
 * session surface, so this presentation owns the frame-rate vote for the external display too:
 * it negotiates with the external display's own modes (often non-seamless, which is why
 * [DisplayFrameRateMode.MatchContentAlways] exists) and withdraws the vote while paused/ended.
 */
class ExternalDisplayPresentation(
  context: Context,
  display: Display,
  private val onSurfaceStateChanged: (ExternalDisplayPresentation, Boolean) -> Unit,
) : Presentation(context, display) {
  private val surfaceOwner = Any()
  private var surfaceAvailable = false
  private val frameRateRequester = SurfaceFrameRateRequester(TAG)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var frameRateJob: Job? = null
  private var surfaceView: SurfaceView? = null
  var isSurfaceReady = false
    private set

  private fun updateSurfaceState(ready: Boolean) {
    if (isSurfaceReady == ready) return
    isSurfaceReady = ready
    onSurfaceStateChanged(this, ready)
  }

  private val playerPreferences: PlayerPreferences?
    get() = runCatching { GlobalContext.get().get<PlayerPreferences>() }.getOrNull()

  /** Applies the current frame-rate vote to the external surface, if it is bound and valid. */
  private fun applyFrameRate() {
    val surface =
      surfaceView
        ?.holder
        ?.surface
        ?.takeIf { it.isValid } ?: return
    if (!surfaceAvailable || !PlaybackSession.state.value.surfaceAttached) return
    val preferences = playerPreferences
    val mode =
      preferences?.let { FrameRatePolicy.resolvedMode(context, it) }
        ?: DisplayFrameRateMode.MatchContentSeamless
    val content =
      PlaybackSession
        .getPropertyDouble("container-fps")
        ?.takeIf { it.isFinite() && it > 0.0 && it <= 1000.0 }
        ?.toFloat()
    val pausedOrEnded =
      PlaybackSession.state.value.paused ||
        PlaybackSession.propBoolean["pause"].value == true ||
        PlaybackSession.propBoolean["eof-reached"].value == true
    val request =
      FrameRatePolicy.surfaceRequest(
        mode = mode,
        contentRate = content,
        preferredRate = null,
        display = display,
        systemPrefersAlways =
          FrameRatePolicy.systemMatchContentPreference(context) == DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS,
        pausedOrEnded = pausedOrEnded,
      )
    frameRateRequester.apply(surface, request)
  }

  /** Re-negotiates whenever the content rate or pause/EOF state changes while bound. */
  private fun startFrameRateObservation() {
    frameRateJob?.cancel()
    frameRateJob =
      scope.launch {
        combine(
          PlaybackSession.propDouble["container-fps"],
          PlaybackSession.propBoolean["pause"],
          PlaybackSession.propBoolean["eof-reached"],
        ) { fps, paused, eof -> Triple(fps, paused, eof) }
          .distinctUntilChanged()
          .collect { applyFrameRate() }
      }
  }

  private fun stopFrameRateObservation() {
    frameRateJob?.cancel()
    frameRateJob = null
    frameRateRequester.reset()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window?.decorView?.setBackgroundColor(android.graphics.Color.BLACK)

    val externalSurfaceView = SurfaceView(context)
    surfaceView = externalSurfaceView
    externalSurfaceView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
    externalSurfaceView.holder.addCallback(
      object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
          surfaceAvailable = true
          updateSurfaceState(
            PlaybackSession.bindSurface(
              surface = holder.surface,
              width = externalSurfaceView.width,
              height = externalSurfaceView.height,
              owner = surfaceOwner,
              ownerIsActive = { surfaceAvailable },
            ),
          )
          if (isSurfaceReady) {
            applyFrameRate()
            startFrameRateObservation()
          }
        }

        override fun surfaceChanged(
          holder: SurfaceHolder,
          format: Int,
          width: Int,
          height: Int,
        ) {
          if (isSurfaceReady) {
            PlaybackSession.resizeSurface(width, height, surfaceOwner)
          } else {
            updateSurfaceState(
              PlaybackSession.bindSurface(
                surface = holder.surface,
                width = width,
                height = height,
                owner = surfaceOwner,
                ownerIsActive = { surfaceAvailable },
              ),
            )
          }
          if (isSurfaceReady) {
            applyFrameRate()
            startFrameRateObservation()
          }
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
          surfaceAvailable = false
          stopFrameRateObservation()
          PlaybackSession.unbindSurface(surfaceOwner)
          updateSurfaceState(false)
        }
      },
    )
    setContentView(
      externalSurfaceView,
      ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
  }

  private companion object {
    const val TAG = "ExternalDisplay"
  }
}
