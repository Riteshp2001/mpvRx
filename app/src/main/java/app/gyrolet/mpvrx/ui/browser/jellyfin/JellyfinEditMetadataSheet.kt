/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinEditableItem
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinEditablePerson
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.presentation.components.ResponsiveBottomSheet
import app.gyrolet.mpvrx.repository.JellyfinRepository
import app.gyrolet.mpvrx.ui.components.AppToast
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import kotlinx.coroutines.launch
import java.util.Locale
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog as AlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton

private val PERSON_TYPES =
  listOf("Actor", "GuestStar", "Director", "Writer", "Producer", "Composer", "Creator")

private val SERIES_STATUSES = listOf("Continuing", "Ended", "Unreleased")

private val LOCKABLE_FIELDS =
  listOf(
    "Name",
    "Overview",
    "Genres",
    "Tags",
    "Studios",
    "Cast",
    "OfficialRating",
    "Runtime",
    "ProductionLocations",
  )

private val RATING_REGEX = Regex("^\\d{0,2}(\\.\\d{0,2})?$")

@Composable
internal fun jellyfinSheetCardColor(): Color =
  if (liquidGlassActive()) {
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
  } else {
    MaterialTheme.colorScheme.surfaceContainer
  }

@Composable
internal fun jellyfinSheetPillColor(): Color =
  if (liquidGlassActive()) {
    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
  } else {
    MaterialTheme.colorScheme.surfaceContainerHigh
  }

private enum class MetadataChipField {
  GENRES,
  TAGS,
  STUDIOS,
  ARTISTS,
  ALBUM_ARTISTS,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JellyfinEditMetadataSheet(
  itemId: String?,
  server: JellyfinServer,
  repository: JellyfinRepository,
  onDismiss: () -> Unit,
  onSaved: () -> Unit,
  onOpenIdentify: ((String, String, String) -> Unit)? = null,
  onOpenEditImages: ((String, String) -> Unit)? = null,
) {
  if (itemId == null) return

  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var isLoading by remember(itemId) { mutableStateOf(true) }
  var loadError by remember(itemId) { mutableStateOf<String?>(null) }
  var isSaving by remember(itemId) { mutableStateOf(false) }
  var originalItem by remember(itemId) { mutableStateOf<JellyfinEditableItem?>(null) }
  var edited by remember(itemId) { mutableStateOf<JellyfinEditableItem?>(null) }
  var yearText by remember(itemId) { mutableStateOf("") }
  var ratingText by remember(itemId) { mutableStateOf("") }
  var pendingChips by remember(itemId) { mutableStateOf<Map<MetadataChipField, String>>(emptyMap()) }
  var showDiscardDialog by remember { mutableStateOf(false) }
  var editingPersonIndex by remember { mutableStateOf<Int?>(null) }

  fun load() {
    scope.launch {
      isLoading = true
      loadError = null
      repository
        .getEditableItem(server, itemId)
        .onSuccess { loaded ->
          originalItem = loaded
          edited = loaded
          yearText = loaded.productionYear?.toString().orEmpty()
          ratingText =
            loaded.communityRating?.let {
              if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
            }.orEmpty()
          pendingChips = emptyMap()
          isLoading = false
        }
        .onFailure { err ->
          loadError = err.message ?: "Failed to load metadata"
          isLoading = false
        }
    }
  }

  LaunchedEffect(itemId) {
    load()
  }

  val isDirty =
    originalItem != null &&
      (originalItem != edited || pendingChips.values.any { it.isNotBlank() })

  val handleClose: () -> Unit = {
    if (isDirty && !isSaving) {
      showDiscardDialog = true
    } else {
      onDismiss()
    }
  }

  BackHandler(enabled = !isSaving) {
    handleClose()
  }

  fun commitChip(field: MetadataChipField) {
    val text = pendingChips[field]?.trim().orEmpty()
    val current = edited ?: return
    if (text.isEmpty()) {
      pendingChips = pendingChips - field
      return
    }
    val existingList =
      when (field) {
        MetadataChipField.GENRES -> current.genres
        MetadataChipField.TAGS -> current.tags
        MetadataChipField.STUDIOS -> current.studios
        MetadataChipField.ARTISTS -> current.artists
        MetadataChipField.ALBUM_ARTISTS -> current.albumArtists
      }
    val updatedList =
      if (existingList.any { it.equals(text, ignoreCase = true) }) existingList else existingList + text
    edited =
      when (field) {
        MetadataChipField.GENRES -> current.copy(genres = updatedList)
        MetadataChipField.TAGS -> current.copy(tags = updatedList)
        MetadataChipField.STUDIOS -> current.copy(studios = updatedList)
        MetadataChipField.ARTISTS -> current.copy(artists = updatedList)
        MetadataChipField.ALBUM_ARTISTS -> current.copy(albumArtists = updatedList)
      }
    pendingChips = pendingChips - field
  }

  fun save() {
    var target = edited ?: return
    if (target.name.isBlank() || isSaving) return

    // Commit any pending chip text before saving
    MetadataChipField.entries.forEach { field ->
      val pending = pendingChips[field]?.trim().orEmpty()
      if (pending.isNotEmpty()) {
        val list =
          when (field) {
            MetadataChipField.GENRES -> target.genres
            MetadataChipField.TAGS -> target.tags
            MetadataChipField.STUDIOS -> target.studios
            MetadataChipField.ARTISTS -> target.artists
            MetadataChipField.ALBUM_ARTISTS -> target.albumArtists
          }
        val next = if (list.any { it.equals(pending, ignoreCase = true) }) list else list + pending
        target =
          when (field) {
            MetadataChipField.GENRES -> target.copy(genres = next)
            MetadataChipField.TAGS -> target.copy(tags = next)
            MetadataChipField.STUDIOS -> target.copy(studios = next)
            MetadataChipField.ARTISTS -> target.copy(artists = next)
            MetadataChipField.ALBUM_ARTISTS -> target.copy(albumArtists = next)
          }
      }
    }

    isSaving = true
    scope.launch {
      repository
        .updateItemMetadata(server, itemId, target)
        .onSuccess {
          isSaving = false
          AppToast.makeText(context, "Metadata saved", AppToast.LENGTH_SHORT).show()
          onSaved()
          onDismiss()
        }
        .onFailure { err ->
          isSaving = false
          AppToast.makeText(
            context,
            err.message ?: "Failed to save metadata",
            AppToast.LENGTH_LONG,
          ).show()
        }
    }
  }

  ResponsiveBottomSheet(
    onDismissRequest = handleClose,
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
            onClick = handleClose,
            shape = CircleShape,
            modifier = Modifier.size(40.dp).tvFocusHighlight(CircleShape),
          ) {
            Icon(Icons.RoundedFilled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
          }
          Spacer(Modifier.width(12.dp))
          Column {
            Text(
              text = "Edit Metadata",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            edited?.let {
              Text(
                text = it.name.ifBlank { it.type },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Button(
          onClick = ::save,
          enabled = edited != null && !edited!!.name.isBlank() && isDirty && !isSaving,
          shape = CircleShape,
          modifier = Modifier.tvFocusHighlight(CircleShape),
        ) {
          if (isSaving) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.width(8.dp))
          }
          Text("Save", fontWeight = FontWeight.SemiBold)
        }
      }

      Spacer(Modifier.height(12.dp))
      HorizontalDivider()

      when {
        isLoading -> {
          Box(
            modifier = Modifier.fillMaxWidth().height(260.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator()
          }
        }
        loadError != null || edited == null -> {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = loadError ?: "Could not load item metadata",
              color = MaterialTheme.colorScheme.error,
              style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = ::load) {
              Text("Retry")
            }
          }
        }
        else -> {
          val current = edited!!
          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
          ) {
            // Cover Image Preview + Path Card (clicking image opens Edit Images)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              val isSquareArt = current.type in setOf("MusicAlbum", "Audio", "MusicArtist")
              Box(
                modifier =
                  Modifier
                    .width(if (isSquareArt) 88.dp else 76.dp)
                    .aspectRatio(if (isSquareArt) 1f else 2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(jellyfinSheetPillColor())
                    .then(
                      if (onOpenEditImages != null) {
                        Modifier
                          .tvFocusHighlight(RoundedCornerShape(10.dp))
                          .clickable { onOpenEditImages(current.id, current.name) }
                      } else {
                        Modifier
                      },
                    ),
                contentAlignment = Alignment.Center,
              ) {
                if (!current.primaryImageUrl.isNullOrBlank()) {
                  RemoteImage(
                    url = current.primaryImageUrl,
                    contentDescription = current.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                  )
                } else {
                  Icon(
                    imageVector = Icons.RoundedFilled.Image,
                    contentDescription = "Edit Images",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                  )
                }
                if (onOpenEditImages != null) {
                  Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier =
                      Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .size(26.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.RoundedFilled.Edit,
                        contentDescription = "Edit Cover Image",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                      )
                    }
                  }
                }
              }

              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = current.name.ifBlank { current.type },
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (onOpenEditImages != null) {
                  Text(
                    text = "Tap cover image to change artwork",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                current.path?.let { path ->
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = jellyfinSheetCardColor(),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Text(
                      text = path,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(8.dp),
                    )
                  }
                }
              }
            }

            // General Section
            MetadataSectionTitle("General")
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.Top,
            ) {
              OutlinedTextField(
                value = current.name,
                onValueChange = { edited = current.copy(name = it) },
                label = { Text("Title *") },
                isError = current.name.isBlank(),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              if (onOpenIdentify != null && current.type in setOf("Movie", "Series", "BoxSet", "MusicAlbum", "Person")) {
                FilledTonalIconButton(
                  onClick = { onOpenIdentify(current.id, current.type, current.name) },
                  shape = RoundedCornerShape(12.dp),
                  modifier =
                    Modifier
                      .padding(top = 6.dp)
                      .size(56.dp)
                      .tvFocusHighlight(RoundedCornerShape(12.dp)),
                ) {
                  Icon(
                    imageVector = Icons.RoundedFilled.Search,
                    contentDescription = "Identify by Title",
                  )
                }
              }
            }
            OutlinedTextField(
              value = current.originalTitle.orEmpty(),
              onValueChange = { edited = current.copy(originalTitle = it.ifBlank { null }) },
              label = { Text("Original title") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = current.forcedSortName.orEmpty(),
              onValueChange = { edited = current.copy(forcedSortName = it.ifBlank { null }) },
              label = { Text("Sort title") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = current.overview.orEmpty(),
              onValueChange = { edited = current.copy(overview = it.ifBlank { null }) },
              label = { Text("Overview") },
              minLines = 3,
              maxLines = 8,
              modifier = Modifier.fillMaxWidth(),
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedTextField(
                value = yearText,
                onValueChange = { input ->
                  val digits = input.filter(Char::isDigit).take(4)
                  yearText = digits
                  edited = current.copy(productionYear = digits.toIntOrNull())
                },
                label = { Text("Year") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = current.premiereDate.orEmpty(),
                onValueChange = { edited = current.copy(premiereDate = it.ifBlank { null }) },
                label = { Text("Release date (YYYY-MM-DD)") },
                placeholder = { Text("2024-05-15") },
                singleLine = true,
                modifier = Modifier.weight(1.4f),
              )
            }

            if (current.type == "Series") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                OutlinedTextField(
                  value = current.endDate.orEmpty(),
                  onValueChange = { edited = current.copy(endDate = it.ifBlank { null }) },
                  label = { Text("End date (YYYY-MM-DD)") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                SeriesStatusDropdown(
                  value = current.status,
                  onSelect = { edited = current.copy(status = it) },
                  modifier = Modifier.weight(1f),
                )
              }
            }

            if (current.type == "Audio" || current.type == "MusicVideo") {
              OutlinedTextField(
                value = current.album.orEmpty(),
                onValueChange = { edited = current.copy(album = it.ifBlank { null }) },
                label = { Text("Album") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              if (current.type == "Audio") {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  OutlinedTextField(
                    value = current.indexNumber?.toString().orEmpty(),
                    onValueChange = { edited = current.copy(indexNumber = it.filter(Char::isDigit).toIntOrNull()) },
                    label = { Text("Track #") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                  )
                  OutlinedTextField(
                    value = current.parentIndexNumber?.toString().orEmpty(),
                    onValueChange = { edited = current.copy(parentIndexNumber = it.filter(Char::isDigit).toIntOrNull()) },
                    label = { Text("Disc #") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }

            if (current.type == "Person") {
              OutlinedTextField(
                value = current.productionLocations.firstOrNull().orEmpty(),
                onValueChange = { loc ->
                  edited = current.copy(productionLocations = if (loc.isBlank()) emptyList() else listOf(loc))
                },
                label = { Text("Place of birth") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
            }

            // Ratings Section
            MetadataSectionTitle("Ratings")
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              ParentalRatingField(
                value = current.officialRating.orEmpty(),
                options = current.availableParentalRatings,
                onValueChange = { edited = current.copy(officialRating = it.ifBlank { null }) },
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = current.customRating.orEmpty(),
                onValueChange = { edited = current.copy(customRating = it.ifBlank { null }) },
                label = { Text("Custom rating") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
            OutlinedTextField(
              value = ratingText,
              onValueChange = { raw ->
                val text = raw.replace(',', '.')
                if (RATING_REGEX.matches(text)) {
                  val parsed = text.toDoubleOrNull()
                  if (parsed == null || parsed <= 10.0) {
                    ratingText = text
                    edited = current.copy(communityRating = parsed)
                  }
                }
              },
              label = { Text("Community rating (0–10)") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )

            // Genres, Tags, Studios
            ChipEditorSection(
              title = "Genres",
              items = current.genres,
              pendingText = pendingChips[MetadataChipField.GENRES].orEmpty(),
              onPendingChange = { pendingChips = pendingChips + (MetadataChipField.GENRES to it) },
              onAdd = { commitChip(MetadataChipField.GENRES) },
              onRemove = { value -> edited = current.copy(genres = current.genres - value) },
            )
            ChipEditorSection(
              title = "Tags",
              items = current.tags,
              pendingText = pendingChips[MetadataChipField.TAGS].orEmpty(),
              onPendingChange = { pendingChips = pendingChips + (MetadataChipField.TAGS to it) },
              onAdd = { commitChip(MetadataChipField.TAGS) },
              onRemove = { value -> edited = current.copy(tags = current.tags - value) },
            )
            ChipEditorSection(
              title = "Studios",
              items = current.studios,
              pendingText = pendingChips[MetadataChipField.STUDIOS].orEmpty(),
              onPendingChange = { pendingChips = pendingChips + (MetadataChipField.STUDIOS to it) },
              onAdd = { commitChip(MetadataChipField.STUDIOS) },
              onRemove = { value -> edited = current.copy(studios = current.studios - value) },
            )

            if (current.type in setOf("Audio", "MusicAlbum", "MusicVideo")) {
              ChipEditorSection(
                title = "Album Artists",
                items = current.albumArtists,
                pendingText = pendingChips[MetadataChipField.ALBUM_ARTISTS].orEmpty(),
                onPendingChange = { pendingChips = pendingChips + (MetadataChipField.ALBUM_ARTISTS to it) },
                onAdd = { commitChip(MetadataChipField.ALBUM_ARTISTS) },
                onRemove = { value -> edited = current.copy(albumArtists = current.albumArtists - value) },
              )
            }
            if (current.type in setOf("Audio", "MusicVideo")) {
              ChipEditorSection(
                title = "Artists",
                items = current.artists,
                pendingText = pendingChips[MetadataChipField.ARTISTS].orEmpty(),
                onPendingChange = { pendingChips = pendingChips + (MetadataChipField.ARTISTS to it) },
                onAdd = { commitChip(MetadataChipField.ARTISTS) },
                onRemove = { value -> edited = current.copy(artists = current.artists - value) },
              )
            }

            // People (Cast & Crew)
            if (current.type != "Person") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                MetadataSectionTitle("People (${current.people.size})")
                TextButton(onClick = { editingPersonIndex = -1 }) {
                  Icon(Icons.RoundedFilled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Add Person")
                }
              }

              if (current.people.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  current.people.forEachIndexed { idx, person ->
                    Surface(
                      shape = RoundedCornerShape(12.dp),
                      color = jellyfinSheetCardColor(),
                      modifier =
                        Modifier
                          .fillMaxWidth()
                          .clip(RoundedCornerShape(12.dp))
                          .clickable { editingPersonIndex = idx },
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Column(modifier = Modifier.weight(1f)) {
                          Text(
                            text = person.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                          )
                          val sub = listOfNotNull(person.type, person.role?.takeIf { it.isNotBlank() }).joinToString(" • ")
                          Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                          )
                        }
                        FilledTonalIconButton(
                          onClick = {
                            edited = current.copy(people = current.people.toMutableList().apply { removeAt(idx) })
                          },
                          modifier = Modifier.size(32.dp),
                        ) {
                          Icon(Icons.RoundedFilled.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                        }
                      }
                    }
                  }
                }
              }
            }

            // External IDs
            val providers = current.externalIdProviders
            if (providers.isNotEmpty() || current.providerIds.isNotEmpty()) {
              MetadataSectionTitle("External IDs")
              val keys =
                (providers.map { it.key to it.name } + current.providerIds.keys.map { it to it })
                  .distinctBy { it.first }
              keys.forEach { (key, label) ->
                OutlinedTextField(
                  value = current.providerIds[key].orEmpty(),
                  onValueChange = { value ->
                    val nextMap =
                      if (value.isBlank()) current.providerIds - key else current.providerIds + (key to value)
                    edited = current.copy(providerIds = nextMap)
                  },
                  label = { Text(label) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }

            // Metadata Lock
            MetadataSectionTitle("Metadata Lock")
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = jellyfinSheetCardColor(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Lock item to prevent future changes",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                  )
                  Text(
                    text = "Prevents Jellyfin scheduled scans from overwriting your edits",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                  checked = current.lockData,
                  onCheckedChange = { edited = current.copy(lockData = it) },
                )
              }
            }

            if (!current.lockData) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                LOCKABLE_FIELDS.forEach { field ->
                  val isLocked = current.lockedFields.any { it.equals(field, ignoreCase = true) }
                  FilterChip(
                    selected = isLocked,
                    onClick = {
                      val next =
                        if (isLocked) {
                          current.lockedFields.filterNot { it.equals(field, ignoreCase = true) }
                        } else {
                          current.lockedFields + field
                        }
                      edited = current.copy(lockedFields = next)
                    },
                    label = { Text(field) },
                    leadingIcon = {
                      Icon(
                        imageVector = if (isLocked) Icons.RoundedFilled.Lock else Icons.RoundedFilled.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                    },
                  )
                }
              }
            }

            Spacer(Modifier.height(16.dp))
          }
        }
      }
    }
  }

  if (showDiscardDialog) {
    AlertDialog(
      onDismissRequest = { showDiscardDialog = false },
      title = { Text("Discard unsaved changes?") },
      text = { Text("You have unsaved metadata edits. Are you sure you want to discard them?") },
      confirmButton = {
        Button(
          onClick = {
            showDiscardDialog = false
            onDismiss()
          },
        ) {
          Text("Discard")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDiscardDialog = false }) {
          Text("Keep editing")
        }
      },
    )
  }

  editingPersonIndex?.let { index ->
    val current = edited
    if (current != null) {
      val initial = current.people.getOrNull(index)
      PersonEditDialog(
        initial = initial,
        onDismiss = { editingPersonIndex = null },
        onConfirm = { person ->
          val nextPeople =
            if (index >= 0 && index < current.people.size) {
              current.people.toMutableList().apply { this[index] = person }
            } else {
              current.people + person
            }
          edited = current.copy(people = nextPeople)
          editingPersonIndex = null
        },
      )
    }
  }
}

@Composable
private fun MetadataSectionTitle(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.primary,
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipEditorSection(
  title: String,
  items: List<String>,
  pendingText: String,
  onPendingChange: (String) -> Unit,
  onAdd: () -> Unit,
  onRemove: (String) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    MetadataSectionTitle(title)
    if (items.isNotEmpty()) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items.forEach { item ->
          InputChip(
            selected = false,
            onClick = { onRemove(item) },
            label = { Text(item) },
            trailingIcon = {
              Icon(Icons.RoundedFilled.Close, contentDescription = "Remove $item", modifier = Modifier.size(16.dp))
            },
          )
        }
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = pendingText,
        onValueChange = onPendingChange,
        label = { Text("Add $title") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onAdd() }),
        modifier = Modifier.weight(1f),
      )
      FilledTonalButton(
        onClick = onAdd,
        enabled = pendingText.isNotBlank(),
        shape = CircleShape,
      ) {
        Text("Add")
      }
    }
  }
}

@Composable
private fun ParentalRatingField(
  value: String,
  options: List<String>,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }
  if (options.isEmpty()) {
    OutlinedTextField(
      value = value,
      onValueChange = onValueChange,
      label = { Text("Parental rating") },
      singleLine = true,
      modifier = modifier,
    )
  } else {
    Box(modifier = modifier) {
      OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Parental rating") },
        trailingIcon = {
          TextButton(onClick = { expanded = true }) {
            Text("Pick")
          }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
      ) {
        options.forEach { option ->
          DropdownMenuItem(
            text = { Text(option) },
            onClick = {
              onValueChange(option)
              expanded = false
            },
          )
        }
      }
    }
  }
}

@Composable
private fun SeriesStatusDropdown(
  value: String?,
  onSelect: (String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }
  Box(modifier = modifier) {
    OutlinedTextField(
      value = value.orEmpty(),
      onValueChange = {},
      readOnly = true,
      label = { Text("Status") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().clickable { expanded = true },
    )
    DropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
    ) {
      DropdownMenuItem(
        text = { Text("None") },
        onClick = {
          onSelect(null)
          expanded = false
        },
      )
      SERIES_STATUSES.forEach { status ->
        DropdownMenuItem(
          text = { Text(status) },
          onClick = {
            onSelect(status)
            expanded = false
          },
        )
      }
    }
  }
}

@Composable
private fun PersonEditDialog(
  initial: JellyfinEditablePerson?,
  onDismiss: () -> Unit,
  onConfirm: (JellyfinEditablePerson) -> Unit,
) {
  var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
  var role by remember(initial) { mutableStateOf(initial?.role.orEmpty()) }
  var typeIndex by remember(initial) {
    mutableIntStateOf(PERSON_TYPES.indexOf(initial?.type ?: "Actor").coerceAtLeast(0))
  }
  var typeExpanded by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (initial == null) "Add Person" else "Edit Person") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Name *") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Box(modifier = Modifier.fillMaxWidth()) {
          OutlinedTextField(
            value = PERSON_TYPES[typeIndex],
            onValueChange = {},
            readOnly = true,
            label = { Text("Type") },
            trailingIcon = {
              TextButton(onClick = { typeExpanded = true }) {
                Text("Change")
              }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          DropdownMenu(
            expanded = typeExpanded,
            onDismissRequest = { typeExpanded = false },
          ) {
            PERSON_TYPES.forEachIndexed { idx, pType ->
              DropdownMenuItem(
                text = { Text(pType) },
                onClick = {
                  typeIndex = idx
                  typeExpanded = false
                },
              )
            }
          }
        }
        OutlinedTextField(
          value = role,
          onValueChange = { role = it },
          label = { Text("Role (optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (name.isNotBlank()) {
            onConfirm(
              JellyfinEditablePerson(
                id = initial?.id,
                name = name.trim(),
                type = PERSON_TYPES[typeIndex],
                role = role.trim().ifEmpty { null },
                imageUrl = initial?.imageUrl,
              ),
            )
          }
        },
        enabled = name.isNotBlank(),
      ) {
        Text(if (initial == null) "Add" else "Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}
