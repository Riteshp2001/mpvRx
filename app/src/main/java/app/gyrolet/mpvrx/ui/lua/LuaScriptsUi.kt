/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.lua

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.presentation.components.LocalOverlayStyle
import app.gyrolet.mpvrx.ui.components.IconSwitch
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetBorder
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.playerSheetSelectionColor
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.trackInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import app.gyrolet.mpvrx.ui.components.AppToast as Toast

private val SUPPORTED_SCRIPT_EXTENSIONS = setOf("lua", "js")

fun resolveLuaScriptsDir(
  context: Context,
  storageUri: String,
): DocumentFile? {
  if (storageUri.isBlank()) return null
  val tree = DocumentFile.fromTreeUri(context, storageUri.toUri()) ?: return null
  if (!tree.exists()) return null
  return tree.listFiles().firstOrNull {
    it.isDirectory && it.name?.equals("scripts", ignoreCase = true) == true
  } ?: tree
}

fun toggleLuaScriptSelection(
  preferences: AdvancedPreferences,
  scriptName: String,
) {
  val selected = preferences.selectedLuaScripts.get()
  preferences.selectedLuaScripts.set(
    if (scriptName in selected) selected - scriptName else selected + scriptName,
  )
}

fun shareLuaScriptFile(
  context: Context,
  scriptName: String,
  cacheFile: File,
) {
  val shareUri =
    FileProvider.getUriForFile(
      context,
      "${context.packageName}.provider",
      cacheFile,
    )
  val shareIntent =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_STREAM, shareUri)
      putExtra(Intent.EXTRA_SUBJECT, scriptName)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  context.startActivity(Intent.createChooser(shareIntent, "Share $scriptName"))
}

data class LuaScriptsCatalogState(
  val availableScripts: List<String> = emptyList(),
  val isLoading: Boolean = true,
)

@Composable
fun rememberLuaScriptsCatalog(
  storageUri: String,
  selectedScripts: Set<String>,
  onSelectionPruned: (Set<String>) -> Unit,
  refreshKey: Any? = Unit,
): LuaScriptsCatalogState {
  val context = LocalContext.current
  var state by remember(storageUri) { mutableStateOf(LuaScriptsCatalogState()) }

  LaunchedEffect(storageUri, refreshKey) {
    if (storageUri.isBlank()) {
      state = LuaScriptsCatalogState(availableScripts = emptyList(), isLoading = false)
      return@LaunchedEffect
    }

    state = state.copy(isLoading = true)

    val result =
      withContext(Dispatchers.IO) {
        runCatching {
          val scripts = mutableListOf<String>()
          resolveLuaScriptsDir(context, storageUri)?.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val name = file.name ?: return@forEach
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension in SUPPORTED_SCRIPT_EXTENSIONS) {
              scripts += name
            }
          }
          scripts.sorted()
        }
      }

    result
      .onSuccess { scripts ->
        state = LuaScriptsCatalogState(availableScripts = scripts, isLoading = false)

        val validSelection = selectedScripts.filterTo(linkedSetOf()) { it in scripts }
        if (validSelection.size != selectedScripts.size) {
          onSelectionPruned(validSelection)
        }
      }.onFailure { error ->
        state = LuaScriptsCatalogState(availableScripts = emptyList(), isLoading = false)
        Toast
          .makeText(
            context,
            context.getString(
              R.string.toast_error_loading_scripts,
              error.message ?: context.getString(R.string.generic_unknown_error),
            ),
            Toast.LENGTH_LONG,
          ).show()
      }
  }

  return state
}

@Composable
fun LuaRuntimeStatusCard(
  enabled: Boolean,
  hasStorageLocation: Boolean,
  enabledScriptsCount: Int,
  availableScriptsCount: Int,
  onEnabledChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  shape: Shape = MaterialTheme.shapes.extraLargeIncreased,
) {
  val colors = MaterialTheme.colorScheme
  val overlay = LocalOverlayStyle.current
  val containerColor =
    when {
      overlay -> playerSheetSelectionColor(enabled && hasStorageLocation)
      !hasStorageLocation -> colors.surfaceContainerHighest.copy(alpha = 0.92f)
      enabled -> colors.primaryContainer.copy(alpha = 0.82f)
      else -> colors.surfaceContainerHigh.copy(alpha = 0.92f)
    }
  val contentColor =
    when {
      overlay -> trackInk(enabled && hasStorageLocation)
      enabled && hasStorageLocation -> colors.onPrimaryContainer
      else -> colors.onSurface
    }
  val borderColor =
    when {
      enabled && hasStorageLocation -> colors.primary.copy(alpha = 0.35f)
      else -> colors.outlineVariant.copy(alpha = 0.35f)
    }
  val summary =
    when {
      !hasStorageLocation -> "Set an MPV config folder in Advanced settings to browse scripts."
      enabled && availableScriptsCount == 0 ->
        "Script runtime is on, but no .lua or .js files were found in your scripts folder."
      enabled && enabledScriptsCount == 0 -> "Script runtime is on. Tap a script below to arm it for playback."
      enabled -> "$enabledScriptsCount of $availableScriptsCount scripts enabled for playback."
      else -> "Script runtime is off. Enabled scripts stay saved and can be reactivated anytime."
    }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = shape,
    color = containerColor,
    contentColor = contentColor,
    border = playerSheetBorder(enabled && hasStorageLocation) ?: BorderStroke(1.dp, borderColor),
    tonalElevation = 0.dp,
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color =
          if (enabled && hasStorageLocation) {
            colors.primary.copy(alpha = 0.14f)
          } else {
            colors.surfaceVariant.copy(alpha = 0.9f)
          },
        tonalElevation = 0.dp,
      ) {
        Box(
          modifier = Modifier.size(42.dp),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Code,
            contentDescription = null,
            tint =
              if (enabled && hasStorageLocation) {
                colors.primary
              } else {
                colors.onSurfaceVariant
              },
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text =
            androidx.compose.ui.res
              .stringResource(app.gyrolet.mpvrx.R.string.ui_script_runtime),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = summary,
          style = MaterialTheme.typography.bodySmall,
          color = contentColor.copy(alpha = 0.85f),
        )
      }

      IconSwitch(
        checked = enabled,
        onCheckedChange = onEnabledChange,
        enabled = hasStorageLocation,
      )
    }
  }
}

@Composable
fun LuaScriptsLoadingState(modifier: Modifier = Modifier) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(vertical = 24.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CircularProgressIndicator()
  }
}

@Composable
fun LuaScriptsEmptyState(
  title: String,
  summary: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
    tonalElevation = 0.dp,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 0.dp,
      ) {
        Box(
          modifier = Modifier.size(56.dp),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Code,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
      )
      Text(
        text = summary,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
fun LuaScriptToggleCard(
  scriptName: String,
  selected: Boolean,
  controlsEnabled: Boolean,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
  trailingContent: (@Composable RowScope.() -> Unit)? = null,
  shape: Shape = MaterialTheme.shapes.extraLargeIncreased,
) {
  val colors = MaterialTheme.colorScheme
  val active = selected && controlsEnabled
  val overlay = LocalOverlayStyle.current
  val containerColor =
    when {
      overlay && selected && !active -> colors.primary.copy(alpha = 0.14f)
      overlay -> playerSheetSelectionColor(active)
      active -> colors.primaryContainer.copy(alpha = 0.78f)
      selected -> colors.secondaryContainer.copy(alpha = 0.55f)
      else -> colors.surfaceContainerHigh.copy(alpha = 0.9f)
    }
  val borderColor =
    when {
      active -> colors.primary.copy(alpha = 0.45f)
      selected -> colors.secondary.copy(alpha = 0.35f)
      else -> colors.outlineVariant.copy(alpha = 0.28f)
    }
  val statusText =
    when {
      active -> "Enabled"
      selected -> "Saved, but script runtime is off"
      else -> "Disabled"
    }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .clickable(onClick = onToggle),
    shape = shape,
    color = containerColor,
    border = playerSheetBorder(selected) ?: BorderStroke(1.dp, borderColor),
    tonalElevation = 0.dp,
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color =
          if (active) {
            colors.primary.copy(alpha = 0.14f)
          } else {
            colors.surfaceVariant.copy(alpha = 0.92f)
          },
        tonalElevation = 0.dp,
      ) {
        Box(
          modifier = Modifier.size(38.dp),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.RoundedFilled.Code,
            contentDescription = null,
            tint =
              if (active) {
                colors.primary
              } else {
                colors.onSurfaceVariant
              },
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = scriptName,
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = statusText,
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      }

      if (trailingContent != null) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(2.dp),
          verticalAlignment = Alignment.CenterVertically,
          content = trailingContent,
        )
      }

      IconSwitch(
        checked = selected,
        onCheckedChange = { onToggle() },
      )
    }
  }
}

@Composable
fun LuaSelectionFootnote(modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.extraLargeIncreased,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Text(
      text =
        androidx.compose.ui.res.stringResource(
          app.gyrolet.mpvrx.R.string.ui_newly_enabled_scripts_can_load_during_playback_scripts_you_turn,
        ),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier =
        modifier
          .fillMaxWidth()
          .padding(16.dp),
    )
  }
}
