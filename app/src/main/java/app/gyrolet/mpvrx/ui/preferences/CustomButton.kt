// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.preferences

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class CustomButtonScriptLanguage(
  val displayName: String,
) {
  LUA("Lua"),
  JS("JavaScript"),
}

@Serializable
data class CustomButton(
  val id: String = UUID.randomUUID().toString(),
  val title: String,
  val content: String,
  val longPressContent: String = "",
  val onStartup: String = "",
  val enabled: Boolean = true,
  val scriptLanguage: CustomButtonScriptLanguage = CustomButtonScriptLanguage.LUA,
)

@Serializable
data class CustomButtonSlots(
  val slots: List<CustomButton?> = List(8) { null },
)
