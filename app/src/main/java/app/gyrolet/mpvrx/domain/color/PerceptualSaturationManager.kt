package app.gyrolet.mpvrx.domain.color

import android.content.Context
import android.util.Log
import app.gyrolet.mpvrx.domain.hdr.MpvShaderRuntime
import java.io.File

/**
 * Installs and manages `shaders/color/perceptual_saturation.glsl` for both
 * `vo=gpu` and `vo=gpu-next`.
 *
 * The asset is copied into app-private storage (`filesDir/shaders/color/`)
 * and injected/removed from `glsl-shaders` at runtime only when transitioning
 * between bypassed (`0`) and active (`!= 0`), while slider drags mutate float
 * uniforms via `glsl-shader-opts` without recompiling the shader graph.
 */
class PerceptualSaturationManager(
  private val context: Context,
  private val shaderRuntime: MpvShaderRuntime,
) {
  @Volatile
  private var installedPath: String? = null

  private val installLock = Any()

  fun ensureInstalled(): String? {
    installedPath?.let { existing ->
      if (File(existing).isFile) return existing
    }
    synchronized(installLock) {
      val destFile = File(context.filesDir, RELATIVE_SHADER_PATH)
      val payload =
        runCatching {
          context.assets.open(RELATIVE_SHADER_PATH).use { it.readBytes() }
        }.onFailure { error ->
          Log.e(TAG, "Failed to read perceptual saturation shader asset", error)
        }.getOrNull() ?: return null

      destFile.parentFile?.mkdirs()
      val needsWrite =
        !destFile.isFile ||
          destFile.length() != payload.size.toLong() ||
          !destFile.readBytes().contentEquals(payload)
      if (needsWrite) {
        runCatching {
          destFile.writeBytes(payload)
        }.onFailure { error ->
          Log.e(TAG, "Failed to install perceptual saturation shader to ${destFile.absolutePath}", error)
          return null
        }
      }
      installedPath = destFile.absolutePath
      return destFile.absolutePath
    }
  }

  fun isLoaded(): Boolean {
    val active = shaderRuntime.getPropertyString("glsl-shaders") ?: return false
    return active.contains(SHADER_FILE_NAME, ignoreCase = true)
  }

  fun apply(): Boolean {
    val path = ensureInstalled() ?: return false
    if (isLoaded()) return true
    return runCatching {
      shaderRuntime.command("change-list", "glsl-shaders", "append", path)
      true
    }.onFailure { error ->
      Log.w(TAG, "Failed to append perceptual saturation shader", error)
    }.getOrDefault(false)
  }

  fun remove() {
    val targetFile = File(context.filesDir, RELATIVE_SHADER_PATH)
    val _ =
      runCatching {
        shaderRuntime.command("change-list", "glsl-shaders", "remove", targetFile.absolutePath)
      }
    val _ =
      runCatching {
        shaderRuntime.command("change-list", "glsl-shaders", "remove", "~~/$RELATIVE_SHADER_PATH")
      }
    val active = shaderRuntime.getPropertyString("glsl-shaders") ?: return
    if (!active.contains(SHADER_FILE_NAME, ignoreCase = true)) return
    val remaining =
      active
        .split(':')
        .map { it.trim() }
        .filter { entry ->
          entry.isNotEmpty() && !entry.contains(SHADER_FILE_NAME, ignoreCase = true)
        }
    shaderRuntime.setPropertyString("glsl-shaders", remaining.joinToString(":"))
  }

  companion object {
    const val TAG = "PerceptualSaturationMgr"
    const val SHADER_FILE_NAME = "perceptual_saturation.glsl"
    const val RELATIVE_SHADER_PATH = "shaders/color/$SHADER_FILE_NAME"
  }
}
