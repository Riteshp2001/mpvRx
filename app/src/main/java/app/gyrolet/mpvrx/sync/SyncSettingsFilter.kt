// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.sync

import app.gyrolet.mpvrx.preferences.AdvancedPreferences
import app.gyrolet.mpvrx.preferences.BrowserPreferences
import app.gyrolet.mpvrx.preferences.preference.isRetiredPreference

/** Decides which preference keys travel in a settings sync. */
internal object SyncSettingsFilter {
  // URI and path preferences point into one device's storage and mean nothing on another.
  private val deviceLocation = Regex("""(^|_)(uri|uris)(_|$)""")

  // Ends in "_path" but is a display option, not a location.
  private val portablePaths = setOf("show_folder_path")

  private val deviceKeys =
    setOf(
      "base_storage_folder",
      "blacklisted_folders",
      "blacklisted_audio_folders",
      "whitelisted_folders",
      "pinned_folders",
      "sub_fonts_folder",
      "sub_save_folder",
      "last_snapshot_folder_id",
      "download_location_child_name",
      "ytdl_cookies_file",
    )

  private val secretWords = listOf("api_key", "cookie", "token", "password", "secret")

  /** Never leaves a device: storage locations, and the secure folder's PIN and recovery data. */
  fun isDeviceSpecific(key: String): Boolean =
    isRetiredPreference(key) ||
      key == BrowserPreferences.ONBOARDING_COMPLETED_KEY ||
      key == BrowserPreferences.JELLYFIN_LAST_SERVER_ID_KEY ||
      // Clipboard access is a choice on the receiving device, not a remote setting.
      key == BrowserPreferences.SUGGEST_CLIPBOARD_LINKS_KEY ||
      key == AdvancedPreferences.AUTO_BACKUP_ENABLED_KEY ||
      key == AdvancedPreferences.AUTO_BACKUP_FOLDER_URI_KEY ||
      key in deviceKeys ||
      key.startsWith("secure_folder_") ||
      key.startsWith("download_location_") ||
      (key.endsWith("_path") && key !in portablePaths) ||
      deviceLocation.containsMatchIn(key)

  /** API keys and sign-in cookies; shared only when credential sync is on at both ends. */
  fun isSecret(key: String): Boolean = secretWords.any { key.contains(it) }

  fun isSyncable(
    key: String,
    includeSecrets: Boolean,
  ): Boolean = !isDeviceSpecific(key) && (includeSecrets || !isSecret(key))
}
