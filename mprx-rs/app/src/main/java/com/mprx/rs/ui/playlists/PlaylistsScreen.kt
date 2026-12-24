package com.mprx.rs.ui.playlists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Playlists tab (FR-PLST-01..05) — M3U/M3U8 auto-discovery lands in P5-09.
 * The tab exists per PRD §6.1; the source-file deletion rule (§3.10 note) is
 * enforced when discovery is implemented.
 */
@Composable
fun PlaylistsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Text("Playlists", fontSize = 20.sp)
        Text(
            "M3U / M3U8 discovery arrives in phase P5 (FR-PLST-01).",
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
