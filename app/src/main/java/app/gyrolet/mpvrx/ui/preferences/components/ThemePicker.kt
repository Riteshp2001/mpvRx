/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.player.controls.components.rememberTvInitialFocusRequester
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusGroup
import app.gyrolet.mpvrx.ui.player.controls.components.tvInitialFocus
import app.gyrolet.mpvrx.ui.theme.AppTheme

/**
 * A horizontal scrollable theme picker with preview cards.
 * Displays all available themes with visual previews.
 */
@Composable
fun ThemePicker(
  currentTheme: AppTheme,
  wallpaperThemeActive: Boolean,
  isDarkMode: Boolean,
  amoledMode: Boolean,
  onThemeSelected: (AppTheme, Offset) -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val initialFocusRequester =
    rememberTvInitialFocusRequester(requestKey = currentTheme.name)

  LaunchedEffect(currentTheme) {
    val index = AppTheme.entries.indexOf(currentTheme)
    if (index >= 0) {
      listState.animateScrollToItem(maxOf(0, index - 1))
    }
  }

  Column(
    modifier = modifier.fillMaxWidth(),
  ) {
    Text(
      text = stringResource(R.string.pref_appearance_theme_picker_label),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
    )

    LazyRow(
      modifier = Modifier.fillMaxWidth().tvFocusGroup(),
      state = listState,
      contentPadding = PaddingValues(horizontal = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      items(AppTheme.entries, key = { it.name }, contentType = { "theme" }) { theme ->
        val isSelected = !wallpaperThemeActive && theme == currentTheme
        ThemePreviewCard(
          label = stringResource(theme.titleRes),
          colorScheme =
            when {
              isDarkMode && amoledMode -> theme.getAmoledColorScheme()
              isDarkMode -> theme.getDarkColorScheme()
              else -> theme.getLightColorScheme()
            },
          isSelected = isSelected,
          onClick = { position -> onThemeSelected(theme, position) },
          modifier =
            if (theme == currentTheme) {
              Modifier.tvInitialFocus(initialFocusRequester)
            } else {
              Modifier
            },
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))
  }
}
