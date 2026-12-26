// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.sync

import android.content.Context

/** How often auto-sync looks for paired devices while the app is open. */
internal enum class AutoSyncFrequency(
  val intervalMs: Long,
) {
  OnOpen(0L),
  Every15Minutes(15 * 60_000L),
  Hourly(60 * 60_000L),
  Daily(24 * 60 * 60_000L),
}

/** What this device shares and accepts. A section only syncs when it is on at both ends. */
internal data class SyncConfig(
  val acceptIncoming: Boolean = false,
  val settings: Boolean = true,
  val history: Boolean = true,
  val library: Boolean = true,
  val servers: Boolean = true,
  val credentials: Boolean = false,
  val autoSync: Boolean = false,
  val frequency: AutoSyncFrequency = AutoSyncFrequency.Hourly,
)

/**
 * Device sync choices live in their own file, like the pairing secrets, so a settings export or
 * backup never carries one device's sync setup to another.
 */
internal class DeviceSyncStore(
  context: Context,
) {
  private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

  val acceptIncoming: Boolean
    get() = prefs.getBoolean(KEY_ACCEPT_INCOMING, false)

  fun load(): SyncConfig =
    SyncConfig(
      acceptIncoming = acceptIncoming,
      settings = prefs.getBoolean(KEY_SETTINGS, true),
      history = prefs.getBoolean(KEY_HISTORY, true),
      library = prefs.getBoolean(KEY_LIBRARY, true),
      servers = prefs.getBoolean(KEY_SERVERS, true),
      credentials = prefs.getBoolean(KEY_CREDENTIALS, false),
      autoSync = prefs.getBoolean(KEY_AUTO_SYNC, false),
      frequency =
        AutoSyncFrequency.entries.firstOrNull { it.name == prefs.getString(KEY_FREQUENCY, null) }
          ?: AutoSyncFrequency.Hourly,
    )

  fun save(config: SyncConfig) {
    prefs
      .edit()
      .putBoolean(KEY_ACCEPT_INCOMING, config.acceptIncoming)
      .putBoolean(KEY_SETTINGS, config.settings)
      .putBoolean(KEY_HISTORY, config.history)
      .putBoolean(KEY_LIBRARY, config.library)
      .putBoolean(KEY_SERVERS, config.servers)
      .putBoolean(KEY_CREDENTIALS, config.credentials)
      .putBoolean(KEY_AUTO_SYNC, config.autoSync)
      .putString(KEY_FREQUENCY, config.frequency.name)
      .apply()
  }

  /** When this device's syncable settings last changed; the newer snapshot wins a settings sync. */
  var settingsModifiedAt: Long
    get() = prefs.getLong(KEY_SETTINGS_MODIFIED_AT, 0L)
    set(value) {
      prefs.edit().putLong(KEY_SETTINGS_MODIFIED_AT, value).apply()
    }

  fun lastSyncAt(deviceId: String): Long = prefs.getLong("$KEY_LAST_SYNC_PREFIX$deviceId", 0L)

  fun setLastSyncAt(
    deviceId: String,
    time: Long,
  ) {
    prefs.edit().putLong("$KEY_LAST_SYNC_PREFIX$deviceId", time).apply()
  }

  fun forget(deviceId: String) {
    prefs.edit().remove("$KEY_LAST_SYNC_PREFIX$deviceId").apply()
  }

  private companion object {
    const val FILE = "device_sync"
    const val KEY_ACCEPT_INCOMING = "accept_incoming"
    const val KEY_SETTINGS = "sync_settings"
    const val KEY_HISTORY = "sync_history"
    const val KEY_LIBRARY = "sync_library"
    const val KEY_SERVERS = "sync_servers"
    const val KEY_CREDENTIALS = "sync_credentials"
    const val KEY_AUTO_SYNC = "auto_sync"
    const val KEY_FREQUENCY = "auto_sync_frequency"
    const val KEY_SETTINGS_MODIFIED_AT = "settings_modified_at"
    const val KEY_LAST_SYNC_PREFIX = "last_sync_"
  }
}
