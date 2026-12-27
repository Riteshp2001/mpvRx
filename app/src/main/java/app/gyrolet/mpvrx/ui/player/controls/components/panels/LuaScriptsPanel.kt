/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.lua.LuaRuntimeStatusCard
import app.gyrolet.mpvrx.ui.lua.LuaScriptToggleCard
import app.gyrolet.mpvrx.ui.lua.LuaScriptsEmptyState
import app.gyrolet.mpvrx.ui.lua.LuaScriptsLoadingState
import app.gyrolet.mpvrx.ui.lua.LuaSelectionFootnote
import app.gyrolet.mpvrx.ui.lua.rememberLuaScriptsCatalog
import app.gyrolet.mpvrx.ui.lua.toggleLuaScriptSelection
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import app.gyrolet.mpvrx.ui.theme.spacing
import org.koin.compose.koinInject

@Composable
fun LuaScriptsPanel(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val preferences = koinInject<AdvancedPreferences>()
  val enableLuaScripts by preferences.enableLuaScripts.collectAsState()
  val mpvConfStorageLocation by preferences.mpvConfStorageUri.collectAsState()
  val selectedScripts by preferences.selectedLuaScripts.collectAsState()
  val catalog =
    rememberLuaScriptsCatalog(
      storageUri = mpvConfStorageLocation,
      selectedScripts = selectedScripts,
      onSelectionPruned = preferences.selectedLuaScripts::set,
    )
  val enabledScriptsCount = selectedScripts.count { it in catalog.availableScripts }
  val scriptsListEnabled = enableLuaScripts && mpvConfStorageLocation.isNotBlank()

  PlaybackPanel(
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    header = {
      PlaybackPanelHeader(
        title = stringResource(R.string.pref_section_scripts),
        onDismissRequest = onDismissRequest,
      )
    },
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(MaterialTheme.spacing.medium)
          .imePadding(),
      verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
      LuaRuntimeStatusCard(
        enabled = enableLuaScripts,
        hasStorageLocation = mpvConfStorageLocation.isNotBlank(),
        enabledScriptsCount = enabledScriptsCount,
        availableScriptsCount = catalog.availableScripts.size,
        onEnabledChange = preferences.enableLuaScripts::set,
        shape = rememberConnectedShape(0, 1, ConnectedLayout.Vertical),
      )

      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
      ) {
        Text(
          text = stringResource(R.string.pref_manage_lua_scripts_title),
          modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        when {
          catalog.isLoading -> {
            LuaScriptsLoadingState()
          }
          mpvConfStorageLocation.isBlank() -> {
            LuaScriptsEmptyState(
              title = stringResource(R.string.lua_no_mpv_folder),
              summary = "Choose an MPV config folder in Advanced settings, then open this panel again to manage scripts.",
            )
          }
          catalog.availableScripts.isEmpty() -> {
            LuaScriptsEmptyState(
              title = stringResource(R.string.lua_no_scripts_found),
              summary = "Put your .lua or .js files inside the MPV scripts folder to manage them here.",
            )
          }
          else -> {
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing),
            ) {
              catalog.availableScripts.forEachIndexed { index, scriptName ->
                key(scriptName) {
                  LuaScriptToggleCard(
                    scriptName = scriptName,
                    shape = rememberConnectedShape(index, catalog.availableScripts.size, ConnectedLayout.Vertical),
                    selected = selectedScripts.contains(scriptName),
                    controlsEnabled = scriptsListEnabled,
                    onToggle = { toggleLuaScriptSelection(preferences, scriptName) },
                  )
                }
              }
            }
          }
        }
      }

      LuaSelectionFootnote()
    }
  }
}
