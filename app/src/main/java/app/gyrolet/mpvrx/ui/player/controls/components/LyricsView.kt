/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.lyrics.LyricsSourceType
import app.gyrolet.mpvrx.domain.lyrics.SyncedLine
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.LyricsTranslationDisplayMode
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.LyricsTranslateDialog
import app.gyrolet.mpvrx.ui.theme.AppConnectedControlShapeTokens
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.animatedConnectedContainerColor
import app.gyrolet.mpvrx.ui.theme.appPressFeedback
import app.gyrolet.mpvrx.ui.theme.fontFamilyForText
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val BACKING_LEAD_IN_MS = 120L
private const val BACKING_TAIL_MS = 350L
private const val LEAD_DONE_GRACE_MS = 150L
private const val INSTRUMENTAL_DOT_STEP_MS = 350L

@Composable
fun LyricsView(
  viewModel: PlayerViewModel,
  modifier: Modifier = Modifier,
  showTitleHeader: Boolean = false,
  isLyricsFullscreen: Boolean = false,
  onTap: (() -> Unit)? = null,
  onOpenTranslateSheet: (() -> Unit)? = null,
  onToggleLyricsFullscreen: (() -> Unit)? = null,
) {
  val audioPreferences = koinInject<AudioPreferences>()
  val translationDisplayMode by audioPreferences.lyricsTranslationDisplayMode.collectAsState()
  val state by viewModel.lyricsUiState.collectAsState()
  val playbackState by PlaybackSession.state.collectAsState()
  val isAudiobook = playbackState.currentItem?.audiobook != null
  val precisePosition = viewModel.precisePosition.collectAsState()
  val listState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()
  // The sync (timer) control expands across the footer; while it is open the
  // jump-back chip stays hidden so the two never overlap.
  var isSyncExpanded by rememberSaveable { mutableStateOf(false) }
  val density = LocalDensity.current
  var lyricsViewportPx by remember { mutableIntStateOf(0) }
  // When a sheet-level callback is provided the translate dialog is shown at the top-level
  // PlayerSheets composable (no nested PlayerSheet scrim). Fall back to local state for
  // call-sites that do not wire the callback (e.g. the in-sheet lyrics panel).
  var showTranslateDialogLocal by remember { mutableStateOf(false) }
  val openTranslateSheet: () -> Unit = onOpenTranslateSheet ?: { showTranslateDialogLocal = true }

  val paused by PlaybackSession.propBoolean["pause"].collectAsState()
  val playbackSpeed by PlaybackSession.propFloat["speed"].collectAsState()
  val syncOffsetMs = state.syncOffsetMs
  // Position polls arrive every 50-500ms; per-letter animation needs a per-frame clock.
  val smoothPositionMs =
    rememberSmoothedPositionMs(
      rawPositionMs = { (precisePosition.value * 1000).toLong() + syncOffsetMs },
      isPlaying = paused == false,
      speed = playbackSpeed ?: 1f,
      syncOffsetMs = syncOffsetMs,
    )
  val activeLineIndex by remember(state.lyrics, smoothPositionMs) {
    derivedStateOf {
      val synced = state.lyrics?.synced
      if (synced.isNullOrEmpty()) {
        state.activeLineIndex
      } else {
        app.gyrolet.mpvrx.utils.media.LyricsUtils
          .getActiveLineIndex(synced, smoothPositionMs.value, 0)
      }
    }
  }

  // The list follows the sung line and keeps it centered as playback advances,
  // until the reader swipes away to look around; a manual scroll must not be
  // yanked back on the next line change. Following resumes from the jump-back
  // chip below, from a seek, or when the reader swipes back to the sung line.
  var followingActiveLine by remember { mutableStateOf(true) }
  var lastFollowIndex by remember { mutableIntStateOf(-1) }
  val currentLyricsState by rememberUpdatedState(state)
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
  val jumpToActiveLine: () -> Unit = {
    coroutineScope.launch {
      val target = activeLineIndex
      if (target < 0) return@launch
      try {
        withFrameNanos {}
        val layoutInfo = listState.layoutInfo
        val viewportCenter =
          (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
        val estimatedItemHeight =
          layoutInfo.visibleItemsInfo
            .map { it.size }
            .average()
            .takeIf(Double::isFinite)
            ?.toInt()
            ?: with(density) { 48.dp.roundToPx() }
        val centeredOffset = (estimatedItemHeight / 2f - viewportCenter).roundToInt()
        listState.animateScrollToItem(target, scrollOffset = centeredOffset)
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        // Lyrics can be replaced while a target line is being laid out.
      }
    }
  }
  // Key on the line timings rather than the lyrics object: translating (or
  // sync-offset changes) rebuilds that object without changing which lines
  // exist, and must not reset the reader's place. A resumed song lands on the
  // current line because following starts enabled.
  val lyricsJumpKey by remember {
    derivedStateOf {
      val synced = state.lyrics?.synced
      if (synced.isNullOrEmpty()) {
        ""
      } else {
        "${synced.first().time}_${synced.last().time}_${synced.size}"
      }
    }
  }
  LaunchedEffect(lyricsJumpKey) {
    followingActiveLine = true
    lastFollowIndex = -1
  }
  // Keep the active lyric centered as playback advances, unless the reader has
  // scrolled away (see followingActiveLine above).
  LaunchedEffect(activeLineIndex, followingActiveLine, isLyricsFullscreen, lyricsViewportPx) {
    val target = activeLineIndex
    // Landing lines away from where following left off is a seek, not the next
    // sung line: take the reader there instead of leaving the list behind.
    if (target >= 0 && lastFollowIndex >= 0 && abs(target - lastFollowIndex) > 1) {
      followingActiveLine = true
    }
    if (target >= 0) lastFollowIndex = target
    if (!followingActiveLine || lyricsViewportPx <= 0) return@LaunchedEffect
    val syncedLineCount = state.lyrics?.synced?.size ?: 0
    if (target !in 0 until syncedLineCount) return@LaunchedEffect
    jumpToActiveLine()
  }

  val hasEmbedded = state.embeddedLyrics != null && state.embeddedLyrics?.isValid() == true
  val hasLyrics = state.lyrics?.let { !it.synced.isNullOrEmpty() || !it.plain.isNullOrEmpty() } == true
  val lyricsBackdrop = rememberHazeState()

  Surface(
    modifier =
      modifier
        .fillMaxSize()
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
        ) { onTap?.invoke() },
    color = Color.Transparent,
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      // Lyrics run edge to edge so they fill the sections the source chips and the
      // action footer used to reserve; those controls float above the text instead.
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .onSizeChanged { lyricsViewportPx = it.height }
            .then(if (hasLyrics) Modifier.hazeSource(lyricsBackdrop).lyricsEdgeFade() else Modifier),
        contentAlignment = Alignment.Center,
      ) {
        val activeLyrics = state.lyrics
        when {
          state.isLoading && activeLyrics == null -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
              Spacer(modifier = Modifier.height(12.dp))
              val loadingLine = rememberPlaceholderLine(LyricsPlaceholders.LOADING, PLACEHOLDER_ROTATE_MS)
              Text(
                text = loadingLine,
                fontFamily = fontFamilyForText(loadingLine),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          activeLyrics != null && !activeLyrics.synced.isNullOrEmpty() -> {
            val centerPadding = with(density) { (lyricsViewportPx / 2f).toDp() }
            // A duet puts the answering singer on the opposite edge; a solo song stays centred.
            val hasDuet = remember(activeLyrics) { activeLyrics.synced.any { it.alignEnd } }
            LazyColumn(
              state = listState,
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.spacedBy(18.dp),
              contentPadding = PaddingValues(vertical = centerPadding),
            ) {
              itemsIndexed(
                items = activeLyrics.synced,
                key = { index, line -> "${line.time}_$index" },
                contentType = { _, _ -> "lyric_synced_line" },
              ) { index, line ->
                val isPrimaryLine = index == activeLineIndex
                // Voices overlap: a line whose words are still being sung stays lit
                // after the next one has taken over the cursor.
                val stillSinging by remember(line) {
                  derivedStateOf {
                    val end = line.endTime
                    end != null &&
                      !line.words.isNullOrEmpty() &&
                      smoothPositionMs.value in line.time.toLong() until end.toLong()
                  }
                }
                val isActiveLine = isPrimaryLine || stillSinging
                // The backing voice shows only while it is itself being sung (a short
                // lead-in and tail keep it from flickering at the edges).
                val backingSinging by remember(line) {
                  derivedStateOf {
                    val backing = line.background ?: return@derivedStateOf false
                    val start = backing.time.toLong() - BACKING_LEAD_IN_MS
                    val end =
                      (backing.endTime ?: line.endTime)?.toLong()?.plus(BACKING_TAIL_MS)
                        ?: (backing.time.toLong() + 3_000L)
                    smoothPositionMs.value in start until end
                  }
                }
                // Once the lead has finished and the backing voice carries on, the lead
                // stops being lit even though it still owns the line cursor.
                val leadFinished by remember(line) {
                  derivedStateOf {
                    val end = line.endTime
                    end != null &&
                      !line.words.isNullOrEmpty() &&
                      smoothPositionMs.value >= end.toLong() + LEAD_DONE_GRACE_MS
                  }
                }
                val leadLit = isActiveLine && !(leadFinished && line.background != null && backingSinging)
                val rowAlignment: Alignment.Horizontal =
                  when {
                    !hasDuet -> Alignment.CenterHorizontally
                    line.alignEnd -> Alignment.End
                    else -> Alignment.Start
                  }
                val rowTextAlign =
                  when {
                    !hasDuet -> TextAlign.Center
                    line.alignEnd -> TextAlign.End
                    else -> TextAlign.Start
                  }
                val (ogText, transText) =
                  remember(line.line, line.translation, translationDisplayMode) {
                    val rawTrans = line.translation?.trim()
                    if (translationDisplayMode == LyricsTranslationDisplayMode.Replace && !rawTrans.isNullOrBlank()) {
                      Pair(rawTrans, null)
                    } else if (!rawTrans.isNullOrBlank() && !rawTrans.equals(line.line.trim(), ignoreCase = true)) {
                      Pair(line.line.trim(), rawTrans)
                    } else if (line.line.contains("\n")) {
                      val parts = line.line.split("\n", limit = 2)
                      Pair(parts[0].trim(), parts.getOrNull(1)?.trim())
                    } else if (line.line.contains(" / ")) {
                      val parts = line.line.split(" / ", limit = 2)
                      Pair(parts[0].trim(), parts.getOrNull(1)?.trim())
                    } else if (line.line.contains(" | ")) {
                      val parts = line.line.split(" | ", limit = 2)
                      Pair(parts[0].trim(), parts.getOrNull(1)?.trim())
                    } else {
                      Pair(line.line.trim(), null)
                    }
                  }

                val isBlankLine = ogText.isBlank()
                val displayText = if (isBlankLine) "•••" else ogText
                val hasTranslation = !transText.isNullOrBlank()

                // The romanization (romaji/pinyin/…) rides on top of the lyric
                // line, ArchiveTune-style, lit word by word with it. It is the
                // line's translation in the Romaji/Hinglish targets, so when it
                // was already shown underneath it moves up here instead of
                // being duplicated in both places.
                val romanizationText =
                  remember(line.romanization, ogText) {
                    line.romanization?.trim()?.takeIf {
                      it.isNotBlank() && !it.equals(ogText, ignoreCase = true)
                    }
                  }
                val hasRomanization = romanizationText != null
                val showTranslationBelow =
                  hasTranslation && !transText.equals(romanizationText, ignoreCase = true)
                val reducedMotion = AppMotion.playerReducedMotion()

                val distanceFromActive =
                  if (activeLineIndex >= 0) kotlin.math.abs(index - activeLineIndex) else 0

                val lineAlpha by animateFloatAsState(
                  targetValue =
                    when {
                      isActiveLine -> 1.0f
                      distanceFromActive == 1 -> 0.74f
                      distanceFromActive == 2 -> 0.52f
                      else -> 0.34f
                    },
                  animationSpec = tween(durationMillis = if (isActiveLine) 320 else 460, easing = FastOutSlowInEasing),
                  label = "LineAlpha",
                )

                val lineScale by animateFloatAsState(
                  targetValue = if (isActiveLine) 1.025f else 0.985f,
                  animationSpec = spring(dampingRatio = 0.86f, stiffness = 220f),
                  label = "LineScale",
                )

                val lineBlur by animateDpAsState(
                  targetValue =
                    when {
                      isActiveLine || activeLineIndex < 0 -> 0.dp
                      distanceFromActive == 1 -> 0.6.dp
                      distanceFromActive == 2 -> 1.0.dp
                      else -> 0.dp
                    },
                  animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                  label = "LineBlur",
                )

                val activeColor = MaterialTheme.colorScheme.onSurface
                val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)

                val lineColor by animateColorAsState(
                  targetValue = if (leadLit) activeColor else inactiveColor,
                  animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                  label = "LineColor",
                )

                // The active line expands smoothly instead of stepping straight
                // from the resting size to the sung size. Every branch below
                // (dots, glow, sweep, plain) reads this same animated value,
                // so crossing between them mid-expansion never pops the size.
                val lyricFontSizeValue by animateFloatAsState(
                  targetValue =
                    when {
                      leadLit && isLyricsFullscreen -> 30f
                      leadLit -> 26f
                      isLyricsFullscreen -> 24f
                      else -> 22f
                    },
                  animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                  label = "LyricFontSize",
                )
                val lyricFontSize = lyricFontSizeValue.sp

                val translationFontSizeValue by animateFloatAsState(
                  targetValue = if (isActiveLine) 18f else 16f,
                  animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
                  label = "TranslationFontSize",
                )

                Column(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      // The same layer Modifier.blur builds for a shaped edge, but reading the
                      // animated radius while drawing so neighbouring lines do not recompose.
                      .graphicsLayer {
                        val blurPx = lineBlur.toPx()
                        if (blurPx > 0f) {
                          renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                          shape = RoundedCornerShape(8.dp)
                          clip = true
                        }
                      }.graphicsLayer {
                        alpha = lineAlpha
                        scaleX = lineScale
                        scaleY = lineScale
                        transformOrigin =
                          TransformOrigin(
                            when {
                              !hasDuet -> 0.5f
                              line.alignEnd -> 1f
                              else -> 0f
                            },
                            0.5f,
                          )
                      }.clip(RoundedCornerShape(8.dp))
                      .clickable {
                        onTap?.invoke()
                        val targetSeconds = line.time / 1000f
                        PlaybackSession.command("seek", targetSeconds.toString(), "absolute+exact")
                      }.padding(vertical = 4.dp, horizontal = 6.dp),
                  horizontalAlignment = rowAlignment,
                ) {
                  val words = line.words.orEmpty()
                  val nextLineTimeMs =
                    activeLyrics.synced
                      .getOrNull(index + 1)
                      ?.time
                      ?.toLong()
                      ?.coerceAtMost(line.time.toLong() + 8_000L)
                  val hasOriginalWordTiming =
                    words.isNotEmpty() &&
                      (
                        translationDisplayMode != LyricsTranslationDisplayMode.Replace ||
                          line.translation.isNullOrBlank()
                      )
                  val lyricLineEndMs =
                    if (words.isEmpty()) {
                      line.time.toLong()
                    } else {
                      lyricWordEndTime(words, words.lastIndex, line.endTime?.toLong(), nextLineTimeMs)
                    }
                  if (!isBlankLine && hasRomanization) {
                    AnimatedRomanizationText(
                      romanization = romanizationText.orEmpty(),
                      words = words,
                      endTimeMs = lyricLineEndMs,
                      positionMs = smoothPositionMs,
                      baseColor = activeColor,
                      glowColor = activeColor,
                      isActiveLine = leadLit,
                      textAlign = rowTextAlign,
                      modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                  }
                  if (isBlankLine) {
                    // No vocal here (intro, or backing-only stretch between
                    // lines): pulse the instrumental dots instead of leaving
                    // the finished line lit until the next vocal.
                    InstrumentalDots(
                      positionMs = smoothPositionMs,
                      active = isActiveLine,
                      color = if (isActiveLine) activeColor else inactiveColor,
                      fontSize = lyricFontSize,
                      textAlign = rowTextAlign,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  } else if (leadLit && hasOriginalWordTiming && !reducedMotion) {
                    // ArchiveTune GLOW (ditto): the sung word brightens and
                    // carries a growing shadow glow, passed words keep a
                    // faint halo, the rest of the line waits dim.
                    GlowingLyricText(
                      text = displayText,
                      words = words,
                      endTimeMs = lyricLineEndMs,
                      positionMs = smoothPositionMs,
                      activeColor = activeColor,
                      inactiveColor = activeColor.copy(alpha = 0.42f),
                      glowColor = activeColor,
                      fontSize = lyricFontSize,
                      textAlign = rowTextAlign,
                      hasRomanization = hasRomanization,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  } else if (leadLit && hasOriginalWordTiming) {
                    SweepingLyricText(
                      text = displayText,
                      words = words,
                      endTimeMs = lyricLineEndMs,
                      positionMs = smoothPositionMs,
                      activeColor = activeColor,
                      inactiveColor = activeColor.copy(alpha = 0.42f),
                      fontSize = lyricFontSize,
                      textAlign = rowTextAlign,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  } else {
                    Text(
                      text = displayText,
                      color = lineColor,
                      fontSize = lyricFontSize,
                      // One weight in every state/branch: changing weight on
                      // activation would re-measure the glyphs and jump the
                      // centred text sideways while the size is expanding.
                      fontWeight = FontWeight.Black,
                      fontFamily = fontFamilyForText(displayText),
                      textAlign = rowTextAlign,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }

                  // The backing voice stays hidden until its line is being sung, then
                  // appears small and dim under the lead, on its own timings.
                  line.background?.let { backing ->
                    AnimatedVisibility(
                      visible = backingSinging,
                      enter =
                        fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                          slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)) { it / 2 } +
                          scaleIn(
                            initialScale = 0.9f,
                            transformOrigin =
                              TransformOrigin(
                                if (!hasDuet) {
                                  0.5f
                                } else if (line.alignEnd) {
                                  1f
                                } else {
                                  0f
                                },
                                0f,
                              ),
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
                          ) +
                          expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)),
                      exit =
                        fadeOut(tween(300, easing = FastOutSlowInEasing)) +
                          slideOutVertically(tween(380, easing = FastOutSlowInEasing)) { it / 4 } +
                          shrinkVertically(tween(420, easing = FastOutSlowInEasing)),
                    ) {
                      BackingVoice(
                        backing = backing,
                        positionMs = smoothPositionMs,
                        activeColor = activeColor,
                        fullscreen = isLyricsFullscreen,
                        textAlign = rowTextAlign,
                        translated = backing.translation?.trim()?.takeIf { it.isNotBlank() },
                        replaceWithTranslation = translationDisplayMode == LyricsTranslationDisplayMode.Replace,
                      )
                    }
                  }

                  // Render Translation if present (Smaller font size, highlighted together with original when active)
                  if (showTranslationBelow) {
                    val translationColor by animateColorAsState(
                      targetValue =
                        if (isActiveLine) {
                          activeColor.copy(
                            alpha = 0.85f,
                          )
                        } else {
                          inactiveColor.copy(alpha = 0.70f)
                        },
                      animationSpec = tween(durationMillis = 250),
                      label = "TranslationColor",
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = transText.orEmpty(),
                      color = translationColor,
                      fontSize = translationFontSizeValue.sp,
                      fontWeight = FontWeight.Bold,
                      fontFamily = fontFamilyForText(transText.orEmpty()),
                      textAlign = rowTextAlign,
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
              verticalArrangement = Arrangement.spacedBy(14.dp),
              contentPadding = PaddingValues(top = 16.dp, bottom = 220.dp),
            ) {
              itemsIndexed(
                items = activeLyrics.plain,
                key = { index, _ -> index },
                contentType = { _, _ -> "lyric_plain_line" },
              ) { _, lineText ->
                val textToDisplay = if (lineText.isBlank()) "•••" else lineText
                Text(
                  text = textToDisplay,
                  color = MaterialTheme.colorScheme.onSurface,
                  fontSize = 24.sp,
                  fontWeight = FontWeight.Black,
                  fontFamily = fontFamilyForText(textToDisplay),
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
              val emptyLine =
                if (isAudiobook) {
                  stringResource(
                    R.string.audiobook_no_text,
                  )
                } else {
                  rememberPlaceholderLine(LyricsPlaceholders.EMPTY)
                }
              Text(
                text = emptyLine,
                fontFamily = fontFamilyForText(emptyLine),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (isAudiobook || state.onlineEnabled) {
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                  onClick = {
                    if (isAudiobook) {
                      viewModel.loadLyricsForCurrentTrack(forceRefresh = true)
                    } else {
                      viewModel.searchLyricsOnline()
                    }
                  },
                ) {
                  val searchLabel =
                    if (isAudiobook) R.string.audiobook_retry else R.string.lyrics_search_online
                  Text(text = stringResource(searchLabel), fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }

      if (hasLyrics && lyricsViewportPx > 0) {
        val edgeHeight = with(density) { (lyricsViewportPx * 0.22f).toDp().coerceAtMost(96.dp) }
        LyricsEdgeVignette(
          backdrop = lyricsBackdrop,
          height = edgeHeight,
          atTop = true,
          modifier = Modifier.align(Alignment.TopCenter),
        )
        LyricsEdgeVignette(
          backdrop = lyricsBackdrop,
          height = edgeHeight,
          atTop = false,
          modifier = Modifier.align(Alignment.BottomCenter),
        )
      }

      // Optional title and source chips sit on top of the lyrics.
      Column(
        modifier =
          Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        // Optional Header
        if (showTitleHeader) {
          val mediaTitle by PlaybackSession.propString["media-title"].collectAsState()
          val artistName by PlaybackSession.propString["metadata/by-key/Artist"].collectAsState()
          val displayTitle = mediaTitle?.takeIf { it.isNotBlank() } ?: "Current Track"
          val displayArtist = artistName?.takeIf { it.isNotBlank() } ?: ""

          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = displayTitle,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.ExtraBold,
              fontFamily = fontFamilyForText(displayTitle),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
            )
            if (displayArtist.isNotBlank()) {
              Text(
                text = displayArtist,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                fontFamily = fontFamilyForText(displayArtist),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
          Spacer(modifier = Modifier.height(4.dp))
        }

        if (hasEmbedded) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (hasEmbedded) {
              FilterChip(
                selected =
                  state.selectedSource == LyricsSourceType.EMBEDDED || state.selectedSource == LyricsSourceType.LOCAL,
                onClick = { viewModel.switchLyricsSource(LyricsSourceType.EMBEDDED) },
                label = {
                  Text(
                    when {
                      state.hasSavedEdits -> stringResource(R.string.lyrics_source_edited)
                      state.embeddedLyrics?.sourceType == LyricsSourceType.LOCAL ->
                        stringResource(
                          R.string.lyrics_source_local,
                        )
                      else -> stringResource(R.string.lyrics_source_embedded)
                    },
                    fontWeight = FontWeight.Bold,
                  )
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                  ),
              )
            }

            if (hasEmbedded && !isAudiobook) {
              FilterChip(
                selected = state.selectedSource == LyricsSourceType.ONLINE,
                onClick = { viewModel.switchLyricsSource(LyricsSourceType.ONLINE) },
                label = {
                  Text(stringResource(R.string.lyrics_source_online), fontWeight = FontWeight.Bold)
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                  ),
              )
            }

            if (state.isLoading) {
              Spacer(modifier = Modifier.width(6.dp))
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }

      // Error line and the edit / translate / sync footer sit on top of the lyrics.
      Column(
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        state.errorMessage?.let { message ->
          Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = fontFamilyForText(message),
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
          )
        }

        val hasTimedLyricsForActions = state.lyrics?.synced?.isNotEmpty() == true
        val showTranslateAction = hasTimedLyricsForActions && !app.gyrolet.mpvrx.BuildConfig.IS_PLAY_STORE_BUILD
        val leftActionCount = (if (isAudiobook) 0 else 1) + (if (showTranslateAction) 1 else 0)
        val reduceFooterMotion = AppMotion.playerReducedMotion()
        AnimatedVisibility(
          visible = hasTimedLyricsForActions || !isAudiobook,
          enter = fadeIn(if (reduceFooterMotion) AppMotion.ReducedAlpha else AppMotion.Effect.Alpha),
          exit = fadeOut(if (reduceFooterMotion) AppMotion.ReducedAlpha else AppMotion.Effect.Alpha),
        ) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
          ) {
            if (leftActionCount > 0) {
              Column(verticalArrangement = Arrangement.spacedBy(AppConnectedControlShapeTokens.spacing)) {
                if (!isAudiobook) {
                  app.gyrolet.mpvrx.ui.player.controls.components.sheets.LyricsEditAction(
                    viewModel = viewModel,
                    modifier = Modifier.size(40.dp),
                    connectedIndex = 0,
                    connectedCount = leftActionCount,
                  )
                }
                if (showTranslateAction) {
                  val translateInteraction = remember { MutableInteractionSource() }
                  val translatePressed by translateInteraction.collectIsPressedAsState()
                  val translateShape =
                    rememberConnectedShape(
                      leftActionCount - 1,
                      leftActionCount,
                      ConnectedLayout.Vertical,
                      tokens = AppConnectedControlShapeTokens,
                      pressed = translatePressed,
                      selected = state.isTranslationActive,
                    )
                  Surface(
                    onClick = { openTranslateSheet() },
                    enabled = !state.isLoading,
                    shape = translateShape,
                    interactionSource = translateInteraction,
                    color =
                      animatedConnectedContainerColor(
                        selected = state.isTranslationActive,
                        pressed = translatePressed,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                      ),
                    modifier =
                      Modifier.size(40.dp).appPressFeedback(
                        translateInteraction,
                        enabled = !state.isLoading,
                        pressedScale = 0.95f,
                      ),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      if (state.isTranslating) {
                        CircularProgressIndicator(
                          modifier = Modifier.size(20.dp),
                          strokeWidth = 2.5.dp,
                          color = MaterialTheme.colorScheme.primary,
                        )
                      } else {
                        Icon(
                          imageVector = Icons.RoundedFilled.Translate,
                          contentDescription = stringResource(R.string.lyrics_translate_title),
                          tint =
                            if (state.isTranslationActive) {
                              MaterialTheme.colorScheme.primary
                            } else {
                              MaterialTheme.colorScheme.onSurfaceVariant
                            },
                          modifier = Modifier.size(22.dp),
                        )
                      }
                    }
                  }
                }
              }
              if (hasTimedLyricsForActions) Spacer(modifier = Modifier.width(8.dp))
            }

            // Sync Section on the Right (pinned to right when collapsed, expands leftwards across remaining space).
            // The fullscreen toggle sits directly above the sync button as one connected shape
            // pair, mirroring the edit/translate pair on the left.
            if (hasTimedLyricsForActions) {
              val showFullscreenAction = onToggleLyricsFullscreen != null
              Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(AppConnectedControlShapeTokens.spacing),
              ) {
                if (showFullscreenAction) {
                  val fullscreenInteraction = remember { MutableInteractionSource() }
                  val fullscreenPressed by fullscreenInteraction.collectIsPressedAsState()
                  val fullscreenShape =
                    rememberConnectedShape(
                      0,
                      2,
                      ConnectedLayout.Vertical,
                      tokens = AppConnectedControlShapeTokens,
                      pressed = fullscreenPressed,
                      selected = isLyricsFullscreen,
                    )
                  Surface(
                    onClick = onToggleLyricsFullscreen,
                    shape = fullscreenShape,
                    interactionSource = fullscreenInteraction,
                    color =
                      animatedConnectedContainerColor(
                        selected = isLyricsFullscreen,
                        pressed = fullscreenPressed,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                      ),
                    modifier =
                      Modifier.size(40.dp).appPressFeedback(
                        fullscreenInteraction,
                        pressedScale = 0.95f,
                      ),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector =
                          if (isLyricsFullscreen) {
                            Icons.RoundedFilled.FullscreenExit
                          } else {
                            Icons.RoundedFilled.Fullscreen
                          },
                        contentDescription =
                          stringResource(
                            if (isLyricsFullscreen) {
                              R.string.lyrics_fullscreen_exit
                            } else {
                              R.string.lyrics_fullscreen_enter
                            },
                          ),
                        tint =
                          if (isLyricsFullscreen) {
                            MaterialTheme.colorScheme.primary
                          } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                          },
                        modifier = Modifier.size(22.dp),
                      )
                    }
                  }
                }
                Box(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .height(40.dp),
                  contentAlignment = Alignment.CenterEnd,
                ) {
                // When expanded, the sync control bar slides in from right to left, filling the remaining space
                androidx.compose.animation.AnimatedVisibility(
                  visible = isSyncExpanded,
                  enter =
                    if (reduceFooterMotion) {
                      fadeIn(AppMotion.ReducedAlpha)
                    } else {
                      fadeIn(animationSpec = tween(220)) +
                        slideInHorizontally(
                          initialOffsetX = { it },
                          animationSpec = spring(dampingRatio = 0.85f, stiffness = 350f),
                        ) +
                        expandHorizontally(
                          expandFrom = Alignment.End,
                          animationSpec = spring(dampingRatio = 0.85f, stiffness = 350f),
                        )
                    },
                  exit =
                    if (reduceFooterMotion) {
                      fadeOut(AppMotion.ReducedAlpha)
                    } else {
                      fadeOut(animationSpec = tween(180)) +
                        slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(180)) +
                        shrinkHorizontally(shrinkTowards = Alignment.End, animationSpec = tween(180))
                    },
                ) {
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                  ) {
                    Row(
                      modifier =
                        Modifier
                          .fillMaxSize()
                          .padding(horizontal = 4.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      SyncOffsetButton(
                        label = "-0.5s",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.adjustLyricsSyncOffset(-500) },
                      )
                      SyncOffsetButton(
                        label = "-0.1s",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.adjustLyricsSyncOffset(-100) },
                      )
                      SyncOffsetButton(
                        label = "${if (state.syncOffsetMs >= 0) "+" else ""}${state.syncOffsetMs / 1000f}s",
                        modifier = Modifier.weight(1.2f),
                        emphasized = true,
                        onClick = { viewModel.resetLyricsSyncOffset() },
                      )
                      SyncOffsetButton(
                        label = "+0.1s",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.adjustLyricsSyncOffset(100) },
                      )
                      SyncOffsetButton(
                        label = "+0.5s",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.adjustLyricsSyncOffset(500) },
                      )
                      // Collapse close button
                      Box(
                        modifier =
                          Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { isSyncExpanded = false }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                      ) {
                        Icon(
                          imageVector = Icons.RoundedFilled.Close,
                          contentDescription = stringResource(R.string.ui_close),
                          tint = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    }
                  }
                }

                // When collapsed, the sync icon button sits on the far right
                androidx.compose.animation.AnimatedVisibility(
                  visible = !isSyncExpanded,
                  enter =
                    if (reduceFooterMotion) {
                      fadeIn(AppMotion.ReducedAlpha)
                    } else {
                      fadeIn(animationSpec = tween(220)) +
                        expandHorizontally(
                          expandFrom = Alignment.End,
                          animationSpec = spring(dampingRatio = 0.85f, stiffness = 350f),
                        )
                    },
                  exit =
                    if (reduceFooterMotion) {
                      fadeOut(AppMotion.ReducedAlpha)
                    } else {
                      fadeOut(animationSpec = tween(180)) +
                        shrinkHorizontally(shrinkTowards = Alignment.End, animationSpec = tween(180))
                    },
                ) {
                  val syncInteraction = remember { MutableInteractionSource() }
                  val syncPressed by syncInteraction.collectIsPressedAsState()
                  Surface(
                    onClick = { isSyncExpanded = true },
                    shape =
                      if (showFullscreenAction) {
                        rememberConnectedShape(
                          1,
                          2,
                          ConnectedLayout.Vertical,
                          tokens = AppConnectedControlShapeTokens,
                          pressed = syncPressed,
                          selected = state.syncOffsetMs != 0,
                        )
                      } else {
                        RoundedCornerShape(12.dp)
                      },
                    interactionSource = syncInteraction,
                    color =
                      if (state.syncOffsetMs !=
                        0
                      ) {
                        MaterialTheme.colorScheme.primaryContainer
                      } else {
                        MaterialTheme.colorScheme.surfaceVariant
                      },
                    modifier = Modifier.size(40.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.RoundedFilled.Timer,
                        contentDescription = stringResource(R.string.lyrics_sync_timing),
                        tint =
                          if (state.syncOffsetMs !=
                            0
                          ) {
                            MaterialTheme.colorScheme.primary
                          } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                          },
                        modifier = Modifier.size(22.dp),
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

      // Compact way back to the sung line, sitting on the same row as the
      // translate / timer controls, and hidden while the timer controls are open.
      AnimatedVisibility(
        visible =
          !followingActiveLine &&
            !isSyncExpanded &&
            activeLineIndex >= 0 &&
            state.lyrics?.synced?.isNotEmpty() == true,
        enter = fadeIn(tween(160)) + slideInVertically(tween(160)) { it / 2 },
        exit = fadeOut(tween(120)) + slideOutVertically(tween(120)) { it / 2 },
        // The footer icons are 40.dp tall with 6.dp of row padding and 4.dp
        // below, so their centre is 30.dp from the bottom. The chip is 28.dp
        // tall, which 16.dp of bottom padding lines up with.
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
      ) {
        JumpToActiveLineButton(
          listState = listState,
          activeLineIndex = activeLineIndex,
          onClick = { followingActiveLine = true },
        )
      }
    }
  }

  if (showTranslateDialogLocal) {
    LyricsTranslateDialog(
      viewModel = viewModel,
      onDismiss = { showTranslateDialogLocal = false },
    )
  }
}

@Composable
private fun LyricsEdgeVignette(
  backdrop: HazeState,
  height: Dp,
  atTop: Boolean,
  modifier: Modifier = Modifier,
) {
  val surface = MaterialTheme.colorScheme.surface
  val style =
    remember(surface, atTop) {
      HazeBlurStyle {
        blurRadius(8.dp)
        noiseFactor(0f)
        backgroundColor(surface)
        colorEffects(listOf(HazeColorEffect.tint(surface.copy(alpha = 0.08f))))
        fallbackColorEffect(HazeColorEffect.tint(surface.copy(alpha = 0.5f)))
        alpha(0.24f)
        progressive(
          HazeProgressive.verticalGradient(
            startIntensity = if (atTop) 1f else 0f,
            endIntensity = if (atTop) 0f else 1f,
          ),
        )
        mask(
          Brush.verticalGradient(
            0f to Color.Transparent,
            (if (atTop) 0.18f else 0.5f) to Color.White.copy(alpha = if (atTop) 0.55f else 0.35f),
            (if (atTop) 0.5f else 0.82f) to Color.White.copy(alpha = if (atTop) 0.35f else 0.55f),
            1f to Color.Transparent,
          ),
        )
      }
    }
  Box(
    modifier
      .fillMaxWidth()
      .height(height)
      .hazeBlur(input = HazeInput.Sources(backdrop), style = style),
  )
}

private fun Modifier.lyricsEdgeFade(): Modifier =
  graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
      val edge = minOf(0.22f, 96.dp.toPx() / size.height)
      // Smoothstep samples soften the start and end of each fade.
      val mask =
        Brush.verticalGradient(
          0f to Color.Transparent,
          edge * 0.25f to Color.White.copy(alpha = 0.15625f),
          edge * 0.5f to Color.White.copy(alpha = 0.5f),
          edge * 0.75f to Color.White.copy(alpha = 0.84375f),
          edge to Color.White,
          1f - edge to Color.White,
          1f - edge * 0.75f to Color.White.copy(alpha = 0.84375f),
          1f - edge * 0.5f to Color.White.copy(alpha = 0.5f),
          1f - edge * 0.25f to Color.White.copy(alpha = 0.15625f),
          1f to Color.Transparent,
        )
      onDrawWithContent {
        drawContent()
        drawRect(mask, blendMode = BlendMode.DstIn)
      }
    }

/**
 * The compact way back to the line being sung, shown while that line is off
 * screen. The arrow points at where it now sits relative to the list on screen.
 */
@Composable
private fun JumpToActiveLineButton(
  listState: LazyListState,
  activeLineIndex: Int,
  onClick: () -> Unit,
) {
  val activeAbove = activeLineIndex >= 0 && activeLineIndex < listState.firstVisibleItemIndex
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(50),
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
    shadowElevation = 2.dp,
    modifier = Modifier.height(28.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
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
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = stringResource(R.string.lyrics_jump_to_current_line),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
      )
    }
  }
}

/**
 * The instrumental stretch between vocals: three dots carrying a smooth wave
 * of light while the gap line is the one being sung (PixelPlayer-style
 * travelling pulse: each dot grows and brightens as the wave crosses it),
 * and dim and still when it is not.
 */
@Composable
private fun InstrumentalDots(
  positionMs: State<Long>,
  active: Boolean,
  color: Color,
  fontSize: TextUnit,
  textAlign: TextAlign,
  modifier: Modifier = Modifier,
) {
  val reducedMotion = AppMotion.playerReducedMotion()
  // Continuous phase in [0, 3): fractional position along the dot cycle, so the
  // pulse travels smoothly instead of stepping dot-to-dot.
  val phase by remember(positionMs) {
    derivedStateOf { (positionMs.value.toFloat() / INSTRUMENTAL_DOT_STEP_MS) % 3f }
  }
  val density = LocalDensity.current
  val baseRadius = with(density) { (fontSize.value * 0.16f).dp }
  val spacing = 6.dp
  val maxRadius = baseRadius * 1.3f
  Box(
    modifier = modifier,
    contentAlignment =
      when (textAlign) {
        TextAlign.End -> Alignment.CenterEnd
        TextAlign.Center -> Alignment.Center
        else -> Alignment.CenterStart
      },
  ) {
    Canvas(
      modifier =
        Modifier.size(
          width = maxRadius * 2 * 3 + spacing * 2,
          height = maxRadius * 2 * 1.15f,
        ),
    ) {
      val centerY = size.height / 2f
      val baseRadiusPx = baseRadius.toPx()
      val maxRadiusPx = maxRadius.toPx()
      val spacingPx = spacing.toPx()
      for (dot in 0 until 3) {
        val distance = kotlin.math.abs(phase - dot)
        val cyclicDistance = minOf(distance, 3f - distance)
        val wave =
          if (active && !reducedMotion) {
            val t = (1f - cyclicDistance).coerceIn(0f, 1f)
            t * t * (3f - 2f * t)
          } else {
            0f
          }
        val radius = baseRadiusPx * (0.75f + 0.55f * wave)
        val alpha =
          when {
            !active -> 0.7f
            reducedMotion -> if (dot == phase.toInt()) 1f else 0.45f
            else -> 0.4f + 0.6f * wave
          }
        drawCircle(
          color = color.copy(alpha = alpha),
          radius = radius,
          center = Offset(maxRadiusPx + dot * (maxRadiusPx * 2 + spacingPx), centerY),
        )
      }
    }
  }
}

/**
 * The backing voice of a line: smaller and dimmer than the lead, swept word by
 * word on its own timings when the source has them and shown whole when it has
 * not.
 */
@Composable
private fun BackingVoice(
  backing: SyncedLine,
  positionMs: State<Long>,
  activeColor: Color,
  fullscreen: Boolean,
  textAlign: TextAlign,
  translated: String? = null,
  replaceWithTranslation: Boolean = false,
) {
  val size = if (fullscreen) 19.sp else 17.sp
  val words = backing.words
  if (translated != null && replaceWithTranslation) {
    Text(
      text = translated,
      color = activeColor.copy(alpha = 0.7f),
      fontSize = size,
      fontWeight = FontWeight.Bold,
      fontFamily = fontFamilyForText(translated),
      textAlign = textAlign,
      modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    )
    return
  }
  if (words.isNullOrEmpty()) {
    Text(
      text = backing.line,
      color = activeColor.copy(alpha = 0.6f),
      fontSize = size,
      fontWeight = FontWeight.Bold,
      fontFamily = fontFamilyForText(backing.line),
      textAlign = textAlign,
      modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    )
    return
  }
  SweepingLyricText(
    text = backing.line,
    words = words,
    endTimeMs = lyricWordEndTime(words, words.lastIndex, backing.endTime?.toLong()),
    positionMs = positionMs,
    activeColor = activeColor.copy(alpha = 0.78f),
    inactiveColor = activeColor.copy(alpha = 0.28f),
    fontSize = size,
    textAlign = textAlign,
    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
  )
}

// One equal-weight segment of the sync offset pill; `emphasized` marks the center reset/readout segment.
@Composable
private fun SyncOffsetButton(
  label: String,
  modifier: Modifier = Modifier,
  emphasized: Boolean = false,
  onClick: () -> Unit,
) {
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 6.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}

/**
 * Interpolates the polled playback position with the display frame clock so letter reveals stay
 * fluid between position updates. Backward jumps (seeks) snap; forward extrapolation is capped so
 * a stalled poll cannot run ahead.
 *
 * [rawPositionMs] is read only inside effects, so position polls do not recompose the caller.
 */
@Composable
internal fun rememberSmoothedPositionMs(
  rawPositionMs: () -> Long,
  isPlaying: Boolean,
  speed: Float,
  syncOffsetMs: Int = 0,
): State<Long> {
  val currentRawPositionMs by rememberUpdatedState(rawPositionMs)
  val smoothed = remember { mutableLongStateOf(Snapshot.withoutReadObservation(rawPositionMs)) }

  LaunchedEffect(isPlaying, speed, syncOffsetMs) {
    val playbackRate = speed.coerceIn(0.1f, 8f).toDouble()
    if (!isPlaying) {
      snapshotFlow { currentRawPositionMs() }.collect { smoothed.longValue = it }
      return@LaunchedEffect
    }

    var observedRawMs = currentRawPositionMs()
    var anchorRawMs = observedRawMs.toDouble()
    var renderedMs =
      if (abs(smoothed.longValue - observedRawMs) > 400L) {
        observedRawMs.toDouble()
      } else {
        maxOf(smoothed.longValue.toDouble(), observedRawMs.toDouble())
      }
    smoothed.longValue = renderedMs.roundToLong()
    var anchorFrameNanos = 0L
    var previousFrameNanos = 0L

    while (isActive) {
      withFrameNanos { frameNanos ->
        if (previousFrameNanos == 0L) {
          anchorFrameNanos = frameNanos
          previousFrameNanos = frameNanos
          smoothed.longValue = renderedMs.roundToLong()
          return@withFrameNanos
        }

        val rawMs = currentRawPositionMs()
        var snappedToPoll = false
        if (rawMs != observedRawMs) {
          val anchorElapsedMs = (frameNanos - anchorFrameNanos) / 1_000_000.0
          val expectedRawMs = anchorRawMs + (anchorElapsedMs * playbackRate).coerceAtMost(800.0)
          if (rawMs < observedRawMs || abs(rawMs - expectedRawMs) > 400.0) {
            renderedMs = rawMs.toDouble()
            snappedToPoll = true
          }
          observedRawMs = rawMs
          anchorRawMs = rawMs.toDouble()
          anchorFrameNanos = frameNanos
        }

        val elapsedFromAnchorMs = (frameNanos - anchorFrameNanos) / 1_000_000.0
        val targetMs = anchorRawMs + (elapsedFromAnchorMs * playbackRate).coerceAtMost(800.0)
        val frameDeltaMs = ((frameNanos - previousFrameNanos) / 1_000_000.0).coerceIn(0.0, 50.0)
        val predictedMs = renderedMs + frameDeltaMs * playbackRate
        val correction = 1.0 - exp(-frameDeltaMs / 120.0)
        val correctedMs = predictedMs + (targetMs - predictedMs) * correction
        renderedMs = if (snappedToPoll) targetMs else maxOf(renderedMs, correctedMs)
        smoothed.longValue = renderedMs.roundToLong()
        previousFrameNanos = frameNanos
      }
    }
  }
  return smoothed
}

internal fun String.hasRtlDirection(): Boolean =
  firstNotNullOfOrNull { character ->
    when (Character.getDirectionality(character)) {
      Character.DIRECTIONALITY_LEFT_TO_RIGHT -> false
      Character.DIRECTIONALITY_RIGHT_TO_LEFT,
      Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
      -> true
      else -> null
    }
  } ?: false
