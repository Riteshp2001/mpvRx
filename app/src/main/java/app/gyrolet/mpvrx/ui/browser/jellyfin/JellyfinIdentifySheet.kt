/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinExternalIdProvider
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinIdentifyResult
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinIdentifyTarget
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.presentation.components.ResponsiveBottomSheet
import app.gyrolet.mpvrx.repository.JellyfinRepository
import app.gyrolet.mpvrx.ui.components.AppToast
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.themeSwitchColors
import app.gyrolet.mpvrx.ui.theme.themeTarget
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog as AlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton

private val IDENTIFIABLE_TYPES = setOf("Movie", "Series", "BoxSet", "MusicAlbum", "Person")
private val NO_YEAR_TYPES = setOf("BoxSet", "MusicAlbum", "Person")

private fun JellyfinExternalIdProvider.isSearchableFor(itemType: String): Boolean =
  when (itemType) {
    "MusicAlbum" -> type in setOf("Album", "ReleaseGroup")
    "Person" -> key in setOf("Tmdb", "Tvdb", "Imdb")
    else -> type == null || type == itemType
  }

private fun providerIdDisplayLabel(key: String): String =
  when (key.lowercase()) {
    "imdb" -> "IMDb"
    "tmdb" -> "TMDB"
    "tvdb" -> "TVDB"
    "musicbrainzalbum" -> "MusicBrainz"
    else -> key
  }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JellyfinIdentifySheet(
  itemId: String?,
  initialItemType: String = "Movie",
  initialSearchName: String? = null,
  server: JellyfinServer,
  repository: JellyfinRepository,
  onDismiss: () -> Unit,
  onApplied: () -> Unit,
) {
  if (itemId == null) return

  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val scope = rememberCoroutineScope()

  var itemType by remember(itemId) { mutableStateOf(initialItemType.ifBlank { "Movie" }) }
  var target by remember(itemId) { mutableStateOf<JellyfinIdentifyTarget?>(null) }
  val searchName = remember(itemId, initialSearchName) { TextFieldState(initialSearchName.orEmpty()) }
  val yearText = remember(itemId) { TextFieldState() }
  val albumArtist = remember(itemId) { TextFieldState() }
  var providers by remember(itemId) { mutableStateOf<List<JellyfinExternalIdProvider>>(emptyList()) }
  var providerIds by remember(itemId) { mutableStateOf<Map<String, TextFieldState>>(emptyMap()) }
  var idsExpanded by remember(itemId) { mutableStateOf(false) }

  var results by remember(itemId) { mutableStateOf<List<JellyfinIdentifyResult>>(emptyList()) }
  var hasSearched by remember(itemId) { mutableStateOf(false) }
  var isSearching by remember(itemId) { mutableStateOf(false) }
  var searchError by remember(itemId) { mutableStateOf<String?>(null) }

  var pendingResult by remember(itemId) { mutableStateOf<JellyfinIdentifyResult?>(null) }
  var replaceAllImages by remember(itemId) { mutableStateOf(true) }
  var isApplying by remember(itemId) { mutableStateOf(false) }

  var searchJob by remember { mutableStateOf<Job?>(null) }

  val showYear = itemType !in NO_YEAR_TYPES
  val showAlbumArtist = itemType == "MusicAlbum"
  val isSquareArt = showAlbumArtist
  val canSearch = !isSearching && (searchName.text.isNotBlank() || providerIds.values.any { it.text.isNotBlank() })

  fun performSearch(overrideYear: String? = null) {
    val effectiveYearText = overrideYear ?: yearText.text.toString()
    val name = searchName.text.toString().trim()
    val year = if (showYear) effectiveYearText.toIntOrNull() else null
    val artist = if (showAlbumArtist) albumArtist.text.toString().trim().ifEmpty { null } else null
    val filteredIds = providerIds.mapValues { it.value.text.toString().trim() }.filterValues { it.isNotEmpty() }
    if (name.isBlank() && filteredIds.isEmpty()) return

    keyboardController?.hide()
    searchJob?.cancel()
    searchJob =
      scope.launch {
        isSearching = true
        hasSearched = true
        searchError = null
        results = emptyList()
        repository
          .searchRemoteIdentify(
            server = server,
            itemId = itemId,
            itemType = itemType,
            name = name,
            year = year,
            providerIds = filteredIds,
            albumArtist = artist,
          )
          .onSuccess { list ->
            results = list
            isSearching = false
          }
          .onFailure { err ->
            searchError = err.message ?: "Search failed"
            isSearching = false
          }
      }
  }

  LaunchedEffect(itemId, initialSearchName) {
    repository.getIdentifyTarget(server, itemId).onSuccess { loaded ->
      target = loaded
      if (loaded.type in IDENTIFIABLE_TYPES) itemType = loaded.type
      if (searchName.text.isBlank()) searchName.setTextAndPlaceCursorAtEnd(loaded.name)
      val titleChanged =
        !initialSearchName.isNullOrBlank() && !initialSearchName.equals(loaded.name, ignoreCase = true)
      if (!titleChanged && yearText.text.isBlank() && loaded.year != null) {
        yearText.setTextAndPlaceCursorAtEnd(loaded.year.toString())
      }
      if (albumArtist.text.isBlank() && !loaded.albumArtist.isNullOrBlank()) albumArtist.setTextAndPlaceCursorAtEnd(loaded.albumArtist)
    }
    if (!initialSearchName.isNullOrBlank()) {
      performSearch()
    }
    repository.getExternalIdProviders(server, itemId).onSuccess { loadedProviders ->
      providers = loadedProviders.filter { it.isSearchableFor(itemType) }
      providerIds = providerIds + providers.associate { it.key to (providerIds[it.key] ?: TextFieldState()) }
    }
  }

  fun applyMatch(result: JellyfinIdentifyResult) {
    if (isApplying) return
    isApplying = true
    scope.launch {
      repository
        .applyIdentifyResult(server, itemId, result, replaceAllImages)
        .onSuccess {
          isApplying = false
          pendingResult = null
          AppToast.makeText(context, "Metadata updated from ${result.name}", AppToast.LENGTH_SHORT).show()
          onApplied()
          onDismiss()
        }
        .onFailure { err ->
          isApplying = false
          AppToast.makeText(context, err.message ?: "Failed to apply metadata", AppToast.LENGTH_LONG).show()
        }
    }
  }

  fun applyCoverImageOnly(result: JellyfinIdentifyResult) {
    val imageUrl = result.imageUrl ?: return
    if (isApplying) return
    isApplying = true
    scope.launch {
      repository
        .downloadRemoteImage(server, itemId, "Primary", imageUrl)
        .onSuccess {
          isApplying = false
          pendingResult = null
          AppToast.makeText(context, "Cover image updated from ${result.name}", AppToast.LENGTH_SHORT).show()
          onApplied()
          onDismiss()
        }
        .onFailure { err ->
          isApplying = false
          AppToast.makeText(context, err.message ?: "Failed to update cover image", AppToast.LENGTH_LONG).show()
        }
    }
  }

  ResponsiveBottomSheet(
    onDismissRequest = { if (!isApplying) onDismiss() },
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(max = 760.dp)
          .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilledTonalIconButton(
          onClick = { if (!isApplying) onDismiss() },
          shape = CircleShape,
          modifier = Modifier.size(40.dp).tvFocusHighlight(CircleShape),
        ) {
          Icon(Icons.RoundedFilled.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Identify",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Search remote providers to fetch metadata & cover art",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(Modifier.height(12.dp))

      // Target summary card
      target?.let { t ->
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = jellyfinSheetCardColor(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (!t.imageUrl.isNullOrBlank()) {
              RemoteImage(
                url = t.imageUrl,
                contentDescription = t.name,
                contentScale = ContentScale.Crop,
                modifier =
                  Modifier
                    .width(if (isSquareArt) 48.dp else 38.dp)
                    .aspectRatio(if (isSquareArt) 1f else 2f / 3f)
                    .clip(RoundedCornerShape(6.dp)),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = t.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              t.path?.let { path ->
                Text(
                  text = path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\'),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
        Spacer(Modifier.height(10.dp))
      }

      // Search fields
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          state = searchName,
          label = { Text("Title") },
          lineLimits = TextFieldLineLimits.SingleLine,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          onKeyboardAction = KeyboardActionHandler { performSearch() },
          modifier = Modifier.weight(1f),
        )
        if (showYear) {
          OutlinedTextField(
            state = yearText,
            inputTransformation = JellyfinYearInputTransformation,
            label = { Text("Year") },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
            onKeyboardAction = KeyboardActionHandler { performSearch() },
            modifier = Modifier.width(88.dp),
          )
        }
        FilledTonalIconButton(
          onClick = { performSearch() },
          enabled = canSearch,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.size(54.dp).tvFocusHighlight(RoundedCornerShape(12.dp)),
        ) {
          if (isSearching) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.RoundedFilled.Search, contentDescription = "Search")
          }
        }
      }

      if (showAlbumArtist) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          state = albumArtist,
          label = { Text("Album Artist") },
          lineLimits = TextFieldLineLimits.SingleLine,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          onKeyboardAction = KeyboardActionHandler { performSearch() },
          modifier = Modifier.fillMaxWidth(),
        )
      }

      if (providers.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = { idsExpanded = !idsExpanded }) {
          Text(if (idsExpanded) "Hide External IDs" else "Search by External IDs (TMDB, IMDb...)")
        }
        AnimatedVisibility(visible = idsExpanded) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            providers.chunked(2).forEach { rowProviders ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                rowProviders.forEach { provider ->
                  OutlinedTextField(
                    state = providerIds.getValue(provider.key),
                    label = { Text(provider.name) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = KeyboardActionHandler { performSearch() },
                    modifier = Modifier.weight(1f),
                  )
                }
                if (rowProviders.size == 1) Spacer(Modifier.weight(1f))
              }
            }
          }
        }
      }

      Spacer(Modifier.height(8.dp))
      HorizontalDivider()

      // Results area
      when {
        isSearching -> {
          Box(
            modifier = Modifier.fillMaxWidth().height(220.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator()
          }
        }
        searchError != null -> {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = searchError ?: "Search failed",
              color = MaterialTheme.colorScheme.error,
              style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { performSearch() }) {
              Text("Retry")
            }
          }
        }
        hasSearched && results.isEmpty() -> {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "No matches found",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Try a different title, remove the year, or enter a TMDB/IMDb ID.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showYear && yearText.text.isNotBlank()) {
              FilledTonalButton(
                onClick = {
                  yearText.setTextAndPlaceCursorAtEnd("")
                  performSearch(overrideYear = "")
                },
                shape = CircleShape,
              ) {
                Text("Search without year")
              }
            }
          }
        }
        results.isNotEmpty() -> {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
          ) {
            items(results) { result ->
              IdentifyResultCard(
                result = result,
                isSquareArt = isSquareArt,
                onClick = { pendingResult = result },
              )
            }
          }
        }
        else -> {
          Box(
            modifier = Modifier.fillMaxWidth().height(140.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "Tap Search to find metadata matches",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }

  // Match confirmation dialog
  pendingResult?.let { match ->
    AlertDialog(
      onDismissRequest = { if (!isApplying) pendingResult = null },
      title = {
        Text(
          text = match.name,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!match.imageUrl.isNullOrBlank()) {
              RemoteImage(
                url = match.imageUrl,
                contentDescription = match.name,
                contentScale = ContentScale.Crop,
                modifier =
                  Modifier
                    .width(if (isSquareArt) 96.dp else 84.dp)
                    .aspectRatio(if (isSquareArt) 1f else 2f / 3f)
                    .clip(RoundedCornerShape(8.dp)),
              )
            }
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              val sub = listOfNotNull(match.albumArtist, match.year?.toString(), match.searchProviderName).joinToString(" • ")
              if (sub.isNotBlank()) {
                Text(
                  text = sub,
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              if (match.providerIds.isNotEmpty()) {
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  match.providerIds.forEach { (k, v) ->
                    Surface(
                      shape = RoundedCornerShape(6.dp),
                      color = jellyfinSheetPillColor(),
                    ) {
                      Text(
                        text = "${providerIdDisplayLabel(k)}: $v",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      )
                    }
                  }
                }
              }
            }
          }

          match.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            Text(
              text = overview,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Surface(
            shape = RoundedCornerShape(10.dp),
            color = jellyfinSheetCardColor(),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "Replace existing images",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
              Switch(
                checked = replaceAllImages,
                colors = themeSwitchColors(),
                modifier = Modifier.themeTarget(ThemeColorRole.ToggleCheckedThumb, ThemeColorRole.ToggleUncheckedThumb, ThemeColorRole.ToggleCheckedTrack, ThemeColorRole.ToggleUncheckedTrack),
                onCheckedChange = { replaceAllImages = it },
                enabled = !isApplying,
              )
            }
          }
        }
      },
      confirmButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (!match.imageUrl.isNullOrBlank()) {
            FilledTonalButton(
              onClick = { applyCoverImageOnly(match) },
              enabled = !isApplying,
            ) {
              Text("Image Only")
            }
          }
          Button(
            onClick = { applyMatch(match) },
            enabled = !isApplying,
          ) {
            if (isApplying) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(Modifier.width(8.dp))
            }
            Text("Apply All")
          }
        }
      },
      dismissButton = {
        TextButton(
          onClick = { if (!isApplying) pendingResult = null },
          enabled = !isApplying,
        ) {
          Text("Cancel")
        }
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdentifyResultCard(
  result: JellyfinIdentifyResult,
  isSquareArt: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = jellyfinSheetCardColor(),
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .tvFocusHighlight(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(10.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier
            .width(if (isSquareArt) 72.dp else 64.dp)
            .aspectRatio(if (isSquareArt) 1f else 2f / 3f)
            .clip(RoundedCornerShape(8.dp))
            .background(jellyfinSheetPillColor()),
        contentAlignment = Alignment.Center,
      ) {
        if (!result.imageUrl.isNullOrBlank()) {
          RemoteImage(
            url = result.imageUrl,
            contentDescription = result.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
          )
        } else {
          Icon(
            imageVector = Icons.RoundedFilled.Image,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = result.name,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        val subtitle =
          listOfNotNull(result.albumArtist, result.year?.toString(), result.searchProviderName)
            .joinToString(" • ")
        if (subtitle.isNotBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        if (result.providerIds.isNotEmpty()) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            result.providerIds.entries.take(3).forEach { (k, v) ->
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = jellyfinSheetPillColor(),
              ) {
                Text(
                  text = "${providerIdDisplayLabel(k)}: $v",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
        }
        result.overview?.takeIf { it.isNotBlank() }?.let { overview ->
          Text(
            text = overview,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
