/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.downloads

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.download.AppDownload
import app.gyrolet.mpvrx.domain.download.AppDownloadManager
import app.gyrolet.mpvrx.domain.download.AppDownloadStatus
import app.gyrolet.mpvrx.domain.download.YtdlpDownloadEngine
import app.gyrolet.mpvrx.domain.download.formatBytes
import app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository
import app.gyrolet.mpvrx.domain.thumbnail.getArtwork
import app.gyrolet.mpvrx.preferences.DownloadPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.DeleteSizeButton
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.ui.browser.LocalNavigationBarHeight
import app.gyrolet.mpvrx.ui.browser.NavigationBarSelectionEffect
import app.gyrolet.mpvrx.ui.browser.cards.SelectionIndicator
import app.gyrolet.mpvrx.ui.browser.cards.animatedSelectionColor
import app.gyrolet.mpvrx.ui.browser.cards.mediaCardClickable
import app.gyrolet.mpvrx.ui.browser.components.BrowserTopBar
import app.gyrolet.mpvrx.ui.browser.fab.FabPlacement
import app.gyrolet.mpvrx.ui.browser.selection.rememberSelectionManager
import app.gyrolet.mpvrx.ui.browser.states.EmptyState
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import app.gyrolet.mpvrx.ui.theme.themeProgressColor
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.ui.utils.BottomOverlayAwareScreen
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.popSafely
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics
import app.gyrolet.mpvrx.utils.media.MediaUtils
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import java.io.File
import java.util.Locale
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog as AlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton
import app.gyrolet.mpvrx.presentation.components.AppTextField as OutlinedTextField
import app.gyrolet.mpvrx.ui.components.AppToast as Toast

@Serializable
object DownloadsScreen : BottomOverlayAwareScreen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val haptics = rememberAppHaptics()
    val downloadManager = koinInject<AppDownloadManager>()
    val ytdlpEngine = koinInject<YtdlpDownloadEngine>()
    val downloadPreferences = koinInject<DownloadPreferences>()
    val locationPath by downloadPreferences.downloadLocationPath.collectAsState()
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var expandedSeries by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var pendingYtdlpDelete by remember { mutableStateOf<YtdlpDownloadEngine.Job?>(null) }
    var pendingDelete by remember { mutableStateOf<AppDownload?>(null) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }

    val downloads by downloadManager.downloads.collectAsState()
    val ytdlpJobs by ytdlpEngine.jobs.collectAsState()
    val activeSnapshot by downloadManager.activeSnapshot.collectAsState()

    val locationPicker =
      rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val _ =
          runCatching {
            context.contentResolver.takePersistableUriPermission(
              uri,
              Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
          }
        val resolved = downloadManager.locations.setLocationFromTree(uri)
        if (resolved == null) {
          Toast.makeText(context, R.string.downloads_location_invalid, Toast.LENGTH_LONG).show()
        }
      }

    val counts =
      DownloadFilter.entries.associateWith { category ->
        downloads.count { category.matches(it) } + ytdlpJobs.count { category.matches(it) }
      }
    val search = query.trim()
    val matchingDownloads =
      downloads.filter {
        filter.matches(it) &&
          (
            search.isEmpty() ||
              it.displayTitle.contains(search, true) ||
              it.entity.fileName.contains(search, true) ||
              it.entity.jellyfinSeriesName.orEmpty().contains(search, true)
          )
      }
    val matchingYtdlp =
      ytdlpJobs.filter {
        filter.matches(it) &&
          (search.isEmpty() || it.title.contains(search, true) || it.outputFile.orEmpty().contains(search, true))
      }

    val completedDownloads = remember(matchingDownloads) { matchingDownloads.filter { it.isCompleted } }
    val completedYtdlp =
      remember(matchingYtdlp) { matchingYtdlp.filter { it.state == YtdlpDownloadEngine.JobState.SUCCESS } }
    val seriesGroups = remember(completedDownloads) { groupJellyfinSeries(completedDownloads) }
    val standaloneDownloads =
      remember(completedDownloads) { completedDownloads.filter { it.entity.jellyfinSeriesName.isNullOrBlank() } }

    val selectableItems =
      remember(completedYtdlp, seriesGroups, standaloneDownloads) {
        buildList {
          completedYtdlp.forEach { add(SelectableDownload.Ytdlp(it)) }
          seriesGroups.forEach { series ->
            series.allEpisodes.forEach { add(SelectableDownload.App(it)) }
          }
          standaloneDownloads.forEach { add(SelectableDownload.App(it)) }
        }
      }

    val selectionManager =
      rememberSelectionManager(
        items = selectableItems,
        getId = { it.key },
        onDeleteItems = { items, deleteFiles ->
          items.forEach { item ->
            when (item) {
              is SelectableDownload.App -> downloadManager.remove(item.download, deleteFile = deleteFiles)
              is SelectableDownload.Ytdlp -> ytdlpEngine.remove(item.job.id, deleteFiles = deleteFiles)
            }
          }
          items.size to 0
        },
      )

    BackHandler(enabled = selectionManager.isInSelectionMode) {
      selectionManager.clear()
    }
    NavigationBarSelectionEffect(inSelectionMode = selectionManager.isInSelectionMode)

    fun toggleSelectionGroup(groupItems: List<SelectableDownload>) {
      if (groupItems.isEmpty()) return
      val allSelected = groupItems.all { selectionManager.isSelected(it) }
      if (allSelected) {
        groupItems.forEach { item ->
          if (selectionManager.isSelected(item)) selectionManager.toggle(item)
        }
        haptics.selection(false)
      } else {
        groupItems.forEach { item -> selectionManager.select(item) }
        haptics.selection(true)
      }
    }

    Scaffold(
      contentWindowInsets = FabPlacement.scaffoldInsets(),
      topBar = {
        BrowserTopBar(
          title = stringResource(R.string.downloads_title),
          isInSelectionMode = selectionManager.isInSelectionMode,
          selectedCount = selectionManager.selectedCount,
          totalCount = selectableItems.size,
          onCancelSelection = { selectionManager.clear() },
          onBackClick = { backStack.popSafely() },
          onDeleteClick = { showBatchDeleteDialog = true },
          isSingleSelection = selectionManager.isSingleSelection,
          onSelectAll = { selectionManager.selectAll() },
          onInvertSelection = { selectionManager.invertSelection() },
          onDeselectAll = { selectionManager.clear() },
          forceHeadlineSmall = true,
          colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
      },
    ) { padding ->
      LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding =
          PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = LocalNavigationBarHeight.current + 12.dp),
        verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
      ) {
        item(key = "overview") {
          DownloadOverview(filter = filter, counts = counts, onSelect = { filter = it })
        }
        item(key = "search") {
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            label = { Text(stringResource(R.string.downloads_search_hint)) },
            leadingIcon = { Icon(Icons.RoundedFilled.Search, contentDescription = null) },
            trailingIcon = {
              if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }) {
                  Icon(Icons.RoundedFilled.Close, contentDescription = stringResource(R.string.search_clear_query))
                }
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
          )
        }
        item(key = "location") {
          DownloadLocationCard(
            path = locationPath.ifBlank { downloadManager.locations.defaultRoot().absolutePath },
            isCustom = locationPath.isNotBlank(),
            onPick = { locationPicker.launch(null) },
            onReset = { downloadManager.locations.clearCustomLocation() },
          )
        }

        if (matchingDownloads.isEmpty() && matchingYtdlp.isEmpty()) {
          item(key = "empty") {
            EmptyState(
              icon = Icons.RoundedFilled.FileDownload,
              title =
                stringResource(
                  if (downloads.isEmpty() &&
                    ytdlpJobs.isEmpty()
                  ) {
                    R.string.downloads_empty
                  } else {
                    R.string.ui_no_results_found
                  },
                ),
              message =
                stringResource(
                  if (downloads.isEmpty() &&
                    ytdlpJobs.isEmpty()
                  ) {
                    R.string.downloads_empty_hint
                  } else {
                    R.string.downloads_no_matches_hint
                  },
                ),
              modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
          }
        }

        for (category in listOf(DownloadFilter.ACTIVE, DownloadFilter.ATTENTION)) {
          val activeDownloads = matchingDownloads.filter { category.matches(it) }
          val activeYtdlp = matchingYtdlp.filter { category.matches(it) }
          val count = activeDownloads.size + activeYtdlp.size
          if (count == 0) continue
          item(key = "header_$category", contentType = "section_header") {
            SectionHeader(stringResource(category.label), count)
          }
          itemsIndexed(
            activeYtdlp,
            key = { _, job -> "ytdlp_${job.id}" },
            contentType = { _, _ -> "ytdlp_job" },
          ) { index, job ->
            YtdlpJobRow(
              job = job,
              shape = rememberConnectedShape(index, count, ConnectedLayout.Vertical),
              onCancel = { ytdlpEngine.cancel(job.id) },
              onRetry = { ytdlpEngine.retry(job.id) },
              onRemove = { ytdlpEngine.remove(job.id) },
            )
          }
          itemsIndexed(
            activeDownloads,
            key = { _, download -> "dl_${download.id}" },
            contentType = { _, _ -> "active_download" },
          ) { index, download ->
            ActiveDownloadRow(
              download = download,
              shape = rememberConnectedShape(index + activeYtdlp.size, count, ConnectedLayout.Vertical),
              speedBytesPerSec = activeSnapshot?.takeIf { it.id == download.id }?.speedBytesPerSec ?: 0L,
              onRetry = { downloadManager.retry(download.id) },
              onCancel = { downloadManager.remove(download, deleteFile = true) },
            )
          }
        }

        val completedCount = completedDownloads.size + completedYtdlp.size
        val topLevelCompletedCount = completedYtdlp.size + seriesGroups.size + standaloneDownloads.size
        if (completedCount > 0) {
          item(
            key = "completed_header",
            contentType = "section_header",
          ) { SectionHeader(stringResource(R.string.downloads_completed_section), completedCount) }
          itemsIndexed(
            completedYtdlp,
            key = { _, job -> "ytdlp_done_${job.id}" },
            contentType = { _, _ -> "completed" },
          ) { index, job ->
            val selectable = SelectableDownload.Ytdlp(job)
            val isSelected = selectionManager.isSelected(selectable)
            val playable = job.outputFile?.let { File(it).isFile } == true
            val onPlay = {
              job.outputFile?.let { path ->
                MediaUtils.playFile(source = path, context = context, launchSource = "downloads", title = job.title)
              }
              Unit
            }
            CompletedRow(
              title = job.title,
              shape = rememberConnectedShape(index, topLevelCompletedCount, ConnectedLayout.Vertical),
              subtitle = job.outputFile?.let { File(it).name }.orEmpty(),
              posterUrl = job.posterUrl,
              mediaPath = job.outputFile,
              playable = playable,
              selected = isSelected,
              inSelectionMode = selectionManager.isInSelectionMode,
              onClick = {
                if (selectionManager.isInSelectionMode) {
                  selectionManager.toggleFromUser(selectable)
                } else if (playable) {
                  onPlay()
                }
              },
              onLongClick = { selectionManager.handleLongClick(selectable) },
              onPlay = onPlay,
              onDelete = { pendingYtdlpDelete = job },
            )
          }
          seriesGroups.forEachIndexed { seriesIndex, series ->
            val isExpanded = search.isNotEmpty() || series.seriesName in expandedSeries
            val seriesSelectableItems = series.allEpisodes.map(SelectableDownload::App)
            val selectedInSeries = seriesSelectableItems.count { selectionManager.isSelected(it) }
            val allSeriesSelected = selectedInSeries == seriesSelectableItems.size && seriesSelectableItems.isNotEmpty()
            item(
              key = "series_${series.seriesName}",
              contentType = "series_group",
            ) {
              SeriesGroupCard(
                series = series,
                shape =
                  rememberConnectedShape(
                    completedYtdlp.size + seriesIndex,
                    topLevelCompletedCount,
                    ConnectedLayout.Vertical,
                  ),
                expanded = isExpanded,
                selected = allSeriesSelected,
                selectedCount = selectedInSeries,
                inSelectionMode = selectionManager.isInSelectionMode,
                onClick = {
                  expandedSeries =
                    if (series.seriesName in expandedSeries) {
                      expandedSeries - series.seriesName
                    } else {
                      expandedSeries + series.seriesName
                    }
                },
                onLongClick = { toggleSelectionGroup(seriesSelectableItems) },
              )
            }
            if (isExpanded) {
              series.seasons.forEach { season ->
                val seasonSelectableItems = season.episodes.map(SelectableDownload::App)
                val allSeasonSelected =
                  seasonSelectableItems.isNotEmpty() && seasonSelectableItems.all { selectionManager.isSelected(it) }
                item(
                  key = "season_${series.seriesName}_${season.seasonNumber ?: -1}",
                  contentType = "season_header",
                ) {
                  SeasonGroupHeader(
                    season = season,
                    selected = allSeasonSelected,
                    inSelectionMode = selectionManager.isInSelectionMode,
                    onClick = {
                      if (selectionManager.isInSelectionMode) {
                        toggleSelectionGroup(seasonSelectableItems)
                      }
                    },
                    onLongClick = { toggleSelectionGroup(seasonSelectableItems) },
                  )
                }
                itemsIndexed(
                  season.episodes,
                  key = { _, ep -> "dl_ep_${ep.id}" },
                  contentType = { _, _ -> "completed_episode" },
                ) { epIndex, ep ->
                  val selectable = SelectableDownload.App(ep)
                  val isSelected = selectionManager.isSelected(selectable)
                  val onPlay = {
                    MediaUtils.playFile(
                      source = ep.file.absolutePath,
                      context = context,
                      launchSource = "downloads",
                      title = ep.displayTitle,
                      subtitles = downloadManager.sidecarSubtitles(ep).map { Uri.fromFile(it) },
                      posterUrl = ep.entity.posterUrl,
                      isAudio = ep.entity.isAudio,
                    )
                  }
                  CompletedRow(
                    title = formatEpisodeTitle(ep),
                    shape = rememberConnectedShape(epIndex, season.episodes.size, ConnectedLayout.Vertical),
                    posterUrl = ep.entity.posterUrl,
                    mediaPath = ep.file.absolutePath,
                    subtitle =
                      buildString {
                        if (ep.entity.totalBytes > 0) {
                          append(formatBytes(ep.entity.totalBytes))
                        } else {
                          append(ep.entity.fileName)
                        }
                      },
                    playable = ep.isPlayable,
                    selected = isSelected,
                    inSelectionMode = selectionManager.isInSelectionMode,
                    modifier = Modifier.padding(start = 12.dp),
                    onClick = {
                      if (selectionManager.isInSelectionMode) {
                        selectionManager.toggleFromUser(selectable)
                      } else if (ep.isPlayable) {
                        onPlay()
                      }
                    },
                    onLongClick = { selectionManager.handleLongClick(selectable) },
                    onPlay = onPlay,
                    onDelete = { pendingDelete = ep },
                  )
                }
              }
            }
          }
          itemsIndexed(
            standaloneDownloads,
            key = { _, download -> "dl_done_${download.id}" },
            contentType = { _, _ -> "completed" },
          ) { index, download ->
            val selectable = SelectableDownload.App(download)
            val isSelected = selectionManager.isSelected(selectable)
            val onPlay = {
              MediaUtils.playFile(
                source = download.file.absolutePath,
                context = context,
                launchSource = "downloads",
                title = download.displayTitle,
                subtitles = downloadManager.sidecarSubtitles(download).map { Uri.fromFile(it) },
                posterUrl = download.entity.posterUrl,
                isAudio = download.entity.isAudio,
              )
            }
            CompletedRow(
              title = download.displayTitle,
              shape =
                rememberConnectedShape(
                  completedYtdlp.size + seriesGroups.size + index,
                  topLevelCompletedCount,
                  ConnectedLayout.Vertical,
                ),
              posterUrl = download.entity.posterUrl,
              mediaPath = download.file.absolutePath,
              subtitle =
                buildString {
                  append(download.entity.fileName)
                  if (download.entity.totalBytes > 0) {
                    append("  •  ")
                    append(formatBytes(download.entity.totalBytes))
                  }
                },
              playable = download.isPlayable,
              selected = isSelected,
              inSelectionMode = selectionManager.isInSelectionMode,
              onClick = {
                if (selectionManager.isInSelectionMode) {
                  selectionManager.toggleFromUser(selectable)
                } else if (download.isPlayable) {
                  onPlay()
                }
              },
              onLongClick = { selectionManager.handleLongClick(selectable) },
              onPlay = onPlay,
              onDelete = { pendingDelete = download },
            )
          }
        }
      }
    }

    pendingYtdlpDelete?.let { job ->
      DeleteDownloadDialog(
        title = job.title,
        paths = (job.artifactFiles + listOfNotNull(job.outputFile)).toList(),
        onDismissRequest = { pendingYtdlpDelete = null },
        onDelete = {
          ytdlpEngine.remove(job.id, deleteFiles = true)
          pendingYtdlpDelete = null
        },
      )
    }

    pendingDelete?.let { download ->
      DeleteDownloadDialog(
        title = download.displayTitle,
        paths = listOf(download.file.absolutePath),
        onDismissRequest = { pendingDelete = null },
        onDelete = {
          downloadManager.remove(download, deleteFile = true)
          pendingDelete = null
        },
      )
    }

    val selectedForBatchDelete = if (showBatchDeleteDialog) selectionManager.getSelectedItems() else emptyList()
    if (showBatchDeleteDialog && selectedForBatchDelete.isNotEmpty()) {
      val label =
        if (selectedForBatchDelete.size == 1) {
          selectedForBatchDelete.first().displayTitle
        } else {
          "${selectedForBatchDelete.size} downloads"
        }
      DeleteDownloadDialog(
        title = label,
        paths = selectedForBatchDelete.flatMap { it.deletePaths },
        onDismissRequest = { showBatchDeleteDialog = false },
        onDelete = {
          selectedForBatchDelete.forEach { item ->
            when (item) {
              is SelectableDownload.App -> downloadManager.remove(item.download, deleteFile = true)
              is SelectableDownload.Ytdlp -> ytdlpEngine.remove(item.job.id, deleteFiles = true)
            }
          }
          selectionManager.clear()
          showBatchDeleteDialog = false
        },
      )
    }
  }
}

@Composable
private fun DeleteDownloadDialog(
  title: String,
  paths: List<String>,
  onDismissRequest: () -> Unit,
  onDelete: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismissRequest,
    title = { Text(stringResource(R.string.downloads_delete_confirm_title)) },
    text = { Text(stringResource(R.string.downloads_delete_confirm_message, title)) },
    confirmButton = { DeleteSizeButton(paths = paths, onClick = onDelete) },
    dismissButton = {
      TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.generic_cancel)) }
    },
  )
}

private enum class DownloadFilter(
  val label: Int,
) {
  ALL(R.string.downloads_all),
  ACTIVE(R.string.downloads_active_section),
  COMPLETED(R.string.downloads_completed_section),
  ATTENTION(R.string.downloads_attention_section),
  ;

  fun matches(download: AppDownload): Boolean =
    when (this) {
      ALL -> true
      ACTIVE -> download.isActive
      COMPLETED -> download.isCompleted
      ATTENTION -> download.status == AppDownloadStatus.FAILED || download.status == AppDownloadStatus.CANCELLED
    }

  fun matches(job: YtdlpDownloadEngine.Job): Boolean =
    when (this) {
      ALL -> true
      ACTIVE -> job.isActive
      COMPLETED -> job.state == YtdlpDownloadEngine.JobState.SUCCESS
      ATTENTION ->
        job.state == YtdlpDownloadEngine.JobState.FAILED ||
          job.state == YtdlpDownloadEngine.JobState.CANCELLED
    }
}

@Composable
private fun DownloadOverview(
  filter: DownloadFilter,
  counts: Map<DownloadFilter, Int>,
  onSelect: (DownloadFilter) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().selectableGroup(),
    verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
  ) {
    DownloadFilter.entries.chunked(2).forEachIndexed { row, filters ->
      Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
      ) {
        filters.forEachIndexed { column, category ->
          val isSelected = category == filter
          Surface(
            onClick = { onSelect(category) },
            modifier =
              Modifier.weight(1f).fillMaxHeight().semantics {
                selected = isSelected
                role = Role.RadioButton
              },
            shape = rememberConnectedShape(row * 2 + column, 4, ConnectedLayout.Grid, columns = 2),
            color =
              if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceContainer
              },
            contentColor =
              if (isSelected) {
                MaterialTheme.colorScheme.onPrimaryContainer
              } else {
                MaterialTheme.colorScheme.onSurface
              },
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = counts.getValue(category).toString(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
              )
              Text(text = stringResource(category.label), style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SectionHeader(
  title: String,
  count: Int,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)
        .semantics { heading() },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.weight(1f),
    )
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
      Text(
        count.toString(),
        Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

@Composable
private fun DownloadLocationCard(
  path: String,
  isCustom: Boolean,
  onPick: () -> Unit,
  onReset: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(AppConnectedShapeTokens.outerCorner),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        Icons.RoundedFilled.Folder,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(24.dp),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = stringResource(R.string.downloads_location),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = if (isCustom) path else stringResource(R.string.downloads_location_default),
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (isCustom) {
        IconButton(onClick = onReset) {
          Icon(
            Icons.RoundedFilled.Close,
            contentDescription = stringResource(R.string.downloads_location_reset),
            modifier = Modifier.size(20.dp),
          )
        }
      }
      IconButton(onClick = onPick) {
        Icon(
          Icons.RoundedFilled.Edit,
          contentDescription = stringResource(R.string.downloads_location),
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

private sealed interface SelectableDownload {
  val key: String
  val displayTitle: String
  val deletePaths: List<String>

  data class App(
    val download: AppDownload,
  ) : SelectableDownload {
    override val key: String = "dl_${download.id}"
    override val displayTitle: String = download.displayTitle
    override val deletePaths: List<String> = listOf(download.file.absolutePath)
  }

  data class Ytdlp(
    val job: YtdlpDownloadEngine.Job,
  ) : SelectableDownload {
    override val key: String = "ytdlp_${job.id}"
    override val displayTitle: String = job.title
    override val deletePaths: List<String> = (job.artifactFiles + listOfNotNull(job.outputFile)).toList()
  }
}

private data class SeasonGroup(
  val seasonNumber: Int?,
  val episodes: List<AppDownload>,
) {
  val totalBytes: Long = episodes.sumOf { it.entity.totalBytes.coerceAtLeast(0L) }
  val label: String = seasonNumber?.let { "Season $it" } ?: "Episodes"
}

private data class SeriesGroup(
  val seriesName: String,
  val seasons: List<SeasonGroup>,
) {
  val allEpisodes: List<AppDownload> = seasons.flatMap { it.episodes }
  val episodeCount: Int = allEpisodes.size
  val seasonCount: Int = seasons.size
  val totalBytes: Long = allEpisodes.sumOf { it.entity.totalBytes.coerceAtLeast(0L) }
  val posterUrl: String? = allEpisodes.firstNotNullOfOrNull { it.entity.posterUrl?.takeIf(String::isNotBlank) }
  val fallbackMediaPath: String? = allEpisodes.firstOrNull()?.file?.absolutePath
}

private fun groupJellyfinSeries(completedDownloads: List<AppDownload>): List<SeriesGroup> =
  completedDownloads
    .filter { !it.entity.jellyfinSeriesName.isNullOrBlank() }
    .groupBy { it.entity.jellyfinSeriesName!!.trim() }
    .entries
    .sortedBy { it.key.lowercase(Locale.US) }
    .map { (seriesName, episodes) ->
      val seasons =
        episodes
          .groupBy { it.entity.seasonNumber }
          .entries
          .sortedBy { it.key ?: Int.MAX_VALUE }
          .map { (seasonNumber, seasonEpisodes) ->
            SeasonGroup(
              seasonNumber = seasonNumber,
              episodes =
                seasonEpisodes.sortedWith(
                  compareBy<AppDownload> { it.entity.episodeNumber ?: Int.MAX_VALUE }
                    .thenBy { it.displayTitle.lowercase(Locale.US) },
                ),
            )
          }
      SeriesGroup(seriesName = seriesName, seasons = seasons)
    }

private fun formatEpisodeTitle(download: AppDownload): String {
  val ep = download.entity.episodeNumber
  return if (ep != null) {
    "E%02d • %s".format(Locale.US, ep, download.displayTitle)
  } else {
    download.displayTitle
  }
}

@Composable
private fun DownloadThumbnail(
  posterUrl: String?,
  mediaPath: String?,
  selected: Boolean = false,
) {
  val repository = koinInject<ThumbnailRepository>()
  val revision by repository.cacheRevision.collectAsState()
  val generator by koinInject<app.gyrolet.mpvrx.preferences.BrowserPreferences>().thumbnailGenerator.collectAsState()
  val density = LocalDensity.current
  val widthPx = with(density) { 88.dp.roundToPx() }
  val heightPx = (widthPx * 9f / 16f).toInt().coerceAtLeast(1)
  val localThumbnail by produceState<ImageBitmap?>(null, mediaPath, widthPx, heightPx, generator, revision) {
    value = null
    if (!mediaPath.isNullOrBlank()) {
      val audio =
        mediaPath.substringAfterLast('.', "").lowercase() in
          app.gyrolet.mpvrx.utils.storage.FileTypeUtils.AUDIO_EXTENSIONS
      value = repository.getArtwork(mediaPath, isAudio = audio, widthPx = widthPx, heightPx = heightPx)?.asImageBitmap()
    }
  }
  Box(
    modifier =
      Modifier
        .width(88.dp)
        .aspectRatio(16f / 9f)
        .clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      Icons.RoundedFilled.FileDownload,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(24.dp),
    )
    localThumbnail?.let { bitmap ->
      Image(
        bitmap = bitmap,
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
    }
    posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
      RemoteImage(
        url = url,
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
        maxDimensionPx = 256,
      )
    }
    SelectionIndicator(
      selected = selected,
      modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
    )
  }
}

@Composable
private fun SeriesGroupCard(
  series: SeriesGroup,
  shape: Shape,
  expanded: Boolean,
  selected: Boolean,
  selectedCount: Int,
  inSelectionMode: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
) {
  val containerColor =
    animatedSelectionColor(
      selected = selected,
      unselectedColor = MaterialTheme.colorScheme.surfaceContainer,
    )
  val subtitle =
    buildString {
      append(if (series.seasonCount == 1) "1 season" else "${series.seasonCount} seasons")
      append("  •  ")
      append(if (series.episodeCount == 1) "1 episode" else "${series.episodeCount} episodes")
      if (series.totalBytes > 0L) {
        append("  •  ")
        append(formatBytes(series.totalBytes))
      }
    }
  Card(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .mediaCardClickable(onClick = onClick, onLongClick = onLongClick),
    shape = shape,
    colors =
      CardDefaults.cardColors(
        containerColor = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      DownloadThumbnail(
        posterUrl = series.posterUrl,
        mediaPath = series.fallbackMediaPath,
        selected = selected,
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = series.seriesName,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (inSelectionMode && selectedCount > 0 && !selected) {
        Surface(
          shape = RoundedCornerShape(50),
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Text(
            text = "$selectedCount/${series.episodeCount}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }
      Icon(
        if (expanded) Icons.RoundedFilled.ExpandLess else Icons.RoundedFilled.ExpandMore,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(24.dp),
      )
    }
  }
}

@Composable
private fun SeasonGroupHeader(
  season: SeasonGroup,
  selected: Boolean,
  inSelectionMode: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
) {
  val containerColor =
    animatedSelectionColor(
      selected = selected,
      unselectedColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    )
  val shape = RoundedCornerShape(12.dp)
  Surface(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, top = 4.dp)
        .clip(shape)
        .mediaCardClickable(onClick = onClick, onLongClick = onLongClick),
    shape = shape,
    color = containerColor,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = season.label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.weight(1f),
      )
      Text(
        text =
          buildString {
            append(if (season.episodes.size == 1) "1 ep" else "${season.episodes.size} eps")
            if (season.totalBytes > 0L) {
              append(" • ")
              append(formatBytes(season.totalBytes))
            }
          },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (inSelectionMode || selected) {
        SelectionIndicator(selected = selected)
      }
    }
  }
}

@Composable
private fun DownloadMediaRow(
  title: String,
  shape: Shape,
  subtitle: String,
  posterUrl: String?,
  mediaPath: String? = null,
  isError: Boolean = false,
  selected: Boolean = false,
  progress: Float? = null,
  indeterminate: Boolean = false,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  showActions: Boolean = true,
  actions: @Composable RowScope.() -> Unit,
) {
  val containerColor =
    if (isError) {
      MaterialTheme.colorScheme.errorContainer
    } else {
      animatedSelectionColor(
        selected = selected,
        unselectedColor = MaterialTheme.colorScheme.surfaceContainerLow,
      )
    }
  val clickableModifier =
    if (onClick != null || onLongClick != null) {
      Modifier.clip(shape).mediaCardClickable(onClick = onClick ?: {}, onLongClick = onLongClick)
    } else {
      Modifier
    }
  Card(
    modifier = modifier.fillMaxWidth().then(clickableModifier),
    shape = shape,
    colors =
      CardDefaults.cardColors(
        containerColor = containerColor,
        contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        DownloadThumbnail(posterUrl = posterUrl, mediaPath = mediaPath, selected = selected)
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color =
              if (isError) {
                MaterialTheme.colorScheme.onErrorContainer
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            maxLines = if (isError) 4 else 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (indeterminate) {
        LinearProgressIndicator(modifier = Modifier.themeTarget(ThemeColorRole.DownloadProgress, ThemeColorRole.Progress).fillMaxWidth().height(6.dp), color = themeProgressColor(role = ThemeColorRole.DownloadProgress))
      } else if (progress != null) {
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.themeTarget(ThemeColorRole.DownloadProgress, ThemeColorRole.Progress).fillMaxWidth().height(6.dp),
          color = themeProgressColor(role = ThemeColorRole.DownloadProgress),
        )
      }
      if (showActions) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
          verticalAlignment = Alignment.CenterVertically,
          content = actions,
        )
      }
    }
  }
}

@Composable
private fun ActiveDownloadRow(
  download: AppDownload,
  shape: Shape,
  speedBytesPerSec: Long,
  onRetry: () -> Unit,
  onCancel: () -> Unit,
) {
  val status = download.status
  DownloadMediaRow(
    shape = shape,
    title = download.displayTitle,
    subtitle = downloadStatusLine(download, speedBytesPerSec),
    posterUrl = download.entity.posterUrl,
    isError = status == AppDownloadStatus.FAILED,
    progress = (download.entity.progress / 100f).takeIf { status == AppDownloadStatus.RUNNING },
    indeterminate =
      status == AppDownloadStatus.QUEUED ||
        status == AppDownloadStatus.RUNNING &&
        download.entity.totalBytes <= 0,
  ) {
    if (status == AppDownloadStatus.FAILED || status == AppDownloadStatus.CANCELLED) {
      FilledTonalIconButton(onClick = onRetry) {
        Icon(Icons.RoundedFilled.Refresh, contentDescription = stringResource(R.string.downloads_retry))
      }
    }
    IconButton(onClick = onCancel) {
      Icon(
        Icons.RoundedFilled.Close,
        contentDescription =
          stringResource(
            if (download.isActive) R.string.downloads_cancel else R.string.downloads_remove_entry,
          ),
      )
    }
  }
}

@Composable
private fun YtdlpJobRow(
  job: YtdlpDownloadEngine.Job,
  shape: Shape,
  onCancel: () -> Unit,
  onRetry: () -> Unit,
  onRemove: () -> Unit,
) {
  DownloadMediaRow(
    shape = shape,
    title = job.title,
    subtitle = ytdlpStatusLine(job),
    posterUrl = job.posterUrl,
    isError = job.state == YtdlpDownloadEngine.JobState.FAILED,
    progress = (job.progressPercent / 100f).takeIf { job.state == YtdlpDownloadEngine.JobState.RUNNING },
    indeterminate =
      job.state == YtdlpDownloadEngine.JobState.QUEUED ||
        job.state == YtdlpDownloadEngine.JobState.RUNNING &&
        job.progressPercent <= 0f,
  ) {
    when (job.state) {
      YtdlpDownloadEngine.JobState.FAILED, YtdlpDownloadEngine.JobState.CANCELLED -> {
        FilledTonalIconButton(onClick = onRetry) {
          Icon(Icons.RoundedFilled.Refresh, contentDescription = stringResource(R.string.downloads_retry))
        }
        IconButton(onClick = onRemove) {
          Icon(Icons.RoundedFilled.Close, contentDescription = stringResource(R.string.downloads_remove_entry))
        }
      }
      else -> {
        IconButton(onClick = onCancel) {
          Icon(Icons.RoundedFilled.Close, contentDescription = stringResource(R.string.downloads_cancel))
        }
      }
    }
  }
}

@Composable
private fun CompletedRow(
  title: String,
  shape: Shape,
  subtitle: String,
  posterUrl: String?,
  mediaPath: String?,
  playable: Boolean,
  selected: Boolean,
  inSelectionMode: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  onPlay: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  DownloadMediaRow(
    shape = shape,
    title = title,
    subtitle = subtitle,
    posterUrl = posterUrl,
    mediaPath = mediaPath,
    selected = selected,
    modifier = modifier,
    onClick = onClick,
    onLongClick = onLongClick,
    showActions = !inSelectionMode,
  ) {
    FilledTonalIconButton(onClick = onPlay, enabled = playable) {
      Icon(
        Icons.RoundedFilled.PlayArrow,
        contentDescription = stringResource(R.string.downloads_play),
        tint =
          if (playable) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurface.copy(
              alpha = 0.38f,
            )
          },
      )
    }
    IconButton(onClick = onDelete) {
      Icon(Icons.RoundedFilled.Delete, contentDescription = stringResource(R.string.downloads_delete_file))
    }
  }
}

@Composable
private fun downloadStatusLine(
  download: AppDownload,
  speedBytesPerSec: Long = 0L,
): String {
  val entity = download.entity
  return when (download.status) {
    AppDownloadStatus.QUEUED -> stringResource(R.string.downloads_queued)
    AppDownloadStatus.FAILED ->
      stringResource(R.string.downloads_failed) +
        entity.failureReason
          ?.takeIf { it.isNotBlank() }
          ?.let { ": $it" }
          .orEmpty()
    AppDownloadStatus.CANCELLED -> stringResource(R.string.downloads_cancelled)
    AppDownloadStatus.SUCCESS -> stringResource(R.string.downloads_downloaded)
    AppDownloadStatus.RUNNING ->
      buildString {
        append("${entity.progress}%")
        if (entity.totalBytes > 0) {
          val downloadedBytes = entity.totalBytes * entity.progress / 100
          append("  •  ${formatBytes(downloadedBytes)}/${formatBytes(entity.totalBytes)}")
        }
        if (speedBytesPerSec > 0) append("  •  ${formatBytes(speedBytesPerSec)}/s")
      }
  }
}

@Composable
private fun ytdlpStatusLine(job: YtdlpDownloadEngine.Job): String =
  when (job.state) {
    YtdlpDownloadEngine.JobState.QUEUED -> stringResource(R.string.downloads_queued)
    YtdlpDownloadEngine.JobState.RUNNING ->
      "${"%.1f".format(Locale.US, job.progressPercent)}% ${job.detail}".trim()
    YtdlpDownloadEngine.JobState.FAILED ->
      stringResource(R.string.downloads_failed) + job.error?.let { ": $it" }.orEmpty()
    YtdlpDownloadEngine.JobState.CANCELLED -> stringResource(R.string.downloads_cancelled)
    YtdlpDownloadEngine.JobState.SUCCESS -> stringResource(R.string.downloads_downloaded)
  }
