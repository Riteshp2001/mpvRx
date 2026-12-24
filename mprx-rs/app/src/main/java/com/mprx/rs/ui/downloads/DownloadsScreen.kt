package com.mprx.rs.ui.downloads

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Downloads tab (FR-TR-02) — the torrent engine (librqbit, P4-02) populates
 * this screen in phase P4.
 */
@Composable
fun DownloadsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Text("Downloads", fontSize = 20.sp)
        Text(
            "Torrent downloads arrive in phase P4 (FR-TR-01..03).",
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
