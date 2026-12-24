package com.mprx.rs.ui.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mprx.rs.MainActivity
import com.mprx.rs.bridge.NativeBridge
import com.mprx.rs.media.MediaNode
import com.mprx.rs.media.MediaStoreUtil
import com.mprx.rs.player.formatMs

/**
 * Tree View file browser (FR-FB-01/02/03/06/09/12, P1-01). MediaStore
 * folders are the roots; the Rust core owns the model (sorting, pins).
 * Back navigation returns Home before exiting (FR-FB-12, handled by the
 * activity back dispatcher).
 */
@Composable
fun FilesScreen(
    activity: MainActivity,
    modifier: Modifier = Modifier,
    onPlay: (queue: List<MediaNode>, index: Int) -> Unit,
) {
    var hasPermission by remember { mutableStateOf(false) }
    var nodes by remember { mutableStateOf(emptyList<MediaNode>()) }
    var currentFolder by remember { mutableStateOf<String?>(null) }
    var currentFolderName by remember { mutableStateOf<String?>(null) }
    var gridMode by remember { mutableStateOf(true) }
    // Per-orientation column counts persist through the core settings
    // (FR-FB-09); simple two-value toggle for this phase.
    var sortMode by remember {
        mutableStateOf(
            NativeBridge.nativeGetSetting("files.sort") ?: "nameAsc",
        )
    }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    fun refresh() {
        val pinned = runCatching {
            val json = NativeBridge.nativeListPins()
            val arr = org.json.JSONArray(json ?: "[]")
            List(arr.length()) { i -> arr.getJSONObject(i).getString("uri") }
        }.getOrDefault(emptyList())

        val raw = if (currentFolder == null) {
            MediaStoreUtil.videoFolders(activity)
        } else {
            MediaStoreUtil.videosInFolder(activity, currentFolder!!)
        }
        nodes = MediaStoreUtil.treeFromJson(
            NativeBridge.nativeBrowserBuild(MediaStoreUtil.nodesToJson(raw), org.json.JSONArray(pinned).toString(), sortMode),
        )
    }

    LaunchedEffect(Unit) {
        activity.requestVideoPermission { granted ->
            hasPermission = granted
            if (granted) refresh()
        }
    }
    LaunchedEffect(currentFolder, sortMode) { if (hasPermission) refresh() }

    // Auto-scroll to the last played video (FR-FB-06, Must).
    LaunchedEffect(nodes, currentFolder) {
        if (currentFolder == null || nodes.isEmpty()) return@LaunchedEffect
        val recent = runCatching {
            val arr = org.json.JSONArray(NativeBridge.nativeListPositions(20) ?: "[]")
            List(arr.length()) { i -> arr.getJSONObject(i).getString("uri") }
        }.getOrDefault(emptyList())
        val index = nodes.indexOfFirst { !it.isFolder && it.uri in recent }
        if (index > 0) {
            runCatching { gridState.scrollToItem(index) }
            runCatching { listState.scrollToItem(index) }
        }
    }

    fun openNode(node: MediaNode) {
        if (node.isFolder) {
            currentFolder = node.uri
            currentFolderName = node.name
        } else {
            val queue = nodes.filter { !it.isFolder }
            val index = queue.indexOfFirst { it.uri == node.uri }.coerceAtLeast(0)
            onPlay(queue, index)
        }
    }

    fun pin(node: MediaNode) {
        NativeBridge.nativeSetPin(node.uri, node.name, !node.pinned)
        refresh()
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                currentFolderName ?: "Files",
                fontSize = 20.sp,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                val order = listOf("nameAsc", "dateDesc", "sizeDesc")
                sortMode = order[(order.indexOf(sortMode) + 1) % order.size]
                NativeBridge.nativeSetSetting("files.sort", sortMode)
            }) {
                Text(sortLabel(sortMode), fontSize = 12.sp)
            }
            IconButton(onClick = { gridMode = !gridMode }) {
                Text(if (gridMode) "≡" else "▦", fontSize = 18.sp)
            }
        }
        Spacer(Modifier.height(8.dp))

        if (!hasPermission) {
            Text(
                "Grant storage permission to browse videos",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (nodes.isEmpty()) {
            Text(
                "No media found",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (gridMode) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 150.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(nodes) { node -> NodeCard(node, onOpen = { openNode(node) }, onPin = { pin(node) }) }
            }
        } else {
            androidx.compose.foundation.lazy.LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(nodes) { node -> NodeCard(node, onOpen = { openNode(node) }, onPin = { pin(node) }) }
            }
        }
    }

}

private fun sortLabel(mode: String): String = when (mode) {
    "dateDesc" -> "New"
    "sizeDesc" -> "Big"
    else -> "A-Z"
}

@Composable
private fun NodeCard(node: MediaNode, onOpen: () -> Unit, onPin: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (node.isFolder) Icons.Filled.Folder else Icons.Filled.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(node.name, fontSize = 15.sp, maxLines = 1)
            if (!node.isFolder && node.durationMs > 0) {
                Text(
                    formatMs(node.durationMs),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (node.isFolder) {
            IconButton(onClick = onPin) {
                Icon(
                    Icons.Filled.PushPin,
                    contentDescription = "Pin",
                    tint = if (node.pinned) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                )
            }
        }
    }
}
