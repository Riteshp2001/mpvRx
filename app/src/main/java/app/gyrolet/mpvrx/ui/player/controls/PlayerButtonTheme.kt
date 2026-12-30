/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.gyrolet.mpvrx.ui.icons.LocalIconShadow
import app.gyrolet.mpvrx.ui.player.controls.components.LocalBorderlessPlayerControls
import app.gyrolet.mpvrx.ui.player.controls.components.LocalForceDarkPlayerButtonsBackground
import app.gyrolet.mpvrx.ui.theme.LocalDarkAppColorScheme
import app.gyrolet.mpvrx.ui.theme.LocalDarkThemeComponentOverrides
import app.gyrolet.mpvrx.ui.theme.LocalThemeComponentOverrides
import app.gyrolet.mpvrx.ui.theme.LocalVisualThemeDarkMode

internal object PlayerButtonAlpha {
  const val CONTAINER = 0.55f
  const val BORDER = 0.4f
  const val DISABLED_CONTENT = 0.38f
  const val GLASS_CONTAINER = 0.32f
  const val SELECTED_GLASS_CONTAINER = 0.22f

  /** The background-opacity setting's default: every surface keeps its designed alpha. */
  const val DEFAULT_BACKGROUND_LEVEL = CONTAINER

  /**
   * Maps a surface's designed alpha through the user's background-opacity [level]: the default
   * level keeps it, 1 makes it fully opaque and 0 fully clear. Surfaces designed fully clear stay
   * clear, so transparent hit areas never turn into solid blocks.
   */
  fun background(
    designed: Float,
    level: Float,
  ): Float {
    val alpha = designed.coerceIn(0f, 1f)
    if (alpha == 0f) return 0f
    val clamped = level.coerceIn(0f, 1f)
    return if (clamped >= DEFAULT_BACKGROUND_LEVEL) {
      alpha + (1f - alpha) * ((clamped - DEFAULT_BACKGROUND_LEVEL) / (1f - DEFAULT_BACKGROUND_LEVEL))
    } else {
      alpha * (clamped / DEFAULT_BACKGROUND_LEVEL)
    }
  }

  fun glassTint(
    designed: Float,
    level: Float,
  ): Float = background(designed, maxOf(level, DEFAULT_BACKGROUND_LEVEL))

  fun glassLayer(level: Float): Float = (level / DEFAULT_BACKGROUND_LEVEL).coerceIn(0f, 1f)
}

/**
 * Resets player buttons to their standard surface styling outside drawer tiles.
 *
 * Color overrides are deliberately not applied to this complete subtree: top-player groups also
 * contain status text and the audio player contains artwork, lyrics and sheets. Re-theming that
 * whole hierarchy just to style its buttons caused unrelated UI to switch palette.
 */
@Composable
internal fun PlayerButtonTheme(content: @Composable () -> Unit) {
  CompositionLocalProvider(
    LocalBorderlessPlayerControls provides false,
    LocalIconShadow provides false,
    content = content,
  )
}

/** Applies the selected dark app palette to the complete player-control layer. */
@Composable
internal fun PlayerControlsContentTheme(content: @Composable () -> Unit) {
  val useDarkPalette =
    LocalForceDarkPlayerButtonsBackground.current && !LocalBorderlessPlayerControls.current
  val darkColors = LocalDarkAppColorScheme.current
  if (!useDarkPalette || darkColors == null) {
    content()
    return
  }

  CompositionLocalProvider(
    LocalThemeComponentOverrides provides LocalDarkThemeComponentOverrides.current,
    LocalVisualThemeDarkMode provides true,
  ) {
    MaterialTheme(
      colorScheme = darkColors,
      typography = MaterialTheme.typography,
      shapes = MaterialTheme.shapes,
      content = content,
    )
  }
}

@Composable
internal fun PlayerButtonContentTheme(content: @Composable () -> Unit) {
  PlayerControlsContentTheme(content)
}
