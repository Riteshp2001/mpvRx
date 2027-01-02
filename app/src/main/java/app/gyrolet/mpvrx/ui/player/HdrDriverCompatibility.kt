// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

/**
 * #1134: the Galaxy A56 Samsung GLES driver crashed inside GL_DispatchCompute
 * when enabling HDR output. Restrict app-managed HDR modes on that device family
 * when Vulkan is not confirmed. Ordinary playback and the Vulkan path remain available.
 */
internal fun blocksHdrScreenOutput(
  manufacturer: String,
  model: String,
  gpuApi: String,
): Boolean =
  manufacturer.equals("samsung", ignoreCase = true) &&
    model.startsWith("SM-A566", ignoreCase = true) &&
    !gpuApi.equals("vulkan", ignoreCase = true)
