/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.SeekbarStyle
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.DampedDragAnimation
import app.gyrolet.mpvrx.ui.liquidglass.LocalKyantPlayerBackdrop
import app.gyrolet.mpvrx.ui.liquidglass.drawCapsuleTint
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassEffects
import app.gyrolet.mpvrx.ui.liquidglass.rememberLiquidGlassSettings
import app.gyrolet.mpvrx.ui.player.SkipSegment
import app.gyrolet.mpvrx.ui.player.SkipSegmentType
import app.gyrolet.mpvrx.ui.player.clip.ClipEditorUiState
import app.gyrolet.mpvrx.ui.player.controls.LocalPlayerButtonsClickEvent
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.visualizer.AudioFeatures
import app.gyrolet.mpvrx.ui.player.visualizer.VisualizerPalette
import app.gyrolet.mpvrx.ui.player.visualizer.WaveVisualizerOverlay
import app.gyrolet.mpvrx.ui.theme.AppConnectedControlShapeTokens
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.theme.themeComponentColor
import app.gyrolet.mpvrx.ui.theme.themeProgressColor
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.utils.device.DeviceFormFactor
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.GesturePreferences
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics
import dev.vivvvek.seeker.Segment
import org.koin.compose.koinInject
import `is`.xyz.mpv.Utils
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val READ_AHEAD_TRACK_ALPHA = 0.40f
private const val EMPTY_TRACK_ALPHA = 0.24f

private fun liquidSeekbarTrackHeight(paused: Boolean): Dp = if (paused) 8.dp else 6.dp

@Composable
private fun rememberSeekbarTrackAlphas(): Pair<Float, Float> = READ_AHEAD_TRACK_ALPHA to EMPTY_TRACK_ALPHA

private fun bufferedEndPx(
  bufferPosition: Float?,
  duration: Float,
  trackWidth: Float,
  playedPx: Float,
): Float {
  if (duration <= 0f || trackWidth <= 0f) {
    return playedPx
  }
  val playedPosition = (playedPx / trackWidth * duration).coerceIn(0f, duration)
  val bufferedUntil = normalizedReadAheadValue(bufferPosition, playedPosition, duration)
  return (bufferedUntil / duration * trackWidth).coerceIn(playedPx, trackWidth)
}

/**
 * Normalizes mpv's absolute `demuxer-cache-time` endpoint for both the visible
 * buffered range and Seeker's read-ahead state. The indicator must never trail
 * the committed playback position or extend beyond the media duration.
 */
private fun normalizedReadAheadValue(
  bufferPosition: Float?,
  playedPosition: Float,
  duration: Float,
): Float {
  if (duration <= 0f) return 0f
  val safePlayedPosition = playedPosition.takeIf { it.isFinite() }?.coerceIn(0f, duration) ?: 0f
  val safeBufferPosition =
    bufferPosition
      ?.takeIf { it.isFinite() && it > 0f }
      ?: safePlayedPosition
  return safeBufferPosition.coerceIn(safePlayedPosition, duration)
}

private val segmentDrawPath = ThreadLocal.withInitial { Path() }
private val bufferClipPath = ThreadLocal.withInitial { Path() }

/**
 * Draws the linear seekbar as stacked layers instead of assigning one color to
 * each sub-range. Keeping the unplayed track underneath is important: it lets
 * the cache/read-ahead layer terminate with a real rounded cap without leaving
 * transparent wedges at the cap corners. Normal, Slim, Standard, Thick, Liquid,
 * and the flattened Wavy style all share this renderer, so skip segments and
 * end-cap geometry stay identical across every pill track.
 */
private fun DrawScope.drawSeekbarTrackSegments(
  segments: List<SeekbarTrackSegment>,
  playedPx: Float,
  bufferedPx: Float,
  centerY: Float,
  trackHeight: Float,
  playedColor: Color,
  bufferedColor: Color,
  unplayedColor: Color,
  skipSpans: List<SeekbarSkipSpan> = emptyList(),
) {
  if (trackHeight <= 0f || size.width <= 0f || segments.isEmpty()) return

  val outerRadius = trackHeight / 2f
  val innerRadius = minOf(2.dp.toPx(), outerRadius)
  val cornerOuter = CornerRadius(outerRadius)
  val cornerInner = CornerRadius(innerRadius)
  val cornerZero = CornerRadius.Zero
  val reusablePath = segmentDrawPath.get() ?: Path().also { segmentDrawPath.set(it) }
  val reusableBufferPath = bufferClipPath.get() ?: Path().also { bufferClipPath.set(it) }
  val edgeEpsilon = 0.5f
  val trackTop = centerY - outerRadius
  val trackBottom = centerY + outerRadius
  val resolvedSkips = resolveSeekbarSkipSpans(skipSpans, size.width, 3.dp.toPx())

  fun cornerFor(radius: Float): CornerRadius =
    when {
      radius == outerRadius -> cornerOuter
      radius == innerRadius -> cornerInner
      radius == 0f -> cornerZero
      else -> CornerRadius(radius)
    }

  fun drawPiece(
    startX: Float,
    endX: Float,
    color: Color,
    leftRadius: Float,
    rightRadius: Float,
  ) {
    if (endX - startX < edgeEpsilon) return
    val cLeft = cornerFor(leftRadius)
    val cRight = cornerFor(rightRadius)
    reusablePath.reset()
    reusablePath.addRoundRect(
      RoundRect(
        left = startX,
        top = trackTop,
        right = endX,
        bottom = trackBottom,
        topLeftCornerRadius = cLeft,
        bottomLeftCornerRadius = cLeft,
        topRightCornerRadius = cRight,
        bottomRightCornerRadius = cRight,
      ),
    )
    drawPath(reusablePath, color)
  }

  fun segmentLeftRadius(segment: SeekbarTrackSegment): Float =
    if (segment.start <= edgeEpsilon) outerRadius else innerRadius

  fun segmentRightRadius(segment: SeekbarTrackSegment): Float =
    if (segment.end >= size.width - edgeEpsilon) outerRadius else innerRadius

  fun drawSingleSegmentLayer(
    segment: SeekbarTrackSegment,
    rangeStart: Float,
    rangeEnd: Float,
    color: Color,
    roundRangeEnd: Boolean = false,
  ) {
    val pieceStart = maxOf(segment.start, rangeStart)
    val pieceEnd = minOf(segment.end, rangeEnd)
    if (pieceEnd - pieceStart < edgeEpsilon) return

    val startsAtSegmentBoundary = pieceStart <= segment.start + edgeEpsilon
    val endsAtSegmentBoundary = pieceEnd >= segment.end - edgeEpsilon
    val leftRadius = if (startsAtSegmentBoundary) segmentLeftRadius(segment) else 0f
    val rightRadius =
      when {
        endsAtSegmentBoundary -> segmentRightRadius(segment)
        roundRangeEnd && pieceEnd >= rangeEnd - edgeEpsilon -> outerRadius
        else -> 0f
      }
    drawPiece(pieceStart, pieceEnd, color, leftRadius, rightRadius)
  }

  if (resolvedSkips.isEmpty()) {
    fun drawRange(
      rangeStart: Float,
      rangeEnd: Float,
      color: Color,
      roundRangeEnd: Boolean = false,
    ) {
      val safeStart = rangeStart.takeIf { it.isFinite() }?.coerceIn(0f, size.width) ?: 0f
      val safeEnd = rangeEnd.takeIf { it.isFinite() }?.coerceIn(safeStart, size.width) ?: safeStart
      if (safeEnd - safeStart < edgeEpsilon) return
      segments.forEach { segment ->
        drawSingleSegmentLayer(segment, safeStart, safeEnd, color, roundRangeEnd)
      }
    }

    drawRange(0f, size.width, unplayedColor)
    if (bufferedPx > playedPx) {
      drawRange(playedPx, bufferedPx, bufferedColor, roundRangeEnd = true)
    }
    if (playedPx > 0f) {
      drawRange(0f, playedPx, playedColor)
    }
    return
  }

  val safePlayedPx = playedPx.takeIf { it.isFinite() }?.coerceIn(0f, size.width) ?: 0f
  val safeBufferedPx =
    bufferedPx.takeIf { it.isFinite() }?.coerceIn(safePlayedPx, size.width) ?: safePlayedPx

  segments.forEach { segment ->
    if (segment.end - segment.start < edgeEpsilon) return@forEach
    if (!hasSkipSpanOverlap(segment.start, segment.end, resolvedSkips)) {
      drawSingleSegmentLayer(segment, 0f, size.width, unplayedColor)
      if (safeBufferedPx > safePlayedPx) {
        drawSingleSegmentLayer(segment, safePlayedPx, safeBufferedPx, bufferedColor, roundRangeEnd = true)
      }
      if (safePlayedPx > 0f) {
        drawSingleSegmentLayer(segment, 0f, safePlayedPx, playedColor)
      }
      return@forEach
    }

    val cLeft = cornerFor(segmentLeftRadius(segment))
    val cRight = cornerFor(segmentRightRadius(segment))
    reusablePath.reset()
    reusablePath.addRoundRect(
      RoundRect(
        left = segment.start,
        top = trackTop,
        right = segment.end,
        bottom = trackBottom,
        topLeftCornerRadius = cLeft,
        bottomLeftCornerRadius = cLeft,
        topRightCornerRadius = cRight,
        bottomRightCornerRadius = cRight,
      ),
    )

    clipPath(reusablePath) {
      forEachColoredSubRange(
        rangeStart = segment.start,
        rangeEnd = segment.end,
        skipSpans = resolvedSkips,
        normalColor = unplayedColor,
        pickSkipColor = { it.unplayedColor },
      ) { x0, x1, color ->
        drawRect(color = color, topLeft = Offset(x0, trackTop), size = Size(x1 - x0, trackHeight))
      }

      if (safeBufferedPx > safePlayedPx) {
        val bufStart = maxOf(segment.start, safePlayedPx)
        val bufEnd = minOf(segment.end, safeBufferedPx)
        if (bufEnd - bufStart >= edgeEpsilon) {
          val needsRoundedRightCap = bufEnd < segment.end - edgeEpsilon
          if (needsRoundedRightCap && hasSkipSpanOverlap(bufStart, bufEnd, resolvedSkips)) {
            reusableBufferPath.reset()
            reusableBufferPath.addRoundRect(
              RoundRect(
                left = bufStart,
                top = trackTop,
                right = bufEnd,
                bottom = trackBottom,
                topLeftCornerRadius = cornerZero,
                bottomLeftCornerRadius = cornerZero,
                topRightCornerRadius = cornerOuter,
                bottomRightCornerRadius = cornerOuter,
              ),
            )
            clipPath(reusableBufferPath) {
              forEachColoredSubRange(
                rangeStart = bufStart,
                rangeEnd = bufEnd,
                skipSpans = resolvedSkips,
                normalColor = bufferedColor,
                pickSkipColor = { it.bufferedColor },
              ) { x0, x1, color ->
                drawRect(color = color, topLeft = Offset(x0, trackTop), size = Size(x1 - x0, trackHeight))
              }
            }
          } else if (needsRoundedRightCap) {
            reusableBufferPath.reset()
            reusableBufferPath.addRoundRect(
              RoundRect(
                left = bufStart,
                top = trackTop,
                right = bufEnd,
                bottom = trackBottom,
                topLeftCornerRadius = cornerZero,
                bottomLeftCornerRadius = cornerZero,
                topRightCornerRadius = cornerOuter,
                bottomRightCornerRadius = cornerOuter,
              ),
            )
            drawPath(reusableBufferPath, bufferedColor)
          } else {
            forEachColoredSubRange(
              rangeStart = bufStart,
              rangeEnd = bufEnd,
              skipSpans = resolvedSkips,
              normalColor = bufferedColor,
              pickSkipColor = { it.bufferedColor },
            ) { x0, x1, color ->
              drawRect(color = color, topLeft = Offset(x0, trackTop), size = Size(x1 - x0, trackHeight))
            }
          }
        }
      }

      if (safePlayedPx > segment.start + edgeEpsilon) {
        val playEnd = minOf(segment.end, safePlayedPx)
        forEachColoredSubRange(
          rangeStart = segment.start,
          rangeEnd = playEnd,
          skipSpans = resolvedSkips,
          normalColor = playedColor,
          pickSkipColor = { it.playedColor },
        ) { x0, x1, color ->
          drawRect(color = color, topLeft = Offset(x0, trackTop), size = Size(x1 - x0, trackHeight))
        }
      }
    }
  }
}

/** Tap tolerance (in dp) used to snap a seekbar tap onto a nearby chapter/bookmark stop. */
private const val SEEK_TAP_SNAP_TOLERANCE_DP = 8f

/**
 * Snaps [tapSeconds] to the closest stop when the tap lands within
 * [SEEK_TAP_SNAP_TOLERANCE_DP] of it, so pins are actually easy to hit. mpvRx merges
 * playback bookmarks into the chapter segments the seekbar already receives, so
 * [stops] covers both, as in Rex where bookmarks snap the same way.
 */
internal fun snapToNearbyStop(
  tapSeconds: Float,
  stops: List<Float>,
  widthPx: Float,
  duration: Float,
  density: Float,
): Float {
  if (stops.isEmpty() || widthPx <= 0f || duration <= 0f) return tapSeconds
  val toleranceSeconds = (SEEK_TAP_SNAP_TOLERANCE_DP * density / widthPx) * duration
  val nearest = stops.minByOrNull { kotlin.math.abs(it - tapSeconds) } ?: return tapSeconds
  return if (kotlin.math.abs(nearest - tapSeconds) <= toleranceSeconds) nearest else tapSeconds
}

/**
 * Remaining wall-clock time at the current playback [speed], as in Rex: a 120s clip at
 * 2x leaves 60s of real time. [end] is the A-B loop end when one is active, else the
 * duration. Speed is clamped away from zero; a negative result means the position sits
 * past the end (still mid-seek) and renders as `-MM:SS`.
 */
internal fun speedAdjustedRemainingSeconds(
  position: Float,
  end: Float,
  speed: Float,
): Float = (end - position) / speed.coerceIn(0.05f, 100f)

private const val SEEK_POSITION_SNAP_THRESHOLD_SECONDS = 2f
private val MIN_SEEKBAR_SCRUB_WIDTH = 120.dp
private val MIN_TIMER_ROW_WIDTH = 80.dp + 80.dp + MIN_SEEKBAR_SCRUB_WIDTH + 4.dp
private const val MAX_TIMER_FONT_SCALE = 1.35f

@Composable
internal fun SeekbarWithTimers(
  position: Float,
  duration: Float,
  remaining: Float,
  externalScrubbing: Boolean = false,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: (Float) -> Unit,
  timersInverted: Pair<Boolean, Boolean>,
  positionTimerOnClick: () -> Unit,
  durationTimerOnCLick: () -> Unit,
  chapters: ImmutableList<Segment>,
  skipSegments: ImmutableList<SkipSegment>,
  paused: Boolean,
  seekbarStyle: SeekbarStyle = SeekbarStyle.Wavy,
  useWavySeekbar: Boolean = true,
  showWavyVisualizer: Boolean = false,
  waveFeatures: AudioFeatures? = null,
  wavePalette: VisualizerPalette? = null,
  waveSheetOpen: Boolean = false,
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  isPortrait: Boolean = false,
  applyHorizontalPadding: Boolean = true,
  timerTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  // A live broadcast has no meaningful end, so the duration timer becomes a LIVE badge.
  isLive: Boolean = false,
  /** Live mpv `speed` for the speed-adjusted remaining clock; 1 keeps raw media time. */
  speed: Float = 1f,
  centerContent: @Composable () -> Unit = {},
  progressRole: ThemeColorRole = ThemeColorRole.VideoProgress,
  modifier: Modifier = Modifier,
) {
  val clickEvent = LocalPlayerButtonsClickEvent.current
  var isUserInteracting by remember { mutableStateOf(false) }
  var userPosition by remember { mutableFloatStateOf(position) }
  if (isUserInteracting) app.gyrolet.mpvrx.ui.player.controls.components.sheets.ScrubThumbnail(userPosition)

  // Rex seek preferences, read here once and handed to the seekbar content/timers.
  val playerPreferences = koinInject<PlayerPreferences>()
  val appearancePreferences = koinInject<AppearancePreferences>()
  val gesturePreferences = koinInject<GesturePreferences>()
  val whiteSeekBar by playerPreferences.whiteSeekBar.collectAsState()
  val speedAdjustedRemaining by playerPreferences.speedAdjustedRemainingTime.collectAsState()
  val enableBounceAnimation by appearancePreferences.enableBounceAnimation.collectAsState()
  val preventSeekbarTap by gesturePreferences.preventSeekbarTap.collectAsState()
  val useRelativeSeeking by gesturePreferences.useRelativeSeeking.collectAsState()

  // The duration timer follows the thumb while scrubbing when speed-adjusted remaining
  // is on (Rex), with the A-B loop end as the real end while a loop is active.
  val durationTimerValue =
    when {
      !timersInverted.second -> duration
      speedAdjustedRemaining ->
        -speedAdjustedRemainingSeconds(
          position = if (isUserInteracting) userPosition else position,
          end = loopEnd?.takeIf { it > 0f } ?: duration,
          speed = speed,
        )
      else -> -remaining
    }

  // Animate only continuous playback ticks; saved-position restores and seeks must land instantly.
  val animatedPosition = remember { Animatable(position) }
  val scope = rememberCoroutineScope()
  val seekbarContent: @Composable (Modifier) -> Unit = { seekbarModifier ->
    SeekbarContent(
      positionProvider = {
        if (isUserInteracting) {
          userPosition
        } else if (externalScrubbing ||
          kotlin.math.abs(position - animatedPosition.value) > SEEK_POSITION_SNAP_THRESHOLD_SECONDS
        ) {
          position
        } else {
          animatedPosition.value
        }
      },
      duration = duration,
      chapters = chapters,
      skipSegments = skipSegments,
      paused = paused,
      isPortrait = isPortrait,
      isUserInteracting = isUserInteracting,
      seekbarStyle = seekbarStyle,
      useWavySeekbar = useWavySeekbar,
      showWavyVisualizer = showWavyVisualizer,
      waveFeatures = waveFeatures,
      wavePalette = wavePalette,
      waveSheetOpen = waveSheetOpen,
      loopStart = loopStart,
      loopEnd = loopEnd,
      bufferDuration = bufferDuration,
      onUserInteractionChange = { isUserInteracting = it },
      onUserPositionChange = { userPosition = it },
      onValueChange = onValueChange,
      onValueChangeFinished = onValueChangeFinished,
      scope = scope,
      animatedPosition = animatedPosition,
      whiteSeekBar = whiteSeekBar,
      progressRole = progressRole,
      enableBounceAnimation = enableBounceAnimation,
      preventSeekbarTap = preventSeekbarTap,
      useRelativeSeeking = useRelativeSeeking,
      externalScrubbing = externalScrubbing,
      modifier = seekbarModifier,
    )
  }

  LaunchedEffect(position, isUserInteracting, externalScrubbing) {
    if (!isUserInteracting && position != animatedPosition.value) {
      // Run the animation directly in this LaunchedEffect body (not via scope.launch).
      // When `position` changes on the next poll, the effect is cancelled and relaunched,
      // which retargets the same Animatable smoothly instead of stacking independent
      // spring coroutines that fight each other and leak work every ~50ms.
      if (externalScrubbing ||
        position == 0f ||
        kotlin.math.abs(position - animatedPosition.value) > SEEK_POSITION_SNAP_THRESHOLD_SECONDS
      ) {
        // Resume, media switches and seeks are discontinuities, not playback ticks.
        animatedPosition.snapTo(position)
      } else {
        animatedPosition.animateTo(
          targetValue = position,
          animationSpec =
            spring(
              dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
              stiffness = AppMotion.Spatial.Standard.stiffness,
            ),
        )
      }
    }
  }

  if (isPortrait) {
    Column(
      modifier =
        modifier
          .fillMaxWidth()
          .then(if (applyHorizontalPadding) Modifier.padding(horizontal = MaterialTheme.spacing.large) else Modifier),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      SeekbarContent(
        positionProvider = {
          if (isUserInteracting) {
            userPosition
          } else if (externalScrubbing ||
            kotlin.math.abs(position - animatedPosition.value) > SEEK_POSITION_SNAP_THRESHOLD_SECONDS
          ) {
            position
          } else {
            animatedPosition.value
          }
        },
        duration = duration,
        chapters = chapters,
        skipSegments = skipSegments,
        paused = paused,
        isPortrait = isPortrait,
        isUserInteracting = isUserInteracting,
        seekbarStyle = seekbarStyle,
        useWavySeekbar = useWavySeekbar,
        showWavyVisualizer = showWavyVisualizer,
        waveFeatures = waveFeatures,
        wavePalette = wavePalette,
        waveSheetOpen = waveSheetOpen,
        loopStart = loopStart,
        loopEnd = loopEnd,
        bufferDuration = bufferDuration,
        onUserInteractionChange = { isUserInteracting = it },
        onUserPositionChange = { userPosition = it },
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        scope = scope,
        animatedPosition = animatedPosition,
        whiteSeekBar = whiteSeekBar,
        progressRole = progressRole,
        enableBounceAnimation = enableBounceAnimation,
        preventSeekbarTap = preventSeekbarTap,
        useRelativeSeeking = useRelativeSeeking,
        externalScrubbing = externalScrubbing,
        modifier = Modifier.fillMaxWidth().height(if (showWavyVisualizer) 64.dp else 44.dp),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        VideoTimer(
          value = if (isUserInteracting) userPosition else position,
          isInverted = timersInverted.first,
          textColor = timerTextColor,
          onClick = {
            clickEvent()
            positionTimerOnClick()
          },
        )

        centerContent()

        if (isLive) {
          LiveBadge()
        } else {
          VideoTimer(
            value = durationTimerValue,
            isInverted = timersInverted.second,
            textColor = timerTextColor,
            onClick = {
              clickEvent()
              durationTimerOnCLick()
            },
          )
        }
      }
    }
  } else {
    val seekbarHeight = if (showWavyVisualizer) 64.dp else 48.dp
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
      if (maxWidth < MIN_TIMER_ROW_WIDTH) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          seekbarContent(Modifier.fillMaxWidth().height(seekbarHeight))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            VideoTimer(
              value = if (isUserInteracting) userPosition else position,
              isInverted = timersInverted.first,
              textColor = timerTextColor,
              onClick = {
                clickEvent()
                positionTimerOnClick()
              },
              modifier = Modifier.widthIn(min = 60.dp),
            )
            if (isLive) {
              LiveBadge()
            } else {
              VideoTimer(
                value = durationTimerValue,
                isInverted = timersInverted.second,
                textColor = timerTextColor,
                onClick = {
                  clickEvent()
                  durationTimerOnCLick()
                },
                modifier = Modifier.widthIn(min = 60.dp),
              )
            }
          }
        }
      } else {
        Row(
          modifier = Modifier.height(seekbarHeight),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          VideoTimer(
            value = if (isUserInteracting) userPosition else position,
            isInverted = timersInverted.first,
            textColor = timerTextColor,
            onClick = {
              clickEvent()
              positionTimerOnClick()
            },
            modifier = Modifier.widthIn(min = 60.dp),
          )

          seekbarContent(Modifier.weight(1f).height(seekbarHeight))

          if (isLive) {
            LiveBadge(Modifier.width(60.dp))
          } else {
            VideoTimer(
              value = durationTimerValue,
              isInverted = timersInverted.second,
              textColor = timerTextColor,
              onClick = {
                clickEvent()
                durationTimerOnCLick()
              },
              modifier = Modifier.widthIn(min = 60.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SeekbarContent(
  positionProvider: () -> Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSegments: ImmutableList<SkipSegment>,
  paused: Boolean,
  isPortrait: Boolean,
  isUserInteracting: Boolean,
  seekbarStyle: SeekbarStyle,
  useWavySeekbar: Boolean,
  showWavyVisualizer: Boolean = false,
  waveFeatures: AudioFeatures? = null,
  wavePalette: VisualizerPalette? = null,
  waveSheetOpen: Boolean = false,
  loopStart: Float?,
  loopEnd: Float?,
  bufferDuration: Float?,
  onUserInteractionChange: (Boolean) -> Unit,
  onUserPositionChange: (Float) -> Unit,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: (Float) -> Unit,
  scope: kotlinx.coroutines.CoroutineScope,
  animatedPosition: Animatable<Float, *>,
  whiteSeekBar: Boolean = false,
  progressRole: ThemeColorRole = ThemeColorRole.VideoProgress,
  enableBounceAnimation: Boolean = false,
  preventSeekbarTap: Boolean = false,
  useRelativeSeeking: Boolean = true,
  externalScrubbing: Boolean = false,
  showClipRange: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val touchAreaHeight = if (isPortrait) 64.dp else 52.dp
  // Rex seekbar touch state: tap/drag is handled by the pointer-input layer below,
  // replacing the invisible slider this bar used before.
  var isTouchPressed by remember { mutableStateOf(false) }
  var isTouchDragged by remember { mutableStateOf(false) }
  var lastHapticSecond by remember { mutableIntStateOf(Int.MIN_VALUE) }
  val seekHaptics = rememberAppHaptics()
  val isVisuallyInteracting = isUserInteracting || isTouchPressed || isTouchDragged
  val clipRange by ClipEditorUiState.state.collectAsState()
  val safeDuration = duration.takeIf { it.isFinite() && it > 0f } ?: 0f
  val currentPosition by rememberUpdatedState(positionProvider)
  val overlayTrackHeight by animateDpAsState(
    targetValue =
      when (seekbarStyle) {
        SeekbarStyle.Normal -> if (isVisuallyInteracting) 6.dp else 4.dp
        SeekbarStyle.Slim ->
          when {
            isVisuallyInteracting -> 15.dp
            paused -> 6.dp
            else -> 8.dp
          }
        SeekbarStyle.Thick -> if (paused || isVisuallyInteracting) 11.2.dp else 16.dp
        SeekbarStyle.Standard -> if (paused || isVisuallyInteracting) 5.6.dp else 8.dp
        SeekbarStyle.Wavy -> 8.dp
        SeekbarStyle.Liquid -> liquidSeekbarTrackHeight(paused)
      },
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
        stiffness = AppMotion.Spatial.Expressive.stiffness,
      ),
    label = "seekbar_marker_height",
  )
  var latestInteractionPosition by remember { mutableFloatStateOf(0f) }

  // Rex squeeze: while scrubbing (or swipe-seeking) the whole bar squeezes to 75%
  // height, then springs back with a bounce when released.
  val squeezeAnim = remember { Animatable(1f) }
  val shouldSqueeze = isVisuallyInteracting || externalScrubbing
  LaunchedEffect(shouldSqueeze, enableBounceAnimation) {
    if (!enableBounceAnimation) {
      squeezeAnim.snapTo(1f)
      return@LaunchedEffect
    }
    if (shouldSqueeze) {
      squeezeAnim.animateTo(
        targetValue = 0.75f,
        animationSpec =
          spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
          ),
      )
    } else {
      delay(150)
      squeezeAnim.animateTo(
        targetValue = 1f,
        animationSpec =
          spring(
            dampingRatio = 0.4f,
            stiffness = Spring.StiffnessLow,
          ),
      )
    }
  }

  // Precompute skip-segment geometry fractions and colors once per (segments, duration)
  // change instead of allocating Color objects and recomputing positions on every Canvas redraw.
  val skipSpans =
    remember(skipSegments, duration) {
      buildSeekbarSkipSpans(skipSegments, duration)
    }

  val isTelevision = DeviceFormFactor.isTelevision(LocalContext.current)
  // TV remote scrubbing: the underlying Seeker is a touch-only slider (rendered at alpha 0),
  // so the seekbar is not reachable or operable by the D-pad. When focused on Android TV,
  // LEFT/RIGHT preview + commit a precise position so the remote can land on the bar and scrub.
  var dpadSeekPosition by remember { mutableFloatStateOf(0f) }
  val dpadStep = (safeDuration * 0.02f).coerceIn(1f, 30f)
  val dpadBigStep = (safeDuration * 0.10f).coerceIn(5f, 120f)
  var isDpadScrubbing by remember { mutableStateOf(false) }
  val seekKeyModifier =
    if (isTelevision) {
      Modifier
        .focusable()
        .tvFocusHighlight(shape = RoundedCornerShape(percent = 50))
        .onKeyEvent { event ->
          if (event.type != KeyEventType.KeyDown && event.type != KeyEventType.KeyUp) {
            return@onKeyEvent false
          }
          when (event.key) {
            Key.DirectionLeft, Key.DirectionRight -> {
              if (event.type == KeyEventType.KeyDown) {
                val repeats = event.nativeKeyEvent.repeatCount
                val step = if (repeats > 0) dpadBigStep else dpadStep
                val dir = if (event.key == Key.DirectionLeft) -1f else 1f
                if (!isDpadScrubbing) dpadSeekPosition = currentPosition()
                isDpadScrubbing = true
                dpadSeekPosition = (dpadSeekPosition + dir * step).coerceIn(0f, safeDuration)
                onUserInteractionChange(true)
                onUserPositionChange(dpadSeekPosition)
                onValueChange(dpadSeekPosition)
              } else {
                onValueChangeFinished(dpadSeekPosition)
                onUserInteractionChange(false)
                isDpadScrubbing = false
              }
              true
            }
            else -> false
          }
        }
    } else {
      Modifier
    }

  Box(
    modifier =
      modifier
        .then(seekKeyModifier)
        .then(if (whiteSeekBar) Modifier else Modifier.themeTarget(progressRole, ThemeColorRole.Progress))
        .graphicsLayer { scaleY = squeezeAnim.value },
    contentAlignment = Alignment.Center,
  ) {
    val waveSeekbarActive = showWavyVisualizer && waveFeatures != null && wavePalette != null
    // Shared by the seekbar track and the wave's front ribbon so the first layer always
    // matches the played-track colour instead of drifting apart from it. The white
    // seekbar preference (Rex) paints the played track white instead of the theme color.
    val seekbarPlayedColor = if (whiteSeekBar) Color.White else themeProgressColor(role = progressRole)
    if (waveSeekbarActive) {
      val waveTrackHeight = if (seekbarStyle == SeekbarStyle.Wavy) 5.dp else overlayTrackHeight
      WaveVisualizerOverlay(
        palette = wavePalette,
        isSheetOpen = waveSheetOpen,
        features = waveFeatures,
        isPlaying = !paused && !isVisuallyInteracting,
        progressProvider = {
          if (safeDuration > 0f) (positionProvider() / safeDuration).coerceIn(0f, 1f) else 0f
        },
        trackHeight = waveTrackHeight,
        trackColor = seekbarPlayedColor,
        modifier = Modifier.fillMaxWidth().matchParentSize(),
      )
    }
    // Visual seekbar (smaller, centered) - always drawn on top of the wave
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(32.dp),
      contentAlignment = Alignment.Center,
    ) {
      when (seekbarStyle) {
        SeekbarStyle.Normal -> {
          NormalSeekbar(
            positionProvider = positionProvider,
            duration = duration,
            chapters = chapters,
            skipSpans = skipSpans,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            primaryColor = seekbarPlayedColor,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
          )
        }
        SeekbarStyle.Standard -> {
          StandardSeekbar(
            positionProvider = positionProvider,
            duration = duration,
            chapters = chapters,
            skipSegments = skipSegments,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            seekbarStyle = SeekbarStyle.Standard,
            primaryColor = seekbarPlayedColor,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
          )
        }
        SeekbarStyle.Wavy -> {
          SquigglySeekbar(
            positionProvider = positionProvider,
            duration = duration,
            chapters = chapters,
            skipSpans = skipSpans,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            useWavySeekbar = useWavySeekbar && !waveSeekbarActive,
            primaryColor = seekbarPlayedColor,
            seekbarStyle = SeekbarStyle.Wavy,
            onSeek = { }, // Touch handled by parent
            onSeekFinished = { }, // Touch handled by parent
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
          )
        }
        SeekbarStyle.Thick -> {
          StandardSeekbar(
            positionProvider = positionProvider,
            duration = duration,
            chapters = chapters,
            skipSegments = skipSegments,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            seekbarStyle = SeekbarStyle.Thick,
            primaryColor = seekbarPlayedColor,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
          )
        }
        SeekbarStyle.Slim -> {
          SlimSeekbar(
            positionProvider = positionProvider,
            duration = duration,
            chapters = chapters,
            skipSpans = skipSpans,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            primaryColor = seekbarPlayedColor,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
          )
        }
        SeekbarStyle.Liquid -> {
          LiquidSeekbar(
            positionProvider = positionProvider,
            duration = duration,
            chapters = chapters,
            skipSpans = skipSpans,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            primaryColor = seekbarPlayedColor,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
          )
        }
      }
    }

    val activeClip = clipRange.takeIf { showClipRange }
    val clipEnd = activeClip?.endSeconds
    if (activeClip != null && clipEnd != null && safeDuration > 0f && clipEnd > activeClip.startSeconds) {
      ClipRangeSelection(
        startSeconds = activeClip.startSeconds,
        endSeconds = clipEnd,
        duration = safeDuration,
        color = MaterialTheme.colorScheme.tertiary,
        trackHeight = overlayTrackHeight,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(touchAreaHeight)
            .align(Alignment.Center),
      )
    }

    // Rex seekbar touch handling: a tap seeks to the tapped spot (snapped onto a nearby
    // chapter/bookmark stop, unless tap seeking is prevented), and a drag seeks either
    // relative to where the drag started or by absolute finger position. Every second
    // crossed while absolute scrubbing ticks haptics. Callbacks are read through updated state
    // so the gesture detectors never capture stale values.
    val currentDuration by rememberUpdatedState(safeDuration)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val currentOnUserInteractionChange by rememberUpdatedState(onUserInteractionChange)
    val currentOnUserPositionChange by rememberUpdatedState(onUserPositionChange)
    val currentChapters by rememberUpdatedState(chapters)
    val seekDensity = LocalDensity.current.density
    val isLayoutRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    fun handleSeekValue(newPosition: Float, hapticsEnabled: Boolean = true) {
      val targetPosition = newPosition.coerceIn(0f, currentDuration)
      currentOnUserInteractionChange(true)
      latestInteractionPosition = targetPosition
      currentOnUserPositionChange(targetPosition)
      val second = targetPosition.toInt()
      if (second != lastHapticSecond) {
        lastHapticSecond = second
        if (hapticsEnabled) seekHaptics.tick()
      }
      currentOnValueChange(targetPosition)
    }

    fun handleSeekFinishedValue() {
      val targetPosition = latestInteractionPosition.coerceIn(0f, currentDuration)
      // A cancelled animation must never swallow the final seek or leave playback paused.
      scope.launch { animatedPosition.snapTo(targetPosition) }
      currentOnUserPositionChange(targetPosition)
      currentOnValueChangeFinished(targetPosition)
      currentOnUserInteractionChange(false)
    }

    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(touchAreaHeight)
          .pointerInput(preventSeekbarTap) {
            detectTapGestures(
              onPress = {
                isTouchPressed = true
                tryAwaitRelease()
                isTouchPressed = false
              },
              onTap = { offset ->
                if (preventSeekbarTap || currentDuration <= 0f) return@detectTapGestures
                val fraction =
                  if (isLayoutRtl) 1f - (offset.x / size.width) else offset.x / size.width
                val snapped =
                  snapToNearbyStop(
                    tapSeconds = fraction * currentDuration,
                    stops = currentChapters.map { it.start },
                    widthPx = size.width.toFloat(),
                    duration = currentDuration,
                    density = seekDensity,
                  )
                handleSeekValue(snapped)
                handleSeekFinishedValue()
              },
            )
          }
          .pointerInput(useRelativeSeeking, isLayoutRtl) {
            var dragStart = 0f
            var dragPixels = 0f
            detectDragGestures(
              onDragStart = {
                isTouchDragged = true
                dragStart = currentPosition().takeIf { it.isFinite() }?.coerceIn(0f, currentDuration) ?: 0f
                dragPixels = 0f
                latestInteractionPosition = dragStart
              },
              onDragEnd = {
                isTouchDragged = false
                handleSeekFinishedValue()
              },
              onDragCancel = {
                isTouchDragged = false
                handleSeekFinishedValue()
              },
            ) { change, dragAmount ->
              change.consume()
              if (currentDuration <= 0f) return@detectDragGestures
              val newPosition =
                if (useRelativeSeeking) {
                  // Anchor the drag to the displayed position, independent of decoder updates.
                  dragPixels += if (isLayoutRtl) -dragAmount.x else dragAmount.x
                  val target = dragStart + dragPixels / size.width.coerceAtLeast(1) * currentDuration
                  if (target < 0f || target > currentDuration) {
                    dragStart = target.coerceIn(0f, currentDuration)
                    dragPixels = 0f
                  }
                  target
                } else {
                  val fraction =
                    if (isLayoutRtl) {
                      1f - (change.position.x / size.width)
                    } else {
                      change.position.x / size.width
                    }
                  fraction * currentDuration
                }
              handleSeekValue(newPosition, hapticsEnabled = !useRelativeSeeking)
            }
          },
    )
  }
}

@Composable
private fun ClipRangeSelection(
  startSeconds: Float,
  endSeconds: Float,
  duration: Float,
  color: Color,
  trackHeight: Dp,
  modifier: Modifier = Modifier,
) {
  val targetStart = (startSeconds / duration).coerceIn(0f, 1f)
  val targetEnd = (endSeconds / duration).coerceIn(targetStart, 1f)
  val boundaryMotion = AppMotion.noBounce<Float>(Spring.StiffnessMedium)
  val animatedStart by animateFloatAsState(
    targetValue = targetStart,
    animationSpec = boundaryMotion,
    label = "ClipRangeStart",
  )
  val animatedEnd by animateFloatAsState(
    targetValue = targetEnd,
    animationSpec = boundaryMotion,
    label = "ClipRangeEnd",
  )

  Canvas(
    modifier = modifier,
  ) {
    val startX = animatedStart.coerceIn(0f, 1f) * size.width
    val endX = animatedEnd.coerceIn(animatedStart.coerceIn(0f, 1f), 1f) * size.width
    val selectionWidth = endX - startX
    if (selectionWidth <= 0f || size.height <= 0f) return@Canvas

    val trackHeightPx = trackHeight.toPx().coerceAtMost(size.height)
    val trackTop = (size.height - trackHeightPx) / 2f
    val cornerRadius = CornerRadius(trackHeightPx / 2f)
    val outlineWidth = 1.dp.toPx().coerceAtMost(trackHeightPx / 3f)
    drawRoundRect(
      color = color.copy(alpha = 0.32f),
      topLeft = Offset(startX, trackTop),
      size = Size(selectionWidth, trackHeightPx),
      cornerRadius = cornerRadius,
    )
    drawRoundRect(
      color = color.copy(alpha = 0.86f),
      topLeft = Offset(startX, trackTop),
      size = Size(selectionWidth, trackHeightPx),
      cornerRadius = cornerRadius,
      style = Stroke(width = outlineWidth),
    )

    val guideInset = 2.dp.toPx().coerceAtMost(size.height / 4f)
    val dashLength = 4.dp.toPx()
    val dashGap = 3.dp.toPx()
    val guideStroke = 2.dp.toPx()
    val guideEffect = PathEffect.dashPathEffect(floatArrayOf(dashLength, dashGap))

    fun drawBoundary(markerX: Float) {
      drawLine(
        color = color.copy(alpha = 0.96f),
        start = Offset(markerX, guideInset),
        end = Offset(markerX, size.height - guideInset),
        strokeWidth = guideStroke,
        pathEffect = guideEffect,
        cap = StrokeCap.Round,
      )
    }
    drawBoundary(startX)
    drawBoundary(endX)
  }
}

/**
 * A conventional media timeline with a circular thumb, buffered range, and chapter segments.
 * Renders full width (0..size.width) matching other styles and skip overlay geometry.
 */
@Composable
private fun NormalSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSpans: List<SeekbarSkipSpan> = emptyList(),
  isPaused: Boolean,
  isScrubbing: Boolean,
  primaryColor: Color = themeProgressColor(role = ThemeColorRole.VideoProgress),
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  modifier: Modifier = Modifier,
) {
  val (readAheadAlpha, emptyAlpha) = rememberSeekbarTrackAlphas()
  val trackHeight by animateDpAsState(
    targetValue = if (isScrubbing) 6.dp else 4.dp,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
        stiffness = AppMotion.Spatial.Expressive.stiffness,
      ),
    label = "normal_seekbar_height",
  )
  val thumbRadiusDp by animateDpAsState(
    targetValue = if (isScrubbing) 9.dp else 6.5.dp,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
        stiffness = AppMotion.Spatial.Expressive.stiffness,
      ),
    label = "normal_seekbar_thumb",
  )

  val chapterStarts = remember(chapters) { chapters.map(Segment::start) }

  Canvas(
    modifier = modifier.fillMaxWidth().height(32.dp),
  ) {
    val totalWidth = size.width
    val centerY = size.height / 2f
    val currentPosition = positionProvider()
    val progress =
      if (duration > 0f &&
        currentPosition.isFinite()
      ) {
        (currentPosition / duration).coerceIn(0f, 1f)
      } else {
        0f
      }
    val playedPx = (totalWidth * progress).coerceIn(0f, totalWidth)
    val height = trackHeight.toPx()
    val thumbR = thumbRadiusDp.toPx()
    val gapHalf = 1.dp.toPx()
    val segments =
      seekbarTrackSegments(
        chapterStarts = chapterStarts,
        duration = duration,
        trackWidth = totalWidth,
        chapterGapHalf = gapHalf,
      )
    val bufferPx = bufferedEndPx(bufferDuration, duration, totalWidth, playedPx)

    drawSeekbarTrackSegments(
      segments = segments,
      playedPx = playedPx,
      bufferedPx = bufferPx,
      centerY = centerY,
      trackHeight = height,
      playedColor = primaryColor,
      bufferedColor = primaryColor.copy(alpha = readAheadAlpha),
      unplayedColor = primaryColor.copy(alpha = emptyAlpha),
      skipSpans = skipSpans,
    )

    // 4. Circular thumb. Keep the whole circle inside the canvas at 0%/100%; a
    // thumb centred directly on the canvas edge is clipped into a flat semicircle.
    val thumbCenterX =
      if (totalWidth > thumbR * 2f) {
        playedPx.coerceIn(thumbR, totalWidth - thumbR)
      } else {
        totalWidth / 2f
      }
    drawCircle(
      color = primaryColor,
      radius = thumbR,
      center = Offset(thumbCenterX, centerY),
    )

    // 5. A-B Loop indicators
    if (loopStart != null || loopEnd != null) {
      val loopColor = Color(0xFFFFB300)
      val markerW = 2.dp.toPx()
      if (loopStart != null && duration > 0f) {
        val px = (loopStart / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - thumbR), Offset(px, centerY + thumbR), markerW)
      }
      if (loopEnd != null && duration > 0f) {
        val px = (loopEnd / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - thumbR), Offset(px, centerY + thumbR), markerW)
      }
      if (loopStart != null && loopEnd != null && duration > 0f) {
        val minPx = (minOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        val maxPx = (maxOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        drawRect(
          color = loopColor.copy(alpha = 0.2f),
          topLeft = Offset(minPx, centerY - thumbR),
          size = Size(maxPx - minPx, thumbR * 2),
        )
      }
    }
  }
}

@Composable
private fun SquigglySeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSpans: List<SeekbarSkipSpan> = emptyList(),
  isPaused: Boolean,
  isScrubbing: Boolean,
  useWavySeekbar: Boolean,
  seekbarStyle: SeekbarStyle,
  onSeek: (Float) -> Unit,
  onSeekFinished: () -> Unit,
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  modifier: Modifier = Modifier,
  primaryColor: Color = themeProgressColor(role = ThemeColorRole.VideoProgress),
) {
  val (readAheadAlpha, emptyAlpha) = rememberSeekbarTrackAlphas()
  val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

  val isInteracting = isScrubbing
  val thumbVisibilityState =
    animateFloatAsState(
      targetValue = if (isInteracting) 0f else 1f,
      animationSpec =
        spring(
          dampingRatio = AppMotion.Effect.Alpha.dampingRatio,
          stiffness = AppMotion.Effect.Alpha.stiffness,
        ),
      label = "wavy_seekbar_thumb_visibility",
    )

  // Animation state
  var phaseOffset by remember { mutableFloatStateOf(0f) }
  var heightFraction by remember { mutableFloatStateOf(1f) }

  // Wave parameters
  val waveLength = 80f
  val lineAmplitude = if (useWavySeekbar) 6f else 0f
  val phaseSpeed = 10f // px per second
  val transitionPeriods = 1.5f
  val minWaveEndpoint = 0f
  val matchedWaveEndpoint = 1f
  val transitionEnabled = true

  val wavyPath = remember { Path() }
  val wavySegmentPath = remember { Path() }
  val wavyPathMeasure = remember { PathMeasure() }
  val chapterFractions =
    remember(chapters, duration) {
      if (duration <= 0f) {
        FloatArray(0)
      } else {
        chapters
          .mapNotNull {
            val f = it.start / duration
            if (f.isFinite() && f in 0f..1f) f else null
          }.toFloatArray()
      }
    }
  val chapterStarts = remember(chapters) { chapters.map(Segment::start) }

  // Animate height fraction based on paused state and scrubbing state
  LaunchedEffect(isPaused, isScrubbing, useWavySeekbar) {
    if (!useWavySeekbar) {
      heightFraction = 0f
      return@LaunchedEffect
    }

    val shouldFlatten = isPaused || isScrubbing
    val targetHeight = if (shouldFlatten) 0f else 1f
    val startDelay = if (shouldFlatten) 0L else 60L

    if (startDelay > 0L) {
      kotlinx.coroutines.delay(startDelay)
    }

    val animator = Animatable(heightFraction)
    animator.animateTo(
      targetValue = targetHeight,
      animationSpec =
        spring(
          dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
          stiffness = AppMotion.Spatial.Expressive.stiffness,
        ),
    ) {
      heightFraction = value
    }
  }

  // Animate wave movement only when not paused
  LaunchedEffect(isPaused, useWavySeekbar) {
    if (isPaused || !useWavySeekbar) return@LaunchedEffect

    var lastAppliedTime = withFrameMillis { it }
    while (isActive) {
      withFrameMillis { frameTimeMillis ->
        // ~30 Hz is plenty for a wave drifting this slowly; applying every display frame
        // forced a full-width path rebuild + PathMeasure at panel refresh rate.
        if (frameTimeMillis - lastAppliedTime >= 33L) {
          val deltaTime = (frameTimeMillis - lastAppliedTime) / 1000f
          phaseOffset = (phaseOffset + deltaTime * phaseSpeed) % waveLength
          lastAppliedTime = frameTimeMillis
        }
      }
    }
  }

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(48.dp),
  ) {
    val currentPosition = positionProvider()
    val strokeWidth = 5.dp.toPx()
    val progress =
      if (duration > 0f &&
        currentPosition.isFinite()
      ) {
        (currentPosition / duration).coerceIn(0f, 1f)
      } else {
        0f
      }
    val totalWidth = size.width
    if (totalWidth <= 0f) return@Canvas
    val totalProgressPx = totalWidth * progress
    val centerY = size.height / 2f

    // Calculate wave progress
    val waveProgressPx =
      if (!transitionEnabled || progress > matchedWaveEndpoint) {
        totalWidth * progress
      } else {
        val t = (progress / matchedWaveEndpoint).coerceIn(0f, 1f)
        totalWidth * (minWaveEndpoint + (matchedWaveEndpoint - minWaveEndpoint) * t)
      }

    // Helper function to compute amplitude
    fun computeAmplitude(
      x: Float,
      sign: Float,
    ): Float =
      if (transitionEnabled) {
        val length = transitionPeriods * waveLength
        val coeff = ((waveProgressPx + length / 2f - x) / length).coerceIn(0f, 1f)
        sign * heightFraction * lineAmplitude * coeff
      } else {
        sign * heightFraction * lineAmplitude
      }

    // Build wavy path for played portion
    wavyPath.reset()
    val waveStart = -phaseOffset - waveLength / 2f
    val waveEnd = if (transitionEnabled) totalWidth else waveProgressPx

    wavyPath.moveTo(waveStart, centerY)

    var currentX = waveStart
    var waveSign = 1f
    var currentAmp = computeAmplitude(currentX, waveSign)
    val dist = waveLength / 2f

    while (currentX < waveEnd) {
      waveSign = -waveSign
      val nextX = currentX + dist
      val midX = currentX + dist / 2f
      val nextAmp = computeAmplitude(nextX, waveSign)

      wavyPath.cubicTo(
        midX,
        centerY + currentAmp,
        midX,
        centerY + nextAmp,
        nextX,
        centerY + nextAmp,
      )

      currentAmp = nextAmp
      currentX = nextX
    }

    wavyPathMeasure.setPath(wavyPath, forceClosed = false)
    val gapHalf = 1.dp.toPx()
    val bufferColor = primaryColor.copy(alpha = readAheadAlpha)
    val unplayedColor = primaryColor.copy(alpha = emptyAlpha)
    val bufferPx =
      if (bufferDuration != null && bufferDuration > 0f && duration > 0f) {
        bufferedEndPx(bufferDuration, duration, totalWidth, totalProgressPx)
      } else {
        totalProgressPx
      }

    val resolvedSkips = resolveSeekbarSkipSpans(skipSpans, totalWidth, 3.dp.toPx())

    fun distanceAtX(x: Float): Float {
      var low = 0f
      var high = wavyPathMeasure.length
      repeat(14) {
        val middle = (low + high) / 2f
        if (wavyPathMeasure.getPosition(middle).x < x) low = middle else high = middle
      }
      return (low + high) / 2f
    }

    fun drawWavePiece(
      pieceStart: Float,
      pieceEnd: Float,
      leftCapRound: Boolean,
      rightCapRound: Boolean,
      segStart: Float,
      segEnd: Float,
      color: Color,
    ) {
      if (pieceEnd <= pieceStart) return
      if (leftCapRound && rightCapRound) {
        val thickness = minOf(strokeWidth, pieceEnd - pieceStart)
        val radius = thickness / 2f
        val startDistance = distanceAtX(pieceStart + radius)
        val endDistance = distanceAtX(pieceEnd - radius)
        if (endDistance <= startDistance) {
          drawCircle(color, radius, wavyPathMeasure.getPosition(startDistance))
          return
        }
        wavySegmentPath.reset()
        // Real path endpoints leave room for their round caps inside each exact range.
        wavyPathMeasure.getSegment(startDistance, endDistance, wavySegmentPath, startWithMoveTo = true)
        drawPath(
          path = wavySegmentPath,
          color = color,
          style = Stroke(width = thickness, cap = StrokeCap.Round),
        )
        return
      }

      val radius = strokeWidth / 2f
      val pathStartX =
        if (leftCapRound) pieceStart + radius else (pieceStart - strokeWidth).coerceAtLeast(segStart)
      val pathEndX =
        if (rightCapRound) pieceEnd - radius else (pieceEnd + strokeWidth).coerceAtMost(segEnd)
      val startDistance = distanceAtX(pathStartX.coerceIn(0f, totalWidth))
      val endDistance = distanceAtX(pathEndX.coerceIn(0f, totalWidth))
      val clipLeft = if (leftCapRound) (pieceStart - 2f).coerceAtLeast(0f) else pieceStart
      val clipRight = if (rightCapRound) (pieceEnd + 2f).coerceAtMost(totalWidth) else pieceEnd
      if (clipRight <= clipLeft) return

      clipRect(left = clipLeft, top = 0f, right = clipRight, bottom = size.height) {
        if (endDistance <= startDistance) {
          drawCircle(color, radius, wavyPathMeasure.getPosition(startDistance))
        } else {
          wavySegmentPath.reset()
          wavyPathMeasure.getSegment(startDistance, endDistance, wavySegmentPath, startWithMoveTo = true)
          drawPath(
            path = wavySegmentPath,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
          )
        }
      }
    }

    fun drawWaveRange(
      rangeStart: Float,
      rangeEnd: Float,
      normalColor: Color,
      pickSkipColor: (ResolvedSeekbarSkipSpan) -> Color,
    ) {
      if (rangeEnd <= rangeStart) return

      fun emitPhysicalSegment(
        segStart: Float,
        segEnd: Float,
      ) {
        if (segEnd <= segStart) return
        if (resolvedSkips.isEmpty()) {
          drawWavePiece(
            pieceStart = segStart,
            pieceEnd = segEnd,
            leftCapRound = true,
            rightCapRound = true,
            segStart = segStart,
            segEnd = segEnd,
            color = normalColor,
          )
          return
        }
        forEachColoredSubRange(
          rangeStart = segStart,
          rangeEnd = segEnd,
          skipSpans = resolvedSkips,
          normalColor = normalColor,
          pickSkipColor = pickSkipColor,
        ) { x0, x1, color ->
          drawWavePiece(
            pieceStart = x0,
            pieceEnd = x1,
            leftCapRound = x0 <= segStart + 0.01f,
            rightCapRound = x1 >= segEnd - 0.01f,
            segStart = segStart,
            segEnd = segEnd,
            color = color,
          )
        }
      }

      if (duration <= 0f || chapterFractions.isEmpty()) {
        emitPhysicalSegment(rangeStart, rangeEnd)
        return
      }

      var segmentStart = rangeStart
      for (i in chapterFractions.indices) {
        val gapCenter = chapterFractions[i] * totalWidth
        if (gapCenter < rangeStart) continue
        if (gapCenter > rangeEnd) break
        val gapStart = (gapCenter - gapHalf).coerceAtLeast(rangeStart)
        val gapEnd = (gapCenter + gapHalf).coerceAtMost(rangeEnd)
        if (gapStart > segmentStart) {
          emitPhysicalSegment(segmentStart, gapStart)
        }
        segmentStart = gapEnd
      }
      if (segmentStart < rangeEnd) {
        emitPhysicalSegment(segmentStart, rangeEnd)
      }
    }

    if (heightFraction <= 0.05f) {
      // Flattened Wavy shares the same layered renderer as Slim/Standard/Thick,
      // so the cache endpoint and the physical track ends keep the same radius.
      val segments =
        seekbarTrackSegments(
          chapterStarts = chapterStarts,
          duration = duration,
          trackWidth = totalWidth,
          chapterGapHalf = gapHalf,
        )
      drawSeekbarTrackSegments(
        segments = segments,
        playedPx = totalProgressPx,
        bufferedPx = bufferPx,
        centerY = centerY,
        trackHeight = strokeWidth,
        playedColor = primaryColor,
        bufferedColor = bufferColor,
        unplayedColor = unplayedColor,
        skipSpans = skipSpans,
      )
    } else {
      // The unplayed path is the base layer, then cache and played are painted on
      // top. Keeping this order allows the rounded cache terminal to reveal the
      // correct unplayed color beneath its curved corners.
      if (transitionEnabled) {
        drawWaveRange(0f, totalWidth, unplayedColor) { it.unplayedColor }
      } else {
        drawLine(
          color = surfaceVariant.copy(alpha = 0.4f),
          start = Offset(0f, centerY),
          end = Offset(totalWidth, centerY),
          strokeWidth = strokeWidth,
          cap = StrokeCap.Round,
        )
      }

      if (bufferPx > totalProgressPx) {
        drawWaveRange(totalProgressPx, bufferPx, bufferColor) { it.bufferedColor }
      }

      drawWaveRange(0f, totalProgressPx, primaryColor) { it.playedColor }
    }

    // Vertical Bar Thumb
    val thumbVisibility = thumbVisibilityState.value
    val barHalfHeight = (lineAmplitude + strokeWidth) * thumbVisibility
    val barWidth = 5.dp.toPx()

    if (barHalfHeight > 0.5f && thumbVisibility > 0.05f) {
      val halfBarWidth = barWidth * thumbVisibility / 2f
      val thumbX =
        if (totalWidth > halfBarWidth * 2f) {
          totalProgressPx.coerceIn(halfBarWidth, totalWidth - halfBarWidth)
        } else {
          totalWidth / 2f
        }
      drawLine(
        color = primaryColor.copy(alpha = thumbVisibility),
        start = Offset(thumbX, centerY - barHalfHeight),
        end = Offset(thumbX, centerY + barHalfHeight),
        strokeWidth = barWidth * thumbVisibility,
        cap = StrokeCap.Round,
      )
    }

    // A-B Loop Indicators for SquigglySeekbar
    if (loopStart != null || loopEnd != null) {
      val loopColor = Color(0xFFFFB300)
      val markerWidth = 2.dp.toPx()

      if (loopStart != null && duration > 0f) {
        val startPx = (loopStart / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(
          color = loopColor,
          start = Offset(startPx, centerY - maxOf(lineAmplitude, strokeWidth)),
          end = Offset(startPx, centerY + maxOf(lineAmplitude, strokeWidth)),
          strokeWidth = markerWidth,
        )
      }

      if (loopEnd != null && duration > 0f) {
        val endPx = (loopEnd / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(
          color = loopColor,
          start = Offset(endPx, centerY - maxOf(lineAmplitude, strokeWidth)),
          end = Offset(endPx, centerY + maxOf(lineAmplitude, strokeWidth)),
          strokeWidth = markerWidth,
        )
      }

      if (loopStart != null && loopEnd != null && duration > 0f) {
        val minPx = (minOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        val maxPx = (maxOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        drawRect(
          color = loopColor.copy(alpha = 0.2f),
          topLeft = Offset(minPx, centerY - maxOf(lineAmplitude, strokeWidth)),
          size = Size(maxPx - minPx, maxOf(lineAmplitude, strokeWidth) * 2),
        )
      }
    }
  }
}

@Composable
private fun SlimSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSpans: List<SeekbarSkipSpan> = emptyList(),
  isPaused: Boolean,
  isScrubbing: Boolean,
  primaryColor: Color = themeProgressColor(role = ThemeColorRole.VideoProgress),
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  modifier: Modifier = Modifier,
) {
  val (readAheadAlpha, emptyAlpha) = rememberSeekbarTrackAlphas()

  // Height breathes like other seekbars:
  //   paused  → 7dp  (relaxed/thin)
  //   playing → 10dp (normal)
  //   pressed → 20dp (expanded)
  val trackHeight by animateDpAsState(
    targetValue =
      when {
        isScrubbing -> 15.dp
        isPaused -> 6.dp
        else -> 8.dp
      },
    animationSpec =
      when {
        isScrubbing -> spring(stiffness = 500f, dampingRatio = 0.75f)
        else ->
          spring(
            dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
            stiffness = AppMotion.Spatial.Expressive.stiffness,
          )
      },
    label = "slim_seekbar_height",
  )

  // Chapter gap widens when pressed so segments look clearly distinct
  val chapterGapHalfDp by animateDpAsState(
    targetValue = if (isScrubbing) 2.dp else 1.5.dp,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "slim_chapter_gap",
  )

  // Colors stay constant — only height changes on press
  val playedColor = primaryColor
  val unplayedColor = primaryColor.copy(alpha = emptyAlpha)

  val chapterStarts = remember(chapters) { chapters.map(Segment::start) }

  Canvas(modifier = modifier.fillMaxWidth().height(48.dp)) {
    val currentPosition = positionProvider()
    val progress =
      if (duration > 0f &&
        currentPosition.isFinite()
      ) {
        (currentPosition / duration).coerceIn(0f, 1f)
      } else {
        0f
      }
    val totalWidth = size.width
    val playedPx = totalWidth * progress
    val centerY = size.height / 2f
    val height = trackHeight.toPx()
    val outerRadius = height / 2f // full pill for track ends
    val gapHalf = chapterGapHalfDp.toPx()

    val segments =
      seekbarTrackSegments(
        chapterStarts = chapterStarts,
        duration = duration,
        trackWidth = totalWidth,
        chapterGapHalf = gapHalf,
      )

    val bufferPx =
      bufferedEndPx(bufferDuration, duration, totalWidth, playedPx)

    drawSeekbarTrackSegments(
      segments = segments,
      playedPx = playedPx,
      bufferedPx = bufferPx,
      centerY = centerY,
      trackHeight = height,
      playedColor = playedColor,
      bufferedColor = primaryColor.copy(alpha = readAheadAlpha),
      unplayedColor = unplayedColor,
      skipSpans = skipSpans,
    )

    // A-B loop markers
    if (loopStart != null || loopEnd != null) {
      val loopColor = Color(0xFFFFB300)
      val markerW = 2.dp.toPx()
      if (loopStart != null && duration > 0f) {
        val px = (loopStart / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - outerRadius), Offset(px, centerY + outerRadius), markerW)
      }
      if (loopEnd != null && duration > 0f) {
        val px = (loopEnd / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - outerRadius), Offset(px, centerY + outerRadius), markerW)
      }
      if (loopStart != null && loopEnd != null && duration > 0f) {
        val minPx = (minOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        val maxPx = (maxOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        drawRect(
          color = loopColor.copy(alpha = 0.2f),
          topLeft = Offset(minPx, centerY - outerRadius),
          size = Size(maxPx - minPx, height),
        )
      }
    }
  }
}

@Composable
private fun LiquidSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSpans: List<SeekbarSkipSpan> = emptyList(),
  isPaused: Boolean,
  isScrubbing: Boolean,
  primaryColor: Color = themeProgressColor(role = ThemeColorRole.VideoProgress),
  interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  modifier: Modifier = Modifier,
) {
  val glassSettings = rememberLiquidGlassSettings()
  val accentColor = primaryColor
  // Scoped only to the playback Liquid seekbar; preference sliders keep their own colors.
  val liquidThumbFilm =
    androidx.compose.ui.graphics.lerp(
      MaterialTheme.colorScheme.surfaceContainerHigh,
      accentColor,
      0.18f,
    )
  val (readAheadAlpha, emptyAlpha) = rememberSeekbarTrackAlphas()
  val isPressed by interactionSource.collectIsPressedAsState()
  val isDragged by interactionSource.collectIsDraggedAsState()
  val isThumbInteracting = isPressed || isDragged || isScrubbing
  val trackHeight by animateDpAsState(
    targetValue = liquidSeekbarTrackHeight(isPaused),
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
        stiffness = AppMotion.Spatial.Expressive.stiffness,
      ),
    label = "liquid_seekbar_height",
  )
  val chapterGapHalfDp by animateDpAsState(
    targetValue = if (isThumbInteracting) 2.dp else 1.5.dp,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "liquid_seekbar_chapter_gap",
  )

  val chapterStarts = remember(chapters) { chapters.map(Segment::start) }
  val playerBackdrop = LocalKyantPlayerBackdrop.current
  val trackBackdrop = rememberLayerBackdrop()
  val density = LocalDensity.current
  val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
  val animationScope = rememberCoroutineScope()
  val safeDuration = duration.takeIf { it.isFinite() && it > 0f } ?: 0f
  val animationRange = 0f..safeDuration.coerceAtLeast(0.1f)
  val initialPosition =
    positionProvider()
      .takeIf { it.isFinite() }
      ?.coerceIn(animationRange)
      ?: animationRange.start
  val dampedDragAnimation =
    remember(animationScope, animationRange.endInclusive) {
      DampedDragAnimation(
        animationScope = animationScope,
        initialValue = initialPosition,
        valueRange = animationRange,
        visibilityThreshold = 0.01f,
        initialScale = 1f,
        pressedScale = 1.5f,
        onDragStarted = {},
        onDragStopped = {},
        onDrag = { _, _ -> },
      )
    }
  // Position sync runs off a snapshotFlow instead of a composition read: reading the provider
  // here recomposed this whole seekbar (BoxWithConstraints + backdrop) on every spring frame.
  LaunchedEffect(Unit) {
    snapshotFlow { positionProvider() }.collect { currentPosition ->
      if (currentPosition.isFinite()) {
        if (!isThumbInteracting &&
          kotlin.math.abs(currentPosition - dampedDragAnimation.value) > SEEK_POSITION_SNAP_THRESHOLD_SECONDS
        ) {
          dampedDragAnimation.snapToValue(currentPosition)
        } else {
          dampedDragAnimation.updateValue(currentPosition)
        }
      }
    }
  }
  LaunchedEffect(isThumbInteracting) {
    if (isThumbInteracting) {
      dampedDragAnimation.press()
    } else {
      dampedDragAnimation.release()
    }
  }

  BoxWithConstraints(
    modifier = modifier.fillMaxWidth().height(48.dp),
    contentAlignment = Alignment.CenterStart,
  ) {
    val trackWidthPx = constraints.maxWidth.toFloat()

    // Played fraction, computed only when called from draw/layer phases below (never during
    // composition, where the provider read used to recompose this whole seekbar per frame).
    fun playedFractionNow(): Float {
      val currentPosition = positionProvider()
      return if (safeDuration > 0f) {
        if (!isThumbInteracting &&
          kotlin.math.abs(currentPosition - dampedDragAnimation.value) > SEEK_POSITION_SNAP_THRESHOLD_SECONDS
        ) {
          (currentPosition / safeDuration).coerceIn(0f, 1f)
        } else {
          dampedDragAnimation.progress.coerceIn(0f, 1f)
        }
      } else {
        0f
      }
    }

    // 1. The Track Layer with its own LayerBackdrop for refraction sampling
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(48.dp)
          .layerBackdrop(trackBackdrop),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.fillMaxWidth().height(48.dp)) {
        val playedPx = size.width * playedFractionNow()
        val bufferPx = bufferedEndPx(bufferDuration, safeDuration, size.width, playedPx)
        val centerY = size.height / 2f
        val heightPx = trackHeight.toPx()
        val radiusPx = heightPx / 2f

        val segments =
          seekbarTrackSegments(
            chapterStarts = chapterStarts,
            duration = safeDuration,
            trackWidth = size.width,
            chapterGapHalf = chapterGapHalfDp.toPx(),
          )

        drawSeekbarTrackSegments(
          segments = segments,
          playedPx = playedPx,
          bufferedPx = bufferPx,
          centerY = centerY,
          trackHeight = heightPx,
          playedColor = accentColor,
          bufferedColor = accentColor.copy(alpha = readAheadAlpha),
          unplayedColor = accentColor.copy(alpha = emptyAlpha),
          skipSpans = skipSpans,
        )

        // Loop markers
        if ((loopStart != null || loopEnd != null) && safeDuration > 0f) {
          val loopColor = Color(0xFFFFB300)
          val markerWidth = 2.dp.toPx()
          val trackTop = centerY - radiusPx
          val trackBottom = centerY + radiusPx

          loopStart?.let { start ->
            val startPx = (start / safeDuration).coerceIn(0f, 1f) * size.width
            drawLine(loopColor, Offset(startPx, trackTop), Offset(startPx, trackBottom), markerWidth)
          }
          loopEnd?.let { end ->
            val endPx = (end / safeDuration).coerceIn(0f, 1f) * size.width
            drawLine(loopColor, Offset(endPx, trackTop), Offset(endPx, trackBottom), markerWidth)
          }
          if (loopStart != null && loopEnd != null) {
            val minPx = (minOf(loopStart, loopEnd) / safeDuration).coerceIn(0f, 1f) * size.width
            val maxPx = (maxOf(loopStart, loopEnd) / safeDuration).coerceIn(0f, 1f) * size.width
            drawRect(
              color = loopColor.copy(alpha = 0.2f),
              topLeft = Offset(minPx, trackTop),
              size = Size(maxPx - minPx, heightPx),
            )
          }
        }
      }
    }

    // Kyant's liquid thumb, driven by the existing Seeker interaction layer.
    val thumbWidthDp = 40.dp
    // The pressed thumb magnifies the track. It refracts the video as well once the player exposes
    // a sampled video layer; until then (and in the settings preview) it refracts the track alone.
    val trackLensBackdrop =
      rememberBackdrop(trackBackdrop) { drawBackdrop ->
        val progress = dampedDragAnimation.pressProgress
        val scaleX = lerp(2f / 3f, 1f, progress)
        val scaleY = lerp(0f, 1f, progress)
        scale(scaleX, scaleY) {
          drawBackdrop()
        }
      }
    val thumbBackdrop =
      if (playerBackdrop != null) rememberCombinedBackdrop(playerBackdrop, trackLensBackdrop) else trackLensBackdrop
    Box(
      modifier =
        Modifier
          .align(Alignment.CenterStart)
          .graphicsLayer {
            val thumbWidthPx = with(density) { thumbWidthDp.toPx() }
            val minCenterPx = (thumbWidthPx / 2f).coerceAtMost(trackWidthPx / 2f)
            val safeCenterPx =
              (trackWidthPx * playedFractionNow())
                .coerceIn(minCenterPx, trackWidthPx - minCenterPx)
            translationX = (safeCenterPx - thumbWidthPx / 2f) * if (isLtr) 1f else -1f
          }.drawBackdrop(
            backdrop = thumbBackdrop,
            shape = { Capsule() },
            effects = {
              val progress = dampedDragAnimation.pressProgress
              liquidGlassEffects(
                glassSettings,
                with(density) { 8.dp.toPx() * (1f - progress) },
                with(density) { 10.dp.toPx() * progress },
                with(density) { 14.dp.toPx() * progress },
              )
            },
            highlight = {
              val progress = dampedDragAnimation.pressProgress
              glassSettings.highlight(
                Highlight.Ambient.copy(
                  width = Highlight.Ambient.width / 1.5f,
                  blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                  alpha = progress,
                ),
              )
            },
            shadow = {
              Shadow(
                radius = 4.dp,
                color = Color.Black.copy(alpha = 0.05f),
              )
            },
            innerShadow = {
              val progress = dampedDragAnimation.pressProgress
              InnerShadow(
                radius = 4.dp * progress,
                alpha = progress,
              )
            },
            layerBlock = {
              scaleX = dampedDragAnimation.scaleX
              scaleY = dampedDragAnimation.scaleY
              val velocity = dampedDragAnimation.velocity / 10f
              scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
              scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
            },
            onDrawSurface = {
              val progress = dampedDragAnimation.pressProgress
              val film =
                androidx.compose.ui.graphics.lerp(
                  Color.White,
                  liquidThumbFilm.copy(alpha = 0.72f - 0.28f * progress),
                  progress.coerceIn(0f, 1f),
                )
              drawCapsuleTint(glassSettings.surfaceColor(film))
            },
          ).size(thumbWidthDp, 24.dp),
    )
  }
}

@Composable
fun SeekbarStylePreview(
  style: SeekbarStyle,
  progress: Float = 0.38f,
  useWavySeekbar: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val primaryColor = themeProgressColor(role = ThemeColorRole.VideoProgress)
  val (readAheadAlpha, emptyAlpha) = rememberSeekbarTrackAlphas()
  val previewProgress = progress

  val slimPath = remember { Path() }

  if (style == SeekbarStyle.Wavy) {
    SquigglySeekbar(
      positionProvider = { previewProgress * 100f },
      duration = 100f,
      chapters = persistentListOf(),
      isPaused = false,
      isScrubbing = false,
      useWavySeekbar = useWavySeekbar,
      seekbarStyle = SeekbarStyle.Wavy,
      onSeek = {},
      onSeekFinished = {},
      modifier = modifier,
    )
  } else if (style == SeekbarStyle.Liquid) {
    LiquidSeekbar(
      positionProvider = { previewProgress * 100f },
      duration = 100f,
      chapters = persistentListOf(),
      isPaused = false,
      isScrubbing = false,
      modifier = modifier,
    )
  } else {
    Canvas(modifier = modifier.fillMaxWidth().height(36.dp)) {
      val playedPx = size.width * previewProgress
      val centerY = size.height / 2f

      when (style) {
        SeekbarStyle.Normal -> {
          val trackHeight = 4.dp.toPx()
          val thumbRadius = 7.dp.toPx()
          drawRoundRect(
            color = primaryColor.copy(alpha = emptyAlpha),
            topLeft = Offset(0f, centerY - trackHeight / 2f),
            size = Size(size.width, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f),
          )
          drawRoundRect(
            color = primaryColor,
            topLeft = Offset(0f, centerY - trackHeight / 2f),
            size = Size(playedPx, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f),
          )
          val thumbCenterX =
            if (size.width > thumbRadius * 2f) {
              playedPx.coerceIn(thumbRadius, size.width - thumbRadius)
            } else {
              size.width / 2f
            }
          drawCircle(primaryColor, radius = thumbRadius, center = Offset(thumbCenterX, centerY))
        }
        SeekbarStyle.Slim -> {
          val height = 10.dp.toPx()
          val radius = height / 2f
          drawRoundRect(
            color = primaryColor.copy(alpha = emptyAlpha),
            topLeft = Offset(0f, centerY - radius),
            size = Size(size.width, height),
            cornerRadius = CornerRadius(radius),
          )
          if (playedPx > 0f) {
            slimPath.reset()
            slimPath.addRoundRect(
              androidx.compose.ui.geometry.RoundRect(
                left = 0f,
                top = centerY - radius,
                right = playedPx,
                bottom = centerY + radius,
                topLeftCornerRadius = CornerRadius(radius),
                bottomLeftCornerRadius = CornerRadius(radius),
                topRightCornerRadius =
                  CornerRadius(
                    if (playedPx >=
                      size.width - 0.5f
                    ) {
                      radius
                    } else {
                      0f
                    },
                  ),
                bottomRightCornerRadius =
                  CornerRadius(
                    if (playedPx >=
                      size.width - 0.5f
                    ) {
                      radius
                    } else {
                      0f
                    },
                  ),
              ),
            )
            drawPath(slimPath, primaryColor)
          }
        }
        SeekbarStyle.Standard -> {
          val height = 8.dp.toPx()
          val radius = height / 2f
          val thumbW = 3.dp.toPx()
          val gapHalf = (thumbW + 10.dp.toPx()) / 2f
          val thumbStart = (playedPx - gapHalf).coerceIn(0f, size.width)
          val thumbEnd = (playedPx + gapHalf).coerceIn(0f, size.width)
          drawRoundRect(
            color = primaryColor.copy(alpha = emptyAlpha),
            topLeft = Offset(thumbEnd, centerY - radius),
            size = Size((size.width - thumbEnd).coerceAtLeast(0f), height),
            cornerRadius = CornerRadius(radius),
          )
          if (thumbStart > 0f) {
            drawRoundRect(
              color = primaryColor,
              topLeft = Offset(0f, centerY - radius),
              size = Size(thumbStart, height),
              cornerRadius = CornerRadius(radius),
            )
          }
          val thumbHalfH = 12.dp.toPx()
          val thumbLeft =
            (playedPx - thumbW / 2f)
              .coerceIn(0f, (size.width - thumbW).coerceAtLeast(0f))
          drawRoundRect(
            color = primaryColor,
            topLeft = Offset(thumbLeft, centerY - thumbHalfH),
            size = Size(thumbW, thumbHalfH * 2),
            cornerRadius = CornerRadius(thumbW / 2f),
          )
        }
        SeekbarStyle.Thick -> {
          val height = 16.dp.toPx()
          val radius = height / 2f
          val thumbW = 4.dp.toPx()
          val gapHalf = (thumbW + 18.dp.toPx()) / 2f
          val thumbStart = (playedPx - gapHalf).coerceIn(0f, size.width)
          val thumbEnd = (playedPx + gapHalf).coerceIn(0f, size.width)
          drawRoundRect(
            color = primaryColor.copy(alpha = emptyAlpha),
            topLeft = Offset(thumbEnd, centerY - radius),
            size = Size((size.width - thumbEnd).coerceAtLeast(0f), height),
            cornerRadius = CornerRadius(radius),
          )
          if (thumbStart > 0f) {
            drawRoundRect(
              color = primaryColor,
              topLeft = Offset(0f, centerY - radius),
              size = Size(thumbStart, height),
              cornerRadius = CornerRadius(radius),
            )
          }
          val thumbLeft =
            (playedPx - thumbW / 2f)
              .coerceIn(0f, (size.width - thumbW).coerceAtLeast(0f))
          drawRoundRect(
            color = primaryColor,
            topLeft = Offset(thumbLeft, centerY - radius),
            size = Size(thumbW, height),
            cornerRadius = CornerRadius(thumbW / 2f),
          )
        }
        SeekbarStyle.Wavy,
        SeekbarStyle.Liquid,
        -> {
          // Handled in parent branch
        }
      }
    }
  }
}

@Composable
fun SeekbarStyleLivePreview(
  style: SeekbarStyle,
  useWavySeekbar: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val duration = 120f
  val reducedMotion = AppMotion.shouldReduceMotion()
  var position by rememberSaveable { mutableFloatStateOf(38f) }
  var paused by rememberSaveable { mutableStateOf(reducedMotion) }
  var showChapters by rememberSaveable { mutableStateOf(true) }
  var showSkipMarkers by rememberSaveable { mutableStateOf(true) }
  var showLoop by rememberSaveable { mutableStateOf(false) }
  var isUserInteracting by remember { mutableStateOf(false) }
  val isInteracting = isUserInteracting
  val scope = rememberCoroutineScope()
  val animatedPosition = remember { Animatable(position) }
  val lifecycleOwner = LocalLifecycleOwner.current
  val chapterTitles = (1..4).map { stringResource(R.string.audiobook_chapter_number, it) }
  val chapters =
    remember(chapterTitles) {
      persistentListOf(
        Segment(chapterTitles[0], 0f),
        Segment(chapterTitles[1], 30f),
        Segment(chapterTitles[2], 60f),
        Segment(chapterTitles[3], 90f),
      )
    }
  val skipMarkers =
    remember {
      persistentListOf(
        SkipSegment(SkipSegmentType.INTRO, 4.0, 14.0, "preview"),
        SkipSegment(SkipSegmentType.RECAP, 24.0, 29.0, "preview"),
        SkipSegment(SkipSegmentType.OUTRO, 92.0, 101.0, "preview"),
        SkipSegment(SkipSegmentType.CREDITS, 106.0, 113.0, "preview"),
        SkipSegment(SkipSegmentType.PREVIEW, 116.0, 120.0, "preview"),
      )
    }
  LaunchedEffect(paused, isInteracting, lifecycleOwner, reducedMotion) {
    if (paused || isInteracting || reducedMotion) return@LaunchedEffect
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
      var previousFrame = withFrameMillis { it }
      while (isActive) {
        val frame = withFrameMillis { it }
        position = (position + (frame - previousFrame).coerceAtMost(100L) / 1000f * 4f) % duration
        previousFrame = frame
      }
    }
  }

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = style.name,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      FilledTonalIconButton(onClick = { position = 0f }, modifier = Modifier.size(48.dp)) {
        Icon(Icons.RoundedFilled.Refresh, contentDescription = stringResource(R.string.player_restart_action))
      }
      FilledIconButton(onClick = { paused = !paused }, modifier = Modifier.size(48.dp)) {
        Icon(
          if (paused) Icons.RoundedFilled.PlayArrow else Icons.RoundedFilled.Pause,
          contentDescription = stringResource(if (paused) R.string.ui_play else R.string.audiobook_pause),
          modifier = Modifier.size(24.dp),
        )
      }
    }
    SeekbarContent(
      positionProvider = { position },
      duration = duration,
      chapters = if (showChapters) chapters else persistentListOf(),
      skipSegments = if (showSkipMarkers) skipMarkers else persistentListOf(),
      paused = paused,
      isPortrait = false,
      isUserInteracting = isUserInteracting,
      seekbarStyle = style,
      useWavySeekbar = useWavySeekbar,
      loopStart = if (showLoop) 44f else null,
      loopEnd = if (showLoop) 76f else null,
      bufferDuration = (position + 28f).coerceAtMost(duration),
      onUserInteractionChange = { isUserInteracting = it },
      onUserPositionChange = { position = it },
      onValueChange = { position = it },
      onValueChangeFinished = { position = it },
      scope = scope,
      animatedPosition = animatedPosition,
      showClipRange = false,
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(56.dp),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = Utils.prettyTime(position.toInt(), false),
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.width(48.dp),
      )
      Text(
        text = if (showChapters) chapters.lastOrNull { it.start <= position }?.name.orEmpty() else "",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        minLines = 1,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = Utils.prettyTime(duration.toInt(), false),
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier.width(48.dp),
      )
    }
    // The three preview features are a single Material Expressive connected group.
    // Keep their independent preview state: toggling a feature only affects this sample.
    val featureLabels =
      listOf(
        stringResource(R.string.media_info_tab_chapters),
        stringResource(R.string.pref_seekbar_preview_skip_markers),
        stringResource(R.string.btn_label_ab_loop),
      )
    val enabledFeatures = listOf(showChapters, showSkipMarkers, showLoop)
    val setFeature: (Int, Boolean) -> Unit = { index, checked ->
      when (index) {
        0 -> showChapters = checked
        1 -> showSkipMarkers = checked
        2 -> showLoop = checked
      }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      // At narrow widths or large accessibility font sizes, stack connected options
      // rather than clipping "Skip markers" or forcing a horizontal scrolling strip.
      val stacked = maxWidth < 340.dp || LocalDensity.current.fontScale >= 1.3f
      if (stacked) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(AppConnectedControlShapeTokens.spacing),
        ) {
          featureLabels.forEachIndexed { index, label ->
            SeekbarPreviewFeatureToggle(
              label = label,
              checked = enabledFeatures[index],
              index = index,
              itemCount = featureLabels.size,
              layout = ConnectedLayout.Vertical,
              compact = false,
              modifier = Modifier.fillMaxWidth(),
              onCheckedChange = { setFeature(index, it) },
            )
          }
        }
      } else {
        val compact = maxWidth < 420.dp
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(AppConnectedControlShapeTokens.spacing),
        ) {
          featureLabels.forEachIndexed { index, label ->
            SeekbarPreviewFeatureToggle(
              label = label,
              checked = enabledFeatures[index],
              index = index,
              itemCount = featureLabels.size,
              layout = ConnectedLayout.Horizontal,
              compact = compact,
              modifier = Modifier.weight(1f),
              onCheckedChange = { setFeature(index, it) },
            )
          }
        }
      }
    }
  }
}

/**
 * Shared geometry for preview feature toggles: exposed outer corners are generously rounded,
 * while adjacent edges stay nearly square like Material 3 Expressive segmented controls.
 */
@Composable
private fun SeekbarPreviewFeatureToggle(
  label: String,
  checked: Boolean,
  index: Int,
  itemCount: Int,
  layout: ConnectedLayout,
  compact: Boolean,
  modifier: Modifier = Modifier,
  onCheckedChange: (Boolean) -> Unit,
) {
  val shape =
    rememberConnectedShape(
      index = index,
      itemCount = itemCount,
      layout = layout,
      tokens = AppConnectedControlShapeTokens,
    )
  val colors = MaterialTheme.colorScheme
  val isSelected = checked
  Surface(
    modifier =
      modifier.clip(shape).toggleable(
        value = isSelected,
        role = Role.Checkbox,
        onValueChange = onCheckedChange,
      ),
    shape = shape,
    color = if (isSelected) colors.secondaryContainer else colors.surfaceContainerLow,
    contentColor = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
    border =
      BorderStroke(
        width = 1.dp,
        color = if (isSelected) colors.secondaryContainer else colors.outlineVariant,
      ),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(min = if (compact) 52.dp else 56.dp)
          .padding(horizontal = if (compact) 6.dp else 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isSelected) {
        Icon(
          imageVector = Icons.RoundedFilled.Check,
          contentDescription = null,
          modifier = Modifier.size(if (compact) 16.dp else 18.dp),
        )
        androidx.compose.foundation.layout.Spacer(
          modifier = Modifier.width(if (compact) 4.dp else 8.dp),
        )
      }
      Text(
        text = label,
        style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
  Box(modifier.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
    Surface(color = MaterialTheme.colorScheme.error, shape = MaterialTheme.shapes.extraSmall) {
      Text(
        text = stringResource(R.string.player_live_badge),
        color = MaterialTheme.colorScheme.onError,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
      )
    }
  }
}

@Composable
fun VideoTimer(
  value: Float,
  isInverted: Boolean,
  modifier: Modifier = Modifier,
  textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  onClick: () -> Unit = {},
) {
  val seconds = value.toInt()
  val timeText = remember(seconds, isInverted) { Utils.prettyTime(seconds, isInverted) }
  val interactionSource = remember { MutableInteractionSource() }
  val density = LocalDensity.current
  CompositionLocalProvider(
    LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_TIMER_FONT_SCALE)),
  ) {
    Text(
      modifier =
        modifier
          .clickable(
            interactionSource = interactionSource,
            indication = ripple(),
            onClick = onClick,
          ).focusProperties { canFocus = false }
          .padding(horizontal = 4.dp)
          .stableNumericWidth(timeText)
          .wrapContentHeight(Alignment.CenterVertically)
          .themeTarget(ThemeColorRole.PlayerText),
      text = timeText,
      color = themeComponentColor(ThemeColorRole.PlayerText, textColor),
      textAlign = TextAlign.Center,
      style = MaterialTheme.typography.labelSmall.withTabularDigits(),
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun StandardSeekbar(
  position: Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSegments: ImmutableList<SkipSegment> = persistentListOf(),
  isPaused: Boolean = false,
  isScrubbing: Boolean = false,
  seekbarStyle: SeekbarStyle = SeekbarStyle.Standard,
  primaryColor: Color = themeProgressColor(role = ThemeColorRole.VideoProgress),
  interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  modifier: Modifier = Modifier,
) = StandardSeekbar(
  positionProvider = { position },
  duration = duration,
  chapters = chapters,
  skipSegments = skipSegments,
  isPaused = isPaused,
  isScrubbing = isScrubbing,
  seekbarStyle = seekbarStyle,
  primaryColor = primaryColor,
  interactionSource = interactionSource,
  loopStart = loopStart,
  loopEnd = loopEnd,
  bufferDuration = bufferDuration,
  modifier = modifier,
)

@Composable
fun StandardSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSegments: ImmutableList<SkipSegment> = persistentListOf(),
  isPaused: Boolean = false,
  isScrubbing: Boolean = false,
  seekbarStyle: SeekbarStyle = SeekbarStyle.Standard,
  primaryColor: Color = themeProgressColor(role = ThemeColorRole.VideoProgress),
  interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  modifier: Modifier = Modifier,
) {
  val (readAheadAlpha, emptyAlpha) = rememberSeekbarTrackAlphas()
  val isPressed by interactionSource.collectIsPressedAsState()
  val isDragged by interactionSource.collectIsDraggedAsState()
  val isThumbInteracting = isPressed || isDragged || isScrubbing

  // Animation state (same as SquigglySeekbar)
  var heightFraction by remember { mutableFloatStateOf(1f) }

  // Animate height fraction based on paused state and scrubbing state (same as SquigglySeekbar)
  LaunchedEffect(isPaused, isScrubbing) {
    val shouldFlatten = isPaused || isScrubbing
    val targetHeight = if (shouldFlatten) 0.7f else 1f // Slightly less dramatic for standard seekbar
    val startDelay = if (shouldFlatten) 0L else 60L

    if (startDelay > 0L) {
      kotlinx.coroutines.delay(startDelay)
    }

    val animator = Animatable(heightFraction)
    animator.animateTo(
      targetValue = targetHeight,
      animationSpec =
        spring(
          dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
          stiffness = AppMotion.Spatial.Expressive.stiffness,
        ),
    ) {
      heightFraction = value
    }
  }

  val isThick = seekbarStyle == SeekbarStyle.Thick
  val baseTrackHeight = if (isThick) 16.dp else 8.dp
  val chapterStarts = remember(chapters) { chapters.map(Segment::start) }
  val skipSpans = remember(skipSegments, duration) { buildSeekbarSkipSpans(skipSegments, duration) }
  val thumbWidth by animateDpAsState(
    targetValue =
      when {
        isThick && isThumbInteracting -> 4.dp
        isThumbInteracting -> 3.dp
        else -> 6.dp
      },
    animationSpec = spring(stiffness = 900f, dampingRatio = 0.9f),
    label = "standard_seekbar_thumb_width",
  )
  val thumbHeight = if (isThick) 16.dp else 24.dp
  val chapterGapHalfDp by animateDpAsState(
    targetValue = if (isThumbInteracting) 2.dp else 1.5.dp,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "standard_chapter_gap",
  )

  Canvas(modifier = modifier.fillMaxWidth().height(thumbHeight)) {
    val currentPosition = positionProvider()
    val safeDuration = duration.takeIf { it.isFinite() && it > 0f } ?: 0f
    val playedFraction =
      if (safeDuration > 0f) {
        currentPosition.takeIf { it.isFinite() }?.div(safeDuration)?.coerceIn(0f, 1f) ?: 0f
      } else {
        0f
      }
    val playedPx = size.width * playedFraction
    val bufferPx = bufferedEndPx(bufferDuration, safeDuration, size.width, playedPx)
    val trackHeight = baseTrackHeight.toPx() * heightFraction
    val centerY = size.height / 2f
    val thumbWidthPx = thumbWidth.toPx()
    val thumbHeightPx = thumbHeight.toPx()
    val thumbGapHalf = (thumbWidthPx + if (isThick) 8.dp.toPx() else 10.dp.toPx()) / 2f
    val thumbGapStart = (playedPx - thumbGapHalf).coerceIn(0f, size.width)
    val thumbGapEnd = (playedPx + thumbGapHalf).coerceIn(0f, size.width)
    val segments =
      seekbarTrackSegments(
        chapterStarts = chapterStarts,
        duration = safeDuration,
        trackWidth = size.width,
        chapterGapHalf = chapterGapHalfDp.toPx(),
        extraGaps = listOf(thumbGapStart to thumbGapEnd),
      )

    drawSeekbarTrackSegments(
      segments = segments,
      playedPx = playedPx,
      bufferedPx = bufferPx,
      centerY = centerY,
      trackHeight = trackHeight,
      playedColor = primaryColor,
      bufferedColor = primaryColor.copy(alpha = readAheadAlpha),
      unplayedColor = primaryColor.copy(alpha = emptyAlpha),
      skipSpans = skipSpans,
    )

    if ((loopStart != null || loopEnd != null) && safeDuration > 0f) {
      val loopColor = Color(0xFFFFB300)
      val markerWidth = 2.dp.toPx()
      val trackTop = centerY - trackHeight / 2f
      val trackBottom = centerY + trackHeight / 2f

      loopStart?.let { start ->
        val startPx = (start / safeDuration).coerceIn(0f, 1f) * size.width
        drawLine(loopColor, Offset(startPx, trackTop), Offset(startPx, trackBottom), markerWidth)
      }
      loopEnd?.let { end ->
        val endPx = (end / safeDuration).coerceIn(0f, 1f) * size.width
        drawLine(loopColor, Offset(endPx, trackTop), Offset(endPx, trackBottom), markerWidth)
      }
      if (loopStart != null && loopEnd != null) {
        val minPx = (minOf(loopStart, loopEnd) / safeDuration).coerceIn(0f, 1f) * size.width
        val maxPx = (maxOf(loopStart, loopEnd) / safeDuration).coerceIn(0f, 1f) * size.width
        drawRect(
          color = loopColor.copy(alpha = 0.3f),
          topLeft = Offset(minPx, trackTop),
          size = Size(maxPx - minPx, trackHeight),
        )
      }
    }

    val thumbLeft =
      (playedPx - thumbWidthPx / 2f)
        .coerceIn(0f, (size.width - thumbWidthPx).coerceAtLeast(0f))
    drawRoundRect(
      color = primaryColor,
      topLeft = Offset(thumbLeft, centerY - thumbHeightPx / 2f),
      size = Size(thumbWidthPx, thumbHeightPx),
      cornerRadius = CornerRadius(thumbWidthPx / 2f),
    )
  }
}
