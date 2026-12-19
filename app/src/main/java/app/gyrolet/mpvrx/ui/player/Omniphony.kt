// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import app.gyrolet.mpvrx.preferences.OmniphonyHeightGen
import app.gyrolet.mpvrx.preferences.OmniphonyHrtf
import app.gyrolet.mpvrx.preferences.OmniphonyOutput
import app.gyrolet.mpvrx.preferences.OmniphonyPlacement
import org.json.JSONObject
import java.io.File

/** Options shared by the audio and video players, applied before libmpv opens its first track. */
internal data class Omniphony(
  val output: OmniphonyOutput,
  val virtualRoomLayout: OmniphonyOutput,
  val objectsOnly: Boolean,
  val keepConfig: Boolean,
  val hrtf: OmniphonyHrtf,
  val placement: OmniphonyPlacement,
  val heightGen: OmniphonyHeightGen,
  val headTracking: Boolean,
) {
  val tracksHeadMotion: Boolean get() = headTracking && output.isBinaural && !keepConfig

  private val speakerLayout: OmniphonyOutput
    get() = if (output == OmniphonyOutput.VirtualRoom) virtualRoomLayout else output

  /** Reimporting a file must invalidate a warm core even if the selected mode is unchanged. */
  fun configurationKey(context: Context): String {
    val files = buildList {
      if (keepConfig) add("config.yaml")
      if (speakerLayout == OmniphonyOutput.Custom) add(CUSTOM_LAYOUT_FILE)
      if (output.isBinaural) hrtfFileName()?.let { add(it) }
    }
    val fileVersions = files.joinToString { name ->
      val file = File(context.filesDir, "orender/$name")
      "${file.lastModified()}:${file.length()}"
    }
    return "$this:$fileVersions"
  }

  fun applyTo(context: Context) {
    runCatching {
      val libraries = File(context.applicationInfo.nativeLibraryDir)
      val engine = libraries.resolve("liborender.so")
      val bridges = listOf("dolby", "dts", "iamf").map { libraries.resolve("libharletty_${it}_bridge.so") }
      check(engine.isFile && bridges.all(File::isFile)) { "Missing Omniphony native libraries" }

      val config = AtomicFile(context.filesDir.resolve("orender/config.yaml"))
      if (!keepConfig || !config.baseFile.isFile) {
        writeConfig(config, buildYaml(context))
      }

      val options = buildList {
        add("ad-orender-library" to engine.absolutePath)
        add("ad-orender-bridge-path" to bridges.joinToString(File.pathSeparator) { it.absolutePath })
        add("ad-orender-config" to config.baseFile.absolutePath)
        if (objectsOnly) add("ad-orender-channel-mode" to "host")
        if (tracksHeadMotion) {
          // Internal plumbing for the sensor sender: fixed loopback port, no settings UI.
          add("ad-orender-osc" to "yes")
          add("ad-orender-osc-bind" to "127.0.0.1")
          add("ad-orender-osc-rx-port" to HEAD_TRACKING_PORT.toString())
        }
        // Activate only after every prerequisite succeeds; mpv handles per-codec fallback.
        add("ad" to "orender")
      }
      options.forEach { (name, value) ->
        check(PlaybackSession.setOptionString(name, value) >= 0) { "libmpv rejected $name" }
      }
    }.onFailure { Log.w("Omniphony", "Could not configure spatial audio", it) }
  }

  private fun writeConfig(
    config: AtomicFile,
    yaml: String,
  ) {
    val directory = checkNotNull(config.baseFile.parentFile)
    check(directory.isDirectory || directory.mkdirs()) { "Could not create Omniphony config directory" }
    // The engine restores a live-state sidecar over config.yaml when one
    // exists; drop it so the output chosen here is the one that boots.
    val stream = config.startWrite()
    try {
      stream.write(yaml.toByteArray())
      config.finishWrite(stream)
    } catch (error: Exception) {
      config.failWrite(stream)
      throw error
    }
    val sidecar = config.baseFile.resolveSibling("config.live.yaml")
    check(!sidecar.exists() || sidecar.delete()) { "Could not clear previous Omniphony live settings" }
  }

  private fun buildYaml(context: Context): String = buildString {
    appendLine("render:")
    appendLine("  osc: false")
    if (output.isBinaural) {
      appendBinaural(context)
    } else {
      appendLine("  output_channel_mapping: by_name")
    }
    if (output != OmniphonyOutput.Headphones) {
      appendLayout(context)
    }
    placement.configValue?.let { mode ->
      appendLine("  placement:")
      appendLine("    generic:")
      appendLine("      mode: $mode")
    }
    if (!output.isBinaural && !objectsOnly && heightGen != OmniphonyHeightGen.Off) {
      appendLine("  synthetic_objects_enabled: true")
      appendLine("  object_generator_id: ${heightGen.configValue}")
    }
  }

  private fun StringBuilder.appendBinaural(context: Context) {
    val importedFileName = hrtfFileName()
    val importedHrtf = importedFileName?.let { File(context.filesDir, "orender/$it").takeIf(File::isFile) }
    val source = if (importedFileName != null && importedHrtf == null) OmniphonyHrtf.Kemar else hrtf
    appendLine("  binaural:")
    appendLine("    output_mode: binaural")
    appendLine("    hrir_source: ${source.configValue}")
    if (output == OmniphonyOutput.VirtualRoom || source == OmniphonyHrtf.BrirRoom) {
      appendLine("    mode: cascaded")
    }
    importedHrtf?.let { file ->
      val key = if (source == OmniphonyHrtf.BrirRoom) "brir_sofa_path" else "hrtf_sofa_path"
      appendLine("    $key: ${JSONObject.quote(file.absolutePath)}")
    }
    if (source != OmniphonyHrtf.BrirRoom) {
      appendLine("    unit_scale_m: 3.0")
      appendLine("    reflections: { enabled: true, level: 0.4 }")
      appendLine("    reverb: { enabled: true, level: 0.2, rt60_s: 0.3 }")
    }
    if (tracksHeadMotion) {
      appendLine("    head_tracking:")
      appendLine("      source: osc")
      appendLine("      osc_address: $HEAD_TRACKING_ADDRESS")
      appendLine("      format: quat")
      appendLine("      smoothing: 0.2")
    }
  }

  private fun StringBuilder.appendLayout(context: Context) {
    if (speakerLayout == OmniphonyOutput.Custom) {
      val custom = File(context.filesDir, "orender/$CUSTOM_LAYOUT_FILE")
      if (custom.isFile) appendLine("  speaker_layout: ${JSONObject.quote(custom.absolutePath)}")
      return
    }
    val asset = speakerLayout.layout ?: return
    appendLine("  current_layout:")
    context.assets.open("orender/layouts/$asset.yaml").bufferedReader().useLines { lines ->
      lines.forEach { appendLine("    $it") }
    }
  }

  private fun hrtfFileName(): String? =
    when (hrtf) {
      OmniphonyHrtf.SofaFile -> HRTF_FILE
      OmniphonyHrtf.BrirRoom -> BRIR_FILE
      else -> null
    }

  companion object {
    const val HEAD_TRACKING_PORT = 9000
    const val HEAD_TRACKING_ADDRESS = "/gamerotationvector"
    const val CUSTOM_LAYOUT_FILE = "custom-layout.yaml"
    const val HRTF_FILE = "hrtf.sofa"
    const val BRIR_FILE = "room.sofa"
  }
}
