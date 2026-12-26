/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.presentation.components.playbackChipColors
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.LocalPlayerGlassSurfaceActive
import app.gyrolet.mpvrx.ui.liquidglass.playerGlassContainerColor
import app.gyrolet.mpvrx.ui.player.TrackNode
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.theme.AppMotion
import java.util.Locale

/**
 * Shared Material 3 Expressive state colors for player selection sheets.
 * No background panel behind whole option groups; each selectable row owns its surface.
 * A frosted sheet keeps its existing transparency without stacking another blur layer.
 */
@Composable
internal fun playerSheetSelectionColor(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
): Color {
  val colors = MaterialTheme.colorScheme
  if (app.gyrolet.mpvrx.presentation.components.LocalOverlayStyle.current) {
    return if (selected) colors.primary.copy(alpha = 0.27f) else colors.onSurface.copy(alpha = 0.08f)
  }
  if (frosted) {
    return colors.onSurface.copy(alpha = if (selected) 0.18f else 0.07f)
  }
  val color =
    if (selected) colors.secondaryContainer else colors.surfaceContainerHigh
  return playerGlassContainerColor(color, selected = selected, frosted = false)
}

/** Every player option gets its own animated Material 3 state surface. */
@Composable
internal fun animatedPlayerSheetSelectionColorState(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
  label: String = "playerOptionSelection",
  pressed: Boolean = false,
  enabled: Boolean = true,
): State<Color> {
  val reduceMotion = AppMotion.playerReducedMotion()
  val baseColor = playerSheetSelectionColor(selected, frosted)
  return animateColorAsState(
    targetValue =
      if (pressed && enabled) {
        androidx.compose.ui.graphics
          .lerp(
            baseColor,
            if (frosted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            0.10f,
          )
      } else {
        baseColor
      },
    animationSpec = if (reduceMotion) snap() else AppMotion.Effect.Color,
    label = label,
  )
}

@Composable
internal fun animatedPlayerSheetSelectionColor(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
  label: String = "playerOptionSelection",
  pressed: Boolean = false,
  enabled: Boolean = true,
): Color = animatedPlayerSheetSelectionColorState(selected, frosted, label, pressed, enabled).value

/**
 * Draws the animated selection background directly in the draw phase,
 * avoiding recomposition of children during selection color animations.
 */
@Composable
internal fun Modifier.animatedPlayerSheetBackground(
  selected: Boolean,
  shape: Shape = MaterialTheme.shapes.medium,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
  label: String = "playerOptionSelection",
): Modifier {
  val colorState = animatedPlayerSheetSelectionColorState(selected, frosted, label)
  return this
    .clip(shape)
    .drawBehind {
      drawRect(colorState.value)
    }
}

data class TrackBadge(
  val text: String,
  val emphasized: Boolean = false,
)

@Composable
internal fun trackInk(selected: Boolean): Color =
  if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

@Composable
internal fun trackSurface(selected: Boolean, pressed: Boolean = false): Color =
  when {
    selected -> MaterialTheme.colorScheme.primary
    pressed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    else -> Color.Transparent
  }

@Composable
internal fun TrackCheck(selected: Boolean) {
  if (selected) {
    Icon(Icons.RoundedFilled.Check, contentDescription = null, modifier = Modifier.size(20.dp), tint = trackInk(true))
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrackBadgeFlow(
  badges: List<TrackBadge>,
  selected: Boolean,
  modifier: Modifier = Modifier,
) {
  if (badges.isEmpty()) return
  FlowRow(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    badges.forEachIndexed { index, badge ->
      if (badge.emphasized) {
        Surface(
          shape = TrackShape,
          color = trackInk(selected).copy(alpha = 0.14f),
          contentColor = trackInk(selected),
        ) {
          Text(
            badge.text,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
          )
        }
      } else {
        Text(
          text = if (index == 0 || badges[index - 1].emphasized) badge.text else "· " + badge.text,
          style = MaterialTheme.typography.bodySmall,
          color = trackInk(selected).copy(alpha = 0.76f),
        )
      }
    }
  }
}

/** A compact, scrollable language filter does not steal a column from the tracks. */
@Composable
internal fun TrackLanguageFilter(languages: List<String>, selected: String?, onSelect: (String?) -> Unit) {
  LazyRow(
    modifier = Modifier.fillMaxWidth(),
    contentPadding = PaddingValues(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    items(listOf<String?>(null) + languages, key = { "language:" + it.orEmpty() }) { code ->
      val label = if (code == null) stringResource(R.string.track_all_languages)
        else Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() } ?: code
      FilterChip(
        selected = selected == code,
        onClick = { onSelect(code) },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        shape = TrackShape,
        colors = playbackChipColors(),
        modifier = Modifier.tvFocusHighlight(TrackShape),
      )
    }
  }
}

/** Keeps secondary controls accessible without crowding the track picker. */
@Composable
internal fun TrackDisclosure(label: String, expanded: Boolean, onToggle: () -> Unit) {
  Surface(
    onClick = onToggle,
    shape = TrackShape,
    color = playbackRowColor(),
    contentColor = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.fillMaxWidth().tvFocusHighlight(TrackShape),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
      Icon(
        if (expanded) Icons.RoundedFilled.ExpandLess else Icons.RoundedFilled.ExpandMore,
        contentDescription = stringResource(if (expanded) R.string.generic_collapse else R.string.generic_expand),
      )
    }
  }
}

@Composable
internal fun playbackRowColor() =
  if (LocalPlayerGlassSurfaceActive.current) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
  else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)

@Composable
internal fun PlaybackActionRow(
  icon: AppIcon,
  label: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  highlighted: Boolean = false,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = TrackShape,
    color = if (highlighted) trackSurface(true) else playbackRowColor(),
    contentColor = trackInk(highlighted).copy(alpha = if (enabled) 1f else 0.42f),
    modifier = Modifier.fillMaxWidth().tvFocusHighlight(TrackShape, enabled = enabled),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      val tint =
        if (highlighted) {
          MaterialTheme.colorScheme.onPrimary
        } else {
          MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.42f)
        }
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
      Text(
        label,
        Modifier.weight(1f),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Icon(
        Icons.RoundedFilled.ChevronRight,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
        tint = LocalContentColor.current.copy(alpha = 0.6f),
      )
    }
  }
}

@Composable
fun getTrackTitle(track: TrackNode): String {
  val title = track.effectiveTitle
  val lang = track.effectiveLang
  val hasTitle = !title.isNullOrBlank()
  val hasLang = !lang.isNullOrBlank()

  if (track.isSubtitle && track.external == true) {
    val fileName =
      track.externalFilename
        ?.takeUnless { it.startsWith("fd://") || it.startsWith("content://") }
        ?.let { Uri.decode(it).substringAfterLast('/').substringAfterLast('\\') }
        ?.takeIf { it.isNotBlank() }
    val externalTitle = title?.takeIf { it.isNotBlank() } ?: fileName
    if (externalTitle != null) {
      return if (hasLang) "$externalTitle ($lang)" else externalTitle
    }
  }

  return when {
    hasTitle && hasLang ->
      stringResource(
        R.string.player_sheets_track_title_w_lang,
        track.id,
        title,
        lang,
      )
    hasTitle -> stringResource(R.string.player_sheets_track_title_wo_lang, track.id, title)
    hasLang -> stringResource(R.string.player_sheets_track_lang_wo_title, track.id, lang)
    !track.codecDesc.isNullOrBlank() ->
      stringResource(
        R.string.player_sheets_track_title_wo_lang,
        track.id,
        track.codecDesc,
      )
    track.isSubtitle -> stringResource(R.string.player_sheets_chapter_title_substitute_subtitle, track.id)
    track.isAudio -> stringResource(R.string.player_sheets_chapter_title_substitute_audio, track.id)
    else -> ""
  }
}

@Composable
internal fun TrackSectionTitle(title: String) {
  Text(
    title,
    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).semantics { heading() },
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.labelLarge,
  )
}

@Composable
internal fun playbackSegmentColors() = with(MaterialTheme.colorScheme) {
  SegmentedButtonDefaults.colors(
    activeContainerColor = primary,
    activeContentColor = onPrimary,
    activeBorderColor = primary,
    inactiveContainerColor = onSurface.copy(alpha = 0.08f),
    inactiveContentColor = onSurfaceVariant,
    inactiveBorderColor = onSurface.copy(alpha = 0.16f),
  )
}
