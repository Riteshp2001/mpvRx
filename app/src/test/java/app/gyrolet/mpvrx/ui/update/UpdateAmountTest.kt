/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.update

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateAmountTest {
  @Test
  fun showsAbsoluteBytesIncludingResumedData() {
    assertEquals("12.34 / 50.00 MB", formatUpdateAmount(12_340_000, 50_000_000, Locale.US))
    assertEquals("0,00 / 50,00 MB", formatUpdateAmount(0, 50_000_000, Locale.GERMANY))
  }

  @Test
  fun omitsUnknownTotals() {
    assertEquals("4.50 MB", formatUpdateAmount(4_500_000, null, Locale.US))
    assertEquals("4.50 MB", formatUpdateAmount(4_500_000, 0, Locale.US))
  }
}
