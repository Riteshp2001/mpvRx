/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JellyfinMetadataInputTest {
  @Test
  fun yearKeepsAtMostFourDigits() {
    assertEquals("2026", normalizeJellyfinYear("20a261"))
    assertEquals("12", normalizeJellyfinYear("1-2"))
    assertEquals("", normalizeJellyfinYear("abc"))
  }

  @Test
  fun indexMatchesOriginalIntegerModel() {
    assertEquals("7", normalizeJellyfinIndex("00a7"))
    assertEquals("0", normalizeJellyfinIndex("0"))
    assertEquals("", normalizeJellyfinIndex(""))
    assertEquals("", normalizeJellyfinIndex("2147483648"))
  }

  @Test
  fun ratingKeepsPartialInputAndNormalizesDecimalComma() {
    assertEquals("", normalizeJellyfinRating(""))
    assertEquals(".", normalizeJellyfinRating(","))
    assertEquals("7.25", normalizeJellyfinRating("7,25"))
    assertEquals("10.00", normalizeJellyfinRating("10.00"))
    assertEquals("0", normalizeJellyfinRating("0"))
  }

  @Test
  fun ratingRejectsOutOfRangeAndMalformedInput() {
    for (invalid in listOf("10.01", "11", "-1", "9.123", "1..2", "abc", "1e1")) {
      assertNull(invalid, normalizeJellyfinRating(invalid))
    }
  }
}
