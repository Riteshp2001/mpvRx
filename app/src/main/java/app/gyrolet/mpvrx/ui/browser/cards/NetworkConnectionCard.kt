/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.network.NetworkConnection
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenu
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenuItem
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons

@Composable
fun NetworkConnectionCard(
  connection: NetworkConnection,
  onConnect: (NetworkConnection) -> Unit,
  onDisconnect: (NetworkConnection) -> Unit,
  onEdit: (NetworkConnection) -> Unit,
  onDelete: (NetworkConnection) -> Unit,
  onBrowse: (NetworkConnection) -> Unit,
  onAutoConnectChange: (NetworkConnection, Boolean) -> Unit,
  modifier: Modifier = Modifier,
  isConnected: Boolean = false,
  isConnecting: Boolean = false,
  error: String? = null,
) {
  var showOptions by remember { mutableStateOf(false) }
  val status =
    when {
      isConnecting -> R.string.ui_connecting
      isConnected -> R.string.network_server_connected
      error != null -> R.string.network_server_connection_error
      else -> R.string.network_server_disconnected
    }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
          Icon(
            imageVector = Icons.RoundedFilled.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(10.dp).size(20.dp),
          )
        }
        Column(Modifier.weight(1f)) {
          Text(
            connection.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            "${connection.protocol.displayName} · ${connection.host}:${connection.port}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Box {
          IconButton(onClick = { showOptions = true }) {
            Icon(Icons.RoundedFilled.MoreVert, contentDescription = stringResource(R.string.network_server_actions))
          }
          val menuSize = if (isConnected) 4 else 3
          AppDropdownMenu(showOptions, onDismissRequest = { showOptions = false }) {
            AppDropdownMenuItem(
              text = { Text(stringResource(R.string.ui_edit)) },
              index = 0,
              itemCount = menuSize,
              onClick = {
                showOptions = false
                onEdit(connection)
              },
            )
            AppDropdownMenuItem(
              text = { Text(stringResource(R.string.ui_connect_automatically_on_app_launch)) },
              trailingIcon = { Checkbox(checked = connection.autoConnect, onCheckedChange = null) },
              selected = connection.autoConnect,
              index = 1,
              itemCount = menuSize,
              onClick = {
                showOptions = false
                onAutoConnectChange(connection, !connection.autoConnect)
              },
            )
            if (isConnected) {
              AppDropdownMenuItem(
                text = { Text(stringResource(R.string.ui_disconnect)) },
                index = 2,
                itemCount = menuSize,
                onClick = {
                  showOptions = false
                  onDisconnect(connection)
                },
              )
            }
            AppDropdownMenuItem(
              text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
              index = menuSize - 1,
              itemCount = menuSize,
              onClick = {
                showOptions = false
                onDelete(connection)
              },
            )
          }
        }
      }
      if (connection.path != "/" && connection.path.isNotBlank()) {
        Text(
          connection.path,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (error != null) {
        Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3)
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          stringResource(status),
          modifier = Modifier.weight(1f),
          style = MaterialTheme.typography.labelMedium,
          color =
            when {
              isConnected -> MaterialTheme.colorScheme.primary
              error != null -> MaterialTheme.colorScheme.error
              else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        FilledTonalButton(
          onClick = { if (isConnected) onBrowse(connection) else onConnect(connection) },
          enabled = !isConnecting,
        ) {
          if (isConnecting) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
          } else {
            Text(stringResource(if (isConnected) R.string.ui_browse else R.string.ui_connect))
          }
        }
      }
    }
  }
}
