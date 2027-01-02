/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Persisted per-mode color role keys, retained for saved palette compatibility. */
enum class ThemeColorRole(
  val key: String,
) {
  Primary("primary"),
  Secondary("secondary"),
  Tertiary("tertiary"),
  OnPrimary("on_primary"),
  PrimaryContainer("primary_container"),
  OnPrimaryContainer("on_primary_container"),
  OnSecondary("on_secondary"),
  SecondaryContainer("secondary_container"),
  OnSecondaryContainer("on_secondary_container"),
  OnTertiary("on_tertiary"),
  TertiaryContainer("tertiary_container"),
  OnTertiaryContainer("on_tertiary_container"),
  Surface("surface"),
  OnSurface("on_surface"),
  OnBackground("on_background"),
  SurfaceVariant("surface_variant"),
  OnSurfaceVariant("on_surface_variant"),
  SurfaceDim("surface_dim"),
  SurfaceBright("surface_bright"),
  SurfaceContainerLowest("surface_container_lowest"),
  SurfaceContainerLow("surface_container_low"),
  SurfaceContainer("surface_container"),
  SurfaceContainerHigh("surface_container_high"),
  SurfaceContainerHighest("surface_container_highest"),
  Outline("outline"),
  OutlineVariant("outline_variant"),
  SurfaceTint("surface_tint"),
  InverseSurface("inverse_surface"),
  InverseOnSurface("inverse_on_surface"),
  InversePrimary("inverse_primary"),
  Scrim("scrim"),
  Error("error"),
  OnError("on_error"),
  ErrorContainer("error_container"),
  OnErrorContainer("on_error_container"),
  PrimaryFixed("primary_fixed"),
  PrimaryFixedDim("primary_fixed_dim"),
  OnPrimaryFixed("on_primary_fixed"),
  OnPrimaryFixedVariant("on_primary_fixed_variant"),
  SecondaryFixed("secondary_fixed"),
  SecondaryFixedDim("secondary_fixed_dim"),
  OnSecondaryFixed("on_secondary_fixed"),
  OnSecondaryFixedVariant("on_secondary_fixed_variant"),
  TertiaryFixed("tertiary_fixed"),
  TertiaryFixedDim("tertiary_fixed_dim"),
  OnTertiaryFixed("on_tertiary_fixed"),
  OnTertiaryFixedVariant("on_tertiary_fixed_variant"),
}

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

// Unknown valid color roles are retained as inert data; never project them onto the UI.
private val savedPaletteEntry = Regex("[a-z][a-z0-9_]*=#[0-9a-fA-F]{8}")

internal fun parseUnrecognizedOverrides(serialized: String): List<String> =
  serialized.split(';').filter { entry ->
    savedPaletteEntry.matches(entry) && ThemeColorRole.entries.none { it.key == entry.substringBefore('=') }
  }

internal fun serializePaletteOverrides(
  overrides: Map<ThemeColorRole, Color>,
  unrecognized: List<String>,
): String =
  (listOf(serializeOverrides(overrides)) + unrecognized)
    .filter(String::isNotEmpty)
    .joinToString(";")
