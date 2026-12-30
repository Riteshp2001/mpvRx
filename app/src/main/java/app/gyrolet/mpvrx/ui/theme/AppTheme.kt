/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.theme

import android.util.Base64
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import app.gyrolet.mpvrx.R
import java.nio.charset.StandardCharsets

data class CustomThemeDefinition(
  val name: String,
  val primaryLight: Color,
  val primaryDark: Color,
  val secondaryLight: Color,
  val secondaryDark: Color,
  val tertiaryLight: Color,
  val tertiaryDark: Color,
  val backgroundLight: Color,
  val backgroundDark: Color,
  val lightOverrides: Map<ThemeColorRole, Color> = emptyMap(),
  val darkOverrides: Map<ThemeColorRole, Color> = emptyMap(),
  // Keep valid roles from newer/retired palette editors even when they are not rendered.
  // Wallpaper updates also round-trip the saved collection.
  val lightUnrecognizedOverrides: List<String> = emptyList(),
  val darkUnrecognizedOverrides: List<String> = emptyList(),
) {
  fun serialize(): String =
    listOf(
      name,
      primaryLight.toHex(),
      primaryDark.toHex(),
      secondaryLight.toHex(),
      secondaryDark.toHex(),
      tertiaryLight.toHex(),
      tertiaryDark.toHex(),
      backgroundLight.toHex(),
      backgroundDark.toHex(),
      serializePaletteOverrides(lightOverrides, lightUnrecognizedOverrides),
      serializePaletteOverrides(darkOverrides, darkUnrecognizedOverrides),
    ).joinToString("|")

  fun lightColorScheme(): ColorScheme = baseLightColorScheme().withOverrides(lightOverrides)

  fun darkColorScheme(amoledMode: Boolean = false): ColorScheme {
    val scheme = baseDarkColorScheme().withOverrides(darkOverrides)
    // AMOLED is a separate display option, so it wins over custom surface overrides.
    return if (amoledMode) scheme.withAmoledSurfaces() else scheme
  }

  private fun baseLightColorScheme(): ColorScheme {
    val softOnColor = Color(0xFFFFF9FC)
    val primaryContainer = primaryLight.copy(alpha = 0.22f).compositeOver(backgroundLight)
    val secondaryContainer = secondaryLight.copy(alpha = 0.22f).compositeOver(backgroundLight)
    val tertiaryContainer = tertiaryLight.copy(alpha = 0.22f).compositeOver(backgroundLight)
    val surfaceVariant = primaryLight.copy(alpha = 0.10f).compositeOver(backgroundLight.darken(0.035f))
    val surfaceDim = backgroundLight.darken(0.075f)
    val surfaceBright = backgroundLight.lighten(0.012f)
    val surfaceContainerLowest = backgroundLight.lighten(0.018f)
    val surfaceContainerLow = primaryLight.copy(alpha = 0.030f).compositeOver(backgroundLight)
    val surfaceContainer = primaryLight.copy(alpha = 0.050f).compositeOver(backgroundLight)
    val surfaceContainerHigh = primaryLight.copy(alpha = 0.075f).compositeOver(backgroundLight)
    val surfaceContainerHighest = primaryLight.copy(alpha = 0.105f).compositeOver(backgroundLight)
    val accentSurfaces =
      listOf(
        backgroundLight,
        surfaceVariant,
        surfaceDim,
        surfaceBright,
        surfaceContainerLowest,
        surfaceContainerLow,
        surfaceContainer,
        surfaceContainerHigh,
        surfaceContainerHighest,
      )
    val primary = primaryLight.withMinimumContrastAgainst(accentSurfaces)
    val secondary = secondaryLight.withMinimumContrastAgainst(accentSurfaces)
    val tertiary = tertiaryLight.withMinimumContrastAgainst(accentSurfaces)
    return lightColorScheme(
      primary = primary,
      surfaceTint = primary,
      scrim = Color.Black,
      primaryFixed = primaryLight.copy(alpha = 0.22f).compositeOver(Color(0xFFF7F5F8)),
      primaryFixedDim = primaryLight.copy(alpha = 0.40f).compositeOver(Color(0xFFF7F5F8)),
      onPrimaryFixed = Color(0xFF1C1B1F),
      onPrimaryFixedVariant = Color(0xFF313033),
      secondaryFixed = secondaryLight.copy(alpha = 0.22f).compositeOver(Color(0xFFF7F5F8)),
      secondaryFixedDim = secondaryLight.copy(alpha = 0.40f).compositeOver(Color(0xFFF7F5F8)),
      onSecondaryFixed = Color(0xFF1C1B1F),
      onSecondaryFixedVariant = Color(0xFF313033),
      tertiaryFixed = tertiaryLight.copy(alpha = 0.22f).compositeOver(Color(0xFFF7F5F8)),
      tertiaryFixedDim = tertiaryLight.copy(alpha = 0.40f).compositeOver(Color(0xFFF7F5F8)),
      onTertiaryFixed = Color(0xFF1C1B1F),
      onTertiaryFixedVariant = Color(0xFF313033),
      onPrimary = primary.accessibleContentColor(),
      primaryContainer = primaryContainer,
      onPrimaryContainer = primaryContainer.accessibleContentColor(),
      secondary = secondary,
      onSecondary = secondary.accessibleContentColor(),
      secondaryContainer = secondaryContainer,
      onSecondaryContainer = secondaryContainer.accessibleContentColor(),
      tertiary = tertiary,
      onTertiary = tertiary.accessibleContentColor(),
      tertiaryContainer = tertiaryContainer,
      onTertiaryContainer = tertiaryContainer.accessibleContentColor(),
      error = Color(0xFFBA1A1A),
      onError = softOnColor,
      errorContainer = Color(0xFFFFDAD6),
      onErrorContainer = Color(0xFF93000A),
      background = backgroundLight,
      onBackground = Color(0xFF1C1B1F).withMinimumContrastAgainst(backgroundLight),
      surface = backgroundLight,
      onSurface = Color(0xFF1C1B1F).withMinimumContrastAgainst(backgroundLight),
      surfaceVariant = surfaceVariant,
      onSurfaceVariant = Color(0xFF49454F).withMinimumContrastAgainst(surfaceVariant),
      outline = secondaryLight.copy(alpha = 0.6f).compositeOver(Color(0xFF79747E)),
      outlineVariant = primaryLight.copy(alpha = 0.20f).compositeOver(Color(0xFFCAC4D0)),
      inverseSurface = backgroundDark,
      inverseOnSurface = Color(0xFFF4EFF4),
      inversePrimary = primaryDark.withMinimumContrastAgainst(backgroundDark),
      surfaceDim = surfaceDim,
      surfaceBright = surfaceBright,
      surfaceContainerLowest = surfaceContainerLowest,
      surfaceContainerLow = surfaceContainerLow,
      surfaceContainer = surfaceContainer,
      surfaceContainerHigh = surfaceContainerHigh,
      surfaceContainerHighest = surfaceContainerHighest,
    )
  }

  private fun baseDarkColorScheme(): ColorScheme {
    val primaryContainer = primaryLight.darken(0.2f)
    val secondaryContainer = secondaryLight.darken(0.2f)
    val tertiaryContainer = tertiaryLight.darken(0.2f)
    val surfaceVariant = primaryDark.copy(alpha = 0.18f).compositeOver(Color(0xFF2A2A2A))
    val surfaceContainerLowest = backgroundDark.darken(0.2f)
    val surfaceContainerLow = primaryDark.copy(alpha = 0.08f).compositeOver(backgroundDark)
    val surfaceContainer = primaryDark.copy(alpha = 0.08f).compositeOver(backgroundDark)
    val surfaceContainerHigh = primaryDark.copy(alpha = 0.12f).compositeOver(backgroundDark)
    val surfaceContainerHighest = primaryDark.copy(alpha = 0.16f).compositeOver(backgroundDark)
    val accentSurfaces =
      listOf(
        backgroundDark,
        surfaceVariant,
        surfaceContainerLowest,
        surfaceContainerLow,
        surfaceContainer,
        surfaceContainerHigh,
        surfaceContainerHighest,
      )
    val primary = primaryDark.withMinimumContrastAgainst(accentSurfaces)
    val secondary = secondaryDark.withMinimumContrastAgainst(accentSurfaces)
    val tertiary = tertiaryDark.withMinimumContrastAgainst(accentSurfaces)
    return darkColorScheme(
      primary = primary,
      surfaceTint = primary,
      scrim = Color.Black,
      primaryFixed = primaryLight.copy(alpha = 0.22f).compositeOver(Color(0xFFF7F5F8)),
      primaryFixedDim = primaryLight.copy(alpha = 0.40f).compositeOver(Color(0xFFF7F5F8)),
      onPrimaryFixed = Color(0xFF1C1B1F),
      onPrimaryFixedVariant = Color(0xFF313033),
      secondaryFixed = secondaryLight.copy(alpha = 0.22f).compositeOver(Color(0xFFF7F5F8)),
      secondaryFixedDim = secondaryLight.copy(alpha = 0.40f).compositeOver(Color(0xFFF7F5F8)),
      onSecondaryFixed = Color(0xFF1C1B1F),
      onSecondaryFixedVariant = Color(0xFF313033),
      tertiaryFixed = tertiaryLight.copy(alpha = 0.22f).compositeOver(Color(0xFFF7F5F8)),
      tertiaryFixedDim = tertiaryLight.copy(alpha = 0.40f).compositeOver(Color(0xFFF7F5F8)),
      onTertiaryFixed = Color(0xFF1C1B1F),
      onTertiaryFixedVariant = Color(0xFF313033),
      onPrimary = primary.accessibleContentColor(),
      primaryContainer = primaryContainer,
      onPrimaryContainer = primaryContainer.accessibleContentColor(),
      secondary = secondary,
      onSecondary = secondary.accessibleContentColor(),
      secondaryContainer = secondaryContainer,
      onSecondaryContainer = secondaryContainer.accessibleContentColor(),
      tertiary = tertiary,
      onTertiary = tertiary.accessibleContentColor(),
      tertiaryContainer = tertiaryContainer,
      onTertiaryContainer = tertiaryContainer.accessibleContentColor(),
      error = Color(0xFFFFB4AB),
      onError = Color(0xFF690005),
      errorContainer = Color(0xFF93000A),
      onErrorContainer = Color(0xFFFFDAD6),
      background = backgroundDark,
      onBackground = Color(0xFFE6E1E5).withMinimumContrastAgainst(backgroundDark),
      surface = backgroundDark,
      onSurface = Color(0xFFE6E1E5).withMinimumContrastAgainst(backgroundDark),
      surfaceVariant = surfaceVariant,
      onSurfaceVariant = Color(0xFFCAC4D0).withMinimumContrastAgainst(surfaceVariant),
      outline = secondaryDark.copy(alpha = 0.5f).compositeOver(Color(0xFF938F99)),
      outlineVariant = primaryDark.copy(alpha = 0.22f).compositeOver(Color(0xFF49454F)),
      inverseSurface = backgroundLight,
      inverseOnSurface = Color(0xFF313033),
      inversePrimary = primaryLight.withMinimumContrastAgainst(backgroundLight),
      surfaceDim = backgroundDark,
      surfaceBright = primaryDark.copy(alpha = 0.20f).compositeOver(backgroundDark),
      surfaceContainerLowest = surfaceContainerLowest,
      surfaceContainerLow = surfaceContainerLow,
      surfaceContainer = surfaceContainer,
      surfaceContainerHigh = surfaceContainerHigh,
      surfaceContainerHighest = surfaceContainerHighest,
    )
  }

  companion object {
    /** Capture every role when copying a system-generated palette. */
    fun fromColorSchemes(
      name: String,
      light: ColorScheme,
      dark: ColorScheme,
    ): CustomThemeDefinition =
      CustomThemeDefinition(
        name = name,
        primaryLight = light.primary,
        primaryDark = dark.primary,
        secondaryLight = light.secondary,
        secondaryDark = dark.secondary,
        tertiaryLight = light.tertiary,
        tertiaryDark = dark.tertiary,
        backgroundLight = light.background,
        backgroundDark = dark.background,
        lightOverrides = ThemeColorRole.entries.associateWith { it.color(light) },
        darkOverrides = ThemeColorRole.entries.associateWith { it.color(dark) },
      )

    fun parse(serialized: String): CustomThemeDefinition? {
      val parts = serialized.split('|')
      if ((parts.size != 5 && parts.size != 9 && parts.size != 11) || parts[0].isBlank()) return null
      return runCatching {
        val primaryLight = Color(android.graphics.Color.parseColor(parts[1]))
        val primaryDark = Color(android.graphics.Color.parseColor(parts[2]))
        CustomThemeDefinition(
          name = parts[0],
          primaryLight = primaryLight,
          primaryDark = primaryDark,
          secondaryLight = if (parts.size >= 9) Color(android.graphics.Color.parseColor(parts[3])) else primaryLight,
          secondaryDark = if (parts.size >= 9) Color(android.graphics.Color.parseColor(parts[4])) else primaryDark,
          tertiaryLight = if (parts.size >= 9) Color(android.graphics.Color.parseColor(parts[5])) else primaryLight,
          tertiaryDark = if (parts.size >= 9) Color(android.graphics.Color.parseColor(parts[6])) else primaryDark,
          backgroundLight = Color(android.graphics.Color.parseColor(parts[if (parts.size >= 9) 7 else 3])),
          backgroundDark = Color(android.graphics.Color.parseColor(parts[if (parts.size >= 9) 8 else 4])),
          lightOverrides = parts.getOrNull(9)?.let(::parseOverrides).orEmpty(),
          darkOverrides = parts.getOrNull(10)?.let(::parseOverrides).orEmpty(),
          lightUnrecognizedOverrides = parts.getOrNull(9)?.let(::parseUnrecognizedOverrides).orEmpty(),
          darkUnrecognizedOverrides = parts.getOrNull(10)?.let(::parseUnrecognizedOverrides).orEmpty(),
        )
      }.getOrNull()
    }

    fun parseCollection(serialized: String): List<CustomThemeDefinition> {
      if (serialized.isBlank()) return emptyList()
      val decoded =
        serialized
          .split(',')
          .mapNotNull { record ->
            runCatching {
              val bytes = Base64.decode(record, Base64.NO_WRAP or Base64.URL_SAFE)
              parse(String(bytes, StandardCharsets.UTF_8))
            }.getOrNull()
          }
      return decoded.takeIf(List<CustomThemeDefinition>::isNotEmpty)
        ?: listOfNotNull(parse(serialized))
    }

    fun serializeCollection(themes: List<CustomThemeDefinition>): String =
      themes.joinToString(",") { theme ->
        Base64.encodeToString(
          theme.serialize().toByteArray(StandardCharsets.UTF_8),
          Base64.NO_WRAP or Base64.URL_SAFE,
        )
      }
  }
}

private fun Color.toHex(): String = "#%08X".format(toArgb())

/**
 * App themes inspired by Aniyomi design
 * Each theme has light and dark color schemes with unique backgrounds
 */
enum class AppTheme(
  @StringRes val titleRes: Int,
  val primaryLight: Color,
  val primaryDark: Color,
  val secondaryLight: Color,
  val secondaryDark: Color,
  val tertiaryLight: Color,
  val tertiaryDark: Color,
  // Background colors - tinted with theme color
  val backgroundLight: Color,
  val backgroundDark: Color,
  val isDynamic: Boolean = false,
) {
  Lavender(
    titleRes = R.string.theme_default,
    primaryLight = Color(0xFF7C5AB8),
    primaryDark = Color(0xFFCFBCFF),
    secondaryLight = Color(0xFF635B70),
    secondaryDark = Color(0xFFCBC3DA),
    tertiaryLight = Color(0xFF7E525A),
    tertiaryDark = Color(0xFFF2B8C1),
    backgroundLight = Color(0xFFFCF8FF),
    backgroundDark = Color(0xFF16121A),
  ),
  Dynamic(
    titleRes = R.string.theme_dynamic,
    primaryLight = Color(0xFF6750A4),
    primaryDark = Color(0xFFD0BCFF),
    secondaryLight = Color(0xFF625B71),
    secondaryDark = Color(0xFFCCC2DC),
    tertiaryLight = Color(0xFF7D5260),
    tertiaryDark = Color(0xFFEFB8C8),
    backgroundLight = Color(0xFFFFFBFF),
    backgroundDark = Color(0xFF1C1B1F),
    isDynamic = true,
  ),
  Catppuccin(
    titleRes = R.string.theme_catppuccin,
    primaryLight = Color(0xFF4C6B9A),
    primaryDark = Color(0xFF9BA8CF),
    secondaryLight = Color(0xFFB76B8F),
    secondaryDark = Color(0xFFD4A5B8),
    tertiaryLight = Color(0xFFB8763E),
    tertiaryDark = Color(0xFF8AB8A8),
    backgroundLight = Color(0xFFEFF1F5),
    backgroundDark = Color(0xFF1E1E2E),
  ),
  Aurora(
    titleRes = R.string.theme_aurora,
    primaryLight = Color(0xFF0B3FA0),
    primaryDark = Color(0xFF5B93FF),
    secondaryLight = Color(0xFF5C6B8C),
    secondaryDark = Color(0xFF9FAEC9),
    tertiaryLight = Color(0xFF3648A6),
    tertiaryDark = Color(0xFF97A8FF),
    backgroundLight = Color(0xFFF3F6FF),
    backgroundDark = Color(0xFF04070F),
  ),
  Cloudflare(
    titleRes = R.string.theme_cloudflare,
    primaryLight = Color(0xFFF6821F),
    primaryDark = Color(0xFFFFB77C),
    secondaryLight = Color(0xFF6B5E4C),
    secondaryDark = Color(0xFFD6C5AC),
    tertiaryLight = Color(0xFF855316),
    tertiaryDark = Color(0xFFFABD71),
    backgroundLight = Color(0xFFFFFBF7),
    backgroundDark = Color(0xFF1A1612),
  ),
  CottonCandy(
    titleRes = R.string.theme_cotton_candy,
    primaryLight = Color(0xFFE993C1),
    primaryDark = Color(0xFFFFB1D5),
    secondaryLight = Color(0xFF70A2C2),
    secondaryDark = Color(0xFF9ED0EF),
    tertiaryLight = Color(0xFF9C68AC),
    tertiaryDark = Color(0xFFDEB0E9),
    backgroundLight = Color(0xFFFFF8FA),
    backgroundDark = Color(0xFF1A1418),
  ),
  Doom(
    titleRes = R.string.theme_doom,
    primaryLight = Color(0xFFBB2929),
    primaryDark = Color(0xFFFF6B6B),
    secondaryLight = Color(0xFF6B5353),
    secondaryDark = Color(0xFFD6BABA),
    tertiaryLight = Color(0xFF8C4A4A),
    tertiaryDark = Color(0xFFFFB4AB),
    backgroundLight = Color(0xFFFFF8F7),
    backgroundDark = Color(0xFF1A1010),
  ),
  GreenApple(
    titleRes = R.string.theme_green_apple,
    primaryLight = Color(0xFF2E7D32),
    primaryDark = Color(0xFF81C784),
    secondaryLight = Color(0xFF4A6349),
    secondaryDark = Color(0xFFB0CFB1),
    tertiaryLight = Color(0xFF3D7B5F),
    tertiaryDark = Color(0xFF8FD5B7),
    backgroundLight = Color(0xFFF6FFF6),
    backgroundDark = Color(0xFF0F1A0F),
  ),
  Gruvbox(
    titleRes = R.string.theme_gruvbox,
    primaryLight = Color(0xFF9D5B3F),
    primaryDark = Color(0xFFD89B6A),
    secondaryLight = Color(0xFF7A7556),
    secondaryDark = Color(0xFFB0AE8A),
    tertiaryLight = Color(0xFF4A7B7C),
    tertiaryDark = Color(0xFF8AAFA8),
    backgroundLight = Color(0xFFFBF1C7),
    backgroundDark = Color(0xFF282828),
  ),
  Kanagawa(
    titleRes = R.string.theme_kanagawa,
    primaryLight = Color(0xFF5A7785),
    primaryDark = Color(0xFF7E9CD8),
    secondaryLight = Color(0xFF8A7A6E),
    secondaryDark = Color(0xFFDCA561),
    tertiaryLight = Color(0xFF6A8E7F),
    tertiaryDark = Color(0xFF98BB6C),
    backgroundLight = Color(0xFFF2ECBC),
    backgroundDark = Color(0xFF1F1F28),
  ),
  Default(
    titleRes = R.string.theme_classic,
    primaryLight = Color(0xFF794F81),
    primaryDark = Color(0xFFE8B5EF),
    secondaryLight = Color(0xFF6A596C),
    secondaryDark = Color(0xFFD6C0D6),
    tertiaryLight = Color(0xFF82524D),
    tertiaryDark = Color(0xFFF5B7B0),
    backgroundLight = Color(0xFFF7F5F8),
    backgroundDark = Color(0xFF161217),
  ),
  Midnight(
    titleRes = R.string.theme_midnight,
    primaryLight = Color(0xFF0D47A1),
    primaryDark = Color(0xFF90CAF9),
    secondaryLight = Color(0xFF455A64),
    secondaryDark = Color(0xFFB0BEC5),
    tertiaryLight = Color(0xFF1565C0),
    tertiaryDark = Color(0xFF64B5F6),
    backgroundLight = Color(0xFFF5F9FF),
    backgroundDark = Color(0xFF0D1117),
  ),
  Mocha(
    titleRes = R.string.theme_mocha,
    primaryLight = Color(0xFF795548),
    primaryDark = Color(0xFFBCAAA4),
    secondaryLight = Color(0xFF5D4037),
    secondaryDark = Color(0xFFA1887F),
    tertiaryLight = Color(0xFF6D4C41),
    tertiaryDark = Color(0xFFD7CCC8),
    backgroundLight = Color(0xFFFFF9F5),
    backgroundDark = Color(0xFF1A1512),
  ),
  Strawberry(
    titleRes = R.string.theme_strawberry,
    primaryLight = Color(0xFFD81B60),
    primaryDark = Color(0xFFF48FB1),
    secondaryLight = Color(0xFF6B4958),
    secondaryDark = Color(0xFFD6B0C1),
    tertiaryLight = Color(0xFFC2185B),
    tertiaryDark = Color(0xFFF8BBD9),
    backgroundLight = Color(0xFFFFF5F8),
    backgroundDark = Color(0xFF1A1015),
  ),
  Tidal(
    titleRes = R.string.theme_tidal,
    primaryLight = Color(0xFF00796B),
    primaryDark = Color(0xFF80CBC4),
    secondaryLight = Color(0xFF4A635E),
    secondaryDark = Color(0xFFB0CFC9),
    tertiaryLight = Color(0xFF00897B),
    tertiaryDark = Color(0xFF4DB6AC),
    backgroundLight = Color(0xFFF2FFFD),
    backgroundDark = Color(0xFF0F1A18),
  ),
  Nord(
    titleRes = R.string.theme_nord,
    primaryLight = Color(0xFF5E81AC),
    primaryDark = Color(0xFF88C0D0),
    secondaryLight = Color(0xFF4C566A),
    secondaryDark = Color(0xFFD8DEE9),
    tertiaryLight = Color(0xFFB48EAD),
    tertiaryDark = Color(0xFFD8A9C4),
    backgroundLight = Color(0xFFECEFF4),
    backgroundDark = Color(0xFF2E3440),
  ),
  RosePine(
    titleRes = R.string.theme_rose_pine,
    primaryLight = Color(0xFF907AA9),
    primaryDark = Color(0xFFC4A7E7),
    secondaryLight = Color(0xFFB4637A),
    secondaryDark = Color(0xFFEBBCBA),
    tertiaryLight = Color(0xFF7A9A8A),
    tertiaryDark = Color(0xFF9CCFD8),
    backgroundLight = Color(0xFFFAF4ED),
    backgroundDark = Color(0xFF232136),
  ),
  TakoGreen(
    titleRes = R.string.theme_tako_green,
    primaryLight = Color(0xFF66BB6A),
    primaryDark = Color(0xFFA5D6A7),
    secondaryLight = Color(0xFF546E7A),
    secondaryDark = Color(0xFF90A4AE),
    tertiaryLight = Color(0xFF43A047),
    tertiaryDark = Color(0xFF81C784),
    backgroundLight = Color(0xFFF5FFF5),
    backgroundDark = Color(0xFF121A12),
  ),
  TokyoNight(
    titleRes = R.string.theme_tokyo_night,
    primaryLight = Color(0xFF3D5A80),
    primaryDark = Color(0xFF7D9BC1),
    secondaryLight = Color(0xFF6B5B95),
    secondaryDark = Color(0xFFA89DC9),
    tertiaryLight = Color(0xFF4A6B5C),
    tertiaryDark = Color(0xFF8AB4A3),
    backgroundLight = Color(0xFFF0F1F5),
    backgroundDark = Color(0xFF1A1B26),
  ),
  YinYang(
    titleRes = R.string.theme_yin_yang,
    primaryLight = Color(0xFF424242),
    primaryDark = Color(0xFFBDBDBD),
    secondaryLight = Color(0xFF616161),
    secondaryDark = Color(0xFFE0E0E0),
    tertiaryLight = Color(0xFF757575),
    tertiaryDark = Color(0xFFEEEEEE),
    backgroundLight = Color(0xFFFAFAFA),
    backgroundDark = Color(0xFF121212),
  ),
  Yotsuba(
    titleRes = R.string.theme_yotsuba,
    primaryLight = Color(0xFFFF8A65),
    primaryDark = Color(0xFFFFAB91),
    secondaryLight = Color(0xFF6D5D5B),
    secondaryDark = Color(0xFFD6C4C2),
    tertiaryLight = Color(0xFFFF7043),
    tertiaryDark = Color(0xFFFFCCBC),
    backgroundLight = Color(0xFFFFF8F5),
    backgroundDark = Color(0xFF1A1412),
  ),
  Sapphire(
    titleRes = R.string.theme_sapphire,
    primaryLight = Color(0xFF1E88E5),
    primaryDark = Color(0xFF64B5F6),
    secondaryLight = Color(0xFF5C6BC0),
    secondaryDark = Color(0xFF9FA8DA),
    tertiaryLight = Color(0xFF0288D1),
    tertiaryDark = Color(0xFF4FC3F7),
    backgroundLight = Color(0xFFF3F8FF),
    backgroundDark = Color(0xFF0D1620),
  ),
  Sunset(
    titleRes = R.string.theme_sunset,
    primaryLight = Color(0xFFE65100),
    primaryDark = Color(0xFFFF9E80),
    secondaryLight = Color(0xFFEF6C00),
    secondaryDark = Color(0xFFFFCC80),
    tertiaryLight = Color(0xFFF4511E),
    tertiaryDark = Color(0xFFFF8A65),
    backgroundLight = Color(0xFFFFF5F0),
    backgroundDark = Color(0xFF1A120D),
  ),
  Ocean(
    titleRes = R.string.theme_ocean,
    primaryLight = Color(0xFF006064),
    primaryDark = Color(0xFF4DD0E1),
    secondaryLight = Color(0xFF00838F),
    secondaryDark = Color(0xFF80DEEA),
    tertiaryLight = Color(0xFF0097A7),
    tertiaryDark = Color(0xFF26C6DA),
    backgroundLight = Color(0xFFF0FFFF),
    backgroundDark = Color(0xFF0A1A1C),
  ),
  Forest(
    titleRes = R.string.theme_forest,
    primaryLight = Color(0xFF1B5E20),
    primaryDark = Color(0xFF66BB6A),
    secondaryLight = Color(0xFF33691E),
    secondaryDark = Color(0xFF9CCC65),
    tertiaryLight = Color(0xFF2E7D32),
    tertiaryDark = Color(0xFFA5D6A7),
    backgroundLight = Color(0xFFF1F8E9),
    backgroundDark = Color(0xFF0D1A0D),
  ),
  RoseGold(
    titleRes = R.string.theme_rose_gold,
    primaryLight = Color(0xFFB76E79),
    primaryDark = Color(0xFFE8A9B0),
    secondaryLight = Color(0xFFAD8075),
    secondaryDark = Color(0xFFDDBFB8),
    tertiaryLight = Color(0xFFD4A5A5),
    tertiaryDark = Color(0xFFF5D5D5),
    backgroundLight = Color(0xFFFFF5F5),
    backgroundDark = Color(0xFF1A1315),
  ),
  Violet(
    titleRes = R.string.theme_violet,
    primaryLight = Color(0xFF6A1B9A),
    primaryDark = Color(0xFFCE93D8),
    secondaryLight = Color(0xFF7B1FA2),
    secondaryDark = Color(0xFFE1BEE7),
    tertiaryLight = Color(0xFF8E24AA),
    tertiaryDark = Color(0xFFBA68C8),
    backgroundLight = Color(0xFFFCF5FF),
    backgroundDark = Color(0xFF150D1A),
  ),
  Amber(
    titleRes = R.string.theme_amber,
    primaryLight = Color(0xFFFF8F00),
    primaryDark = Color(0xFFFFCA28),
    secondaryLight = Color(0xFFFFA000),
    secondaryDark = Color(0xFFFFD54F),
    tertiaryLight = Color(0xFFFFB300),
    tertiaryDark = Color(0xFFFFE082),
    backgroundLight = Color(0xFFFFFBF0),
    backgroundDark = Color(0xFF1A1508),
  ),
  Coral(
    titleRes = R.string.theme_coral,
    primaryLight = Color(0xFFFF5252),
    primaryDark = Color(0xFFFF8A80),
    secondaryLight = Color(0xFFFF6E40),
    secondaryDark = Color(0xFFFFAB91),
    tertiaryLight = Color(0xFFFF7043),
    tertiaryDark = Color(0xFFFFCCBC),
    backgroundLight = Color(0xFFFFF5F5),
    backgroundDark = Color(0xFF1A1010),
  ),
  Slate(
    titleRes = R.string.theme_slate,
    primaryLight = Color(0xFF455A64),
    primaryDark = Color(0xFF90A4AE),
    secondaryLight = Color(0xFF546E7A),
    secondaryDark = Color(0xFFB0BEC5),
    tertiaryLight = Color(0xFF607D8B),
    tertiaryDark = Color(0xFFCFD8DC),
    backgroundLight = Color(0xFFF5F7F8),
    backgroundDark = Color(0xFF151A1C),
  ),
  Dracula(
    titleRes = R.string.theme_dracula,
    primaryLight = Color(0xFF6272A4),
    primaryDark = Color(0xFFBD93F9),
    secondaryLight = Color(0xFF44475A),
    secondaryDark = Color(0xFFFF79C6),
    tertiaryLight = Color(0xFF50FA7B),
    tertiaryDark = Color(0xFF8BE9FD),
    backgroundLight = Color(0xFFF8F8F2),
    backgroundDark = Color(0xFF282A36),
  ),
  Monochrome(
    titleRes = R.string.theme_monochrome,
    primaryLight = Color(0xFF212121),
    primaryDark = Color(0xFFE0E0E0),
    secondaryLight = Color(0xFF424242),
    secondaryDark = Color(0xFFBDBDBD),
    tertiaryLight = Color(0xFF616161),
    tertiaryDark = Color(0xFF9E9E9E),
    backgroundLight = Color(0xFFFFFFFF),
    backgroundDark = Color(0xFF0A0A0A),
  ),
  ;

  fun toCustomTheme(name: String): CustomThemeDefinition =
    CustomThemeDefinition(
      name = name,
      primaryLight = primaryLight,
      primaryDark = primaryDark,
      secondaryLight = secondaryLight,
      secondaryDark = secondaryDark,
      tertiaryLight = tertiaryLight,
      tertiaryDark = tertiaryDark,
      backgroundLight = backgroundLight,
      backgroundDark = backgroundDark,
    )

  fun getLightColorScheme(): ColorScheme = toCustomTheme(name).lightColorScheme()

  fun getDarkColorScheme(): ColorScheme = toCustomTheme(name).darkColorScheme()

  fun getAmoledColorScheme(): ColorScheme = toCustomTheme(name).darkColorScheme(amoledMode = true)
}

/** Keep accents and text while lifting cards above an independently black canvas. */
private fun ColorScheme.withAmoledSurfaces(): ColorScheme =
  copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = primary.copy(alpha = 0.08f).compositeOver(Color(0xFF1A1A1A)),
    surfaceContainer = primary.copy(alpha = 0.05f).compositeOver(Color(0xFF151515)),
    surfaceContainerLow = primary.copy(alpha = 0.05f).compositeOver(Color(0xFF151515)),
    surfaceContainerLowest = Color.Black,
    surfaceContainerHigh = primary.copy(alpha = 0.05f).compositeOver(Color(0xFF151515)),
    surfaceContainerHighest = primary.copy(alpha = 0.08f).compositeOver(Color(0xFF1F1F1F)),
    surfaceDim = Color.Black,
    surfaceBright = primary.copy(alpha = 0.06f).compositeOver(Color(0xFF2A2A2A)),
  )

// Extension functions for color manipulation
private const val MINIMUM_TEXT_CONTRAST = 4.5f

internal fun Color.accessibleContentColor(): Color {
  val blackContrast = contrastRatio(Color.Black)
  val whiteContrast = contrastRatio(Color.White)
  return if (blackContrast >= whiteContrast) Color.Black else Color.White
}

private fun Color.withMinimumContrastAgainst(background: Color): Color = withMinimumContrastAgainst(listOf(background))

private fun Color.withMinimumContrastAgainst(backgrounds: List<Color>): Color {
  if (backgrounds.minOf { background -> contrastRatio(background) } >= MINIMUM_TEXT_CONTRAST) return this

  val blackContrast = backgrounds.minOf { background -> Color.Black.contrastRatio(background) }
  val whiteContrast = backgrounds.minOf { background -> Color.White.contrastRatio(background) }
  val target = if (blackContrast >= whiteContrast) Color.Black else Color.White
  var insufficientFraction = 0f
  var sufficientFraction = 1f
  repeat(12) {
    val fraction = (insufficientFraction + sufficientFraction) / 2f
    val candidate = blendToward(target, fraction)
    if (backgrounds.minOf { background -> candidate.contrastRatio(background) } >= MINIMUM_TEXT_CONTRAST) {
      sufficientFraction = fraction
    } else {
      insufficientFraction = fraction
    }
  }
  return blendToward(target, sufficientFraction)
}

private fun Color.contrastRatio(other: Color): Float {
  val relativeLuminance = luminance()
  val otherRelativeLuminance = other.luminance()
  val lighter = maxOf(relativeLuminance, otherRelativeLuminance)
  val darker = minOf(relativeLuminance, otherRelativeLuminance)
  return (lighter + 0.05f) / (darker + 0.05f)
}

private fun Color.blendToward(
  target: Color,
  fraction: Float,
): Color =
  Color(
    red = red + (target.red - red) * fraction,
    green = green + (target.green - green) * fraction,
    blue = blue + (target.blue - blue) * fraction,
    alpha = alpha + (target.alpha - alpha) * fraction,
  )

private fun Color.darken(factor: Float): Color =
  Color(
    red = (red * (1 - factor)).coerceIn(0f, 1f),
    green = (green * (1 - factor)).coerceIn(0f, 1f),
    blue = (blue * (1 - factor)).coerceIn(0f, 1f),
    alpha = alpha,
  )

private fun Color.lighten(factor: Float): Color =
  Color(
    red = (red + (1 - red) * factor).coerceIn(0f, 1f),
    green = (green + (1 - green) * factor).coerceIn(0f, 1f),
    blue = (blue + (1 - blue) * factor).coerceIn(0f, 1f),
    alpha = alpha,
  )

private fun Color.compositeOver(background: Color): Color {
  val bgAlpha = background.alpha
  val fgAlpha = alpha
  val a = fgAlpha + bgAlpha * (1f - fgAlpha)
  return if (a == 0f) {
    Color.Transparent
  } else {
    Color(
      red = (red * fgAlpha + background.red * bgAlpha * (1f - fgAlpha)) / a,
      green = (green * fgAlpha + background.green * bgAlpha * (1f - fgAlpha)) / a,
      blue = (blue * fgAlpha + background.blue * bgAlpha * (1f - fgAlpha)) / a,
      alpha = a,
    )
  }
}
