/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinIdentifyResult
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinItemImage
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.presentation.components.ResponsiveBottomSheet
import app.gyrolet.mpvrx.repository.JellyfinRepository
import app.gyrolet.mpvrx.ui.components.AppToast
import app.gyrolet.mpvrx.ui.components.themedFilterChipColors
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.themeProgressColor
import app.gyrolet.mpvrx.ui.theme.themeTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog as AlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton

private val IMAGE_TYPE_ORDER = listOf("Primary", "Backdrop", "Logo", "Thumb", "Banner", "Art", "Disc")
private val MULTI_IMAGE_TYPES = setOf("Backdrop", "Screenshot")

private enum class RemoteImageSort(
  val label: String,
) {
  RECOMMENDED("Recommended"),
  LARGEST("Largest"),
}

private fun imageTypeDisplayLabel(type: String): String =
  when (type) {
    "Primary" -> "Cover (Primary)"
    else -> type
  }

private fun imageAspectRatio(
  imageType: String,
  images: List<JellyfinItemImage>,
): Float =
  when (imageType) {
    "Backdrop", "Thumb", "Art", "Logo", "Screenshot", "Menu", "Chapter" -> 16f / 9f
    "Banner" -> 1000f / 185f
    "Disc" -> 1f
    else -> {
      val sample = images.firstOrNull { it.width > 0 && it.height > 0 }
      val ratio = sample?.let { it.width.toFloat() / it.height }
      when {
        ratio == null -> 2f / 3f
        ratio > 1.3f -> 16f / 9f
        ratio > 0.85f -> 1f
        else -> 2f / 3f
      }
    }
  }

private fun resolutionLabel(image: JellyfinItemImage): String? =
  if (image.width > 0 && image.height > 0) "${image.width} × ${image.height}" else null

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JellyfinEditImagesSheet(
  itemId: String?,
  itemTitle: String,
  itemType: String = "Movie",
  server: JellyfinServer,
  repository: JellyfinRepository,
  onDismiss: () -> Unit,
  onImagesChanged: () -> Unit,
) {
  if (itemId == null) return

  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var serverImages by remember(itemId) { mutableStateOf<List<JellyfinItemImage>>(emptyList()) }
  var remoteImages by remember(itemId) { mutableStateOf<List<JellyfinItemImage>>(emptyList()) }
  var supportedTypes by remember(itemId) { mutableStateOf<List<String>>(emptyList()) }

  var selectedType by remember(itemId) { mutableStateOf("Primary") }
  var selectedProvider by remember(itemId) { mutableStateOf<String?>(null) }
  var sortOrder by remember(itemId) { mutableStateOf(RemoteImageSort.RECOMMENDED) }
  var includeAllLanguages by remember(itemId) { mutableStateOf(false) }

  var showTitleSearch by remember(itemId) { mutableStateOf(false) }
  val titleSearchQuery = remember(itemId) { TextFieldState(itemTitle) }
  var titleSearchResults by remember(itemId) { mutableStateOf<List<JellyfinIdentifyResult>>(emptyList()) }
  var titleSearching by remember(itemId) { mutableStateOf(false) }
  var titleSearchError by remember(itemId) { mutableStateOf<String?>(null) }

  var serverLoading by remember(itemId) { mutableStateOf(true) }
  var serverError by remember(itemId) { mutableStateOf<String?>(null) }
  var remoteLoading by remember(itemId) { mutableStateOf(true) }
  var remoteError by remember(itemId) { mutableStateOf<String?>(null) }
  var isBusy by remember(itemId) { mutableStateOf(false) }

  var previewCandidate by remember { mutableStateOf<JellyfinItemImage?>(null) }
  var pendingDeleteImage by remember { mutableStateOf<JellyfinItemImage?>(null) }
  var remoteJob by remember { mutableStateOf<Job?>(null) }

  fun loadServerImages() {
    scope.launch {
      serverLoading = serverImages.isEmpty()
      serverError = null
      repository
        .getItemImages(server, itemId)
        .onSuccess { list ->
          serverImages = list
          serverLoading = false
        }
        .onFailure { err ->
          serverError = err.message ?: "Failed to load current images"
          serverLoading = false
        }
    }
  }

  fun loadRemoteImages(allLangs: Boolean = includeAllLanguages) {
    remoteJob?.cancel()
    remoteJob =
      scope.launch {
        remoteLoading = true
        remoteError = null
        repository
          .getRemoteImages(server, itemId, allLangs)
          .onSuccess { list ->
            remoteImages = list
            remoteLoading = false
          }
          .onFailure { err ->
            remoteError = err.message ?: "Failed to load remote images"
            remoteLoading = false
          }
      }
  }

  LaunchedEffect(itemId) {
    loadServerImages()
    loadRemoteImages(false)
    repository.getSupportedImageTypes(server, itemId).onSuccess { types ->
      supportedTypes = types
    }
  }

  val availableTypes =
    remember(serverImages, remoteImages, supportedTypes) {
      val present =
        (supportedTypes + serverImages.map { it.imageType } + remoteImages.map { it.imageType })
          .toSet()
      val ordered = IMAGE_TYPE_ORDER.filter { it in present }
      val extras = (present - IMAGE_TYPE_ORDER.toSet()).sorted()
      (ordered + extras).ifEmpty { listOf("Primary") }
    }

  val activeType = if (selectedType in availableTypes) selectedType else availableTypes.first()
  val currentImages =
    remember(serverImages, activeType) {
      serverImages.filter { it.imageType == activeType }.sortedBy { it.imageIndex ?: 0 }
    }
  val typeCandidates =
    remember(remoteImages, activeType) {
      remoteImages.filter { it.imageType == activeType }
    }
  val providers =
    remember(typeCandidates) {
      typeCandidates.mapNotNull { it.providerName?.takeIf { p -> p.isNotBlank() } }.distinct().sorted()
    }
  val filteredCandidates =
    remember(typeCandidates, selectedProvider, sortOrder) {
      val filtered =
        if (selectedProvider == null) typeCandidates
        else typeCandidates.filter { it.providerName == selectedProvider }
      when (sortOrder) {
        RemoteImageSort.RECOMMENDED -> filtered
        RemoteImageSort.LARGEST -> filtered.sortedByDescending { it.width.toLong() * it.height.toLong() }
      }
    }

  val typeCounts =
    remember(serverImages) {
      serverImages.groupingBy { it.imageType }.eachCount()
    }

  val aspectRatio = remember(activeType, currentImages, filteredCandidates) {
    imageAspectRatio(activeType, currentImages + filteredCandidates)
  }

  val imagePickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
      if (uri == null || isBusy) return@rememberLauncherForActivityResult
      isBusy = true
      scope.launch {
        val picked =
          withContext(Dispatchers.IO) {
            runCatching {
              val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
              val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
              if (bytes != null && bytes.isNotEmpty()) bytes to mime else null
            }.getOrNull()
          }
        if (picked == null) {
          isBusy = false
          AppToast.makeText(context, "Could not read selected image", AppToast.LENGTH_SHORT).show()
          return@launch
        }
        repository
          .uploadItemImage(server, itemId, activeType, picked.first, picked.second)
          .onSuccess {
            isBusy = false
            AppToast.makeText(context, "Image uploaded", AppToast.LENGTH_SHORT).show()
            loadServerImages()
            onImagesChanged()
          }
          .onFailure { err ->
            isBusy = false
            AppToast.makeText(context, err.message ?: "Upload failed", AppToast.LENGTH_LONG).show()
          }
      }
    }

  fun applyRemoteImage(image: JellyfinItemImage) {
    val url = image.remoteUrl ?: return
    if (isBusy) return
    isBusy = true
    scope.launch {
      repository
        .downloadRemoteImage(server, itemId, image.imageType, url)
        .onSuccess {
          isBusy = false
          previewCandidate = null
          AppToast.makeText(context, "${imageTypeDisplayLabel(image.imageType)} updated", AppToast.LENGTH_SHORT).show()
          loadServerImages()
          onImagesChanged()
        }
        .onFailure { err ->
          isBusy = false
          AppToast.makeText(context, err.message ?: "Failed to apply image", AppToast.LENGTH_LONG).show()
        }
    }
  }

  fun deleteServerImage(image: JellyfinItemImage) {
    if (isBusy) return
    isBusy = true
    scope.launch {
      repository
        .deleteItemImage(server, itemId, image.imageType, image.imageIndex)
        .onSuccess {
          isBusy = false
          pendingDeleteImage = null
          AppToast.makeText(context, "Image removed", AppToast.LENGTH_SHORT).show()
          loadServerImages()
          onImagesChanged()
        }
        .onFailure { err ->
          isBusy = false
          pendingDeleteImage = null
          AppToast.makeText(context, err.message ?: "Failed to delete image", AppToast.LENGTH_LONG).show()
        }
    }
  }

  fun moveBackdrop(
    fromPos: Int,
    toPos: Int,
  ) {
    if (isBusy || fromPos !in currentImages.indices || toPos !in currentImages.indices) return
    val fromIdx = currentImages[fromPos].imageIndex ?: fromPos
    val toIdx = currentImages[toPos].imageIndex ?: toPos
    isBusy = true
    scope.launch {
      repository
        .moveItemImage(server, itemId, activeType, fromIdx, toIdx)
        .onSuccess {
          isBusy = false
          loadServerImages()
          onImagesChanged()
        }
        .onFailure { err ->
          isBusy = false
          AppToast.makeText(context, err.message ?: "Failed to reorder image", AppToast.LENGTH_SHORT).show()
        }
    }
  }

  fun searchCoversByTitle() {
    val q = titleSearchQuery.text.toString().trim()
    if (q.isBlank() || titleSearching) return
    val searchableType =
      if (itemType in setOf("Movie", "Series", "BoxSet", "MusicAlbum", "Person")) itemType else "Movie"
    titleSearching = true
    titleSearchError = null
    scope.launch {
      repository
        .searchRemoteIdentify(
          server = server,
          itemId = itemId,
          itemType = searchableType,
          name = q,
          year = null,
          providerIds = emptyMap(),
        )
        .onSuccess { list ->
          titleSearchResults = list.filter { !it.imageUrl.isNullOrBlank() }
          titleSearching = false
        }
        .onFailure { err ->
          titleSearchError = err.message ?: "Search failed"
          titleSearching = false
        }
    }
  }

  fun applyTitleCover(result: JellyfinIdentifyResult) {
    val url = result.imageUrl ?: return
    if (isBusy) return
    isBusy = true
    scope.launch {
      repository
        .downloadRemoteImage(server, itemId, "Primary", url)
        .onSuccess {
          isBusy = false
          showTitleSearch = false
          AppToast.makeText(context, "Cover image updated from ${result.name}", AppToast.LENGTH_SHORT).show()
          loadServerImages()
          onImagesChanged()
        }
        .onFailure { err ->
          isBusy = false
          AppToast.makeText(context, err.message ?: "Failed to apply cover", AppToast.LENGTH_LONG).show()
        }
    }
  }

  ResponsiveBottomSheet(
    onDismissRequest = { if (!isBusy) onDismiss() },
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(max = 780.dp)
          .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
      // Top Bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f),
        ) {
          FilledTonalIconButton(
            onClick = { if (!isBusy) onDismiss() },
            shape = CircleShape,
            modifier = Modifier.size(40.dp).tvFocusHighlight(CircleShape),
          ) {
            Icon(Icons.RoundedFilled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
          }
          Spacer(Modifier.width(12.dp))
          Column {
            Text(
              text = "Edit Images",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            if (itemTitle.isNotBlank()) {
              Text(
                text = itemTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (itemType in setOf("Movie", "Series", "BoxSet", "MusicAlbum", "Person")) {
            FilledTonalButton(
              onClick = { showTitleSearch = !showTitleSearch },
              enabled = !isBusy,
              shape = CircleShape,
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
              modifier = Modifier.height(40.dp).tvFocusHighlight(CircleShape),
            ) {
              Icon(Icons.RoundedFilled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("Identify", style = MaterialTheme.typography.labelLarge)
            }
          }
          FilledTonalButton(
            onClick = { imagePickerLauncher.launch("image/*") },
            enabled = !isBusy,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.height(40.dp).tvFocusHighlight(CircleShape),
          ) {
            Icon(Icons.RoundedFilled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Upload", style = MaterialTheme.typography.labelLarge)
          }
        }
      }

      if (showTitleSearch) {
        Spacer(Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.Top,
        ) {
          OutlinedTextField(
            state = titleSearchQuery,
            label = { Text("Search cover by title") },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = KeyboardActionHandler { searchCoversByTitle() },
            modifier = Modifier.weight(1f),
          )
          FilledTonalIconButton(
            onClick = ::searchCoversByTitle,
            enabled = titleSearchQuery.text.isNotBlank() && !titleSearching,
            shape = RoundedCornerShape(12.dp),
            modifier =
              Modifier
                .padding(top = 6.dp)
                .size(56.dp)
                .tvFocusHighlight(RoundedCornerShape(12.dp)),
          ) {
            if (titleSearching) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.RoundedFilled.Search, contentDescription = "Search")
            }
          }
        }
        titleSearchError?.let { err ->
          Text(
            text = err,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
          )
        }
        if (titleSearchResults.isNotEmpty()) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            titleSearchResults.forEach { result ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = jellyfinSheetCardColor(),
                modifier =
                  Modifier
                    .width(96.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .tvFocusHighlight(RoundedCornerShape(10.dp))
                    .clickable { applyTitleCover(result) },
              ) {
                Column {
                  RemoteImage(
                    url = result.imageUrl.orEmpty(),
                    contentDescription = result.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                  )
                  Column(modifier = Modifier.padding(6.dp)) {
                    Text(
                      text = result.name,
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    result.year?.let { yr ->
                      Text(
                        text = yr.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      if (isBusy) {
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(modifier = Modifier.themeTarget(ThemeColorRole.Progress).fillMaxWidth(), color = themeProgressColor())
      }

      // Image type chips
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        availableTypes.forEach { type ->
          val count = typeCounts[type] ?: 0
          val label = if (count > 0) "${imageTypeDisplayLabel(type)} ($count)" else imageTypeDisplayLabel(type)
          FilterChip(
            colors = themedFilterChipColors(),
            selected = activeType == type,
            onClick = {
              selectedType = type
              selectedProvider = null
            },
            label = { Text(label) },
          )
        }
      }

      HorizontalDivider()

      val gridColumns = if (aspectRatio < 0.9f) 3 else 2

      LazyVerticalGrid(
        columns = GridCells.Fixed(gridColumns),
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
        contentPadding = PaddingValues(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Current Images Header
        item(span = { GridItemSpan(maxLineSpan) }) {
          Text(
            text = "Current ${imageTypeDisplayLabel(activeType)}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
        }

        when {
          serverLoading -> {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Box(modifier = Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
              }
            }
          }
          serverError != null -> {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = serverError ?: "Failed to load",
                  color = MaterialTheme.colorScheme.error,
                  style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = ::loadServerImages) { Text("Retry") }
              }
            }
          }
          currentImages.isEmpty() -> {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Text(
                text = "No ${imageTypeDisplayLabel(activeType).lowercase()} set yet. Choose one below or upload a file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          else -> {
            items(currentImages.size) { index ->
              val img = currentImages[index]
              CurrentServerImageCard(
                image = img,
                aspectRatio = aspectRatio,
                canMoveUp = activeType in MULTI_IMAGE_TYPES && index > 0,
                canMoveDown = activeType in MULTI_IMAGE_TYPES && index < currentImages.lastIndex,
                onMoveUp = { moveBackdrop(index, index - 1) },
                onMoveDown = { moveBackdrop(index, index + 1) },
                onDelete = { pendingDeleteImage = img },
              )
            }
          }
        }

        // Remote Images Header + Filters
        item(span = { GridItemSpan(maxLineSpan) }) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.height(6.dp))
            Text(
              text = "Choose from Providers",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )

            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                colors = themedFilterChipColors(),
                selected = includeAllLanguages,
                onClick = {
                  val next = !includeAllLanguages
                  includeAllLanguages = next
                  loadRemoteImages(next)
                },
                label = { Text("All languages") },
              )
              FilterChip(
                colors = themedFilterChipColors(),
                selected = sortOrder == RemoteImageSort.LARGEST,
                onClick = {
                  sortOrder =
                    if (sortOrder == RemoteImageSort.RECOMMENDED) RemoteImageSort.LARGEST
                    else RemoteImageSort.RECOMMENDED
                },
                label = { Text("Sort: ${sortOrder.label}") },
              )
              if (providers.size > 1) {
                FilterChip(
                  colors = themedFilterChipColors(),
                  selected = selectedProvider == null,
                  onClick = { selectedProvider = null },
                  label = { Text("All providers") },
                )
                providers.forEach { provider ->
                  FilterChip(
                    colors = themedFilterChipColors(),
                    selected = selectedProvider == provider,
                    onClick = { selectedProvider = if (selectedProvider == provider) null else provider },
                    label = { Text(provider) },
                  )
                }
              }
            }
          }
        }

        when {
          remoteLoading -> {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
              }
            }
          }
          remoteError != null -> {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = remoteError ?: "Could not load remote images",
                  color = MaterialTheme.colorScheme.error,
                  style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { loadRemoteImages() }) { Text("Retry") }
              }
            }
          }
          filteredCandidates.isEmpty() -> {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = "No remote ${imageTypeDisplayLabel(activeType).lowercase()} images found",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
          else -> {
            items(filteredCandidates) { candidate ->
              RemoteImageCandidateCard(
                image = candidate,
                aspectRatio = aspectRatio,
                onClick = { previewCandidate = candidate },
              )
            }
          }
        }
      }
    }
  }

  // Preview & Apply Remote Image Dialog
  previewCandidate?.let { candidate ->
    AlertDialog(
      onDismissRequest = { if (!isBusy) previewCandidate = null },
      title = { Text("Set ${imageTypeDisplayLabel(candidate.imageType)}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(jellyfinSheetPillColor()),
            contentAlignment = Alignment.Center,
          ) {
            RemoteImage(
              url = candidate.previewUrl ?: candidate.url.orEmpty(),
              contentDescription = candidate.imageType,
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxWidth().aspectRatio(aspectRatio),
            )
          }

          val details =
            listOfNotNull(
              candidate.providerName,
              resolutionLabel(candidate),
              candidate.language?.let { Locale.forLanguageTag(it).displayLanguage.ifBlank { it } },
              candidate.communityRating?.let { rating ->
                if (candidate.ratingIsLikes) "♥ ${rating.toInt()}" else "★ ${String.format(Locale.US, "%.1f", rating)}"
              },
            ).joinToString(" • ")

          if (details.isNotBlank()) {
            Text(
              text = details,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { applyRemoteImage(candidate) },
          enabled = !isBusy,
        ) {
          if (isBusy) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.width(8.dp))
          }
          Text("Apply Image")
        }
      },
      dismissButton = {
        TextButton(
          onClick = { if (!isBusy) previewCandidate = null },
          enabled = !isBusy,
        ) {
          Text("Cancel")
        }
      },
    )
  }

  // Delete confirmation dialog
  pendingDeleteImage?.let { img ->
    AlertDialog(
      onDismissRequest = { if (!isBusy) pendingDeleteImage = null },
      title = { Text("Remove Image?") },
      text = { Text("Delete this ${imageTypeDisplayLabel(img.imageType).lowercase()} image from the server?") },
      confirmButton = {
        Button(
          onClick = { deleteServerImage(img) },
          enabled = !isBusy,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.error,
              contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(
          onClick = { if (!isBusy) pendingDeleteImage = null },
          enabled = !isBusy,
        ) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun CurrentServerImageCard(
  image: JellyfinItemImage,
  aspectRatio: Float,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onDelete: () -> Unit,
) {
  val context = LocalContext.current
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = jellyfinSheetCardColor(),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(jellyfinSheetPillColor()),
      ) {
        if (!image.url.isNullOrBlank()) {
          RemoteImage(
            url = image.url,
            contentDescription = image.imageType,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.65f),
          modifier =
            Modifier
              .align(Alignment.TopEnd)
              .padding(6.dp)
              .size(28.dp)
              .clip(CircleShape)
              .clickable(onClick = onDelete),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.RoundedFilled.Delete,
              contentDescription = "Delete",
              tint = Color.White,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
      Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val res = resolutionLabel(image)
        val size = if (image.fileSize > 0) Formatter.formatShortFileSize(context, image.fileSize) else null
        val meta = listOfNotNull(res, size).joinToString(" • ")
        if (meta.isNotBlank()) {
          Text(
            text = meta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (canMoveUp || canMoveDown) {
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (canMoveUp) {
              TextButton(onClick = onMoveUp, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                Text("←", style = MaterialTheme.typography.labelSmall)
              }
            }
            if (canMoveDown) {
              TextButton(onClick = onMoveDown, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                Text("→", style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RemoteImageCandidateCard(
  image: JellyfinItemImage,
  aspectRatio: Float,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = jellyfinSheetCardColor(),
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .tvFocusHighlight(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick),
  ) {
    Column {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(jellyfinSheetPillColor()),
      ) {
        if (!image.url.isNullOrBlank()) {
          RemoteImage(
            url = image.url,
            contentDescription = image.providerName ?: image.imageType,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
      Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        image.providerName?.let { provider ->
          Text(
            text = provider,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        val meta =
          listOfNotNull(
            resolutionLabel(image),
            image.language?.uppercase(Locale.US),
            image.communityRating?.let { r ->
              if (image.ratingIsLikes) "♥${r.toInt()}" else "★${String.format(Locale.US, "%.1f", r)}"
            },
          ).joinToString(" • ")
        if (meta.isNotBlank()) {
          Text(
            text = meta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
