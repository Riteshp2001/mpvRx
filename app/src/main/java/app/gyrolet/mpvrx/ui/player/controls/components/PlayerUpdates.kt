/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import android.content.res.Configuration.ORIENTATION_PORTRAIT
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.liquidglass.LocalKyantPlayerBackdrop
import app.gyrolet.mpvrx.ui.liquidglass.drawCapsuleTint
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassEffects
import app.gyrolet.mpvrx.ui.liquidglass.outsideShadow
import app.gyrolet.mpvrx.ui.liquidglass.rememberLiquidGlassSettings
import app.gyrolet.mpvrx.ui.player.PlayerActivity
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.theme.AppMotion
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.roundedfilled.Replay
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import dev.vivvvek.seeker.Segment
import `is`.xyz.mpv.Utils
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.roundToInt

private val compactSpeedIndicatorWidth = 32.dp

// Shared feedback tokens: the level meters and transient numeric pills have the same
// surface treatment and value typography, while their orientation stays gesture-specific.
internal val FeedbackPillMinHeight = 40.dp

@Composable
internal fun feedbackPillColor(glass: Boolean): Color =
  MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (glass) 0.45f else 0.86f)

@Composable
internal fun feedbackPillBorderColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)

@Composable
internal fun feedbackValueStyle(): TextStyle = MaterialTheme.typography.bodyMedium.withTabularDigits()

/** Equal-width digits where the font supports them. */
fun TextStyle.withTabularDigits(): TextStyle = copy(fontFeatureSettings = "tnum")

// Signs and separators that locale-formatted numbers may use: ASCII/Unicode minus, plus, Arabic separators.
private const val NUMERIC_PUNCTUATION = "+-\u2212.,\u066B\u066C"

/** Wording without numbers: "Zoom: 95%" and "Zoom: −100%" share a key, a different message does not. */
private fun numericWidthKey(text: String): String =
  text.filterNot {
    it.isDigit() || it in NUMERIC_PUNCTUATION || Character.getType(it) == Character.FORMAT.toInt()
  }

/**
 * Shared anti-jitter sizing for every live-number indicator on the player. While the wording of [text]
 * stays the same the element can grow but never shrink, so digits with different glyph widths cannot
 * make it jitter; new wording lets it fit its content again.
 */
@Composable
fun Modifier.stableNumericWidth(text: String): Modifier {
  // Layout-only memory: not snapshot state, so widening never triggers recomposition.
  val widestPx = remember(numericWidthKey(text)) { intArrayOf(0) }
  return layout { measurable, constraints ->
    val minWidth = maxOf(constraints.minWidth, widestPx[0]).coerceAtMost(constraints.maxWidth)
    val placeable = measurable.measure(constraints.copy(minWidth = minWidth))
    widestPx[0] = maxOf(widestPx[0], placeable.width)
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
}

@Composable
private fun rememberPlayerUpdateOffset(): State<androidx.compose.ui.unit.Dp> {
  val activity = LocalActivity.current as? PlayerActivity
  val playerViewModel =
    remember(activity) {
      activity?.let { ViewModelProvider(it)[PlayerViewModel::class.java] }
    }

  val controlsShown = playerViewModel?.controlsShown?.collectAsState()?.value ?: false
  val controlsLocked = playerViewModel?.areControlsLocked?.collectAsState()?.value ?: false
  val brightnessSliderShown = playerViewModel?.isBrightnessSliderShown?.collectAsState()?.value ?: false
  val volumeSliderShown = playerViewModel?.isVolumeSliderShown?.collectAsState()?.value ?: false
  val areButtonsVisible = controlsShown && !controlsLocked && !brightnessSliderShown && !volumeSliderShown
  val isPortrait = LocalConfiguration.current.orientation == ORIENTATION_PORTRAIT

  // Keep mpvRx's current visible-control placement intact (104dp portrait / 64dp landscape).
  // mpvRex moves its OSD toward the top when controls disappear. Applying that movement as an
  // internal offset avoids touching the carefully tuned PlayerControls constraints and padding.
  val targetOffset =
    if (areButtonsVisible) {
      0.dp
    } else if (isPortrait) {
      (-40).dp
    } else {
      (-32).dp
    }

  return animateDpAsState(
    targetValue = targetOffset,
    animationSpec = if (AppMotion.playerReducedMotion()) snap() else tween(150),
    label = "player_update_controls_offset",
  )
}

/** Shared container for every player pill; [stableWidthText] keeps it from jittering as numbers change. */
@Composable
fun PlayerUpdate(
  modifier: Modifier = Modifier,
  stableWidthText: String = "",
  content: @Composable () -> Unit = {},
) {
  val controlsOffset = rememberPlayerUpdateOffset()
  val backdrop = LocalKyantPlayerBackdrop.current
  val glassSettings = rememberLiquidGlassSettings()
  val glassEnabled = liquidGlassActive()
  val reducedMotion = AppMotion.playerReducedMotion()
  val renderGlass = glassEnabled && backdrop != null
  // Capture composable-context colors before entering DrawScope lambdas
  val pillColor = feedbackPillColor(renderGlass)
  val pillBorder = feedbackPillBorderColor()
  val contentColor = MaterialTheme.colorScheme.onSurface

  val glassModifier =
    if (renderGlass) {
      Modifier
        .graphicsLayer { clip = false }
        .drawBackdrop(
          backdrop = checkNotNull(backdrop),
          shape = { Capsule() },
          effects = {
            liquidGlassEffects(
              glassSettings,
              blurRadius = 8.dp.toPx(),
              refractionHeight = 10.dp.toPx(),
              refractionAmount = 14.dp.toPx(),
              vibrant = true,
              refractionEnabled = !reducedMotion,
            )
          },
          highlight = {
            glassSettings.highlight(
              Highlight.Ambient.copy(alpha = if (reducedMotion) 0.20f else 0.40f),
            )
          },
          shadow = {
            Shadow(radius = 8.dp, color = Color.Black.copy(alpha = 0.16f))
          },
          innerShadow = {
            InnerShadow(radius = 2.dp, color = Color.White.copy(alpha = 0.14f))
          },
          onDrawSurface = {
            drawCapsuleTint(glassSettings.surfaceColor(pillColor))
          },
        )
    } else {
      Modifier
        .outsideShadow(Capsule(), radius = 8.dp)
        .clip(Capsule())
        .background(pillColor)
        .border(1.dp, pillBorder, Capsule())
    }

  CompositionLocalProvider(LocalContentColor provides contentColor) {
    Box(
      modifier =
        modifier
          .offset { IntOffset(0, controlsOffset.value.roundToPx()) }
          // animateContentSize() clips to its bounds, so it must sit inside the glass; otherwise the
          // drop shadow gets cut into a rectangular box around the capsule.
          .then(glassModifier)
          .then(if (reducedMotion) Modifier else Modifier.animateContentSize(animationSpec = tween(140))),
    ) {
      Box(
        modifier =
          Modifier
            .stableNumericWidth(stableWidthText)
            .heightIn(min = FeedbackPillMinHeight)
            .padding(vertical = 6.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
      ) {
        content()
      }
    }
  }
}

@Composable
fun TextPlayerUpdate(
  text: String,
  modifier: Modifier = Modifier,
) {
  PlayerUpdate(modifier, stableWidthText = text) {
    Text(
      text = text,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center,
      color = MaterialTheme.colorScheme.onSurface,
      style = feedbackValueStyle(),
    )
  }
}

@Composable
fun MultipleSpeedPlayerUpdate(
  currentSpeed: Float,
  modifier: Modifier = Modifier,
) {
  CompactSpeedIndicator(currentSpeed = currentSpeed, modifier = modifier)
}

@Composable
fun CompactSpeedIndicator(
  currentSpeed: Float,
  modifier: Modifier = Modifier,
) {
  val speedString = remember(currentSpeed) { currentSpeed.formatSpeed() }

  // During a held speed gesture the value may change at touch-sample rate.
  // Keeping a single text node avoids queuing an animation for every intermediate value.
  PlayerUpdate(modifier, stableWidthText = "${speedString}×") {
    Text(
      text = "${speedString}×",
      modifier = Modifier.widthIn(min = compactSpeedIndicatorWidth),
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center,
      style = feedbackValueStyle(),
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
fun ResumeAvailablePlayerUpdate(
  position: Int,
  onResume: () -> Unit,
  modifier: Modifier = Modifier,
) {
  PlayerUpdate(modifier) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.player_resume_from_pill, Utils.prettyTime(position)),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
      )
      Surface(
        shape = RoundedCornerShape(100.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier =
          Modifier
            .clip(RoundedCornerShape(100.dp))
            .clickable(onClick = onResume),
      ) {
        Text(
          text = stringResource(R.string.player_resume_action),
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
fun ResumedFromPlayerUpdate(
  position: Int,
  onRestart: () -> Unit,
  modifier: Modifier = Modifier,
) {
  PlayerUpdate(modifier) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = stringResource(R.string.player_resumed_from_pill, Utils.prettyTime(position)),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
      )
      Surface(
        shape = RoundedCornerShape(100.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier =
          Modifier
            .clip(RoundedCornerShape(100.dp))
            .clickable(onClick = onRestart),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = MaterialSymbols.RoundedFilled.Replay,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp),
          )
          Text(
            text = stringResource(R.string.player_restart_action),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

internal fun Float.formatSpeed(): String {
  val rounded = (this * 100f).roundToInt() / 100f
  return if (rounded % 1f == 0f) {
    rounded.toInt().toString()
  } else {
    String.format(Locale.ROOT, "%.2f", rounded).trimEnd('0')
  }
}

@Composable
fun SeekPlayerUpdate(
  currentTime: String,
  seekDelta: String,
  modifier: Modifier = Modifier,
  chapterTitle: String? = null,
) {
  val stableTextStyle = feedbackValueStyle()
  PlayerUpdate(modifier, stableWidthText = "$currentTime $seekDelta") {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = currentTime,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center,
          color = MaterialTheme.colorScheme.onSurface,
          style = stableTextStyle,
        )
        if (seekDelta.isNotEmpty()) {
          Text(
            text = seekDelta,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            style = stableTextStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      if (!chapterTitle.isNullOrBlank()) {
        Text(
          text = chapterTitle,
          modifier = Modifier.widthIn(max = 220.dp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = MaterialTheme.typography.labelMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

private fun chapterTitleAt(chapters: List<Segment>, position: Float): String? {
  // Chapter starts are sorted by the playback model. Use a binary upper bound so even
  // long chapter/bookmark lists are cheap to inspect during a rapid scrub.
  if (!position.isFinite()) return null
  var low = 0
  var high = chapters.size
  while (low < high) {
    val mid = low + (high - low) / 2
    if (chapters[mid].start <= position) low = mid + 1 else high = mid
  }
  return chapters.getOrNull(low - 1)?.name?.takeIf { it.isNotBlank() }
}

/**
 * The swipe-seek chip reads only the live target itself. Its text recomposes when a
 * displayed second, delta, or chapter changes rather than on every touch update.
 */
@Composable
fun HorizontalSeekPlayerUpdate(
  startPosition: Float,
  position: StateFlow<Float>,
  modifier: Modifier = Modifier,
  chapters: List<Segment> = emptyList(),
) {
  val positionState = position.collectAsState()
  val seconds by remember(positionState) { derivedStateOf { positionState.value.toInt() } }
  val deltaSeconds by remember(positionState, startPosition) { derivedStateOf { (positionState.value - startPosition).toInt() } }
  val chapterTitle by remember(positionState, chapters) { derivedStateOf { chapterTitleAt(chapters, positionState.value) } }
  val currentTime = remember(seconds) { formatSeekTime(seconds) }
  val seekDelta =
    remember(deltaSeconds) {
      if (deltaSeconds >= 0) "+${formatSeekTime(deltaSeconds)}" else "−${formatSeekTime(-deltaSeconds)}"
    }
  SeekPlayerUpdate(currentTime = currentTime, seekDelta = seekDelta, modifier = modifier, chapterTitle = chapterTitle)
}

/** The timeline drag uses the same feedback pill and chapter lookup as a swipe seek. */
@Composable
fun SeekbarScrubPlayerUpdate(
  position: StateFlow<Float>,
  chapters: List<Segment>,
  modifier: Modifier = Modifier,
) {
  val positionState = position.collectAsState()
  val seconds by remember(positionState) { derivedStateOf { positionState.value.toInt() } }
  val chapterTitle by remember(positionState, chapters) { derivedStateOf { chapterTitleAt(chapters, positionState.value) } }
  val currentTime = remember(seconds) { formatSeekTime(seconds) }
  SeekPlayerUpdate(currentTime = currentTime, seekDelta = "", modifier = modifier, chapterTitle = chapterTitle)
}

private fun formatSeekTime(seconds: Int): String {
  val absSeconds = kotlin.math.abs(seconds)
  val hours = absSeconds / 3600
  val minutes = (absSeconds % 3600) / 60
  val secs = absSeconds % 60
  return if (hours > 0) {
    String.format("%d:%02d:%02d", hours, minutes, secs)
  } else {
    String.format("%02d:%02d", minutes, secs)
  }
}
