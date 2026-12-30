/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import app.gyrolet.mpvrx.ui.browser.NavigationJellyMotion
import app.gyrolet.mpvrx.ui.browser.drawNavigationJellyGlow
import app.gyrolet.mpvrx.ui.browser.navigationJellyPath
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.utils.rememberAppHaptics
import app.gyrolet.mpvrx.ui.liquidglass.LocalKyantPlayerBackdrop
import app.gyrolet.mpvrx.ui.liquidglass.controlLiquidGlassSurface
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassTint
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

private const val BACKING_LEAD_IN_MS = 120L
private const val BACKING_TAIL_MS = 350L
private const val LEAD_DONE_GRACE_MS = 150L
private const val AMLL_DOT3_TRAILING_MS = 750f
private const val AMLL_EXIT_PHASE1_MS = 750f
private const val AMLL_EXIT_PHASE2_MS = 250f
private const val AMLL_EXIT_TOTAL_MS = 1_000L
private const val AMLL_EXIT_FADE_MS = 250f
private const val AMLL_ENTER_HOLD_MS = 500L
private const val AMLL_ENTER_FADE_MS = 180f
private const val AMLL_DOT_ENTER_FADE_MS = 750f
private const val AMLL_DOT_ENTER_STAGGER_MS = 80f
private const val AMLL_DOT_ENTER_TOTAL_MS = 910L
private const val AMLL_BREATHE_BASE_PERIOD_MS = 4_000L
private const val AMLL_FALLBACK_HOLD_THRESHOLD_MS = 3_000L
private const val AMLL_BREATHE_MAX_SCALE = 1.25f
private const val AMLL_BREATHE_MIN_SCALE = 0.40f
private const val AMLL_DOT_INACTIVE_OPACITY = 0.20f
private const val AMLL_DOT_ACTIVE_OPACITY = 0.90f

private val AmllLightingEasing = CubicBezierEasing(0.56f, 0.01f, 0.45f, 1f)
private val AmllEnterFadeEasing = CubicBezierEasing(0.59f, 0.02f, 0.07f, 1f)
private val AmllExitPhase1Easing = CubicBezierEasing(0.14f, 0.06f, 0.25f, 1f)
private val AmllExitPhase2Easing = CubicBezierEasing(0.29f, 0.03f, 1f, 0.38f)
private val AmllExitFadeEasing = CubicBezierEasing(0.43f, 0.08f, 0.83f, 0.31f)

private fun amllBreathingProgress(t: Double): Double {
  if (t <= 0.0) return 0.0
  if (t >= 1.0) return 1.0
  val angle = 4.0 * Math.PI * t
  val s = sin(angle)
  val c = cos(angle)
  return t - 0.084 * s + 0.008 * (1.0 - c) + 0.0046 * s * (c - s)
}

private fun amllDotEnterAlpha(
  index: Int,
  internalMs: Float,
): Float {
  val t = ((internalMs - index * AMLL_DOT_ENTER_STAGGER_MS) / AMLL_DOT_ENTER_FADE_MS).coerceIn(0f, 1f)
  return t * t
}

private fun amllDotFraction(
  startDelayMs: Float,
  durationMs: Float,
  internalMs: Float,
  target: Float,
): Float {
  if (internalMs <= startDelayMs || durationMs <= 0f) return 0f
  val localT = ((internalMs - startDelayMs) / durationMs).coerceIn(0f, 1f)
  return AmllLightingEasing.transform(localT) * target
}

private const val INSTRUMENTAL_DOT_STEP_MS = 350L
private const val SCROLL_ANTICIPATION_MS = 100L
private val AppleEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val AppleFadeEaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val BalancedLineBreak = LineBreak.Paragraph.copy(strategy = LineBreak.Strategy.Balanced)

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
  val estimatedWordAnimation by audioPreferences.lyricsEstimatedWordAnimation.collectAsState()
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
  var lyricsViewportWidthPx by remember { mutableIntStateOf(0) }
  // When a sheet-level callback is provided the translate dialog is shown at the top-level
  // PlayerSheets composable (no nested PlayerSheet scrim). Fall back to local state for
  // call-sites that do not wire the callback (e.g. the in-sheet lyrics panel).
  var showTranslateDialogLocal by remember { mutableStateOf(false) }
  val openTranslateSheet: () -> Unit = onOpenTranslateSheet ?: { showTranslateDialogLocal = true }

  val paused by PlaybackSession.propBoolean["pause"].collectAsState()
  val playbackSpeed by PlaybackSession.propFloat["speed"].collectAsState()
  val syncOffsetMs = state.syncOffsetMs
  val hasSyncedLyrics = !state.lyrics?.synced.isNullOrEmpty()
  // Position polls arrive every 50-500ms; per-letter animation needs a per-frame clock.
  val smoothPositionMs =
    rememberSmoothedPositionMs(
      rawPositionMs = { (precisePosition.value * 1000).toLong() + syncOffsetMs },
      isPlaying = paused == false && hasSyncedLyrics,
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
  // Anticipate the next line by 100ms so the list glides into place just before singing starts.
  val scrollLineIndex by remember(state.lyrics, smoothPositionMs) {
    derivedStateOf {
      val synced = state.lyrics?.synced
      if (synced.isNullOrEmpty()) {
        state.activeLineIndex
      } else {
        app.gyrolet.mpvrx.utils.media.LyricsUtils
          .getActiveLineIndex(synced, smoothPositionMs.value + SCROLL_ANTICIPATION_MS, 0)
      }
    }
  }

  // Playback follows normally until the reader deliberately browses or taps a line.
  // A seek changes the highlighted words, not the manual viewport. Only the jump chip
  // enables following again, except when a genuinely different lyric timeline is loaded.
  val lyricsJumpKey = remember(playbackState.currentItem?.stableId, state.lyrics?.synced) {
    playbackState.currentItem?.stableId to state.lyrics?.synced?.map { it.time }
  }
  var followingActiveLine by remember(lyricsJumpKey) { mutableStateOf(true) }
  var jumpSignal by remember(lyricsJumpKey) { mutableIntStateOf(0) }
  val jumpToActiveLine: () -> Unit = {
    followingActiveLine = true
    jumpSignal++
  }

  val hasEmbedded = state.embeddedLyrics != null && state.embeddedLyrics?.isValid() == true
  val hasLyrics = state.lyrics?.let { !it.synced.isNullOrEmpty() || !it.plain.isNullOrEmpty() } == true
  val lyricsBackdrop = rememberHazeState()
  val lyricsGlassEnabled = liquidGlassActive()
  val parentBackdrop = LocalKyantPlayerBackdrop.current
  val lyricsLayerBackdrop = rememberLayerBackdrop()
  val floatingGlassBackdrop =
    if (lyricsGlassEnabled) {
      if (parentBackdrop != null) {
        rememberCombinedBackdrop(parentBackdrop, lyricsLayerBackdrop)
      } else {
        lyricsLayerBackdrop
      }
    } else {
      null
    }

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
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      app.gyrolet.mpvrx.ui.player.OfflineAction(viewModel, true)
      Box(modifier = Modifier.fillMaxSize()) {
      // Lyrics run edge to edge so they fill the sections the source chips and the
      // action footer used to reserve; those controls float above the text instead.
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .onSizeChanged {
              lyricsViewportPx = it.height
              lyricsViewportWidthPx = it.width
            }
            .then(if (lyricsGlassEnabled) Modifier.layerBackdrop(lyricsLayerBackdrop) else Modifier)
            .then(
              if (hasLyrics) {
                if (lyricsGlassEnabled) {
                  Modifier.lyricsEdgeFade()
                } else {
                  Modifier.hazeSource(lyricsBackdrop).lyricsEdgeFade()
                }
              } else {
                Modifier
              },
            ),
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
            val lineGapPx = with(density) { 18.dp.toPx() }
            // Keep fullscreen pinned to the resting normal-mode anchor so switching
            // Normal <-> Fullscreen never drops the active line to the middle of the screen.
            // Guard against frame-0 overwrites when exiting fullscreen while lyricsViewportPx
            // is still the tall fullscreen height.
            var maxSeenViewportPx by remember { mutableIntStateOf(0) }
            var savedNormalAnchorYPx by remember { mutableFloatStateOf(0f) }
            SideEffect {
              if (lyricsViewportPx > maxSeenViewportPx) {
                maxSeenViewportPx = lyricsViewportPx
              }
              val isActuallyNormalHeight =
                !isLyricsFullscreen &&
                  lyricsViewportPx > 0 &&
                  (savedNormalAnchorYPx == 0f || maxSeenViewportPx == 0 || lyricsViewportPx < maxSeenViewportPx * 0.78f)
              if (isActuallyNormalHeight) {
                savedNormalAnchorYPx = lyricsViewportPx * 0.5f
              }
            }
            val anchorYPx =
              when {
                savedNormalAnchorYPx > 0f -> savedNormalAnchorYPx
                lyricsViewportPx > 0 && isLyricsFullscreen -> lyricsViewportPx * 0.29f
                else -> lyricsViewportPx * 0.5f
              }
            // A duet puts the answering singer on the opposite edge; a solo song stays centred.
            val hasDuet = remember(activeLyrics) { activeLyrics.synced.any { it.alignEnd } }
            val currentTrackKey = playbackState.currentItem?.stableId
            val songwriters =
              remember(activeLyrics, currentTrackKey) {
                activeLyrics.songwriters?.takeIf { it.isNotEmpty() } ?: readAudioWriterCredits()
              }
            AmllLyricsList(
              lines = activeLyrics.synced,
              contentKey = lyricsJumpKey,
              activeLineIndex = scrollLineIndex.coerceAtLeast(0),
              viewportHeightPx = lyricsViewportPx,
              lineGapPx = lineGapPx,
              isFollowing = followingActiveLine,
              jumpSignal = jumpSignal,
              anchorYPx = anchorYPx,
              reflowMode = isLyricsFullscreen,
              onUserScrollStart = { followingActiveLine = false },
              modifier = Modifier.fillMaxSize(),
              footerContent =
                if (songwriters.isNotEmpty()) {
                  {
                    Text(
                      text = "Written by ${songwriters.joinToString(", ")}",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                      textAlign = TextAlign.Center,
                      modifier =
                        Modifier
                          .fillMaxWidth()
                          .padding(top = 28.dp, bottom = 24.dp, start = 16.dp, end = 16.dp),
                    )
                  }
                } else {
                  null
                },
            ) { index, line, holdViewport ->
                val isPrimaryLine = index == activeLineIndex
                // Voices overlap: a line whose words are still being sung stays lit
                // after the next one has taken over the cursor.
                val stillSinging by remember(line) {
                  derivedStateOf {
                    val end = line.endTime
                    end != null &&
                      smoothPositionMs.value in line.time.toLong() until end.toLong()
                  }
                }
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
                val isActiveLine = isPrimaryLine || stillSinging || backingSinging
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
                val isLastLine = index == activeLyrics.synced.lastIndex
                val lastLineEnded by remember(line, isLastLine) {
                  derivedStateOf {
                    val end = line.endTime
                    isLastLine &&
                      end != null &&
                      smoothPositionMs.value >= end.toLong() + LEAD_DONE_GRACE_MS
                  }
                }
                val leadLit =
                  isActiveLine &&
                    !lastLineEnded &&
                    !(leadFinished && line.background != null && backingSinging)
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
                  remember(line.line, line.translation, line.romanization, translationDisplayMode, state.isTranslationActive) {
                    if (!state.isTranslationActive) {
                      Pair(line.line.trim(), null)
                    } else {
                      val rawTrans = line.translation?.trim()?.takeIf { it.isNotBlank() }
                      val rawRom = line.romanization?.trim()?.takeIf { it.isNotBlank() }
                      if (translationDisplayMode == LyricsTranslationDisplayMode.Replace && (rawTrans != null || rawRom != null)) {
                        Pair(rawTrans ?: rawRom.orEmpty(), null)
                      } else if (rawTrans != null && !rawTrans.equals(line.line.trim(), ignoreCase = true)) {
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
                  }

                val isBlankLine = ogText.isBlank()
                val displayText = if (isBlankLine) "•••" else ogText
                val hasTranslation = !transText.isNullOrBlank()

                // Only show romanization/transliteration when translation mode is active and
                // not replacing the original line with a single line.
                val showDualSubLine =
                  state.isTranslationActive &&
                    translationDisplayMode != LyricsTranslationDisplayMode.Replace
                val romanizationText =
                  remember(line.romanization, ogText, showDualSubLine) {
                    if (!showDualSubLine) {
                      null
                    } else {
                      line.romanization?.trim()?.takeIf {
                        it.isNotBlank() && !it.equals(ogText, ignoreCase = true)
                      }
                    }
                  }
                val hasRomanization = romanizationText != null
                val showTranslationBelow =
                  showDualSubLine &&
                    hasTranslation &&
                    !transText.equals(romanizationText, ignoreCase = true)

                val distanceFromActive =
                  if (activeLineIndex >= 0) kotlin.math.abs(index - activeLineIndex) else 0
                val isPastLine = activeLineIndex >= 0 && index < activeLineIndex && !isActiveLine

                val lineAlpha by animateFloatAsState(
                  targetValue =
                    when {
                      isActiveLine -> 1.0f
                      isPastLine && distanceFromActive == 1 -> 0.24f
                      isPastLine -> 0.16f
                      distanceFromActive == 1 -> 0.35f
                      distanceFromActive == 2 -> 0.26f
                      else -> 0.18f
                    },
                  animationSpec = tween(durationMillis = if (isActiveLine) 340 else 480, easing = AppleFadeEaseOut),
                  label = "LineAlpha",
                )

                // AMLL-style overdamped smooth lift (no bounce) that stays lifted once started/finished.
                val hasStartedOrFinished = isActiveLine || (activeLineIndex >= 0 && index <= activeLineIndex)
                val lineLift by animateDpAsState(
                  targetValue = if (hasStartedOrFinished) (-2.dp) else 0.dp,
                  animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 195f),
                  label = "LineLift",
                )

                val activeColor = MaterialTheme.colorScheme.onSurface
                val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)

                val lineColor by animateColorAsState(
                  targetValue = if (leadLit) activeColor else inactiveColor,
                  animationSpec = tween(durationMillis = 420, easing = AppleFadeEaseOut),
                  label = "LineColor",
                )

                // Uniform font size per mode (26.sp normal / 28.sp fullscreen) so lines stay
                // balanced and rarely re-wrap when toggling fullscreen.
                val lyricFontSize = if (isLyricsFullscreen) 28.sp else 26.sp

                val translationFontSize = 16.sp

                Column(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .graphicsLayer {
                        alpha = if (isBlankLine && !isActiveLine) 0f else lineAlpha
                        translationY = lineLift.toPx()
                      }.clip(RoundedCornerShape(8.dp))
                      .clickable(enabled = !isBlankLine) {
                        holdViewport()
                        onTap?.invoke()
                        val targetSeconds = line.time / 1000f
                        PlaybackSession.command("seek", targetSeconds.toString(), "absolute+exact")
                      }.padding(vertical = if (isBlankLine && !isActiveLine) 0.dp else 4.dp, horizontal = 6.dp),
                  horizontalAlignment = rowAlignment,
                ) {
                  val words = line.words.orEmpty()
                  val nextLineTimeMs =
                    activeLyrics.synced
                      .getOrNull(index + 1)
                      ?.time
                      ?.toLong()
                      ?.coerceAtMost(line.time.toLong() + 8_000L)
                  val lineFontSize = if (isLyricsFullscreen) 28.sp else 26.sp
                  val isDevanagari = remember(displayText) { containsDevanagari(displayText) }
                  val lineFontWeight = if (isDevanagari) FontWeight.Bold else FontWeight.Black
                  // In duets (v1/v2), keep each singer's column up to ~70% of the viewport width
                  // so lines feel balanced on phones, foldables, and tablets without stretching.
                  val duetWidthModifier =
                    if (hasDuet && lyricsViewportWidthPx > 0) {
                      Modifier.widthIn(max = with(density) { (lyricsViewportWidthPx * 0.72f).toDp() })
                    } else {
                      Modifier.fillMaxWidth()
                    }
                  val hasRealWordTiming = words.any { !it.estimated }
                  val isReplacingWithTranslation =
                    state.isTranslationActive &&
                      translationDisplayMode == LyricsTranslationDisplayMode.Replace &&
                      (!line.translation.isNullOrBlank() || !line.romanization.isNullOrBlank())
                  val hasOriginalWordTiming =
                    words.isNotEmpty() &&
                      (hasRealWordTiming || estimatedWordAnimation)
                  val lyricLineEndMs =
                    if (words.isEmpty()) {
                      line.time.toLong()
                    } else {
                      lyricWordEndTime(words, words.lastIndex, line.endTime?.toLong(), nextLineTimeMs)
                    }
                  // Apple Music style: pair romanization (when available) or dual-line translation
                  // word-below-word directly underneath each lead word, passing the EXACT TTML
                  // syllable spans to each top word and matching time window to the word below.
                  val pairedSubText =
                    when {
                      hasRomanization -> romanizationText.orEmpty()
                      showTranslationBelow -> transText.orEmpty()
                      else -> ""
                    }
                  val dualLinePairs =
                    remember(displayText, pairedSubText) {
                      if (pairedSubText.isBlank()) {
                        emptyList()
                      } else {
                        pairDualLineTokens(displayText, pairedSubText)
                      }
                    }
                  val useAlignedDualLine =
                    dualLinePairs.isNotEmpty() &&
                      !isBlankLine
                  val showFlatRomanizationAbove = !isBlankLine && hasRomanization && !useAlignedDualLine
                  if (showFlatRomanizationAbove) {
                    AnimatedRomanizationText(
                      romanization = romanizationText.orEmpty(),
                      words = words,
                      endTimeMs = lyricLineEndMs,
                      positionMs = smoothPositionMs,
                      baseColor = activeColor,
                      isActiveLine = leadLit,
                      textAlign = rowTextAlign,
                      modifier = duetWidthModifier,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                  }
                  if (isBlankLine) {
                    val gapEndMs =
                      line.endTime?.toLong()
                        ?: activeLyrics.synced.getOrNull(index + 1)?.time?.toLong()
                    InstrumentalDots(
                      positionMs = smoothPositionMs,
                      active = isActiveLine,
                      isPlaying = paused == false,
                      fontSize = lyricFontSize,
                      color = activeColor,
                      textAlign = rowTextAlign,
                      gapStartMs = line.time.toLong(),
                      gapEndMs = gapEndMs,
                      isIntro = index == 0,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  } else if (useAlignedDualLine) {
                    val subInactiveColor = activeColor.copy(alpha = if (leadLit) 0.40f else 0.70f * inactiveColor.alpha)
                    val translationColor by animateColorAsState(
                      targetValue =
                        if (isActiveLine) {
                          activeColor.copy(alpha = 0.85f)
                        } else {
                          inactiveColor.copy(alpha = 0.70f)
                        },
                      animationSpec = tween(durationMillis = 250),
                      label = "TranslationColor",
                    )
                    AlignedDualLine(
                      pairs = dualLinePairs,
                      fullText = displayText,
                      words = words,
                      endTimeMs = lyricLineEndMs,
                      positionMs = smoothPositionMs,
                      leadLit = leadLit,
                      hasWordTiming = hasOriginalWordTiming,
                      useProportionalSpans = isReplacingWithTranslation,
                      activeColor = activeColor,
                      inactiveColor = activeColor.copy(alpha = 0.42f),
                      subInactiveColor = subInactiveColor,
                      lineColor = lineColor,
                      translationColor = translationColor,
                      lyricFontSize = lyricFontSize,
                      translationFontSize = if (hasRomanization) 15.sp else translationFontSize,
                      lyricFontWeight = lineFontWeight,
                      hasRomanization = hasRomanization,
                      rowAlignment = rowAlignment,
                      modifier = duetWidthModifier,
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
                      style = MaterialTheme.typography.headlineSmall.copy(fontWeight = lineFontWeight),
                      useProportionalSpans = isReplacingWithTranslation,
                      modifier = duetWidthModifier,
                    )
                  } else {
                    Text(
                      text = displayText,
                      color = lineColor,
                      fontSize = lyricFontSize,
                      fontWeight = lineFontWeight,
                      fontFamily = fontFamilyForText(displayText),
                      textAlign = rowTextAlign,
                      style =
                        MaterialTheme.typography.headlineSmall.copy(
                          lineHeight = lyricFontSize * 1.32f,
                          lineBreak = BalancedLineBreak,
                          platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                      modifier = duetWidthModifier,
                    )
                  }

                  // The backing voice stays hidden until its line is being sung, then
                  // appears small and dim under the lead, on its own timings.
                  line.background?.let { backing ->
                    AnimatedVisibility(
                      visible = backingSinging,
                      enter =
                        fadeIn(tween(340, easing = AppleFadeEaseOut)) +
                          slideInVertically(spring(dampingRatio = 0.78f, stiffness = 180f)) { it / 2 } +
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
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 180f),
                          ) +
                          expandVertically(spring(dampingRatio = 0.78f, stiffness = 180f)),
                      exit =
                        fadeOut(tween(320, easing = AppleFadeEaseOut)) +
                          slideOutVertically(tween(380, easing = AppleEaseOut)) { it / 4 } +
                          shrinkVertically(tween(420, easing = AppleEaseOut)),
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
                  val translationAlreadyPaired = useAlignedDualLine && !hasRomanization
                  if (showTranslationBelow && !translationAlreadyPaired) {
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
                      fontSize = translationFontSize,
                      fontWeight = FontWeight.Bold,
                      fontFamily = fontFamilyForText(transText.orEmpty()),
                      textAlign = rowTextAlign,
                      modifier = duetWidthModifier,
                    )
                  }
                }
            }
          }

          activeLyrics != null && !activeLyrics.plain.isNullOrEmpty() -> {
            val currentTrackKey = playbackState.currentItem?.stableId
            val plainSongwriters =
              remember(activeLyrics, currentTrackKey) {
                activeLyrics.songwriters?.takeIf { it.isNotEmpty() } ?: readAudioWriterCredits()
              }
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.spacedBy(16.dp),
              contentPadding = PaddingValues(top = 24.dp, bottom = 220.dp, start = 12.dp, end = 12.dp),
            ) {
              itemsIndexed(
                items = activeLyrics.plain,
                key = { index, _ -> index },
                contentType = { _, _ -> "lyric_plain_line" },
              ) { _, lineText ->
                val textToDisplay = if (lineText.isBlank()) "•••" else lineText
                Text(
                  text = textToDisplay,
                  color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                  fontSize = if (isLyricsFullscreen) 28.sp else 26.sp,
                  fontWeight = FontWeight.Black,
                  fontFamily = fontFamilyForText(textToDisplay),
                  textAlign = TextAlign.Center,
                  style = MaterialTheme.typography.headlineSmall.copy(lineBreak = BalancedLineBreak),
                  modifier = Modifier.fillMaxWidth(),
                )
              }
              if (plainSongwriters.isNotEmpty()) {
                item(key = "plain_songwriters_footer", contentType = "lyric_songwriters") {
                  Text(
                    text = "Written by ${plainSongwriters.joinToString(", ")}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                    textAlign = TextAlign.Center,
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .padding(top = 28.dp, bottom = 24.dp, start = 16.dp, end = 16.dp),
                  )
                }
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

      if (hasLyrics && lyricsViewportPx > 0 && !lyricsGlassEnabled) {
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
      CompositionLocalProvider(LocalKyantPlayerBackdrop provides floatingGlassBackdrop) {
      Column(
        modifier =
          Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(top = 8.dp),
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
          val glassEnabled = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
          val isEmbeddedSelected =
            state.selectedSource == LyricsSourceType.EMBEDDED || state.selectedSource == LyricsSourceType.LOCAL
          val isOnlineSelected = state.selectedSource == LyricsSourceType.ONLINE
          val embeddedLabel =
            when {
              state.hasSavedEdits -> stringResource(R.string.lyrics_source_edited)
              state.embeddedLyrics?.sourceType == LyricsSourceType.LOCAL ->
                stringResource(R.string.lyrics_source_local)
              else -> stringResource(R.string.lyrics_source_embedded)
            }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (glassEnabled && !isAudiobook) {
              // Single grouped glass capsule for Embedded | Online with the nav bar's 1:1 iOS jelly spring.
              val reducedMotion = AppMotion.playerReducedMotion()
              val segmentHaptics = rememberAppHaptics()
              val selectedSegment = if (isOnlineSelected) 1 else 0
              val currentSelectedSegment by rememberUpdatedState(selectedSegment)
              val motion = remember { NavigationJellyMotion(initialIndex = selectedSegment, tabCount = 2) }
              val accentColor = MaterialTheme.colorScheme.primary
              val selectedPillColor = liquidGlassTint(selected = true)
              val activeTextColor = MaterialTheme.colorScheme.onSurface
              val inactiveTextColor = MaterialTheme.colorScheme.onSurfaceVariant
              val onlineLabel = stringResource(R.string.lyrics_source_online)
              val segmentNames = remember(embeddedLabel, onlineLabel) { listOf(embeddedLabel, onlineLabel) }
              val segmentLabelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
              val textMeasurer = rememberTextMeasurer()
              val switcherWidth =
                remember(embeddedLabel, onlineLabel, segmentLabelStyle, density) {
                  val embeddedWidthPx = textMeasurer.measure(embeddedLabel, segmentLabelStyle, maxLines = 1, softWrap = false).size.width
                  val onlineWidthPx = textMeasurer.measure(onlineLabel, segmentLabelStyle, maxLines = 1, softWrap = false).size.width
                  val maxLabelDp = with(density) { maxOf(embeddedWidthPx, onlineWidthPx).toDp() }
                  val tabWidthDp = maxLabelDp + 28.dp
                  maxOf(208.dp, tabWidthDp * 2 + 8.dp)
                }
              val pixelsPerDp = density.density
              val selectSegment: (Int) -> Unit = { index ->
                if (index != currentSelectedSegment) {
                  val source = if (index == 1) LyricsSourceType.ONLINE else LyricsSourceType.EMBEDDED
                  segmentHaptics.selection(true)
                  if (reducedMotion) motion.snapTo(index) else motion.select(index)
                  viewModel.switchLyricsSource(source)
                } else {
                  if (reducedMotion) motion.snapTo(index) else motion.select(index)
                }
              }
              val navigationMotionLayer: GraphicsLayerScope.() -> Unit = {
                val frame = motion.frame
                val scale = frame.trackScale
                val stretch = frame.trackScaleX
                val origin = frame.originX * pixelsPerDp
                transformOrigin = TransformOrigin.Center
                scaleX = scale * stretch
                scaleY = scale
                translationX = scale * (stretch * frame.panelOffset * pixelsPerDp + (1f - stretch) * (origin - size.width / 2f))
                translationY = scale * frame.trackOffsetY * pixelsPerDp
              }

              LaunchedEffect(selectedSegment, motion, reducedMotion) {
                if (reducedMotion) motion.snapTo(selectedSegment) else motion.select(selectedSegment)
              }
              LaunchedEffect(motion.running, reducedMotion) {
                if (!motion.running || reducedMotion) return@LaunchedEffect
                var previousFrame = withFrameNanos { it }
                while (motion.running) {
                  withFrameNanos { now ->
                    motion.advance((now - previousFrame) / 1_000_000_000.0)
                    previousFrame = now
                  }
                }
              }

              val segmentLabels: @Composable (Boolean) -> Unit = { active ->
                Row(
                  modifier = Modifier.fillMaxSize().padding(4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  segmentNames.forEach { label ->
                    Box(
                      modifier =
                        Modifier
                          .weight(1f)
                          .fillMaxHeight()
                          .padding(horizontal = 8.dp)
                          .graphicsLayer {
                            val contentScale = if (active) motion.frame.contentScale else 1f
                            scaleX = contentScale
                            scaleY = contentScale
                          },
                      contentAlignment = Alignment.Center,
                    ) {
                      Text(
                        text = label,
                        style = segmentLabelStyle,
                        color = if (active) activeTextColor else inactiveTextColor,
                        textAlign = TextAlign.Center,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                      )
                    }
                  }
                }
              }

              Box(
                modifier =
                  Modifier
                    .padding(horizontal = 24.dp)
                    .width(switcherWidth)
                    .height(38.dp)
                    .onSizeChanged { motion.resize(it.width / pixelsPerDp, it.height / pixelsPerDp) }
                    .then(
                      if (reducedMotion) {
                        Modifier
                      } else {
                        Modifier.pointerInput(motion, pixelsPerDp) {
                          awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            motion.begin(down.position.x / pixelsPerDp, down.position.y / pixelsPerDp)
                            var claimed = false
                            var finished = false
                            try {
                              while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (!motion.dragging) {
                                  finished = true
                                  break
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (event.changes.count { it.pressed } > 1) break
                                val delta = change.position - down.position
                                if (maxOf(abs(delta.x), abs(delta.y)) > viewConfiguration.touchSlop) {
                                  claimed = true
                                }
                                if (claimed) change.consume()
                                awaitPointerEvent(PointerEventPass.Main)
                                if (!motion.dragging) {
                                  finished = true
                                  break
                                }
                                if (change.isConsumed && !claimed) break
                                motion.drag(delta.x / pixelsPerDp, delta.y / pixelsPerDp)
                                if (!change.pressed) {
                                  val target = motion.finish()
                                  finished = true
                                  selectSegment(target)
                                  change.consume()
                                  break
                                }
                              }
                            } finally {
                              if (!finished) {
                                if (reducedMotion) motion.snapTo(currentSelectedSegment) else motion.select(currentSelectedSegment)
                              }
                            }
                          }
                        }
                      },
                    ).lyricsLiquidGlassSurface(
                      shape = CircleShape,
                      tintColor = liquidGlassTint(),
                      shadowElevation = 8.dp,
                      layerBlock = if (reducedMotion) null else navigationMotionLayer,
                    ).drawWithContent {
                      drawContent()
                      drawNavigationJellyGlow(motion.frame, accentColor)
                    },
              ) {
                Box(Modifier.matchParentSize().graphicsLayer(navigationMotionLayer)) {
                  Box(
                    Modifier.matchParentSize().drawWithContent {
                      clipPath(navigationJellyPath(motion.frame, 2), ClipOp.Difference) {
                        this@drawWithContent.drawContent()
                      }
                    },
                  ) { segmentLabels(false) }
                  Box(
                    Modifier.matchParentSize().drawWithContent {
                      val pillPath = navigationJellyPath(motion.frame, 2)
                      drawPath(pillPath, selectedPillColor)
                      clipPath(pillPath) {
                        drawNavigationJellyGlow(motion.frame, accentColor)
                        this@drawWithContent.drawContent()
                      }
                    },
                  ) { segmentLabels(true) }
                  Row(Modifier.matchParentSize().padding(horizontal = 4.dp).selectableGroup()) {
                    segmentNames.forEachIndexed { index, label ->
                      Box(
                        Modifier
                          .weight(1f)
                          .fillMaxHeight()
                          .clip(CircleShape)
                          .selectable(
                            selected = selectedSegment == index,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                          ) { selectSegment(index) }
                          .semantics { contentDescription = label },
                      )
                    }
                  }
                }
              }
            } else if (glassEnabled) {
              Box(
                modifier =
                  Modifier
                    .height(32.dp)
                    .lyricsLiquidGlassSurface(
                      shape = CircleShape,
                      tintColor = liquidGlassTint(selected = isEmbeddedSelected),
                    ).clip(CircleShape)
                    .clickable(onClick = { viewModel.switchLyricsSource(LyricsSourceType.EMBEDDED) }),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = embeddedLabel,
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color =
                    if (isEmbeddedSelected) {
                      MaterialTheme.colorScheme.onSurface
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                  modifier = Modifier.padding(horizontal = 16.dp),
                )
              }
            } else {
              FilterChip(
                selected = isEmbeddedSelected,
                onClick = { viewModel.switchLyricsSource(LyricsSourceType.EMBEDDED) },
                label = {
                  Text(embeddedLabel, fontWeight = FontWeight.Bold)
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                  ),
              )
              if (!isAudiobook) {
                FilterChip(
                  selected = isOnlineSelected,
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
            }

            if (state.isLoading) {
              Spacer(modifier = Modifier.width(6.dp))
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = if (glassEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }
      }

      // Error line and the edit / translate / sync footer sit on top of the lyrics.
      CompositionLocalProvider(LocalKyantPlayerBackdrop provides floatingGlassBackdrop) {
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
                  val glassEnabled = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
                  val translateShape =
                    rememberConnectedShape(
                      leftActionCount - 1,
                      leftActionCount,
                      ConnectedLayout.Vertical,
                      tokens = AppConnectedControlShapeTokens,
                      pressed = translatePressed,
                      selected = state.isTranslationActive,
                    )
                  if (glassEnabled) {
                    val latestTranslateShape by rememberUpdatedState(translateShape)
                    val translateShapeProvider = remember { { latestTranslateShape } }
                    Box(
                      modifier =
                        Modifier
                          .size(40.dp)
                          .appPressFeedback(
                            translateInteraction,
                            enabled = !state.isLoading,
                            pressedScale = 0.95f,
                          ).lyricsLiquidGlassSurface(
                            shape = translateShape,
                            tintColor =
                              liquidGlassTint(
                                selected = state.isTranslationActive,
                                pressed = translatePressed,
                                enabled = !state.isLoading,
                              ),
                            glowStrength = if (!state.isLoading) 1f else 0.45f,
                            shapeProvider = translateShapeProvider,
                          ).clip(translateShape)
                          .clickable(
                            interactionSource = translateInteraction,
                            indication = androidx.compose.material3.ripple(bounded = true),
                            enabled = !state.isLoading,
                            onClick = { openTranslateSheet() },
                          ),
                      contentAlignment = Alignment.Center,
                    ) {
                      if (state.isTranslating) {
                        CircularProgressIndicator(
                          modifier = Modifier.size(20.dp),
                          strokeWidth = 2.5.dp,
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                      } else {
                        Icon(
                          imageVector = Icons.RoundedFilled.Translate,
                          contentDescription = stringResource(R.string.lyrics_translate_title),
                          tint =
                            if (state.isTranslationActive) {
                              MaterialTheme.colorScheme.onSurface
                            } else {
                              MaterialTheme.colorScheme.onSurfaceVariant
                            },
                          modifier = Modifier.size(22.dp),
                        )
                      }
                    }
                  } else {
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
                        Modifier
                          .size(40.dp)
                          .appPressFeedback(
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
                  val glassEnabled = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
                  val fullscreenShape =
                    rememberConnectedShape(
                      0,
                      2,
                      ConnectedLayout.Vertical,
                      tokens = AppConnectedControlShapeTokens,
                      pressed = fullscreenPressed,
                      selected = isLyricsFullscreen,
                    )
                  if (glassEnabled) {
                    val latestFullscreenShape by rememberUpdatedState(fullscreenShape)
                    val fullscreenShapeProvider = remember { { latestFullscreenShape } }
                    Box(
                      modifier =
                        Modifier
                          .size(40.dp)
                          .appPressFeedback(
                            fullscreenInteraction,
                            pressedScale = 0.95f,
                          ).lyricsLiquidGlassSurface(
                            shape = fullscreenShape,
                            tintColor =
                              liquidGlassTint(
                                selected = isLyricsFullscreen,
                                pressed = fullscreenPressed,
                              ),
                            shapeProvider = fullscreenShapeProvider,
                          ).clip(fullscreenShape)
                          .clickable(
                            interactionSource = fullscreenInteraction,
                            indication = androidx.compose.material3.ripple(bounded = true),
                            onClick = onToggleLyricsFullscreen,
                          ),
                      contentAlignment = Alignment.Center,
                    ) {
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
                            MaterialTheme.colorScheme.onSurface
                          } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                          },
                        modifier = Modifier.size(22.dp),
                      )
                    }
                  } else {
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
                        Modifier
                          .size(40.dp)
                          .appPressFeedback(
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
                  val glassEnabled = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
                  val syncShape =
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
                    }
                  if (glassEnabled) {
                    val latestSyncShape by rememberUpdatedState(syncShape)
                    val syncShapeProvider = remember { { latestSyncShape } }
                    Box(
                      modifier =
                        Modifier
                          .size(40.dp)
                          .appPressFeedback(
                            syncInteraction,
                            pressedScale = 0.95f,
                          ).lyricsLiquidGlassSurface(
                            shape = syncShape,
                            tintColor =
                              liquidGlassTint(
                                selected = state.syncOffsetMs != 0,
                                pressed = syncPressed,
                              ),
                            shapeProvider = syncShapeProvider,
                          ).clip(syncShape)
                          .clickable(
                            interactionSource = syncInteraction,
                            indication = androidx.compose.material3.ripple(bounded = true),
                            onClick = { isSyncExpanded = true },
                          ),
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(
                        imageVector = Icons.RoundedFilled.Timer,
                        contentDescription = stringResource(R.string.lyrics_sync_timing),
                        tint =
                          if (state.syncOffsetMs != 0) {
                            MaterialTheme.colorScheme.onSurface
                          } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                          },
                        modifier = Modifier.size(22.dp),
                      )
                    }
                  } else {
                    Surface(
                      onClick = { isSyncExpanded = true },
                      shape = syncShape,
                      interactionSource = syncInteraction,
                      color =
                        if (state.syncOffsetMs != 0) {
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
                            if (state.syncOffsetMs != 0) {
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
      }

      // Compact way back to the sung line, sitting on the same row as the
      // translate / timer controls, and hidden while the timer controls are open.
      androidx.compose.animation.AnimatedVisibility(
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
        CompositionLocalProvider(LocalKyantPlayerBackdrop provides floatingGlassBackdrop) {
          JumpToActiveLineButton(
            listState = listState,
            activeLineIndex = activeLineIndex,
            onClick = jumpToActiveLine,
          )
        }
      }
      }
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
  val glassEnabled = liquidGlassActive() && LocalKyantPlayerBackdrop.current != null
  val pillContent: @Composable () -> Unit = {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(3.dp),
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
  if (glassEnabled) {
    // Plain Box avoids Material3 Surface(onClick)'s automatic 48dp minimum touch wrapper,
    // which previously drew a giant outer glass pill around the 28dp inner chip.
    Box(
      modifier =
        Modifier
          .height(28.dp)
          .lyricsLiquidGlassSurface(
            shape = CircleShape,
            tintColor = liquidGlassTint(),
            shadowElevation = 6.dp,
          ).clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
            onClick = onClick,
          ),
      contentAlignment = Alignment.Center,
    ) {
      pillContent()
    }
  } else {
    Surface(
      onClick = onClick,
      shape = RoundedCornerShape(50),
      color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
      shadowElevation = 2.dp,
      modifier = Modifier.height(28.dp),
    ) {
      pillContent()
    }
  }
}

/**
 * The instrumental stretch between vocals: three dots carrying a smooth wave
 * of light while the gap line is the one being sung (PixelPlayer-style
 * travelling pulse: each dot grows and brightens as the wave crosses it),
 * and dim and still when it is not.
 */
/**
 * Port of AMLL's `InterludeDots` (amll-dev/applemusic-like-lyrics):
 * `0.30em` diameter, `0.18em` gap, 500ms hold (0ms on intro), 180ms container fade,
 * 80ms-staggered `t²` 750ms dot fade-in, integer-cycle 4s harmonic double-wave breathing
 * (`1.0 → 1.25 → 1.0`), Dot 3 trailing into the 750ms exit swell, then 250ms snap-shrink
 * (`1.25 → 0.40`) + fade-out.
 */
@Composable
private fun InstrumentalDots(
  positionMs: State<Long>,
  active: Boolean,
  isPlaying: Boolean,
  fontSize: TextUnit,
  color: Color,
  textAlign: TextAlign,
  gapStartMs: Long = 0L,
  gapEndMs: Long? = null,
  isIntro: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val reducedMotion = AppMotion.playerReducedMotion()
  val dotDiameter = (fontSize.value * 0.30f).dp
  val spacing = (fontSize.value * 0.18f).dp
  val baseWidth = dotDiameter * 3 + spacing * 2
  val containerHeight = (fontSize.value * 0.50f).dp.coerceAtLeast(dotDiameter * 1.4f)
  Box(
    modifier = modifier.height(containerHeight),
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
          width = baseWidth * AMLL_BREATHE_MAX_SCALE,
          height = containerHeight,
        ),
    ) {
      if (!active) return@Canvas
      val endMs = gapEndMs ?: return@Canvas
      val delayEndMs = if (isIntro) 0L else AMLL_ENTER_HOLD_MS
      val totalDurationMs = (endMs - gapStartMs).coerceAtLeast(0L)
      val bodyMs = totalDurationMs - delayEndMs - AMLL_EXIT_TOTAL_MS
      if (bodyMs < AMLL_DOT_ENTER_TOTAL_MS) return@Canvas

      val elapsedMs = (positionMs.value - gapStartMs).coerceAtLeast(0L)
      val bodyEndMs = delayEndMs + bodyMs
      val totalEndMs = bodyEndMs + AMLL_EXIT_TOTAL_MS
      if (elapsedMs >= totalEndMs || elapsedMs < delayEndMs) return@Canvas

      val internalMs = (elapsedMs - delayEndMs).toFloat()
      val enterAlpha = AmllEnterFadeEasing.transform((internalMs / AMLL_ENTER_FADE_MS).coerceIn(0f, 1f))
      val fallbackHold = bodyMs < AMLL_FALLBACK_HOLD_THRESHOLD_MS

      val segmentMs =
        if (fallbackHold) {
          0f
        } else {
          ((bodyMs + AMLL_DOT3_TRAILING_MS) / 3f).roundToInt().toFloat()
        }
      val dot3DurationMs = if (fallbackHold) 0f else (bodyMs - segmentMs * 2f)
      val dot3Target = if (fallbackHold || segmentMs <= 0f) 1f else (dot3DurationMs / segmentMs).coerceIn(0f, 1f)

      val containerOpacity: Float
      val containerScale: Float
      val f0: Float
      val f1: Float
      val f2: Float

      if (elapsedMs >= bodyEndMs) {
        // Exit phase [bodyEndMs, totalEndMs): 750ms opaque swell (1.0 -> 1.25), then 250ms shrink (1.25 -> 0.40) + fade.
        val exitElapsedMs = (elapsedMs - bodyEndMs).toFloat()
        val fadeT =
          ((exitElapsedMs - (AMLL_EXIT_TOTAL_MS - AMLL_EXIT_FADE_MS)) / AMLL_EXIT_FADE_MS)
            .coerceIn(0f, 1f)
        containerOpacity = enterAlpha * (1f - AmllExitFadeEasing.transform(fadeT))
        containerScale =
          if (exitElapsedMs < AMLL_EXIT_PHASE1_MS) {
            1f + AmllExitPhase1Easing.transform(exitElapsedMs / AMLL_EXIT_PHASE1_MS) * (AMLL_BREATHE_MAX_SCALE - 1f)
          } else {
            val phase2T = ((exitElapsedMs - AMLL_EXIT_PHASE1_MS) / AMLL_EXIT_PHASE2_MS).coerceIn(0f, 1f)
            AMLL_BREATHE_MAX_SCALE -
              AmllExitPhase2Easing.transform(phase2T) * (AMLL_BREATHE_MAX_SCALE - AMLL_BREATHE_MIN_SCALE)
          }
        val trailing = (exitElapsedMs / AMLL_DOT3_TRAILING_MS).coerceIn(0f, 1f)
        f0 = 1f
        f1 = 1f
        f2 = dot3Target + (1f - dot3Target) * trailing
      } else {
        // Performing body [delayEndMs, bodyEndMs).
        containerOpacity = enterAlpha
        if (fallbackHold || reducedMotion) {
          containerScale = 1f
          f0 = 1f
          f1 = 1f
          f2 = 1f
        } else {
          val cycles = maxOf(1.0, floor(bodyMs.toDouble() / AMLL_BREATHE_BASE_PERIOD_MS.toDouble()))
          val periodMs = bodyMs.toDouble() / cycles
          val cycleT = (internalMs.toDouble() % periodMs) / periodMs
          val p = amllBreathingProgress(cycleT).toFloat()
          containerScale =
            if (isPlaying) {
              if (p <= 0.5f) {
                1f + (p / 0.5f) * (AMLL_BREATHE_MAX_SCALE - 1f)
              } else {
                AMLL_BREATHE_MAX_SCALE - ((p - 0.5f) / 0.5f) * (AMLL_BREATHE_MAX_SCALE - 1f)
              }
            } else {
              1f
            }
          f0 = amllDotFraction(0f, segmentMs, internalMs, 1f)
          f1 = amllDotFraction(segmentMs, segmentMs, internalMs, 1f)
          f2 = amllDotFraction(segmentMs * 2f, dot3DurationMs, internalMs, dot3Target)
        }
      }

      val centerX = size.width / 2f
      val centerY = size.height / 2f
      val radiusPx = (dotDiameter.toPx() / 2f) * containerScale
      val stepPx = (dotDiameter.toPx() + spacing.toPx()) * containerScale
      for (dot in 0 until 3) {
        val frac =
          when (dot) {
            0 -> f0
            1 -> f1
            else -> f2
          }.coerceIn(0f, 1f)
        val dotAlpha =
          (AMLL_DOT_INACTIVE_OPACITY + (AMLL_DOT_ACTIVE_OPACITY - AMLL_DOT_INACTIVE_OPACITY) * frac) *
            amllDotEnterAlpha(dot, internalMs) *
            containerOpacity
        if (dotAlpha > 0.001f && radiusPx > 0.1f) {
          drawCircle(
            color = color.copy(alpha = dotAlpha.coerceIn(0f, 1f)),
            radius = radiusPx,
            center = Offset(centerX + (dot - 1) * stepPx, centerY),
          )
        }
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
    if (words.isNullOrEmpty()) {
      Text(
        text = translated,
        color = activeColor.copy(alpha = 0.7f),
        fontSize = size,
        fontWeight = FontWeight.Bold,
        fontFamily = fontFamilyForText(translated),
        textAlign = textAlign,
        style = MaterialTheme.typography.headlineSmall.copy(lineBreak = BalancedLineBreak),
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
      )
      return
    }
    SweepingLyricText(
      text = translated,
      words = words,
      endTimeMs = lyricWordEndTime(words, words.lastIndex, backing.endTime?.toLong()),
      positionMs = positionMs,
      activeColor = activeColor.copy(alpha = 0.78f),
      inactiveColor = activeColor.copy(alpha = 0.28f),
      fontSize = size,
      textAlign = textAlign,
      useProportionalSpans = true,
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
      style = MaterialTheme.typography.headlineSmall.copy(lineBreak = BalancedLineBreak),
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

private fun pairDualLineTokens(
  original: String,
  secondary: String,
): List<Pair<String, String>> {
  if (original.hasRtlDirection() || secondary.hasRtlDirection()) return emptyList()
  val origTokens = original.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
  val subTokens = secondary.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
  if (origTokens.isEmpty() || subTokens.isEmpty()) return emptyList()
  if (origTokens.size > subTokens.size * 2 || subTokens.size > origTokens.size * 2) {
    return emptyList()
  }
  return origTokens.mapIndexed { index, origWord ->
    val from = (index * subTokens.size) / origTokens.size
    val to = (((index + 1) * subTokens.size) / origTokens.size).coerceAtLeast(from)
    val mapped =
      if (to > from) {
        subTokens.subList(from, to).joinToString(" ")
      } else {
        ""
      }
    origWord to mapped
  }
}

private data class AlignedWordPair(
  val origWord: String,
  val subSegment: String,
  val origSpans: List<LyricWordSpan>,
  val subSpans: List<LyricWordSpan>,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlignedDualLine(
  pairs: List<Pair<String, String>>,
  fullText: String,
  words: List<app.gyrolet.mpvrx.domain.lyrics.SyncedWord>,
  endTimeMs: Long,
  positionMs: State<Long>,
  leadLit: Boolean,
  hasWordTiming: Boolean,
  useProportionalSpans: Boolean,
  activeColor: Color,
  inactiveColor: Color,
  subInactiveColor: Color,
  lineColor: Color,
  translationColor: Color,
  lyricFontSize: TextUnit,
  translationFontSize: TextUnit,
  lyricFontWeight: FontWeight,
  hasRomanization: Boolean,
  rowAlignment: Alignment.Horizontal,
  modifier: Modifier = Modifier,
) {
  val fullSpans =
    remember(fullText, words, endTimeMs, hasWordTiming, useProportionalSpans) {
      if (!hasWordTiming) {
        emptyList()
      } else if (useProportionalSpans) {
        mappedLyricWordSpans(fullText, words, endTimeMs)
      } else {
        lyricWordSpans(fullText, words, endTimeMs)
      }
    }
  val alignedPairs =
    remember(pairs, fullText, fullSpans) {
      var cursor = 0
      pairs.map { (origWord, subSegment) ->
        val startIdx = fullText.indexOf(origWord, cursor)
        val endIdx = if (startIdx >= 0) startIdx + origWord.length else -1
        if (endIdx >= 0) cursor = endIdx
        // Slice & shift exact TTML syllable spans into this word's 0-based coordinates.
        val localSpans =
          if (startIdx >= 0) {
            fullSpans
              .filter { it.to > startIdx && it.from < endIdx }
              .map { span ->
                LyricWordSpan(
                  from = (span.from - startIdx).coerceAtLeast(0),
                  to = (span.to - startIdx).coerceAtMost(origWord.length),
                  start = span.start,
                  end = span.end,
                )
              }.filter { it.to > it.from }
          } else {
            emptyList()
          }
        // Pass the exact same [start, end] timing window down to the sub-word directly below.
        val subSpans =
          if (subSegment.isNotEmpty() && localSpans.isNotEmpty()) {
            listOf(
              LyricWordSpan(
                from = 0,
                to = subSegment.length,
                start = localSpans.first().start,
                end = localSpans.last().end,
              ),
            )
          } else {
            emptyList()
          }
        AlignedWordPair(origWord, subSegment, localSpans, subSpans)
      }
    }
  val horizontalArrangement =
    when (rowAlignment) {
      Alignment.End -> Arrangement.spacedBy(10.dp, Alignment.End)
      Alignment.Start -> Arrangement.spacedBy(10.dp, Alignment.Start)
      else -> Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
    }
  FlowRow(
    modifier = modifier,
    horizontalArrangement = horizontalArrangement,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    alignedPairs.forEach { pair ->
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (leadLit && hasWordTiming && pair.origSpans.isNotEmpty()) {
          SweepingLyricText(
            text = pair.origWord,
            words = words,
            endTimeMs = endTimeMs,
            positionMs = positionMs,
            activeColor = activeColor,
            inactiveColor = inactiveColor,
            fontSize = lyricFontSize,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = lyricFontWeight),
            explicitSpans = pair.origSpans,
            softWrap = false,
            maxLines = 1,
          )
        } else {
          Text(
            text = pair.origWord,
            color = lineColor,
            fontSize = lyricFontSize,
            fontWeight = lyricFontWeight,
            fontFamily = fontFamilyForText(pair.origWord),
            textAlign = TextAlign.Center,
            softWrap = false,
            maxLines = 1,
            style =
              MaterialTheme.typography.headlineSmall.copy(
                lineHeight = lyricFontSize * 1.32f,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
              ),
          )
        }
        if (pair.subSegment.isNotEmpty()) {
          if (leadLit && hasWordTiming && pair.subSpans.isNotEmpty()) {
            SweepingLyricText(
              text = pair.subSegment,
              words = words,
              endTimeMs = endTimeMs,
              positionMs = positionMs,
              activeColor = activeColor.copy(alpha = 0.85f),
              inactiveColor = subInactiveColor,
              fontSize = translationFontSize,
              textAlign = TextAlign.Center,
              style =
                MaterialTheme.typography.bodyMedium.copy(
                  fontWeight = if (hasRomanization) FontWeight.Normal else FontWeight.Bold,
                ),
              explicitSpans = pair.subSpans,
              lineHeightMultiplier = 1.2f,
              softWrap = false,
              maxLines = 1,
            )
          } else {
            Text(
              text = pair.subSegment,
              color = translationColor,
              fontSize = translationFontSize,
              fontWeight = if (hasRomanization) FontWeight.Normal else FontWeight.Bold,
              fontFamily = fontFamilyForText(pair.subSegment),
              textAlign = TextAlign.Center,
              softWrap = false,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}

private fun readAudioWriterCredits(): List<String> {
  val priorityKeys = listOf("lyricist", "songwriter", "writer", "composer")
  val count = runCatching { PlaybackSession.getPropertyInt("metadata/list/count") ?: 0 }.getOrDefault(0)
  if (count > 0) {
    val entries = HashMap<String, String>(count)
    for (i in 0 until count) {
      val key =
        runCatching { PlaybackSession.getPropertyString("metadata/list/$i/key") }
          .getOrNull()
          ?.lowercase()
          ?: continue
      val value =
        runCatching { PlaybackSession.getPropertyString("metadata/list/$i/value") }
          .getOrNull()
          ?.trim()
          .orEmpty()
      if (value.isNotEmpty() && !entries.containsKey(key)) {
        entries[key] = value
      }
    }
    for (target in priorityKeys) {
      entries[target]?.takeIf { it.isNotBlank() }?.let { return listOf(it) }
    }
  }
  for (target in priorityKeys) {
    val value =
      runCatching { PlaybackSession.getPropertyString("metadata/by-key/$target") }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    if (value != null) return listOf(value)
  }
  return emptyList()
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

@Composable
private fun Modifier.lyricsLiquidGlassSurface(
  shape: androidx.compose.ui.graphics.Shape,
  tintColor: Color,
  shadowElevation: Dp = 6.dp,
  glowStrength: Float = 1f,
  shapeProvider: (() -> androidx.compose.ui.graphics.Shape)? = null,
  layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier =
  controlLiquidGlassSurface(
    shape = shape,
    tintColor = tintColor,
    shadowElevation = shadowElevation,
    glowStrength = glowStrength,
    shapeProvider = shapeProvider,
    layerBlock = layerBlock,
  )
