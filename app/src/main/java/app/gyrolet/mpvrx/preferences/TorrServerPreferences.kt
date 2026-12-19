/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import app.gyrolet.mpvrx.domain.torrserver.TorrServerEndpoint
import app.gyrolet.mpvrx.preferences.preference.Preference
import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class TorrServerPreferences(
  preferenceStore: PreferenceStore,
) {
  private val json = Json { ignoreUnknownKeys = true }

  val servers: Preference<List<TorrServerEndpoint>> =
    preferenceStore.getObject(
      key = "torrserver_endpoints",
      defaultValue = emptyList(),
      serializer = { value -> json.encodeToString(value) },
      deserializer = { value ->
        runCatching { json.decodeFromString<List<TorrServerEndpoint>>(value) }
          .getOrDefault(emptyList())
      },
    )

  val selectedServerId: Preference<String> =
    preferenceStore.getString(key = "torrserver_selected_id", defaultValue = "")

  @Synchronized
  fun upsert(endpoint: TorrServerEndpoint) {
    val current = servers.get()
    val updated =
      if (current.any { it.id == endpoint.id }) {
        current.map { if (it.id == endpoint.id) endpoint else it }
      } else {
        current + endpoint
      }
    servers.set(updated)
    if (selectedServerId.get().isBlank()) selectedServerId.set(endpoint.id)
  }

  @Synchronized
  fun remove(id: String) {
    val updated = servers.get().filterNot { it.id == id }
    servers.set(updated)
    if (selectedServerId.get() == id) selectedServerId.set(updated.firstOrNull()?.id.orEmpty())
  }

  fun select(id: String) {
    selectedServerId.set(id)
  }
}
