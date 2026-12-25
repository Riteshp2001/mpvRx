/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.palette.graphics.Palette
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.data.artwork.MotionArtworkQuery
import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.domain.thumbnail.EmbeddedArtworkResolver
import app.gyrolet.mpvrx.domain.thumbnail.calculateThumbnailSampleSize
import app.gyrolet.mpvrx.domain.thumbnail.getArtwork
import app.gyrolet.mpvrx.domain.thumbnail.isLocalArtworkSource
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.AudioVisualizerStyle
import app.gyrolet.mpvrx.preferences.BrowserPreferences
import app.gyrolet.mpvrx.preferences.GesturePreferences
import app.gyrolet.mpvrx.preferences.LyricsTranslationDisplayMode
import app.gyrolet.mpvrx.preferences.PlayerButton
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.ui.browser.dialogs.AddToPlaylistDialog
import app.gyrolet.mpvrx.ui.browser.dialogs.toPlaylistCandidates
import app.gyrolet.mpvrx.ui.icons.AnimatedIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.LiquidIconButton
import app.gyrolet.mpvrx.ui.liquidglass.LocalKyantPlayerBackdrop
import app.gyrolet.mpvrx.ui.liquidglass.connectedGlassRim
import app.gyrolet.mpvrx.ui.liquidglass.drawShapeTint
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassEffects
import app.gyrolet.mpvrx.ui.liquidglass.outsideShadow
import app.gyrolet.mpvrx.ui.liquidglass.rememberLiquidGlassSettings
import app.gyrolet.mpvrx.ui.player.AudioQuality
import app.gyrolet.mpvrx.ui.player.BEST_PART_MIN_DURATION_MS
import app.gyrolet.mpvrx.ui.player.EmbeddedMotionArtwork
import app.gyrolet.mpvrx.ui.player.InAppMusicSheetState
import app.gyrolet.mpvrx.ui.player.MotionArtworkImage
import app.gyrolet.mpvrx.ui.player.Panels
import app.gyrolet.mpvrx.ui.player.PlaybackFavorites
import app.gyrolet.mpvrx.ui.player.PlaybackPhase
import app.gyrolet.mpvrx.ui.player.PlaybackQueueReducer
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.PlayerSheetDestination
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.RepeatMode
import app.gyrolet.mpvrx.ui.player.Sheets
import app.gyrolet.mpvrx.ui.player.controls.components.AbLoopIcon
import app.gyrolet.mpvrx.ui.player.controls.components.BestPartArtworkBadge
import app.gyrolet.mpvrx.ui.player.controls.components.FormatBadge
import app.gyrolet.mpvrx.ui.player.controls.components.MiniAudioVisualizer
import app.gyrolet.mpvrx.ui.player.controls.components.SeekbarWithTimers
import app.gyrolet.mpvrx.ui.player.controls.components.SweepingLyricText
import app.gyrolet.mpvrx.ui.player.controls.components.hasRtlDirection
import app.gyrolet.mpvrx.ui.player.controls.components.lyricCharacterPosition
import app.gyrolet.mpvrx.ui.player.controls.components.lyricSweepX
import app.gyrolet.mpvrx.ui.player.controls.components.lyricWordEndTime
import app.gyrolet.mpvrx.ui.player.controls.components.lyricWordSpans
import app.gyrolet.mpvrx.ui.player.controls.components.rememberSmoothedPositionMs
import app.gyrolet.mpvrx.ui.player.controls.components.rememberTvInitialFocusRequester
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.AudioOutputGlyph
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.PlaylistItem
import app.gyrolet.mpvrx.ui.player.controls.components.stableNumericWidth
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.player.controls.components.tvInitialFocus
import app.gyrolet.mpvrx.ui.player.controls.components.withTabularDigits
import app.gyrolet.mpvrx.ui.player.inAppMusicSheetDrag
import app.gyrolet.mpvrx.ui.player.playerSheetAnchor
import app.gyrolet.mpvrx.ui.player.rememberMotionArtworkDrawable
import app.gyrolet.mpvrx.ui.player.resolveAudioFormatInfo
import app.gyrolet.mpvrx.ui.player.resolveUri
import app.gyrolet.mpvrx.ui.player.swipeDownToMiniPlayer
import app.gyrolet.mpvrx.ui.player.visualizer.AudioFeatures
import app.gyrolet.mpvrx.ui.player.visualizer.AudioSpectrumAnalyzer
import app.gyrolet.mpvrx.ui.player.visualizer.BlobOverlay
import app.gyrolet.mpvrx.ui.player.visualizer.CuboidOverlay
import app.gyrolet.mpvrx.ui.player.visualizer.GalaxyOverlay
import app.gyrolet.mpvrx.ui.player.visualizer.MpvPcmCapture
import app.gyrolet.mpvrx.ui.player.visualizer.ParticleOverlay
import app.gyrolet.mpvrx.ui.player.visualizer.VisualizerPalette
import app.gyrolet.mpvrx.ui.player.visualizer.rememberAudioVisualizerFeatures
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.DarkMode
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.theme.fontFamilyForText
import app.gyrolet.mpvrx.ui.utils.ReorderFeedback
import app.gyrolet.mpvrx.ui.utils.dragElevation
import app.gyrolet.mpvrx.ui.utils.isMpvOptionOwnedByConfig
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics
import app.gyrolet.mpvrx.ui.utils.rememberReorderFeedback
import app.gyrolet.mpvrx.utils.device.DeviceFormFactor
import app.gyrolet.mpvrx.utils.media.HttpUtils
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalTextApi::class)
private val TitleMorphFonts: List<FontFamily> =
  listOf(500, 550, 600, 650, 700, 750, 800).map { wght ->
    FontFamily(
      Font(
        resId = R.font.gflex_variable,
        weight = FontWeight(wght),
        variationSettings = FontVariation.Settings(FontVariation.weight(wght)),
      ),
    )
  }

@OptIn(ExperimentalTextApi::class)
private val ArtistMorphFonts: List<FontFamily> =
  listOf(400, 450, 500).map { wght ->
    FontFamily(
      Font(
        resId = R.font.gflex_variable,
        weight = FontWeight(wght),
        variationSettings = FontVariation.Settings(FontVariation.weight(wght)),
      ),
    )
  }

internal data class AudioPresentationMetadata(
  val artwork: Bitmap?,
  val artist: String?,
  val motionArtwork: ByteArray? = null,
  val folderMotionArtworkUri: String? = null,
)

/**
 * One bounded native-metadata pipeline for the current song, swipe previews, and queue rows.
 *
 * Previously each consumer created its own MediaMetadataRetriever (and the current track created a
 * second retriever just for artist fallback), so entering Now Playing could parse the same file
 * several times and hold several native retrievers concurrently. The cache is byte-sized by
 * artwork memory, metadata-only/missing-art entries still consume a small fixed weight, and the
 * mutex intentionally serializes cache misses to cap native decoder/retriever pressure.
 */
private object AudioPresentationMetadataCache {
  private const val MAX_CACHE_KB = 16 * 1024
  private const val METADATA_ONLY_WEIGHT_KB = 64

  @Volatile private var loadMutex = Mutex()
  private var activeRevision = -1L

  fun invalidate(revision: Long) =
    synchronized(cache) {
      if (activeRevision != revision) {
        activeRevision = revision
        cache.evictAll()
        loadMutex = Mutex()
      }
    }

  private val cache =
    object : LruCache<String, AudioPresentationMetadata>(MAX_CACHE_KB) {
      override fun sizeOf(
        key: String,
        value: AudioPresentationMetadata,
      ): Int =
        maxOf(
          METADATA_ONLY_WEIGHT_KB,
          ((value.artwork?.byteCount ?: 0) + (value.motionArtwork?.size ?: 0)) / 1024,
        )
    }

  private fun cacheKey(
    pathOrUri: String,
    artworkUri: String?,
  ): String = "$pathOrUri\u0000${artworkUri.orEmpty()}"

  private fun fullKey(
    pathOrUri: String,
    artworkUri: String?,
    generator: app.gyrolet.mpvrx.preferences.ThumbnailGenerator,
    revision: Long,
  ): String = "${cacheKey(pathOrUri, artworkUri)}|$generator|$revision"

  fun fromMemory(
    pathOrUri: String?,
    artworkUri: String?,
    generator: app.gyrolet.mpvrx.preferences.ThumbnailGenerator,
    revision: Long,
  ): AudioPresentationMetadata? {
    if (pathOrUri.isNullOrBlank()) return null
    val key = fullKey(pathOrUri, artworkUri, generator, revision)
    return synchronized(cache) { cache.get(key) }
  }

  suspend fun resolve(
    context: android.content.Context,
    pathOrUri: String,
    artworkUri: String?,
    repository: app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository,
    generator: app.gyrolet.mpvrx.preferences.ThumbnailGenerator,
    revision: Long,
  ): AudioPresentationMetadata =
    withContext(Dispatchers.IO) {
      val key = fullKey(pathOrUri, artworkUri, generator, revision)
      synchronized(cache) { cache.get(key) }?.let { return@withContext it }

      val networkSource =
        app.gyrolet.mpvrx.domain.network.NetworkPlaybackUri
          .parse(pathOrUri)
      if (networkSource != null) {
        val loaded =
          AudioPresentationMetadata(
            artwork =
              EmbeddedArtworkResolver.decodeArtworkUri(context, artworkUri)
                ?: repository.getNetworkAudioArtwork(networkSource.connectionId, networkSource.path.value, 960),
            artist = null,
          )
        synchronized(cache) { if (activeRevision == revision) cache.put(key, loaded) }
        return@withContext loaded
      }

      // An old native retriever may still be unwinding; Android artwork must not wait for it.
      val localFolderMotion =
        app.gyrolet.mpvrx.domain.thumbnail.EmbeddedArtworkCandidates
          .audioFolderMotionPath(pathOrUri)
      if (
        isLocalArtworkSource(pathOrUri) &&
        generator != app.gyrolet.mpvrx.preferences.ThumbnailGenerator.Native &&
        generator != app.gyrolet.mpvrx.preferences.ThumbnailGenerator.MediaStore &&
        !pathOrUri.startsWith("content://", ignoreCase = true) &&
        localFolderMotion == null
      ) {
        val loaded =
          AudioPresentationMetadata(
            artwork = repository.getArtwork(pathOrUri),
            artist = null,
          )
        synchronized(cache) { if (activeRevision == revision) cache.put(key, loaded) }
        return@withContext loaded
      }
      loadMutex.withLock {
        synchronized(cache) { cache.get(key) }?.let { return@withLock it }
        val cleanPath =
          when {
            pathOrUri.startsWith("file://") -> Uri.parse(pathOrUri).path ?: pathOrUri.removePrefix("file://")
            pathOrUri.startsWith("content://") -> {
              val uri = Uri.parse(pathOrUri)
              uri.resolveUri(context, allowFdFallback = false)
            }
            else -> pathOrUri
          }
        val nativeArtworkUri =
          artworkUri?.takeUnless {
            isLocalArtworkSource(pathOrUri) && Uri.parse(it).authority == android.provider.MediaStore.AUTHORITY
          }
        val explicitArtwork = EmbeddedArtworkResolver.decodeArtworkUri(context, nativeArtworkUri)
        val isNetworkStream =
          pathOrUri.startsWith("http://", ignoreCase = true) || pathOrUri.startsWith("https://", ignoreCase = true)
        val retriever = if (!isNetworkStream) MediaMetadataRetriever() else null
        val loaded =
          try {
            if (retriever != null) {
              if (cleanPath != null && java.io.File(cleanPath).canRead()) {
                retriever.setDataSource(cleanPath)
              } else if (pathOrUri.startsWith("content://")) {
                val uri = Uri.parse(pathOrUri)
                try {
                  context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    retriever.setDataSource(pfd.fileDescriptor)
                  }
                } catch (_: Exception) {
                  retriever.setDataSource(context, uri)
                }
              } else {
                retriever.setDataSource(context, Uri.parse(pathOrUri))
              }
            }

            // Priority: embedded artwork, folder cover.jpg, then animated folder cover.mp4.
            val pictureBytes = retriever?.embeddedPicture
            val embeddedArtwork =
              retriever?.let {
                EmbeddedArtworkResolver.decodeRetrieverArtwork(it, pictureBytes)
              }
                ?: if (isLocalArtworkSource(pathOrUri) &&
                  generator != app.gyrolet.mpvrx.preferences.ThumbnailGenerator.MediaStore
                ) {
                  repository.getArtwork(pathOrUri)
                } else {
                  null
                }
            val sidecarArtwork =
              if (embeddedArtwork == null) {
                EmbeddedArtworkResolver.decodeAudioSidecar(cleanPath ?: pathOrUri)
              } else {
                null
              }
            // Keep a still image underneath while a selected motion cover buffers.
            val folderMotion =
              if (embeddedArtwork == null && sidecarArtwork == null) {
                app.gyrolet.mpvrx.domain.thumbnail.EmbeddedArtworkCandidates
                  .audioFolderMotionPath(cleanPath ?: pathOrUri)
              } else {
                null
              }
            AudioPresentationMetadata(
              artwork = embeddedArtwork ?: sidecarArtwork ?: explicitArtwork,
              artist =
                retriever?.let {
                  it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?: it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                    ?: it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
                } ?: if (!isNetworkStream &&
                  app.gyrolet.mpvrx.ui.browser.music.MatroskaAudioTagReader
                    .isMatroska(cleanPath ?: pathOrUri)
                ) {
                  app.gyrolet.mpvrx.ui.browser.music.MatroskaAudioTagReader
                    .read(context, Uri.parse(pathOrUri), cleanPath ?: pathOrUri)
                    ?.artist
                } else {
                  null
                },
              motionArtwork = EmbeddedMotionArtwork.animatedBytes(pictureBytes),
              folderMotionArtworkUri = folderMotion,
            )
          } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
          } catch (error: Exception) {
            app.gyrolet.mpvrx.utils.logging.Log
              .w("AudioPresentation", "Could not read audio metadata", error)
            val fallbackArtwork =
              (
                if (isLocalArtworkSource(pathOrUri) &&
                  generator != app.gyrolet.mpvrx.preferences.ThumbnailGenerator.MediaStore
                ) {
                  repository.getArtwork(pathOrUri)
                } else {
                  null
                }
              ) ?: explicitArtwork ?: if (cleanPath != null && !isNetworkStream) {
                EmbeddedArtworkResolver.decodeSidecar(cleanPath)
              } else {
                null
              }
            AudioPresentationMetadata(
              artwork = fallbackArtwork,
              artist = null,
              folderMotionArtworkUri =
                if (fallbackArtwork == null) {
                  localFolderMotion
                    ?: app.gyrolet.mpvrx.domain.thumbnail.EmbeddedArtworkCandidates.audioFolderMotionPath(
                      cleanPath ?: pathOrUri,
                    )
                } else {
                  null
                },
            )
          } finally {
            val _ = runCatching { retriever?.release() }
          }

        synchronized(cache) { if (activeRevision == revision) cache.put(key, loaded) }
        loaded
      }
    }
}

@Composable
internal fun rememberAudioPresentationMetadata(
  pathOrUri: String?,
  artworkUri: String? = null,
): AudioPresentationMetadata? {
  val context = LocalContext.current
  val repository = koinInject<app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository>()
  val revision by repository.cacheRevision.collectAsState()
  val generator by koinInject<BrowserPreferences>().thumbnailGenerator.collectAsState()
  AudioPresentationMetadataCache.invalidate(revision)
  var metadata by remember(pathOrUri, artworkUri, generator, revision) {
    mutableStateOf(AudioPresentationMetadataCache.fromMemory(pathOrUri, artworkUri, generator, revision))
  }
  LaunchedEffect(pathOrUri, artworkUri, generator, revision) {
    if (pathOrUri.isNullOrBlank()) {
      metadata = null
    } else if (metadata == null) {
      metadata =
        AudioPresentationMetadataCache.resolve(context, pathOrUri, artworkUri, repository, generator, revision)
    }
  }
  return metadata
}

/** FongMi build: decodes the cover mpv parsed from the playing file, once per [key]. */
@Composable
internal fun rememberMpvAlbumArt(
  enabled: Boolean,
  key: Any?,
): Bitmap? {
  val active = enabled && app.gyrolet.mpvrx.ui.player.FongMiMpv.isBuildSupported
  val artwork by androidx.compose.runtime.produceState<Bitmap?>(null, active, key) {
    value =
      if (!active) {
        null
      } else {
        withContext(Dispatchers.IO) {
          PlaybackSession.albumArtBytes()?.let { bytes ->
            runCatching {
              // mpv album art can be a multi-megapixel embedded cover; sample it down instead of
              // allocating the full decode (same bounds-first pattern as decodeRetrieverArtwork).
              val bounds =
                android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
              android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
              if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                null
              } else {
                android.graphics.BitmapFactory.decodeByteArray(
                  bytes,
                  0,
                  bytes.size,
                  android.graphics.BitmapFactory.Options().apply {
                    inSampleSize =
                      calculateThumbnailSampleSize(bounds.outWidth, bounds.outHeight, 1024)
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                  },
                )
              }
            }.getOrNull()
          }
        }
      }
  }
  return artwork
}

@Composable
internal fun rememberAudioAlbumArt(
  pathOrUri: String?,
  artworkUri: String? = null,
): Bitmap? = rememberAudioPresentationMetadata(pathOrUri, artworkUri)?.artwork

private val QueueRowArtworkSize = 44.dp

/**
 * Cover for an up-next row. Local tracks load at the row's size through the shared thumbnail
 * cache: the now-playing loader decodes 960 px covers, about 16 times the memory a row needs,
 * and a screenful of those pushed the music library's thumbnails out of that cache.
 */
@Composable
private fun rememberQueueRowArtwork(
  pathOrUri: String,
  artworkUri: String,
): Bitmap? {
  if (!isLocalArtworkSource(pathOrUri)) return rememberAudioAlbumArt(pathOrUri, artworkUri)
  val context = LocalContext.current
  val repository = koinInject<app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository>()
  val revision by repository.cacheRevision.collectAsState()
  val generator by koinInject<BrowserPreferences>().thumbnailGenerator.collectAsState()
  val sizePx = with(LocalDensity.current) { QueueRowArtworkSize.roundToPx() }
  val artwork by produceState<Bitmap?>(null, pathOrUri, artworkUri, sizePx, generator, revision) {
    value = repository.getArtwork(pathOrUri, widthPx = sizePx)
    // The now-playing loader's last resort: the item's own local cover. MediaStore album art is
    // what the thumbnail already shows, and the row draws web covers itself.
    val explicitCover =
      artworkUri.takeIf {
        value == null &&
          it.isNotBlank() &&
          !it.startsWith("http://", ignoreCase = true) &&
          !it.startsWith("https://", ignoreCase = true) &&
          Uri.parse(it).authority != android.provider.MediaStore.AUTHORITY
      }
    if (explicitCover != null) {
      value = withContext(Dispatchers.IO) { EmbeddedArtworkResolver.decodeArtworkUri(context, explicitCover) }
    }
  }
  return artwork
}

private fun contrastingVisualizerTone(
  colorArgb: Int,
  backgrounds: List<Int>,
): Int {
  val hsl = FloatArray(3)
  ColorUtils.colorToHSL(colorArgb, hsl)
  if (hsl[1] >= 0.12f) hsl[1] = hsl[1].coerceIn(0.45f, 0.85f)
  val originalLightness = hsl[2].coerceIn(0.18f, 0.82f)
  val candidates =
    (0..32).map { step ->
      val lightness = 0.18f + step * 0.02f
      hsl[2] = lightness
      val color = ColorUtils.HSLToColor(hsl)
      val contrast =
        backgrounds.minOf { background ->
          ColorUtils.calculateContrast(
            ColorUtils.compositeColors(ColorUtils.setAlphaComponent(color, 220), background),
            background,
          )
        }
      Triple(color, contrast, abs(lightness - originalLightness))
    }
  return candidates.filter { it.second >= 3.0 }.minByOrNull { it.third }?.first
    ?: candidates.maxBy { it.second }.first
}

private fun VisualizerPalette.withThemeContrast(backgrounds: List<Int>): VisualizerPalette =
  copy(
    primary = contrastingVisualizerTone(primary, backgrounds),
    secondary = contrastingVisualizerTone(secondary, backgrounds),
    tertiary = contrastingVisualizerTone(tertiary, backgrounds),
  )

private fun artworkVisualizerPalette(
  bitmap: Bitmap,
  materialPalette: VisualizerPalette,
): VisualizerPalette {
  val extracted =
    Palette
      .from(bitmap)
      .maximumColorCount(20)
      .clearFilters()
      .generate()
  val maximumPopulation = extracted.swatches.maxOfOrNull { it.population }?.coerceAtLeast(1) ?: 1
  val rankedSwatches =
    extracted.swatches
      .filter { it.hsl[1] >= 0.18f && it.hsl[2] in 0.12f..0.88f }
      .ifEmpty { extracted.swatches.filter { it.hsl[2] in 0.08f..0.92f }.ifEmpty { extracted.swatches } }
      .sortedByDescending { swatch ->
        val population = swatch.population.toFloat() / maximumPopulation
        val centeredLightness = 1f - abs(swatch.hsl[2] - 0.52f)
        swatch.hsl[1] * 0.58f + population * 0.27f + centeredLightness * 0.15f
      }
  val accents = mutableListOf<Palette.Swatch>()
  for (swatch in rankedSwatches) {
    val similar =
      accents.any { existing ->
        val hueDistance = abs(existing.hsl[0] - swatch.hsl[0])
        minOf(hueDistance, 360f - hueDistance) < 30f &&
          abs(existing.hsl[1] - swatch.hsl[1]) < 0.25f &&
          abs(existing.hsl[2] - swatch.hsl[2]) < 0.18f
      }
    if (!similar) accents += swatch
    if (accents.size == 3) break
  }
  val primary = accents.firstOrNull()?.rgb ?: materialPalette.primary
  val secondary = accents.getOrNull(1)?.rgb ?: primary
  return materialPalette.copy(
    primary = primary,
    secondary = secondary,
    tertiary = accents.getOrNull(2)?.rgb ?: secondary,
  )
}

@Composable
private fun Modifier.audioPlaybackGestures(
  viewModel: PlayerViewModel,
  onTap: () -> Unit,
  onHold: () -> Unit,
  enablePlaybackDoubleTap: Boolean = true,
): Modifier {
  val tap by rememberUpdatedState(onTap)
  val hold by rememberUpdatedState(onHold)
  return this
    .semantics {
      onClick {
        tap()
        true
      }
      onLongClick {
        hold()
        true
      }
    }.pointerInput(viewModel, enablePlaybackDoubleTap) {
      detectTapGestures(
        onTap = { tap() },
        onLongPress = { hold() },
        onDoubleTap =
          if (enablePlaybackDoubleTap) {
            { position: Offset ->
              when {
                position.x < size.width / 3f -> viewModel.handleLeftTap()
                position.x > size.width * 2f / 3f -> viewModel.handleRightTap()
                else -> viewModel.handleCenterTap()
              }
            }
          } else {
            null
          },
      )
    }
}

@Composable
private fun AudioVisualizerViewport(
  viewModel: PlayerViewModel,
  style: AudioVisualizerStyle,
  palette: VisualizerPalette,
  isPlaying: Boolean,
  isSheetOpen: Boolean,
  features: AudioFeatures,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
  landscape: Boolean = false,
) {
  Box(
    modifier =
      modifier.audioPlaybackGestures(viewModel, onClick, onLongClick),
    contentAlignment = Alignment.Center,
  ) {
    val rendererModifier =
      Modifier
        .fillMaxSize()
        .then(
          if (landscape || style == AudioVisualizerStyle.Cuboid) {
            Modifier
              .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
              .drawWithCache {
                // Landscape melts into the controls beside it, portrait into the controls below.
                val edgeFade =
                  if (landscape) {
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    Brush.horizontalGradient(
                      0f to Color.White,
                      0.72f to Color.White,
                      1f to Color.Transparent,
                      startX = if (rtl) size.width else 0f,
                      endX = if (rtl) 0f else size.width,
                    )
                  } else {
                    Brush.verticalGradient(
                      0f to Color.White,
                      0.78f to Color.White,
                      1f to Color.Transparent,
                      startY = 0f,
                      endY = size.height,
                    )
                  }
                onDrawWithContent {
                  drawContent()
                  drawRect(brush = edgeFade, blendMode = BlendMode.DstIn)
                }
              }
          } else {
            Modifier
          },
        )

    when (style) {
      AudioVisualizerStyle.Galaxy ->
        GalaxyOverlay(
          palette = palette,
          isSheetOpen = isSheetOpen,
          features = features,
          modifier = rendererModifier,
        )
      AudioVisualizerStyle.Blob ->
        BlobOverlay(
          palette = palette,
          isSheetOpen = isSheetOpen,
          features = features,
          modifier = rendererModifier,
        )
      AudioVisualizerStyle.Cuboid ->
        CuboidOverlay(
          isPlaying = isPlaying,
          palette = palette,
          isSheetOpen = isSheetOpen,
          features = features,
          modifier = rendererModifier,
        )
      AudioVisualizerStyle.Particle ->
        ParticleOverlay(
          palette = palette,
          isSheetOpen = isSheetOpen,
          features = features,
          modifier = rendererModifier,
        )
    }
  }
}

/** One capture owner feeds the main visualizer and seekbar ribbon. */
@Composable
private fun AudioSpectrumCaptureEffect(
  enabled: Boolean,
  visualizerOn: Boolean,
  features: AudioFeatures,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val analyzerActive = remember(features) { AtomicBoolean(false) }
  // FongMi's mpv hands its decoded audio to the visualizers, which then need no microphone access.
  val readsMpvAudio = MpvPcmCapture.isSupported
  var hasRecordPermission by remember(context) {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED,
    )
  }
  val recordPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasRecordPermission = granted
    }

  androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
    hasRecordPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
  }

  // Opening the player never asks. Only turning the visualizer on asks, once per tap, and only when
  // it records the output; without the permission the visualizer simply stays still.
  var visualizerWasOn by remember { mutableStateOf(visualizerOn) }
  LaunchedEffect(visualizerOn) {
    hasRecordPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
    if (visualizerOn && !visualizerWasOn && !hasRecordPermission && !readsMpvAudio) {
      recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    visualizerWasOn = visualizerOn
  }

  var isLifecycleStarted by remember {
    mutableStateOf(true)
  }
  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    isLifecycleStarted =
      lifecycleOwner.lifecycle.currentState
        .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    val observer =
      androidx.lifecycle.LifecycleEventObserver { _, _ ->
        isLifecycleStarted =
          lifecycleOwner.lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  DisposableEffect(enabled, hasRecordPermission, features, isLifecycleStarted) {
    val canCapture = readsMpvAudio || hasRecordPermission
    val analyzer = if (enabled && canCapture && isLifecycleStarted) AudioSpectrumAnalyzer(features) else null
    val job =
      scope.launch(Dispatchers.Default) {
        while (isActive && analyzer != null) {
          val captureFresh = features.active && features.hasRecentCapture(1_500_000_000L)
          if (!analyzerActive.get() || !captureFresh) {
            analyzerActive.set(analyzer.start(0).isSuccess)
          }
          kotlinx.coroutines.delay(if (analyzerActive.get()) 1_500L else 400L)
        }
      }
    onDispose {
      job.cancel()
      analyzerActive.set(false)
      analyzer?.close()
    }
  }
}

/** A pinch that ends below this share of its starting span shows the whole artwork. */
private const val PINCH_FULL_ARTWORK_ZOOM = 0.8f

/**
 * Sizes a cover card between its normal shape and the artwork's own [ratio]: at [progress] 0 the
 * square (or, without [square], the whole area), at 1 the largest box of that ratio that fits.
 */
private fun Modifier.artworkShape(
  progress: () -> Float,
  ratio: Float,
  square: Boolean,
  heightFirst: Boolean,
): Modifier =
  layout { measurable, constraints ->
    val normal =
      if (square) {
        constraints.aspectFit(1f, heightFirst)
      } else {
        IntSize(constraints.maxWidth, constraints.maxHeight)
      }
    val full = constraints.aspectFit(ratio, heightFirst || !square)
    val t = progress().coerceIn(0f, 1f)
    val width = (normal.width + (full.width - normal.width) * t).roundToInt()
    val height = (normal.height + (full.height - normal.height) * t).roundToInt()
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
  }

private fun Bitmap?.artworkRatio(): Float =
  this?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width.toFloat() / it.height } ?: 1f

/** The size Modifier.aspectRatio would give within these constraints. */
private fun Constraints.aspectFit(
  ratio: Float,
  heightFirst: Boolean,
): IntSize {
  val byWidth = if (hasBoundedWidth) IntSize(maxWidth, (maxWidth / ratio).roundToInt()) else null
  val byHeight = if (hasBoundedHeight) IntSize((maxHeight * ratio).roundToInt(), maxHeight) else null
  val candidates = if (heightFirst) listOf(byHeight, byWidth) else listOf(byWidth, byHeight)
  return candidates.firstOrNull { it != null && it.width <= maxWidth && it.height <= maxHeight }
    ?: byWidth
    ?: byHeight
    ?: IntSize(minWidth, minHeight)
}

@Composable
private fun CoverArtCardImage(
  bitmap: Bitmap?,
  artworkUrl: String? = null,
  contentScale: ContentScale = ContentScale.Crop,
  motionArtwork: ByteArray? = null,
  localMotionArtworkUri: String? = null,
  isPlaying: Boolean = false,
  remoteMotionQuery: MotionArtworkQuery? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val client = org.koin.compose.koinInject<okhttp3.OkHttpClient>()
  var remoteBitmap by remember(artworkUrl) {
    mutableStateOf<Bitmap?>(
      artworkUrl?.let {
        app.gyrolet.mpvrx.presentation.components.RemoteImageLoader
          .getFromMemory(it)
      },
    )
  }

  LaunchedEffect(artworkUrl) {
    if (artworkUrl.isNullOrBlank() ||
      (!artworkUrl.startsWith("http://", ignoreCase = true) && !artworkUrl.startsWith("https://", ignoreCase = true))
    ) {
      remoteBitmap = null
      return@LaunchedEffect
    }
    if (remoteBitmap == null) {
      remoteBitmap =
        withContext(Dispatchers.IO) {
          app.gyrolet.mpvrx.presentation.components.RemoteImageLoader
            .load(context, client, artworkUrl)
            ?: app.gyrolet.mpvrx.domain.thumbnail.EmbeddedArtworkResolver
              .decodeArtworkUri(context, artworkUrl)
        }
    }
  }

  val finalBitmap = bitmap ?: remoteBitmap
  val imageBitmap = remember(finalBitmap) { finalBitmap?.asImageBitmap() }
  val animatedDrawable = rememberMotionArtworkDrawable(motionArtwork)

  Box(modifier.fillMaxSize()) {
    if (imageBitmap != null) {
      Image(
        bitmap = imageBitmap,
        contentDescription = null,
        contentScale = contentScale,
        modifier = Modifier.fillMaxSize(),
      )
    } else if (animatedDrawable == null && localMotionArtworkUri == null) {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.RoundedFilled.Audiotrack,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(64.dp),
        )
      }
    }
    // Motion layers sit above the still cover; until the first decoded frame, the
    // embedded/folder artwork underneath remains visible.
    if (animatedDrawable != null) {
      MotionArtworkImage(
        drawable = animatedDrawable,
        isPlaying = isPlaying,
        fit = contentScale == ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    } else if (localMotionArtworkUri != null) {
      LocalFolderMotionArtworkVideo(
        uri = localMotionArtworkUri,
        isPlaying = isPlaying,
        modifier = Modifier.fillMaxSize(),
      )
    }
    if (remoteMotionQuery != null && animatedDrawable == null) {
      RemoteMotionArtwork(
        query = remoteMotionQuery,
        isPlaying = isPlaying,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

private fun Modifier.artworkHeaderVignette(
  surfaceColor: () -> Color,
  height: Dp,
): Modifier =
  drawWithCache {
    val color = surfaceColor()
    val shade =
      Brush.verticalGradient(
        0f to color.copy(alpha = 0.26f),
        0.25f to color.copy(alpha = 0.22f),
        0.5f to color.copy(alpha = 0.13f),
        0.75f to color.copy(alpha = 0.04f),
        1f to color.copy(alpha = 0f),
        endY = height.toPx().coerceAtMost(size.height),
      )
    onDrawWithContent {
      drawContent()
      drawRect(shade)
    }
  }

private fun Modifier.landscapeArtworkVignette(
  shadeColor: Color,
  topInset: Dp,
): Modifier =
  drawWithCache {
    val fadeHeight = minOf((topInset + 60.dp).toPx(), size.height * 0.30f)
    if (fadeHeight <= 0f) return@drawWithCache onDrawWithContent { drawContent() }
    val shade =
      Brush.verticalGradient(
        0f to shadeColor.copy(alpha = 0.66f),
        0.28f to shadeColor.copy(alpha = 0.52f),
        0.56f to shadeColor.copy(alpha = 0.22f),
        0.84f to shadeColor.copy(alpha = 0.045f),
        1f to shadeColor.copy(alpha = 0f),
        endY = fadeHeight,
      )
    onDrawWithContent {
      drawContent()
      drawRect(shade, size = Size(size.width, fadeHeight))
    }
  }

private fun Modifier.artworkParallaxFrame(
  cardOffset: () -> Float,
  stride: Float,
  reducedMotion: Boolean,
  scaleDown: Boolean = false,
  visible: () -> Boolean = { true },
): Modifier =
  graphicsLayer {
    if (!visible()) {
      alpha = 0f
      return@graphicsLayer
    }
    val offset = cardOffset()
    translationX = offset
    if (!reducedMotion && stride > 0f) {
      val progress = (abs(offset) / stride).coerceIn(0f, 1f)
      if (scaleDown) {
        val scale = 1f - 0.06f * progress
        scaleX = scale
        scaleY = scale
        alpha = 1f - 0.15f * progress
      } else {
        alpha = 1f
      }
    } else {
      alpha = 1f
    }
  }

private fun Modifier.artworkParallaxContent(
  cardOffset: () -> Float,
  stride: Float,
  reducedMotion: Boolean,
  parallaxFactor: Float = 0.14f,
): Modifier =
  graphicsLayer {
    if (!reducedMotion && stride > 0f) {
      val offset = cardOffset()
      val progress = (abs(offset) / stride).coerceIn(0f, 1f)
      val scale = 1f + parallaxFactor * 2f * progress
      scaleX = scale
      scaleY = scale
      translationX = -offset * parallaxFactor
    }
  }

@Composable
private fun ImmersiveArtworkBackground(
  bitmap: Bitmap?,
  artworkUrl: String?,
  motionArtwork: ByteArray?,
  localMotionArtworkUri: String?,
  remoteMotionQuery: MotionArtworkQuery?,
  isPlaying: Boolean,
  landscape: Boolean,
  artworkTopShade: Modifier,
  swipeOffset: () -> Float,
  previousBitmap: Bitmap?,
  previousArtworkUrl: String?,
  nextBitmap: Bitmap?,
  nextArtworkUrl: String?,
  hasPrevious: Boolean,
  hasNext: Boolean,
  inAppSheet: InAppMusicSheetState? = null,
) {
  val reducedMotion = AppMotion.playerReducedMotion()
  val sharedScope = app.gyrolet.mpvrx.ui.player.LocalSharedTransitionScope.current
  val animVisScope = app.gyrolet.mpvrx.ui.player.LocalPlayerAnimatedVisibilityScope.current
  BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
    val artworkHeight = if (landscape) maxHeight else minOf(maxHeight * 0.64f, maxWidth * 1.7f)
    val viewportWidth = constraints.maxWidth.toFloat()
    @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
    val immersiveSharedMod =
      if (
        inAppSheet != null &&
        inAppSheet.spatialZoomEnabled &&
        !inAppSheet.openedFromMiniPlayer &&
        !inAppSheet.collapsingToMiniPlayer &&
        sharedScope != null &&
        animVisScope != null
      ) {
        with(sharedScope) {
          Modifier.sharedElement(
            sharedContentState = rememberSharedContentState("active-player-artwork"),
            animatedVisibilityScope = animVisScope,
            boundsTransform = app.gyrolet.mpvrx.ui.player.AmllSharedBoundsTransform,
          )
        }
      } else {
        Modifier
      }
    Box(
      Modifier
        .fillMaxWidth()
        .height(artworkHeight)
        .then(immersiveSharedMod)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
          val artworkMask =
            if (landscape) {
              val rtl = layoutDirection == LayoutDirection.Rtl
              Brush.horizontalGradient(
                0f to Color.White,
                0.22f to Color.White,
                0.50f to Color.White.copy(alpha = 0.12f),
                1f to Color.Transparent,
                startX = if (rtl) size.width else 0f,
                endX = if (rtl) 0f else size.width,
              )
            } else {
              Brush.verticalGradient(
                0f to Color.White,
                0.48f to Color.White,
                1f to Color.Transparent,
              )
            }
          onDrawWithContent {
            drawContent()
            drawRect(artworkMask, blendMode = BlendMode.DstIn)
          }
        }.then(artworkTopShade),
    ) {
      if (hasPrevious) {
        val prevOffset = { -viewportWidth + swipeOffset().coerceIn(0f, viewportWidth) }
        Box(
          Modifier
            .fillMaxSize()
            .artworkParallaxFrame(prevOffset, viewportWidth, reducedMotion, visible = { swipeOffset() > 0f })
            .clipToBounds(),
        ) {
          CoverArtCardImage(
            bitmap = previousBitmap,
            artworkUrl = previousArtworkUrl,
            modifier = Modifier.artworkParallaxContent(prevOffset, viewportWidth, reducedMotion, parallaxFactor = 0.12f),
          )
        }
      }
      if (hasNext) {
        val nextOffset = { viewportWidth + swipeOffset().coerceIn(-viewportWidth, 0f) }
        Box(
          Modifier
            .fillMaxSize()
            .artworkParallaxFrame(nextOffset, viewportWidth, reducedMotion, visible = { swipeOffset() < 0f })
            .clipToBounds(),
        ) {
          CoverArtCardImage(
            bitmap = nextBitmap,
            artworkUrl = nextArtworkUrl,
            modifier = Modifier.artworkParallaxContent(nextOffset, viewportWidth, reducedMotion, parallaxFactor = 0.12f),
          )
        }
      }
      val currentOffset = {
        swipeOffset().coerceIn(
          if (hasNext) -viewportWidth else 0f,
          if (hasPrevious) viewportWidth else 0f,
        )
      }
      Box(
        Modifier
          .fillMaxSize()
          .artworkParallaxFrame(currentOffset, viewportWidth, reducedMotion)
          .clipToBounds(),
      ) {
        CoverArtCardImage(
          bitmap = bitmap,
          artworkUrl = artworkUrl,
          motionArtwork = motionArtwork.takeUnless { reducedMotion },
          localMotionArtworkUri = localMotionArtworkUri.takeUnless { reducedMotion },
          // The square cut, centre-cropped to fill the background. Providers' tall cuts often
          // inset the square cover on a plain backdrop, which left a small clip in a blank area.
          remoteMotionQuery = remoteMotionQuery.takeUnless { reducedMotion },
          isPlaying = isPlaying && !reducedMotion,
          modifier = Modifier.artworkParallaxContent(currentOffset, viewportWidth, reducedMotion, parallaxFactor = 0.12f),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AudioPlayerControls(
  viewModel: PlayerViewModel,
  mediaTitle: String?,
  onBackPress: () -> Unit,
  onOpenSheet: (Sheets) -> Unit,
  onOpenPanel: (Panels) -> Unit,
  onSwitchToVideo: () -> Unit,
  modifier: Modifier = Modifier,
  sheetBackdrop: Backdrop? = null,
  inAppSheet: InAppMusicSheetState? = null,
) {
  // The queue can move on while the app is in the background; catch the lyrics up on return.
  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  androidx.compose.runtime.DisposableEffect(lifecycleOwner, viewModel) {
    val observer =
      androidx.lifecycle.LifecycleEventObserver { _, event ->
        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.syncLyricsWithPlayback()
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  val speedConfigOwned = isMpvOptionOwnedByConfig("speed")
  val audioFiltersConfigOwned = isMpvOptionOwnedByConfig("af")
  val paused by PlaybackSession.propBoolean["pause"].collectAsState()
  val duration by PlaybackSession.propInt["duration"].collectAsState()
  val preciseDuration by viewModel.preciseDuration.collectAsState()
  val playbackState by PlaybackSession.state.collectAsStateWithLifecycle()
  val queueState by PlaybackSession.queue.collectAsStateWithLifecycle()
  val currentItem = playbackState.currentItem ?: queueState.currentItem
  val activeBook by app.gyrolet.mpvrx.ui.player.AudiobookPlayback.book
    .collectAsStateWithLifecycle()
  val audiobook = activeBook?.takeIf { it.book.id == currentItem?.audiobook?.bookId }
  val isAudiobook = currentItem?.audiobook != null
  val filePosition = viewModel.precisePosition.collectAsStateWithLifecycle()
  val playlistItems by viewModel.playlistItems.collectAsState()
  val isAudioOnly by viewModel.isAudioOnly.collectAsState()
  val playerPresentation by viewModel.playerPresentation.collectAsState()
  val switchedToAudio = playerPresentation == true
  val filteredPlaylist =
    remember(playlistItems, isAudioOnly, switchedToAudio) {
      if (isAudioOnly || switchedToAudio) playlistItems else playlistItems.filter { it.isAudio }
    }

  var showInPlaceLyrics by rememberSaveable { mutableStateOf(false) }
  var restoreInPlaceLyrics by rememberSaveable { mutableStateOf(false) }
  var tabletDualPaneTab by rememberSaveable { mutableIntStateOf(0) }
  var isLyricsFullscreen by remember { mutableStateOf(false) }
  val lastUserInteractionTime = remember { mutableLongStateOf(System.currentTimeMillis()) }

  // Fullscreen is manual now (footer button): taps only refresh the inactivity timer for
  // controls auto-hide and must not exit fullscreen out from under the reader.
  val resetInactivityTimer = {
    lastUserInteractionTime.value = System.currentTimeMillis()
  }

  BackHandler(enabled = isLyricsFullscreen || showInPlaceLyrics) {
    if (isLyricsFullscreen) {
      isLyricsFullscreen = false
    } else if (showInPlaceLyrics) {
      showInPlaceLyrics = false
    }
  }

  val currentPath by PlaybackSession.propString["path"].collectAsState()
  val currentStreamFilename by PlaybackSession.propString["stream-open-filename"].collectAsState()
  val mediaPath = currentPath?.takeIf { it.isNotBlank() } ?: currentStreamFilename
  val currentMediaSource =
    currentItem?.originalUri?.takeIf { it.isNotBlank() }
      ?: currentItem?.playableUri?.takeIf { it.isNotBlank() }
      ?: mediaPath

  val playbackSpeed by PlaybackSession.propFloat["speed"].collectAsState()

  // Use the active decoder's metadata; the indicator must never start an artwork/file probe.
  val audioCodec by PlaybackSession.propString["current-tracks/audio/codec"].collectAsState()
  val audioCodecProfile by PlaybackSession.propString["current-tracks/audio/codec-profile"].collectAsState()
  val sampleRate by PlaybackSession.propInt["audio-params/samplerate"].collectAsState()
  val bitsPerSample by PlaybackSession.propString["metadata/by-key/BITS_PER_SAMPLE"].collectAsState()
  val bitsPerSampleAlt by PlaybackSession.propString["metadata/by-key/bits_per_sample"].collectAsState()
  val audioTracks by viewModel.audioTracks.collectAsStateWithLifecycle()
  val selectedAudioTrack = audioTracks.firstOrNull { it.isSelected }
  val audioFormatInfo =
    remember(
      playbackState.generation,
      playbackState.phase,
      audioCodec,
      audioCodecProfile,
      sampleRate,
      bitsPerSample,
      bitsPerSampleAlt,
      selectedAudioTrack,
      audioTracks.size,
    ) {
      if (playbackState.phase != PlaybackPhase.READY && playbackState.phase != PlaybackPhase.BACKGROUND) {
        null
      } else {
        resolveAudioFormatInfo(
          codec = audioCodec?.takeIf(String::isNotBlank) ?: selectedAudioTrack?.codec,
          profile = audioCodecProfile?.takeIf(String::isNotBlank) ?: selectedAudioTrack?.codecProfile,
          sampleRate = selectedAudioTrack?.demuxSampleRate?.toInt()?.takeIf { it > 0 } ?: sampleRate,
          bitsPerSample =
            if (audioTracks.size <=
              1
            ) {
              bitsPerSample?.takeIf(String::isNotBlank) ?: bitsPerSampleAlt
            } else {
              null
            },
          bitrate = selectedAudioTrack?.effectiveBitrate,
          trackMetadata = selectedAudioTrack?.metadata,
        )
      }
    }
  val qualityLabel = stringResource((audioFormatInfo?.quality ?: AudioQuality.Unknown).labelRes)
  var showAudioFormatDetails by remember(currentItem?.stableId, mediaPath, selectedAudioTrack?.id) {
    mutableStateOf(false)
  }

  val currentArtworkUri =
    audiobook?.book?.coverUri?.takeIf(String::isNotBlank)
      ?: currentItem?.artworkUri?.takeIf { it.isNotBlank() }
      ?: filteredPlaylist
        .firstOrNull {
          it.isPlaying || it.path == mediaPath || it.uri.toString() == mediaPath
        }?.tvgLogo
        ?.takeIf { it.isNotBlank() }

  val currentAudioPresentation =
    rememberAudioPresentationMetadata(
      pathOrUri =
        currentMediaSource?.takeIf {
          isAudiobook ||
            isLocalArtworkSource(it) ||
            app.gyrolet.mpvrx.domain.network.NetworkPlaybackUri
              .parse(it) != null
        } ?: mediaPath?.takeIf { it.isNotBlank() } ?: currentMediaSource,
      artworkUri = currentArtworkUri,
    )
  // Android's retriever cannot read covers from streams; FongMi's mpv already parsed the file's own.
  val hasMpvAlbumArt by viewModel.hasAlbumArt.collectAsState()
  val mpvAlbumArt =
    rememberMpvAlbumArt(
      enabled = currentAudioPresentation != null && currentAudioPresentation.artwork == null && hasMpvAlbumArt,
      key = currentItem?.stableId,
    )
  val embeddedAlbumArt = currentAudioPresentation?.artwork ?: mpvAlbumArt

  val isYouTubeSource = HttpUtils.isYouTubeUrl(currentItem?.originalUri)
  val itemTitle =
    currentItem?.title?.takeIf {
      it.isNotBlank() && (!isYouTubeSource || !HttpUtils.isLikelyJunkTitle(it))
    }
  val controlsTitle =
    mediaTitle?.takeIf {
      it.isNotBlank() && (!isYouTubeSource || !HttpUtils.isLikelyJunkTitle(it))
    }
  var lastValidTitle by remember(currentItem?.stableId) {
    mutableStateOf(
      itemTitle?.stripAudioExtension()
        ?: controlsTitle?.stripAudioExtension()
        ?: "Audio Track",
    )
  }
  LaunchedEffect(currentItem?.stableId, itemTitle, controlsTitle) {
    val updatedTitle = itemTitle ?: controlsTitle
    if (!updatedTitle.isNullOrBlank()) {
      lastValidTitle = updatedTitle.stripAudioExtension()
    }
  }

  val context = LocalContext.current
  val rawArtist by PlaybackSession.propString["metadata/by-key/Artist"].collectAsState()
  val rawArtistAlt by PlaybackSession.propString["metadata/artist"].collectAsState()
  val rawAlbumArtist by PlaybackSession.propString["metadata/by-key/album_artist"].collectAsState()
  val rawPerformer by PlaybackSession.propString["metadata/by-key/PERFORMER"].collectAsState()
  val retrievedArtist = currentAudioPresentation?.artist

  val displayArtist =
    remember(
      audiobook?.book?.author,
      currentItem?.artist,
      rawArtist,
      rawArtistAlt,
      rawAlbumArtist,
      rawPerformer,
      retrievedArtist,
    ) {
      sequenceOf(
        audiobook?.book?.author,
        currentItem?.artist,
        rawArtist,
        rawArtistAlt,
        rawAlbumArtist,
        rawPerformer,
        retrievedArtist,
      ).filterNotNull()
        .firstOrNull { it.isNotBlank() } ?: "Unknown Artist"
    }

  val audioPreferences = koinInject<AudioPreferences>()
  val gesturePreferences = koinInject<GesturePreferences>()
  val immersiveArtworkEnabled by audioPreferences.immersiveArtwork.collectAsState()
  val fullArtwork by audioPreferences.fullArtwork.collectAsState()
  val animatedAlbumArtwork by audioPreferences.animatedAlbumArtwork.collectAsState()
  val highQualityArtwork by audioPreferences.highQualityArtwork.collectAsState()
  val artworkQuery =
    rememberArtworkQuery(
      enabled = (animatedAlbumArtwork || highQualityArtwork) && !isAudiobook,
      phase = playbackState.phase,
      generation = playbackState.generation,
      itemTitle = currentItem?.title,
      mediaTitle = mediaTitle,
      artistFallback = displayArtist,
    )
  val motionQuery = artworkQuery?.takeIf { animatedAlbumArtwork }
  // The catalogue's own cover replaces the embedded one whatever its resolution; until it is
  // cached the embedded art shows, and it stays when no catalogue knows the song.
  val highQualityCover = rememberHighQualityArtwork(artworkQuery?.takeIf { highQualityArtwork })
  val albumArtBitmap = highQualityCover ?: embeddedAlbumArt
  val artworkRevision by koinInject<app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository>()
    .cacheRevision
    .collectAsState()
  var activeCoverOverride by remember(artworkRevision) { mutableStateOf<Bitmap?>(null) }
  // A swipe changes the track on release and its card then slides home. Until the new track's
  // own art arrives, that card keeps showing the cover it was dragged in with.
  val swipeHandoff = remember { ArtworkSwipeHandoff() }
  LaunchedEffect(queueState.currentItem?.queueEntryId, albumArtBitmap, currentAudioPresentation) {
    if (swipeHandoff.inFlight && (albumArtBitmap == null || albumArtBitmap === swipeHandoff.outgoingArtwork)) {
      return@LaunchedEffect
    }
    if (albumArtBitmap == null && currentAudioPresentation == null && swipeHandoff.outgoingArtwork != null) {
      return@LaunchedEffect
    }
    activeCoverOverride = null
  }
  val displayAlbumArtBitmap = activeCoverOverride ?: albumArtBitmap
  val appearancePreferences = koinInject<AppearancePreferences>()
  val audioVisualizerStyle by audioPreferences.audioVisualizerStyle.collectAsState()
  val audioWavySeekbar by audioPreferences.audioWavySeekbar.collectAsState()
  val colorScheme = MaterialTheme.colorScheme
  val palette =
    remember(colorScheme) {
      VisualizerPalette(
        background = colorScheme.surface.toArgb(),
        primary = colorScheme.primary.toArgb(),
        secondary = colorScheme.secondary.toArgb(),
        tertiary = colorScheme.tertiary.toArgb(),
      )
    }
  val artworkPalette by produceState(
    initialValue = palette,
    key1 = displayAlbumArtBitmap,
    key2 = palette,
  ) {
    val artwork = displayAlbumArtBitmap
    if (artwork == null) {
      value = palette
    } else {
      value =
        withContext(Dispatchers.Default) {
          runCatching { artworkVisualizerPalette(artwork, palette) }.getOrDefault(palette)
        }
    }
  }

  val isPlaying = paused == false
  val currentDurSec =
    if (preciseDuration > 0f) {
      preciseDuration
    } else if ((duration ?: 0) > 0) {
      duration!!.toFloat()
    } else {
      currentItem?.durationSeconds?.takeIf { it > 0 }?.toFloat() ?: 0f
    }
  val currentVolumePercent by viewModel.currentVolumePercent.collectAsState()
  val showVolumeSlider by audioPreferences.showVolumeSlider.collectAsState()
  val volumeScale = currentVolumePercent / 100f
  val visualizerFeatures = rememberAudioVisualizerFeatures(isPlaying, volumeScale)

  // Hardware buttons, Bluetooth devices and system panels can change STREAM_MUSIC without
  // going through the player's volume callbacks. Keep the visualizer's gain and volume slider
  // synchronized while the player is on screen; nothing draws that gain during background playback.
  LaunchedEffect(viewModel, isPlaying, showVolumeSlider, lifecycleOwner) {
    lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
      viewModel.syncCurrentVolumeState()
      while ((isPlaying || showVolumeSlider) && isActive) {
        kotlinx.coroutines.delay(if (isPlaying) 200L else 400L)
        viewModel.syncCurrentVolumeState()
      }
    }
  }

  val repeatMode = queueState.repeatMode
  val shuffleEnabled = queueState.shuffleEnabled
  val playlistModeEnabled = queueState.isExplicitQueue
  val showVisualizer by viewModel.showVisualizerInAudioPlayer.collectAsState()
  var addToPlaylistDialogOpen by rememberSaveable { mutableStateOf(false) }
  val sheetShown by viewModel.sheetShown.collectAsState()
  val isSheetOpen = sheetShown != Sheets.None || (addToPlaylistDialogOpen && !mediaPath.isNullOrBlank())
  val tvPlayFocusRequester = rememberTvInitialFocusRequester(enabled = !isSheetOpen, requestKey = isSheetOpen)

  AudioSpectrumCaptureEffect(
    enabled =
      isPlaying &&
        inAppSheet?.isVisible != false &&
        !isSheetOpen &&
        (
          (showVisualizer && !showInPlaceLyrics) ||
            (audioWavySeekbar && !isLyricsFullscreen)
        ),
    visualizerOn = showVisualizer,
    features = visualizerFeatures,
  )

  val abLoop by viewModel.abLoopState.collectAsState()
  val abLoopA = abLoop.a
  val abLoopB = abLoop.b

  val playerPreferences = koinInject<PlayerPreferences>()
  val actionHaptics =
    app.gyrolet.mpvrx.ui.utils
      .rememberAppHaptics()
  val coroutineScope = rememberCoroutineScope()

  // The notification's and the widget's heart share this favorite, so a tap on any of them shows here.
  LaunchedEffect(currentItem?.stableId) { currentItem?.let(PlaybackFavorites::showInMusicPlayer) }
  val isCurrentTrackFavorite by remember(currentItem) {
    currentItem?.let { PlaybackFavorites.observe(context, it, playsAsAudio = true) } ?: flowOf(false)
  }.collectAsStateWithLifecycle(initialValue = false)

  val seekbarStyle by appearancePreferences.seekbarStyle.collectAsState()
  val invertDuration by playerPreferences.invertDuration.collectAsState()
  val showChapterIndicators by playerPreferences.showChapterIndicators.collectAsState()
  val chapters by viewModel.playbackChapters.collectAsState()
  val pendingChapterSeekState = viewModel.pendingChapterSeek.collectAsStateWithLifecycle()
  val bookChapterIndex by remember(currentItem?.audiobook, chapters, audiobook?.tracks) {
    derivedStateOf {
      val seconds =
        currentItem?.audiobook?.let { info ->
          audiobook?.positionInBook(info.trackId, (filePosition.value * 1000).toLong())?.div(1000f)
        }
          ?: filePosition.value
      viewModel.resolveChapterIndex(chapters, seconds, pendingChapterSeekState.value)
    }
  }
  val songChapters by viewModel.chapters.collectAsState()
  val songChapterIndex by remember(isAudiobook, songChapters) {
    derivedStateOf {
      if (isAudiobook || songChapters.size < 2) {
        -1
      } else {
        viewModel.resolveChapterIndex(songChapters, filePosition.value, pendingChapterSeekState.value)
      }
    }
  }
  val seekbarChapters =
    remember(chapters, showChapterIndicators) {
      if (showChapterIndicators) chapters.toImmutableList() else persistentListOf()
    }

  LaunchedEffect(audiobook?.book?.id, audiobook?.tracks) {
    viewModel.refreshPlaylistItems(forceMetadata = !isAudiobook)
  }

  val configuration = LocalConfiguration.current
  val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT
  // Orientation-independent, as sw600dp and every other tablet check in the app are: screenWidthDp
  // is the width of the current rotation, so it makes any phone held sideways a tablet.
  val isTablet = configuration.smallestScreenWidthDp >= 600
  val dualPaneForTablet by audioPreferences.dualPaneForTablet.collectAsState()
  val useDualPane =
    isTablet &&
      (dualPaneForTablet || isAudiobook || DeviceFormFactor.isTelevision(context))
  val isPhoneLandscape = !isPortrait && !isTablet && !useDualPane
  val dualPaneLandscape = !isPortrait && useDualPane
  val dualPanePortrait = isPortrait && useDualPane

  LaunchedEffect(useDualPane) {
    if (useDualPane) {
      if (showInPlaceLyrics || restoreInPlaceLyrics) {
        tabletDualPaneTab = 1
        restoreInPlaceLyrics = true
        showInPlaceLyrics = false
      }
    } else {
      if (restoreInPlaceLyrics || tabletDualPaneTab == 1) {
        showInPlaceLyrics = true
        restoreInPlaceLyrics = false
      }
    }
  }

  // Lyrics fullscreen is entered/exited only through the lyrics footer button: auto-entering
  // it after an idle stretch was removed because it hijacked the screen mid-reading.

  val ambientModeEnabled by audioPreferences.audioAmbientMode.collectAsState()

  val ambientColors by produceState<Pair<Color, Color>?>(
    initialValue = null,
    key1 = displayAlbumArtBitmap,
    key2 = ambientModeEnabled,
  ) {
    val artwork = displayAlbumArtBitmap
    if (!ambientModeEnabled || artwork == null) {
      value = null
      return@produceState
    }
    withContext(Dispatchers.Default) {
      runCatching {
        val palette = Palette.from(artwork).maximumColorCount(16).generate()
        // Tint the overlay with the artwork's prevailing colors (dominant/muted), not its most
        // saturated accent: vibrant swatches skew red on covers with a small saturated detail.
        // Lightness is capped so light covers still leave a dark enough backdrop for white text.
        val dominant = palette.dominantSwatch?.rgb ?: 0
        val muted = palette.mutedSwatch?.rgb ?: dominant
        if (dominant == 0 && muted == 0) return@runCatching null

        fun darkened(rgb: Int, maxLightness: Float): Color {
          val hsl = FloatArray(3)
          ColorUtils.colorToHSL(rgb, hsl)
          if (hsl[2] > maxLightness) hsl[2] = maxLightness
          return Color(ColorUtils.HSLToColor(hsl))
        }

        val topColor = darkened(if (dominant != 0) dominant else muted, 0.38f).copy(alpha = 0.50f)
        val bottomColor = darkened(if (muted != 0) muted else dominant, 0.24f).copy(alpha = 0.30f)
        Pair(topColor, bottomColor)
      }.onSuccess { colors ->
        value = colors
      }.onFailure {
        value = null
      }
    }
  }

  val targetTopColor = if (ambientModeEnabled) (ambientColors?.first ?: Color.Transparent) else Color.Transparent
  val targetBottomColor = if (ambientModeEnabled) (ambientColors?.second ?: Color.Transparent) else Color.Transparent

  val animatedAmbientTop: Color by animateColorAsState(
    targetValue = targetTopColor,
    animationSpec = tween(durationMillis = if (AppMotion.playerReducedMotion()) 0 else 800),
    label = "ambient_top_color",
  )

  val animatedAmbientBottom: Color by animateColorAsState(
    targetValue = targetBottomColor,
    animationSpec = tween(durationMillis = if (AppMotion.playerReducedMotion()) 0 else 800),
    label = "ambient_bottom_color",
  )
  val visualizerPalette =
    remember(artworkPalette, targetTopColor, targetBottomColor) {
      val surface = artworkPalette.background
      val topBackdrop =
        ColorUtils.compositeColors(
          targetTopColor.copy(alpha = targetTopColor.alpha * 0.65f).toArgb(),
          ColorUtils.compositeColors(targetTopColor.toArgb(), surface),
        )
      val bottomBackdrop =
        ColorUtils.compositeColors(
          targetBottomColor.copy(alpha = targetBottomColor.alpha * 0.35f).toArgb(),
          ColorUtils.compositeColors(targetBottomColor.toArgb(), surface),
        )
      artworkPalette.withThemeContrast(
        listOf(surface, topBackdrop, bottomBackdrop, ColorUtils.blendARGB(topBackdrop, bottomBackdrop, 0.5f)),
      )
    }
  val edgeToEdgeVisualizer = showVisualizer && (!showInPlaceLyrics || useDualPane)
  // In-place lyrics run flush against the screen edges, so the root padding moves onto
  // the header and the footer instead of boxing the lyrics in.
  val flushInPlaceLyrics = showInPlaceLyrics && isPortrait && !useDualPane
  val controlsSidePadding = if (edgeToEdgeVisualizer || flushInPlaceLyrics) 16.dp else 0.dp
  // The header keeps the side and top padding the root gives up while the lyrics are flush.
  val headerContentPadding =
    if (flushInPlaceLyrics) Modifier.padding(start = 16.dp, top = 6.dp, end = 16.dp) else Modifier
  // Visibility-independent insets keep the layout still while bars re-dispatch on resume.
  val stableInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
  val hasArtwork =
    displayAlbumArtBitmap != null ||
      !currentArtworkUri.isNullOrBlank() ||
      currentAudioPresentation?.motionArtwork != null ||
      currentAudioPresentation?.folderMotionArtworkUri != null ||
      motionQuery != null
  val showImmersiveArtwork =
    !useDualPane && immersiveArtworkEnabled && !showVisualizer && (!showInPlaceLyrics || isPhoneLandscape) && hasArtwork
  val darkMode by appearancePreferences.darkMode.collectAsState()
  val systemDark = isSystemInDarkTheme()
  val useLightHeaderContent = darkMode == DarkMode.Dark || (darkMode == DarkMode.System && systemDark)
  val immersiveHeaderContentColor = if (useLightHeaderContent) Color.White else Color.Black
  val headerShadeColor = if (useLightHeaderContent) Color.Black else Color.White
  val topInset = with(LocalDensity.current) { stableInsets.getTop(this).toDp() }
  val landscapeTopShade =
    remember(isPortrait, useDualPane, topInset, headerShadeColor) {
      if (!isPortrait && !useDualPane && topInset > 0.dp) {
        Modifier.landscapeArtworkVignette(headerShadeColor, topInset)
      } else {
        Modifier
      }
    }
  val immersiveSurfaceTarget =
    if (showImmersiveArtwork) {
      Color(ColorUtils.blendARGB(colorScheme.surface.toArgb(), artworkPalette.primary, 0.10f))
    } else {
      colorScheme.surface
    }
  // Read only while drawing so the fade on each track change does not recompose the whole player.
  val immersiveSurface =
    animateColorAsState(
      targetValue = immersiveSurfaceTarget,
      animationSpec = tween(durationMillis = if (AppMotion.playerReducedMotion()) 0 else 380),
      label = "immersive_artwork_surface",
    )
  val immersiveSurfaceColor = { immersiveSurface.value }
  val animatableOffsetX = remember { Animatable(0f) }
  val dragOffsetX = remember { mutableFloatStateOf(Float.NaN) }
  val swipeArtworkToSeek by audioPreferences.swipeArtworkToSeek.collectAsState()
  // 0 is the normal cover card, 1 the artwork's own shape. Read during layout, so the change of
  // shape after a pinch is animated without recomposing the player on every frame.
  val fullArtworkProgress =
    animateFloatAsState(
      targetValue = if (fullArtwork && !showImmersiveArtwork) 1f else 0f,
      animationSpec =
        if (AppMotion.playerReducedMotion()) {
          snap()
        } else {
          spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        },
      label = "full_artwork",
    )
  // Cropping a card that has the artwork's own shape already shows all of it. Fit only once the
  // card has settled, for motion artwork whose shape differs from the cover's.
  val fullArtworkSettled by remember { derivedStateOf { fullArtworkProgress.value >= 1f } }
  val tapArtworkSideToSeek by audioPreferences.tapArtworkSideToSeek.collectAsState()
  val doubleTapSeekAreaWidth by gesturePreferences.doubleTapSeekAreaWidth.collectAsState()
  val swipeSeekSensitivity by playerPreferences.horizontalSwipeSensitivity.collectAsState()
  var swipeSeekStart by remember { mutableStateOf<Float?>(null) }
  var tapSeekStart by remember { mutableStateOf<Float?>(null) }
  val artworkSeekState by viewModel.seekState.collectAsState()
  LaunchedEffect(artworkSeekState.amount) {
    if (artworkSeekState.amount != 0 && tapSeekStart != null) {
      delay(1_200L)
      tapSeekStart = null
      viewModel.updateSeekAmount(0)
    }
  }
  val currentSwipeOffset = remember { { dragOffsetX.floatValue.takeUnless(Float::isNaN) ?: animatableOffsetX.value } }
  val haptic = rememberAppHaptics()
  LaunchedEffect(queueState.currentItem?.queueEntryId, showImmersiveArtwork, isPortrait) {
    tapSeekStart = null
    if (!swipeHandoff.inFlight && dragOffsetX.floatValue.isNaN()) animatableOffsetX.snapTo(0f)
  }
  val nextItem = remember(queueState) { PlaybackQueueReducer.peekNext(queueState) }
  val prevItem = remember(queueState) { PlaybackQueueReducer.peekPrevious(queueState) }
  // Read by the swipe gesture, which must not restart (and drop a drag in progress) whenever the
  // queue is republished, as it is several times while a new track's metadata and artwork load.
  val latestNextItem by rememberUpdatedState(nextItem)
  val latestPrevItem by rememberUpdatedState(prevItem)
  val latestAlbumArt by rememberUpdatedState(albumArtBitmap)
  val nextCoverBitmap = rememberAudioAlbumArt(nextItem?.originalUri, nextItem?.artworkUri)
  val prevCoverBitmap = rememberAudioAlbumArt(prevItem?.originalUri, prevItem?.artworkUri)
  val swipeNextCoverBitmap by rememberUpdatedState(nextCoverBitmap ?: albumArtBitmap)
  val swipePrevCoverBitmap by rememberUpdatedState(prevCoverBitmap ?: albumArtBitmap)
  val controlsBackdrop = rememberLayerBackdrop()
  val liquidGlassEnabled = liquidGlassActive()
  BoxWithConstraints(
    Modifier
      .fillMaxSize()
      .then(
        if (inAppSheet == null) {
          Modifier.playerSheetAnchor(
            destination = PlayerSheetDestination.FULL,
            mediaId = currentItem?.stableId,
            backgroundColor = immersiveSurfaceTarget,
          )
        } else {
          Modifier
        },
      ).then(modifier),
  ) {
    val immersiveViewportWidthPx = constraints.maxWidth.toFloat()
    val sharedScope = app.gyrolet.mpvrx.ui.player.LocalSharedTransitionScope.current
    val animVisScope = app.gyrolet.mpvrx.ui.player.LocalPlayerAnimatedVisibilityScope.current
    val spatialFadeModifier: @Composable () -> Modifier = { Modifier }
    Box(
      Modifier
        .fillMaxSize()
        .then(if (liquidGlassEnabled) Modifier.layerBackdrop(controlsBackdrop) else Modifier)
        .drawBehind { drawRect(immersiveSurface.value) }
        .drawWithCache {
          if (ambientModeEnabled &&
            (animatedAmbientTop != Color.Transparent || animatedAmbientBottom != Color.Transparent)
          ) {
            val topColor = animatedAmbientTop
            val bottomColor = animatedAmbientBottom
            val radialGradient =
              Brush.radialGradient(
                colors = listOf(topColor, bottomColor, Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * if (showImmersiveArtwork) 0.55f else 0.25f),
                radius = size.width * 1.3f,
              )
            val linearGradient =
              Brush.verticalGradient(
                colors =
                  listOf(
                    topColor.copy(alpha = topColor.alpha * 0.65f),
                    bottomColor.copy(alpha = bottomColor.alpha * 0.35f),
                    Color.Transparent,
                  ),
                startY = if (showImmersiveArtwork) size.height * 0.35f else 0f,
                endY = size.height * if (showImmersiveArtwork) 1f else 0.80f,
              )
            onDrawBehind {
              drawRect(radialGradient)
              drawRect(linearGradient)
            }
          } else {
            onDrawBehind {}
          }
        },
    ) {
      if (showImmersiveArtwork) {
        val transitionArt = activeCoverOverride ?: albumArtBitmap
        ImmersiveArtworkBackground(
          bitmap = transitionArt,
          artworkUrl = currentArtworkUri?.takeUnless { isLocalArtworkSource(currentMediaSource) },
          motionArtwork = currentAudioPresentation?.motionArtwork?.takeIf { activeCoverOverride == null },
          localMotionArtworkUri =
            currentAudioPresentation?.folderMotionArtworkUri?.takeIf {
              activeCoverOverride == null
            },
          remoteMotionQuery = motionQuery?.takeIf { activeCoverOverride == null },
          isPlaying = isPlaying,
          landscape = !isPortrait,
          artworkTopShade = landscapeTopShade,
          swipeOffset = currentSwipeOffset,
          previousBitmap = swipePrevCoverBitmap,
          previousArtworkUrl =
            prevItem?.artworkUri?.takeIf {
              it.isNotBlank() && !isLocalArtworkSource(prevItem.originalUri)
            },
          nextBitmap = swipeNextCoverBitmap,
          nextArtworkUrl =
            nextItem?.artworkUri?.takeIf {
              it.isNotBlank() && !isLocalArtworkSource(nextItem.originalUri)
            },
          hasPrevious = prevItem != null,
          hasNext = nextItem != null,
          inAppSheet = inAppSheet,
        )
      }
      if (isPortrait && showImmersiveArtwork) {
        val protectedHeight = topInset + 54.dp
        val vignetteHeight = protectedHeight + 112.dp
        val fadeStart = protectedHeight / vignetteHeight
        val vignette =
          remember(headerShadeColor, fadeStart) {
            Brush.verticalGradient(
              0f to headerShadeColor.copy(alpha = 0.78f),
              fadeStart to headerShadeColor.copy(alpha = 0.68f),
              (fadeStart + (1f - fadeStart) * 0.5f) to headerShadeColor.copy(alpha = 0.24f),
              1f to Color.Transparent,
            )
          }
        Box(Modifier.fillMaxWidth().height(vignetteHeight).background(vignette))
      } else if (isPortrait && !showVisualizer && !showInPlaceLyrics) {
        val headerFadeHeight = topInset + 144.dp
        Box(
          Modifier
            .fillMaxWidth()
            .height(headerFadeHeight)
            .artworkHeaderVignette(immersiveSurfaceColor, headerFadeHeight),
        )
      }
    }
    val sheetCollapseModifier: @Composable (Boolean) -> Modifier = { enabled ->
      if (inAppSheet != null) {
        // The live sheet moves with the finger, so it tracks the drag itself in window space.
        Modifier.inAppMusicSheetDrag(
          state = inAppSheet,
          collapsing = true,
          enabled = enabled,
        )
      } else {
        Modifier.swipeDownToMiniPlayer(
          mediaId = currentItem?.stableId,
          enabled = enabled,
          onMinimize = viewModel::minimizeToMiniPlayer,
        )
      }
    }
    CompositionLocalProvider(
      LocalKyantPlayerBackdrop provides controlsBackdrop.takeIf { liquidGlassEnabled },
    ) {
      BoxWithConstraints(
      modifier =
        Modifier
          .then(
            sheetCollapseModifier(!isSheetOpen && !showInPlaceLyrics && !isLyricsFullscreen),
          ).fillMaxSize()
          .windowInsetsPadding(
            if (!isPortrait && !useDualPane) {
              WindowInsets(0, 0, 0, 0)
            } else if (edgeToEdgeVisualizer) {
              stableInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            } else {
              stableInsets
            },
          ).padding(
            horizontal =
              if ((!isPortrait && !useDualPane) || edgeToEdgeVisualizer || flushInPlaceLyrics) {
                0.dp
              } else if (useDualPane) {
                if (dualPaneLandscape) 24.dp else 16.dp
              } else {
                16.dp
              },
          ).padding(
            top = if ((!isPortrait && !useDualPane) || edgeToEdgeVisualizer || flushInPlaceLyrics) 0.dp else 6.dp,
            bottom = if (isPortrait || useDualPane) 12.dp else 0.dp,
          ),
    ) {
      val availableHeight =
        maxHeight -
          with(LocalDensity.current) {
            (stableInsets.getTop(this) + stableInsets.getBottom(this)).toDp()
          }
      val isCompactLandscape = !isPortrait && availableHeight < 480.dp
      val isShortLandscape = !isPortrait && availableHeight < 320.dp
      val audioHeaderSize =
        if (isShortLandscape) {
          28.dp
        } else if (isCompactLandscape) {
          36.dp
        } else {
          48.dp
        }
      val musicSeekable by PlaybackSession.propBoolean["seekable"].collectAsStateWithLifecycle()
      val isLiveMedia by viewModel.isLiveMedia.collectAsStateWithLifecycle()
      val bestPartDurationMs = if (currentDurSec.isFinite()) (currentDurSec * 1_000.0).toLong() else 0L
      val canJumpToBestPart =
        currentItem != null && !isLiveMedia &&
          musicSeekable == true && bestPartDurationMs >= BEST_PART_MIN_DURATION_MS &&
          (playbackState.phase == PlaybackPhase.READY || playbackState.phase == PlaybackPhase.BACKGROUND) &&
          (abLoopA == null || abLoopB == null)
      val headerBar = @Composable {
        Box(modifier = Modifier.fillMaxWidth()) {
          val headerNavIcon =
            if (showInPlaceLyrics || isLyricsFullscreen) {
              Icons.RoundedFilled.ArrowBack
            } else {
              Icons.RoundedFilled.ExpandMore
            }
          val headerNavLabel =
            stringResource(
              if (showInPlaceLyrics || isLyricsFullscreen) {
                R.string.back
              } else {
                R.string.ui_close
              },
            )
          val headerNavClick = {
            if (isLyricsFullscreen) {
              isLyricsFullscreen = false
            } else if (showInPlaceLyrics) {
              showInPlaceLyrics = false
            } else {
              onBackPress()
            }
          }
          val headerTint =
            if (showImmersiveArtwork || edgeToEdgeVisualizer) {
              immersiveHeaderContentColor
            } else {
              MaterialTheme.colorScheme.onSurface
            }
          if (liquidGlassEnabled) {
            LiquidIconButton(
              icon = headerNavIcon,
              onClick = headerNavClick,
              title = headerNavLabel,
              tint = headerTint,
              surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f),
              size = audioHeaderSize,
              iconSize = if (showInPlaceLyrics || isLyricsFullscreen) 26.dp else 30.dp,
              modifier = Modifier.align(Alignment.CenterStart),
            )
          } else {
            ReactiveIconButton(
              onClick = headerNavClick,
              modifier = Modifier.align(Alignment.CenterStart).size(audioHeaderSize),
            ) {
              Icon(
                imageVector = headerNavIcon,
                contentDescription = headerNavLabel,
                tint = headerTint,
                modifier = Modifier.size(if (showInPlaceLyrics || isLyricsFullscreen) 28.dp else 32.dp),
              )
            }
          }

          val headerTextColor =
            if (showImmersiveArtwork || edgeToEdgeVisualizer) {
              immersiveHeaderContentColor.copy(alpha = 0.92f)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            }
          val headerTextModifier = Modifier.align(Alignment.Center).padding(horizontal = audioHeaderSize + 4.dp)
          if (isCompactLandscape && audioFormatInfo != null && audioFormatInfo.codecBadge.asset != null) {
            Row(
              modifier = headerTextModifier.clickable { onOpenSheet(Sheets.AudioProperties) },
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              FormatBadge(
                badge = audioFormatInfo.codecBadge,
                logoHeight = 14.dp,
                foreground = headerTextColor,
                darkBackground =
                  if (showImmersiveArtwork || edgeToEdgeVisualizer) {
                    immersiveHeaderContentColor.luminance() >= 0.45f
                  } else {
                    MaterialTheme.colorScheme.surface.luminance() < 0.45f
                  },
              )
              if (audioFormatInfo.quality != AudioQuality.Unknown) {
                Text(
                  text = "· $qualityLabel",
                  style = MaterialTheme.typography.labelSmall,
                  color = headerTextColor,
                  letterSpacing = 1.5.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          } else {
            Text(
              text =
                if (isCompactLandscape && audioFormatInfo != null) {
                  "${audioFormatInfo.codecLabel} · $qualityLabel"
                } else {
                  stringResource(R.string.ui_now_playing)
                },
              style = MaterialTheme.typography.labelSmall,
              color = headerTextColor,
              letterSpacing = 2.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier =
                headerTextModifier.clickable(enabled = isCompactLandscape && audioFormatInfo != null) {
                  onOpenSheet(Sheets.AudioProperties)
                },
            )
          }

          Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (liquidGlassEnabled) {
              LiquidIconButton(
                icon = Icons.RoundedFilled.Info,
                onClick = { onOpenSheet(Sheets.MediaInfo) },
                onLongClick = { if (!isShortLandscape) onOpenSheet(Sheets.AudioProperties) },
                title = stringResource(R.string.ui_media_info),
                tint = headerTint,
                surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f),
                size = audioHeaderSize,
                iconSize = 24.dp,
              )
            } else {
              ReactiveIconButton(
                onClick = { onOpenSheet(Sheets.MediaInfo) },
                onLongClick = if (isShortLandscape) null else ({ onOpenSheet(Sheets.AudioProperties) }),
                onLongClickLabel = stringResource(R.string.audio_information_title),
                modifier = Modifier.size(audioHeaderSize),
              ) {
                Icon(
                  imageVector = Icons.RoundedFilled.Info,
                  contentDescription = stringResource(R.string.ui_media_info),
                  tint = headerTint,
                  modifier = Modifier.size(28.dp),
                )
              }
            }
          }
        }
      }

      @OptIn(ExperimentalFoundationApi::class)
      val centerVisualizerView = @Composable { visualizerModifier: Modifier ->
        BoxWithConstraints(
          modifier =
            visualizerModifier
              .then(if (showVisualizer) Modifier else Modifier.clipToBounds())
              .then(
                if (showVisualizer || (showInPlaceLyrics && !isPhoneLandscape)) {
                  Modifier
                } else {
                  Modifier.audioPlaybackGestures(
                    viewModel,
                    onTap = resetInactivityTimer,
                    onHold = { onOpenSheet(Sheets.VisualizerStyle) },
                    enablePlaybackDoubleTap = false,
                  )
                },
              ),
          contentAlignment = Alignment.Center,
        ) {
          val containerWidthPx = constraints.maxWidth.toFloat()

          if (showInPlaceLyrics && !useDualPane && !isPhoneLandscape) {
            app.gyrolet.mpvrx.ui.player.controls.components.LyricsView(
              viewModel = viewModel,
              modifier = Modifier.fillMaxSize(),
              isLyricsFullscreen = isLyricsFullscreen,
              onTap = resetInactivityTimer,
              onOpenTranslateSheet = { onOpenSheet(Sheets.LyricsTranslate) },
              onToggleLyricsFullscreen = { isLyricsFullscreen = !isLyricsFullscreen },
            )
          } else {
            AnimatedContent(
              targetState = showVisualizer,
              contentAlignment = Alignment.Center,
              transitionSpec = {
                val contentTransform =
                  if (targetState) {
                    (
                      fadeIn(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                        scaleIn(animationSpec = tween(350, easing = FastOutSlowInEasing), initialScale = 0.90f)
                    ).togetherWith(
                      fadeOut(animationSpec = tween(280)) +
                        scaleOut(animationSpec = tween(280), targetScale = 1.06f),
                    )
                  } else {
                    (
                      fadeIn(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                        scaleIn(animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f), initialScale = 0.88f)
                    ).togetherWith(
                      fadeOut(animationSpec = tween(280)) +
                        scaleOut(animationSpec = tween(280), targetScale = 1.06f),
                    )
                  }
                contentTransform.using(SizeTransform(clip = false))
              },
              label = "visualizer_toggle",
              modifier = Modifier.fillMaxSize(),
            ) { isVisualizerActive ->
              if (isVisualizerActive) {
                AudioVisualizerViewport(
                  viewModel = viewModel,
                  style = audioVisualizerStyle,
                  palette = visualizerPalette,
                  isPlaying = isPlaying,
                  isSheetOpen = isSheetOpen,
                  features = visualizerFeatures,
                  onClick = viewModel::toggleAudioVisualizer,
                  onLongClick = { onOpenSheet(Sheets.VisualizerStyle) },
                  modifier = Modifier.fillMaxSize(),
                  landscape = !isPortrait && !useDualPane,
                )
              } else {
                val coverShape =
                  if (isPortrait ||
                    useDualPane
                  ) {
                    RoundedCornerShape(32.dp)
                  } else {
                    androidx.compose.ui.graphics.RectangleShape
                  }
                // Pinched in, a cover takes its own shape instead of being cropped to fill the card.
                val coverSize = { cover: Bitmap? ->
                  Modifier.artworkShape(
                    progress = { fullArtworkProgress.value },
                    ratio = cover.artworkRatio(),
                    square = isPortrait || useDualPane,
                    heightFirst = dualPaneLandscape,
                  )
                }
                val fitCover = isAudiobook || (fullArtworkSettled && !showImmersiveArtwork)
                val coverScale = if (fitCover) ContentScale.Fit else ContentScale.Crop
                val coverTopShade =
                  if (isPortrait) Modifier.artworkHeaderVignette(immersiveSurfaceColor, 120.dp) else Modifier
                val density = LocalDensity.current
                val gap = with(density) { 24.dp.toPx() }
                val swipeWidth = if (showImmersiveArtwork) immersiveViewportWidthPx else containerWidthPx
                val stride = if (showImmersiveArtwork) swipeWidth else swipeWidth + gap
                val swipeAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> =
                  if (AppMotion.playerReducedMotion()) {
                    tween(durationMillis = 0)
                  } else {
                    spring(
                      stiffness = Spring.StiffnessMediumLow,
                      dampingRatio = if (showImmersiveArtwork) 1f else 0.85f,
                    )
                  }

                Box(
                  modifier =
                    Modifier
                      .fillMaxHeight()
                      .fillMaxWidth(
                        if (useDualPane) {
                          (if (dualPanePortrait) 0.92f else 0.88f)
                        } else if (isPortrait) {
                          0.88f
                        } else {
                          1f
                        },
                      ).then(
                        if (!showImmersiveArtwork && hasArtwork) landscapeTopShade else Modifier,
                      ).pointerInput(
                        viewModel,
                        showVisualizer,
                        stride,
                        showImmersiveArtwork,
                        isAudiobook,
                        isPortrait,
                        containerWidthPx,
                        swipeArtworkToSeek,
                        swipeSeekSensitivity,
                      ) {
                        if (showVisualizer || isAudiobook || swipeWidth <= 0f) return@pointerInput
                        if (swipeArtworkToSeek) {
                          var seekTarget = 0f
                          try {
                            detectHorizontalDragGestures(
                              onDragStart = {
                                if (viewModel.preciseDuration.value > 0f) {
                                  seekTarget = viewModel.precisePosition.value.coerceAtLeast(0f)
                                  swipeSeekStart = seekTarget
                                }
                              },
                              onDragEnd = {
                                if (swipeSeekStart != null) viewModel.finishGestureSeek(seekTarget)
                                swipeSeekStart = null
                              },
                              onDragCancel = {
                                if (swipeSeekStart != null) viewModel.finishGestureSeek(seekTarget)
                                swipeSeekStart = null
                              },
                              onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                if (swipeSeekStart != null) {
                                  seekTarget = (seekTarget + dragAmount * swipeSeekSensitivity).coerceAtLeast(0f)
                                  viewModel.gestureSeekTo(seekTarget)
                                }
                              },
                            )
                          } finally {
                            if (swipeSeekStart != null) viewModel.finishGestureSeek(seekTarget)
                            swipeSeekStart = null
                          }
                          return@pointerInput
                        }
                        val velocityTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                        val flingVelocityThreshold = 1000f
                        // Axis-locked: a mostly vertical drag (swipe down to minimise) must not
                        // be read as a track change just because it leans a little sideways.
                        detectAxisLockedHorizontalDragGestures(
                          onDragStart = {
                            velocityTracker.resetTracking()
                            dragOffsetX.floatValue = animatableOffsetX.value
                            coroutineScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                              animatableOffsetX.stop()
                            }
                          },
                          onDragEnd = {
                            val threshold =
                              (if (showImmersiveArtwork && !isPortrait) containerWidthPx else swipeWidth) * 0.3f
                            val dragVal = currentSwipeOffset()
                            val velocityX = velocityTracker.calculateVelocity().x
                            // +1 next, -1 previous, 0 back to rest.
                            val direction =
                              when {
                                (dragVal < -threshold || (dragVal < 0f && velocityX < -flingVelocityThreshold)) &&
                                  latestNextItem != null -> 1
                                (dragVal > threshold || (dragVal > 0f && velocityX > flingVelocityThreshold)) &&
                                  latestPrevItem != null -> -1
                                else -> 0
                              }
                            if (direction == 0) {
                              coroutineScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                animatableOffsetX.snapTo(dragVal)
                                dragOffsetX.floatValue = Float.NaN
                                animatableOffsetX.animateTo(
                                  targetValue = 0f,
                                  animationSpec = swipeAnimationSpec,
                                  initialVelocity = velocityX,
                                )
                              }
                            } else {
                              haptic.pickup()
                              // The track changes the moment the card is let go. It used to change only
                              // once the slide had settled, and the next swipe stopped that slide and
                              // with it the change, leaving the player stuck on the old track.
                              val token = swipeHandoff.begin(latestAlbumArt)
                              activeCoverOverride = if (direction > 0) swipeNextCoverBitmap else swipePrevCoverBitmap
                              coroutineScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                try {
                                  // The card that came in is the current one now; it slides home from
                                  // where it was let go instead of jumping.
                                  animatableOffsetX.snapTo(dragVal + direction * stride)
                                  dragOffsetX.floatValue = Float.NaN
                                  if (direction > 0) {
                                    if (viewModel.hasPlaylistSupport()) {
                                      viewModel.playNext()
                                    } else {
                                      val _ = runCatching { PlaybackSession.command("playlist-next") }
                                    }
                                  } else {
                                    if (viewModel.hasPlaylistSupport()) {
                                      viewModel.playPrevious()
                                    } else {
                                      val _ = runCatching { PlaybackSession.command("playlist-prev") }
                                    }
                                  }
                                  animatableOffsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = swipeAnimationSpec,
                                    initialVelocity = velocityX,
                                  )
                                } finally {
                                  val outgoing = swipeHandoff.outgoingArtwork
                                  if (swipeHandoff.end(token) &&
                                    ((latestAlbumArt != null && latestAlbumArt !== outgoing) ||
                                      (latestAlbumArt == null && currentAudioPresentation != null))
                                  ) {
                                    activeCoverOverride = null
                                  }
                                }
                              }
                            }
                          },
                          onDragCancel = {
                            val dragVal = currentSwipeOffset()
                            coroutineScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                              animatableOffsetX.snapTo(dragVal)
                              dragOffsetX.floatValue = Float.NaN
                              animatableOffsetX.animateTo(0f, swipeAnimationSpec)
                            }
                          },
                          onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val target = currentSwipeOffset() + dragAmount
                            dragOffsetX.floatValue =
                              if (showImmersiveArtwork) {
                                target.coerceIn(
                                  if (latestNextItem != null) -stride else 0f,
                                  if (latestPrevItem != null) stride else 0f,
                                )
                              } else {
                                target
                              }
                          },
                        )
                      }.pointerInput(
                        viewModel,
                        tapArtworkSideToSeek,
                        showVisualizer,
                        isAudiobook,
                        doubleTapSeekAreaWidth,
                      ) {
                        if (!tapArtworkSideToSeek || showVisualizer || isAudiobook || size.width <= 0) {
                          return@pointerInput
                        }
                        // A tap must lose to the slide detector above: anything that moves past
                        // the touch slop (or is held into a long press) is left unconsumed for it,
                        // which either changes the song or swipe-seeks. Only a quick release
                        // inside the slop seeks, by the gesture tap-seek duration, on the same
                        // side areas the video player's tap gestures use.
                        awaitEachGesture {
                          val down = awaitFirstDown(requireUnconsumed = true)
                          val areaFraction = (doubleTapSeekAreaWidth / 100f).coerceIn(0.01f, 0.5f)
                          val isLeftSide = down.position.x < size.width * areaFraction
                          val isRightSide = down.position.x > size.width * (1f - areaFraction)
                          if (!isLeftSide && !isRightSide) return@awaitEachGesture
                          var releasedAsTap = false
                          while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (event.changes.count { it.pressed } > 1) break
                            if ((pointer.position - down.position).getDistance() >
                              viewConfiguration.touchSlop
                            ) {
                              break
                            }
                            if (!pointer.pressed) {
                              releasedAsTap =
                                pointer.uptimeMillis - down.uptimeMillis <
                                  viewConfiguration.longPressTimeoutMillis
                              break
                            }
                          }
                          if (releasedAsTap) {
                            if (tapSeekStart == null) {
                              tapSeekStart = viewModel.precisePosition.value.coerceAtLeast(0f)
                            }
                            haptic.confirm()
                            if (isLeftSide) viewModel.leftSeek() else viewModel.rightSeek()
                          }
                        }
                      }.pointerInput(audioPreferences, showImmersiveArtwork, showVisualizer) {
                        if (showImmersiveArtwork || showVisualizer) return@pointerInput
                        // Pinch in for the whole artwork, out for the square crop. Seen in the
                        // Initial pass, so once two fingers are down their moves are consumed
                        // before the slide and tap detectors above can change the song or seek.
                        awaitEachGesture {
                          awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                          var startSpan = 0f
                          var switched = false
                          while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (startSpan == 0f && pressed.size < 2) continue
                            event.changes.forEach { it.consume() }
                            if (switched || pressed.size < 2) continue
                            val span = (pressed[0].position - pressed[1].position).getDistance()
                            if (startSpan == 0f) {
                              startSpan = span.coerceAtLeast(1f)
                              continue
                            }
                            val zoom = span / startSpan
                            val full =
                              when {
                                zoom < PINCH_FULL_ARTWORK_ZOOM -> true
                                zoom > 1f / PINCH_FULL_ARTWORK_ZOOM -> false
                                else -> continue
                              }
                            switched = true
                            if (audioPreferences.fullArtwork.get() != full) {
                              audioPreferences.fullArtwork.set(full)
                              haptic.confirm()
                            }
                          }
                        }
                      },
                  contentAlignment = Alignment.Center,
                ) {
                  val reducedMotion = AppMotion.playerReducedMotion()
                  // 1. Previous Cover Art Card (Visible when dragging right -> currentSwipeOffset() > 0f)
                  if (!showImmersiveArtwork && prevItem != null) {
                    val prevOffset = { -stride + currentSwipeOffset() }
                    Box(
                      modifier =
                        Modifier
                          .then(coverSize(prevCoverBitmap))
                          .artworkParallaxFrame(
                            prevOffset,
                            stride,
                            reducedMotion,
                            scaleDown = true,
                            visible = { currentSwipeOffset() > 0f },
                          ).clip(coverShape),
                    ) {
                      CoverArtCardImage(
                        bitmap = prevCoverBitmap,
                        artworkUrl =
                          prevItem.artworkUri?.takeIf {
                            it.isNotBlank() && !isLocalArtworkSource(prevItem.originalUri)
                          },
                        contentScale = coverScale,
                        modifier =
                          coverTopShade.artworkParallaxContent(prevOffset, stride, reducedMotion),
                      )
                    }
                  }

                  // 2. Next Cover Art Card (Visible when dragging left -> currentSwipeOffset() < 0f)
                  if (!showImmersiveArtwork && nextItem != null) {
                    val nextOffset = { stride + currentSwipeOffset() }
                    Box(
                      modifier =
                        Modifier
                          .then(coverSize(nextCoverBitmap))
                          .artworkParallaxFrame(
                            nextOffset,
                            stride,
                            reducedMotion,
                            scaleDown = true,
                            visible = { currentSwipeOffset() < 0f },
                          ).clip(coverShape),
                    ) {
                      CoverArtCardImage(
                        bitmap = nextCoverBitmap,
                        artworkUrl =
                          nextItem.artworkUri?.takeIf {
                            it.isNotBlank() && !isLocalArtworkSource(nextItem.originalUri)
                          },
                        contentScale = coverScale,
                        modifier =
                          coverTopShade.artworkParallaxContent(nextOffset, stride, reducedMotion),
                      )
                    }
                  }

                  // 3. Current Cover Art Card
                  val currentOffset = currentSwipeOffset
                  @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
                  val artworkMorphModifier =
                    if (
                      !showImmersiveArtwork &&
                      inAppSheet != null &&
                      inAppSheet.spatialZoomEnabled &&
                      !inAppSheet.openedFromMiniPlayer &&
                      !inAppSheet.collapsingToMiniPlayer &&
                      sharedScope != null &&
                      animVisScope != null
                    ) {
                      with(sharedScope) {
                        Modifier.sharedElement(
                          sharedContentState = rememberSharedContentState("active-player-artwork"),
                          animatedVisibilityScope = animVisScope,
                          boundsTransform = app.gyrolet.mpvrx.ui.player.AmllSharedBoundsTransform,
                        )
                      }
                    } else {
                      Modifier
                    }
                  Box(
                    modifier =
                      Modifier
                        .then(coverSize(activeCoverOverride ?: albumArtBitmap))
                        .then(artworkMorphModifier)
                        .artworkParallaxFrame(currentOffset, stride, reducedMotion, scaleDown = true)
                        .clip(coverShape),
                  ) {
                    Box(Modifier.fillMaxSize()) {
                      if (!showImmersiveArtwork) {
                        val cardTransitionArt = activeCoverOverride ?: albumArtBitmap
                        CoverArtCardImage(
                          bitmap = cardTransitionArt,
                          artworkUrl = currentArtworkUri?.takeUnless { isLocalArtworkSource(currentMediaSource) },
                          contentScale = coverScale,
                          motionArtwork =
                            currentAudioPresentation?.motionArtwork?.takeIf {
                              activeCoverOverride == null
                            },
                          localMotionArtworkUri =
                            currentAudioPresentation?.folderMotionArtworkUri?.takeIf {
                              activeCoverOverride ==
                                null
                            },
                          isPlaying = isPlaying,
                          remoteMotionQuery =
                            motionQuery?.takeIf {
                              activeCoverOverride == null && !showVisualizer && (!showInPlaceLyrics || isPhoneLandscape)
                            },
                          modifier =
                            coverTopShade.artworkParallaxContent(currentOffset, stride, reducedMotion),
                        )
                      }

                      if (isAudioOnly && !isAudiobook && activeCoverOverride == null) {
                        BestPartArtworkBadge(
                          format = audioFormatInfo,
                          viewModel = viewModel,
                          generation = playbackState.generation,
                          durationMs = bestPartDurationMs,
                          enabled = canJumpToBestPart,
                          modifier = Modifier.align(Alignment.BottomEnd),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      @OptIn(ExperimentalFoundationApi::class)
      val trackMetadataView = @Composable {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.Start,
        ) {
          val displayTitle =
            remember(audiobook?.book?.title, lastValidTitle, displayArtist) {
              audiobook?.book?.title ?: cleanSongTitle(lastValidTitle, displayArtist)
            }

          @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
          val titleMorphModifier =
            if (
              inAppSheet != null &&
              inAppSheet.spatialZoomEnabled &&
              !inAppSheet.openedFromMiniPlayer &&
              !inAppSheet.collapsingToMiniPlayer &&
              sharedScope != null &&
              animVisScope != null
            ) {
              with(sharedScope) {
                Modifier
                  .sharedElement(
                    sharedContentState = rememberSharedContentState("active-player-title"),
                    animatedVisibilityScope = animVisScope,
                    boundsTransform = app.gyrolet.mpvrx.ui.player.AmllSharedBoundsTransform,
                  ).skipToLookaheadSize()
              }
            } else {
              Modifier
            }
          @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
          val artistMorphModifier =
            if (
              inAppSheet != null &&
              inAppSheet.spatialZoomEnabled &&
              !inAppSheet.openedFromMiniPlayer &&
              !inAppSheet.collapsingToMiniPlayer &&
              sharedScope != null &&
              animVisScope != null
            ) {
              with(sharedScope) {
                Modifier
                  .sharedElement(
                    sharedContentState = rememberSharedContentState("active-player-artist"),
                    animatedVisibilityScope = animVisScope,
                    boundsTransform = app.gyrolet.mpvrx.ui.player.AmllSharedBoundsTransform,
                  ).skipToLookaheadSize()
              }
            } else {
              Modifier
            }
          @OptIn(ExperimentalTextApi::class)
          val morphT =
            if (inAppSheet != null && !inAppSheet.openedFromMiniPlayer && !inAppSheet.collapsingToMiniPlayer) {
              inAppSheet.expansion.coerceIn(0f, 1f)
            } else {
              1f
            }
          val isTextMorphing = morphT < 0.999f
          val titleMorphFontFamily =
            if (isTextMorphing) {
              val idx = (morphT * (TitleMorphFonts.size - 1)).roundToInt().coerceIn(TitleMorphFonts.indices)
              TitleMorphFonts[idx]
            } else {
              fontFamilyForText(displayTitle)
            }
          val artistMorphFontFamily =
            if (isTextMorphing) {
              val idx = (morphT * (ArtistMorphFonts.size - 1)).roundToInt().coerceIn(ArtistMorphFonts.indices)
              ArtistMorphFonts[idx]
            } else {
              fontFamilyForText(displayArtist)
            }
          val morphedTitleColor =
            if (isTextMorphing) {
              androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.onSurface,
                morphT,
              )
            } else {
              MaterialTheme.colorScheme.onSurface
            }
          val morphedArtistColor =
            if (isTextMorphing) {
              androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                MaterialTheme.colorScheme.onSurfaceVariant,
                morphT,
              )
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            }
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
          ) {
            // 1. Song Title Only
            Text(
              text = displayTitle,
              style =
                (if (isCompactLandscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                  .copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize =
                      if (isShortLandscape) {
                        18.sp
                      } else if (isCompactLandscape) {
                        22.sp
                      } else {
                        MaterialTheme.typography.headlineMedium.fontSize
                      },
                    lineHeight =
                      if (isShortLandscape) {
                        22.sp
                      } else if (isCompactLandscape) {
                        26.sp
                      } else {
                        MaterialTheme.typography.headlineMedium.lineHeight
                      },
                  ),
              fontFamily = titleMorphFontFamily,
              color = morphedTitleColor,
              maxLines = 1,
              minLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier =
                titleMorphModifier.then(
                  if (inAppSheet?.isSettledOpen != false) {
                    Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                  } else {
                    Modifier
                  },
                ),
            )
            Spacer(modifier = Modifier.height(2.dp))

            // 2. Singer / Artist Name
            Text(
              text = displayArtist,
              style =
                (if (isCompactLandscape) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium)
                  .copy(fontWeight = FontWeight.Medium),
              fontFamily = artistMorphFontFamily,
              color = morphedArtistColor,
              maxLines = 1,
              minLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier =
                artistMorphModifier.then(
                  if (inAppSheet?.isSettledOpen != false) {
                    Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                  } else {
                    Modifier
                  },
                ),
            )
          }
          Spacer(modifier = Modifier.height(2.dp))

          // 3. Track Info | A-B Loop Control
          audiobook?.book?.narrator?.takeIf(String::isNotBlank)?.let { narrator ->
            Text(
              text = "${stringResource(R.string.audiobook_narrator)}: $narrator",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
          }
          val playlistInfo = viewModel.getPlaylistInfo()
          val trackText =
            if (isAudiobook && bookChapterIndex >= 0) {
              "${stringResource(R.string.audiobook_chapter_number, bookChapterIndex + 1)} / ${chapters.size}"
            } else if (songChapterIndex >= 0) {
              "${songChapterIndex + 1} / ${songChapters.size} · ${songChapters[songChapterIndex].name}"
            } else if (playlistInfo != null) {
              "Track $playlistInfo"
            } else {
              "Audio Media"
            }

          Row(
            modifier = Modifier.fillMaxWidth().then(spatialFadeModifier()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier =
                Modifier
                  .weight(
                    1f,
                  ).horizontalScroll(rememberScrollState()),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = trackText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                  Modifier.combinedClickable(
                    onClick = { onOpenSheet(Sheets.Chapters) },
                    onLongClick = {
                      if (viewModel.preparePlaybackBookmark()) onOpenSheet(Sheets.BookmarkEditor)
                    },
                  ),
              )
              Text(
                text = "|",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
              )

              // 4. Playback Speed (left of A-B Loop)
              val speedPillBg =
                if (liquidGlassEnabled) {
                  Modifier.audioLiquidGlassSurface(
                    shape = CircleShape,
                    tintColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f),
                    shadowElevation = 4.dp,
                  )
                } else {
                  Modifier
                }
              Surface(
                shape = CircleShape,
                color = Color.Transparent,
                modifier =
                  Modifier
                    .height(30.dp)
                    .then(speedPillBg)
                    .clip(CircleShape)
                    .combinedClickable(
                      enabled = !speedConfigOwned,
                      onClick = { onOpenSheet(Sheets.PlaybackSpeed) },
                      onLongClick = { viewModel.resetPlaybackSpeed() },
                      onLongClickLabel = stringResource(R.string.player_speed_reset),
                    ),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                  modifier = Modifier.padding(horizontal = 10.dp),
                ) {
                  Icon(
                    imageVector = Icons.RoundedFilled.Speed,
                    contentDescription = stringResource(R.string.ui_playback_speed),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (speedConfigOwned) 0.38f else 1f),
                    modifier = Modifier.size(16.dp),
                  )
                  val speedText = String.format("%.2fx", playbackSpeed ?: 1f)
                  Text(
                    text = speedText,
                    style =
                      MaterialTheme.typography.titleSmall
                        .copy(fontWeight = FontWeight.Bold)
                        .withTabularDigits(),
                    color =
                      MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (speedConfigOwned) 0.38f else 1f,
                      ),
                    modifier = Modifier.stableNumericWidth(speedText),
                  )
                }
              }

              AnimatedContent(
                targetState = abLoop.isExpanded,
                transitionSpec = {
                  (fadeIn(animationSpec = tween(200)) + expandHorizontally(animationSpec = tween(250)))
                    .togetherWith(fadeOut(animationSpec = tween(200)) + shrinkHorizontally(animationSpec = tween(250)))
                },
                label = "AudioABLoopExpand",
              ) { expanded ->
                if (expanded) {
                  Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    val loopAColor =
                      when {
                        liquidGlassEnabled && abLoopA != null -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.50f)
                        liquidGlassEnabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f)
                        abLoopA != null -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                      }
                    Surface(
                      shape = CircleShape,
                      color = if (liquidGlassEnabled) Color.Transparent else loopAColor,
                      modifier =
                        Modifier
                          .height(30.dp)
                          .then(
                            if (liquidGlassEnabled) {
                              Modifier.audioLiquidGlassSurface(
                                shape = CircleShape,
                                tintColor = loopAColor,
                                shadowElevation = 4.dp,
                              )
                            } else {
                              Modifier
                            },
                          ).clip(CircleShape)
                          .clickable(onClick = { viewModel.setLoopA() }),
                    ) {
                      Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(
                          text = if (abLoopA != null) formatSec(abLoopA.toLong()) else "A",
                          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                          color =
                            when {
                              liquidGlassEnabled && abLoopA != null -> MaterialTheme.colorScheme.onSurface
                              liquidGlassEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                              abLoopA != null -> MaterialTheme.colorScheme.onPrimaryContainer
                              else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                      }
                    }
                    Surface(
                      shape = CircleShape,
                      color = if (liquidGlassEnabled) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant,
                      modifier =
                        Modifier
                          .size(30.dp)
                          .then(
                            if (liquidGlassEnabled) {
                              Modifier.audioLiquidGlassSurface(
                                shape = CircleShape,
                                tintColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f),
                                shadowElevation = 4.dp,
                              )
                            } else {
                              Modifier
                            },
                          ).clip(CircleShape)
                          .clickable(onClick = {
                            viewModel.clearABLoop()
                            viewModel.toggleABLoopExpanded()
                          }),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(
                          imageVector = Icons.RoundedFilled.Close,
                          contentDescription = "Clear A-B Loop",
                          tint = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    }
                    val loopBColor =
                      when {
                        liquidGlassEnabled && abLoopB != null -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.50f)
                        liquidGlassEnabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f)
                        abLoopB != null -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                      }
                    Surface(
                      shape = CircleShape,
                      color = if (liquidGlassEnabled) Color.Transparent else loopBColor,
                      modifier =
                        Modifier
                          .height(30.dp)
                          .then(
                            if (liquidGlassEnabled) {
                              Modifier.audioLiquidGlassSurface(
                                shape = CircleShape,
                                tintColor = loopBColor,
                                shadowElevation = 4.dp,
                              )
                            } else {
                              Modifier
                            },
                          ).clip(CircleShape)
                          .clickable(onClick = { viewModel.setLoopB() }),
                    ) {
                      Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(
                          text = if (abLoopB != null) formatSec(abLoopB.toLong()) else "B",
                          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                          color =
                            when {
                              liquidGlassEnabled && abLoopB != null -> MaterialTheme.colorScheme.onSurface
                              liquidGlassEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                              abLoopB != null -> MaterialTheme.colorScheme.onPrimaryContainer
                              else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                      }
                    }
                  }
                } else {
                  val abPillColor =
                    when {
                      liquidGlassEnabled && (abLoopA != null || abLoopB != null) -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.50f)
                      liquidGlassEnabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f)
                      abLoopA != null || abLoopB != null -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                      else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f)
                    }
                  Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier =
                      Modifier
                        .then(
                          if (liquidGlassEnabled) {
                            Modifier.audioLiquidGlassSurface(
                              shape = CircleShape,
                              tintColor = abPillColor,
                              shadowElevation = 4.dp,
                            )
                          } else {
                            Modifier
                          },
                        ).clip(CircleShape)
                        .clickable(onClick = viewModel::toggleABLoopExpanded),
                  ) {
                    AbLoopIcon(
                      modifier = Modifier.size(30.dp),
                      tint =
                        when {
                          liquidGlassEnabled && (abLoopA != null || abLoopB != null) -> MaterialTheme.colorScheme.onSurface
                          abLoopA != null || abLoopB != null -> MaterialTheme.colorScheme.primary
                          else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                      isASet = abLoopA != null,
                      isBSet = abLoopB != null,
                    )
                  }
                }
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              ReactiveIconButton(
                onClick = onSwitchToVideo,
                modifier = Modifier.size(if (isCompactLandscape) 32.dp else 40.dp),
              ) {
                Icon(
                  imageVector = PlayerButton.SWITCH_PLAYER_LAYOUT.icon,
                  contentDescription = stringResource(R.string.player_switch_to_video),
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(24.dp),
                )
              }
              // Favorite Button (right before Add to Playlist)
              ReactiveIconButton(
                onClick = {
                  val item = currentItem ?: return@ReactiveIconButton
                  coroutineScope.launch {
                    val favorite =
                      PlaybackFavorites.toggle(context, item, displayTitle, playsAsAudio = true) ?: return@launch
                    actionHaptics.selection(favorite)
                  }
                },
                modifier = Modifier.size(if (isCompactLandscape) 32.dp else 40.dp),
              ) {
                AnimatedIcon(
                  imageVector =
                    if (isCurrentTrackFavorite) {
                      Icons.RoundedFilled.Favorite
                    } else {
                      Icons.RoundedFilled.FavoriteBorder
                    },
                  contentDescription =
                    stringResource(
                      if (isCurrentTrackFavorite) {
                        R.string.generic_remove_from_favorites
                      } else {
                        R.string.notification_add_to_favorites
                      },
                    ),
                  tint = if (isCurrentTrackFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(28.dp),
                  reduceMotion = AppMotion.playerReducedMotion(),
                )
              }

              ReactiveIconButton(
                onClick = { addToPlaylistDialogOpen = true },
                modifier = Modifier.size(40.dp),
              ) {
                Icon(
                  imageVector = Icons.RoundedFilled.PlaylistAdd,
                  contentDescription = stringResource(R.string.ui_add_to_playlist),
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(32.dp),
                )
              }
            }
          }
        }
      }

      val lyricsSourceLineView = @Composable {
        val lyricsState by viewModel.lyricsUiState.collectAsState()
        app.gyrolet.mpvrx.ui.player.controls.components.LyricsSourceLine(
          preferredProvider = lyricsState.preferredProvider,
          onlineProvider = lyricsState.onlineProvider,
          isLoading = lyricsState.isLoading,
          hasSavedEdits =
            lyricsState.hasSavedEdits &&
              lyricsState.selectedSource == app.gyrolet.mpvrx.domain.lyrics.LyricsSourceType.LOCAL,
          onOpenSheet = {
            onOpenSheet(Sheets.LyricsProvider)
            resetInactivityTimer()
          },
        )
      }

      val currentLyricStripView = @Composable {
        val lyricsState by viewModel.lyricsUiState.collectAsState()
        val translationDisplayMode by audioPreferences.lyricsTranslationDisplayMode.collectAsState()
        val activeLyrics = lyricsState.lyrics
        val syncedLines = activeLyrics?.synced
        val precisePosition = viewModel.precisePosition.collectAsStateWithLifecycle()
        val paused by PlaybackSession.propBoolean["pause"].collectAsState()
        val playbackSpeed by PlaybackSession.propFloat["speed"].collectAsState()

        val syncOffsetMs = lyricsState.syncOffsetMs
        val smoothPositionMs =
          rememberSmoothedPositionMs(
            rawPositionMs = { (precisePosition.value * 1000).toLong() + syncOffsetMs },
            isPlaying = paused == false,
            speed = playbackSpeed ?: 1f,
            syncOffsetMs = syncOffsetMs,
          )
        val activeIndex by remember(syncedLines, smoothPositionMs) {
          derivedStateOf {
            if (syncedLines.isNullOrEmpty()) {
              lyricsState.activeLineIndex
            } else {
              app.gyrolet.mpvrx.utils.media.LyricsUtils
                .getActiveLineIndex(syncedLines, smoothPositionMs.value, 0)
            }
          }
        }

        val currentLine = syncedLines?.getOrNull(activeIndex)
        val hasSyncedLyrics = !syncedLines.isNullOrEmpty()
        val isInstrumentalGap =
          hasSyncedLyrics &&
            (
              currentLine == null ||
                currentLine.line.isBlank() ||
                currentLine.line.trim().equals("[instrumental]", ignoreCase = true) ||
                currentLine.line.trim().equals("instrumental", ignoreCase = true)
            )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Start,
          modifier =
            Modifier
              .fillMaxWidth()
              .height(with(LocalDensity.current) { 36.sp.toDp() })
              .clip(RoundedCornerShape(8.dp))
              .clickable {
                val volumeSliderView = @Composable { sliderModifier: Modifier ->
        AudioVolumeSlider(
          volumePercent = currentVolumePercent,
          onVolumePercentChange = { percent ->
            viewModel.changeVolumePercentTo(percent, showUi = false)
          },
          modifier = sliderModifier,
        )
      }

      if (useDualPane) {
                  tabletDualPaneTab = 1
                } else {
                  showInPlaceLyrics = true
                }
                resetInactivityTimer()
              }.padding(horizontal = 4.dp),
        ) {
          Box(
            modifier = Modifier.weight(1f, fill = false),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (lyricsState.isLoading) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
              ) {
                CircularProgressIndicator(
                  modifier = Modifier.size(14.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                val loadingLine =
                  app.gyrolet.mpvrx.ui.player.controls.components.rememberPlaceholderLine(
                    app.gyrolet.mpvrx.ui.player.controls.components.LyricsPlaceholders.LOADING,
                    app.gyrolet.mpvrx.ui.player.controls.components.PLACEHOLDER_ROTATE_MS,
                  )
                Text(
                  text = loadingLine,
                  style =
                    MaterialTheme.typography.titleMedium.copy(
                      fontSize = 18.sp,
                      fontWeight = FontWeight.Bold,
                      fontFamily = fontFamilyForText(loadingLine),
                    ),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.Start,
                )
              }
            } else if (hasSyncedLyrics) {
              if (isInstrumentalGap) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.Start,
                ) {
                  Icon(
                    imageVector = Icons.RoundedFilled.Audiotrack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  // Before the first line it is the intro, which deserves more than a label.
                  val gapLabel =
                    if (activeIndex <= 0) {
                      app.gyrolet.mpvrx.ui.player.controls.components.rememberPlaceholderLine(
                        app.gyrolet.mpvrx.ui.player.controls.components.LyricsPlaceholders.INTRO,
                      )
                    } else {
                      stringResource(R.string.instrumental)
                    }
                  Text(
                    text = gapLabel,
                    style =
                      MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = fontFamilyForText(gapLabel),
                      ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                  )
                }
              } else {
                val rawTrans = currentLine?.translation?.trim()
                val displayText =
                  if (translationDisplayMode == LyricsTranslationDisplayMode.Replace &&
                    !rawTrans.isNullOrBlank()
                  ) {
                    rawTrans
                  } else {
                    currentLine?.line?.trim() ?: ""
                  }

                AnimatedContent(
                  targetState = Triple(currentLine, syncedLines.getOrNull(activeIndex + 1)?.time, displayText),
                  transitionSpec = {
                    (
                      fadeIn(animationSpec = tween(300, easing = FastOutSlowInEasing)) +
                        slideInVertically(animationSpec = tween(300, easing = FastOutSlowInEasing)) { height ->
                          (
                            height *
                              0.4f
                          ).toInt()
                        }
                    ).togetherWith(
                      fadeOut(animationSpec = tween(280, easing = FastOutSlowInEasing)) +
                        slideOutVertically(animationSpec = tween(280, easing = FastOutSlowInEasing)) { height ->
                          -(
                            height *
                              0.4f
                          ).toInt()
                        },
                    ).using(
                      SizeTransform(clip = false),
                    )
                  },
                  label = "currentLyricTransition",
                  contentAlignment = Alignment.CenterStart,
                  modifier = Modifier.fillMaxWidth(),
                ) { (line, nextLineTime, text) ->
                  val estimatedWordAnimation by audioPreferences.lyricsEstimatedWordAnimation.collectAsState()
                  val words =
                    if (line != null && text == line.line.trim()) {
                      line.words?.takeIf { list -> list.any { !it.estimated } || estimatedWordAnimation }
                    } else {
                      null
                    }
                  val scrollState = rememberScrollState()
                  val lyricLayout = remember(line, text) { mutableStateOf<TextLayoutResult?>(null) }
                  val isRtl = text.hasRtlDirection()
                  val lineStartMs = line?.time?.toLong() ?: 0L
                  val lineEndMs = nextLineTime?.toLong()?.takeIf { it > lineStartMs } ?: (lineStartMs + 8_000L)
                  val sweepEndMs =
                    if (!words.isNullOrEmpty()) {
                      lyricWordEndTime(
                        words,
                        words.lastIndex,
                        line?.endTime?.toLong(),
                        nextLineTime?.toLong()?.coerceAtMost(lineStartMs + 8_000L),
                      )
                    } else {
                      lineEndMs
                    }
                  val spans =
                    remember(text, words, sweepEndMs) {
                      lyricWordSpans(text, words.orEmpty(), sweepEndMs)
                    }

                  LaunchedEffect(line, nextLineTime, text, scrollState, spans, isRtl) {
                    snapshotFlow {
                      val maxScroll = scrollState.maxValue
                      val viewportWidth = scrollState.viewportSize
                      if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE || viewportWidth <= 0) {
                        0
                      } else {
                        val positionMs = smoothPositionMs.value
                        val highlightPosition =
                          if (!words.isNullOrEmpty()) {
                            val layout = lyricLayout.value
                            if (layout == null || spans.isEmpty()) {
                              0f
                            } else {
                              val head = lyricCharacterPosition(text.length, spans, positionMs)
                              val x = lyricSweepX(layout, head, isRtl)
                              if (isRtl) layout.size.width - x else x
                            }
                          } else {
                            val progress =
                              ((positionMs - lineStartMs).toFloat() / (lineEndMs - lineStartMs))
                                .coerceIn(0f, 1f)
                            (maxScroll.toFloat() + viewportWidth) * progress
                          }
                        (highlightPosition - viewportWidth * 0.65f).roundToInt().coerceIn(0, maxScroll)
                      }
                    }.collect { offset ->
                      scrollState.scrollTo(offset)
                    }
                  }

                  if (!words.isNullOrEmpty()) {
                    val activeColor = MaterialTheme.colorScheme.onSurface
                    val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
                    CompositionLocalProvider(
                      LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                      SweepingLyricText(
                        text = text,
                        words = words,
                        endTimeMs = sweepEndMs,
                        positionMs = smoothPositionMs,
                        activeColor = activeColor,
                        inactiveColor = inactiveColor,
                        fontSize = 19.sp,
                        textAlign = TextAlign.Start,
                        modifier =
                          Modifier
                            .fillMaxWidth()
                            .horizontalScroll(scrollState, enabled = false),
                        maxLines = 1,
                        softWrap = false,
                        onTextLayout = { lyricLayout.value = it },
                      )
                    }
                  } else {
                    Text(
                      text = text,
                      modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState, enabled = false),
                      style =
                        MaterialTheme.typography.titleMedium.copy(
                          fontSize = 19.sp,
                          fontWeight = FontWeight.ExtraBold,
                          fontFamily = fontFamilyForText(text),
                        ),
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      softWrap = false,
                      overflow = TextOverflow.Clip,
                      textAlign = TextAlign.Start,
                    )
                  }
                }
              }
            } else if (!activeLyrics?.plain.isNullOrEmpty()) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
              ) {
                Icon(
                  imageVector = Icons.RoundedFilled.Audiotrack,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = stringResource(R.string.player_lyrics_title),
                  style =
                    MaterialTheme.typography.titleMedium.copy(
                      fontSize = 18.sp,
                      fontWeight = FontWeight.Bold,
                      fontFamily = fontFamilyForText(stringResource(R.string.player_lyrics_title)),
                    ),
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.Start,
                )
              }
            } else {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
              ) {
                Icon(
                  imageVector = Icons.RoundedFilled.Lyrics,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                val emptyLine =
                  if (isAudiobook) {
                    stringResource(R.string.audiobook_no_text)
                  } else {
                    app.gyrolet.mpvrx.ui.player.controls.components.rememberPlaceholderLine(
                      app.gyrolet.mpvrx.ui.player.controls.components.LyricsPlaceholders.EMPTY,
                    )
                  }
                Text(
                  text = emptyLine,
                  style =
                    MaterialTheme.typography.titleMedium.copy(
                      fontSize = 18.sp,
                      fontWeight = FontWeight.Normal,
                      fontFamily = fontFamilyForText(emptyLine),
                    ),
                  color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.Start,
                )
              }
            }
          }

          Spacer(Modifier.width(6.dp))
          Icon(
            imageVector = Icons.RoundedFilled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp),
          )
        }
      }

      val seekbarView = @Composable {
        val position by PlaybackSession.propInt["time-pos"].collectAsStateWithLifecycle()
        val remaining by PlaybackSession.propFloat["playtime-remaining"].collectAsState()
        val precisePosition by viewModel.precisePosition.collectAsStateWithLifecycle()
        val currentPosSec = if (precisePosition > 0f) precisePosition else position?.toFloat() ?: 0f
        val isPaused = paused ?: false
        val bookOffset = currentItem?.audiobook?.let { audiobook?.positionInBook(it.trackId, 0) }?.div(1000f) ?: 0f
        val timelinePosition =
          if (audiobook !=
            null
          ) {
            (bookOffset + currentPosSec).coerceIn(0f, audiobook.durationMs / 1000f)
          } else {
            currentPosSec
          }
        val timelineDuration = audiobook?.durationMs?.div(1000f) ?: currentDurSec
        val effectiveRemaining =
          if (audiobook !=
            null
          ) {
            (timelineDuration - timelinePosition).coerceAtLeast(0f) / (playbackSpeed ?: 1f).coerceAtLeast(0.1f)
          } else {
            (remaining ?: 0f).takeIf { it > 0f }
              ?: (currentDurSec - currentPosSec).coerceAtLeast(0f)
          }

        androidx.compose.runtime.key(audiobook?.book?.id ?: currentItem?.stableId) {
          SeekbarWithTimers(
            isLive = isLiveMedia,
            position = timelinePosition,
            committedPosition = timelinePosition,
            duration = timelineDuration.coerceAtLeast(1f),
            remaining = effectiveRemaining,
            onValueChange = { value -> if (!isAudiobook) viewModel.scrubTo(value) },
            onValueChangeFinished = viewModel::seekAudioTo,
            timersInverted = Pair(false, invertDuration),
            durationTimerOnCLick = { playerPreferences.invertDuration.set(!invertDuration) },
            positionTimerOnClick = {},
            chapters = seekbarChapters,
            skipSegments = persistentListOf(),
            paused = isPaused,
            seekbarStyle = seekbarStyle,
            showWavyVisualizer = audioWavySeekbar,
            waveFeatures = if (audioWavySeekbar) visualizerFeatures else null,
            wavePalette = visualizerPalette,
            waveSheetOpen = isSheetOpen,
            loopStart = abLoopA?.toFloat()?.plus(bookOffset),
            loopEnd = abLoopB?.toFloat()?.plus(bookOffset),
            isPortrait = !isCompactLandscape,
            applyHorizontalPadding = false,
            centerContent = {
              Box(Modifier.height(28.dp).widthIn(max = 200.dp), contentAlignment = Alignment.Center) {
                audioFormatInfo?.let { format ->
                  val chipShape = RoundedCornerShape(8.dp)
                  val pillBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                  val pillFg =
                    if (liquidGlassEnabled) {
                      MaterialTheme.colorScheme.onSurface
                    } else {
                      MaterialTheme.colorScheme.onSecondaryContainer
                    }
                  Surface(
                    shape = chipShape,
                    color = if (liquidGlassEnabled) Color.Transparent else pillBg,
                    modifier =
                      Modifier
                        .then(
                          if (liquidGlassEnabled) {
                            Modifier.audioLiquidGlassSurface(
                              shape = chipShape,
                              tintColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f),
                              shadowElevation = 4.dp,
                            )
                          } else {
                            Modifier
                          },
                        ).combinedClickable(
                        // Tap flips the chip between the plain codec text and the full details;
                        // the audio information panel is the long press.
                        onClick = { showAudioFormatDetails = !showAudioFormatDetails },
                        onClickLabel = stringResource(R.string.audio_info_toggle_chip_details),
                        onLongClick = { onOpenSheet(Sheets.AudioProperties) },
                        onLongClickLabel = stringResource(R.string.audio_information_title),
                      ),
                  ) {
                    Text(
                      text =
                        when {
                          showAudioFormatDetails -> format.details(qualityLabel)
                          format.quality == AudioQuality.Unknown -> format.codecLabel
                          else -> "${format.codecLabel} · $qualityLabel"
                        },
                      style =
                        MaterialTheme.typography.labelSmall.copy(
                          fontWeight = FontWeight.Bold,
                          fontSize = 10.sp,
                          letterSpacing = 0.8.sp,
                        ),
                      color = pillFg,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            },
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      val playbackControlsRow = @Composable {
        val seekable by PlaybackSession.propBoolean["seekable"].collectAsStateWithLifecycle()
        val canSeek = seekable == true && playbackState.phase in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND)
        // The first track has no previous and the last no next, unless Repeat All wraps the queue
        // (in shuffle, first and last follow the shuffle order). Matches the artwork swipe and the
        // video player, which already stop at the ends.
        val prevEnabled =
          if (isAudiobook) bookChapterIndex >= 0 else songChapterIndex >= 0 || playlistModeEnabled && prevItem != null
        val nextEnabled =
          if (isAudiobook) {
            bookChapterIndex >= 0 && bookChapterIndex < chapters.lastIndex
          } else {
            songChapterIndex in 0 until songChapters.lastIndex || playlistModeEnabled && nextItem != null
          }
        val sideSize =
          when {
            isShortLandscape -> 42.dp
            isCompactLandscape -> 48.dp
            isAudiobook -> 48.dp
            isPortrait || useDualPane -> 64.dp
            else -> 56.dp
          }
        val playHeight =
          when {
            isShortLandscape -> 44.dp
            isCompactLandscape -> 52.dp
            isPortrait || useDualPane -> 72.dp
            else -> 60.dp
          }
        val sideIconSize = if (isCompactLandscape || isAudiobook) 24.dp else 30.dp
        val controlSpacing = if (isCompactLandscape || isAudiobook) 10.dp else 12.dp
        val controlPadding = if (isPortrait || useDualPane) 8.dp else 0.dp
        val halfWidth = !isPortrait && !isAudiobook
        val sideHeight = if (isAudiobook) sideSize else playHeight
        val sideWeight = if (isCompactLandscape || isShortLandscape) 56f else 68f
        val playWeight = if (isCompactLandscape || isShortLandscape) 80f else 104f
        val reducedMotion = AppMotion.playerReducedMotion()
        val prevInteractionSource = remember { MutableInteractionSource() }
        val playInteractionSource = remember { MutableInteractionSource() }
        val nextInteractionSource = remember { MutableInteractionSource() }
        val prevPressed by prevInteractionSource.collectIsPressedAsState()
        val playPressed by playInteractionSource.collectIsPressedAsState()
        val nextPressed by nextInteractionSource.collectIsPressedAsState()
        val squishRatio = 0.15f
        val targetPrevWeight =
          when {
            isAudiobook -> 1f
            prevPressed && prevEnabled -> sideWeight * (1f + squishRatio)
            playPressed -> sideWeight - (playWeight * squishRatio * 0.5f)
            else -> sideWeight
          }
        val targetPlayWeight =
          when {
            isAudiobook -> 1f
            playPressed -> playWeight * (1f + squishRatio)
            prevPressed && prevEnabled -> playWeight - (sideWeight * squishRatio)
            nextPressed && nextEnabled -> playWeight - (sideWeight * squishRatio)
            else -> playWeight
          }
        val targetNextWeight =
          when {
            isAudiobook -> 1f
            nextPressed && nextEnabled -> sideWeight * (1f + squishRatio)
            playPressed -> sideWeight - (playWeight * squishRatio * 0.5f)
            else -> sideWeight
          }
        val squishSpec: androidx.compose.animation.core.AnimationSpec<Float> =
          if (reducedMotion) {
            androidx.compose.animation.core
              .snap()
          } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
          }
        val animatedPrevWeight by animateFloatAsState(
          targetValue = targetPrevWeight,
          animationSpec = squishSpec,
          label = "prevSquishWeight",
        )
        val animatedPlayWeight by animateFloatAsState(
          targetValue = targetPlayWeight,
          animationSpec = squishSpec,
          label = "playSquishWeight",
        )
        val animatedNextWeight by animateFloatAsState(
          targetValue = targetNextWeight,
          animationSpec = squishSpec,
          label = "nextSquishWeight",
        )
        Row(
          modifier =
            Modifier
              .then(
                // Preserve usable touch targets when a narrow pane cannot fit the half-width row.
                if (halfWidth) {
                  Modifier.widthIn(min = maxOf(sideSize, 48.dp) * 2 + 48.dp + controlSpacing * 2 + controlPadding * 2)
                } else {
                  Modifier
                },
              ).fillMaxWidth(if (halfWidth) 0.5f else 1f)
              .padding(horizontal = controlPadding),
          horizontalArrangement = Arrangement.spacedBy(controlSpacing),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ExpressiveTransportSideButton(
            onClick = {
              viewModel.handleMediaPrevious(isAudiobook)
              actionHaptics.confirm()
            },
            enabled = prevEnabled,
            size = sideHeight,
            width = if (isAudiobook) sideSize else null,
            interactionSource = prevInteractionSource,
            pressedScale = if (isAudiobook) 0.90f else 0.98f,
            modifier = if (isAudiobook) Modifier else Modifier.weight(animatedPrevWeight.coerceAtLeast(1f)),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.SkipPrevious,
              contentDescription = if (isAudiobook) stringResource(R.string.audiobook_previous_chapter) else null,
              tint =
                (if (liquidGlassEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer).copy(
                  alpha = if (prevEnabled) 1f else 0.38f,
                ),
              modifier = Modifier.size(sideIconSize),
            )
          }
          if (isAudiobook) {
            AudioSeekButton(forward = false, seconds = 30, enabled = canSeek, modifier = Modifier.size(sideSize)) {
              viewModel.seekBy(-30)
              actionHaptics.confirm()
            }
          }
          ExpressivePlayPauseButton(
            isPlaying = isPlaying,
            height = playHeight,
            compact = isCompactLandscape || isShortLandscape,
            interactionSource = playInteractionSource,
            pressedScale = if (isAudiobook) 0.94f else 0.98f,
            onClick = {
              viewModel.handleMediaPlayPause()
              actionHaptics.confirm()
            },
            modifier =
              Modifier
                .weight(if (isAudiobook) 1f else animatedPlayWeight.coerceAtLeast(1f))
                .tvInitialFocus(tvPlayFocusRequester),
          ) {
            AnimatedIcon(
              imageVector = if (isPlaying) Icons.RoundedFilled.Pause else Icons.RoundedFilled.PlayArrow,
              contentDescription = stringResource(if (isPlaying) R.string.audiobook_pause else R.string.ui_play),
              tint = if (liquidGlassEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(if (isPortrait || useDualPane) 34.dp else 28.dp),
              reduceMotion = AppMotion.playerReducedMotion(),
            )
          }
          if (isAudiobook) {
            AudioSeekButton(forward = true, seconds = 30, enabled = canSeek, modifier = Modifier.size(sideSize)) {
              viewModel.seekBy(30)
              actionHaptics.confirm()
            }
          }
          ExpressiveTransportSideButton(
            onClick = {
              viewModel.handleMediaNext(isAudiobook)
              actionHaptics.confirm()
            },
            enabled = nextEnabled,
            size = sideHeight,
            width = if (isAudiobook) sideSize else null,
            interactionSource = nextInteractionSource,
            pressedScale = if (isAudiobook) 0.90f else 0.98f,
            modifier = if (isAudiobook) Modifier else Modifier.weight(animatedNextWeight.coerceAtLeast(1f)),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.SkipNext,
              contentDescription = if (isAudiobook) stringResource(R.string.audiobook_next_chapter) else null,
              tint =
                (if (liquidGlassEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer).copy(
                  alpha = if (nextEnabled) 1f else 0.38f,
                ),
              modifier = Modifier.size(sideIconSize),
            )
          }
        }
      }

      val bottomActionRow = @Composable {
        val timer by app.gyrolet.mpvrx.ui.player.AudiobookPlayback.timer
          .collectAsStateWithLifecycle()
        val equalizerEnabled by audioPreferences.equalizerEnabled.collectAsState()
        val showPlaylistButton = !useDualPane
        val isQueueActive = showPlaylistButton && sheetShown == Sheets.Playlist
        val barHeight =
          if (isShortLandscape) {
            38.dp
          } else if (isCompactLandscape) {
            42.dp
          } else {
            50.dp
          }
        val centerCount = if (isAudiobook) 3 else 4
        BoxWithConstraints(Modifier.fillMaxWidth()) {
          val endCount = if (showPlaylistButton) 2 else 1
          val endWidth = minOf(barHeight, maxWidth * 0.15f)
          val outerSpacing = if (maxWidth < 280.dp) 4.dp else 8.dp
          val centerSpacing = if (maxWidth < 320.dp) 2.dp else 4.dp
          val centerWidth = (maxWidth - (endWidth + outerSpacing) * endCount.toFloat()).coerceAtLeast(0.dp)
          val centerCellWidth =
            ((centerWidth - centerSpacing * (centerCount - 1).toFloat()) / centerCount.toFloat()).coerceAtLeast(0.dp)
          val iconSize = minOf(if (isCompactLandscape) 20.dp else 22.dp, centerCellWidth * 0.72f)
          val endIconSize = minOf(if (isCompactLandscape) 20.dp else 22.dp, endWidth * 0.72f)
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(outerSpacing),
          ) {
            ExpressiveTransportSideButton(
              onClick = {
                onOpenSheet(Sheets.Equalizer)
                actionHaptics.confirm()
              },
              size = barHeight,
              modifier = Modifier.width(endWidth),
              enabled = !audioFiltersConfigOwned,
              active = equalizerEnabled && !audioFiltersConfigOwned,
            ) {
              Icon(
                imageVector = Icons.RoundedFilled.Equalizer,
                contentDescription = stringResource(R.string.btn_label_equalizer),
                tint =
                  when {
                    audioFiltersConfigOwned -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    liquidGlassEnabled -> MaterialTheme.colorScheme.onSurface
                    equalizerEnabled -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                  },
                modifier = Modifier.size(endIconSize),
              )
            }
            Row(
              modifier = Modifier.weight(1f).height(barHeight),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(centerSpacing),
            ) {
              if (isAudiobook) {
                ExpressiveConnectedBarButton(
                  index = 0,
                  itemCount = centerCount,
                  height = barHeight,
                  selected = false,
                  onClick = {
                    onOpenSheet(Sheets.AudiobookRewind)
                    actionHaptics.confirm()
                  },
                ) { tint ->
                  Icon(
                    Icons.RoundedFilled.Replay,
                    contentDescription = stringResource(R.string.audiobook_smart_rewind),
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                  )
                }
                ExpressiveConnectedBarButton(
                  index = 1,
                  itemCount = centerCount,
                  height = barHeight,
                  selected = timer != null,
                  onClick = {
                    onOpenSheet(Sheets.AudiobookSleepTimer)
                    actionHaptics.confirm()
                  },
                ) { tint ->
                  Icon(
                    Icons.RoundedFilled.Timer,
                    contentDescription = stringResource(R.string.audiobook_sleep_timer),
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                  )
                }
              } else {
                ExpressiveConnectedBarButton(
                  index = 0,
                  itemCount = centerCount,
                  height = barHeight,
                  selected = shuffleEnabled,
                  enabled = playlistModeEnabled,
                  onClick = {
                    viewModel.toggleShuffle()
                    actionHaptics.selection(!shuffleEnabled)
                  },
                ) { tint ->
                  AnimatedIcon(
                    imageVector = if (shuffleEnabled) Icons.RoundedFilled.ShuffleOn else Icons.RoundedFilled.Shuffle,
                    contentDescription = stringResource(R.string.btn_label_shuffle),
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                    reduceMotion = AppMotion.playerReducedMotion(),
                  )
                }
                ExpressiveConnectedBarButton(
                  index = 1,
                  itemCount = centerCount,
                  height = barHeight,
                  selected = repeatMode != RepeatMode.OFF,
                  onClick = {
                    viewModel.cycleRepeatMode()
                    actionHaptics.confirm()
                  },
                ) { tint ->
                  AnimatedIcon(
                    imageVector =
                      when (repeatMode) {
                        RepeatMode.OFF -> Icons.RoundedFilled.Repeat
                        RepeatMode.ONE -> Icons.RoundedFilled.RepeatOne
                        RepeatMode.ALL -> Icons.RoundedFilled.RepeatOn
                      },
                    contentDescription = stringResource(R.string.btn_label_repeat_mode),
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                    reduceMotion = AppMotion.playerReducedMotion(),
                  )
                }
              }
              val isLyricsFlipBack = showInPlaceLyrics && !useDualPane
              ExpressiveConnectedBarButton(
                index = 2,
                itemCount = centerCount,
                height = barHeight,
                selected = showVisualizer && !isLyricsFlipBack,
                onClick = {
                  if (isLyricsFlipBack) {
                    showInPlaceLyrics = false
                    actionHaptics.selection(true)
                  } else if (viewModel.toggleAudioVisualizer()) {
                    actionHaptics.selection(!showVisualizer)
                  }
                },
                onLongClick = { onOpenSheet(Sheets.VisualizerStyle) },
                onLongClickLabel = stringResource(R.string.pref_audio_visualizer_style_title),
              ) { tint ->
                AnimatedIcon(
                  imageVector =
                    when {
                      isLyricsFlipBack && showVisualizer -> Icons.RoundedFilled.Flip
                      isLyricsFlipBack -> Icons.RoundedFilled.Image
                      showVisualizer -> Icons.RoundedFilled.AutoAwesome
                      else -> Icons.RoundedFilled.Audiotrack
                    },
                  contentDescription =
                    stringResource(
                      if (isLyricsFlipBack) {
                        if (showVisualizer) R.string.audio_footer_show_visualizer else R.string.audio_footer_show_artwork
                      } else if (showVisualizer) {
                        R.string.audio_footer_show_artwork
                      } else {
                        R.string.audio_footer_show_visualizer
                      },
                    ),
                  tint = tint,
                  modifier = Modifier.size(iconSize),
                  reduceMotion = AppMotion.playerReducedMotion(),
                )
              }
              if (!isAudiobook) {
                ExpressiveConnectedBarButton(
                  index = 3,
                  itemCount = centerCount,
                  height = barHeight,
                  selected = sheetShown == Sheets.AudioOutput,
                  onClick = {
                    onOpenSheet(Sheets.AudioOutput)
                    actionHaptics.confirm()
                  },
                ) { tint ->
                  AudioOutputGlyph(
                    label = stringResource(R.string.pref_audio_output_title),
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                  )
                }
              }
            }
            if (showPlaylistButton) {
              ExpressiveTransportSideButton(
                size = barHeight,
                modifier = Modifier.width(endWidth),
                active = isQueueActive,
                onClick = {
                  onOpenSheet(Sheets.Playlist)
                  actionHaptics.confirm()
                },
              ) {
                Icon(
                  Icons.RoundedFilled.QueueMusic,
                  contentDescription =
                    stringResource(
                      if (isAudiobook) R.string.audiobook_chapters else R.string.player_up_next_title,
                    ),
                  tint =
                    when {
                      liquidGlassEnabled -> MaterialTheme.colorScheme.onSurface
                      isQueueActive -> MaterialTheme.colorScheme.onPrimaryContainer
                      else -> MaterialTheme.colorScheme.onSecondaryContainer
                    },
                  modifier = Modifier.size(endIconSize),
                )
              }
            }
          }
        }
      }

      val volumeSliderView = @Composable { sliderModifier: Modifier ->
        AudioVolumeSlider(
          volumePercent = currentVolumePercent,
          onVolumePercentChange = { percent ->
            viewModel.changeVolumePercentTo(percent, showUi = false)
          },
          modifier = sliderModifier,
        )
      }

      if (useDualPane) {
        Row(
          modifier = Modifier.fillMaxSize(),
          horizontalArrangement = Arrangement.spacedBy(if (dualPaneLandscape) 24.dp else 16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier =
              Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            if (edgeToEdgeVisualizer) {
              Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                centerVisualizerView(Modifier.fillMaxSize())
                Column(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .windowInsetsPadding(stableInsets.only(WindowInsetsSides.Top))
                      .padding(horizontal = controlsSidePadding)
                      .padding(top = 6.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  headerBar()
                }
              }
            } else {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = controlsSidePadding),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                headerBar()
                Spacer(modifier = Modifier.height(6.dp))
              }
              centerVisualizerView(
                Modifier
                  .weight(1f)
                  .fillMaxWidth()
                  .padding(
                    vertical = if (dualPanePortrait) 16.dp else 8.dp,
                    horizontal = if (dualPanePortrait) 8.dp else 16.dp,
                  ),
              )
            }
            Column(
              modifier = Modifier.padding(horizontal = controlsSidePadding),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Spacer(modifier = Modifier.height(4.dp))
              trackMetadataView()
              if (tabletDualPaneTab != 1) {
                Spacer(modifier = Modifier.height(4.dp))
                currentLyricStripView()
                Spacer(modifier = Modifier.height(4.dp))
              } else {
                Spacer(modifier = Modifier.height(4.dp))
                lyricsSourceLineView()
                Spacer(modifier = Modifier.height(4.dp))
              }
              seekbarView()
              Spacer(modifier = Modifier.height(if (dualPanePortrait) 18.dp else 12.dp))
              playbackControlsRow()
              if (showVolumeSlider) {
                Spacer(modifier = Modifier.height(if (dualPanePortrait) 8.dp else 4.dp))
                volumeSliderView(Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(if (dualPanePortrait) 10.dp else 6.dp))
              } else {
                Spacer(modifier = Modifier.height(if (dualPanePortrait) 18.dp else 14.dp))
              }
              bottomActionRow()
            }
          }

          val sidePanelShape = RoundedCornerShape(24.dp)
          Surface(
            modifier =
              Modifier
                .weight(if (dualPaneLandscape) 1.1f else 1f)
                .fillMaxHeight()
                .padding(end = if (dualPaneLandscape) 16.dp else 12.dp)
                .then(
                  if (edgeToEdgeVisualizer) {
                    Modifier.windowInsetsPadding(stableInsets.only(WindowInsetsSides.Top)).padding(top = 6.dp)
                  } else {
                    Modifier
                  },
                ).clip(sidePanelShape),
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f),
            shape = sidePanelShape,
          ) {
            DualPaneSidePanel(
              viewModel = viewModel,
              playlist = filteredPlaylist,
              selectedTab = tabletDualPaneTab,
              onTabSelected = { tabletDualPaneTab = it },
              onOpenSleepTimer = {
                onOpenSheet(Sheets.MusicSleepTimer)
                actionHaptics.confirm()
              },
              onOpenTranslateSheet = { onOpenSheet(Sheets.LyricsTranslate) },
            )
          }
        }
      } else if (isPortrait) {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .clickable(
                enabled = showInPlaceLyrics,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
              ) { resetInactivityTimer() },
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          if (edgeToEdgeVisualizer) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
              centerVisualizerView(Modifier.fillMaxSize())
              Column(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(stableInsets.only(WindowInsetsSides.Top))
                    .padding(horizontal = controlsSidePadding)
                    .padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                headerBar()
              }
            }
          } else {
            androidx.compose.animation.AnimatedVisibility(
              visible = !isLyricsFullscreen,
              enter =
                fadeIn(animationSpec = tween(300)) +
                  androidx.compose.animation.expandVertically(animationSpec = tween(300)),
              exit =
                fadeOut(animationSpec = tween(300)) +
                  androidx.compose.animation.shrinkVertically(animationSpec = tween(300)),
            ) {
              Column(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .then(headerContentPadding)
                    .then(spatialFadeModifier())
                    .then(
                      if (showInPlaceLyrics) {
                        sheetCollapseModifier(!isSheetOpen && !isLyricsFullscreen)
                      } else {
                        Modifier
                      },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                headerBar()
                if (!showInPlaceLyrics) Spacer(modifier = Modifier.height(16.dp))
              }
            }

            centerVisualizerView(Modifier.weight(1f).fillMaxWidth())
          }

          androidx.compose.animation.AnimatedVisibility(
            visible = !isLyricsFullscreen,
            enter =
              fadeIn(animationSpec = tween(300)) +
                androidx.compose.animation.expandVertically(animationSpec = tween(300)),
            exit =
              fadeOut(animationSpec = tween(300)) +
                androidx.compose.animation.shrinkVertically(animationSpec = tween(300)),
          ) {
            Column(
              modifier =
                Modifier
                  .then(sheetCollapseModifier(!isSheetOpen && !isLyricsFullscreen))
                  .padding(horizontal = controlsSidePadding),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Spacer(modifier = Modifier.height(4.dp))
              trackMetadataView()
              Box(modifier = Modifier.fillMaxWidth().then(spatialFadeModifier())) {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                  if (!showInPlaceLyrics) {
                    Spacer(modifier = Modifier.height(6.dp))
                    currentLyricStripView()
                    Spacer(modifier = Modifier.height(4.dp))
                  } else {
                    Spacer(modifier = Modifier.height(6.dp))
                    lyricsSourceLineView()
                    Spacer(modifier = Modifier.height(4.dp))
                  }
                  seekbarView()
                  Spacer(modifier = Modifier.height(22.dp))
                  playbackControlsRow()
                  if (showVolumeSlider) {
                    Spacer(modifier = Modifier.height(8.dp))
                    volumeSliderView(Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(10.dp))
                  } else {
                    Spacer(modifier = Modifier.height(18.dp))
                  }
                  bottomActionRow()
                }
              }
            }
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxSize(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          centerVisualizerView(
            Modifier
              .weight(0.42f)
              .fillMaxHeight(),
          )
          Column(
            modifier =
              Modifier
                .weight(0.58f)
                .fillMaxHeight()
                // The art pane owns the start edge, so this pane only insets its own edges.
                .windowInsetsPadding(stableInsets.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                .padding(
                  horizontal = if (isCompactLandscape) 12.dp else 24.dp,
                  vertical = if (isCompactLandscape) 4.dp else 8.dp,
                ),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            val landscapeControlsContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
              Box(Modifier.weight(1f, fill = false).fillMaxWidth()) { trackMetadataView() }
              if (!isShortLandscape) {
                Box(
                  Modifier
                    .weight(0.4f, fill = false)
                    .fillMaxWidth()
                    .height(with(LocalDensity.current) { 36.sp.toDp() }),
                  contentAlignment = Alignment.CenterStart,
                ) { currentLyricStripView() }
              }
              seekbarView()
              playbackControlsRow()
              if (showVolumeSlider && !isShortLandscape) {
                volumeSliderView(Modifier.fillMaxWidth().height(36.dp))
              }
              bottomActionRow()
            }
            // Rows keep their natural, content-independent heights and share the spare height evenly;
            // only the text rows may shrink when the window is too short.
            Box(Modifier.fillMaxWidth().height(audioHeaderSize), contentAlignment = Alignment.Center) { headerBar() }
            if (isPhoneLandscape) {
              val lyricsFadeDuration = if (AppMotion.playerReducedMotion()) 0 else 220
              AnimatedContent(
                targetState = showInPlaceLyrics,
                transitionSpec = {
                  fadeIn(animationSpec = tween(lyricsFadeDuration))
                    .togetherWith(fadeOut(animationSpec = tween(lyricsFadeDuration)))
                },
                label = "phone_landscape_right_pane",
                modifier = Modifier.weight(1f).fillMaxWidth(),
              ) { lyricsOpen ->
                if (lyricsOpen) {
                  Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    if (!isShortLandscape && !isLyricsFullscreen) {
                      Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        contentAlignment = Alignment.CenterStart,
                      ) {
                        lyricsSourceLineView()
                      }
                    }
                    app.gyrolet.mpvrx.ui.player.controls.components.LyricsView(
                      viewModel = viewModel,
                      modifier = Modifier.weight(1f).fillMaxWidth(),
                      isLyricsFullscreen = isLyricsFullscreen,
                      onTap = resetInactivityTimer,
                      onOpenTranslateSheet = { onOpenSheet(Sheets.LyricsTranslate) },
                      onToggleLyricsFullscreen = { isLyricsFullscreen = !isLyricsFullscreen },
                    )
                  }
                } else {
                  Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    landscapeControlsContent()
                  }
                }
              }
            } else {
              landscapeControlsContent()
            }
          }
        }
      }
    }
    }
  }

  // A sibling of the captured controls: the sheet must never sample its own glass surface.
  if (addToPlaylistDialogOpen && !mediaPath.isNullOrBlank()) {
    val displayTitle =
      remember(lastValidTitle, displayArtist) {
        cleanSongTitle(lastValidTitle, displayArtist)
      }
    val videoForPlaylist =
      remember(mediaPath, displayTitle) {
        Video(
          id = mediaPath.hashCode().toLong(),
          title = displayTitle,
          displayName = displayTitle,
          path = mediaPath,
          uri = Uri.parse(mediaPath),
          duration = duration?.toLong() ?: currentItem?.durationSeconds?.toLong() ?: 0L,
          durationFormatted = "",
          size = 0L,
          sizeFormatted = "",
          dateModified = 0L,
          dateAdded = 0L,
          mimeType = "audio/*",
          bucketId = "",
          bucketDisplayName = "",
          width = 0,
          height = 0,
          fps = 0f,
          resolution = "",
          isAudio = true,
        )
      }

    val isJellyfinMedia =
      remember(mediaPath) {
        !mediaPath.isNullOrBlank() &&
          (
            mediaPath.contains("api_key=", ignoreCase = true) ||
              mediaPath.contains("/Items/", ignoreCase = true) ||
              mediaPath.contains("/Audio/", ignoreCase = true) ||
              mediaPath.contains("jellyfin", ignoreCase = true) ||
              mediaPath.contains("/rest/stream", ignoreCase = true)
          )
      }

    CompositionLocalProvider(LocalKyantPlayerBackdrop provides sheetBackdrop) {
      AddToPlaylistDialog(
        isOpen = true,
        candidates = listOf(videoForPlaylist).toPlaylistCandidates(),
        onDismiss = { addToPlaylistDialogOpen = false },
        onSuccess = { addToPlaylistDialogOpen = false },
        isJellyfin = isJellyfinMedia,
        usePlayerSheet = true,
      )
    }
  }
}

@Composable
private fun DualPaneSidePanel(
  viewModel: PlayerViewModel,
  playlist: List<PlaylistItem>,
  onOpenSleepTimer: () -> Unit,
  selectedTab: Int = 0,
  onTabSelected: (Int) -> Unit = {},
  onOpenTranslateSheet: (() -> Unit)? = null,
) {
  val playbackState by PlaybackSession.state.collectAsStateWithLifecycle()
  val isAudiobook = playbackState.currentItem?.audiobook != null

  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .padding(16.dp),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(bottom = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      androidx.compose.material3.FilterChip(
        selected = selectedTab == 0,
        onClick = { onTabSelected(0) },
        label = {
          Text(
            text =
              if (isAudiobook) {
                stringResource(
                  R.string.audiobook_chapters,
                )
              } else {
                stringResource(R.string.player_up_next_title)
              },
            fontWeight = FontWeight.Bold,
          )
        },
        border = null,
        shape = RoundedCornerShape(12.dp),
        colors =
          androidx.compose.material3.FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
          ),
      )
      androidx.compose.material3.FilterChip(
        selected = selectedTab == 1,
        onClick = { onTabSelected(1) },
        label = { Text(stringResource(R.string.player_lyrics_title), fontWeight = FontWeight.Bold) },
        border = null,
        shape = RoundedCornerShape(12.dp),
        colors =
          androidx.compose.material3.FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
          ),
      )
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (selectedTab == 0) {
        UpNextPlaylistContent(
          viewModel = viewModel,
          playlist = playlist,
          onOpenSleepTimer = onOpenSleepTimer,
        )
      } else {
        app.gyrolet.mpvrx.ui.player.controls.components.LyricsView(
          viewModel = viewModel,
          showTitleHeader = false,
          onOpenTranslateSheet = onOpenTranslateSheet,
        )
      }
    }
  }
}

@Composable
private fun UpNextPlaylistContent(
  viewModel: PlayerViewModel,
  playlist: List<PlaylistItem>,
  onOpenSleepTimer: () -> Unit,
) {
  val lazyListState = rememberLazyListState()
  val isM3U = viewModel.isPlaylistM3U()
  val playbackState by PlaybackSession.state.collectAsStateWithLifecycle()

  if (playbackState.currentItem?.audiobook != null) {
    val chapters by viewModel.playbackChapters.collectAsStateWithLifecycle()
    val filePosition = viewModel.precisePosition.collectAsStateWithLifecycle()
    val activeBook by app.gyrolet.mpvrx.ui.player.AudiobookPlayback.book
      .collectAsStateWithLifecycle()
    val currentItem = playbackState.currentItem
    val audiobook = activeBook?.takeIf { it.book.id == currentItem?.audiobook?.bookId }
    val currentChapterIndex by remember(currentItem?.audiobook, chapters, audiobook?.tracks) {
      derivedStateOf {
        val positionSeconds = filePosition.value
        val seconds =
          currentItem?.audiobook?.let { info ->
            audiobook?.positionInBook(info.trackId, (positionSeconds * 1000).toLong())?.div(1000f)
          }
            ?: positionSeconds
        chapters.indexOfLast { it.start <= seconds }
      }
    }

    LaunchedEffect(currentChapterIndex) {
      if (currentChapterIndex >= 0) {
        lazyListState.scrollToItem(currentChapterIndex)
      }
    }

    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.audiobook_chapters),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
          shape = RoundedCornerShape(50),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        ) {
          Text(
            text = "${chapters.size} chapters",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      if (chapters.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = stringResource(R.string.playback_bookmarks_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(
          state = lazyListState,
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(chapters.size, key = { index -> "${chapters[index].name}_${chapters[index].start}" }) { index ->
            val chapter = chapters[index]
            val isSelected = currentChapterIndex == index
            val bgColor =
              if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.4f)
              }
            Surface(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { viewModel.seekToPlaybackChapter(chapter) },
              shape = RoundedCornerShape(12.dp),
              color = bgColor,
            ) {
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "${index + 1}. ${chapter.name}",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                  color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text =
                    `is`.xyz.mpv.Utils
                      .prettyTime(chapter.start.toInt()),
                  style = MaterialTheme.typography.labelMedium,
                  color =
                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(start = 12.dp),
                )
              }
            }
          }
        }
      }
    }
    return
  }

  var displayPlaylist by remember(playlist) { mutableStateOf(playlist) }
  LaunchedEffect(playlist) {
    displayPlaylist = playlist
  }

  val showDragHandle = !isM3U && playbackState.currentItem?.audiobook == null && displayPlaylist.size > 1

  val playingItemIndex by remember(displayPlaylist) {
    derivedStateOf { displayPlaylist.indexOfFirst { it.isPlaying } }
  }
  val playingItemKey = displayPlaylist.getOrNull(playingItemIndex)?.queueEntryId

  LaunchedEffect(playingItemKey) {
    if (playingItemIndex >= 0) {
      lazyListState.animateScrollToItem(playingItemIndex)
    }
  }

  var dragStartIndex by remember { mutableIntStateOf(-1) }
  var dragEndIndex by remember { mutableIntStateOf(-1) }
  val reorderFeedback = rememberReorderFeedback()

  val reorderableLazyListState =
    rememberReorderableLazyListState(lazyListState) { from, to ->
      if (showDragHandle) {
        if (dragStartIndex == -1) {
          dragStartIndex = from.index
        }
        dragEndIndex = to.index
        displayPlaylist =
          displayPlaylist.toMutableList().apply {
            add(to.index, removeAt(from.index))
          }
        reorderFeedback.move(from.index, to.index)
      }
    }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(bottom = 12.dp, start = 4.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "Coming up next",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
      )
      Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
      ) {
        Text(
          text = "${displayPlaylist.size} tracks",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
      IconButton(onClick = onOpenSleepTimer) {
        Icon(
          imageVector = Icons.RoundedFilled.MoonStars,
          contentDescription = stringResource(R.string.timer_title),
          tint = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.size(22.dp),
        )
      }
    }

    if (displayPlaylist.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "No songs in queue",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        state = lazyListState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Queue entry IDs stay with rows when positions change, including duplicate URIs.
        items(displayPlaylist.size, key = { index -> displayPlaylist[index].queueEntryId }) { index ->
          val item = displayPlaylist[index]
          if (showDragHandle) {
            ReorderableItem(
              reorderableLazyListState,
              key = item.queueEntryId,
              animateItemModifier = Modifier,
            ) { isDragging ->
              val isDraggingPrev = remember { mutableStateOf(false) }
              LaunchedEffect(isDragging) {
                if (isDraggingPrev.value && !isDragging) {
                  if (dragStartIndex != -1 && dragEndIndex != -1 && dragStartIndex != dragEndIndex) {
                    viewModel.reorderPlaylistItem(dragStartIndex, dragEndIndex)
                  }
                  dragStartIndex = -1
                  dragEndIndex = -1
                }
                isDraggingPrev.value = isDragging
              }

              UpNextPlaylistItemRow(
                item = item,
                isPlaying = item.isPlaying,
                onClick = { viewModel.playPlaylistItem(index) },
                scope = this,
                isDragging = isDragging,
                reorderFeedback = reorderFeedback,
              )
            }
          } else {
            UpNextPlaylistItemRow(
              item = item,
              isPlaying = item.isPlaying,
              onClick = { viewModel.playPlaylistItem(index) },
              scope = null,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun UpNextPlaylistItemRow(
  item: PlaylistItem,
  isPlaying: Boolean,
  onClick: () -> Unit,
  scope: ReorderableCollectionItemScope?,
  isDragging: Boolean = false,
  reorderFeedback: ReorderFeedback? = null,
) {
  val bgColor =
    if (isPlaying) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
      MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.4f)
    }

  val itemCoverArt =
    rememberQueueRowArtwork(
      pathOrUri = item.path.ifBlank { item.uri.toString() },
      artworkUri = item.tvgLogo,
    )

  Surface(
    onClick = onClick,
    modifier =
      Modifier
        .fillMaxWidth()
        .outsideShadow(
          RoundedCornerShape(16.dp),
          radius =
            dragElevation(
              isDragging,
              app.gyrolet.mpvrx.ui.theme.AppMotion
                .playerReducedMotion(),
            ),
        ),
    shape = RoundedCornerShape(16.dp),
    color = bgColor,
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (scope != null) {
        Icon(
          imageVector = Icons.RoundedFilled.DragHandle,
          contentDescription = "Reorder",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier =
            with(scope) {
              Modifier
                .size(24.dp)
                .draggableHandle(
                  interactionSource = reorderFeedback?.interactions,
                  onDragStarted = { reorderFeedback?.start() },
                )
            },
        )
        Spacer(modifier = Modifier.width(8.dp))
      }

      Surface(
        modifier = Modifier.size(QueueRowArtworkSize),
        shape = RoundedCornerShape(10.dp),
        color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
      ) {
        val itemImageBitmap = remember(itemCoverArt) { itemCoverArt?.asImageBitmap() }
        val hasRemoteImage =
          item.tvgLogo.isNotBlank() &&
            (
              item.tvgLogo.startsWith("http://", ignoreCase = true) ||
                item.tvgLogo.startsWith("https://", ignoreCase = true)
            )
        if (itemImageBitmap != null || hasRemoteImage) {
          if (itemImageBitmap != null) {
            Image(
              bitmap = itemImageBitmap,
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            RemoteImage(
              url = item.tvgLogo,
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          }
          if (isPlaying) {
            val paused by PlaybackSession.propBoolean["pause"].collectAsState()
            val isPlaybackActive = paused != true
            Box(
              modifier =
                Modifier
                  .fillMaxSize()
                  .background(Color.Black.copy(alpha = 0.45f)),
              contentAlignment = Alignment.Center,
            ) {
              MiniAudioVisualizer(
                isPlaying = isPlaybackActive,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(width = 18.dp, height = 16.dp),
              )
            }
          }
        } else {
          if (isPlaying) {
            val paused by PlaybackSession.propBoolean["pause"].collectAsState()
            val isPlaybackActive = paused != true
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.Center,
            ) {
              MiniAudioVisualizer(
                isPlaying = isPlaybackActive,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(width = 18.dp, height = 16.dp),
              )
            }
          } else {
            Icon(
              imageVector = Icons.RoundedFilled.Audiotrack,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.title.stripAudioExtension(),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
          color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (item.duration.isNotBlank()) {
          Text(
            text = item.duration,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

private fun formatSec(totalSeconds: Long): String {
  val secs = totalSeconds.coerceAtLeast(0L)
  val hours = secs / 3600
  val minutes = (secs % 3600) / 60
  val remainingSecs = secs % 60
  return if (hours > 0) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, remainingSecs)
  } else {
    String.format(Locale.US, "%d:%02d", minutes, remainingSecs)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioSeekButton(
  forward: Boolean,
  seconds: Int,
  enabled: Boolean,
  modifier: Modifier = Modifier.size(48.dp),
  onClick: () -> Unit,
) {
  val duration = pluralStringResource(R.plurals.seconds, seconds, seconds)
  val label = stringResource(if (forward) R.string.player_seek_forward else R.string.player_seek_backward, duration)
  val tint =
    if (enabled) {
      MaterialTheme.colorScheme.onSurface
    } else {
      MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
  TooltipBox(
    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
    tooltip = { PlainTooltip { Text(label) } },
    state = rememberTooltipState(),
  ) {
    ReactiveIconButton(onClick = onClick, enabled = enabled, modifier = modifier) {
      Icon(
        imageVector = if (forward) Icons.RoundedFilled.FastForward else Icons.RoundedFilled.FastRewind,
        contentDescription = label,
        tint = tint,
        modifier = Modifier.size(28.dp),
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReactiveIconButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  enabled: Boolean = true,
  onLongClickLabel: String? = null,
  content: @Composable () -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val reducedMotion =
    app.gyrolet.mpvrx.ui.theme.AppMotion
      .playerReducedMotion()

  if (onLongClick != null) {
    Box(
      modifier =
        modifier
          .tvFocusHighlight(CircleShape, enabled = enabled, focusedScale = 1.08f)
          .appPressFeedback(interactionSource, enabled, pressedScale = 0.96f, reduceMotion = reducedMotion)
          .clip(CircleShape)
          .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = false, radius = 24.dp),
            enabled = enabled,
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = onLongClickLabel,
          ).padding(8.dp),
      contentAlignment = Alignment.Center,
    ) {
      content()
    }
  } else {
    IconButton(
      onClick = onClick,
      enabled = enabled,
      interactionSource = interactionSource,
      modifier =
        modifier
          .tvFocusHighlight(CircleShape, enabled = enabled, focusedScale = 1.08f)
          .appPressFeedback(interactionSource, enabled, pressedScale = 0.96f, reduceMotion = reducedMotion),
    ) {
      content()
    }
  }
}

@Composable
private fun Modifier.audioLiquidGlassSurface(
  shape: Shape,
  tintColor: Color,
  shadowElevation: Dp = 8.dp,
  glowStrength: Float = 1f,
): Modifier {
  val backdrop = LocalKyantPlayerBackdrop.current ?: return this
  val glassSettings = rememberLiquidGlassSettings()
  val reducedMotion = AppMotion.playerReducedMotion()
  val highlightAlpha = (if (reducedMotion) 0.28f else 0.52f) * glowStrength
  return drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
      liquidGlassEffects(
        glassSettings,
        blurRadius = 10.dp.toPx(),
        refractionHeight = 16.dp.toPx(),
        refractionAmount = 22.dp.toPx(),
        vibrant = true,
        refractionEnabled = !reducedMotion,
      )
    },
    highlight = {
      glassSettings.highlight(Highlight.Ambient.copy(alpha = highlightAlpha))
    },
    shadow = {
      Shadow(
        radius = shadowElevation,
        color = Color.Black.copy(alpha = 0.16f * glowStrength),
      )
    },
    innerShadow = {
      InnerShadow(
        radius = 2.dp,
        color = Color.White.copy(alpha = 0.14f * glowStrength),
      )
    },
    onDrawSurface = {
      drawShapeTint(shape, glassSettings.surfaceColor(tintColor))
    },
  ).connectedGlassRim(
    shape = shape,
    joinedAtTop = false,
    strength = glowStrength * glassSettings.highlightStrength.coerceAtMost(1f),
  )
}

@Composable
private fun ExpressiveTransportSideButton(
  onClick: () -> Unit,
  size: Dp,
  modifier: Modifier = Modifier,
  width: Dp? = size,
  enabled: Boolean = true,
  active: Boolean = false,
  interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
  pressedScale: Float = 0.90f,
  content: @Composable () -> Unit,
) {
  val pressed by interactionSource.collectIsPressedAsState()
  val reducedMotion = AppMotion.playerReducedMotion()
  val cornerSpec =
    if (reducedMotion) {
      AppMotion.ReducedDp
    } else {
      spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
    }
  val cornerRadius by animateDpAsState(
    targetValue = if (pressed || active) 16.dp else size / 2,
    animationSpec = cornerSpec,
    label = "transportSideCorner",
  )
  val useGlass = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
  val containerColor by animateColorAsState(
    targetValue =
      if (useGlass) {
        when {
          !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.20f)
          active -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.50f)
          pressed -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.42f)
          else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f)
        }
      } else {
        when {
          // A disabled button dims as a whole, not just its icon.
          !enabled -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.38f)
          active -> MaterialTheme.colorScheme.primaryContainer
          pressed -> MaterialTheme.colorScheme.secondaryContainer
          else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
        }
      },
    animationSpec =
      if (reducedMotion) {
        androidx.compose.animation.core
          .snap()
      } else {
        AppMotion.Effect.Color
      },
    label = "transportSideColor",
  )
  val shape = RoundedCornerShape(cornerRadius)

  Surface(
    onClick = onClick,
    shape = shape,
    color = if (useGlass) Color.Transparent else containerColor,
    enabled = enabled,
    interactionSource = interactionSource,
    modifier =
      modifier
        .then(if (width != null) Modifier.size(width = width, height = size) else Modifier.height(size))
        .tvFocusHighlight(shape, enabled = enabled, focusedScale = 1.08f)
        .appPressFeedback(interactionSource, enabled, pressedScale = pressedScale, reduceMotion = reducedMotion)
        .then(
          if (useGlass) {
            Modifier.audioLiquidGlassSurface(
              shape = shape,
              tintColor = containerColor,
              glowStrength = if (enabled) 1f else 0.45f,
            )
          } else {
            Modifier
          },
        ),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      content()
    }
  }
}

@Composable
private fun ExpressivePlayPauseButton(
  isPlaying: Boolean,
  height: Dp,
  compact: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
  pressedScale: Float = 0.94f,
  content: @Composable () -> Unit,
) {
  val pressed by interactionSource.collectIsPressedAsState()
  val reducedMotion = AppMotion.playerReducedMotion()
  val cornerSpec =
    if (reducedMotion) {
      AppMotion.ReducedDp
    } else {
      spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
    }
  val cornerRadius by animateDpAsState(
    targetValue =
      when {
        pressed -> 14.dp
        isPlaying -> if (compact) 18.dp else 22.dp
        else -> height / 2
      },
    animationSpec = cornerSpec,
    label = "playPauseCorner",
  )
  val shape = RoundedCornerShape(cornerRadius)
  val useGlass = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
  val useGlassRim = liquidGlassActive()

  Surface(
    onClick = onClick,
    shape = shape,
    color = if (useGlass) Color.Transparent else MaterialTheme.colorScheme.primary,
    shadowElevation = if (useGlass) 0.dp else 6.dp,
    interactionSource = interactionSource,
    modifier =
      modifier
        .height(height)
        .tvFocusHighlight(shape, enabled = true, focusedScale = 1.05f)
        .appPressFeedback(interactionSource, enabled = true, pressedScale = pressedScale, reduceMotion = reducedMotion)
        .then(
          when {
            useGlass ->
              Modifier.audioLiquidGlassSurface(
                shape = shape,
                tintColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (pressed) 0.55f else 0.46f),
                shadowElevation = 10.dp,
                glowStrength = 1.15f,
              )
            useGlassRim -> Modifier.connectedGlassRim(shape = shape, joinedAtTop = false, strength = 0.75f)
            else -> Modifier
          },
        ),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      content()
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.ExpressiveConnectedBarButton(
  index: Int,
  itemCount: Int,
  height: Dp,
  selected: Boolean,
  onClick: () -> Unit,
  enabled: Boolean = true,
  onLongClick: (() -> Unit)? = null,
  onLongClickLabel: String? = null,
  content: @Composable (Color) -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val reducedMotion = AppMotion.playerReducedMotion()
  val cornerSpec = if (reducedMotion) AppMotion.ReducedDp else AppMotion.Spatial.SnappyDp
  val weightSpec = if (reducedMotion) AppMotion.ReducedAlpha else AppMotion.Spatial.ExpressiveFast
  val startCorner by animateDpAsState(
    targetValue =
      when {
        index == 0 -> if (pressed) 16.dp else height / 2
        pressed || selected -> 14.dp
        else -> 6.dp
      },
    animationSpec = cornerSpec,
    label = "connectedStartCorner",
  )
  val endCorner by animateDpAsState(
    targetValue =
      when {
        index == itemCount - 1 -> if (pressed) 16.dp else height / 2
        pressed || selected -> 14.dp
        else -> 6.dp
      },
    animationSpec = cornerSpec,
    label = "connectedEndCorner",
  )
  val weight by animateFloatAsState(
    targetValue =
      when {
        pressed -> 1.15f
        selected -> 1.06f
        else -> 1f
      },
    animationSpec = weightSpec,
    label = "connectedWeight",
  )
  val useGlass = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
  val containerColor by animateColorAsState(
    targetValue =
      if (useGlass) {
        if (selected) {
          MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.50f)
        } else {
          MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.34f)
        }
      } else {
        if (selected) {
          MaterialTheme.colorScheme.secondaryContainer
        } else {
          MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
        }
      },
    animationSpec =
      if (reducedMotion) {
        androidx.compose.animation.core
          .snap()
      } else {
        AppMotion.Effect.Color
      },
    label = "connectedContainerColor",
  )
  val contentColor by animateColorAsState(
    targetValue =
      when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        useGlass && selected -> MaterialTheme.colorScheme.onSurface
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
      },
    animationSpec =
      if (reducedMotion) {
        androidx.compose.animation.core
          .snap()
      } else {
        AppMotion.Effect.Color
      },
    label = "connectedContentColor",
  )
  val shape =
    RoundedCornerShape(
      topStart = startCorner,
      bottomStart = startCorner,
      topEnd = endCorner,
      bottomEnd = endCorner,
    )

  Box(
    modifier =
      Modifier
        .weight(weight)
        .height(height)
        .tvFocusHighlight(shape, enabled = enabled, focusedScale = 1.06f)
        .appPressFeedback(interactionSource, enabled, pressedScale = 0.92f, reduceMotion = reducedMotion)
        .then(
          if (useGlass) {
            Modifier.audioLiquidGlassSurface(
              shape = shape,
              tintColor = containerColor,
              glowStrength = if (enabled) 1f else 0.45f,
            )
          } else {
            Modifier
          },
        ).clip(shape)
        .then(if (useGlass) Modifier else Modifier.background(containerColor))
        .then(
          if (onLongClick != null) {
            Modifier.combinedClickable(
              interactionSource = interactionSource,
              indication = ripple(bounded = true),
              enabled = enabled,
              onClick = onClick,
              onLongClick = onLongClick,
              onLongClickLabel = onLongClickLabel,
            )
          } else {
            Modifier.clickable(
              interactionSource = interactionSource,
              indication = ripple(bounded = true),
              enabled = enabled,
              onClick = onClick,
            )
          },
        ),
    contentAlignment = Alignment.Center,
  ) {
    content(contentColor)
  }
}

internal fun cleanSongTitle(
  title: String,
  artist: String?,
): String {
  val titleWithoutExt = title.stripAudioExtension()
  if (!artist.isNullOrBlank() && artist != "Unknown Artist") {
    val prefixes = listOf("$artist - ", "$artist – ", "$artist — ", "$artist- ", "$artist : ")
    for (prefix in prefixes) {
      if (titleWithoutExt.startsWith(prefix, ignoreCase = true)) {
        return titleWithoutExt.substring(prefix.length).trim()
      }
    }
    val suffixes = listOf(" - $artist", " – $artist", " — $artist", " -$artist")
    for (suffix in suffixes) {
      if (titleWithoutExt.endsWith(suffix, ignoreCase = true)) {
        return titleWithoutExt.substring(0, titleWithoutExt.length - suffix.length).trim()
      }
    }
  }
  return titleWithoutExt
}

private fun String.stripAudioExtension(): String {
  val dotIndex = lastIndexOf('.')
  if (dotIndex <= 0) return this
  val ext = substring(dotIndex + 1)
  return if (ext.length in 2..5 && ext.none { it.isWhitespace() }) substring(0, dotIndex) else this
}

/** The latest artwork swipe that has changed the track while its card still slides home. */
private class ArtworkSwipeHandoff {
  var inFlight = false
    private set

  /** The cover shown before the swipe; the track's art still being this means it has not loaded yet. */
  var outgoingArtwork: Bitmap? = null
    private set

  private var token = 0

  fun begin(outgoing: Bitmap?): Int {
    inFlight = true
    outgoingArtwork = outgoing
    return ++token
  }

  /** Ends the swipe [token] started; false when a later swipe has taken over. */
  fun end(token: Int): Boolean {
    if (token != this.token) return false
    inFlight = false
    outgoingArtwork = null
    return true
  }
}

/**
 * Horizontal drag that starts only once the gesture is clearly horizontal. A drag that leans
 * more vertical is left untouched for the sheet underneath (swipe down to minimise) instead of
 * being claimed as a track change on a slight diagonal.
 */
private suspend fun PointerInputScope.detectAxisLockedHorizontalDragGestures(
  onDragStart: (Offset) -> Unit = {},
  onDragEnd: () -> Unit = {},
  onDragCancel: () -> Unit = {},
  onHorizontalDrag: (PointerInputChange, Float) -> Unit,
) {
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = true)
    var totalX = 0f
    var totalY = 0f
    var locked = false
    while (true) {
      val event = awaitPointerEvent()
      val change = event.changes.firstOrNull { it.id == down.id } ?: break
      val dx = change.position.x - change.previousPosition.x
      val dy = change.position.y - change.previousPosition.y
      if (!locked) {
        if (change.isConsumed) break
        totalX += dx
        totalY += dy
        val slop = viewConfiguration.touchSlop
        if (abs(totalY) > slop && abs(totalY) >= abs(totalX)) break
        if (abs(totalX) > slop && abs(totalX) > abs(totalY)) {
          locked = true
          onDragStart(change.position)
          change.consume()
          // Report the movement past the slop, like detectHorizontalDragGestures does.
          onHorizontalDrag(change, totalX - if (totalX > 0f) slop else -slop)
        }
      } else {
        change.consume()
        onHorizontalDrag(change, dx)
      }
      if (!change.pressed) break
    }
    if (locked) onDragEnd() else onDragCancel()
  }
}

@Composable
private fun AudioVolumeSlider(
  volumePercent: Int,
  onVolumePercentChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  var sliderPercent by remember { mutableFloatStateOf(volumePercent.toFloat()) }
  var isInteracting by remember { mutableStateOf(false) }
  val latestOnVolumePercentChange by rememberUpdatedState(onVolumePercentChange)
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val reducedMotion = AppMotion.playerReducedMotion()

  LaunchedEffect(volumePercent) {
    if (!isInteracting) {
      sliderPercent = volumePercent.toFloat()
    }
  }

  val iconTint = MaterialTheme.colorScheme.onSurfaceVariant
  val activeColor = MaterialTheme.colorScheme.primary
  val inactiveColor = MaterialTheme.colorScheme.secondaryContainer
  val handleWidth by animateDpAsState(
    targetValue = if (isInteracting) 5.dp else 4.dp,
    animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMediumLow),
    label = "volume_handle_width",
  )
  val handleHeight by animateDpAsState(
    targetValue = if (isInteracting) 22.dp else 18.dp,
    animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMediumLow),
    label = "volume_handle_height",
  )

  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
      imageVector = if (sliderPercent <= 0f) Icons.RoundedFilled.VolumeOff else Icons.RoundedFilled.VolumeDown,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(20.dp),
    )
    BoxWithConstraints(
      modifier =
        Modifier
          .weight(1f)
          .height(32.dp)
          .semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(sliderPercent, 0f..100f)
            setProgress { targetValue ->
              val clamped = targetValue.coerceIn(0f, 100f)
              sliderPercent = clamped
              latestOnVolumePercentChange(clamped.roundToInt())
              true
            }
          }.pointerInput(isRtl) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              isInteracting = true
              fun updateFromX(x: Float) {
                val width = size.width.toFloat().coerceAtLeast(1f)
                val rawFraction = (x / width).coerceIn(0f, 1f)
                val fraction = if (isRtl) 1f - rawFraction else rawFraction
                val percent = fraction * 100f
                sliderPercent = percent
                latestOnVolumePercentChange(percent.roundToInt())
              }
              updateFromX(down.position.x)
              try {
                while (true) {
                  val event = awaitPointerEvent()
                  val change = event.changes.firstOrNull { it.id == down.id } ?: break
                  if (!change.pressed) break
                  change.consume()
                  updateFromX(change.position.x)
                }
              } finally {
                isInteracting = false
              }
            }
          },
      contentAlignment = Alignment.CenterStart,
    ) {
      val fraction = (sliderPercent / 100f).coerceIn(0f, 1f)
      val visualFraction = if (isRtl) 1f - fraction else fraction
      val gap = 4.dp
      val usableWidth = (maxWidth - handleWidth).coerceAtLeast(0.dp)
      val handleOffsetX = usableWidth * visualFraction
      val leftTrackWidth = (handleOffsetX - gap).coerceAtLeast(0.dp)
      val rightTrackStart = (handleOffsetX + handleWidth + gap).coerceAtMost(maxWidth)
      val rightTrackWidth = (maxWidth - rightTrackStart).coerceAtLeast(0.dp)

      if (leftTrackWidth > 0.dp) {
        Box(
          modifier =
            Modifier
              .width(leftTrackWidth)
              .height(4.dp)
              .clip(CircleShape)
              .background(if (isRtl) inactiveColor else activeColor),
        )
      }
      if (rightTrackWidth > 0.dp) {
        Box(
          modifier =
            Modifier
              .offset(x = rightTrackStart)
              .width(rightTrackWidth)
              .height(4.dp)
              .clip(CircleShape)
              .background(if (isRtl) activeColor else inactiveColor),
        )
      }
      Box(
        modifier =
          Modifier
            .offset(x = handleOffsetX)
            .size(width = handleWidth, height = handleHeight)
            .clip(CircleShape)
            .background(activeColor),
      )
    }
    Icon(
      imageVector = Icons.RoundedFilled.VolumeUp,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(20.dp),
    )
  }
}
