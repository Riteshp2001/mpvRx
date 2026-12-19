/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.torrserver

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.data.torrserver.TorrServerClient
import app.gyrolet.mpvrx.domain.torrserver.TorrServerEndpoint
import app.gyrolet.mpvrx.domain.torrserver.TorrServerFileStat
import app.gyrolet.mpvrx.domain.torrserver.TorrServerTorrent
import app.gyrolet.mpvrx.preferences.TorrServerPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton
import app.gyrolet.mpvrx.ui.browser.LocalNavigationBarHeight
import app.gyrolet.mpvrx.ui.browser.components.BrowserTopBar
import app.gyrolet.mpvrx.ui.browser.components.BrowserTopBarActionButton
import app.gyrolet.mpvrx.ui.browser.states.EmptyState
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.wallpaperAwareBackgroundColor
import app.gyrolet.mpvrx.ui.utils.BottomOverlayAwareScreen
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.popSafely
import app.gyrolet.mpvrx.utils.media.MediaUtils
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import java.util.UUID

/**
 * Remote TorrServer screen: manages server endpoints, lists the torrents loaded on the selected
 * server, adds new magnets/.torrent links and streams files over HTTP with Basic auth.
 */
@Serializable
object TorrServerScreen : BottomOverlayAwareScreen {
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    val preferences = koinInject<TorrServerPreferences>()
    val client = koinInject<TorrServerClient>()
    val servers by preferences.servers.collectAsState()
    val selectedServerId by preferences.selectedServerId.collectAsState()
    val activeServer = servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()

    var torrents by remember { mutableStateOf<List<TorrServerTorrent>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var addLink by remember { mutableStateOf("") }
    var isAdding by remember { mutableStateOf(false) }
    var expandedHash by remember { mutableStateOf<String?>(null) }
    var serverDialogOpen by remember { mutableStateOf(false) }
    var serverBeingEdited by remember { mutableStateOf<TorrServerEndpoint?>(null) }
    val scope = rememberCoroutineScope()

    fun loadTorrents(
      endpoint: TorrServerEndpoint,
      showSpinner: Boolean = true,
    ) {
      scope.launch {
        if (showSpinner) isLoading = true
        errorMessage = null
        client
          .listTorrents(endpoint)
          .onSuccess { list ->
            torrents = list
            errorMessage = null
          }.onFailure { throwable ->
            torrents = emptyList()
            errorMessage =
              throwable.message?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.torrserver_connection_failed)
          }
        isLoading = false
      }
    }

    fun submitLink() {
      val endpoint = activeServer ?: return
      val link = addLink.trim()
      if (link.isEmpty() || isAdding) return
      scope.launch {
        isAdding = true
        errorMessage = null
        infoMessage = context.getString(R.string.torrserver_adding)
        client
          .addTorrent(endpoint, link)
          .onSuccess { added ->
            addLink = ""
            val hash = added?.hash.orEmpty()
            val ready =
              if (hash.isNotEmpty()) {
                client.awaitTorrentMetadata(endpoint, hash)
              } else {
                null
              }
            infoMessage =
              if (ready?.isMetadataReady == true) {
                null
              } else {
                context.getString(R.string.torrserver_metadata_pending)
              }
            loadTorrents(endpoint, showSpinner = false)
          }.onFailure { throwable ->
            infoMessage = null
            errorMessage =
              throwable.message?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.torrserver_add_failed)
          }
        isAdding = false
      }
    }

    fun playFile(
      endpoint: TorrServerEndpoint,
      torrent: TorrServerTorrent,
      file: TorrServerFileStat,
    ) {
      val title = file.displayName.ifBlank { torrent.displayTitle }
      MediaUtils.playFile(
        source = TorrServerClient.streamUrl(endpoint, torrent.hash, file.id),
        context = context,
        launchSource = "torrserver",
        title = title,
        headers = TorrServerClient.authHeaders(endpoint),
        posterUrl = torrent.poster.takeIf { it.isNotBlank() },
      )
    }

    LaunchedEffect(activeServer?.id) {
      expandedHash = null
      infoMessage = null
      errorMessage = null
      val endpoint = activeServer
      if (endpoint == null) {
        torrents = emptyList()
        isLoading = false
      } else {
        loadTorrents(endpoint)
      }
    }

    val navBarHeight = LocalNavigationBarHeight.current

    Scaffold(
      containerColor = wallpaperAwareBackgroundColor(),
      topBar = {
        BrowserTopBar(
          title = stringResource(R.string.torrserver_title),
          isInSelectionMode = false,
          selectedCount = 0,
          totalCount = torrents.size,
          onBackClick = { backstack.popSafely() },
          onCancelSelection = {},
          additionalActions = {
            if (activeServer != null) {
              BrowserTopBarActionButton(
                icon = Icons.RoundedFilled.Refresh,
                contentDescription = stringResource(R.string.torrserver_refresh),
                onClick = { activeServer?.let { loadTorrents(it) } },
              )
            }
            BrowserTopBarActionButton(
              icon = Icons.RoundedFilled.Add,
              contentDescription = stringResource(R.string.torrserver_add_server),
              onClick = {
                serverBeingEdited = null
                serverDialogOpen = true
              },
            )
          },
        )
      },
    ) { padding ->
      if (servers.isEmpty()) {
        EmptyState(
          icon = Icons.RoundedFilled.CloudDownload,
          title = stringResource(R.string.torrserver_no_servers_title),
          message = stringResource(R.string.torrserver_no_servers_message),
          modifier = Modifier.padding(padding),
          action = {
            Button(onClick = {
              serverBeingEdited = null
              serverDialogOpen = true
            }) {
              Icon(Icons.RoundedFilled.Add, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.torrserver_add_server))
            }
          },
        )
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize().padding(padding),
          contentPadding =
            PaddingValues(
              start = 16.dp,
              top = 12.dp,
              end = 16.dp,
              bottom = navBarHeight + 24.dp,
            ),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item(key = "torrserver_endpoint") {
            TorrServerEndpointCard(
              servers = servers,
              activeServer = activeServer,
              onSelect = { preferences.select(it.id) },
              onEdit = {
                serverBeingEdited = activeServer
                serverDialogOpen = true
              },
              onDelete = {
                activeServer?.let { preferences.remove(it.id) }
              },
            )
          }

          item(key = "torrserver_add_link") {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = addLink,
                onValueChange = { addLink = it },
                modifier = Modifier.weight(1f),
                enabled = !isAdding,
                singleLine = true,
                label = { Text(stringResource(R.string.torrserver_add_link_label)) },
              )
              Button(
                onClick = { submitLink() },
                enabled = addLink.isNotBlank() && !isAdding,
              ) {
                if (isAdding) {
                  CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                  Text(stringResource(R.string.torrserver_add_action))
                }
              }
            }
          }

          errorMessage?.let { message ->
            item(key = "torrserver_error") {
              Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
              )
            }
          }

          infoMessage?.let { message ->
            item(key = "torrserver_info") {
              Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }

          if (isLoading) {
            item(key = "torrserver_loading") {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                  text = stringResource(R.string.torrserver_loading),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          } else if (torrents.isEmpty() && errorMessage == null) {
            item(key = "torrserver_empty") {
              Text(
                text = stringResource(R.string.torrserver_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          items(
            items = torrents,
            key = { torrent -> torrent.hash.ifBlank { torrent.displayTitle } },
          ) { torrent ->
            TorrentCard(
              torrent = torrent,
              expanded = expandedHash == torrent.hash,
              onToggle = {
                val endpoint = activeServer
                when {
                  endpoint == null -> Unit
                  torrent.playableFiles.size == 1 -> playFile(endpoint, torrent, torrent.playableFiles.first())
                  torrent.playableFiles.isEmpty() -> loadTorrents(endpoint, showSpinner = false)
                  expandedHash == torrent.hash -> expandedHash = null
                  else -> expandedHash = torrent.hash
                }
              },
              onPlayFile = { file ->
                activeServer?.let { playFile(it, torrent, file) }
              },
              onRemove = {
                val endpoint = activeServer ?: return@TorrentCard
                scope.launch {
                  client
                    .removeTorrent(endpoint, torrent.hash)
                    .onSuccess { loadTorrents(endpoint, showSpinner = false) }
                    .onFailure { throwable ->
                      errorMessage =
                        throwable.message?.takeIf { it.isNotBlank() }
                          ?: context.getString(R.string.torrserver_unknown_error)
                    }
                }
              },
            )
          }
        }
      }
    }

    if (serverDialogOpen) {
      TorrServerDialog(
        server = serverBeingEdited,
        onDismiss = { serverDialogOpen = false },
        onSave = { endpoint -> preferences.upsert(endpoint) },
      )
    }
  }
}

@Composable
private fun TorrServerEndpointCard(
  servers: List<TorrServerEndpoint>,
  activeServer: TorrServerEndpoint?,
  onSelect: (TorrServerEndpoint) -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (servers.size > 1) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(servers, key = { it.id }) { server ->
            FilterChip(
              selected = server.id == activeServer?.id,
              onClick = { onSelect(server) },
              label = { Text(server.name) },
            )
          }
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = activeServer?.name.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = activeServer?.url.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(onClick = onEdit) {
          Icon(
            imageVector = Icons.RoundedFilled.Edit,
            contentDescription = stringResource(R.string.torrserver_edit),
          )
        }
        IconButton(onClick = onDelete) {
          Icon(
            imageVector = Icons.RoundedFilled.Delete,
            contentDescription = stringResource(R.string.torrserver_delete_server),
            tint = MaterialTheme.colorScheme.error,
          )
        }
      }
    }
  }
}

@Composable
private fun TorrentCard(
  torrent: TorrServerTorrent,
  expanded: Boolean,
  onToggle: () -> Unit,
  onPlayFile: (TorrServerFileStat) -> Unit,
  onRemove: () -> Unit,
) {
  val context = LocalContext.current
  Card(
    onClick = onToggle,
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = torrent.displayTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          val details =
            buildList {
              if (torrent.torrentSize > 0) {
                add(Formatter.formatShortFileSize(context, torrent.torrentSize))
              }
              if (torrent.playableFiles.isNotEmpty()) {
                add("${torrent.playableFiles.size} files")
              }
              if (torrent.totalPeers > 0 || torrent.connectedSeeders > 0) {
                add("${torrent.connectedSeeders}/${torrent.totalPeers} seeds/peers")
              }
            }.joinToString(" • ")
          if (details.isNotEmpty()) {
            Text(
              text = details,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (torrent.statString.isNotBlank() && !torrent.isMetadataReady) {
            Text(
              text = torrent.statString,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.tertiary,
            )
          }
        }
        IconButton(onClick = onRemove) {
          Icon(
            imageVector = Icons.RoundedFilled.Delete,
            contentDescription = stringResource(R.string.torrserver_remove),
            tint = MaterialTheme.colorScheme.error,
          )
        }
      }

      if (expanded) {
        if (torrent.playableFiles.isEmpty()) {
          Text(
            text = stringResource(R.string.torrserver_files_loading),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          torrent.playableFiles.forEach { file ->
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { onPlayFile(file) }
                  .padding(vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.RoundedFilled.PlayArrow,
                contentDescription = stringResource(R.string.torrserver_play_file, file.displayName),
                tint = MaterialTheme.colorScheme.primary,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = file.displayName,
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (file.length > 0) {
                  Text(
                    text = Formatter.formatShortFileSize(context, file.length),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun TorrServerDialog(
  server: TorrServerEndpoint?,
  onDismiss: () -> Unit,
  onSave: (TorrServerEndpoint) -> Unit,
) {
  val client = koinInject<TorrServerClient>()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var name by remember(server?.id) { mutableStateOf(server?.name.orEmpty()) }
  var url by remember(server?.id) { mutableStateOf(server?.url.orEmpty()) }
  var username by remember(server?.id) { mutableStateOf(server?.username.orEmpty()) }
  var password by remember(server?.id) { mutableStateOf(server?.password.orEmpty()) }
  var isTesting by remember { mutableStateOf(false) }
  var testMessage by remember { mutableStateOf<String?>(null) }
  var testPassed by remember { mutableStateOf<Boolean?>(null) }

  fun draftEndpoint(): TorrServerEndpoint {
    val normalizedUrl = TorrServerClient.normalizeBaseUrl(url)
    val fallbackName =
      normalizedUrl
        .removePrefix("http://")
        .removePrefix("https://")
        .trimEnd('/')
    return TorrServerEndpoint(
      id = server?.id ?: UUID.randomUUID().toString(),
      name = name.trim().ifBlank { fallbackName },
      url = normalizedUrl,
      username = username.trim(),
      password = password,
    )
  }

  AppAlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        stringResource(
          if (server == null) R.string.torrserver_add_server else R.string.torrserver_edit_server,
        ),
      )
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          modifier = Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.torrserver_server_name)) },
          singleLine = true,
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          modifier = Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.torrserver_server_url)) },
          placeholder = { Text("http://192.168.1.10:8090") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          modifier = Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.torrserver_username)) },
          singleLine = true,
        )
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          modifier = Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.torrserver_password)) },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        TextButton(
          onClick = {
            if (isTesting || url.isBlank()) return@TextButton
            isTesting = true
            testMessage = null
            testPassed = null
            scope.launch {
              client
                .echo(draftEndpoint())
                .onSuccess { version ->
                  testMessage =
                    context.getString(
                      R.string.torrserver_test_ok,
                      version.ifBlank { "?" },
                    )
                  testPassed = true
                }.onFailure { throwable ->
                  testMessage =
                    context.getString(
                      R.string.torrserver_test_failed,
                      throwable.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.torrserver_unknown_error),
                    )
                  testPassed = false
                }
              isTesting = false
            }
          },
          enabled = url.isNotBlank() && !isTesting,
        ) {
          Text(
            stringResource(
              if (isTesting) R.string.torrserver_testing else R.string.torrserver_test,
            ),
          )
        }
        testMessage?.let { message ->
          Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color =
              if (testPassed == true) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.error
              },
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(draftEndpoint())
          onDismiss()
        },
        enabled = url.isNotBlank(),
      ) {
        Text(stringResource(R.string.torrserver_save))
      }
    },
    dismissButton = {
      AppDialogTextButton(onClick = onDismiss) {
        Text(stringResource(R.string.generic_cancel))
      }
    },
  )
}
