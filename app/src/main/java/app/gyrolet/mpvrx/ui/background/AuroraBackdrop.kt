/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.background

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Layered, flowing curtains. All movement is continuous, including the glow and star pulses. */
internal fun DrawScope.drawAurora(
  t: Float,
  tilt: Offset,
  p: BackdropPalette,
  path: Path,
) {
  val w = size.width
  val h = size.height
  val shift = Offset(tilt.x * 18.dp.toPx(), tilt.y * 12.dp.toPx())
  val glow = Offset(w * (0.66f + 0.12f * sin(t * 0.08f)), h * 0.22f) + shift * 0.4f
  drawLight(p.haze[0], glow, w * 0.85f, 0.16f)
  // Each fold has a narrow lower edge and a long wash of light above it.
  for (ribbon in 0 until 3) {
    val phase = t * (0.12f + ribbon * 0.023f) + ribbon * 1.7f + 0.32f * driftAt(t * 0.16f, ribbon)
    val centerY = h * (0.32f + ribbon * 0.13f) + shift.y
    val amplitude = h * (0.055f + 0.018f * sin(phase * 0.7f))
    val height = h * (0.24f + 0.035f * cos(phase))
    val tint = lerp(p.accent(ribbon), Color(0xFF65EDBC), if (ribbon == 1) 0.15f else 0.62f)
    val brush =
      Brush.verticalGradient(
        0f to tint.copy(alpha = 0f),
        0.55f to tint.copy(alpha = 0.055f),
        0.88f to tint.copy(alpha = 0.18f),
        1f to tint.copy(alpha = 0.04f),
        startY = centerY - height,
        endY = centerY + amplitude,
      )
    path.rewind()
    val steps = 64
    for (step in 0..steps) {
      val u = step.toFloat() / steps
      val x = w * (-0.15f + 1.30f * u) + shift.x
      val fold = sin(u * TAU + phase) + 0.31f * cos(u * TAU * 2.3f - phase)
      val y = centerY + amplitude * fold
      if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.lineTo(w * 1.15f + shift.x, centerY - height)
    path.lineTo(-w * 0.15f + shift.x, centerY - height)
    path.close()
    drawPath(path, brush, alpha = 0.8f + 0.2f * sin(phase))
  }
  for (i in 0 until backdropCount(26, minimum = 15, maximum = 34)) {
    val center = Offset(w * hash01(i, 31), h * hash01(i, 32)) + shift * (0.25f + 0.35f * hash01(i, 33))
    val pulse = wave01(t * (0.4f + hash01(i, 34) * 0.5f) + hash01(i, 35) * TAU)
    drawCircle(p.ink.copy(alpha = 0.12f + 0.34f * pulse), radius = (0.6f + hash01(i, 36)).dp.toPx(), center = center)
  }
}
