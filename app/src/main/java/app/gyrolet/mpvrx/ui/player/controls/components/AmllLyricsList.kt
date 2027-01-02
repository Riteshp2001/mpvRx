/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.domain.lyrics.SyncedLine
import app.gyrolet.mpvrx.ui.theme.AppMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal data class AmllSpringParams(
  val stiffness: Float = 170f,
  val damping: Float = 28.7f,
  val mass: Float = 1f,
)

/**
 * Exact spring policy ported from AMLL (`packages/core/src/lyric-player/base/spring.ts`).
 */
internal fun amllPosYSpringParams(
  isSeeking: Boolean,
  isInterludeActive: Boolean,
  intervalMs: Long?,
  isEndOfSong: Boolean = false,
): AmllSpringParams {
  if (isSeeking || isInterludeActive) {
    return AmllSpringParams(stiffness = 90f, damping = 15f)
  }
  if (isEndOfSong) {
    return AmllSpringParams(stiffness = 140f, damping = 22f)
  }
  if (intervalMs == null) {
    return AmllSpringParams(stiffness = 90f, damping = 15f)
  }
  val clamped = intervalMs.toFloat().coerceIn(100f, 800f)
  val ratio = (1f - (clamped - 100f) / (800f - 100f)).pow(0.2f)
  val stiffness = 170f + ratio * (220f - 170f)
  val damping = sqrt(stiffness) * 2.2f
  return AmllSpringParams(stiffness = stiffness, damping = damping)
}

/**
 * Analytical damped harmonic oscillator with delayed target queue, ported from
 * AMLL (`packages/core/src/utils/spring.ts`).
 */
internal class AmllSpring(
  initialPosition: Float = 0f,
) {
  var currentPosition: Float = initialPosition
    private set
  private var targetPosition: Float = initialPosition
  private var velocity: Float = 0f
  private var params: AmllSpringParams = AmllSpringParams()
  private var pendingTarget: Float? = null
  private var pendingDelaySec: Float = 0f

  fun snapTo(position: Float) {
    currentPosition = position
    targetPosition = position
    velocity = 0f
    pendingTarget = null
    pendingDelaySec = 0f
  }

  fun setParams(newParams: AmllSpringParams) {
    params = newParams
  }

  fun setTargetPosition(
    target: Float,
    delayMs: Float = 0f,
  ) {
    if (delayMs > 0f) {
      pendingTarget = target
      pendingDelaySec = delayMs / 1000f
      return
    }
    pendingTarget = null
    pendingDelaySec = 0f
    targetPosition = target
  }

  fun update(deltaSec: Float) {
    val dt = deltaSec.coerceIn(0f, 0.05f)
    if (dt <= 0f) return

    val queued = pendingTarget
    if (queued != null) {
      pendingDelaySec -= dt
      if (pendingDelaySec <= 0f) {
        targetPosition = queued
        pendingTarget = null
        val remainder = -pendingDelaySec
        pendingDelaySec = 0f
        if (remainder > 0f) stepPhysics(remainder)
      }
    } else {
      stepPhysics(dt)
    }
  }

  private fun stepPhysics(dt: Float) {
    val m = params.mass.coerceAtLeast(0.01f)
    val k = params.stiffness.coerceAtLeast(1f)
    val c = params.damping.coerceAtLeast(0.01f)
    val displacement = currentPosition - targetPosition
    val zeta = c / (2f * sqrt(k * m))

    if (zeta >= 1f) {
      // Critically damped or overdamped (smooth silky settle, zero bounce).
      val omega = sqrt(k / m)
      val r1: Float
      val r2: Float
      if (zeta > 1.0001f) {
        val disc = sqrt(c * c - 4f * m * k)
        r1 = (-c + disc) / (2f * m)
        r2 = (-c - disc) / (2f * m)
        val c2 = (velocity - r1 * displacement) / (r2 - r1)
        val c1 = displacement - c2
        val e1 = exp(r1 * dt)
        val e2 = exp(r2 * dt)
        currentPosition = targetPosition + c1 * e1 + c2 * e2
        velocity = c1 * r1 * e1 + c2 * r2 * e2
      } else {
        val e = exp(-omega * dt)
        val b = velocity + omega * displacement
        currentPosition = targetPosition + (displacement + b * dt) * e
        velocity = (b - omega * (displacement + b * dt)) * e
      }
    } else {
      // Underdamped (gentle organic glide used on seeks/interludes).
      val omegaD = sqrt(4f * m * k - c * c) / (2f * m)
      val alpha = -c / (2f * m)
      val e = exp(alpha * dt)
      val c1 = displacement
      val c2 = (velocity - alpha * displacement) / omegaD
      val cosTerm = cos(omegaD * dt)
      val sinTerm = sin(omegaD * dt)
      currentPosition = targetPosition + e * (c1 * cosTerm + c2 * sinTerm)
      velocity =
        e * (
          (alpha * c1 + omegaD * c2) * cosTerm +
            (alpha * c2 - omegaD * c1) * sinTerm
        )
    }

    if (abs(currentPosition - targetPosition) < 0.25f && abs(velocity) < 1.5f) {
      currentPosition = targetPosition
      velocity = 0f
    }
  }

  fun isSettled(): Boolean =
    pendingTarget == null && abs(currentPosition - targetPosition) < 0.25f && abs(velocity) < 1.5f
}

/**
 * True AMLL-style lyrics layout engine: every line sits inside a clipped [Box]
 * and glides independently on its own [AmllSpring] with AMLL's decaying `50ms`
 * stagger wave and tempo-adaptive overdamped spring parameters.
 */
@Composable
internal fun AmllLyricsList(
  lines: List<SyncedLine>,
  contentKey: Any,
  activeLineIndex: Int,
  viewportHeightPx: Int,
  lineGapPx: Float,
  isFollowing: Boolean,
  jumpSignal: Int,
  onUserScrollStart: () -> Unit,
  modifier: Modifier = Modifier,
  anchorYPx: Float = viewportHeightPx * 0.5f,
  reflowMode: Any? = null,
  footerContent: (@Composable () -> Unit)? = null,
  itemContent: @Composable (index: Int, line: SyncedLine, holdViewport: () -> Unit) -> Unit,
) {
  val density = LocalDensity.current
  val reducedMotion = AppMotion.playerReducedMotion()
  val scope = rememberCoroutineScope()

  val defaultLineHeightPx = with(density) { 56.dp.toPx() }
  val defaultGapHeightPx = with(density) { 20.dp.toPx() }

  val measuredHeights = remember(contentKey) { mutableStateMapOf<Int, Int>() }
  var heightsVersion by remember(contentKey) { mutableIntStateOf(0) }
  var footerHeightPx by remember(contentKey) { mutableIntStateOf(0) }
  var userScrollOffsetPx by remember(contentKey) { mutableFloatStateOf(0f) }
  var manualFocusIndex by remember(contentKey) { mutableIntStateOf(-1) }
  var isDragging by remember(contentKey) { mutableStateOf(false) }
  var isFlinging by remember(contentKey) { mutableStateOf(false) }

  // One independent spring per lyric line + optional footer slot.
  val springs = remember(contentKey) { Array(lines.size) { AmllSpring(0f) } }
  val footerSpring = remember(contentKey) { AmllSpring(0f) }

  // Snapshot read inside graphicsLayer only — avoids recomposing line contents on every frame.
  val currentPositions = remember(contentKey) { FloatArray(lines.size) }
  var footerCurrentY by remember(contentKey) { mutableFloatStateOf(0f) }
  var frameTick by remember(contentKey) { mutableIntStateOf(0) }

  var initialized by remember(contentKey) { mutableStateOf(false) }
  var lastFocusIndex by remember(contentKey) { mutableIntStateOf(-1) }
  var lastJumpSignal by remember(contentKey) { mutableIntStateOf(jumpSignal) }
  var lastReflowMode by remember(contentKey) { mutableStateOf(reflowMode) }
  val enterAlpha = remember(contentKey) { Animatable(if (reducedMotion) 1f else 0f) }
  LaunchedEffect(contentKey, reducedMotion) {
    if (reducedMotion) {
      enterAlpha.snapTo(1f)
    } else {
      enterAlpha.animateTo(
        1f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
      )
    }
  }
  var animJob by remember(contentKey) { mutableStateOf<Job?>(null) }
  var flingJob by remember(contentKey) { mutableStateOf<Job?>(null) }
  DisposableEffect(contentKey) {
    onDispose {
      animJob?.cancel()
      flingJob?.cancel()
    }
  }

  val latestOnScrollStart by rememberUpdatedState(onUserScrollStart)
  val latestActiveLineIndex by rememberUpdatedState(activeLineIndex)

  fun lineHeight(index: Int): Float {
    val measured = measuredHeights[index]
    if (measured != null && measured > 0) return measured.toFloat()
    return if (lines[index].line.isBlank()) defaultGapHeightPx else defaultLineHeightPx
  }

  fun computeTargets(
    focusIndex: Int,
    scrollBias: Float,
  ): Pair<FloatArray, Float> {
    val count = lines.size
    val tops = FloatArray(count)
    if (count == 0 || viewportHeightPx <= 0) return tops to 0f

    val safeFocus = focusIndex.coerceIn(0, count - 1)
    var y = 0f
    for (i in 0 until count) {
      tops[i] = y
      y += lineHeight(i) + lineGapPx
    }
    val totalHeight = (y - lineGapPx).coerceAtLeast(0f)
    val footerTop = totalHeight + lineGapPx * 0.5f

    val focusCenter = tops[safeFocus] + lineHeight(safeFocus) / 2f
    val baseShift = (anchorYPx - focusCenter) + scrollBias

    for (i in 0 until count) {
      tops[i] += baseShift
    }
    return tops to (footerTop + baseShift)
  }

  fun clampUserScrollOffset(
    focusIndex: Int,
    rawOffset: Float,
  ): Float {
    if (lines.isEmpty() || viewportHeightPx <= 0) return 0f
    val (baseTops, baseFooterTop) = computeTargets(focusIndex, 0f)
    val firstTop = baseTops.firstOrNull() ?: 0f
    val lastBottom =
      if (footerContent != null && footerHeightPx > 0) {
        baseFooterTop + footerHeightPx
      } else {
        (baseTops.lastOrNull() ?: 0f) + lineHeight(lines.lastIndex)
      }
    // Keep the first line at or above anchorYPx, and the last line/footer at or below anchorYPx.
    val maxOffset = (anchorYPx - firstTop).coerceAtLeast(0f)
    val minOffset = (anchorYPx - lastBottom).coerceAtMost(0f)
    return rawOffset.coerceIn(minOffset, maxOffset)
  }

  fun startSpringClock() {
    if (animJob?.isActive == true) return
    animJob =
      scope.launch {
        var lastNanos = 0L
        while (true) {
          var anyMoving = false
          withFrameNanos { frameNanos ->
            val dt = if (lastNanos == 0L) 1f / 60f else (frameNanos - lastNanos) / 1_000_000_000f
            lastNanos = frameNanos
            for (i in springs.indices) {
              val s = springs[i]
              if (!s.isSettled()) {
                s.update(dt)
                currentPositions[i] = s.currentPosition
                if (!s.isSettled()) anyMoving = true
              } else {
                currentPositions[i] = s.currentPosition
              }
            }
            if (!footerSpring.isSettled()) {
              footerSpring.update(dt)
              footerCurrentY = footerSpring.currentPosition
              if (!footerSpring.isSettled()) anyMoving = true
            } else {
              footerCurrentY = footerSpring.currentPosition
            }
            frameTick++
          }
          if (!anyMoving) break
        }
      }
  }

  fun applyTargets(
    focusIndex: Int,
    scrollBias: Float,
    snap: Boolean,
    isSeeking: Boolean,
    isReflow: Boolean = false,
  ) {
    if (lines.isEmpty() || viewportHeightPx <= 0) return
    val (tops, footerTop) = computeTargets(focusIndex, scrollBias)

    if (snap || reducedMotion) {
      for (i in springs.indices) {
        springs[i].snapTo(tops[i])
        currentPositions[i] = tops[i]
      }
      footerSpring.snapTo(footerTop)
      footerCurrentY = footerTop
      frameTick++
      return
    }

    val safeFocus = focusIndex.coerceIn(0, lines.lastIndex)
    val intervalMs =
      if (safeFocus in 1 until lines.size) {
        (lines[safeFocus].time - lines[safeFocus - 1].time).toLong().takeIf { it > 0L }
      } else {
        null
      }
    val isInterlude = lines[safeFocus].line.isBlank()
    val isEndOfSong = safeFocus == lines.lastIndex
    val springParams =
      if (isReflow) {
        // Critically damped, zero bounce, zero delay so reflowing lines move in lockstep
        // and never overlap or collide mid-transition.
        AmllSpringParams(stiffness = 180f, damping = 28f)
      } else {
        amllPosYSpringParams(
          isSeeking = isSeeking,
          isInterludeActive = isInterlude,
          intervalMs = intervalMs,
          isEndOfSong = isEndOfSong,
        )
      }

    // AMLL decaying stagger wave on normal line advancement; zero delay on mode reflow.
    var delayMs = 0f
    var baseDelayMs = if (isSeeking) 0f else 50f
    for (i in springs.indices) {
      val s = springs[i]
      s.setParams(springParams)
      val targetY = tops[i]
      val h = lineHeight(i)
      val isNearViewport =
        (targetY + h >= -viewportHeightPx * 0.6f && targetY <= viewportHeightPx * 1.6f) ||
          (s.currentPosition + h >= -viewportHeightPx * 0.6f && s.currentPosition <= viewportHeightPx * 1.6f)
      if (!isNearViewport) {
        // Off-screen lines snap immediately to save CPU.
        s.snapTo(targetY)
        currentPositions[i] = targetY
      } else if (isReflow) {
        s.setTargetPosition(targetY, 0f)
      } else {
        s.setTargetPosition(targetY, delayMs)
        if (targetY + h >= 0f) {
          delayMs += baseDelayMs
          if (i >= safeFocus) {
            baseDelayMs /= 1.05f
          }
        }
      }
    }
    footerSpring.setParams(springParams)
    footerSpring.setTargetPosition(footerTop, if (isReflow) 0f else delayMs)
    startSpringClock()
  }

  // Freeze the layout around the actual visible position, not the latest sung line.
  // Capturing the current spring position avoids jumping when a tap interrupts an animation.
  fun holdManualViewport(): Int {
    if (manualFocusIndex >= 0) return manualFocusIndex
    val focus = lyricsViewportFocusIndex(false, latestActiveLineIndex, -1, lastFocusIndex, lines.size)
    if (focus < 0) return focus
    animJob?.cancel()
    flingJob?.cancel()
    manualFocusIndex = focus
    if (initialized) {
      val (centeredTops, _) = computeTargets(focus, 0f)
      userScrollOffsetPx = clampUserScrollOffset(focus, currentPositions[focus] - centeredTops[focus])
    }
    return focus
  }

  val layoutFocusIndex =
    lyricsViewportFocusIndex(isFollowing, activeLineIndex, manualFocusIndex, lastFocusIndex, lines.size)

  // Active-line changes no longer invalidate the layout while manual browsing is enabled.
  LaunchedEffect(
    layoutFocusIndex,
    isFollowing,
    jumpSignal,
    isDragging,
    isFlinging,
    viewportHeightPx,
    anchorYPx,
    reflowMode,
    contentKey,
    reducedMotion,
    heightsVersion,
  ) {
    if (lines.isEmpty() || viewportHeightPx <= 0) return@LaunchedEffect
    val jumpChanged = jumpSignal != lastJumpSignal
    lastJumpSignal = jumpSignal
    // Direct manipulation owns position during drag/fling, not the spring clock.
    if (!jumpChanged && (isDragging || isFlinging)) return@LaunchedEffect
    val reflowChanged = initialized && reflowMode != lastReflowMode
    lastReflowMode = reflowMode

    val prev = lastFocusIndex
    val focus =
      if (isFollowing) {
        if (jumpChanged) flingJob?.cancel()
        manualFocusIndex = -1
        userScrollOffsetPx = 0f
        layoutFocusIndex
      } else {
        holdManualViewport()
      }
    // Only snap on initial mount or invalid indices. Explicit Jump taps and seeks
    // while following always spring smoothly to the anchor instead of hard-jumping
    // when more than 3 lines away.
    val shouldSnap = !initialized || prev < 0 || focus < 0
    val isSeeking = isFollowing && prev >= 0 && abs(focus - prev) > 1
    applyTargets(
      focusIndex = focus,
      scrollBias = if (isFollowing) 0f else userScrollOffsetPx,
      snap = shouldSnap && !reflowChanged,
      isSeeking = isSeeking,
      isReflow = reflowChanged || !isFollowing || (initialized && !isSeeking && focus == prev),
    )
    initialized = true
    lastFocusIndex = focus
  }

  // Cull using the frozen browse anchor as well as the currently animated positions.
  val (restTops, restFooterTop) =
    if (lines.isNotEmpty() && viewportHeightPx > 0) {
      computeTargets(
        focusIndex = layoutFocusIndex,
        scrollBias = if (isFollowing) 0f else userScrollOffsetPx,
      )
    } else {
      FloatArray(0) to 0f
    }
  val cullTop = -viewportHeightPx * 0.85f
  val cullBottom = viewportHeightPx * 1.85f

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .graphicsLayer { alpha = enterAlpha.value }
        .clipToBounds()
        .pointerInput(contentKey, viewportHeightPx, anchorYPx, lineGapPx) {
          val velocityTracker = VelocityTracker()
          detectVerticalDragGestures(
            onDragStart = {
              flingJob?.cancel()
              animJob?.cancel()
              velocityTracker.resetTracking()
              isDragging = true
              holdManualViewport()
              latestOnScrollStart()
            },
            onVerticalDrag = { change, dragAmount ->
              change.consume()
              velocityTracker.addPosition(change.uptimeMillis, change.position)
              val focus = holdManualViewport()
              if (focus < 0) return@detectVerticalDragGestures
              val clampedOffset = clampUserScrollOffset(focus, userScrollOffsetPx + dragAmount)
              val (clampedTops, footerTop) = computeTargets(focus, clampedOffset)
              userScrollOffsetPx = clampedOffset
              // Move immediately 1:1 with the finger.
              for (i in springs.indices) {
                springs[i].snapTo(clampedTops[i])
                currentPositions[i] = clampedTops[i]
              }
              footerSpring.snapTo(footerTop)
              footerCurrentY = footerTop
              frameTick++
            },
            onDragEnd = {
              val vy = velocityTracker.calculateVelocity().y
              isDragging = false
              isFlinging = true
              flingJob =
                scope.launch {
                  var vel = vy
                  var lastNanos = 0L
                  try {
                    while (abs(vel) > 40f) {
                      withFrameNanos { frameNanos ->
                        val dt = if (lastNanos == 0L) 1f / 60f else (frameNanos - lastNanos) / 1_000_000_000f
                        lastNanos = frameNanos
                        val focus = manualFocusIndex
                        if (focus < 0) {
                          vel = 0f
                          return@withFrameNanos
                        }
                        val nextRaw = userScrollOffsetPx + vel * dt
                        val clampedOffset = clampUserScrollOffset(focus, nextRaw)
                        if (clampedOffset != nextRaw) {
                          vel = 0f
                        } else {
                          vel *= exp(-4.2f * dt)
                        }
                        userScrollOffsetPx = clampedOffset
                        val (tops, footerTop) = computeTargets(focus, clampedOffset)
                        for (i in springs.indices) {
                          springs[i].snapTo(tops[i])
                          currentPositions[i] = tops[i]
                        }
                        footerSpring.snapTo(footerTop)
                        footerCurrentY = footerTop
                        frameTick++
                      }
                    }
                  } finally {
                    isFlinging = false
                  }
                }
            },
            onDragCancel = { isDragging = false },
          )
        },
  ) {
    for (i in lines.indices) {
      val line = lines[i]
      val restY = if (i < restTops.size) restTops[i] else 0f
      val curY = if (i < currentPositions.size) currentPositions[i] else restY
      val h = lineHeight(i)
      val visible =
        (restY + h >= cullTop && restY <= cullBottom) ||
          (curY + h >= cullTop && curY <= cullBottom)
      if (!visible) continue

      key("${line.time}_$i") {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .onSizeChanged { size ->
                if (size.height > 0 && measuredHeights[i] != size.height) {
                  measuredHeights[i] = size.height
                  heightsVersion++
                }
              }.graphicsLayer {
                // Read frameTick so RenderNode updates translationY at 60/120Hz with zero recomposition.
                val _tick = frameTick
                translationY = if (i < currentPositions.size) currentPositions[i] else restY
              },
        ) {
          itemContent(i, line) {
            // Tap-to-seek pauses scrolling immediately, including residual fling motion.
            flingJob?.cancel()
            holdManualViewport()
            latestOnScrollStart()
          }
        }
      }
    }

    if (footerContent != null &&
      (
        (restFooterTop + footerHeightPx >= cullTop && restFooterTop <= cullBottom) ||
          (footerCurrentY + footerHeightPx >= cullTop && footerCurrentY <= cullBottom)
      )
    ) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
              if (size.height > 0 && footerHeightPx != size.height) {
                footerHeightPx = size.height
              }
            }.graphicsLayer {
              val _tick = frameTick
              translationY = footerCurrentY
            },
      ) {
        footerContent()
      }
    }
  }
}
