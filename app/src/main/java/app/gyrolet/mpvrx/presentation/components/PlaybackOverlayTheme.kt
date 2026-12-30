// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.presentation.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.ui.components.themedFilterChipColors
import app.gyrolet.mpvrx.ui.liquidglass.LocalKyantPlayerBackdrop
import app.gyrolet.mpvrx.ui.liquidglass.LocalPlayerGlassSurfaceActive
import app.gyrolet.mpvrx.ui.liquidglass.playerGlassSurface
import app.gyrolet.mpvrx.ui.liquidglass.playerGlassSurfaceEnabled
import app.gyrolet.mpvrx.ui.player.controls.components.panels.PlaybackPanelHeader
import app.gyrolet.mpvrx.ui.player.controls.components.rememberTvInitialFocusRequester
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetSelectionColor
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.trackInk
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusGroup
import app.gyrolet.mpvrx.ui.player.controls.components.tvInitialFocus
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.LocalDarkThemeComponentOverrides
import app.gyrolet.mpvrx.ui.theme.LocalThemeComponentOverrides
import app.gyrolet.mpvrx.ui.theme.LocalVisualThemeDarkMode
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.themeTarget

// Keep video overlays readable over bright frames, independent of the library theme.
internal val LocalPlaybackSheets = staticCompositionLocalOf { false }
internal val LocalOverlayStyle = staticCompositionLocalOf { false }
internal val TrackShape = RoundedCornerShape(12.dp)

@Composable
internal fun PlaybackOverlayTheme(glass: Boolean = playerGlassSurfaceEnabled(), content: @Composable () -> Unit) {
  val primary = MaterialTheme.colorScheme.primary
  val componentOverrides = LocalDarkThemeComponentOverrides.current
  val textOverride = componentOverrides[ThemeColorRole.PlayerText]
  val panelOverride = componentOverrides[ThemeColorRole.PlayerPanel]
  val scheme = remember(primary, textOverride, panelOverride) {
    val accent = if (primary.luminance() < 0.36f) lerp(primary, Color.White, 0.54f) else primary
    darkColorScheme(
      primary = accent,
      onPrimary = Color.Black,
      primaryContainer = lerp(Color(0xFF121215), accent, 0.24f),
      onPrimaryContainer = Color.White,
      secondary = accent,
      onSecondary = Color.Black,
      secondaryContainer = lerp(Color(0xFF121215), accent, 0.22f),
      onSecondaryContainer = Color.White,
      surface = panelOverride ?: Color(0xFF111114),
      onSurface = textOverride ?: Color.White,
      onSurfaceVariant = textOverride ?: Color(0xFFC6C6CE),
      surfaceContainerLow = Color(0xFF18181B),
      surfaceContainer = Color(0xFF212125),
      surfaceContainerHigh = Color(0xFF28282D),
      surfaceContainerHighest = Color(0xFF34343A),
    )
  }
  val shapes = remember { Shapes(small = TrackShape, medium = TrackShape, large = TrackShape, extraLarge = RoundedCornerShape(16.dp)) }
  CompositionLocalProvider(
    LocalOverlayStyle provides true,
    LocalThemeComponentOverrides provides LocalDarkThemeComponentOverrides.current,
    LocalVisualThemeDarkMode provides true,
    LocalCompactSheetControls provides true,
    LocalContentColor provides (textOverride ?: Color.White),
    LocalPlayerGlassSurfaceActive provides glass,
  ) {
    MaterialTheme(colorScheme = scheme, shapes = shapes, content = content)
  }
}

private val LocalSlideDistance = staticCompositionLocalOf<State<Float>?> { null }

// Follow the same transition as the moving rail, including interrupted dismissals and swaps.
@Composable
internal fun AnimatedVisibilityScope.PlaybackSlide(
  enabled: Boolean,
  content: @Composable () -> Unit,
) {
  val distance =
    if (enabled) {
      transition.animateFloat(
        transitionSpec = {
          if (targetState == EnterExitState.PostExit) {
            tween(AppMotion.Sheet.ExitMillis, easing = AppMotion.ExitEasing)
          } else {
            tween(AppMotion.Sheet.EnterMillis, easing = AppMotion.EnterEasing)
          }
        },
        label = "playbackScrimOffset",
      ) { if (it == EnterExitState.Visible) 0f else 0.25f }
    } else null
  CompositionLocalProvider(LocalSlideDistance provides distance, content = content)
}

/** A fixed video overlay. Only the lists scroll, so sliders never move the overlay. */
@Composable
internal fun PlaybackOverlay(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  railWidth: Dp = 444.dp,
  useFrostedGlass: Boolean = true,
  content: @Composable ColumnScope.() -> Unit,
) {
  val focus = rememberTvInitialFocusRequester()
  val slideDistance = LocalSlideDistance.current
  val glass = useFrostedGlass && playerGlassSurfaceEnabled()
  PlaybackOverlayTheme(glass) {
    Box(modifier.fillMaxSize()) {
      Box(
        Modifier.matchParentSize()
          .drawWithCache {
            val side = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))
            val top = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.60f), Color.Transparent))
            val shade = Color.Black.copy(alpha = if (size.width > size.height) 0.34f else 0.60f)
            val offset = (slideDistance?.value ?: 0f) * size.width
            val feather = minOf(offset * 3f, size.width * 0.16f, 112.dp.toPx())
            val mask =
              if (feather > 0f) {
                Brush.horizontalGradient(
                  0f to Color.Transparent,
                  0.25f to Color.Black.copy(alpha = 0.15f),
                  0.5f to Color.Black.copy(alpha = 0.5f),
                  0.75f to Color.Black.copy(alpha = 0.85f),
                  1f to Color.Black,
                  endX = feather,
                )
              } else null
            val bounds = Rect(0f, 0f, size.width, size.height)
            val paint = if (mask != null) Paint() else null
            onDrawBehind {
              if (mask != null && paint != null) {
                // Isolate the mask so it only softens the scrim, never video or controls.
                drawContext.canvas.withSaveLayer(bounds, paint) {
                  drawRect(side)
                  drawRect(shade)
                  drawRect(top)
                  drawRect(mask, blendMode = BlendMode.DstIn)
                }
              } else {
                drawRect(side)
                drawRect(shade)
                drawRect(top)
              }
            }
          }
          .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismissRequest),
      )
      BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        val horizontal = if (maxWidth >= 840.dp) 32.dp else 16.dp
        val vertical = if (maxHeight >= 420.dp) 20.dp else 8.dp
        val reducedMotion = AppMotion.playerReducedMotion()
        // Sample the player once for the whole panel. Native HDR can supply a
        // null backdrop, in which case the shared surface uses a translucent tint.
        val material =
          if (glass) {
            Modifier.playerGlassSurface(
              backdrop = LocalKyantPlayerBackdrop.current,
              shape = RoundedCornerShape(24.dp),
              containerColor = MaterialTheme.colorScheme.surface,
            ).padding(horizontal = 10.dp, vertical = 6.dp)
          } else Modifier
        Column(
          Modifier.align(AbsoluteAlignment.BottomRight)
            .padding(horizontal = horizontal, vertical = vertical)
            .widthIn(max = railWidth).fillMaxWidth()
            // Fill the available height (instead of a fixed 620dp cap) so tall
            // content fits without scrolling; short content still wraps.
            .heightIn(max = maxHeight)
            // Grow/shrink instead of jumping when a section appears or is hidden: the
            // bottom-right corner (and therefore the header's screen edge) stays pinned
            // while the size animates, instead of the whole rail snapping to a new origin.
            .animateContentSize(
              animationSpec =
                if (reducedMotion) androidx.compose.animation.core.snap() else AppMotion.Spatial.StandardSize,
            )
            .then(material)
            .themeTarget(ThemeColorRole.PlayerPanel, ThemeColorRole.PlayerText)
            .tvFocusGroup().tvInitialFocus(focus)
            .pointerInput(Unit) {}
            .semantics { dismiss { onDismissRequest(); true } },
          content = content,
        )
      }
    }
  }
}

@Composable
internal fun TrackSheet(
  title: String,
  onDismissRequest: () -> Unit,
  modifier: Modifier,
  adjustmentsFirst: Boolean = false,
  languages: LazyListScope.(ConnectedLayout) -> Unit = {},
  hasLanguages: Boolean = false,
  tracks: LazyListScope.() -> Unit,
  adjustments: LazyListScope.() -> Unit,
) {
  BackHandler(onBack = onDismissRequest)
  val window = sheetWindow()
  PlaybackOverlay(
    onDismissRequest = onDismissRequest,
    modifier = Modifier.semantics { paneTitle = title },
    railWidth = if (window.width > window.height && window.width >= 600.dp) 960.dp else 444.dp,
  ) {
    PlaybackPanelHeader(title, onDismissRequest)
    BoxWithConstraints(modifier.fillMaxWidth().weight(1f, fill = false)) {
      val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
      if (maxWidth >= if (hasLanguages) 688.dp else 536.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
          LazyColumn(Modifier.weight(1f), contentPadding = padding, content = adjustments)
          LazyColumn(Modifier.weight(1f), contentPadding = padding, content = tracks)
          if (hasLanguages) {
            LazyColumn(Modifier.width(152.dp), contentPadding = padding) { languages(ConnectedLayout.Vertical) }
          }
        }
      } else {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = padding) {
          if (adjustmentsFirst) adjustments()
          if (hasLanguages) {
            item {
              LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) { languages(ConnectedLayout.Horizontal) }
            }
          }
          tracks()
          if (!adjustmentsFirst) adjustments()
        }
      }
    }
  }
}

// Only used when a sheet is presented by PlayerControls. Other hosts keep the standard sheet.
@Composable
internal fun PlaybackOptions(
  onDismissRequest: () -> Unit,
  confirmDismiss: () -> Boolean,
  title: String?,
  subtitle: String?,
  leadingIcon: app.gyrolet.mpvrx.ui.icons.AppIcon?,
  modifier: Modifier,
  preferredWidth: Dp?,
  actions: @Composable RowScope.() -> Unit,
  showClose: Boolean,
  useFrostedGlass: Boolean,
  content: @Composable () -> Unit,
) {
  val close: () -> Unit = { if (confirmDismiss()) onDismissRequest() }
  BackHandler(onBack = close)
  val reduced = AppMotion.playerReducedMotion()
  val opacity = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) opacity.animateTo(1f, tween(200)) }
  PlaybackOverlay(
    onDismissRequest = close,
    useFrostedGlass = useFrostedGlass,
    modifier = Modifier.graphicsLayer { alpha = opacity.value }.semantics { if (title != null) paneTitle = title },
    railWidth = preferredWidth ?: if (title == null) 760.dp else 640.dp,
  ) {
    if (title != null) {
      PlaybackPanelHeader(
        title = title,
        onDismissRequest = close,
        subtitle = subtitle,
        leadingContent = { SheetHeaderIcon(leadingIcon) },
        actions = actions,
        showClose = showClose,
      )
    }
    Box(Modifier.weight(1f, fill = false).fillMaxWidth().then(modifier)) { content() }
  }
}

@Composable
internal fun playbackChipColors() = with(MaterialTheme.colorScheme) {
  themedFilterChipColors(
    containerColor = playerSheetSelectionColor(false),
    labelColor = onSurface,
    selectedContainerColor = playerSheetSelectionColor(true),
    selectedLabelColor = trackInk(true),
    selectedLeadingIconColor = trackInk(true),
    selectedTrailingIconColor = trackInk(true),
  )
}
