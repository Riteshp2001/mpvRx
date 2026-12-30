/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.update

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.update.Asset
import app.gyrolet.mpvrx.domain.update.Release
import app.gyrolet.mpvrx.ui.browser.components.browserHeaderColor
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.themeComponentColor
import app.gyrolet.mpvrx.ui.theme.themeProgressColor
import app.gyrolet.mpvrx.ui.icons.Icon as AppIcon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.themeTarget
import app.gyrolet.mpvrx.ui.theme.themeUpdateButtonColors
import app.gyrolet.mpvrx.utils.storage.VideoScanUtils

/**
 * Hosts the Nuvio-style update banner at the top of the window. It expands from the top,
 * sits below the status bar and pushes the app content down. Tapping it (or its Update
 * button) opens the existing update bottom sheet; while a download runs, the banner's
 * background fills with the download progress, like Nuvio's.
 */
@Composable
fun UpdateBannerHost(
  state: UpdateUiState,
  visibilityState: MutableTransitionState<Boolean>,
  reserveStatusBarInset: Boolean,
  onOpenSheet: () -> Unit,
  onDownload: () -> Unit,
  onInstall: () -> Unit,
  onDismissBanner: () -> Unit,
) {
  val reducedMotion = AppMotion.shouldReduceMotion()
  val containerColor =
    browserHeaderColor().let {
      if (it == Color.Transparent) MaterialTheme.colorScheme.surfaceContainerHigh else it
    }

  val targetProgress =
    if (reserveStatusBarInset && state.isDownloading && !state.queued && state.progress >= 0f) {
      state.progress / 100f
    } else {
      0f
    }.coerceIn(0f, 1f)
  val progress by
    animateFloatAsState(
      targetValue = targetProgress,
      animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180),
      label = "updateBannerProgress",
    )
  val progressColor = themeProgressColor(role = ThemeColorRole.DownloadProgress)
  // Fade the fill with the banner on exit, while keeping the inset allocated.
  val fillVisibility by animateFloatAsState(
    targetValue = if (visibilityState.targetState) 1f else 0f,
    animationSpec = tween(durationMillis = if (reducedMotion) 0 else if (visibilityState.targetState) 180 else 150),
    label = "updateBannerFillVisibility",
  )

  // Insets are not part of the animated height. The browser consumes this same
  // inset only while the banner hosts it, so the header never slides under the
  // system status bar or snaps down at the end of the transition. Keep the
  // reserved top space even when an external installer chooser hides the status bar.
  Column(
    modifier =
      if (reserveStatusBarInset) {
        Modifier
          .fillMaxWidth()
          .then(if (state.isDownloading) Modifier.themeTarget(ThemeColorRole.DownloadProgress, ThemeColorRole.Progress) else Modifier)
          // Draw before insets are applied so one continuous fill covers both the
          // status bar and the animated banner body, without moving the inset.
          .drawBehind {
            drawRect(containerColor)
            if (progress > 0f && fillVisibility > 0f) {
              drawRect(
                color = progressColor.copy(alpha = 0.22f * fillVisibility),
                size = Size(width = size.width * progress, height = size.height),
              )
            }
          }
          .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
      } else {
        Modifier
      },
  ) {
    AnimatedVisibility(
      visibleState = visibilityState,
      enter =
        expandVertically(
          expandFrom = Alignment.Top,
          animationSpec = tween(durationMillis = if (reducedMotion) 0 else 300),
        ) + fadeIn(animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180)),
      exit =
        shrinkVertically(
          shrinkTowards = Alignment.Top,
          animationSpec = tween(durationMillis = if (reducedMotion) 0 else 240),
        ) + fadeOut(animationSpec = tween(durationMillis = if (reducedMotion) 0 else 150)),
    ) {
      val release = state.release ?: return@AnimatedVisibility
      val asset = state.asset ?: return@AnimatedVisibility
      AppUpdateBanner(
        state = state,
        release = release,
        asset = asset,
        onOpenSheet = onOpenSheet,
        onDownload = onDownload,
        onInstall = onInstall,
        onDismissBanner = onDismissBanner,
      )
    }
  }
}

@Composable
private fun AppUpdateBanner(
  state: UpdateUiState,
  release: Release,
  asset: Asset,
  onOpenSheet: () -> Unit,
  onDownload: () -> Unit,
  onInstall: () -> Unit,
  onDismissBanner: () -> Unit,
) {
  val subtitle =
    when {
      state.downloadError -> stringResource(R.string.update_download_failed)
      state.installError -> stringResource(R.string.update_install_failed)
      state.installPermissionRequired -> stringResource(R.string.update_install_permission)
      state.awaitingApproval -> stringResource(R.string.update_approval_required)
      state.isInstalling -> stringResource(R.string.update_preparing)
      state.queued -> stringResource(R.string.update_download_waiting)
      state.isDownloading && state.progress >= 0f ->
        stringResource(R.string.update_downloading_progress, state.progress.toInt().coerceIn(0, 100))
      state.isDownloading -> stringResource(R.string.ui_downloading)
      state.selecting -> stringResource(R.string.update_checking_download)
      state.readyToInstall -> stringResource(R.string.update_ready_to_install)
      release.isCiBuild -> stringResource(R.string.update_beta_available)
      else -> stringResource(R.string.update_available)
    }

  val version =
    if (release.isCiBuild) {
      release.name.removePrefix("mpvRx ")
    } else {
      release.tagName.removePrefix("v")
    }
  val updateLabel =
    listOfNotNull(
      version.takeIf { it.isNotBlank() },
      asset.size.takeIf { it > 0L }?.let { VideoScanUtils.formatFileSize(it) },
    ).joinToString(separator = " • ")

  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .tvFocusHighlight(RoundedCornerShape(8.dp), clipToShape = false)
        .clickable(onClick = onOpenSheet),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(min = 68.dp)
          .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AppIcon(
        imageVector =
          if (state.readyToInstall) Icons.RoundedFilled.SystemUpdate else Icons.RoundedFilled.CloudDownload,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(24.dp),
      )

      Column(
        modifier = Modifier.weight(1f).themeTarget(ThemeColorRole.UpdateText),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = updateLabel,
          style = MaterialTheme.typography.titleMedium,
          color = themeComponentColor(ThemeColorRole.UpdateText, MaterialTheme.colorScheme.onSurface),
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color =
            if (state.downloadError || state.installError) {
              MaterialTheme.colorScheme.error
            } else {
              themeComponentColor(ThemeColorRole.UpdateText, MaterialTheme.colorScheme.onSurfaceVariant)
            },
          maxLines = 2,
        )
      }

      if (!state.isDownloading && !state.isInstalling && !state.selecting) {
        val actionLabel =
          when {
            state.downloadError -> R.string.ui_retry
            state.awaitingApproval -> R.string.update_confirm_install
            state.readyToInstall -> R.string.ui_install
            else -> R.string.update_action
          }
        val action =
          when {
            state.downloadError -> onDownload
            state.awaitingApproval -> onInstall
            state.readyToInstall -> onInstall
            else -> onOpenSheet
          }
        Button(
          onClick = action,
          modifier = Modifier.heightIn(min = 40.dp)
            .themeTarget(ThemeColorRole.UpdateActionText, ThemeColorRole.UpdateActionFill),
          colors = themeUpdateButtonColors(),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
          Text(stringResource(actionLabel))
        }
      }

      if (!state.isDownloading && !state.isInstalling) {
        IconButton(
          onClick = onDismissBanner,
          modifier = Modifier.size(40.dp),
        ) {
          AppIcon(
            imageVector = Icons.RoundedFilled.Close,
            contentDescription = stringResource(R.string.ui_close),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}
