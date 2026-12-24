package com.mprx.rs.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mprx.rs.MainActivity
import com.mprx.rs.bridge.NativeBridge
import com.mprx.rs.media.ContinueEntry
import com.mprx.rs.media.MediaStoreUtil
import com.mprx.rs.media.MediaNode
import com.mprx.rs.player.formatMs

/**
 * Home screen (PRD §6.1 / P1-08): Continue Watching + quick access. Cards
 * open the player at the saved position (resume handled by the core).
 */
@Composable
fun HomeScreen(
    activity: MainActivity,
    modifier: Modifier = Modifier,
    onPlay: (queue: List<MediaNode>, index: Int) -> Unit,
) {
    var entries by remember { mutableStateOf(emptyList<ContinueEntry>()) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        activity.requestVideoPermission { granted ->
            if (granted) {
                entries = MediaStoreUtil.continueWatching(20)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Spacer(Modifier.height(16.dp))
            Text("Continue Watching", fontSize = 20.sp)
            Spacer(Modifier.height(8.dp))
        }
        if (entries.isEmpty()) {
            item {
                Text(
                    "Nothing here yet — open a video from the Files tab",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(entries) { entry ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            // Resume as a single-item queue at the saved position.
                            val node = MediaNode(
                                uri = entry.uri,
                                name = entry.title,
                                isFolder = false,
                                durationMs = entry.durationMs,
                            )
                            onPlay(listOf(node), 0)
                        },
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(entry.title, fontSize = 16.sp, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        Row {
                            Text(
                                "${formatMs(entry.posMs)} / ${formatMs(entry.durationMs)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                            )
                        }
                        val progress = if (entry.durationMs > 0) {
                            entry.posMs.toFloat() / entry.durationMs
                        } else {
                            0f
                        }
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
