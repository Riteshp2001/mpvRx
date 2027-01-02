// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.JellyfinHomeRow
import app.gyrolet.mpvrx.preferences.preference.collectAsState

@Composable
internal fun JellyfinHomeLayoutPreferences(preferences: AppearancePreferences) {
  val order by preferences.jellyfinHomeRowOrder.collectAsState()
  val hidden by preferences.jellyfinHomeHiddenRows.collectAsState()
  PreferenceSectionHeader(
    position = PreferenceSectionPosition.Middle,
    title = stringResource(R.string.jellyfin_home_layout_title),
    modifier = Modifier.settingsSearchTarget(R.string.jellyfin_home_layout_title),
  )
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
