/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.update

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import java.util.Locale

internal val LocalBrowserUpdater = staticCompositionLocalOf<UpdateViewModel?> { null }

internal fun formatUpdateAmount(downloaded: Long, total: Long?, locale: Locale = Locale.getDefault()): String {
  fun mb(bytes: Long) = String.format(locale, "%.2f", bytes.coerceAtLeast(0L) / 1_000_000.0)
  return if (total != null && total > 0) "${mb(downloaded)} / ${mb(total)} MB" else "${mb(downloaded)} MB"
}

@Composable
internal fun UpdateTitle(
  state: UpdateUiState,
  onClick: () -> Unit,
  onLongClick: (() -> Unit)?,
  onDoubleClick: (() -> Unit)?,
) {
  val label =
    when {
      state.isInstalling -> R.string.update_installing
      state.queued -> R.string.motion_state_idle
      state.isDownloading -> R.string.ui_downloading
      state.downloadError || state.installError -> R.string.ui_retry
      state.readyToInstall -> R.string.ui_install
      else -> R.string.update_action
    }
  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.primaryContainer,
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
  ) {
    Row(
      modifier = Modifier
        .combinedClickable(
          role = Role.Button,
          onClick = onClick,
          onLongClick = onLongClick,
          onDoubleClick = onDoubleClick,
        ).heightIn(min = 44.dp)
        .padding(horizontal = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.RoundedFilled.SystemUpdate, contentDescription = null, modifier = Modifier.size(20.dp))
      Text(
        stringResource(label),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
