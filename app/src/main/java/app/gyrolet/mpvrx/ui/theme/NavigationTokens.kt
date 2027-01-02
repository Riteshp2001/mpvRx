/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** Shared measurements for the floating bar and its docked state. */
internal object NavigationTokens {
  val dockCorner = 20.dp
  val contentInset = 4.dp
  val minimumHeight = 48.dp

  const val LabelTransitionMillis = 300
  const val GlowTransitionMillis = 420
  const val TrackStiffness = 240.0 / 0.9
  val trackDamping = 18.0 / (2 * sqrt(240.0 * 0.9))

  fun label(
    type: Typography,
    compact: Boolean,
  ) = if (compact) type.labelSmall else type.labelMedium

  fun selectedLabel(
    type: Typography,
    compact: Boolean,
  ) = if (compact) type.labelSmallEmphasized else type.labelMediumEmphasized
}
