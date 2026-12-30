/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.liquidglass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.ui.icons.AnimatedIcon
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.player.controls.LocalPlayerButtonsClickEvent
import app.gyrolet.mpvrx.ui.player.controls.PlayerButtonAlpha
import app.gyrolet.mpvrx.ui.player.controls.components.LocalBorderlessPlayerControls
import app.gyrolet.mpvrx.ui.player.controls.components.LocalPlayerButtonsOpacity
import app.gyrolet.mpvrx.ui.player.controls.components.asPlayerButtonBackground
import app.gyrolet.mpvrx.ui.player.controls.components.playerButtonBorderColor
import app.gyrolet.mpvrx.ui.player.controls.components.playerButtonContainerColor
import app.gyrolet.mpvrx.ui.player.controls.components.playerButtonContentColor
import app.gyrolet.mpvrx.ui.player.controls.components.stableNumericWidth
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.controls.components.withTabularDigits
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.theme.themeComponentSurfaceColor
import app.gyrolet.mpvrx.ui.theme.themeTarget
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule

private data class PlayerControlCornerSize(
  val fraction: Float,
) : CornerSize {
  override fun toPx(
    shapeSize: Size,
    density: Density,
  ): Float = shapeSize.minDimension * fraction
}

@Composable
internal fun rememberPlayerControlShape(
  active: Boolean?,
  defaultShape: Shape = CircleShape,
): Shape {
  if (active == null) return defaultShape
  val corner by animateFloatAsState(
    targetValue = if (active) 0.28f else 0.5f,
    animationSpec = if (AppMotion.playerReducedMotion()) snap() else AppMotion.Spatial.Expressive,
    label = "playerControlActiveShape",
  )
  return RoundedCornerShape(PlayerControlCornerSize(corner.coerceIn(0f, 0.5f)))
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AdaptiveControlsButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: AppIcon? = null,
  onLongClick: () -> Unit = {},
  text: String? = null,
  title: String? = null,
  color: Color? = null,
  surfaceColor: Color = Color.Unspecified,
  buttonSize: Dp = PlayerLiquidTokens.ButtonSize,
  useGlass: Boolean = true,
  backdrop: Backdrop? = LocalKyantPlayerBackdrop.current,
  enabled: Boolean = true,
  onLongClickLabel: String? = null,
  borderless: Boolean? = null,
  active: Boolean? = null,
) {
  val iconScale by animateFloatAsState(
    targetValue = if (active == true) 1.08f else 1f,
    animationSpec = if (AppMotion.playerReducedMotion()) snap() else AppMotion.Spatial.Expressive,
    label = "playerControlActiveIcon",
  )
  AdaptiveControlsContainer(
    onClick = onClick,
    modifier = modifier.widthIn(min = buttonSize),
    onLongClick = onLongClick,
    color = color ?: Color.Unspecified,
    surfaceColor = surfaceColor,
    useGlass = useGlass,
    borderless = borderless ?: LocalBorderlessPlayerControls.current,
    buttonSize = buttonSize,
    spacing = 4.dp,
    horizontalPadding = if (text != null) 8.dp else 0.dp,
    backdrop = backdrop,
    enabled = enabled,
    onLongClickLabel = onLongClickLabel,
    active = active,
  ) {
    if (icon != null) {
      AnimatedIcon(
        imageVector = icon,
        contentDescription = title ?: text,
        tint = LocalContentColor.current,
        modifier =
          Modifier.size(PlayerLiquidTokens.IconSize).graphicsLayer {
            scaleX = iconScale
            scaleY = iconScale
          },
        reduceMotion = AppMotion.playerReducedMotion(),
      )
    }
    if (text != null) {
      Text(
        text = text,
        style =
          if (active != null) {
            MaterialTheme.typography.labelLargeEmphasized.withTabularDigits()
          } else {
            MaterialTheme.typography.labelLargeEmphasized
          },
        color = LocalContentColor.current,
        maxLines = 1,
        modifier = if (active != null) Modifier.stableNumericWidth(text) else Modifier,
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AdaptiveControlsContainer(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: () -> Unit = {},
  color: Color = Color.Unspecified,
  surfaceColor: Color = Color.Unspecified,
  isInteractive: Boolean = true,
  useGlass: Boolean = true,
  borderless: Boolean = LocalBorderlessPlayerControls.current,
  buttonSize: Dp = 40.dp,
  spacing: Dp = 8.dp,
  horizontalPadding: Dp? = null,
  backdrop: Backdrop? = LocalKyantPlayerBackdrop.current,
  enabled: Boolean = true,
  onLongClickLabel: String? = null,
  active: Boolean? = null,
  content: @Composable RowScope.() -> Unit,
) {
  val liquidGlassEnabled = liquidGlassActive()
  val clickEvent = LocalPlayerButtonsClickEvent.current
  val interactionSource = remember { MutableInteractionSource() }
  val reduceMotion = AppMotion.playerReducedMotion()
  val resolvedTint =
    color.takeUnless { it == Color.Unspecified }
      ?: if (borderless) {
        LocalContentColor.current
      } else if (liquidGlassEnabled) {
        PlayerLiquidTokens.contentColor
      } else {
        playerButtonContentColor()
      }
  val backgroundLevel = LocalPlayerButtonsOpacity.current
  val resolvedSurface =
    if (liquidGlassEnabled) {
      // Below the default level the whole glass layer fades instead (glassLayerAlpha).
      val base = surfaceColor.takeUnless { it == Color.Unspecified }
        ?: themeComponentSurfaceColor(ThemeColorRole.PlayerButton, PlayerLiquidTokens.surfaceColor)
      base.copy(alpha = PlayerButtonAlpha.glassTint(base.alpha, backgroundLevel))
    } else {
      surfaceColor.takeUnless { it == Color.Unspecified }?.asPlayerButtonBackground()
        ?: playerButtonContainerColor()
    }
  val contentTint =
    if (enabled) resolvedTint else resolvedTint.copy(alpha = resolvedTint.alpha * PlayerButtonAlpha.DISABLED_CONTENT)
  val animatedContentTint by animateColorAsState(
    targetValue = contentTint,
    animationSpec = if (reduceMotion) snap() else AppMotion.Effect.Color,
    label = "playerControlContentTint",
  )
  val renderLiquidGlass = liquidGlassEnabled && useGlass && !borderless
  val buttonShape =
    rememberPlayerControlShape(
      active,
      if (horizontalPadding != null && horizontalPadding > 0.dp) Capsule() else CircleShape,
    )
  // Above the default level the glass tint thickens toward opaque; below it the whole glass fades.
  val glassLayerAlpha = PlayerButtonAlpha.glassLayer(backgroundLevel)
  val controlModifier =
    modifier
      .then(if (color == Color.Unspecified && !borderless) Modifier.themeTarget(ThemeColorRole.PlayerText) else Modifier)
      .then(
        if (surfaceColor == Color.Unspecified && !borderless && useGlass && backgroundLevel > 0f) {
          Modifier.themeTarget(ThemeColorRole.PlayerButton)
        } else Modifier,
      )
      // LiquidButton already clips its glass to the capsule. Clipping again here, over the larger
      // minimum touch target, would cut its drop shadow into a hard-edged halo.
      .tvFocusHighlight(buttonShape, isInteractive && enabled, clipToShape = !renderLiquidGlass)
      .then(if (isInteractive) Modifier.minimumInteractiveComponentSize() else Modifier)
      .then(
        if (isInteractive && active != null) {
          Modifier.semantics { selected = active }
        } else {
          Modifier
        },
      )

  if (renderLiquidGlass) {
    CompositionLocalProvider(LocalContentColor provides animatedContentTint) {
      LiquidButton(
        onClick = {
          clickEvent()
          onClick()
        },
        onLongClick = {
          clickEvent()
          onLongClick()
        },
        onLongClickLabel = onLongClickLabel,
        modifier = controlModifier,
        enabled = isInteractive && enabled,
        surfaceColor = resolvedSurface,
        height = buttonSize,
        spacing = spacing,
        horizontalPadding = horizontalPadding ?: 8.dp,
        backdrop = backdrop,
        backgroundAlpha = glassLayerAlpha,
        shape = buttonShape,
        content = content,
      )
    }
  } else {
    Surface(
      shape = buttonShape,
      color =
        if (borderless || !useGlass) {
          Color.Transparent
        } else {
          resolvedSurface
        },
      contentColor = animatedContentTint,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      border =
        if (borderless || !useGlass) {
          null
        } else {
          BorderStroke(1.dp, playerButtonBorderColor())
        },
      modifier =
        controlModifier
          .heightIn(min = buttonSize)
          .appPressFeedback(
            interactionSource,
            enabled = isInteractive && enabled,
            pressedScale = 0.94f,
            reduceMotion = reduceMotion,
          ).clip(buttonShape)
          .then(
            if (isInteractive) {
              Modifier.combinedClickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = {
                  clickEvent()
                  onClick()
                },
                onLongClick = {
                  clickEvent()
                  onLongClick()
                },
                onLongClickLabel = onLongClickLabel,
              )
            } else {
              Modifier
            },
          ),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = horizontalPadding ?: MaterialTheme.spacing.small),
          horizontalArrangement = Arrangement.spacedBy(spacing),
          content = content,
        )
      }
    }
  }
}
