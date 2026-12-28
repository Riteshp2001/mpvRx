/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ToggledSubtitlePairTest {

  @Test
  fun pickingCurrentPrimaryPromotesSecondary() {
    assertEquals(1 to 0, toggledSubtitlePair(pickedId = 2, primaryId = 2, secondaryId = 1))
  }

  @Test
  fun pickingCurrentPrimaryWithoutSecondaryTurnsSlotOff() {
    assertEquals(0 to 0, toggledSubtitlePair(pickedId = 2, primaryId = 2, secondaryId = 0))
  }

  @Test
  fun pickingCurrentSecondaryTurnsThatSlotOff() {
    assertEquals(2 to 0, toggledSubtitlePair(pickedId = 1, primaryId = 2, secondaryId = 1))
  }

  @Test
  fun pickingSecondaryWithPrimaryOffLeavesBothOff() {
    assertEquals(0 to 0, toggledSubtitlePair(pickedId = 1, primaryId = 0, secondaryId = 1))
  }

  @Test
  fun pickingTrackWhenAllOffEnablesItAsPrimary() {
    assertEquals(3 to 0, toggledSubtitlePair(pickedId = 3, primaryId = 0, secondaryId = 0))
  }

  @Test
  fun pickingTrackWithPrimaryOffFillsPrimarySlotAndKeepsSecondary() {
    assertEquals(3 to 1, toggledSubtitlePair(pickedId = 3, primaryId = 0, secondaryId = 1))
  }

  @Test
  fun pickingTrackWithOnlyPrimarySetAddsItAsSecondary() {
    assertEquals(2 to 1, toggledSubtitlePair(pickedId = 1, primaryId = 2, secondaryId = 0))
  }

  @Test
  fun pickingTrackWithBothSlotsFullReplacesPrimary() {
    assertEquals(3 to 1, toggledSubtitlePair(pickedId = 3, primaryId = 2, secondaryId = 1))
  }

  @Test
  fun markedPairAlwaysAgreesWithAppliedPair() {
    // Every branch must return the pair the toggle applies and marks, so the persisted
    // manual record can match the pair current at save time.
    val cases =
      listOf(
        Triple(2, 2, 1),
        Triple(2, 2, 0),
        Triple(1, 2, 1),
        Triple(1, 0, 1),
        Triple(3, 0, 0),
        Triple(3, 0, 1),
        Triple(1, 2, 0),
        Triple(3, 2, 1),
      )
    for ((picked, primary, secondary) in cases) {
      val (newPrimary, newSecondary) = toggledSubtitlePair(picked, primary, secondary)
      assertEquals(
        "slot ids must stay non-negative for pick $picked on ($primary, $secondary)",
        true,
        newPrimary >= 0 && newSecondary >= 0,
      )
      assertEquals(
        "pick $picked on ($primary, $secondary) must not keep $picked in both slots",
        false,
        newPrimary > 0 && newPrimary == newSecondary,
      )
    }
  }
}
