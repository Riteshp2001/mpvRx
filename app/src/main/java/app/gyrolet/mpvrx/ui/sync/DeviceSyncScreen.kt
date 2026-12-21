// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.sync

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton
import app.gyrolet.mpvrx.sync.AutoSyncFrequency
import app.gyrolet.mpvrx.sync.DeviceSyncManager
import app.gyrolet.mpvrx.sync.SyncActivity
import app.gyrolet.mpvrx.sync.SyncDevice
import app.gyrolet.mpvrx.sync.SyncFailure
import app.gyrolet.mpvrx.sync.SyncMode
import app.gyrolet.mpvrx.sync.SyncProgress
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.preferences.PreferenceCard
import app.gyrolet.mpvrx.ui.preferences.PreferenceSectionHeader
import app.gyrolet.mpvrx.ui.preferences.PreferenceSectionPosition
import app.gyrolet.mpvrx.ui.preferences.ProvideExpressivePreferenceLocals
import app.gyrolet.mpvrx.ui.preferences.ScrollableSettingsScreen
import app.gyrolet.mpvrx.ui.preferences.SettingsTopAppBar
import app.gyrolet.mpvrx.ui.preferences.components.AppListPreference
import app.gyrolet.mpvrx.ui.preferences.components.AppPreference
import app.gyrolet.mpvrx.ui.preferences.components.PreferenceAction
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.preferences.settingsContentPadding
import app.gyrolet.mpvrx.ui.preferences.settingsContentWindowInsets
import app.gyrolet.mpvrx.ui.tv.tvContentFocus
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.popSafely
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

/** Finds other MPVRX devices on the network, pairs with them and syncs settings, history and more. */
@Serializable
object DeviceSyncScreen : ScrollableSettingsScreen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val backStack = LocalBackStack.current
    val manager = koinInject<DeviceSyncManager>()
    val config by manager.config.collectAsState()
    val devices by manager.devices.collectAsState()
    val activity by manager.activity.collectAsState()
    var pendingOverwrite by remember { mutableStateOf<Pair<SyncDevice, String>?>(null) }

    DisposableEffect(manager) {
      manager.startDiscovery()
      onDispose { manager.stopDiscovery() }
    }
    // A finished result stays up long enough to read, then clears.
    LaunchedEffect(activity) {
      val progress = activity?.progress
      if (progress is SyncProgress.Done || progress is SyncProgress.Failed) {
        delay(RESULT_VISIBLE_MS)
        manager.dismissActivity()
      }
    }

    pendingOverwrite?.let { (device, mode) ->
      OverwriteDialog(
        deviceName = device.name,
        send = mode == SyncMode.PUSH,
        onConfirm = {
          manager.sync(device, mode)
          pendingOverwrite = null
        },
        onDismiss = { pendingOverwrite = null },
      )
    }

    Scaffold(
      contentWindowInsets = settingsContentWindowInsets(),
      topBar = {
        SettingsTopAppBar(
          title = stringResource(R.string.sync_settings_title),
          onBack = { backStack.popSafely() },
        )
      },
    ) { padding ->
      ProvideExpressivePreferenceLocals {
        LazyColumn(
          contentPadding = settingsContentPadding(PaddingValues(bottom = 24.dp)),
          modifier = Modifier.fillMaxSize().tvContentFocus().padding(padding),
        ) {
          item(key = "this_device_header") {
            PreferenceSectionHeader(
              title = stringResource(R.string.sync_section_this_device),
              position = PreferenceSectionPosition.First,
              topPadding = 8.dp,
            )
          }
          item(key = "this_device") {
            PreferenceCard {
              SwitchPreference(
                value = config.acceptIncoming,
                onValueChange = { value -> manager.updateConfig { it.copy(acceptIncoming = value) } },
                title = { Text(stringResource(R.string.sync_accept_title)) },
                summary = {
                  Text(
                    stringResource(R.string.sync_accept_summary, manager.ownName),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                },
                icon = { Icon(Icons.RoundedFilled.Devices, contentDescription = null) },
              )
            }
          }

          item(key = "devices_header") {
            PreferenceSectionHeader(
              title = stringResource(R.string.sync_section_devices),
              position = PreferenceSectionPosition.Middle,
            )
          }
          if (devices.isEmpty()) {
            item(key = "devices_empty") {
              PreferenceCard {
                AppPreference(
                  title = { Text(stringResource(R.string.sync_searching)) },
                  summary = {
                    Text(
                      stringResource(R.string.sync_no_devices),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  },
                  icon = { CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp) },
                  action = PreferenceAction.None,
                )
              }
            }
          }
          items(devices, key = { "device_${it.deviceId}" }) { device ->
            Column(modifier = Modifier.padding(bottom = 12.dp)) {
              DeviceCard(
                device = device,
                activity = activity?.takeIf { it.deviceId == device.deviceId },
                busy = activity?.progress.let { it is SyncProgress.Connecting || it is SyncProgress.AwaitingApproval },
                onPair = { manager.pair(device) },
                onSync = { manager.sync(device, SyncMode.MERGE) },
                onSend = { pendingOverwrite = device to SyncMode.PUSH },
                onGet = { pendingOverwrite = device to SyncMode.PULL },
                onUnpair = { manager.unpair(device) },
              )
            }
          }

          item(key = "what_header") {
            PreferenceSectionHeader(
              title = stringResource(R.string.sync_section_what),
              position = PreferenceSectionPosition.Middle,
            )
          }
          item(key = "what") {
            PreferenceCard {
              SyncToggle(R.string.sync_what_settings, R.string.sync_what_settings_summary, config.settings) { value ->
                manager.updateConfig { it.copy(settings = value) }
              }
              SyncToggle(R.string.sync_what_history, R.string.sync_what_history_summary, config.history) { value ->
                manager.updateConfig { it.copy(history = value) }
              }
              SyncToggle(R.string.sync_what_library, R.string.sync_what_library_summary, config.library) { value ->
                manager.updateConfig { it.copy(library = value) }
              }
              SyncToggle(R.string.sync_what_servers, R.string.sync_what_servers_summary, config.servers) { value ->
                manager.updateConfig { it.copy(servers = value) }
              }
              SyncToggle(
                R.string.sync_what_credentials,
                R.string.sync_what_credentials_summary,
                config.credentials,
              ) { value -> manager.updateConfig { it.copy(credentials = value) } }
            }
          }

          item(key = "auto_header") {
            PreferenceSectionHeader(
              title = stringResource(R.string.sync_section_auto),
              position = PreferenceSectionPosition.Last,
            )
          }
          item(key = "auto") {
            PreferenceCard {
              SwitchPreference(
                value = config.autoSync,
                onValueChange = { value -> manager.updateConfig { it.copy(autoSync = value) } },
                title = { Text(stringResource(R.string.sync_auto_title)) },
                summary = {
                  Text(
                    stringResource(R.string.sync_auto_summary),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                },
                icon = { Icon(Icons.RoundedFilled.Sync, contentDescription = null) },
              )
              AppListPreference(
                value = config.frequency,
                onValueChange = { value -> manager.updateConfig { it.copy(frequency = value) } },
                values = AutoSyncFrequency.entries,
                title = { Text(stringResource(R.string.sync_frequency_title)) },
                summary = {
                  Text(
                    frequencyLabel(config.frequency),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                },
                enabled = config.autoSync,
                icon = { Icon(Icons.RoundedFilled.History, contentDescription = null) },
                valueToText = { AnnotatedString(frequencyLabel(it)) },
              )
            }
          }
        }
      }
    }
  }
}

private const val RESULT_VISIBLE_MS = 8_000L

@Composable
private fun frequencyLabel(frequency: AutoSyncFrequency): String =
  stringResource(
    when (frequency) {
      AutoSyncFrequency.OnOpen -> R.string.sync_frequency_open
      AutoSyncFrequency.Every15Minutes -> R.string.sync_frequency_15
      AutoSyncFrequency.Hourly -> R.string.sync_frequency_hourly
      AutoSyncFrequency.Daily -> R.string.sync_frequency_daily
    },
  )

@Composable
private fun SyncToggle(
  titleRes: Int,
  summaryRes: Int,
  value: Boolean,
  onValueChange: (Boolean) -> Unit,
) {
  SwitchPreference(
    value = value,
    onValueChange = onValueChange,
    title = { Text(stringResource(titleRes)) },
    summary = { Text(stringResource(summaryRes), color = MaterialTheme.colorScheme.onSurfaceVariant) },
  )
}

@Composable
private fun DeviceCard(
  device: SyncDevice,
  activity: SyncActivity?,
  busy: Boolean,
  onPair: () -> Unit,
  onSync: () -> Unit,
  onSend: () -> Unit,
  onGet: () -> Unit,
  onUnpair: () -> Unit,
) {
  val state =
    when {
      !device.paired -> stringResource(R.string.sync_device_not_paired)
      device.lastSyncAt == 0L -> stringResource(R.string.sync_device_never_synced)
      else ->
        stringResource(
          R.string.sync_device_last_synced,
          DateUtils
            .getRelativeTimeSpanString(device.lastSyncAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            .toString(),
        )
    }
  val presence =
    stringResource(if (device.online) R.string.sync_device_online else R.string.sync_device_offline)
  var menuOpen by remember { mutableStateOf(false) }

  PreferenceCard {
    AppPreference(
      title = { Text(device.name, fontWeight = FontWeight.SemiBold) },
      summary = { Text("$presence · $state", color = MaterialTheme.colorScheme.onSurfaceVariant) },
      icon = { Icon(Icons.RoundedFilled.Smartphone, contentDescription = null) },
      action = PreferenceAction.None,
    )
    if (activity != null) {
      ActivityLine(activity)
    }
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (device.paired) {
        Button(onClick = onSync, enabled = !busy && device.reachable) {
          Icon(Icons.RoundedFilled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.sync_action_sync_now))
        }
        Spacer(Modifier.weight(1f))
        Column {
          IconButton(onClick = { menuOpen = true }) {
            Icon(
              Icons.RoundedFilled.MoreVert,
              contentDescription = stringResource(R.string.sync_action_more),
            )
          }
          DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
              text = { Text(stringResource(R.string.sync_action_send)) },
              leadingIcon = { Icon(Icons.RoundedFilled.Upload, contentDescription = null) },
              enabled = !busy && device.reachable,
              onClick = {
                menuOpen = false
                onSend()
              },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.sync_action_get)) },
              leadingIcon = { Icon(Icons.RoundedFilled.Download, contentDescription = null) },
              enabled = !busy && device.reachable,
              onClick = {
                menuOpen = false
                onGet()
              },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.sync_action_unpair)) },
              leadingIcon = { Icon(Icons.RoundedFilled.LinkOff, contentDescription = null) },
              onClick = {
                menuOpen = false
                onUnpair()
              },
            )
          }
        }
      } else {
        FilledTonalButton(onClick = onPair, enabled = !busy && device.reachable) {
          Icon(Icons.RoundedFilled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.sync_action_pair))
        }
      }
    }
  }
}

@Composable
private fun ActivityLine(activity: SyncActivity) {
  val name = activity.deviceName
  val failed = activity.progress is SyncProgress.Failed
  Column(
    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (activity.progress is SyncProgress.Connecting || activity.progress is SyncProgress.AwaitingApproval) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
      }
      Text(
        text =
          when (val progress = activity.progress) {
            SyncProgress.Connecting -> stringResource(R.string.sync_status_connecting, name)
            is SyncProgress.AwaitingApproval -> stringResource(R.string.sync_status_confirm, name)
            is SyncProgress.Done ->
              if (progress.summary == null) {
                stringResource(R.string.sync_status_paired, name)
              } else {
                stringResource(R.string.sync_status_done, name) + " · " +
                  if (progress.summary.total == 0) {
                    stringResource(R.string.sync_status_nothing_new)
                  } else {
                    stringResource(R.string.sync_status_changed, progress.summary.total)
                  }
              }
            is SyncProgress.Failed -> stringResource(failureRes(progress.failure), name)
          },
        style = MaterialTheme.typography.bodyMedium,
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
      )
    }
    (activity.progress as? SyncProgress.AwaitingApproval)?.let { waiting ->
      Text(
        waiting.code.chunked(3).joinToString(" "),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
      )
    }
  }
}

private fun failureRes(failure: SyncFailure): Int =
  when (failure) {
    SyncFailure.Unreachable -> R.string.sync_error_unreachable
    SyncFailure.Denied -> R.string.sync_error_denied
    SyncFailure.Busy -> R.string.sync_error_busy
    SyncFailure.Verification -> R.string.sync_error_verification
    SyncFailure.Unsupported -> R.string.sync_error_unsupported
    SyncFailure.Failed -> R.string.sync_error_failed
  }

@Composable
private fun OverwriteDialog(
  deviceName: String,
  send: Boolean,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AppAlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        stringResource(
          if (send) R.string.sync_overwrite_send_title else R.string.sync_overwrite_get_title,
          deviceName,
        ),
      )
    },
    text = {
      Text(
        stringResource(
          if (send) R.string.sync_overwrite_send_message else R.string.sync_overwrite_get_message,
          deviceName,
        ),
      )
    },
    confirmButton = {
      AppDialogTextButton(onClick = onConfirm) { Text(stringResource(R.string.sync_overwrite_confirm)) }
    },
    dismissButton = {
      AppDialogTextButton(onClick = onDismiss) { Text(stringResource(R.string.sync_overwrite_cancel)) }
    },
  )
}
