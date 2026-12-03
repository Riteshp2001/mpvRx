/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.liquidglass.LiquidPillButton
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import app.gyrolet.mpvrx.ui.theme.controlColor
import app.gyrolet.mpvrx.ui.theme.spacing
import dev.vivvvek.seeker.Segment
import app.gyrolet.mpvrx.utils.media.PlaybackUtilities

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CurrentChapter(
  chapter: Segment,
  modifier: Modifier = Modifier,
  onClick: () -> Unit = {},
  onLongClick: () -> Unit = {},
) {
  val borderless = LocalBorderlessPlayerControls.current
  val enableLiquidGlass = liquidGlassActive() && !borderless
  val chapterContentColor = if (borderless) controlColor else playerButtonContentColor()

  val chapterContent: @Composable () -> Unit = {
    val startTimeSec = chapter.start.toInt()
    val timeText = remember(startTimeSec) { PlaybackUtilities.prettyTime(startTimeSec) }
    Row(
      modifier = Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
    ) {
      Text(
        text = timeText,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        color = if (borderless) chapterContentColor else MaterialTheme.colorScheme.primary,
      )
      if (chapter.name.isNotBlank()) {
        Text(
          text = Typography.bullet.toString(),
          textAlign = TextAlign.Center,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          color = chapterContentColor,
          overflow = TextOverflow.Clip,
        )
        AnimatedContent(
          targetState = chapter,
          modifier = Modifier.weight(1f, fill = false),
          transitionSpec = {
            if (targetState.start > initialState.start) {
              (slideInVertically { height -> height } + fadeIn())
                .togetherWith(slideOutVertically { height -> -height } + fadeOut())
            } else {
              (slideInVertically { height -> -height } + fadeIn())
                .togetherWith(slideOutVertically { height -> height } + fadeOut())
            }.using(SizeTransform(clip = true))
          },
          label = "ChapterTitle",
        ) { currentChapter ->
          Text(
            text = currentChapter.name,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            fontWeight = FontWeight.ExtraBold,
            color = chapterContentColor,
            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
          )
        }
      }
    }
  }

  if (enableLiquidGlass) {
    LiquidPillButton(
      onClick = onClick,
      onLongClick = onLongClick,
      height = 45.dp,
      modifier = modifier.widthIn(max = 220.dp),
      horizontalPadding = MaterialTheme.spacing.medium,
    ) {
      chapterContent()
    }
  } else {
    Surface(
      modifier =
        modifier
          .height(45.dp)
          .widthIn(max = 220.dp)
          .clip(AppShapeScale.full)
          .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = stringResource(R.string.audiobook_add_bookmark),
          ),
      shape = AppShapeScale.full,
      color = if (borderless) Color.Transparent else playerButtonContainerColor(),
      contentColor = chapterContentColor,
      tonalElevation = 0.dp,
      border = if (borderless) null else BorderStroke(1.dp, playerButtonBorderColor()),
    ) {
      chapterContent()
    }
  }
}
