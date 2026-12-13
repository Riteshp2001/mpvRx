/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.anime4k

import app.gyrolet.mpvrx.domain.anime4k.Anime4KManager
import app.gyrolet.mpvrx.ui.player.PlaybackSession

internal data class Anime4KSelection(
  val mode: Anime4KManager.Mode,
  val quality: Anime4KManager.Quality,
  val reason: String? = null,
)

internal fun selectThermalSafeAnime4K(
  mode: Anime4KManager.Mode,
  quality: Anime4KManager.Quality,
  enableIn4k: Boolean = false,
): Anime4KSelection {
  val width = PlaybackSession.getPropertyInt("video-params/w") ?: 0
  val height = PlaybackSession.getPropertyInt("video-params/h") ?: 0
  val pixels = width.toLong() * height.toLong()

  if (!enableIn4k && pixels >= 3840L * 2160L) {
    return Anime4KSelection(
      mode = Anime4KManager.Mode.OFF,
      quality = Anime4KManager.DEFAULT_QUALITY,
      reason = "Disabled Anime4K for 4K+ playback to prevent thermal throttling",
    )
  }

  return Anime4KSelection(
    mode = mode,
    quality = quality,
  )
}

/**
 * The selection actually applied for a file.
 *
 * This intentionally does NOT downgrade the user's mode at runtime based on thermal
 * headroom or frame-drop counters: those counters are cumulative for the whole file
 * (they never reset, and routine seek/buffering stalls push them past any threshold),
 * and thermal headroom fluctuates under normal playback load. Downgrading silently
 * meant the UI kept showing the selected mode (e.g. A+) while a different, minimal
 * chain (C/Fast) was actually in mpv — or nothing at all on 4K content. The only
 * runtime override left is the 4K+ thermal guard in [selectThermalSafeAnime4K];
 * if a mode is too heavy for the device, the user picks a lighter one explicitly.
 */
internal fun selectRuntimeStableAnime4K(
  mode: Anime4KManager.Mode,
  quality: Anime4KManager.Quality,
  enableIn4k: Boolean = false,
): Anime4KSelection = selectThermalSafeAnime4K(mode, quality, enableIn4k)

private data class VideoGeometrySnapshot(
  val doubles: Map<String, Double>,
  val strings: Map<String, String>,
)

internal fun clearAnime4KShaders() {
  withPreservedVideoGeometry {
    setShaderList(currentShaderList().filterNot(::isBuiltInAnime4KShaderPath))
  }
}

internal fun applyAnime4KShaderChain(
  anime4kManager: Anime4KManager,
  mode: Anime4KManager.Mode,
  quality: Anime4KManager.Quality,
): Boolean {
  if (!anime4kManager.initialize()) {
    return false
  }

  val shaderPaths = anime4kManager.getShaderPaths(mode, quality)
  if (shaderPaths.isEmpty()) {
    return false
  }

  withPreservedVideoGeometry {
    val retainedShaders = currentShaderList().filterNot(::isBuiltInAnime4KShaderPath)
    setShaderList(shaderPaths + retainedShaders)
  }
  return true
}

internal fun applyAnime4KStabilityOptions(useVulkan: Boolean) {
  // OpenGL-only tuning should not be pushed onto the Vulkan backend.
  if (!useVulkan) {
    PlaybackSession.setOptionString("opengl-pbo", "yes")
    PlaybackSession.setOptionString("opengl-early-flush", "no")
  }
  PlaybackSession.setOptionString("vd-lavc-dr", "yes")
}

private inline fun withPreservedVideoGeometry(block: () -> Unit) {
  val snapshot = captureVideoGeometry()
  block()
  restoreVideoGeometry(snapshot)
}

private fun captureVideoGeometry(): VideoGeometrySnapshot =
  VideoGeometrySnapshot(
    doubles =
      VIDEO_GEOMETRY_DOUBLE_PROPS
        .mapNotNull { prop ->
          PlaybackSession.getPropertyDouble(prop)?.let { prop to it }
        }.toMap(),
    strings =
      VIDEO_GEOMETRY_STRING_PROPS
        .mapNotNull { prop ->
          PlaybackSession.getPropertyString(prop)?.takeIf { it.isNotBlank() }?.let { prop to it }
        }.toMap(),
  )

private fun restoreVideoGeometry(snapshot: VideoGeometrySnapshot) {
  snapshot.doubles.forEach { (prop, value) ->
    val _ = runCatching { PlaybackSession.setPropertyDouble(prop, value) }
  }
  snapshot.strings.forEach { (prop, value) ->
    val _ = runCatching { PlaybackSession.setPropertyString(prop, value) }
  }
}

private val VIDEO_GEOMETRY_DOUBLE_PROPS =
  listOf(
    "video-zoom",
    "video-pan-x",
    "video-pan-y",
    "video-align-x",
    "video-align-y",
    "video-aspect-override",
    "panscan",
    "brightness",
    "contrast",
    "saturation",
    "gamma",
    "hue",
    "sharpen",
  )

private val VIDEO_GEOMETRY_STRING_PROPS =
  listOf(
    "video-unscaled",
  )

private fun currentShaderList(): List<String> =
  PlaybackSession
    .getPropertyString("glsl-shaders")
    ?.split(":")
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() }
    .orEmpty()

private fun setShaderList(shaderPaths: List<String>) {
  PlaybackSession.setPropertyString("glsl-shaders", shaderPaths.joinToString(":"))
}

private fun isBuiltInAnime4KShaderPath(path: String): Boolean {
  val normalized = path.replace('\\', '/')
  val fileName = normalized.substringAfterLast('/')
  return fileName in Anime4KManager.BUILT_IN_SHADER_FILES
}
