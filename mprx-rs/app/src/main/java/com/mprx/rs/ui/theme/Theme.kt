package com.mprx.rs.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Theme tokens (PRD §6.2): AMOLED Dark (pure black) + Light. Only two themes
// exist by design (FR-UI-01); no Material You, no M3 Expressive (FR-UI-02).

private val AmoledDarkColors = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    background = Color(0xFF000000),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF121212),
    onSurfaceVariant = Color(0xFFB0B0B0),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F7F7),
    onBackground = Color(0xFF111111),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFEFEFEF),
    onSurfaceVariant = Color(0xFF555555),
)

/** The two allowed theme values, persisted as settings keys. */
enum class MprxTheme { AMOLED_DARK, LIGHT }

@Composable
fun MprxTheme(
    theme: MprxTheme = MprxTheme.AMOLED_DARK,
    content: @Composable () -> Unit,
) {
    val dark = when (theme) {
        MprxTheme.AMOLED_DARK -> true
        MprxTheme.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (dark) AmoledDarkColors else LightColors,
        content = content,
    )
}
