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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.LocalOverlayStyle
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.LocalPlayerGlassSurfaceActive
import app.gyrolet.mpvrx.ui.liquidglass.playerGlassContainerColor
import app.gyrolet.mpvrx.ui.player.TrackNode
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.theme.AppConnectedControlShapeTokens
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.themeComponentSurfaceColor
import app.gyrolet.mpvrx.ui.theme.themePlayerTextColor
import app.gyrolet.mpvrx.ui.theme.themeControlTextColor
import app.gyrolet.mpvrx.ui.theme.themeTarget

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
  if (LocalOverlayStyle.current || frosted) {
    if (selected) {
      return themeComponentSurfaceColor(ThemeColorRole.PlayerSelectedPanel, colors.primary.copy(alpha = 0.27f))
    }
    return themeComponentSurfaceColor(
      ThemeColorRole.PlayerPanel,
      (if (LocalOverlayStyle.current) Color.White else colors.onSurface).copy(alpha = 0.08f),
    )
  }
  val color =
    if (selected) colors.secondaryContainer else colors.surfaceContainerHigh
  return playerGlassContainerColor(
    themeComponentSurfaceColor(if (selected) ThemeColorRole.PlayerSelectedPanel else ThemeColorRole.PlayerPanel, color),
    selected = selected,
    frosted = false,
  )
}

@Composable
private fun playerSheetOutlineColor(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
): Color? =
  if (LocalOverlayStyle.current || frosted) {
    (if (LocalOverlayStyle.current) Color.White else MaterialTheme.colorScheme.onSurface)
      .copy(alpha = if (selected) 0.24f else 0.14f)
  } else {
    null
  }

/** One neutral outline per row, following the same connected corners as its fill. */
@Composable
internal fun playerSheetBorder(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
): BorderStroke? = playerSheetOutlineColor(selected, frosted)?.let { BorderStroke(1.dp, it) }

@Composable
internal fun Modifier.playerSheetOutline(
  shape: Shape,
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
): Modifier {
  val border = playerSheetBorder(selected, frosted)
  return if (border == null) this else this.border(border, shape)
}

@Composable
internal fun playbackFilterChipBorder(selected: Boolean, enabled: Boolean = true): BorderStroke? =
  (if (enabled) playerSheetBorder(selected) else null)
    ?: FilterChipDefaults.filterChipBorder(enabled = enabled, selected = selected)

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
            if (frosted) {
              if (LocalOverlayStyle.current) Color.White else MaterialTheme.colorScheme.onSurface
            } else MaterialTheme.colorScheme.primary,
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
    .themeTarget(
      if (selected) ThemeColorRole.ControlSelectedText else ThemeColorRole.ControlUnselectedText,
      ThemeColorRole.PlayerText,
      if (selected) ThemeColorRole.PlayerSelectedText else ThemeColorRole.PlayerUnselectedText,
      if (selected) ThemeColorRole.PlayerSelectedPanel else ThemeColorRole.PlayerPanel,
    )
    .playerSheetOutline(shape, selected, frosted)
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
  themePlayerTextColor(
    selected,
    themeControlTextColor(
      selected,
      if (selected && !LocalOverlayStyle.current && !LocalPlayerGlassSurfaceActive.current) {
        MaterialTheme.colorScheme.onSecondaryContainer
      } else {
        MaterialTheme.colorScheme.onSurface
      },
    ),
  )

@Composable
internal fun trackSurface(selected: Boolean, pressed: Boolean = false): Color =
  playerSheetSelectionColor(selected).let { base ->
    if (pressed) lerp(base, MaterialTheme.colorScheme.primary, 0.10f) else base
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
      Text(
        text = if (index == 0) badge.text else "· " + badge.text,
        style = MaterialTheme.typography.bodySmall,
        color = trackInk(selected).copy(alpha = if (badge.emphasized) 1f else 0.76f),
      )
    }
  }
}

@Composable
internal fun playbackRowColor() =
  playerSheetSelectionColor(false)

@Composable
internal fun PlaybackActionRow(
  icon: AppIcon,
  label: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  highlighted: Boolean = false,
  shape: Shape = connectedShape(0, 1, ConnectedLayout.Vertical),
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = shape,
    color = if (highlighted) trackSurface(true) else playbackRowColor(),
    border = playerSheetBorder(highlighted),
    contentColor = trackInk(highlighted).copy(alpha = if (enabled) 1f else 0.42f),
    modifier = Modifier.fillMaxWidth()
      .themeTarget(
        if (highlighted) ThemeColorRole.ControlSelectedText else ThemeColorRole.ControlUnselectedText,
        ThemeColorRole.PlayerText,
        if (highlighted) ThemeColorRole.PlayerSelectedText else ThemeColorRole.PlayerUnselectedText,
        if (highlighted) ThemeColorRole.PlayerSelectedPanel else ThemeColorRole.PlayerPanel,
      )
      .tvFocusHighlight(shape, enabled = enabled),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      val tint =
        if (highlighted) {
          trackInk(true)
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
    activeContainerColor = playerSheetSelectionColor(true),
    activeContentColor = trackInk(true),
    activeBorderColor = playerSheetOutlineColor(true) ?: onSurface.copy(alpha = 0.25f),
    inactiveContainerColor = playerSheetSelectionColor(false),
    inactiveContentColor = trackInk(false),
    inactiveBorderColor = playerSheetOutlineColor(false) ?: onSurface.copy(alpha = 0.12f),
  )
}

/**
 * A connected group with predictable row boundaries, including split screen, RTL and large fonts.
 * Each cell owns its own background (no stacked translucent group surface).
 * Variable-length custom chips with embedded actions should stay independent instead.
 */
@Composable
internal fun PlayerConnectedGrid(
  count: Int,
  modifier: Modifier = Modifier,
  minCellWidth: Dp = 104.dp,
  maxColumns: Int = 4,
  content: @Composable (index: Int, shape: Shape) -> Unit,
) {
  if (count == 0) return
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val gap = AppConnectedControlShapeTokens.spacing
    val columns = if (constraints.hasBoundedWidth) {
      playerConnectedColumnCount(maxWidth, LocalDensity.current.fontScale, count, minCellWidth, maxColumns)
    } else 1
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
      (0 until count).chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
          row.forEach { index ->
            Box(Modifier.weight(1f).fillMaxHeight()) {
              content(index, connectedShape(index, count, ConnectedLayout.Grid, columns, AppConnectedControlShapeTokens))
            }
          }
          repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

internal fun playerConnectedColumnCount(
  width: Dp,
  fontScale: Float,
  count: Int,
  minCellWidth: Dp,
  maxColumns: Int,
): Int {
  require(count > 0 && maxColumns > 0 && minCellWidth > 0.dp)
  val gap = AppConnectedControlShapeTokens.spacing
  return ((width + gap) / (minCellWidth * fontScale.coerceAtLeast(1f) + gap)).toInt()
    .coerceIn(1, maxColumns.coerceAtMost(count))
}

/** A full-height selectable cell; the same geometry is used for focus, ripple and the surface. */
@Composable
internal fun PlayerConnectedOption(
  shape: Shape,
  selected: Boolean,
  onClick: () -> Unit,
  enabled: Boolean = true,
  leadingIcon: (@Composable () -> Unit)? = null,
  customPreset: Boolean = false,
  label: @Composable () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val color = when {
    selected -> playerSheetSelectionColor(true)
    customPreset && LocalOverlayStyle.current -> colors.tertiary.copy(alpha = 0.15f)
    customPreset && !LocalPlayerGlassSurfaceActive.current -> colors.tertiaryContainer
    else -> playerSheetSelectionColor(false)
  }
  val ink = if (customPreset && !selected && !LocalOverlayStyle.current && !LocalPlayerGlassSurfaceActive.current) {
    colors.onTertiaryContainer
  } else trackInk(selected)
  Surface(
    modifier = Modifier.fillMaxWidth().fillMaxHeight().heightIn(min = 48.dp)
      .themeTarget(
        if (selected) ThemeColorRole.ControlSelectedText else ThemeColorRole.ControlUnselectedText,
        ThemeColorRole.PlayerText,
        if (selected) ThemeColorRole.PlayerSelectedText else ThemeColorRole.PlayerUnselectedText,
        if (selected) ThemeColorRole.PlayerSelectedPanel else ThemeColorRole.PlayerPanel,
      )
      .tvFocusHighlight(shape, enabled = enabled)
      .clip(shape)
      .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    shape = shape,
    color = color,
    border = playerSheetBorder(selected && enabled),
    contentColor = ink.copy(alpha = if (enabled) 1f else 0.48f),
  ) {
    Row(
      Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      leadingIcon?.invoke()
      androidx.compose.material3.ProvideTextStyle(
        MaterialTheme.typography.bodyMedium.copy(
          textAlign = TextAlign.Center,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        content = label,
      )
    }
  }
}

/** Shape each contiguous entry run; headings, dividers and special rows start a new group. */
internal fun <T> playerConnectedEntryShapes(entries: List<T>, isEntry: (T) -> Boolean): List<Shape?> {
  val shapes = MutableList<Shape?>(entries.size) { null }
  var start = 0
  while (start < entries.size) {
    if (!isEntry(entries[start])) {
      start++
      continue
    }
    var end = start + 1
    while (end < entries.size && isEntry(entries[end])) end++
    for (index in start until end) {
      shapes[index] = connectedShape(index - start, end - start, ConnectedLayout.Vertical)
    }
    start = end
  }
  return shapes
}
