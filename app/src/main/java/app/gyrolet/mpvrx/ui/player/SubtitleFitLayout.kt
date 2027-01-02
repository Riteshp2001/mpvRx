// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

internal class SubtitleFitLayout {
  private val originals = mutableMapOf<String, String>()

  fun apply(
    property: String,
    enabled: Boolean,
    configOwned: Boolean,
    read: () -> String?,
    write: (String) -> Unit,
  ) {
    if (configOwned) return
    val original = originals[property]
    if (enabled) {
      if (original != null) return
      val current = read() ?: return
      if (current != "no") {
        write("no")
        if (read() == "no") originals[property] = current
      }
    } else if (original != null) {
      val current = read() ?: return
      if (current != "no") {
        originals.remove(property)
      } else {
        write(original)
        if (read() == original) originals.remove(property)
      }
    }
  }

  fun reset() = originals.clear()

  data class Request(
    val matchSizeWithVideo: Boolean,
    val insideVideo: Boolean,
  )

  companion object {
    fun request(
      portrait: Boolean,
      inPip: Boolean,
      matchSize: Boolean,
      insideVideo: Boolean,
    ): Request = Request(portrait && !inPip && matchSize, !inPip && insideVideo)
  }
}
