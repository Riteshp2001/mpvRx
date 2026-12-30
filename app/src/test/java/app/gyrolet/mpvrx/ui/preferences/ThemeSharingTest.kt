/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.preferences

import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class ThemeSharingTest {
  private fun palette(
    name: String = "My theme 🎨",
    light: String = "on_primary=#FF112233",
    dark: String = "surface=#FF445566",
  ): String = (listOf(name) + List(8) { "#FF123456" } + listOf(light, dark)).joinToString("|")

  private fun uncheckedEnvelope(payload: String): String =
    ThemeShareFormat.PREFIX + Base64.getUrlEncoder().withoutPadding()
      .encodeToString(payload.toByteArray(StandardCharsets.UTF_8))

  @Test
  fun preservesUnicodeNameAndAllLightDarkRolesExactly() {
    val allLightRoles = ThemeColorRole.entries.joinToString(";") { "${it.key}=#FF123456" }
    val allDarkRoles = ThemeColorRole.entries.joinToString(";") { "${it.key}=#AABBCCDD" }
    val original = palette(light = allLightRoles, dark = allDarkRoles)
    val code = requireNotNull(ThemeShareFormat.encodeSerialized(original))
    assertTrue(code.startsWith(ThemeShareFormat.PREFIX))
    assertEquals(original, ThemeShareFormat.decodeSerialized("  $code\n"))
  }

  @Test
  fun acceptsBasePaletteWithNoOverrides() {
    val original = palette(light = "", dark = "")
    assertEquals(original, ThemeShareFormat.decodeSerialized(requireNotNull(ThemeShareFormat.encodeSerialized(original))))
  }

  @Test
  fun rejectsMalformedUnknownOrDuplicateRolesInsteadOfLosingColors() {
    for (overrides in listOf(
      "unknown_role=#FF123456",
      "primary=#FF123456;primary=#FFFFFFFF",
      "primary=#123456",
      "primary=#NOTCOLOR",
      "primary=#FF123456;",
      "primary",
      "surface=#FF123456;primary=#FF123456",
    )) {
      val malformed = palette(light = overrides)
      assertNull(ThemeShareFormat.encodeSerialized(malformed))
      assertNull(ThemeShareFormat.decodeSerialized(uncheckedEnvelope(malformed)))
    }
  }

  @Test
  fun rejectsInvalidNamesAndReservedWallpaperName() {
    for (name in listOf("", " ", "name|extra", "name\nwith control", "__wallpaper__", "__WALLPAPER__", "x".repeat(257))) {
      val malformed = palette(name = name)
      assertNull(ThemeShareFormat.encodeSerialized(malformed))
      assertNull(ThemeShareFormat.decodeSerialized(uncheckedEnvelope(malformed)))
    }
  }

  @Test
  fun rejectsUnsupportedVersionNonCanonicalTransportAndOversize() {
    val code = requireNotNull(ThemeShareFormat.encodeSerialized(palette()))
    assertNull(ThemeShareFormat.decodeSerialized(code.replace("v1:", "v2:")))
    assertNull(ThemeShareFormat.decodeSerialized(code + "="))
    assertNull(ThemeShareFormat.decodeSerialized(code + "!"))
    assertNull(ThemeShareFormat.decodeSerialized(ThemeShareFormat.PREFIX))
    assertNull(ThemeShareFormat.decodeSerialized(ThemeShareFormat.PREFIX + "A".repeat(ThemeShareFormat.MAX_LENGTH)))
    // Valid Base64 for bytes that cannot be decoded as UTF-8.
    assertNull(ThemeShareFormat.decodeSerialized(ThemeShareFormat.PREFIX + "_w"))
  }

  @Test
  fun rejectsOtherSettingsPayloadsAndInvalidBaseColors() {
    for (serialized in listOf(
      """{"customTheme":"value","password":"private"}""",
      palette().replaceFirst("#FF123456", "red"),
      palette() + "|extra_setting",
    )) {
      assertNull(ThemeShareFormat.decodeSerialized(uncheckedEnvelope(serialized)))
      assertNull(ThemeShareFormat.encodeSerialized(serialized))
    }
  }

  @Test
  fun collisionNamesNeverOverwriteExistingTheme() {
    assertEquals("Ocean", ThemeShareFormat.availableName("Ocean", listOf("Forest")))
    assertEquals("Ocean (3)", ThemeShareFormat.availableName("Ocean", listOf("ocean", "OCEAN (2)", "Forest")))
    val longName = "🌊".repeat(128)
    val candidate = ThemeShareFormat.availableName(longName, listOf(longName))
    assertTrue(candidate.length <= 256)
    assertTrue(StandardCharsets.UTF_8.newEncoder().canEncode(candidate))
    assertTrue(candidate.endsWith(" (2)"))
  }
}
