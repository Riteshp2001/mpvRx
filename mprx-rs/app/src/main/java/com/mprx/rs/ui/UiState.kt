package com.mprx.rs.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mprx.rs.bridge.NativeBridge
import com.mprx.rs.ui.theme.MprxTheme

/**
 * Global UI state bridging core settings to Compose (themes so far).
 * Reading/writing goes through the Rust core's settings table — the UI holds
 * no persistence of its own (NFR-MAINT-03).
 */
object UiState {
    var theme by mutableStateOf(MprxTheme.AMOLED_DARK)

    fun loadFromCore() {
        theme = MprxTheme.entries.firstOrNull {
            it.name == NativeBridge.nativeGetSetting("theme")
        } ?: MprxTheme.AMOLED_DARK
    }

    @JvmName("applyTheme")
    fun setTheme(value: MprxTheme) {
        theme = value
        NativeBridge.nativeSetSetting("theme", value.name)
    }
}
