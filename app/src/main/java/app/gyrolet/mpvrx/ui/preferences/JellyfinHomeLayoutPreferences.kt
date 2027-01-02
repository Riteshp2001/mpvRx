// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.JellyfinHomeRow
import app.gyrolet.mpvrx.preferences.preference.collectAsState

@Composable
internal fun JellyfinHomeLayoutPreferences(preferences: AppearancePreferences) {
  val order by preferences.jellyfinHomeRowOrder.collectAsState()
  val hidden by preferences.jellyfinHomeHiddenRows.collectAsState()
  val defaults = JellyfinHomeRow.entries.map { it.name }
  val isCustomized = order != defaults || hidden.isNotEmpty()

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    PreferenceSectionHeader(
      position = PreferenceSectionPosition.Middle,
      title = stringResource(R.string.jellyfin_home_layout_title),
      modifier =
        Modifier
          .weight(1f)
          .settingsSearchTarget(R.string.jellyfin_home_layout_title),
    )
    if (isCustomized) {
      TextButton(
        onClick = {
          preferences.jellyfinHomeRowOrder.set(defaults)
          preferences.jellyfinHomeHiddenRows.set(emptySet())
        },
        modifier = Modifier.padding(top = 30.dp, bottom = 10.dp, end = 8.dp),
      ) {
        Text(text = stringResource(R.string.generic_reset))
      }
    }
  }
  ExpressivePreferenceGroup {
    ReorderableTabPreferences(
      tabs =
        order.map { id ->
          ReorderableTabItem(
            id = id,
            title = stringResource(JellyfinHomeRow.entries.first { it.name == id }.titleRes),
            summary = "",
            enabled = id !in hidden,
          )
        },
      onEnabledChange = { id, enabled ->
        preferences.jellyfinHomeHiddenRows.set(if (enabled) hidden - id else hidden + id)
      },
      onMove = { id, destination ->
        val moved = order.toMutableList()
        if (moved.remove(id)) {
          moved.add(destination.coerceIn(0, moved.size), id)
          preferences.jellyfinHomeRowOrder.set(moved)
        }
      },
    )
  }
}
