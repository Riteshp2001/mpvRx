// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.sync

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import app.gyrolet.mpvrx.preferences.preference.defaultSharedPreferences

/**
 * Stamps the time a syncable preference last changed, which is how a settings sync decides whose
 * snapshot is newer. Changes made by a sync itself are ignored, or two devices would keep
 * handing each other a "newer" copy of the same settings.
 */
internal class SyncSettingsTracker(
  context: Context,
  private val store: DeviceSyncStore,
) : SharedPreferences.OnSharedPreferenceChangeListener {
  private val preferences = context.applicationContext.defaultSharedPreferences()

  @Volatile private var ignoreUntil = 0L

  fun start() {
    preferences.registerOnSharedPreferenceChangeListener(this)
  }

  /** Listener callbacks arrive on the main thread shortly after a write, so cover that delay. */
  fun ignoreChangesFor(milliseconds: Long) {
    ignoreUntil = SystemClock.elapsedRealtime() + milliseconds
  }

  override fun onSharedPreferenceChanged(
    sharedPreferences: SharedPreferences?,
    key: String?,
  ) {
    if (key == null || SystemClock.elapsedRealtime() < ignoreUntil) return
    if (SyncSettingsFilter.isDeviceSpecific(key)) return
    store.settingsModifiedAt = System.currentTimeMillis()
  }
}
