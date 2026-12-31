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

  fun label(type: Typography, compact: Boolean) =
    if (compact) type.labelSmall else type.labelMedium

  fun selectedLabel(type: Typography, compact: Boolean) =
    if (compact) type.labelSmallEmphasized else type.labelMediumEmphasized
}
