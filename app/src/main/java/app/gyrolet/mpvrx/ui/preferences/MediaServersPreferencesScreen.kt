/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.audiobookshelf.AudiobookshelfServer
import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.domain.navidrome.NavidromeServer
import app.gyrolet.mpvrx.domain.seerr.JellyseerrUser
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.presentation.components.RemoteImage
import app.gyrolet.mpvrx.ui.browser.audiobooks.AddAudiobookshelfServerDialog
import app.gyrolet.mpvrx.ui.browser.audiobooks.AudiobookshelfViewModel
import app.gyrolet.mpvrx.ui.browser.jellyfin.AddJellyfinServerDialog
import app.gyrolet.mpvrx.ui.browser.jellyfin.JellyfinViewModel
import app.gyrolet.mpvrx.ui.browser.jellyfin.seerr.SeerrConnectionDialog
import app.gyrolet.mpvrx.ui.browser.jellyfin.seerr.SeerrViewModel
import app.gyrolet.mpvrx.ui.browser.navidrome.AddNavidromeServerDialog
import app.gyrolet.mpvrx.ui.browser.navidrome.NavidromeViewModel
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.popSafely
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenu as DropdownMenu
import app.gyrolet.mpvrx.presentation.components.AppDropdownMenuItem as DropdownMenuItem
import app.gyrolet.mpvrx.ui.preferences.components.AppPreference as Preference

@Serializable
object MediaServersPreferencesScreen : ScrollableSettingsScreen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val appearancePreferences = koinInject<AppearancePreferences>()

    val jellyfinViewModel: JellyfinViewModel =
      viewModel(factory = JellyfinViewModel.factory(context.applicationContext as Application))
    val jellyfinUiState by jellyfinViewModel.uiState.collectAsStateWithLifecycle()

    val seerrViewModel: SeerrViewModel =
      viewModel(factory = SeerrViewModel.factory(context.applicationContext as Application))
    val seerrUiState by seerrViewModel.uiState.collectAsStateWithLifecycle()

    val navidromeViewModel: NavidromeViewModel =
      viewModel(factory = NavidromeViewModel.factory(context.applicationContext as Application))
    val navidromeUiState by navidromeViewModel.uiState.collectAsStateWithLifecycle()

    val audiobookshelfViewModel: AudiobookshelfViewModel =
      viewModel(factory = AudiobookshelfViewModel.factory(context.applicationContext as Application))
    val audiobookshelfUiState by audiobookshelfViewModel.uiState.collectAsStateWithLifecycle()

    var isAddServerOpen by remember { mutableStateOf(false) }
    var serverToReauth by remember { mutableStateOf<JellyfinServer?>(null) }
    var isSeerrConnectionDialogOpen by remember { mutableStateOf(false) }
    var isAddNavidromeServerOpen by remember { mutableStateOf(false) }
    var navidromeServerToEdit by remember { mutableStateOf<NavidromeServer?>(null) }
    var isAddAudiobookshelfServerOpen by remember { mutableStateOf(false) }
    var audiobookshelfServerToEdit by remember { mutableStateOf<AudiobookshelfServer?>(null) }

    Scaffold(
      topBar = {
        SettingsTopAppBar(
          title = stringResource(R.string.pref_media_servers_title),
          onBack = { backStack.popSafely() },
        )
      },
    ) { padding ->
      ProvideExpressivePreferenceLocals(horizontalSpacing = 24.dp) {
        val (settingsListState, settingsHighlight) =
          rememberSettingsSearchList(MediaServersPreferencesScreen, MaterialTheme.colorScheme.primary)

        LazyColumn(
          state = settingsListState,
          contentPadding = settingsContentPadding(),
          modifier =
            Modifier
              .fillMaxSize()
              .settingsScaffoldPadding(padding)
              .then(settingsHighlight),
        ) {
          // --- JELLYFIN SECTION ---
          item {
            PreferenceSectionHeader(
              position = PreferenceSectionPosition.First,
              title = stringResource(R.string.pref_jellyfin_title),
              modifier = Modifier.settingsSearchTarget(R.string.pref_media_servers_title),
            )
          }

          item {
            PreferenceCard {
              if (jellyfinUiState.servers.isEmpty()) {
                ConnectMediaServerRow(
                  modifier = Modifier.settingsSearchTarget(R.string.pref_jellyfin_server_management),
                  title = stringResource(R.string.pref_jellyfin_add_server),
                  summary = stringResource(R.string.pref_jellyfin_add_server_desc),
                  iconRes = R.drawable.ic_jellyfin,
                  onClick = {
                    serverToReauth = null
                    isAddServerOpen = true
                  },
                )
              } else {
                jellyfinUiState.servers.forEachIndexed { index, server ->
                  if (index > 0) {
                    PreferenceDivider()
                  }
                  val isActive = server.id == jellyfinUiState.activeServer?.id
                  ServerPreferenceItem(
                    modifier =
                      if (index ==
                        0
                      ) {
                        Modifier.settingsSearchTarget(R.string.pref_jellyfin_server_management)
                      } else {
                        Modifier
                      },
                    title = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Text(
                          text = server.name,
                          style = MaterialTheme.typography.titleMedium,
                          fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        if (isActive) {
                          Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary,
                          ) {
                            Text(
                              text = stringResource(R.string.pref_server_active),
                              style = MaterialTheme.typography.labelSmall,
                              color = MaterialTheme.colorScheme.onPrimary,
                              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                          }
                        }
                      }
                    },
                    summary = {
                      Text(
                        text =
                          if (server.username.isNotBlank()) {
                            "${server.username} • ${server.serverUrl}"
                          } else {
                            server.serverUrl
                          },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    icon = {
                      JellyfinServerAvatar(
                        server = server,
                        isActive = isActive,
                      )
                    },
                    trailing = {
                      var menuExpanded by remember { mutableStateOf(false) }
                      Box {
                        IconButton(onClick = { menuExpanded = true }) {
                          Icon(
                            imageVector = Icons.RoundedFilled.MoreVert,
                            contentDescription = stringResource(R.string.pref_server_more_options),
                          )
                        }
                        DropdownMenu(
                          expanded = menuExpanded,
                          onDismissRequest = { menuExpanded = false },
                        ) {
                          if (!isActive) {
                            DropdownMenuItem(
                              text = { Text(stringResource(R.string.pref_server_set_active)) },
                              leadingIcon = {
                                Icon(
                                  imageVector = Icons.RoundedFilled.Check,
                                  contentDescription = null,
                                )
                              },
                              onClick = {
                                menuExpanded = false
                                jellyfinViewModel.selectServer(server)
                              },
                              index = 0,
                              itemCount = if (isActive) 2 else 3,
                            )
                          }
                          DropdownMenuItem(
                            text = { Text(stringResource(R.string.ui_edit)) },
                            leadingIcon = {
                              Icon(
                                imageVector = Icons.RoundedFilled.Edit,
                                contentDescription = null,
                              )
                            },
                            onClick = {
                              menuExpanded = false
                              serverToReauth = server
                              isAddServerOpen = true
                            },
                            index = if (isActive) 0 else 1,
                            itemCount = if (isActive) 2 else 3,
                          )
                          DropdownMenuItem(
                            text = {
                              Text(
                                text = stringResource(R.string.ui_disconnect),
                                color = MaterialTheme.colorScheme.error,
                              )
                            },
                            leadingIcon = {
                              Icon(
                                imageVector = Icons.RoundedFilled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                              )
                            },
                            onClick = {
                              menuExpanded = false
                              jellyfinViewModel.deleteServer(server)
                            },
                            index = if (isActive) 1 else 2,
                            itemCount = if (isActive) 2 else 3,
                          )
                        }
                      }
                    },
                    onClick = {
                      if (!isActive) {
                        jellyfinViewModel.selectServer(server)
                      }
                    },
                  )
                }

                PreferenceDivider()
                ExpressivePreferenceItem {
                  Preference(
                    title = { Text(stringResource(R.string.pref_jellyfin_add_another_server)) },
                    summary = {
                      Text(
                        text = stringResource(R.string.pref_jellyfin_add_another_server_desc),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    },
                    icon = {
                      Icon(
                        imageVector = Icons.RoundedFilled.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                      )
                    },
                    onClick = {
                      serverToReauth = null
                      isAddServerOpen = true
                    },
                  )
                }
              }
            }
          }

          if (jellyfinUiState.servers.isNotEmpty()) {
            item {
              Column(modifier = Modifier.fillMaxWidth()) {
                JellyfinHomeLayoutPreferences(appearancePreferences)
              }
            }
          }

          // --- SEERR SECTION ---
          item {
            PreferenceSectionHeader(
              position = PreferenceSectionPosition.Middle,
              title = stringResource(R.string.pref_seerr_title),
            )
          }

          item {
            PreferenceCard {
              if (seerrUiState.isConnected) {
                val userText =
                  seerrUiState.currentUser?.displayName
                    ?: seerrUiState.currentUser?.username
                    ?: seerrUiState.currentUser?.email
                    ?: "Connected"
                ServerPreferenceItem(
                  modifier = Modifier.settingsSearchTarget(R.string.pref_seerr_server_management),
                  title = {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Text(
                        text = userText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary,
                      ) {
                        Text(
                          text = stringResource(R.string.pref_server_active),
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onPrimary,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                      }
                    }
                  },
                  summary = {
                    Text(
                      text = seerrUiState.serverUrl,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  icon = {
                    SeerrServerAvatar(
                      currentUser = seerrUiState.currentUser,
                      serverUrl = seerrUiState.serverUrl,
                    )
                  },
                  trailing = {
                    var menuExpanded by remember { mutableStateOf(false) }
                    Box {
                      IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                          imageVector = Icons.RoundedFilled.MoreVert,
                          contentDescription = stringResource(R.string.pref_server_more_options),
                        )
                      }
                      DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                      ) {
                        DropdownMenuItem(
                          text = { Text(stringResource(R.string.ui_edit)) },
                          leadingIcon = {
                            Icon(
                              imageVector = Icons.RoundedFilled.Edit,
                              contentDescription = null,
                            )
                          },
                          onClick = {
                            menuExpanded = false
                            isSeerrConnectionDialogOpen = true
                          },
                          index = 0,
                          itemCount = 2,
                        )
                        DropdownMenuItem(
                          text = {
                            Text(
                              text = stringResource(R.string.ui_disconnect),
                              color = MaterialTheme.colorScheme.error,
                            )
                          },
                          leadingIcon = {
                            Icon(
                              imageVector = Icons.RoundedFilled.Delete,
                              contentDescription = null,
                              tint = MaterialTheme.colorScheme.error,
                            )
                          },
                          onClick = {
                            menuExpanded = false
                            seerrViewModel.disconnect()
                          },
                          index = 1,
                          itemCount = 2,
                        )
                      }
                    }
                  },
                  onClick = { isSeerrConnectionDialogOpen = true },
                )
              } else {
                ConnectMediaServerRow(
                  modifier = Modifier.settingsSearchTarget(R.string.pref_seerr_server_management),
                  title = stringResource(R.string.pref_seerr_add_server),
                  summary = stringResource(R.string.pref_seerr_add_server_desc),
                  iconRes = R.drawable.ic_seerr_logo,
                  onClick = { isSeerrConnectionDialogOpen = true },
                )
              }
            }
          }

          // --- NAVIDROME SECTION ---
          item {
            PreferenceSectionHeader(
              position = PreferenceSectionPosition.Middle,
              title = stringResource(R.string.pref_navidrome_title),
            )
          }

          item {
            PreferenceCard {
              if (navidromeUiState.servers.isEmpty()) {
                ConnectMediaServerRow(
                  modifier = Modifier.settingsSearchTarget(R.string.pref_navidrome_title),
                  title = stringResource(R.string.pref_navidrome_add_server),
                  summary = stringResource(R.string.pref_navidrome_add_server_desc),
                  iconRes = R.drawable.ic_navidrome,
                  onClick = {
                    navidromeServerToEdit = null
                    isAddNavidromeServerOpen = true
                  },
                )
              } else {
                navidromeUiState.servers.forEachIndexed { index, server ->
                  if (index > 0) {
                    PreferenceDivider()
                  }
                  val isActive = server.id == navidromeUiState.activeServer?.id
                  ServerPreferenceItem(
                    modifier =
                      if (index ==
                        0
                      ) {
                        Modifier.settingsSearchTarget(R.string.pref_navidrome_title)
                      } else {
                        Modifier
                      },
                    title = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Text(
                          text = server.name,
                          style = MaterialTheme.typography.titleMedium,
                          fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        if (isActive) {
                          Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary,
                          ) {
                            Text(
                              text = stringResource(R.string.pref_server_active),
                              style = MaterialTheme.typography.labelSmall,
                              color = MaterialTheme.colorScheme.onPrimary,
                              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                          }
                        }
                      }
                    },
                    summary = {
                      Text(
                        text =
                          if (server.username.isNotBlank()) {
                            "${server.username} • ${server.serverUrl}"
                          } else {
                            server.serverUrl
                          },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    icon = {
                      NavidromeServerAvatar(
                        server = server,
                        isActive = isActive,
                      )
                    },
                    trailing = {
                      var menuExpanded by remember { mutableStateOf(false) }
                      Box {
                        IconButton(onClick = { menuExpanded = true }) {
                          Icon(
                            imageVector = Icons.RoundedFilled.MoreVert,
                            contentDescription = stringResource(R.string.pref_server_more_options),
                          )
                        }
                        DropdownMenu(
                          expanded = menuExpanded,
                          onDismissRequest = { menuExpanded = false },
                        ) {
                          if (!isActive) {
                            DropdownMenuItem(
                              text = { Text(stringResource(R.string.pref_server_set_active)) },
                              leadingIcon = {
                                Icon(
                                  imageVector = Icons.RoundedFilled.Check,
                                  contentDescription = null,
                                )
                              },
                              onClick = {
                                menuExpanded = false
                                navidromeViewModel.selectServer(server)
                              },
                              index = 0,
                              itemCount = if (isActive) 2 else 3,
                            )
                          }
                          DropdownMenuItem(
                            text = { Text(stringResource(R.string.ui_edit)) },
                            leadingIcon = {
                              Icon(
                                imageVector = Icons.RoundedFilled.Edit,
                                contentDescription = null,
                              )
                            },
                            onClick = {
                              menuExpanded = false
                              navidromeServerToEdit = server
                              isAddNavidromeServerOpen = true
                            },
                            index = if (isActive) 0 else 1,
                            itemCount = if (isActive) 2 else 3,
                          )
                          DropdownMenuItem(
                            text = {
                              Text(
                                text = stringResource(R.string.delete),
                                color = MaterialTheme.colorScheme.error,
                              )
                            },
                            leadingIcon = {
                              Icon(
                                imageVector = Icons.RoundedFilled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                              )
                            },
                            onClick = {
                              menuExpanded = false
                              navidromeViewModel.deleteServer(server)
                            },
                            index = if (isActive) 1 else 2,
                            itemCount = if (isActive) 2 else 3,
                          )
                        }
                      }
                    },
                    onClick = {
                      navidromeServerToEdit = server
                      isAddNavidromeServerOpen = true
                    },
                  )
                }

                PreferenceDivider()

                ExpressivePreferenceItem {
                  Preference(
                    modifier = Modifier.settingsSearchTarget(R.string.pref_navidrome_title),
                    title = { Text(stringResource(R.string.pref_navidrome_add_another_server)) },
                    summary = {
                      Text(
                        text = stringResource(R.string.pref_navidrome_add_another_server_desc),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    },
                    icon = {
                      Icon(
                        imageVector = Icons.RoundedFilled.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                      )
                    },
                    onClick = {
                      navidromeServerToEdit = null
                      isAddNavidromeServerOpen = true
                    },
                  )
                }
              }
            }
          }

          // --- AUDIOBOOKSHELF SECTION ---
          item {
            PreferenceSectionHeader(
              position = PreferenceSectionPosition.Last,
              title = stringResource(R.string.pref_audiobookshelf_title),
            )
          }

          item {
            PreferenceCard {
              if (audiobookshelfUiState.servers.isEmpty()) {
                ConnectMediaServerRow(
                  modifier = Modifier.settingsSearchTarget(R.string.pref_audiobookshelf_title),
                  title = stringResource(R.string.pref_audiobookshelf_add_server),
                  summary = stringResource(R.string.pref_audiobookshelf_add_server_desc),
                  iconRes = R.drawable.ic_audiobookshelf,
                  onClick = {
                    audiobookshelfServerToEdit = null
                    isAddAudiobookshelfServerOpen = true
                  },
                )
              } else {
                audiobookshelfUiState.servers.forEachIndexed { index, server ->
                  if (index > 0) {
                    PreferenceDivider()
                  }
                  val isActive = server.id == audiobookshelfUiState.activeServer?.id
                  ServerPreferenceItem(
                    modifier =
                      if (index ==
                        0
                      ) {
                        Modifier.settingsSearchTarget(R.string.pref_audiobookshelf_title)
                      } else {
                        Modifier
                      },
                    title = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Text(
                          text = server.name,
                          style = MaterialTheme.typography.titleMedium,
                          fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        if (isActive) {
                          Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary,
                          ) {
                            Text(
                              text = stringResource(R.string.pref_server_active),
                              style = MaterialTheme.typography.labelSmall,
                              color = MaterialTheme.colorScheme.onPrimary,
                              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                          }
                        }
                      }
                    },
                    summary = {
                      Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        if (server.username.isNotBlank()) {
                          Text(
                            text = server.username,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                        Text(
                          text = server.serverUrl,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    },
                    icon = {
                      AudiobookshelfServerAvatar(
                        server = server,
                        isActive = isActive,
                      )
                    },
                    trailing = {
                      var menuExpanded by remember { mutableStateOf(false) }
                      Box {
                        IconButton(onClick = { menuExpanded = true }) {
                          Icon(
                            imageVector = Icons.RoundedFilled.MoreVert,
                            contentDescription = stringResource(R.string.pref_server_more_options),
                          )
                        }
                        DropdownMenu(
                          expanded = menuExpanded,
                          onDismissRequest = { menuExpanded = false },
                        ) {
                          if (!isActive) {
                            DropdownMenuItem(
                              text = { Text(stringResource(R.string.pref_server_set_active)) },
                              leadingIcon = {
                                Icon(
                                  imageVector = Icons.RoundedFilled.Check,
                                  contentDescription = null,
                                )
                              },
                              onClick = {
                                menuExpanded = false
                                audiobookshelfViewModel.selectServer(server)
                              },
                              index = 0,
                              itemCount = if (isActive) 2 else 3,
                            )
                          }
                          DropdownMenuItem(
                            text = { Text(stringResource(R.string.ui_edit)) },
                            leadingIcon = {
                              Icon(
                                imageVector = Icons.RoundedFilled.Edit,
                                contentDescription = null,
                              )
                            },
                            onClick = {
                              menuExpanded = false
                              audiobookshelfServerToEdit = server
                              isAddAudiobookshelfServerOpen = true
                            },
                            index = if (isActive) 0 else 1,
                            itemCount = if (isActive) 2 else 3,
                          )
                          DropdownMenuItem(
                            text = {
                              Text(
                                text = stringResource(R.string.delete),
                                color = MaterialTheme.colorScheme.error,
                              )
                            },
                            leadingIcon = {
                              Icon(
                                imageVector = Icons.RoundedFilled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                              )
                            },
                            onClick = {
                              menuExpanded = false
                              audiobookshelfViewModel.deleteServer(server)
                            },
                            index = if (isActive) 1 else 2,
                            itemCount = if (isActive) 2 else 3,
                          )
                        }
                      }
                    },
                    onClick = {
                      audiobookshelfServerToEdit = server
                      isAddAudiobookshelfServerOpen = true
                    },
                  )
                }

                PreferenceDivider()

                ExpressivePreferenceItem {
                  Preference(
                    modifier = Modifier.settingsSearchTarget(R.string.pref_audiobookshelf_title),
                    title = { Text(stringResource(R.string.pref_audiobookshelf_add_another_server)) },
                    summary = {
                      Text(
                        text = stringResource(R.string.pref_audiobookshelf_add_another_server_desc),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    },
                    icon = {
                      Icon(
                        imageVector = Icons.RoundedFilled.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                      )
                    },
                    onClick = {
                      audiobookshelfServerToEdit = null
                      isAddAudiobookshelfServerOpen = true
                    },
                  )
                }
              }
            }
          }
        }
      }
    }

    // Add / Re-authenticate Jellyfin Server Dialog
    AddJellyfinServerDialog(
      isOpen = isAddServerOpen,
      isLoading = jellyfinUiState.isAuthenticating,
      errorMessage = jellyfinUiState.authError,
      initialServer = serverToReauth,
      onDismiss = {
        isAddServerOpen = false
        serverToReauth = null
      },
      onConnect = { serverUrl, serverName, authMode, username, password, token ->
        val existingId = serverToReauth?.id
        jellyfinViewModel.addServer(
          serverUrl = serverUrl,
          serverName = serverName,
          authMode = authMode,
          username = username,
          password = password,
          token = token,
          existingServerId = existingId,
          onSuccess = {
            isAddServerOpen = false
            serverToReauth = null
            if (!appearancePreferences.showJellyfinTab.get()) {
              appearancePreferences.showJellyfinTab.set(true)
            }
          },
        )
      },
    )

    // Seerr Connection Dialog
    SeerrConnectionDialog(
      isOpen = isSeerrConnectionDialogOpen,
      isConnected = seerrUiState.isConnected,
      currentUser = seerrUiState.currentUser,
      currentServerUrl = seerrUiState.serverUrl,
      currentApiKey = seerrUiState.apiKey,
      activeJellyfinServer = jellyfinUiState.activeServer,
      isConnecting = seerrUiState.isConnecting,
      errorMessage = seerrUiState.connectionError,
      onDismiss = { isSeerrConnectionDialogOpen = false },
      onConnectWithCredentials = { url, user, pass, useJellyfin ->
        seerrViewModel.connectWithCredentials(url, user, pass, useJellyfin)
      },
      onConnectWithApiKey = { url, apiKey ->
        seerrViewModel.connectWithApiKey(url, apiKey)
      },
      onDisconnect = {
        seerrViewModel.disconnect()
      },
    )

    // Add / Edit Navidrome Server Dialog
    AddNavidromeServerDialog(
      isOpen = isAddNavidromeServerOpen,
      isLoading = navidromeUiState.isConnectingServer,
      errorMessage = navidromeUiState.connectServerError,
      initialServer = navidromeServerToEdit,
      onDismiss = {
        isAddNavidromeServerOpen = false
        navidromeServerToEdit = null
      },
      onConnect = { url, name, authMode, username, password, token ->
        navidromeViewModel.connectServer(
          serverUrl = url,
          serverName = name,
          authMode = authMode,
          username = username,
          password = password,
          token = token,
          existingServer = navidromeServerToEdit,
          onSuccess = {
            isAddNavidromeServerOpen = false
            navidromeServerToEdit = null
          },
        )
      },
    )

    // Add / Edit Audiobookshelf Server Dialog
    AddAudiobookshelfServerDialog(
      isOpen = isAddAudiobookshelfServerOpen,
      isLoading = audiobookshelfUiState.isConnectingServer,
      errorMessage = audiobookshelfUiState.connectServerError,
      initialServer = audiobookshelfServerToEdit,
      onDismiss = {
        isAddAudiobookshelfServerOpen = false
        audiobookshelfServerToEdit = null
      },
      onConnect = { url, name, isToken, username, password, token ->
        audiobookshelfViewModel.connectServer(
          serverUrl = url,
          serverName = name,
          isToken = isToken,
          username = username,
          password = password,
          token = token,
          existingServer = audiobookshelfServerToEdit,
          onSuccess = {
            isAddAudiobookshelfServerOpen = false
            audiobookshelfServerToEdit = null
          },
        )
      },
    )
  }
}

@Composable
private fun AudiobookshelfServerAvatar(
  server: AudiobookshelfServer,
  isActive: Boolean,
  modifier: Modifier = Modifier,
) {
  // Same 40dp tonal circle as the other server avatars so the list keeps one row rhythm.
  Surface(
    shape = CircleShape,
    color =
      if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
      },
    modifier = modifier.size(40.dp),
  ) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Icon(
        painter = painterResource(R.drawable.ic_audiobookshelf),
        contentDescription = null,
        tint =
          if (isActive) {
            MaterialTheme.colorScheme.onPrimaryContainer
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        modifier = Modifier.size(24.dp),
      )
    }
  }
}

@Composable
private fun NavidromeServerAvatar(
  server: NavidromeServer,
  isActive: Boolean,
  modifier: Modifier = Modifier,
) {
  // Same 40dp tonal circle as the other server avatars so the list keeps one row rhythm.
  Surface(
    shape = CircleShape,
    color =
      if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
      },
    modifier = modifier.size(40.dp),
  ) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Icon(
        painter = painterResource(R.drawable.ic_navidrome),
        contentDescription = null,
        tint =
          if (isActive) {
            MaterialTheme.colorScheme.onPrimaryContainer
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        modifier = Modifier.size(24.dp),
      )
    }
  }
}

@Composable
private fun JellyfinServerAvatar(
  server: JellyfinServer,
  isActive: Boolean,
  modifier: Modifier = Modifier,
) {
  val avatarUrl =
    remember(server.serverUrl, server.userId, server.accessToken) {
      if (server.serverUrl.isNotBlank() && server.userId.isNotBlank()) {
        val tokenParam = if (server.accessToken.isNotBlank()) "&api_key=${server.accessToken}" else ""
        "${server.serverUrl.trimEnd('/')}/Users/${server.userId}/Images/Primary?maxWidth=120&quality=80$tokenParam"
      } else {
        null
      }
    }

  Surface(
    shape = CircleShape,
    color =
      if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
      },
    modifier = modifier.size(40.dp),
  ) {
    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.Center,
    ) {
      val initial =
        server.username
          .trim()
          .take(1)
          .uppercase()
      if (initial.isNotBlank()) {
        Text(
          text = initial,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color =
            if (isActive) {
              MaterialTheme.colorScheme.onPrimaryContainer
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
      } else {
        Icon(
          painter = painterResource(R.drawable.ic_jellyfin),
          contentDescription = null,
          tint =
            if (isActive) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
          modifier = Modifier.size(36.dp),
        )
      }

      if (avatarUrl != null) {
        RemoteImage(
          url = avatarUrl,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(CircleShape),
        )
      }
    }
  }
}

@Composable
private fun SeerrServerAvatar(
  currentUser: JellyseerrUser?,
  serverUrl: String,
  modifier: Modifier = Modifier,
) {
  val rawAvatar = currentUser?.avatar
  val avatarUrl =
    remember(rawAvatar, serverUrl) {
      when {
        rawAvatar.isNullOrBlank() -> null
        rawAvatar.startsWith("http") -> rawAvatar
        serverUrl.isNotBlank() -> "${serverUrl.trimEnd('/')}/${rawAvatar.trimStart('/')}"
        else -> null
      }
    }

  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.primaryContainer,
    modifier = modifier.size(40.dp),
  ) {
    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.Center,
    ) {
      val initial = (currentUser?.displayName ?: currentUser?.username ?: "").trim().take(1).uppercase()
      if (initial.isNotBlank()) {
        Text(
          text = initial,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      } else {
        Icon(
          painter = painterResource(R.drawable.ic_seerr_logo),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(36.dp),
        )
      }

      if (avatarUrl != null) {
        RemoteImage(
          url = avatarUrl,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(CircleShape),
        )
      }
    }
  }
}

/**
 * Uses the same fixed icon slot for disconnected and connected servers, keeping
 * title/summary alignment stable for long and translated server descriptions.
 */
@Composable
private fun ConnectMediaServerRow(
  title: String,
  summary: String,
  iconRes: Int,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  ExpressivePreferenceItem {
    ServerPreferenceItem(
      title = {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.SemiBold,
        )
      },
      summary = {
        Text(
          text = summary,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      icon = {
        Icon(
          painter = painterResource(iconRes),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(32.dp),
        )
      },
      trailing = {},
      modifier = modifier,
      onClick = onClick,
    )
  }
}

@Composable
private fun ServerPreferenceItem(
  title: @Composable () -> Unit,
  summary: @Composable () -> Unit,
  icon: @Composable () -> Unit,
  trailing: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(
          horizontal = SettingsLayout.rowHorizontalPadding,
          vertical = SettingsLayout.rowVerticalPadding,
        ),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Box(
      modifier = Modifier.size(44.dp),
      contentAlignment = Alignment.Center,
    ) {
      icon()
    }

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      title()
      summary()
    }

    trailing()
  }
}
