/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AiPreferences
import app.gyrolet.mpvrx.presentation.components.AppComboBoxChip
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.repository.ai.AiService
import app.gyrolet.mpvrx.repository.subtitle.OnlineSubtitle
import app.gyrolet.mpvrx.repository.subtitle.subdlGroupEpisodeRange
import app.gyrolet.mpvrx.repository.subtitle.withSelectedSubdlGroupEpisode
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.FormatBadge
import app.gyrolet.mpvrx.ui.player.subtitleFormatBadge
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.theme.themeProgressColor
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.utils.media.MediaInfoParser
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import app.gyrolet.mpvrx.presentation.components.AppTextField as OutlinedTextField
import app.gyrolet.mpvrx.ui.components.AppToast as Toast

sealed class OnlineSubtitleItem {
  data class OnlineTrack(
    val subtitle: OnlineSubtitle,
  ) : OnlineSubtitleItem()

  data class Header(
    val title: String,
  ) : OnlineSubtitleItem()

  object Divider : OnlineSubtitleItem()
}

@Composable
fun OnlineSubtitleSearchSheet(
  onDismissRequest: () -> Unit,
  onDownloadOnline: (OnlineSubtitle) -> Unit,
  isSearching: Boolean = false,
  isDownloading: Boolean = false,
  searchResults: ImmutableList<OnlineSubtitle> = emptyList<OnlineSubtitle>().toImmutableList(),
  isOnlineSectionExpanded: Boolean = true,
  onToggleOnlineSection: () -> Unit = {},
  modifier: Modifier = Modifier,
  mediaTitle: String = "",
  showWyzieSelection: Boolean = true,
  // Autocomplete & Series Selection
  mediaSearchResults: ImmutableList<app.gyrolet.mpvrx.repository.wyzie.WyzieTmdbResult> =
    emptyList<app.gyrolet.mpvrx.repository.wyzie.WyzieTmdbResult>()
      .toImmutableList(),
  isSearchingMedia: Boolean = false,
  onSearchMedia: (String) -> Unit = {},
  onSelectMedia: (app.gyrolet.mpvrx.repository.wyzie.WyzieTmdbResult) -> Unit = {},
  selectedTvShow: app.gyrolet.mpvrx.repository.wyzie.WyzieTvShowDetails? = null,
  isFetchingTvDetails: Boolean = false,
  selectedSeason: app.gyrolet.mpvrx.repository.wyzie.WyzieSeason? = null,
  onSelectSeason: (app.gyrolet.mpvrx.repository.wyzie.WyzieSeason) -> Unit = {},
  seasonEpisodes: ImmutableList<app.gyrolet.mpvrx.repository.wyzie.WyzieEpisode> =
    emptyList<app.gyrolet.mpvrx.repository.wyzie.WyzieEpisode>()
      .toImmutableList(),
  isFetchingEpisodes: Boolean = false,
  selectedEpisode: app.gyrolet.mpvrx.repository.wyzie.WyzieEpisode? = null,
  onSelectEpisode: (app.gyrolet.mpvrx.repository.wyzie.WyzieEpisode) -> Unit = {},
  onClearMediaSelection: () -> Unit = {},
) {
  val items =
    remember(searchResults, isSearching, isOnlineSectionExpanded) {
      val list = mutableListOf<OnlineSubtitleItem>()

      // Online Search Results section
      if (searchResults.isNotEmpty() || isSearching) {
        val hashMatches = searchResults.count { it.isHashMatch }
        val headerText =
          if (hashMatches > 0) {
            "Verified Matches ($hashMatches) + Others"
          } else {
            "Online Results (${searchResults.size})"
          }
        list.add(OnlineSubtitleItem.Header(headerText))
        if (isOnlineSectionExpanded) {
          list.addAll(searchResults.map { OnlineSubtitleItem.OnlineTrack(it) })
        }
      }

      list.toImmutableList()
    }

  val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
  PlayerSheet(
    onDismissRequest = onDismissRequest,
    title = if (isImeVisible) null else stringResource(R.string.pref_subtitle_search_title),
    customMaxWidth = 720.dp,
  ) {
    // Keep the query stationary as provider results arrive and the list grows.
    Column(modifier.fillMaxHeight()) {
      val keyboardController = LocalSoftwareKeyboardController.current
      val context = LocalContext.current
      val mediaInfo = remember(mediaTitle) { MediaInfoParser.parse(mediaTitle) }
      var searchQuery by rememberSaveable(mediaTitle) { mutableStateOf(mediaInfo.title) }
      var submittedQuery by rememberSaveable(mediaTitle) { mutableStateOf(mediaInfo.title) }
      val aiPreferences = koinInject<AiPreferences>()
      val aiService = koinInject<AiService>()
      val scope = rememberCoroutineScope()
      var isAiFormatting by remember { mutableStateOf(false) }

      // Build the detected info string for display
      val detectedInfo =
        remember(mediaInfo) {
          buildString {
            append(mediaInfo.title)
            if (mediaInfo.season != null || mediaInfo.episode != null) {
              append(" • ")
              if (mediaInfo.season != null) append("S${String.format("%02d", mediaInfo.season)}")
              if (mediaInfo.episode != null) append("E${String.format("%02d", mediaInfo.episode)}")
            }
            mediaInfo.year?.let { append(" ($it)") }
          }
        }

      // Auto-trigger search on open
      LaunchedEffect(mediaInfo) {
        if (submittedQuery.isNotBlank()) {
          onSearchMedia(submittedQuery)
        }
      }

      fun runSearch() {
        val q = if (searchQuery.isNotBlank()) searchQuery else mediaInfo.title
        searchQuery = q
        submittedQuery = q
        onSearchMedia(q)
        keyboardController?.hide()
      }

      fun formatWithAi() {
        val input = if (searchQuery.isNotBlank()) searchQuery else mediaInfo.title
        if (input.isBlank()) {
          Toast
            .makeText(
              context,
              context.getString(app.gyrolet.mpvrx.R.string.ui_search_query_is_empty),
              Toast.LENGTH_SHORT,
            ).show()
          return
        }
        scope.launch {
          isAiFormatting = true
          aiService
            .formatTitleForSubtitleSearch(input)
            .onSuccess { formatted ->
              searchQuery = formatted
              submittedQuery = formatted
              onSearchMedia(formatted)
              keyboardController?.hide()
            }.onFailure { e ->
              Toast
                .makeText(
                  context,
                  context.getString(
                    R.string.toast_ai_format_failed,
                    e.message ?: context.getString(R.string.generic_unknown_error),
                  ),
                  Toast.LENGTH_SHORT,
                ).show()
            }
          isAiFormatting = false
        }
      }

      val busy = isSearching || isDownloading || isSearchingMedia || isAiFormatting
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (isImeVisible) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          modifier = Modifier.weight(1f),
          placeholder = { Text(stringResource(R.string.pref_subtitles_search_online), maxLines = 1) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = {
                searchQuery = ""
                submittedQuery = ""
                onClearMediaSelection()
              }) {
                Icon(Icons.RoundedFilled.Close, stringResource(R.string.player_settings_clear_search))
              }
            }
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions = KeyboardActions(onSearch = { runSearch() }),
          shape = TrackShape,
          colors =
            TextFieldDefaults.colors(
              focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
              focusedIndicatorColor = MaterialTheme.colorScheme.primary,
              unfocusedIndicatorColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            ),
        )

        Button(
          onClick = { runSearch() },
          enabled = !busy && (searchQuery.isNotBlank() || mediaInfo.title.isNotBlank()),
          shape = TrackShape,
        ) {
          Text(stringResource(R.string.generic_search))
        }
      }
      if (busy) {
        LinearProgressIndicator(
          modifier = Modifier.themeTarget(ThemeColorRole.Progress).fillMaxWidth().padding(horizontal = 8.dp).height(2.dp),
          color = themeProgressColor(),
        )
      }

      LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
        if (!isImeVisible) {
          item(key = "search_actions") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              if (mediaInfo.title.isNotBlank()) {
                TextButton(
                  onClick = {
                    searchQuery = mediaInfo.title
                    submittedQuery = mediaInfo.title
                    onSearchMedia(mediaInfo.title)
                  },
                  modifier = Modifier.weight(1f),
                  enabled = !busy,
                ) {
                  Icon(Icons.RoundedFilled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(detectedInfo, maxLines = 1, modifier = Modifier.basicMarquee())
                }
              }
              if (aiPreferences.enabled.get() && aiPreferences.subtitleFormatWithAi.get()) {
                TextButton(onClick = { formatWithAi() }, enabled = !busy) {
                  Text(stringResource(R.string.pref_ai_search_title))
                }
              }
            }
          }
        }
        if (showWyzieSelection && selectedTvShow != null) {
          item(key = "series_selection") {
            SeriesSelectionControls(
              tvShow = selectedTvShow,
              selectedSeason = selectedSeason,
              onSelectSeason = onSelectSeason,
              isFetchingEpisodes = isFetchingEpisodes,
              episodes = seasonEpisodes,
              selectedEpisode = selectedEpisode,
              onSelectEpisode = onSelectEpisode,
              onClose = onClearMediaSelection,
            )
          }
        }
        if (!busy && searchResults.isEmpty() && mediaSearchResults.isEmpty() && selectedTvShow == null &&
          searchQuery.isNotBlank() && submittedQuery == searchQuery
        ) {
          item(key = "empty_results") {
            Text(
              stringResource(R.string.ui_no_results_found),
              modifier = Modifier.padding(16.dp),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        // Autocomplete Results - Horizontal Scrollable
        if (showWyzieSelection && mediaSearchResults.isNotEmpty()) {
          item(key = "tmdb_results") {
            Column(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .padding(horizontal = MaterialTheme.spacing.medium),
            ) {
              Text(
                text = "Found ${mediaSearchResults.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier =
                  Modifier
                    .padding(bottom = MaterialTheme.spacing.small)
                    .padding(start = MaterialTheme.spacing.small),
              )
              androidx.compose.foundation.lazy.LazyRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.small),
              ) {
                items(count = mediaSearchResults.size, key = { index -> mediaSearchResults[index].id }) { index ->
                  val result = mediaSearchResults[index]
                  TmdbMediaCard(
                    result = result,
                    onClick = {
                      searchQuery = result.title
                      onSelectMedia(result)
                      keyboardController?.hide()
                    },
                  )
                }
              }
            }
          }
        }
        val rowShapes = playerConnectedEntryShapes(items) { it is OnlineSubtitleItem.OnlineTrack }
        itemsIndexed(
          items,
          key = { _, item ->
            when (item) {
              is OnlineSubtitleItem.OnlineTrack -> item.subtitle.id ?: item.hashCode().toString()
              is OnlineSubtitleItem.Header -> item.title
              is OnlineSubtitleItem.Divider -> "divider"
            }
          },
          contentType = { _, item -> item.javaClass.simpleName },
        ) { index, item ->
          when (item) {
            is OnlineSubtitleItem.OnlineTrack -> {
              OnlineSubtitleRow(
                shape = checkNotNull(rowShapes[index]),
                subtitle = item.subtitle,
                onDownload = onDownloadOnline,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small, vertical = 2.dp),
              )
            }
            is OnlineSubtitleItem.Header -> {
              val isOnlineHeader =
                item.title.startsWith("Online Results") || item.title.startsWith("Verified Matches")
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .then(if (isOnlineHeader) Modifier.clickable { onToggleOnlineSection() } else Modifier)
                    .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = item.title,
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                )
                if (isOnlineHeader) {
                  Icon(
                    imageVector =
                      if (isOnlineSectionExpanded) {
                        Icons.RoundedFilled.ExpandLess
                      } else {
                        Icons.RoundedFilled.ExpandMore
                      },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }
            OnlineSubtitleItem.Divider -> {
              HorizontalDivider(
                modifier =
                  Modifier.padding(
                    horizontal = MaterialTheme.spacing.medium,
                    vertical = MaterialTheme.spacing.small,
                  ),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun OnlineSubtitleRow(
  subtitle: OnlineSubtitle,
  onDownload: (OnlineSubtitle) -> Unit,
  modifier: Modifier = Modifier,
  shape: Shape = connectedShape(0, 1, ConnectedLayout.Vertical),
) {
  val groupEpisodes = remember(subtitle) { subtitle.subdlGroupEpisodeRange()?.toList().orEmpty() }
  var selectedGroupEpisode by remember(subtitle.id, subtitle.url, groupEpisodes.firstOrNull()) {
    mutableStateOf(groupEpisodes.firstOrNull())
  }
  val subtitleForDownload =
    selectedGroupEpisode?.let { subtitle.withSelectedSubdlGroupEpisode(it) } ?: subtitle

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .clickable { onDownload(subtitleForDownload) },
    shape = shape,
    color =
      if (subtitle.isHashMatch) {
        playerSheetSelectionColor(true)
      } else {
        playbackRowColor()
      },
    border = playerSheetBorder(subtitle.isHashMatch),
  ) {
    Row(
      modifier =
        Modifier
          .padding(horizontal = 12.dp, vertical = 10.dp)
          .fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Verification badge
      if (subtitle.isHashMatch) {
        Icon(
          imageVector = Icons.RoundedFilled.Check,
          contentDescription =
            androidx.compose.ui.res.stringResource(
              app.gyrolet.mpvrx.R.string.ui_verified_sync,
            ),
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
      }

      // Main subtitle info
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        // Title row
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = subtitle.displayName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).basicMarquee(),
          )

          // Download count badge
          subtitle.downloadCount?.let { count ->
            Surface(
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
              shape = RoundedCornerShape(4.dp),
              modifier =
                Modifier
                  .wrapContentWidth()
                  .height(20.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  Icons.RoundedFilled.Download,
                  contentDescription = null,
                  modifier = Modifier.size(12.dp),
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = if (count >= 1000) "${(count / 1000f).toInt()}k" else "$count",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        }

        // Metadata row
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier =
            Modifier
              .fillMaxWidth()
              .height(18.dp),
        ) {
          // Language
          Text(
            text = subtitle.displayLanguage,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )

          // Source
          subtitle.source?.let { source ->
            Text(
              text = "•",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.outlineVariant,
            )
            Text(
              text = source,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.outline,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).basicMarquee(),
            )
          }

          // Format
          subtitle.format?.let { format ->
            Text(
              text = "•",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.outlineVariant,
            )
            val formatBadge =
              remember(format) {
                subtitleFormatBadge(codec = format, externalFilename = "sub.$format")
              }
            if (formatBadge?.asset != null) {
              FormatBadge(
                badge = formatBadge,
                logoHeight = 14.dp,
                foreground = MaterialTheme.colorScheme.outline,
                darkBackground = MaterialTheme.colorScheme.surface.luminance() < 0.45f,
              )
            } else {
              Text(
                text = format.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                fontWeight = FontWeight.Bold,
              )
            }
          }

          // Perfect sync indicator
          if (subtitle.isHashMatch) {
            Text(
              text = "•",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.outlineVariant,
            )
            Text(
              text =
                androidx.compose.ui.res
                  .stringResource(app.gyrolet.mpvrx.R.string.ui_sync),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }

      if (groupEpisodes.isNotEmpty()) {
        SubdlEpisodeDropdown(
          episodes = groupEpisodes,
          selectedEpisode = selectedGroupEpisode ?: groupEpisodes.first(),
          onEpisodeSelected = { selectedGroupEpisode = it },
        )
      }

      // Download button
      IconButton(
        onClick = { onDownload(subtitleForDownload) },
        modifier = Modifier.size(32.dp),
      ) {
        Icon(
          imageVector = Icons.RoundedFilled.Download,
          contentDescription =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.ui_download),
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun SubdlEpisodeDropdown(
  episodes: List<Int>,
  selectedEpisode: Int,
  onEpisodeSelected: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  AppComboBoxChip(
    options = episodes,
    selected = selectedEpisode,
    onSelect = onEpisodeSelected,
    optionLabel = {
      androidx.compose.ui.res
        .stringResource(R.string.online_subtitle_episode, it)
    },
    valueText = "Ep $selectedEpisode",
    modifier = modifier,
  )
}

@Composable
fun TmdbMediaCard(
  result: app.gyrolet.mpvrx.repository.wyzie.WyzieTmdbResult,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val posterUrl = tmdbPosterUrl(result.poster, "w154")

  Surface(
    modifier =
      modifier
        .width(110.dp)
        .height(160.dp)
        .clickable { onClick() }
        .border(
          width = 1.dp,
          color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
          shape = RoundedCornerShape(8.dp),
        ),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
  ) {
    Box {
      // Poster image
      if (posterUrl != null) {
        RemoteImage(
          url = posterUrl,
          contentDescription = result.title,
          modifier =
            Modifier
              .matchParentSize()
              .clip(RoundedCornerShape(8.dp)),
          contentScale = ContentScale.Crop,
          alpha = 0.9f,
        )
      } else {
        Icon(
          Icons.RoundedFilled.Movie,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
          modifier =
            Modifier
              .align(Alignment.Center)
              .size(40.dp),
        )
      }

      // Gradient overlay for text
      Box(
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(60.dp)
            .background(
              Brush.verticalGradient(
                colors =
                  listOf(
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.8f),
                  ),
              ),
            ),
      )

      // Title + year
      Column(
        modifier =
          Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(8.dp),
        verticalArrangement = Arrangement.Bottom,
      ) {
        Text(
          text = result.title,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = Color.White,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          fontSize = 10.sp,
        )
        result.releaseYear?.let {
          Text(
            text = it,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 8.sp,
          )
        }
      }
    }
  }
}

private fun tmdbPosterUrl(
  path: String?,
  size: String,
): String? {
  val value = path?.trim()?.takeIf { it.isNotBlank() } ?: return null
  return when {
    value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true) -> value
    value.startsWith("/") -> "https://image.tmdb.org/t/p/$size$value"
    else -> "https://image.tmdb.org/t/p/$size/$value"
  }
}

@Composable
private fun SeriesSelectionControls(
  tvShow: app.gyrolet.mpvrx.repository.wyzie.WyzieTvShowDetails,
  selectedSeason: app.gyrolet.mpvrx.repository.wyzie.WyzieSeason?,
  onSelectSeason: (app.gyrolet.mpvrx.repository.wyzie.WyzieSeason) -> Unit,
  isFetchingEpisodes: Boolean,
  episodes: ImmutableList<app.gyrolet.mpvrx.repository.wyzie.WyzieEpisode>,
  selectedEpisode: app.gyrolet.mpvrx.repository.wyzie.WyzieEpisode?,
  onSelectEpisode: (app.gyrolet.mpvrx.repository.wyzie.WyzieEpisode) -> Unit,
  onClose: () -> Unit,
) {
  Row(
    modifier = Modifier.height(56.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    AppComboBoxChip(
      options = tvShow.seasons,
      selected = selectedSeason,
      onSelect = onSelectSeason,
      optionLabel = { "Season ${it.season_number}" },
      valueText = selectedSeason?.let { "S${it.season_number}" } ?: "Season",
    )

    AppComboBoxChip(
      options = episodes,
      selected = selectedEpisode,
      onSelect = onSelectEpisode,
      optionLabel = { "Ep ${it.episode_number}" },
      optionSupportingText = { it.name },
      valueText = selectedEpisode?.let { "E${it.episode_number}" } ?: "Ep",
      enabled = selectedSeason != null && !isFetchingEpisodes,
      leadingIcon =
        if (isFetchingEpisodes) {
          { CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) }
        } else {
          null
        },
    )

    IconButton(
      onClick = onClose,
      modifier = Modifier.size(40.dp),
    ) {
      Icon(Icons.RoundedFilled.Close, stringResource(R.string.ui_close), modifier = Modifier.size(18.dp))
    }
  }
}
