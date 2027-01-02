/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.CarouselDefaults
import androidx.compose.material3.carousel.CarouselItemScope
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.data.jellyfin.JellyfinClient
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinItem
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.ui.browser.cards.MediaSelectionNeighbors
import app.gyrolet.mpvrx.ui.browser.cards.mediaCardClickable
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackFormatBadge
import app.gyrolet.mpvrx.ui.player.audioChannelsBadge
import app.gyrolet.mpvrx.ui.player.audioFormatBadges
import app.gyrolet.mpvrx.ui.player.controls.components.MediaFormatBadges
import app.gyrolet.mpvrx.ui.player.controls.components.tvContextMenu
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusGroup
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.hdrBadges
import app.gyrolet.mpvrx.ui.player.resolutionLabelBadge
import app.gyrolet.mpvrx.ui.player.sourceBadge
import app.gyrolet.mpvrx.ui.player.videoCodecBadge
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.LocalDarkAppColorScheme
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import app.gyrolet.mpvrx.ui.tv.focusableWhen
import app.gyrolet.mpvrx.ui.tv.tvFocusMemory
import app.gyrolet.mpvrx.ui.utils.LocalNavigationPageActive
import app.gyrolet.mpvrx.utils.device.DeviceFormFactor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import app.gyrolet.mpvrx.ui.components.AppToast as Toast

internal fun JellyfinItem.qualityFormatBadges(): List<PlaybackFormatBadge> =
  buildList {
    resolutionLabelBadge(videoResolution)?.takeIf { it.asset != null }?.let(::add)
    videoHdrType?.takeIf(String::isNotBlank)?.let { addAll(hdrBadges(it).filter { badge -> badge.asset != null }) }
  }.distinctBy(PlaybackFormatBadge::label)

internal fun JellyfinItem.technicalFormatBadges(): List<PlaybackFormatBadge> =
  buildList {
    sourceBadge(container)?.takeIf { it.asset != null }?.let(::add)
    resolutionLabelBadge(videoResolution)?.takeIf { it.asset != null }?.let(::add)
    videoCodecBadge(videoCodec)?.takeIf { it.asset != null }?.let(::add)
    videoHdrType?.takeIf(String::isNotBlank)?.let { addAll(hdrBadges(it).filter { badge -> badge.asset != null }) }
    if (!audioCodec.isNullOrBlank()) {
      addAll(audioFormatBadges(audioCodec, audioCodecProfile, null, null).filter { it.asset != null })
    }
    audioChannelsBadge(audioChannels, null)?.takeIf { it.asset != null }?.let(::add)
  }.distinctBy(PlaybackFormatBadge::label)

/** Watch-progress overlay drawn on top of artwork; uses the always-dark accent so the
 * fill stays visible on the black track in light mode. */
@Composable
private fun WatchProgressOverlayBar(
  progress: Float,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.height(4.dp)) {
    Box(modifier = Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.6f)))
    Box(
      modifier =
        Modifier
          .fillMaxHeight()
          .fillMaxWidth(progress.coerceIn(0f, 1f))
          .background((LocalDarkAppColorScheme.current ?: MaterialTheme.colorScheme).primary),
    )
  }
}

private fun buildStarSubtitle(
  partsBeforeRating: List<String>,
  communityRating: Double?,
  criticRating: Double?,
  partsAfterRating: List<String> = emptyList(),
): AnnotatedString =
  buildAnnotatedString {
    var hasContent = false
    partsBeforeRating.filter { it.isNotBlank() }.forEach { part ->
      if (hasContent) append(" • ")
      append(part)
      hasContent = true
    }
    communityRating?.let { rating ->
      if (hasContent) append(" • ")
      withStyle(SpanStyle(fontSize = 13.5.sp)) {
        append("★ ")
      }
      append("%.1f".format(rating))
      hasContent = true
    }
    criticRating?.let { critic ->
      if (hasContent) append(" • ")
      append("🍅 ${critic.roundToInt()}%")
      hasContent = true
    }
    partsAfterRating.filter { it.isNotBlank() }.forEach { part ->
      if (hasContent) append(" • ")
      append(part)
      hasContent = true
    }
  }

// ============================================================================
// Hero Featured Carousel (Material 3 Expressive multi-browse carousel)
// ============================================================================

private val HeroPeekWidth = 56.dp
private val HeroMaxItemWidth = 960.dp
private const val HERO_AUTO_ADVANCE_MS = 5_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JellyfinHeroBanner(
  items: List<JellyfinItem>,
  server: JellyfinServer,
  onPlay: (JellyfinItem) -> Unit,
  onDetails: (JellyfinItem) -> Unit,
  modifier: Modifier = Modifier,
  autoAdvance: Boolean = true,
) {
  if (items.isEmpty()) return

  val carouselState = key(server.id) { rememberCarouselState { items.size } }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val isTelevision = DeviceFormFactor.isTelevision(context)
  val reduceMotion = AppMotion.shouldReduceMotion()
  val pageActive = LocalNavigationPageActive.current
  val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  var hasFocus by remember { mutableStateOf(false) }
  val canAutoAdvance =
    autoAdvance &&
      pageActive &&
      lifecycle.isAtLeast(Lifecycle.State.STARTED) &&
      !isTelevision &&
      !reduceMotion &&
      !hasFocus
  val gutter = jellyfinGutter()
  val currentItem = carouselState.currentItem.coerceIn(0, items.lastIndex)

  LaunchedEffect(carouselState, items.size) {
    if (carouselState.currentItem > items.lastIndex) carouselState.scrollToItem(items.lastIndex)
  }

  LaunchedEffect(carouselState, currentItem, carouselState.isScrollInProgress, canAutoAdvance, items.size) {
    if (items.size > 1 && canAutoAdvance && !carouselState.isScrollInProgress) {
      delay(HERO_AUTO_ADVANCE_MS)
      carouselState.animateScrollToItem((currentItem + 1) % items.size)
    }
  }

  val configuration = LocalConfiguration.current
  val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
  // Landscape previously pinned a short 300 dp strip; scale with the display width instead so
  // the slide keeps cinema-like proportions on tablets instead of a cramped banner.
  val heroHeight =
    (
      when {
        isTelevision -> 420.dp
        isLandscape -> (configuration.screenWidthDp.dp * 0.42f).coerceIn(360.dp, 480.dp)
        else -> 440.dp
      }
    ) * configuration.fontScale.coerceAtLeast(1f)

  val heroShape = MaterialTheme.shapes.extraLargeIncreased

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .onFocusChanged { hasFocus = it.hasFocus }
        .focusGroup(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Let the carousel bleed edge-to-edge while keeping resting slides aligned with the gutter.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      HorizontalMultiBrowseCarousel(
        state = carouselState,
        preferredItemWidth = (maxWidth - gutter * 2 - HeroPeekWidth).coerceIn(1.dp, HeroMaxItemWidth),
        modifier = Modifier.fillMaxWidth().height(heroHeight),
        itemSpacing = JellyfinSpacing.CarouselItemGap,
        contentPadding = PaddingValues(horizontal = gutter),
        flingBehavior = CarouselDefaults.singleAdvanceFlingBehavior(carouselState),
      ) { index ->
        val item = items.getOrNull(index) ?: return@HorizontalMultiBrowseCarousel
        JellyfinHeroSlide(
          item = item,
          server = server,
          isCurrent = index == currentItem,
          heroShape = heroShape,
          reduceMotion = reduceMotion,
          onPlay = { onPlay(item) },
          onDetails = { onDetails(item) },
          onReveal = { scope.launch { carouselState.animateScrollToItem(index) } },
        )
      }
    }

    if (items.size > 1) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (isTelevision) {
          FilledTonalIconButton(
            modifier = Modifier.size(40.dp).tvFocusHighlight(CircleShape),
            onClick = {
              scope.launch {
                carouselState.animateScrollToItem(
                  (currentItem - 1 + items.size) % items.size,
                )
              }
            },
          ) {
            Icon(
              if (isRtl) Icons.RoundedFilled.ChevronRight else Icons.RoundedFilled.ChevronLeft,
              stringResource(R.string.pref_gesture_media_previous),
              modifier = Modifier.size(20.dp),
            )
          }
          Spacer(Modifier.width(12.dp))
        }

        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
          tonalElevation = 1.dp,
        ) {
          SlidingWormDotsIndicator(
            selectedItem = currentItem,
            pageCount = items.size,
            reduceMotion = reduceMotion,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }

        if (isTelevision) {
          Spacer(Modifier.width(12.dp))
          FilledTonalIconButton(
            modifier = Modifier.size(40.dp).tvFocusHighlight(CircleShape),
            onClick = { scope.launch { carouselState.animateScrollToItem((currentItem + 1) % items.size) } },
          ) {
            Icon(
              if (isRtl) Icons.RoundedFilled.ChevronLeft else Icons.RoundedFilled.ChevronRight,
              stringResource(R.string.pref_gesture_media_next),
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

/**
 * One hero slide. Its content is laid out at full size and revealed by the carousel mask; text and
 * actions fade and settle in as the slide widens from a peek, while the backdrop gets subtle depth.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CarouselItemScope.JellyfinHeroSlide(
  item: JellyfinItem,
  server: JellyfinServer,
  isCurrent: Boolean,
  heroShape: androidx.compose.ui.graphics.Shape,
  reduceMotion: Boolean,
  onPlay: () -> Unit,
  onDetails: () -> Unit,
  onReveal: () -> Unit,
) {
  val context = LocalContext.current
  val isTelevision = DeviceFormFactor.isTelevision(context)
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val artworkColors = LocalDarkAppColorScheme.current ?: MaterialTheme.colorScheme
  val drawInfo = carouselItemDrawInfo
  val scrimColor = artworkColors.surfaceContainerLowest
  val chipContainerColor = artworkColors.surfaceContainerHighest.copy(alpha = 0.72f)
  val actionContainerColor = artworkColors.surfaceContainerHighest.copy(alpha = 0.78f)
  val slideInteractionSource = remember { MutableInteractionSource() }
  val playInteractionSource = remember { MutableInteractionSource() }
  val detailsInteractionSource = remember { MutableInteractionSource() }
  val trailerInteractionSource = remember { MutableInteractionSource() }
  val innerCorner = 8.dp
  val detailsButtonShape =
    if (isRtl) {
      RoundedCornerShape(topStart = innerCorner, bottomStart = innerCorner, topEnd = 50.dp, bottomEnd = 50.dp)
    } else {
      RoundedCornerShape(topStart = 50.dp, bottomStart = 50.dp, topEnd = innerCorner, bottomEnd = innerCorner)
    }
  val trailerButtonShape =
    if (isRtl) {
      RoundedCornerShape(topStart = 50.dp, bottomStart = 50.dp, topEnd = innerCorner, bottomEnd = innerCorner)
    } else {
      RoundedCornerShape(topStart = innerCorner, bottomStart = innerCorner, topEnd = 50.dp, bottomEnd = 50.dp)
    }
  val backdropUrl =
    remember(server.serverUrl, item.id, item.backdropImageTag, item.primaryImageTag, server.accessToken) {
      if (!item.backdropImageTag.isNullOrBlank()) {
        JellyfinClient.getBackdropUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = item.backdropImageTag,
          maxWidth = 1280,
          token = server.accessToken,
        )
      } else {
        JellyfinClient.getImageUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = item.primaryImageTag,
          maxWidth = 800,
          token = server.accessToken,
        )
      }
    }

  val logoUrl =
    remember(
      server.serverUrl,
      item.id,
      item.logoImageTag,
      item.parentLogoImageTag,
      item.parentLogoItemId,
      server.accessToken,
    ) {
      if (!item.logoImageTag.isNullOrBlank()) {
        JellyfinClient.getLogoUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = item.logoImageTag,
          maxWidth = 800,
          token = server.accessToken,
        )
      } else if (!item.parentLogoImageTag.isNullOrBlank() && !item.parentLogoItemId.isNullOrBlank()) {
        JellyfinClient.getLogoUrl(
          serverUrl = server.serverUrl,
          itemId = item.parentLogoItemId,
          imageTag = item.parentLogoImageTag,
          maxWidth = 800,
          token = server.accessToken,
        )
      } else {
        null
      }
    }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .appPressFeedback(slideInteractionSource, pressedScale = 0.985f, reduceMotion = reduceMotion)
        .maskClip(heroShape)
        .tvFocusMemory(listOf("hero", server.id, item.id))
        .tvFocusHighlight(heroShape, clipToShape = false)
        .onFocusChanged { if (isTelevision && it.hasFocus && !isCurrent) onReveal() }
        .tvFocusGroup()
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(
          interactionSource = slideInteractionSource,
          indication = null,
          onClickLabel = stringResource(R.string.jellyfin_details),
          onClick = { if (isCurrent) onDetails() else onReveal() },
        ),
  ) {
    RemoteImage(
      url = backdropUrl,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier =
        Modifier
          .fillMaxSize()
          .graphicsLayer {
            if (!reduceMotion) {
              val range = drawInfo.maxSize - drawInfo.minSize
              val reveal = if (range > 0f) ((drawInfo.size - drawInfo.minSize) / range).coerceIn(0f, 1f) else 1f
              val zoom = lerp(1.06f, 1.0f, reveal)
              scaleX = zoom
              scaleY = zoom
              translationX = (1f - reveal) * size.width * 0.03f
            }
          },
    )

    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              0.0f to scrimColor.copy(alpha = 0.14f),
              0.30f to Color.Transparent,
              0.58f to scrimColor.copy(alpha = 0.56f),
              1.0f to scrimColor.copy(alpha = 0.90f),
            ),
          ),
    )

    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .graphicsLayer {
            val range = drawInfo.maxSize - drawInfo.minSize
            val reveal = if (range > 0f) ((drawInfo.size - drawInfo.minSize) / range).coerceIn(0f, 1f) else 1f
            val contentProgress = ((reveal - 0.52f) / 0.48f).coerceIn(0f, 1f)
            alpha = contentProgress
            if (!reduceMotion) {
              translationY = (1f - contentProgress) * 16.dp.toPx()
            }
          },
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Bottom,
      ) {
        // Title / Logo
        if (!logoUrl.isNullOrBlank()) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth(0.85f)
                .heightIn(min = 44.dp, max = 96.dp)
                .padding(bottom = 6.dp),
            contentAlignment = Alignment.BottomStart,
          ) {
            RemoteImage(
              url = logoUrl,
              contentDescription = item.name,
              contentScale = ContentScale.Fit,
              alignment = Alignment.BottomStart,
              modifier =
                Modifier
                  .fillMaxHeight()
                  .wrapContentWidth(Alignment.Start),
            )
          }
        } else {
          Text(
            text = item.name,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 4.dp),
          )
        }

        // Genres / Tagline
        val metaText =
          when {
            item.genres.isNotEmpty() -> item.genresString
            !item.taglines.isEmpty() -> item.taglines.first()
            item.isSeries -> stringResource(R.string.jellyfin_series)
            else -> stringResource(R.string.jellyfin_movie)
          }

        if (metaText.isNotBlank()) {
          Text(
            text = metaText,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.84f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 8.dp),
          )
        }
        // Badges Row (Type, Rating, Critic, Year, Resolution)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.padding(bottom = 14.dp),
        ) {
          // Type Pill
          Surface(
            shape = CircleShape,
            color = artworkColors.primaryContainer,
            contentColor = artworkColors.onPrimaryContainer,
          ) {
            Text(
              text = stringResource(if (item.isSeries) R.string.jellyfin_series else R.string.jellyfin_movie),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }

          // Rating Pill
          item.communityRating?.let { rating ->
            Surface(
              shape = AppShapeScale.small,
              color = chipContainerColor,
              contentColor = Color.White,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  imageVector = Icons.RoundedFilled.Star,
                  contentDescription = null,
                  tint = Color(0xFFFFC107),
                  modifier = Modifier.size(12.dp),
                )
                Text(
                  text = "%.1f".format(rating),
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                )
              }
            }
          }

          // Critic Rating Pill
          item.criticRating?.let { critic ->
            Surface(
              shape = AppShapeScale.small,
              color = chipContainerColor,
              contentColor = Color.White,
            ) {
              Text(
                text = "RT ${critic.roundToInt()}%",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }

          // Year Pill
          item.productionYear?.let { year ->
            Surface(
              shape = AppShapeScale.small,
              color = chipContainerColor,
              contentColor = Color.White,
            ) {
              Text(
                text = year.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }

          // Quality Badge (4K / HDR)
          val qualityBadges = remember(item.videoResolution, item.videoHdrType) { item.qualityFormatBadges() }
          if (qualityBadges.isNotEmpty()) {
            Surface(
              shape = AppShapeScale.small,
              color = chipContainerColor,
            ) {
              MediaFormatBadges(
                badges = qualityBadges,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                foreground = Color.White,
                background = scrimColor,
                logoHeight = 13.dp,
                badgeSpacing = 5.dp,
              )
            }
          } else {
            item.qualityBadge?.let { badge ->
              Surface(
                shape = AppShapeScale.small,
                color = chipContainerColor,
              ) {
                Text(
                  text = badge,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = artworkColors.primary,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Button(
            onClick = onPlay,
            enabled = isCurrent,
            interactionSource = playInteractionSource,
            modifier =
              Modifier
                .weight(1f)
                .heightIn(min = 52.dp)
                .appPressFeedback(
                  playInteractionSource,
                  enabled = isCurrent,
                  pressedScale = 0.96f,
                  reduceMotion = reduceMotion,
                ).tvFocusHighlight(CircleShape),
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = artworkColors.primary,
                contentColor = artworkColors.onPrimary,
              ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
          ) {
            Icon(
              imageVector =
                if (item.isSeries &&
                  item.progressPercent <= 0.05f
                ) {
                  Icons.RoundedFilled.Tv
                } else {
                  Icons.RoundedFilled.PlayArrow
                },
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                when {
                  item.progressPercent > 0.05f -> stringResource(R.string.player_resume_action)
                  item.isSeries -> stringResource(R.string.jellyfin_browse_series)
                  else -> stringResource(R.string.ui_play)
                },
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilledTonalIconButton(
              onClick = onDetails,
              enabled = isCurrent,
              interactionSource = detailsInteractionSource,
              modifier =
                Modifier
                  .size(52.dp)
                  .appPressFeedback(
                    detailsInteractionSource,
                    enabled = isCurrent,
                    pressedScale = 0.94f,
                    reduceMotion = reduceMotion,
                  ).tvFocusHighlight(detailsButtonShape),
              shape = detailsButtonShape,
              colors =
                IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = actionContainerColor,
                  contentColor = artworkColors.onSurface,
                ),
            ) {
              Icon(
                imageVector = Icons.RoundedFilled.Info,
                contentDescription = stringResource(R.string.jellyfin_details),
                modifier = Modifier.size(22.dp),
              )
            }

            FilledTonalIconButton(
              onClick = {
                val rawUrl = item.remoteTrailerUrl?.takeIf { it.isNotBlank() }
                val trailerUrl =
                  if (!rawUrl.isNullOrBlank()) {
                    if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                      rawUrl
                    } else {
                      "https://www.youtube.com/watch?v=$rawUrl"
                    }
                  } else {
                    "https://www.youtube.com/results?search_query=${java.net.URLEncoder.encode(
                      "${item.name} trailer",
                      "UTF-8",
                    )}"
                  }
                val intent =
                  Intent(Intent.ACTION_VIEW, Uri.parse(trailerUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  }
                try {
                  context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                  Toast.makeText(context, R.string.jellyfin_open_trailer_error, Toast.LENGTH_LONG).show()
                }
              },
              enabled = isCurrent,
              interactionSource = trailerInteractionSource,
              shape = trailerButtonShape,
              modifier =
                Modifier
                  .size(52.dp)
                  .appPressFeedback(
                    trailerInteractionSource,
                    enabled = isCurrent,
                    pressedScale = 0.94f,
                    reduceMotion = reduceMotion,
                  ).tvFocusHighlight(trailerButtonShape),
              colors =
                IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = actionContainerColor,
                  contentColor = artworkColors.onSurface,
                ),
            ) {
              Icon(
                imageVector = Icons.RoundedFilled.Movie,
                contentDescription = stringResource(R.string.jellyfin_trailer),
                modifier = Modifier.size(22.dp),
              )
            }
          }
        }
      }
    }
  }
}

private fun visibleDotCount(
  pageCount: Int,
  requestedDots: Int,
): Int =
  when {
    requestedDots >= pageCount -> pageCount
    requestedDots % 2 == 0 -> requestedDots - 1
    else -> requestedDots
  }

private fun dotWindowStart(
  pageFraction: Float,
  pageCount: Int,
  visibleDots: Int,
): Float = (pageFraction - visibleDots / 2).coerceIn(0f, (pageCount - visibleDots).toFloat())

private fun dotScale(
  index: Int,
  windowStart: Int,
  pageCount: Int,
  visibleDots: Int,
  edgeScale: Float,
): Float {
  val windowEnd = windowStart + visibleDots - 1
  return when {
    index !in windowStart..windowEnd -> 0f
    index == windowStart && windowStart > 0 -> edgeScale
    index == windowEnd && windowEnd < pageCount - 1 -> edgeScale
    else -> 1f
  }
}

private fun wormStart(pageFraction: Float): Float {
  val page = floor(pageFraction)
  return page + ((pageFraction - page) * 2f - 1f).coerceIn(0f, 1f)
}

private fun wormEnd(pageFraction: Float): Float {
  val page = floor(pageFraction)
  return page + ((pageFraction - page) * 2f).coerceIn(0f, 1f)
}

@Composable
private fun SlidingWormDotsIndicator(
  selectedItem: Int,
  pageCount: Int,
  modifier: Modifier = Modifier,
  reduceMotion: Boolean = false,
  visibleDotCount: Int = 5,
  dotWidth: Dp = 6.dp,
  dotHeight: Dp = 5.dp,
  activeDotWidth: Dp = 18.dp,
  activeDotHeight: Dp = 6.dp,
  edgeDotScale: Float = 0.65f,
  spacing: Dp = 5.dp,
) {
  if (pageCount <= 1) return

  val fractionState =
    animateFloatAsState(
      targetValue = selectedItem.coerceIn(0, pageCount - 1).toFloat(),
      animationSpec = if (reduceMotion) AppMotion.ReducedAlpha else AppMotion.Spatial.ExpressiveFast,
      label = "jellyfin_carousel_indicator",
    )

  val activeColor = MaterialTheme.colorScheme.primary
  val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
  val dots = visibleDotCount(pageCount, visibleDotCount)
  val extraWidth = (activeDotWidth - dotWidth).coerceAtLeast(0.dp)

  Spacer(
    modifier =
      modifier
        .size(
          width = dotWidth * dots + extraWidth + spacing * (dots - 1),
          height = activeDotHeight,
        ).drawWithCache {
          val dotWPx = dotWidth.toPx()
          val dotHPx = dotHeight.toPx()
          val activeHPx = activeDotHeight.toPx()
          val extraPx = extraWidth.toPx()
          val stepPx = dotWPx + spacing.toPx()
          val wormRadius = CornerRadius(activeHPx / 2f)
          val centerY = activeHPx / 2f

          onDrawBehind {
            val pageFraction = fractionState.value.coerceIn(0f, (pageCount - 1).toFloat())
            val windowStart = dotWindowStart(pageFraction, pageCount, dots)
            val windowFloor = windowStart.toInt()
            val windowProgress = windowStart - windowFloor
            val lastDrawn = min(windowFloor + dots, pageCount - 1)
            val isRtl = layoutDirection == LayoutDirection.Rtl

            withTransform({
              if (isRtl) scale(-1f, 1f)
              translate(left = -windowStart * stepPx)
            }) {
              for (index in windowFloor..lastDrawn) {
                val sizeFactor =
                  lerp(
                    dotScale(index, windowFloor, pageCount, dots, edgeDotScale),
                    dotScale(index, windowFloor + 1, pageCount, dots, edgeDotScale),
                    windowProgress,
                  )
                if (sizeFactor > 0f) {
                  val shiftX = (index - pageFraction).coerceIn(0f, 1f) * extraPx
                  val w = dotWPx * sizeFactor
                  val h = dotHPx * sizeFactor
                  val centerX = index * stepPx + shiftX + dotWPx / 2f
                  drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(centerX - w / 2f, centerY - h / 2f),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(h / 2f),
                  )
                }
              }

              val start = wormStart(pageFraction)
              val end = wormEnd(pageFraction)
              drawRoundRect(
                color = activeColor,
                topLeft = Offset(start * stepPx, 0f),
                size = Size((end - start) * stepPx + dotWPx + extraPx, activeHPx),
                cornerRadius = wormRadius,
              )
            }
          }
        },
  )
}

// ============================================================================
// Section Header with Optional "See All" Action
// ============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyfinSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onSeeAll: (() -> Unit)? = null,
  personAvatar: app.gyrolet.mpvrx.domain.jellyfin.JellyfinPerson? = null,
  server: JellyfinServer? = null,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = jellyfinGutter())
        .heightIn(min = 40.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (personAvatar != null && server != null) {
      val avatarUrl =
        remember(server.serverUrl, personAvatar.id, personAvatar.primaryImageTag, server.accessToken) {
          JellyfinClient.getImageUrl(
            serverUrl = server.serverUrl,
            itemId = personAvatar.id,
            imageTag = personAvatar.primaryImageTag,
            maxWidth = 150,
            token = server.accessToken,
          )
        }
      Box(
        modifier =
          Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
      ) {
        if (!personAvatar.primaryImageTag.isNullOrBlank()) {
          RemoteImage(
            url = avatarUrl,
            contentDescription = personAvatar.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = Icons.RoundedFilled.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
          )
        }
      }
    }

    // The title starts on the same edge as the cards below it.
    Column(Modifier.weight(1f).semantics { heading() }) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (onSeeAll != null) {
      FilledTonalButton(
        onClick = onSeeAll,
        modifier = Modifier.heightIn(min = 40.dp).tvFocusHighlight(CircleShape),
        shape = CircleShape,
        contentPadding = PaddingValues(start = 16.dp, end = 10.dp),
      ) {
        Text(
          text = stringResource(R.string.profile_view_all),
          style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
          imageVector =
            if (LocalLayoutDirection.current ==
              LayoutDirection.Rtl
            ) {
              Icons.RoundedFilled.ChevronLeft
            } else {
              Icons.RoundedFilled.ChevronRight
            },
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

// ============================================================================
// Horizontal Scroll Section Container
// ============================================================================

@Composable
fun JellyfinHorizontalSection(
  title: String,
  items: List<JellyfinItem>,
  server: JellyfinServer,
  onItemClick: (JellyfinItem) -> Unit,
  onItemLongClick: ((JellyfinItem) -> Unit)? = null,
  modifier: Modifier = Modifier,
  onSeeAll: (() -> Unit)? = null,
  subtitle: String? = null,
  isContinueWatching: Boolean = false,
  showRankBadges: Boolean = false,
  personAvatar: app.gyrolet.mpvrx.domain.jellyfin.JellyfinPerson? = null,
) {
  if (items.isEmpty()) return

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(JellyfinSpacing.HeaderGap),
  ) {
    JellyfinSectionHeader(
      title = title,
      subtitle = subtitle,
      onSeeAll = onSeeAll,
      personAvatar = personAvatar,
      server = server,
    )

    // Rows scroll edge to edge; the content padding lines the first card up with the title.
    val gutter = jellyfinGutter()
    LazyRow(
      modifier = Modifier.tvFocusGroup(),
      horizontalArrangement = Arrangement.spacedBy(JellyfinSpacing.RowItemGap),
      contentPadding = PaddingValues(horizontal = gutter, vertical = 4.dp),
    ) {
      itemsIndexed(
        items = items,
        key = { _, item -> item.id },
        contentType = { _, _ -> if (isContinueWatching) "resume_card" else "poster_card" },
      ) { index, item ->
        if (isContinueWatching) {
          JellyfinResumeCard(
            item = item,
            server = server,
            onClick = { onItemClick(item) },
            onLongClick = onItemLongClick?.let { { it(item) } },
          )
        } else {
          JellyfinPosterCard(
            item = item,
            server = server,
            focusKey = listOf(title, item.id),
            onClick = { onItemClick(item) },
            onLongClick = onItemLongClick?.let { { it(item) } },
            cardWidth = 156.dp,
            rankIndex = if (showRankBadges) index + 1 else null,
          )
        }
      }
    }
  }
}

@Composable
fun JellyfinSpotlightSection(
  title: String,
  items: List<JellyfinItem>,
  server: JellyfinServer,
  onItemClick: (JellyfinItem) -> Unit,
  onItemLongClick: ((JellyfinItem) -> Unit)? = null,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
) {
  if (items.isEmpty()) return

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(JellyfinSpacing.HeaderGap),
  ) {
    JellyfinSectionHeader(
      title = title,
      subtitle = subtitle,
    )

    val gutter = jellyfinGutter()
    LazyRow(
      modifier = Modifier.tvFocusGroup(),
      horizontalArrangement = Arrangement.spacedBy(JellyfinSpacing.RowItemGap),
      contentPadding = PaddingValues(horizontal = gutter, vertical = 4.dp),
    ) {
      items(
        items = items,
        key = { it.id },
        contentType = { "spotlight_card" },
      ) { item ->
        JellyfinResumeCard(
          item = item,
          server = server,
          onClick = { onItemClick(item) },
          onLongClick = onItemLongClick?.let { { it(item) } },
        )
      }
    }
  }
}

@Composable
fun JellyfinPopularStudiosSection(
  studios: List<JellyfinItem>,
  server: JellyfinServer,
  onStudioClick: (JellyfinItem) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (studios.isEmpty()) return

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(JellyfinSpacing.HeaderGap),
  ) {
    JellyfinSectionHeader(
      title = stringResource(R.string.home_popular_studios),
      subtitle = stringResource(R.string.home_popular_studios_subtitle),
    )

    val gutter = jellyfinGutter()
    LazyRow(
      modifier = Modifier.tvFocusGroup(),
      horizontalArrangement = Arrangement.spacedBy(JellyfinSpacing.RowItemGap),
      contentPadding = PaddingValues(horizontal = gutter, vertical = 4.dp),
    ) {
      items(
        items = studios,
        key = { it.id },
        contentType = { "studio_card" },
      ) { studio ->
        JellyfinStudioCard(
          studio = studio,
          server = server,
          onClick = { onStudioClick(studio) },
        )
      }
    }
  }
}

@Composable
fun JellyfinStudioCard(
  studio: JellyfinItem,
  server: JellyfinServer,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(12.dp)
  val isThumb = studio.thumbImageTag != null
  val imageTag = studio.thumbImageTag ?: studio.primaryImageTag
  val imageType = if (isThumb) "Thumb" else "Primary"
  val imageUrl =
    remember(server.serverUrl, studio.id, imageTag, imageType, server.accessToken) {
      JellyfinClient.getImageUrl(
        serverUrl = server.serverUrl,
        itemId = studio.id,
        imageTag = imageTag,
        imageType = imageType,
        maxWidth = 480,
        token = server.accessToken,
      )
    }

  Column(
    modifier =
      modifier
        .width(230.dp)
        .tvFocusMemory(listOf("JellyfinStudioCard", server.id, studio.id))
        .tvFocusHighlight(shape, focusedScale = 1.03f)
        .mediaCardClickable(onClick = onClick),
  ) {
    Surface(
      shape = shape,
      color = MaterialTheme.colorScheme.surfaceVariant,
      tonalElevation = 4.dp,
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9f),
    ) {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        if (!imageTag.isNullOrBlank()) {
          RemoteImage(
            url = imageUrl,
            contentDescription = studio.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            maxDimensionPx = 640,
          )
        } else {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(12.dp),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Movie,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
              text = studio.name,
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurface,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
fun JellyfinRowSkeleton(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  isSpotlight: Boolean = false,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "jellyfin_shimmer")
  val shimmerTranslate =
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1000f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "jellyfin_shimmer",
    )

  val baseColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
  val shimmerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
  // Read the sweep while drawing so the placeholders redraw each frame without recomposing the row.
  val shimmerFill =
    Modifier.drawBehind {
      drawRect(
        Brush.linearGradient(
          colors = listOf(baseColor, shimmerColor, baseColor),
          start = Offset(shimmerTranslate.value - 300f, 0f),
          end = Offset(shimmerTranslate.value, 0f),
        ),
      )
    }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(JellyfinSpacing.HeaderGap),
  ) {
    JellyfinSectionHeader(
      title = title,
      subtitle = subtitle,
    )

    val gutter = jellyfinGutter()
    val cardWidth = if (isSpotlight) 260.dp else 156.dp
    val aspectRatio = if (isSpotlight) 16f / 9f else 2f / 3f

    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState(), enabled = false)
          .padding(horizontal = gutter),
      horizontalArrangement = Arrangement.spacedBy(JellyfinSpacing.RowItemGap),
    ) {
      repeat(5) {
        Column(modifier = Modifier.width(cardWidth)) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(RoundedCornerShape(8.dp))
                .then(shimmerFill),
          )
          Spacer(Modifier.height(8.dp))
          Box(
            modifier =
              Modifier
                .fillMaxWidth(0.7f)
                .height(14.dp)
                .clip(RoundedCornerShape(4.dp))
                .then(shimmerFill),
          )
          Spacer(Modifier.height(4.dp))
          Box(
            modifier =
              Modifier
                .fillMaxWidth(0.4f)
                .height(12.dp)
                .clip(RoundedCornerShape(4.dp))
                .then(shimmerFill),
          )
        }
      }
    }
  }
}

// ============================================================================
// Continue Watching Card (16:9 Cinematic Backdrop)
// ============================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JellyfinResumeCard(
  item: JellyfinItem,
  server: JellyfinServer,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  isSelected: Boolean = false,
  isInSelectionMode: Boolean = false,
) {
  val imageUrl =
    remember(server.serverUrl, item.id, item.backdropImageTag, item.primaryImageTag, server.accessToken) {
      if (!item.backdropImageTag.isNullOrBlank()) {
        JellyfinClient.getBackdropUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = item.backdropImageTag,
          maxWidth = 540,
          token = server.accessToken,
        )
      } else {
        JellyfinClient.getImageUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = item.primaryImageTag,
          maxWidth = 400,
          token = server.accessToken,
        )
      }
    }

  // Artwork sits flush at the row edge now that cards have no tonal background.
  val artworkShape = RoundedCornerShape(12.dp)
  val posterBorderModifier =
    if (isSelected) {
      Modifier.clip(artworkShape).border(2.dp, MaterialTheme.colorScheme.primary, artworkShape)
    } else {
      Modifier.clip(artworkShape)
    }

  Column(
    modifier = modifier.width(280.dp),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9f)
          .tvFocusMemory(listOf("JellyfinResumeCard", server.id, item.id))
          .tvFocusHighlight(artworkShape, focusedScale = 1.03f)
          .then(posterBorderModifier)
          .background(MaterialTheme.colorScheme.surfaceContainerHighest)
          .tvContextMenu(onLongClick)
          .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
          ),
    ) {
      RemoteImage(
        url = imageUrl,
        contentDescription = item.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        maxDimensionPx = 640,
      )

      // Gradient at bottom of thumbnail for progress legibility
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                0.5f to Color.Transparent,
                1.0f to Color.Black.copy(alpha = 0.7f),
              ),
            ),
      )

      // Play Button Overlay
      if (!isInSelectionMode && !isSelected) {
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.55f),
          modifier =
            Modifier
              .size(40.dp)
              .align(Alignment.Center),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.RoundedFilled.PlayArrow,
              contentDescription = stringResource(R.string.ui_play),
              tint = Color.White,
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }

      // Selection Checkmark
      if (isSelected) {
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
          contentAlignment = Alignment.Center,
        ) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(34.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.RoundedFilled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }

      // Remaining runtime chip
      val remaining = item.formattedRemainingDuration
      if (remaining.isNotBlank()) {
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.75f),
          modifier =
            Modifier
              .padding(8.dp)
              .align(Alignment.BottomEnd),
        ) {
          Text(
            text = remaining,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }

      // Progress bar at bottom
      if (item.progressPercent > 0.01f) {
        WatchProgressOverlayBar(
          progress = item.progressPercent,
          modifier =
            Modifier
              .fillMaxWidth()
              .align(Alignment.BottomCenter),
        )
      }
    }

    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(top = 8.dp),
      horizontalAlignment = Alignment.Start,
    ) {
      val title = item.seriesName ?: item.name
      val subtitle =
        if (item.seriesName != null && item.indexNumber != null) {
          AnnotatedString("S${item.parentIndexNumber ?: 1}:E${item.indexNumber} • ${item.name}")
        } else {
          val before =
            buildList {
              item.productionYear?.let { add(it.toString()) }
              val dur = item.formattedDuration
              if (dur.isNotBlank()) {
                add(dur)
              } else if (item.productionYear == null) {
                add(item.type)
              }
            }
          buildStarSubtitle(before, item.communityRating, item.criticRating)
        }

      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Start,
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Start,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

// ============================================================================
// Modern Poster Card (2:3 Aspect Ratio)
// ============================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JellyfinPosterCard(
  item: JellyfinItem,
  server: JellyfinServer,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  cardWidth: androidx.compose.ui.unit.Dp? = null,
  onLongClick: (() -> Unit)? = null,
  isSelected: Boolean = false,
  isDownloaded: Boolean = false,
  selectionNeighbors: MediaSelectionNeighbors = MediaSelectionNeighbors(),
  focusKey: Any = item.id,
  rankIndex: Int? = null,
) {
  val posterImageTag =
    if (item.type == "Episode" && !item.seriesPrimaryImageTag.isNullOrBlank()) {
      item.seriesPrimaryImageTag
    } else {
      item.primaryImageTag
    }
  val posterItemId =
    if (item.type == "Episode" &&
      !item.seriesId.isNullOrBlank() &&
      !item.seriesPrimaryImageTag.isNullOrBlank()
    ) {
      item.seriesId
    } else {
      item.id
    }
  val imageUrl =
    remember(server.serverUrl, posterItemId, posterImageTag, server.accessToken) {
      JellyfinClient.getImageUrl(
        serverUrl = server.serverUrl,
        itemId = posterItemId,
        imageTag = posterImageTag,
        maxWidth = 400,
        token = server.accessToken,
      )
    }

  val cardModifier =
    if (cardWidth != null) {
      modifier.width(cardWidth)
    } else {
      modifier.fillMaxWidth()
    }

  // Flush poster with no tonal card behind it; only the artwork carries rounded corners —
  // the title and ratings below stay unclipped so nothing cuts into their text.
  val posterShape = RoundedCornerShape(8.dp)
  val selectionBorderModifier =
    if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, posterShape) else Modifier

  Column(
    modifier =
      cardModifier
        .tvFocusMemory(listOf("JellyfinPosterCard", server.id, focusKey))
        .tvFocusHighlight(posterShape, focusedScale = 1.03f)
        .semantics { selected = isSelected }
        .tvContextMenu(onLongClick)
        .mediaCardClickable(onClick = onClick, onLongClick = onLongClick),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(2f / 3f)
          .clip(posterShape)
          .background(MaterialTheme.colorScheme.surfaceContainerHighest)
          .then(selectionBorderModifier),
    ) {
      if (!posterImageTag.isNullOrBlank()) {
        RemoteImage(
          url = imageUrl,
          contentDescription = item.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
          maxDimensionPx = 480,
        )
      } else {
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          val placeholderIcon =
            when {
              item.isAudio -> Icons.RoundedFilled.Audiotrack
              item.isFolder -> Icons.RoundedFilled.Folder
              item.isSeries || (item.type == "Episode" && !item.seriesName.isNullOrBlank()) -> Icons.RoundedFilled.Tv
              else -> Icons.RoundedFilled.Movie
            }
          Icon(
            imageVector = placeholderIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp),
          )
        }
      }

      // Top badge: Quality on left
      item.qualityBadge?.let { qBadge ->
        Surface(
          shape = RoundedCornerShape(4.dp),
          color = Color.Black.copy(alpha = 0.7f),
          modifier =
            Modifier
              .align(Alignment.TopStart)
              .padding(6.dp),
        ) {
          Text(
            text = qBadge,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            // Always-dark accent: colorScheme.primary is too dark for the black scrim in light mode.
            color = (LocalDarkAppColorScheme.current ?: MaterialTheme.colorScheme).primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
          )
        }
      }

      if (isDownloaded) {
        DownloadedBadge(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
      }

      // Progress bar if partially watched
      if (item.progressPercent > 0.02f && !item.isPlayed) {
        WatchProgressOverlayBar(
          progress = item.progressPercent,
          modifier =
            Modifier
              .fillMaxWidth()
              .align(Alignment.BottomCenter),
        )
      }

      if (rankIndex != null) {
        Surface(
          shape = RoundedCornerShape(topEnd = 8.dp),
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
          modifier = Modifier.align(Alignment.BottomStart),
        ) {
          Text(
            text = "#$rankIndex",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }

      // Selection / Played Check badge
      if (isSelected) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary,
          modifier =
            Modifier
              .padding(6.dp)
              .size(24.dp)
              .align(Alignment.BottomEnd),
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(3.dp),
          )
        }
      } else if (item.isPlayed) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
          modifier =
            Modifier
              .padding(6.dp)
              .size(20.dp)
              .align(Alignment.BottomEnd),
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Check,
            contentDescription = stringResource(R.string.jellyfin_watched),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(3.dp),
          )
        }
      }
    }

    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(top = 8.dp),
      horizontalAlignment = Alignment.Start,
    ) {
      val title = if (item.type == "Episode" && !item.seriesName.isNullOrBlank()) item.seriesName else item.name
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        minLines = 2,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Start,
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
      )
      val subtitle =
        run {
          val before =
            buildList {
              item.productionYear?.let { add(it.toString()) }
              if (item.isSeries && item.childCount != null && item.childCount > 0) {
                add(if (item.childCount == 1) "1 Season" else "${item.childCount} Seasons")
              } else if (item.type == "Episode") {
                if (item.parentIndexNumber != null && item.indexNumber != null) {
                  add("S${item.parentIndexNumber}:E${item.indexNumber}")
                } else {
                  add("Episode")
                }
              } else if (item.productionYear == null) {
                add(item.type)
              }
            }
          buildStarSubtitle(before, item.communityRating, item.criticRating)
        }
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Start,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

// ============================================================================
// Music Card (1:1 Aspect Ratio Square Artwork)
// ============================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JellyfinMusicCard(
  item: JellyfinItem,
  server: JellyfinServer,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  cardWidth: androidx.compose.ui.unit.Dp = 140.dp,
  onLongClick: (() -> Unit)? = null,
  isSelected: Boolean = false,
) {
  val imageUrl =
    remember(server.serverUrl, item.id, item.primaryImageTag, server.accessToken) {
      JellyfinClient.getImageUrl(
        serverUrl = server.serverUrl,
        itemId = item.id,
        imageTag = item.primaryImageTag,
        maxWidth = 400,
        token = server.accessToken,
      )
    }

  val isArtist = item.type == "MusicArtist" || item.type == "Artist" || item.type == "AlbumArtist"
  val artworkShape = if (isArtist) CircleShape else MaterialTheme.shapes.large
  val posterBorderModifier =
    if (isSelected) {
      Modifier.clip(artworkShape).border(2.dp, MaterialTheme.colorScheme.primary, artworkShape)
    } else {
      Modifier.clip(artworkShape)
    }

  Column(
    modifier = modifier.width(cardWidth),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(1f)
          .tvFocusMemory(listOf("JellyfinMusicCard", server.id, item.id))
          .tvFocusHighlight(artworkShape, focusedScale = 1.03f)
          .then(posterBorderModifier)
          .background(MaterialTheme.colorScheme.surfaceContainerHighest)
          .tvContextMenu(onLongClick)
          .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
          ),
    ) {
      if (!item.primaryImageTag.isNullOrBlank()) {
        RemoteImage(
          url = imageUrl,
          contentDescription = item.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
          maxDimensionPx = 480,
        )
      } else {
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Audiotrack,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp),
          )
        }
      }

      if (isSelected) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary,
          modifier =
            Modifier
              .padding(6.dp)
              .size(24.dp)
              .align(Alignment.BottomEnd),
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(3.dp),
          )
        }
      }
    }

    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(top = 8.dp),
      horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
    ) {
      Text(
        text = item.name,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
      )
      if (!isArtist) {
        val subtitle = item.seriesName ?: item.productionYear?.toString() ?: stringResource(R.string.ui_music)
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Start,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
}

// ============================================================================
// Library Filter Chips Row
// ============================================================================

@Composable
fun JellyfinGenreChipRow(
  genres: List<String>,
  selectedGenre: String?,
  onSelectGenre: (String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (genres.isEmpty()) return

  // Scrolls edge to edge; the inner padding starts the first chip on the screen gutter.
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = jellyfinGutter(), vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FilterChip(
      selected = selectedGenre == null,
      onClick = { onSelectGenre(null) },
      label = {
        Text(
          stringResource(R.string.jellyfin_filter_all),
          fontWeight =
            if (selectedGenre ==
              null
            ) {
              FontWeight.Bold
            } else {
              FontWeight.Normal
            },
        )
      },
      modifier = Modifier.tvFocusHighlight(CircleShape),
      shape = CircleShape,
      colors =
        FilterChipDefaults.filterChipColors(
          selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
          selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    )

    genres.forEach { genre ->
      val isSelected = selectedGenre == genre
      FilterChip(
        selected = isSelected,
        onClick = { onSelectGenre(if (isSelected) null else genre) },
        label = { Text(genre, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
        modifier = Modifier.tvFocusHighlight(CircleShape),
        shape = CircleShape,
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
          ),
      )
    }
  }
}

// ============================================================================
// Library Card (Directory Card)
// ============================================================================

/** Artwork URL and type icon shared by both library presentations. */
@Composable
private fun rememberLibraryArtwork(
  item: JellyfinItem,
  server: JellyfinServer,
): Pair<String?, app.gyrolet.mpvrx.ui.icons.AppIcon> {
  val imageUrl =
    remember(server.serverUrl, item.id, item.primaryImageTag, item.backdropImageTag, server.accessToken) {
      if (!item.primaryImageTag.isNullOrBlank()) {
        JellyfinClient.getImageUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = item.primaryImageTag,
          maxWidth = 800,
          token = server.accessToken,
        )
      } else if (!item.backdropImageTag.isNullOrBlank()) {
        JellyfinClient.getBackdropUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = item.backdropImageTag,
          maxWidth = 1000,
          token = server.accessToken,
        )
      } else {
        JellyfinClient.getImageUrl(
          serverUrl = server.serverUrl,
          itemId = item.id,
          imageTag = null,
          maxWidth = 800,
          token = server.accessToken,
        )
      }
    }

  val colType = item.collectionType?.lowercase() ?: item.type.lowercase()
  val itemName = item.name.lowercase()
  val icon =
    when {
      itemName.contains("anime") || colType.contains("anime") -> Icons.RoundedFilled.Movie
      colType == "movies" || item.type.lowercase() == "movie" -> Icons.RoundedFilled.Movie
      colType == "tvshows" || item.type.lowercase() == "series" -> Icons.RoundedFilled.Tv
      colType == "music" || item.type.lowercase() == "audio" -> Icons.RoundedFilled.Audiotrack
      else -> Icons.RoundedFilled.Folder
    }
  return imageUrl.takeIf { !item.primaryImageTag.isNullOrBlank() || !item.backdropImageTag.isNullOrBlank() } to icon
}

@Composable
private fun LibraryArtwork(
  item: JellyfinItem,
  url: String?,
  icon: app.gyrolet.mpvrx.ui.icons.AppIcon,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
    if (url != null) {
      RemoteImage(
        url = url,
        contentDescription = item.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(40.dp).align(Alignment.Center),
      )
    }
  }
}

@Composable
fun JellyfinLibraryCard(
  item: JellyfinItem,
  server: JellyfinServer,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  cardWidth: androidx.compose.ui.unit.Dp = 248.dp,
) {
  val (url, icon) = rememberLibraryArtwork(item, server)
  val cardShape = MaterialTheme.shapes.extraLarge

  Column(
    modifier =
      modifier
        .width(cardWidth)
        .tvFocusMemory(listOf("JellyfinLibraryCard", server.id, item.id))
        .tvFocusHighlight(cardShape, focusedScale = 1.02f)
        .clickable(onClick = onClick),
  ) {
    Box {
      LibraryArtwork(
        item = item,
        url = url,
        icon = icon,
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(cardShape),
      )
      LibraryTypeBadge(icon, Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
    Text(
      text = item.name,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
    )
  }
}

@Composable
private fun LibraryTypeBadge(
  icon: app.gyrolet.mpvrx.ui.icons.AppIcon,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = CircleShape,
    color = Color.Black.copy(alpha = 0.65f),
    modifier = modifier,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = Color.White,
      modifier = Modifier.padding(6.dp).size(16.dp),
    )
  }
}

/**
 * The server's libraries. Three or more become a Material 3 multi-browse carousel of artwork tiles
 * that grow and shrink as they scroll; fewer stay as fixed cards, since a carousel would only squeeze them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JellyfinLibrariesCarousel(
  libraries: List<JellyfinItem>,
  server: JellyfinServer,
  onOpen: (JellyfinItem) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (libraries.isEmpty()) return
  val gutter = jellyfinGutter()
  // Fixed-width cards keep the full focus outline visible when navigating by D-pad.
  if (libraries.size < 3 || DeviceFormFactor.isTelevision(LocalContext.current)) {
    LazyRow(
      modifier = modifier.fillMaxWidth().tvFocusGroup(),
      horizontalArrangement = Arrangement.spacedBy(JellyfinSpacing.RowItemGap),
      contentPadding = PaddingValues(horizontal = gutter, vertical = 4.dp),
    ) {
      items(libraries, key = { it.id }) { library ->
        JellyfinLibraryCard(item = library, server = server, onClick = { onOpen(library) })
      }
    }
    return
  }

  val state = key(server.id) { rememberCarouselState { libraries.size } }
  HorizontalMultiBrowseCarousel(
    state = state,
    preferredItemWidth = 248.dp,
    modifier = modifier.fillMaxWidth().height(160.dp),
    itemSpacing = JellyfinSpacing.CarouselItemGap,
    contentPadding = PaddingValues(horizontal = gutter),
  ) { index ->
    val library = libraries.getOrNull(index) ?: return@HorizontalMultiBrowseCarousel
    val (url, icon) = rememberLibraryArtwork(library, server)
    val drawInfo = carouselItemDrawInfo
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .maskClip(MaterialTheme.shapes.extraLarge)
          .clickable { onOpen(library) },
    ) {
      LibraryArtwork(item = library, url = url, icon = icon, modifier = Modifier.fillMaxSize())
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))),
      )
      // The label only shows once the tile is wide enough to read it.
      Row(
        modifier =
          Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(16.dp)
            .graphicsLayer {
              val range = drawInfo.maxSize - drawInfo.minSize
              val reveal = if (range > 0f) ((drawInfo.size - drawInfo.minSize) / range).coerceIn(0f, 1f) else 1f
              alpha = ((reveal - 0.5f) / 0.5f).coerceIn(0f, 1f)
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = library.name,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

// ============================================================================
// Episode Card (For Series Episodes View)
// ============================================================================

private val EpisodeConnectedShapeTokens =
  ConnectedShapeTokens(
    outerCorner = 22.dp,
    innerCorner = 6.dp,
    spacing = 4.dp,
  )

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JellyfinEpisodeCard(
  item: JellyfinItem,
  server: JellyfinServer,
  onPlay: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  isSelected: Boolean = false,
  index: Int? = null,
  itemCount: Int? = null,
  showSeriesContext: Boolean = false,
  downloadState: EpisodeDownloadState? = null,
  downloadProgress: Float? = null,
  onDownload: (() -> Unit)? = null,
  onCancelDownload: (() -> Unit)? = null,
  onTogglePlayed: (() -> Unit)? = null,
) {
  val hasOwnImage = !item.primaryImageTag.isNullOrBlank()
  val fallbackSeriesImage =
    !hasOwnImage && !item.seriesId.isNullOrBlank() && !item.seriesPrimaryImageTag.isNullOrBlank()
  val imageItemId = if (fallbackSeriesImage) item.seriesId else item.id
  val imageTag = if (fallbackSeriesImage) item.seriesPrimaryImageTag else item.primaryImageTag

  val imageUrl =
    remember(server.serverUrl, imageItemId, imageTag, server.accessToken) {
      JellyfinClient.getImageUrl(
        serverUrl = server.serverUrl,
        itemId = imageItemId,
        imageTag = imageTag,
        maxWidth = 480,
        token = server.accessToken,
      )
    }

  val isInProgress = item.progressPercent > 0.02f && !item.isPlayed
  val cardShape =
    if (index != null && itemCount != null && itemCount > 0 && index in 0 until itemCount) {
      rememberConnectedShape(
        index = index,
        itemCount = itemCount,
        layout = ConnectedLayout.Vertical,
        tokens = EpisodeConnectedShapeTokens,
        selected = isSelected,
      )
    } else {
      MaterialTheme.shapes.largeIncreased
    }

  val backgroundColor =
    when {
      isSelected -> MaterialTheme.colorScheme.secondaryContainer
      isInProgress -> MaterialTheme.colorScheme.surfaceContainer
      else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

  val borderColor =
    when {
      isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
      isInProgress -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
      else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
    }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .tvFocusMemory(listOf("JellyfinEpisodeCard", server.id, item.id))
        .tvFocusHighlight(cardShape, focusedScale = 1.015f)
        .clip(cardShape)
        .tvContextMenu(onLongClick)
        .combinedClickable(
          onClick = onPlay,
          onLongClick = onLongClick,
        ),
    shape = cardShape,
    color = backgroundColor,
    border = BorderStroke(1.dp, borderColor),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier
            .width(112.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
      ) {
        if (!imageTag.isNullOrBlank()) {
          RemoteImage(
            url = imageUrl,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Tv,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
              modifier = Modifier.size(24.dp),
            )
          }
        }

        // Subtle bottom gradient scrim so corner badges and progress bar stay legible
        Box(
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .fillMaxWidth()
              .height(28.dp)
              .background(
                Brush.verticalGradient(
                  0f to Color.Transparent,
                  1f to Color.Black.copy(alpha = 0.62f),
                ),
              ),
        )

        // Episode code badge on top-start
        val episodeBadge =
          remember(item.parentIndexNumber, item.indexNumber, showSeriesContext) {
            when {
              showSeriesContext && item.indexNumber != null ->
                "S${item.parentIndexNumber ?: 1}:E${item.indexNumber}"
              item.indexNumber != null -> "E${item.indexNumber}"
              else -> null
            }
          }
        if (episodeBadge != null) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = Color.Black.copy(alpha = 0.72f),
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(5.dp),
          ) {
            Text(
              text = episodeBadge,
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            )
          }
        }

        // Play indicator badge on bottom-start
        Surface(
          shape = CircleShape,
          color =
            if (isInProgress) {
              MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
            } else {
              Color.Black.copy(alpha = 0.62f)
            },
          contentColor = if (isInProgress) MaterialTheme.colorScheme.onPrimary else Color.White,
          modifier =
            Modifier
              .align(Alignment.BottomStart)
              .padding(start = 5.dp, bottom = if (isInProgress) 7.dp else 5.dp)
              .size(22.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.RoundedFilled.PlayArrow,
              contentDescription = stringResource(R.string.ui_play),
              modifier = Modifier.size(14.dp),
            )
          }
        }

        // Progress bar
        if (isInProgress) {
          WatchProgressOverlayBar(
            progress = item.progressPercent,
            modifier =
              Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
          )
        }

        if (isSelected) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier =
              Modifier
                .padding(5.dp)
                .size(20.dp)
                .align(Alignment.TopEnd),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Check,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.padding(3.dp),
            )
          }
        } else if (item.isPlayed) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
            modifier =
              Modifier
                .padding(5.dp)
                .size(18.dp)
                .align(Alignment.TopEnd),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Check,
              contentDescription = stringResource(R.string.jellyfin_watched),
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.padding(2.dp),
            )
          }
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        val headline =
          if (showSeriesContext && !item.seriesName.isNullOrBlank()) {
            "${item.seriesName} · ${item.name}"
          } else {
            item.name
          }
        Text(
          text = headline,
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.SemiBold,
          color =
            if (isInProgress) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurface
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        val metaText =
          remember(
            isInProgress,
            item.formattedRemainingDuration,
            item.formattedDuration,
            item.communityRating,
            item.criticRating,
            item.videoResolution,
            item.isPlayed,
          ) {
            val timePart =
              if (isInProgress) {
                item.formattedRemainingDuration.ifBlank { item.formattedDuration }
              } else {
                item.formattedDuration
              }
            val before =
              buildList {
                if (timePart.isNotBlank()) add(timePart)
              }
            val after =
              buildList {
                item.videoResolution?.takeIf { it.isNotBlank() }?.let(::add)
                if (item.isPlayed) add("Watched")
              }
            buildStarSubtitle(before, item.communityRating, item.criticRating, after)
          }
        if (metaText.isNotBlank()) {
          Text(
            text = metaText,
            style = MaterialTheme.typography.labelSmall,
            color =
              if (isInProgress) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            fontWeight = if (isInProgress) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (!item.overview.isNullOrBlank()) {
          Text(
            text = item.overview,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (onTogglePlayed != null || downloadState != null) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          if (onTogglePlayed != null) {
            IconButton(
              onClick = onTogglePlayed,
              modifier =
                Modifier
                  .size(36.dp)
                  .tvFocusHighlight(CircleShape, clipToShape = false),
            ) {
              Icon(
                imageVector = if (item.isPlayed) Icons.RoundedFilled.Check else Icons.RoundedFilled.Visibility,
                contentDescription =
                  stringResource(
                    if (item.isPlayed) R.string.video_action_mark_unwatched else R.string.video_action_mark_watched,
                  ),
                tint =
                  if (item.isPlayed) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                modifier = Modifier.size(20.dp),
              )
            }
          }

          when (downloadState) {
            EpisodeDownloadState.NOT_DOWNLOADED ->
              IconButton(
                onClick = { onDownload?.invoke() },
                modifier =
                  Modifier
                    .size(36.dp)
                    .tvFocusHighlight(CircleShape, clipToShape = false),
              ) {
                Icon(
                  imageVector = Icons.RoundedFilled.Download,
                  contentDescription = stringResource(R.string.downloads_download),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
              }
            EpisodeDownloadState.ACTIVE ->
              IconButton(
                onClick = { onCancelDownload?.invoke() },
                modifier =
                  Modifier
                    .size(36.dp)
                    .tvFocusHighlight(CircleShape, clipToShape = false),
              ) {
                HotstarDownloadProgressCircle(
                  progress = downloadProgress ?: 0f,
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.5.dp,
                )
              }
            EpisodeDownloadState.DOWNLOADED ->
              IconButton(
                onClick = {},
                modifier =
                  Modifier
                    .size(36.dp)
                    .focusableWhen(!DeviceFormFactor.isTelevision(LocalContext.current))
                    .tvFocusHighlight(CircleShape, clipToShape = false),
              ) {
                Icon(
                  imageVector = Icons.RoundedFilled.CheckCircle,
                  contentDescription = stringResource(R.string.downloads_downloaded),
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
              }
            null -> {}
          }
        }
      }
    }
  }
}

/**
 * Hotstar-style clockwise circular download progress indicator.
 * Displays a subtle background track ring, a clockwise sweeping progress arc starting at 12 o'clock (-90°),
 * and a rounded stop square in the center.
 */
@Composable
fun HotstarDownloadProgressCircle(
  progress: Float,
  modifier: Modifier = Modifier,
  strokeWidth: Dp = 2.5.dp,
  trackColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
  progressColor: Color = MaterialTheme.colorScheme.primary,
  showStopSquare: Boolean = true,
) {
  val animatedProgress by animateFloatAsState(
    targetValue = progress.coerceIn(0f, 1f),
    animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
    label = "download_progress",
  )

  // The spin only drives the indeterminate (progress <= 0) arc; don't keep a perpetual frame
  // clock alive for every card that already has a determinate progress value.
  val indeterminateRotation: androidx.compose.runtime.State<Float> =
    if (progress <= 0f) {
      rememberInfiniteTransition(label = "indeterminate_spin")
        .animateFloat(
          initialValue = 0f,
          targetValue = 360f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(1200, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "spin_angle",
        )
    } else {
      remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }

  Box(
    modifier = modifier,
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val diameter = size.minDimension
      val strokePx = strokeWidth.toPx()
      val arcSize = Size(diameter - strokePx, diameter - strokePx)
      val topLeft = Offset(strokePx / 2f, strokePx / 2f)

      // 1. Subtle background track
      drawArc(
        color = trackColor,
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
      )

      // 2. Clockwise progress fill starting at 12 o'clock (-90 degrees)
      if (progress > 0f) {
        val sweepAngle = (animatedProgress * 360f).coerceIn(4f, 360f)
        drawArc(
          color = progressColor,
          startAngle = -90f,
          sweepAngle = sweepAngle,
          useCenter = false,
          topLeft = topLeft,
          size = arcSize,
          style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
      } else {
        // Queued / initial state: smoothly spinning arc
        drawArc(
          color = progressColor,
          startAngle = -90f + indeterminateRotation.value,
          sweepAngle = 70f,
          useCenter = false,
          topLeft = topLeft,
          size = arcSize,
          style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
      }
    }

    if (showStopSquare) {
      val centerSquareSize = (strokeWidth * 2.4f).coerceAtLeast(6.dp).coerceAtMost(8.dp)
      Box(
        modifier =
          Modifier
            .size(centerSquareSize)
            .background(progressColor, shape = RoundedCornerShape(1.5.dp)),
      )
    }
  }
}

/** Download indicator shown at the trailing edge of an episode row. */
enum class EpisodeDownloadState {
  NOT_DOWNLOADED,
  ACTIVE,
  DOWNLOADED,
}

/** Small overlay badge marking items with a completed local download. */
@Composable
private fun DownloadedBadge(modifier: Modifier = Modifier) {
  Surface(
    shape = CircleShape,
    color = Color.Black.copy(alpha = 0.7f),
    modifier = modifier.size(20.dp),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = Icons.RoundedFilled.Download,
        contentDescription = null,
        // Always-dark accent keeps the badge readable on the black scrim in light mode.
        tint = (LocalDarkAppColorScheme.current ?: MaterialTheme.colorScheme).primary,
        modifier = Modifier.size(13.dp),
      )
    }
  }
}

// ============================================================================
// List Item Card (List Mode in Browsing)
// ============================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JellyfinListItemCard(
  item: JellyfinItem,
  server: JellyfinServer,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  isSelected: Boolean = false,
  isDownloaded: Boolean = false,
) {
  val imageUrl =
    remember(server.serverUrl, item.id, item.primaryImageTag, server.accessToken) {
      JellyfinClient.getImageUrl(
        serverUrl = server.serverUrl,
        itemId = item.id,
        imageTag = item.primaryImageTag,
        maxWidth = 300,
        token = server.accessToken,
      )
    }

  val backgroundColor =
    if (isSelected) {
      MaterialTheme.colorScheme.secondaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    }
  // Same tonal card as episode rows; the poster's corners stay concentric with the card's.
  val cardShape = RoundedCornerShape(24.dp)
  val listPadding = 10.dp

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .tvFocusMemory(listOf("JellyfinListItemCard", server.id, item.id))
        .tvFocusHighlight(cardShape, focusedScale = 1.02f)
        .clip(cardShape)
        .semantics { selected = isSelected }
        .tvContextMenu(onLongClick)
        .combinedClickable(
          onClick = onClick,
          onLongClick = onLongClick,
        ),
    shape = cardShape,
    color = backgroundColor,
  ) {
    Row(
      modifier = Modifier.padding(listPadding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(width = 84.dp, height = 120.dp)
            .clip(RoundedCornerShape(JellyfinSpacing.inner(24.dp, listPadding)))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
      ) {
        if (!item.primaryImageTag.isNullOrBlank()) {
          RemoteImage(
            url = imageUrl,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            val placeholderIcon =
              when {
                item.isAudio -> Icons.RoundedFilled.Audiotrack
                item.isFolder -> Icons.RoundedFilled.Folder
                item.isSeries -> Icons.RoundedFilled.Tv
                else -> Icons.RoundedFilled.Movie
              }
            Icon(
              imageVector = placeholderIcon,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(34.dp),
            )
          }
        }

        if (item.progressPercent > 0.02f && !item.isPlayed) {
          WatchProgressOverlayBar(
            progress = item.progressPercent,
            modifier =
              Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
          )
        }

        if (isDownloaded) {
          DownloadedBadge(modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }

        if (isSelected) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier =
              Modifier
                .padding(6.dp)
                .size(22.dp)
                .align(Alignment.TopEnd),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Check,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.padding(3.dp),
            )
          }
        } else if (item.isPlayed) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            modifier =
              Modifier
                .padding(6.dp)
                .size(18.dp)
                .align(Alignment.TopEnd),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Check,
              contentDescription = stringResource(R.string.jellyfin_watched),
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.padding(2.dp),
            )
          }
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Text(
          text = item.name,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val details =
          run {
            val before =
              buildList {
                item.productionYear?.let { add(it.toString()) }
                if (item.isSeries && item.childCount != null) {
                  add("${item.childCount} Seasons")
                } else if (item.productionYear == null) {
                  add(item.type)
                }
              }
            val after =
              buildList {
                item.qualityBadge?.let { add(it) }
              }
            buildStarSubtitle(before, item.communityRating, item.criticRating, after)
          }

        Text(
          text = details,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        if (!item.overview.isNullOrBlank()) {
          Text(
            text = item.overview,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Icon(
        imageVector = Icons.RoundedFilled.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp),
      )
    }
  }
}
