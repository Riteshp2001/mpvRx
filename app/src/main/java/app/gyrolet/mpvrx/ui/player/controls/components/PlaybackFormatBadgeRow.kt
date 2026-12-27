// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.GrayscaleLogoFilter
import app.gyrolet.mpvrx.presentation.components.MediaBadgeLogoHeight
import app.gyrolet.mpvrx.presentation.components.badgeContrastRatio
import app.gyrolet.mpvrx.presentation.components.badgeOpticalStyle
import app.gyrolet.mpvrx.presentation.components.mediaBadgeOpticalSize
import app.gyrolet.mpvrx.presentation.components.rememberAssetLogoPainter
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.player.BadgeArtwork
import app.gyrolet.mpvrx.ui.player.PlaybackFormatBadge
import app.gyrolet.mpvrx.ui.player.observePlaybackFormatBadges
import org.koin.compose.koinInject

private val BadgeRailShape = RoundedCornerShape(12.dp)
private const val BADGE_TEXT_SCALE = 0.70f
private val ArtworkPlateShape = RoundedCornerShape(4.dp)

@Composable
internal fun PlaybackFormatBadgeRow(
  modifier: Modifier = Modifier,
  tvButtonBackground: Color? = null,
) {
  val preferences = koinInject<AppearancePreferences>()
  val showBadges by preferences.showMediaFormatBadges.collectAsState()
  if (!showBadges) return
  val colorizeBadges by preferences.colorizeMediaFormatBadges.collectAsState()

  val formatFlow = remember { observePlaybackFormatBadges() }
  val badges by formatFlow.collectAsStateWithLifecycle(initialValue = emptyList())
  if (badges.isEmpty()) return

  val backgroundLevel = LocalPlayerButtonsOpacity.current
  val foreground = if (tvButtonBackground == null) playerButtonContentColor() else Color.White
  val surfaceColor =
    when {
      tvButtonBackground != null -> tvButtonBackground.copy(alpha = 1f)
      foreground.luminance() >= 0.45f -> Color(0xFF141418)
      else -> playerButtonColorScheme().surfaceContainerHigh
    }
  val inkEdge =
    if (liquidGlassActive() || backgroundLevel < 0.45f) {
      (if (foreground.luminance() < 0.45f) Color.White else Color.Black).copy(alpha = 0.7f)
    } else {
      Color.Unspecified
    }
  PlayerControlSurface(BadgeRailShape, modifier, baseColor = tvButtonBackground) {
    MediaFormatBadges(
      badges = badges,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      foreground = foreground,
      background = surfaceColor,
      inkEdge = inkEdge,
      colorize = colorizeBadges,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MediaFormatBadges(
  badges: List<PlaybackFormatBadge>,
  modifier: Modifier = Modifier,
  foreground: Color = MaterialTheme.colorScheme.onSurface,
  background: Color = MaterialTheme.colorScheme.surface,
  inkEdge: Color = Color.Unspecified,
  colorize: Boolean = true,
  rowSpacing: Dp = 4.dp,
  logoHeight: Dp = MediaBadgeLogoHeight,
  badgeSpacing: Dp = 8.dp,
) {
  if (badges.isEmpty()) return
  FlowRow(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(badgeSpacing),
    verticalArrangement = Arrangement.spacedBy(rowSpacing),
  ) {
    badges.forEach { badge ->
      FormatBadge(
        badge = badge,
        logoHeight = logoHeight,
        foreground = foreground,
        inkEdge = inkEdge,
        darkBackground = background.luminance() < 0.179f,
        colorize = colorize,
        background = background,
        modifier = Modifier.align(Alignment.CenterVertically),
      )
    }
  }
}

@Composable
internal fun FormatBadge(
  badge: PlaybackFormatBadge,
  modifier: Modifier = Modifier,
  logoHeight: Dp = MediaBadgeLogoHeight,
  foreground: Color = MaterialTheme.colorScheme.onSurface,
  inkEdge: Color = Color.Unspecified,
  darkBackground: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.179f,
  colorize: Boolean = true,
  background: Color = if (darkBackground) Color(0xFF141418) else Color(0xFFFAFAFA),
) {
  val description =
    if (badge.isChannelLayout) {
      "${stringResource(R.string.media_info_stat_channels)}: ${badge.detail}"
    } else {
      badge.detail
    }
  val tintArgb =
    if (colorize) {
      if (darkBackground) badge.darkTintArgb else badge.lightTintArgb
    } else {
      null
    }
  val backgroundLuminance = background.luminance()
  // Prefer the format's color, but never sacrifice legibility in a dynamic light/dark theme.
  val badgeForeground =
    sequenceOf(tintArgb?.let(::Color), foreground, if (darkBackground) Color.White else Color.Black)
      .filterNotNull()
      .firstOrNull { badgeContrastRatio(it.luminance(), backgroundLuminance) >= 4.5f }
      ?: if (backgroundLuminance < 0.179f) Color.White else Color.Black
  val path = if (darkBackground) badge.darkAsset ?: badge.asset else badge.asset
  val painter = if (path == null) null else rememberAssetLogoPainter("media_format_logos/$path")
  val opticalSize =
    if (painter != null && path != null) {
      mediaBadgeOpticalSize(
        aspect = painter.intrinsicSize.width / painter.intrinsicSize.height,
        rowHeight = logoHeight.value,
        style = badgeOpticalStyle(path),
      )
    } else {
      null
    }
  val useThemeInk =
    badge.artwork == BadgeArtwork.ThemeInk ||
      painter?.isFlatInk == true && painter.inkCoverage < 0.9f && !badge.preserveColors &&
      (!colorize || painter.contrastingInkFraction(backgroundLuminance) < 0.72f)
  // Some original marks carry black or white lettering of their own. Grayscale alone does
  // not fix dark-on-dark artwork. Offer a tiny contrasting plate only when the supplied
  // theme variant cannot be read; don't recolor multicolor brand signatures into blobs.
  val plate =
    if (painter != null && !useThemeInk &&
      painter.contrastingInkFraction(backgroundLuminance) < 0.72f
    ) {
      val neutral = listOf(Color(0xFF17171B), Color(0xFFFDFDFD))
      neutral.maxByOrNull { painter.contrastingInkFraction(it.luminance()) }
    } else {
      null
    }
  val readableArtwork =
    if (useThemeInk) {
      // Tinting an already opaque SVG rectangle would turn it into a solid, anonymous block.
      painter?.inkCoverage?.let { it < 0.9f } == true
    } else {
      plate == null || painter?.contrastingInkFraction(plate.luminance())?.let { it >= 0.55f } == true
    }
  Box(modifier.heightIn(min = logoHeight), contentAlignment = Alignment.Center) {
    if (painter == null || opticalSize == null || !readableArtwork) {
      val shadow =
        if (inkEdge.isSpecified) {
          val edge = if (badgeForeground.luminance() < 0.179f) Color.White else Color.Black
          Shadow(color = edge.copy(alpha = inkEdge.alpha), blurRadius = with(LocalDensity.current) { 2.dp.toPx() })
        } else {
          null
        }
      Text(
        badge.label,
        color = badgeForeground,
        style =
          MaterialTheme.typography.labelMedium.copy(
            fontSize = (logoHeight.value * BADGE_TEXT_SCALE).sp,
            lineHeight = (logoHeight.value * 0.95f).sp,
            shadow = shadow,
          ),
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
      )
    } else {
      val edge =
        if (inkEdge.isSpecified && plate == null) {
          val edgeColor =
            if (useThemeInk) {
              if (badgeForeground.luminance() < 0.179f) Color.White else Color.Black
            } else {
              inkEdge
            }
          Modifier.logoInkEdge(painter, edgeColor.copy(alpha = inkEdge.alpha))
        } else {
          Modifier
        }
      Box(
        modifier =
          if (plate != null) {
            Modifier.background(plate, ArtworkPlateShape).padding(horizontal = 2.dp, vertical = 1.dp)
          } else {
            Modifier
          },
        contentAlignment = Alignment.Center,
      ) {
        Image(
          painter = painter,
          contentDescription = description,
          colorFilter =
            when {
              useThemeInk -> ColorFilter.tint(badgeForeground)
              !colorize && !badge.preserveColors -> GrayscaleLogoFilter
              else -> null
            },
          contentScale = ContentScale.Fit,
          modifier = Modifier.size(width = opticalSize.width.dp, height = opticalSize.height.dp).then(edge),
        )
      }
    }
  }
}

// Keep monochrome artwork readable over video without adding an opaque plate at low opacity.
private fun Modifier.logoInkEdge(
  painter: Painter,
  color: Color,
): Modifier =
  drawWithCache {
    val intrinsic = painter.intrinsicSize
    val scale = minOf(size.width / intrinsic.width, size.height / intrinsic.height)
    val fitted = intrinsic * scale
    val left = (size.width - fitted.width) / 2f
    val top = (size.height - fitted.height) / 2f
    val edge = 0.65.dp.toPx()
    val tint = ColorFilter.tint(color)
    val offsets = listOf(-edge to 0f, edge to 0f, 0f to -edge, 0f to edge)
    onDrawWithContent {
      for ((x, y) in offsets) {
        translate(left + x, top + y) { with(painter) { draw(fitted, colorFilter = tint) } }
      }
      drawContent()
    }
  }
