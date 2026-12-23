/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.Screen
import app.gyrolet.mpvrx.ui.browser.LocalNavigationBarHeight
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.LocalEmphasizedTypography
import app.gyrolet.mpvrx.ui.utils.LocalShowSettingsBackArrow

/** Reserves mini-player clearance inside scrolling content, not around the whole page. */
interface ScrollableSettingsScreen : Screen

@Composable
internal fun settingsContentPadding(padding: PaddingValues = PaddingValues(0.dp)): PaddingValues {
  val direction = LocalLayoutDirection.current
  val clearance = if (LocalPlayerSettingsPanel.current) 0.dp else LocalNavigationBarHeight.current
  val navBarBottom =
    if (LocalPlayerSettingsPanel.current) {
      0.dp
    } else {
      WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    }
  return PaddingValues(
    start = padding.calculateStartPadding(direction),
    top = padding.calculateTopPadding(),
    end = padding.calculateEndPadding(direction),
    bottom = padding.calculateBottomPadding() + clearance + navBarBottom,
  )
}

/**
 * Applies top and horizontal Scaffold insets on the container while leaving the bottom
 * edge-to-edge so scrolling content flows behind the 3-button navigation bar.
 * Pair with [settingsContentPadding] on the inner scrollable content.
 */
@Composable
internal fun Modifier.settingsScaffoldPadding(padding: PaddingValues): Modifier {
  val direction = LocalLayoutDirection.current
  return this.padding(
    start = padding.calculateStartPadding(direction),
    top = padding.calculateTopPadding(),
    end = padding.calculateEndPadding(direction),
  )
}

/** The floating player panel already owns system/keyboard insets; embedded pages need only their content padding. */
@Composable
internal fun settingsContentWindowInsets(): WindowInsets =
  if (LocalPlayerSettingsPanel.current) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets

/** Standard settings-screen top bar; the back arrow follows [LocalShowSettingsBackArrow]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsTopAppBar(
  title: String,
  onBack: () -> Unit,
  titleModifier: Modifier = Modifier,
  onClose: (() -> Unit)? = null,
  windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
  if (LocalPlayerSettingsPanel.current) return
  TopAppBar(
    title = {
      Text(
        modifier = titleModifier,
        text = title,
        style = LocalEmphasizedTypography.current.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    },
    navigationIcon = {
      if (onClose == null && LocalShowSettingsBackArrow.current) {
        IconButton(onClick = onBack) {
          Icon(
            Icons.RoundedFilled.ArrowBack,
            contentDescription = stringResource(R.string.back),
            tint = MaterialTheme.colorScheme.secondary,
          )
        }
      }
    },
    actions = {
      if (onClose != null) {
        IconButton(onClick = onClose) {
          Icon(
            Icons.RoundedFilled.Close,
            contentDescription = stringResource(R.string.ui_close),
            tint = MaterialTheme.colorScheme.secondary,
          )
        }
      }
    },
    windowInsets = windowInsets,
  )
}
