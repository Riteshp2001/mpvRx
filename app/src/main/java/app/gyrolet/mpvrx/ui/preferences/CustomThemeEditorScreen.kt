/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.popUpTo
import app.gyrolet.mpvrx.ui.utils.replaceTop
import kotlinx.serialization.Serializable

/** Compatibility key for Android restoring navigation after an app update. No editor remains. */
@Serializable
data class CustomThemeEditorScreen(
  val themeName: String? = null,
) : ScrollableSettingsScreen {
  @Composable
  override fun Content() {
    val backStack = LocalBackStack.current
    LaunchedEffect(backStack) {
      if (backStack.lastOrNull() == this@CustomThemeEditorScreen) {
        if (!backStack.popUpTo { it == AppearancePreferencesScreen }) {
          backStack.replaceTop(AppearancePreferencesScreen)
        }
      }
    }
  }
}
