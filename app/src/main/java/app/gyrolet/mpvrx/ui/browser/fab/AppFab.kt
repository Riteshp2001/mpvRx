/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.fab

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppToggleFab(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable (checkedProgress: Float) -> Unit,
) {
  ToggleFloatingActionButton(
    checked = checked,
    onCheckedChange = onCheckedChange,
    modifier = modifier,
  ) {
    content(checkedProgress)
  }
}

@Composable
internal fun AppToggleFabIcon(
  imageVector: AppIcon,
  checkedProgress: Float,
  contentDescription: String? = null,
  enabled: Boolean = true,
) {
  Icon(
    imageVector = imageVector,
    contentDescription = contentDescription,
    modifier = Modifier.animateIcon({ if (enabled) checkedProgress else 0f }),
  )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingActionButtonMenuScope.AppFabMenuItem(
  onClick: () -> Unit,
  text: @Composable () -> Unit,
  icon: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  FloatingActionButtonMenuItem(
    onClick = onClick,
    text = text,
    icon = icon,
    modifier = modifier,
  )
}

