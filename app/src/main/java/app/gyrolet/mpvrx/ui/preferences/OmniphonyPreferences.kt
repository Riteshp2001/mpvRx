// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.preferences

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.MpvConfigControlledFeatures
import app.gyrolet.mpvrx.preferences.OmniphonyHeightGen
import app.gyrolet.mpvrx.preferences.OmniphonyHrtf
import app.gyrolet.mpvrx.preferences.OmniphonyOutput
import app.gyrolet.mpvrx.preferences.OmniphonyPlacement
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.player.HeadTrackingSender
import app.gyrolet.mpvrx.ui.player.Omniphony
import app.gyrolet.mpvrx.ui.preferences.components.AppListPreference
import app.gyrolet.mpvrx.ui.preferences.components.AppPreference
import app.gyrolet.mpvrx.ui.preferences.components.PreferenceAction
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private val speakerLayouts = OmniphonyOutput.entries.filterNot(OmniphonyOutput::isBinaural)
private val importLock = Mutex()

@Composable
internal fun OmniphonyPreferences(
  preferences: AudioPreferences,
  configOwnedOptions: Set<String>,
) {
  val enabled by preferences.omniphonyEnabled.collectAsState()
  val available = MpvConfigControlledFeatures.OMNIPHONY.none(configOwnedOptions::contains)
  SwitchPreference(
    modifier = Modifier.settingsSearchTarget(R.string.pref_audio_omniphony_title),
    value = enabled,
    enabled = available,
    onValueChange = preferences.omniphonyEnabled::set,
    title = { Text(stringResource(R.string.pref_audio_omniphony_title)) },
    summary = { Text(stringResource(R.string.pref_audio_omniphony_summary)) },
  )

  PreferenceDivider()
  val keepConfig by preferences.omniphonyKeepConfig.collectAsState()
  val editable = available && enabled && !keepConfig
  val output by preferences.omniphonyOutput.collectAsState()
  OmniphonyChoice(
    R.string.pref_audio_omniphony_output,
    output,
    OmniphonyOutput.entries,
    OmniphonyOutput::title,
    editable,
    preferences.omniphonyOutput::set,
    hint = R.string.pref_audio_omniphony_speakers_summary.takeUnless { output.isBinaural },
  )

  val roomLayout by preferences.omniphonyVirtualRoomLayout.collectAsState()
  if (output == OmniphonyOutput.VirtualRoom) {
    PreferenceDivider()
    OmniphonyChoice(
      R.string.pref_audio_omniphony_virtual_room_layout,
      roomLayout,
      speakerLayouts,
      OmniphonyOutput::title,
      editable,
      preferences.omniphonyVirtualRoomLayout::set,
    )
  }

  if (output == OmniphonyOutput.Custom || (output == OmniphonyOutput.VirtualRoom && roomLayout == OmniphonyOutput.Custom)) {
    PreferenceDivider()
    val name by preferences.omniphonyCustomLayoutName.collectAsState()
    OmniphonyFilePreference(
      R.string.pref_audio_omniphony_import_layout,
      name,
      Omniphony.CUSTOM_LAYOUT_FILE,
      editable,
      preferences.omniphonyCustomLayoutName::set,
    )
  }

  if (output.isBinaural) {
    PreferenceDivider()
    val hrtf by preferences.omniphonyHrtf.collectAsState()
    OmniphonyChoice(
      R.string.pref_audio_omniphony_hrtf,
      hrtf,
      OmniphonyHrtf.entries,
      OmniphonyHrtf::title,
      editable,
      preferences.omniphonyHrtf::set,
    )
    when (hrtf) {
      OmniphonyHrtf.SofaFile -> {
        PreferenceDivider()
        val name by preferences.omniphonyHrtfFileName.collectAsState()
        OmniphonyFilePreference(
          R.string.pref_audio_omniphony_import_hrtf,
          name,
          Omniphony.HRTF_FILE,
          editable,
          preferences.omniphonyHrtfFileName::set,
        )
      }
      OmniphonyHrtf.BrirRoom -> {
        PreferenceDivider()
        val name by preferences.omniphonyBrirFileName.collectAsState()
        OmniphonyFilePreference(
          R.string.pref_audio_omniphony_import_brir,
          name,
          Omniphony.BRIR_FILE,
          editable,
          preferences.omniphonyBrirFileName::set,
        )
      }
      else -> Unit
    }

    val context = LocalContext.current
    if (remember(context) { HeadTrackingSender.isSupported(context) }) {
      PreferenceDivider()
      val tracking by preferences.omniphonyHeadTracking.collectAsState()
      SwitchPreference(
        modifier = Modifier.settingsSearchTarget(R.string.pref_audio_omniphony_head_tracking),
        value = tracking,
        enabled = editable,
        onValueChange = preferences.omniphonyHeadTracking::set,
        title = { Text(stringResource(R.string.pref_audio_omniphony_head_tracking)) },
        summary = { Text(stringResource(R.string.pref_audio_omniphony_head_tracking_summary)) },
      )
    }
  }

  PreferenceDivider()
  val objectsOnly by preferences.omniphonyObjectsOnly.collectAsState()
  SwitchPreference(
    modifier = Modifier.settingsSearchTarget(R.string.pref_audio_omniphony_objects_only),
    value = objectsOnly,
    enabled = available && enabled,
    onValueChange = preferences.omniphonyObjectsOnly::set,
    title = { Text(stringResource(R.string.pref_audio_omniphony_objects_only)) },
    summary = { Text(stringResource(R.string.pref_audio_omniphony_objects_only_summary)) },
  )

  if (!objectsOnly) {
    PreferenceDivider()
    val placement by preferences.omniphonyPlacement.collectAsState()
    OmniphonyChoice(
      R.string.pref_audio_omniphony_placement,
      placement,
      OmniphonyPlacement.entries,
      OmniphonyPlacement::title,
      editable,
      preferences.omniphonyPlacement::set,
    )
    if (!output.isBinaural) {
      PreferenceDivider()
      val heightGen by preferences.omniphonyHeightGen.collectAsState()
      OmniphonyChoice(
        R.string.pref_audio_omniphony_height,
        heightGen,
        OmniphonyHeightGen.entries,
        OmniphonyHeightGen::title,
        editable,
        preferences.omniphonyHeightGen::set,
        hint = R.string.pref_audio_omniphony_height_summary,
      )
    }
  }

  PreferenceDivider()
  SwitchPreference(
    modifier = Modifier.settingsSearchTarget(R.string.pref_audio_omniphony_keep_config),
    value = keepConfig,
    enabled = available && enabled,
    onValueChange = preferences.omniphonyKeepConfig::set,
    title = { Text(stringResource(R.string.pref_audio_omniphony_keep_config)) },
    summary = { Text(stringResource(R.string.pref_audio_omniphony_keep_config_summary)) },
  )
}

@Composable
private fun <T> OmniphonyChoice(
  @StringRes title: Int,
  value: T,
  choices: List<T>,
  label: (T) -> Int,
  enabled: Boolean,
  onChange: (T) -> Unit,
  @StringRes hint: Int? = null,
) {
  ExpressivePreferenceItem {
    AppListPreference(
      modifier = Modifier.settingsSearchTarget(title),
      value = value,
      values = choices,
      onValueChange = onChange,
      enabled = enabled,
      valueToText = { AnnotatedString(stringResource(label(it))) },
      title = { Text(stringResource(title)) },
      summary = {
        Column {
          Text(stringResource(label(value)))
          if (hint != null) Text(stringResource(hint))
        }
      },
    )
  }
}

@Composable
private fun OmniphonyFilePreference(
  @StringRes title: Int,
  name: String,
  fileName: String,
  enabled: Boolean,
  onImported: (String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var importing by remember { mutableStateOf(false) }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    importing = true
    scope.launch {
      try {
        val imported = importLock.withLock { withContext(Dispatchers.IO) { importOmniphonyFile(context, uri, fileName) } }
        onImported(imported)
      } catch (error: CancellationException) {
        throw error
      } catch (_: Exception) {
        Toast.makeText(context, R.string.pref_audio_omniphony_import_failed, Toast.LENGTH_LONG).show()
      } finally {
        importing = false
      }
    }
  }
  ExpressivePreferenceItem {
    AppPreference(
      title = { Text(stringResource(title)) },
      enabled = enabled && !importing,
      summary = { Text(name.ifBlank { stringResource(R.string.pref_audio_omniphony_no_file) }) },
      onClick = { picker.launch(arrayOf("*/*")) },
      action = PreferenceAction.Dialog,
    )
  }
}

private suspend fun importOmniphonyFile(context: Context, uri: Uri, fileName: String): String {
  val resolver = context.contentResolver
  val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
    if (cursor.moveToFirst()) cursor.getString(0) else null
  }
  val isLayout = fileName == Omniphony.CUSTOM_LAYOUT_FILE
  name?.substringAfterLast('.', "")?.takeIf(String::isNotEmpty)?.let { extension ->
    check(if (isLayout) extension.equals("yaml", true) || extension.equals("yml", true) else extension.equals("sofa", true))
  }
  val directory = File(context.filesDir, "orender")
  check(directory.isDirectory || directory.mkdirs())
  val file = AtomicFile(directory.resolve(fileName))
  val stream = file.startWrite()
  try {
    val limit = if (isLayout) 1L * 1024 * 1024 else 512L * 1024 * 1024
    checkNotNull(resolver.openInputStream(uri)).use { input ->
      val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
      var total = 0L
      while (true) {
        currentCoroutineContext().ensureActive()
        val bytes = input.read(buffer)
        if (bytes < 0) break
        total += bytes
        check(total <= limit)
        stream.write(buffer, 0, bytes)
      }
      check(total > 0)
    }
    file.finishWrite(stream)
  } catch (error: Exception) {
    file.failWrite(stream)
    throw error
  }
  return name?.takeIf(String::isNotBlank)?.take(100) ?: fileName
}
