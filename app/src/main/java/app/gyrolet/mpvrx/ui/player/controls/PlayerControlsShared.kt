/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.MpvConfigControlledFeatures
import app.gyrolet.mpvrx.preferences.PlayerButton
import app.gyrolet.mpvrx.preferences.PlayerClockFormat
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.getPlayerButtonLabel
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton
import app.gyrolet.mpvrx.ui.cast.CastPlayerButton
import app.gyrolet.mpvrx.ui.components.AppToast
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.liquidglass.AdaptiveControlsButton
import app.gyrolet.mpvrx.ui.liquidglass.AdaptiveControlsContainer
import app.gyrolet.mpvrx.ui.liquidglass.LiquidIconButton
import app.gyrolet.mpvrx.ui.liquidglass.LiquidPillButton
import app.gyrolet.mpvrx.ui.liquidglass.liquidGlassActive
import app.gyrolet.mpvrx.ui.liquidglass.rememberPlayerControlShape
import app.gyrolet.mpvrx.ui.player.Panels
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.PlayerActivity
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.Sheets
import app.gyrolet.mpvrx.ui.player.TrackNode
import app.gyrolet.mpvrx.ui.player.VideoAspect
import app.gyrolet.mpvrx.ui.player.clip.ClipOverlayView
import app.gyrolet.mpvrx.ui.player.controls.components.AbLoopIcon
import app.gyrolet.mpvrx.ui.player.controls.components.ControlsButton
import app.gyrolet.mpvrx.ui.player.controls.components.CurrentChapter
import app.gyrolet.mpvrx.ui.player.controls.components.formatSpeed
import app.gyrolet.mpvrx.ui.player.controls.components.playerButtonBorderColor
import app.gyrolet.mpvrx.ui.player.controls.components.playerButtonContainerColor
import app.gyrolet.mpvrx.ui.player.controls.components.playerButtonContentColor
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.spacing
import app.gyrolet.mpvrx.ui.utils.isAnyMpvOptionOwnedByConfig
import app.gyrolet.mpvrx.ui.utils.isMpvOptionOwnedByConfig
import app.gyrolet.mpvrx.utils.logging.Log
import dev.vivvvek.seeker.Segment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import app.gyrolet.mpvrx.ui.icons.Icon as AppSymbolIcon
import app.gyrolet.mpvrx.ui.theme.controlColor as defaultControlColor

@Composable
internal fun playerTitleHeight(
  minHeight: Dp,
  lineHeight: TextUnit,
): Dp = with(LocalDensity.current) { maxOf(minHeight, lineHeight.toDp() + 8.dp) }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.playerTitleMarquee(): Modifier =
  if (AppMotion.playerReducedMotion()) this else basicMarquee(iterations = Int.MAX_VALUE)

@Composable
internal fun rememberOpenPopupPlayer(activity: PlayerActivity): (Boolean) -> Unit {
  var pendingGoHome by rememberSaveable { mutableStateOf<Boolean?>(null) }
  var showPermissionDialog by rememberSaveable { mutableStateOf(false) }

  val overlayPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      activity.setPopupPermissionRequestPending(false)
      val goHome = pendingGoHome
      pendingGoHome = null
      if (goHome != null && Settings.canDrawOverlays(activity)) {
        activity.lifecycleScope.launch { activity.lifecycle.withResumed { activity.openPopupPlayer(goHome) } }
      }
    }

  fun reportSettingsFailure(error: RuntimeException) {
    pendingGoHome = null
    activity.setPopupPermissionRequestPending(false)
    Log.w("PopupPlayer", "Could not open overlay permission settings", error)
    AppToast.error(activity, activity.getString(R.string.popup_play_failed))
  }

  if (showPermissionDialog) {
    val dismiss = {
      showPermissionDialog = false
      pendingGoHome = null
    }
    AppAlertDialog(
      onDismissRequest = dismiss,
      title = { Text(stringResource(R.string.popup_play_permission_title)) },
      text = { Text(stringResource(R.string.popup_play_permission_text)) },
      dismissButton = {
        AppDialogTextButton(onClick = dismiss) {
          Text(stringResource(R.string.generic_cancel))
        }
      },
      confirmButton = {
        AppDialogTextButton(
          onClick = {
            showPermissionDialog = false
            activity.setPopupPermissionRequestPending(true)
            try {
              overlayPermissionLauncher.launch(
                Intent(
                  Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                  Uri.fromParts("package", activity.packageName, null),
                ),
              )
            } catch (error: ActivityNotFoundException) {
              reportSettingsFailure(error)
            } catch (error: SecurityException) {
              reportSettingsFailure(error)
            }
          },
        ) { Text(stringResource(R.string.ui_settings)) }
      },
    )
  }

  return { goHome ->
    if (Settings.canDrawOverlays(activity)) {
      activity.openPopupPlayer(goHome)
    } else {
      pendingGoHome = goHome
      showPermissionDialog = true
    }
  }
}

/** Give frequently used controls a readable, bounded live value without changing the drawer grid. */
@Composable
private fun CurrentValueControlButton(
  icon: AppIcon,
  title: String,
  value: String?,
  onClick: () -> Unit,
  onLongClick: () -> Unit = {},
  color: Color,
  active: Boolean,
  buttonSize: Dp,
  borderless: Boolean,
  enabled: Boolean = true,
) {
  if (value.isNullOrBlank()) {
    ControlsButton(
      icon = icon,
      title = title,
      onClick = onClick,
      onLongClick = onLongClick,
      active = active,
      color = color,
      enabled = enabled,
      modifier = Modifier.size(buttonSize),
    )
    return
  }
  AdaptiveControlsContainer(
    onClick = onClick,
    onLongClick = onLongClick,
    modifier = Modifier.height(buttonSize).widthIn(min = buttonSize, max = 120.dp),
    color = color,
    borderless = borderless,
    buttonSize = buttonSize,
    spacing = 6.dp,
    horizontalPadding = 10.dp,
    active = active,
    enabled = enabled,
  ) {
    AppSymbolIcon(icon, contentDescription = title, tint = LocalContentColor.current, modifier = Modifier.size(20.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = LocalContentColor.current,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** Never put arbitrary track titles or filenames in the small playback controls. */
private fun TrackNode.controlLabel(): String {
  val locale = effectiveLang?.trim()?.replace('_', '-')?.let(Locale::forLanguageTag)
  val language = locale?.language?.takeIf { it.isNotBlank() && it != "und" }
  if (locale != null && language != null) {
    val display = locale.getDisplayLanguage(Locale.getDefault())
    return display.takeIf { it.isNotBlank() && it.length <= 10 } ?: language.uppercase(Locale.ROOT)
  }
  return codec?.takeIf { it.length in 1..8 }?.uppercase(Locale.ROOT) ?: "#$id"
}

@Composable
fun RenderPlayerButton(
  button: PlayerButton,
  chapters: List<Segment>,
  currentChapter: Int?,
  isPortrait: Boolean,
  isSpeedNonOne: Boolean,
  currentZoom: Float,
  aspect: VideoAspect,
  mediaTitle: String?,
  borderless: Boolean = false,
  decoder: app.gyrolet.mpvrx.ui.player.Decoder,
  playbackSpeed: Float,
  onBackPress: () -> Unit,
  onOpenSheet: (Sheets) -> Unit,
  onOpenPanel: (Panels) -> Unit,
  onOpenPopupPlayer: (Boolean) -> Unit,
  viewModel: PlayerViewModel,
  activity: PlayerActivity,
  buttonSize: Dp = 44.dp,
  compact: Boolean = false,
) {
  PlayerButtonContentTheme {
    val controlColor =
      if (compact) androidx.compose.material3.LocalContentColor.current else defaultControlColor
    val buttonContentColor = playerButtonContentColor()
    val clickEvent = LocalPlayerButtonsClickEvent.current
    val bookmarkHaptics =
      app.gyrolet.mpvrx.ui.utils
        .rememberAppHaptics()
    val addPlaybackBookmark = {
      if (viewModel.preparePlaybackBookmark()) {
        bookmarkHaptics.confirm()
        onOpenSheet(Sheets.BookmarkEditor)
      }
    }
    val advancedPreferences = koinInject<AdvancedPreferences>()
    val playerPreferences = koinInject<PlayerPreferences>()
    val enableLiquidGlass = liquidGlassActive()
    // Narrow landscape windows need the icon-only density; portrait actions can scroll.
    val showControlValues = !compact && (isPortrait || LocalConfiguration.current.screenWidthDp >= 720)
    when (button) {
      PlayerButton.BACK_ARROW -> {
        ControlsButton(
          icon = Icons.RoundedFilled.ArrowBack,
          onClick = onBackPress,
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.VIDEO_TITLE -> {
        val playlistModeEnabled = viewModel.hasPlaylistSupport()
        val titleHeight = playerTitleHeight(buttonSize, MaterialTheme.typography.bodyMedium.lineHeight)

        if (enableLiquidGlass) {
          LiquidPillButton(
            onClick = {
              if (playlistModeEnabled) {
                clickEvent()
                onOpenSheet(Sheets.Playlist)
              }
            },
            isInteractive = playlistModeEnabled,
            height = titleHeight,
            horizontalPadding = 12.dp,
          ) {
            Text(
              mediaTitle ?: "",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f, fill = false).playerTitleMarquee(),
            )
            viewModel.getPlaylistInfo()?.let { playlistInfo ->
              Text(
                " • $playlistInfo",
                maxLines = 1,
                overflow = TextOverflow.Visible,
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        } else {
          val titleInteractionSource = remember { MutableInteractionSource() }

          Surface(
            shape = CircleShape,
            color =
              if (borderless) {
                Color.Transparent
              } else {
                playerButtonContainerColor()
              },
            contentColor = if (borderless) controlColor else buttonContentColor,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border =
              if (borderless) {
                null
              } else {
                BorderStroke(
                  1.dp,
                  playerButtonBorderColor(),
                )
              },
            modifier =
              Modifier
                .heightIn(min = titleHeight)
                .clip(CircleShape)
                .clickable(
                  interactionSource = titleInteractionSource,
                  indication =
                    ripple(
                      bounded = true,
                    ),
                  enabled = playlistModeEnabled,
                  onClick = {
                    clickEvent()
                    onOpenSheet(Sheets.Playlist)
                  },
                ),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier =
                Modifier
                  .heightIn(min = titleHeight)
                  .padding(
                    horizontal = MaterialTheme.spacing.extraSmall,
                    vertical = 4.dp,
                  ),
            ) {
              Text(
                mediaTitle ?: "",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f, fill = false).playerTitleMarquee(),
              )
              viewModel.getPlaylistInfo()?.let { playlistInfo ->
                Text(
                  " • $playlistInfo",
                  maxLines = 1,
                  overflow = TextOverflow.Visible,
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }
        }
      }

      PlayerButton.PLAYLIST -> {
        val sleepTimerActive by PlaybackSession.sleepTimerRemaining.collectAsState()
        ControlsButton(
          icon = Icons.RoundedFilled.PlaylistPlay,
          onClick = { onOpenSheet(Sheets.Playlist) },
          enabled = viewModel.hasPlaylistSupport(),
          title = stringResource(R.string.ui_playlist),
          color =
            when {
              sleepTimerActive > 0 -> MaterialTheme.colorScheme.primary
              borderless -> controlColor
              else -> buttonContentColor
            },
          active = sleepTimerActive > 0,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.BOOKMARKS_CHAPTERS -> {
        ControlsButton(
          Icons.RoundedFilled.Bookmarks,
          onClick = { onOpenSheet(Sheets.Chapters) },
          onLongClick = addPlaybackBookmark,
          onLongClickLabel = stringResource(R.string.audiobook_add_bookmark),
          title = stringResource(R.string.btn_label_bookmarks),
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.PLAYBACK_SPEED -> {
        val configOwned = isMpvOptionOwnedByConfig("speed")
        AdaptiveControlsButton(
          icon = Icons.RoundedFilled.Speed,
          text = if (showControlValues || isSpeedNonOne) "${playbackSpeed.formatSpeed()}×" else null,
          title = stringResource(R.string.ui_playback_speed),
          onClick = { onOpenSheet(Sheets.PlaybackSpeed) },
          onLongClick = { viewModel.resetPlaybackSpeed() },
          onLongClickLabel = stringResource(R.string.player_speed_reset),
          color =
            when {
              isSpeedNonOne -> MaterialTheme.colorScheme.primary
              borderless -> controlColor
              else -> buttonContentColor
            },
          active = isSpeedNonOne,
          enabled = !configOwned,
          borderless = borderless,
          buttonSize = buttonSize,
          modifier =
            Modifier.height(buttonSize).animateContentSize(
              if (AppMotion.playerReducedMotion()) snap() else AppMotion.Spatial.StandardSize,
            ),
        )
      }

      PlayerButton.DECODER -> {
        val configOwned = isAnyMpvOptionOwnedByConfig(MpvConfigControlledFeatures.HARDWARE_DECODER)
        if (compact) {
          if (enableLiquidGlass) {
            LiquidIconButton(
              icon = Icons.RoundedFilled.DeveloperBoard,
              onClick = { onOpenSheet(Sheets.Decoders) },
              tint =
                if (configOwned) {
                  buttonContentColor.copy(alpha = 0.38f)
                } else if (borderless) {
                  controlColor
                } else {
                  buttonContentColor
                },
              size = buttonSize,
            )
          } else {
            ControlsButton(
              icon = Icons.RoundedFilled.DeveloperBoard,
              onClick = { onOpenSheet(Sheets.Decoders) },
              enabled = !configOwned,
              modifier = Modifier.size(buttonSize),
            )
          }
        } else {
          if (enableLiquidGlass) {
            LiquidPillButton(
              onClick = {
                if (!configOwned) {
                  clickEvent()
                  onOpenSheet(Sheets.Decoders)
                }
              },
              isInteractive = !configOwned,
              height = buttonSize,
              horizontalPadding = MaterialTheme.spacing.medium,
            ) {
              Text(
                text = decoder.title,
                color = if (configOwned) buttonContentColor.copy(alpha = 0.38f) else buttonContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          } else {
            Surface(
              shape = CircleShape,
              color =
                if (borderless) {
                  Color.Transparent
                } else {
                  playerButtonContainerColor()
                },
              contentColor =
                if (configOwned) {
                  buttonContentColor.copy(alpha = 0.38f)
                } else if (borderless) {
                  controlColor
                } else {
                  buttonContentColor
                },
              tonalElevation = 0.dp,
              shadowElevation = 0.dp,
              border =
                if (borderless) {
                  null
                } else {
                  BorderStroke(
                    1.dp,
                    playerButtonBorderColor(),
                  )
                },
              modifier =
                Modifier
                  .height(buttonSize)
                  .clip(CircleShape)
                  .clickable(
                    enabled = !configOwned,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    onClick = {
                      clickEvent()
                      onOpenSheet(Sheets.Decoders)
                    },
                  ),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                  Modifier
                    .padding(
                      horizontal = MaterialTheme.spacing.medium,
                      vertical = MaterialTheme.spacing.small,
                    ),
              ) {
                Text(
                  text = decoder.title,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
            }
          }
        }
      }

      PlayerButton.HDR_MODE -> {
        val isHdrEnabled by viewModel.isHdrScreenOutputEnabled.collectAsState()
        val configOwned = isAnyMpvOptionOwnedByConfig(MpvConfigControlledFeatures.HDR_OUTPUT)
        ControlsButton(
          icon = if (isHdrEnabled) Icons.RoundedFilled.HdrOn else Icons.RoundedFilled.HdrOff,
          onClick = viewModel::toggleHdrScreenOutput,
          onLongClick = { onOpenPanel(Panels.HdrScreenOutput) },
          active = isHdrEnabled,
          color =
            if (borderless) {
              if (isHdrEnabled) MaterialTheme.colorScheme.primary else controlColor
            } else {
              if (isHdrEnabled) MaterialTheme.colorScheme.primary else buttonContentColor
            },
          enabled = !configOwned,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.SCREEN_ROTATION -> {
        ControlsButton(
          icon = Icons.RoundedFilled.ScreenRotation,
          onClick = viewModel::cycleScreenRotations,
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.FRAME_NAVIGATION -> {
        val isExpanded by viewModel.isFrameNavigationExpanded.collectAsState()
        val isSnapshotLoading by viewModel.isSnapshotLoading.collectAsState()
        val context = LocalContext.current
        val frameShape = rememberPlayerControlShape(isExpanded)

        AnimatedContent(
          targetState = isExpanded && !compact,
          transitionSpec = {
            (fadeIn(animationSpec = tween(200)) + expandHorizontally(animationSpec = tween(250)))
              .togetherWith(fadeOut(animationSpec = tween(200)) + shrinkHorizontally(animationSpec = tween(250)))
              .using(SizeTransform(clip = false))
          },
          label = "FrameNavExpandCollapse",
        ) { expanded ->
          if (expanded) {
            if (enableLiquidGlass) {
              LiquidPillButton(
                onClick = {},
                isInteractive = false,
                height = buttonSize,
                horizontalPadding = 4.dp,
                active = isExpanded,
              ) {
                LiquidIconButton(
                  icon = Icons.RoundedFilled.FastRewind,
                  onClick = {
                    viewModel.frameStepBackward()
                    viewModel.resetFrameNavigationTimer()
                  },
                  tint = if (borderless) controlColor else buttonContentColor,
                  size = buttonSize - 4.dp,
                )
                if (isSnapshotLoading) {
                  Box(contentAlignment = Alignment.Center, modifier = Modifier.size(buttonSize - 4.dp)) {
                    CircularProgressIndicator(
                      modifier = Modifier.size(16.dp),
                      strokeWidth = 2.dp,
                      color = if (borderless) controlColor else MaterialTheme.colorScheme.primary,
                    )
                  }
                } else {
                  LiquidIconButton(
                    icon = Icons.RoundedFilled.Aperture,
                    onClick = {
                      viewModel.takeSnapshot(context)
                      viewModel.resetFrameNavigationTimer()
                    },
                    onLongClick = { onOpenSheet(Sheets.FrameNavigation) },
                    tint = if (borderless) controlColor else buttonContentColor,
                    size = buttonSize - 4.dp,
                  )
                }
                LiquidIconButton(
                  icon = Icons.RoundedFilled.FastForward,
                  onClick = {
                    viewModel.frameStepForward()
                    viewModel.resetFrameNavigationTimer()
                  },
                  tint = if (borderless) controlColor else buttonContentColor,
                  size = buttonSize - 4.dp,
                )
              }
            } else {
              Surface(
                shape = frameShape,
                color = playerButtonContainerColor(),
                border =
                  if (borderless) {
                    null
                  } else {
                    BorderStroke(
                      1.dp,
                      playerButtonBorderColor(),
                    )
                  },
                modifier = Modifier.height(buttonSize),
              ) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(2.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                  // Previous frame button
                  Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier =
                      Modifier
                        .size(buttonSize - 4.dp)
                        .clip(CircleShape)
                        .clickable(onClick = {
                          viewModel.frameStepBackward()
                          viewModel.resetFrameNavigationTimer()
                        }),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      AppSymbolIcon(
                        imageVector = Icons.RoundedFilled.FastRewind,
                        contentDescription =
                          androidx.compose.ui.res.stringResource(
                            app.gyrolet.mpvrx.R.string.ui_previous_frame,
                          ),
                        tint = if (borderless) controlColor else buttonContentColor,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  }

                  // Camera / Loading button
                  if (isSnapshotLoading) {
                    Surface(
                      shape = CircleShape,
                      color = playerButtonContainerColor(),
                      border = BorderStroke(1.dp, playerButtonBorderColor()),
                      modifier = Modifier.size(buttonSize - 4.dp),
                    ) {
                      Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(
                          modifier = Modifier.size(16.dp),
                          strokeWidth = 2.dp,
                          color = if (borderless) controlColor else MaterialTheme.colorScheme.primary,
                        )
                      }
                    }
                  } else {
                    @OptIn(ExperimentalFoundationApi::class)
                    Surface(
                      shape = CircleShape,
                      color = playerButtonContainerColor(),
                      border = BorderStroke(1.dp, playerButtonBorderColor()),
                      modifier =
                        Modifier
                          .size(buttonSize - 4.dp)
                          .clip(CircleShape)
                          .combinedClickable(
                            onClick = {
                              viewModel.takeSnapshot(context)
                              viewModel.resetFrameNavigationTimer()
                            },
                            onLongClick = { onOpenSheet(Sheets.FrameNavigation) },
                          ),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        AppSymbolIcon(
                          imageVector = Icons.RoundedFilled.Aperture,
                          contentDescription =
                            androidx.compose.ui.res.stringResource(
                              app.gyrolet.mpvrx.R.string.ui_take_screenshot,
                            ),
                          tint = if (borderless) controlColor else buttonContentColor,
                          modifier = Modifier.size(20.dp),
                        )
                      }
                    }
                  }

                  // Next frame button
                  Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier =
                      Modifier
                        .size(buttonSize - 4.dp)
                        .clip(CircleShape)
                        .clickable(onClick = {
                          viewModel.frameStepForward()
                          viewModel.resetFrameNavigationTimer()
                        }),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      AppSymbolIcon(
                        imageVector = Icons.RoundedFilled.FastForward,
                        contentDescription =
                          androidx.compose.ui.res.stringResource(
                            app.gyrolet.mpvrx.R.string.ui_next_frame,
                          ),
                        tint = if (borderless) controlColor else buttonContentColor,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  }
                }
              }
            }
          } else {
            // Collapsed: Show camera icon button
            if (enableLiquidGlass) {
              LiquidIconButton(
                icon = Icons.RoundedFilled.CameraAlt,
                onClick = {
                  if (compact) {
                    onOpenSheet(Sheets.FrameNavigation)
                  } else {
                    viewModel.toggleFrameNavigationExpanded()
                  }
                },
                onLongClick = { onOpenSheet(Sheets.FrameNavigation) },
                tint = if (borderless) controlColor else buttonContentColor,
                size = buttonSize,
                active = isExpanded,
              )
            } else {
              ControlsButton(
                icon = Icons.RoundedFilled.CameraAlt,
                onClick = {
                  if (compact) {
                    onOpenSheet(Sheets.FrameNavigation)
                  } else {
                    viewModel.toggleFrameNavigationExpanded()
                  }
                },
                onLongClick = { onOpenSheet(Sheets.FrameNavigation) },
                color = if (borderless) controlColor else buttonContentColor,
                modifier = Modifier.size(buttonSize),
                active = isExpanded,
              )
            }
          }
        }
      }

      PlayerButton.VIDEO_ZOOM -> {
        val zoomConfigOwned = isMpvOptionOwnedByConfig("video-zoom")
        val panXConfigOwned = isMpvOptionOwnedByConfig("video-pan-x")
        val panYConfigOwned = isMpvOptionOwnedByConfig("video-pan-y")
        val geometryControlsAvailable = !zoomConfigOwned || !panXConfigOwned || !panYConfigOwned
        val zoomActive = abs(currentZoom) >= 0.005f
        AdaptiveControlsButton(
          icon = Icons.RoundedFilled.ZoomIn,
          text = if (zoomActive && !compact) String.format("%.0f%%", currentZoom * 100) else null,
          title = stringResource(R.string.player_sheets_zoom_slider_label),
          onClick = { onOpenSheet(Sheets.VideoZoom) },
          onLongClick = { viewModel.resetVideoZoom() },
          color =
            when {
              zoomActive -> MaterialTheme.colorScheme.primary
              borderless -> controlColor
              else -> buttonContentColor
            },
          active = zoomActive,
          enabled = geometryControlsAvailable,
          borderless = borderless,
          buttonSize = buttonSize,
          modifier =
            Modifier.height(buttonSize).animateContentSize(
              if (AppMotion.playerReducedMotion()) snap() else AppMotion.Spatial.StandardSize,
            ),
        )
      }

      PlayerButton.PICTURE_IN_PICTURE,
      PlayerButton.POPUP_PLAY,
      -> {
        val isAudioOnly by viewModel.isAudioOnly.collectAsState()
        if (!isAudioOnly) {
          ControlsButton(
            icon = button.icon,
            onClick = {
              if (button == PlayerButton.POPUP_PLAY) onOpenPopupPlayer(false) else activity.enterPipModeHidingOverlay()
            },
            onLongClick = { if (button == PlayerButton.POPUP_PLAY) onOpenPopupPlayer(true) },
            onLongClickLabel =
              if (button == PlayerButton.POPUP_PLAY) stringResource(R.string.popup_play_go_home) else null,
            title = getPlayerButtonLabel(button),
            color = if (borderless) controlColor else buttonContentColor,
            modifier = Modifier.size(buttonSize),
          )
        }
      }

      PlayerButton.CAST -> {
        CastPlayerButton(
          borderless = borderless,
          buttonSize = buttonSize,
          onInvoked = clickEvent,
          contentColor = if (borderless) controlColor else null,
        )
      }

      PlayerButton.ASPECT_RATIO -> {
        val configOwned = isAnyMpvOptionOwnedByConfig(MpvConfigControlledFeatures.VIDEO_ASPECT)
        val customAspect by viewModel.currentAspectRatio.collectAsState()
        val hasCustomAspect = customAspect.isFinite() && customAspect > 0.0
        val displayAspect = if (hasCustomAspect) String.format(Locale.getDefault(), "%.2f:1", customAspect) else stringResource(aspect.titleRes)
        CurrentValueControlButton(
          icon = aspect.icon(),
          onClick = {
            viewModel.changeVideoAspect(VideoAspect.entries[(aspect.ordinal + 1) % VideoAspect.entries.size])
          },
          onLongClick = { onOpenSheet(Sheets.AspectRatios) },
          title = stringResource(aspect.titleRes),
          value = if (showControlValues) displayAspect else null,
          active = hasCustomAspect || aspect != VideoAspect.Fit,
          color = if (borderless) controlColor else buttonContentColor,
          enabled = !configOwned,
          buttonSize = buttonSize,
          borderless = borderless,
        )
      }

      PlayerButton.LOCK_CONTROLS -> {
        ControlsButton(
          Icons.RoundedFilled.LockOpen,
          onClick = viewModel::lockControls,
          active = false,
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.VIDEO_QUALITY -> {
        val showVideoQualitySelector by viewModel.showVideoQualitySelector.collectAsState()
        if (showVideoQualitySelector) {
          ControlsButton(
            icon = button.icon,
            onClick = { onOpenSheet(Sheets.VideoQuality) },
            title = stringResource(R.string.player_video_quality_button),
            color = if (borderless) controlColor else buttonContentColor,
            modifier = Modifier.size(buttonSize),
          )
        }
      }

      PlayerButton.AUDIO_TRACK -> {
        val outputConfigOwned = isMpvOptionOwnedByConfig("audio-delay")
        val filtersConfigOwned = isMpvOptionOwnedByConfig("af")
        val audioPreferences = koinInject<AudioPreferences>()
        val normalization by audioPreferences.volumeNormalization.collectAsState()
        val compression by audioPreferences.drcEnabled.collectAsState()
        // Every audio filter lives in mpv's chain: these switches, the equalizer, AutoEq, reversed
        // stereo, and any filter mpv.conf or a script adds. Like subtitles, the button shows it.
        val audioFilters by PlaybackSession.propString["af"].collectAsState()
        val audioProcessingActive =
          !audioFilters.isNullOrBlank() || (!filtersConfigOwned && (normalization || compression))
        val trackLabel =
          if (!showControlValues) {
            null
          } else {
            val tracks by viewModel.audioTracks.collectAsState()
            remember(tracks) { tracks.firstOrNull(TrackNode::isSelected)?.controlLabel() }
          }
        CurrentValueControlButton(
          icon = Icons.RoundedFilled.Audiotrack,
          title = stringResource(R.string.btn_label_audio),
          value = trackLabel,
          onClick = { onOpenSheet(Sheets.AudioTracks) },
          onLongClick = { if (!outputConfigOwned) onOpenPanel(Panels.AudioDelay) },
          color =
            when {
              audioProcessingActive -> MaterialTheme.colorScheme.primary
              borderless -> controlColor
              else -> buttonContentColor
            },
          active = audioProcessingActive,
          buttonSize = buttonSize,
          borderless = borderless,
        )
      }

      PlayerButton.SUBTITLES -> {
        val timingConfigOwned =
          isMpvOptionOwnedByConfig("sub-delay") && isMpvOptionOwnedByConfig("sub-speed")
        val primaryId by PlaybackSession.propInt["sid"].collectAsState()
        val secondaryId by PlaybackSession.propInt["secondary-sid"].collectAsState()
        val primaryVisible by PlaybackSession.propBoolean["sub-visibility"].collectAsState()
        val secondaryVisible by PlaybackSession.propBoolean["secondary-sub-visibility"].collectAsState()
        val subtitlesActive =
          (primaryId?.let { it > 0 } == true && primaryVisible == true) ||
            (secondaryId?.let { it > 0 } == true && secondaryVisible == true)
        val trackLabel =
          if (!showControlValues) {
            null
          } else if (!subtitlesActive) {
            stringResource(R.string.player_sheets_tracks_off)
          } else {
            val tracks by viewModel.subtitleTracks.collectAsState()
            remember(tracks, primaryId, secondaryId, primaryVisible, secondaryVisible) {
              val selectedTrack = tracks.firstOrNull { it.id == primaryId && primaryVisible == true }
                ?: tracks.firstOrNull { it.id == secondaryId && secondaryVisible == true }
              selectedTrack?.controlLabel()
            }
          }
        CurrentValueControlButton(
          icon = Icons.RoundedFilled.Subtitles,
          title = stringResource(R.string.btn_label_subtitles),
          value = trackLabel,
          onClick = { onOpenSheet(Sheets.SubtitleTracks) },
          onLongClick = { if (!timingConfigOwned) onOpenPanel(Panels.SubtitleDelay) },
          color =
            when {
              subtitlesActive -> MaterialTheme.colorScheme.primary
              borderless -> controlColor
              else -> buttonContentColor
            },
          active = subtitlesActive,
          buttonSize = buttonSize,
          borderless = borderless,
        )
      }

      PlayerButton.MORE_OPTIONS -> {
        ControlsButton(
          Icons.RoundedFilled.MoreVert,
          onClick = { onOpenSheet(Sheets.More) },
          onLongClick = { onOpenPanel(Panels.VideoFilters) },
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.SWITCH_PLAYER_LAYOUT -> {
        ControlsButton(
          icon = button.icon,
          onClick = { viewModel.setAudioPlayerPresentation(true) },
          title = stringResource(R.string.player_switch_to_audio),
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.CLIP -> {
        val clipOverlay = remember(activity) { ClipOverlayView.ensureAttached(activity) }
        ControlsButton(
          icon = button.icon,
          onClick = {
            if (clipOverlay.openClip()) onOpenPanel(Panels.Clip)
          },
          title =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.clip_action),
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.EQUALIZER -> {
        val configOwned = isMpvOptionOwnedByConfig("af")
        val equalizerEnabled by koinInject<AudioPreferences>().equalizerEnabled.collectAsState()
        ControlsButton(
          Icons.RoundedFilled.Equalizer,
          onClick = { onOpenSheet(Sheets.Equalizer) },
          color =
            when {
              equalizerEnabled -> MaterialTheme.colorScheme.primary
              borderless -> controlColor
              else -> buttonContentColor
            },
          active = equalizerEnabled,
          enabled = !configOwned,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.SCOPES -> {
        val scopeState by viewModel.mediaScopesUiState.collectAsState()
        ControlsButton(
          icon = button.icon,
          onClick = { onOpenSheet(Sheets.Scopes) },
          active = scopeState.overlayVisible,
          color =
            if (scopeState.overlayVisible) {
              MaterialTheme.colorScheme.primary
            } else if (borderless) {
              controlColor
            } else {
              buttonContentColor
            },
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.MOTION_INTERPOLATION -> {
        val motionState by viewModel.motionInterpolation.state.collectAsState()
        val motionEnabled = motionState.config.enabled
        val blocked = !motionEnabled && motionState.availability.blocksEnabling
        ControlsButton(
          icon = Icons.RoundedFilled.MotionInterpolation,
          onClick = {
            viewModel.motionInterpolation.toggle()
            // A missing requirement (GPU Next + Vulkan) is explained in the sheet.
            if (blocked) onOpenSheet(Sheets.MotionInterpolation)
          },
          onLongClick = { onOpenSheet(Sheets.MotionInterpolation) },
          active = motionEnabled,
          title =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.btn_label_motion_interpolation),
          onLongClickLabel =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.motion_configure),
          color =
            when {
              motionState.running -> MaterialTheme.colorScheme.primary
              // Enabled, but waiting for the player to meet a requirement.
              motionEnabled -> MaterialTheme.colorScheme.tertiary
              blocked -> (if (borderless) controlColor else buttonContentColor).copy(alpha = 0.38f)
              borderless -> controlColor
              else -> buttonContentColor
            },
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.CURRENT_CHAPTER -> {
        val chapter = currentChapter?.let(chapters::getOrNull)
        if (!isPortrait && !compact && chapter != null) {
          CurrentChapter(
            chapter = chapter,
            onClick = { onOpenSheet(Sheets.Chapters) },
            onLongClick = addPlaybackBookmark,
          )
        } else if (chapters.isNotEmpty() || isPortrait || compact) {
          // Small button: always show in portrait/compact, or when chapters exist in landscape
          ControlsButton(
            icon = Icons.RoundedFilled.Bookmarks,
            onClick = { onOpenSheet(Sheets.Chapters) },
            onLongClick = addPlaybackBookmark,
            onLongClickLabel = stringResource(R.string.audiobook_add_bookmark),
            title = stringResource(R.string.btn_label_bookmarks),
            modifier = Modifier.size(buttonSize),
          )
        }
        // If no chapters and landscape/non-compact: hide entirely (emit nothing)
      }

      PlayerButton.REPEAT_MODE -> {
        val repeatMode by viewModel.repeatMode.collectAsState()
        val icon =
          when (repeatMode) {
            app.gyrolet.mpvrx.ui.player.RepeatMode.OFF -> Icons.RoundedFilled.Repeat
            app.gyrolet.mpvrx.ui.player.RepeatMode.ONE -> Icons.RoundedFilled.RepeatOne
            app.gyrolet.mpvrx.ui.player.RepeatMode.ALL -> Icons.RoundedFilled.RepeatOn
          }
        ControlsButton(
          icon = icon,
          onClick = viewModel::cycleRepeatMode,
          active = repeatMode != app.gyrolet.mpvrx.ui.player.RepeatMode.OFF,
          color =
            if (borderless) {
              when (repeatMode) {
                app.gyrolet.mpvrx.ui.player.RepeatMode.OFF -> controlColor
                else -> MaterialTheme.colorScheme.primary
              }
            } else {
              when (repeatMode) {
                app.gyrolet.mpvrx.ui.player.RepeatMode.OFF -> buttonContentColor
                else -> MaterialTheme.colorScheme.primary
              }
            },
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.CUSTOM_SKIP -> {
        val playerPreferences = org.koin.compose.koinInject<app.gyrolet.mpvrx.preferences.PlayerPreferences>()
        ControlsButton(
          icon = Icons.RoundedFilled.FastForward,
          onClick = { viewModel.seekBy(playerPreferences.customSkipDuration.get()) },
          color = if (borderless) controlColor else buttonContentColor,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.SHUFFLE -> {
        // Only show shuffle button if there's a playlist (more than one video)
        if (viewModel.hasPlaylistSupport()) {
          val shuffleEnabled by viewModel.shuffleEnabled.collectAsState()
          ControlsButton(
            icon = if (shuffleEnabled) Icons.RoundedFilled.ShuffleOn else Icons.RoundedFilled.Shuffle,
            onClick = viewModel::toggleShuffle,
            active = shuffleEnabled,
            color =
              if (borderless) {
                if (shuffleEnabled) MaterialTheme.colorScheme.primary else controlColor
              } else {
                if (shuffleEnabled) MaterialTheme.colorScheme.primary else buttonContentColor
              },
            modifier = Modifier.size(buttonSize),
          )
        }
      }

      PlayerButton.MIRROR -> {
        val transform by viewModel.transformState.collectAsState()
        val configOwned = isMpvOptionOwnedByConfig("vf")
        ControlsButton(
          icon = Icons.RoundedFilled.Flip,
          onClick = viewModel::toggleMirroring,
          active = transform.isMirrored,
          color =
            if (borderless) {
              if (transform.isMirrored) MaterialTheme.colorScheme.primary else controlColor
            } else {
              if (transform.isMirrored) MaterialTheme.colorScheme.primary else buttonContentColor
            },
          enabled = !configOwned,
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.VERTICAL_FLIP -> {
        val transform by viewModel.transformState.collectAsState()
        val configOwned = isMpvOptionOwnedByConfig("vf")
        val isVerticalFlipped = transform.isVerticalFlipped
        val flipShape = rememberPlayerControlShape(isVerticalFlipped)
        val vFlipColor =
          if (borderless) {
            if (isVerticalFlipped) MaterialTheme.colorScheme.primary else controlColor
          } else {
            if (isVerticalFlipped) MaterialTheme.colorScheme.primary else buttonContentColor
          }
        if (enableLiquidGlass) {
          LiquidIconButton(
            icon = Icons.RoundedFilled.Flip,
            onClick = {
              if (!configOwned) {
                clickEvent()
                viewModel.toggleVerticalFlip()
              }
            },
            tint = if (configOwned) buttonContentColor.copy(alpha = 0.38f) else vFlipColor,
            active = isVerticalFlipped,
            size = buttonSize,
            modifier = Modifier.rotate(90f),
          )
        } else {
          Surface(
            shape = flipShape,
            color =
              if (borderless) {
                Color.Transparent
              } else {
                playerButtonContainerColor()
              },
            contentColor = vFlipColor,
            border =
              if (borderless) {
                null
              } else {
                BorderStroke(
                  1.dp,
                  playerButtonBorderColor(),
                )
              },
            modifier =
              Modifier
                .size(buttonSize)
                .clip(flipShape)
                .semantics { selected = isVerticalFlipped }
                .clickable(
                  enabled = !configOwned,
                  onClick = {
                    clickEvent()
                    viewModel.toggleVerticalFlip()
                  },
                ),
          ) {
            Box(contentAlignment = Alignment.Center) {
              AppSymbolIcon(
                imageVector = Icons.RoundedFilled.Flip,
                contentDescription =
                  androidx.compose.ui.res
                    .stringResource(app.gyrolet.mpvrx.R.string.ui_vertical_flip),
                tint = if (configOwned) buttonContentColor.copy(alpha = 0.38f) else vFlipColor,
                modifier =
                  Modifier
                    .padding(MaterialTheme.spacing.small)
                    .size(20.dp)
                    .rotate(90f),
              )
            }
          }
        }
      }

      PlayerButton.AB_LOOP -> {
        val abLoop by viewModel.abLoopState.collectAsState()
        val isExpanded = abLoop.isExpanded
        val loopA = abLoop.a
        val loopB = abLoop.b
        val reducedMotion = AppMotion.playerReducedMotion()
        val loopActive = loopA != null && loopB != null
        val loopShape = rememberPlayerControlShape(loopActive)
        val pointAShape = rememberPlayerControlShape(loopA != null)
        val pointBShape = rememberPlayerControlShape(loopB != null)

        AnimatedContent(
          targetState = isExpanded && !compact,
          transitionSpec = {
            val duration = if (reducedMotion) 0 else 180
            (fadeIn(animationSpec = tween(duration)) + expandHorizontally(animationSpec = tween(duration)))
              .togetherWith(
                fadeOut(animationSpec = tween(duration)) + shrinkHorizontally(animationSpec = tween(duration)),
              ).using(SizeTransform(clip = false))
          },
          label = "ABLoopExpandCollapse",
        ) { expanded ->
          if (expanded) {
            if (enableLiquidGlass) {
              LiquidPillButton(
                onClick = {},
                isInteractive = false,
                height = buttonSize,
                horizontalPadding = 4.dp,
                active = loopActive,
              ) {
                LiquidPillButton(
                  onClick = { viewModel.setLoopA() },
                  modifier =
                    if (loopA == null) {
                      Modifier.requiredSize(buttonSize - 4.dp)
                    } else {
                      Modifier.widthIn(min = buttonSize - 4.dp)
                    },
                  height = buttonSize - 4.dp,
                  horizontalPadding = if (loopA != null) 8.dp else 4.dp,
                  surfaceColor = if (loopA != null) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent,
                  active = loopA != null,
                ) {
                  Text(
                    text = if (loopA != null) viewModel.formatTimestamp(loopA) else "A",
                    style = MaterialTheme.typography.labelLarge,
                    color =
                      if (loopA !=
                        null
                      ) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                      } else if (borderless) {
                        controlColor
                      } else {
                        buttonContentColor
                      },
                  )
                }
                LiquidIconButton(
                  icon = Icons.RoundedFilled.Close,
                  onClick = {
                    viewModel.clearABLoop()
                    viewModel.toggleABLoopExpanded()
                  },
                  size = buttonSize - 4.dp,
                  iconSize = 16.dp,
                )
                LiquidPillButton(
                  onClick = { viewModel.setLoopB() },
                  modifier =
                    if (loopB == null) {
                      Modifier.requiredSize(buttonSize - 4.dp)
                    } else {
                      Modifier.widthIn(min = buttonSize - 4.dp)
                    },
                  height = buttonSize - 4.dp,
                  horizontalPadding = if (loopB != null) 8.dp else 4.dp,
                  surfaceColor = if (loopB != null) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent,
                  active = loopB != null,
                ) {
                  Text(
                    text = if (loopB != null) viewModel.formatTimestamp(loopB) else "B",
                    style = MaterialTheme.typography.labelLarge,
                    color =
                      if (loopB !=
                        null
                      ) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                      } else if (borderless) {
                        controlColor
                      } else {
                        buttonContentColor
                      },
                  )
                }
              }
            } else {
              Surface(
                shape = loopShape,
                color = playerButtonContainerColor(),
                border =
                  if (borderless) {
                    null
                  } else {
                    BorderStroke(
                      1.dp,
                      playerButtonBorderColor(),
                    )
                  },
                modifier = Modifier.height(buttonSize),
              ) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(2.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                  // Point A Button - always transparent background
                  Surface(
                    shape = pointAShape,
                    color = if (loopA != null) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent,
                    modifier =
                      Modifier
                        .height(buttonSize - 4.dp)
                        .widthIn(min = buttonSize - 4.dp)
                        .clip(pointAShape)
                        .semantics { selected = loopA != null }
                        .clickable(onClick = { viewModel.setLoopA() }),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = if (loopA != null) viewModel.formatTimestamp(loopA) else "A",
                        style = MaterialTheme.typography.labelLarge,
                        color =
                          if (loopA != null) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                          } else {
                            if (borderless) controlColor else buttonContentColor
                          },
                        modifier = Modifier.padding(horizontal = if (loopA != null) 8.dp else 0.dp),
                      )
                    }
                  }

                  // Clear/Close Button - always has background
                  Surface(
                    shape = CircleShape,
                    color = playerButtonContainerColor(),
                    border = BorderStroke(1.dp, playerButtonBorderColor()),
                    modifier =
                      Modifier
                        .size(buttonSize - 4.dp)
                        .clip(CircleShape)
                        .clickable(onClick = {
                          viewModel.clearABLoop()
                          viewModel.toggleABLoopExpanded()
                        }),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      AppSymbolIcon(
                        imageVector = Icons.RoundedFilled.Close,
                        contentDescription =
                          androidx.compose.ui.res.stringResource(
                            app.gyrolet.mpvrx.R.string.ui_clear_loop,
                          ),
                        tint = buttonContentColor,
                        modifier = Modifier.size(16.dp),
                      )
                    }
                  }

                  // Point B Button - always transparent background
                  Surface(
                    shape = pointBShape,
                    color = if (loopB != null) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent,
                    modifier =
                      Modifier
                        .height(buttonSize - 4.dp)
                        .widthIn(min = buttonSize - 4.dp)
                        .clip(pointBShape)
                        .semantics { selected = loopB != null }
                        .clickable(onClick = { viewModel.setLoopB() }),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = if (loopB != null) viewModel.formatTimestamp(loopB) else "B",
                        style = MaterialTheme.typography.labelLarge,
                        color =
                          if (loopB != null) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                          } else {
                            if (borderless) controlColor else buttonContentColor
                          },
                        modifier = Modifier.padding(horizontal = if (loopB != null) 8.dp else 0.dp),
                      )
                    }
                  }
                }
              }
            }
          } else {
            // Collapsed: Show the custom A-B loop icon
            val onLoopClick = {
              clickEvent()
              if (compact) {
                when {
                  loopA == null -> viewModel.setLoopA()
                  loopB == null -> viewModel.setLoopB()
                  else -> viewModel.clearABLoop()
                }
              } else {
                viewModel.toggleABLoopExpanded()
              }
            }
            if (enableLiquidGlass) {
              LiquidPillButton(
                onClick = onLoopClick,
                height = buttonSize,
                horizontalPadding = 0.dp,
                modifier = Modifier.size(buttonSize),
                active = loopActive,
              ) {
                AbLoopIcon(
                  modifier = Modifier.size(30.dp),
                  tint =
                    if (loopA != null &&
                      loopB != null
                    ) {
                      MaterialTheme.colorScheme.primary
                    } else {
                      buttonContentColor
                    },
                  isASet = loopA != null,
                  isBSet = loopB != null,
                )
              }
            } else {
              Surface(
                shape = loopShape,
                color =
                  if (borderless) {
                    Color.Transparent
                  } else {
                    playerButtonContainerColor()
                  },
                border =
                  if (borderless) {
                    null
                  } else {
                    BorderStroke(
                      1.dp,
                      playerButtonBorderColor(),
                    )
                  },
                modifier =
                  Modifier
                    .size(buttonSize)
                    .clip(loopShape)
                    .semantics { selected = loopActive }
                    .clickable(onClick = onLoopClick),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  AbLoopIcon(
                    modifier = Modifier.size(30.dp),
                    tint =
                      if (loopA != null &&
                        loopB != null
                      ) {
                        MaterialTheme.colorScheme.primary
                      } else {
                        buttonContentColor
                      },
                    isASet = loopA != null,
                    isBSet = loopB != null,
                  )
                }
              }
            }
          }
        }
      }

      PlayerButton.BACKGROUND_PLAYBACK -> {
        val backgroundPlaybackEnabled by playerPreferences.videoBackgroundPlayback.collectAsState()
        ControlsButton(
          icon = Icons.RoundedFilled.Headset,
          onClick = { activity.toggleBackgroundPlayback() },
          onLongClick = { activity.playInBackgroundOnce() },
          onLongClickLabel = stringResource(R.string.btn_label_background_playback_once),
          active = backgroundPlaybackEnabled,
          color =
            if (backgroundPlaybackEnabled) {
              MaterialTheme.colorScheme.primary
            } else if (borderless) {
              controlColor
            } else {
              buttonContentColor
            },
          modifier = Modifier.size(buttonSize),
        )
      }

      PlayerButton.AMBIENT_MODE -> {
        val isAmbientEnabled by viewModel.isAmbientEnabled.collectAsState()
        val configOwned = isAnyMpvOptionOwnedByConfig(MpvConfigControlledFeatures.AMBIENT)
        val ambientShape = rememberPlayerControlShape(isAmbientEnabled)
        val ambientColor =
          if (configOwned) {
            buttonContentColor.copy(alpha = 0.38f)
          } else if (isAmbientEnabled) {
            MaterialTheme.colorScheme.primary
          } else if (borderless) {
            controlColor
          } else {
            buttonContentColor
          }
        if (enableLiquidGlass) {
          LiquidIconButton(
            icon = if (isAmbientEnabled) Icons.RoundedFilled.BlurOn else Icons.RoundedFilled.BlurOff,
            onClick = {
              if (!configOwned) {
                clickEvent()
                viewModel.toggleAmbientMode()
              }
            },
            onLongClick = {
              if (!configOwned) {
                clickEvent()
                onOpenSheet(Sheets.AmbientConfig)
              }
            },
            tint = ambientColor,
            active = isAmbientEnabled,
            size = buttonSize,
            iconSize = 24.dp,
          )
        } else {
          @OptIn(ExperimentalFoundationApi::class)
          Surface(
            shape = ambientShape,
            color =
              if (borderless) {
                Color.Transparent
              } else {
                playerButtonContainerColor()
              },
            contentColor =
              if (isAmbientEnabled) {
                MaterialTheme.colorScheme.primary
              } else {
                if (borderless) controlColor else buttonContentColor
              },
            border =
              if (borderless) {
                null
              } else {
                BorderStroke(
                  1.dp,
                  playerButtonBorderColor(),
                )
              },
            modifier =
              Modifier
                .size(buttonSize)
                .clip(ambientShape)
                .semantics { selected = isAmbientEnabled }
                .combinedClickable(
                  enabled = !configOwned,
                  interactionSource = remember { MutableInteractionSource() },
                  indication = ripple(bounded = true),
                  onClick = {
                    clickEvent()
                    viewModel.toggleAmbientMode()
                  },
                  onLongClick = {
                    clickEvent()
                    onOpenSheet(Sheets.AmbientConfig)
                  },
                ),
          ) {
            Box(contentAlignment = Alignment.Center) {
              AppSymbolIcon(
                imageVector = if (isAmbientEnabled) Icons.RoundedFilled.BlurOn else Icons.RoundedFilled.BlurOff,
                contentDescription =
                  androidx.compose.ui.res
                    .stringResource(app.gyrolet.mpvrx.R.string.ui_ambience_mode),
                tint =
                  if (configOwned) {
                    buttonContentColor.copy(alpha = 0.38f)
                  } else if (isAmbientEnabled) {
                    MaterialTheme.colorScheme.primary
                  } else if (borderless) {
                    controlColor
                  } else {
                    buttonContentColor
                  },
                modifier = Modifier.size(24.dp),
              )
            }
          }
        }
      }

      PlayerButton.POST_PROCESSING -> {
        val isPostProcessingEnabled by viewModel.isPostProcessingEnabled.collectAsState()
        val postProcessingShape = rememberPlayerControlShape(isPostProcessingEnabled)
        val postProcColor =
          if (isPostProcessingEnabled) {
            MaterialTheme.colorScheme.primary
          } else if (borderless) {
            controlColor
          } else {
            buttonContentColor
          }
        if (enableLiquidGlass) {
          LiquidIconButton(
            icon = Icons.RoundedFilled.PostProcessing,
            onClick = {
              clickEvent()
              viewModel.togglePostProcessing()
            },
            onLongClick = {
              clickEvent()
              onOpenSheet(Sheets.PostProcessingConfig)
            },
            tint = postProcColor,
            active = isPostProcessingEnabled,
            size = buttonSize,
            iconSize = 24.dp,
          )
        } else {
          @OptIn(ExperimentalFoundationApi::class)
          Surface(
            shape = postProcessingShape,
            color =
              if (borderless) {
                Color.Transparent
              } else {
                playerButtonContainerColor()
              },
            contentColor =
              if (isPostProcessingEnabled) {
                MaterialTheme.colorScheme.primary
              } else {
                if (borderless) controlColor else buttonContentColor
              },
            border =
              if (borderless) {
                null
              } else {
                BorderStroke(
                  1.dp,
                  playerButtonBorderColor(),
                )
              },
            modifier =
              Modifier
                .size(buttonSize)
                .clip(postProcessingShape)
                .semantics { selected = isPostProcessingEnabled }
                .combinedClickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = ripple(bounded = true),
                  onClick = {
                    clickEvent()
                    viewModel.togglePostProcessing()
                  },
                  onLongClick = {
                    clickEvent()
                    onOpenSheet(Sheets.PostProcessingConfig)
                  },
                ),
          ) {
            Box(contentAlignment = Alignment.Center) {
              AppSymbolIcon(
                imageVector = Icons.RoundedFilled.PostProcessing,
                contentDescription =
                  androidx.compose.ui.res
                    .stringResource(app.gyrolet.mpvrx.R.string.btn_label_post_processing),
                tint =
                  if (isPostProcessingEnabled) {
                    MaterialTheme.colorScheme.primary
                  } else if (borderless) {
                    controlColor
                  } else {
                    buttonContentColor
                  },
                modifier = Modifier.size(24.dp),
              )
            }
          }
        }
      }

      PlayerButton.TIME_NETWORK -> {
        val clockFormat by playerPreferences.clockFormat.collectAsState()
        val statisticsPage by advancedPreferences.enabledStatisticsPage.collectAsState()
        val statisticsActive = statisticsPage == 7
        val statisticsShape = rememberPlayerControlShape(statisticsActive)
        val stat by rememberTimeAndNetworkStat(clockFormat)
        val toggleTimeAndNetwork = {
          // setStatisticsPage owns the preference, the console and mpv's stats overlay together.
          val nextPage = if (advancedPreferences.enabledStatisticsPage.get() == 7) 0 else 7
          PlaybackSession.setStatisticsPage(nextPage)
          onOpenSheet(Sheets.None)
        }
        if (compact) {
          if (enableLiquidGlass) {
            LiquidIconButton(
              icon = Icons.RoundedFilled.AccessTime,
              onClick = toggleTimeAndNetwork,
              size = buttonSize,
              active = statisticsActive,
            )
          } else {
            ControlsButton(
              icon = Icons.RoundedFilled.AccessTime,
              onClick = toggleTimeAndNetwork,
              modifier = Modifier.size(buttonSize),
              active = statisticsActive,
            )
          }
        } else {
          if (enableLiquidGlass) {
            LiquidPillButton(
              onClick = {
                clickEvent()
                toggleTimeAndNetwork()
              },
              height = buttonSize,
              horizontalPadding = MaterialTheme.spacing.small,
              modifier = Modifier.widthIn(min = 176.dp),
              active = statisticsActive,
            ) {
              AppSymbolIcon(
                imageVector = Icons.RoundedFilled.AccessTime,
                contentDescription =
                  androidx.compose.ui.res
                    .stringResource(app.gyrolet.mpvrx.R.string.ui_time_and_network),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "${stat.time} • ${stat.network}",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          } else {
            Surface(
              shape = statisticsShape,
              color =
                if (borderless) {
                  Color.Transparent
                } else {
                  playerButtonContainerColor()
                },
              contentColor = if (borderless) controlColor else buttonContentColor,
              border =
                if (borderless) {
                  null
                } else {
                  BorderStroke(
                    1.dp,
                    playerButtonBorderColor(),
                  )
                },
              modifier =
                Modifier
                  .height(buttonSize)
                  .clip(statisticsShape)
                  .semantics { selected = statisticsActive }
                  .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    onClick = {
                      clickEvent()
                      toggleTimeAndNetwork()
                    },
                  ),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
                modifier =
                  Modifier
                    .widthIn(min = 176.dp)
                    .padding(horizontal = MaterialTheme.spacing.small),
              ) {
                AppSymbolIcon(
                  imageVector = Icons.RoundedFilled.AccessTime,
                  contentDescription =
                    androidx.compose.ui.res
                      .stringResource(app.gyrolet.mpvrx.R.string.ui_time_and_network),
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "${stat.time} • ${stat.network}",
                  color = MaterialTheme.colorScheme.primary,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      PlayerButton.NONE -> { // Do nothing
      }
    }
  }
}

private data class TimeAndNetworkStat(
  val time: String,
  val network: String,
  val battery: String,
)

internal data class BatterySnapshot(
  val percentageText: String,
  val rateText: String,
  val wattsText: String,
  val tempText: String,
  val temperatureCelsius: Float? = null,
  val levelPercent: Double? = null,
)

internal fun readBatterySnapshot(context: Context): BatterySnapshot {
  val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
  val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
  val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
  val levelPercent =
    if (level >= 0 && scale > 0) {
      (level.toDouble() * 100.0 / scale.toDouble()).coerceIn(0.0, 100.0)
    } else {
      null
    }

  val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
  val currentMicroAmps =
    listOf(
      batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
      batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE),
    ).firstOrNull { value ->
      value != null && value != Long.MIN_VALUE && value != 0L
    }

  val voltageMilliVolts = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }

  val status =
    batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
      ?: BatteryManager.BATTERY_STATUS_UNKNOWN
  val statusText =
    when (status) {
      BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
      BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
      BatteryManager.BATTERY_STATUS_FULL -> "Full"
      BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
      else ->
        when {
          (currentMicroAmps ?: 0L) > 0L -> "Charging"
          (currentMicroAmps ?: 0L) < 0L -> "Discharging"
          else -> "Unknown"
        }
    }

  val currentMilliAmps = currentMicroAmps?.let { abs(it).toFloat() / 1000f }?.takeIf { it > 0f }
  val rateText =
    if (currentMilliAmps != null && statusText != "Full" && statusText != "Unknown") {
      val formattedCurrent =
        if (currentMilliAmps >= 100f) {
          String.format("%.0f mA", currentMilliAmps)
        } else {
          String.format("%.1f mA", currentMilliAmps)
        }
      "$statusText $formattedCurrent"
    } else {
      statusText
    }

  val wattsText =
    if (currentMilliAmps != null && voltageMilliVolts != null && voltageMilliVolts > 0) {
      val watts = (currentMilliAmps / 1000f) * (voltageMilliVolts / 1000f)
      String.format("%.2f W", watts)
    } else {
      "-- W"
    }

  val tempCelsius =
    batteryIntent
      ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
      ?.takeUnless { it == Int.MIN_VALUE }
      ?.div(10f)
  val tempText =
    if (tempCelsius != null) {
      String.format("%.1f°C", tempCelsius)
    } else {
      "--°C"
    }

  return BatterySnapshot(
    percentageText = levelPercent?.roundToInt()?.let { "$it%" } ?: "--%",
    rateText = rateText,
    wattsText = wattsText,
    tempText = tempText,
    temperatureCelsius = tempCelsius,
    levelPercent = levelPercent,
  )
}

@Composable
private fun rememberTimeAndNetworkStat(
  clockFormat: PlayerClockFormat,
): androidx.compose.runtime.State<TimeAndNetworkStat> {
  val context = LocalContext.current.applicationContext
  return produceState(
    initialValue = TimeAndNetworkStat("--:--", "0 KB/s | --%", "--%"),
    key1 = clockFormat,
  ) {
    while (true) {
      val now = formatClock(context, clockFormat)
      val bps = readNetworkBytesPerSecond()
      val network =
        when {
          bps >= 1024 * 1024 -> String.format("%.1f MB/s", bps / (1024 * 1024))
          bps >= 1024 -> String.format("%.0f KB/s", bps / 1024)
          else -> "${bps.toInt()} B/s"
        }
      val battery = readBatterySnapshot(context).percentageText
      value = TimeAndNetworkStat(now, "$network | $battery", battery)
      delay(1000)
    }
  }
}

internal fun formatClock(
  context: Context,
  clockFormat: PlayerClockFormat,
  millis: Long = System.currentTimeMillis(),
): String {
  val use24Hour =
    when (clockFormat) {
      PlayerClockFormat.SYSTEM -> DateFormat.is24HourFormat(context)
      PlayerClockFormat.TWELVE_HOUR -> false
      PlayerClockFormat.TWENTY_FOUR_HOUR -> true
    }
  return DateFormat.format(if (use24Hour) "HH:mm" else "h:mm a", millis).toString()
}

private fun readNetworkBytesPerSecond(): Double {
  val directBytesPerSecond =
    listOf("cache-speed")
      .asSequence()
      .mapNotNull { name -> runCatching { PlaybackSession.getPropertyDouble(name) }.getOrNull() }
      .firstOrNull { it > 0.0 }

  if (directBytesPerSecond != null) return directBytesPerSecond

  // Do not fall back to video-bitrate/audio-bitrate here. Those properties are optional and
  // routinely become unavailable during seeks/reconfigures; querying them once per second only
  // creates native error spam and the sum is not a reliable measurement of network throughput.
  return 0.0
}
