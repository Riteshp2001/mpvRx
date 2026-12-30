/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

import app.gyrolet.mpvrx.domain.jellyfin.JellyfinServer
import app.gyrolet.mpvrx.preferences.BrowserPreferences
import app.gyrolet.mpvrx.sync.SyncSettingsFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

class JellyfinServerSelectionTest {
  private val first =
    JellyfinServer(
      id = 1L,
      name = "Server",
      serverUrl = "https://one.invalid",
      userId = "one",
      username = "user",
      accessToken = "test",
    )
  private val second = first.copy(id = 2L, userId = "two")
  private val third = first.copy(id = 3L, serverUrl = "https://three.invalid")
  private val servers = listOf(first, second, third)

  @Test
  fun coldStartRestoresExactSavedAccountRatherThanFirstOrMatchingName() {
    assertEquals(second, resolveJellyfinServer(servers, currentId = null, rememberedId = 2L))
  }

  @Test
  fun liveSelectionSurvivesRefreshAndReordering() {
    assertEquals(third, resolveJellyfinServer(servers.reversed(), currentId = 3L, rememberedId = 2L))
  }

  @Test
  fun deletingUnselectedServerDoesNotChangeActiveSelection() {
    assertEquals(second, resolveJellyfinServer(listOf(second, third), currentId = 2L, rememberedId = 2L))
  }

  @Test
  fun deletingSelectedServerFallsBackToFirstRemaining() {
    assertEquals(first, resolveJellyfinServer(listOf(first, third), currentId = 2L, rememberedId = 2L))
  }

  @Test
  fun missingStoredIdAndFirstRunUseExistingListOrder() {
    assertEquals(first, resolveJellyfinServer(servers, currentId = null, rememberedId = 999L))
    assertEquals(third, resolveJellyfinServer(servers.reversed(), currentId = null, rememberedId = 0L))
  }

  @Test
  fun removingAllServersReturnsNoConnection() {
    assertNull(resolveJellyfinServer(emptyList(), currentId = 2L, rememberedId = 2L))
  }

  @Test
  fun updatedConnectionWithSameIdUsesNewServerRecord() {
    val edited = second.copy(name = "Updated server", accessToken = "new-test")
    assertEquals(edited, resolveJellyfinServer(listOf(first, edited), currentId = 2L, rememberedId = 2L))
  }

  @Test
  fun rememberedLocalIdNeverSyncsToAnotherDevice() {
    val key = BrowserPreferences.JELLYFIN_LAST_SERVER_ID_KEY
    assertFalse(SyncSettingsFilter.isSyncable(key, includeSecrets = false))
    assertFalse(SyncSettingsFilter.isSyncable(key, includeSecrets = true))
  }
}
