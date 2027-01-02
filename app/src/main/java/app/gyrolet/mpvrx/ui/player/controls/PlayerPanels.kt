/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.preferences.MpvConfigControlledFeatures
import app.gyrolet.mpvrx.presentation.components.PlaybackSlide
import app.gyrolet.mpvrx.presentation.crash.UiDiagnostics
import app.gyrolet.mpvrx.ui.player.Panels
import app.gyrolet.mpvrx.ui.player.PlayerActivity
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.clip.ClipOverlayView
import app.gyrolet.mpvrx.ui.player.controls.components.MpvConfigOwnedPanel
import app.gyrolet.mpvrx.ui.player.controls.components.panels.DelayPanel
import app.gyrolet.mpvrx.ui.player.controls.components.panels.DelayType
import app.gyrolet.mpvrx.ui.player.controls.components.panels.HdrScreenOutputPanel
import app.gyrolet.mpvrx.ui.player.controls.components.panels.LuaScriptsPanel
import app.gyrolet.mpvrx.ui.player.controls.components.panels.SubtitleSettingsPanel
import app.gyrolet.mpvrx.ui.player.controls.components.panels.VideoSettingsPanel
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.utils.isAnyMpvOptionOwnedByConfig
import app.gyrolet.mpvrx.ui.utils.isMpvOptionOwnedByConfig

@Composable
fun PlayerPanels(
  panelShown: Panels,
  viewModel: PlayerViewModel,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val reducedMotion = AppMotion.playerReducedMotion()
  val settingsState = rememberSaveableStateHolder()
  if (panelShown != Panels.None) {
    DisposableEffect(panelShown) {
      val name = panelShown.name
      UiDiagnostics.onSheetEntered(name)
      onDispose { UiDiagnostics.onSheetExited(name) }
    }
  }
  AnimatedContent(
    targetState = panelShown,
    label = "panels",
    contentAlignment = Alignment.CenterEnd,
    contentKey = { it.name },
    transitionSpec = {
      // Panels are the same right-rail presentation as playback sheets, so they share
      // the sheet motion instead of a fade-only variant.
      (
        AppMotion.Sheet.enter(slideFromEnd = true, reducedMotion = reducedMotion) togetherWith
          AppMotion.Sheet.exit(slideFromEnd = true, reducedMotion = reducedMotion)
      ).using(SizeTransform(clip = false))
    },
    modifier = modifier,
  ) { currentPanel ->
    PlaybackSlide(enabled = currentPanel != Panels.None && !reducedMotion) {
      val configOwned =
        when (currentPanel) {
          Panels.AudioDelay -> isMpvOptionOwnedByConfig("audio-delay")
          Panels.HdrScreenOutput -> isAnyMpvOptionOwnedByConfig(MpvConfigControlledFeatures.HDR_OUTPUT)
          else -> false
        }
      if (configOwned) {
        MpvConfigOwnedPanel(onDismissRequest)
        return@PlaybackSlide
      }
      when (currentPanel) {
        Panels.None -> {
          Box(Modifier.fillMaxHeight())
        }
        Panels.Clip -> {
          val activity = LocalActivity.current as? PlayerActivity
          if (activity != null) {
            val clipOverlay = remember(activity) { ClipOverlayView.ensureAttached(activity) }
            clipOverlay.EditorPanel(onDismissRequest)
          }
        }
        Panels.SubtitleSettings -> {
          SubtitleSettingsPanel(
            viewModel = viewModel,
            onDismissRequest = onDismissRequest,
          )
        }
        Panels.SubtitleDelay -> DelayPanel(DelayType.Subtitle, onDismissRequest)
        Panels.AudioDelay -> DelayPanel(DelayType.Audio, onDismissRequest)
        Panels.VideoFilters -> {
          VideoSettingsPanel(onDismissRequest)
        }
        Panels.LuaScripts -> {
          LuaScriptsPanel(onDismissRequest)
        }
        Panels.HdrScreenOutput -> {
          HdrScreenOutputPanel(
            viewModel = viewModel,
            onDismissRequest = onDismissRequest,
          )
        }
        Panels.PlayerSettings -> {
          settingsState.SaveableStateProvider(Panels.PlayerSettings.name) {
            PlayerSettingsPanel(
              active = panelShown == Panels.PlayerSettings,
              onDismissRequest = onDismissRequest,
            )
          }
        }
      }
    }
  }
}

val CARDS_MAX_WIDTH = 640.dp
val panelCardsColors: @Composable () -> CardColors = {
  val ink = MaterialTheme.colorScheme.onSurface
  CardDefaults.cardColors(
    containerColor = ink.copy(alpha = 0.08f),
    contentColor = ink,
    disabledContainerColor = ink.copy(alpha = 0.04f),
    disabledContentColor = ink.copy(alpha = 0.48f),
  )
}
