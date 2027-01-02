/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.jellyfin

private val RATING_REGEX = Regex("^\\d{0,2}(\\.\\d{0,2})?$")

internal fun normalizeJellyfinYear(text: String): String = text.filter(Char::isDigit).take(4)

internal fun normalizeJellyfinIndex(text: String): String =
  text
    .filter(Char::isDigit)
    .toIntOrNull()
    ?.toString()
    .orEmpty()

/** Empty and partial decimal strings are valid while typing; null means reject the edit. */
internal fun normalizeJellyfinRating(text: String): String? {
  val normalized = text.replace(',', '.')
  val parsed = normalized.toDoubleOrNull()
  return normalized.takeIf { RATING_REGEX.matches(it) && (parsed == null || parsed <= 10.0) }
}
