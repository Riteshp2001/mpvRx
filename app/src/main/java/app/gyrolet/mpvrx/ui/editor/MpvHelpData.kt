/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * The upstream manual and the bundled Android extension reference share this catalog.
 */
package app.gyrolet.mpvrx.ui.editor

import app.gyrolet.mpvrx.BuildConfig
import kotlinx.serialization.Serializable

@Serializable
enum class HelpEntryKind(
  val label: String,
) {
  OPTION("mpv.conf Option"),
  COMMAND("Input Command"),
  PROPERTY("Property"),
  JS_API("JavaScript API"),
}

@Serializable
enum class MpvNativeBuild {
  ALL,
  FONGMI,
}

@Serializable
data class HelpEntry(
  val name: String,
  val kind: HelpEntryKind,
  val category: String,
  val signature: String,
  val description: String,
  val androidCompatible: Boolean = true,
  val androidNote: String? = null,
  val nativeBuild: MpvNativeBuild? = null,
  val hostOnly: Boolean = false,
) {
  val isInCurrentBuild: Boolean
    get() = nativeBuild != MpvNativeBuild.FONGMI || BuildConfig.MPV_SUPPORTS_FONGMI_EXTENSIONS

  val canInsertInEditor: Boolean
    get() = isInCurrentBuild && !hostOnly
}

data class HelpCategory(
  val name: String,
  val entries: List<HelpEntry>,
)
