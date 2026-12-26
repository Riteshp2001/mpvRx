/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.gyrolet.mpvrx.presentation.components.TrackShape

@Composable
internal fun PanelControl(content: @Composable () -> Unit) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = TrackShape,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
    contentColor = MaterialTheme.colorScheme.onSurface,
    content = content,
  )
}
