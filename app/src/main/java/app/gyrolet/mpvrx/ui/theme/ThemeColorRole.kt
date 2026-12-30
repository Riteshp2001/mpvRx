/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.gyrolet.mpvrx.R

/** Per-mode color overrides, including exact accents when copying a system palette. */
enum class ThemeColorRole(
  val key: String,
  @StringRes val titleRes: Int,
  val isComponentRole: Boolean = false,
) {
  Primary("primary", R.string.theme_color_primary),
  Secondary("secondary", R.string.theme_color_secondary),
  Tertiary("tertiary", R.string.theme_color_tertiary),
  OnPrimary("on_primary", R.string.theme_color_on_primary),
  PrimaryContainer("primary_container", R.string.theme_color_primary_container),
  OnPrimaryContainer("on_primary_container", R.string.theme_color_on_primary_container),
  OnSecondary("on_secondary", R.string.theme_color_on_secondary),
  SecondaryContainer("secondary_container", R.string.theme_color_secondary_container),
  OnSecondaryContainer("on_secondary_container", R.string.theme_color_on_secondary_container),
  OnTertiary("on_tertiary", R.string.theme_color_on_tertiary),
  TertiaryContainer("tertiary_container", R.string.theme_color_tertiary_container),
  OnTertiaryContainer("on_tertiary_container", R.string.theme_color_on_tertiary_container),
  Surface("surface", R.string.theme_color_surface),
  OnSurface("on_surface", R.string.theme_color_on_surface),
  OnBackground("on_background", R.string.theme_color_on_background),
  SurfaceVariant("surface_variant", R.string.theme_color_surface_variant),
  OnSurfaceVariant("on_surface_variant", R.string.theme_color_on_surface_variant),
  SurfaceDim("surface_dim", R.string.theme_color_surface_dim),
  SurfaceBright("surface_bright", R.string.theme_color_surface_bright),
  SurfaceContainerLowest("surface_container_lowest", R.string.theme_color_surface_container_lowest),
  SurfaceContainerLow("surface_container_low", R.string.theme_color_surface_container_low),
  SurfaceContainer("surface_container", R.string.theme_color_surface_container),
  SurfaceContainerHigh("surface_container_high", R.string.theme_color_surface_container_high),
  SurfaceContainerHighest("surface_container_highest", R.string.theme_color_surface_container_highest),
  Outline("outline", R.string.theme_color_outline),
  OutlineVariant("outline_variant", R.string.theme_color_outline_variant),
  SurfaceTint("surface_tint", R.string.theme_color_surface_tint),
  InverseSurface("inverse_surface", R.string.theme_color_inverse_surface),
  InverseOnSurface("inverse_on_surface", R.string.theme_color_inverse_on_surface),
  InversePrimary("inverse_primary", R.string.theme_color_inverse_primary),
  Scrim("scrim", R.string.theme_color_scrim),
  Error("error", R.string.theme_color_error),
  OnError("on_error", R.string.theme_color_on_error),
  ErrorContainer("error_container", R.string.theme_color_error_container),
  OnErrorContainer("on_error_container", R.string.theme_color_on_error_container),
  PrimaryFixed("primary_fixed", R.string.theme_color_primary_fixed),
  PrimaryFixedDim("primary_fixed_dim", R.string.theme_color_primary_fixed_dim),
  OnPrimaryFixed("on_primary_fixed", R.string.theme_color_on_primary_fixed),
  OnPrimaryFixedVariant("on_primary_fixed_variant", R.string.theme_color_on_primary_fixed_variant),
  SecondaryFixed("secondary_fixed", R.string.theme_color_secondary_fixed),
  SecondaryFixedDim("secondary_fixed_dim", R.string.theme_color_secondary_fixed_dim),
  OnSecondaryFixed("on_secondary_fixed", R.string.theme_color_on_secondary_fixed),
  OnSecondaryFixedVariant("on_secondary_fixed_variant", R.string.theme_color_on_secondary_fixed_variant),
  TertiaryFixed("tertiary_fixed", R.string.theme_color_tertiary_fixed),
  TertiaryFixedDim("tertiary_fixed_dim", R.string.theme_color_tertiary_fixed_dim),
  OnTertiaryFixed("on_tertiary_fixed", R.string.theme_color_on_tertiary_fixed),
  OnTertiaryFixedVariant("on_tertiary_fixed_variant", R.string.theme_color_on_tertiary_fixed_variant),
  ControlSelectedText("control_selected_text", R.string.theme_color_control_selected_text, isComponentRole = true),
  ControlUnselectedText("control_unselected_text", R.string.theme_color_control_unselected_text, isComponentRole = true),
  Progress("progress", R.string.theme_color_progress, isComponentRole = true),
  ToggleCheckedThumb("toggle_checked_thumb", R.string.theme_color_toggle_checked_thumb, isComponentRole = true),
  ToggleUncheckedThumb("toggle_unchecked_thumb", R.string.theme_color_toggle_unchecked_thumb, isComponentRole = true),
  ToggleCheckedTrack("toggle_checked_track", R.string.theme_color_toggle_checked_track, isComponentRole = true),
  ToggleUncheckedTrack("toggle_unchecked_track", R.string.theme_color_toggle_unchecked_track, isComponentRole = true),
  ToggleCheckedIcon("toggle_checked_icon", R.string.theme_color_toggle_checked_icon, isComponentRole = true),
  ToggleUncheckedIcon("toggle_unchecked_icon", R.string.theme_color_toggle_unchecked_icon, isComponentRole = true),
  ToggleTitle("toggle_title", R.string.theme_color_toggle_title, isComponentRole = true),
  ToggleSubtitle("toggle_subtitle", R.string.theme_color_toggle_subtitle, isComponentRole = true),
  ToggleCheckedTitle("toggle_checked_title", R.string.theme_color_toggle_checked_title, isComponentRole = true),
  ToggleUncheckedTitle("toggle_unchecked_title", R.string.theme_color_toggle_unchecked_title, isComponentRole = true),
  ToggleCheckedSubtitle("toggle_checked_subtitle", R.string.theme_color_toggle_checked_subtitle, isComponentRole = true),
  ToggleUncheckedSubtitle("toggle_unchecked_subtitle", R.string.theme_color_toggle_unchecked_subtitle, isComponentRole = true),
  NewBadgeLabel("new_badge_label", R.string.theme_color_new_badge_label, isComponentRole = true),
  NewBadgeFill("new_badge_fill", R.string.theme_color_new_badge_fill, isComponentRole = true),
  UpdateText("update_text", R.string.theme_color_update_text, isComponentRole = true),
  UpdateActionText("update_action_text", R.string.theme_color_update_action_text, isComponentRole = true),
  UpdateActionFill("update_action_fill", R.string.theme_color_update_action_fill, isComponentRole = true),
  PlayerButton("player_button", R.string.theme_color_player_button, isComponentRole = true),
  PlayerText("player_text", R.string.theme_color_player_text, isComponentRole = true),
  PlayerSelectedText("player_selected_text", R.string.theme_color_player_selected_text, isComponentRole = true),
  PlayerUnselectedText("player_unselected_text", R.string.theme_color_player_unselected_text, isComponentRole = true),
  PlayerPanel("player_panel", R.string.theme_color_player_panel, isComponentRole = true),
  PlayerSelectedPanel("player_selected_panel", R.string.theme_color_player_selected_panel, isComponentRole = true),
  VideoProgress("video_progress", R.string.theme_color_video_progress, isComponentRole = true),
  MusicProgress("music_progress", R.string.theme_color_music_progress, isComponentRole = true),
  CopyProgress("copy_progress", R.string.theme_color_copy_progress, isComponentRole = true),
  PasteProgress("paste_progress", R.string.theme_color_paste_progress, isComponentRole = true),
  DownloadProgress("download_progress", R.string.theme_color_download_progress, isComponentRole = true),
  ;

  fun color(scheme: ColorScheme): Color =
    when (this) {
      Primary -> scheme.primary
      Secondary -> scheme.secondary
      Tertiary -> scheme.tertiary
      OnPrimary -> scheme.onPrimary
      PrimaryContainer -> scheme.primaryContainer
      OnPrimaryContainer -> scheme.onPrimaryContainer
      OnSecondary -> scheme.onSecondary
      SecondaryContainer -> scheme.secondaryContainer
      OnSecondaryContainer -> scheme.onSecondaryContainer
      OnTertiary -> scheme.onTertiary
      TertiaryContainer -> scheme.tertiaryContainer
      OnTertiaryContainer -> scheme.onTertiaryContainer
      Surface -> scheme.surface
      OnSurface -> scheme.onSurface
      OnBackground -> scheme.onBackground
      SurfaceVariant -> scheme.surfaceVariant
      OnSurfaceVariant -> scheme.onSurfaceVariant
      SurfaceDim -> scheme.surfaceDim
      SurfaceBright -> scheme.surfaceBright
      SurfaceContainerLowest -> scheme.surfaceContainerLowest
      SurfaceContainerLow -> scheme.surfaceContainerLow
      SurfaceContainer -> scheme.surfaceContainer
      SurfaceContainerHigh -> scheme.surfaceContainerHigh
      SurfaceContainerHighest -> scheme.surfaceContainerHighest
      Outline -> scheme.outline
      OutlineVariant -> scheme.outlineVariant
      SurfaceTint -> scheme.surfaceTint
      InverseSurface -> scheme.inverseSurface
      InverseOnSurface -> scheme.inverseOnSurface
      InversePrimary -> scheme.inversePrimary
      Scrim -> scheme.scrim
      Error -> scheme.error
      OnError -> scheme.onError
      ErrorContainer -> scheme.errorContainer
      OnErrorContainer -> scheme.onErrorContainer
      PrimaryFixed -> scheme.primaryFixed
      PrimaryFixedDim -> scheme.primaryFixedDim
      OnPrimaryFixed -> scheme.onPrimaryFixed
      OnPrimaryFixedVariant -> scheme.onPrimaryFixedVariant
      SecondaryFixed -> scheme.secondaryFixed
      SecondaryFixedDim -> scheme.secondaryFixedDim
      OnSecondaryFixed -> scheme.onSecondaryFixed
      OnSecondaryFixedVariant -> scheme.onSecondaryFixedVariant
      TertiaryFixed -> scheme.tertiaryFixed
      TertiaryFixedDim -> scheme.tertiaryFixedDim
      ControlSelectedText -> scheme.onSecondaryContainer.withMinimumContrastAgainst(scheme.secondaryContainer)
      ControlUnselectedText -> scheme.onSurface
      Progress -> scheme.primary
      ToggleCheckedThumb -> scheme.onPrimary
      ToggleUncheckedThumb -> scheme.outline
      ToggleCheckedTrack -> scheme.primary
      ToggleUncheckedTrack -> scheme.surfaceContainerHighest
      ToggleCheckedIcon -> scheme.onPrimaryContainer
      ToggleUncheckedIcon -> scheme.surfaceContainerHighest
      ToggleTitle -> scheme.onSurface
      ToggleSubtitle -> scheme.onSurfaceVariant
      ToggleCheckedTitle -> scheme.onSecondaryContainer
      ToggleUncheckedTitle -> scheme.onSurface
      ToggleCheckedSubtitle -> scheme.onSecondaryContainer
      ToggleUncheckedSubtitle -> scheme.onSurfaceVariant
      NewBadgeLabel -> scheme.onTertiaryContainer
      NewBadgeFill -> scheme.tertiaryContainer
      UpdateText -> scheme.onSurface
      UpdateActionText -> scheme.onPrimary
      UpdateActionFill -> scheme.primary
      PlayerButton -> scheme.surfaceContainerHigh
      PlayerText -> scheme.onSurface
      PlayerSelectedText -> scheme.primary
      PlayerUnselectedText -> scheme.onSurface
      PlayerPanel -> scheme.surface
      PlayerSelectedPanel -> scheme.primary
      VideoProgress -> scheme.primary
      MusicProgress -> scheme.primary
      CopyProgress -> scheme.primary
      PasteProgress -> scheme.primary
      DownloadProgress -> scheme.primary
      OnTertiaryFixed -> scheme.onTertiaryFixed
      OnTertiaryFixedVariant -> scheme.onTertiaryFixedVariant
    }
}

// App-specific roles must not change unrelated Material accents. The existing palette
// serialization stores them like other overrides, and per-component fallbacks preserve old themes.
internal val LocalThemeComponentOverrides = staticCompositionLocalOf<Map<ThemeColorRole, Color>> { emptyMap() }
internal val LocalDarkThemeComponentOverrides = staticCompositionLocalOf<Map<ThemeColorRole, Color>> { emptyMap() }

@Composable
fun themeControlTextOverride(selected: Boolean): Color? =
  LocalThemeComponentOverrides.current[if (selected) ThemeColorRole.ControlSelectedText else ThemeColorRole.ControlUnselectedText]

@Composable
fun themeControlTextColor(selected: Boolean, fallback: Color): Color =
  themeControlTextOverride(selected) ?: fallback

@Composable
fun themeComponentOverride(role: ThemeColorRole): Color? =
  LocalThemeComponentOverrides.current[role]

@Composable
fun themeComponentColor(role: ThemeColorRole, fallback: Color): Color =
  themeComponentOverride(role) ?: fallback

/** For translucent surfaces keep existing opacity/contrast behavior even with a custom hue. */
@Composable
fun themeComponentSurfaceColor(role: ThemeColorRole, fallback: Color): Color =
  themeComponentOverride(role)?.let { it.copy(alpha = it.alpha * fallback.alpha) } ?: fallback

/** Component overrides inherit the old shared role only when the new specific color is automatic. */
internal fun inheritedThemeRoleOverride(
  role: ThemeColorRole,
  overrides: Map<ThemeColorRole, Color>,
): Color? =
  overrides[role] ?: when (role) {
    ThemeColorRole.VideoProgress,
    ThemeColorRole.MusicProgress,
    ThemeColorRole.CopyProgress,
    ThemeColorRole.PasteProgress,
    ThemeColorRole.DownloadProgress,
    -> overrides[ThemeColorRole.Progress]
    ThemeColorRole.ToggleCheckedTitle -> overrides[ThemeColorRole.ToggleTitle] ?: overrides[ThemeColorRole.ControlSelectedText]
    ThemeColorRole.ToggleUncheckedTitle -> overrides[ThemeColorRole.ToggleTitle] ?: overrides[ThemeColorRole.ControlUnselectedText]
    ThemeColorRole.ToggleCheckedSubtitle -> overrides[ThemeColorRole.ToggleSubtitle] ?: overrides[ThemeColorRole.ControlSelectedText]
    ThemeColorRole.ToggleUncheckedSubtitle -> overrides[ThemeColorRole.ToggleSubtitle] ?: overrides[ThemeColorRole.ControlUnselectedText]
    ThemeColorRole.PlayerSelectedText, ThemeColorRole.PlayerUnselectedText -> overrides[ThemeColorRole.PlayerText]
    else -> null
  }

internal fun effectiveThemeRoleColor(
  role: ThemeColorRole,
  scheme: ColorScheme,
  overrides: Map<ThemeColorRole, Color>,
): Color =
  inheritedThemeRoleOverride(role, overrides)
    ?: when (role) {
      ThemeColorRole.UpdateActionText ->
        scheme.onPrimary.withMinimumContrastAgainst(overrides[ThemeColorRole.UpdateActionFill] ?: scheme.primary)
      else -> role.color(scheme)
    }

@Composable
fun themeProgressColor(
  fallback: Color = MaterialTheme.colorScheme.primary,
  role: ThemeColorRole = ThemeColorRole.Progress,
): Color = inheritedThemeRoleOverride(role, LocalThemeComponentOverrides.current) ?: fallback

@Composable
fun themeUpdateButtonColors() = MaterialTheme.colorScheme.let { scheme ->
  val fill = themeComponentColor(ThemeColorRole.UpdateActionFill, scheme.primary)
  // An automatic label remains readable even when a custom accent equals onPrimary.
  val text = themeComponentOverride(ThemeColorRole.UpdateActionText)
    ?: scheme.onPrimary.withMinimumContrastAgainst(fill)
  ButtonDefaults.buttonColors(containerColor = fill, contentColor = text)
}

@Composable
fun themeSwitchColors() =
  SwitchDefaults.colors(
    checkedThumbColor = themeComponentOverride(ThemeColorRole.ToggleCheckedThumb) ?: Color.Unspecified,
    uncheckedThumbColor = themeComponentOverride(ThemeColorRole.ToggleUncheckedThumb) ?: Color.Unspecified,
    checkedTrackColor = themeComponentOverride(ThemeColorRole.ToggleCheckedTrack) ?: Color.Unspecified,
    uncheckedTrackColor = themeComponentOverride(ThemeColorRole.ToggleUncheckedTrack) ?: Color.Unspecified,
    checkedIconColor = themeComponentOverride(ThemeColorRole.ToggleCheckedIcon) ?: Color.Unspecified,
    uncheckedIconColor = themeComponentOverride(ThemeColorRole.ToggleUncheckedIcon) ?: Color.Unspecified,
  )

@Composable
fun themePlayerTextColor(selected: Boolean, fallback: Color): Color =
  inheritedThemeRoleOverride(
    if (selected) ThemeColorRole.PlayerSelectedText else ThemeColorRole.PlayerUnselectedText,
    LocalThemeComponentOverrides.current,
  ) ?: fallback

@Composable
fun themeToggleTitleOverride(selected: Boolean): Color? =
  themeComponentOverride(if (selected) ThemeColorRole.ToggleCheckedTitle else ThemeColorRole.ToggleUncheckedTitle)
    ?: themeComponentOverride(ThemeColorRole.ToggleTitle)

@Composable
fun themeToggleSubtitleOverride(selected: Boolean): Color? =
  themeComponentOverride(if (selected) ThemeColorRole.ToggleCheckedSubtitle else ThemeColorRole.ToggleUncheckedSubtitle)
    ?: themeComponentOverride(ThemeColorRole.ToggleSubtitle)

@Composable
fun themeToggleTitleColor(selected: Boolean, fallback: Color): Color =
  inheritedThemeRoleOverride(
    if (selected) ThemeColorRole.ToggleCheckedTitle else ThemeColorRole.ToggleUncheckedTitle,
    LocalThemeComponentOverrides.current,
  ) ?: fallback

@Composable
fun themeToggleSubtitleColor(selected: Boolean, fallback: Color): Color =
  inheritedThemeRoleOverride(
    if (selected) ThemeColorRole.ToggleCheckedSubtitle else ThemeColorRole.ToggleUncheckedSubtitle,
    LocalThemeComponentOverrides.current,
  ) ?: fallback

internal fun ColorScheme.withOverrides(overrides: Map<ThemeColorRole, Color>): ColorScheme =
  copy(
    primary = overrides[ThemeColorRole.Primary] ?: primary,
    secondary = overrides[ThemeColorRole.Secondary] ?: secondary,
    tertiary = overrides[ThemeColorRole.Tertiary] ?: tertiary,
    onPrimary =
      overrides[ThemeColorRole.OnPrimary]
        ?: overrides[ThemeColorRole.Primary]?.accessibleContentColor()
        ?: onPrimary,
    primaryContainer = overrides[ThemeColorRole.PrimaryContainer] ?: primaryContainer,
    onPrimaryContainer =
      overrides[ThemeColorRole.OnPrimaryContainer]
        ?: overrides[ThemeColorRole.PrimaryContainer]?.accessibleContentColor()
        ?: onPrimaryContainer,
    onSecondary =
      overrides[ThemeColorRole.OnSecondary] ?: overrides[ThemeColorRole.Secondary]?.accessibleContentColor()
        ?: onSecondary,
    secondaryContainer = overrides[ThemeColorRole.SecondaryContainer] ?: secondaryContainer,
    onSecondaryContainer =
      overrides[ThemeColorRole.OnSecondaryContainer]
        ?: overrides[ThemeColorRole.SecondaryContainer]?.accessibleContentColor()
        ?: onSecondaryContainer,
    onTertiary =
      overrides[ThemeColorRole.OnTertiary]
        ?: overrides[ThemeColorRole.Tertiary]?.accessibleContentColor()
        ?: onTertiary,
    tertiaryContainer = overrides[ThemeColorRole.TertiaryContainer] ?: tertiaryContainer,
    onTertiaryContainer =
      overrides[ThemeColorRole.OnTertiaryContainer]
        ?: overrides[ThemeColorRole.TertiaryContainer]?.accessibleContentColor()
        ?: onTertiaryContainer,
    surface = overrides[ThemeColorRole.Surface] ?: surface,
    onSurface =
      overrides[ThemeColorRole.OnSurface] ?: overrides[ThemeColorRole.Surface]?.accessibleContentColor() ?: onSurface,
    onBackground = overrides[ThemeColorRole.OnBackground] ?: onBackground,
    surfaceVariant = overrides[ThemeColorRole.SurfaceVariant] ?: surfaceVariant,
    onSurfaceVariant =
      overrides[ThemeColorRole.OnSurfaceVariant] ?: overrides[ThemeColorRole.SurfaceVariant]?.accessibleContentColor()
        ?: onSurfaceVariant,
    surfaceDim = overrides[ThemeColorRole.SurfaceDim] ?: surfaceDim,
    surfaceBright = overrides[ThemeColorRole.SurfaceBright] ?: surfaceBright,
    surfaceContainerLowest = overrides[ThemeColorRole.SurfaceContainerLowest] ?: surfaceContainerLowest,
    surfaceContainerLow = overrides[ThemeColorRole.SurfaceContainerLow] ?: surfaceContainerLow,
    surfaceContainer = overrides[ThemeColorRole.SurfaceContainer] ?: surfaceContainer,
    surfaceContainerHigh = overrides[ThemeColorRole.SurfaceContainerHigh] ?: surfaceContainerHigh,
    surfaceContainerHighest = overrides[ThemeColorRole.SurfaceContainerHighest] ?: surfaceContainerHighest,
    outline = overrides[ThemeColorRole.Outline] ?: outline,
    outlineVariant = overrides[ThemeColorRole.OutlineVariant] ?: outlineVariant,
    surfaceTint = overrides[ThemeColorRole.SurfaceTint] ?: surfaceTint,
    inverseSurface = overrides[ThemeColorRole.InverseSurface] ?: inverseSurface,
    inverseOnSurface =
      overrides[ThemeColorRole.InverseOnSurface] ?: overrides[ThemeColorRole.InverseSurface]?.accessibleContentColor()
        ?: inverseOnSurface,
    inversePrimary = overrides[ThemeColorRole.InversePrimary] ?: inversePrimary,
    scrim = overrides[ThemeColorRole.Scrim] ?: scrim,
    error = overrides[ThemeColorRole.Error] ?: error,
    onError = overrides[ThemeColorRole.OnError] ?: overrides[ThemeColorRole.Error]?.accessibleContentColor() ?: onError,
    errorContainer = overrides[ThemeColorRole.ErrorContainer] ?: errorContainer,
    onErrorContainer =
      overrides[ThemeColorRole.OnErrorContainer] ?: overrides[ThemeColorRole.ErrorContainer]?.accessibleContentColor()
        ?: onErrorContainer,
    primaryFixed = overrides[ThemeColorRole.PrimaryFixed] ?: primaryFixed,
    primaryFixedDim = overrides[ThemeColorRole.PrimaryFixedDim] ?: primaryFixedDim,
    onPrimaryFixed =
      overrides[ThemeColorRole.OnPrimaryFixed] ?: overrides[ThemeColorRole.PrimaryFixed]?.accessibleContentColor()
        ?: onPrimaryFixed,
    onPrimaryFixedVariant =
      overrides[ThemeColorRole.OnPrimaryFixedVariant]
        ?: overrides[ThemeColorRole.PrimaryFixedDim]?.accessibleContentColor()
        ?: onPrimaryFixedVariant,
    secondaryFixed = overrides[ThemeColorRole.SecondaryFixed] ?: secondaryFixed,
    secondaryFixedDim = overrides[ThemeColorRole.SecondaryFixedDim] ?: secondaryFixedDim,
    onSecondaryFixed =
      overrides[ThemeColorRole.OnSecondaryFixed] ?: overrides[ThemeColorRole.SecondaryFixed]?.accessibleContentColor()
        ?: onSecondaryFixed,
    onSecondaryFixedVariant =
      overrides[ThemeColorRole.OnSecondaryFixedVariant]
        ?: overrides[ThemeColorRole.SecondaryFixedDim]?.accessibleContentColor()
        ?: onSecondaryFixedVariant,
    tertiaryFixed = overrides[ThemeColorRole.TertiaryFixed] ?: tertiaryFixed,
    tertiaryFixedDim = overrides[ThemeColorRole.TertiaryFixedDim] ?: tertiaryFixedDim,
    onTertiaryFixed =
      overrides[ThemeColorRole.OnTertiaryFixed] ?: overrides[ThemeColorRole.TertiaryFixed]?.accessibleContentColor()
        ?: onTertiaryFixed,
    onTertiaryFixedVariant =
      overrides[ThemeColorRole.OnTertiaryFixedVariant]
        ?: overrides[ThemeColorRole.TertiaryFixedDim]?.accessibleContentColor()
        ?: onTertiaryFixedVariant,
  )

internal fun serializeOverrides(overrides: Map<ThemeColorRole, Color>): String =
  ThemeColorRole.entries
    .mapNotNull { role ->
      overrides[role]?.let { color -> "${role.key}=#%08X".format(color.toArgb()) }
    }.joinToString(";")

internal fun parseOverrides(serialized: String): Map<ThemeColorRole, Color> =
  serialized
    .split(';')
    .mapNotNull { entry ->
      val key = entry.substringBefore('=')
      val role = ThemeColorRole.entries.firstOrNull { it.key == key } ?: return@mapNotNull null
      val color = runCatching { Color(android.graphics.Color.parseColor(entry.substringAfter('='))) }.getOrNull()
      color?.let { role to it }
    }.toMap()
