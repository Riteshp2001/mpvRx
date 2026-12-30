/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.gyrolet.mpvrx.ui.theme.CustomThemeDefinition
import app.gyrolet.mpvrx.ui.theme.ThemeColorRole
import app.gyrolet.mpvrx.ui.theme.VisualThemeDraft
import app.gyrolet.mpvrx.ui.theme.VisualThemeTarget
import app.gyrolet.mpvrx.ui.theme.clampIn
import app.gyrolet.mpvrx.ui.theme.visualTargetsAt
import app.gyrolet.mpvrx.ui.theme.visualThemeOverlayAlignment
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
  fun transportPreservesOldSharedAndNewIndependentProgressColors() {
    val legacy = palette(light = "progress=#FF102030", dark = "")
    assertEquals(legacy, ThemeShareFormat.decodeSerialized(requireNotNull(ThemeShareFormat.encodeSerialized(legacy))))
    val light = ThemeColorRole.entries.mapNotNull { role ->
      when (role) {
        ThemeColorRole.Progress -> "${role.key}=#FF102030"
        ThemeColorRole.VideoProgress -> "${role.key}=#FF223344"
        ThemeColorRole.MusicProgress -> "${role.key}=#80556677"
        ThemeColorRole.PlayerSelectedPanel -> "${role.key}=#FF8899AA"
        else -> null
      }
    }.joinToString(";")
    val current = palette(light = light, dark = "download_progress=#55001122")
    assertEquals(current, ThemeShareFormat.decodeSerialized(requireNotNull(ThemeShareFormat.encodeSerialized(current))))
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


  private fun visualTheme(name: String = "Ocean"): CustomThemeDefinition =
    CustomThemeDefinition(
      name = name,
      primaryLight = Color(0xFF112233),
      primaryDark = Color(0xFF223344),
      secondaryLight = Color(0xFF334455),
      secondaryDark = Color(0xFF445566),
      tertiaryLight = Color(0xFF556677),
      tertiaryDark = Color(0xFF667788),
      backgroundLight = Color.White,
      backgroundDark = Color.Black,
      lightOverrides = mapOf(ThemeColorRole.Primary to Color.Magenta, ThemeColorRole.Progress to Color.Cyan),
      darkOverrides = mapOf(ThemeColorRole.OnSurface to Color(0xAAFFFFFF)),
    )

  @Test
  fun visualPaletteEditMatchesRegularEditorAndPreservesOtherColors() {
    val source = visualTheme()
    val draft = VisualThemeDraft(source, source)
    val edited = draft.edit(ThemeColorRole.Primary, dark = false, Color.Red)
    assertEquals(Color.Red, edited.definition.primaryLight)
    assertNull(edited.definition.lightOverrides[ThemeColorRole.Primary])
    assertEquals(Color.Cyan, edited.definition.lightOverrides[ThemeColorRole.Progress])
    assertEquals(source.darkOverrides, edited.definition.darkOverrides)
    assertEquals(source, draft.definition)
    // Restoring a seed also restores an exact override inherited from a system palette.
    assertEquals(source, edited.reset(ThemeColorRole.Primary, dark = false).definition)
  }

  @Test
  fun visualComponentEditAndAutomaticResetOnlyTouchChosenDarkOrLightRole() {
    val source = visualTheme()
    val draft = VisualThemeDraft(source, null)
    val edited = draft.edit(ThemeColorRole.VideoProgress, dark = true, Color(0x80123456))
    assertEquals(Color(0x80123456), edited.definition.darkOverrides[ThemeColorRole.VideoProgress])
    assertEquals(source.lightOverrides, edited.definition.lightOverrides)
    assertEquals(source.darkOverrides[ThemeColorRole.OnSurface], edited.definition.darkOverrides[ThemeColorRole.OnSurface])
    assertEquals(source, edited.reset(ThemeColorRole.VideoProgress, dark = true).definition)
  }

  @Test
  fun visualSaveMergesCurrentCollectionWithoutOverwritingOtherThemes() {
    val source = visualTheme()
    val other = visualTheme("Forest")
    val draft = VisualThemeDraft(source.copy(name = "Sea"), source)
      .edit(ThemeColorRole.NewBadgeFill, dark = false, Color.Red)
    assertEquals(listOf(draft.definition, other), draft.savedThemes(listOf(source, other)))
    assertEquals(listOf(other, draft.definition), VisualThemeDraft(draft.definition, null).savedThemes(listOf(other)))
  }

  @Test
  fun visualSaveRejectsNameConflictEditedOrDeletedOriginalAndDuplicateRecords() {
    val source = visualTheme()
    val renamed = VisualThemeDraft(source.copy(name = "Sea"), source)
    assertNull(renamed.savedThemes(listOf(source, visualTheme("SEA"))))
    assertNull(renamed.savedThemes(listOf(source.copy(primaryLight = Color.Red))))
    assertNull(renamed.savedThemes(emptyList()))
    assertNull(renamed.savedThemes(listOf(source, source)))
    assertNull(VisualThemeDraft(source, null).savedThemes(listOf(visualTheme("OCEAN"))))
  }

  @Test
  fun visualTargetFindsSmallestControlAndRelatedRolesButNotWholePanel() {
    val viewport = Rect(0f, 0f, 400f, 800f)
    val wholePage = VisualThemeTarget(viewport, listOf(ThemeColorRole.Surface), false)
    val label = VisualThemeTarget(Rect(20f, 40f, 190f, 62f), listOf(ThemeColorRole.ControlSelectedText), true)
    val row = VisualThemeTarget(Rect(0f, 24f, 400f, 100f), listOf(ThemeColorRole.SecondaryContainer), true)
    val unrelated = VisualThemeTarget(Rect(220f, 40f, 390f, 62f), listOf(ThemeColorRole.OnSurface), true)
    assertEquals(
      listOf(label, row),
      visualTargetsAt(listOf(wholePage, row, unrelated, label), Offset(100f, 50f), viewport),
    )
    assertEquals(
      listOf(wholePage),
      visualTargetsAt(listOf(wholePage, row, label), Offset(390f, 790f), viewport),
    )
  }

  @Test
  fun visualTargetIgnoresEmptyBoundsAndEdgesAndKeepsEqualBoundsRelated() {
    val viewport = Rect(0f, 0f, 100f, 100f)
    val first = VisualThemeTarget(Rect(10f, 10f, 30f, 30f), listOf(ThemeColorRole.OnSurface), false)
    val second = first.copy(roles = listOf(ThemeColorRole.Outline))
    val empty = first.copy(bounds = Rect(10f, 10f, 10f, 30f))
    assertEquals(listOf(first, second), visualTargetsAt(listOf(first, empty, second), Offset(11f, 11f), viewport))
    assertEquals(emptyList<VisualThemeTarget>(), visualTargetsAt(listOf(first, empty), Offset(30f, 30f), viewport))
  }

  @Test
  fun visualHandleClampsInsideSafeViewport() {
    val limits = Rect(10f, 24f, 314f, 700f)
    assertEquals(Offset(10f, 24f), Offset(-50f, 10f).clampIn(limits))
    assertEquals(Offset(314f, 700f), Offset(360f, 800f).clampIn(limits))
    assertEquals(Offset(20f, 40f), Offset(20f, 40f).clampIn(limits))
  }

  @Test
  fun visualOverlayAnchorRemainsPhysicalLeftInRightToLeftLayouts() {
    val handle = IntSize(48, 48)
    val viewport = IntSize(360, 800)
    for (direction in LayoutDirection.entries) {
      val anchor = visualThemeOverlayAlignment.align(handle, viewport, direction)
      assertEquals(IntOffset.Zero, anchor)
      // The right-hand start position and the physical hit-test center must coincide.
      val x = anchor.x + 300
      assertEquals(324, x + handle.width / 2)
      assertTrue(x >= 0 && x + handle.width <= viewport.width)
    }
  }

}
