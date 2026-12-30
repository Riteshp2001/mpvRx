/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.ui.theme.themeControlTextColor
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import me.zhanghai.compose.preference.preferenceTheme

/**
 * Shared visual contract for every preference-backed settings screen.
 *
 * Preference storage remains owned by ComposePreference; this wrapper only supplies mpvRx's
 * expressive density, hierarchy and semantic colors so individual screens cannot silently drift
 * back to the library defaults.
 */
@Composable
internal fun ProvideExpressivePreferenceLocals(
  horizontalSpacing: Dp = SettingsLayout.rowHorizontalPadding,
  content: @Composable () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  ProvidePreferenceLocals(
    theme =
      preferenceTheme(
        categoryPadding =
          PaddingValues(
            start = SettingsLayout.horizontalMargin,
            top = SettingsLayout.sectionHeaderTop,
            end = SettingsLayout.horizontalMargin,
            bottom = SettingsLayout.sectionHeaderBottom,
          ),
        categoryColor = colors.primary,
        categoryTextStyle = typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        padding =
          PaddingValues(
            horizontal = SettingsLayout.rowHorizontalPadding,
            vertical = SettingsLayout.rowVerticalPadding,
          ),
        horizontalSpacing = horizontalSpacing,
        verticalSpacing = 4.dp,
        iconContainerMinWidth = 52.dp,
        iconColor = colors.primary,
        titleColor = themeControlTextColor(false, colors.onSurface),
        // Same title weight as SwitchPreference (bodyLargeEmphasized) so switch, list and
        // slider rows in one card do not alternate between Medium and SemiBold titles.
        titleTextStyle = typography.bodyLargeEmphasized,
        summaryColor = themeControlTextColor(false, colors.onSurfaceVariant),
        summaryTextStyle = typography.bodyMedium,
        dividerHeight = 20.dp,
      ),
    content = content,
  )
}
