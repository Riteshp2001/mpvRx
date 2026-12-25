/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.fab

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.presentation.components.LiquidGlassStyle
import app.gyrolet.mpvrx.presentation.components.LiquidGlassSurface
import app.gyrolet.mpvrx.presentation.components.LocalLiquidGlassBackdrop
import app.gyrolet.mpvrx.presentation.components.ProvideLiquidGlassBackdrop
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import com.kyant.backdrop.Backdrop

/**
 * Neutral Apple-style adaptive Liquid Glass palette for floating action buttons and their
 * expanded menu pills. Strictly avoids Monet / Material 3 container tints and hardcoded dark
 * fills so both Light and Dark modes keep crisp contrast and refraction.
 */
@Immutable
internal data class AppFabGlassColors(
  val restingGlass: Color,
  val expandedGlass: Color,
  val contentColor: Color,
  val fallbackColor: Color,
)

@Composable
internal fun rememberAppFabGlassColors(): AppFabGlassColors {
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val fallback = MaterialTheme.colorScheme.surfaceContainerHigh
  return remember(isDark, fallback) {
    if (isDark) {
      AppFabGlassColors(
        restingGlass = Color(0xFF222226).copy(alpha = 0.48f),
        expandedGlass = Color(0xFF303036).copy(alpha = 0.66f),
        contentColor = Color.White,
        fallbackColor = fallback,
      )
    } else {
      AppFabGlassColors(
        restingGlass = Color.White.copy(alpha = 0.54f),
        expandedGlass = Color.White.copy(alpha = 0.72f),
        contentColor = Color(0xFF1C1C1E),
        fallbackColor = fallback,
      )
    }
  }
}

/**
 * Provides [backdrop] to floating chrome when available so FABs share the screen's already
 * captured parent backdrop layer instead of creating isolated per-control backdrops.
 */
@Composable
internal fun WithOptionalLiquidGlassBackdrop(
  backdrop: Backdrop?,
  content: @Composable () -> Unit,
) {
  if (backdrop != null) {
    ProvideLiquidGlassBackdrop(backdrop = backdrop, content = content)
  } else {
    content()
  }
}

/**
 * Shared toggle FAB used by browser screens.
 *
 * - Material 3 mode: delegates directly to [ToggleFloatingActionButton] (zero visual change,
 *   zero glass overhead).
 * - Liquid Glass mode (when a parent [LocalLiquidGlassBackdrop] is provided): renders a real
 *   refracting [LiquidGlassSurface] with Light/Dark adaptive tint and high-contrast content.
 *
 * Must be placed *outside* the layer captured into [LocalLiquidGlassBackdrop] (i.e., as a sibling
 * of the captured `Scaffold`) so it can refract the content behind it without self-recording.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppToggleFab(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable (checkedProgress: Float) -> Unit,
) {
  val backdrop = LocalLiquidGlassBackdrop.current
  val useGlass = liquidGlassActive() && backdrop != null

  if (!useGlass) {
    ToggleFloatingActionButton(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = modifier,
    ) {
      content(checkedProgress)
    }
    return
  }

  val colors = rememberAppFabGlassColors()
  val reduceMotion = AppMotion.shouldReduceMotion()
  val checkedProgress by animateFloatAsState(
    targetValue = if (checked) 1f else 0f,
    animationSpec =
      if (reduceMotion) {
        snap()
      } else {
        spring(
          dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
          stiffness = AppMotion.Spatial.Expressive.stiffness,
        )
      },
    label = "app_glass_fab_progress",
  )
  val interactionSource = remember { MutableInteractionSource() }
  val glassColor = lerp(colors.restingGlass, colors.expandedGlass, checkedProgress.coerceIn(0f, 1f))

  LiquidGlassSurface(
    shape = CircleShape,
    style = LiquidGlassStyle.Navigation,
    glassColor = glassColor,
    fallbackColor = colors.fallbackColor,
    contentColor = colors.contentColor,
    backdrop = backdrop,
    glowStrength = 0.45f,
    modifier =
      modifier
        .size(56.dp)
        .appPressFeedback(interactionSource, reduceMotion = reduceMotion)
        .toggleable(
          value = checked,
          onValueChange = onCheckedChange,
          interactionSource = interactionSource,
          indication = null,
          role = Role.Button,
        ),
  ) {
    Box(
      modifier = Modifier.size(56.dp),
      contentAlignment = Alignment.Center,
    ) {
      CompositionLocalProvider(LocalContentColor provides colors.contentColor) {
        content(checkedProgress)
      }
    }
  }
}

/**
 * Icon helper for [AppToggleFab] that uses explicit high-contrast tint and smooth rotation in
 * Liquid Glass mode (avoiding M3's `animateIcon` white-on-white tint) and delegates to
 * [animateIcon] in Material 3 mode.
 */
@Composable
internal fun AppToggleFabIcon(
  imageVector: AppIcon,
  checkedProgress: Float,
  contentDescription: String? = null,
  enabled: Boolean = true,
) {
  val useGlass = liquidGlassActive() && LocalLiquidGlassBackdrop.current != null
  Icon(
    imageVector = imageVector,
    contentDescription = contentDescription,
    tint = LocalContentColor.current,
    modifier =
      if (useGlass) {
        Modifier.graphicsLayer {
          rotationZ = if (enabled) checkedProgress * 90f else 0f
        }
      } else {
        Modifier.animateIcon({ if (enabled) checkedProgress else 0f })
      },
  )
}

/**
 * Shared menu item pill for [androidx.compose.material3.FloatingActionButtonMenu].
 *
 * - Material 3 mode: delegates directly to [FloatingActionButtonMenuItem].
 * - Liquid Glass mode (when a parent [LocalLiquidGlassBackdrop] is provided): renders a neutral
 *   frosted pill refracting the exact same parent backdrop as [AppToggleFab].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingActionButtonMenuScope.AppFabMenuItem(
  visible: Boolean,
  onClick: () -> Unit,
  text: @Composable () -> Unit,
  icon: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  val backdrop = LocalLiquidGlassBackdrop.current
  val useGlass = liquidGlassActive() && backdrop != null

  if (!useGlass) {
    FloatingActionButtonMenuItem(
      onClick = onClick,
      text = text,
      icon = icon,
      modifier = modifier,
    )
    return
  }

  val colors = rememberAppFabGlassColors()
  val reduceMotion = AppMotion.shouldReduceMotion()
  val interactionSource = remember { MutableInteractionSource() }

  AnimatedVisibility(
    visible = visible,
    enter =
      if (reduceMotion) {
        fadeIn(snap())
      } else {
        fadeIn(
          spring(
            dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
            stiffness = AppMotion.Spatial.Expressive.stiffness,
          ),
        ) +
          scaleIn(
            initialScale = 0.86f,
            transformOrigin = TransformOrigin(1f, 0.5f),
            animationSpec =
              spring(
                dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
                stiffness = AppMotion.Spatial.Expressive.stiffness,
              ),
          )
      },
    exit =
      if (reduceMotion) {
        fadeOut(snap())
      } else {
        fadeOut(
          spring(
            dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
            stiffness = AppMotion.Spatial.Standard.stiffness,
          ),
        ) +
          scaleOut(
            targetScale = 0.86f,
            transformOrigin = TransformOrigin(1f, 0.5f),
            animationSpec =
              spring(
                dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
                stiffness = AppMotion.Spatial.Standard.stiffness,
              ),
          )
      },
  ) {
    // Extra transparent padding around the glass surface keeps the soft drop shadow from
    // being clipped into a hard vertical/horizontal box edge by AnimatedVisibility's layer.
    LiquidGlassSurface(
      shape = CircleShape,
      style = LiquidGlassStyle.Navigation,
      glassColor = colors.restingGlass,
      fallbackColor = colors.fallbackColor,
      contentColor = colors.contentColor,
      backdrop = backdrop,
      glowStrength = 0.45f,
      modifier =
        modifier
          .padding(horizontal = 10.dp, vertical = 4.dp)
          .appPressFeedback(interactionSource, pressedScale = 0.96f, reduceMotion = reduceMotion)
          .clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick,
          ),
    ) {
      Row(
        modifier =
          Modifier
            .defaultMinSize(minHeight = 52.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        CompositionLocalProvider(
          LocalContentColor provides colors.contentColor,
          LocalTextStyle provides MaterialTheme.typography.labelLarge,
        ) {
          icon()
          text()
        }
      }
    }
  }
}
