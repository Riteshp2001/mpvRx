// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import app.gyrolet.mpvrx.preferences.OmniphonyOutput
import java.io.File

/** Options shared by the audio and video players, applied before libmpv opens its first track. */
internal data class Omniphony(
  val output: OmniphonyOutput,
  val oscPort: Int?,
) {
  fun applyTo(context: Context) {
    runCatching {
      val libraries = File(context.applicationInfo.nativeLibraryDir)
      val engine = libraries.resolve("liborender.so")
      val bridges = listOf("dolby", "dts", "iamf").map { libraries.resolve("libharletty_${it}_bridge.so") }
      check(engine.isFile && bridges.all(File::isFile)) { "Missing Omniphony native libraries" }

      val config = AtomicFile(context.filesDir.resolve("orender/config.yaml"))
      val layout = output.layout
      val yaml =
        if (layout == null) {
          context.assets.open("orender/config.yaml").bufferedReader().use { it.readText().trimEnd() } +
            "\n  osc: ${oscPort != null}\n"
        } else {
          // Use speaker names so libmpv can negotiate positional channels with Android's output.
          val speakers = context.assets.open("orender/layouts/$layout.yaml").bufferedReader().use { it.readText() }
          buildString {
            appendLine("render:")
            appendLine("  osc: ${oscPort != null}")
            appendLine("  output_channel_mapping: by_name")
            appendLine("  current_layout:")
            speakers.lineSequence().filter(String::isNotBlank).forEach { appendLine("    $it") }
          }
        }
      // AtomicFile does not create parent directories; without this the write
      // fails and no Omniphony options are ever applied.
      config.baseFile.parentFile.mkdirs()
      // The engine restores a live-state sidecar over config.yaml when one
      // exists; drop it so the output chosen here is the one that boots.
      config.baseFile.resolveSibling("config.live.yaml").delete()
      val stream = config.startWrite()
      try {
        stream.write(yaml.toByteArray())
        config.finishWrite(stream)
      } catch (error: Exception) {
        config.failWrite(stream)
        throw error
      }

      val options = buildList {
        add("ad-orender-library" to engine.absolutePath)
        add("ad-orender-bridge-path" to bridges.joinToString(File.pathSeparator) { it.absolutePath })
        add("ad-orender-config" to config.baseFile.absolutePath)
        oscPort?.let {
          add("ad-orender-osc" to "yes")
          add("ad-orender-osc-bind" to "127.0.0.1")
          add("ad-orender-osc-rx-port" to it.toString())
        }
        // Activate only after every prerequisite succeeds; mpv handles per-codec fallback.
        add("ad" to "orender")
      }
      options.forEach { (name, value) ->
        check(PlaybackSession.setOptionString(name, value) >= 0) { "libmpv rejected $name" }
      }
    }.onFailure { Log.w("Omniphony", "Could not configure spatial audio", it) }
  }
}
