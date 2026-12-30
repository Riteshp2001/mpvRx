/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetBorder
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetSelectionColor
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.connectedShape
import app.gyrolet.mpvrx.ui.theme.themeTarget

@Composable
internal fun PanelControl(
  shape: Shape = connectedShape(0, 1, ConnectedLayout.Vertical),
  content: @Composable () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth().themeTarget(ThemeColorRole.PlayerPanel, ThemeColorRole.PlayerText),
    shape = shape,
    color = playerSheetSelectionColor(false),
    border = playerSheetBorder(false),
    contentColor = MaterialTheme.colorScheme.onSurface,
    content = content,
  )
}
