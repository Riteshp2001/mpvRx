package com.mprx.rs.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mprx.rs.MainActivity
import com.mprx.rs.player.PlayerScreen
import com.mprx.rs.player.PlayerViewModel
import com.mprx.rs.ui.downloads.DownloadsScreen
import com.mprx.rs.ui.files.FilesScreen
import com.mprx.rs.ui.home.HomeScreen
import com.mprx.rs.ui.playlists.PlaylistsScreen
import com.mprx.rs.ui.settings.SettingsScreen

/** The five tabs (PRD §6.1) — no Music tab by design. */
enum class MainTab { HOME, FILES, PLAYLISTS, DOWNLOADS, SETTINGS }

@Composable
fun MprxApp(activity: MainActivity) {
    var tab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var playerOpen by remember { mutableStateOf(false) }
    val playerViewModel = remember { PlayerViewModel(activity) }

    // Back navigation (FR-FB-12): any tab returns Home first; Home exits.
    BackHandler(enabled = !playerOpen && tab != MainTab.HOME) {
        tab = MainTab.HOME
    }

    Scaffold(
        bottomBar = {
            if (!playerOpen) {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == MainTab.HOME,
                        onClick = { tab = MainTab.HOME },
                        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                        label = { Text("Home") },
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.FILES,
                        onClick = { tab = MainTab.FILES },
                        icon = { Icon(Icons.Filled.VideoLibrary, contentDescription = null) },
                        label = { Text("Files") },
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.PLAYLISTS,
                        onClick = { tab = MainTab.PLAYLISTS },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                        label = { Text("Playlists") },
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.DOWNLOADS,
                        onClick = { tab = MainTab.DOWNLOADS },
                        icon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        label = { Text("Downloads") },
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.SETTINGS,
                        onClick = { tab = MainTab.SETTINGS },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text("Settings") },
                    )
                }
            }
        },
    ) { padding ->
        val contentModifier = Modifier.padding(padding)
        if (!playerOpen) {
            when (tab) {
                MainTab.HOME -> HomeScreen(
                    activity = activity,
                    modifier = contentModifier,
                    onPlay = { queue, index ->
                        playerViewModel.open(queue, index, activity)
                        playerOpen = true
                    },
                )
                MainTab.FILES -> FilesScreen(
                    activity = activity,
                    modifier = contentModifier,
                    onPlay = { queue, index ->
                        playerViewModel.open(queue, index, activity)
                        playerOpen = true
                    },
                )
                MainTab.PLAYLISTS -> PlaylistsScreen(contentModifier)
                MainTab.DOWNLOADS -> DownloadsScreen(contentModifier)
                MainTab.SETTINGS -> SettingsScreen(contentModifier)
            }
        }
    }

    if (playerOpen) {
        PlayerScreen(
            viewModel = playerViewModel,
            onClose = {
                playerViewModel.close(activity)
                playerOpen = false
                tab = MainTab.HOME
            },
        )
    }
}
