package com.mprx.rs.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.mprx.rs.bridge.NativeBridge
import com.mprx.rs.ui.UiState
import com.mprx.rs.ui.theme.MprxTheme

/**
 * Settings screen. Two themes only (FR-UI-01); remaining app-level options
 * (subtitle search, AI providers, secure folder…) arrive with their phases.
 */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val theme = UiState.theme

    Column(
        modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Text("Settings", fontSize = 20.sp)
        Spacer(Modifier.padding(8.dp))

        Text("Theme", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MprxTheme.entries.forEach { option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { UiState.setTheme(option) }
                    .padding(vertical = 12.dp),
            ) {
                Text(
                    if (option == MprxTheme.AMOLED_DARK) "Dark (AMOLED)" else "Light",
                    fontSize = 16.sp,
                    color = if (theme == option) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }

        Spacer(Modifier.padding(16.dp))
        Text(
            "mpvRx-rs (Rust core) — ${NativeBridge.nativePing()}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
