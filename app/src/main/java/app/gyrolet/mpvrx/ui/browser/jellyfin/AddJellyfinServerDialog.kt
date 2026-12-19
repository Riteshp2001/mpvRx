/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.data.jellyfin.DiscoveredJellyfinServer
import app.gyrolet.mpvrx.data.jellyfin.JellyfinDiscoveryState
import app.gyrolet.mpvrx.data.jellyfin.JellyfinServerDiscovery
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinAuthMode
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.ui.browser.dialogs.SharedAddServerDialog
import app.gyrolet.mpvrx.ui.browser.dialogs.SharedManageServersDialog
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddJellyfinServerDialog(
  isOpen: Boolean,
  isLoading: Boolean,
  errorMessage: String?,
  initialServer: JellyfinServer? = null,
  onDismiss: () -> Unit,
  onConnect: (
    serverUrl: String,
    serverName: String,
    authMode: JellyfinAuthMode,
    username: String,
    password: String,
    token: String,
  ) -> Unit,
) {
  if (!isOpen) return

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val discovery = remember(context) { JellyfinServerDiscovery(context) }

  var serverUrl by remember(initialServer) { mutableStateOf(initialServer?.serverUrl ?: "") }
  var serverName by remember(initialServer) { mutableStateOf(initialServer?.name ?: "") }
  var authMode by remember(initialServer) { mutableStateOf(JellyfinAuthMode.CREDENTIALS) }
  var username by remember(initialServer) { mutableStateOf(initialServer?.username ?: "") }
  var password by remember(initialServer) { mutableStateOf("") }
  var token by remember(initialServer) { mutableStateOf("") }
  var scanRequest by remember(initialServer) { mutableIntStateOf(if (initialServer == null) 1 else 0) }
  var discoveryState by remember(initialServer) { mutableStateOf(JellyfinDiscoveryState()) }

  LaunchedEffect(discovery, lifecycleOwner, scanRequest) {
    if (scanRequest == 0) return@LaunchedEffect
    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      discoveryState = discoveryState.copy(isScanning = true, unavailable = false)
      try {
        discovery.discover().collect { state ->
          discoveryState = state
        }
      } finally {
        discoveryState = discoveryState.copy(isScanning = false)
      }
    }
  }

  val canConnect =
    serverUrl.isNotBlank() &&
      when (authMode) {
        JellyfinAuthMode.CREDENTIALS -> username.isNotBlank()
        JellyfinAuthMode.TOKEN -> token.isNotBlank()
      }

  SharedAddServerDialog(
    isOpen = isOpen,
    isLoading = isLoading,
    errorMessage = errorMessage,
    title = if (initialServer == null) "Add Jellyfin Server" else "Edit Jellyfin Server",
    subtitle = "Enter your server address and account details",
    serverUrl = serverUrl,
    onServerUrlChange = { serverUrl = it },
    serverUrlPlaceholder = "jellyfin.example.com or 192.168.1.100:8096",
    serverName = serverName,
    onServerNameChange = { serverName = it },
    serverNamePlaceholder = "Home Server",
    isTokenAuth = authMode == JellyfinAuthMode.TOKEN,
    onAuthModeChange = { isToken ->
      authMode = if (isToken) JellyfinAuthMode.TOKEN else JellyfinAuthMode.CREDENTIALS
    },
    username = username,
    onUsernameChange = { username = it },
    password = password,
    onPasswordChange = { password = it },
    token = token,
    onTokenChange = { token = it },
    tokenLabel = "API Key / Access Token",
    tokenPlaceholder = "Paste token from Jellyfin dashboard",
    tokenSupportingText = "Dashboard > Advanced > API Keys",
    usernameInTokenMode = false,
    canConnect = canConnect,
    onDismiss = onDismiss,
    onSubmit = {
      val trimmedUrl = serverUrl.trim()
      onConnect(
        trimmedUrl,
        serverName.trim().ifBlank { "Jellyfin" },
        authMode,
        username.trim(),
        password,
        token.trim(),
      )
    },
    headerIcon = {
      Icon(
        imageVector = Icons.RoundedFilled.BringYourOwnIp,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(28.dp),
      )
    },
    serverDiscoveryContent = {
      JellyfinDiscoverySection(
        state = discoveryState,
        hasScanned = scanRequest > 0,
        selectedAddress = serverUrl.trim().trimEnd('/'),
        enabled = !isLoading,
        onScanClick = { scanRequest++ },
        onSelectServer = { server ->
          serverUrl = server.address
          serverName = server.name
        },
      )
    },
  )
}

@Composable
private fun JellyfinDiscoverySection(
  state: JellyfinDiscoveryState,
  hasScanned: Boolean,
  selectedAddress: String,
  enabled: Boolean,
  onScanClick: () -> Unit,
  onSelectServer: (DiscoveredJellyfinServer) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = stringResource(R.string.jellyfin_discovery_title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      TextButton(
        onClick = onScanClick,
        enabled = enabled && !state.isScanning,
      ) {
        if (state.isScanning) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.jellyfin_discovery_scanning))
        } else {
          Icon(
            imageVector = Icons.RoundedFilled.Refresh,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.jellyfin_discovery_scan))
        }
      }
    }

    if (state.servers.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        state.servers.forEach { server ->
          val isSelected = selectedAddress.equals(server.address.trimEnd('/'), ignoreCase = true)
          Surface(
            shape = RoundedCornerShape(14.dp),
            color =
              if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceContainer
              },
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .semantics { selected = isSelected }
                .clickable(enabled = enabled) { onSelectServer(server) },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = if (isSelected) Icons.RoundedFilled.Check else Icons.RoundedFilled.Jellyfin,
                contentDescription = null,
                tint =
                  if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                  } else {
                    MaterialTheme.colorScheme.primary
                  },
                modifier = Modifier.size(20.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = server.name,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                  color =
                    if (isSelected) {
                      MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                      MaterialTheme.colorScheme.onSurface
                    },
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = server.address,
                  style = MaterialTheme.typography.bodySmall,
                  color =
                    if (isSelected) {
                      MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    } else if (state.unavailable) {
      Text(
        text = stringResource(R.string.jellyfin_discovery_unavailable),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else if (hasScanned && !state.isScanning) {
      Text(
        text = stringResource(R.string.jellyfin_discovery_none_found),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageJellyfinServersDialog(
  isOpen: Boolean,
  servers: List<JellyfinServer>,
  activeServer: JellyfinServer?,
  onDismiss: () -> Unit,
  onSelectServer: (JellyfinServer) -> Unit,
  onDeleteServer: (JellyfinServer) -> Unit,
  onAddServerClick: () -> Unit,
) {
  SharedManageServersDialog(
    isOpen = isOpen,
    title = "Jellyfin Servers",
    servers = servers,
    activeServerId = activeServer?.id,
    getServerId = { it.id },
    getServerName = { it.name },
    getServerUrl = { it.serverUrl },
    getServerSubtitle = { server ->
      if (server.username.isNotBlank()) server.username else null
    },
    onDismiss = onDismiss,
    onSelectServer = onSelectServer,
    onDeleteServer = onDeleteServer,
    onAddServerClick = onAddServerClick,
  )
}
