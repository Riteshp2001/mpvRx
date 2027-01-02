/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.network.NetworkFile
import app.gyrolet.mpvrx.domain.network.NetworkPath
import app.gyrolet.mpvrx.presentation.components.AppPickerSheet
import app.gyrolet.mpvrx.ui.browser.networkstreaming.NetworkBrowserViewModel
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.connectedShape
import androidx.compose.runtime.collectAsState as composeCollectAsState

/**
 * Picks a sidecar from the same saved network connection as the playing video.
 *
 * Together with the local file picker this gives two ways to add a sidecar: pick it from
 * the device, or browse the video's own folder on SMB/FTP/SFTP/WebDAV/DLNA. The selected
 * file is returned with its connection id so the caller can register a proxy stream.
 */
@Composable
internal fun NetworkTrackPickerSheet(
  connectionId: Long,
  initialPath: String,
  allowedExtensions: List<String>,
  title: String,
  onDismissRequest: () -> Unit,
  onFileSelected: (NetworkFile, Long) -> Unit,
  onSystemPickerRequest: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  var currentPath by rememberSaveable(connectionId, initialPath) {
    mutableStateOf(NetworkPath.from(initialPath).value)
  }
  val normalizedPath = NetworkPath.from(currentPath)
  val parentPath =
    remember(normalizedPath) {
      if (normalizedPath.isRoot) {
        null
      } else {
        NetworkPath.from(normalizedPath.segments.dropLast(1).joinToString("/")).value
      }
    }

  val viewModel: NetworkBrowserViewModel =
    viewModel(
      key = "NetworkTrackPicker_${connectionId}_$currentPath",
      factory =
        NetworkBrowserViewModel.factory(
          context.applicationContext as Application,
          connectionId,
          currentPath,
        ),
    )
  val files by viewModel.files.composeCollectAsState()
  val connection by viewModel.connection.composeCollectAsState()
  val isLoading by viewModel.isLoading.composeCollectAsState()
  val error by viewModel.error.composeCollectAsState()

  LaunchedEffect(viewModel) { viewModel.loadFiles() }

  BackHandler(enabled = parentPath != null) {
    if (parentPath != null) {
      currentPath = parentPath
    } else {
      onDismissRequest()
    }
  }

  val extensions = remember(allowedExtensions) { allowedExtensions.map { it.lowercase() }.toSet() }
  val entries =
    remember(files) {
      files
        .filter { file -> file.isDirectory || file.name.substringAfterLast('.').lowercase() in extensions }
        .sortedWith(compareByDescending<NetworkFile> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

  AppPickerSheet(
    onDismissRequest = onDismissRequest,
    title = title,
    subtitle = connection?.name?.let { "$it  ·  ${normalizedPath.value}" } ?: normalizedPath.value,
    scrollContent = false,
    fixedHeight = true,
    contentTopPadding = 0.dp,
    headerActions = {
      NavIconButton(
        icon = Icons.RoundedFilled.ArrowBack,
        label = stringResource(R.string.generic_back),
        enabled = parentPath != null,
      ) {
        parentPath?.let { currentPath = it }
      }
      NavIconButton(icon = Icons.RoundedFilled.Home, label = stringResource(R.string.generic_home)) {
        currentPath = NetworkPath.ROOT.value
      }
      if (onSystemPickerRequest != null) {
        NavIconButton(
          icon = Icons.RoundedFilled.DriveFolderUpload,
          label = stringResource(R.string.ui_system_picker),
        ) {
          onDismissRequest()
          onSystemPickerRequest()
        }
      }
    },
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      if (isLoading && entries.isEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          horizontalArrangement = Arrangement.Center,
        ) {
          CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
      }
      if (error != null && entries.isEmpty()) {
        Text(
          text = error.orEmpty(),
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(16.dp),
        )
      }
      if (!isLoading && error == null && entries.isEmpty()) {
        Text(
          text = stringResource(R.string.ui_no_folders_or_supported_files),
          color = MaterialTheme.colorScheme.outline,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(16.dp),
        )
      }
      LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
      ) {
        itemsIndexed(entries, key = { _, entry -> entry.path }) { index, entry ->
          val shape = connectedShape(index, entries.size, ConnectedLayout.Vertical)
          Surface(
            shape = shape,
            color = playerSheetSelectionColor(false),
            border = playerSheetBorder(false),
            modifier =
              Modifier.fillMaxWidth().clip(shape).clickable {
                if (entry.isDirectory) {
                  currentPath = entry.path
                } else {
                  onFileSelected(entry, connectionId)
                }
              },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector =
                  if (entry.isDirectory) Icons.RoundedFilled.Folder else Icons.RoundedFilled.InsertDriveFile,
                contentDescription = null,
                tint =
                  if (entry.isDirectory) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.secondary
                  },
                modifier = Modifier.size(28.dp),
              )
              Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).basicMarquee(),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NavIconButton(
  icon: AppIcon,
  label: String,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  FilledTonalIconButton(
    onClick = onClick,
    enabled = enabled,
    colors =
      IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ),
  ) {
    Icon(icon, contentDescription = label)
  }
}
