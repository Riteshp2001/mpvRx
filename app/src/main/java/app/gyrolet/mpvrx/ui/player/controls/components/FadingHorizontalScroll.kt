/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Tracks which scrollable control rows are currently scrolling, fling included.
 *
 * Rows report through [TrackScrollInProgress]; [isAnyScrollInProgress] stays true while at least
 * one of them is scrolling, so the player controls' auto-hide timer can pause during a scroll
 * instead of fading the bar out mid-drag. Only scroll start/end edges update the state, never
 * per-frame positions.
 */
@Stable
internal class ScrollInProgressTracker {
  private val activeStates = mutableSetOf<ScrollState>()

  var isAnyScrollInProgress by mutableStateOf(false)
    private set

  fun onScrollInProgressChanged(
    state: ScrollState,
    inProgress: Boolean,
  ) {
    val changed = if (inProgress) activeStates.add(state) else activeStates.remove(state)
    if (changed) {
      isAnyScrollInProgress = activeStates.isNotEmpty()
    }
  }
}

/** Reports [state]'s scroll edges to [tracker] for as long as this composition stays alive. */
@Composable
internal fun TrackScrollInProgress(
  state: ScrollState,
  tracker: ScrollInProgressTracker,
) {
  val currentTracker by rememberUpdatedState(tracker)
  LaunchedEffect(state) {
    snapshotFlow { state.isScrollInProgress }.collect { inProgress ->
      currentTracker.onScrollInProgressChanged(state, inProgress)
    }
  }
  DisposableEffect(state) {
    onDispose { currentTracker.onScrollInProgressChanged(state, false) }
  }
}

internal fun Modifier.fadingHorizontalScroll(
  state: ScrollState,
  reverseScrolling: Boolean = false,
  fadeLength: Dp = 24.dp,
  shadowRoom: Dp = 8.dp,
): Modifier =
  this
    .graphicsLayer {
      compositingStrategy = if (state.maxValue > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
      drawContent()
      val fadePx = fadeLength.toPx().coerceAtMost(size.width / 2f)
      if (fadePx <= 0f || state.maxValue <= 0) return@drawWithContent
      val firstItemOnRight = (layoutDirection == LayoutDirection.Rtl) != reverseScrolling
      val hiddenBefore = state.value.toFloat()
      val hiddenAfter = (state.maxValue - state.value).toFloat()
      val hiddenLeft = if (firstItemOnRight) hiddenAfter else hiddenBefore
      val hiddenRight = if (firstItemOnRight) hiddenBefore else hiddenAfter
      val leftEdgeAlpha = 1f - (hiddenLeft / fadePx).coerceIn(0f, 1f)
      val rightEdgeAlpha = 1f - (hiddenRight / fadePx).coerceIn(0f, 1f)
      if (leftEdgeAlpha < 1f) {
        drawRect(
          brush =
            Brush.horizontalGradient(
              0f to Color.Black.copy(alpha = leftEdgeAlpha),
              1f to Color.Black,
              startX = 0f,
              endX = fadePx,
            ),
          size = Size(fadePx, size.height),
          blendMode = BlendMode.DstIn,
        )
      }
      if (rightEdgeAlpha < 1f) {
        drawRect(
          brush =
            Brush.horizontalGradient(
              0f to Color.Black,
              1f to Color.Black.copy(alpha = rightEdgeAlpha),
              startX = size.width - fadePx,
              endX = size.width,
            ),
          topLeft = Offset(size.width - fadePx, 0f),
          size = Size(fadePx, size.height),
          blendMode = BlendMode.DstIn,
        )
      }
    }.padding(vertical = shadowRoom)
    .horizontalScroll(state, reverseScrolling = reverseScrolling)
