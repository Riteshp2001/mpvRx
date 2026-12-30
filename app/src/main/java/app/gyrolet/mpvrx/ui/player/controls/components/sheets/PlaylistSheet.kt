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
import android.view.ViewConfiguration
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.LocalPlaybackSheets
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.PlayerSheetAction
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.ui.browser.dialogs.AddToPlaylistDialog
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.LocalPlayerGlassSurfaceActive
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.controls.components.MiniAudioVisualizer
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.themePlayerTextColor
import app.gyrolet.mpvrx.ui.theme.themeComponentSurfaceColor
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.utils.ReorderFeedback
import app.gyrolet.mpvrx.ui.utils.rememberReorderFeedback
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.abs

fun PlaylistItem.toVideo(): Video {
  val cleanPath =
    if (path.startsWith("file://", ignoreCase = true)) {
      runCatching { Uri.parse(path).path }.getOrNull() ?: path.removePrefix("file://")
    } else {
      path.ifBlank { uri.path.orEmpty().ifBlank { uri.toString() } }
    }
  return Video(
    id = uri.toString().hashCode().toLong(),
    title = title,
    displayName = title,
    path = cleanPath,
    uri = uri,
    duration = 0L,
    durationFormatted = duration,
    size = 0L,
    sizeFormatted = "",
    dateModified = 0L,
    dateAdded = 0L,
    mimeType = if (isAudio) "audio/*" else "video/*",
    bucketId = "",
    bucketDisplayName = "",
    width = 0,
    height = 0,
    fps = 0f,
    resolution = resolution,
    isAudio = isAudio,
  )
}

// Every field is a read-only value (Uri is immutable), so rows whose item is unchanged skip
// recomposition when the queue is republished with copied items.
@Immutable
data class PlaylistItem(
  val uri: Uri,
  val title: String,
  val artist: String = "",
  val index: Int,
  val isPlaying: Boolean,
  val progressPercent: Float = 0f, // 0-100, progress of video watched
  val isWatched: Boolean = false, // True if video is fully watched (100%)
  val path: String = "", // Video path for thumbnail loading
  val duration: String = "", // Duration in formatted string (e.g., "10:30")
  val resolution: String = "", // Resolution (e.g., "1920x1080")
  val isAudio: Boolean = false,
  val tvgLogo: String = "", // M3U channel logo URL for fallback
  val networkConnectionId: Long? = null,
  val networkPath: String = "",
  val queueEntryId: Long = index.toLong(),
  val metadataLoading: Boolean = false,
)

@Composable
private fun PlaylistThumbnail(
  item: PlaylistItem,
  thumbnailRepository: ThumbnailRepository,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Crop,
) {
  val revision by thumbnailRepository.cacheRevision.collectAsState()
  val generator by koinInject<app.gyrolet.mpvrx.preferences.BrowserPreferences>().thumbnailGenerator.collectAsState()
  val isLocal =
    app.gyrolet.mpvrx.domain.thumbnail
      .isLocalArtworkSource(item.path.ifBlank { item.uri.toString() })
  val hasArtwork = !isLocal && item.tvgLogo.isNotBlank()
  val isYouTubeArtwork =
    remember(item.tvgLogo) {
      val host =
        runCatching {
          Uri
            .parse(item.tvgLogo)
            .host
            .orEmpty()
            .lowercase()
        }.getOrDefault("")
      host == "i.ytimg.com" || host.endsWith(".ytimg.com")
    }
  val cleanPath =
    remember(item.path, item.uri) {
      val raw = item.path.ifBlank { item.uri.toString() }
      if (raw.startsWith("file://", ignoreCase = true)) {
        runCatching { Uri.parse(raw).path }.getOrNull() ?: raw.removePrefix("file://")
      } else {
        raw
      }
    }
  val video =
    remember(item.uri, cleanPath, item.title, item.isAudio) {
      Video(
        id =
          item.uri
            .toString()
            .hashCode()
            .toLong(),
        title = item.title,
        displayName = item.title,
        path = cleanPath,
        uri = item.uri,
        duration = 0L,
        durationFormatted = item.duration,
        size = 0L,
        sizeFormatted = "",
        dateModified = 0L,
        dateAdded = 0L,
        mimeType = if (item.isAudio) "audio/*" else "video/*",
        bucketId = "",
        bucketDisplayName = "",
        width = 0,
        height = 0,
        fps = 0f,
        resolution = item.resolution,
        isAudio = item.isAudio,
      )
    }
  val (thumbWidth, thumbHeight) =
    remember(item.isAudio) {
      if (item.isAudio) 512 to 512 else PLAYLIST_THUMBNAIL_WIDTH to PLAYLIST_THUMBNAIL_HEIGHT
    }
  val thumbnailKey =
    remember(video, item.networkConnectionId, item.networkPath, thumbWidth, thumbHeight, generator, revision) {
      if (item.networkConnectionId != null && item.networkPath.isNotBlank()) {
        "network-playlist|${item.networkConnectionId}|${item.networkPath}|$thumbWidth|$thumbHeight|$revision"
      } else {
        "${item.uri}|$thumbWidth|$thumbHeight|$generator|$revision"
      }
    }
  var bitmap by remember(thumbnailKey) {
    mutableStateOf(
      if (!hasArtwork && (item.networkConnectionId == null || item.networkPath.isBlank())) {
        thumbnailRepository.peekThumbnailFromMemory(video, thumbWidth, thumbHeight)
      } else {
        null
      },
    )
  }

  LaunchedEffect(thumbnailKey) {
    if (!hasArtwork && bitmap == null) {
      bitmap =
        withContext(Dispatchers.IO) {
          val connectionId = item.networkConnectionId
          if (connectionId != null && item.networkPath.isNotBlank()) {
            thumbnailRepository.getThumbnailForNetworkSource(
              connectionId = connectionId,
              path = item.networkPath,
              widthPx = thumbWidth,
              heightPx = thumbHeight,
            )
          } else {
            thumbnailRepository.getThumbnail(video, thumbWidth, thumbHeight)
          }
        }
    }
  }

  val currentImageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
  val isEdgeToEdge = item.isAudio || isYouTubeArtwork
  if (hasArtwork) {
    RemoteImage(
      maxDimensionPx = maxOf(thumbWidth, thumbHeight),
      url = item.tvgLogo,
      contentDescription = contentDescription,
      contentScale = if (isEdgeToEdge) ContentScale.Crop else contentScale,
      modifier = if (isEdgeToEdge) modifier else modifier.padding(4.dp),
    )
  } else if (currentImageBitmap != null) {
    androidx.compose.foundation.Image(
      bitmap = currentImageBitmap,
      contentDescription = contentDescription,
      modifier = modifier,
      contentScale = contentScale,
    )
  }
}

private const val PLAYLIST_THUMBNAIL_WIDTH = 512
private const val PLAYLIST_THUMBNAIL_HEIGHT = 288

// Inset plus thumbnail radius equals the connected outer corner, so the end items round concentrically.
private val PlaylistItemInset = 12.dp
private val PlaylistThumbnailCorner = AppConnectedShapeTokens.outerCorner - PlaylistItemInset

@Composable
fun PlaylistSheet(
  playlist: ImmutableList<PlaylistItem>,
  onDismissRequest: () -> Unit,
  onItemClick: (PlaylistItem) -> Unit,
  onReorder: ((Int, Int) -> Unit)? = null,
  onRemove: ((Int) -> Unit)? = null,
  totalCount: Int = playlist.size,
  isM3UPlaylist: Boolean = false,
  playerPreferences: app.gyrolet.mpvrx.preferences.PlayerPreferences,
  isSwipeActive: Boolean = false,
  swipeOffset: Float = 0f,
  isAudioOnly: Boolean = false,
  modifier: Modifier = Modifier,
  onOpenSleepTimer: (() -> Unit)? = null,
) {
  val configuration = LocalConfiguration.current
  val thumbnailRepository = koinInject<ThumbnailRepository>()

  val accentColor = MaterialTheme.colorScheme.primary

  // Check portrait mode
  val isPortrait = configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT

  // Portrait mode => list mode (v2.5.0 behavior: grid toggle is landscape-only,
  // portrait is always forced to list so phones/tablet portrait stay readable)
  val isListModePreference by playerPreferences.playlistViewMode.collectAsState()
  var isListMode by remember { mutableStateOf(if (isPortrait) true else isListModePreference) }

  LaunchedEffect(isPortrait) {
    if (isPortrait && !isListMode) {
      isListMode = true
    }
  }

  // Update preference when view mode changes (only in landscape)
  LaunchedEffect(isListMode) {
    if (!isPortrait && isListMode != isListModePreference) {
      playerPreferences.playlistViewMode.set(isListMode)
    }
  }

  // Scroll state for the playlist
  val lazyListState = rememberLazyListState()
  val gridState = rememberLazyGridState()
  // Video overlay only: grid mode becomes a proper multi-row grid filling the widened
  // right rail. The old bottom sheet (music player) keeps the single-row LazyRow below.
  val useOverlayGrid = LocalPlaybackSheets.current && !isListMode && !isPortrait

  // Find the currently playing item index - tracks changes in playlist items
  val playingItemIndex = remember(playlist) { playlist.indexOfFirst { it.isPlaying } }
  val playingItemKey = playlist.getOrNull(playingItemIndex)?.queueEntryId

  var hasPositionedInitialPlayingItem by remember { mutableStateOf(false) }

  // Position the initial item without competing with the sheet entrance animation. Animate only
  // actual track changes: moving the playing row must not scroll it back to the top.
  LaunchedEffect(playingItemKey, isListMode) {
    if (playingItemIndex >= 0) {
      if (useOverlayGrid) {
        if (hasPositionedInitialPlayingItem) {
          gridState.animateScrollToItem(playingItemIndex)
        } else {
          gridState.scrollToItem(playingItemIndex)
          hasPositionedInitialPlayingItem = true
        }
      } else if (hasPositionedInitialPlayingItem) {
        val distanceFromVisibleItem = playingItemIndex - lazyListState.firstVisibleItemIndex
        if (abs(distanceFromVisibleItem) > PLAYLIST_SCROLL_APPROACH_ITEMS) {
          val approachOffset =
            if (distanceFromVisibleItem > 0) {
              PLAYLIST_SCROLL_APPROACH_ITEMS
            } else {
              -PLAYLIST_SCROLL_APPROACH_ITEMS
            }
          val approachIndex = playingItemIndex - approachOffset
          lazyListState.scrollToItem(approachIndex.coerceIn(0, playlist.lastIndex))
        }
        lazyListState.animateScrollToItem(playingItemIndex)
      } else {
        lazyListState.scrollToItem(playingItemIndex)
        hasPositionedInitialPlayingItem = true
      }
    }
  }

  var showAddToPlaylistDialog by rememberSaveable { mutableStateOf(false) }

  PlayerSheet(
    onDismissRequest = onDismissRequest,
    modifier = Modifier.fillMaxWidth(),
    title = stringResource(if (playingItemIndex >= 0) R.string.ui_now_playing else R.string.player_up_next_title),
    subtitle = pluralStringResource(R.plurals.playlist_item_count_value, totalCount, totalCount),
    leadingIcon = Icons.RoundedFilled.QueueMusic,
    actions = {
      onOpenSleepTimer?.let {
        val sleepTimerRemaining by PlaybackSession.sleepTimerRemaining.collectAsStateWithLifecycle()
        PlayerSheetAction(
          Icons.RoundedFilled.MoonStars,
          stringResource(R.string.timer_title),
          it,
          highlighted = sleepTimerRemaining > 0,
        )
      }
      PlayerSheetAction(Icons.RoundedFilled.PlaylistAdd, stringResource(R.string.save_queue_as_playlist), {
        showAddToPlaylistDialog =
          true
      })
      if (!isPortrait) {
        PlayerSheetAction(
          if (isListMode) Icons.RoundedFilled.GridView else Icons.RoundedFilled.ViewList,
          stringResource(if (isListMode) R.string.playlist_view_grid else R.string.playlist_view_list),
          { isListMode = !isListMode },
        )
      }
    },
    customMaxWidth =
      when {
        useOverlayGrid -> 960.dp
        !isPortrait && !isListMode && configuration.smallestScreenWidthDp >= 600 -> 1280.dp
        else -> null
      },
    isSwipeActive = isSwipeActive,
    swipeOffset = swipeOffset,
    useFrostedGlass = true,
  ) {
    val horizontalPadding = if (isListMode) 0.dp else MaterialTheme.spacing.medium
    Column(
      modifier =
        modifier.padding(
          start = horizontalPadding,
          top = if (isListMode) 0.dp else MaterialTheme.spacing.smaller,
          end = horizontalPadding,
          bottom = MaterialTheme.spacing.smaller,
        ),
    ) {
      // Conditional rendering based on view mode
      if (isListMode) {
        // Vertical list mode (original implementation)
        // Keep a stable drag preview while queue metadata updates in the background.
        var displayPlaylist by remember { mutableStateOf(playlist) }
        var dragInProgress by remember { mutableStateOf(false) }
        var pendingOrder by remember { mutableStateOf<List<Long>?>(null) }
        LaunchedEffect(playlist, dragInProgress, pendingOrder) {
          if (!dragInProgress) {
            val expected = pendingOrder
            val incomingOrder = playlist.map { it.queueEntryId }
            if (expected == null || incomingOrder == expected || incomingOrder.toSet() != expected.toSet()) {
              pendingOrder = null
              displayPlaylist = playlist
            }
          }
        }

        val showDragHandle = onReorder != null && !isM3UPlaylist && displayPlaylist.size > 1
        // Horizontal swipe and the drag handle use different axes, so removal stays available on
        // playlists that can also be reordered.
        val swipeRemovalEnabled = onRemove != null && !isM3UPlaylist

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
              if (from.index in displayPlaylist.indices &&
                to.index in displayPlaylist.indices &&
                from.index != to.index
              ) {
                displayPlaylist =
                  displayPlaylist
                    .toMutableList()
                    .apply {
                      add(to.index, removeAt(from.index))
                    }.toImmutableList()
                reorderFeedback.move(from.index, to.index)
              }
            }
          }

        LazyColumn(
          state = lazyListState,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(top = MaterialTheme.spacing.smaller, bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
        ) {
          items(
            displayPlaylist.size,
            key = { index -> displayPlaylist[index].queueEntryId },
            contentType = { "playlist_row" },
          ) { index ->
            val item = displayPlaylist[index]
            val rowShape = connectedShape(index, displayPlaylist.size, ConnectedLayout.Vertical)
            if (showDragHandle) {
              ReorderableItem(
                reorderableLazyListState,
                key = item.queueEntryId,
                animateItemModifier = Modifier,
              ) { isDragging ->
                val isDraggingPrev = remember { mutableStateOf(false) }
                LaunchedEffect(isDragging) {
                  if (isDraggingPrev.value && !isDragging) {
                    if (dragStartIndex in displayPlaylist.indices &&
                      dragEndIndex in displayPlaylist.indices &&
                      dragStartIndex != dragEndIndex
                    ) {
                      val desiredOrder = displayPlaylist.map { it.queueEntryId }
                      val originalOrder = desiredOrder.toMutableList().apply {
                        add(dragStartIndex, removeAt(dragEndIndex))
                      }
                      // A script can remove rows while the drag preview is frozen. Do not
                      // apply old positional indexes to the changed native app queue.
                      if (PlaybackSession.queue.value.items.map { it.queueEntryId } == originalOrder) {
                        pendingOrder = desiredOrder
                        onReorder.invoke(dragStartIndex, dragEndIndex)
                      } else {
                        pendingOrder = null
                        displayPlaylist = playlist
                      }
                    }
                    dragInProgress = false
                    dragStartIndex = -1
                    dragEndIndex = -1
                  }
                  isDraggingPrev.value = isDragging
                }

                PlaylistTrackListItem(
                  item = item,
                  thumbnailRepository = thumbnailRepository,
                  onClick = { onItemClick(item.copy(index = index)) },
                  skipThumbnail = false,
                  accentColor = accentColor,
                  isAudioOnly = isAudioOnly,
                  displayPosition = index,
                  shape = rowShape,
                  onRemove = {
                    if (PlaybackSession.queue.value.items.getOrNull(index)?.queueEntryId == item.queueEntryId) {
                      onRemove?.invoke(index)
                    }
                  },
                  isSwipeRemovalEnabled = swipeRemovalEnabled,
                  dragHandle = {
                    DragHandle(
                      scope = this,
                      isDragging = isDragging,
                      feedback = reorderFeedback,
                      onDragStart = { dragInProgress = true },
                    )
                  },
                )
              }
            } else {
              PlaylistTrackListItem(
                item = item,
                thumbnailRepository = thumbnailRepository,
                onClick = { onItemClick(item.copy(index = index)) },
                skipThumbnail = false,
                accentColor = accentColor,
                isAudioOnly = isAudioOnly,
                displayPosition = index,
                shape = rowShape,
                onRemove = {
                  if (PlaybackSession.queue.value.items.getOrNull(index)?.queueEntryId == item.queueEntryId) {
                    onRemove?.invoke(index)
                  }
                },
                isSwipeRemovalEnabled = swipeRemovalEnabled,
              )
            }
          }
        }
      } else if (useOverlayGrid) {
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 170.dp),
          state = gridState,
          modifier = Modifier.fillMaxWidth(),
          contentPadding =
            PaddingValues(
              horizontal = MaterialTheme.spacing.medium,
              vertical = MaterialTheme.spacing.small,
            ),
          horizontalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
          verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
        ) {
          items(
            playlist.size,
            key = { playlist[it].queueEntryId },
            contentType = { "playlist_grid_item" },
          ) { index ->
            val item = playlist[index]
            PlaylistTrackGridItem(
              item = item,
              thumbnailRepository = thumbnailRepository,
              onClick = { onItemClick(item) },
              skipThumbnail = false,
              isAudioOnly = isAudioOnly,
              cardWidth = Dp.Unspecified,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      } else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
          val cardWidth =
            if (configuration.smallestScreenWidthDp >= 600) {
              ((maxWidth - AppConnectedShapeTokens.spacing * 4) / 5 - 1.dp).coerceIn(140.dp, 200.dp)
            } else {
              200.dp
            }
          LazyRow(
            state = lazyListState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = MaterialTheme.spacing.small),
            horizontalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
          ) {
            items(
              playlist.size,
              key = { playlist[it].queueEntryId },
              contentType = { "playlist_grid_item" },
            ) { index ->
              val item = playlist[index]
              PlaylistTrackGridItem(
                item = item,
                shape = connectedShape(index, playlist.size, ConnectedLayout.Horizontal),
                thumbnailRepository = thumbnailRepository,
                onClick = { onItemClick(item) },
                skipThumbnail = false,
                isAudioOnly = isAudioOnly,
                cardWidth = cardWidth,
              )
            }
          }
        }
      }
    }
  }

  if (showAddToPlaylistDialog && playlist.isNotEmpty()) {
    val queueVideos = remember(playlist) { playlist.map { it.toVideo() } }
    AddToPlaylistDialog(
      isOpen = true,
      videos = queueVideos,
      onDismiss = { showAddToPlaylistDialog = false },
      onSuccess = { showAddToPlaylistDialog = false },
    )
  }
}

@Composable
private fun DragHandle(
  scope: ReorderableCollectionItemScope,
  isDragging: Boolean,
  feedback: ReorderFeedback,
  onDragStart: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      with(scope) {
        modifier
          .size(40.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(
            if (isDragging) {
              MaterialTheme.colorScheme.primaryContainer
            } else {
              playlistUnselectedRowColor()
            },
          ).draggableHandle(
            interactionSource = feedback.interactions,
            onDragStarted = {
              onDragStart()
              feedback.start()
            },
          )
      },
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = Icons.RoundedFilled.DragHandle,
      contentDescription = "Drag to reorder",
      tint =
        if (isDragging) {
          MaterialTheme.colorScheme.primary
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        },
      modifier = Modifier.size(24.dp),
    )
  }
}

@Composable
fun PlaylistTrackListItem(
  item: PlaylistItem,
  thumbnailRepository: ThumbnailRepository,
  onClick: () -> Unit,
  skipThumbnail: Boolean = false,
  accentColor: Color,
  isAudioOnly: Boolean = false,
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(12.dp),
  displayPosition: Int = item.index,
  onRemove: () -> Unit = {},
  isSwipeRemovalEnabled: Boolean = false,
  dragHandle: @Composable () -> Unit = {},
) {
  val isAudioItem = item.isAudio || isAudioOnly
  val effectiveItem =
    remember(item, isAudioItem) {
      if (item.isAudio != isAudioItem) item.copy(isAudio = isAudioItem) else item
    }

  val context = LocalContext.current
  val density = LocalDensity.current
  val swipeThresholdPx = with(density) { 64.dp.toPx() }
  val swipeLimitPx = swipeThresholdPx * 1.5f

  var dragOffset by remember(item.queueEntryId) { mutableFloatStateOf(0f) }
  var dragging by remember(item.queueEntryId) { mutableStateOf(false) }
  val swipeOffset =
    animateFloatAsState(
      targetValue = if (dragging) dragOffset else 0f,
      animationSpec = tween(durationMillis = 120),
    ).value

  val rowHorizontalInset = MaterialTheme.spacing.medium
  val rowHorizontalInsetPx = with(density) { rowHorizontalInset.roundToPx().toFloat() }

  Box(
    modifier = modifier.fillMaxWidth().clip(shape),
  ) {
    if (isSwipeRemovalEnabled && swipeOffset != 0f) {
      // Extend the backing strip underneath the moving row's rounded corners,
      // masking its actual outline so translucent rows don't pick up a solid tint.
      // Limiting it to the exposed side also keeps the opposite inset unchanged.
      Box(
        modifier = Modifier.matchParentSize().drawWithContent {
          val rowWidth = (size.width - 2f * rowHorizontalInsetPx).coerceAtLeast(0f)
          val rowLeft = rowHorizontalInsetPx + swipeOffset
          val rowMiddle = (rowLeft + rowWidth / 2f).coerceIn(0f, size.width)
          val rowPath = Path().apply {
            addOutline(shape.createOutline(Size(rowWidth, size.height), layoutDirection, this@drawWithContent))
            translate(Offset(rowLeft, 0f))
          }
          clipRect(
            left = if (swipeOffset < 0f) rowMiddle else 0f,
            right = if (swipeOffset > 0f) rowMiddle else size.width,
          ) {
            clipPath(rowPath, ClipOp.Difference) { this@drawWithContent.drawContent() }
          }
        }.background(MaterialTheme.colorScheme.primaryContainer, shape),
      ) {
        Box(
          modifier = Modifier
            .align(if (swipeOffset > 0f) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
            .absolutePadding(
              left = if (swipeOffset > 0f) rowHorizontalInset else 0.dp,
              right = if (swipeOffset < 0f) rowHorizontalInset else 0.dp,
            ).width(with(density) { abs(swipeOffset).toDp() }),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            Icons.RoundedFilled.Delete,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(24.dp).graphicsLayer {
              alpha = (abs(swipeOffset) / swipeThresholdPx).coerceIn(0f, 1f)
            },
          )
        }
      }
    }
    Surface(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = rowHorizontalInset)
          .graphicsLayer { translationX = swipeOffset }
          .clickable(onClick = onClick)
          // Re-key on the row position: the gesture invokes the removal callback captured here, so a
          // stale key would remove the wrong item after rows shift.
          .pointerInput(item.queueEntryId, displayPosition, isSwipeRemovalEnabled) {
            if (!isSwipeRemovalEnabled) return@pointerInput
            val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              var totalDeltaX = 0f
              var totalDeltaY = 0f
              var dragStarted = false
              try {
                while (true) {
                  val event = awaitPointerEvent()
                  val change = event.changes.firstOrNull { it.id == down.id } ?: break
                  if (!change.pressed) break
                  val currentPos = change.position
                  val prevPos = change.previousPosition
                  totalDeltaX += currentPos.x - prevPos.x
                  totalDeltaY += currentPos.y - prevPos.y
                  if (!dragStarted) {
                    if (change.isConsumed) break
                    if (
                      abs(totalDeltaX) > touchSlop &&
                      abs(totalDeltaX) > abs(totalDeltaY)
                    ) {
                      dragStarted = true
                      dragging = true
                      dragOffset = 0f
                      change.consume()
                    } else if (abs(totalDeltaY) > touchSlop) {
                      // Vertical scrolling took precedence; release the gesture so the list scrolls.
                      break
                    }
                  } else {
                    change.consume()
                    dragOffset =
                      (dragOffset + (currentPos.x - prevPos.x)).coerceIn(
                        -swipeLimitPx,
                        swipeLimitPx,
                      )
                  }
                }
                if (dragStarted) {
                  dragging = false
                  if (abs(dragOffset) >= swipeThresholdPx) {
                    onRemove()
                  } else {
                    dragOffset = 0f
                  }
                }
              } finally {
                if (dragStarted) dragging = false
              }
            }
          },
      color =
        if (effectiveItem.isPlaying) {
          animatedPlayerSheetSelectionColor(true, label = "playlistItemSelection")
        } else {
          playlistUnselectedRowColor()
        },
      border = playerSheetBorder(effectiveItem.isPlaying),
      shape = shape,
    ) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(PlaylistItemInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
      ) {
        // Thumbnail with simple background, episode number, and progress
        Box(
          modifier =
            Modifier
              .then(
                if (isAudioItem) {
                  Modifier.size(56.dp)
                } else {
                  Modifier.width(100.dp).height(56.dp)
                },
              ).clip(RoundedCornerShape(PlaylistThumbnailCorner))
              .background(MaterialTheme.colorScheme.surfaceContainerHigh),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (isAudioItem) Icons.RoundedFilled.Audiotrack else Icons.RoundedFilled.Videocam,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(24.dp),
          )
          if (!skipThumbnail) {
            PlaylistThumbnail(
              item = effectiveItem,
              thumbnailRepository = thumbnailRepository,
              contentDescription =
                androidx.compose.ui.res
                  .stringResource(app.gyrolet.mpvrx.R.string.ui_thumbnail),
              modifier = Modifier.matchParentSize(),
              contentScale = ContentScale.Crop,
            )
          }

        }

        // Track number in its own column between artwork and title (kept off the artwork).
        Text(
          text = "${displayPosition + 1}",
          modifier = Modifier.width(28.dp),
          textAlign = TextAlign.Center,
          style =
            MaterialTheme.typography.labelLarge.copy(
              fontWeight = if (item.isPlaying) FontWeight.Bold else FontWeight.Medium,
            ),
          color = themePlayerTextColor(
            item.isPlaying,
            if (item.isPlaying) {
              accentColor
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
          ),
          maxLines = 1,
        )

        // Title and info
        Column(
          modifier = Modifier.weight(1f).themeTarget(
            ThemeColorRole.PlayerText,
            ThemeColorRole.PlayerSelectedText,
            ThemeColorRole.PlayerUnselectedText,
            ThemeColorRole.PlayerPanel,
            ThemeColorRole.PlayerSelectedPanel,
          ),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = item.title.stripExtension(),
            style =
              MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (item.isPlaying) FontWeight.Bold else FontWeight.Normal,
                color = themePlayerTextColor(
                  item.isPlaying,
                  if (item.isPlaying) {
                    accentColor
                  } else if (item.isWatched) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  } else {
                    MaterialTheme.colorScheme.onSurface
                  },
                ),
              ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )

          if (item.artist.isNotBlank()) {
            Text(
              text = item.artist,
              style = MaterialTheme.typography.bodySmall,
              color = themePlayerTextColor(item.isPlaying, MaterialTheme.colorScheme.onSurfaceVariant),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          // Missing metadata is not a loading state once probing has finished.
          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            // Duration chip
            if (item.duration.isNotEmpty()) {
              Surface(
                color = playlistChipColor(item.isPlaying),
                shape = RoundedCornerShape(4.dp),
              ) {
                Text(
                  text = item.duration,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  style =
                    MaterialTheme.typography.labelSmall.copy(
                      fontSize = 10.sp,
                    ),
                  color = themePlayerTextColor(item.isPlaying, if (item.isPlaying) accentColor else MaterialTheme.colorScheme.onSurfaceVariant),
                )
              }
            } else if (item.metadataLoading) {
              LoadingChip(width = 40.dp)
            }

            // Resolution chip
            if (item.resolution.isNotEmpty()) {
              Surface(
                color = playlistChipColor(item.isPlaying),
                shape = RoundedCornerShape(4.dp),
              ) {
                Text(
                  text = item.resolution,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  style =
                    MaterialTheme.typography.labelSmall.copy(
                      fontSize = 10.sp,
                    ),
                  color = themePlayerTextColor(item.isPlaying, if (item.isPlaying) accentColor else MaterialTheme.colorScheme.onSurfaceVariant),
                )
              }
            } else if (!item.isAudio && item.metadataLoading) {
              LoadingChip(width = 60.dp)
            }
          }
        }

        // Status badges
        when {
          item.isPlaying -> {
            val paused by PlaybackSession.propBoolean["pause"].collectAsState()
            val isPlaybackActive = paused != true
            Surface(
              color = accentColor.copy(alpha = 0.15f),
              shape = TrackShape,
            ) {
              Box(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) {
                MiniAudioVisualizer(
                  isPlaying = isPlaybackActive,
                  color = accentColor,
                  modifier = Modifier.size(width = 16.dp, height = 14.dp),
                )
              }
            }
          }
        }

        dragHandle()
      }
    }
  }
}

@Composable
fun PlaylistTrackGridItem(
  item: PlaylistItem,
  thumbnailRepository: ThumbnailRepository,
  onClick: () -> Unit,
  skipThumbnail: Boolean = false,
  isAudioOnly: Boolean = false,
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(12.dp),
  cardWidth: Dp = 200.dp,
) {
  val isAudioItem = item.isAudio || isAudioOnly
  val effectiveItem =
    remember(item, isAudioItem) {
      if (item.isAudio != isAudioItem) item.copy(isAudio = isAudioItem) else item
    }

  val accentColor = MaterialTheme.colorScheme.primary

  // YouTube-style vertical card
  Surface(
    modifier =
      modifier
        .then(if (cardWidth == Dp.Unspecified) Modifier.fillMaxWidth() else Modifier.width(cardWidth))
        .clip(shape)
        .clickable(onClick = onClick),
    color =
      if (effectiveItem.isPlaying) {
        animatedPlayerSheetSelectionColor(true, label = "playlistItemSelection")
      } else {
        playlistUnselectedRowColor()
      },
    border = playerSheetBorder(effectiveItem.isPlaying),
    shape = shape,
  ) {
    Column(
      modifier = Modifier.padding(PlaylistItemInset),
      verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
    ) {
      // Thumbnail with 1:1 aspect ratio for audio, fixed height for video
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .then(
              if (isAudioItem) {
                Modifier.aspectRatio(1f)
              } else if (cardWidth == Dp.Unspecified || cardWidth < 200.dp) {
                Modifier.aspectRatio(16f / 9f)
              } else {
                Modifier.height(112.dp)
              },
            ).clip(RoundedCornerShape(PlaylistThumbnailCorner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = if (isAudioItem) Icons.RoundedFilled.Audiotrack else Icons.RoundedFilled.Videocam,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
          modifier = Modifier.size(32.dp),
        )
        if (!skipThumbnail) {
          PlaylistThumbnail(
            item = effectiveItem,
            thumbnailRepository = thumbnailRepository,
            contentDescription =
              androidx.compose.ui.res
                .stringResource(app.gyrolet.mpvrx.R.string.ui_thumbnail),
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
          )
        }

        // Duration badge in bottom-right
        if (item.duration.isNotEmpty()) {
          Box(
            modifier =
              Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .background(
                  color = Color.Black.copy(alpha = 0.8f),
                  shape = RoundedCornerShape(4.dp),
                ).padding(horizontal = 6.dp, vertical = 2.dp),
          ) {
            Text(
              text = item.duration,
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Medium,
                ),
              color = Color.White,
            )
          }
        } else if (item.metadataLoading) {
          // Loading duration badge
          Box(
            modifier =
              Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp),
          ) {
            LoadingChip(width = 40.dp, height = 18.dp, isDark = true)
          }
        }

        // Playing indicator overlay
        if (item.isPlaying) {
          Box(
            modifier =
              Modifier
                .matchParentSize()
                .background(
                  brush =
                    Brush.verticalGradient(
                      colors =
                        listOf(
                          accentColor.copy(alpha = 0.3f),
                          accentColor.copy(alpha = 0.1f),
                        ),
                    ),
                ),
          )
        }
      }

      // Title and metadata
      Column(
        modifier = Modifier.themeTarget(
          ThemeColorRole.PlayerText,
          ThemeColorRole.PlayerSelectedText,
          ThemeColorRole.PlayerUnselectedText,
          ThemeColorRole.PlayerPanel,
          ThemeColorRole.PlayerSelectedPanel,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = item.title.stripExtension(),
          modifier = Modifier.height(44.dp),
          style =
            MaterialTheme.typography.bodyMedium.copy(
              fontWeight = if (item.isPlaying) FontWeight.Bold else FontWeight.Medium,
              fontSize = 14.sp,
              color = themePlayerTextColor(
                item.isPlaying,
                if (item.isPlaying) {
                  accentColor
                } else if (item.isWatched) {
                  MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                  MaterialTheme.colorScheme.onSurface
                },
              ),
            ),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )

        if (item.artist.isNotBlank()) {
          Text(
            text = item.artist,
            style = MaterialTheme.typography.bodySmall,
            color = themePlayerTextColor(item.isPlaying, MaterialTheme.colorScheme.onSurfaceVariant),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        // Resolution and status
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // Track number beside the metadata chips (kept off the artwork).
          Text(
            text = "${item.index + 1}",
            style =
              MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (item.isPlaying) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
              ),
            color = themePlayerTextColor(
              item.isPlaying,
              if (item.isPlaying) {
                accentColor
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            ),
            maxLines = 1,
          )

          // Resolution chip
          if (item.resolution.isNotEmpty()) {
            Surface(
              color = playlistChipColor(item.isPlaying),
              shape = RoundedCornerShape(4.dp),
            ) {
              Text(
                text = item.resolution,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                style =
                  MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                  ),
                color = themePlayerTextColor(item.isPlaying, if (item.isPlaying) accentColor else MaterialTheme.colorScheme.onSurfaceVariant),
              )
            }
          } else if (!item.isAudio) {
            LoadingChip(width = 60.dp)
          }

          if (item.isPlaying) {
            val paused by PlaybackSession.propBoolean["pause"].collectAsState()
            val isPlaybackActive = paused != true
            Surface(
              color = accentColor.copy(alpha = 0.15f),
              shape = RoundedCornerShape(4.dp),
            ) {
              Box(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
              ) {
                MiniAudioVisualizer(
                  isPlaying = isPlaybackActive,
                  color = accentColor,
                  modifier = Modifier.size(width = 14.dp, height = 12.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun LoadingChip(
  width: androidx.compose.ui.unit.Dp,
  height: androidx.compose.ui.unit.Dp = 18.dp,
  isDark: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
  val shimmerTranslate =
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1000f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "shimmer",
    )

  val baseColor =
    if (isDark) {
      Color.White.copy(alpha = 0.1f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerHighest
    }

  val shimmerColor =
    if (isDark) {
      Color.White.copy(alpha = 0.2f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerHigh
    }

  Box(
    modifier =
      modifier
        .width(width)
        .height(height)
        .clip(RoundedCornerShape(4.dp))
        // Read the sweep while drawing so the chip redraws each frame without recomposing.
        .drawBehind {
          drawRect(
            Brush.linearGradient(
              colors =
                listOf(
                  baseColor,
                  shimmerColor,
                  baseColor,
                ),
              start = Offset(shimmerTranslate.value - 200f, 0f),
              end = Offset(shimmerTranslate.value, 0f),
            ),
          )
        },
  )
}

private fun String.stripExtension(): String {
  val dotIndex = lastIndexOf('.')
  if (dotIndex <= 0) return this
  val ext = substring(dotIndex + 1)
  return if (ext.length in 2..5 && ext.none { it.isWhitespace() }) substring(0, dotIndex) else this
}

/**
 * Unselected playlist rows read the shared frosted palette on a liquid-glass sheet and
 * keep their plain, non-glass container when the sheet is solid.
 */
@Composable
private fun playlistUnselectedRowColor(): Color =
  if (app.gyrolet.mpvrx.presentation.components.LocalOverlayStyle.current || LocalPlayerGlassSurfaceActive.current) {
    playerSheetSelectionColor(false)
  } else {
    themeComponentSurfaceColor(ThemeColorRole.PlayerPanel, MaterialTheme.colorScheme.surfaceContainerLow)
  }

/** Small duration/resolution/status chips, translated the same way as the rows. */
@Composable
private fun playlistChipColor(isPlaying: Boolean): Color =
  when {
    isPlaying -> MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
    LocalPlayerGlassSurfaceActive.current -> playerSheetSelectionColor(false)
    else -> MaterialTheme.colorScheme.surfaceContainerHighest
  }

private const val PLAYLIST_SCROLL_APPROACH_ITEMS = 6
