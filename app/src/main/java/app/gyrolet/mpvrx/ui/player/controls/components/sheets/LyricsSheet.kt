/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.lyrics.LyricsSourceType
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.TrackShape
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.Sheets
import app.gyrolet.mpvrx.ui.player.controls.components.LyricsProviderPicker
import app.gyrolet.mpvrx.ui.theme.fontFamilyForText
import kotlin.math.abs

@Composable
fun LyricsSheet(
  viewModel: PlayerViewModel,
  onDismiss: () -> Unit,
  onOpenProviderSheet: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.lyricsUiState.collectAsState()
  val mediaTitle by PlaybackSession.propString["media-title"].collectAsState()
  val artistName by PlaybackSession.propString["metadata/by-key/Artist"].collectAsState()
  val displayTitle = mediaTitle?.takeIf { it.isNotBlank() } ?: "Current Track"
  val displayArtist = artistName?.takeIf { it.isNotBlank() } ?: ""

  val listState = rememberLazyListState()

  // Following pauses while the reader swipes away to look around; it resumes
  // from the jump-to-current-line button, from a seek, or by swiping back.
  var followingActiveLine by remember { mutableStateOf(true) }
  var lastFollowIndex by remember { mutableIntStateOf(-1) }
  val currentLyricsState by rememberUpdatedState(state)
  LaunchedEffect(state.lyrics) {
    followingActiveLine = true
    lastFollowIndex = -1
  }
  LaunchedEffect(listState) {
    listState.interactionSource.interactions.collect { interaction ->
      if (interaction is DragInteraction.Start) {
        followingActiveLine = false
      } else {
        // DragInteraction.Stop / Cancel: the reader let go — following resumes
        // only if they swiped back to the line being sung.
        val target = currentLyricsState.activeLineIndex
        val activeVisible =
          target >= 0 && listState.layoutInfo.visibleItemsInfo.any { it.index == target }
        if (activeVisible) followingActiveLine = true
      }
    }
  }

  // Auto-scroll to active line, unless the reader has scrolled away.
  LaunchedEffect(state.activeLineIndex, followingActiveLine, state.lyrics) {
    val target = state.activeLineIndex
    if (target >= 0 && lastFollowIndex >= 0 && abs(target - lastFollowIndex) > 1) {
      followingActiveLine = true
    }
    if (target >= 0) lastFollowIndex = target
    if (!followingActiveLine) return@LaunchedEffect
    if (target >= 0) {
      val targetItem = (target - 2).coerceAtLeast(0)
      val _ =
        runCatching {
          listState.animateScrollToItem(targetItem)
        }
    }
  }

  PlayerSheet(
    onDismissRequest = onDismiss,
    modifier = modifier,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Header title + Source Switcher
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.RoundedFilled.Lyrics,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = displayTitle,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              fontFamily = fontFamilyForText(displayTitle),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (displayArtist.isNotBlank()) {
            Text(
              text = displayArtist,
              style = MaterialTheme.typography.bodySmall,
              fontFamily = fontFamilyForText(displayArtist),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        LyricsEditAction(viewModel, origin = Sheets.Lyrics)
        IconButton(onClick = onDismiss) {
          Icon(
            imageVector = Icons.RoundedFilled.Close,
            contentDescription = "Close",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      // Source Switcher Row (Embedded vs Online)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val hasEmbedded = state.embeddedLyrics != null && state.embeddedLyrics?.isValid() == true
        val hasOnline = state.onlineLyrics != null && state.onlineLyrics?.isValid() == true

        FilterChip(
          shape = TrackShape,
          selected =
            state.selectedSource == LyricsSourceType.EMBEDDED || state.selectedSource == LyricsSourceType.LOCAL,
          onClick = { viewModel.switchLyricsSource(LyricsSourceType.EMBEDDED) },
          label = {
            Text(
              stringResource(
                when {
                  state.hasSavedEdits -> R.string.lyrics_source_edited
                  state.embeddedLyrics?.sourceType == LyricsSourceType.LOCAL -> R.string.lyrics_source_local
                  else -> R.string.lyrics_source_embedded
                },
              ),
            )
          },
          enabled = hasEmbedded || state.selectedSource == LyricsSourceType.EMBEDDED,
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
              selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        )

        FilterChip(
          shape = TrackShape,
          selected = state.selectedSource == LyricsSourceType.ONLINE,
          onClick = { viewModel.switchLyricsSource(LyricsSourceType.ONLINE) },
          label = {
            Text(stringResource(R.string.lyrics_source_online))
          },
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
              selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        )

        if (state.isLoading) {
          Spacer(modifier = Modifier.width(8.dp))
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }

      if (state.onlineEnabled) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          LyricsProviderPicker(
            preferredProvider = state.preferredProvider,
            onlineProvider = state.onlineProvider,
            onOpenSheet = onOpenProviderSheet,
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
      }

      state.errorMessage?.let { message ->
        Text(
          text = message,
          style = MaterialTheme.typography.bodySmall,
          fontFamily = fontFamilyForText(message),
          color = MaterialTheme.colorScheme.error,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Lyrics Content
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
      ) {
        val activeLyrics = state.lyrics
        when {
          state.isLoading && activeLyrics == null -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
              Spacer(modifier = Modifier.height(12.dp))
              Text(
                text = "Fetching synced lyrics...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          activeLyrics != null && !activeLyrics.synced.isNullOrEmpty() -> {
            LazyColumn(
              state = listState,
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              itemsIndexed(
                items = activeLyrics.synced,
                key = { index, line -> "${line.time}_$index" },
                contentType = { _, _ -> "lyric_sheet_synced" },
              ) { index, line ->
                val isActive = index == state.activeLineIndex
                val textColor by animateColorAsState(
                  targetValue =
                    if (isActive) {
                      MaterialTheme.colorScheme.primary
                    } else {
                      MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    },
                  animationSpec = tween(durationMillis = 250),
                  label = "LyricTextColor",
                )

                Column(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(8.dp))
                      .clickable {
                        followingActiveLine = true
                        val targetSeconds = line.time / 1000f
                        PlaybackSession.command("seek", targetSeconds.toString(), "absolute+exact")
                      }.padding(vertical = 4.dp, horizontal = 8.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  val displayLine = line.line.ifBlank { "•••" }
                  Text(
                    text = displayLine,
                    color = textColor,
                    fontSize = if (isActive) 20.sp else 16.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = fontFamilyForText(displayLine),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  val trans = line.translation?.trim()
                  if (!trans.isNullOrBlank() && !trans.equals(line.line.trim(), ignoreCase = true)) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = trans,
                      color =
                        if (isActive) {
                          MaterialTheme.colorScheme.primary.copy(
                            alpha = 0.85f,
                          )
                        } else {
                          MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                        },
                      fontSize = if (isActive) 15.sp else 13.sp,
                      fontWeight = FontWeight.Medium,
                      fontFamily = fontFamilyForText(trans),
                      textAlign = TextAlign.Center,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                }
              }
            }
          }

          activeLyrics != null && !activeLyrics.plain.isNullOrEmpty() -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              itemsIndexed(
                items = activeLyrics.plain,
                key = { index, _ -> index },
                contentType = { _, _ -> "lyric_sheet_plain" },
              ) { _, lineText ->
                Text(
                  text = lineText,
                  color = MaterialTheme.colorScheme.onSurface,
                  fontSize = 16.sp,
                  fontFamily = fontFamilyForText(lineText),
                  textAlign = TextAlign.Center,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }

          else -> {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Text(
                text = "No lyrics found for this track.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (state.onlineEnabled) {
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = { viewModel.searchLyricsOnline() }) {
                  Text(stringResource(R.string.lyrics_search_online))
                }
              }
            }
          }
        }

        JumpToActiveLineButtonIfNeeded(
          visible =
            !followingActiveLine && state.activeLineIndex >= 0 && state.lyrics?.synced?.isNotEmpty() == true,
          listState = listState,
          activeLineIndex = state.activeLineIndex,
          modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
        ) {
          followingActiveLine = true
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Footer: Sync Offset Controls
      AnimatedVisibility(visible = state.lyrics?.synced?.isNotEmpty() == true) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Sync: ${if (state.syncOffsetMs >= 0) "+" else ""}${state.syncOffsetMs / 1000f}s",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { viewModel.adjustLyricsSyncOffset(-500) }) { Text("-0.5s") }
            TextButton(onClick = { viewModel.adjustLyricsSyncOffset(-100) }) { Text("-0.1s") }
            TextButton(onClick = { viewModel.resetLyricsSyncOffset() }) { Text("0s") }
            TextButton(onClick = { viewModel.adjustLyricsSyncOffset(100) }) { Text("+0.1s") }
            TextButton(onClick = { viewModel.adjustLyricsSyncOffset(500) }) { Text("+0.5s") }
          }
        }
      }
    }
  }
}

/**
 * Animated gate for [JumpToActiveLineButton]. Kept in its own composable so
 * the call site inside the sheet's Column > Box nesting has no competing
 * ColumnScope/BoxScope implicit receivers for AnimatedVisibility to resolve
 * against.
 */
@Composable
private fun JumpToActiveLineButtonIfNeeded(
  visible: Boolean,
  listState: LazyListState,
  activeLineIndex: Int,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 2 },
    exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 },
    modifier = modifier,
  ) {
    JumpToActiveLineButton(listState = listState, activeLineIndex = activeLineIndex, onClick = onClick)
  }
}

/** The way back to the line being sung, shown after a manual swipe pauses following. */
@Composable
private fun JumpToActiveLineButton(
  listState: LazyListState,
  activeLineIndex: Int,
  onClick: () -> Unit,
) {
  val activeAbove = activeLineIndex >= 0 && activeLineIndex < listState.firstVisibleItemIndex
  Surface(
    onClick = onClick,
    shape = TrackShape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
    shadowElevation = 6.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector =
          if (activeAbove) {
            Icons.RoundedFilled.KeyboardArrowUp
          } else {
            Icons.RoundedFilled.KeyboardArrowDown
          },
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = stringResource(R.string.lyrics_jump_to_current_line),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}
