/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.presentation.components.LocalCompactSheetControls
import app.gyrolet.mpvrx.ui.components.IconSwitch
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.preferences.LocalInsidePreferenceCard
import app.gyrolet.mpvrx.ui.preferences.LocalPlayerSettingsPanel
import app.gyrolet.mpvrx.ui.preferences.PreferenceTileVisualState
import app.gyrolet.mpvrx.ui.preferences.SettingsLayout
import app.gyrolet.mpvrx.ui.preferences.playerSettingAvailability
import app.gyrolet.mpvrx.ui.preferences.playerSettingSummary
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.animatedConnectedContainerColor
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import app.gyrolet.mpvrx.ui.theme.rememberLowEndDevice
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.ui.theme.themeToggleSubtitleColor
import app.gyrolet.mpvrx.ui.theme.themeToggleSubtitleOverride
import app.gyrolet.mpvrx.ui.theme.themeToggleTitleColor
import app.gyrolet.mpvrx.ui.theme.themeToggleTitleOverride
import app.gyrolet.mpvrx.ui.theme.withMinimumContrastAgainst
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SwitchPreference(
  value: Boolean,
  onValueChange: (Boolean) -> Unit,
  title: @Composable () -> Unit,
  summary: @Composable (() -> Unit)? = null,
  icon: @Composable (() -> Unit)? = null,
  enabled: Boolean = true,
  titleStyle: TextStyle = MaterialTheme.typography.bodyLargeEmphasized,
  summaryStyle: TextStyle = MaterialTheme.typography.bodyMedium,
  switchModifier: Modifier = Modifier,
  modifier: Modifier = Modifier,
  groupIndex: Int? = null,
  groupSize: Int? = null,
  compact: Boolean = LocalPlayerSettingsPanel.current || LocalCompactSheetControls.current,
) {
  val availability = playerSettingAvailability(modifier)
  if (!availability.visible) return
  val canChange = enabled && availability.enabled
  val effectiveSummary = playerSettingSummary(availability, enabled, summary)
  require((groupIndex == null) == (groupSize == null)) {
    "groupIndex and groupSize must either both be set or both be null"
  }
  if (groupIndex != null && groupSize != null) {
    require(groupSize > 0 && groupIndex in 0 until groupSize) {
      "groupIndex ($groupIndex) must be within groupSize ($groupSize)"
    }
  }
  val lowEnd = rememberLowEndDevice()
  val haptics = rememberAppHaptics()
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val updateValue: (Boolean) -> Unit = { checked ->
    if (canChange && checked != value) {
      onValueChange(checked)
      haptics.selection(checked)
    }
  }
  val insideConnectedCard = LocalInsidePreferenceCard.current
  val frostedGlass = app.gyrolet.mpvrx.ui.liquidglass.LocalPlayerGlassSurfaceActive.current
  val shape =
    when {
      insideConnectedCard -> MaterialTheme.shapes.small
      groupIndex != null && groupSize != null ->
        rememberConnectedShape(
          index = groupIndex,
          itemCount = groupSize,
          layout = ConnectedLayout.Vertical,
          pressed = pressed && canChange,
          selected = value,
          reduceMotion = lowEnd || AppMotion.shouldReduceMotion(),
        )
      else -> MaterialTheme.shapes.large
    }
  // Inside a connected PreferenceCard the parent owns all tile fills, including selection.
  // Standalone switches still draw their own animated tonal surfaces.
  val containerColor =
    animatedConnectedContainerColor(
      selected = value,
      pressed = pressed && !insideConnectedCard && groupIndex != null,
      enabled = canChange,
      containerColor =
        when {
          insideConnectedCard -> Color.Transparent
          frostedGlass -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
          groupIndex != null -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
          else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
      selectedContainerColor =
        when {
          insideConnectedCard -> Color.Transparent
          frostedGlass -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
          groupIndex != null -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.90f)
          else -> MaterialTheme.colorScheme.secondaryContainer
        },
      reduceMotion = lowEnd || AppMotion.shouldReduceMotion(),
    )
  val colors = MaterialTheme.colorScheme
  // Connected PreferenceCard paints the selected secondary container behind a transparent
  // child Surface. Its text must follow that container, not the unselected surface.
  val titleFallback =
    if (value && !frostedGlass) colors.onSecondaryContainer.withMinimumContrastAgainst(colors.secondaryContainer)
    else colors.onSurface
  val summaryFallback = if (value && !frostedGlass) titleFallback else colors.onSurfaceVariant
  val titleColor = themeToggleTitleColor(value, titleFallback)
  val summaryColor = themeToggleSubtitleColor(value, summaryFallback)
  val contentAlpha = if (canChange) 1f else 0.38f
  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .then(
          if (insideConnectedCard) {
            Modifier.layoutId(PreferenceTileVisualState(selected = value, pressed = pressed && canChange))
          } else {
            Modifier
          },
        ).tvFocusHighlight(shape, enabled = canChange, focusedScale = 1.01f),
    shape = shape,
    color = containerColor,
    contentColor = titleColor.copy(alpha = titleColor.alpha * contentAlpha),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .then(
            if (lowEnd) {
              Modifier
            } else {
              Modifier.appPressFeedback(
                interactionSource,
                enabled = canChange,
                pressedScale = 0.99f,
              )
            },
          ).clip(shape)
          .toggleable(
            value = value,
            enabled = canChange,
            role = Role.Switch,
            interactionSource = interactionSource,
            indication = androidx.compose.material3.ripple(),
            onValueChange = updateValue,
          ).then(if (compact) Modifier.heightIn(min = 48.dp) else Modifier)
          .padding(
            horizontal = if (compact) 12.dp else SettingsLayout.rowHorizontalPadding,
            vertical = if (compact) 8.dp else SettingsLayout.rowVerticalPadding,
          ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (icon != null) {
        Box(
          modifier = Modifier.padding(end = if (compact) 12.dp else 16.dp),
          contentAlignment = Alignment.Center,
        ) {
          icon()
        }
      }

      Column(
        modifier =
          Modifier
            .weight(1f)
            .padding(end = if (compact) 12.dp else 16.dp)
            .themeTarget(
              ThemeColorRole.ToggleTitle,
              ThemeColorRole.ToggleCheckedTitle,
              ThemeColorRole.ToggleUncheckedTitle,
              ThemeColorRole.ToggleSubtitle,
              ThemeColorRole.ToggleCheckedSubtitle,
              ThemeColorRole.ToggleUncheckedSubtitle,
            ),
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
      ) {
        SwitchTextSlot(
          style = titleStyle,
          color = titleColor.copy(alpha = titleColor.alpha * contentAlpha),
          explicitOverride = themeToggleTitleOverride(value) != null,
          content = title,
        )
        if (effectiveSummary != null) {
          SwitchTextSlot(
            style = summaryStyle,
            color = summaryColor.copy(alpha = summaryColor.alpha * contentAlpha),
            explicitOverride = themeToggleSubtitleOverride(value) != null,
            content = effectiveSummary,
          )
        }
      }

      IconSwitch(
        checked = value,
        onCheckedChange = null,
        enabled = canChange,
        modifier = switchModifier,
      )
    }
  }
}

// Legacy summary slots often explicitly read onSurfaceVariant rather than inheriting
// ProvideTextStyle. Limit the color projection to this one text slot, only when a
// toggle-specific override exists, so old themes and adjacent controls are unchanged.
@Composable
private fun SwitchTextSlot(
  style: TextStyle,
  color: Color,
  explicitOverride: Boolean,
  content: @Composable () -> Unit,
) {
  if (explicitOverride) {
    MaterialTheme(
      colorScheme = MaterialTheme.colorScheme.copy(onSurface = color, onSurfaceVariant = color),
    ) {
      androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides color,
      ) {
        ProvideTextStyle(style.copy(color = color), content = content)
      }
    }
  } else {
    ProvideTextStyle(style.copy(color = color), content = content)
  }
}
